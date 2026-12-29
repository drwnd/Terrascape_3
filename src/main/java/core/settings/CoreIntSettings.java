package core.settings;

public enum CoreIntSettings implements IntSetting {
    TARGET_FPS(0, 500, 0, 5);

    CoreIntSettings(int min, int max, int defaultValue) {
        this(min, max, defaultValue, 1);
    }

    CoreIntSettings(int min, int max, int defaultValue, int accuracy) {
        this.min = min;
        this.max = max;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.accuracy = accuracy;
    }

    @Override
    public void setValue(int value) {
        this.value = value;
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
        return Math.round((min + fraction * (max - min)) / accuracy) * accuracy;
    }

    @Override
    public float fractionFromValue(Integer value) {
        return (float) (value - min) / (max - min);
    }

    @Override
    public int defaultValue() {
        return defaultValue;
    }

    private final int min, max, defaultValue, accuracy;
    private int value;

    @Override
    public String translationFileName() {
        return "coreIntSettings";
    }
}
