package game.server.materials_data;

import core.language.Translatable;
import core.settings.optionSettings.Option;
import core.utils.ByteArrayList;
import core.utils.IntArrayList;
import core.utils.LongArrayList;

import game.settings.OptionSettings;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static game.server.materials_data.MaterialsData.*;
import static game.utils.Constants.*;

public final class ByteArrayCompressor {

    ByteArrayCompressor() {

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

        Option compressionStrength = OptionSettings.COMPRESSION_STRENGTH.value();
        deduplicateDetail = compressionStrength == CompressionOptions.MEDIUM || compressionStrength == CompressionOptions.HIGH;
        deduplicateSplitter = compressionStrength == CompressionOptions.HIGH;

        Arrays.fill(homogenousIndices, -1);
        homogenousCount = 0;
        detailSegments.clear();
        splitterSegments.clear();
        detailIndices.clear();
        splitterIndices.clear();

        ByteBuffer byteBuffer = ByteBuffer.wrap(uncompressedMaterials);
        compressMaterials(data, byteBuffer, sizeBits, 0, 0, 0);
    }


    private int compressMaterials(ByteArrayList data, ByteBuffer uncompressedMaterials, int sizeBits, int inChunkX, int inChunkY, int inChunkZ) {
        if (isHomogenous(MaterialsData.getUncompressedIndex(inChunkX, inChunkY, inChunkZ), 1 << sizeBits * 3, uncompressedMaterials))
            return addHomogenous(data, uncompressedMaterials, inChunkX, inChunkY, inChunkZ);
        if (sizeBits <= 1)
            return addDetail(data, uncompressedMaterials, inChunkX, inChunkY, inChunkZ);

        int nextSize = 1 << --sizeBits;
        int startIndex, splitterIndex = data.size();
        int splitterCount = splitterIndices.size(), detailCount = detailIndices.size(), homogenousCount = this.homogenousCount;
        data.add(SPLITTER);
        data.pad(SPLITTER_BYTE_SIZE - 1);

        long s0 = 0, s1 = 0, s2 = 0;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY, inChunkZ);
        setIndex(data, startIndex, splitterIndex + 1);
        s0 |= (long) startIndex << 40;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY, inChunkZ + nextSize);
        setIndex(data, startIndex, splitterIndex + 4);
        s0 |= (long) startIndex << 16;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY + nextSize, inChunkZ);
        setIndex(data, startIndex, splitterIndex + 7);
        s0 |= (long) startIndex >> 8;
        s1 |= (long) startIndex << 56;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX, inChunkY + nextSize, inChunkZ + nextSize);
        setIndex(data, startIndex, splitterIndex + 10);
        s1 |= (long) startIndex << 32;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY, inChunkZ);
        setIndex(data, startIndex, splitterIndex + 13);
        s1 |= (long) startIndex << 8;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY, inChunkZ + nextSize);
        setIndex(data, startIndex, splitterIndex + 16);
        s1 |= (long) startIndex >> 16;
        s2 |= (long) startIndex << 48;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY + nextSize, inChunkZ);
        setIndex(data, startIndex, splitterIndex + 19);
        s2 |= (long) startIndex << 24;

        startIndex = compressMaterials(data, uncompressedMaterials, sizeBits, inChunkX + nextSize, inChunkY + nextSize, inChunkZ + nextSize);
        setIndex(data, startIndex, splitterIndex + 22);
        s2 |= startIndex;

        if (deduplicateSplitter && splitterIndices.size() == splitterCount && detailIndices.size() == detailCount && this.homogenousCount == homogenousCount) {
            long[] splitterSegmentsData = splitterSegments.getData();
            for (int index = 0; index < splitterCount; index++) {
                if (splitterSegmentsData[index * 3 + 0] != s0 || splitterSegmentsData[index * 3 + 1] != s1 || splitterSegmentsData[index * 3 + 2] != s2)
                    continue;
                data.setSize(splitterIndex);
                return splitterIndices.get(index);
            }
        }

        splitterSegments.add(s0);
        splitterSegments.add(s1);
        splitterSegments.add(s2);
        splitterIndices.add(splitterIndex);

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
        homogenousCount++;
        return homogenousIndex;
    }

    private int addDetail(ByteArrayList data, ByteBuffer uncompressedMaterials, int inChunkX, int inChunkY, int inChunkZ) {
        long materials = uncompressedMaterials.getLong(getUncompressedIndex(inChunkX, inChunkY, inChunkZ));

        if (deduplicateDetail) {
            long[] detailSegments = this.detailSegments.getData();
            for (int index = 0, size = detailIndices.size(); index < size; index++) {
                if (detailSegments[index] != materials) continue;
                return detailIndices.get(index);
            }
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
        this.detailSegments.add(materials);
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

    private int homogenousCount;
    private boolean deduplicateDetail, deduplicateSplitter;
    private final int[] homogenousIndices = new int[AMOUNT_OF_MATERIALS];
    private final LongArrayList detailSegments = new LongArrayList(64);
    private final LongArrayList splitterSegments = new LongArrayList(192);
    private final IntArrayList detailIndices = new IntArrayList(64);
    private final IntArrayList splitterIndices = new IntArrayList(64);

    public enum CompressionOptions implements Option, Translatable {
        LOW, MEDIUM, HIGH;

        @Override
        public String translationFileName() {
            return "compressionOptions";
        }
    }
}
