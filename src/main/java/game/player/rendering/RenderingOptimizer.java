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
import game.settings.OptionSettings;
import game.utils.Position;
import game.utils.Transformation;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import java.nio.IntBuffer;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class RenderingOptimizer {

    public static final int INDIRECT_COMMAND_SIZE = 16;
    public static final int INDIRECT_COMMAND_INT_SIZE = INDIRECT_COMMAND_SIZE / Integer.BYTES;
    public static final int AABB_INT_SIZE = 4;
    public static final int AABB_SIZE = AABB_INT_SIZE * Integer.BYTES;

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

        resetCommandsAndAABBs();
    }

    @MainThread
    public void computeVisibility(Player player, Position cameraPosition, Matrix4f projectionViewMatrix) {
        if (cameraPosition == null || projectionViewMatrix == null) return;
//        FrustumIntersection frustumIntersection = new FrustumIntersection(Transformation.getFrustumCullingMatrix(player.getCamera(), cameraPosition));

        setInstanceCountTo1(-1);
        if (OptionSettings.OCCLUSION_CULLING.value() != OcclusionCullingOptions.DISABLED) {
            glNamedBufferSubData(opaqueIndirectBuffer, 0, intoDirectBuffer(opaqueCommands));
            glNamedBufferSubData(transparentIndirectBuffer, 0, intoDirectBuffer(transparentCommands));
            glNamedBufferSubData(glassIndirectBuffer, 0, intoDirectBuffer(glassCommands));
            glNamedBufferSubData(occludeeBuffer, 0, intoDirectBuffer(occludees));
            glNamedBufferSubData(occluderBuffer, 0, intoDirectBuffer(occluders));

            glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
            renderOccluders(cameraPosition, projectionViewMatrix);
            renderOccludees(cameraPosition, projectionViewMatrix);
        }
//        computeFrustumCulling(cameraPosition, frustumIntersection);
    }

    @MainThread
    public void setCommandsAndAABBs(OpaqueModel opaqueModel, TransparentModel transparentModel, AABB occluder, AABB occludee, int chunkIndex, int lod) {
        glNamedBufferSubData(opaqueIndirectBuffer, offset(chunkIndex, lod, INDIRECT_COMMAND_SIZE * 7), opaqueModel.getCommands());
        glNamedBufferSubData(transparentIndirectBuffer, offset(chunkIndex, lod, INDIRECT_COMMAND_SIZE), transparentModel.getTransparentCommand());
        glNamedBufferSubData(glassIndirectBuffer, offset(chunkIndex, lod, INDIRECT_COMMAND_SIZE), transparentModel.getGlassCommand());
        glNamedBufferSubData(occluderBuffer, offset(chunkIndex, lod, AABB_SIZE), occluder.getData((int) opaqueModel.totalX(), (int) opaqueModel.totalY(), (int) opaqueModel.totalZ(), lod));
        glNamedBufferSubData(occludeeBuffer, offset(chunkIndex, lod, AABB_SIZE), occludee.getData((int) opaqueModel.totalX(), (int) opaqueModel.totalY(), (int) opaqueModel.totalZ(), lod));
    }

    @MainThread
    public void resetCommandsAndAABBs(int chunkIndex, int lod) {
        glNamedBufferSubData(opaqueIndirectBuffer, offset(chunkIndex, lod, INDIRECT_COMMAND_SIZE * 7), new int[INDIRECT_COMMAND_INT_SIZE * 7]);
        glNamedBufferSubData(transparentIndirectBuffer, offset(chunkIndex, lod, INDIRECT_COMMAND_SIZE), new int[INDIRECT_COMMAND_INT_SIZE]);
        glNamedBufferSubData(glassIndirectBuffer, offset(chunkIndex, lod, INDIRECT_COMMAND_SIZE), new int[INDIRECT_COMMAND_INT_SIZE]);
        glNamedBufferSubData(occluderBuffer, offset(chunkIndex, lod, AABB_SIZE), new int[AABB_INT_SIZE]);
        glNamedBufferSubData(occludeeBuffer, offset(chunkIndex, lod, AABB_SIZE), new int[AABB_INT_SIZE]);
    }

    @MainThread
    public void resetCommandsAndAABBs() {
        glClearNamedBufferData(opaqueIndirectBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[1]);
        glClearNamedBufferData(transparentIndirectBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[1]);
        glClearNamedBufferData(glassIndirectBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[1]);
        glClearNamedBufferData(occluderBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[1]);
        glClearNamedBufferData(occludeeBuffer, GL_R32I, GL_RED_INTEGER, GL_INT, new int[1]);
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
    private void setInstanceCountTo1(int lod) {
        int startIndex = lod == -1 ? 0 : lod * LONGS_PER_LOD_BITS;
        int count = lod == -1 ? Game.getWorld().LOD_COUNT * LONGS_PER_LOD_BITS : LONGS_PER_LOD_BITS;

        Shader shader = AssetManager.get(Shaders.SET_INSTANCE_COUNT);
        shader.bind();
        shader.setUniform("startIndex", startIndex);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, opaqueIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, transparentIndirectBuffer);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 2, glassIndirectBuffer);

        glDispatchCompute(count, 1, 1);
    }

//    @MainThread
//    public void computeFrustumCulling(Position cameraPosition, FrustumIntersection frustumIntersection) {
//        Shader shader = AssetManager.get(Shaders.CULLING);
//        shader.bind();
//
//    }

    @MainThread
    private void renderOccluders(Position cameraPosition, Matrix4f projectionViewMatrix) {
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
        glDrawArraysInstanced(GL_TRIANGLES, 0, 36, Game.getWorld().LOD_COUNT * Game.getWorld().CHUNKS_PER_LOD);
    }

    @MainThread
    private void renderOccludees(Position cameraPosition, Matrix4f projectionViewMatrix) {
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

        glDrawArraysInstanced(GL_TRIANGLES, 0, 36, Game.getWorld().LOD_COUNT * Game.getWorld().CHUNKS_PER_LOD);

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

    private static long offset(int chunkIndex, int lod, int objectSize) {
        return objectSize * ((long) lod * Game.getWorld().CHUNKS_PER_LOD + chunkIndex);
    }


    private final MeshCollector meshCollector;

    private final int opaqueIndirectBuffer, transparentIndirectBuffer, glassIndirectBuffer, shadowIndirectBuffer;
    private final int occluderBuffer, occludeeBuffer;

    private final int LONGS_PER_LOD_BITS = Game.getWorld().CHUNKS_PER_LOD / Long.SIZE;

    private final long[][] visibilityBits = new long[Game.getWorld().LOD_COUNT][LONGS_PER_LOD_BITS];
    private int shadowDrawCount;

    private final IntArrayList opaqueCommands = new IntArrayList(INDIRECT_COMMAND_SIZE * 256);
    private final IntArrayList transparentCommands = new IntArrayList(INDIRECT_COMMAND_SIZE * 128);
    private final IntArrayList glassCommands = new IntArrayList(INDIRECT_COMMAND_SIZE * 128);
    private final IntArrayList occludees = new IntArrayList(AABB_INT_SIZE * 256);
    private final IntArrayList occluders = new IntArrayList(AABB_INT_SIZE * 256);
    private IntBuffer directBuffer = BufferUtils.createIntBuffer(INDIRECT_COMMAND_SIZE * 256);

    public enum OcclusionCullingOptions implements Option, Translatable {
        DISABLED, NORMAL, AGGRESSIVE;

        @Override
        public String translationFileName() {
            return "occlusionCullingModes";
        }
    }
}
