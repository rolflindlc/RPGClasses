package io.github.rpgclasses.client.racelook;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;

/**
 * Tono de piel y de pelo de la skin de un jugador, para que las orejas, la nariz o la barba encajen con cualquier skin
 * (decidido 16-12-2026). Se lee la textura ya subida a la tarjeta gráfica (solo en el hilo de render) y se guarda por
 * textura: piel = color más repetido de la mitad baja de la cara; pelo = el de la parte de arriba de la cabeza.
 */
public final class SkinTone {
    private SkinTone() {}

    /** {piel, pelo} en RGB. */
    private static final Map<ResourceLocation, int[]> CACHE = new HashMap<>();
    /** Texturas que aún no se pudieron leer (skin descargándose): se reintenta pasado un rato. */
    private static final Map<ResourceLocation, Long> RETRY = new HashMap<>();
    private static final int FALLBACK_SKIN = 0xE0B48C, FALLBACK_HAIR = 0x5A3A22;

    public static void reset() {
        CACHE.clear();
        RETRY.clear();
    }

    public static int skin(AbstractClientPlayer p, int fallback) {
        int[] t = tones(p.getSkinTextureLocation());
        return t == null ? fallback : t[0];
    }

    public static int hair(AbstractClientPlayer p, int fallback) {
        int[] t = tones(p.getSkinTextureLocation());
        return t == null ? fallback : t[1];
    }

    private static int[] tones(ResourceLocation loc) {
        if (loc == null) return null;
        int[] cached = CACHE.get(loc);
        if (cached != null) return cached;
        Long retry = RETRY.get(loc);
        if (retry != null && Util.getMillis() < retry) return null;
        if (!RenderSystem.isOnRenderThread()) return null;
        int[] read = null;
        try {
            read = read(loc);
        } catch (RuntimeException e) {
            io.github.rpgclasses.RpgClasses.LOGGER.debug("[rites_and_paths] No se pudo leer la skin {}: {}", loc, e.toString());
        }
        if (read == null) {
            RETRY.put(loc, Util.getMillis() + 3000L);
            return null;
        }
        RETRY.remove(loc);
        if (CACHE.size() > 256) CACHE.clear();
        CACHE.put(loc, read);
        return read;
    }

    private static int[] read(ResourceLocation loc) {
        AbstractTexture tex = Minecraft.getInstance().getTextureManager().getTexture(loc);
        if (tex == null) return null;
        RenderSystem.bindTexture(tex.getId());
        int w = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int h = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        if (w < 64 || h < 32 || w > 1024 || h > 1024) return null;
        try (NativeImage img = new NativeImage(w, h, false)) {
            img.downloadTexture(0, false);
            float s = w / 64f;
            int skin = mode(img, s, 8, 12, 16, 16, FALLBACK_SKIN);
            int hair = mode(img, s, 8, 0, 16, 8, FALLBACK_HAIR);
            if (skin == -1 && hair == -1) return null; // textura vacía: aún no ha llegado
            return new int[]{skin == -1 ? FALLBACK_SKIN : skin, hair == -1 ? FALLBACK_HAIR : hair};
        }
    }

    /** Color más repetido (agrupado en 4 bits por canal) de un rectángulo en píxeles de una skin de 64; −1 si está vacío. */
    private static int mode(NativeImage img, float s, int x0, int y0, int x1, int y1, int fallback) {
        Map<Integer, int[]> buckets = new HashMap<>();
        int best = -1, bestCount = 0;
        for (int y = (int) (y0 * s); y < (int) (y1 * s); y++) {
            for (int x = (int) (x0 * s); x < (int) (x1 * s); x++) {
                int abgr = img.getPixelRGBA(x, y);
                if ((abgr >>> 24) < 128) continue;
                int r = abgr & 0xFF, g = (abgr >> 8) & 0xFF, b = (abgr >> 16) & 0xFF;
                int key = (r >> 4) << 8 | (g >> 4) << 4 | (b >> 4);
                int[] acc = buckets.computeIfAbsent(key, k -> new int[4]);
                acc[0] += r; acc[1] += g; acc[2] += b; acc[3]++;
                if (acc[3] > bestCount) {
                    bestCount = acc[3];
                    best = key;
                }
            }
        }
        if (best < 0) return -1;
        int[] acc = buckets.get(best);
        return (acc[0] / acc[3]) << 16 | (acc[1] / acc[3]) << 8 | (acc[2] / acc[3]);
    }
}
