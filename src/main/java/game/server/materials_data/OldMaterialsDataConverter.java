package game.server.materials_data;

import core.utils.ByteArrayList;

import java.util.Arrays;

import static game.server.materials_data.MaterialsData.*;

public final class OldMaterialsDataConverter {

    public static MaterialsData convert(int totalSizeBits, byte[] oldMaterialsData) {
        byte[] uncompressedMaterials = new byte[1 << totalSizeBits * 3];
        fillUncompressedMaterialsInto(oldMaterialsData, uncompressedMaterials, totalSizeBits, 0, 0, 0, 0);
        ByteArrayList data = new ByteArrayList(1000);
        ByteArrayCompressor.compressMaterials(data, uncompressedMaterials, totalSizeBits);
        MaterialsData materialsData = new MaterialsData(totalSizeBits, data.toArray());
        materialsData.checkValidity(0);
        return materialsData;
    }

    private static void fillUncompressedMaterialsInto(byte[] data, byte[] uncompressedMaterials, int sizeBits, int startIndex, int inChunkX, int inChunkY, int inChunkZ) {
        byte identifier = (byte) (data[startIndex] & IDENTIFIER_MASK);

        if (identifier == HOMOGENOUS) {
            int size = 1 << sizeBits * 3;
            byte material = data[startIndex + 1];
            startIndex = getUncompressedIndex(inChunkX, inChunkY, inChunkZ);
            Arrays.fill(uncompressedMaterials, startIndex, startIndex + size, material);
            return;
        }
        if (identifier == DETAIL) {
            uncompressedMaterials[getUncompressedIndex(inChunkX + 0, inChunkY + 0, inChunkZ + 0)] = data[startIndex + 1];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 0, inChunkY + 1, inChunkZ + 0)] = data[startIndex + 2];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 0, inChunkY + 0, inChunkZ + 1)] = data[startIndex + 3];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 0, inChunkY + 1, inChunkZ + 1)] = data[startIndex + 4];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 1, inChunkY + 0, inChunkZ + 0)] = data[startIndex + 5];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 1, inChunkY + 1, inChunkZ + 0)] = data[startIndex + 6];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 1, inChunkY + 0, inChunkZ + 1)] = data[startIndex + 7];
            uncompressedMaterials[getUncompressedIndex(inChunkX + 1, inChunkY + 1, inChunkZ + 1)] = data[startIndex + 8];
            return;
        }
//        if (identifier == SPLITTER)
        int nextSize = 1 << --sizeBits;
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + OLD_SPLITTER_BYTE_SIZE, inChunkX, inChunkY, inChunkZ);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 1), inChunkX, inChunkY, inChunkZ + nextSize);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 4), inChunkX, inChunkY + nextSize, inChunkZ);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 7), inChunkX, inChunkY + nextSize, inChunkZ + nextSize);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 10), inChunkX + nextSize, inChunkY, inChunkZ);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 13), inChunkX + nextSize, inChunkY, inChunkZ + nextSize);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 16), inChunkX + nextSize, inChunkY + nextSize, inChunkZ);
        fillUncompressedMaterialsInto(data, uncompressedMaterials, sizeBits, startIndex + getOffset(data, startIndex + 19), inChunkX + nextSize, inChunkY + nextSize, inChunkZ + nextSize);
    }

    private static int getOffset(byte[] oldData, int index) {
        return (oldData[index] & 0xFF) << 16 | (oldData[index + 1] & 0xFF) << 8 | oldData[index + 2] & 0xFF;
    }

    private static final int OLD_SPLITTER_BYTE_SIZE = 22;
}
