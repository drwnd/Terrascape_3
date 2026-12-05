package game.server.generation;

import game.server.Chunk;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public record KnownChunksFuture(Chunk[] chunks) implements Future<Chunk[]> {

    @Override
    public boolean cancel(boolean mayInterruptIfRunning) {
        return false;
    }

    @Override
    public boolean isCancelled() {
        return false;
    }

    @Override
    public boolean isDone() {
        return true;
    }

    @Override
    public Chunk[] get() throws InterruptedException, ExecutionException {
        return chunks;
    }

    @Override
    public Chunk[] get(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
        return chunks;
    }
}
