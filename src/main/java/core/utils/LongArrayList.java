package core.utils;

public final class LongArrayList {
    public LongArrayList(int initialCapacity) {
        data = new long[Math.max(1, initialCapacity)];
    }

    public void set(int index, long value) {
        data[index] = value;
    }

    public void add(long value) {
        if (size == data.length) grow();
        data[size] = value;
        size++;
    }

    public void addAll(long[] values) {
        if (size + values.length >= data.length) growAtLeast(size + values.length);
        System.arraycopy(values, 0, data, size, values.length);
        size += values.length;
    }

    public void clear() {
        size = 0;
    }

    public void copyInto(long[] target, int startIndex) {
        System.arraycopy(data, 0, target, startIndex, size);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public long[] getData() {
        return data;
    }

    public long[] toArray() {
        long[] trimmedData = new long[size];
        System.arraycopy(data, 0, trimmedData, 0, size);
        return trimmedData;
    }


    private void grow() {
        long[] newData = new long[Math.max(data.length << 1, size)];
        System.arraycopy(data, 0, newData, 0, data.length);
        data = newData;
    }

    private void growAtLeast(int requiredSize) {
        long[] newData = new long[MathUtils.max(data.length << 1, size, requiredSize)];
        System.arraycopy(data, 0, newData,0, size);
        data = newData;
    }

    private long[] data;
    private int size = 0;
}
