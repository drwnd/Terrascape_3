package core.settings;

import core.assets.AssetManager;

import static org.lwjgl.glfw.GLFW.*;

public enum CoreToggleSettings implements ToggleSetting {
    RAW_MOUSE_INPUT(true),
    ENABLE_OPENGL_DEBUG_CONTEXT(false),
    USE_MIPMAPS(true, AssetManager::deleteAll);

    CoreToggleSettings(boolean defaultValue) {
        this(defaultValue, null);
    }

    CoreToggleSettings(boolean defaultValue, Runnable changeCallback) {
        this.defaultValue = defaultValue;
        this.value = defaultValue;
        this.defaultKeybind = GLFW_KEY_UNKNOWN;
        this.keybind = defaultKeybind;
        this.changeCallback = changeCallback;
    }

    @Override
    public void setValue(boolean value) {
        boolean oldValue = this.value;
        this.value = value;
        if (oldValue != value && changeCallback != null) changeCallback.run();
    }

    @Override
    public boolean value() {
        return value;
    }

    @Override
    public boolean defaultValue() {
        return defaultValue;
    }

    @Override
    public void setKeybind(int keybind) {
        this.keybind = keybind;
    }

    @Override
    public int keybind() {
        return keybind;
    }

    @Override
    public int defaultKeybind() {
        return defaultKeybind;
    }

    @Override
    public String translationFileName() {
        return "coreToggleSettings";
    }

    private final boolean defaultValue;
    private boolean value;

    private final int defaultKeybind;
    private int keybind;
    private final Runnable changeCallback;
}
