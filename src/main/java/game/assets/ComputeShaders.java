package game.assets;

import core.assets.AssetGenerator;
import core.assets.identifiers.ShaderIdentifier;
import core.rendering_api.shaders.ComputeShader;
import core.rendering_api.shaders.Shader;
import core.utils.MainThread;

public enum ComputeShaders implements ShaderIdentifier {

    ARC("shapeShaders/Arc.comp"),
    CONE("shapeShaders/Cone.comp"),
    CUBE("shapeShaders/Cube.comp"),
    CYLINDER("shapeShaders/Cylinder.comp"),
    ELLIPSOID("shapeShaders/Ellipsoid.comp"),
    INSIDE_ARC("shapeShaders/InsideArc.comp"),
    INSIDE_STAIR("shapeShaders/InsideStair.comp"),
    OUTSIDE_ARC("shapeShaders/OutsideArc.comp"),
    OUTSIDE_STAIR("shapeShaders/OutsideStair.comp"),
    CUBOID("shapeShaders/Cuboid.comp"),
    SPHERE("shapeShaders/Sphere.comp"),
    STAIR("shapeShaders/Stair.comp");

    @MainThread
    ComputeShaders(String computeShaderFilepath) {
        generator = () -> new ComputeShader(computeShaderFilepath, name());
    }

    @Override
    @MainThread
    public Shader generateAsset() {
        return generator.generateAsset();
    }

    private final AssetGenerator<Shader> generator;
}
