package game.player.interaction;

import core.assets.AssetManager;
import core.utils.MainThread;
import core.utils.Saver;

import game.assets.StructureIdentifier;
import game.items.Item;
import game.items.ItemType;
import game.server.generation.Structure;

import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class StructureSelector extends Item {

    public StructureSelector() {
        super(ItemType.STRUCTURE_SELECTOR);
    }

    @Override
    public PlacingState getPlacingState(VoxelTarget currentTarget, boolean isLocked, boolean isRepeat) {
        return isLocked ? PlacingState.STRUCTURE_SELECT_LOCKED : PlacingState.STRUCTURE_SELECT;
    }

    @Override
    public Structure getStructure() {
        return AssetManager.get(new StructureIdentifier("BLUEPRINT"));
    }

    @Override
    @MainThread
    public Structure getHeldStructure() {
        return AssetManager.get(new StructureIdentifier("MINI_BLUEPRINT"));
    }

    @Override
    public Matrix4f getModelMatrixWhenHeld(Vector3f handPosition, long currentGameTick, float gameTickFraction) {
        return Item.getSimpleHeldModelMatrix(handPosition);
    }

    @Override
    public void saveSelf(Saver<?> saver) {

    }
}
