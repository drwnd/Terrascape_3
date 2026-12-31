package core.settings;

import core.assets.AssetManager;
import core.utils.MathUtils;

public enum CoreFloatSettings implements FloatSetting {
    GUI_SIZE(0.25F, 1.0F, 1.0F, 0.01F),
    TEXT_SIZE(0.5F, 3.0F, 1.0F, 0.01F),
    MASTER_AUDIO(0.0F, 10.0F, 0.5F, 0.01F),
    UI_AUDIO(0.0F, 5.0F, 1.0F, 0.01F),
    RIM_THICKNESS(0.0F, 0.1F, 0.015625F),
    TEXT_BACKGROUND_OPACITY(0.0F, 1.0F, 0.75F, 0.01F),
    TEXT_BACKGROUND_BRIGHTNESS(0.0F, 1.0F, 0.2F, 0.01F),
    MAX_TEXTURE_ANISOTROPY(1.0F, 16.0F, 4.0F, 0.1F, AssetManager::deleteAll);

    CoreFloatSettings(float min, float max, float defaultValue, float accuracy, Runnable changeCallback) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.accuracy = accuracy;
        this.changeCallback = changeCallback;
    }

    CoreFloatSettings(float min, float max, float defaultValue, float accuracy) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.accuracy = accuracy;
        changeCallback = null;
    }

    CoreFloatSettings(float min, float max, float defaultValue) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.accuracy = 0.00001F;
        changeCallback = null;
    }

    @Override
    public void setValue(float value) {
        float oldValue = this.value;
        this.value = value;
        if (oldValue != value && changeCallback != null) changeCallback.run();
    }

    @Override
    public float value() {
        return value;
    }

    @Override
    public float min() {
        return min;
    }

    @Override
    public float max() {
        return max;
    }

    @Override
    public Float valueFromFraction(float fraction) {
        float unroundedValue = min + fraction * (max - min);
        float roundingOffset = MathUtils.absMin(-(unroundedValue % accuracy), accuracy - unroundedValue % accuracy);
        return unroundedValue + roundingOffset;
    }

    @Override
    public float fractionFromValue(Float value) {
        return (value - min) / (max - min);
    }

    @Override
    public float defaultValue() {
        return defaultValue;
    }

    private final float min, max, defaultValue, accuracy;
    private float value;
    private final Runnable changeCallback;

    @Override
    public String translationFileName() {
        return "coreFloatSettings";
    }
}
