package dev.theoria.compass.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.theoria.compass.CompassActionPayload;
import dev.theoria.compass.CompassData;
import dev.theoria.compass.CompassLogic;
import dev.theoria.compass.CompassOres;
import dev.theoria.compass.OreCompassItem;
import dev.theoria.core.client.NetClient;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** The compass' ore menu: one cell per ore (dimmed until identified, framed when selected), details and the identify / select button below. Does not pause. */
public final class CompassScreen extends Screen {
    private static final int COLUMNS = 7, CELL = 24, WIDTH = 210, TEXT = 0xFFE8E8F0, GREY = 0xFF9A9AAE, GOLD = 0xFFFFC94D, GREEN = 0xFF7FE08A, RED = 0xFFFF7070;

    private final InteractionHand hand;
    private String focus = "";
    private int x0, y0, panelH, gridX, gridY, detailY;
    private Button action;

    public CompassScreen(InteractionHand hand) {
        super(Component.translatable("compass.theoria.title"));
        this.hand = hand;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static List<CompassData.Ore> ores() {
        return CompassData.table().ores();
    }

    private ItemStack compass() {
        return minecraft.player == null ? ItemStack.EMPTY : minecraft.player.getItemInHand(hand);
    }

    private CompassOres learned() {
        return CompassLogic.of(compass());
    }

    private int have(CompassData.Ore ore) {
        if (minecraft.player == null) return 0;
        var inventory = minecraft.player.getInventory();
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack s = inventory.getItem(i);
            if (s.is(ore.sampleItem())) count += s.getCount();
        }
        return count;
    }

    @Override
    protected void init() {
        int rows = (ores().size() + COLUMNS - 1) / COLUMNS;
        panelH = 20 + rows * CELL + 48 + 26;
        x0 = (width - WIDTH) / 2;
        y0 = Math.max(2, (height - panelH) / 2);
        gridX = x0 + (WIDTH - COLUMNS * CELL) / 2;
        gridY = y0 + 18;
        detailY = gridY + rows * CELL + 4;
        action = addRenderableWidget(Button.builder(Component.empty(), b -> send()).bounds(x0 + 10, y0 + panelH - 26, WIDTH - 20, 20).build());
        if (focus.isEmpty()) focus = learned().selected();
        refresh();
    }

    @Override
    public void tick() {
        if (!(compass().getItem() instanceof OreCompassItem)) {
            onClose();
            return;
        }
        refresh();
    }

    /** The button follows the focused ore: identify (if there are enough samples), select, or already selected. */
    private void refresh() {
        CompassData.Ore ore = CompassData.byId(focus);
        CompassOres known = learned();
        if (ore == null) {
            action.setMessage(Component.translatable("compass.theoria.pick"));
            action.active = false;
        } else if (known.selected().equals(ore.id())) {
            action.setMessage(Component.translatable("compass.theoria.selected"));
            action.active = false;
        } else if (known.knows(ore.id())) {
            action.setMessage(Component.translatable("compass.theoria.select"));
            action.active = true;
        } else {
            action.setMessage(Component.translatable("compass.theoria.identify"));
            action.active = minecraft.player != null && (minecraft.player.hasInfiniteMaterials() || have(ore) >= ore.count());
        }
    }

    private void send() {
        if (!focus.isEmpty()) NetClient.send(new CompassActionPayload(hand == InteractionHand.OFF_HAND, focus));
    }

    private int cellAt(double mx, double my) {
        if (mx < gridX || my < gridY || mx >= gridX + COLUMNS * CELL) return -1;
        int index = (int) ((my - gridY) / CELL) * COLUMNS + (int) ((mx - gridX) / CELL);
        return index < ores().size() ? index : -1;
    }

    /** Screen position of an ore's cell centre (dev scenario). */
    public int[] cellCentre(String ore) {
        for (int i = 0; i < ores().size(); i++) {
            if (ores().get(i).id().equals(ore)) return new int[] {gridX + i % COLUMNS * CELL + CELL / 2, gridY + i / COLUMNS * CELL + CELL / 2};
        }
        return null;
    }

    public Button actionButton() {
        return action;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        int index = cellAt(event.x(), event.y());
        if (index < 0) return false;
        focus = ores().get(index).id();
        refresh();
        if (doubleClick && action.active) send();
        return true;
    }

    private static ItemStack icon(CompassData.Ore ore) {
        return new ItemStack(ore.blockTypes().getFirst());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        g.fill(x0, y0, x0 + WIDTH, y0 + panelH, 0xF0141420);
        g.outline(x0, y0, WIDTH, panelH, 0xFF55556E);
        g.text(font, title, x0 + (WIDTH - font.width(title)) / 2, y0 + 6, GOLD, true);
        CompassOres known = learned();
        for (int i = 0; i < ores().size(); i++) {
            CompassData.Ore ore = ores().get(i);
            int x = gridX + i % COLUMNS * CELL, y = gridY + i / COLUMNS * CELL;
            boolean selected = known.selected().equals(ore.id()), focused = focus.equals(ore.id());
            g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, known.knows(ore.id()) ? 0xFF2C3C34 : 0xFF202030);
            g.item(icon(ore), x + 4, y + 4);
            if (!known.knows(ore.id())) g.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0xA0141420);
            if (selected) g.outline(x, y, CELL, CELL, GOLD);
            else if (focused) g.outline(x, y, CELL, CELL, TEXT);
        }
        CompassData.Ore ore = CompassData.byId(focus);
        if (ore != null) {
            boolean knows = known.knows(ore.id());
            g.text(font, Component.translatable(ore.nameKey()), x0 + 10, detailY, TEXT, true);
            Component state = Component.translatable(knows ? "compass.theoria.known" : "compass.theoria.unknown");
            g.text(font, state, x0 + WIDTH - 10 - font.width(state), detailY, knows ? GREEN : GREY, true);
            if (!knows) {
                int have = have(ore);
                g.text(font, Component.translatable("compass.theoria.cost", ore.count(), new ItemStack(ore.sampleItem()).getHoverName(), have), x0 + 10, detailY + 12, have >= ore.count() ? GREEN : RED, true);
            }
            g.text(font, Component.translatable("compass.theoria.range", ore.range()), x0 + 10, detailY + 24, GREY, true);
        }
        super.extractRenderState(g, mouseX, mouseY, a);
        int hover = cellAt(mouseX, mouseY);
        if (hover >= 0) g.setTooltipForNextFrame(font, Component.translatable(ores().get(hover).nameKey()), mouseX, mouseY);
    }
}
