package game.player.rendering;

import core.assets.AssetManager;
import core.assets.CoreVertexArrays;
import core.language.Translatable;
import core.rendering_api.shaders.Shader;
import core.settings.optionSettings.Option;
import core.utils.MainThread;

import game.assets.Shaders;
import game.player.Player;
import game.server.Game;
import game.server.materials_data.MaterialsData;
import game.settings.OptionSettings;
import game.utils.Position;
import game.utils.Transformation;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class RenderingOptimizer {

    public static final int INDIRECT_COMMAND_SIZE = 16;
    public static final int INDIRECT_COMMAND_INT_SIZE = INDIRECT_COMMAND_SIZE / Integer.BYTES;
    public static final int AABB_INT_SIZE = 4;
    public static final int AABB_SIZE = AABB_INT_SIZE * Integer.BYTES;

    @MainThread
    public RenderingOptimizer() {
        int chunksPerLod = Game.getWorld().CHUNKS_PER_LOD, lodCount = Game.getWorld().LOD_COUNT;

        // Opaque geometry buffers
        opaqueIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, opaqueIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE * 7, GL_DYNAMIC_DRAW);

        compactOpaqueIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, compactOpaqueIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE * 7, GL_DYNAMIC_DRAW);

        opaqueAtomicCounterBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, opaqueAtomicCounterBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * Integer.BYTES, GL_DYNAMIC_DRAW);

        // Transparent geometry buffers
        transparentIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, transparentIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        compactTransparentIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, compactTransparentIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        transparentAtomicCounterBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, transparentAtomicCounterBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * Integer.BYTES, GL_DYNAMIC_DRAW);

        // Glass geometry buffers
        glassIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, glassIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        compactGlassIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, compactGlassIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) lodCount * chunksPerLod * INDIRECT_COMMAND_SIZE, GL_DYNAMIC_DRAW);

        glassAtomicCounterBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, glassAtomicCounterBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * Integer.BYTES, GL_DYNAMIC_DRAW);

        // Other buffers
        occluderBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occluderBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * AABB_INT_SIZE * Integer.BYTES, GL_DYNAMIC_DRAW);

        occludeeBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occludeeBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * AABB_INT_SIZE * Integer.BYTES, GL_DYNAMIC_DRAW);

        occlusionVisibilityBuffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, occlusionVisibilityBuffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) lodCount * chunksPerLod * Integer.BYTES, GL_DYNAMIC_DRAW);

        shadowIndirectBuffer = glGenBuffers();
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, shadowIndirectBuffer);
        glBufferData(GL_DRAW_INDIRECT_BUFFER, (long) chunksPerLod * INDIRECT_COMMAND_SIZE * 6, GL_DYNAMIC_DRAW);
        resetCommandsAndAABBs();
    }

    @MainThread
    public void computeVisibility(Player player, Position cameraPosition, Matrix4f projectionViewMatrix) {
        if (cameraPosition == null || projectionViewMatrix == null) return;
        FrustumIntersection frustumIntersection = new FrustumIntersection(Transformation.getFrustumCullingMatrix(player.getCamera(), cameraPosition));

        if (OptionSettings.OCCLUSION_CULLING.value() == OcclusionCullingOptions.DISABLED)
            computeCullingNoOcclusionCulling(cameraPosition, frustumIntersection);
        else
            computeCullingWithOcclusionCulling(cameraPosition, projectionViewMatrix);
        removeVisibilityOverlap();

        compactCommandBuffer(opaqueIndirectBuffer, compactOpaqueIndirectBuffer, opaqueAtomicCounterBuffer,
                0, Game.getWorld().LOD_COUNT * LONGS_PER_LOD * 7, Game.getWorld().CHUNKS_PER_LOD * 7);
        compactCommandBuffer(transparentIndirectBuffer, compactTransparentIndirectBuffer, transparentAtomicCounterBuffer,
                0, Game.getWorld().LOD_COUNT * LONGS_PER_LOD, Game.getWorld().CHUNKS_PER_LOD);
        compactCommandBuffer(glassIndirectBuffer, compactGlassIndirectBuffer, glassAtomicCounterBuffer,
                0, Game.getWorld().LOD_COUNT * LONGS_PER_LOD, Game.getWorld().CHUNKS_PER_LOD);
        glMemoryBarrier(GL_COMMAND_BARRIER_BIT);
    }

    @MainThread
    public void setCommandsAndAABBs(OpaqueModel opaqueModel, TransparentModel transparentModel, AABB occluder, AABB occludee) {
        int lod = opaqueModel.LOD();
        long chunkX = opaqueModel.chunkX(), chunkY = opaqueModel.chunkY(), chunkZ = opaqueModel.chunkZ();

        glNamedBufferSubData(opaqueIndirectBuffer, offset(lod, INDIRECT_COMMAND_SIZE * 7, chunkX, chunkY, chunkZ), opaqueModel.getCommands());
        glNamedBufferSubData(transparentIndirectBuffer, offset(lod, INDIRECT_COMMAND_SIZE, chunkX, chunkY, chunkZ), transparentModel.getTransparentCommand());
        glNamedBufferSubData(glassIndirectBuffer, offset(lod, INDIRECT_COMMAND_SIZE, chunkX, chunkY, chunkZ), transparentModel.getGlassCommand());
        glNamedBufferSubData(occluderBuffer, offset(lod, AABB_SIZE, chunkX, chunkY, chunkZ), occluder.getData((int) opaqueModel.totalX(), (int) opaqueModel.totalY(), (int) opaqueModel.totalZ(), lod));
        glNamedBufferSubData(occludeeBuffer, offset(lod, AABB_SIZE, chunkX, chunkY, chunkZ), occludee.getData((int) opaqueModel.totalX(), (int) opaqueModel.totalY(), (int) opaqueModel.totalZ(), lod));
    }

    @MainThread
    public void resetCommandsAndAABBs(long chunkX, long chunkY, long chunkZ, int lod) {
        glNamedBufferSubData(opaqueIndirectBuffer, offset(lod, INDIRECT_COMMAND_SIZE * 7, chunkX, chunkY, chunkZ), new int[INDIRECT_COMMAND_INT_SIZE * 7]);
        glNamedBufferSubData(transparentIndirectBuffer, offset(lod, INDIRECT_COMMAND_SIZE, chunkX, chunkY, chunkZ), new int[INDIRECT_COMMAND_INT_SIZE]);
        glNamedBufferSubData(glassIndirectBuffer, offset(lod, INDIRECT_COMMAND_SIZE, chunkX, chunkY, chunkZ), new int[INDIRECT_COMMAND_INT_SIZE]);
        glNamedBufferSubData(occluderBuffer, offset(lod, AABB_SIZE, chunkX, chunkY, chunkZ), new int[AABB_INT_SIZE]);
        glNamedBufferSubData(occludeeBuffer, offset(lod, AABB_SIZE, chunkX, chunkY, chunkZ), new int[AABB_INT_SIZE]);
    }

    @MainThread
    public void resetCommandsAndAABBs() {
        glClearNamedBufferData(opaqueIndirectBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glClearNamedBufferData(transparentIndirectBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glClearNamedBufferData(glassIndirectBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glClearNamedBufferData(occluderBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glClearNamedBufferData(occludeeBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
    }

    @MainThread
    public int getOpaqueIndirectBuffer() {
        return compactOpaqueIndirectBuffer;
    }

    @MainThread
    public int getOpaqueCounterBuffer() {
        return opaqueAtomicCounterBuffer;
    }

    @MainThread
    public int getTransparentIndirectBuffer() {
        return compactTransparentIndirectBuffer;
    }

    @MainThread
    public int getTransparentCounterBuffer() {
        return transparentAtomicCounterBuffer;
    }

    @MainThread
    public int getGlassIndirectBuffer() {
        return compactGlassIndirectBuffer;
    }

    @MainThread
    public int getGlassCountBuffer() {
        return glassAtomicCounterBuffer;
    }

    // Shadow mapping interface
    @MainThread
    public void populateOpaqueShadowIndirectBuffer(int shadowLod, float renderTime) {
        Vector3f sunDirection = Transformation.getSunDirection(renderTime);
        int xOffset = sunDirection.x < 0 ? 1 : -1;
        int yOffset = sunDirection.y < 0 ? 1 : -1;
        int zOffset = sunDirection.z < 0 ? 1 : -1;

//        opaqueCommands.clear();
//        for (int chunkIndex = 0; chunkIndex < Game.getWorld().CHUNKS_PER_LOD; chunkIndex++) {
//            OpaqueModel model = meshCollector.getOpaqueModel(chunkIndex, shadowLod);
//            if (model == null || model.isEmpty()) continue;
//
//            model.addDataWithoutOcclusionCulling(opaqueCommands, model.chunkX() + xOffset, model.chunkY() + yOffset, model.chunkZ() + zOffset, false);
//        }
//        shadowDrawCount = opaqueCommands.size() / INDIRECT_COMMAND_INT_SIZE;
//        glNamedBufferSubData(shadowIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
    }

    @MainThread
    public void populateGlassShadowIndirectBuffer(int shadowLod) {
//        opaqueCommands.clear();
//        for (int chunkIndex = 0; chunkIndex < Game.getWorld().CHUNKS_PER_LOD; chunkIndex++) {
//            TransparentModel model = meshCollector.getTransparentModel(chunkIndex, shadowLod);
//            if (model == null || model.isGlassEmpty()) continue;
//
//            model.addGlassData(opaqueCommands);
//        }
//        shadowDrawCount = opaqueCommands.size() / INDIRECT_COMMAND_INT_SIZE;
//        glNamedBufferSubData(shadowIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
    }

    @MainThread
    public int getShadowIndirectBuffer() {
        return shadowIndirectBuffer;
    }

    @MainThread
    public int getShadowDrawCount() {
        return 0;
    }

    @MainThread
    public void cleanUp() {
        glDeleteBuffers(new int[]{
                opaqueIndirectBuffer, compactOpaqueIndirectBuffer, opaqueAtomicCounterBuffer,
                transparentIndirectBuffer, compactTransparentIndirectBuffer, transparentAtomicCounterBuffer,
                glassIndirectBuffer, compactGlassIndirectBuffer, glassAtomicCounterBuffer,
                shadowIndirectBuffer,
                occluderBuffer, occludeeBuffer, occlusionVisibilityBuffer
        });
    }

    @MainThread
    public long[] getVisibilityBits(int lod) {
        return visibilityBits[lod];
    }

    @MainThread
    private void computeCullingNoOcclusionCulling(Position cameraPosition, FrustumIntersection frustumIntersection) {
        Shader shader = AssetManager.get(Shaders.CULLING);
        shader.bind();
        shader.setUniform("cameraChunkPosition", cameraPosition.getChunkCoordinate());
        shader.setUniform("iCameraPosition", cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        frustumIntersection.setUniforms(shader);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, glassIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, occludeeBuffer);

        glDispatchCompute(Game.getWorld().LOD_COUNT * LONGS_PER_LOD, 1, 1);
    }

    @MainThread
    private void computeCullingWithOcclusionCulling(Position cameraPosition, Matrix4f projectionViewMatrix) {

        glClearNamedBufferData(occlusionVisibilityBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[]{0});
        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());

        renderOccluders(cameraPosition, projectionViewMatrix);
        renderOccludees(cameraPosition, projectionViewMatrix);
    }

    @MainThread
    private void removeVisibilityOverlap() {
        Shader shader = AssetManager.get(Shaders.REMOVE_VISIBILITY_OVERLAP);
        shader.bind();
        shader.setUniform("chunksPerLOD", Game.getWorld().CHUNKS_PER_LOD);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, glassIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 3, occludeeBuffer);

        glDispatchCompute((Game.getWorld().LOD_COUNT - 1) * LONGS_PER_LOD / 8, 1, 1);
    }

    @MainThread
    private void compactCommandBuffer(int commandBuffer, int compactCommandBuffer, int counterBuffer, int startIndex, int count, int commandsPerLOD) {
        glNamedBufferSubData(counterBuffer, 0, new int[Game.getWorld().LOD_COUNT]);

        Shader shader = AssetManager.get(Shaders.COMPACT_COMMAND_BUFFERS);
        shader.bind();
        shader.setUniform("startIndex", startIndex);
        shader.setUniform("commandsPerLOD", commandsPerLOD);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, commandBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, compactCommandBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, counterBuffer);
        glDispatchCompute(count, 1, 1);
    }

    @MainThread
    private void renderOccluders(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.AABB);
        shader.bind();
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("iCameraPosition", cameraPosition.longX & ~CHUNK_SIZE_MASK, cameraPosition.longY & ~CHUNK_SIZE_MASK, cameraPosition.longZ & ~CHUNK_SIZE_MASK);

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
        glDrawArrays(GL_TRIANGLES, 0, 36 * Game.getWorld().LOD_COUNT * Game.getWorld().CHUNKS_PER_LOD);
    }

    @MainThread
    private void renderOccludees(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.OCCLUSION_CULLING);
        shader.bind();
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("iCameraPosition", cameraPosition.longX & ~CHUNK_SIZE_MASK, cameraPosition.longY & ~CHUNK_SIZE_MASK, cameraPosition.longZ & ~CHUNK_SIZE_MASK);

        glCullFace(GL_BACK);
        glDepthFunc(GL_GEQUAL);
        glDepthMask(false);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, occludeeBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, occlusionVisibilityBuffer);

        glDrawArrays(GL_TRIANGLES, 0, 36 * Game.getWorld().LOD_COUNT * Game.getWorld().CHUNKS_PER_LOD);

        glDepthMask(true);
        glColorMask(true, true, true, true);
        glDisable(GL_BLEND);
    }

    private static long offset(int lod, int objectSize, long chunkX, long chunkY, long chunkZ) {
        int mask = Game.getWorld().RENDERED_WORLD_WIDTH_MASK;
        int chunkIndex = MaterialsData.getUncompressedIndex((int) chunkX & mask, (int) chunkY & mask, (int) chunkZ & mask);
        return objectSize * ((long) lod * Game.getWorld().CHUNKS_PER_LOD + chunkIndex);
    }

    private final int opaqueIndirectBuffer, compactOpaqueIndirectBuffer, opaqueAtomicCounterBuffer;
    private final int transparentIndirectBuffer, compactTransparentIndirectBuffer, transparentAtomicCounterBuffer;
    private final int glassIndirectBuffer, compactGlassIndirectBuffer, glassAtomicCounterBuffer;
    private final int shadowIndirectBuffer;
    private final int occluderBuffer, occludeeBuffer, occlusionVisibilityBuffer;

    private final int LONGS_PER_LOD = Game.getWorld().CHUNKS_PER_LOD / Long.SIZE;

    private final long[][] visibilityBits = new long[Game.getWorld().LOD_COUNT][LONGS_PER_LOD];

    public enum OcclusionCullingOptions implements Option, Translatable {
        DISABLED, NORMAL, AGGRESSIVE;

        @Override
        public String translationFileName() {
            return "occlusionCullingModes";
        }
    }

    private static class FrustumIntersection {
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
