package core.utils;

public final class ArrayQueue<T> {

    public ArrayQueue(int capacity) {
        elements = new Object[Math.max(2, MathUtils.nextLargestPowOf2(capacity))];
    }

    public void enqueueAll(ArrayQueue<T> queue) {
        while (!queue.isEmpty()) enqueue(queue.dequeue());
    }

    public void enqueue(T element) {
        if (incIndex(tailPointer) == headPointer) grow();
        elements[tailPointer] = element;
        tailPointer = incIndex(tailPointer);
    }

    public T dequeue() {
        //noinspection unchecked
        T element = (T) elements[headPointer];
        elements[headPointer] = null;
        headPointer = incIndex(headPointer);
        return element;
    }

    public T front() {
        //noinspection unchecked
        return (T) elements[headPointer];
    }

    public boolean isEmpty() {
        return headPointer == tailPointer;
    }

    public int size() {
        return headPointer <= tailPointer ? tailPointer - headPointer : elements.length + tailPointer - headPointer;
    }


    private void grow() {
        Object[] newElements = new Object[elements.length << 1];

        if (headPointer > tailPointer) {
            System.arraycopy(elements, headPointer, newElements, 0, elements.length - headPointer);
            System.arraycopy(elements, 0, newElements, elements.length - headPointer, tailPointer);
        } else
            System.arraycopy(elements, headPointer, newElements, 0, tailPointer - headPointer);

        tailPointer = size();
        headPointer = 0;
        elements = newElements;
    }

    private int incIndex(int index) {
        return index + 1 >= elements.length ? 0 : index + 1;
    }

    private int headPointer = 0; //Remove elements from here    points to the oldest valid element
    private int tailPointer = 0; //Append elements here         points to the first free index
    private Object[] elements;
}
