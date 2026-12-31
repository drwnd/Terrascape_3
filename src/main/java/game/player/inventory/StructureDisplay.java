package game.player.inventory;

import core.assets.AssetManager;
import core.renderables.ButtonResult;
import core.renderables.UiButton;
import core.rendering_api.Window;
import core.rendering_api.shaders.Shader;
import core.settings.CoreFloatSettings;

import game.assets.Shaders;
import game.player.rendering.*;
import game.server.generation.Structure;
import game.settings.FloatSettings;
import core.utils.MainThread;
import game.utils.Transformation;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector2i;
import org.joml.Vector3f;

import static game.utils.Constants.*;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL46.*;

public final class StructureDisplay extends UiButton {

    @MainThread
    public StructureDisplay(Vector2f sizeToParent, Vector2f offsetToParent, Structure structure) {
        this(sizeToParent, offsetToParent, structure, false);
    }

    @MainThread
    public StructureDisplay(Vector2f sizeToParent, Vector2f offsetToParent, Structure structure, boolean rotate180) {
        super(sizeToParent, offsetToParent);
        setAction(this::startDragging);
        sizeX = structure.sizeX();
        sizeY = structure.sizeY();
        sizeZ = structure.sizeZ();
        rotation = new Vector3f(35.26439F, (rotate180 ? 180.0F : 0.0F) - 45.0F, 0.0F);

        Mesh mesh = new MeshGenerator().generateMesh(structure);
        model = ObjectLoader.loadModel(mesh);
    }

    public void changeZoom(float factor) {
        zoom *= factor;
    }

    public void rotate(Vector2i cursorMovement) {
        float sensitivityFactor = FloatSettings.SENSITIVITY.value() * 0.6F + 0.2F;
        sensitivityFactor = 7.0F * sensitivityFactor * sensitivityFactor * sensitivityFactor;
        float rotationYaw = cursorMovement.x * sensitivityFactor;
        float rotationPitch = cursorMovement.y * sensitivityFactor;

        rotation.x -= rotationPitch;
        rotation.y += rotationYaw;

        rotation.x = Math.clamp(rotation.x, -89.9F, 89.9F); // Looking straight up or down breaks the lookAt transform
        rotation.y %= 360.0F;
    }

    public Vector3f getRotation() {
        return rotation;
    }

    public void setRotation(Vector3f rotation) {
        if (rotation == null) return;
        this.rotation.set(rotation);
    }

    public float getZoom() {
        return zoom;
    }

    @Override
    @MainThread
    public void renderSelf(Vector2f position, Vector2f size) {
        float guiSize = scalesWithGuiSize() ? CoreFloatSettings.GUI_SIZE.value() : 1.0F;
        Matrix4f matrix = Transformation.getStructureDisplayMatrix(sizeX, sizeY, sizeZ, zoom, rotation);
        glViewport(
                (int) ((position.x + size.x * 0.5F * (1.0F - guiSize)) * Window.getWidth()),
                (int) ((position.y + size.y * 0.5F * (1.0F - guiSize)) * Window.getHeight()),
                (int) (size.x * guiSize * Window.getWidth()),
                (int) (size.y * guiSize * Window.getHeight()));
        glClear(GL_DEPTH_BUFFER_BIT);

        Shader shader = AssetManager.get(Shaders.OPAQUE_GEOMETRY);
        Renderer.setupOpaqueRendering(shader, matrix, 0, 0, 0, 1.0F);
        renderOpaqueModel(model, shader);

        shader = AssetManager.get(Shaders.TRANSPARENT);
        Renderer.setUpTransparentRendering(shader, matrix, 0, 0, 0, 1.0F);
        renderTransparentModel(model, shader);

        shader = AssetManager.get(Shaders.GLASS);
        Renderer.setUpGlassRendering(shader, matrix, 0, 0, 0);
        renderGlassModel(model, shader);
        glDepthMask(true);

        glViewport(0, 0, Window.getWidth(), Window.getHeight());
    }

    @Override
    public void deleteSelf() {
        if (model != null) model.delete();
    }

    @Override
    @MainThread
    public void dragOver(Vector2i pixelCoordinate) {
        DraggableInfo info = getOwnDraggableInfo(GLFW_HOVERED);
        if (info == null) return;

        rotate(new Vector2i(pixelCoordinate).sub(lastCursorPos));
        lastCursorPos.set(pixelCoordinate);
    }

    @MainThread
    private static void renderOpaqueModel(Model model, Shader shader) {
        if (model.isOpaqueEmpty()) return;

        shader.setUniform("cameraPosition", 0.0F, 0.0F, 0.0F);
        shader.setUniform("flags", 0);
        shader.setUniform("positionStartIndex", -1);
        shader.setUniform("lodSize", 1);

        int[] indices = new int[6], vertexCounts = new int[6];
        System.arraycopy(model.indices(), 0, indices, 0, indices.length);
        System.arraycopy(model.vertexCounts(), 0, vertexCounts, 0, vertexCounts.length);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, model.bufferOrStart());
        glMultiDrawArrays(GL_TRIANGLES, indices, vertexCounts);
    }

    @MainThread
    private static void renderTransparentModel(Model model, Shader shader) {
        if (model.isTransparentEmpty()) return;

        shader.setUniform("cameraPosition", 3000.0F, 4000.0F, 2000.0F);
        shader.setUniform("lodSize", 1);
        shader.setUniform("flags", 8);
        shader.setUniform("positionStartIndex", -1);

        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, model.bufferOrStart());
        glDrawArrays(GL_TRIANGLES, model.indices()[TRANSPARENT_INDEX], model.vertexCounts()[TRANSPARENT_INDEX]);
    }

    @MainThread
    private static void renderGlassModel(Model model, Shader shader) {
        if (model.isGlassEmpty()) return;

        shader.setUniform("lodSize", 1);
        shader.setUniform("positionStartIndex", -1);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, model.bufferOrStart());
        glDrawArrays(GL_TRIANGLES, model.indices()[GLASS_INDEX], model.vertexCounts()[GLASS_INDEX]);
    }

    @MainThread
    private ButtonResult startDragging(Vector2i pixelCoordinate, int button, int action) {
        if (action == GLFW_PRESS) lastCursorPos.set(pixelCoordinate);
        DraggableInfo info = getOwnDraggableInfo(action);
        return info == null ? ButtonResult.IGNORE : ButtonResult.SUCCESS;
    }

    private final Vector2i lastCursorPos = new Vector2i();
    private final Model model;
    private final int sizeX, sizeY, sizeZ;

    private float zoom = 1.0F;
    private final Vector3f rotation;
}
