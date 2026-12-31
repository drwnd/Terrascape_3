package game.settings;

import core.settings.IntSetting;

import game.player.rendering.Renderer;
import game.server.Game;

import static game.utils.Constants.CHUNK_SIZE_BITS;

public enum IntSettings implements IntSetting {
    MAX_CHAT_MESSAGE_COUNT(10, 1000, 100),
    AMBIENT_OCCLUSION_SAMPLES(0, 51, 51),
    BREAK_PARTICLE_STEP_LENGTH(1, 16, 2),
    PLACE_PARTICLE_STEP_LENGTH(1, 16, 1),
    DEATH_PARTICLE_STEP_LENGTH(1, 16, 1),
    RENDER_DISTANCE(2, 16, 6, Game::updateRenderDistance),
    LOD_COUNT(1, 20, 10, Game::updateLodCount),
    SHADOW_CASCADES_COUNT(1, 10, 1, Renderer::reloadShadowMaps),
    MAX_PARTICLE_DISTANCE(0, 1000, 500),
    MAX_SOUND_DISTANCE(0, 1000, 500),
    GENERATION_THREADS(1, 10, 3),

    DEBUG_VISUALIZATION_LOD(0, LOD_COUNT.max - 1, 0),
    BREAK_PLACE_SIZE(0, CHUNK_SIZE_BITS + 2, 4),
    BREAK_PLACE_ALIGN(0, CHUNK_SIZE_BITS + 2, 4),
    REACH(0, 500, 112),
    BREAK_PLACE_INTERVAL(1, 20, 4);

    IntSettings(int min, int max, int defaultValue) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.callback = null;
    }

    IntSettings(int min, int max, int defaultValue, ChangeCallback callback) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.callback = callback;
    }

    @Override
    public void setValue(int value) {
        int oldValue = this.value;
        this.value = value;
        if (oldValue != value && callback != null) callback.run(oldValue);
    }

    @Override
    public int value() {
        return value;
    }

    @Override
    public int min() {
        return min;
    }

    @Override
    public int max() {
        return max;
    }

    @Override
    public Integer valueFromFraction(float fraction) {
        return Math.round(min + fraction * (max - min));
    }

    @Override
    public float fractionFromValue(Integer value) {
        return (float) (value - min) / (max - min);
    }

    @Override
    public int defaultValue() {
        return defaultValue;
    }

    private final int min, max, defaultValue;
    private int value;
    private final ChangeCallback callback;

    @Override
    public String translationFileName() {
        return "intSettings";
    }

    public interface ChangeCallback {
        void run(int oldValue);
    }
}
