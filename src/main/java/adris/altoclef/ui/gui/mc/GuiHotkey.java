package adris.altoclef.ui.gui.mc;

import adris.altoclef.ui.gui.kit.Safe;
import adris.altoclef.ui.gui.model.KeyBind;
import baritone.Baritone;
import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.command.defaults.ExecutionControlCommands;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

// the front door: the keyboard mixin asks onKey for every press, #gui calls open
public final class GuiHotkey {

    private GuiHotkey() {
    }

    // true means the press was ours and the game should not see it. the event is the game's (sdl scancode, repeat is -1),
    // the bind is the setting's (glfw number), McKeys is the bridge
    public static boolean onKey(KeyEvent event, int action) {
        // the corner toast's Y / N first: only while it's asking with nothing open, so it never fights the gui key.
        // under the inventory or the pause menu the screen gets the key first (MixinScreenTripKeys)
        if (TripToastHud.onKey(event, action)) {
            return true;
        }
        try {
            Minecraft mc = Minecraft.getInstance();
            // the game looks at ctrl+b (narrator) before it asks the screen, and a text field of ours is not an edit box
            // it knows about, so typing it in the search field would flip the narrator. hand it to the screen ourselves
            // same test vanilla runs: the layout's b (shortcutKey is the keycode, not the physical key) and the platform's
            // shortcut modifier, so it also holds on azerty and with cmd on a mac
            if (event.shortcutKey() == InputConstants.KEYCODE_B && (action == InputConstants.PRESS || action == InputConstants.REPEAT)
                    && event.hasControlDownWithQuirk() && mc.gui.screen() instanceof GuiScreen gui) {
                gui.keyPressed(event);
                return true;
            }
            // the pause key, only with nothing open: a screen means typing or clicking around, never a toggle
            if (action == InputConstants.PRESS && mc.gui.screen() == null && mc.player != null && SopranoKeys.isPause(event)) {
                togglePause();
                return true;
            }
            int key = McKeys.toKit(event.key());
            if (action != InputConstants.PRESS || key < 0) {
                return false;
            }
            Settings s = Baritone.settings();
            if (s.freecamKey.value >= 0 && key == s.freecamKey.value && mc.gui.screen() == null && mc.player != null) {
                String msg = baritone.utils.FreeCam.toggle();
                baritone.api.utils.Helper.HELPER.logDirect(msg);
                return true;
            }
            KeyBind bind = new KeyBind(s.guiKey.value);
            bind.enabled = s.guiKeyEnabled.value;
            if (!bind.opens(key, mc.gui.screen() != null) || !canOpen(mc)) {
                return false;
            }
            show(mc);
            return true;
        } catch (Throwable t) {
            Safe.report("gui hotkey", t);
            return false;
        }
    }

    // the typed commands do the work, so the chat line and every check (a builder pause counts) come out the same
    private static void togglePause() {
        IBaritone b = BaritoneAPI.getProvider().getPrimaryBaritone();
        boolean paused = ExecutionControlCommands.isPaused() || b.getBuilderProcess().isPaused();
        b.getCommandManager().execute(paused ? "resume" : "pause");
    }

    // for #gui: null when it is open or on its way, else what to tell the player. it runs from inside chat's enter key,
    // and the chat screen closes itself right after the command, which would take a screen opened now down with it. so
    // open on the next tick, when chat is gone
    public static String open() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() instanceof GuiScreen) {
            return null;
        }
        if (mc.player == null || mc.level == null) {
            return "Join a world first, the gui needs one behind it.";
        }
        if (mc.gui.overlay() != null) {
            return "The game is still loading. Try again in a second.";
        }
        mc.schedule(() -> {
            try {
                if (canOpen(mc)) {
                    show(mc);
                }
            } catch (Throwable t) {
                Safe.report("gui open", t);
            }
        });
        return null;
    }

    private static boolean canOpen(Minecraft mc) {
        return mc.gui.screen() == null && mc.player != null && mc.level != null && mc.gui.overlay() == null;
    }

    private static void show(Minecraft mc) {
        if (mc.gui.screen() instanceof GuiScreen) {
            return;
        }
        mc.gui.setScreen(new GuiScreen());
    }
}
