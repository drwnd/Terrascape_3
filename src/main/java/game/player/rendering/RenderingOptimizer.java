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
    public static final int AABB_INT_SIZE = AABB_SIZE / Integer.BYTES;
    public static final int AABB_VERTEX_COUNT = 36;
    public static final int POSITION_SIZE = 16;

    public final int LOD_COUNT = Game.getWorld().LOD_COUNT;
    public final int CHUNKS_PER_LOD = Game.getWorld().CHUNKS_PER_LOD;
    public final int LONGS_PER_LOD = CHUNKS_PER_LOD / Long.SIZE;

    @MainThread
    public RenderingOptimizer(MeshCollector meshCollector) {
        this.meshCollector = meshCollector;

        indirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, indirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) LOD_COUNT * CHUNKS_PER_LOD * INDIRECT_COMMAND_SIZE * Model.SECTION_COUNT, GL_DYNAMIC_DRAW);

        shadowIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, shadowIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) CHUNKS_PER_LOD * INDIRECT_COMMAND_SIZE * 4, GL_DYNAMIC_DRAW);

        modelBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, modelBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * CHUNKS_PER_LOD * MODEL_SIZE, GL_DYNAMIC_DRAW);

        allOccludersBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, allOccludersBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * CHUNKS_PER_LOD * AABB_SIZE, GL_DYNAMIC_DRAW);

        atomicCounterBuffer = glGenBuffers();
        glBindBuffer(GL_ATOMIC_COUNTER_BUFFER, atomicCounterBuffer);
        glBufferData(GL_ATOMIC_COUNTER_BUFFER, (IntSettings.LOD_COUNT.max() * 3L + 3) * Integer.BYTES, GL_DYNAMIC_DRAW);

        positionBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, positionBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * CHUNKS_PER_LOD * POSITION_SIZE * Model.SECTION_COUNT, GL_DYNAMIC_DRAW);

        shadowPositionBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, shadowPositionBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) CHUNKS_PER_LOD * POSITION_SIZE * 4, GL_DYNAMIC_DRAW);

        visibilityBitsBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, visibilityBitsBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * LONGS_PER_LOD * Long.BYTES, GL_DYNAMIC_DRAW);

        lodBorderBitsBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, lodBorderBitsBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * LONGS_PER_LOD * Long.BYTES, GL_DYNAMIC_DRAW);

        occluderBitsBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occluderBitsBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * LONGS_PER_LOD * Long.BYTES, GL_DYNAMIC_DRAW);

        AABBBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, AABBBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) LOD_COUNT * CHUNKS_PER_LOD * 2 * AABB_SIZE, GL_DYNAMIC_DRAW);

        AABBIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, AABBIndirectBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) (IntSettings.LOD_COUNT.max() + 1) * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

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

        for (int lod = 0; lod < LOD_COUNT; lod++) meshCollector.copyVisibilityBits(visibilityBits[lod], lod);
        for (int lod = LOD_COUNT - 1; lod > 0; lod--) removeLodVisibilityOverlap(lod);
        setModelOrderVisibilityBitsLod0();
        for (int lod = 1; lod < LOD_COUNT; lod++) computeLodBorderBits(lod);

        glNamedBufferSubData(visibilityBitsBuffer, 0, intoDirectBuffer(modelOrderVisibilityBits));
        glNamedBufferSubData(lodBorderBitsBuffer, 0, intoDirectBuffer(modelOrderLodBorderBits));

        switch ((OcclusionCullingOptions) OptionSettings.OCCLUSION_CULLING.value()) {
            case OcclusionCullingOptions.DISABLED -> computeCullingOcclusionCullingDisabled(cameraPosition, frustumIntersection);
            case OcclusionCullingOptions.NORMAL -> computeCullingOcclusionCullingNormal(cameraPosition, frustumIntersection, projectionViewMatrix);
            case OcclusionCullingOptions.AGGRESSIVE ->
                    computeCullingOcclusionCullingAggressive(cameraPosition, frustumIntersection, projectionViewMatrix);
            case null -> throw new IllegalArgumentException();
        }
    }

    @MainThread
    private void checkMappings() {
        for (int lod = 0; lod < LOD_COUNT; lod++)
            for (int chunkIndex = 0; chunkIndex < CHUNKS_PER_LOD; chunkIndex++) {
                int modelIndex = modelIndices[lod][chunkIndex];
                Model model = meshCollector.getModel(chunkIndex, lod);
                boolean present = meshCollector.isPresent(chunkIndex, lod);
                boolean visible = meshCollector.isVisible(chunkIndex, lod);

                if (modelIndex == -1 && model != null && !model.isEmpty())
                    System.err.printf("ModelIndex shouldn't be -1 %d %d%n", lod, chunkIndex);
                if (modelIndex != -1 && (model == null || model.isEmpty()))
                    System.err.printf("ModelIndex should be -1 %d %d%n", lod, chunkIndex);

                if (model == null && present)
                    System.err.printf("Model should be marked as not-present %d %d%n", lod, chunkIndex);
                if (model != null && !present)
                    System.err.printf("Model should be marked as present %d %d%n", lod, chunkIndex);

                if ((model == null || model.isEmpty()) && visible)
                    System.err.printf("Model should be marked as not-visible %d %d%n", lod, chunkIndex);
                if (model != null && !model.isEmpty() && !visible)
                    System.err.printf("Model should be marked as visible %d %d%n", lod, chunkIndex);

                if (modelIndex != -1 && model != null) {
                    int storedLod = reverseModelIndices[modelIndex] >>> 27;
                    int storedChunkIndex = reverseModelIndices[modelIndex] & CHUNKS_PER_LOD - 1;
                    if (lod != storedLod)
                        System.err.printf("Expected lod %d but found %d%n", lod, storedLod);
                    if (chunkIndex != storedChunkIndex)
                        System.err.printf("Expected chunkIndex %d but found %d%n", chunkIndex, storedChunkIndex);
                }
                if (model != null && visible) {
                    if (currentChunkCoords[lod][chunkIndex * 3 + 0] != model.chunkX())
                        System.err.printf("Expected chunkX = %d but found %d%n", model.chunkX(), currentChunkCoords[lod][chunkIndex * 3 + 0]);
                    if (currentChunkCoords[lod][chunkIndex * 3 + 1] != model.chunkY())
                        System.err.printf("Expected chunkY = %d but found %d%n", model.chunkY(), currentChunkCoords[lod][chunkIndex * 3 + 1]);
                    if (currentChunkCoords[lod][chunkIndex * 3 + 2] != model.chunkZ())
                        System.err.printf("Expected chunkZ = %d but found %d%n", model.chunkZ(), currentChunkCoords[lod][chunkIndex * 3 + 2]);
                }
            }
    }

    @MainThread
    public void computeShadowMappingCommands(int shadowLod, Vector3f sunDirection) {
        Shader shader = AssetManager.get(Shaders.SHADOW_MAPPING);
        shader.bind();
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("shadowLod", shadowLod);
        shader.setUniform("sunDirection", sunDirection);
        shader.setUniform("opaqueStartIndex", getOpaqueShadowStartIndex());
        shader.setUniform("glassStartIndex", getGlassShadowStartIndex());

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, shadowIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, shadowPositionBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 3, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    public void setModelData(Model model, Model previousModel) {
        long offset = ((long) model.lod() * CHUNKS_PER_LOD + model.chunkIndex()) * AABB_SIZE;
        glNamedBufferSubData(allOccludersBuffer, offset, model.occluder().getData(model.totalX(), model.totalY(), model.totalZ(), model.lod()));
        if (model.isEmpty()) {
            if (previousModel != null) resetModelData(previousModel);
            return;
        }
        IntArrayList data = new IntArrayList(MODEL_INT_SIZE);
        model.addGPUData(data);
        int lod = model.lod(), chunkIndex = model.chunkIndex(), modelIndex = modelIndices[lod][chunkIndex];

        if (previousModel == null || modelIndex == -1) modelIndex = modelBufferSize++;
        glNamedBufferSubData(modelBuffer, (long) modelIndex * MODEL_SIZE, intoDirectBuffer(data));

        modelIndices[lod][chunkIndex] = modelIndex;
        reverseModelIndices[modelIndex] = lod << 27 | chunkIndex;
        currentChunkCoords[lod][chunkIndex * 3 + 0] = model.chunkX();
        currentChunkCoords[lod][chunkIndex * 3 + 1] = model.chunkY();
        currentChunkCoords[lod][chunkIndex * 3 + 2] = model.chunkZ();
    }

    @MainThread
    public void resetModelData(Model model) {
        long offset = ((long) model.lod() * CHUNKS_PER_LOD + model.chunkIndex()) * AABB_SIZE;
        glNamedBufferSubData(allOccludersBuffer, offset, new int[]{0, 0, 0, 0});
        if (model.isEmpty()) return;
        int lod = model.lod(), chunkIndex = model.chunkIndex(), modelIndex = modelIndices[lod][chunkIndex];
        modelIndices[lod][chunkIndex] = -1;
        modelBufferSize--;
        if (modelBufferSize == modelIndex) return;

        glCopyNamedBufferSubData(modelBuffer, modelBuffer, (long) modelBufferSize * MODEL_SIZE, (long) modelIndex * MODEL_SIZE, MODEL_SIZE);

        int movedLod = reverseModelIndices[modelBufferSize] >>> 27;
        int movedChunkIndex = reverseModelIndices[modelBufferSize] & CHUNKS_PER_LOD - 1;
        reverseModelIndices[modelIndex] = reverseModelIndices[modelBufferSize];
        modelIndices[movedLod][movedChunkIndex] = modelIndex;
    }

    @MainThread
    public void resetModelData() {
        glClearNamedBufferData(modelBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        modelBufferSize = 0;
        for (int[] lodModelIndices : modelIndices) Arrays.fill(lodModelIndices, -1);
    }


    @MainThread
    public int getIndirectBuffer() {
        return indirectBuffer;
    }

    @MainThread
    public int getShadowIndirectBuffer() {
        return shadowIndirectBuffer;
    }

    @MainThread
    public int getCounterBuffer() {
        return atomicCounterBuffer;
    }

    @MainThread
    public int getAABBBuffer() {
        return AABBBuffer;
    }

    @MainThread
    public int getAABBIndirectBuffer() {
        return AABBIndirectBuffer;
    }

    @MainThread
    public int getPositionBuffer() {
        return positionBuffer;
    }

    @MainThread
    public int getShadowPositionBuffer() {
        return shadowPositionBuffer;
    }

    public int getOpaqueStartIndex() {
        return 0;
    }

    public int getTransparentStartIndex() {
        return LOD_COUNT * CHUNKS_PER_LOD * 7;
    }

    public int getGlassStartIndex() {
        return LOD_COUNT * CHUNKS_PER_LOD * 8;
    }

    public int getOpaqueShadowStartIndex() {
        return 0;
    }

    public int getGlassShadowStartIndex() {
        return CHUNKS_PER_LOD * 3;
    }

    @MainThread
    public static int getOccluderStartIndex() {
        return 0;
    }

    @MainThread
    public int getOccludeeStartIndex() {
        return LOD_COUNT * CHUNKS_PER_LOD;
    }

    @MainThread
    public void cleanUp() {
        glDeleteBuffers(new int[]{
                modelBuffer, atomicCounterBuffer, positionBuffer, allOccludersBuffer,
                visibilityBitsBuffer, lodBorderBitsBuffer, occluderBitsBuffer,
                indirectBuffer, shadowIndirectBuffer, shadowPositionBuffer,
                AABBBuffer, AABBIndirectBuffer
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
    }

    @MainThread
    private void setModelOrderVisibilityBitsLod0() {
        long[] lodVisibilityBits;
        lodVisibilityBits = visibilityBits[0];

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                int modelIndex = modelIndices[0][chunkIndex];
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
        return meshCollector.isPresent(lodModelX, lodModelY, lodModelZ, lod)
                && meshCollector.isPresent(lodModelX, lodModelY, lodModelZ + 1, lod)
                && meshCollector.isPresent(lodModelX, lodModelY + 1, lodModelZ, lod)
                && meshCollector.isPresent(lodModelX, lodModelY + 1, lodModelZ + 1, lod)
                && meshCollector.isPresent(lodModelX + 1, lodModelY, lodModelZ, lod)
                && meshCollector.isPresent(lodModelX + 1, lodModelY, lodModelZ + 1, lod)
                && meshCollector.isPresent(lodModelX + 1, lodModelY + 1, lodModelZ, lod)
                && meshCollector.isPresent(lodModelX + 1, lodModelY + 1, lodModelZ + 1, lod);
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
    private void computeCullingOcclusionCullingDisabled(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.CULLING_OCCLUSION_CULLING_DISABLED);
        shader.bind();
        shader.setUniform("cameraChunkPosition", cameraPosition.getChunkCoordinate());
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("chunksPerLod", CHUNKS_PER_LOD);
        shader.setUniform("opaqueStartIndex", getOpaqueStartIndex());
        shader.setUniform("transparentStartIndex", getTransparentStartIndex());
        shader.setUniform("glassStartIndex", getGlassStartIndex());
        frustumIntersection.setUniforms(shader);

        glClearNamedBufferData(atomicCounterBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, indirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, visibilityBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, lodBorderBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, positionBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 5, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void computeCullingOcclusionCullingAggressive(Position cameraPosition, FrustumIntersection frustumIntersection, Matrix4f projectionViewMatrix) {
        computeCullingOcclusionCullingAggressive(cameraPosition, frustumIntersection);
        setUpAABBCommands();
        renderOccludees(cameraPosition, projectionViewMatrix);
    }

    @MainThread
    private void computeCullingOcclusionCullingAggressive(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.CULLING_OCCLUSION_CULLING_AGGRESSIVE);
        shader.bind();
        shader.setUniform("cameraChunkPosition", cameraPosition.getChunkCoordinate());
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("chunksPerLod", CHUNKS_PER_LOD);
        shader.setUniform("opaqueStartIndex", getOpaqueStartIndex());
        shader.setUniform("transparentStartIndex", getTransparentStartIndex());
        shader.setUniform("glassStartIndex", getGlassStartIndex());
        shader.setUniform("occludeeStartIndex", getOccludeeStartIndex());
        frustumIntersection.setUniforms(shader);

        glClearNamedBufferData(atomicCounterBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, indirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, visibilityBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, lodBorderBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, AABBBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, positionBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 6, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void computeCullingOcclusionCullingNormal(Position cameraPosition, FrustumIntersection frustumIntersection, Matrix4f projectionViewMatrix) {
        computeCullingOcclusionCullingNormal(cameraPosition, frustumIntersection);
        populateOccluders(cameraPosition, frustumIntersection);
        setUpAABBCommands();
        renderOccluders(cameraPosition, projectionViewMatrix);
        renderOccludees(cameraPosition, projectionViewMatrix);
    }

    @MainThread
    private void computeCullingOcclusionCullingNormal(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.CULLING_OCCLUSION_CULLING_NORMAL);
        shader.bind();
        shader.setUniform("cameraChunkPosition", cameraPosition.getChunkCoordinate());
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("chunksPerLod", CHUNKS_PER_LOD);
        shader.setUniform("renderedWorldWidthBits", Game.getWorld().RENDERED_WORLD_WIDTH_BITS);
        shader.setUniform("opaqueStartIndex", getOpaqueStartIndex());
        shader.setUniform("transparentStartIndex", getTransparentStartIndex());
        shader.setUniform("glassStartIndex", getGlassStartIndex());
        shader.setUniform("occludeeStartIndex", getOccludeeStartIndex());
        frustumIntersection.setUniforms(shader);

        glClearNamedBufferData(atomicCounterBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glClearNamedBufferData(occluderBitsBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, indirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, visibilityBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, lodBorderBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, occluderBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 5, AABBBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 6, positionBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 7, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void populateOccluders(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.POPULATE_OCCLUDERS);
        shader.bind();
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        shader.setUniform("modelBufferSize", modelBufferSize);
        shader.setUniform("chunksPerLod", CHUNKS_PER_LOD);
        shader.setUniform("renderedWorldWidthBits", Game.getWorld().RENDERED_WORLD_WIDTH_BITS);
        shader.setUniform("startIndex", getOccluderStartIndex());
        frustumIntersection.setUniforms(shader);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, modelBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, visibilityBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, occluderBitsBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, AABBBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 4, allOccludersBuffer);
        glBindBufferBase(GL_ATOMIC_COUNTER_BUFFER, 5, atomicCounterBuffer);

        int groupCount = modelBufferSize / 64 + ((modelBufferSize & 63) == 0 ? 0 : 1);
        glDispatchCompute(groupCount, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void setUpAABBCommands() {
        Shader shader = AssetManager.get(Shaders.AABB_COMMANDS);
        shader.bind();
        shader.setUniform("lodCount", LOD_COUNT);
        shader.setUniform("chunksPerLod", CHUNKS_PER_LOD);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, AABBIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, atomicCounterBuffer);

        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
    }

    @MainThread
    private void renderOccluders(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.OCCLUDERS);
        shader.bind();
        shader.setUniform("iCameraPosition",
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("padding", 0);
        shader.setUniform("startIndex", getOccluderStartIndex());

        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        glCullFace(GL_FRONT);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_BLEND);
        glDepthFunc(GL_GREATER);
        glDepthMask(true);
        glColorMask(false, false, false, false);
        glClear(GL_DEPTH_BUFFER_BIT);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, AABBBuffer);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, AABBIndirectBuffer);

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glDrawArraysIndirect(GL_TRIANGLES, (long) IntSettings.LOD_COUNT.max() * INDIRECT_COMMAND_SIZE);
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
        shader.setUniform("opaqueStartIndex", getOpaqueStartIndex());
        shader.setUniform("transparentStartIndex", getTransparentStartIndex());
        shader.setUniform("glassStartIndex", getGlassStartIndex());
        shader.setUniform("startIndex", getOccludeeStartIndex());

        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        glDisable(GL_STENCIL_TEST);
        glCullFace(GL_BACK);
        glDisable(GL_BLEND);
        glDepthFunc(GL_GEQUAL);
        glDepthMask(false);
        glColorMask(false, false, false, false);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, AABBBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, indirectBuffer);
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, AABBIndirectBuffer);

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glMultiDrawArraysIndirect(GL_TRIANGLES, 0, LOD_COUNT, INDIRECT_COMMAND_SIZE);

        glDepthMask(true);
        glColorMask(true, true, true, true);
        glMemoryBarrier(GL_ALL_BARRIER_BITS);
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
    private final int modelBuffer, atomicCounterBuffer, positionBuffer, allOccludersBuffer;
    private final int visibilityBitsBuffer, lodBorderBitsBuffer, occluderBitsBuffer;
    private final int indirectBuffer, shadowIndirectBuffer, shadowPositionBuffer;
    private final int AABBBuffer, AABBIndirectBuffer;

    private final MeshCollector meshCollector;
    private final long[][] currentChunkCoords = new long[LOD_COUNT][CHUNKS_PER_LOD * 3];
    private final long[][] visibilityBits = new long[LOD_COUNT][LONGS_PER_LOD];
    private final int[] modelOrderVisibilityBits = new int[LOD_COUNT * LONGS_PER_LOD * 2];
    private final int[] modelOrderLodBorderBits = new int[LOD_COUNT * LONGS_PER_LOD * 2];

    private final int[][] modelIndices = new int[LOD_COUNT][CHUNKS_PER_LOD];
    private final int[] reverseModelIndices = new int[LOD_COUNT * CHUNKS_PER_LOD];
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
