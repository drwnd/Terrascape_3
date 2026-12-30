package game.player.rendering;

import core.assets.AssetManager;
import core.assets.CoreShaders;
import core.rendering_api.Window;
import core.rendering_api.shaders.TextShader;
import core.settings.CoreFloatSettings;
import core.settings.CoreOptionSettings;
import core.settings.OptionSetting;
import core.settings.optionSettings.ColorOption;
import core.settings.optionSettings.FontOption;
import core.settings.optionSettings.Visibility;
import core.sound.Sound;
import core.utils.MathUtils;
import core.utils.StringGetter;
import core.utils.Vector3l;
import core.utils.MainThread;

import game.player.interaction.VoxelTarget;
import game.server.Chunk;
import game.server.Game;
import game.server.Server;
import game.server.generation.MapSample;
import game.server.generation.WorldGeneration;
import game.settings.DebugScreenOptions;
import game.settings.IntSettings;
import game.utils.Position;
import game.utils.Status;

import org.joml.Vector2f;
import org.joml.Vector3f;

import java.awt.*;
import java.util.ArrayList;

import static org.lwjgl.opengl.GL46.*;
import static game.utils.Constants.*;

public record DebugScreenLine(OptionSetting visibility, OptionSetting color, StringGetter string, String name) {

    public boolean shouldShow(boolean debugScreenOpen) {
        return visibility.value() == Visibility.ALWAYS || debugScreenOpen && visibility.value() == Visibility.WHEN_SCREEN_OPEN;
    }

    @MainThread
    public void render(int textLine) {
        Vector2f defaultTextSize = ((FontOption) CoreOptionSettings.FONT.value()).getDefaultTextSize();
        TextShader shader = (TextShader) AssetManager.get(CoreShaders.TEXT);
        shader.bind();

        float lineSeparation = defaultTextSize.y * CoreFloatSettings.TEXT_SIZE.value();
        Vector2f position = new Vector2f(0.0F, 1.0F - textLine * lineSeparation);
        Color color = ((ColorOption) this.color.value()).getColor();

        shader.drawText(position, string.get(), color, false);
    }

    @MainThread
    public static ArrayList<DebugScreenLine> getDebugLines() {
        ArrayList<DebugScreenLine> lines = new ArrayList<>();

        add(lines, DebugScreenOptions.WORLD_NAME, () -> Game.getWorld().name);

        add(lines, DebugScreenOptions.WORLD_TICK_AND_TIME, () -> {
            Server server = Game.getServer();
            return "Current Tick:%d, Current Time:%f".formatted(server.getCurrentGameTick(), Game.getPlayer().getRenderer().getRenderTime(server.getDayTime()));
        });

        add(lines, DebugScreenOptions.FPS, () -> {
            ArrayList<Long> frameTimes = Game.getPlayer().getRenderer().getFrameTimes();
            long maxFrameTime = 0L, minFrameTime = Long.MAX_VALUE, frameTime = Window.getCPUFrameTime();
            long optimizerCPUTime = Game.getPlayer().getRenderer().getRenderingOptimizer().getGetCPUTime();
            for (int index = 0; index < frameTimes.size() - 1; index++) {
                maxFrameTime = Math.max(maxFrameTime, frameTimes.get(index + 1) - frameTimes.get(index));
                minFrameTime = Math.min(minFrameTime, frameTimes.get(index + 1) - frameTimes.get(index));
            }

            int minFrameRate = (int) (1_000_000_000D / maxFrameTime);
            int maxFrameRate = (int) (1_000_000_000D / minFrameTime);

            return "FPS: %d, lowest: %d, highest: %d, Optimizer CPU Time: %dµs, Total CPU Frame Time: %dµs"
                    .formatted(frameTimes.size(), minFrameRate, maxFrameRate, optimizerCPUTime / 1_000L, frameTime / 1_000L);
        });

        add(lines, DebugScreenOptions.TOTAL_MEMORY, () -> {
            long total = Runtime.getRuntime().totalMemory();
            long free = Runtime.getRuntime().freeMemory();
            long used = total - free;

            return "Total Memory: %dMB, used: %dMB, free: %dMB".formatted(total / 1_000_000L, used / 1_000_000L, free / 1_000_000L);
        });

        add(lines, DebugScreenOptions.CHUNK_MEMORY, () -> {
            long memory = 0L;
            int chunks = 0;
            for (int lod = 0; lod < Game.getWorld().LOD_COUNT; lod++)
                for (Chunk chunk : Game.getWorld().getLod(lod)) {
                    if (chunk == null || chunk.getGenerationStatus() != Status.DONE) continue;
                    memory += chunk.getMaterials().getBytes().length;
                    chunks++;
                }
            if (chunks == 0) return "No generated Chunks";
            return "Chunk Memory: %dMB, average: %dB".formatted(memory / 1_000_000L, memory / chunks);
        });

        add(lines, DebugScreenOptions.BUFFER_STORAGE, () -> {
            MemoryAllocator allocator = Game.getPlayer().getMeshCollector().getAllocator();
            int used = allocator.getUsed() / 1000;
            int free = allocator.getFree() / 1000;
            int capacity = allocator.getCapacity() / 1000;
            int highestAllocated = allocator.getHighestAllocated() / 1000;

            return "Capacity:%dKB, Highest Allocated:%dKB, Used: %dKB, Free: %dKB".formatted(capacity, highestAllocated, used, free);
        });

        add(lines, DebugScreenOptions.RENDERED_MODELS, () -> {
            int maxLodCount = IntSettings.LOD_COUNT.max();
            int[] counters = new int[maxLodCount * 3];
            glGetNamedBufferSubData(Game.getPlayer().getRenderer().getRenderingOptimizer().getCounterBuffer(), 0, counters);

            int opaque = 0, transparent = 0, glass = 0;
            for (int lod = 0; lod < Game.getWorld().LOD_COUNT; lod++) {
                opaque += counters[lod];
                transparent += counters[maxLodCount + lod];
                glass += counters[maxLodCount * 2 + lod];
            }

            return "Rendered Opaque Models:%d, Water Models:%d, Glass Models:%d, Entities:%d"
                    .formatted(opaque, transparent, glass, Game.getWorld().entities.size());
        });

        add(lines, DebugScreenOptions.QUEUED_MODELS, () -> {
            MeshCollector meshCollector = Game.getPlayer().getMeshCollector();
            return "Queued Models to upload: %d, delete: %d".formatted(meshCollector.getToUploadModelCount(), meshCollector.getToDeleteModelCount());
        });

        add(lines, DebugScreenOptions.POSITION, () -> {
            Position playerPosition = Game.getPlayer().getPosition();
            return "Position %s, Fraction %s".formatted(playerPosition.intPositionToString(), playerPosition.fractionToString());
        });

        add(lines, DebugScreenOptions.VELOCITY, () -> {
            Vector3f velocity = Game.getPlayer().getMovement().getVelocity();
            return "Velocity %fm/s : [X:%f, Y:%f, Z:%f]".formatted(MathUtils.round(velocity.length() * 20 / 16, 3), MathUtils.round(velocity.x, 3), MathUtils.round(velocity.y, 3), MathUtils.round(velocity.z, 3));
        });

        add(lines, DebugScreenOptions.CHUNK_POSITION, () -> {
            Position playerPosition = Game.getPlayer().getPosition();
            Chunk chunk = Game.getWorld().getChunk(
                    playerPosition.longX >>> CHUNK_SIZE_BITS,
                    playerPosition.longY >>> CHUNK_SIZE_BITS,
                    playerPosition.longZ >>> CHUNK_SIZE_BITS, 0);
            if (chunk == null) return "Chunk is null";
            return "Chunk Position [X:%d, Y:%d, Z:%d], In Chunk Position %s".formatted(chunk.X, chunk.Y, chunk.Z, playerPosition.inChunkPositionToString());
        });

        add(lines, DebugScreenOptions.DIRECTION, () -> {
            Vector3f direction = Game.getPlayer().getCamera().getDirection();
            return "Direction X:%f, Y:%f, Z:%f".formatted(direction.x, direction.y, direction.z);
        });

        add(lines, DebugScreenOptions.ROTATION, () -> {
            Vector3f rotation = Game.getPlayer().getCamera().getRotation();
            return "Rotation Pitch:%f, Yaw:%f, Roll:%f".formatted(rotation.x, rotation.y, rotation.z);
        });

        add(lines, DebugScreenOptions.TARGET, () -> {
            VoxelTarget target = VoxelTarget.getPlayerTarget();

            if (target == null) return "Nothing targeted.";
            return target.string();
        });

        add(lines, DebugScreenOptions.SEED, () -> "Seed: %d".formatted(WorldGeneration.SEED));

        add(lines, DebugScreenOptions.CHUNK_STATUS, () -> {
            Vector3l chunkCoordinate = Game.getPlayer().getPosition().getChunkCoordinate();
            Chunk chunk = Game.getWorld().getChunk(chunkCoordinate.x, chunkCoordinate.y, chunkCoordinate.z, 0);
            MeshCollector meshCollector = Game.getPlayer().getMeshCollector();

            if (chunk == null) return "Chunk is null";
            return "Current Chunk generation status:%s, meshed:%b, present:%b, visible:%b".formatted(
                    chunk.getGenerationStatus().name(),
                    meshCollector.isMeshed(chunk.INDEX, 0),
                    meshCollector.isPresent(chunk.X, chunk.Y, chunk.Z, 0),
                    meshCollector.isVisible(chunk.INDEX, 0));
        });

        add(lines, DebugScreenOptions.CHUNK_IDENTIFIERS, () -> {
            Vector3l chunkCoordinate = Game.getPlayer().getPosition().getChunkCoordinate();
            Chunk chunk = Game.getWorld().getChunk(chunkCoordinate.x, chunkCoordinate.y, chunkCoordinate.z, 0);

            if (chunk == null) return "Chunk is null";
            return "Chunk Index:%d, Chunk ID:%s".formatted(chunk.INDEX, chunk.ID);
        });

        add(lines, DebugScreenOptions.CONCURRENTLY_PLAYED_SOUNDS, () -> "Concurrently played sounds: %d / 128".formatted(Sound.getConcurrentlyPlayedSounds()));

        add(lines, DebugScreenOptions.BIOME, () -> {
            Position position = Game.getPlayer().getPosition();
            MapSample sample = new MapSample(position.longX, position.longZ, true, true);
            int resultingHeight = MathUtils.floor(WorldGeneration.getResultingHeight(sample));
            return "Biome: %s".formatted(WorldGeneration.getBiome(sample, resultingHeight, 0).getName());
        });

        add(lines, DebugScreenOptions.RESULTING_HEIGHT, () -> {
            Position position = Game.getPlayer().getPosition();
            int resultingHeight = MathUtils.floor(WorldGeneration.getResultingHeight(position.longX, position.longZ));
            return "Resulting Height: %d".formatted(resultingHeight);
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "Temperature:%f".formatted(MapSample.temperatureMapValue(position.longX, position.longZ));
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "Humidity:   %f".formatted(MapSample.humidityMapValue(position.longX, position.longZ));
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "Height:     %f".formatted(MapSample.heightMapValue(position.longX, position.longZ));
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "Erosion:    %f".formatted(MapSample.erosionMapValue(position.longX, position.longZ));
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "Continental:%f".formatted(MapSample.continentalMapValue(position.longX, position.longZ));
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "River:      %f".formatted(MapSample.riverMapValue(position.longX, position.longZ));
        });

        add(lines, DebugScreenOptions.GENERATION_DATA, () -> {
            Position position = Game.getPlayer().getPosition();
            return "Ridge:      %f".formatted(MapSample.ridgeMapValue(position.longX, position.longZ));
        });

        return lines;
    }

    private static void add(ArrayList<DebugScreenLine> lines, DebugScreenOptions options, StringGetter string) {
        lines.add(new DebugScreenLine(options.getVisibility(), options.getColor(), string, options.name()));
    }
}

