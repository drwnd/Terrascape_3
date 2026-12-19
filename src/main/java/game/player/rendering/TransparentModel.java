package game.player.rendering;

import core.utils.IntArrayList;
import core.utils.Vector3l;

import game.utils.Utils;

import static org.lwjgl.opengl.GL46.*;
import static game.utils.Constants.*;

public record TransparentModel(long totalX, long totalY, long totalZ, int LOD, int bufferOrStart, boolean isBuffer, int transparentVertexCount,
                               int glassVertexCount, int index) {

    public TransparentModel(Vector3l position, int transparentVertexCount, int glassVertexCount, int bufferOrStart, int lod, boolean isBuffer) {
        this(position.x << lod, position.y << lod, position.z << lod,
                lod, bufferOrStart, isBuffer, transparentVertexCount, glassVertexCount,
                (bufferOrStart >> 2) * MeshGenerator.VERTICES_PER_QUAD / MeshGenerator.INTS_PER_VERTEX);
    }

    public int[] getGlassCommand() {
        return new int[]{
                glassVertexCount, 0, index + transparentVertexCount, 0
        };
    }

    public int[] getTransparentCommand() {
        return new int[]{
                transparentVertexCount, 0, index, 0
        };
    }

    public void addGlassData(IntArrayList glassCommands) {
        glassCommands.add(glassVertexCount);
        glassCommands.add(1);
        glassCommands.add(index + transparentVertexCount);
        glassCommands.add(0);
    }

    public boolean isTransparentEmpty() {
        return transparentVertexCount == 0;
    }

    public boolean isGlassEmpty() {
        return glassVertexCount == 0;
    }

    public boolean isEmpty() {
        return isTransparentEmpty() && isGlassEmpty();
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

    public int chunkIndex() {
        return Utils.getChunkIndex(chunkX(), chunkY(), chunkZ());
    }
}

