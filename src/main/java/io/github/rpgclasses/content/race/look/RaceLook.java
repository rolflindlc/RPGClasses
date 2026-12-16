package io.github.rpgclasses.content.race.look;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Aspecto racial que el jugador ha personalizado (rasgos visuales: orejas, cuernos, cola...). Solo guarda lo que el
 * jugador cambió respecto a lo que trae su subraza; las formas y colores por defecto los conoce el cliente
 * ({@code client.racelook.RaceLookRegistry}). Se guarda por raza, así que un cambio de raza por un administrador no
 * aplica las orejas del elfo al goblin. El servidor no conoce las formas: solo acota números y tamaños; una forma que
 * el cliente no conoce se dibuja con la de por defecto.
 */
public final class RaceLook {
    /** Límites de los ajustes finos (decididos 16-12-2026): ±2 píxeles, ±15° y del 80 % al 120 %. */
    public static final float MAX_OFFSET = 2.0f;
    public static final float MAX_ANGLE = 15.0f;
    public static final float MIN_SCALE = 0.8f;
    public static final float MAX_SCALE = 1.2f;
    public static final int MAX_SLOTS = 8;
    private static final int MAX_ID = 32;

    /** Color de una pieza: el de la subraza, el tono de la piel o del pelo de la skin, o uno elegido. */
    public enum ColorMode {
        DEFAULT, SKIN, HAIR, CUSTOM;

        static ColorMode of(int i) {
            return i >= 0 && i < values().length ? values()[i] : DEFAULT;
        }
    }

    /** Ajustes de una ranura (por ejemplo, las orejas). */
    public static final class Slot {
        /** Forma elegida, o null para la de la subraza. */
        public String variant;
        public ColorMode colorMode = ColorMode.DEFAULT;
        /** RGB, solo con {@link ColorMode#CUSTOM}. */
        public int color = 0xFFFFFF;
        /** Desplazamiento en píxeles del modelo: x hacia fuera (las piezas pares se reflejan), y arriba, z atrás. */
        public float x, y, z;
        /** Inclinación (adelante/atrás) y apertura (hacia fuera), en grados. */
        public float pitch, splay;
        public float scale = 1.0f;

        public boolean isDefault() {
            return variant == null && colorMode == ColorMode.DEFAULT && x == 0 && y == 0 && z == 0 && pitch == 0 && splay == 0 && scale == 1.0f;
        }

        public Slot copy() {
            Slot s = new Slot();
            s.variant = variant;
            s.colorMode = colorMode;
            s.color = color;
            s.x = x; s.y = y; s.z = z;
            s.pitch = pitch; s.splay = splay; s.scale = scale;
            return s;
        }

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            if (variant != null) t.putString("v", variant);
            if (colorMode != ColorMode.DEFAULT) t.putByte("cm", (byte) colorMode.ordinal());
            if (colorMode == ColorMode.CUSTOM) t.putInt("c", color & 0xFFFFFF);
            if (x != 0) t.putFloat("x", x);
            if (y != 0) t.putFloat("y", y);
            if (z != 0) t.putFloat("z", z);
            if (pitch != 0) t.putFloat("p", pitch);
            if (splay != 0) t.putFloat("s", splay);
            if (scale != 1.0f) t.putFloat("k", scale);
            return t;
        }

        static Slot load(CompoundTag t) {
            Slot s = new Slot();
            String v = t.getString("v");
            s.variant = v.isEmpty() || v.length() > MAX_ID ? null : v;
            s.colorMode = ColorMode.of(t.getByte("cm"));
            s.color = t.getInt("c") & 0xFFFFFF;
            s.x = clamp(t.getFloat("x"), -MAX_OFFSET, MAX_OFFSET);
            s.y = clamp(t.getFloat("y"), -MAX_OFFSET, MAX_OFFSET);
            s.z = clamp(t.getFloat("z"), -MAX_OFFSET, MAX_OFFSET);
            s.pitch = clamp(t.getFloat("p"), -MAX_ANGLE, MAX_ANGLE);
            s.splay = clamp(t.getFloat("s"), -MAX_ANGLE, MAX_ANGLE);
            float k = t.contains("k", Tag.TAG_FLOAT) ? t.getFloat("k") : 1.0f;
            s.scale = Float.isFinite(k) ? Mth.clamp(k, MIN_SCALE, MAX_SCALE) : 1.0f;
            return s;
        }
    }

    /** El dueño oculta sus rasgos a todos (también a sí mismo en otros clientes). */
    public boolean hidden;
    public final Map<String, Slot> slots = new LinkedHashMap<>();

    public Slot slot(String id) {
        return slots.get(id);
    }

    /** La ranura, creándola si no existe (para editarla). */
    public Slot edit(String id) {
        return slots.computeIfAbsent(id, k -> new Slot());
    }

    public RaceLook copy() {
        RaceLook l = new RaceLook();
        l.hidden = hidden;
        slots.forEach((k, v) -> l.slots.put(k, v.copy()));
        return l;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        if (hidden) t.putBoolean("hidden", true);
        CompoundTag s = new CompoundTag();
        slots.forEach((k, v) -> {
            if (!v.isDefault()) s.put(k, v.save());
        });
        if (!s.isEmpty()) t.put("slots", s);
        return t;
    }

    /** Lee y acota (sirve también para validar lo que manda un cliente). */
    public static RaceLook load(CompoundTag t) {
        RaceLook l = new RaceLook();
        if (t == null) return l;
        l.hidden = t.getBoolean("hidden");
        CompoundTag s = t.getCompound("slots");
        for (String k : s.getAllKeys()) {
            if (l.slots.size() >= MAX_SLOTS) break;
            if (k.isEmpty() || k.length() > MAX_ID || !s.contains(k, Tag.TAG_COMPOUND)) continue;
            l.slots.put(k, Slot.load(s.getCompound(k)));
        }
        return l;
    }

    private static float clamp(float v, float min, float max) {
        return Float.isFinite(v) ? Mth.clamp(v, min, max) : 0f;
    }
}
