package game.player.rendering;

import core.language.Translatable;
import core.settings.optionSettings.Option;
import core.utils.ArrayQueue;
import core.utils.Vector3l;
import core.utils.MainThread;

import game.server.Game;
import game.settings.OptionSettings;
import game.utils.ServerThread;
import game.utils.Utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLongArray;

import static org.lwjgl.opengl.GL46.*;

public final class MeshCollector {

    @MainThread
    public MeshCollector() {
        BufferCapacity capacity = (BufferCapacity) OptionSettings.INITIAL_BUFFER_CAPACITY.value();
        allocator = new MemoryAllocator(capacity.capacity);
    }

    @MainThread
    public MeshCollector(MemoryAllocator allocator) {
        this.allocator = allocator;
        allocator.clear();
    }

    @MainThread
    public void updateFrame() {
        synchronized (this) {
            deleteOldMeshes();
            uploadMeshes(1000);
        }
    }

    @MainThread
    public void uploadMeshes(int maxAmount) {
        Vector3l playerChunkCoordinate = Game.getPlayer().getPosition().getChunkCoordinate();
        int count = 0;
        synchronized (this) {
            while (!meshQueue.isEmpty()) {
                Mesh mesh = meshQueue.dequeue();
                long playerChunkX = playerChunkCoordinate.x >> mesh.lod();
                long playerChunkY = playerChunkCoordinate.y >> mesh.lod();
                long playerChunkZ = playerChunkCoordinate.z >> mesh.lod();
                if (Utils.outsideRenderKeepDistance(playerChunkX, playerChunkY, playerChunkZ, mesh.chunkX(), mesh.chunkY(), mesh.chunkZ(), mesh.lod()))
                    continue;

                upload(mesh);
                if (++count > maxAmount) break;
            }
        }
    }

    @ServerThread
    public void queueMesh(Mesh mesh) {
        synchronized (this) {
            meshQueue.enqueue(mesh);
        }
    }

    public boolean isMeshed(int chunkIndex, int lod) {
        return (isMeshed[lod].get(chunkIndex >> 6) & 1L << chunkIndex) != 0;
    }

    public void setMeshed(boolean meshed, int chunkIndex, int lod) {
        if (meshed) isMeshed[lod].getAndAccumulate(chunkIndex >> 6, 1L << chunkIndex, (left, right) -> left | right);
        else isMeshed[lod].getAndAccumulate(chunkIndex >> 6, ~(1L << chunkIndex), (left, right) -> left & right);
    }

    @ServerThread
    public void removeMesh(int chunkIndex, int lod) {
        Model model = getModel(chunkIndex, lod);

        synchronized (this) {
            if (model != null) toDeleteModels.add(model);
        }
        setMeshed(false, chunkIndex, lod);
    }

    public Model getModel(int chunkIndex, int lod) {
        return models[lod][chunkIndex];
    }

    @MainThread
    public boolean isPresent(long lodModelX, long lodModelY, long lodModelZ, int lod) {
        int chunkIndex = Utils.getChunkIndex(lodModelX, lodModelY, lodModelZ);
        return (isPresent[lod][chunkIndex >> 6] & 1L << chunkIndex) != 0;
    }

    @MainThread
    public boolean isPresent(int chunkIndex, int lod) {
        return (isPresent[lod][chunkIndex >> 6] & 1L << chunkIndex) != 0;
    }

    @MainThread
    public boolean isVisible(int chunkIndex, int lod) {
        return (isVisible[lod][chunkIndex >> 6] & 1L << chunkIndex) != 0;
    }

    @MainThread
    public int getBuffer() {
        return allocator.getBuffer();
    }

    public MemoryAllocator getAllocator() {
        return allocator;
    }

    @MainThread
    public void cleanUp() {
        allocator.cleanUp();
    }

    @MainThread
    public void removeAll() {
        Game.getPlayer().getRenderer().getRenderingOptimizer().resetModelData();
        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) {
            for (Model model : models[lod]) if (model != null) allocator.memFree(model.bufferOrStart());

            Arrays.fill(models[lod], null);

            for (int index = 0; index < isMeshed[lod].length(); index++) isMeshed[lod].setPlain(index, 0L);
            Arrays.fill(isPresent[lod], 0L);
            Arrays.fill(isVisible[lod], 0L);
        }
    }

    @MainThread
    public void copyVisibilityBits(long[] destination, int lod) {
        System.arraycopy(isVisible[lod], 0, destination, 0, isVisible[lod].length);
    }

    @MainThread
    public int getToUploadModelCount() {
        synchronized (this) {
            return meshQueue.size();
        }
    }

    @MainThread
    public int getToDeleteModelCount() {
        synchronized (this) {
            return toDeleteModels.size();
        }
    }


    @MainThread
    private void deleteOldMeshes() {
        RenderingOptimizer optimizer = Game.getPlayer().getRenderer().getRenderingOptimizer();
        for (Model model : toDeleteModels) {
            int chunkIndex = model.chunkIndex();
            if (getModel(chunkIndex, model.lod()) != model) continue;
            allocator.memFree(model.bufferOrStart());
            optimizer.resetModelData(model);
            setModel(null, chunkIndex, model.lod());
            setPresent(false, chunkIndex, model.lod());
            setVisible(false, chunkIndex, model.lod());
        }
        toDeleteModels.clear();
    }

    @MainThread
    private Model deleteModel(int chunkIndex, int lod) {
        Model model = getModel(chunkIndex, lod);

        setModel(null, chunkIndex, lod);
        setMeshed(false, chunkIndex, lod);
        setPresent(false, chunkIndex, lod);
        setVisible(false, chunkIndex, lod);

        if (model != null) allocator.memFree(model.bufferOrStart());
        return model;
    }

    @MainThread
    private void setModel(Model model, int index, int lod) {
        models[lod][index] = model;
    }

    @MainThread
    private void setPresent(boolean present, int chunkIndex, int lod) {
        if (present) isPresent[lod][chunkIndex >> 6] |= 1L << chunkIndex;
        else isPresent[lod][chunkIndex >> 6] &= ~(1L << chunkIndex);
    }

    @MainThread
    private void setVisible(boolean visible, int chunkIndex, int lod) {
        if (visible) isVisible[lod][chunkIndex >> 6] |= 1L << chunkIndex;
        else isVisible[lod][chunkIndex >> 6] &= ~(1L << chunkIndex);
    }

    @MainThread
    private void upload(Mesh mesh) {
        int chunkIndex = Utils.getChunkIndex(mesh.chunkX(), mesh.chunkY(), mesh.chunkZ());
        Model oldModel = deleteModel(chunkIndex, mesh.lod());

        Model model = loadModel(mesh);
        setModel(model, chunkIndex, mesh.lod());

        setMeshed(true, chunkIndex, mesh.lod());
        setPresent(true, chunkIndex, mesh.lod());
        if (!model.isEmpty()) setVisible(true, chunkIndex, mesh.lod());
        Game.getPlayer().getRenderer().getRenderingOptimizer().setModelData(model, oldModel);
    }

    @MainThread
    private Model loadModel(Mesh mesh) {
        int start = allocator.memAlloc(mesh.getByteSize());
        if (start == -1) return new Model(mesh.getWorldCoordinate(), null, -1, mesh.lod(), false, mesh.occluder(), mesh.occludee());

        glNamedBufferSubData(allocator.getBuffer(), start, mesh.vertices());
        return new Model(mesh.getWorldCoordinate(), mesh.vertexCounts(), start, mesh.lod(), false, mesh.occluder(), mesh.occludee());
    }


    private static AtomicLongArray[] getMeshedArray() {
        AtomicLongArray[] array = new AtomicLongArray[Game.getWorld().LOD_COUNT];
        for (int index = 0; index < array.length; index++) array[index] = new AtomicLongArray(Game.getWorld().CHUNKS_PER_LOD / Long.SIZE);
        return array;
    }


    private final MemoryAllocator allocator;
    private final ArrayQueue<Mesh> meshQueue = new ArrayQueue<>(10);
    private final ArrayList<Model> toDeleteModels = new ArrayList<>();

    private final Model[][] models = new Model[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];

    private final long[][] isPresent = new long[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD / Long.SIZE];
    private final long[][] isVisible = new long[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD / Long.SIZE];
    private final AtomicLongArray[] isMeshed = getMeshedArray();

    public enum BufferCapacity implements Option, Translatable {
        MIB_256(1 << 28),
        MIB_512(1 << 29),
        GIB_1(1 << 30),
        GIB_2((1 << 31) - 1);

        BufferCapacity(int capacity) {
            this.capacity = capacity;
        }

        @Override
        public String translationFileName() {
            return "Capacities";
        }

        private final int capacity;
    }
}
