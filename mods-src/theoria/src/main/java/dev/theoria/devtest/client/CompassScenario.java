package dev.theoria.devtest.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.theoria.compass.CompassLogic;
import dev.theoria.compass.CompassOres;
import dev.theoria.compass.OreCompassItem;
import dev.theoria.compass.client.CompassScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.core.component.DataComponents;

/**
 * Unattended compass scenario ({@code ./gradlew runDevClient -PdevClient=compass}): right-click opens the menu; the iron cell and the identify button are clicked with
 * the REAL mouse path; the server takes the samples and the held compass points at an iron ore placed next to the player. Results: build/dev-out/client_compass.txt.
 */
final class CompassScenario {
    private static int phase, phaseStart;
    private static boolean failed;

    private CompassScenario() {}

    private static void check(boolean ok, String what) {
        DevClient.REPORT.line("%s %s", ok ? "ok  " : "FAIL", what);
        if (!ok) failed = true;
    }

    private static void next(int t) {
        phase++;
        phaseStart = t;
    }

    private static void click(Minecraft mc, double gx, double gy) {
        var w = mc.getWindow();
        try {
            var m = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class, double.class, double.class);
            m.setAccessible(true);
            m.invoke(mc.mouseHandler, w.handle(), gx * w.getScreenWidth() / w.getGuiScaledWidth(), gy * w.getScreenHeight() / w.getGuiScaledHeight(), 0.0, 0.0);
        } catch (ReflectiveOperationException e) {
            check(false, "onMove: " + e);
        }
        var button = new net.minecraft.client.input.MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        mc.mouseHandler.onButton(w.handle(), button, 1);
        mc.mouseHandler.onButton(w.handle(), button, 0);
    }

    static void tick(Minecraft mc, int t) {
        if (mc.player == null || mc.level == null || mc.gameMode == null || t < 60 || phase > 99) return;
        int dt = t - phaseStart;
        CompassScreen screen = mc.gui.screen() instanceof CompassScreen s ? s : null;
        switch (phase) {
            case 0 -> {
                mc.player.connection.sendCommand("gamemode survival");
                mc.player.connection.sendCommand("effect give @s minecraft:resistance 60 4 true");
                mc.player.connection.sendCommand("clear @s");
                mc.player.connection.sendCommand("give @s theoria:ore_compass 1");
                mc.player.connection.sendCommand("give @s minecraft:raw_iron 10");
                mc.player.connection.sendCommand("setblock ~2 ~1 ~ minecraft:iron_ore");
                next(t);
            }
            case 1 -> {
                if (dt < 40) return;
                mc.player.getInventory().setSelectedSlot(0);
                check(mc.player.getMainHandItem().getItem() instanceof OreCompassItem, "the compass is in the main hand: " + mc.player.getMainHandItem());
                mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
                next(t);
            }
            case 2 -> {
                if (dt < 15) return;
                if (screen == null) {
                    check(false, "right-click opens the ore menu, screen = " + mc.gui.screen());
                    phase = 99;
                    break;
                }
                check(!screen.isPauseScreen(), "the menu does not pause the game");
                int[] iron = screen.cellCentre("iron");
                click(mc, iron[0], iron[1]);
                check(screen.actionButton().active, "with 10 raw iron the identify button is active: " + screen.actionButton().getMessage().getString());
                var b = screen.actionButton();
                click(mc, b.getX() + b.getWidth() / 2.0, b.getY() + b.getHeight() / 2.0);
                next(t);
            }
            case 3 -> {
                if (dt < 30) return;
                CompassOres ores = CompassLogic.of(mc.player.getMainHandItem());
                check(ores.knows("iron") && ores.selected().equals("iron"), "the server identified and selected iron: " + ores);
                int left = mc.player.getInventory().countItem(net.minecraft.world.item.Items.RAW_IRON);
                check(left == 2, "8 raw iron consumed, 2 left: " + left);
                if (screen != null) {
                    check(!screen.actionButton().active, "the button now says it is selected: " + screen.actionButton().getMessage().getString());
                    screen.onClose();
                }
                next(t);
            }
            case 4 -> {
                if (dt < 60) return;
                var tracker = mc.player.getMainHandItem().get(DataComponents.LODESTONE_TRACKER);
                var target = tracker == null ? null : tracker.target().orElse(null);
                check(target != null, "the held compass has a needle target: " + tracker);
                if (target != null) {
                    var state = mc.level.getBlockState(target.pos());
                    double d = Math.sqrt(target.pos().distSqr(mc.player.blockPosition()));
                    check(state.getBlock().getDescriptionId().contains("iron_ore") && d <= 3.0, "it points at the iron ore beside the player: " + state.getBlock() + " " + d);
                }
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
