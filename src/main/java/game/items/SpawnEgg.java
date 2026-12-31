package game.items;

import core.assets.AssetManager;
import core.utils.Saver;

import game.assets.EntityType;
import game.player.interaction.*;
import game.server.Game;
import game.server.generation.Structure;
import game.utils.Position;
import game.utils.ServerThread;

import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class SpawnEgg extends Item {

    public SpawnEgg(EntityType entityType) {
        super(ItemType.SPAWN_EGG);
        this.entityType = entityType;
    }

    public static SpawnEgg load(Saver<?> saver) {
        EntityType entityType = saver.loadEnum(EntityType.class);
        return new SpawnEgg(entityType);
    }

    @Override
    public void saveSelf(Saver<?> saver) {
        saver.saveEnum(entityType);
    }

    @Override
    @ServerThread
    public void use(InteractionHandler interactionHandler, PlaceDestroyInfo info) {
        VoxelTarget voxelTarget = VoxelTarget.getPlayerTarget();
        EntityTarget entityTarget = EntityTarget.getPlayerTarget();

        if (!interactionHandler.isTargetingVoxel(voxelTarget, entityTarget)) return;
        Game.getServer().spawnEntity(entityType.getEntity(new Position(voxelTarget.offsetPosition(), new Vector3f())));
        info.setUsed(Game.getServer().getCurrentGameTick());
    }

    @Override
    public PlacingState getPlacingState(VoxelTarget currentTarget, boolean isLocked, boolean isRepeat) {
        return PlacingState.NONE;
    }

    @Override
    public Structure getStructure() {
        return AssetManager.get(entityType.getStructureIdentifier());
    }

    @Override
    public Matrix4f getModelMatrixWhenHeld(Vector3f handPosition, long currentGameTick, float gameTickFraction) {
        return super.getModelMatrixWhenHeld(handPosition, currentGameTick, gameTickFraction)
                .translate(0, -4, -2)
                .rotate((float) -Math.PI * 0.125F, 1, 0, 0);
    }

    @Override
    public String get() {
        String translation = super.get();
        return translation.formatted(entityType.get());
    }

    @Override
    public boolean rotateStructureDisplay() {
        return true;
    }

    private final EntityType entityType;
}
