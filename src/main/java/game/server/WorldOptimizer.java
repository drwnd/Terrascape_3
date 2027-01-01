package game.server;

import core.rendering_api.Debug;
import core.utils.FileManager;

import game.server.generation.WorldGeneration;
import game.server.saving.ChunkSaver;
import game.settings.IntSettings;
import game.settings.ToggleSettings;

import core.utils.MainThread;
import core.utils.WorkerThread;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class WorldOptimizer {

    @MainThread
    public static void optimize(World world) {
        if (!Game.setTemporaryWorld(world)) return;

        long start = System.nanoTime();
        deleteHigherLODs();
        Debug.log("Deleted higher LODs. Took %sms%n", (System.nanoTime() - start) / 1_000_000);

        start = System.nanoTime();
        int deletedChunkCount = deleteRedundantChunks();
        Debug.log("Deleted %s redundant chunks. Took %sms%n", deletedChunkCount, (System.nanoTime() - start) / 1_000_000);

        ChunkSaver.generateHigherLODs(1, IntSettings.LOD_COUNT.value(), false);
        Game.removeTemporaryWorld();
    }

    @MainThread
    private static void deleteHigherLODs() {
        World.deleteHigherLODs(0);
    }

    @MainThread
    private static int deleteRedundantChunks() {
        File[] chunkFiles = FileManager.getChildren(ChunkSaver.getSaveFileLocation(0));
        ArrayList<ChunkChecker> tasks = new ArrayList<>(chunkFiles.length);

        for (File chunkFile : chunkFiles) {
            if (chunkFile == null) continue;
            tasks.add(new ChunkChecker(chunkFile));
        }

        List<Future<Boolean>> futures;
        try (ExecutorService executor = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors())) {
            futures = executor.invokeAll(tasks);
        } catch (Exception exception) {
            Debug.err(exception);
            return -1;
        }

        int counter = 0;
        for (Future<Boolean> future : futures) if (future.resultNow()) counter++;

        return counter;
    }

    private record ChunkChecker(File chunkFile) implements Callable<Boolean> {

        @Override
        @WorkerThread
        public Boolean call() {
            try {
                ChunkSaver chunkSaver = new ChunkSaver();
                Chunk savedChunk = chunkSaver.load(chunkFile.toPath());
                if (savedChunk == null) {
                    FileManager.delete(chunkFile);
                    return Boolean.TRUE;
                }
                Chunk worldChunk = new Chunk(savedChunk.X, savedChunk.Y, savedChunk.Z, savedChunk.LOD);

                WorldGeneration.generate(worldChunk);
                Game.getWorld().storeChunk(worldChunk);

                byte[] savedData = savedChunk.getMaterials().getBytes();
                byte[] worldData = worldChunk.getMaterials().getBytes();

                if (!Arrays.equals(savedData, worldData)) {
                    if (ToggleSettings.UPDATE_CHUNK_FORMAT_ON_OPTIMIZE.value()) chunkSaver.save(savedChunk, chunkFile.toPath());
                    return Boolean.FALSE;
                }

                Game.getWorld().setNull(worldChunk.INDEX, worldChunk.LOD);
                FileManager.delete(chunkFile);
                return Boolean.TRUE;
            } catch (Exception exception) {
                Debug.err(exception);
                return Boolean.FALSE;
            }
        }
    }
}
