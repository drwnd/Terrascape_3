package game.server.generation;

import core.rendering_api.Debug;
import core.utils.MathUtils;
import core.utils.Vector3l;
import core.utils.MainThread;

import game.player.rendering.Mesh;
import game.player.rendering.MeshCollector;
import game.server.*;
import game.settings.IntSettings;
import game.utils.ServerThread;
import game.utils.Status;
import game.utils.Utils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.concurrent.*;

import static game.utils.Constants.*;

public final class ChunkGenerator {

    @MainThread
    public ChunkGenerator() {
        executor = (ThreadPoolExecutor) Executors.newFixedThreadPool(IntSettings.GENERATION_THREADS.value());
        width = MathUtils.nextLargestPowOf2(IntSettings.RENDER_DISTANCE.value() * 2 + 3);
        mask = width - 1;
        int lodCount = IntSettings.LOD_COUNT.value();
        chunkFutures = new Future[lodCount][width * width];
        chunksValid = new boolean[lodCount][width * width];
    }

    @MainThread
    public static void loadImmediateSurroundings() {
        Vector3l playerPosition = Game.getPlayer().getPosition().longPosition();

        long playerChunkX = playerPosition.x >>> CHUNK_SIZE_BITS;
        long playerChunkY = playerPosition.y >>> CHUNK_SIZE_BITS;
        long playerChunkZ = playerPosition.z >>> CHUNK_SIZE_BITS;

        try (ThreadPoolExecutor executor = (ThreadPoolExecutor) Executors.newFixedThreadPool(IntSettings.GENERATION_THREADS.value())) {
            ArrayList<Future<Chunk[]>> futures = new ArrayList<>(9);
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX + 0, playerChunkY, playerChunkZ + 1, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX + 0, playerChunkY, playerChunkZ + 0, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX + 0, playerChunkY, playerChunkZ - 1, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX + 1, playerChunkY, playerChunkZ + 1, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX + 1, playerChunkY, playerChunkZ + 0, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX + 1, playerChunkY, playerChunkZ - 1, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX - 1, playerChunkY, playerChunkZ + 1, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX - 1, playerChunkY, playerChunkZ + 0, 0)));
            futures.add(executor.submit(new ChunkColumnGenerator(playerChunkX - 1, playerChunkY, playerChunkZ - 1, 0)));

            World world = Game.getWorld();
            for (Future<Chunk[]> future : futures) handleChunkResult(future.get(), world);
            executor.shutdown();
            //noinspection ResultOfMethodCallIgnored
            executor.awaitTermination(250, TimeUnit.MILLISECONDS);

        } catch (InterruptedException | ExecutionException exception) {
            Debug.err("Executor failed to generate immediate surroundings.");
            Debug.err(exception);
        }
    }

    @ServerThread
    public void updateGameTick(boolean restart) {
        MeshCollector meshCollector = Game.getPlayer().getMeshCollector();
        for (Iterator<Future<Mesh[]>> iterator = meshFutures.iterator(); iterator.hasNext(); ) {
            Future<Mesh[]> future = iterator.next();

            if (future == null) continue;

            Future.State state = future.state();
            if (state != Future.State.RUNNING) iterator.remove();
            if (state != Future.State.SUCCESS) continue;

            Mesh[] meshes = future.resultNow();
            handleMeshResult(meshes, meshCollector);
        }

        World world = Game.getWorld();
        for (int lod = 0; lod < chunkFutures.length; lod++)
            for (int index = 0; index < chunkFutures[lod].length; index++) {
                if (chunksValid[lod][index]) continue;
                Future<Chunk[]> future = chunkFutures[lod][index];
                if (future == null) continue;

                Future.State state = future.state();
                if (state == Future.State.FAILED || state == Future.State.CANCELLED) chunkFutures[lod][index] = null;
                if (state != Future.State.SUCCESS) continue;

                Chunk[] chunks = future.resultNow();
                handleChunkResult(lod, index, chunks, world);
            }

        if (restart) restart();
    }

    @MainThread
    public void cleanUp() {
        synchronized (executor) {
            cancelAllFutures();
            executor.shutdown();

            try {
                //noinspection ResultOfMethodCallIgnored
                executor.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS);
            } catch (InterruptedException exception) {
                Debug.err("Crashed while awaiting termination");
                Debug.err(exception);
            }
        }
    }


    @ServerThread
    private void restart() {
        Vector3l playerChunkPosition = Game.getPlayer().getPosition().getChunkCoordinate();
        synchronized (executor) {
            if (executor.isTerminating() || executor.isTerminated() || executor.isShutdown()) return;
            cancelWaitAndClear();
            Server.unloadDistantChunks(playerChunkPosition);
            submitTasks(playerChunkPosition.x, playerChunkPosition.y, playerChunkPosition.z);
        }
    }

    @ServerThread
    private void submitTasks(long playerChunkX, long playerChunkY, long playerChunkZ) {
        resizeExecutorPool();
        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) {
            long lodPlayerX = playerChunkX >> lod;
            long lodPlayerY = playerChunkY >> lod;
            long lodPlayerZ = playerChunkZ >> lod;

            for (int ring = 0; ring <= IntSettings.RENDER_DISTANCE.value() + 1; ring++) {
                submitRingGeneration(lodPlayerX, lodPlayerY, lodPlayerZ, ring, lod);
                submitRingMeshing(lodPlayerX, lodPlayerY, lodPlayerZ, ring - 1, lod);
            }
        }
    }

    @ServerThread
    private void submitRingMeshing(long playerChunkX, long playerChunkY, long playerChunkZ, int ring, int lod) {
        if (ring < 0) return;
        if (ring == 0) {
            submitColumnMeshing(playerChunkX, playerChunkY, playerChunkZ, lod);
            return;
        }

        for (int chunkX = -ring; chunkX < ring; chunkX++) submitColumnMeshing(chunkX + playerChunkX, playerChunkY, ring + playerChunkZ, lod);
        for (int chunkZ = ring; chunkZ > -ring; chunkZ--) submitColumnMeshing(ring + playerChunkX, playerChunkY, chunkZ + playerChunkZ, lod);
        for (int chunkX = ring; chunkX > -ring; chunkX--) submitColumnMeshing(chunkX + playerChunkX, playerChunkY, -ring + playerChunkZ, lod);
        for (int chunkZ = -ring; chunkZ < ring; chunkZ++) submitColumnMeshing(-ring + playerChunkX, playerChunkY, chunkZ + playerChunkZ, lod);
    }

    @ServerThread
    private void submitRingGeneration(long playerChunkX, long playerChunkY, long playerChunkZ, int ring, int lod) {
        if (ring == 0) {
            submitColumnGeneration(playerChunkX, playerChunkY, playerChunkZ, lod);
            return;
        }

        for (int chunkX = -ring; chunkX < ring; chunkX++) submitColumnGeneration(chunkX + playerChunkX, playerChunkY, ring + playerChunkZ, lod);
        for (int chunkZ = ring; chunkZ > -ring; chunkZ--) submitColumnGeneration(ring + playerChunkX, playerChunkY, chunkZ + playerChunkZ, lod);
        for (int chunkX = ring; chunkX > -ring; chunkX--) submitColumnGeneration(chunkX + playerChunkX, playerChunkY, -ring + playerChunkZ, lod);
        for (int chunkZ = -ring; chunkZ < ring; chunkZ++) submitColumnGeneration(-ring + playerChunkX, playerChunkY, chunkZ + playerChunkZ, lod);
    }

    @ServerThread
    private void submitColumnGeneration(long chunkX, long playerChunkY, long chunkZ, int lod) {
        if (columnRequiresGeneration(chunkX, playerChunkY, chunkZ, lod)) {
            Future<Chunk[]> future = executor.submit(new ChunkColumnGenerator(chunkX, playerChunkY, chunkZ, lod));
            chunkFutures[lod][getFutureIndex(chunkX, chunkZ)] = future;
        } else chunksValid[lod][getFutureIndex(chunkX, chunkZ)] = true;
    }

    @ServerThread
    private void submitColumnMeshing(long chunkX, long playerChunkY, long chunkZ, int lod) {
        if (!columnRequiresMeshing(chunkX, playerChunkY, chunkZ, lod)) return;
        Future<Mesh[]> future = executor.submit(new ChunkColumnMesher(chunkX, playerChunkY, chunkZ, lod,
                getChunkFuture(chunkX + 0, chunkZ + 0, lod),
                getChunkFuture(chunkX + 0, chunkZ + 1, lod),
                getChunkFuture(chunkX + 1, chunkZ + 0, lod),
                getChunkFuture(chunkX + 0, chunkZ - 1, lod),
                getChunkFuture(chunkX - 1, chunkZ + 0, lod)));
        meshFutures.add(future);
    }

    @ServerThread
    private Future<Chunk[]> getChunkFuture(long chunkX, long chunkZ, int lod) {
        int index = getFutureIndex(chunkX, chunkZ);
        Future<Chunk[]> chunkFuture = chunkFutures[lod][index];
        if (chunkFuture != null) return chunkFuture;

        chunkFuture = new KnownChunksFuture(getKnownChunks(chunkX, chunkZ, lod));
        return chunkFutures[lod][index] = chunkFuture;
    }

    @ServerThread
    private void resizeExecutorPool() {
        int currentPoolSize = executor.getCorePoolSize();
        int desiredPoolSize = IntSettings.GENERATION_THREADS.value();

        if (currentPoolSize < desiredPoolSize) {
            executor.setMaximumPoolSize(desiredPoolSize);
            executor.setCorePoolSize(desiredPoolSize);
        }
        if (currentPoolSize > desiredPoolSize) {
            executor.setCorePoolSize(desiredPoolSize);
            executor.setMaximumPoolSize(desiredPoolSize);
        }
    }

    private int getFutureIndex(long chunkX, long chunkZ) {
        return (int) (chunkX & mask) * width + (int) (chunkZ & mask);
    }

    private Chunk[] getKnownChunks(long chunkX, long chunkZ, int lod) {
        Chunk[] chunks = new Chunk[width];
        World world = Game.getWorld();
        for (int chunkY = 0; chunkY < width; chunkY++) chunks[chunkY] = world.getChunk(chunkX, chunkY, chunkZ, lod);
        return chunks;
    }

    @ServerThread
    private void cancelWaitAndClear() {
        cancelQueuedTasksAndWait();

        for (int lod = 0; lod < chunkFutures.length; lod++)
            for (int chunkIndex = 0; chunkIndex < chunkFutures[lod].length; chunkIndex++) {
                Future<Chunk[]> future = chunkFutures[lod][chunkIndex];
                if (future == null) continue;
                Chunk[] chunks = getIfDone(future);
                handleChunkResult(lod, chunkIndex, chunks, Game.getWorld());
            }

        for (Future<Mesh[]> future : meshFutures) {
            Mesh[] meshes = getIfDone(future);
            handleMeshResult(meshes, Game.getPlayer().getMeshCollector());
        }

        meshFutures.clear();
        for (Future<Chunk[]>[] futures : chunkFutures) Arrays.fill(futures, null);
        for (boolean[] booleans : chunksValid) Arrays.fill(booleans, false);
    }

    private void cancelQueuedTasksAndWait() {
        for (Runnable task : executor.getQueue())
            if (task instanceof Future<?> future) future.cancel(false);
        executor.getQueue().clear();

        boolean interrupted = false;
        try {
            for (Future<Chunk[]>[] futures : chunkFutures)
                for (Future<Chunk[]> future : futures)
                    if (future != null) interrupted |= wait(future);
            for (Future<?> future : meshFutures) interrupted |= wait(future);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private static boolean wait(Future<?> future) {
        boolean interrupted = false;
        while (true) {
            try {
                future.get();
                break;
            } catch (InterruptedException exception) {
                interrupted = true;
            } catch (ExecutionException | CancellationException exception) {
                break;
            }
        }
        return interrupted;
    }

    private static <T> T getIfDone(Future<T> future) {
        try {
            return future.get();
        } catch (Exception _) {
            return null;
        }
    }

    @ServerThread
    private static void handleMeshResult(Mesh[] meshes, MeshCollector meshCollector) {
        if (meshes == null) return;
        for (Mesh mesh : meshes) {
            if (mesh == null) continue;
            meshCollector.queueMesh(mesh);
            meshCollector.setMeshed(true, mesh.chunkIndex(), mesh.lod());
        }
    }

    @ServerThread
    private void handleChunkResult(int lod, int index, Chunk[] chunks, World world) {
        if (chunks == null) return;
        chunksValid[lod][index] = true;
        handleChunkResult(chunks, world);
    }

    private static void handleChunkResult(Chunk[] chunks, World world) {
        for (Chunk chunk : chunks) {
            if (chunk == null) continue;
            world.storeChunk(chunk);
        }
    }

    private void cancelAllFutures() {
        for (Future<Chunk[]>[] futures : chunkFutures)
            for (Future<Chunk[]> future : futures)
                if (future != null) future.cancel(true);

        for (Future<Mesh[]> future : meshFutures) future.cancel(true);
    }

    @ServerThread
    private static boolean columnRequiresGeneration(long chunkX, long playerChunkY, long chunkZ, int lod) {
        World world = Game.getWorld();
        for (long chunkY = playerChunkY - IntSettings.RENDER_DISTANCE.value() - 1; chunkY != playerChunkY + IntSettings.RENDER_DISTANCE.value() + 2; chunkY++)
            if (world.getGenerationStatus(chunkX, chunkY, chunkZ, lod) == Status.NOT_STARTED) return true;
        return false;
    }

    @ServerThread
    private static boolean columnRequiresMeshing(long chunkX, long playerChunkY, long chunkZ, int lod) {
        World world = Game.getWorld();
        MeshCollector meshCollector = Game.getPlayer().getMeshCollector();
        for (long chunkY = playerChunkY - IntSettings.RENDER_DISTANCE.value(); chunkY != playerChunkY + IntSettings.RENDER_DISTANCE.value() + 1; chunkY++) {
            int chunkIndex = Utils.getChunkIndex(chunkX, chunkY, chunkZ);
            Chunk chunk = world.getChunk(chunkIndex, lod);
            if (chunk == null || !meshCollector.isMeshed(chunkIndex, lod)) return true;
        }
        return false;
    }

    private final int width, mask;
    private final boolean[][] chunksValid;
    private final Future<Chunk[]>[][] chunkFutures;
    private final ArrayList<Future<Mesh[]>> meshFutures = new ArrayList<>();
    private final ThreadPoolExecutor executor;
}
