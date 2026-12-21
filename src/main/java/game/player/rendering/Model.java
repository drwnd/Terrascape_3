package game.player.rendering;

import core.utils.IntArrayList;
import core.utils.Vector3l;

import game.utils.Utils;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public record Model(long totalX, long totalY, long totalZ, int lod, int bufferOrStart, boolean isBuffer,
                    int[] vertexCounts, int[] indices, AABB occluder, AABB occludee) {

    public static final int SECTION_COUNT = 9;

    public Model(Vector3l position, int[] vertexCounts, int bufferOrStart, int lod, boolean isBuffer, AABB occluder, AABB occludee) {
        this(position.x << lod, position.y << lod, position.z << lod, lod, bufferOrStart, isBuffer,
                vertexCounts, getIndices(vertexCounts, bufferOrStart, isBuffer), occluder, occludee);
    }

    public void addGPUData(IntArrayList data) {
        data.add((int) chunkX() << CHUNK_SIZE_BITS | lod);
        data.add((int) chunkY() << CHUNK_SIZE_BITS);
        data.add((int) chunkZ() << CHUNK_SIZE_BITS);
        data.add(occluder.minX << CHUNK_SIZE_BITS * 3 | occluder.maxX << CHUNK_SIZE_BITS * 2 | occludee.minX << CHUNK_SIZE_BITS | occludee.maxX);
        data.add(occluder.minY << CHUNK_SIZE_BITS * 3 | occluder.maxY << CHUNK_SIZE_BITS * 2 | occludee.minY << CHUNK_SIZE_BITS | occludee.maxY);
        data.add(occluder.minZ << CHUNK_SIZE_BITS * 3 | occluder.maxZ << CHUNK_SIZE_BITS * 2 | occludee.minZ << CHUNK_SIZE_BITS | occludee.maxZ);
        data.add(indices[0]);
        data.addAll(vertexCounts);
    }

    public boolean isEmpty() {
        if (vertexCounts == null || indices == null) return true;
        for (int vertexCount : vertexCounts) if (vertexCount != 0) return false;
        return true;
    }

    public boolean isOpaqueEmpty() {
        return vertexCounts == null
                || vertexCounts[NORTH] == 0
                && vertexCounts[TOP] == 0
                && vertexCounts[WEST] == 0
                && vertexCounts[SOUTH] == 0
                && vertexCounts[BOTTOM] == 0
                && vertexCounts[EAST] == 0;
    }

    public boolean isTransparentEmpty() {
        return vertexCounts == null || vertexCounts[TRANSPARENT_INDEX] == 0;
    }

    public boolean isGlassEmpty() {
        return vertexCounts == null || vertexCounts[GLASS_INDEX] == 0;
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
