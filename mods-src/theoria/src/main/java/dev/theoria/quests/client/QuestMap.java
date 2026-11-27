package dev.theoria.quests.client;

import dev.theoria.quests.QuestData;
import dev.theoria.quests.QuestProgress;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;

/**
 * The chapter map: one node per quest in its generator cell, lines from prerequisites, drag / scroll to pan, zoom around the cursor. Coordinates: "map units" are
 * unzoomed GUI pixels from the map's top-left content corner; screen = view origin + (map − pan) × zoom.
 */
final class QuestMap {
    static final int NODE = 24, CELL_X = 38, CELL_Y = 34, PAD = 16;
    private static final float MIN_ZOOM = 0.5F, MAX_ZOOM = 1.75F;

    int x, y, w, h;
    private float panX, panY, zoom = 1.0F;
    private List<QuestData.Quest> quests = List.of();
    private final Map<String, QuestData.Quest> byId = new HashMap<>();

    void bounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        clamp();
    }

    void show(List<QuestData.Quest> chapter) {
        quests = chapter;
        byId.clear();
        chapter.forEach(q -> byId.put(q.id(), q));
    }

    boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    float zoom() {
        return zoom;
    }

    float panX() {
        return panX;
    }

    float panY() {
        return panY;
    }

    private static int nodeX(QuestData.Quest q) {
        return PAD + q.x() * CELL_X;
    }

    private static int nodeY(QuestData.Quest q) {
        return PAD + q.y() * CELL_Y;
    }

    private float contentW() {
        return quests.stream().mapToInt(q -> nodeX(q) + NODE).max().orElse(0) + PAD;
    }

    private float contentH() {
        return quests.stream().mapToInt(q -> nodeY(q) + NODE).max().orElse(0) + PAD;
    }

    /** Content smaller than the view is centred; larger content can be panned from edge to edge. */
    private void clamp() {
        float viewW = w / zoom, viewH = h / zoom;
        float cw = contentW(), ch = contentH();
        panX = cw <= viewW ? (cw - viewW) / 2 : Math.max(0, Math.min(cw - viewW, panX));
        panY = ch <= viewH ? (ch - viewH) / 2 : Math.max(0, Math.min(ch - viewH, panY));
    }

    /** Pan by a movement given in screen pixels. */
    void pan(double dx, double dy) {
        panX += (float) (dx / zoom);
        panY += (float) (dy / zoom);
        clamp();
    }

    /** Zoom keeping the map point under ({@code mx}, {@code my}) where it is. */
    void zoomAt(double mx, double my, float factor) {
        double mapX = (mx - x) / zoom + panX, mapY = (my - y) / zoom + panY;
        zoom = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * factor));
        panX = (float) (mapX - (mx - x) / zoom);
        panY = (float) (mapY - (my - y) / zoom);
        clamp();
    }

    void centerOn(QuestData.Quest q) {
        panX = nodeX(q) + NODE / 2.0F - w / zoom / 2;
        panY = nodeY(q) + NODE / 2.0F - h / zoom / 2;
        clamp();
    }

    /** Screen position of a node's centre (also used by the client test to click it for real). */
    double[] screenCentre(QuestData.Quest q) {
        return new double[] {x + (nodeX(q) + NODE / 2.0 - panX) * zoom, y + (nodeY(q) + NODE / 2.0 - panY) * zoom};
    }

    QuestData.@Nullable Quest at(double mx, double my) {
        if (!contains(mx, my)) return null;
        double mapX = (mx - x) / zoom + panX, mapY = (my - y) / zoom + panY;
        for (QuestData.Quest q : quests) {
            if (mapX >= nodeX(q) && mapX < nodeX(q) + NODE && mapY >= nodeY(q) && mapY < nodeY(q) + NODE) return q;
        }
        return null;
    }

    /** The nearest node in a direction (arrow keys); null when there is none. */
    QuestData.@Nullable Quest neighbour(QuestData.Quest from, int dx, int dy) {
        QuestData.Quest best = null;
        double bestScore = Double.MAX_VALUE;
        for (QuestData.Quest q : quests) {
            int ox = q.x() - from.x(), oy = q.y() - from.y();
            int along = ox * dx + oy * dy;
            if (along <= 0) continue;
            double score = along + 2.5 * Math.abs(ox * dy - oy * dx); // prefer straight ahead
            if (score < bestScore) {
                bestScore = score;
                best = q;
            }
        }
        return best;
    }

    void draw(GuiGraphicsExtractor g, QuestProgress p, QuestData.@Nullable Quest selected, QuestData.@Nullable Quest hovered) {
        g.enableScissor(x, y, x + w, y + h);
        g.pose().pushMatrix();
        g.pose().translate(x - panX * zoom, y - panY * zoom);
        g.pose().scale(zoom, zoom);
        for (QuestData.Quest q : quests) {
            for (String r : q.requires()) {
                QuestData.Quest from = byId.get(r);
                if (from != null) link(g, from, q, p.isDone(r) ? (p.isDone(q.id()) ? QuestStyle.CLAIMED : QuestStyle.AVAILABLE) : QuestStyle.LOCKED);
            }
        }
        boolean pulse = (Util.getMillis() / 400) % 2 == 0;
        for (QuestData.Quest q : quests) {
            QuestStyle.State state = QuestStyle.state(q, p);
            int nx = nodeX(q), ny = nodeY(q);
            int fill = switch (state) {
                case READY -> pulse ? 0xFF1F6B34 : 0xFF174F27;
                case CLAIMED -> 0xFF16301F;
                case AVAILABLE -> 0xFF3A3418;
                case LOCKED -> 0xFF1A1A26;
            };
            g.fill(nx, ny, nx + NODE, ny + NODE, fill);
            g.outline(nx, ny, NODE, NODE, QuestStyle.colour(state));
            if (state == QuestStyle.State.READY) g.outline(nx - 1, ny - 1, NODE + 2, NODE + 2, QuestStyle.READY);
            g.item(QuestStyle.stack(q.icon()), nx + 4, ny + 4);
            if (state == QuestStyle.State.LOCKED) g.fill(nx + 1, ny + 1, nx + NODE - 1, ny + NODE - 1, 0x90101018);
            if (state == QuestStyle.State.CLAIMED) { // a small tick in the corner
                g.fill(nx + NODE - 7, ny + NODE - 5, nx + NODE - 5, ny + NODE - 3, QuestStyle.READY);
                g.fill(nx + NODE - 5, ny + NODE - 7, nx + NODE - 3, ny + NODE - 5, QuestStyle.READY);
            }
            if (state == QuestStyle.State.READY) g.fill(nx + NODE - 5, ny - 2, nx + NODE + 2, ny + 5, pulse ? QuestStyle.READY : QuestStyle.GOLD);
            if (q == selected) g.outline(nx - 3, ny - 3, NODE + 6, NODE + 6, QuestStyle.WHITE);
            else if (q == hovered) g.outline(nx - 2, ny - 2, NODE + 4, NODE + 4, QuestStyle.EDGE_LIGHT);
        }
        g.pose().popMatrix();
        g.disableScissor();
    }

    /** An elbow from the right edge of the prerequisite to the left edge of the quest. */
    private static void link(GuiGraphicsExtractor g, QuestData.Quest from, QuestData.Quest to, int colour) {
        int x0 = nodeX(from) + NODE, y0 = nodeY(from) + NODE / 2, x1 = nodeX(to), y1 = nodeY(to) + NODE / 2;
        int mid = x1 - (CELL_X - NODE) / 2;
        g.fill(Math.min(x0, mid), y0 - 1, Math.max(x0, mid) + 1, y0 + 1, colour);
        g.fill(mid - 1, Math.min(y0, y1) - 1, mid + 1, Math.max(y0, y1) + 1, colour);
        g.fill(mid, y1 - 1, x1, y1 + 1, colour);
    }
}
