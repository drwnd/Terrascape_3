package game.server.materials_data;

import core.utils.ByteArrayList;
import core.utils.IntArrayList;
import core.utils.LongArrayList;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static game.server.materials_data.MaterialsData.*;
import static game.utils.Constants.*;

final class ByteArrayCompressor {

    public ByteArrayCompressor() {

    }

    static MaterialsData compressMaterials(byte[] uncompressedMaterials, int sizeBits) {
        ByteArrayList data = new ByteArrayList(1000);
        new ByteArrayCompressor().compressMaterials(data, uncompressedMaterials, sizeBits);
        return new MaterialsData(sizeBits, data.toArray());
    }

    void compressMaterials(ByteArrayList data, byte[] uncompressedMaterials, int sizeBits) {
        if (sizeBits <= 0 || uncompressedMaterials.length != 1 << sizeBits * 3) {
            data.add((byte) (getType(uncompressedMaterials[0]) | HOMOGENOUS));
            data.add(uncompressedMaterials[0]);
            return;
        }

        Arrays.fill(homogenousIndices, -1);
        knownDetailSegments.clear();
        detailIndices.clear();

        ByteBuffer byteBuffer = ByteBuffer.wrap(uncompressedMaterials);
        compressMaterials(data, byteBuffer, sizeBits, 0, 0, 0);
    }


    private int compressMaterials(ByteArrayList data, ByteBuffer uncompressedMaterials, int sizeBits, int inChunkX, int inChunkY, int inChunkZ) {
        if (isHomogenous(MaterialsData.getUncompressedIndex(inChunkX, inChunkY, inChunkZ), 1 << sizeBits * 3, uncompressedMaterials))
            return addHomogenous(data, uncompressedMaterials, inChunkX, inChunkY, inChunkZ);
        if (sizeBits <= 1)
            return addDetail(data, uncompressedMaterials, inChunkX, inChunkY, inChunkZ);

        int nextSize = 1 << --sizeBits;
        int index, splitterIndex = data.size();
        data.add(SPLITTER);
        data.pad(SPLITTER_BYTE_SIZE - 1);

        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY, inChunkZ);
        setIndex(data, index, splitterIndex + 1);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY, inChunkZ + nextSize);
        setIndex(data, index, splitterIndex + 4);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY + nextSize, inChunkZ);
        setIndex(data, index, splitterIndex + 7);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY + nextSize, inChunkZ + nextSize);
        setIndex(data, index, splitterIndex + 10);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY, inChunkZ);
        setIndex(data, index, splitterIndex + 13);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY, inChunkZ + nextSize);
        setIndex(data, index, splitterIndex + 16);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY + nextSize, inChunkZ);
        setIndex(data, index, splitterIndex + 19);
        index = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY + nextSize, inChunkZ + nextSize);
        setIndex(data, index, splitterIndex + 22);

        data.set((byte) (getSplitterTypes(data, splitterIndex) | SPLITTER), splitterIndex);
        return splitterIndex;
    }

    private int addHomogenous(ByteArrayList data, ByteBuffer uncompressedMaterials, int inChunkX, int inChunkY, int inChunkZ) {
        int index = getUncompressedIndex(inChunkX, inChunkY, inChunkZ);
        byte material = (byte) (uncompressedMaterials.getLong(index) >> (index & 7) * 8);

        int homogenousIndex = homogenousIndices[material & 0xFF];
        if (homogenousIndex != -1) return homogenousIndex;

        data.add((byte) (getType(material) | HOMOGENOUS));
        data.add(material);

        homogenousIndex = data.size() - HOMOGENOUS_BYTE_SIZE;
        homogenousIndices[material & 0xFF] = homogenousIndex;
        return homogenousIndex;
    }

    private int addDetail(ByteArrayList data, ByteBuffer uncompressedMaterials, int inChunkX, int inChunkY, int inChunkZ) {
        long materials = uncompressedMaterials.getLong(getUncompressedIndex(inChunkX, inChunkY, inChunkZ));

        long[] detailSegments = knownDetailSegments.getData();
        for (int index = 0, size = knownDetailSegments.size(); index < size; index++) {
            if (detailSegments[index] != materials) continue;
            return detailIndices.get(index);
        }

        data.add((byte) (getTypes(materials) | DETAIL));
        data.add((byte) (materials >> 56));
        data.add((byte) (materials >> 40));
        data.add((byte) (materials >> 48));
        data.add((byte) (materials >> 32));
        data.add((byte) (materials >> 24));
        data.add((byte) (materials >> 8));
        data.add((byte) (materials >> 16));
        data.add((byte) materials);

        int detailIndex = data.size() - DETAIL_BYTE_SIZE;
        knownDetailSegments.add(materials);
        detailIndices.add(detailIndex);
        return detailIndex;
    }


    private static boolean isHomogenous(int startIndex, int length, ByteBuffer uncompressedMaterials) {
        long target = uncompressedMaterials.getLong(startIndex);
        if (!isHomogenous(target)) return false;
        int endIndex = startIndex + length;
        for (int index = startIndex + 8; index < endIndex; index += 8)
            if (uncompressedMaterials.getLong(index) != target) return false;
        return true;
    }

    private static boolean isHomogenous(long materials) {
        byte material = (byte) materials;
        return (byte) (materials >> 8) == material
                && (byte) (materials >> 16) == material
                && (byte) (materials >> 24) == material
                && (byte) (materials >> 32) == material
                && (byte) (materials >> 40) == material
                && (byte) (materials >> 48) == material
                && (byte) (materials >> 56) == material;
    }

    private static int getTypes(long materials) {
        return getType((byte) materials)
                | getType((byte) (materials >> 8))
                | getType((byte) (materials >> 16))
                | getType((byte) (materials >> 24))
                | getType((byte) (materials >> 32))
                | getType((byte) (materials >> 40))
                | getType((byte) (materials >> 48))
                | getType((byte) (materials >> 56));
    }

    private final int[] homogenousIndices = new int[AMOUNT_OF_MATERIALS];
    private final LongArrayList knownDetailSegments = new LongArrayList(64);
    private final IntArrayList detailIndices = new IntArrayList(64);
}
