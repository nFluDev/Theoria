package dev.theoria.wings.client;

import dev.theoria.wings.WingsLayout;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Client wiring of Phase 4: the "Wings" button in the ESC menu (ADR-002 b). 2026-11-26 (user): the Wings | Status row sits right above "Save and Quit" /
 * "Disconnect", which moves down and stays the lowest entry.
 */
public final class WingsClient {
    /** Lang key of the button label; the dev scenario finds the button by it. */
    public static final String BUTTON_KEY = "theoria.wings.button";
    /** Mod buttons in the row under the ESC column: Wings (left), Status (right, dev.theoria.stats.client). */
    public static final int PAUSE_BUTTONS = 2;

    private WingsClient() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener(WingsClient::onScreenInit);
    }

    /** The buttons Theoria itself put on the ESC screen (identity, weakly held: a rebuilt screen's old buttons just disappear). */
    private static final Set<AbstractButton> OURS = Collections.newSetFromMap(new WeakHashMap<>());

    /** Buttons of Theoria's own ESC row (Wings, Status): they are not the vanilla column the row is measured from. Identity, not the label — another mod's button may read the same. */
    public static boolean isOurs(AbstractButton button) {
        return OURS.contains(button);
    }

    /** Registers a button as part of Theoria's own ESC row and returns it. */
    public static Button ours(Button button) {
        OURS.add(button);
        return button;
    }

    /** The row's y per exit button, i.e. per build of the ESC screen: the first of our two listeners moves the exit button, the second finds the same row. */
    private static final Map<AbstractButton, Integer> ROW_Y = new WeakHashMap<>();

    /** Slot {@code index} of Theoria's ESC row (where the exit button was; the exit button moves below). Null on the "saving world" variant of the screen. */
    public static WingsLayout.Rect pauseSlot(PauseScreen screen, int index) {
        Button exit = screen.disconnectButton; // access transformer
        if (exit == null) return null;
        Integer rowY = ROW_Y.get(exit);
        if (rowY == null) {
            rowY = WingsLayout.pauseRow(exit.getY(), screen.width, screen.height, PAUSE_BUTTONS).getFirst().y();
            exit.setY(WingsLayout.exitY(rowY));
            ROW_Y.put(exit, rowY);
        }
        return WingsLayout.pauseRow(rowY, screen.width, screen.height, PAUSE_BUTTONS).get(index);
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen screen)) return;
        WingsLayout.Rect r = pauseSlot(screen, 0); // Faz 10: the Status button takes the second slot
        if (r == null) return;
        event.addListener(ours(Button.builder(Component.translatable(BUTTON_KEY),
                        button -> Minecraft.getInstance().gui.setScreen(new WingsScreen(screen)))
                .bounds(r.x(), r.y(), r.w(), r.h()).build()));
    }
}
