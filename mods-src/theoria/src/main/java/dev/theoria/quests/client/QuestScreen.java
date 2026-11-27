package dev.theoria.quests.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.theoria.core.client.NetClient;
import dev.theoria.quests.QuestClaimPayload;
import dev.theoria.quests.QuestData;
import dev.theoria.quests.QuestModule;
import dev.theoria.quests.QuestProgress;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The quest book: chapter tabs on top, the chapter's map (drag or scroll to move, Ctrl+scroll or +/− to zoom, arrows to walk the tree), the selected quest on the
 * right with its claim button. Completion is the server's; the screen only reads and asks to claim. Must not pause the game (CLAUDE.md).
 */
public final class QuestScreen extends Screen {
    private static final int TAB_H = 22, BAR_H = 26, SCROLL_STEP = 24;

    private final Screen parent;
    private final QuestMap map = new QuestMap();
    private final QuestDetail detail = new QuestDetail();
    private int chapter = -1;
    private QuestData.Quest selected;
    private int x0, y0, w, h, tabW;
    private boolean dragging;
    private Button claim, claimAll;

    public QuestScreen(Screen parent) {
        super(Component.translatable("quest.theoria.ui.title"));
        this.parent = parent;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private QuestProgress progress() {
        return minecraft.player == null ? QuestProgress.NONE : QuestModule.of(minecraft.player);
    }

    private static List<QuestData.Chapter> chapters() {
        return QuestData.table().chapters();
    }

    private static List<QuestData.Quest> questsOf(int index) {
        String id = chapters().get(index).id();
        return QuestData.table().quests().stream().filter(q -> q.chapter().equals(id)).toList();
    }

    @Override
    protected void init() {
        w = Math.min(640, width - 12);
        h = Math.min(360, height - 12);
        x0 = (width - w) / 2;
        y0 = (height - h) / 2;
        tabW = (w - 8) / chapters().size();
        int detailW = Math.max(150, Math.min(220, w * 36 / 100));
        int bodyY = y0 + TAB_H + 6, bodyH = h - TAB_H - BAR_H - 10;
        map.bounds(x0 + 4, bodyY, w - detailW - 12, bodyH);
        detail.bounds(x0 + w - detailW - 4, bodyY, detailW, bodyH - 22);
        claim = addRenderableWidget(Button.builder(Component.translatable("quest.theoria.ui.claim"), b -> claimSelected())
                .bounds(x0 + w - detailW - 4, bodyY + bodyH - 20, detailW, 20).build());
        int barY = y0 + h - 23;
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x0 + w - 54, barY, 50, 20).build());
        claimAll = addRenderableWidget(Button.builder(Component.empty(), b -> NetClient.send(new QuestClaimPayload(""))).bounds(x0 + w - 54 - 104, barY, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("quest.theoria.ui.next"), b -> openNext()).bounds(x0 + w - 54 - 104 - 94, barY, 90, 20).build());
        addRenderableWidget(Button.builder(Component.literal("+"), b -> map.zoomAt(map.x + map.w / 2.0, map.y + map.h / 2.0, 1.25F)).bounds(map.x + map.w - 34, map.y + 2, 15, 15).build());
        addRenderableWidget(Button.builder(Component.literal("−"), b -> map.zoomAt(map.x + map.w / 2.0, map.y + map.h / 2.0, 0.8F)).bounds(map.x + map.w - 17, map.y + 2, 15, 15).build());
        if (selected == null) {
            openNext();
        } else { // a resize: keep what was open
            map.show(questsOf(chapter));
            map.centerOn(selected);
        }
        refreshButtons();
    }

    /** "What do I do now": a waiting reward first, else the first quest that can be done. */
    private void openNext() {
        QuestProgress p = progress();
        List<QuestData.Quest> all = QuestData.table().quests();
        QuestData.Quest target = all.stream().filter(q -> p.isClaimable(q.id())).findFirst()
                .or(() -> all.stream().filter(q -> QuestStyle.state(q, p) == QuestStyle.State.AVAILABLE).findFirst()).orElse(all.getFirst());
        open(target);
    }

    /** Selects a quest, switching to its chapter and bringing it to the middle of the map. */
    private void open(QuestData.Quest q) {
        for (int i = 0; i < chapters().size(); i++) {
            if (chapters().get(i).id().equals(q.chapter())) chapter = i;
        }
        map.show(questsOf(chapter));
        select(q);
        map.centerOn(q);
    }

    private void select(QuestData.Quest q) {
        selected = q;
        detail.reset();
        refreshButtons();
    }

    private void selectChapter(int index) {
        chapter = Math.floorMod(index, chapters().size());
        List<QuestData.Quest> list = questsOf(chapter);
        QuestProgress p = progress();
        QuestData.Quest first = list.stream().filter(q -> p.isClaimable(q.id())).findFirst()
                .or(() -> list.stream().filter(q -> QuestStyle.state(q, p) == QuestStyle.State.AVAILABLE).findFirst()).orElse(list.getFirst());
        open(first);
    }

    private void claimSelected() {
        if (selected != null) NetClient.send(new QuestClaimPayload(selected.id()));
    }

    private void refreshButtons() {
        if (claim == null) return;
        QuestProgress p = progress();
        boolean ready = selected != null && p.isClaimable(selected.id());
        claim.active = ready;
        claim.setMessage(Component.translatable(selected != null && p.isDone(selected.id()) && !ready ? "quest.theoria.ui.claimed" : "quest.theoria.ui.claim"));
        long waiting = QuestData.table().quests().stream().filter(q -> p.isClaimable(q.id())).count();
        claimAll.active = waiting > 0;
        claimAll.setMessage(Component.translatable("quest.theoria.ui.claim_all", waiting));
    }

    @Override
    public void tick() {
        refreshButtons(); // the server's answer arrives by sync
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        QuestProgress p = progress();
        g.fill(x0, y0, x0 + w, y0 + h, QuestStyle.PANEL);
        g.outline(x0, y0, w, h, QuestStyle.EDGE);
        drawTabs(g, p, mouseX, mouseY);
        g.fill(map.x, map.y, map.x + map.w, map.y + map.h, 0xFF0C0C14);
        g.outline(map.x - 1, map.y - 1, map.w + 2, map.h + 2, QuestStyle.EDGE);
        QuestData.Quest hovered = map.at(mouseX, mouseY);
        map.draw(g, p, selected, hovered);
        if (minecraft.player != null) detail.draw(g, font, minecraft.player, selected, p, mouseX, mouseY);
        super.extractRenderState(g, mouseX, mouseY, a);
        long done = QuestData.table().quests().stream().filter(q -> p.isDone(q.id())).count();
        g.text(font, Component.translatable("quest.theoria.ui.count", done, QuestData.table().quests().size()), x0 + 6, y0 + h - 17, QuestStyle.GREY, true);
        if (hovered != null) g.setTooltipForNextFrame(font, Component.translatable(hovered.titleKey()), mouseX, mouseY);
    }

    private void drawTabs(GuiGraphicsExtractor g, QuestProgress p, int mouseX, int mouseY) {
        for (int i = 0; i < chapters().size(); i++) {
            QuestData.Chapter c = chapters().get(i);
            int tx = x0 + 4 + i * tabW, ty = y0 + 3, tw = tabW - 2;
            boolean hover = mouseX >= tx && mouseX < tx + tw && mouseY >= ty && mouseY < ty + TAB_H;
            List<QuestData.Quest> list = questsOf(i);
            long done = list.stream().filter(q -> p.isDone(q.id())).count();
            g.fill(tx, ty, tx + tw, ty + TAB_H, i == chapter ? 0xFF34344E : hover ? 0xFF28283C : QuestStyle.PANEL_LIGHT);
            g.outline(tx, ty, tw, TAB_H, i == chapter ? QuestStyle.GOLD : QuestStyle.EDGE);
            g.item(QuestStyle.stack(c.icon()), tx + 3, ty + 3);
            String count = done + "/" + list.size();
            Component name = Component.translatable(c.nameKey());
            if (font.width(name) <= tw - 26) { // roomy: name over count
                g.text(font, name, tx + 22, ty + 3, QuestStyle.WHITE, true);
                g.text(font, count, tx + 22, ty + 12, done == list.size() ? QuestStyle.READY : QuestStyle.GREY, true);
            } else {
                g.text(font, count, tx + 21, ty + 7, done == list.size() ? QuestStyle.READY : QuestStyle.TEXT, true);
                if (hover) g.setTooltipForNextFrame(font, name, mouseX, mouseY);
            }
            if (list.stream().anyMatch(q -> p.isClaimable(q.id()))) g.fill(tx + tw - 6, ty + 2, tx + tw - 2, ty + 6, QuestStyle.READY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true; // the buttons (zoom buttons sit on the map)
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false; // 26.x: the left button is 1, not 0
        double mx = event.x(), my = event.y();
        if (my >= y0 + 3 && my < y0 + 3 + TAB_H && mx >= x0 + 4 && mx < x0 + 4 + tabW * chapters().size()) {
            selectChapter((int) ((mx - x0 - 4) / tabW));
            return true;
        }
        QuestData.Quest node = map.at(mx, my);
        if (node != null) {
            select(node);
            if (doubleClick && progress().isClaimable(node.id())) claimSelected();
            return true;
        }
        if (map.contains(mx, my)) {
            dragging = true;
            return true;
        }
        String link = detail.contains(mx, my) ? detail.linkAt(mx, my) : null;
        if (link != null) {
            open(QuestData.table().byId().get(link));
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (dragging) {
            map.pan(-dx, -dy);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        dragging = false;
        return super.mouseReleased(event);
    }

    /** Fractional amounts are used as they come, so a trackpad moves the map smoothly in both directions. */
    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (map.contains(mx, my)) {
            if (minecraft.hasControlDown()) map.zoomAt(mx, my, (float) Math.pow(1.15, dy));
            else if (minecraft.hasShiftDown() && dx == 0) map.pan(-dy * SCROLL_STEP, 0);
            else map.pan(-dx * SCROLL_STEP, -dy * SCROLL_STEP);
        } else if (detail.contains(mx, my)) {
            detail.scroll(-dy * SCROLL_STEP);
        } else if (my < y0 + 3 + TAB_H && dy != 0) {
            selectChapter(chapter + (dy < 0 ? 1 : -1));
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (QuestClient.OPEN.matches(event)) {
            onClose();
            return true;
        }
        int dx = event.isLeft() ? -1 : event.isRight() ? 1 : 0, dy = event.isUp() ? -1 : event.isDown() ? 1 : 0;
        if ((dx != 0 || dy != 0) && selected != null) {
            QuestData.Quest next = map.neighbour(selected, dx, dy);
            if (next != null) {
                select(next);
                map.centerOn(next);
            }
            return true;
        }
        if (event.isCycleFocus()) { // Tab / Shift+Tab walk the chapters
            selectChapter(chapter + (event.hasShiftDown() ? -1 : 1));
            return true;
        }
        if (event.isConfirmation() && selected != null && progress().isClaimable(selected.id())) {
            claimSelected();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    // ── test hooks (devtest client scenario)
    public int chapterIndex() {
        return chapter;
    }

    public QuestData.@Nullable Quest selectedQuest() {
        return selected;
    }

    public void show(String questId) {
        open(QuestData.table().byId().get(questId));
    }

    /** Screen position of a node of the shown chapter, for clicking it with the real mouse path. */
    public double[] nodeCentre(String questId) {
        return map.screenCentre(QuestData.table().byId().get(questId));
    }

    /** x, y, width, height of the map. */
    public int[] mapBounds() {
        return new int[] {map.x, map.y, map.w, map.h};
    }

    /** panX, panY, zoom. */
    public float[] view() {
        return new float[] {map.panX(), map.panY(), map.zoom()};
    }

    public List<String> visibleQuestIds() {
        return questsOf(chapter).stream().map(QuestData.Quest::id).toList();
    }
}
