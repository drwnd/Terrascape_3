package core.assets;

import core.assets.identifiers.VertexArrayIdentifier;
import org.lwjgl.opengl.GL46;

public enum CoreVertexArrays implements VertexArrayIdentifier {

    TEXT_ROW(AssetLoader::generateTextRowVertexArray),
    DUMMY(GL46::glGenVertexArrays);


    CoreVertexArrays(ObjectGenerator generator) {
        this.generator = generator;
    }

    @Override
    public ObjectGenerator getGenerator() {
        return generator;
    }

    private final ObjectGenerator generator;

}
