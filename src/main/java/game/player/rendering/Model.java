package game.player.rendering;

import core.utils.IntArrayList;
import core.utils.Vector3l;

import game.utils.Utils;

import org.joml.Vector3f;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public record Model(long totalX, long totalY, long totalZ, int lod, int bufferOrStart, boolean isBuffer,
                    int[] vertexCounts, int[] toRenderVertexCounts, int[] indices) {

    public static final int SECTION_COUNT = 9;

    public Model(Vector3l position, int[] vertexCounts, int bufferOrStart, int lod, boolean isBuffer) {
        this(position.x << lod, position.y << lod, position.z << lod,
                lod, bufferOrStart, isBuffer, vertexCounts, new int[SECTION_COUNT],
                getIndices(vertexCounts, bufferOrStart, isBuffer));
    }

    public void addDataWithOcclusionCulling(IntArrayList opaqueCommands, IntArrayList transparentCommands, IntArrayList glassCommands,
                                            long cameraChunkX, long cameraChunkY, long cameraChunkZ, boolean isLodBorderChunk) {
        long modelChunkX = chunkX();
        long modelChunkY = chunkY();
        long modelChunkZ = chunkZ();
        boolean notNull = !isEmpty();

        addData(opaqueCommands, notNull && isVisibleGE(cameraChunkZ, modelChunkZ), NORTH);
        addData(opaqueCommands, notNull && isVisibleGE(cameraChunkY, modelChunkY), TOP);
        addData(opaqueCommands, notNull && isVisibleGE(cameraChunkX, modelChunkX), WEST);
        addData(opaqueCommands, notNull && isVisibleLE(cameraChunkZ, modelChunkZ), SOUTH);
        addData(opaqueCommands, notNull && isVisibleLE(cameraChunkY, modelChunkY), BOTTOM);
        addData(opaqueCommands, notNull && isVisibleLE(cameraChunkX, modelChunkX), EAST);
        addData(opaqueCommands, notNull && isLodBorderChunk, SIDES_INDEX);

        addData(transparentCommands, notNull, TRANSPARENT_INDEX);
        addData(glassCommands, notNull, GLASS_INDEX);
    }

    public void addDataWithoutOcclusionCulling(IntArrayList opaqueCommands, IntArrayList transparentCommands, IntArrayList glassCommands,
                                               long cameraChunkX, long cameraChunkY, long cameraChunkZ, boolean isLodBorderChunk) {
        if (isEmpty()) return;
        long modelChunkX = chunkX();
        long modelChunkY = chunkY();
        long modelChunkZ = chunkZ();

        if (isVisibleGE(cameraChunkZ, modelChunkZ)) addData(opaqueCommands, NORTH);
        if (isVisibleGE(cameraChunkY, modelChunkY)) addData(opaqueCommands, TOP);
        if (isVisibleGE(cameraChunkX, modelChunkX)) addData(opaqueCommands, WEST);
        if (isVisibleLE(cameraChunkZ, modelChunkZ)) addData(opaqueCommands, SOUTH);
        if (isVisibleLE(cameraChunkY, modelChunkY)) addData(opaqueCommands, BOTTOM);
        if (isVisibleLE(cameraChunkX, modelChunkX)) addData(opaqueCommands, EAST);
        if (isLodBorderChunk) addData(opaqueCommands, 6);

        addData(transparentCommands, TRANSPARENT_INDEX);
        addData(glassCommands, GLASS_INDEX);
    }

    public void addDataForShadowMapping(IntArrayList opaqueCommands, IntArrayList glassCommands, Vector3f sunDirection) {
        addData(opaqueCommands, sunDirection.x < 0 ? NORTH : SOUTH);
        addData(opaqueCommands, sunDirection.y < 0 ? TOP : BOTTOM);
        addData(opaqueCommands, sunDirection.z < 0 ? WEST : EAST);
        addData(glassCommands, GLASS_INDEX);
    }

    public boolean isEmpty() {
        return vertexCounts == null || indices == null;
    }

    public boolean isOpaqueEmpty() {
        return isEmpty() ||
                vertexCounts[NORTH] == 0
                && vertexCounts[TOP] == 0
                && vertexCounts[WEST] == 0
                && vertexCounts[SOUTH] == 0
                && vertexCounts[BOTTOM] == 0
                && vertexCounts[EAST] == 0;
    }

    public boolean isTransparentEmpty() {
        return isEmpty() || vertexCounts[TRANSPARENT_INDEX] == 0;
    }

    public boolean isGlassEmpty() {
        return isEmpty() || vertexCounts[GLASS_INDEX] == 0;
    }

    public void delete() {
        if (isBuffer) glDeleteBuffers(bufferOrStart);
    }

    public long chunkX() {
        return totalX >>> CHUNK_SIZE_BITS + lod;
    }

    public long chunkY() {
        return totalY >>> CHUNK_SIZE_BITS + lod;
    }

    public long chunkZ() {
        return totalZ >>> CHUNK_SIZE_BITS + lod;
    }

    public int vertexCountSum() {
        if (vertexCounts == null) return 0;
        int sum = 0;
        for (int vertexCount : vertexCounts) sum += vertexCount;
        return sum;
    }

    public int chunkIndex() {
        return Utils.getChunkIndex(chunkX(), chunkY(), chunkZ());
    }


    private void addData(IntArrayList commands, boolean isVisible, int side) {
        commands.add(isVisible ? vertexCounts[side] : 0);
        commands.add(0);
        commands.add(isVisible ? indices[side] : 0);
        commands.add(0);
    }

    private void addData(IntArrayList commands, int side) {
        if (vertexCounts[side] == 0) return;
        commands.add(vertexCounts[side]);
        commands.add(1);
        commands.add(indices[side]);
        commands.add(0);
    }

    private boolean isVisibleLE(long cameraChunk, long modelChunk) {
        return cameraChunk <= Utils.getWrappedChunkCoordinate(modelChunk, cameraChunk, lod);
    }

    private boolean isVisibleGE(long cameraChunk, long modelChunk) {
        return cameraChunk >= Utils.getWrappedChunkCoordinate(modelChunk, cameraChunk, lod);
    }

    private static int[] getIndices(int[] vertexCounts, int bufferOrStart, boolean isBuffer) {
        if (vertexCounts == null) return null;
        int[] indices = new int[SECTION_COUNT];
        indices[0] = firstIndex(bufferOrStart, isBuffer);
        for (int index = 1; index < SECTION_COUNT; index++)
            indices[index] = indices[index - 1] + vertexCounts[index - 1];
        return indices;
    }

    private static int firstIndex(int bufferOrStart, boolean isBuffer) {
        if (isBuffer) return 0;
        return bufferOrStart / Integer.BYTES * MeshGenerator.VERTICES_PER_QUAD / MeshGenerator.INTS_PER_VERTEX;
    }
}
