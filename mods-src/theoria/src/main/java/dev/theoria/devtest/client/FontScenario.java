package dev.theoria.devtest.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.theoria.core.TheoriaConfig;
import dev.theoria.font.client.SmoothFont;
import dev.theoria.font.client.SmoothGlyphProvider;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;

/**
 * Soft-font scenario ({@code ./gradlew runDevClient -PdevClient=font}): turns the font on, checks that the client measures text with it (and still has vanilla
 * glyphs for what the file lacks), and draws sample lines OFF SCREEN into {@code build/dev-out/font_preview.png} from the same rasterizer — soft settings above,
 * a hinted rendering like vanilla's TTF below. No screenshot is taken. Results: build/dev-out/client_font.txt.
 */
final class FontScenario {
    private static final String[] LINES = {"Theoria — Görev kitabı: ĞÜŞİÖÇ ğüşıöç 0123456789", "Kalay Külçesi · Elmas Kazma · Platin Göğüslük", "The quick brown fox jumps over the lazy dog. WAV To."};
    private static int phase, start, vanillaWidth;
    private static boolean failed;

    private FontScenario() {}

    private static void check(boolean ok, String what) {
        DevClient.REPORT.line("%s %s", ok ? "ok  " : "FAIL", what);
        if (!ok) failed = true;
    }

    static void tick(Minecraft mc, int t) {
        if (mc.player == null || mc.level == null || t < 40) return;
        if (phase == 0) {
            vanillaWidth = mc.font.width(LINES[1]);
            TheoriaConfig.UI_FONT_FILE.set("tahoma");
            phase = 1;
            start = t;
        } else if (phase == 1 && t - start >= 20) {
            check(SmoothFont.active(), "the soft font is installed");
            int soft = mc.font.width(LINES[1]);
            check(soft != vanillaWidth, "text is measured with it: " + vanillaWidth + " -> " + soft + " px");
            check(mc.font.width("☃") > 0, "a character the file may lack still has a width");
            try {
                Path out = Path.of(System.getProperty("theoria.dev.out", "."), "font_preview.png");
                preview(out);
                DevClient.REPORT.line("     preview written: %s", out);
            } catch (IOException e) {
                check(false, "preview: " + e.getMessage());
            }
            TheoriaConfig.UI_FONT_FILE.set("");
            phase = 2;
            start = t;
        } else if (phase == 2 && t - start >= 20) {
            check(!SmoothFont.active() && mc.font.width(LINES[1]) == vanillaWidth, "switched off: the vanilla font is back");
            DevClient.REPORT.line("RESULT %s", failed ? "FAIL" : "PASS");
            DevClient.REPORT.write();
            phase = 3;
            mc.stop();
        }
    }

    /** GUI scale 2 on a dark panel, white text with its shadow, composed like the game composes it (nearest, 1 texel = 1 screen pixel). */
    private static void preview(Path out) throws IOException {
        int width = 900, line = 22;
        Path font = Path.of("/System/Library/Fonts/Supplemental/Tahoma.ttf");
        var soft = new SmoothGlyphProvider.Style((float) TheoriaConfig.uiFontSize(), (float) TheoriaConfig.uiFontWeight(), 0.5F, 0.8F);
        var plain = new SmoothGlyphProvider.Style((float) TheoriaConfig.uiFontSize(), 0.0F, 1.0F, 1.0F);
        try (NativeImage image = new NativeImage(width, line * (LINES.length * 2 + 1), false)) {
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < width; x++) image.setPixel(x, y, 0xFF26262E);
            int row = 0;
            for (var style : new SmoothGlyphProvider.Style[] {soft, plain}) {
                try (var provider = new SmoothGlyphProvider(font, style, 2)) {
                    for (String text : LINES) draw(image, provider, text, 8, 4 + line * row++, style.shadow());
                }
                row++;
            }
            image.writeToFile(out);
        }
    }

    private static void draw(NativeImage image, SmoothGlyphProvider provider, String text, int x, int y, float shadow) {
        int offset = Math.round(shadow * provider.scale());
        for (boolean isShadow : new boolean[] {true, false}) {
            float pen = x;
            for (int codepoint : text.codePoints().toArray()) {
                var r = provider.rasterize(codepoint);
                if (r == null) {
                    pen += 8;
                    continue;
                }
                int gx = Math.round(pen) + r.left() + (isShadow ? offset : 0), gy = y + 7 * provider.scale() - r.top() + (isShadow ? offset : 0);
                for (int j = 0; j < r.height(); j++) {
                    for (int i = 0; i < r.width(); i++) {
                        int alpha = r.coverage()[j * r.width() + i] & 0xFF, px = gx + i, py = gy + j;
                        if (alpha == 0 || px < 0 || py < 0 || px >= image.getWidth() || py >= image.getHeight()) continue;
                        int under = image.getPixel(px, py), ink = isShadow ? 0x3F : 0xFF;
                        int cr = (ink * alpha + ((under >> 16) & 0xFF) * (255 - alpha)) / 255;
                        int cg = (ink * alpha + ((under >> 8) & 0xFF) * (255 - alpha)) / 255;
                        int cb = (ink * alpha + (under & 0xFF) * (255 - alpha)) / 255;
                        image.setPixel(px, py, 0xFF000000 | cr << 16 | cg << 8 | cb);
                    }
                }
                pen += r.advance() * provider.scale();
            }
        }
    }
}
