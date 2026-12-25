package game.player.rendering;

import core.utils.MainThread;

import static org.lwjgl.opengl.GL46.*;

public final class MemoryAllocator {

    @MainThread
    public MemoryAllocator(int initialCapacity) {
        capacity = initialCapacity;

        buffer = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, buffer);
        glBufferData(GL_SHADER_STORAGE_BUFFER, capacity, GL_DYNAMIC_DRAW);
        clear();
    }

    @MainThread
    public int memAlloc(int size) {
        if (size <= 0) return -1;
        MemoryRegion region = free;
        MemoryRegion previous = null;

        while (region != null) {
            if (region.size < size) {
                previous = region;
                region = region.next;
                continue;
            }

            int start = region.start;
            region.size = region.size - size;
            region.start = region.start + size;
            if (region.size == 0) removeFreeAfter(previous, region);

            MemoryRegion allocated = new MemoryRegion(start, size);
            allocated.next = used;
            used = allocated;
            return start;
        }

        if (!growAtLeast(size)) return -1;
        return memAlloc(size);
    }

    @MainThread
    public void memFree(int start) {
        if (start == -1) return;
        MemoryRegion freed = removeFromUsed(start);
        if (freed == null) return;

        MemoryRegion before = null;
        MemoryRegion after = free;
        while (after != null && after.start < freed.start) {
            before = after;
            after = after.next;
        }

        boolean mergeBefore = before != null && before.start + before.size == freed.start;
        boolean mergeAfter = after != null && freed.start + freed.size == after.start;

        if (mergeBefore) {
            before.size += freed.size;
            if (mergeAfter) {
                before.size += after.size;
                before.next = after.next;
            }
            return;
        }
        if (mergeAfter) {
            freed.size += after.size;
            freed.next = after.next;
        } else freed.next = after;

        if (before == null) free = freed;
        else before.next = freed;
    }

    @MainThread
    public void clear() {
        free = new MemoryRegion(0, capacity);
        used = null;
    }

    @MainThread
    public int getBuffer() {
        return buffer;
    }

    @MainThread
    public int getUsed() {
        int used = 0;
        MemoryRegion region = this.used;
        while (region != null) {
            used += region.size;
            region = region.next;
        }
        return used;
    }

    @MainThread
    public int getFree() {
        int free = 0;
        MemoryRegion region = this.free;
        while (region != null) {
            free += region.size;
            region = region.next;
        }
        return free;
    }

    public int getCapacity() {
        return capacity;
    }

    @MainThread
    public int getHighestAllocated() {
        int max = -1;
        MemoryRegion region = used;
        while (region != null) {
            max = Math.max(max, region.start + region.size);
            region = region.next;
        }
        return max;
    }

    @MainThread
    public void cleanUp() {
        glDeleteBuffers(buffer);
    }


    private boolean growAtLeast(int size) {
        int oldCapacity = capacity;
        int maxCapacity = glGetInteger(GL_MAX_SHADER_STORAGE_BLOCK_SIZE);
        long minCapacity = (long) capacity + (long) size;
        if (maxCapacity < minCapacity) return false;

        // Now minCapacity <= maxCapacity, therefore (int) minCapacity is safe
        int newCapacity = Math.clamp((long) capacity << 1L, (int) minCapacity, maxCapacity);
        if (newCapacity < minCapacity) return false;

        capacity = newCapacity;
        int newBuffer = glGenBuffers();

        glBindBuffer(GL_COPY_READ_BUFFER, buffer);
        glBindBuffer(GL_COPY_WRITE_BUFFER, newBuffer);
        glBufferData(GL_COPY_WRITE_BUFFER, capacity, GL_DYNAMIC_DRAW);
        glCopyBufferSubData(GL_COPY_READ_BUFFER, GL_COPY_WRITE_BUFFER, 0, 0, oldCapacity);
        glDeleteBuffers(buffer);
        buffer = newBuffer;

        if (free == null) free = new MemoryRegion(oldCapacity, 0);
        MemoryRegion last = free;
        while (last.next != null) last = last.next;
        if (last.start + last.size == oldCapacity) last.size = last.size + capacity - oldCapacity;
        else last.next = new MemoryRegion(oldCapacity, capacity - oldCapacity);
        return true;
    }

    private void removeFreeAfter(MemoryRegion previous, MemoryRegion region) {
        if (previous == null) {
            free = region.next;
            return;
        }
        previous.next = region.next;
    }

    private void removeUsedAfter(MemoryRegion previous, MemoryRegion region) {
        if (previous == null) {
            used = region.next;
            return;
        }
        previous.next = region.next;
    }

    private MemoryRegion removeFromUsed(int start) {
        MemoryRegion used = this.used;
        MemoryRegion previous = null;

        while (used != null) {
            if (used.start == start) {
                removeUsedAfter(previous, used);
                return used;
            }
            previous = used;
            used = used.next;
        }
        return null;
    }

    private MemoryRegion free;
    private MemoryRegion used;
    private int buffer;
    private int capacity;

    private static final class MemoryRegion {
        int start;
        int size;
        MemoryRegion next = null;

        MemoryRegion(int start, int size) {
            this.start = start;
            this.size = size;
        }
    }
}
