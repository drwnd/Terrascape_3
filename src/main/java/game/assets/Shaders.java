package game.assets;

import core.assets.identifiers.ShaderIdentifier;
import core.rendering_api.shaders.Shader;
import core.utils.MainThread;

public enum Shaders implements ShaderIdentifier {

    OPAQUE_GEOMETRY,
    SKYBOX,
    TRANSPARENT,
    GLASS,
    SSAO,
    OPAQUE_PARTICLE,
    GLASS_PARTICLE,
    AABB_INDICATOR_DEBUG,
    AABB_INDICATOR_SINGLE,
    OCCLUDERS,
    OCCLUDEES,
    OCCLUDEES_COMMANDS,
    CHUNK_SHADOW,
    PARTICLE_SHADOW,
    VOLUME_INDICATOR,
    TRANSPARENCY_APPLIER,
    MODEL,
    MODEL_SHADOW,
    TEXTURE_LAYER,
    CULLING_NO_OCCLUSION_CULLING,
    CULLING_WITH_OCCLUSION_CULLING,
    SHADOW_MAPPING,
    EXTRACT_AABBS;

    @Override
    @MainThread
    public Shader generateAsset() {
        return ShaderLoader.loadShader(this);
    }
}
