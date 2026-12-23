package game.assets;

import core.assets.identifiers.ShaderIdentifier;
import core.rendering_api.shaders.ComputeShader;
import core.rendering_api.shaders.GuiShader;
import core.rendering_api.shaders.RenderShader;
import core.rendering_api.shaders.Shader;
import core.utils.MainThread;

public final class ShaderLoader {

    @MainThread
    public static Shader loadShader(ShaderIdentifier identifier) {
        return switch (identifier) {
            case Shaders.OPAQUE_GEOMETRY -> new RenderShader("Material.vert", "Opaque.frag", identifier);
            case Shaders.SKYBOX -> new RenderShader("Skybox.vert", "Skybox.frag", identifier);
            case Shaders.TRANSPARENT -> new RenderShader("Material.vert", "Transparent.frag", identifier);
            case Shaders.GLASS -> new RenderShader("Material.vert", "Glass.frag", identifier);
            case Shaders.SSAO -> new GuiShader("Gui.vert", "SSAO.frag", identifier);
            case Shaders.OPAQUE_PARTICLE -> new RenderShader("Particle.vert", "Opaque.frag", identifier);
            case Shaders.GLASS_PARTICLE -> new RenderShader("Particle.vert", "Glass.frag", identifier);
            case Shaders.AABB_INDICATOR_SINGLE -> new RenderShader("AABBIndicator.vert", "AABBIndicator.frag", identifier);
            case Shaders.AABB_INDICATOR_DEBUG -> new RenderShader("AABBDebug.vert", "AABBIndicator.frag", identifier);
            case Shaders.OCCLUDERS -> new RenderShader("AABB.vert", "Null.frag", identifier);
            case Shaders.OCCLUDEES -> new RenderShader("AABB.vert", "OcclusionCulling.frag", identifier);
            case Shaders.CHUNK_SHADOW -> new RenderShader("Material.vert", "Shadow.frag", identifier);
            case Shaders.PARTICLE_SHADOW -> new RenderShader("Particle.vert", "Shadow.frag", identifier);
            case Shaders.VOLUME_INDICATOR -> new RenderShader("StructureHologram.vert", "StructureHologram.frag", identifier);
            case Shaders.TRANSPARENCY_APPLIER -> new GuiShader("Gui.vert", "TransparencyApplier.frag", identifier);
            case Shaders.MODEL -> new RenderShader("Model.vert", "Model.frag", identifier);
            case Shaders.MODEL_SHADOW -> new RenderShader("Model.vert", "Null.frag", identifier);
            case Shaders.TEXTURE_LAYER -> new GuiShader("Gui.vert", "TextureLayer.frag", identifier);
            case Shaders.CULLING_NO_OCCLUSION_CULLING -> new ComputeShader("CullingNoOcclusionCulling.comp", identifier);
            case Shaders.CULLING_WITH_OCCLUSION_CULLING -> new ComputeShader("CullingWithOcclusionCulling.comp", identifier);
            case Shaders.SHADOW_MAPPING -> new ComputeShader("ShadowMapping.comp", identifier);
            case Shaders.EXTRACT_AABBS -> new ComputeShader("ExtractAABBs.comp", identifier);
            case Shaders.OCCLUDEES_COMMANDS -> new ComputeShader("GenerateOccludeesCommands.comp", identifier);

            case ComputeShaders.ARC -> new ComputeShader("shapeShaders/Arc.comp", identifier);
            case ComputeShaders.CONE -> new ComputeShader("shapeShaders/Cone.comp", identifier);
            case ComputeShaders.CUBE -> new ComputeShader("shapeShaders/Cube.comp", identifier);
            case ComputeShaders.CYLINDER -> new ComputeShader("shapeShaders/Cylinder.comp", identifier);
            case ComputeShaders.ELLIPSOID -> new ComputeShader("shapeShaders/Ellipsoid.comp", identifier);
            case ComputeShaders.INSIDE_ARC -> new ComputeShader("shapeShaders/InsideArc.comp", identifier);
            case ComputeShaders.INSIDE_STAIR -> new ComputeShader("shapeShaders/InsideStair.comp", identifier);
            case ComputeShaders.OUTSIDE_ARC -> new ComputeShader("shapeShaders/OutsideArc.comp", identifier);
            case ComputeShaders.OUTSIDE_STAIR -> new ComputeShader("shapeShaders/OutsideStair.comp", identifier);
            case ComputeShaders.CUBOID -> new ComputeShader("shapeShaders/Cuboid.comp", identifier);
            case ComputeShaders.SPHERE -> new ComputeShader("shapeShaders/Sphere.comp", identifier);
            case ComputeShaders.STAIR -> new ComputeShader("shapeShaders/Stair.comp", identifier);
            default -> throw new IllegalStateException("Unexpected value: " + identifier);
        };
    }
}
