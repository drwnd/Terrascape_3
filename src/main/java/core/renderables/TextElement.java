package core.renderables;

import core.assets.AssetManager;
import core.assets.CoreShaders;
import core.rendering_api.shaders.TextShader;
import core.settings.CoreFloatSettings;
import core.settings.CoreOptionSettings;
import core.settings.optionSettings.FontOption;
import core.utils.MainThread;
import core.utils.Message;
import core.utils.StringGetter;

import org.joml.Vector2f;

import java.awt.*;

public final class TextElement extends Renderable {

    @MainThread
    public TextElement(Vector2f offsetToParent) {
        super(new Vector2f(1.0F, 1.0F), offsetToParent);
        text = new Message("");
    }

    @MainThread
    public TextElement(Vector2f offsetToParent, StringGetter text) {
        super(new Vector2f(1.0F, 1.0F), offsetToParent);
        this.text = text;
    }

    @MainThread
    public TextElement(Vector2f sizeToParent, Vector2f offsetToParent, StringGetter text) {
        super(sizeToParent, offsetToParent);
        this.text = text;
    }

    @MainThread
    public TextElement(Vector2f offsetToParent, StringGetter text, Color color) {
        super(new Vector2f(1.0F, 1.0F), offsetToParent);
        this.text = text;
        this.color = color;
    }


    @Override
    @MainThread
    protected void renderSelf(Vector2f position, Vector2f size) {
        Vector2f defaultTextSize = ((FontOption) CoreOptionSettings.FONT.value()).getDefaultTextSize();
        String text = this.text.get();

        float textSize = CoreFloatSettings.TEXT_SIZE.value() * this.textSize;
        float guiSize = scalesWithGuiSize() ? CoreFloatSettings.GUI_SIZE.value() : 1.0F;
        float maxAllowedLength = getParent().getPosition().x + getParent().getSize().x - position.x;

        position = new Vector2f(position.x, position.y - defaultTextSize.y * 0.5F * textSize / guiSize);
        TextShader textShader = (TextShader) AssetManager.get(CoreShaders.TEXT);
        textShader.bind();
        float backgroundOpacity = Float.isNaN(this.backgroundOpacity) ? CoreFloatSettings.TEXT_BACKGROUND_OPACITY.value() : this.backgroundOpacity;
        float backgroundBrightness = Float.isNaN(this.backgroundBrightness) ? CoreFloatSettings.TEXT_BACKGROUND_BRIGHTNESS.value() : this.backgroundBrightness;
        textShader.drawText(position, text, textSize, maxAllowedLength, color, backgroundOpacity, backgroundBrightness, scalesWithGuiSize());
    }

    @MainThread
    public float getLength() {
        return TextShader.getTextLength(text.get(), scalesWithGuiSize()) * textSize;
    }

    public String getText() {
        return text.get();
    }

    public void setText(StringGetter text) {
        this.text = text;
    }

    public void setText(String text) {
        this.text = new Message(text);
    }

    public void setColor(Color color) {
        this.color = color;
    }

    public void setBackgroundOpacity(float backgroundOpacity) {
        this.backgroundOpacity = backgroundOpacity;
    }

    public void setBackgroundBrightness(float backgroundBrightness) {
        this.backgroundBrightness = backgroundBrightness;
    }

    public void useSettingAsBackgroundOpacity() {
        backgroundOpacity = Float.NaN;
    }

    public void useSettingAsBackgroundBrightness() {
        backgroundBrightness = Float.NaN;
    }

    public void setTextSize(float textSize) {
        this.textSize = textSize;
    }

    private float backgroundOpacity = 0.0F, backgroundBrightness = Float.NaN;
    private Color color = Color.WHITE;
    private StringGetter text;
    private float textSize = 1.0F;
}
