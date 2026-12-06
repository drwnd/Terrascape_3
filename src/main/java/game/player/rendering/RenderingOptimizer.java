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

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import java.nio.IntBuffer;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class RenderingOptimizer {

    public static final int INDIRECT_COMMAND_SIZE = 16;

    @MainThread
    public RenderingOptimizer(MeshCollector meshCollector) {
        this.meshCollector = meshCollector;
        int chunksPerLod = Game.getWorld().CHUNKS_PER_LOD, lodCount = Game.getWorld().LOD_COUNT;

        shadowIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, shadowIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) chunksPerLod * INDIRECT_COMMAND_SIZE * 6, GL_DYNAMIC_DRAW);

        opaqueIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, opaqueIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE * 7, GL_DYNAMIC_DRAW);

        transparentIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, transparentIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        glassIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, glassIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        occluderBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occluderBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * AABB_INT_SIZE * Integer.BYTES, GL_DYNAMIC_DRAW);

        occludeeBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occludeeBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * AABB_INT_SIZE * Integer.BYTES, GL_DYNAMIC_DRAW);
    }

    @MainThread
    public void computeVisibility(Player player, Position cameraPosition, Matrix4f projectionViewMatrix) {
        if (cameraPosition == null || projectionViewMatrix == null) return;
        FrustumIntersection frustumIntersection = new FrustumIntersection(Transformation.getFrustumCullingMatrix(player.getCamera(), cameraPosition));

        cameraChunkX = cameraPosition.longX >>> CHUNK_SIZE_BITS;
        cameraChunkY = cameraPosition.longY >>> CHUNK_SIZE_BITS;
        cameraChunkZ = cameraPosition.longZ >>> CHUNK_SIZE_BITS;
        cameraX = cameraPosition.longX;
        cameraY = cameraPosition.longY;
        cameraZ = cameraPosition.longZ;

        int lodCount = Game.getWorld().LOD_COUNT;
        for (int lod = 0; lod < lodCount; lod++) computeLodVisibility(frustumIntersection, lod);
        for (int lod = lodCount - 1; lod >= 0; lod--) removeLodVisibilityOverlap(lod);

        opaqueCommands.clear();
        transparentCommands.clear();
        glassCommands.clear();
        if (OptionSettings.OCCLUSION_CULLING.value() != OcclusionCullingOptions.DISABLED)
            generateIndirectCommandsWithOcclusionCulling(cameraPosition, projectionViewMatrix);
        else generateIndirectCommandsWithoutOcclusionCulling();
    }

    @MainThread
    public long getOpaqueLodStart(int lod) {
        return lodStarts[lod * 3];
    }

    @MainThread
    public int getOpaqueLodDrawCount(int lod) {
        return lodDrawCounts[lod * 3];
    }

    @MainThread
    public long getTransparentLodStart(int lod) {
        return lodStarts[lod * 3 + 1];
    }

    @MainThread
    public int getTransparentLodDrawCount(int lod) {
        return lodDrawCounts[lod * 3 + 1];
    }

    @MainThread
    public long getGlassLodStart(int lod) {
        return lodStarts[lod * 3 + 2];
    }

    @MainThread
    public int getGlassLodDrawCount(int lod) {
        return lodDrawCounts[lod * 3 + 2];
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

    // Shadow mapping interface
    @MainThread
    public void populateOpaqueShadowIndirectBuffer(int shadowLod, float renderTime) {
        Vector3f sunDirection = Transformation.getSunDirection(renderTime);
        int xOffset = sunDirection.x < 0 ? 1 : -1;
        int yOffset = sunDirection.y < 0 ? 1 : -1;
        int zOffset = sunDirection.z < 0 ? 1 : -1;

        opaqueCommands.clear();
        for (int chunkIndex = 0; chunkIndex < Game.getWorld().CHUNKS_PER_LOD; chunkIndex++) {
            OpaqueModel model = meshCollector.getOpaqueModel(chunkIndex, shadowLod);
            if (model == null || model.isEmpty()) continue;

            model.addDataWithoutOcclusionCulling(opaqueCommands,
                    model.chunkX() + xOffset,
                    model.chunkY() + yOffset,
                    model.chunkZ() + zOffset, false);
        }
        shadowDrawCount = opaqueCommands.size() / INDIRECT_COMMAND_INT_SIZE;
        glNamedBufferSubData(shadowIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
    }

    @MainThread
    public void populateGlassShadowIndirectBuffer(int shadowLod) {
        opaqueCommands.clear();
        for (int chunkIndex = 0; chunkIndex < Game.getWorld().CHUNKS_PER_LOD; chunkIndex++) {
            TransparentModel model = meshCollector.getTransparentModel(chunkIndex, shadowLod);
            if (model == null || model.isGlassEmpty()) continue;

            model.addGlassData(opaqueCommands);
        }
        shadowDrawCount = opaqueCommands.size() / INDIRECT_COMMAND_INT_SIZE;
        glNamedBufferSubData(shadowIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
    }

    @MainThread
    public int getShadowIndirectBuffer() {
        return shadowIndirectBuffer;
    }

    @MainThread
    public int getShadowDrawCount() {
        return shadowDrawCount;
    }

    @MainThread
    public void cleanUp() {
        glDeleteBuffers(opaqueIndirectBuffer);
        glDeleteBuffers(transparentIndirectBuffer);
        glDeleteBuffers(glassIndirectBuffer);
        glDeleteBuffers(shadowIndirectBuffer);
        glDeleteBuffers(occluderBuffer);
        glDeleteBuffers(occludeeBuffer);
    }

    @MainThread
    public long[] getVisibilityBits(int lod) {
        return visibilityBits[lod];
    }


    @MainThread
    private void generateIndirectCommandsWithOcclusionCulling(Position cameraPosition, Matrix4f projectionViewMatrix) {
        occludees.clear();
        occluders.clear();
        int lodCount = Game.getWorld().LOD_COUNT;
        for (int lod = 0; lod < lodCount; lod++) generateIndirectCommandsWithOcclusionCulling(lod);
        int occludeeCount = occludees.size() / AABB_INT_SIZE;
        int occluderCount = occluders.size() / AABB_INT_SIZE;

        glNamedBufferSubData(opaqueIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
        glNamedBufferSubData(transparentIndirectBuffer, 0, intoDirectBuffer(transparentCommands));
        glNamedBufferSubData(glassIndirectBuffer, 0, intoDirectBuffer(glassCommands));
        glNamedBufferSubData(occludeeBuffer, 0, intoDirectBuffer(occludees));
        glNamedBufferSubData(occluderBuffer, 0, intoDirectBuffer(occluders));

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        renderOccluders(cameraPosition, projectionViewMatrix, occluderCount);
        renderOccludees(cameraPosition, projectionViewMatrix, occludeeCount);
    }

    @MainThread
    private void generateIndirectCommandsWithoutOcclusionCulling() {
        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) generateIndirectCommandsWithoutOcclusionCulling(lod);

        glNamedBufferSubData(opaqueIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
        glNamedBufferSubData(transparentIndirectBuffer, 0, intoDirectBuffer(transparentCommands));
        glNamedBufferSubData(glassIndirectBuffer, 0, intoDirectBuffer(glassCommands));
    }

    @MainThread
    private void computeLodVisibility(FrustumIntersection frustumIntersection, int lod) {
        lodVisibilityBits = visibilityBits[lod];
        meshCollector.copyPresentBits(lodVisibilityBits, lod);

        int width = Game.getWorld().RENDERED_WORLD_WIDTH;
        long chunkX = (cameraChunkX >> lod) - (width >> 1);
        long chunkY = (cameraChunkY >> lod) - (width >> 1);
        long chunkZ = (cameraChunkZ >> lod) - (width >> 1);
        fillVisibleChunks(frustumIntersection, lod, width, chunkX, chunkY, chunkZ);
    }

    @MainThread
    private void fillVisibleChunks(FrustumIntersection intersection, int lod, int length, long chunkX, long chunkY, long chunkZ) {
        if (length < 1) throw new IllegalArgumentException("Length cannot be %d%n".formatted(length));
        int chunkSizeBits = CHUNK_SIZE_BITS + lod;

        if (length == 1) {
            int chunkIndex = Utils.getChunkIndex(chunkX, chunkY, chunkZ, lod);
            if ((lodVisibilityBits[chunkIndex >> 6] & 1L << chunkIndex) != 0 && !intersection.testAab(
                    (chunkX << chunkSizeBits) - cameraX,
                    (chunkY << chunkSizeBits) - cameraY,
                    (chunkZ << chunkSizeBits) - cameraZ,
                    (chunkX + 1 << chunkSizeBits) - cameraX,
                    (chunkY + 1 << chunkSizeBits) - cameraY,
                    (chunkZ + 1 << chunkSizeBits) - cameraZ)) {
                lodVisibilityBits[chunkIndex >> 6] ^= 1L << chunkIndex;
            }
            return;
        }

        int intersectionType = intersection.intersectAab(
                (chunkX << chunkSizeBits) - cameraX,
                (chunkY << chunkSizeBits) - cameraY,
                (chunkZ << chunkSizeBits) - cameraZ,
                (chunkX + length << chunkSizeBits) - cameraX,
                (chunkY + length << chunkSizeBits) - cameraY,
                (chunkZ + length << chunkSizeBits) - cameraZ);

        if (intersectionType == FrustumIntersection.INTERSECT) {
            length >>= 1;
            fillVisibleChunks(intersection, lod, length, chunkX, chunkY, chunkZ);
            fillVisibleChunks(intersection, lod, length, chunkX, chunkY, chunkZ + length);
            fillVisibleChunks(intersection, lod, length, chunkX, chunkY + length, chunkZ);
            fillVisibleChunks(intersection, lod, length, chunkX, chunkY + length, chunkZ + length);
            fillVisibleChunks(intersection, lod, length, chunkX + length, chunkY, chunkZ);
            fillVisibleChunks(intersection, lod, length, chunkX + length, chunkY, chunkZ + length);
            fillVisibleChunks(intersection, lod, length, chunkX + length, chunkY + length, chunkZ);
            fillVisibleChunks(intersection, lod, length, chunkX + length, chunkY + length, chunkZ + length);
            return;
        } else if (intersectionType == FrustumIntersection.INSIDE) return;

        int widthMask = Game.getWorld().RENDERED_WORLD_WIDTH_MASK;
        for (long x = chunkX; x < chunkX + length; x++)
            for (long z = chunkZ; z < chunkZ + length; z++) {
                int chunkIndex = Utils.getChunkIndex(x, chunkY, z, lod);
                lodVisibilityBits[chunkIndex >> 6] &= getMask(length, chunkIndex, widthMask);
            }
    }

    @MainThread
    private void removeLodVisibilityOverlap(int lod) {
        long[] lodVisibilityBits = visibilityBits[lod];

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD_BITS; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                OpaqueModel opaqueModel = meshCollector.getOpaqueModel(chunkIndex, lod);

                long lodModelX = opaqueModel.chunkX();
                long lodModelY = opaqueModel.chunkY();
                long lodModelZ = opaqueModel.chunkZ();

                if (lod == 0 || modelFarEnoughAway(lodModelX, lodModelY, lodModelZ, lod)) continue;

                long nextLodX = lodModelX << 1;
                long nextLodY = lodModelY << 1;
                long nextLodZ = lodModelZ << 1;
                if (modelCubePresent(nextLodX, nextLodY, nextLodZ, lod - 1)) lodVisibilityBits[bitsIndex] &= ~(1L << chunkIndex);
                else clearModelCubeVisibility(nextLodX, nextLodY, nextLodZ, lod - 1);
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
    private boolean isLodBorderChunk(long chunkX, long chunkY, long chunkZ, int lod) {
        if (lod == 0) return false;
        long distanceX = Utils.getWrappedChunkCoordinate(chunkX, cameraChunkX >> lod, lod) - (cameraChunkX >> lod);
        long distanceY = Utils.getWrappedChunkCoordinate(chunkY, cameraChunkY >> lod, lod) - (cameraChunkY >> lod);
        long distanceZ = Utils.getWrappedChunkCoordinate(chunkZ, cameraChunkZ >> lod, lod) - (cameraChunkZ >> lod);

        int index = Utils.getChunkIndex(chunkX + (distanceX > 0 ? -1 : 1), chunkY, chunkZ, lod);
        if ((visibilityBits[lod][index >> 6] & 1L << index) == 0) return true;

        index = Utils.getChunkIndex(chunkX, chunkY, chunkZ + (distanceZ > 0 ? -1 : 1), lod);
        if ((visibilityBits[lod][index >> 6] & 1L << index) == 0) return true;

        index = Utils.getChunkIndex(chunkX, chunkY + (distanceY > 0 ? -1 : 1), chunkZ, lod);
        return (visibilityBits[lod][index >> 6] & 1L << index) == 0;
    }

    @MainThread
    private void clearModelCubeVisibility(long lodModelX, long lodModelY, long lodModelZ, int lod) {
        long[] lodVisibilityBits = visibilityBits[lod];
        int chunkIndex;
        chunkIndex = Utils.getChunkIndex(lodModelX, lodModelY, lodModelZ, lod);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
        chunkIndex = Utils.getChunkIndex(lodModelX, lodModelY, lodModelZ + 1, lod);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
        chunkIndex = Utils.getChunkIndex(lodModelX + 1, lodModelY, lodModelZ, lod);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
        chunkIndex = Utils.getChunkIndex(lodModelX + 1, lodModelY, lodModelZ + 1, lod);
        lodVisibilityBits[chunkIndex >> 6] &= ~(3L << chunkIndex);
    }

    @MainThread
    private void generateIndirectCommandsWithOcclusionCulling(int lod) {
        int drawCount = 0;
        lodStarts[lod * 3 + 0] = (long) opaqueCommands.size() * INDIRECT_COMMAND_INT_SIZE;
        lodStarts[lod * 3 + 1] = (long) transparentCommands.size() * INDIRECT_COMMAND_INT_SIZE;
        lodStarts[lod * 3 + 2] = (long) glassCommands.size() * INDIRECT_COMMAND_INT_SIZE;

        long[] lodVisibilityBits = visibilityBits[lod];
        long lodCameraChunkX = cameraChunkX >> lod;
        long lodCameraChunkY = cameraChunkY >> lod;
        long lodCameraChunkZ = cameraChunkZ >> lod;

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD_BITS; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                OpaqueModel opaqueModel = meshCollector.getOpaqueModel(chunkIndex, lod);
                TransparentModel transparentModel = meshCollector.getTransparentModel(chunkIndex, lod);
                if (opaqueModel.isEmpty() && transparentModel.isEmpty()) continue;
                AABB occludee = meshCollector.getOccludee(chunkIndex, lod);
                AABB occluder = meshCollector.getOccluder(chunkIndex, lod);

                drawCount++;
                boolean isBorderChunk = isLodBorderChunk(opaqueModel.chunkX(), opaqueModel.chunkY(), opaqueModel.chunkZ(), lod);
                opaqueModel.addDataWithOcclusionCulling(opaqueCommands, lodCameraChunkX, lodCameraChunkY, lodCameraChunkZ, isBorderChunk);
                transparentModel.addDataWithOcclusionCulling(transparentCommands, glassCommands);
                if (!opaqueModel.isEmpty() && !meshCollector.isIsolated(opaqueModel.chunkX(), opaqueModel.chunkY(), opaqueModel.chunkZ(), lod))
                    occluder.addData(occluders, (int) opaqueModel.totalX(), (int) opaqueModel.totalY(), (int) opaqueModel.totalZ(), lod);
                occludee.addData(occludees, (int) opaqueModel.totalX(), (int) opaqueModel.totalY(), (int) opaqueModel.totalZ(), lod);

                if (Utils.chunkDistance(lodCameraChunkX, lodCameraChunkY, lodCameraChunkZ, opaqueModel.chunkX(), opaqueModel.chunkY(), opaqueModel.chunkZ(), lod) <= 1) {
                    opaqueCommands.set(opaqueCommands.size() - 3, 1);
                    opaqueCommands.set(opaqueCommands.size() - 7, 1);
                    opaqueCommands.set(opaqueCommands.size() - 11, 1);
                    opaqueCommands.set(opaqueCommands.size() - 15, 1);
                    opaqueCommands.set(opaqueCommands.size() - 19, 1);
                    opaqueCommands.set(opaqueCommands.size() - 23, 1);
                    opaqueCommands.set(opaqueCommands.size() - 27, 1);
                    transparentCommands.set(transparentCommands.size() - 3, 1);
                    glassCommands.set(glassCommands.size() - 3, 1);
                }
            }
        }
        lodDrawCounts[lod * 3 + 0] = drawCount * 7;
        lodDrawCounts[lod * 3 + 1] = drawCount;
        lodDrawCounts[lod * 3 + 2] = drawCount;
    }

    @MainThread
    private void generateIndirectCommandsWithoutOcclusionCulling(int lod) {
        int oldOpaqueDrawCount = opaqueCommands.size() / INDIRECT_COMMAND_INT_SIZE;
        int oldTransparentDrawCount = transparentCommands.size() / INDIRECT_COMMAND_INT_SIZE;
        int oldGlassDrawCount = glassCommands.size() / INDIRECT_COMMAND_INT_SIZE;
        lodStarts[lod * 3 + 0] = (long) opaqueCommands.size() * INDIRECT_COMMAND_INT_SIZE;
        lodStarts[lod * 3 + 1] = (long) transparentCommands.size() * INDIRECT_COMMAND_INT_SIZE;
        lodStarts[lod * 3 + 2] = (long) glassCommands.size() * INDIRECT_COMMAND_INT_SIZE;

        long[] lodVisibilityBits = visibilityBits[lod];
        long lodCameraChunkX = cameraChunkX >> lod;
        long lodCameraChunkY = cameraChunkY >> lod;
        long lodCameraChunkZ = cameraChunkZ >> lod;

        for (int bitsIndex = 0; bitsIndex < LONGS_PER_LOD_BITS; bitsIndex++) {
            long visibilityBits = lodVisibilityBits[bitsIndex];
            for (int startIndex = bitsIndex << 6, chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits),
                 end = startIndex + Long.SIZE; chunkIndex < end;
                 chunkIndex = startIndex + Long.numberOfTrailingZeros(visibilityBits ^= 1L << chunkIndex)) {

                OpaqueModel opaqueModel = meshCollector.getOpaqueModel(chunkIndex, lod);
                TransparentModel transparentModel = meshCollector.getTransparentModel(chunkIndex, lod);

                boolean isBorderChunk = isLodBorderChunk(opaqueModel.chunkX(), opaqueModel.chunkY(), opaqueModel.chunkZ(), lod);
                opaqueModel.addDataWithoutOcclusionCulling(opaqueCommands, lodCameraChunkX, lodCameraChunkY, lodCameraChunkZ, isBorderChunk);
                transparentModel.addDataWithoutOcclusionCulling(transparentCommands, glassCommands);
            }
        }
        lodDrawCounts[lod * 3 + 0] = opaqueCommands.size() / INDIRECT_COMMAND_INT_SIZE - oldOpaqueDrawCount;
        lodDrawCounts[lod * 3 + 1] = transparentCommands.size() / INDIRECT_COMMAND_INT_SIZE - oldTransparentDrawCount;
        lodDrawCounts[lod * 3 + 2] = glassCommands.size() / INDIRECT_COMMAND_INT_SIZE - oldGlassDrawCount;
    }

    @MainThread
    private void renderOccluders(Position cameraPosition, Matrix4f projectionViewMatrix, int occluderCount) {
        Shader shader = AssetManager.get(Shaders.AABB);
        shader.bind();
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("iCameraPosition",
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);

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

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, occluderBuffer);
        glDrawArraysInstanced(GL_TRIANGLES, 0, 36, occluderCount);
    }

    @MainThread
    private void renderOccludees(Position cameraPosition, Matrix4f projectionViewMatrix, int occludeeCount) {
        Shader shader = AssetManager.get(Shaders.OCCLUSION_CULLING);
        shader.bind();
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("iCameraPosition",
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);

        glCullFace(GL_BACK);
        glDepthFunc(GL_GEQUAL);
        glDepthMask(false);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, occludeeBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, glassIndirectBuffer);

        glDrawArraysInstanced(GL_TRIANGLES, 0, 36, occludeeCount);

        glDepthMask(true);
        glColorMask(true, true, true, true);
        glDisable(GL_BLEND);
    }

    @MainThread
    private IntBuffer intoDirectBuffer(IntArrayList list) {
        if (directBuffer.capacity() < list.size())
            directBuffer = BufferUtils.createIntBuffer(Math.max(directBuffer.capacity() * 2, list.size()));
        return directBuffer.clear().put(list.getData(), 0, list.size()).limit(list.size()).flip();
    }


    private static long getMask(int length, int chunkIndex, int widthMask) {
        long columnMask = -1L >>> (Long.SIZE - widthMask - 1);
        long setBits = (1L << length) - 1;
        int rotation = chunkIndex & widthMask;
        long rotated = ((setBits << rotation) | (setBits >>> (widthMask + 1 - rotation))) & columnMask;
        return ~(rotated << (chunkIndex & ~widthMask));
    }


    private long[] lodVisibilityBits;
    private final MeshCollector meshCollector;
    private long cameraChunkX, cameraChunkY, cameraChunkZ;
    private long cameraX, cameraY, cameraZ;

    private final int opaqueIndirectBuffer, transparentIndirectBuffer, glassIndirectBuffer, shadowIndirectBuffer;
    private final int occluderBuffer, occludeeBuffer;

    private final int LONGS_PER_LOD_BITS = Game.getWorld().CHUNKS_PER_LOD / Long.SIZE;

    private final long[][] visibilityBits = new long[Game.getWorld().LOD_COUNT][LONGS_PER_LOD_BITS];
    private final long[] lodStarts = new long[Game.getWorld().LOD_COUNT * 3];
    private final int[] lodDrawCounts = new int[Game.getWorld().LOD_COUNT * 3];
    private int shadowDrawCount;

    private final IntArrayList opaqueCommands = new IntArrayList(INDIRECT_COMMAND_SIZE * 256);
    private final IntArrayList transparentCommands = new IntArrayList(INDIRECT_COMMAND_SIZE * 128);
    private final IntArrayList glassCommands = new IntArrayList(INDIRECT_COMMAND_SIZE * 128);
    private final IntArrayList occludees = new IntArrayList(AABB_INT_SIZE * 256);
    private final IntArrayList occluders = new IntArrayList(AABB_INT_SIZE * 256);
    private IntBuffer directBuffer = BufferUtils.createIntBuffer(INDIRECT_COMMAND_SIZE * 256);

    private static final int AABB_INT_SIZE = 4;
    private static final int INDIRECT_COMMAND_INT_SIZE = INDIRECT_COMMAND_SIZE / Integer.BYTES;

    public enum OcclusionCullingOptions implements Option, Translatable {
        DISABLED, NORMAL, AGGRESSIVE;

        @Override
        public String translationFileName() {
            return "occlusionCullingModes";
        }
    }
}
