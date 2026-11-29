package game.items;

import core.assets.AssetManager;
import core.language.Translatable;
import core.utils.FileManager;
import core.utils.MathUtils;

import game.server.Game;

import com.google.gson.Gson;
import org.joml.Matrix4f;
import org.joml.Vector2f;

import java.nio.file.Path;

public enum ToolType implements Translatable {

    SWORD, SPEAR, KNIFE, SCIMITAR, AXE, PICKAXE, SHOVEL, WARHAMMER;

    public static final float WARHAMMER_DOWNSWING_TIME = 0.25F;
    public static final float SPEAR_THRUST_TIME = 0.15F;
    public static final float TOOL_SWING_TIME = 0.25F;

    static {
        AssetManager.addDeleteAllCallback(() -> {
            for (ToolType type : values()) type.load();
        });
    }

    ToolType() {
        load();
    }

    public int getDamage() {
        return damage;
    }

    public int getAttackTime() {
        return attackTime;
    }

    public int getReach() {
        return reach;
    }

    @Override
    public String translationFileName() {
        return "toolTypes";
    }


    float getHeldOffset(long lastUsageTick, float currentGameTick, float gameTickFraction) {
        float ticksPassed = gameTickFraction + (currentGameTick - lastUsageTick);
        if (ticksPassed > attackTime) return heldOffset;
        return switch (this) {
            case WARHAMMER -> {
                float downSwingTime = attackTime * WARHAMMER_DOWNSWING_TIME;
                if (ticksPassed < downSwingTime) yield 3;
                yield MathUtils.lerp(3, heldOffset, (ticksPassed - downSwingTime) / (attackTime - downSwingTime));
            }
            case SPEAR -> {
                float thrustTime = attackTime * SPEAR_THRUST_TIME;
                if (ticksPassed < thrustTime) yield MathUtils.lerp(heldOffset, 3, ticksPassed / thrustTime);
                yield MathUtils.lerp(3, heldOffset, (ticksPassed - thrustTime) / (attackTime - thrustTime));
            }
            default -> heldOffset;
        };
    }

    Vector2f getHeldAngle(float ticksPassed) {
        return switch (this) {
            case SPEAR -> {
                float xAngle = 0;
                float thrustTime = attackTime * ToolType.SPEAR_THRUST_TIME;
                if (ticksPassed < thrustTime) xAngle -= MathUtils.lerp(0, (float) Math.PI * 0.4F, ticksPassed / thrustTime);
                else xAngle -= MathUtils.lerp((float) Math.PI * 0.4F, 0, (ticksPassed - thrustTime) / (attackTime - thrustTime));
                yield new Vector2f(xAngle, 0);
            }
            case SHOVEL -> {
                float xAngle = 0, yAngle = 0;
                float thrustTime = attackTime * ToolType.TOOL_SWING_TIME;
                if (ticksPassed < thrustTime) {
                    xAngle -= MathUtils.lerp(0, (float) Math.PI * 0.4F, ticksPassed / thrustTime);
                    yAngle += MathUtils.lerp(0, (float) Math.PI * 0.5F, ticksPassed / thrustTime);
                } else {
                    xAngle -= MathUtils.lerp((float) Math.PI * 0.4F, 0, (ticksPassed - thrustTime) / (attackTime - thrustTime));
                    yAngle += MathUtils.lerp((float) Math.PI * 0.5F, 0, (ticksPassed - thrustTime) / (attackTime - thrustTime));
                }
                yield new Vector2f(xAngle, yAngle);
            }
            default -> null;
        };
    }

    boolean applyAnimation(float ticksPassed, Matrix4f transform) {
        switch (this) {
            case WARHAMMER -> applySwingingAnimation(ticksPassed, transform, attackTime * WARHAMMER_DOWNSWING_TIME, 0.5F);
            case AXE, PICKAXE -> applySwingingAnimation(ticksPassed, transform, attackTime * TOOL_SWING_TIME, 0.35F);
            case SPEAR -> applyThrustingAnimation(ticksPassed, transform, attackTime * ToolType.SPEAR_THRUST_TIME);
            case SHOVEL -> applyThrustingAnimation(ticksPassed, transform, attackTime * ToolType.TOOL_SWING_TIME);
        }
        return switch (this) {
            case WARHAMMER, SPEAR, AXE, PICKAXE, SHOVEL -> true;
            case KNIFE, SCIMITAR, SWORD -> false;
        };
    }


    private void applySwingingAnimation(float ticksPassed, Matrix4f transform, float swingTime, float overshoot) {
        if (ticksPassed < swingTime)
            transform.rotate((float) Math.PI * overshoot * (1 - 1.5F * ticksPassed / swingTime), 1, 0, 0);
        else transform.rotate((float) -Math.PI * overshoot * 0.5F * (1 - (ticksPassed - swingTime) / (attackTime - swingTime)), 1, 0, 0);
        transform.rotate((float) (Math.PI * 0.125 * Math.cos(Math.PI * 0.5 * ticksPassed / attackTime)), 0, 1, 0);
    }

    private void applyThrustingAnimation(float ticksPassed, Matrix4f transform, float thrustTime) {
        float pitch = (float) Math.PI * 0.4F - (float) Math.toRadians(Game.getPlayer().getCamera().getRotation().x);
        if (ticksPassed < thrustTime)
            transform.rotate(pitch * ticksPassed / thrustTime, 1, 0, 0);
        else transform.rotate(pitch * (1 - (ticksPassed - thrustTime) / (attackTime - thrustTime)), 1, 0, 0);
    }

    private void load() {
        Path assetFilepath = AssetManager.getAssetFilepath(Path.of("items", "toolTypes", name() + ".json"));
        ToolTypeData data = new Gson().fromJson(FileManager.loadJson(assetFilepath), ToolTypeData.class);
        this.heldOffset = data.heldOffset;
        this.damage = data.damage;
        this.attackTime = data.attackTime;
        this.reach = data.reach;
    }

    private float heldOffset;
    private int damage, attackTime, reach;

    private record ToolTypeData(float heldOffset, int damage, int attackTime, int reach) {
    }
}
