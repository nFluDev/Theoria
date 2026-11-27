package dev.theoria.devtest.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.theoria.quests.QuestData;
import dev.theoria.quests.QuestModule;
import dev.theoria.quests.client.QuestClient;
import dev.theoria.quests.client.QuestScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.world.item.Items;

/**
 * Unattended quest-book scenario ({@code ./gradlew runDevClient -PdevClient=quests}): items given by command complete quests on the server WITHOUT paying; the book
 * opens from the inventory button; node click, map drag, wheel / trackpad scroll, chapter tab and claim buttons are driven through the REAL mouse path
 * ({@code MouseHandler}); claiming pays through the real payload; every chapter renders. Results: build/dev-out/client_quests.txt.
 */
final class QuestScenario {
    private static int phase, phaseStart, chapter;
    private static boolean failed;
    private static float[] before;
    private static int torches;

    private QuestScenario() {}

    private static void check(boolean ok, String what) {
        DevClient.REPORT.line("%s %s", ok ? "ok  " : "FAIL", what);
        if (!ok) failed = true;
    }

    private static void next(int t) {
        phase++;
        phaseStart = t;
    }

    private static void move(Minecraft mc, double gx, double gy) {
        var w = mc.getWindow();
        double x = gx * w.getScreenWidth() / w.getGuiScaledWidth(), y = gy * w.getScreenHeight() / w.getGuiScaledHeight();
        try {
            var m = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class, double.class, double.class);
            m.setAccessible(true);
            m.invoke(mc.mouseHandler, w.handle(), x, y, 0.0, 0.0);
        } catch (ReflectiveOperationException e) {
            check(false, "onMove: " + e);
        }
    }

    private static void button(Minecraft mc, int action) {
        mc.mouseHandler.onButton(mc.getWindow().handle(), new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0), action);
    }

    private static void click(Minecraft mc, double gx, double gy) {
        move(mc, gx, gy);
        button(mc, 1);
        button(mc, 0);
    }

    private static void click(Minecraft mc, Button b) {
        click(mc, b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0);
    }

    /** One wheel / trackpad event. Mac Input Fixes only lets events from its own native hook through (a thread-local flag), so that path is imitated when present. */
    private static void scroll(Minecraft mc, double dx, double dy) {
        ThreadLocal<Boolean> allow = null;
        try {
            var f = Class.forName("com.hamarb123.macos_input_fixes.Common").getDeclaredField("_allowInputOSX");
            f.setAccessible(true);
            @SuppressWarnings("unchecked") ThreadLocal<Boolean> t = (ThreadLocal<Boolean>) f.get(null);
            allow = t;
        } catch (ReflectiveOperationException e) {
            DevClient.REPORT.line("     (no Mac Input Fixes in this run)");
        }
        if (allow != null) allow.set(true);
        mc.mouseHandler.onScroll(mc.getWindow().handle(), dx, dy);
        if (allow != null) allow.set(false);
    }

    private static Button named(QuestScreen q, String text) {
        return q.children().stream().filter(c -> c instanceof Button b && b.getMessage().getString().startsWith(text)).map(c -> (Button) c).findFirst().orElse(null);
    }

    static void tick(Minecraft mc, int t) {
        if (mc.player == null || mc.level == null || t < 60) return;
        int dt = t - phaseStart;
        QuestScreen q = mc.gui.screen() instanceof QuestScreen s ? s : null;
        if (phase >= 3 && phase < 11 && q == null) {
            check(false, "the quest screen closed unexpectedly: " + mc.gui.screen());
            phase = 99;
        }
        switch (phase) {
            case 0 -> {
                var server = mc.getSingleplayerServer(); // the dev world keeps earlier runs' progress: start clean
                var id = mc.player.getUUID();
                server.execute(() -> server.getPlayerList().getPlayer(id).setData(QuestModule.PROGRESS, dev.theoria.quests.QuestProgress.NONE));
                mc.player.connection.sendCommand("gamemode survival"); // the book button is on the survival inventory
                mc.player.connection.sendCommand("clear @s");
                mc.player.connection.sendCommand("give @s minecraft:oak_log 4");
                mc.player.connection.sendCommand("give @s minecraft:crafting_table 1");
                next(t);
            }
            case 1 -> {
                if (dt < 60) return;
                var p = QuestModule.of(mc.player);
                check(p.isClaimable("start_wood") && p.isClaimable("start_table"), "completed on the server, rewards waiting: done " + p.done());
                check(mc.player.getInventory().countItem(Items.TORCH) == 0, "nothing was handed out by itself");
                mc.gui.setScreen(new InventoryScreen(mc.player));
                next(t);
            }
            case 2 -> {
                if (dt < 10) return;
                InventoryScreen inv = mc.gui.screen() instanceof InventoryScreen s ? s : null;
                var book = inv == null ? null : inv.children().stream().filter(c -> c instanceof QuestClient.BookButton).map(c -> (QuestClient.BookButton) c).findFirst().orElse(null);
                check(book != null, "the inventory has the quest book button");
                if (book != null) {
                    click(mc, book.getX() + 10, book.getY() + 10);
                }
                next(t);
            }
            case 3 -> {
                if (dt < 15) return;
                check(!q.isPauseScreen(), "the quest screen does not pause the game");
                check(q.selectedQuest() != null && QuestModule.of(mc.player).isClaimable(q.selectedQuest().id()), "it opens on a waiting reward: " + (q.selectedQuest() == null ? null : q.selectedQuest().id()));
                q.show("start_wood");
                next(t);
            }
            case 4 -> { // click a node, then the claim button, with the mouse
                if (dt < 5) return;
                double[] node = q.nodeCentre("start_table");
                click(mc, node[0], node[1]);
                check(q.selectedQuest().id().equals("start_table"), "clicking a node selects it: " + q.selectedQuest().id());
                Button claim = named(q, net.minecraft.client.resources.language.I18n.get("quest.theoria.ui.claim"));
                check(claim != null && claim.active, "the claim button is active for a completed quest");
                torches = mc.player.getInventory().countItem(Items.TORCH);
                if (claim != null) click(mc, claim);
                next(t);
            }
            case 5 -> {
                if (dt < 20) return;
                var p = QuestModule.of(mc.player);
                int got = mc.player.getInventory().countItem(Items.TORCH) - torches;
                check(!p.isClaimable("start_table") && p.isDone("start_table") && got > 0, "claim button: server paid start_table (" + got + " torches)");
                check(p.isClaimable("start_wood"), "the other reward still waits");
                click(mc, named(q, net.minecraft.client.resources.language.I18n.get("quest.theoria.ui.claim_all", 1)));
                next(t);
            }
            case 6 -> {
                if (dt < 20) return;
                var p = QuestModule.of(mc.player);
                check(p.done().size() == p.claimed().size(), "claim all emptied the waiting list");
                // the ore ladder: a wide map to move around in
                q.show("ore_tin");
                check(q.chapterIndex() == 1, "ore ladder chapter shown");
                before = q.view();
                int[] m = q.mapBounds();
                move(mc, m[0] + m[2] - 8, m[1] + m[3] - 8);
                for (int i = 0; i < 3; i++) scroll(mc, 0.0, 0.8); // up: the map may already be at its bottom edge
                float[] after = q.view();
                check(after[1] != before[1] || after[0] != before[0], "trackpad / wheel scrolling moves the map: pan " + before[0] + "," + before[1] + " -> " + after[0] + "," + after[1]);
                before = after;
                for (int i = 0; i < 4; i++) scroll(mc, -1.0, 0.0);
                after = q.view();
                check(after[0] > before[0], "sideways scrolling moves right: " + before[0] + " -> " + after[0]);
                move(mc, m[0] + 6, m[1] + m[3] - 6); // an empty corner; the drag starts a few frames later, so this jump is not part of it
                next(t);
            }
            case 7 -> {
                if (dt < 10) return;
                int[] m = q.mapBounds();
                before = q.view();
                button(mc, 1);
                move(mc, m[0] + 90, m[1] + m[3] - 6);
                next(t);
            }
            case 8 -> {
                if (dt < 10) return; // the game turns the accumulated movement into mouseDragged once per frame
                button(mc, 0);
                float[] after = q.view();
                if (!mc.isWindowActive()) DevClient.REPORT.line("     drag not checked: the window was not focused (the game ignores movement then)");
                else check(after[0] < before[0], "dragging the map pans it: " + before[0] + " -> " + after[0]);
                int sel = q.visibleQuestIds().indexOf(q.selectedQuest().id());
                q.keyPressed(new KeyEvent(InputConstants.KEY_RIGHT, 0, 0));
                check(q.visibleQuestIds().indexOf(q.selectedQuest().id()) != sel, "right arrow walks to the next quest: " + q.selectedQuest().id());
                float zoom = q.view()[2];
                click(mc, named(q, "+"));
                check(q.view()[2] > zoom, "+ zooms in");
                chapter = 0;
                next(t);
            }
            case 9 -> { // every chapter: open its tab with the mouse, render 10 frames
                if (dt % 10 != 0) return;
                var chapters = QuestData.table().chapters();
                if (chapter >= chapters.size()) {
                    next(t);
                    return;
                }
                int w = Math.min(640, mc.getWindow().getGuiScaledWidth() - 12), h = Math.min(360, mc.getWindow().getGuiScaledHeight() - 12);
                int x0 = (mc.getWindow().getGuiScaledWidth() - w) / 2, y0 = (mc.getWindow().getGuiScaledHeight() - h) / 2, tab = (w - 8) / chapters.size();
                click(mc, x0 + 4 + chapter * tab + tab / 2.0, y0 + 14);
                check(q.chapterIndex() == chapter && !q.visibleQuestIds().isEmpty(), "tab " + chapters.get(chapter).id() + ": " + q.visibleQuestIds().size() + " quests, on " + q.selectedQuest().id());
                chapter++;
            }
            case 10 -> {
                q.onClose();
                next(t);
            }
            case 11 -> {
                if (dt < 5) return;
                check(mc.gui.screen() instanceof InventoryScreen, "closing returns to the inventory");
                phase = 99;
            }
            default -> { }
        }
        if (phase == 99) {
            DevClient.REPORT.line("RESULT %s", failed ? "FAIL" : "PASS");
            DevClient.REPORT.write();
            phase = 100;
            mc.stop();
        }
    }
}
