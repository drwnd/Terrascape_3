package game.server.generation;

import core.rendering_api.Debug;
import core.utils.WorkerThread;

import game.player.rendering.Mesh;
import game.player.rendering.MeshCollector;
import game.player.rendering.MeshGenerator;
import game.server.*;
import game.settings.IntSettings;
import game.utils.Status;
import game.utils.Utils;

import java.util.concurrent.Callable;
import java.util.concurrent.Future;

record ChunkColumnMesher(long chunkX, long playerChunkY, long chunkZ, int lod,
                         Future<Chunk[]> center, Future<Chunk[]> north, Future<Chunk[]> west, Future<Chunk[]> south, Future<Chunk[]> east)
        implements Callable<Mesh[]> {

    @Override
    @WorkerThread
    public Mesh[] call() {
        Chunk[] center, north, west, south, east;
        try {
            center = this.center.get();
            north = this.north.get();
            west = this.west.get();
            south = this.south.get();
            east = this.east.get();
        } catch (Exception exception) {
            return null;
        }
        MeshGenerator meshGenerator = new MeshGenerator();
        Mesh[] meshes = new Mesh[Game.getWorld().RENDERED_WORLD_WIDTH];

        for (long chunkY = playerChunkY - IntSettings.RENDER_DISTANCE.value(); chunkY != playerChunkY + IntSettings.RENDER_DISTANCE.value() + 1; chunkY++) {
            try {
                Mesh mesh = generateMesh(meshGenerator, chunkY, center, north, west, south, east);
                meshes[(int) chunkY & Game.getWorld().RENDERED_WORLD_WIDTH_MASK] = mesh;
            } catch (Exception exception) {
                Debug.err("Meshing:");
                Debug.err(exception.getClass());
                Debug.err(exception);
                Debug.err("%d %d %d%n", chunkX, chunkY, chunkZ);
            }
        }
        return meshes;
    }

    @WorkerThread
    private Mesh generateMesh(MeshGenerator generator, long chunkY,
                              Chunk[] center, Chunk[] north, Chunk[] west, Chunk[] south, Chunk[] east) {
        int chunkIndex = Utils.getChunkIndex(chunkX, chunkY, chunkZ, lod);
        int mask = Game.getWorld().RENDERED_WORLD_WIDTH_MASK;
        ChunkID expectedId = new ChunkID(chunkX, chunkY, chunkZ, lod);

        MeshCollector meshCollector = Game.getPlayer().getMeshCollector();
        Chunk chunk = center[(int) chunkY & mask];
        Chunk northChunk = north[(int) chunkY & mask];
        Chunk topChunk = center[(int) chunkY + 1 & mask];
        Chunk westChunk = west[(int) chunkY & mask];
        Chunk southChunk = south[(int) chunkY & mask];
        Chunk bottomChunk = center[(int) chunkY - 1 & mask];
        Chunk eastChunk = east[(int) chunkY & mask];
        ChunkNeighbors neighbors = new ChunkNeighbors(northChunk, topChunk, westChunk, southChunk, bottomChunk, eastChunk);

        //TODO remove this block
        if (!northChunk.ID.equals(chunkX, chunkY, chunkZ + 1)) throw new IllegalStateException();
        if (!topChunk.ID.equals(chunkX, chunkY + 1, chunkZ)) throw new IllegalStateException();
        if (!westChunk.ID.equals(chunkX + 1, chunkY, chunkZ)) throw new IllegalStateException();
        if (!southChunk.ID.equals(chunkX, chunkY, chunkZ - 1)) throw new IllegalStateException();
        if (!bottomChunk.ID.equals(chunkX, chunkY - 1, chunkZ)) throw new IllegalStateException();
        if (!eastChunk.ID.equals(chunkX - 1, chunkY, chunkZ)) throw new IllegalStateException();

        boolean shouldGenerateMesh = false;
        if (chunk == null)
            Debug.err("to mesh chunk is null %d %d %d %d%n", chunkX, chunkY, chunkZ, lod);
        else if (!chunk.ID.equals(expectedId))
            Debug.err("Chunk has wrong ID %d %d %d %d is %s should be %s%n", chunkX, chunkY, chunkZ, lod, chunk.ID, expectedId);
        else if (chunk.getGenerationStatus() != Status.DONE)
            Debug.err("to mesh chunk hasn't been generated %s%d %d %d %d%n", chunk.getGenerationStatus().name(), chunkX, chunkY, chunkZ, lod);
        else if (neighbors.areUnGenerated())
            Debug.err("Chunk neighbors aren't generated %d %d %d %d%n", chunkX, chunkY, chunkZ, lod);
        else shouldGenerateMesh = !meshCollector.isMeshed(chunkIndex, lod);

        return shouldGenerateMesh ? generator.generateMesh(chunk, neighbors) : null;
    }
}
