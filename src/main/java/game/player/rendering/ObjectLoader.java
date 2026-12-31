package game.player.rendering;

import core.assets.AssetLoader;
import core.utils.Vector3l;
import core.utils.MainThread;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class ObjectLoader {

    @MainThread
    public static Model loadModel(Mesh mesh) {
        Vector3l position = mesh.getWorldCoordinate();
        if (mesh.vertices().length == 0) return new Model(position, null, 0, mesh.lod(), true, mesh.occluder(), mesh.occludee());
        int vertexBuffer = glCreateBuffers();

        glNamedBufferData(vertexBuffer, mesh.vertices(), GL_STATIC_COPY);
        return new Model(position, mesh.vertexCounts(), vertexBuffer, mesh.lod(), true, mesh.occluder(), mesh.occludee());
    }

    @MainThread
    public static int generateSkyboxVertexArray() {
        int vao = AssetLoader.createVAO();
        AssetLoader.storeIndicesInBuffer(SKY_BOX_INDICES);
        AssetLoader.storeDataInAttributeList(0, 3, SKY_BOX_VERTICES);
        AssetLoader.storeDataInAttributeList(1, 2, SKY_BOX_TEXTURE_COORDINATES);
        return vao;
    }
}
