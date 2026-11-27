package dev.theoria.quests.client;

import dev.theoria.quests.QuestData;
import dev.theoria.quests.QuestLogic;
import dev.theoria.quests.QuestProgress;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The right-hand panel: the selected quest's title, state, task and progress, prerequisites and what it unlocks (both clickable), description — scrollable as one
 * column — and the reward strip at the bottom (the claim button below it belongs to the screen).
 */
final class QuestDetail {
    private static final int LINE = 10, REWARD_H = 30;

    int x, y, w, h;
    private float scroll;
    private int contentHeight;
    private final List<Hit> hits = new ArrayList<>();

    private record Hit(int x0, int y0, int x1, int y1, String quest) {}

    void bounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    void reset() {
        scroll = 0;
    }

    void scroll(double pixels) {
        scroll = (float) Math.max(0, Math.min(Math.max(0, contentHeight - (h - REWARD_H)), scroll + pixels));
    }

    /** The quest whose name is under the cursor in the prerequisite / unlock lists, or null. */
    @Nullable String linkAt(double mx, double my) {
        for (Hit hit : hits) {
            if (mx >= hit.x0 && mx < hit.x1 && my >= hit.y0 && my < hit.y1) return hit.quest;
        }
        return null;
    }

    void draw(GuiGraphicsExtractor g, Font font, Player player, QuestData.@Nullable Quest q, QuestProgress p, int mouseX, int mouseY) {
        g.fill(x, y, x + w, y + h, QuestStyle.PANEL_LIGHT);
        g.outline(x, y, w, h, QuestStyle.EDGE);
        hits.clear();
        if (q == null) {
            g.text(font, Component.translatable("quest.theoria.ui.select"), x + 6, y + 6, QuestStyle.GREY, true);
            return;
        }
        QuestStyle.State state = QuestStyle.state(q, p);
        int left = x + 6, inner = w - 12, bottom = y + h - REWARD_H;
        g.enableScissor(x + 1, y + 1, x + w - 4, bottom);
        int cy = y + 6 - (int) scroll;
        g.item(QuestStyle.stack(q.icon()), left, cy);
        int ty = cy + (font.split(Component.translatable(q.titleKey()).withStyle(ChatFormatting.BOLD), inner - 22).size() > 1 ? 0 : 4);
        for (var line : font.split(Component.translatable(q.titleKey()).withStyle(ChatFormatting.BOLD), inner - 22)) {
            g.text(font, line, left + 22, ty, QuestStyle.WHITE, true);
            ty += LINE;
        }
        cy = Math.max(cy + 20, ty + 2);
        cy = wrapped(g, font, QuestStyle.label(state), left, cy, inner, QuestStyle.colour(state)) + 4;
        // task and progress
        int[] progress = QuestLogic.progress(player, q, p, QuestLogic.Snapshot.of(player));
        cy = wrapped(g, font, Component.translatable("quest.theoria.ui.task"), left, cy, inner, QuestStyle.GREY);
        ItemStack icon = QuestStyle.taskIcon(q);
        g.item(icon, left, cy);
        int after = wrapped(g, font, QuestStyle.taskText(q), left + 20, cy + 4, inner - 20, QuestStyle.TEXT);
        cy = Math.max(cy + 18, after + 2);
        String count = progress[0] + " / " + progress[1];
        int barW = inner - font.width(count) - 6;
        boolean full = progress[0] >= progress[1];
        g.fill(left, cy + 2, left + barW, cy + 7, 0xFF0A0A10);
        g.fill(left, cy + 2, left + (int) (barW * (progress[0] / (double) Math.max(1, progress[1]))), cy + 7, full ? QuestStyle.READY : QuestStyle.GOLD);
        g.text(font, count, left + barW + 6, cy, full ? QuestStyle.READY : QuestStyle.GOLD, true);
        cy += LINE + 6;
        // description
        cy = wrapped(g, font, Component.translatable(q.descKey()), left, cy, inner, QuestStyle.TEXT) + 6;
        cy = links(g, font, "quest.theoria.ui.requires", q.requires(), p, left, cy, inner, mouseX, mouseY);
        List<String> unlocks = QuestData.table().quests().stream().filter(other -> other.requires().contains(q.id())).map(QuestData.Quest::id).toList();
        cy = links(g, font, "quest.theoria.ui.unlocks", unlocks, p, left, cy, inner, mouseX, mouseY);
        g.disableScissor();
        contentHeight = cy + (int) scroll - y;
        scroll(0);
        int view = h - REWARD_H;
        if (contentHeight > view) { // scrollbar
            int bar = Math.max(12, view * view / contentHeight);
            int at = (int) ((view - bar) * (scroll / (contentHeight - view)));
            g.fill(x + w - 4, y + 1, x + w - 2, bottom, 0xFF0A0A10);
            g.fill(x + w - 4, y + 1 + at, x + w - 2, y + at + bar, QuestStyle.EDGE_LIGHT);
        }
        // reward strip
        g.fill(x + 1, bottom, x + w - 1, bottom + 1, QuestStyle.EDGE);
        g.text(font, Component.translatable("quest.theoria.ui.reward"), left, bottom + 11, QuestStyle.GREY, true);
        int rx = left + font.width(Component.translatable("quest.theoria.ui.reward")) + 6;
        for (QuestData.Reward r : q.reward()) {
            ItemStack s = QuestStyle.stack(r.item());
            s.setCount(r.count());
            g.item(s, rx, bottom + 7);
            g.itemDecorations(font, s, rx, bottom + 7);
            if (mouseX >= rx && mouseX < rx + 16 && mouseY >= bottom + 7 && mouseY < bottom + 23) g.setTooltipForNextFrame(font, s, mouseX, mouseY);
            rx += 20;
        }
    }

    private int links(GuiGraphicsExtractor g, Font font, String heading, List<String> ids, QuestProgress p, int left, int cy, int inner, int mouseX, int mouseY) {
        if (ids.isEmpty()) return cy;
        cy = wrapped(g, font, Component.translatable(heading), left, cy, inner, QuestStyle.GREY);
        for (String id : ids) {
            QuestData.Quest other = QuestData.table().byId().get(id);
            if (other == null) continue;
            String name = font.plainSubstrByWidth(Component.translatable(other.titleKey()).getString(), inner - 12);
            boolean visible = cy >= y && cy + LINE <= y + h - REWARD_H;
            boolean hover = visible && mouseX >= left && mouseX < left + inner && mouseY >= cy && mouseY < cy + LINE;
            g.fill(left + 1, cy + 2, left + 5, cy + 6, QuestStyle.colour(QuestStyle.state(other, p)));
            g.text(font, name, left + 9, cy, hover ? QuestStyle.WHITE : QuestStyle.TEXT, true);
            if (hover) g.fill(left + 9, cy + 9, left + 9 + font.width(name), cy + 10, QuestStyle.WHITE);
            if (visible) hits.add(new Hit(left, cy, left + inner, cy + LINE, id));
            cy += LINE;
        }
        return cy + 4;
    }

    private static int wrapped(GuiGraphicsExtractor g, Font font, Component text, int left, int cy, int width, int colour) {
        for (var line : font.split(text, width)) {
            g.text(font, line, left, cy, colour, true);
            cy += LINE;
        }
        return cy;
    }
}
