package game.server;

import core.assets.CoreSounds;
import core.rendering_api.CrashAction;
import core.rendering_api.CrashCallback;
import core.rendering_api.Debug;
import core.settings.CoreFloatSettings;
import core.settings.CoreOptionSettings;
import core.settings.optionSettings.ColorOption;
import core.settings.optionSettings.LogMessages;
import core.sound.Sound;
import core.utils.Vector3l;
import core.utils.MainThread;

import game.entities.Entity;
import game.player.Player;
import game.player.interaction.Placeable;
import game.player.rendering.MeshCollector;
import game.server.command.Command;
import game.server.command.CommandResult;
import game.server.generation.ChunkGenerator;
import game.server.saving.ChunkSaver;
import game.settings.FloatSettings;
import game.settings.IntSettings;
import game.settings.ToggleSettings;
import game.utils.Position;
import game.utils.ServerThread;
import game.utils.Utils;

import java.awt.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public final class Server implements CrashCallback {

    public static final int TARGET_TPS = 20;
    public static final int NANOSECONDS_PER_SECOND = 1_000_000_000;

    @MainThread
    public Server(long currentGameTick, float dayTime, ArrayList<ChatMessage> messages) {
        this.currentGameTick = currentGameTick;
        this.dayTime = dayTime;
        this.messages = messages;
    }

    @SuppressWarnings("CopyConstructorMissesField") // executor is shutdown and cannot be used, and generatorRestartScheduled is true by default
    @MainThread
    public Server(Server oldServer) {
        oldServer.cleanUp();
        currentGameTick = oldServer.currentGameTick;
        dayTime = oldServer.dayTime;
        messages = oldServer.messages;
    }


    @Override
    @MainThread
    public CrashAction notify(Exception exception) {
        if (CoreOptionSettings.LOG_MESSAGES.value() != LogMessages.NONE) sendServerMessage(exception.toString(), ColorOption.RED);
        return CrashAction.PRINT;
    }

    @MainThread
    public static void loadImmediateSurroundings() {
        ChunkGenerator.loadImmediateSurroundings();
    }

    @ServerThread
    public static void unloadDistantChunks(Vector3l playerChunkPosition) {
        MeshCollector meshCollector = Game.getPlayer().getMeshCollector();
        ChunkSaver saver = new ChunkSaver();

        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) {
            long lodPlayerX = playerChunkPosition.x >> lod;
            long lodPlayerY = playerChunkPosition.y >> lod;
            long lodPlayerZ = playerChunkPosition.z >> lod;

            for (Chunk chunk : Game.getWorld().getLod(lod)) {
                if (chunk == null) continue;

                if (Utils.outsideRenderKeepDistance(lodPlayerX, lodPlayerY, lodPlayerZ, chunk.X, chunk.Y, chunk.Z, chunk.LOD))
                    meshCollector.removeMesh(chunk.INDEX, chunk.LOD);

                if (Utils.outsideChunkKeepDistance(lodPlayerX, lodPlayerY, lodPlayerZ, chunk.X, chunk.Y, chunk.Z, chunk.LOD)) {
                    Game.getWorld().setNull(chunk.INDEX, chunk.LOD);
                    if (chunk.isModified()) saver.save(chunk, ChunkSaver.getSaveFileLocation(chunk.ID));
                }
            }
        }
    }

    @MainThread
    public static void unloadAll() {
        ChunkSaver saver = new ChunkSaver();

        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++)
            for (Chunk chunk : Game.getWorld().getLod(lod)) {
                if (chunk == null) continue;
                Game.getWorld().setNull(chunk.INDEX, chunk.LOD);
                if (chunk.isModified()) saver.save(chunk, ChunkSaver.getSaveFileLocation(chunk.ID));
            }
    }


    public float getCurrentGameTickFraction() {
        long currentGameTickDuration = System.nanoTime() - gameTickStartTime;
        return (float) ((double) currentGameTickDuration / NANOSECONDS_PER_GAME_TICK);
    }

    public long getCurrentGameTick() {
        return currentGameTick;
    }

    public float getDayTime() {
        return dayTime;
    }

    public void setDayTime(float dayTime) {
        this.dayTime = dayTime;
    }

    public void spawnEntity(Entity entity) {
        synchronized (toSpawnEntities) {
            toSpawnEntities.add(entity);
        }
    }

    public void killEntity(Entity entity) {
        synchronized (toKillEntities) {
            toKillEntities.add(entity);
        }
    }

    @ServerThread
    public boolean requestBreakPlaceInteraction(Vector3l position, Placeable placeable, int side) {
        placeable.offsetPosition(position, side);

        Player player = Game.getPlayer();
        if (!ToggleSettings.NO_CLIP.value() && placeable.intersectsAABB(position, player.getMinCoordinate(), player.getMaxCoordinate())) return false;

        placeable.playSounds(position);
        placeable.spawnParticles(position);

        MeshCollector meshCollector = player.getMeshCollector();
        for (int lod = 0, lodCount = Game.getWorld().LOD_COUNT; lod < lodCount; lod++) placeable.place(position, lod);
        for (Chunk chunk : placeable.getAffectedChunks()) {
            if (chunk == null) continue;
            meshCollector.setMeshed(false, chunk.INDEX, chunk.LOD);
        }
        synchronized (generator) {
            generatorRestartScheduled = true;
        }
        return true;
    }

    @MainThread
    public void pauseTicks() {
        if (executor != null) executor.shutdownNow();
        executor = null;
    }

    @MainThread
    public void startTicks() {
        if (executor != null) return;
        executor = Executors.newSingleThreadScheduledExecutor();
        executor.scheduleAtFixedRate(this::executeGameTickCatchException, 0, NANOSECONDS_PER_GAME_TICK, TimeUnit.NANOSECONDS);
    }

    @MainThread
    void cleanUp() {
        generator.cleanUp();
        pauseTicks();
    }

    public void scheduleGeneratorRestart() {
        synchronized (generator) {
            generatorRestartScheduled = true;
        }
    }

    @MainThread
    public void sendPlayerMessage(String message) {
        if (message == null || message.isEmpty()) return;
        synchronized (messages) {
            messages.add(new ChatMessage(message, Sender.PLAYER, ColorOption.WHITE));
        }

        if (message.charAt(0) != '/') return;
        CommandResult result = Command.execute(message);

        if (!result.successful()) {
            sendServerMessage(result.reason(), ColorOption.RED);
            Sound.playUI(CoreSounds.BUTTON_FAILURE, CoreFloatSettings.UI_AUDIO);
        }
    }

    public ArrayList<ChatMessage> getMessages() {
        synchronized (messages) {
            return new ArrayList<>(messages);
        }
    }

    public void sendServerMessage(String message, ColorOption color) {
        synchronized (messages) {
            messages.add(new ChatMessage(message, Sender.SERVER, color));
        }
    }

    public void removeOldChatMessages(int maxMessageCount) {
        synchronized (messages) {
            int toRemoveMessagesCount = messages.size() - maxMessageCount;
            if (toRemoveMessagesCount <= 0) return;
            for (int index = 0; index < maxMessageCount; index++) messages.set(index, messages.get(index + toRemoveMessagesCount));
            for (int removedMessageIndex = 0; removedMessageIndex < toRemoveMessagesCount; removedMessageIndex++) messages.removeLast();
        }
    }

    public void addFunction(Function function, Object identifier) {
        synchronized (functions) {
            functions.put(identifier, function);
        }
    }

    public Function removeFunction(Object identifier) {
        synchronized (functions) {
            return functions.remove(identifier);
        }
    }


    @ServerThread
    private void executeGameTickCatchException() {
        try {
            synchronized (this) {
                gameTickStartTime = System.nanoTime();
                currentGameTick++;
                incrementTime();
            }
            executeGameTick();
        } catch (Exception exception) {
            Debug.err(exception);
            if (CoreOptionSettings.LOG_MESSAGES.value() != LogMessages.NONE) sendServerMessage(exception.toString(), ColorOption.RED);
        }
    }

    @ServerThread
    private void executeGameTick() {
        Position oldPlayerPosition = Game.getPlayer().getPosition();
        synchronized (Game.getWorld().entities) {
            synchronized (toSpawnEntities) {
                Game.getWorld().entities.addAll(toSpawnEntities);
                toSpawnEntities.clear();
            }
            synchronized (toKillEntities) {
                for (Entity entity : toKillEntities) entity.kill();
                Game.getWorld().entities.removeAll(toKillEntities);
                toKillEntities.clear();
            }
            for (Entity entity : Game.getWorld().entities) entity.updateGameTick();
        }
        Position newPlayerPosition = Game.getPlayer().getPosition();

        synchronized (functions) {
            for (Iterator<Function> iterator = functions.values().iterator(); iterator.hasNext(); ) {
                boolean shouldRemove = !iterator.next().run();
                if (shouldRemove) iterator.remove();
            }
        }

        synchronized (generator) {
            boolean restart = (!oldPlayerPosition.sharesChunkWith(newPlayerPosition) || generatorRestartScheduled) && ToggleSettings.CULLING_COMPUTATION.value();
            generator.updateGameTick(restart);
            generatorRestartScheduled = false;
        }

        removeOldChatMessages(IntSettings.MAX_CHAT_MESSAGE_COUNT.value());
    }

    private void incrementTime() {
        dayTime += FloatSettings.TIME_SPEED.value();
        if (dayTime > 1.0F) dayTime -= 2.0F;
    }

    private long currentGameTick;
    private float dayTime;

    private ScheduledExecutorService executor = null;
    private final ArrayList<ChatMessage> messages;
    private final ChunkGenerator generator = new ChunkGenerator();
    private final HashMap<Object, Function> functions = new HashMap<>();
    private final ArrayList<Entity> toSpawnEntities = new ArrayList<>(), toKillEntities = new ArrayList<>();

    private long gameTickStartTime;
    private boolean generatorRestartScheduled = true;

    private static final int NANOSECONDS_PER_GAME_TICK = NANOSECONDS_PER_SECOND / TARGET_TPS;
}
