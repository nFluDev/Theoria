package dev.theoria.font.client;

import com.mojang.blaze3d.font.GlyphBitmap;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.GlyphProvider;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.gui.font.providers.FreeTypeUtil;
import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.freetype.FT_Bitmap;
import org.lwjgl.util.freetype.FT_Face;
import org.lwjgl.util.freetype.FT_GlyphSlot;
import org.lwjgl.util.freetype.FreeType;

/**
 * A TrueType font drawn soft. Vanilla's own TTF provider snaps the outlines to the pixel grid (hinting) and drops the shadow a whole GUI pixel away, which looks
 * hard at GUI scale 2. This one rasterizes without hinting at exactly the screen's pixel density, keeps fractional advances, thickens the strokes a touch, lifts
 * the coverage curve and draws a half-pixel shadow. It only fills Mojang's glyph atlas (the same upload vanilla's provider does): no shaders, no mixins, so
 * Vulkan and shader packs draw it like any other text.
 */
public final class SmoothGlyphProvider implements GlyphProvider {
    /** @param size em size in GUI pixels; @param weight extra stroke thickness in GUI pixels; @param shadow shadow offset in GUI pixels; @param gamma coverage curve (&lt; 1 = fuller) */
    public record Style(float size, float weight, float shadow, float gamma) {}

    /** One rasterized glyph: coverage bytes and its place, in screen pixels (advance in GUI pixels). */
    public record Raster(int width, int height, int left, int top, float advance, byte[] coverage) {}

    private final Style style;
    private final int scale;
    private final byte[] curve = new byte[256];
    private final Int2ObjectMap<UnbakedGlyph> cache = new Int2ObjectOpenHashMap<>();
    private final IntSet supported = new IntOpenHashSet();
    private @Nullable ByteBuffer data;
    private @Nullable FT_Face face;

    public SmoothGlyphProvider(Path file, Style style, int scale) throws IOException {
        this.style = style;
        this.scale = Math.max(1, scale);
        for (int i = 0; i < 256; i++) curve[i] = (byte) Math.round(255 * Math.pow(i / 255.0, style.gamma()));
        byte[] bytes = Files.readAllBytes(file);
        data = MemoryUtil.memAlloc(bytes.length);
        data.put(bytes).flip();
        synchronized (FreeTypeUtil.LIBRARY_LOCK) {
            try (MemoryStack stack = MemoryStack.stackPush()) {
                PointerBuffer pointer = stack.mallocPointer(1);
                if (FreeType.FT_New_Memory_Face(FreeTypeUtil.getLibrary(), data, 0L, pointer) != 0) {
                    close();
                    throw new IOException("Not a font file FreeType can read: " + file);
                }
                face = FT_Face.create(pointer.get());
            }
        }
        int pixels = Math.round(style.size() * this.scale);
        FreeType.FT_Set_Pixel_Sizes(face, pixels, pixels);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer index = stack.mallocInt(1);
            long codepoint = FreeType.FT_Get_First_Char(face, index);
            while (index.get(0) != 0) {
                supported.add((int) codepoint);
                codepoint = FreeType.FT_Get_Next_Char(face, codepoint, index);
            }
        }
    }

    public int scale() {
        return scale;
    }

    public Style style() {
        return style;
    }

    @Override
    public IntSet getSupportedGlyphs() {
        return supported;
    }

    /** The glyph's pixels, or null when the font has no such glyph. */
    public @Nullable Raster rasterize(int codepoint) {
        if (face == null || !supported.contains(codepoint)) return null;
        synchronized (face) {
            if (FreeType.FT_Load_Glyph(face, FreeType.FT_Get_Char_Index(face, codepoint), FreeType.FT_LOAD_NO_HINTING | FreeType.FT_LOAD_NO_BITMAP) != 0) return null;
            FT_GlyphSlot slot = face.glyph();
            float advance = slot.linearHoriAdvance() / 65536.0F / scale + style.weight();
            long strength = Math.round(style.weight() * scale * 64.0F); // 26.6 fixed point
            if (strength > 0) FreeType.FT_Outline_Embolden(slot.outline(), strength);
            if (FreeType.FT_Render_Glyph(slot, FreeType.FT_RENDER_MODE_NORMAL) != 0) return null;
            FT_Bitmap bitmap = slot.bitmap();
            int width = bitmap.width(), height = bitmap.rows(), pitch = bitmap.pitch();
            byte[] coverage = new byte[width * height];
            if (width > 0 && height > 0) {
                ByteBuffer rows = bitmap.buffer(Math.abs(pitch) * height);
                if (rows == null) return null;
                for (int y = 0; y < height; y++) {
                    for (int x = 0; x < width; x++) coverage[y * width + x] = curve[rows.get(y * pitch + x) & 0xFF];
                }
            }
            return new Raster(width, height, slot.bitmap_left(), slot.bitmap_top(), advance, coverage);
        }
    }

    @Override
    public @Nullable UnbakedGlyph getGlyph(int codepoint) {
        UnbakedGlyph known = cache.get(codepoint);
        if (known != null) return known;
        Raster raster = rasterize(codepoint);
        if (raster == null) return null;
        UnbakedGlyph glyph = unbaked(raster);
        cache.put(codepoint, glyph);
        return glyph;
    }

    private UnbakedGlyph unbaked(Raster raster) {
        float shadow = style.shadow();
        GlyphInfo info = new GlyphInfo() {
            @Override
            public float getAdvance() {
                return raster.advance();
            }

            @Override
            public float getBoldOffset() {
                return 0.5F;
            }

            @Override
            public float getShadowOffset() {
                return shadow;
            }
        };
        return new UnbakedGlyph() {
            @Override
            public GlyphInfo info() {
                return info;
            }

            @Override
            public net.minecraft.client.gui.font.glyphs.BakedGlyph bake(Stitcher stitcher) {
                if (raster.width() == 0 || raster.height() == 0) return new net.minecraft.client.gui.font.glyphs.EmptyGlyph(raster.advance()).bake(stitcher);
                return stitcher.stitch(info, bitmap(raster));
            }
        };
    }

    private GlyphBitmap bitmap(Raster raster) {
        return new GlyphBitmap() {
            @Override
            public int getPixelWidth() {
                return raster.width();
            }

            @Override
            public int getPixelHeight() {
                return raster.height();
            }

            @Override
            public float getOversample() {
                return scale;
            }

            @Override
            public float getBearingLeft() {
                return raster.left() / (float) scale;
            }

            @Override
            public float getBearingTop() {
                return raster.top() / (float) scale;
            }

            @Override
            public void upload(int x, int y, GpuTexture texture) {
                try (NativeImage image = new NativeImage(NativeImage.Format.LUMINANCE, raster.width(), raster.height(), false)) {
                    MemoryUtil.memByteBuffer(image.getPointer(), raster.coverage().length).put(raster.coverage());
                    RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture, image, 0, 0, x, y);
                }
            }

            @Override
            public boolean isColored() {
                return false;
            }
        };
    }

    @Override
    public void close() {
        if (face != null) {
            synchronized (FreeTypeUtil.LIBRARY_LOCK) {
                FreeType.FT_Done_Face(face);
            }
            face = null;
        }
        if (data != null) {
            MemoryUtil.memFree(data);
            data = null;
        }
        cache.clear();
    }
}
