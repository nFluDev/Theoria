package dev.theoria.font.client;

import com.mojang.blaze3d.font.GlyphProvider;
import dev.theoria.Theoria;
import dev.theoria.core.TheoriaConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jspecify.annotations.Nullable;

/**
 * Puts a {@link SmoothGlyphProvider} in front of the default font when {@code ui_font_file} is set (2026-11-27, user: a soft, high-quality font instead of the
 * pixel font; no such mod runs on this Mac). Characters the file lacks stay vanilla. Checked every client tick, so it comes back after a resource reload and is
 * rebuilt when the GUI scale or the setting changes. The font file stays where it is on the player's machine (Tahoma is licensed: never shipped).
 */
public final class SmoothFont {
    private static @Nullable SmoothGlyphProvider provider;
    private static String builtFrom = "";
    private static @Nullable String failed; // the settings that could not be loaded (not retried every tick)

    private SmoothFont() {}

    public static void init() {
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> update(Minecraft.getInstance()));
    }

    /** The configured file, with "tahoma" standing for the system's own copy; null when off or missing. */
    static @Nullable Path file(String setting) {
        if (setting.isBlank()) return null;
        if (!setting.equalsIgnoreCase("tahoma")) return Path.of(setting);
        for (String candidate : new String[] {"/System/Library/Fonts/Supplemental/Tahoma.ttf", "/Library/Fonts/Tahoma.ttf", "C:/Windows/Fonts/tahoma.ttf"}) {
            if (Files.isRegularFile(Path.of(candidate))) return Path.of(candidate);
        }
        return null;
    }

    static SmoothGlyphProvider.Style style() {
        return new SmoothGlyphProvider.Style((float) TheoriaConfig.uiFontSize(), (float) TheoriaConfig.uiFontWeight(), 0.5F, 0.8F);
    }

    private static void update(Minecraft mc) {
        if (mc.fontManager == null) return; // access transformers: fontManager, fontSets, allProviders
        FontSet set = mc.fontManager.fontSets.get(Minecraft.DEFAULT_FONT);
        if (set == null) return;
        String setting = TheoriaConfig.uiFontFile();
        int scale = (int) Math.round(mc.getWindow().getGuiScale());
        SmoothGlyphProvider.Style style = style();
        String wanted = setting.isBlank() ? "" : setting + "|" + scale + "|" + style;
        boolean installed = provider != null && set.allProviders.stream().anyMatch(c -> c.provider() == provider);
        if (wanted.equals(builtFrom) && (installed || wanted.isEmpty())) return;
        if (wanted.equals(failed)) return;

        SmoothGlyphProvider old = provider;
        SmoothGlyphProvider next = old;
        if (!wanted.equals(builtFrom)) {
            next = null;
            Path path = file(setting);
            if (!setting.isBlank()) {
                try {
                    if (path == null) throw new IOException("no such font on this system: " + setting);
                    next = new SmoothGlyphProvider(path, style, scale);
                    Theoria.LOGGER.info("UI font: {} (size {}, GUI scale {})", path, style.size(), scale);
                } catch (IOException e) {
                    Theoria.LOGGER.warn("UI font '{}' could not be loaded, keeping the vanilla font: {}", setting, e.getMessage());
                    failed = wanted;
                    return;
                }
            }
        }
        List<GlyphProvider.Conditional> providers = new ArrayList<>();
        if (next != null) providers.add(new GlyphProvider.Conditional(next, FontOption.Filter.ALWAYS_PASS));
        SmoothGlyphProvider previous = old;
        set.allProviders.stream().filter(c -> !(c.provider() instanceof SmoothGlyphProvider)).forEach(providers::add);
        set.reload(providers, options(mc));
        provider = next;
        builtFrom = wanted;
        if (previous != null && previous != next) previous.close();
    }

    private static Set<FontOption> options(Minecraft mc) {
        Set<FontOption> options = java.util.EnumSet.noneOf(FontOption.class);
        if (mc.options.forceUnicodeFont().get()) options.add(FontOption.UNIFORM);
        if (mc.options.japaneseGlyphVariants().get()) options.add(FontOption.JAPANESE_VARIANTS);
        return options;
    }

    public static boolean active() {
        return provider != null;
    }
}
