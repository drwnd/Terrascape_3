package game.server;

import core.assets.AssetManager;
import core.rendering_api.Debug;
import game.player.Player;
import core.rendering_api.Window;
import game.server.material.Material;
import game.server.saving.ChunkSaver;
import game.server.saving.PlayerSaver;
import game.server.saving.ServerSaver;
import game.server.saving.WorldSaver;
import game.settings.IntSettings;
import core.utils.MainThread;

public final class Game {

    static {
        AssetManager.addDeleteAllCallback(() -> {
            if (Game.getPlayer() == null || Game.getServer() == null) return;

            Server.unloadAll();
            Game.getPlayer().getMeshCollector().removeAll();
            Game.getServer().scheduleGeneratorRestart();
        });
    }

    @MainThread
    public static void play(World toPlayWorld) {
        String worldName = toPlayWorld.fileName;
        Material.loadMaterials();

        world = new World(toPlayWorld);
        server = new ServerSaver().load(ServerSaver.getSaveFileLocation(worldName));
        player = new PlayerSaver().load(PlayerSaver.getSaveFileLocation(worldName));

        World.init();
        server.startTicks();
        Window.setCrashCallback(server);
    }

    @MainThread
    public static void quit() {
        Window.popRenderable();
        cleanUp();
        Window.popRenderable();

        player = null;
        world = null;
        server = null;
    }

    @MainThread
    public static void cleanUp() {
        if (world == null) return;
        String worldName = world.fileName;
        new PlayerSaver().save(player, PlayerSaver.getSaveFileLocation(worldName));
        new ServerSaver().save(server, ServerSaver.getSaveFileLocation(worldName));
        new WorldSaver().save(world, WorldSaver.getSaveFileLocation(worldName));

        world.cleanUp();
        player.cleanUp();
        server.cleanUp();
    }

    @MainThread
    public static void updateRenderDistance(int oldRenderDistance) {
        if (world == null || oldRenderDistance == IntSettings.RENDER_DISTANCE.value()) return;
        server = new Server(server);
        player.getMeshCollector().uploadMeshes(Integer.MAX_VALUE);
        world = new World(world, true);
        player.updateRenderDistance();

        server.startTicks();
    }

    @MainThread
    public static void updateLodCount(int oldLodCount) {
        if (world == null || oldLodCount == IntSettings.LOD_COUNT.value()) return;
        server = new Server(server);
        player.getMeshCollector().uploadMeshes(Integer.MAX_VALUE);
        world = new World(world, false);
        player.updateLodCount();

        if (oldLodCount < IntSettings.LOD_COUNT.value()) ChunkSaver.generateHigherLODs(oldLodCount, IntSettings.LOD_COUNT.value(), true);
        else World.deleteHigherLODs(IntSettings.LOD_COUNT.value());

        server.startTicks();
    }


    public static Player getPlayer() {
        return player;
    }

    public static World getWorld() {
        return world;
    }

    public static Server getServer() {
        return server;
    }

    @MainThread
    public static boolean setTemporaryWorld(World world) {
        if (Game.world != null || player != null || server != null) {
            Debug.err("Cannot set temporary World. The Game might be running");
            return false;
        }
        Game.world = new World(world);
        return true;
    }

    @MainThread
    public static void removeTemporaryWorld() {
        if (player != null || server != null) {
            Debug.err("Cannot remove temporary World. The Game might be running");
            return;
        }
        world = null;
    }


    private static Player player;
    private static World world;
    private static Server server;
}
