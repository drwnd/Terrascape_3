package game.player.rendering;

import core.utils.IntArrayList;

import core.utils.Vector3l;

import game.utils.Utils;

import static org.lwjgl.opengl.GL46.*;

import static game.utils.Constants.*;

public record OpaqueModel(long totalX, long totalY, long totalZ, int LOD, int bufferOrStart, boolean isBuffer,
                          int[] vertexCounts, int[] toRenderVertexCounts, int[] indices) {

    public static final int FACE_COUNT = 7;

    public OpaqueModel(Vector3l position, int[] vertexCounts, int bufferOrStart, int lod, boolean isBuffer) {
        this(position.x << lod, position.y << lod, position.z << lod,
                lod, bufferOrStart, isBuffer, vertexCounts, new int[FACE_COUNT],
                getIndices(vertexCounts, bufferOrStart, isBuffer));
    }

    public void addDataWithoutOcclusionCulling(IntArrayList commands, long cameraChunkX, long cameraChunkY, long cameraChunkZ, boolean isLodBorderChunk) {
        if (isEmpty()) return;
        long modelChunkX = chunkX();
        long modelChunkY = chunkY();
        long modelChunkZ = chunkZ();

        if (isVisibleGE(cameraChunkZ, modelChunkZ)) addData(commands, NORTH);
        if (isVisibleGE(cameraChunkY, modelChunkY)) addData(commands, TOP);
        if (isVisibleGE(cameraChunkX, modelChunkX)) addData(commands, WEST);
        if (isVisibleLE(cameraChunkZ, modelChunkZ)) addData(commands, SOUTH);
        if (isVisibleLE(cameraChunkY, modelChunkY)) addData(commands, BOTTOM);
        if (isVisibleLE(cameraChunkX, modelChunkX)) addData(commands, EAST);
        if (isLodBorderChunk) addData(commands, SIDES);
    }

    public boolean isEmpty() {
        return vertexCounts == null || indices == null;
    }

    public void delete() {
        if (isBuffer) glDeleteBuffers(bufferOrStart);
    }

    public long chunkX() {
        return totalX >>> CHUNK_SIZE_BITS + LOD;
    }

    public long chunkY() {
        return totalY >>> CHUNK_SIZE_BITS + LOD;
    }

    public long chunkZ() {
        return totalZ >>> CHUNK_SIZE_BITS + LOD;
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


    public int[] getCommands() {
        if (vertexCounts == null) return new int[RenderingOptimizer.INDIRECT_COMMAND_INT_SIZE * 7];
        return new int[]{
                vertexCounts[NORTH], 0, indices[NORTH], 0,
                vertexCounts[TOP], 0, indices[TOP], 0,
                vertexCounts[WEST], 0, indices[WEST], 0,
                vertexCounts[SOUTH], 0, indices[SOUTH], 0,
                vertexCounts[BOTTOM], 0, indices[BOTTOM], 0,
                vertexCounts[EAST], 0, indices[EAST], 0,
                vertexCounts[SIDES], 0, indices[SIDES], 0
        };
    }

    private void addData(IntArrayList commands, int side) {
        commands.add(vertexCounts[side]);
        commands.add(1);
        commands.add(indices[side]);
        commands.add(0);
    }

    private boolean isVisibleLE(long cameraChunk, long modelChunk) {
        return cameraChunk <= Utils.getWrappedChunkCoordinate(modelChunk, cameraChunk, LOD);
    }

    private boolean isVisibleGE(long cameraChunk, long modelChunk) {
        return cameraChunk >= Utils.getWrappedChunkCoordinate(modelChunk, cameraChunk, LOD);
    }

    private static int[] getIndices(int[] vertexCounts, int bufferOrStart, boolean isBuffer) {
        if (vertexCounts == null) return null;
        int[] indices = new int[FACE_COUNT];
        indices[0] = firstIndex(bufferOrStart, isBuffer);
        for (int index = 1; index < FACE_COUNT; index++)
            indices[index] = indices[index - 1] + vertexCounts[index - 1];
        return indices;
    }

    private static int firstIndex(int bufferOrStart, boolean isBuffer) {
        if (isBuffer) return 0;
        return (bufferOrStart >> 2) * MeshGenerator.VERTICES_PER_QUAD / MeshGenerator.INTS_PER_VERTEX;
    }
}
