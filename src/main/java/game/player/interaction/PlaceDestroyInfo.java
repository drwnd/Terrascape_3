package game.player.interaction;

import game.server.Game;

import static org.lwjgl.glfw.GLFW.*;

public final class PlaceDestroyInfo {
    public long lastActionGameTick = 0;
    public boolean forceAction = false;
    public boolean buttonIsHeld = false;

    public void setUsed(long currentGameTick) {
        forceAction = false;
        lastActionGameTick = currentGameTick;
        Game.getPlayer().setLastInteractionTick(currentGameTick);
    }

    public void update(int action) {
        buttonIsHeld = action == GLFW_PRESS;
        if (buttonIsHeld) forceAction = true;
    }
}
