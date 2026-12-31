package core.assets;

import core.assets.identifiers.ShaderIdentifier;
import core.rendering_api.shaders.GuiShader;
import core.rendering_api.shaders.Shader;
import core.rendering_api.shaders.TextShader;
import core.utils.MainThread;

public enum CoreShaders implements ShaderIdentifier {

    GUI(() -> new GuiShader("Gui.vert", "Gui.frag", "GUI")),
    GUI_BACKGROUND(() -> new GuiShader("Gui.vert", "GuiBackground.frag", "GUI_BACKGROUND")),
    TEXT(() -> new TextShader("Text.vert", "Text.frag", "TEXT"));

    CoreShaders(AssetGenerator<Shader> generator) {
        this.generator = generator;
    }

    @Override
    @MainThread
    public Shader generateAsset() {
        return generator.generateAsset();
    }

    private final AssetGenerator<Shader> generator;
}
