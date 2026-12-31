package core.renderables;

import core.settings.OptionSetting;
import core.settings.optionSettings.ColorOption;
import core.settings.optionSettings.Option;
import core.utils.MainThread;
import core.utils.StringGetter;

import org.joml.Vector2f;
import org.joml.Vector2i;

import static org.lwjgl.glfw.GLFW.*;

public final class OptionToggle extends UiButton {

    @MainThread
    public OptionToggle(Vector2f sizeToParent, Vector2f offsetToParent, OptionSetting setting, StringGetter settingName, boolean updateImmediately) {
        super(sizeToParent, offsetToParent);
        setAction(getAction());

        this.setting = setting;
        this.settingName = settingName;
        this.updateImmediately = updateImmediately;

        textElement = new TextElement(new Vector2f(0.05F, 0.5F));
        addRenderable(textElement);

        matchSetting();
    }

    public void setToDefault() {
        setValue(setting.defaultValue());
    }

    public OptionSetting getSetting() {
        return setting;
    }

    public Option getValue() {
        return value;
    }

    public void matchSetting() {
        setValue(setting.value());
    }

    public void setValue(Option value) {
        this.value = value;

        String valueText = value instanceof StringGetter stringGetter ? stringGetter.get() : value.name();
        if (settingName != null) textElement.setText(() -> settingName.get() + ": " + valueText);
        else textElement.setText(value instanceof StringGetter stringGetter ? stringGetter : value::name);

        if (value instanceof ColorOption colorOption) textElement.setColor(colorOption.getColor());
        if (updateImmediately) setting.setValue(value);
    }


    private Clickable getAction() {
        return (Vector2i _, int button, int action) -> {
            if (action != GLFW_PRESS) return ButtonResult.IGNORE;
            if (button == GLFW_MOUSE_BUTTON_LEFT) setValue(value.next());
            if (button == GLFW_MOUSE_BUTTON_RIGHT) setValue(value.previous());
            return ButtonResult.SUCCESS;
        };
    }

    private final StringGetter settingName;
    private Option value;
    private final OptionSetting setting;
    private final TextElement textElement;
    private final boolean updateImmediately;
}
