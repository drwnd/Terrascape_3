package game.assets;

import core.assets.AssetGenerator;
import core.assets.identifiers.ShaderIdentifier;
import core.rendering_api.shaders.ComputeShader;
import core.rendering_api.shaders.GuiShader;
import core.rendering_api.shaders.RenderShader;
import core.rendering_api.shaders.Shader;
import core.utils.MainThread;

public enum Shaders implements ShaderIdentifier {

    OPAQUE_GEOMETRY("Material.vert", "Opaque.frag"),
    SKYBOX("Skybox.vert", "Skybox.frag"),
    TRANSPARENT("Material.vert", "Transparent.frag"),
    GLASS("Material.vert", "Glass.frag"),
    OPAQUE_PARTICLE("Particle.vert", "Opaque.frag"),
    GLASS_PARTICLE("Particle.vert", "Glass.frag"),
    AABB_INDICATOR_DEBUG("AABBDebug.vert", "AABBIndicator.frag"),
    AABB_INDICATOR_SINGLE("AABBIndicator.vert", "AABBIndicator.frag"),
    OCCLUDERS("AABB.vert", "Null.frag"),
    OCCLUDEES("AABB.vert", "OcclusionCulling.frag"),
    CHUNK_SHADOW("Material.vert", "Shadow.frag"),
    PARTICLE_SHADOW("Particle.vert", "Shadow.frag"),
    VOLUME_INDICATOR("StructureHologram.vert", "StructureHologram.frag"),
    MODEL("Model.vert", "Model.frag"),
    MODEL_SHADOW("Model.vert", "Null.frag"),

    CULLING_OCCLUSION_CULLING_DISABLED("CullingOcclusionCullingDisabled.comp"),
    CULLING_OCCLUSION_CULLING_NORMAL("CullingOcclusionCullingNormal.comp"),
    CULLING_OCCLUSION_CULLING_AGGRESSIVE("CullingOcclusionCullingAggressive.comp"),
    SHADOW_MAPPING("ShadowMapping.comp"),
    POPULATE_OCCLUDERS("PopulateOccluders.comp"),
    AABB_COMMANDS("GenerateAABBCommands.comp"),

    SSAO(() -> new GuiShader("Gui.vert", "SSAO.frag", "SSAO")),
    TRANSPARENCY_APPLIER(() -> new GuiShader("Gui.vert", "TransparencyApplier.frag", "TRANSPARENCY_APPLIER")),
    TEXTURE_LAYER(() -> new GuiShader("Gui.vert", "TextureLayer.frag", "TEXTURE_LAYER"));

    Shaders(AssetGenerator<Shader> generator) {
        this.generator = generator;
    }

    @MainThread
    Shaders(String vertexShaderFilepath, String fragmentShaderFilepath) {
        generator = () -> new RenderShader(vertexShaderFilepath, fragmentShaderFilepath, name());
    }

    @MainThread
    Shaders(String computeShaderFilepath) {
        generator = () -> new ComputeShader(computeShaderFilepath, name());
    }

    @Override
    @MainThread
    public Shader generateAsset() {
        return generator.generateAsset();
    }

    private final AssetGenerator<Shader> generator;
}
