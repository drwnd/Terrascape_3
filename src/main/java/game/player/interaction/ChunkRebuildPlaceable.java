package game.player.interaction;

import core.assets.AssetManager;
import core.utils.MainThread;
import core.utils.Saver;
import core.utils.Vector3l;

import game.assets.StructureIdentifier;
import game.items.Item;
import game.items.ItemType;
import game.server.Chunk;
import game.server.Game;
import game.server.World;
import game.server.generation.Structure;
import game.server.generation.WorldGeneration;
import game.server.saving.ChunkSaver;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;

import static game.utils.Constants.*;

public final class ChunkRebuildPlaceable extends Placeable {

    public ChunkRebuildPlaceable() {
        super(ItemType.CHUNK_REBUILD_PLACEABLE);
    }

    @Override
    public PlacingState getPlacingState(VoxelTarget currentTarget, boolean isLocked, boolean isRepeat) {
        return PlacingState.NONE;
    }

    @Override
    public void saveSelf(Saver<?> saver) {

    }

    @Override
    public void place(Vector3l position, int lod) {
        if (lod == 0) {
            Chunk toPlaceChunk = new Chunk(position.x >>> CHUNK_SIZE_BITS, position.y >>> CHUNK_SIZE_BITS, position.z >>> CHUNK_SIZE_BITS, 0);
            WorldGeneration.generate(toPlaceChunk);
            this.toPlaceChunk = new Structure(CHUNK_SIZE, CHUNK_SIZE, CHUNK_SIZE, 0, 0, 0, toPlaceChunk.getMaterials());
        }
        long chunkX = position.x >>> CHUNK_SIZE_BITS + lod;
        long chunkY = position.y >>> CHUNK_SIZE_BITS + lod;
        long chunkZ = position.z >>> CHUNK_SIZE_BITS + lod;

        Chunk chunk = new ChunkSaver().loadAndGenerate(chunkX, chunkY, chunkZ, lod);

        int inChunkX = (int) position.x >> chunk.LOD & CHUNK_SIZE_MASK;
        int inChunkY = (int) position.y >> chunk.LOD & CHUNK_SIZE_MASK;
        int inChunkZ = (int) position.z >> chunk.LOD & CHUNK_SIZE_MASK;

        chunk.storeStructureMaterials(
                inChunkX, inChunkY, inChunkZ,
                0, 0, 0,
                CHUNK_SIZE, CHUNK_SIZE, CHUNK_SIZE,
                lod, toPlaceChunk, (byte) 0, true);

        affectedChunks.add(chunk);
        World world = Game.getWorld();
        affectedChunks.add(world.getChunk(chunk.X - 1, chunk.Y, chunk.Z, chunk.LOD));
        affectedChunks.add(world.getChunk(chunk.X, chunk.Y - 1, chunk.Z, chunk.LOD));
        affectedChunks.add(world.getChunk(chunk.X, chunk.Y, chunk.Z - 1, chunk.LOD));
        affectedChunks.add(world.getChunk(chunk.X + 1, chunk.Y, chunk.Z, chunk.LOD));
        affectedChunks.add(world.getChunk(chunk.X, chunk.Y + 1, chunk.Z, chunk.LOD));
        affectedChunks.add(world.getChunk(chunk.X, chunk.Y, chunk.Z + 1, chunk.LOD));
    }

    @Override
    public ArrayList<Chunk> getAffectedChunks() {
        return affectedChunks;
    }

    @Override
    public Structure getStructure() {
        return AssetManager.get(new StructureIdentifier("SAMPLE_CHUNK"));
    }

    @Override
    @MainThread
    public Structure getHeldStructure() {
        return AssetManager.get(new StructureIdentifier("MINI_BLUEPRINT"));
    }

    @Override
    public Matrix4f getModelMatrixWhenHeld(Vector3f handPosition, long currentGameTick, float gameTickFraction) {
        return Item.getSimpleHeldModelMatrix(handPosition);
    }

    @Override
    public boolean allowBreak() {
        return false;
    }

    @Override
    public boolean intersectsAABB(Vector3l position, Vector3l min, Vector3l max) {
        return false;
    }

    @Override
    public void offsetPosition(Vector3l position, int targetedSide) {
        position.x &= ~CHUNK_SIZE_MASK;
        position.y &= ~CHUNK_SIZE_MASK;
        position.z &= ~CHUNK_SIZE_MASK;
    }

    @Override
    public void spawnParticles(Vector3l position) {
    }

    @Override
    public void playSounds(Vector3l position) {

    }

    @Override
    public int getPreferredSize() {
        return CHUNK_SIZE;
    }

    private final ArrayList<Chunk> affectedChunks = new ArrayList<>();
    private Structure toPlaceChunk;
}
