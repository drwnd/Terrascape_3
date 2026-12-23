package game.player.rendering;

import core.assets.AssetManager;
import core.assets.CoreVertexArrays;
import core.language.Translatable;
import core.rendering_api.shaders.Shader;
import core.settings.optionSettings.Option;
import core.utils.IntArrayList;
import core.utils.MainThread;

import game.assets.Shaders;
import game.player.Player;
import game.server.Game;
import game.settings.IntSettings;
import game.settings.OptionSettings;
import game.utils.Position;
import game.utils.Transformation;
import game.utils.Utils;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import java.nio.IntBuffer;
import java.util.Arrays;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class RenderingOptimizer {

    public static final int INDIRECT_COMMAND_SIZE = 16;
    public static final int MODEL_SIZE = 64;
    public static final int MODEL_INT_SIZE = MODEL_SIZE / Integer.BYTES;
    public static final int AABB_SIZE = 16;

    @MainThread
    public RenderingOptimizer(MeshCollector meshCollector) {
        this.meshCollector = meshCollector;
        int chunksPerLod = Game.getWorld().CHUNKS_PER_LOD, lodCount = Game.getWorld().LOD_COUNT;

        opaqueIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, opaqueIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE * 7, GL_DYNAMIC_DRAW);

        transparentIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, transparentIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        glassIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, glassIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        opaqueShadowIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, opaqueShadowIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) chunksPerLod * INDIRECT_COMMAND_SIZE * 3, GL_DYNAMIC_DRAW);

        glassShadowIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, glassShadowIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        modelBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, modelBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * MODEL_SIZE, GL_DYNAMIC_DRAW);

        atomicCounterBuffer = glGenBuffers();
        glBindBuffer(GL_ATOMIC_COUNTER_BUFFER, atomicCounterBuffer);
        glBufferData(GL_ATOMIC_COUNTER_BUFFER, (IntSettings.LOD_COUNT.max() * 3L + 2) * Integer.BYTES, GL_DYNAMIC_DRAW);

        visibilityBitsBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, visibilityBitsBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * LONGS_PER_LOD * Long.BYTES, GL_DYNAMIC_DRAW);

        lodBorderBitsBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, lodBorderBitsBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * LONGS_PER_LOD * Long.BYTES, GL_DYNAMIC_DRAW);

        occluderBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occluderBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * AABB_SIZE, GL_DYNAMIC_DRAW);

        occludeeBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occludeeBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * AABB_SIZE, GL_DYNAMIC_DRAW);

        AABBIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, AABBIndirectBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) IntSettings.LOD_COUNT.max() * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        resetModelData();
    }

    @MainThread
    public void computeVisibility(Player player, Position cameraPosition, Matrix4f projectionViewMatrix) {
        if (cameraPosition == null || projectionViewMatrix == null) return;
        FrustumIntersection frustumIntersection = new FrustumIntersection(Transformation.getFrustumCullingMatrix(player.getCamera(), cameraPosition));

        cameraChunkX = cameraPosition.longX >>> CHUNK_SIZE_BITS;
        cameraChunkY = cameraPosition.longY >>> CHUNK_SIZE_BITS;
        cameraChunkZ = cameraPosition.longZ >>> CHUNK_SIZE_BITS;

        Arrays.fill(modelOrderVisibilityBits, 0);
        Arrays.fill(modelOrderLodBorderBits, 0);

        int lodCount = Game.getWorld().LOD_COUNT;
        for (int lod = 0; lod < lodCount; lod++) meshCollector.copyVisibilityBits(visibilityBits[lod], lod);
        for (int lod = lodCount - 1; lod > 0; lod--) removeLodVisibilityOverlap(lod);
        for (int lod = 1; lod < lodCount; lod++) computeLodBorderBits(lod);

        glNamedBufferSubData(visibilityBitsBuffer, 0, intoDirectBuffer(modelOrderVisibilityBits));
        glNamedBufferSubData(lodBorderBitsBuffer, 0, intoDirectBuffer(modelOrderLodBorderBits));

        if (OptionSettings.OCCLUSION_CULLING.value() == OcclusionCullingOptions.DISABLED)
            computeCullingNoOcclusionCulling(cameraPosition, frustumIntersection);
        else
            computeCullingWithOcclusionCulling(cameraPosition, frustumIntersection, projectionViewMatrix);
    }

    @MainThread
    public void computeShadowMappingCommands(int shadowLod, Vector3f sunDirection) {
        Shader shader = AssetManager.get(Shaders.SHADOW_MAPPING);
        shader.bind();
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("shadowLod", shadowLod);
        shader.setUniform("sunDirection", sunDirection);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, opaqueShadowIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, glassShadowIndirectBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 3, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    public void computeAABBs() {
        Shader shader = AssetManager.get(Shaders.EXTRACT_AABBS);
        shader.bind();
        shader.setUniform("modelBufferSize", modelBufferSize);

        glNamedBufferSubData(AABBIndirectBuffer, 0, new int[]{0, 1, 0, 0, 0, 1, 0, 0});
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, occluderBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, occludeeBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 3, AABBIndirectBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    public void setModelData(Model model, Model previousModel) {
        if (model.isEmpty()) {
            if (previousModel != null) resetModelData(previousModel);
            return;
        }
        IntArrayList data = new IntArrayList(MODEL_INT_SIZE);
        model.addGPUData(data);
        int lod = model.lod(), chunkIndex = model.chunkIndex(), modelIndex = modelIndices[lod][chunkIndex];

        if (previousModel != null && modelIndex != -1)
            glNamedBufferSubData(modelBuffer, (long) modelIndex * MODEL_SIZE, intoDirectBuffer(data));
        else {
            glNamedBufferSubData(modelBuffer, (long) modelBufferSize * MODEL_SIZE, intoDirectBuffer(data));
            modelIndices[lod][chunkIndex] = modelBufferSize;
            reverseModelIndices[modelBufferSize] = (long) lod << Integer.SIZE | chunkIndex;
            currentChunkCoords[lod][chunkIndex * 3 + 0] = model.chunkX();
            currentChunkCoords[lod][chunkIndex * 3 + 1] = model.chunkY();
            currentChunkCoords[lod][chunkIndex * 3 + 2] = model.chunkZ();
            modelBufferSize++;
        }
    }

    @MainThread
    public void resetModelData(Model model) {
        if (model.isEmpty()) return;
        int lod = model.lod(), chunkIndex = model.chunkIndex(), modelIndex = modelIndices[lod][chunkIndex];
        modelBufferSize--;
        if (modelBufferSize == modelIndex) return;

        glCopyNamedBufferSubData(modelBuffer, modelBuffer, (long) modelBufferSize * MODEL_SIZE, (long) modelIndex * MODEL_SIZE, MODEL_SIZE);

        int movedLod = (int) (reverseModelIndices[modelBufferSize] >> Integer.SIZE);
        int movedChunkIndex = (int) reverseModelIndices[modelBufferSize];
        reverseModelIndices[modelIndex] = reverseModelIndices[modelBufferSize];
        modelIndices[movedLod][movedChunkIndex] = modelIndex;
        modelIndices[lod][chunkIndex] = -1;
    }

    @MainThread
    public void resetModelData() {
        glClearNamedBufferData(modelBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        modelBufferSize = 0;
        for (int[] lodModelIndices : modelIndices) Arrays.fill(lodModelIndices, -1);
    }


    @MainThread
    public int getOpaqueIndirectBuffer() {
        return opaqueIndirectBuffer;
    }

    @MainThread
    public int getTransparentIndirectBuffer() {
        return transparentIndirectBuffer;
    }

    @MainThread
    public int getGlassIndirectBuffer() {
        return glassIndirectBuffer;
    }

    @MainThread
    public int getCounterBuffer() {
        return atomicCounterBuffer;
    }

    @MainThread
    public int getOpaqueShadowIndirectBuffer() {
        return opaqueShadowIndirectBuffer;
    }

    @MainThread
    public int getGlassShadowIndirectBuffer() {
        return glassShadowIndirectBuffer;
    }

    public int getOccluderBuffer() {
        return occluderBuffer;
    }

    public int getOccludeeBuffer() {
        return occludeeBuffer;
    }

    public int getAABBIndirectBuffer() {
        return AABBIndirectBuffer;
    }

    @MainThread
    public void cleanUp() {
        glDeleteBuffers(new int[]{
                modelBuffer, atomicCounterBuffer, visibilityBitsBuffer, lodBorderBitsBuffer,
                opaqueIndirectBuffer, transparentIndirectBuffer, glassIndirectBuffer,
                opaqueShadowIndirectBuffer, glassShadowIndirectBuffer,
                occluderBuffer, occludeeBuffer, AABBIndirectBuffer
        });
    }


    @MainThread
    private void removeLodVisibilityOverlap(int lod) {
        long[] lodVisibilityBits = visibilityBits[lod];
        long[] chunkCoords = currentChunkCoords[lod];

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                long chunkX = chunkCoords[chunkIndex * 3 + 0];
                long chunkY = chunkCoords[chunkIndex * 3 + 1];
                long chunkZ = chunkCoords[chunkIndex * 3 + 2];

                if (modelFarEnoughAway(chunkX, chunkY, chunkZ, lod)) {
                    int modelIndex = modelIndices[lod][chunkIndex];
                    modelOrderVisibilityBits[modelIndex >> 5] |= 1 << modelIndex;
                    continue;
                }

                long nextLodX = chunkX << 1;
                long nextLodY = chunkY << 1;
                long nextLodZ = chunkZ << 1;
                if (modelCubePresent(nextLodX, nextLodY, nextLodZ, lod - 1)) lodVisibilityBits[bitsIndex] &= ~(1L << chunkIndex);
                else {
                    clearModelCubeVisibility(nextLodX, nextLodY, nextLodZ, lod - 1);
                    int modelIndex = modelIndices[lod][chunkIndex];
                    modelOrderVisibilityBits[modelIndex >> 5] |= 1 << modelIndex;
                }
            }
        }
        if (lod != 1) return;

        lodVisibilityBits = visibilityBits[0];

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                int modelIndex = modelIndices[0][chunkIndex];
                if (modelIndex == -1) continue;
                modelOrderVisibilityBits[modelIndex >> 5] |= 1 << modelIndex;
            }
        }
    }

    @MainThread
    private boolean modelFarEnoughAway(long lodModelX, long lodModelY, long lodModelZ, int lod) {
        int requiredDistance = (IntSettings.RENDER_DISTANCE.value() >> 1) + 1;
        long distanceX = Math.abs(Utils.getWrappedChunkCoordinate(lodModelX, cameraChunkX >> lod, lod) - (cameraChunkX >> lod));
        long distanceY = Math.abs(Utils.getWrappedChunkCoordinate(lodModelY, cameraChunkY >> lod, lod) - (cameraChunkY >> lod));
        long distanceZ = Math.abs(Utils.getWrappedChunkCoordinate(lodModelZ, cameraChunkZ >> lod, lod) - (cameraChunkZ >> lod));

        return distanceX > requiredDistance || distanceZ > requiredDistance || distanceY > requiredDistance;
    }

    @MainThread
    private boolean modelCubePresent(long lodModelX, long lodModelY, long lodModelZ, int lod) {
        return meshCollector.isModelPresent(lodModelX, lodModelY, lodModelZ, lod)
                && meshCollector.isModelPresent(lodModelX, lodModelY, lodModelZ + 1, lod)
                && meshCollector.isModelPresent(lodModelX, lodModelY + 1, lodModelZ, lod)
                && meshCollector.isModelPresent(lodModelX, lodModelY + 1, lodModelZ + 1, lod)
                && meshCollector.isModelPresent(lodModelX + 1, lodModelY, lodModelZ, lod)
                && meshCollector.isModelPresent(lodModelX + 1, lodModelY, lodModelZ + 1, lod)
                && meshCollector.isModelPresent(lodModelX + 1, lodModelY + 1, lodModelZ, lod)
                && meshCollector.isModelPresent(lodModelX + 1, lodModelY + 1, lodModelZ + 1, lod);
    }

    @MainThread
    private void computeLodBorderBits(int lod) {
        long[] lodVisibilityBits = visibilityBits[lod];
        long[] chunkCoords = currentChunkCoords[lod];

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                long chunkX = chunkCoords[chunkIndex * 3 + 0];
                long chunkY = chunkCoords[chunkIndex * 3 + 1];
                long chunkZ = chunkCoords[chunkIndex * 3 + 2];

                if (!isLodBorderChunk(chunkX, chunkY, chunkZ, lod)) continue;
                int modelIndex = modelIndices[lod][chunkIndex];
                modelOrderLodBorderBits[modelIndex >> 5] |= 1 << modelIndex;
            }
        }
    }

    @MainThread
    private boolean isLodBorderChunk(long chunkX, long chunkY, long chunkZ, int lod) {
        long distanceX = Utils.getWrappedChunkCoordinate(chunkX, cameraChunkX >> lod, lod) - (cameraChunkX >> lod);
        long distanceY = Utils.getWrappedChunkCoordinate(chunkY, cameraChunkY >> lod, lod) - (cameraChunkY >> lod);
        long distanceZ = Utils.getWrappedChunkCoordinate(chunkZ, cameraChunkZ >> lod, lod) - (cameraChunkZ >> lod);

        int index = Utils.getChunkIndex(chunkX + (distanceX > 0 ? -1 : 1), chunkY, chunkZ);
        if ((visibilityBits[lod][index >> 6] & 1L << index) == 0) return true;

        index = Utils.getChunkIndex(chunkX, chunkY, chunkZ + (distanceZ > 0 ? -1 : 1));
        if ((visibilityBits[lod][index >> 6] & 1L << index) == 0) return true;

        index = Utils.getChunkIndex(chunkX, chunkY + (distanceY > 0 ? -1 : 1), chunkZ);
        return (visibilityBits[lod][index >> 6] & 1L << index) == 0;
    }

    @MainThread
    private void clearModelCubeVisibility(long lodModelX, long lodModelY, long lodModelZ, int lod) {
        long[] lodVisibilityBits = visibilityBits[lod];
        int chunkIndex;
        chunkIndex = Utils.getChunkIndex(lodModelX + 0, lodModelY, lodModelZ + 0);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
        chunkIndex = Utils.getChunkIndex(lodModelX + 0, lodModelY, lodModelZ + 1);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
        chunkIndex = Utils.getChunkIndex(lodModelX + 1, lodModelY, lodModelZ + 0);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
        chunkIndex = Utils.getChunkIndex(lodModelX + 1, lodModelY, lodModelZ + 1);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
    }

    @MainThread
    private void computeCullingNoOcclusionCulling(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.CULLING_NO_OCCLUSION_CULLING);
        shader.bind();
        shader.setUniform("cameraChunkPosition", cameraPosition.getChunkCoordinate());
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("chunksPerLod", Game.getWorld().CHUNKS_PER_LOD);
        frustumIntersection.setUniforms(shader);

        glClearNamedBufferData(atomicCounterBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, glassIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, visibilityBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, lodBorderBitsBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 6, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void computeCullingWithOcclusionCulling(Position cameraPosition, FrustumIntersection frustumIntersection, Matrix4f projectionViewMatrix) {
        computeFrustumAndBacksideCulling(cameraPosition, frustumIntersection);
        setUpOccludeeCommands();
        // TODO Compute all needed occluders somehow

//        renderOccluders(cameraPosition, projectionViewMatrix);
        renderOccludees(cameraPosition, projectionViewMatrix);
    }

    @MainThread
    private void computeFrustumAndBacksideCulling(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.CULLING_WITH_OCCLUSION_CULLING);
        shader.bind();
        shader.setUniform("cameraChunkPosition", cameraPosition.getChunkCoordinate());
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("chunksPerLod", Game.getWorld().CHUNKS_PER_LOD);
        frustumIntersection.setUniforms(shader);

        glClearNamedBufferData(atomicCounterBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, glassIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, visibilityBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, lodBorderBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, occludeeBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 7, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void setUpOccludeeCommands() {
        Shader shader = AssetManager.get(Shaders.OCCLUDEES_COMMANDS);
        shader.bind();
        shader.setUniform("lodCount", Game.getWorld().LOD_COUNT);
        shader.setUniform("chunksPerLod", Game.getWorld().CHUNKS_PER_LOD);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, AABBIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, atomicCounterBuffer);

        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void renderOccluders(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.OCCLUDEES);
        shader.bind();
        shader.setUniform("iCameraPosition",
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("padding", 0);

        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_FRONT);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_BLEND);
        glDepthFunc(GL_GREATER);
        glDepthMask(true);
        glColorMask(false, false, false, false);
        if (OptionSettings.OCCLUSION_CULLING.value() != OcclusionCullingOptions.AGGRESSIVE) glClear(GL_DEPTH_BUFFER_BIT);
    }

    @MainThread
    private void renderOccludees(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.OCCLUDEES);
        shader.bind();
        shader.setUniform("iCameraPosition",
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("padding", 1);

        glCullFace(GL_BACK);
        glDisable(GL_BLEND);
        glDepthFunc(GL_GEQUAL);
        glDepthMask(false);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, occludeeBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, glassIndirectBuffer);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, AABBIndirectBuffer);

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glMultiDrawArraysIndirect(GL_TRIANGLES, 0, Game.getWorld().LOD_COUNT, INDIRECT_COMMAND_SIZE);

        glDepthMask(true);
        glColorMask(true, true, true, true);
    }

    @MainThread
    private IntBuffer intoDirectBuffer(IntArrayList data) {
        if (directIntBuffer.capacity() < data.size())
            directIntBuffer = BufferUtils.createIntBuffer(Math.max(directIntBuffer.capacity() * 2, data.size()));
        return directIntBuffer.clear().put(data.getData(), 0, data.size()).limit(data.size()).flip();
    }

    @MainThread
    private IntBuffer intoDirectBuffer(int[] data) {
        if (directIntBuffer.capacity() < data.length)
            directIntBuffer = BufferUtils.createIntBuffer(Math.max(directIntBuffer.capacity() * 2, data.length));
        return directIntBuffer.clear().put(data, 0, data.length).limit(data.length).flip();
    }

    private long cameraChunkX, cameraChunkY, cameraChunkZ;

    private int modelBufferSize = 0;
    private final int modelBuffer, atomicCounterBuffer, visibilityBitsBuffer, lodBorderBitsBuffer;
    private final int opaqueIndirectBuffer, transparentIndirectBuffer, glassIndirectBuffer;
    private final int opaqueShadowIndirectBuffer, glassShadowIndirectBuffer;
    private final int occluderBuffer, occludeeBuffer, AABBIndirectBuffer;

    private final int LONGS_PER_LOD = Game.getWorld().CHUNKS_PER_LOD / Long.SIZE;

    private final MeshCollector meshCollector;
    private final long[][] currentChunkCoords = new long[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD * 3];
    private final long[][] visibilityBits = new long[Game.getWorld().LOD_COUNT][LONGS_PER_LOD];
    private final int[] modelOrderVisibilityBits = new int[Game.getWorld().LOD_COUNT * LONGS_PER_LOD * 2];
    private final int[] modelOrderLodBorderBits = new int[Game.getWorld().LOD_COUNT * LONGS_PER_LOD * 2];

    private final int[][] modelIndices = new int[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];
    private final long[] reverseModelIndices = new long[Game.getWorld().LOD_COUNT * Game.getWorld().CHUNKS_PER_LOD];
    private IntBuffer directIntBuffer = BufferUtils.createIntBuffer(modelOrderLodBorderBits.length);

    public enum OcclusionCullingOptions implements Option, Translatable {
        DISABLED, NORMAL, AGGRESSIVE;

        @Override
        public String translationFileName() {
            return "occlusionCullingModes";
        }
    }

    private static final class FrustumIntersection {
        private final float nxX, nxY, nxZ, nxW;
        private final float pxX, pxY, pxZ, pxW;
        private final float nyX, nyY, nyZ, nyW;
        private final float pyX, pyY, pyZ, pyW;
        private final float nzX, nzY, nzZ, nzW;
        private final float pzX, pzY, pzZ, pzW;

        public FrustumIntersection(Matrix4f matrix) {
            nxX = matrix.m03() + matrix.m00();
            nxY = matrix.m13() + matrix.m10();
            nxZ = matrix.m23() + matrix.m20();
            nxW = matrix.m33() + matrix.m30();

            pxX = matrix.m03() - matrix.m00();
            pxY = matrix.m13() - matrix.m10();
            pxZ = matrix.m23() - matrix.m20();
            pxW = matrix.m33() - matrix.m30();

            nyX = matrix.m03() + matrix.m01();
            nyY = matrix.m13() + matrix.m11();
            nyZ = matrix.m23() + matrix.m21();
            nyW = matrix.m33() + matrix.m31();

            pyX = matrix.m03() - matrix.m01();
            pyY = matrix.m13() - matrix.m11();
            pyZ = matrix.m23() - matrix.m21();
            pyW = matrix.m33() - matrix.m31();


            nzX = matrix.m03() + matrix.m02();
            nzY = matrix.m13() + matrix.m12();
            nzZ = matrix.m23() + matrix.m22();
            nzW = matrix.m33() + matrix.m32();

            pzX = matrix.m03() - matrix.m02();
            pzY = matrix.m13() - matrix.m12();
            pzZ = matrix.m23() - matrix.m22();
            pzW = matrix.m33() - matrix.m32();
        }

        @MainThread
        public void setUniforms(Shader shader) {
            shader.setUniform("nx", nxX, nxY, nxZ, nxW);
            shader.setUniform("px", pxX, pxY, pxZ, pxW);
            shader.setUniform("ny", nyX, nyY, nyZ, nyW);
            shader.setUniform("py", pyX, pyY, pyZ, pyW);
            shader.setUniform("nz", nzX, nzY, nzZ, nzW);
            shader.setUniform("pz", pzX, pzY, pzZ, pzW);
        }
    }
}
