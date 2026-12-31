package core.utils;

/**
 * {@code ArrayList<Integer>} is nice and all, but the performance sucks compared to this.
 */
public final class IntArrayList {

    public IntArrayList(int initialCapacity) {
        data = new int[Math.max(1, initialCapacity)];
    }

    public void set(int index, int value) {
        data[index] = value;
    }

    public int get(int index) {
        return data[index];
    }

    public void add(int value) {
        if (size == data.length) grow();
        data[size] = value;
        size++;
    }

    public void addAll(int[] values) {
        if (size + values.length >= data.length) growAtLeast(size + values.length);
        System.arraycopy(values, 0, data, size, values.length);
        size += values.length;
    }

    public void clear() {
        size = 0;
    }

    public void copyInto(int[] target, int startIndex) {
        System.arraycopy(data, 0, target, startIndex, size);
    }

    public int size() {
        return size;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public int[] getData() {
        return data;
    }

    public int[] toArray() {
        int[] trimmedData = new int[size];
        System.arraycopy(data, 0, trimmedData, 0, size);
        return trimmedData;
    }


    private void grow() {
        int[] newData = new int[Math.max(data.length << 1, size)];
        System.arraycopy(data, 0, newData, 0, data.length);
        data = newData;
    }

    private void growAtLeast(int requiredSize) {
        int[] newData = new int[MathUtils.max(data.length << 1, size, requiredSize)];
        System.arraycopy(data, 0, newData, 0, size);
        data = newData;
    }

    private int[] data;
    private int size = 0;
}
