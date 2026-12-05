package game.server.generation;

import core.rendering_api.Debug;
import core.utils.WorkerThread;

import game.server.Chunk;
import game.server.Game;
import game.server.saving.ChunkSaver;
import game.settings.IntSettings;
import game.utils.Status;

import java.util.concurrent.Callable;

record ChunkColumnGenerator(long chunkX, long playerChunkY, long chunkZ, int lod) implements Callable<Chunk[]> {

    @Override
    @WorkerThread
    public Chunk[] call() {
        Chunk[] chunks = new Chunk[Game.getWorld().RENDERED_WORLD_WIDTH];
        GenerationData generationData;
        ChunkSaver saver = new ChunkSaver();

        try {
            generationData = new GenerationData(chunkX, chunkZ, lod);
        } catch (Exception exception) {
            Debug.err("Failed to create GenerationData");
            Debug.err(exception.getClass());
            Debug.err(exception);
            Debug.err("X:%d Z:%d%n", chunkX, chunkZ);
            return chunks;
        }

        for (long chunkY = playerChunkY - IntSettings.RENDER_DISTANCE.value() - 1; chunkY != playerChunkY + IntSettings.RENDER_DISTANCE.value() + 2; chunkY++) {
            try {
                Chunk chunk = generateChunk(saver, chunkY, generationData);
                chunks[(int) chunkY & Game.getWorld().RENDERED_WORLD_WIDTH_MASK] = chunk;
            } catch (Exception exception) {
                Debug.err("Generation:");
                Debug.err(exception.getClass());
                Debug.err(exception);
                Debug.err("%d %d %d%n", chunkX, chunkY, chunkZ);
            }
        }
        return chunks;
    }

    @WorkerThread
    private Chunk generateChunk(ChunkSaver saver, long chunkY, GenerationData generationData) {
        Chunk chunk = saver.load(chunkX, chunkY, chunkZ, lod);
        Status generationStatus = chunk.getGenerationStatus();
        if (generationStatus == Status.IN_PROGRESS) throw new IllegalStateException("Attempting to generate chunk that is already IN_PROGRESS");
        if (generationStatus != Status.NOT_STARTED) return chunk;
        WorldGeneration.generate(chunk, generationData);
        return chunk;
    }
}
