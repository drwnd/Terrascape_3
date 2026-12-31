package game.player.rendering;

import core.utils.Vector3l;

import game.utils.Utils;

import static game.utils.Constants.*;

public record Mesh(int[] vertices, int[] vertexCounts,
                   long chunkX, long chunkY, long chunkZ, int lod,
                   AABB occluder, AABB occludee) {

    public Mesh(long chunkX, long chunkY, long chunkZ, int lod) {
        this(null, null, chunkX, chunkY,chunkZ, lod, AABB.newMinChunkAABB(), AABB.newMinChunkAABB());
    }

    public Vector3l getWorldCoordinate() {
        return new Vector3l(chunkX << CHUNK_SIZE_BITS, chunkY << CHUNK_SIZE_BITS, chunkZ << CHUNK_SIZE_BITS);
    }

    public int getByteSize() {
        if (vertices == null) return 0;
        return vertices.length << 2;
    }

    public int chunkIndex() {
        return Utils.getChunkIndex(chunkX, chunkY, chunkZ);
    }
}
