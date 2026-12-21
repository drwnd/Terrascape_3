package game.player.rendering;

import core.rendering_api.Debug;
import core.utils.ArrayQueue;
import core.utils.Vector3l;
import core.utils.MainThread;

import game.server.Game;
import game.utils.Position;
import game.utils.ServerThread;
import game.utils.Utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLongArray;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class MeshCollector {

    @MainThread
    public MeshCollector() {
        allocator = new MemoryAllocator(1 << 29);
    }

    @MainThread
    public MeshCollector(MeshCollector oldMeshCollector, boolean updateRenderDistance) {
        oldMeshCollector.deleteOldMeshes();
        allocator = oldMeshCollector.allocator;
        synchronized (this) {
            toDeleteModels.addAll(oldMeshCollector.toDeleteModels);
            meshQueue.enqueueAll(oldMeshCollector.meshQueue);
        }

        if (updateRenderDistance) {
            Position playerPosition = Game.getPlayer().getPosition();
            for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) {
                long cameraX = playerPosition.longX >>> CHUNK_SIZE_BITS + lod;
                long cameraY = playerPosition.longY >>> CHUNK_SIZE_BITS + lod;
                long cameraZ = playerPosition.longZ >>> CHUNK_SIZE_BITS + lod;

                for (int oldIndex = 0, maxIndex = oldMeshCollector.models[lod].length; oldIndex < maxIndex; oldIndex++)
                    copyModelData(oldMeshCollector, lod, oldIndex, cameraX, cameraY, cameraZ);
            }
        } else {    // Update LOD_COUNT
            int lodCount = Math.min(oldMeshCollector.isMeshed.length, isMeshed.length);

            System.arraycopy(oldMeshCollector.isMeshed, 0, isMeshed, 0, lodCount);
            System.arraycopy(oldMeshCollector.models, 0, models, 0, lodCount);
            System.arraycopy(oldMeshCollector.occluders, 0, occluders, 0, lodCount);
            System.arraycopy(oldMeshCollector.occludees, 0, occludees, 0, lodCount);

            for (int lod = lodCount; lod < oldMeshCollector.models.length; lod++)
                for (Model model : oldMeshCollector.models[lod]) if (model != null) allocator.memFree(model.bufferOrStart());
        }
    }

    @MainThread
    private void copyModelData(MeshCollector oldMeshCollector, int lod, int oldIndex, long cameraX, long cameraY, long cameraZ) {
        Model model = oldMeshCollector.models[lod][oldIndex];
        AABB occluder = oldMeshCollector.occluders[lod][oldIndex];
        AABB occludee = oldMeshCollector.occludees[lod][oldIndex];

        if (model != null && Utils.outsideChunkKeepDistance(cameraX, cameraY, cameraZ, model.chunkX(), model.chunkY(), model.chunkZ(), lod))
            allocator.memFree(model.bufferOrStart());
        else if (model != null) {
            int chunkIndex = model.chunkIndex();
            models[lod][chunkIndex] = model;
            occluders[lod][chunkIndex] = occluder;
            occludees[lod][chunkIndex] = occludee;
            if (occluder == null || occludee == null) {
                Debug.err("OccludeX was null X:%d Y:%d Z:%d lod:%d%n", model.chunkX(), model.chunkY(), model.chunkZ(), lod);
                return;
            }
            setMeshed(true, chunkIndex, lod);
            setPresent(true, chunkIndex, lod);
            if (!model.isEmpty()) setVisible(true, chunkIndex, lod);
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

    @MainThread
    public void deleteOldMeshes() {
        synchronized (this) {
            for (Model model : toDeleteModels) {
                allocator.memFree(model.bufferOrStart());
                int chunkIndex = model.chunkIndex();
                if (getModel(chunkIndex, model.lod()) == model) {
                    setModel(null, chunkIndex, model.lod());
                    setPresent(false, chunkIndex, model.lod());
                    setVisible(false, chunkIndex, model.lod());
                }
            }
            toDeleteModels.clear();
        }
    }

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

    public Model[] getModelLod(int lod) {
        return models[lod];
    }

    @MainThread
    public AABB getOccluder(int chunkIndex, int lod) {
        return occluders[lod][chunkIndex];
    }

    @MainThread
    public AABB getOccludee(int chunkIndex, int lod) {
        return occludees[lod][chunkIndex];
    }

    @MainThread
    public boolean isModelPresent(long lodModelX, long lodModelY, long lodModelZ, int lod) {
        int chunkIndex = Utils.getChunkIndex(lodModelX, lodModelY, lodModelZ);
        return (isPresent[lod][chunkIndex >> 6] & 1L << chunkIndex) != 0;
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
        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) {
            for (Model model : models[lod]) if (model != null) allocator.memFree(model.bufferOrStart());

            Arrays.fill(models[lod], null);

            for (int index = 0; index < isMeshed[lod].length(); index++) isMeshed[lod].setPlain(index, 0L);
            Arrays.fill(isPresent[lod], 0L);
        }
    }

    @MainThread
    public boolean isIsolated(long chunkX, long chunkY, long chunkZ, int lod) {
        Model model;
        return ((model = getModel(Utils.getChunkIndex(chunkX - 1, chunkY, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getModel(Utils.getChunkIndex(chunkX + 1, chunkY, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getModel(Utils.getChunkIndex(chunkX, chunkY - 1, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getModel(Utils.getChunkIndex(chunkX, chunkY + 1, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getModel(Utils.getChunkIndex(chunkX, chunkY, chunkZ - 1), lod)) == null || model.isEmpty())
                && ((model = getModel(Utils.getChunkIndex(chunkX, chunkY, chunkZ + 1), lod)) == null || model.isEmpty());
    }

    @MainThread
    public void copyVisibilityBits(long[] destination, int lod) {
        System.arraycopy(isVisible[lod], 0, destination, 0, isVisible[lod].length);
    }

    @MainThread
    private void deleteMesh(int chunkIndex, int lod) {
        Model model = getModel(chunkIndex, lod);

        setModel(null, chunkIndex, lod);
        setMeshed(false, chunkIndex, lod);
        setPresent(false, chunkIndex, lod);
        setVisible(false, chunkIndex, lod);

        if (model != null) allocator.memFree(model.bufferOrStart());
    }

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
        deleteMesh(chunkIndex, mesh.lod());

        Model model = loadModel(mesh);
        setModel(model, chunkIndex, mesh.lod());
        occluders[mesh.lod()][chunkIndex] = mesh.occluder();
        occludees[mesh.lod()][chunkIndex] = mesh.occludee();

        setMeshed(true, chunkIndex, mesh.lod());
        setPresent(true, chunkIndex, mesh.lod());
        if (!model.isEmpty()) setVisible(true, chunkIndex, mesh.lod());
    }

    @MainThread
    private Model loadModel(Mesh mesh) {
        int start = allocator.memAlloc(mesh.getByteSize());
        if (start == -1) return new Model(mesh.getWorldCoordinate(), null, -1, mesh.lod(), false);

        glNamedBufferSubData(allocator.getBuffer(), start, mesh.vertices());
        return new Model(mesh.getWorldCoordinate(), mesh.vertexCounts(), start, mesh.lod(), false);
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
    private final AABB[][] occluders = new AABB[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];
    private final AABB[][] occludees = new AABB[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];

    private final long[][] isVisible = new long[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD / Long.SIZE];
    private final long[][] isPresent = new long[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD / Long.SIZE];
    private final AtomicLongArray[] isMeshed = getMeshedArray();
}
