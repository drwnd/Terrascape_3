package core.rendering_api;

import core.assets.AssetManager;
import core.renderables.Renderable;
import core.renderables.TextFieldInput;
import core.settings.*;
import core.utils.MainThread;

import static org.lwjgl.glfw.GLFW.*;

public final class StandardWindowInput extends Input {

    @Override
    @MainThread
    public void setInputMode() {

    }

    @Override
    @MainThread
    public void cursorPosCallback(long window, double xPos, double yPos) {

    }

    @Override
    @MainThread
    public void mouseButtonCallback(long window, int button, int action, int mods) {
        if (action == GLFW_RELEASE) Renderable.releaseSelectedDraggable();
        if (!(Window.getInput() instanceof TextFieldInput)) handleToggleKeybinds(button, action, true);
    }

    @Override
    @MainThread
    public void scrollCallback(long window, double xScroll, double yScroll) {

    }

    @Override
    @MainThread
    public void keyCallback(long window, int key, int scancode, int action, int mods) {
        if (Window.getInput() instanceof TextFieldInput) return;

        if (Input.isKeyPress(CoreKeySettings.RESIZE_WINDOW, key, action, false)) Window.toggleFullScreen();
        if (Input.isKeyPress(CoreKeySettings.RELOAD_ASSETS, key, action, false)) AssetManager.deleteAll();
        handleToggleKeybinds(key, action, false);
    }

    @Override
    @MainThread
    public void charCallback(long window, int codePoint) {

    }

    @MainThread
    private static void handleToggleKeybinds(int key, int action, boolean keyIsMouseButton) {
        if (action != GLFW_PRESS) return;
        boolean settingUpdated = false;
        for (Setting setting : Settings.getSettings()) {
            if (setting instanceof ToggleSetting toggleSetting && Input.isKeyPress(toggleSetting, key, action, keyIsMouseButton)) {
                toggleSetting.setValue(!toggleSetting.value());
                settingUpdated = true;
            }
            if (setting instanceof OptionSetting optionSetting) {
                if (Input.isKeyPress(optionSetting.nextKeySetting(), key, action, keyIsMouseButton)) {
                    optionSetting.setValue(optionSetting.value().next());
                    settingUpdated = true;
                }
                if (Input.isKeyPress(optionSetting.previousKeySetting(), key, action, keyIsMouseButton)) {
                    optionSetting.setValue(optionSetting.value().previous());
                    settingUpdated = true;
                }
            }
        }
        if (settingUpdated) Settings.writeToFile();
    }
}
