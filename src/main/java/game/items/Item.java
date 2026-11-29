package game.items;

import core.language.Translatable;
import core.utils.MainThread;
import core.utils.Saver;

import game.entities.Entity;
import game.player.interaction.InteractionHandler;
import game.player.interaction.PlaceDestroyInfo;
import game.player.interaction.PlacingState;
import game.player.interaction.VoxelTarget;
import game.server.Game;
import game.server.generation.Structure;
import game.settings.IntSettings;
import game.utils.ServerThread;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public abstract class Item implements Saver.Savable, Translatable {

    public Item(ItemType itemType) {
        this.itemType = itemType;
    }

    @Override
    public final void save(Saver<?> saver) {
        saver.saveEnum(itemType);
        saveSelf(saver);
    }

    public static Item loadGeneric(Saver<?> saver) {
        ItemType type = saver.loadEnum(ItemType.class);
        return type.getItem(saver);
    }

    @ServerThread
    public void use(InteractionHandler interactionHandler, PlaceDestroyInfo info) {
        info.setUsed(Game.getServer().getCurrentGameTick());
    }

    @ServerThread
    public void attack(InteractionHandler interactionHandler, PlaceDestroyInfo info) {
        info.setUsed(Game.getServer().getCurrentGameTick());
    }

    @MainThread
    public void applyAnimation(float gameTickFraction, long lastUsageTick, Entity entity) {
        int animationLength = getAnimationLength();
        long currentTick = Game.getServer().getCurrentGameTick();
        if (currentTick > lastUsageTick + animationLength) return;

        float ticksPassed = Math.min(gameTickFraction + (currentTick - lastUsageTick), animationLength);

        entity.getRenderEntity().transforms()[entity.getArmTransformIndex()]
                .rotate((float) Math.sin(ticksPassed * Math.PI / animationLength), 0, 0, 1)
                .rotate((float) Math.sin(ticksPassed * Math.PI * 2 / animationLength) * (1 - ticksPassed / animationLength) * 2, 1, 0, 0);
    }

    public boolean isAnimationPlaying(long animationStartTick, long currentGameTick) {
        return currentGameTick < animationStartTick + getAnimationLength();
    }

    @Override
    public String translationFileName() {
        return "items";
    }

    @Override
    public int ordinal() {
        return itemType.ordinal();
    }

    public boolean rotateStructureDisplay() {
        return false;
    }

    public abstract void saveSelf(Saver<?> saver);

    public abstract PlacingState getPlacingState(VoxelTarget currentTarget, boolean isLocked, boolean isRepeat);

    public Matrix4f getModelMatrixWhenHeld(Vector3f handPosition, long currentGameTick, float gameTickFraction) {
        return new Matrix4f().translate(handPosition);
    }

    public static Matrix4f getSimpleHeldModelMatrix(Vector3f handPosition) {
        return new Matrix4f().translate(handPosition)
                .translate(0, 0, -4)
                .rotate((float) Math.PI * 0.25F, 1, 0, 0)
                .rotate((float) Math.PI * 0.25F, 0, 1, 0)
                .rotate((float) Math.PI * 0.25F, 0, 0, 1);
    }

    public int getReach() {
        return IntSettings.REACH.value();
    }

    public int getAnimationLength() {
        return 8;
    }

    public int getUseDestroyInterval() {
        return getAnimationLength();
    }

    public int getDamage() {
        return 1;
    }

    @MainThread
    public abstract Structure getStructure();

    @MainThread
    public Structure getHeldStructure() {
        return getStructure();
    }

    private final ItemType itemType;
}
