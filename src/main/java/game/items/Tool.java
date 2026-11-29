package game.items;

import core.assets.AssetManager;
import core.utils.MainThread;
import core.utils.Saver;

import game.assets.StructureIdentifier;
import game.entities.Entity;
import game.player.interaction.InteractionHandler;
import game.player.interaction.PlaceDestroyInfo;
import game.player.interaction.PlacingState;
import game.player.interaction.VoxelTarget;
import game.server.Game;
import game.server.generation.Structure;
import game.utils.ServerThread;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

public final class Tool extends Item {

    public Tool(Saver<?> saver) {
        super(ItemType.TOOL);
        type = saver.loadEnum(ToolType.class);
        grade = saver.loadEnum(ToolGrade.class);
        structureIdentifier = createStructureIdentifier(grade, type);
    }

    public Tool(ToolType type, ToolGrade grade) {
        super(ItemType.TOOL);
        this.type = type;
        this.grade = grade;
        structureIdentifier = createStructureIdentifier(grade, type);
    }

    @Override
    @ServerThread
    public void use(InteractionHandler interactionHandler, PlaceDestroyInfo info) {
        long currentGameTick = Game.getServer().getCurrentGameTick();
        if (currentGameTick >= info.lastActionGameTick + type.getAttackTime())
            interactionHandler.attemptEntityInteraction(info, this, false);
        else info.forceAction = false;
    }

    @Override
    @ServerThread
    public void attack(InteractionHandler interactionHandler, PlaceDestroyInfo info) {
        long currentGameTick = Game.getServer().getCurrentGameTick();
        if (currentGameTick >= info.lastActionGameTick + type.getAttackTime())
            interactionHandler.attemptEntityInteraction(info, this, true);
        else info.forceAction = false;
    }

    @Override
    public void saveSelf(Saver<?> saver) {
        saver.saveEnum(type);
        saver.saveEnum(grade);
    }

    @Override
    @MainThread
    public Matrix4f getModelMatrixWhenHeld(Vector3f handPosition, long currentGameTick, float gameTickFraction) {
        float ticksPassed = gameTickFraction + (currentGameTick - lastUsageTick);
        Vector2f angles = isAnimationPlaying(lastUsageTick, currentGameTick) ? type.getHeldAngle(ticksPassed) : null;
        float xAngle = angles == null ? 0 : angles.x;
        float yAngle = angles == null ? 0 : angles.y;

        return super.getModelMatrixWhenHeld(handPosition, currentGameTick, gameTickFraction)
                .rotate(xAngle, 1, 0, 0)
                .translate(0, 0, type.getHeldOffset(lastUsageTick, currentGameTick, gameTickFraction))
                .rotate((float) -Math.PI * 0.5F, 1, 0, 0)
                .rotate((float) Math.PI + yAngle, 0, 1, 0);
    }

    @Override
    @MainThread
    public void applyAnimation(float gameTickFraction, long lastUsageTick, Entity entity) {
        int animationLength = getAnimationLength();
        long currentTick = Game.getServer().getCurrentGameTick();
        if (currentTick > lastUsageTick + animationLength) return;

        float ticksPassed = Math.min(gameTickFraction + (currentTick - lastUsageTick), animationLength);
        Matrix4f transform = entity.getRenderEntity().transforms()[entity.getArmTransformIndex()];
        this.lastUsageTick = lastUsageTick;

        boolean hasCustomAnimation = type.applyAnimation(ticksPassed, transform);
        if (!hasCustomAnimation) super.applyAnimation(gameTickFraction, lastUsageTick, entity);
    }

    @Override
    public PlacingState getPlacingState(VoxelTarget currentTarget, boolean isLocked, boolean isRepeat) {
        return PlacingState.NONE;
    }

    @Override
    public Structure getStructure() {
        return AssetManager.get(structureIdentifier);
    }

    @Override
    public String get() {
        return "%s %s".formatted(grade.get(), type.get());
    }

    @Override
    public int getAnimationLength() {
        return type.getAttackTime();
    }

    @Override
    public int getReach() {
        return type.getReach();
    }

    @Override
    public int getDamage() {
        return type.getDamage() + grade.getDamage();
    }

    private static StructureIdentifier createStructureIdentifier(ToolGrade grade, ToolType type) {
        return new StructureIdentifier("%s_%s".formatted(grade.name(), type.name()));
    }

    private long lastUsageTick;
    private final ToolType type;
    private final ToolGrade grade;
    private final StructureIdentifier structureIdentifier;
}
