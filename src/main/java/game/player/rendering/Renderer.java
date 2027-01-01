package game.player.rendering;

import core.assets.*;
import core.renderables.Renderable;
import core.renderables.UiElement;
import core.rendering_api.CoreObjectLoader;
import core.rendering_api.Input;
import core.rendering_api.Window;
import core.rendering_api.shaders.GuiShader;
import core.rendering_api.shaders.Shader;
import core.rendering_api.shaders.TextShader;
import core.settings.CoreFloatSettings;
import core.settings.CoreOptionSettings;
import core.settings.optionSettings.ColorOption;
import core.settings.optionSettings.FontOption;
import core.utils.MainThread;
import core.utils.Vector3l;

import game.assets.*;
import game.entities.Entity;
import game.entities.PlayerAnimator;
import game.entities.RenderEntity;
import game.items.Item;
import game.player.ChatTextField;
import game.player.Player;
import game.player.interaction.*;
import game.player.interaction.placeable_shapes.CapsulePlaceable;
import game.entities.movement.MovementState;
import game.player.particles.ParticleEffect;
import game.server.*;
import game.settings.*;
import game.utils.*;

import org.joml.*;
import org.lwjgl.opengl.ARBIndirectParameters;
import org.lwjgl.opengl.GLCapabilities;

import java.awt.*;
import java.lang.Math;
import java.nio.file.Path;
import java.util.ArrayList;

import static game.utils.Constants.*;
import static org.lwjgl.opengl.GL46.*;

public final class Renderer extends Renderable {

    @MainThread
    public Renderer(Player player, MeshCollector meshCollector) {
        super(new Vector2f(1.0F, 1.0F), new Vector2f(0.0F, 0.0F));
        this.player = player;
        setDoAutoFocusScaling(false);
        debugLines = DebugScreenLine.getDebugLines();

        optimizer = new RenderingOptimizer(meshCollector);
        crosshair = new UiElement(new Vector2f(), new Vector2f(), Textures.CROSSHAIR);
        crosshair.setScaleWithGuiSize(false);
        crosshair.setDoAutoFocusScaling(false);

        addHUDRenderable(crosshair);
        addHUDRenderable(new BreakPlaceOptionsDisplay());

        createTextures(Window.getWidth(), Window.getHeight());
        createFrameBuffers();
    }


    @MainThread
    public void addHUDRenderable(Renderable renderable) {
        hudElements.add(renderable);
        addRenderable(renderable);
    }

    @MainThread
    public ArrayList<Long> getFrameTimes() {
        return frameTimes;
    }

    @MainThread
    public float getRenderTime(float dayTime) {
        float renderTime = dayTime + FloatSettings.TIME_SPEED.value() * gameTickFraction;
        if (renderTime > 1.0F) renderTime -= 2.0F;
        return renderTime;
    }

    @ServerThread
    public void updateGameTick() {
        messages = Game.getServer().getMessages();
    }

    @MainThread
    public void invalidateHologram() {
        hologramModel.invalidate();
    }

    @MainThread
    public void reloadRenderingOptimizer() {
        optimizer.cleanUp();
        optimizer = new RenderingOptimizer(player.getMeshCollector());
    }

    public RenderingOptimizer getRenderingOptimizer() {
        return optimizer;
    }

    @MainThread
    public static void reloadShadowMaps(int ignore) {
        if (Game.getPlayer() == null) return;
        Game.getPlayer().getRenderer().reloadShadowMaps();
    }

    @MainThread
    public static void takeScreenshot() {
        Path screenShotPath = Window.takeScreenShot();
        if (screenShotPath == null)
            Game.getServer().sendServerMessage("Could not save Screenshot, maybe missing permissions?", ColorOption.RED);
        else Game.getServer().sendServerMessage("Saved Screenshot as " + screenShotPath, ColorOption.WHITE);
    }

    @MainThread
    private static void setUpVoxelRendering(Shader shader, Matrix4f matrix, long x, long y, long z, float time) {
        TextureArray materialsTexture = AssetManager.get(TextureArrays.MATERIALS);
        shader.bind();
        shader.setUniform("projectionViewMatrix", matrix);
        shader.setUniform("iCameraPosition", x & ~CHUNK_SIZE_MASK, y & ~CHUNK_SIZE_MASK, z & ~CHUNK_SIZE_MASK);

        shader.setUniform("maxTextureSize", materialsTexture.maxTextureSize());
        shader.setUniform("nightBrightness", FloatSettings.NIGHT_BRIGHTNESS.value());
        shader.setUniform("time", time);
        shader.setUniform("sunDirection", getSunDirection(time));
        shader.setTextureUniform("textures", materialsTexture);
        shader.setTextureUniform("propertiesTextures", AssetManager.get(TextureArrays.PROPERTIES));

        glEnable(GL_DEPTH_TEST);
    }

    @MainThread
    public static void setupOpaqueRendering(Shader shader, Matrix4f matrix, long x, long y, long z, float time) {
        setUpVoxelRendering(shader, matrix, x, y, z, time);
        glEnable(GL_CULL_FACE);
        glEnable(GL_STENCIL_TEST);
        glDisable(GL_BLEND);
        glDepthMask(true);
    }

    @MainThread
    public static void setUpTransparentRendering(Shader shader, Matrix4f matrix, long x, long y, long z, float time) {
        setUpVoxelRendering(shader, matrix, x, y, z, time);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_CULL_FACE);
    }

    @MainThread
    public static void setUpGlassRendering(Shader shader, Matrix4f matrix, long x, long y, long z) {
        TextureArray materialsTexture = AssetManager.get(TextureArrays.MATERIALS);
        shader.bind();
        shader.setUniform("projectionViewMatrix", matrix);
        shader.setUniform("iCameraPosition", x & ~CHUNK_SIZE_MASK, y & ~CHUNK_SIZE_MASK, z & ~CHUNK_SIZE_MASK);

        shader.setUniform("maxTextureSize", materialsTexture.maxTextureSize());
        shader.setTextureUniform("textures", materialsTexture);

        glEnable(GL_DEPTH_TEST);
        glEnable(GL_BLEND);
        glDisable(GL_STENCIL_TEST);
        glEnable(GL_CULL_FACE);
        glBlendFunc(GL_ZERO, GL_SRC_COLOR);
        glDepthMask(false);
    }

    @MainThread
    private void setUpShadowMappedRendering(Shader shader) {
        shader.setUniform("sunMatrices", sunMatrices);
        shader.setTextureUniform("shadowMap", GL_TEXTURE_2D_ARRAY, shadowTexture);
        shader.setTextureUniform("shadowColor", GL_TEXTURE_2D_ARRAY, shadowColorTexture);
    }

    @MainThread
    private void setupEntityRendering(Shader shader, Position cameraPosition, Matrix4f projectionViewMatrix) {
        int maxShadowCascade = Math.min(IntSettings.SHADOW_CASCADES_COUNT.value(), optimizer.LOD_COUNT - SHADOW_LOD);

        shader.bind();
        setupOpaqueRendering(shader, projectionViewMatrix, cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ, renderTime);
        setUpShadowMappedRendering(shader);
        shader.setUniform("cameraPosition", cameraPosition.getInChunkPosition());
        shader.setUniform("image", 4);
        shader.setUniform("flags", getFlags(cameraPosition));
        shader.setUniform("shadowIndices", 0, maxShadowCascade);

        glDisable(GL_STENCIL_TEST);
        glDisable(GL_CULL_FACE);
    }


    @Override
    @MainThread
    protected void renderSelf(Vector2f position, Vector2f size) {
        glDepthFunc(GL_GREATER);
        boolean useBufferFence = ToggleSettings.USE_BUFFER_FENCE.value();

        if (useBufferFence && bufferFence != 0) {
            glClientWaitSync(bufferFence, GL_SYNC_FLUSH_COMMANDS_BIT, GL_TIMEOUT_IGNORED);
            glDeleteSync(bufferFence);
            bufferFence = 0;
        }

        float frameTime = frameTimes.size() >= 2 ? (frameTimes.getLast() - frameTimes.get(frameTimes.size() - 2)) / 1_000_000F : 0;
        Server server = Game.getServer();
        synchronized (server) {
            renderTime = getRenderTime(server.getDayTime());
            currentGameTick = server.getCurrentGameTick();
            gameTickFraction = Math.clamp(server.getCurrentGameTickFraction(), 0, 1);
        }
        synchronized (Game.getWorld().entities) {
            for (Entity entity : Game.getWorld().entities) entity.updateFrame(frameTime, currentGameTick, gameTickFraction);
        }
        Camera camera = player.getCamera();
        Position cameraPosition = player.getCamera().getPosition();
        Matrix4f projectionViewMatrix = Transformation.getProjectionViewMatrix(camera, cameraPosition);

        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        if (ToggleSettings.CULLING_COMPUTATION.value()) {
            if (OptionSettings.OCCLUSION_CULLING.value() == RenderingOptimizer.OcclusionCullingOptions.AGGRESSIVE)
                optimizer.computeVisibility(player, lastCameraPosition, lastProjectionViewMatrix);
            else optimizer.computeVisibility(player, cameraPosition, projectionViewMatrix);
            if (useBufferFence) bufferFence = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
            if (ToggleSettings.USE_SHADOW_MAPPING.value()) computeShadowMap(cameraPosition);
        }

        lastProjectionViewMatrix = projectionViewMatrix;
        lastCameraPosition = cameraPosition;
        setupRenderState();

        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT | GL_STENCIL_BUFFER_BIT);

        renderSkybox(camera);
        renderOpaqueGeometry(cameraPosition, projectionViewMatrix);
        renderOpaqueParticles(cameraPosition, projectionViewMatrix);
        renderEntities(cameraPosition, projectionViewMatrix);

        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        int currentFrameBuffer;
        if (ToggleSettings.USE_AMBIENT_OCCLUSION.value() && IntSettings.AMBIENT_OCCLUSION_SAMPLES.value() > 0) {
            applyAmbientOcclusion(cameraPosition, projectionViewMatrix);
            currentFrameBuffer = aoFramebuffer;
        } else currentFrameBuffer = framebuffer;
        glPolygonMode(GL_FRONT_AND_BACK, ToggleSettings.X_RAY.value() ? GL_LINE : GL_FILL);

        startTransparentRendering();
        renderTransparentGeometry(cameraPosition, projectionViewMatrix);
        finishTransparentRendering(currentFrameBuffer);

        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0});
        renderGlass(cameraPosition, projectionViewMatrix);
        renderGlassParticles(cameraPosition, projectionViewMatrix);
        renderPlaceableHologram(cameraPosition, projectionViewMatrix);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0});

        glDisable(GL_STENCIL_TEST);
        glReadBuffer(GL_COLOR_ATTACHMENT0);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glPolygonMode(GL_FRONT_AND_BACK, GL_FILL);
        glBlitNamedFramebuffer(currentFrameBuffer, 0,
                0, 0, Window.getWidth(), Window.getHeight(),
                0, 0, Window.getWidth(), Window.getHeight(),
                GL_COLOR_BUFFER_BIT, GL_NEAREST);

        if (ToggleSettings.RENDER_OCCLUDERS.value()) renderOccluders(cameraPosition, projectionViewMatrix);
        if (ToggleSettings.RENDER_OCCLUDEES.value()) renderOccludees(cameraPosition, projectionViewMatrix);
        if (ToggleSettings.RENDER_ENTITY_HITBOXES.value()) renderEntityHitboxes(cameraPosition, projectionViewMatrix);
        if (ToggleSettings.RENDER_DEPTH_MAP.value()) renderDebugTexture2D(depthTexture);
        if (ToggleSettings.RENDER_SHADOW_MAP.value()) renderDebugTexture3D(shadowTexture, IntSettings.DEBUG_VISUALIZATION_LOD.value(), true);
        if (ToggleSettings.RENDER_SHADOW_COLORS.value()) renderDebugTexture3D(shadowColorTexture, IntSettings.DEBUG_VISUALIZATION_LOD.value(), false);
        if (ToggleSettings.RENDER_ACCUMULATION_TEXTURE.value()) renderDebugTexture2D(accumulationTexture);
        if (ToggleSettings.RENDER_REVEAL_TEXTURE.value()) renderDebugTexture2D(revealTexture);

        renderChat();
        renderDebugInfo();

        glDepthMask(true);
    }

    @Override
    @MainThread
    public void setOnTop() {
        player.setInput();
    }

    @Override
    @MainThread
    public void hoverOver(Vector2i pixelCoordinate) {
        if (player.getInventory().isVisible()) player.getInventory().hoverOver(pixelCoordinate);
    }

    @Override
    @MainThread
    protected void resizeSelfTo(int width, int height) {
        if (width == 0 || height == 0) return;

        deleteFrameBuffers();
        deleteTextures();

        createTextures(width, height);
        createFrameBuffers();
    }

    @Override
    @MainThread
    public void deleteSelf() {
        deleteFrameBuffers();
        deleteTextures();
        optimizer.cleanUp();
    }


    @MainThread
    private void setupRenderState() {
        for (Renderable renderable : hudElements) renderable.setVisible(ToggleSettings.RENDER_HUD.value());

        long currentTime = System.nanoTime();
        frameTimes.removeIf(frameTime -> currentTime - frameTime > 1_000_000_000L);
        frameTimes.add(currentTime);

        Game.getPlayer().getCamera().updateProjectionMatrix();

        glStencilFunc(GL_ALWAYS, 0, 0xFF);
        glDepthFunc(GL_GREATER);
        glStencilOp(GL_KEEP, GL_KEEP, GL_REPLACE);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_BLEND);
        glDisable(GL_DITHER);
        glPolygonMode(GL_FRONT_AND_BACK, ToggleSettings.X_RAY.value() ? GL_LINE : GL_FILL);

        float crosshairSize = FloatSettings.CROSSHAIR_SIZE.value();
        crosshair.setOffsetToParent(0.5F - crosshairSize * 0.5F, 0.5F - crosshairSize * 0.5F * Window.getAspectRatio());
        crosshair.setSizeToParent(crosshairSize, crosshairSize * Window.getAspectRatio());
    }

    @MainThread
    private void renderSkybox(Camera camera) {
        Shader shader = AssetManager.get(Shaders.SKYBOX);

        shader.bind();
        shader.setUniform("time", renderTime);
        shader.setUniform("projectionViewMatrix", Transformation.createProjectionRotationMatrix(camera));
        shader.setTextureUniform("dayTexture", AssetManager.get(Textures.DAY_SKY));
        shader.setTextureUniform("nightTexture", AssetManager.get(Textures.NIGHT_SKY));

        glBindVertexArray(AssetManager.get(VertexArrays.SKYBOX).id());
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);

        glDepthMask(false);
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);

        glDrawElements(GL_TRIANGLES, SKY_BOX_INDICES.length, GL_UNSIGNED_INT, 0);

        glDepthMask(true);
    }

    @MainThread
    private void computeShadowMap(Position cameraPosition) {
        currentShadowIndex = (currentShadowIndex + 1) % shadowFramebuffers.length;
        shadowSnapshotPositions[currentShadowIndex] = cameraPosition;
        int shadowLod = SHADOW_LOD + currentShadowIndex;
        Vector3f sunDirection = Transformation.getSunDirection(renderTime).mul(-4096);
        for (int cascade = 0; cascade < sunMatrices.length; cascade++)
            Transformation.updateSunMatrix(sunMatrices[cascade], shadowSnapshotPositions[cascade], cameraPosition, renderTime, cascade);
        if (shadowLod >= optimizer.LOD_COUNT) return;

        glViewport(0, 0, SHADOW_MAP_SIZE, SHADOW_MAP_SIZE);
        glBindFramebuffer(GL_FRAMEBUFFER, shadowFramebuffers[currentShadowIndex]);
        glClearColor(1.0F, 1.0F, 1.0F, 0.0F);
        glClear(GL_DEPTH_BUFFER_BIT | GL_COLOR_BUFFER_BIT);
        glClearColor(0.0F, 0.0F, 0.0F, 0.0F);

        glColorMask(false, false, false, false);
        glDepthMask(true);
        glDisable(GL_STENCIL_TEST);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        glDisable(GL_BLEND);

        optimizer.computeShadowMappingCommands(shadowLod, sunDirection);
        {
            int startIndex = optimizer.getOpaqueShadowStartIndex();
            Shader shader = AssetManager.get(Shaders.CHUNK_SHADOW);
            shader.bind();
            shader.setUniform("lodSize", 1 << shadowLod);
            shader.setUniform("projectionViewMatrix", sunMatrices[currentShadowIndex]);
            shader.setUniform("positionStartIndex", startIndex);
            shader.setUniform("iCameraPosition",
                    cameraPosition.longX & ~CHUNK_SIZE_MASK,
                    cameraPosition.longY & ~CHUNK_SIZE_MASK,
                    cameraPosition.longZ & ~CHUNK_SIZE_MASK);

            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, player.getMeshCollector().getBuffer());
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, optimizer.getShadowPositionBuffer());
            glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getShadowIndirectBuffer());
            glBindBuffer(GL_PARAMETER_BUFFER, optimizer.getCounterBuffer());

            long start = (long) startIndex * RenderingOptimizer.INDIRECT_COMMAND_SIZE;
            long drawCount = IntSettings.LOD_COUNT.max() * 3L * Integer.BYTES;
            int maxDrawCount = optimizer.CHUNKS_PER_LOD * 3;
            glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
            multiDrawArraysIndirectCount(start, drawCount, maxDrawCount);
        } // Opaque chunk Shadows

        if (ToggleSettings.PARTICLES_CAST_SHADOWS.value() && currentShadowIndex == 0) {
            Shader shader = AssetManager.get(Shaders.PARTICLE_SHADOW);
            shader.bind();
            shader.setUniform("projectionViewMatrix", sunMatrices[currentShadowIndex]);
            shader.setUniform("iCameraPosition",
                    cameraPosition.longX & ~CHUNK_SIZE_MASK,
                    cameraPosition.longY & ~CHUNK_SIZE_MASK,
                    cameraPosition.longZ & ~CHUNK_SIZE_MASK);
            shader.setUniform("viewPosition", sunDirection.x, sunDirection.y, sunDirection.z);
            renderParticles(shader, true);
        }

        if (ToggleSettings.PLAYER_CASTS_SHADOWS.value() && currentShadowIndex == 0) {
            Shader shader = AssetManager.get(Shaders.MODEL_SHADOW);
            shader.bind();
            renderEntitiesWithoutTextures(shader, cameraPosition, sunMatrices[currentShadowIndex]);
        }

        glColorMask(true, true, true, true);
        glDepthMask(false);

        if (ToggleSettings.GLASS_CASTS_SHADOWS.value()) {
            int startIndex = optimizer.getGlassShadowStartIndex();
            Shader shader = AssetManager.get(Shaders.GLASS);
            setUpGlassRendering(shader, sunMatrices[currentShadowIndex], cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
            shader.setUniform("lodSize", 1 << shadowLod);
            shader.setUniform("positionStartIndex", startIndex);

            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, player.getMeshCollector().getBuffer());
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, optimizer.getShadowPositionBuffer());
            glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getShadowIndirectBuffer());
            glBindBuffer(GL_PARAMETER_BUFFER, optimizer.getCounterBuffer());

            long start = (long) startIndex * RenderingOptimizer.INDIRECT_COMMAND_SIZE;
            long drawCount = (1 + IntSettings.LOD_COUNT.max() * 3L) * Integer.BYTES;
            int maxDrawCount = optimizer.CHUNKS_PER_LOD;
            glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
            multiDrawArraysIndirectCount(start, drawCount, maxDrawCount);
        }

        if (ToggleSettings.GLASS_CASTS_SHADOWS.value() && ToggleSettings.PARTICLES_CAST_SHADOWS.value() && currentShadowIndex == 0) {
            Shader shader = AssetManager.get(Shaders.GLASS_PARTICLE);
            setUpGlassRendering(shader, sunMatrices[currentShadowIndex], cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
            shader.setUniform("viewPosition", sunDirection.x, sunDirection.y, sunDirection.z);
            renderParticles(shader, false);
        }

        glDepthMask(true);
        glViewport(0, 0, Window.getWidth(), Window.getHeight());
    }

    @MainThread
    private void renderOpaqueGeometry(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.OPAQUE_GEOMETRY);
        setupOpaqueRendering(shader, projectionViewMatrix, cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ, renderTime);
        setUpShadowMappedRendering(shader);
        shader.setUniform("cameraPosition", cameraPosition.getInChunkPosition());

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, player.getMeshCollector().getBuffer());
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, optimizer.getPositionBuffer());
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getIndirectBuffer());
        glBindBuffer(GL_PARAMETER_BUFFER, optimizer.getCounterBuffer());

        int flags = getFlags(cameraPosition);
        int maxShadowLod = getMaxShadowLod();
        int maxShadowCascade = Math.min(IntSettings.SHADOW_CASCADES_COUNT.value(), optimizer.LOD_COUNT - SHADOW_LOD);

        for (int lod = 0, lodCount = optimizer.LOD_COUNT; lod < lodCount; lod++) {
            int startIndex = optimizer.getOpaqueStartIndex() + lod * optimizer.CHUNKS_PER_LOD * 7;
            glStencilFunc(GL_GEQUAL, lodCount - lod, 0xFF);
            shader.setUniform("lodSize", 1 << lod);
            shader.setUniform("flags", flags & (lod > maxShadowLod ? ~DO_SHADOW_MAPPING_BIT : -1));
            shader.setUniform("shadowIndices", Math.max(0, lod - SHADOW_LOD), maxShadowCascade);
            shader.setUniform("positionStartIndex", startIndex);

            long start = (long) startIndex * RenderingOptimizer.INDIRECT_COMMAND_SIZE;
            long drawCount = (long) lod * Integer.BYTES;
            int maxDrawCount = optimizer.CHUNKS_PER_LOD * 7;

            multiDrawArraysIndirectCount(start, drawCount, maxDrawCount);
        }
    }

    @MainThread
    private void renderOpaqueParticles(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.OPAQUE_PARTICLE);
        setupOpaqueRendering(shader, projectionViewMatrix, cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ, renderTime);
        setUpShadowMappedRendering(shader);
        glDisable(GL_STENCIL_TEST);

        int maxShadowCascade = Math.min(IntSettings.SHADOW_CASCADES_COUNT.value(), optimizer.LOD_COUNT - SHADOW_LOD);

        shader.setUniform("flags", getFlags(cameraPosition));
        shader.setUniform("viewPosition", cameraPosition.getInChunkPosition());
        shader.setUniform("shadowIndices", 0, maxShadowCascade);

        renderParticles(shader, true);
    }

    @MainThread
    private void renderEntities(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.MODEL);
        setupEntityRendering(shader, cameraPosition, projectionViewMatrix);
        if (OptionSettings.PERSPECTIVE.value() == Camera.Perspective.FIRST_PERSON && player.canRender()) {
            MovementState state = player.getMovement().getState();
            Matrix4f[] transforms = player.getRenderEntity().parentedTransforms();
            if (state.hideHeadInFirstPerson()) transforms[PlayerAnimator.HEAD].zero();
            if (state.hideBodyInFirstPerson()) transforms[PlayerAnimator.BODY].zero();
            if (ToggleSettings.HIDE_BODY_IN_FIRST_PERSON.value())
                for (int index = 0; index < transforms.length; index++)
                    if (index != PlayerAnimator.RIGHT_ARM) transforms[index].zero();
        }
        renderEntities(shader, cameraPosition, projectionViewMatrix);
    }

    @MainThread
    private void renderEntitiesWithoutTextures(Shader shader, Position cameraPosition, Matrix4f matrix) {
        Vector3l cameraChunkPosition = new Vector3l(
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);

        shader.setUniform("projectionViewMatrix", matrix);
        synchronized (Game.getWorld().entities) {
            for (Entity entity : Game.getWorld().entities) {
                if (!entity.canRender()) continue;
                renderEntity(entity, shader, cameraChunkPosition);
            }
        }
    }

    @MainThread
    private void renderEntities(Shader shader, Position cameraPosition, Matrix4f matrix) {
        Vector3l cameraChunkPosition = new Vector3l(
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);

        shader.setUniform("projectionViewMatrix", matrix);
        synchronized (Game.getWorld().entities) {
            for (Entity entity : Game.getWorld().entities) {
                if (!entity.canRender()) continue;
                glActiveTexture(shader.getNextAvailableTextureIndex());
                AssetManager.get(entity.getRenderEntity().getTextureIdentifier()).bind();
                renderEntity(entity, shader, cameraChunkPosition);
            }
        }
    }

    @MainThread
    private void renderEntity(Entity entity, Shader shader, Vector3l cameraChunkPosition) {
        Position position = entity.getToRenderPosition();
        RenderEntity renderEntity = entity.getRenderEntity();
        shader.setUniform("position",
                (position.longX - cameraChunkPosition.x) + position.fractionX,
                (position.longY - cameraChunkPosition.y) + position.fractionY,
                (position.longZ - cameraChunkPosition.z) + position.fractionZ
        );
        shader.setUniform("transformations", renderEntity.parentedTransforms());

        glBindVertexArray(renderEntity.guiElement().vao());
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        glEnableVertexAttribArray(2);

        glDrawElements(GL_TRIANGLES, renderEntity.guiElement().vertexCount(), GL_UNSIGNED_INT, 0);

        StructureModel heldItemModel = renderEntity.getHeldItemModel();
        if (!heldItemModel.canRender()) return;
        Matrix4f modelMatrix = entity.getHeldItem().getModelMatrixWhenHeld(entity.getHandPosition(), currentGameTick, gameTickFraction);
        Matrix4f parentTransform = renderEntity.parentedTransforms()[entity.getArmTransformIndex()];
        parentTransform.mul(modelMatrix, modelMatrix);

        shader.setUniform("transformations", modelMatrix);

        glBindVertexArray(heldItemModel.getBuffer());
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        glEnableVertexAttribArray(2);

        glDrawElements(GL_TRIANGLES, heldItemModel.getVertexCount(), GL_UNSIGNED_INT, 0);
    }

    @MainThread
    private void applyAmbientOcclusion(Position cameraPosition, Matrix4f projectionViewMatrix) {
        glBindFramebuffer(GL_FRAMEBUFFER, aoFramebuffer);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0});
        glClear(GL_COLOR_BUFFER_BIT);

        GuiShader shader = (GuiShader) AssetManager.get(Shaders.SSAO);
        shader.bind();
        shader.setUniform("screenSize", Window.getWidth(), Window.getHeight());
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("inChunkPosition", (float) (cameraPosition.longX & CHUNK_SIZE_MASK), cameraPosition.longY & CHUNK_SIZE_MASK, cameraPosition.longZ & CHUNK_SIZE_MASK);
        shader.setUniform("samples", IntSettings.AMBIENT_OCCLUSION_SAMPLES.value());
        shader.setTextureUniform("colorTexture", GL_TEXTURE_2D, colorTexture);
        shader.setTextureUniform("intPosTexture", GL_TEXTURE_2D, intPosTexture);

        glDisable(GL_BLEND);
        glDisable(GL_STENCIL_TEST);
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);

        shader.flipNextDrawVertically();
        shader.drawFullScreenQuad();

        glDepthMask(true);
    }

    @MainThread
    private void startTransparentRendering() {
        glDepthMask(false);
        glEnable(GL_BLEND);
        glBlendFunci(0, GL_ONE, GL_ONE);
        glBlendFunci(1, GL_ZERO, GL_ONE_MINUS_SRC_COLOR);
        glBlendEquation(GL_FUNC_ADD);
        glBindFramebuffer(GL_FRAMEBUFFER, transparencyFramebuffer);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
        glClearBufferfv(GL_COLOR, 0, new float[]{0, 0, 0, 0});
        glClearBufferfv(GL_COLOR, 1, new float[]{1, 1, 1, 1});
    }

    @MainThread
    private void renderTransparentGeometry(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.TRANSPARENT);
        setUpTransparentRendering(shader, projectionViewMatrix, cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ, renderTime);
        setUpShadowMappedRendering(shader);
        shader.setUniform("cameraPosition", cameraPosition.getInChunkPosition());

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, player.getMeshCollector().getBuffer());
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, optimizer.getPositionBuffer());
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getIndirectBuffer());
        glBindBuffer(GL_PARAMETER_BUFFER, optimizer.getCounterBuffer());

        int flags = getFlags(cameraPosition);
        int maxShadowLod = getMaxShadowLod();
        int maxShadowCascade = Math.min(IntSettings.SHADOW_CASCADES_COUNT.value(), optimizer.LOD_COUNT - SHADOW_LOD);

        for (int lod = 0, lodCount = optimizer.LOD_COUNT; lod < lodCount; lod++) {
            int startIndex = optimizer.getTransparentStartIndex() + lod * optimizer.CHUNKS_PER_LOD;
            shader.setUniform("lodSize", 1 << lod);
            shader.setUniform("flags", flags & (lod > maxShadowLod ? ~DO_SHADOW_MAPPING_BIT : -1));
            shader.setUniform("shadowIndices", Math.max(0, lod - 1), maxShadowCascade);
            shader.setUniform("positionStartIndex", startIndex);

            long start = (long) startIndex * RenderingOptimizer.INDIRECT_COMMAND_SIZE;
            long drawCount = (long) (lod + IntSettings.LOD_COUNT.max()) * Integer.BYTES;
            int maxDrawCount = optimizer.CHUNKS_PER_LOD;

            multiDrawArraysIndirectCount(start, drawCount, maxDrawCount);
        }
    }

    @MainThread
    private void finishTransparentRendering(int drawFramebuffer) {
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_STENCIL_TEST);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glBindFramebuffer(GL_FRAMEBUFFER, drawFramebuffer);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0});

        GuiShader shader = (GuiShader) AssetManager.get(Shaders.TRANSPARENCY_APPLIER);
        shader.bind();
        shader.setTextureUniform("accumulationTexture", GL_TEXTURE_2D, accumulationTexture);
        shader.setTextureUniform("revealTexture", GL_TEXTURE_2D, revealTexture);

        shader.flipNextDrawVertically();
        shader.drawFullScreenQuad();
    }

    @MainThread
    private void renderGlass(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.GLASS);
        setUpGlassRendering(shader, projectionViewMatrix, cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, player.getMeshCollector().getBuffer());
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, optimizer.getPositionBuffer());
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getIndirectBuffer());
        glBindBuffer(GL_PARAMETER_BUFFER, optimizer.getCounterBuffer());

        for (int lod = 0, lodCount = optimizer.LOD_COUNT; lod < lodCount; lod++) {
            int startIndex = optimizer.getGlassStartIndex() + lod * optimizer.CHUNKS_PER_LOD;
            glStencilFunc(GL_GEQUAL, lodCount - lod, 0xFF);
            shader.setUniform("lodSize", 1 << lod);
            shader.setUniform("positionStartIndex", startIndex);

            long start = (long) startIndex * RenderingOptimizer.INDIRECT_COMMAND_SIZE;
            long drawCount = (lod + IntSettings.LOD_COUNT.max() * 2L) * Integer.BYTES;
            int maxDrawCount = optimizer.CHUNKS_PER_LOD;

            multiDrawArraysIndirectCount(start, drawCount, maxDrawCount);
        }
    }

    @MainThread
    private void renderGlassParticles(Position cameraPosition, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.GLASS_PARTICLE);
        setUpGlassRendering(shader, projectionViewMatrix, cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ);
        glDisable(GL_STENCIL_TEST);
        shader.setUniform("viewPosition", cameraPosition.getInChunkPosition());
        renderParticles(shader, false);
    }

    @MainThread
    private void renderParticles(Shader shader, boolean opaque) {
        for (ParticleEffect particleEffect : player.getParticleCollector().getParticleEffects()) {
            if (particleEffect.isOpaque() != opaque) continue;
            shader.setUniform("lifeTimeTicks", particleEffect.lifeTimeTicks());
            shader.setUniform("aliveTicks", (int) (currentGameTick - particleEffect.spawnTick()));
            shader.setUniform("gameTickFraction", gameTickFraction);
            shader.setUniform("startPosition", particleEffect.x(), particleEffect.y(), particleEffect.z());
            glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, particleEffect.buffer());
            glDrawArraysInstanced(GL_TRIANGLES, 0, 9, particleEffect.count());
        }
    }

    @MainThread
    private void renderPlaceableHologram(Position cameraPosition, Matrix4f projectionViewMatrix) {
        VoxelTarget currentTarget = VoxelTarget.getPlayerTarget();
        VoxelTarget lockedTarget = player.getInteractionHandler().getLockedTarget();
        VoxelTarget startTarget = player.getInteractionHandler().getStartTarget();
        PlacingState state = player.getInteractionHandler().getState(currentTarget);
        Item heldItem = player.getHeldItem();

        if (!state.shouldRender()) return;
        switch (state) {
            case REPEAT -> renderRepeatVolumeIndicator(cameraPosition, projectionViewMatrix, startTarget, currentTarget, heldItem);
            case REPEAT_LOCKED -> renderRepeatVolumeIndicator(cameraPosition, projectionViewMatrix, startTarget, lockedTarget, heldItem);

            case STRUCTURE_SELECT, SHAPE ->
                    renderRepeatVolumeIndicator(cameraPosition, projectionViewMatrix, startTarget == null ? currentTarget : startTarget, currentTarget, heldItem);
            case STRUCTURE_SELECT_LOCKED ->
                    renderRepeatVolumeIndicator(cameraPosition, projectionViewMatrix, startTarget == null ? lockedTarget : startTarget, lockedTarget, heldItem);

            case STRUCTURE_PLACE -> renderStructureVolumeIndicator(cameraPosition, projectionViewMatrix, currentTarget);
            case STRUCTURE_PLACE_LOCKED -> renderStructureVolumeIndicator(cameraPosition, projectionViewMatrix, lockedTarget);

            case CAPSULE -> renderCapsuleVolumeIndicator(cameraPosition, projectionViewMatrix, startTarget, currentTarget);
            case CAPSULE_LOCKED -> renderCapsuleVolumeIndicator(cameraPosition, projectionViewMatrix, startTarget, lockedTarget);
        }
    }

    @MainThread
    private void renderCapsuleVolumeIndicator(Position cameraPosition, Matrix4f projectionViewMatrix, VoxelTarget startTarget, VoxelTarget endTarget) {
        if (startTarget == null || endTarget == null) return;

        CapsulePlaceable placeable = (CapsulePlaceable) player.getHeldItem();
        byte material = !Input.isKeyPressed(KeySettings.SPRINT)
                && OptionSettings.PLACE_MODE.value() != PlaceMode.BREAK_HELD_ONLY ? placeable.getMaterial() : AIR;

        setupHologramRendering();

        Vector3l startPosition = startTarget.offsetPosition(), endPosition = endTarget.offsetPosition();
        CapsulePlaceable.offsetPositions(startPosition, endPosition);
        Vector3l minPosition = Utils.min(startPosition, endPosition);

        placeable.setStartEndPositions(startPosition, endPosition);
        hologramModel.synchronizeModel(placeable.getPreferredSizePowOf2(), placeable.hashCode(), placeable.getStructure());

        renderHologram(cameraPosition, projectionViewMatrix, minPosition.sub(placeable.getRadius(), placeable.getRadius(), placeable.getRadius()),
                new Matrix4f(), new int[]{NORTH, TOP, WEST, SOUTH, BOTTOM, EAST}, material,
                placeable.getLengthX(), placeable.getLengthY(), placeable.getLengthZ(), 1, 1, 1);
    }

    @MainThread
    private void renderStructureVolumeIndicator(Position cameraPosition, Matrix4f projectionViewMatrix, VoxelTarget target) {
        StructurePlaceable placeable = (StructurePlaceable) player.getHeldItem();
        Vector3l position = target.offsetPosition();
        placeable.offsetPosition(position, target.side());
        hologramModel.synchronizeModel(placeable.getPreferredSizePowOf2(), placeable.hashCode(), placeable.getStructure());

        setupHologramRendering();
        glDisable(GL_CULL_FACE);

        int hologramSize = hologramModel.getSize();
        renderHologram(cameraPosition, projectionViewMatrix, position, placeable.getModelMatrix(), placeable.getSideTransform(), OUT_OF_WORLD,
                hologramSize, hologramSize, hologramSize, 1, 1, 1);
    }

    @MainThread
    private void renderRepeatVolumeIndicator(Position cameraPosition, Matrix4f projectionViewMatrix, VoxelTarget startTarget, VoxelTarget currentTarget, Item item) {
        if (startTarget == null || currentTarget == null) return;
        byte material = item instanceof ShapePlaceable shapePlaceable
                && !Input.isKeyPressed(KeySettings.SPRINT)
                && OptionSettings.PLACE_MODE.value() != PlaceMode.BREAK_HELD_ONLY ? shapePlaceable.getMaterial() : AIR;

        Vector3l startPosition = material == AIR ? startTarget.position() : startTarget.offsetPosition();
        Vector3l endPosition = material == AIR ? currentTarget.position() : currentTarget.offsetPosition();

        Placeable placeable = item instanceof Placeable ? (Placeable) item : null;
        RepeatPlaceable.offsetPositions(startPosition, endPosition, startTarget.side(), placeable);
        Vector3l minPosition = Utils.min(startPosition, endPosition);
        Vector3l maxPosition = Utils.max(startPosition, endPosition);
        maxPosition.add(1, 1, 1);

        setupHologramRendering();

        if (item instanceof ShapePlaceable shapePlaceable) {
            shapePlaceable.updateBitMap(false);
            hologramModel.synchronizeModel(shapePlaceable.getPreferredSizePowOf2(), shapePlaceable.hashCode(), shapePlaceable.getStructure());

            int countX = (int) (maxPosition.x - minPosition.x) / shapePlaceable.getLengthX();
            int countY = (int) (maxPosition.y - minPosition.y) / shapePlaceable.getLengthY();
            int countZ = (int) (maxPosition.z - minPosition.z) / shapePlaceable.getLengthZ();

            renderHologram(cameraPosition, projectionViewMatrix, minPosition, new Matrix4f(), new int[]{NORTH, TOP, WEST, SOUTH, BOTTOM, EAST}, material,
                    shapePlaceable.getLengthX(), shapePlaceable.getLengthY(), shapePlaceable.getLengthZ(), countX, countY, countZ);
        } else {
            Shader shader = AssetManager.get(Shaders.AABB_INDICATOR_SINGLE);
            shader.bind();
            shader.setUniform("iCameraPosition",
                    cameraPosition.longX & ~CHUNK_SIZE_MASK,
                    cameraPosition.longY & ~CHUNK_SIZE_MASK,
                    cameraPosition.longZ & ~CHUNK_SIZE_MASK);
            shader.setUniform("projectionViewMatrix", projectionViewMatrix);
            shader.setUniform("minPosition", minPosition);
            shader.setUniform("maxPosition", maxPosition);

            glDrawArrays(GL_TRIANGLES, 0, RenderingOptimizer.AABB_VERTEX_COUNT);
        }
    }

    @MainThread
    private static void setupHologramRendering() {
        glEnable(GL_DEPTH_TEST);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_BLEND);
        glEnable(GL_CULL_FACE);
        glDisable(GL_STENCIL_TEST);
        glDepthMask(true);
    }

    @MainThread
    private void renderHologram(Position cameraPosition, Matrix4f projectionViewMatrix, Vector3l startPosition, Matrix4f modelMatrix,
                                int[] sideTransform, byte material,
                                int lengthX, int lengthY, int lengthZ,
                                int countX, int countY, int countZ) {
        TextureArray materialsTexture = AssetManager.get(TextureArrays.MATERIALS);
        Shader shader = AssetManager.get(Shaders.VOLUME_INDICATOR);
        shader.bind();
        shader.setUniform("iCameraPosition",
                cameraPosition.longX & ~CHUNK_SIZE_MASK,
                cameraPosition.longY & ~CHUNK_SIZE_MASK,
                cameraPosition.longZ & ~CHUNK_SIZE_MASK);
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
        shader.setUniform("modelMatrix", modelMatrix);
        shader.setUniform("sideTransform", sideTransform);
        shader.setUniform("instanceCount", countX, countY, countZ);
        shader.setUniform("instanceSize", lengthX, lengthY, lengthZ);
        shader.setUniform("startPosition", startPosition);

        shader.setUniform("maxTextureSize", materialsTexture.maxTextureSize());
        shader.setUniform("material", material);
        shader.setTextureUniform("textures", materialsTexture);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, hologramModel.getBuffer());
        glDrawArraysInstanced(GL_TRIANGLES, 0, hologramModel.getVertexCount(), countX * countY * countZ);
    }

    @MainThread
    private void renderChat() {
        long currentTime = System.nanoTime();

        ChatTextField chatTextField = firstChildOf(ChatTextField.class);
        Vector2f defaultTextSize = ((FontOption) CoreOptionSettings.FONT.value()).getDefaultTextSize();
        Vector2f position = new Vector2f();
        TextShader shader = (TextShader) AssetManager.get(CoreShaders.TEXT);
        shader.bind();
        float lineSeparation = defaultTextSize.y * CoreFloatSettings.TEXT_SIZE.value();
        float chatMessageDuration = FloatSettings.CHAT_MESSAGE_DURATION.value();
        float chatHeight = chatTextField == null || !chatTextField.isVisible() ? 0.0F : chatTextField.getSizeToParent().y + chatTextField.getOffsetToParent().y;
        float scroll = chatTextField == null ? 0.0F : chatTextField.getInput().getScroll();

        int lineCount = 0;
        ArrayList<ChatMessage> messages = this.messages;
        for (int messageIndex = messages.size() - 1; messageIndex >= 0; messageIndex--) {
            ChatMessage chatMessage = messages.get(messageIndex);
            if (!player.isChatOpen() && (currentTime - chatMessage.timestamp()) / 1_000_000_000D > chatMessageDuration) return;

            int messageLines = chatMessage.lines().length;
            if (messageLines == 0) continue;
            Color color = chatMessage.color().getColor();
            String prefix = chatMessage.prefix();
            float prefixSize = TextShader.getTextLength(prefix, false);

            position.set(0.0F, (lineCount + messageLines - 1) * lineSeparation + chatHeight - scroll);
            shader.drawText(position, prefix, color, false);

            lineCount += messageLines;
            for (String line : chatMessage.lines()) {
                lineCount--;
                position.set(prefixSize, lineCount * lineSeparation + chatHeight - scroll);
                if (position.y >= 1.0F) return;
                shader.drawText(position, line, color, false);
            }
            lineCount += messageLines;
        }
    }

    @MainThread
    private void renderDebugInfo() {
        boolean debugScreenOpen = ToggleSettings.OPEN_DEBUG_MENU.value();
        int textLine = 0;
        for (DebugScreenLine debugLine : debugLines) if (debugLine.shouldShow(debugScreenOpen)) debugLine.render(++textLine);
    }

    @MainThread
    public void renderOccluders(Position cameraPosition, Matrix4f projectionViewMatrix) {
        int lod = IntSettings.DEBUG_VISUALIZATION_LOD.value();
        if (lod < 0 || lod >= optimizer.LOD_COUNT) return;
        Shader shader = AssetManager.get(Shaders.AABB_INDICATOR_DEBUG);
        shader.bind();
        shader.setUniform("targetLod", lod);
        shader.setUniform("startIndex", RenderingOptimizer.getOccluderStartIndex());
        shader.setUniform("padding", 0);
        setUpVolumeRendering(cameraPosition, projectionViewMatrix, shader);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, optimizer.getAABBBuffer());
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getAABBIndirectBuffer());

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glDrawArraysIndirect(GL_TRIANGLES, (long) IntSettings.LOD_COUNT.max() * RenderingOptimizer.INDIRECT_COMMAND_SIZE);
    }

    @MainThread
    public void renderOccludees(Position cameraPosition, Matrix4f projectionViewMatrix) {
        int lod = IntSettings.DEBUG_VISUALIZATION_LOD.value();
        if (lod < 0 || lod >= optimizer.LOD_COUNT) return;
        Shader shader = AssetManager.get(Shaders.AABB_INDICATOR_DEBUG);
        shader.bind();
        shader.setUniform("targetLod", lod);
        shader.setUniform("startIndex", optimizer.getOccludeeStartIndex());
        shader.setUniform("padding", 1);
        setUpVolumeRendering(cameraPosition, projectionViewMatrix, shader);

        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, optimizer.getAABBBuffer());
        glBindBuffer(GL_DRAW_INDIRECT_BUFFER, optimizer.getAABBIndirectBuffer());

        glBindVertexArray(AssetManager.get(CoreVertexArrays.DUMMY).id());
        glMultiDrawArraysIndirect(GL_TRIANGLES, 0, optimizer.LOD_COUNT, RenderingOptimizer.INDIRECT_COMMAND_SIZE);
    }

    @MainThread
    private static void renderDebugTexture2D(int texture) {
        GuiShader shader = (GuiShader) AssetManager.get(CoreShaders.GUI);
        shader.bind();
        shader.flipNextDrawVertically();
        glDisable(GL_BLEND);
        shader.drawQuad(new Vector2f(0.0F, 0.0F), new Vector2f(0.5F, 0.5F), new Texture2D(texture));
    }

    @MainThread
    private static void renderDebugTexture3D(int texture, int layer, boolean isShadowTexture) {
        if (isShadowTexture) {
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_COMPARE_MODE, GL_NONE);
        }

        GuiShader shader = (GuiShader) AssetManager.get(Shaders.TEXTURE_LAYER);
        shader.bind();
        shader.setUniform("layer", layer);
        shader.flipNextDrawVertically();
        glDisable(GL_BLEND);
        shader.drawQuad(new Vector2f(0.0F, 0.0F), new Vector2f(0.5F, 0.5F), new Texture3D(texture, GL_TEXTURE_2D_ARRAY));

        if (isShadowTexture) {
            glBindTexture(GL_TEXTURE_2D_ARRAY, texture);
            glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
            glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
        }
    }

    @MainThread
    private static void renderEntityHitboxes(Position cameraPositon, Matrix4f projectionViewMatrix) {
        Shader shader = AssetManager.get(Shaders.AABB_INDICATOR_SINGLE);
        shader.bind();
        setUpVolumeRendering(cameraPositon, projectionViewMatrix, shader);
        glEnable(GL_CULL_FACE);
        glDepthMask(true);
        boolean isFirstPerson = OptionSettings.PERSPECTIVE.value() == Camera.Perspective.FIRST_PERSON;

        synchronized (Game.getWorld().entities) {
            for (Entity entity : Game.getWorld().entities) {
                if (isFirstPerson && entity instanceof Player) continue;
                Vector3l maxPosition = entity.getMaxCoordinate();
                Vector3l minPosition = entity.getMinCoordinate();

                shader.setUniform("minPosition", maxPosition);
                shader.setUniform("maxPosition", minPosition);

                glDrawArrays(GL_TRIANGLES, 0, RenderingOptimizer.AABB_VERTEX_COUNT);
            }
        }
    }

    @MainThread
    private static void setUpVolumeRendering(Position cameraPositon, Matrix4f projectionViewMatrix, Shader shader) {
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_CULL_FACE);
        glDisable(GL_STENCIL_TEST);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glEnable(GL_BLEND);
        glDepthMask(false);

        shader.setUniform("iCameraPosition",
                cameraPositon.longX & ~CHUNK_SIZE_MASK,
                cameraPositon.longY & ~CHUNK_SIZE_MASK,
                cameraPositon.longZ & ~CHUNK_SIZE_MASK);
        shader.setUniform("projectionViewMatrix", projectionViewMatrix);
    }


    @MainThread
    private void createTextures(int width, int height) {
        colorTexture = CoreObjectLoader.createTexture2D(GL_RGBA8, width, height, GL_RGBA, GL_UNSIGNED_BYTE, GL_NEAREST);
        aoColorTexture = CoreObjectLoader.createTexture2D(GL_RGBA8, width, height, GL_RGBA, GL_UNSIGNED_BYTE, GL_NEAREST);
        intPosTexture = CoreObjectLoader.createTexture2D(GL_RGBA16I, width, height, GL_RGBA_INTEGER, GL_SHORT, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_BORDER);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_BORDER);
        glTexParameteriv(GL_TEXTURE_2D, GL_TEXTURE_BORDER_COLOR, new int[]{1000, 1000, 1000, 6});

        depthTexture = CoreObjectLoader.createTexture2D(GL_DEPTH32F_STENCIL8, width, height, GL_DEPTH_STENCIL, GL_FLOAT_32_UNSIGNED_INT_24_8_REV, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameterfv(GL_TEXTURE_2D, GL_TEXTURE_BORDER_COLOR, new float[]{0, 0, 0, 0});

        accumulationTexture = CoreObjectLoader.createTexture2D(GL_RGBA16F, width, height, GL_RGBA, GL_HALF_FLOAT, GL_NEAREST);
        revealTexture = CoreObjectLoader.createTexture2D(GL_R8, width, height, GL_RED, GL_FLOAT, GL_NEAREST);
        glBindTexture(GL_TEXTURE_2D, 0);
        createShadowTextures();
    }

    @MainThread
    private void createFrameBuffers() {
        framebuffer = glCreateFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, colorTexture, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, intPosTexture, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, depthTexture, 0);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Frame buffer not complete. status " + Integer.toHexString(glCheckFramebufferStatus(GL_FRAMEBUFFER)));

        aoFramebuffer = glCreateFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, aoFramebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, aoColorTexture, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, depthTexture, 0);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0});
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("AO Frame buffer not complete. status " + Integer.toHexString(glCheckFramebufferStatus(GL_FRAMEBUFFER)));

        transparencyFramebuffer = glCreateFramebuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, transparencyFramebuffer);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, accumulationTexture, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT1, GL_TEXTURE_2D, revealTexture, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_TEXTURE_2D, depthTexture, 0);
        glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0, GL_COLOR_ATTACHMENT1});
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
            throw new IllegalStateException("Transparency buffer not complete. status " + Integer.toHexString(glCheckFramebufferStatus(GL_FRAMEBUFFER)));

        createShadowFrameBuffers();
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    @MainThread
    private void createShadowTextures() {
        int shadowCascades = IntSettings.SHADOW_CASCADES_COUNT.value();

        shadowTexture = CoreObjectLoader.createTexture2DArray(GL_DEPTH_COMPONENT32F, SHADOW_MAP_SIZE, SHADOW_MAP_SIZE, shadowCascades, GL_DEPTH_COMPONENT, GL_FLOAT, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_BORDER);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_BORDER);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_BORDER);
        glTexParameterfv(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_BORDER_COLOR, new float[]{0, 0, 0, 0});

        shadowColorTexture = CoreObjectLoader.createTexture2DArray(GL_RGB8, SHADOW_MAP_SIZE, SHADOW_MAP_SIZE, shadowCascades, GL_RGB, GL_UNSIGNED_BYTE, GL_LINEAR);
        glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
    }

    @MainThread
    private void createShadowFrameBuffers() {
        int shadowCascades = IntSettings.SHADOW_CASCADES_COUNT.value();
        shadowFramebuffers = new int[shadowCascades];
        sunMatrices = new Matrix4f[shadowCascades];
        shadowSnapshotPositions = new Position[shadowCascades];

        for (int index = 0; index < shadowCascades; index++) {
            sunMatrices[index] = new Matrix4f();
            shadowFramebuffers[index] = glCreateFramebuffers();
            glBindFramebuffer(GL_FRAMEBUFFER, shadowFramebuffers[index]);
            glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, shadowTexture, 0, index);
            glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, shadowColorTexture, 0, index);
            glDrawBuffers(new int[]{GL_COLOR_ATTACHMENT0});
            if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Shadow Frame buffer " + index + " not complete. status " + Integer.toHexString(glCheckFramebufferStatus(GL_FRAMEBUFFER)));
        }
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
    }

    @MainThread
    private void deleteTextures() {
        glDeleteTextures(new int[]{colorTexture, depthTexture, intPosTexture, shadowTexture, shadowColorTexture, accumulationTexture, revealTexture, aoColorTexture});
    }

    @MainThread
    private void deleteFrameBuffers() {
        glDeleteFramebuffers(shadowFramebuffers);
        glDeleteFramebuffers(new int[]{framebuffer, transparencyFramebuffer, aoFramebuffer});
    }

    @MainThread
    private void reloadShadowMaps() {
        glDeleteTextures(new int[]{shadowTexture, shadowColorTexture});
        glDeleteFramebuffers(shadowFramebuffers);
        createShadowTextures();
        createShadowFrameBuffers();
    }


    @MainThread
    private static void multiDrawArraysIndirectCount(long indirect, long drawCount, int maxDrawCount) {
        GLCapabilities capabilities = Window.getCapabilities();
        if (capabilities.OpenGL46)
            glMultiDrawArraysIndirectCount(GL_TRIANGLES, indirect, drawCount, maxDrawCount, RenderingOptimizer.INDIRECT_COMMAND_SIZE);
        else if (capabilities.GL_ARB_indirect_parameters)
            ARBIndirectParameters.glMultiDrawArraysIndirectCountARB(GL_TRIANGLES, indirect, drawCount, maxDrawCount, RenderingOptimizer.INDIRECT_COMMAND_SIZE);
        else  {
            int[] count = new int[1];
            glGetBufferSubData(GL_PARAMETER_BUFFER, drawCount, count);
            glMultiDrawArraysIndirect(GL_TRIANGLES, indirect, count[0], RenderingOptimizer.INDIRECT_COMMAND_SIZE);
        }
    }

    @MainThread
    private static int getFlags(Position cameraPosition) {
        boolean headUnderWater = Game.getWorld().getMaterial(cameraPosition.longX, cameraPosition.longY, cameraPosition.longZ) == WATER;
        boolean useShadowMapping = ToggleSettings.USE_SHADOW_MAPPING.value();
        boolean doGlassShadows = ToggleSettings.GLASS_CASTS_SHADOWS.value();
        return (doGlassShadows ? DO_GLASS_SHADOWS_BIT : 0) | (useShadowMapping ? DO_SHADOW_MAPPING_BIT : 0) | (headUnderWater ? HEAD_UNDER_WATER_BIT : 0);
    }

    private static Vector3f getSunDirection(float renderTime) {
        final float downwardsSunPart = FloatSettings.DOWNWARD_SUN_DIRECTION.value();
        final float normalizer = (float) Math.sqrt(1 - downwardsSunPart * downwardsSunPart);

        float alpha = (float) (renderTime * Math.PI);

        return new Vector3f(
                (float) -Math.sin(alpha) * normalizer,
                downwardsSunPart,
                (float) -Math.cos(alpha) * normalizer
        );
    }

    private static int getMaxShadowLod() {
        if (Game.getWorld().LOD_COUNT <= SHADOW_LOD) return -1;
        return SHADOW_LOD + IntSettings.SHADOW_CASCADES_COUNT.value();
    }

    private long currentGameTick;
    private float gameTickFraction, renderTime;
    private ArrayList<ChatMessage> messages = new ArrayList<>();
    private RenderingOptimizer optimizer;
    private final ArrayList<Long> frameTimes = new ArrayList<>();
    private final ArrayList<DebugScreenLine> debugLines;
    private final ArrayList<Renderable> hudElements = new ArrayList<>();
    private final UiElement crosshair;
    private final Player player;

    private Position lastCameraPosition;
    private Matrix4f lastProjectionViewMatrix;
    private final StructureModel hologramModel = new StructureModel(StructureModel.BufferFormat.STRUCTURE);

    private int aoFramebuffer, aoColorTexture;
    private int framebuffer, colorTexture, depthTexture, intPosTexture;
    private int shadowTexture, shadowColorTexture, currentShadowIndex = 0;
    private int[] shadowFramebuffers;
    private Matrix4f[] sunMatrices;
    private Position[] shadowSnapshotPositions;
    private int transparencyFramebuffer, accumulationTexture, revealTexture;
    private long bufferFence = 0;

    private static final int HEAD_UNDER_WATER_BIT = 1;
    private static final int DO_SHADOW_MAPPING_BIT = 2;
    private static final int DO_GLASS_SHADOWS_BIT = 4;
}
