package game.player.inventory;

import core.renderables.Renderable;
import core.renderables.TextElement;
import core.rendering_api.Window;
import core.utils.MainThread;

import game.assets.EntityType;
import game.items.*;
import game.player.interaction.ChunkRebuildPlaceable;
import game.player.interaction.StructureSelector;

import game.settings.FloatSettings;
import org.joml.Vector2f;
import org.joml.Vector2i;

import java.util.ArrayList;

public final class MiscellaneousTab extends Renderable implements InventoryTab {

    @MainThread
    public MiscellaneousTab(Vector2f sizeToParent, Vector2f offsetToParent) {
        super(sizeToParent, offsetToParent);
        setVisible(false);
        setDoAutoFocusScaling(false);
        setScaleWithGuiSize(false);

        itemNameDisplay.setAddTransparentBackground(true);
        itemNameDisplay.setDoAutoFocusScaling(false);
        itemNameDisplay.setScaleWithGuiSize(false);

        addItem(new ChunkRebuildPlaceable());
        addItem(new StructureSelector());
        for (EntityType entityType : EntityType.values()) addItem(new SpawnEgg(entityType));
        for (ToolGrade grade : ToolGrade.values())
            for (ToolType type : ToolType.values()) addItem(new Tool(type, grade));

        addRenderable(itemNameDisplay);
        updateDisplayPositions();
    }

    @Override
    @MainThread
    public Item getSelectedItem(Vector2i pixelCoordinate) {
        for (ItemDisplay display : displays) if (display.display.containsPixelCoordinate(pixelCoordinate)) return display.item;
        return null;
    }

    @Override
    public void handleScroll(Vector2i pixelCoordinate, double yScroll) {

    }

    @Override
    @MainThread
    public void hoverOver(Vector2i pixelCoordinate) {
        Item item = getSelectedItem(pixelCoordinate);
        itemNameDisplay.setVisible(item != null);
        if (item == null) return;
        itemNameDisplay.setText(item);
        Vector2f size = Window.toPixelSize(getSize(), scalesWithGuiSize());
        Vector2f position = Window.toPixelCoordinate(getPosition(), scalesWithGuiSize());
        itemNameDisplay.setOffsetToParent(
                (pixelCoordinate.x - position.x) / size.x,
                (pixelCoordinate.y - position.y) / size.y);
    }

    @Override
    public float getMaxScroll(Vector2i pixelCoordinate) {
        return 0;
    }

    @MainThread
    private void addItem(Item item) {
        StructureDisplay structureDisplay = new StructureDisplay(null, null, item.getStructure(), item.rotateStructureDisplay());
        addRenderable(structureDisplay);
        displays.add(new ItemDisplay(structureDisplay, item));
    }

    @MainThread
    public void updateDisplayPositions() {
        float width = FloatSettings.INVENTORY_ITEM_SIZE.value() * 2, height = width * getAspectRatio() * Window.getAspectRatio();
        int itemsPerColumn = Math.max(1, (int) (1 / height));

        for (int index = 0; index < displays.size(); index++) {
            StructureDisplay display = displays.get(index).display;
            @SuppressWarnings("IntegerDivisionInFloatingPointContext")
            float x = 0.05F + (index / itemsPerColumn) * width;
            float y = 0.95F - ((index % itemsPerColumn) + 1) * height;
            display.setSizeToParent(width, height);
            display.setOffsetToParent(x, y);
        }
    }

    private final ArrayList<ItemDisplay> displays = new ArrayList<>();
    private final TextElement itemNameDisplay = new TextElement(new Vector2f());

    private record ItemDisplay(StructureDisplay display, Item item) {}
}
