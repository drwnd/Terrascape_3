package game.menus;

import core.settings.*;
import core.renderables.*;

import game.language.UiMessages;
import game.settings.*;

import core.utils.MainThread;

public final class SettingsMenu extends SettingsRenderable {

    @MainThread
    public SettingsMenu() {
        super(false, false);
        addSection(createControlsSection(), UiMessages.CONTROLS_SECTION);
        addSection(createRenderingSection(), UiMessages.RENDERING_SECTION);
        addSection(new AssetPackSection(), UiMessages.ASSET_PACKS_SECTION);
        addSection(createUiSection(), UiMessages.UI_CUSTOMIZATION_SECTION);
        addSection(createSoundSection(), UiMessages.SOUND_SECTION);
        addSection(createMiscellaneousSection(), UiMessages.MISCELLANEOUS_SECTION);
        addSection(createDebugSection(), UiMessages.DEBUG_SECTION);
        addSection(createDebugScreenSection(), UiMessages.DEBUG_SCREEN_SECTION);
    }


    @MainThread
    private static CoreSettingsRenderable createControlsSection() {
        CoreSettingsRenderable section = new CoreSettingsRenderable();

        section.addToggle(ToggleSettings.SCROLL_HOTBAR);
        section.addToggle(CoreToggleSettings.RAW_MOUSE_INPUT);

        section.addSlider(FloatSettings.SENSITIVITY);
        section.addOption(OptionSettings.MOUSE_INVERSION);

        section.addKeySelector(KeySettings.MOVE_FORWARD);
        section.addKeySelector(KeySettings.MOVE_BACK);
        section.addKeySelector(KeySettings.MOVE_RIGHT);
        section.addKeySelector(KeySettings.MOVE_LEFT);
        section.addKeySelector(KeySettings.JUMP);
        section.addKeySelector(KeySettings.SPRINT);
        section.addKeySelector(KeySettings.SNEAK);
        section.addKeySelector(KeySettings.CRAWL);
        section.addKeySelector(KeySettings.FLY_FAST);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_1);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_2);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_3);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_4);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_5);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_6);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_7);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_8);
        section.addKeySelector(KeySettings.HOTBAR_SLOT_9);
        section.addKeySelector(KeySettings.DESTROY);
        section.addKeySelector(KeySettings.USE);
        section.addKeySelector(KeySettings.PICK_BLOCK);
        section.addKeySelector(KeySettings.OPEN_INVENTORY);
        section.addKeySelector(KeySettings.SET_PLACE_START_POSITION);
        section.addKeySelector(KeySettings.LOCK_PLACE_POSITION);
        section.addKeySelector(KeySettings.SHOW_PLACEABLE_PREVIEW);
        section.addKeySelector(KeySettings.ROTATE_SHAPE_FORWARD);
        section.addKeySelector(KeySettings.ROTATE_SHAPE_BACKWARD);
        section.addKeySelector(KeySettings.ZOOM);
        section.addKeySelector(KeySettings.INCREASE_BREAK_PLACE_SIZE);
        section.addKeySelector(KeySettings.DECREASE_BREAK_PLACE_SIZE);
        section.addKeySelector(KeySettings.INCREASE_BREAK_PLACE_ALIGN);
        section.addKeySelector(KeySettings.DECREASE_BREAK_PLACE_ALIGN);
        section.addKeySelector(KeySettings.DROP);
        section.addKeySelector(KeySettings.OPEN_CHAT);
        section.addKeySelector(KeySettings.TAKE_SCREENSHOT);
        section.addKeySelector(CoreKeySettings.RESIZE_WINDOW);

        return section;
    }

    @MainThread
    private static CoreSettingsRenderable createRenderingSection() {
        CoreSettingsRenderable section = new CoreSettingsRenderable();

        section.addSlider(FloatSettings.FOV);
        section.addSlider(IntSettings.RENDER_DISTANCE);
        section.addSlider(IntSettings.LOD_COUNT);
        section.addSlider(CoreIntSettings.TARGET_FPS);
        section.addSlider(FloatSettings.NIGHT_BRIGHTNESS);
        section.addOption(OptionSettings.PERSPECTIVE);
        section.addSlider(FloatSettings.CROSSHAIR_SIZE);
        section.addSlider(FloatSettings.HOTBAR_SIZE);
        section.addToggle(ToggleSettings.RENDER_HUD);
        section.addToggle(CoreToggleSettings.USE_MIPMAPS);
        section.addSlider(CoreFloatSettings.MAX_TEXTURE_ANISOTROPY);
        section.addToggle(ToggleSettings.USE_SHADOW_MAPPING);
        section.addToggle(ToggleSettings.PARTICLES_CAST_SHADOWS);
        section.addToggle(ToggleSettings.GLASS_CASTS_SHADOWS);
        section.addToggle(ToggleSettings.PLAYER_CASTS_SHADOWS);
        section.addSlider(IntSettings.SHADOW_CASCADES_COUNT);
        section.addToggle(ToggleSettings.USE_AMBIENT_OCCLUSION);
        section.addSlider(IntSettings.AMBIENT_OCCLUSION_SAMPLES);
        section.addSlider(IntSettings.MAX_PARTICLE_DISTANCE);
        section.addToggle(ToggleSettings.SHOW_BREAK_PARTICLES);
        section.addToggle(ToggleSettings.SHOW_SHAPE_PLACE_PARTICLES);
        section.addToggle(ToggleSettings.SHOW_STRUCTURE_PLACE_PARTICLES);
        section.addToggle(ToggleSettings.SHOW_SPLASH_PARTICLES);
        section.addSlider(IntSettings.BREAK_PARTICLE_STEP_LENGTH);
        section.addSlider(IntSettings.PLACE_PARTICLE_STEP_LENGTH);
        section.addSlider(IntSettings.DEATH_PARTICLE_STEP_LENGTH);
        section.addToggle(ToggleSettings.HIDE_BODY_IN_FIRST_PERSON);
        section.addOption(OptionSettings.OCCLUSION_CULLING);

        return section;
    }

    @MainThread
    private static CoreSettingsRenderable createUiSection() {
        CoreSettingsRenderable section = new CoreSettingsRenderable();

        section.addOption(CoreOptionSettings.LANGUAGE);
        section.addOption(CoreOptionSettings.FONT);
        section.addOption(OptionSettings.SKIN);

        section.addSlider(CoreFloatSettings.GUI_SIZE);
        section.addSlider(CoreFloatSettings.TEXT_SIZE);
        section.addSlider(CoreFloatSettings.TEXT_BACKGROUND_OPACITY);
        section.addSlider(CoreFloatSettings.TEXT_BACKGROUND_BRIGHTNESS);
        section.addSlider(CoreFloatSettings.RIM_THICKNESS);
        section.addSlider(FloatSettings.CHAT_MESSAGE_DURATION);
        section.addSlider(IntSettings.MAX_CHAT_MESSAGE_COUNT);
        section.addSlider(FloatSettings.HOTBAR_INDICATOR_SCALER);
        section.addSlider(FloatSettings.PAUSE_MENU_BACKGROUND_BLUR);
        section.addSlider(FloatSettings.INVENTORY_ITEM_SIZE);
        section.addSlider(FloatSettings.INVENTORY_ITEM_SCALING);

        return section;
    }

    @MainThread
    private static CoreSettingsRenderable createSoundSection() {
        CoreSettingsRenderable section = new CoreSettingsRenderable();

        section.addSlider(CoreFloatSettings.MASTER_AUDIO);
        section.addSlider(FloatSettings.FOOTSTEPS_AUDIO);
        section.addSlider(FloatSettings.JUMP_AUDIO);
        section.addSlider(IntSettings.MAX_SOUND_DISTANCE);
        section.addSlider(FloatSettings.PLACE_AUDIO);
        section.addSlider(FloatSettings.DIG_AUDIO);
        section.addSlider(FloatSettings.INVENTORY_AUDIO);
        section.addSlider(CoreFloatSettings.UI_AUDIO);

        return section;
    }

    @MainThread
    private static CoreSettingsRenderable createMiscellaneousSection() {
        CoreSettingsRenderable section = new CoreSettingsRenderable();

        section.addSlider(IntSettings.GENERATION_THREADS);
        section.addOption(OptionSettings.INITIAL_BUFFER_CAPACITY);
        section.addToggle(ToggleSettings.UPDATE_CHUNK_FORMAT_ON_OPTIMIZE);
        section.addOption(OptionSettings.COMPRESSION_STRENGTH);

        return section;
    }

    @MainThread
    private static CoreSettingsRenderable createDebugSection() {
        CoreSettingsRenderable section = new CoreSettingsRenderable();

        section.addKeySelector(CoreKeySettings.RESIZE_WINDOW);
        section.addKeySelector(CoreKeySettings.RELOAD_ASSETS);
        section.addKeySelector(KeySettings.START_COMMAND);

        section.addToggle(ToggleSettings.OPEN_DEBUG_MENU);
        section.addToggle(ToggleSettings.NO_CLIP);
        section.addToggle(ToggleSettings.CULLING_COMPUTATION);
        section.addToggle(ToggleSettings.X_RAY);
        section.addToggle(CoreToggleSettings.ENABLE_OPENGL_DEBUG_CONTEXT);
        section.addToggle(ToggleSettings.RENDER_OCCLUDERS);
        section.addToggle(ToggleSettings.RENDER_OCCLUDEES);
        section.addToggle(ToggleSettings.RENDER_DEPTH_MAP);
        section.addToggle(ToggleSettings.RENDER_SHADOW_MAP);
        section.addToggle(ToggleSettings.RENDER_SHADOW_COLORS);
        section.addToggle(ToggleSettings.RENDER_ACCUMULATION_TEXTURE);
        section.addToggle(ToggleSettings.RENDER_REVEAL_TEXTURE);
        section.addOption(CoreOptionSettings.LOG_MESSAGES);
        section.addToggle(ToggleSettings.RENDER_ENTITY_HITBOXES);
        section.addToggle(ToggleSettings.USE_BUFFER_FENCE);

        section.addSlider(IntSettings.REACH);
        section.addSlider(IntSettings.BREAK_PLACE_INTERVAL);
        section.addSlider(FloatSettings.TIME_SPEED);
        section.addSlider(FloatSettings.DOWNWARD_SUN_DIRECTION);
        section.addSlider(IntSettings.DEBUG_VISUALIZATION_LOD);

        return section;
    }

    @MainThread
    private static CoreSettingsRenderable createDebugScreenSection() {
        SettingsRenderable section = new SettingsRenderable();
        for (DebugScreenOptions debugOptions : DebugScreenOptions.values()) section.addDebugLineSetting(debugOptions);
        return section;
    }
}
