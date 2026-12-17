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
            toDeleteOpaqueModels.addAll(oldMeshCollector.toDeleteOpaqueModels);
            toDeleteTransparentModels.addAll(oldMeshCollector.toDeleteTransparentModels);
            meshQueue.enqueueAll(oldMeshCollector.meshQueue);
        }

        if (updateRenderDistance) {
            Position playerPosition = Game.getPlayer().getPosition();
            for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) {
                long cameraX = playerPosition.longX >>> CHUNK_SIZE_BITS + lod;
                long cameraY = playerPosition.longY >>> CHUNK_SIZE_BITS + lod;
                long cameraZ = playerPosition.longZ >>> CHUNK_SIZE_BITS + lod;

                for (int oldIndex = 0, maxIndex = oldMeshCollector.opaqueModels[lod].length; oldIndex < maxIndex; oldIndex++)
                    copyModelData(oldMeshCollector, lod, oldIndex, cameraX, cameraY, cameraZ);
            }
        } else {    // Update LOD_COUNT
            int lodCount = Math.min(oldMeshCollector.isMeshed.length, isMeshed.length);

            System.arraycopy(oldMeshCollector.isMeshed, 0, isMeshed, 0, lodCount);
            System.arraycopy(oldMeshCollector.opaqueModels, 0, opaqueModels, 0, lodCount);
            System.arraycopy(oldMeshCollector.transparentModels, 0, transparentModels, 0, lodCount);
            System.arraycopy(oldMeshCollector.occluders, 0, occluders, 0, lodCount);
            System.arraycopy(oldMeshCollector.occludees, 0, occludees, 0, lodCount);

            for (int lod = lodCount; lod < oldMeshCollector.opaqueModels.length; lod++) {
                for (OpaqueModel model : oldMeshCollector.opaqueModels[lod]) if (model != null) allocator.memFree(model.bufferOrStart());
                for (TransparentModel model : oldMeshCollector.transparentModels[lod]) if (model != null) allocator.memFree(model.bufferOrStart());
            }
        }
    }

    @MainThread
    private void copyModelData(MeshCollector oldMeshCollector, int lod, int oldIndex, long cameraX, long cameraY, long cameraZ) {
        OpaqueModel opaqueModel = oldMeshCollector.opaqueModels[lod][oldIndex];
        TransparentModel transparentModel = oldMeshCollector.transparentModels[lod][oldIndex];
        AABB occluder = oldMeshCollector.occluders[lod][oldIndex];
        AABB occludee = oldMeshCollector.occludees[lod][oldIndex];

        boolean opaqueSet = false, transparentSet = false;

        if (opaqueModel != null && Utils.outsideChunkKeepDistance(cameraX, cameraY, cameraZ, opaqueModel.chunkX(), opaqueModel.chunkY(), opaqueModel.chunkZ(), lod))
            allocator.memFree(opaqueModel.bufferOrStart());
        else if (opaqueModel != null) {
            int index = opaqueModel.chunkIndex();
            opaqueModels[lod][index] = opaqueModel;
            occluders[lod][index] = occluder;
            occludees[lod][index] = occludee;
            if (occluder == null || occludee == null)
                Debug.err("OccludeX was null X:%d Y:%d Z:%d lod:%d%n", opaqueModel.chunkX(), opaqueModel.chunkY(), opaqueModel.chunkZ(), lod);
            else opaqueSet = true;
        }

        if (transparentModel != null && Utils.outsideChunkKeepDistance(cameraX, cameraY, cameraZ, transparentModel.chunkX(), transparentModel.chunkY(), transparentModel.chunkZ(), lod))
            allocator.memFree(transparentModel.bufferOrStart());
        else if (transparentModel != null) {
            transparentModels[lod][transparentModel.chunkIndex()] = transparentModel;
            transparentSet = true;
        }

        if (opaqueSet && transparentSet && oldMeshCollector.isMeshed(oldIndex, lod)) {
            int index = opaqueModel.chunkIndex();
            setMeshed(true, index, lod);
            setPresent(true, index, lod);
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
            for (OpaqueModel model : toDeleteOpaqueModels) {
                allocator.memFree(model.bufferOrStart());
                int chunkIndex = model.chunkIndex();
                if (getOpaqueModel(chunkIndex, model.LOD()) == model) {
                    setOpaqueModel(null, chunkIndex, model.LOD());
                    setPresent(false, chunkIndex, model.LOD());
                }
            }
            for (TransparentModel model : toDeleteTransparentModels) {
                allocator.memFree(model.bufferOrStart());
                int chunkIndex = model.chunkIndex();
                if (getTransparentModel(chunkIndex, model.LOD()) != model) continue;
                setTransparentModel(null, chunkIndex, model.LOD());
                setPresent(false, chunkIndex, model.LOD());
            }
            toDeleteOpaqueModels.clear();
            toDeleteTransparentModels.clear();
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
        OpaqueModel opaqueModel = getOpaqueModel(chunkIndex, lod);
        TransparentModel transparentModel = getTransparentModel(chunkIndex, lod);

        synchronized (this) {
            if (opaqueModel != null) toDeleteOpaqueModels.add(opaqueModel);
            if (transparentModel != null) toDeleteTransparentModels.add(transparentModel);
        }
        setMeshed(false, chunkIndex, lod);
    }

    public OpaqueModel getOpaqueModel(int chunkIndex, int lod) {
        return opaqueModels[lod][chunkIndex];
    }

    public TransparentModel getTransparentModel(int chunkIndex, int lod) {
        return transparentModels[lod][chunkIndex];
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
            for (OpaqueModel model : opaqueModels[lod]) if (model != null) allocator.memFree(model.bufferOrStart());
            for (TransparentModel model : transparentModels[lod]) if (model != null) allocator.memFree(model.bufferOrStart());

            Arrays.fill(opaqueModels[lod], null);
            Arrays.fill(transparentModels[lod], null);

            for (int index = 0; index < isMeshed[lod].length(); index++) isMeshed[lod].setPlain(index, 0L);
            Arrays.fill(isPresent[lod], 0L);
        }
    }

    @MainThread
    public boolean isIsolated(long chunkX, long chunkY, long chunkZ, int lod) {
        OpaqueModel model;
        return ((model = getOpaqueModel(Utils.getChunkIndex(chunkX - 1, chunkY, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getOpaqueModel(Utils.getChunkIndex(chunkX + 1, chunkY, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getOpaqueModel(Utils.getChunkIndex(chunkX, chunkY - 1, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getOpaqueModel(Utils.getChunkIndex(chunkX, chunkY + 1, chunkZ), lod)) == null || model.isEmpty())
                && ((model = getOpaqueModel(Utils.getChunkIndex(chunkX, chunkY, chunkZ - 1), lod)) == null || model.isEmpty())
                && ((model = getOpaqueModel(Utils.getChunkIndex(chunkX, chunkY, chunkZ + 1), lod)) == null || model.isEmpty());
    }

    @MainThread
    public void copyPresentBits(long[] destination, int lod) {
        System.arraycopy(isPresent[lod], 0, destination, 0, isPresent[lod].length);
    }

    @MainThread
    private void deleteMesh(int chunkIndex, int lod) {
        OpaqueModel opaqueModel = getOpaqueModel(chunkIndex, lod);
        TransparentModel transparentModel = getTransparentModel(chunkIndex, lod);

        setOpaqueModel(null, chunkIndex, lod);
        setTransparentModel(null, chunkIndex, lod);
        setMeshed(false, chunkIndex, lod);
        setPresent(false, chunkIndex, lod);

        if (opaqueModel != null) allocator.memFree(opaqueModel.bufferOrStart());
        if (transparentModel != null) allocator.memFree(transparentModel.bufferOrStart());
    }

    private void setOpaqueModel(OpaqueModel model, int index, int lod) {
        opaqueModels[lod][index] = model;
    }

    private void setTransparentModel(TransparentModel model, int index, int lod) {
        transparentModels[lod][index] = model;
    }

    @MainThread
    private void setPresent(boolean present, int chunkIndex, int lod) {
        if (present) isPresent[lod][chunkIndex >> 6] |= 1L << chunkIndex;
        else isPresent[lod][chunkIndex >> 6] &= ~(1L << chunkIndex);
    }

    @MainThread
    private void upload(Mesh mesh) {
        int chunkIndex = Utils.getChunkIndex(mesh.chunkX(), mesh.chunkY(), mesh.chunkZ());
        deleteMesh(chunkIndex, mesh.lod());

        OpaqueModel opaqueModel = loadOpaqueModel(mesh);
        setOpaqueModel(opaqueModel, chunkIndex, mesh.lod());

        TransparentModel transparentModel = loadTransparentModel(mesh);
        setTransparentModel(transparentModel, chunkIndex, mesh.lod());
        occluders[mesh.lod()][chunkIndex] = mesh.occluder();
        occludees[mesh.lod()][chunkIndex] = mesh.occludee();

        setMeshed(true, chunkIndex, mesh.lod());
        setPresent(true, chunkIndex, mesh.lod());
    }

    @MainThread
    private OpaqueModel loadOpaqueModel(Mesh mesh) {
        int start = allocator.memAlloc(mesh.getOpaqueByteSize());
        if (start == -1) return new OpaqueModel(mesh.getWorldCoordinate(), null, -1, mesh.lod(), false);

        glNamedBufferSubData(allocator.getBuffer(), start, mesh.opaqueVertices());
        return new OpaqueModel(mesh.getWorldCoordinate(), mesh.vertexCounts(), start, mesh.lod(), false);
    }

    @MainThread
    private TransparentModel loadTransparentModel(Mesh mesh) {
        int start = allocator.memAlloc(mesh.getTransparentByteSize());
        if (start == -1) return new TransparentModel(mesh.getWorldCoordinate(), 0, 0, -1, mesh.lod(), false);

        glNamedBufferSubData(allocator.getBuffer(), start, mesh.transparentVertices());
        return new TransparentModel(mesh.getWorldCoordinate(), mesh.transparentVertexCount(), mesh.glassVertexCount(), start, mesh.lod(), false);
    }


    private static AtomicLongArray[] getMeshedArray() {
        AtomicLongArray[] array = new AtomicLongArray[Game.getWorld().LOD_COUNT];
        for (int index = 0; index < array.length; index++) array[index] = new AtomicLongArray(Game.getWorld().CHUNKS_PER_LOD / Long.SIZE);
        return array;
    }


    private final MemoryAllocator allocator;
    private final ArrayQueue<Mesh> meshQueue = new ArrayQueue<>(10);
    private final ArrayList<OpaqueModel> toDeleteOpaqueModels = new ArrayList<>();
    private final ArrayList<TransparentModel> toDeleteTransparentModels = new ArrayList<>();

    private final OpaqueModel[][] opaqueModels = new OpaqueModel[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];
    private final TransparentModel[][] transparentModels = new TransparentModel[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];
    private final AABB[][] occluders = new AABB[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];
    private final AABB[][] occludees = new AABB[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD];
    private final long[][] isPresent = new long[Game.getWorld().LOD_COUNT][Game.getWorld().CHUNKS_PER_LOD / Long.SIZE];
    private final AtomicLongArray[] isMeshed = getMeshedArray();
}
