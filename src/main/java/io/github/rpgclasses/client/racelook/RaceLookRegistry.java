package io.github.rpgclasses.client.racelook;

import io.github.rpgclasses.client.racelook.LookParts.ColorSource;
import io.github.rpgclasses.client.racelook.LookParts.Fx;
import io.github.rpgclasses.client.racelook.LookParts.Piece;
import io.github.rpgclasses.client.racelook.LookParts.Side;
import io.github.rpgclasses.client.racelook.LookParts.SlotDef;
import io.github.rpgclasses.client.racelook.LookParts.Variant;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.github.rpgclasses.client.racelook.LookParts.add;
import static io.github.rpgclasses.client.racelook.LookParts.addInflated;
import static io.github.rpgclasses.client.racelook.LookParts.anim;
import static io.github.rpgclasses.client.racelook.LookParts.chain;
import static io.github.rpgclasses.client.racelook.LookParts.glow;
import static io.github.rpgclasses.client.racelook.LookParts.piece;
import static io.github.rpgclasses.client.racelook.LookParts.shell;
import static io.github.rpgclasses.client.racelook.LookParts.underChest;

/**
 * Catálogo de rasgos visuales por raza (decidido con el usuario el 16-12-2026): cada raza tiene sus ranuras (orejas,
 * cuernos, cola...) con varias formas, y cada subraza trae una forma y un color por defecto. El jugador puede elegir
 * cualquier forma de su raza, cambiar el color y mover, girar y escalar un poco cada ranura (pantalla de aspecto).
 * El Humano no tiene rasgos. Coordenadas en píxeles del hueso, como el {@code PlayerModel} vanilla: la cabeza ocupa
 * x −4..4, y −8..0, z −4..4 (la cara mira a −z); el lado derecho del jugador es −x.
 */
public final class RaceLookRegistry {
    private RaceLookRegistry() {}

    /** Forma y color por defecto de una ranura en una subraza ("none" = sin pieza). */
    public record Default(String variant, int color) {}

    /** Rasgos de una raza: sus ranuras, en orden, y los valores por defecto de cada subraza. */
    public static final class RaceEntry {
        public final String race;
        public final List<SlotDef> slots = new ArrayList<>();
        final Map<String, Map<String, Default>> defaults = new HashMap<>();
        /** Para subrazas que no aparecen (p. ej., una nueva añadida por datapack). */
        final Map<String, Default> fallback = new HashMap<>();

        RaceEntry(String race) {
            this.race = race;
        }

        public SlotDef slot(String id) {
            for (SlotDef s : slots) if (s.id().equals(id)) return s;
            return null;
        }

        public Default defaultFor(String subrace, String slot) {
            Map<String, Default> m = defaults.get(subrace);
            Default d = m == null ? null : m.get(slot);
            return d != null ? d : fallback.getOrDefault(slot, new Default(NONE, 0xFFFFFF));
        }

        RaceEntry slot(SlotDef s) {
            slots.add(s);
            return this;
        }

        /** Por defecto de la raza para una ranura (lo usa cualquier subraza que no lo cambie). */
        RaceEntry base(String slot, String variant, int color) {
            fallback.put(slot, new Default(variant, color));
            return this;
        }

        RaceEntry sub(String subrace, String slot, String variant, int color) {
            defaults.computeIfAbsent(subrace, k -> new HashMap<>()).put(slot, new Default(variant, color));
            return this;
        }
    }

    public static final String NONE = "none";
    private static Map<String, RaceEntry> races;

    /** Rasgos de la raza (id sin espacio de nombres), o null si no tiene (Humano, razas desconocidas). */
    public static RaceEntry race(String race) {
        if (races == null) races = build();
        return races.get(race);
    }

    /** Se reconstruye al recargar recursos (las piezas se hornean con el modelo). */
    public static void reset() {
        races = null;
    }

    private static Variant v(String id, Piece... pieces) {
        return new Variant(id, List.of(pieces), Fx.NONE);
    }

    private static Variant fx(String id, Fx fx, Piece... pieces) {
        return new Variant(id, List.of(pieces), fx);
    }

    private static Variant none() {
        return new Variant(NONE, List.of(), Fx.NONE);
    }

    private static SlotDef slot(String id, ColorSource src, Variant... variants) {
        return new SlotDef(id, src, List.of(variants), false);
    }

    private static SlotDef transformSlot(String id, ColorSource src, Variant... variants) {
        return new SlotDef(id, src, List.of(variants), true);
    }

    private static Map<String, RaceEntry> build() {
        Map<String, RaceEntry> m = new LinkedHashMap<>();
        for (RaceEntry e : List.of(orc(), dwarf(), elf(), goblin(), triton(), infernal(), undead(), slime(), colossus(),
                draconid(), centaur(), aasimar())) {
            m.put(e.race, e);
        }
        return m;
    }

    // ------------------------------------------------------------------ colores habituales

    private static final int BONE = 0xE9E2CC;
    private static final int GOLD = 0xE0B040;
    private static final int SILVER = 0xC8CCD4;
    private static final int IRON = 0x9A9A9A;

    // ------------------------------------------------------------------ Orco

    private static RaceEntry orc() {
        // Colmillos inferiores: salen de la comisura (x ±2, y −1, cara en z −4) hacia arriba.
        Piece straight = piece(Bone.HEAD, Side.PAIR, -2f, -1f, -4.25f, r ->
                add(r, -2f, -1f, -4.25f, 0, 0, 0, -0.5f, -2.5f, -0.5f, 1, 2.5f, 1));
        Piece longT = piece(Bone.HEAD, Side.PAIR, -2f, -1f, -4.25f, r ->
                add(r, -2f, -1f, -4.25f, 0, 0, -12, -0.5f, -3.5f, -0.5f, 1, 3.5f, 1));
        Piece curved = piece(Bone.HEAD, Side.PAIR, -2f, -1f, -4.25f, r ->
                add(add(r, -2f, -1f, -4.25f, 0, 0, 10, -0.5f, -1.75f, -0.5f, 1, 1.75f, 1),
                        0, -1.75f, 0, 0, 0, -45, -0.5f, -1.75f, -0.5f, 1, 1.75f, 1));
        Piece brokenR = piece(Bone.HEAD, Side.RIGHT_ONLY, -2f, -1f, -4.25f, r ->
                add(r, -2f, -1f, -4.25f, 0, 0, -8, -0.5f, -3f, -0.5f, 1, 3f, 1));
        Piece brokenL = piece(Bone.HEAD, Side.LEFT_ONLY, -2f, -1f, -4.25f, r ->
                add(r, -2f, -1f, -4.25f, 0, 0, 0, -0.5f, -1f, -0.5f, 1, 1f, 1));
        Piece noseRing = piece(Bone.HEAD, Side.CENTER, 0f, -2.5f, -4.5f, r -> {
            add(r, 0f, -2.2f, -4.4f, 0, 0, 0, -1f, 0f, -0.3f, 2f, 0.4f, 0.6f);
            add(r, 0f, -2.2f, -4.4f, 0, 0, 0, -1f, 0f, -0.3f, 0.4f, 1.0f, 0.6f, 0.6f, 0f, -0.3f, 0.4f, 1.0f, 0.6f);
            add(r, 0f, -1.4f, -4.4f, 0, 0, 0, -1f, 0f, -0.3f, 2f, 0.4f, 0.6f);
        });
        Piece browRing = piece(Bone.HEAD, Side.RIGHT_ONLY, -2.5f, -5.5f, -4.3f, r ->
                add(r, -2.5f, -5.6f, -4.3f, 0, 0, 0, -0.5f, 0f, -0.3f, 1f, 1f, 0.6f));
        return new RaceEntry("orc")
                .slot(slot("tusks", ColorSource.FIXED, v("straight", straight), v("long", longT), v("curved", curved),
                        v("broken", brokenR, brokenL), none()))
                .slot(slot("piercing", ColorSource.FIXED, none(), v("nose_ring", noseRing), v("brow_ring", browRing)))
                .base("tusks", "straight", BONE).base("piercing", NONE, GOLD)
                .sub("stoneskin", "tusks", "straight", 0x8D8D88)
                .sub("devourer", "tusks", "long", BONE)
                .sub("warlord", "tusks", "curved", BONE).sub("warlord", "piercing", "nose_ring", GOLD);
    }

    // ------------------------------------------------------------------ Enano

    private static RaceEntry dwarf() {
        // Barba delante de la boca (cara en z −4) que cae por debajo de la barbilla (y 0), con patillas.
        float z = -4.8f;
        Piece sideburns = piece(Bone.HEAD, Side.PAIR, -4f, -3f, -2f, r ->
                add(r, -4.3f, -4.5f, -3.5f, 0, 0, 0, 0f, 0f, 0f, 0.6f, 4f, 3f));
        Piece braided = piece(Bone.HEAD, Side.CENTER, 0f, 0f, z, r -> {
            add(r, 0f, 0f, 0f, 0, 0, 0, -4f, -2.5f, z, 8f, 4f, 1f, -3f, 1.5f, z, 6f, 2f, 1f);
            add(r, 0f, 0f, 0f, 0, 0, 0, -2.5f, 3.5f, z + 0.2f, 1f, 3f, 0.8f, 1.5f, 3.5f, z + 0.2f, 1f, 3f, 0.8f);
        });
        Piece longB = piece(Bone.HEAD, Side.CENTER, 0f, 0f, z, r ->
                add(r, 0f, 0f, 0f, 0, 0, 0, -4f, -2.5f, z, 8f, 4f, 1f, -3f, 1.5f, z, 6f, 3f, 1f, -2f, 4.5f, z, 4f, 2.5f, 1f));
        Piece forked = piece(Bone.HEAD, Side.CENTER, 0f, 0f, z, r ->
                add(r, 0f, 0f, 0f, 0, 0, 0, -4f, -2.5f, z, 8f, 4f, 1f, -3f, 1.5f, z, 2.5f, 3f, 1f, 0.5f, 1.5f, z, 2.5f, 3f, 1f));
        Piece shortB = piece(Bone.HEAD, Side.CENTER, 0f, 0f, z, r ->
                add(r, 0f, 0f, 0f, 0, 0, 0, -4f, -2f, z + 0.2f, 8f, 3f, 0.8f));
        // Adornos a la altura del final de la barba.
        Piece beads = glow(Bone.HEAD, Side.CENTER, 0f, 6.5f, z, r ->
                add(r, 0f, 0f, 0f, 0, 0, 0, -2.75f, 6.3f, z, 1.5f, 1.2f, 1.2f, 1.25f, 6.3f, z, 1.5f, 1.2f, 1.2f));
        Piece rings = piece(Bone.HEAD, Side.CENTER, 0f, 4.5f, z, r ->
                add(r, 0f, 0f, 0f, 0, 0, 0, -2.75f, 4.5f, z - 0.05f, 1.5f, 0.6f, 1.3f, 1.25f, 4.5f, z - 0.05f, 1.5f, 0.6f, 1.3f,
                        -2.75f, 5.6f, z - 0.05f, 1.5f, 0.6f, 1.3f, 1.25f, 5.6f, z - 0.05f, 1.5f, 0.6f, 1.3f));
        Piece soot = piece(Bone.HEAD, Side.CENTER, 0f, 3f, z, r ->
                add(r, 0f, 0f, 0f, 0, 0, 0, -3.2f, 3.2f, z - 0.1f, 2.9f, 1.4f, 1.2f, 0.3f, 3.2f, z - 0.1f, 2.9f, 1.4f, 1.2f));
        return new RaceEntry("dwarf")
                .slot(slot("beard", ColorSource.HAIR, v("braided", braided, sideburns), v("long", longB, sideburns),
                        v("forked", forked, sideburns), v("short", shortB), none()))
                .slot(slot("beard_deco", ColorSource.FIXED, none(), v("beads", beads), v("rings", rings), fx("soot", Fx.SOOT, soot)))
                .base("beard", "braided", 0x6B4A2B).base("beard_deco", NONE, IRON)
                .sub("deep", "beard_deco", "beads", 0x7FE7FF)
                .sub("smith", "beard_deco", "rings", IRON)
                .sub("demolisher", "beard", "forked", 0x6B4A2B).sub("demolisher", "beard_deco", "soot", 0x2A2622);
    }

    // ------------------------------------------------------------------ Elfo

    /** Oreja en punta: nace en el lateral de la cabeza y crece hacia fuera (−x), girada hacia atrás y arriba. */
    private static Piece ear(float back, float up, float len, float height) {
        float seg = len / 3f;
        return anim(piece(Bone.HEAD, Side.PAIR, -4f, -4f, 0.5f, r -> {
            var base = add(r, -4f, -4f, 0.5f, 0, back, up, -seg, -height / 2f, -0.5f, seg, height, 1);
            add(base, 0, 0, 0, 0, 0, 0, -2 * seg, -height / 3f, -0.5f, seg, height * 2f / 3f, 1);
            add(base, 0, 0, 0, 0, 0, 0, -3 * seg, -height / 6f, -0.5f, seg, height / 3f, 1);
        }), LookParts.Anim.EAR_TWITCH);
    }

    private static RaceEntry elf() {
        Piece hoop = piece(Bone.HEAD, Side.PAIR, -4.5f, -2.5f, 0.5f, r -> {
            add(r, -4.6f, -2.8f, 0.5f, 0, 0, 0, -0.3f, 0f, -0.6f, 0.6f, 0.4f, 1.2f, -0.3f, 1.4f, -0.6f, 0.6f, 0.4f, 1.2f);
            add(r, -4.6f, -2.8f, 0.5f, 0, 0, 0, -0.3f, 0f, -0.6f, 0.6f, 1.8f, 0.4f, -0.3f, 0f, 0.2f, 0.6f, 1.8f, 0.4f);
        });
        Piece runes = glow(Bone.HEAD, Side.PAIR, -4.2f, -4f, 0.5f, r ->
                add(r, -4.1f, -4f, 0.5f, 0, 0, 0, -0.2f, -1.5f, -1.5f, 0.4f, 0.6f, 0.6f, -0.2f, -0.3f, 0f, 0.4f, 0.6f, 0.6f,
                        -0.2f, 0.9f, 1.4f, 0.4f, 0.6f, 0.6f));
        Piece leaf = piece(Bone.HEAD, Side.RIGHT_ONLY, -4.5f, -5f, 1.5f, r ->
                add(r, -4.5f, -5f, 1.5f, -20, 30, 10, -0.25f, -0.5f, 0f, 0.5f, 1f, 3f, -0.25f, -1f, 0.5f, 0.5f, 2f, 2f));
        return new RaceEntry("elf")
                .slot(slot("ears", ColorSource.SKIN,
                        v("long", ear(35, 25, 6, 3)), v("swept", ear(55, 12, 7, 2)), v("drooping", ear(20, -15, 5, 3)),
                        v("short", ear(25, 20, 3.5f, 2.5f))))
                .slot(slot("ear_jewel", ColorSource.FIXED, none(), v("hoop", hoop), v("runes", runes), v("leaf", leaf)))
                .base("ears", "long", 0xE0B48C).base("ear_jewel", NONE, SILVER)
                .sub("dark", "ears", "swept", 0xE0B48C).sub("dark", "ear_jewel", "hoop", SILVER)
                .sub("arcane", "ear_jewel", "runes", 0xB070FF)
                .sub("sylvan", "ear_jewel", "leaf", 0x5DA130);
    }

    // ------------------------------------------------------------------ Goblin

    private static Piece goblinEar(float back, float up, float height, boolean notch) {
        return anim(piece(Bone.HEAD, Side.PAIR, -4f, -4f, 0.5f, r -> {
            var base = add(r, -4f, -4f, 0.5f, 0, back, up, -2f, -height / 2f, -0.5f, 2f, height, 1);
            if (notch) add(base, 0, 0, 0, 0, 0, 0, -5f, -height / 2.5f, -0.5f, 3f, height / 2.5f, 1);
            else add(base, 0, 0, 0, 0, 0, 0, -5f, -height / 2.5f, -0.5f, 3f, height * 0.8f, 1);
            add(base, 0, 0, 0, 0, 0, 0, -7f, -height / 5f, -0.5f, 2f, height * 0.4f, 1);
        }), LookParts.Anim.EAR_TWITCH);
    }

    private static RaceEntry goblin() {
        Piece longNose = piece(Bone.HEAD, Side.CENTER, 0f, -3.5f, -4f, r ->
                add(r, 0f, -3.5f, -4f, -10, 0, 0, -1f, -1f, -2.5f, 2f, 2f, 2.5f));
        Piece hooked = piece(Bone.HEAD, Side.CENTER, 0f, -3.5f, -4f, r -> {
            var n = add(r, 0f, -3.5f, -4f, 0, 0, 0, -1f, -1.5f, -2f, 2f, 2f, 2f);
            add(n, 0f, 0f, -2f, 0, 0, 0, -0.5f, -0.5f, -1f, 1f, 1.5f, 1f);
        });
        Piece earrings = piece(Bone.HEAD, Side.PAIR, -5f, -2.5f, 0.5f, r ->
                add(r, -5f, -2.5f, 0.5f, 0, 0, 0, -0.3f, 0f, -0.5f, 0.6f, 1.5f, 1f));
        Piece goggles = piece(Bone.HEAD, Side.CENTER, 0f, -7f, -4.5f, r -> {
            add(r, 0f, 0f, 0f, 0, 0, 0, -3.5f, -7.5f, -4.8f, 3f, 2f, 1f, 0.5f, -7.5f, -4.8f, 3f, 2f, 1f);
            add(r, 0f, 0f, 0f, 0, 0, 0, -4.4f, -7f, -4.4f, 8.8f, 0.8f, 8.8f);
        });
        return new RaceEntry("goblin")
                .slot(slot("goblin_ears", ColorSource.SKIN, v("wide", goblinEar(15, 5, 5, false)),
                        v("bat", goblinEar(10, 40, 6, false)), v("droopy", goblinEar(20, -25, 5, false)),
                        v("bitten", goblinEar(15, 5, 5, true))))
                .slot(slot("nose", ColorSource.SKIN, v("long", longNose), v("hooked", hooked), none()))
                .slot(slot("gear", ColorSource.FIXED, none(), v("earrings", earrings), v("goggles", goggles)))
                .base("goblin_ears", "wide", 0x7FA046).base("nose", "long", 0x7FA046).base("gear", NONE, GOLD)
                .sub("wolf_rider", "goblin_ears", "bitten", 0x7FA046)
                .sub("thief", "nose", "hooked", 0x7FA046).sub("thief", "gear", "earrings", GOLD)
                .sub("trapper", "goblin_ears", "bat", 0x7FA046).sub("trapper", "gear", "goggles", 0xB08850);
    }

    // ------------------------------------------------------------------ Tritón

    private static RaceEntry triton() {
        Piece fan = piece(Bone.HEAD, Side.PAIR, -4f, -4f, 0f, r -> {
            var f = add(r, -4.2f, -4f, -0.5f, 0, -30, -10, -0.25f, -2.5f, 0f, 0.5f, 5f, 3f);
            add(f, 0, 0, 3f, 0, 0, 0, -0.25f, -1.5f, 0f, 0.5f, 3f, 1.5f);
        });
        Piece spiky = piece(Bone.HEAD, Side.PAIR, -4f, -4f, 0f, r -> {
            add(r, -4.2f, -4.5f, 0f, 20, -35, -15, -0.25f, -0.25f, 0f, 0.5f, 0.5f, 4f);
            add(r, -4.2f, -3.5f, 0f, -5, -35, -10, -0.25f, -0.25f, 0f, 0.5f, 0.5f, 4.5f);
            add(r, -4.2f, -2.5f, 0f, -25, -35, -5, -0.25f, -0.25f, 0f, 0.5f, 0.5f, 3.5f);
            add(r, -4.2f, -3.5f, 0f, -5, -35, -10, -0.2f, -1.5f, 0f, 0.4f, 3f, 3.5f);
        });
        Piece crest = piece(Bone.HEAD, Side.CENTER, 0f, -8f, 0f, r -> {
            add(r, 0f, -8f, 0f, 0, 0, 0, -0.25f, -3f, -2f, 0.5f, 3f, 7f);
            add(r, 0f, -8f, 0f, 0, 0, 0, -0.25f, -2f, 5f, 0.5f, 2f, 2f);
        });
        Piece armFin = piece(Bone.R_FOREARM, Side.PAIR, -3f, 6f, 0f, r ->
                add(r, -3f, 5f, 0f, 0, 0, 15, -2.5f, 0f, -0.25f, 2.5f, 5f, 0.5f));
        Piece longFin = piece(Bone.R_FOREARM, Side.PAIR, -3f, 6f, 0f, r -> {
            var f = add(r, -3f, 4f, 0.5f, 25, 0, 20, -3.5f, 0f, -0.25f, 3.5f, 7f, 0.5f);
            add(f, 0, 7f, 0, 0, 0, 0, -2f, 0f, -0.25f, 2f, 2f, 0.5f);
        });
        Piece frills = piece(Bone.R_FOREARM, Side.PAIR, -3f, 6f, 0f, r -> {
            for (int i = 0; i < 3; i++) add(r, -3f, 4.5f + i * 1.8f, 0f, 0, 0, 25, -2f, 0f, -0.25f, 2f, 1.4f, 0.5f);
        });
        Piece spotsHead = glow(Bone.HEAD, Side.PAIR, -4f, -3f, -2f, r ->
                add(r, -4.05f, -3f, -2f, 0, 0, 0, -0.2f, 0f, 0f, 0.4f, 0.5f, 0.5f, -0.2f, 1f, 1f, 0.4f, 0.5f, 0.5f,
                        -0.2f, -0.6f, 1.6f, 0.4f, 0.5f, 0.5f));
        Piece spotsArm = glow(Bone.R_FOREARM, Side.PAIR, -3f, 6f, 0f, r ->
                add(r, -3.05f, 6f, 0f, 0, 0, 0, -0.2f, 0f, -1f, 0.4f, 0.5f, 0.5f, -0.2f, 1.5f, 0.5f, 0.4f, 0.5f, 0.5f,
                        -0.2f, 3f, -0.5f, 0.4f, 0.5f, 0.5f));
        Piece stripes = glow(Bone.HEAD, Side.PAIR, -4f, -3f, -1f, r ->
                add(r, -4.05f, -3.5f, -2.5f, 0, 0, 0, -0.2f, 0f, 0f, 0.4f, 0.4f, 4f, -0.2f, 1.2f, 0.5f, 0.4f, 0.4f, 3f));
        Piece stripesArm = glow(Bone.R_FOREARM, Side.PAIR, -3f, 6f, 0f, r ->
                add(r, -3.05f, 5f, -0.2f, 0, 0, 0, -0.2f, 0f, 0f, 0.4f, 5f, 0.4f));
        Piece freckles = glow(Bone.HEAD, Side.PAIR, -2f, -3f, -4f, r ->
                add(r, 0, 0, 0, 0, 0, 0, -3.2f, -3.3f, -4.1f, 0.35f, 0.35f, 0.3f, -2.4f, -2.8f, -4.1f, 0.35f, 0.35f, 0.3f,
                        -3f, -2.4f, -4.1f, 0.35f, 0.35f, 0.3f, -1.8f, -3.5f, -4.1f, 0.35f, 0.35f, 0.3f));
        // Las aletas ondean un poco.
        fan = anim(fan, LookParts.Anim.FIN_FLUTTER);
        spiky = anim(spiky, LookParts.Anim.FIN_FLUTTER);
        crest = anim(crest, LookParts.Anim.FIN_FLUTTER);
        armFin = anim(armFin, LookParts.Anim.FIN_FLUTTER);
        longFin = anim(longFin, LookParts.Anim.FIN_FLUTTER);
        frills = anim(frills, LookParts.Anim.FIN_FLUTTER);
        return new RaceEntry("triton")
                .slot(slot("head_fins", ColorSource.FIXED, v("fan", fan), v("spiky", spiky), v("crest", crest), none()))
                .slot(slot("arm_fins", ColorSource.FIXED, v("fins", armFin), v("long", longFin), v("frills", frills), none()))
                .slot(slot("spots", ColorSource.FIXED, none(), v("spots", spotsHead, spotsArm), v("stripes", stripes, stripesArm),
                        v("freckles", freckles)))
                .base("head_fins", "fan", 0x3A7BD5).base("arm_fins", "fins", 0x3A7BD5).base("spots", NONE, 0x6FF7FF)
                .sub("shaper", "head_fins", "spiky", 0x2EC4B6).sub("shaper", "arm_fins", "fins", 0x2EC4B6)
                .sub("abyssal", "head_fins", "fan", 0x4B2A7A).sub("abyssal", "arm_fins", "fins", 0x4B2A7A)
                .sub("abyssal", "spots", "spots", 0x6FF7FF);
    }

    // ------------------------------------------------------------------ Infernal

    private static RaceEntry infernal() {
        // Cuernos desde lo alto de la frente (x ±2,5, y −8): cadenas de segmentos que crecen hacia arriba.
        Piece ram = piece(Bone.HEAD, Side.PAIR, -2.5f, -8f, -1f, r ->
                chain(add(r, -2.5f, -7.5f, -1f, -20, 0, -55, -1f, -1.5f, -1f, 2f, 1.5f, 2f), 5, 1.6f, 1.8f, 0.8f, true, -45, 0, 0));
        Piece straight = piece(Bone.HEAD, Side.PAIR, -2.5f, -8f, -1f, r ->
                chain(add(r, -2.5f, -7.5f, -1.5f, 10, 0, -12, -0.75f, -1f, -0.75f, 1.5f, 1f, 1.5f), 3, 2f, 1.4f, 0.6f, true, -5, 0, 3));
        Piece swept = piece(Bone.HEAD, Side.PAIR, -2.5f, -8f, -1f, r ->
                chain(add(r, -2.5f, -7.5f, -1f, -60, 0, -15, -0.75f, -1f, -0.75f, 1.5f, 1f, 1.5f), 3, 2.5f, 1.4f, 0.6f, true, 15, 0, 0));
        Piece small = piece(Bone.HEAD, Side.PAIR, -2.5f, -8f, -1f, r ->
                chain(add(r, -2.5f, -7.5f, -1f, -10, 0, -15, -0.75f, -1f, -0.75f, 1.5f, 1f, 1.5f), 1, 1.5f, 0.8f, 0.8f, true, 0, 0, 0));
        // Cola fina con punta de flecha: nace en los riñones (y 11, espalda en z 2) y cae hacia atrás.
        Piece spade = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 11f, 2f, r -> {
            var end = chain(add(r, 0f, 11f, 2f, -35, 0, 0, -0.5f, -0.5f, 0f, 1f, 1f, 1f), 5, 2.2f, 1f, 0.8f, false, 14, 0, 0);
            add(end, 0, 0, 2.2f, 0, 0, 0, -1.5f, -0.4f, 0f, 3f, 0.8f, 1.2f, -1f, -0.4f, 1.2f, 2f, 0.8f, 0.8f, -0.5f, -0.4f, 2f, 1f, 0.8f, 0.6f);
        }), LookParts.Anim.TAIL_SWAY);
        Piece whip = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 11f, 2f, r ->
                chain(add(r, 0f, 11f, 2f, -50, 0, 0, -0.4f, -0.4f, 0f, 0.8f, 0.8f, 1f), 8, 2f, 0.8f, 0.5f, false, 11, 0, 0)),
                LookParts.Anim.TAIL_SWAY);
        Piece forkedTail = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 11f, 2f, r -> {
            var end = chain(add(r, 0f, 11f, 2f, -35, 0, 0, -0.5f, -0.5f, 0f, 1f, 1f, 1f), 5, 2.2f, 1f, 0.8f, false, 14, 0, 0);
            add(end, 0, 0, 2.2f, 0, -30, 0, -0.3f, -0.3f, 0f, 0.6f, 0.6f, 2f);
            add(end, 0, 0, 2.2f, 0, 30, 0, -0.3f, -0.3f, 0f, 0.6f, 0.6f, 2f);
        }), LookParts.Anim.TAIL_SWAY);
        Piece curledTail = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 11f, 2f, r -> {
            var end = chain(add(r, 0f, 11f, 2f, -20, 0, 0, -0.5f, -0.5f, 0f, 1f, 1f, 1f), 7, 1.8f, 1f, 0.7f, false, 32, 0, 0);
            add(end, 0, 0, 1.8f, 0, 0, 0, -0.8f, -0.4f, 0f, 1.6f, 0.8f, 1.2f);
        }), LookParts.Anim.TAIL_SWAY);
        Piece embers = glow(Bone.HEAD, Side.PAIR, -2.5f, -8f, -1f, r ->
                add(r, -2.5f, -8f, -1f, 0, 0, 0, -1.2f, -0.4f, -1.2f, 0.5f, 0.5f, 0.5f, 0.7f, -0.6f, -0.2f, 0.5f, 0.5f, 0.5f,
                        -0.3f, -0.4f, 0.8f, 0.5f, 0.5f, 0.5f));
        return new RaceEntry("infernal")
                .slot(slot("horns", ColorSource.FIXED, v("ram", ram), v("straight", straight), v("swept", swept), v("small", small), none()))
                .slot(slot("tail", ColorSource.FIXED, v("spade", spade), v("whip", whip), v("forked", forkedTail), v("curled", curledTail), none()))
                .slot(slot("infernal_fx", ColorSource.FIXED, none(), v("embers", embers), fx("flame", Fx.FLAME_TAIL)))
                .base("horns", "ram", 0x2E2424).base("tail", "spade", 0x7A1E1E).base("infernal_fx", NONE, 0xFF7A1A)
                .sub("smelter", "horns", "swept", 0x2E2424).sub("smelter", "infernal_fx", "embers", 0xFF7A1A)
                .sub("pyromaniac", "horns", "straight", 0x2E2424).sub("pyromaniac", "infernal_fx", "flame", 0xFF7A1A);
    }

    // ------------------------------------------------------------------ No-muerto

    private static RaceEntry undead() {
        Piece fangs = piece(Bone.HEAD, Side.PAIR, -1.25f, -2.25f, -4f, r ->
                add(r, -1.25f, -2.25f, -4.1f, 0, 0, 0, -0.25f, 0f, -0.5f, 0.5f, 1.25f, 0.5f));
        Piece longFangs = piece(Bone.HEAD, Side.PAIR, -1.25f, -2.25f, -4f, r ->
                add(r, -1.25f, -2.25f, -4.1f, 0, 0, 0, -0.3f, 0f, -0.5f, 0.6f, 2f, 0.5f));
        // Costillas sobre el pecho (cuerpo: x −4..4, y 0..12, delante en z −2); se ocultan con peto.
        Piece ribs = underChest(piece(Bone.BODY_UPPER, Side.CENTER, 0f, 5f, -2f, r -> {
            add(r, 0f, 0f, 0f, 0, 0, 0, -0.5f, 2f, -2.6f, 1f, 7f, 0.6f);
            for (int i = 0; i < 4; i++) {
                float y = 3f + i * 1.6f;
                add(r, 0f, 0f, 0f, 0, 0, 0, -3.6f, y, -2.5f, 3f, 0.6f, 0.6f, 0.6f, y, -2.5f, 3f, 0.6f, 0.6f);
            }
        }));
        Piece spine = piece(Bone.BODY_UPPER, Side.CENTER, 0f, 5f, 2f, r -> {
            for (int i = 0; i < 5; i++) add(r, 0f, 0f, 0f, 0, 0, 0, -0.75f, 1f + i * 2.2f, 2f, 1.5f, 1.2f, 0.8f);
        });
        Piece shoulderBones = piece(Bone.R_ARM, Side.PAIR, -2f, -2f, 0f, r -> {
            add(r, -2f, -2f, 0f, 0, 0, -25, -0.5f, -2.5f, -0.5f, 1f, 2.5f, 1f);
            add(r, -2f, -2f, 1f, -20, 0, -10, -0.4f, -1.8f, -0.4f, 0.8f, 1.8f, 0.8f);
        });
        return new RaceEntry("undead")
                .slot(slot("fangs", ColorSource.FIXED, none(), v("fangs", fangs), v("long", longFangs)))
                .slot(slot("bones", ColorSource.FIXED, none(), v("ribs", ribs), v("spine", spine), v("shoulders", shoulderBones)))
                .slot(slot("aura", ColorSource.FIXED, none(), fx("mist", Fx.MIST), fx("wisps", Fx.WISPS)))
                .base("fangs", NONE, 0xF2F0E6).base("bones", NONE, 0xE6E1CF).base("aura", NONE, 0xB0B8C0)
                .sub("vampire", "fangs", "fangs", 0xF2F0E6)
                .sub("skeleton", "bones", "ribs", 0xE6E1CF)
                .sub("specter", "aura", "mist", 0xB0B8C0);
    }

    // ------------------------------------------------------------------ Slime

    private static RaceEntry slime() {
        float g = 1.2f; // más que la armadura (1,0): la gelatina la envuelve
        Piece head = shell(Bone.HEAD, Side.CENTER, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -4f, -8f, -4f, 8f, 8f, 8f));
        Piece chest = shell(Bone.BODY_UPPER, Side.CENTER, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -4f, 0f, -2f, 8f, 6f, 4f));
        Piece belly = shell(Bone.BODY_LOWER, Side.CENTER, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -4f, 6f, -2f, 8f, 6f, 4f));
        Piece arm = shell(Bone.R_ARM, Side.PAIR, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -3f, -2f, -2f, 4f, 6f, 4f));
        Piece forearm = shell(Bone.R_FOREARM, Side.PAIR, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -3f, 4f, -2f, 4f, 6f, 4f));
        Piece thigh = shell(Bone.R_LEG, Side.PAIR, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -2f, 0f, -2f, 4f, 6f, 4f));
        Piece shin = shell(Bone.R_SHIN, Side.PAIR, r -> addInflated(r, g, 0, 0, 0, 0, 0, 0, -2f, 6f, -2f, 4f, 6f, 4f));
        Piece drips = shell(Bone.HEAD, Side.CENTER, r -> {
            addInflated(r, 0.3f, 0, 0, 0, 0, 0, 0, -4.5f, -8.5f, -4.5f, 9f, 2f, 9f);
            add(r, 0, 0, 0, 0, 0, 0, -3.5f, -6.5f, -4.6f, 1.2f, 2.5f, 0.8f, 1.5f, -6.5f, -4.6f, 1f, 1.5f, 0.8f,
                    -4.6f, -6.5f, 1f, 0.8f, 3f, 1.2f, 3.8f, -6.5f, -2f, 0.8f, 2f, 1.2f);
        });
        Piece shoulderDrips = shell(Bone.R_ARM, Side.PAIR, r ->
                add(r, 0, 0, 0, 0, 0, 0, -3.3f, -2.3f, -2.3f, 4.6f, 1.2f, 4.6f, -3.4f, -1.2f, -1f, 0.8f, 2f, 1f));
        // La gelatina tiembla.
        head = anim(head, LookParts.Anim.JELLY);
        chest = anim(chest, LookParts.Anim.JELLY);
        belly = anim(belly, LookParts.Anim.JELLY);
        arm = anim(arm, LookParts.Anim.JELLY);
        forearm = anim(forearm, LookParts.Anim.JELLY);
        thigh = anim(thigh, LookParts.Anim.JELLY);
        shin = anim(shin, LookParts.Anim.JELLY);
        drips = anim(drips, LookParts.Anim.JELLY);
        shoulderDrips = anim(shoulderDrips, LookParts.Anim.JELLY);
        return new RaceEntry("slime")
                .slot(slot("shell", ColorSource.FIXED, v("full", head, chest, belly, arm, forearm, thigh, shin),
                        v("upper", head, chest, belly, arm, forearm), v("head", head), v("drips", drips, shoulderDrips)))
                .base("shell", "full", 0x6CC24A)
                .sub("spring", "shell", "full", 0xF06292)
                .sub("mitotic", "shell", "full", 0x4FC3F7)
                .sub("viscous", "shell", "full", 0xFFB300);
    }

    // ------------------------------------------------------------------ Coloso

    private static RaceEntry colossus() {
        // Hombreras sobre el brazo (brazo: x −3..1, y −2..10 desde el hombro).
        Piece rock = piece(Bone.R_ARM, Side.PAIR, -1f, -2f, 0f, r -> {
            add(r, 0, 0, 0, 0, 0, 0, -4f, -3.5f, -2.5f, 5f, 2.5f, 5f, -3.5f, -4.5f, -1.5f, 3f, 1f, 3f);
            add(r, 0, 0, 0, 0, 0, 0, -4.2f, -1f, -2.2f, 1.2f, 2f, 4.4f);
        });
        Piece slab = piece(Bone.R_ARM, Side.PAIR, -1f, -2f, 0f, r ->
                add(r, -1f, -3f, 0f, 0, 0, -10, -3.5f, -1f, -3f, 6f, 1.5f, 6f));
        Piece boulder = piece(Bone.R_ARM, Side.PAIR, -1f, -2f, 0f, r -> {
            add(r, 0, 0, 0, 0, 0, 0, -4.5f, -4f, -3f, 6f, 3f, 6f, -4f, -5f, -2f, 4.5f, 1f, 4f);
            add(r, 0, 0, 0, 0, 0, 0, -5f, -2f, -2.5f, 1.5f, 3f, 5f);
        });
        Piece moss = piece(Bone.R_ARM, Side.PAIR, -1f, -3f, 0f, r ->
                add(r, 0, 0, 0, 0, 0, 0, -3.8f, -3.8f, -2.3f, 4.5f, 0.5f, 4.5f, -4.3f, -2.5f, -1.8f, 0.5f, 1.5f, 3f));
        Piece roots = piece(Bone.R_ARM, Side.PAIR, -3.8f, -1f, 0f, r ->
                add(r, 0, 0, 0, 0, 0, 0, -4.3f, -1f, -1.8f, 0.5f, 4f, 0.5f, -4.3f, -1f, 0.2f, 0.5f, 2.5f, 0.5f,
                        -4.3f, -1f, 1.5f, 0.5f, 3.5f, 0.5f));
        Piece crystals = glow(Bone.R_ARM, Side.PAIR, -1.5f, -4f, 0f, r -> {
            add(r, -2.5f, -3.8f, -1f, 0, 45, -15, -0.6f, -2f, -0.6f, 1.2f, 2f, 1.2f);
            add(r, -0.5f, -3.8f, 1f, 20, 45, 10, -0.5f, -1.5f, -0.5f, 1f, 1.5f, 1f);
            add(r, -1f, -3.8f, -1.8f, -20, 45, 0, -0.4f, -1.2f, -0.4f, 0.8f, 1.2f, 0.8f);
        });
        return new RaceEntry("colossus")
                .slot(slot("shoulders", ColorSource.FIXED, v("rock", rock), v("slab", slab), v("boulder", boulder), none()))
                .slot(slot("growth", ColorSource.FIXED, none(), v("moss", moss), v("roots", roots), v("crystals", crystals)))
                .base("shoulders", "rock", 0x7F7F7A).base("growth", NONE, 0x4F7A2C)
                .sub("porter", "growth", "moss", 0x4F7A2C)
                .sub("titan", "shoulders", "slab", 0x6E6A66).sub("titan", "growth", "crystals", 0x9EE8FF);
    }

    // ------------------------------------------------------------------ Dracónido

    private static RaceEntry draconid() {
        Piece swept = piece(Bone.HEAD, Side.PAIR, -2.5f, -7.5f, 0f, r -> {
            chain(add(r, -2.5f, -7.5f, 0f, -70, 0, -12, -0.8f, -1f, -0.8f, 1.6f, 1f, 1.6f), 3, 2.5f, 1.4f, 0.6f, true, 12, 0, 0);
            chain(add(r, -3.8f, -6f, 1.5f, -80, 0, -25, -0.5f, -0.5f, -0.5f, 1f, 0.5f, 1f), 2, 1.8f, 0.9f, 0.5f, true, 10, 0, 0);
        });
        Piece twin = piece(Bone.HEAD, Side.PAIR, -2.5f, -7.5f, 0f, r ->
                chain(add(r, -2.5f, -7.5f, 0f, -80, 0, -8, -0.75f, -1f, -0.75f, 1.5f, 1f, 1.5f), 2, 3.5f, 1.4f, 0.8f, true, 0, 0, 0));
        Piece crown = piece(Bone.HEAD, Side.PAIR, -3f, -7.5f, 2f, r -> {
            add(r, -3.5f, -7.8f, 3f, -50, 0, -20, -0.5f, -2f, -0.5f, 1f, 2f, 1f);
            add(r, -1.5f, -7.8f, 3.5f, -60, 0, -8, -0.5f, -2.5f, -0.5f, 1f, 2.5f, 1f);
            add(r, -3.8f, -6f, 3.5f, -40, 0, -35, -0.4f, -1.5f, -0.4f, 0.8f, 1.5f, 0.8f);
        });
        Piece tail = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 10f, 2f, r ->
                chain(add(r, 0f, 10f, 2f, -40, 0, 0, -1.5f, -1.5f, 0f, 3f, 3f, 1f), 5, 2.6f, 2.8f, 0.8f, false, 12, 0, 0)),
                LookParts.Anim.TAIL_SWAY);
        Piece spiked = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 10f, 2f, r -> {
            var seg = add(r, 0f, 10f, 2f, -40, 0, 0, -1.5f, -1.5f, 0f, 3f, 3f, 1f);
            for (int i = 0; i < 5; i++) {
                float t = 2.8f - i * 0.45f;
                seg = add(seg, 0, 0, i == 0 ? 0 : 2.6f, i == 0 ? 0 : 12, 0, 0, -t / 2, -t / 2, 0f, t, t, 2.6f);
                add(seg, 0, -t / 2, 1f, -30, 0, 0, -0.4f, -1.4f, -0.4f, 0.8f, 1.4f, 0.8f);
            }
        }), LookParts.Anim.TAIL_SWAY);
        Piece shortTail = anim(piece(Bone.BODY_LOWER, Side.CENTER, 0f, 10f, 2f, r ->
                chain(add(r, 0f, 10f, 2f, -45, 0, 0, -1.5f, -1.5f, 0f, 3f, 3f, 1f), 3, 2.2f, 2.6f, 1f, false, 15, 0, 0)),
                LookParts.Anim.TAIL_SWAY);
        Piece cheeks = piece(Bone.HEAD, Side.PAIR, -4f, -2.5f, -1f, r ->
                add(r, -4.05f, -2.5f, -1f, 0, 0, 0, -0.3f, -1f, -1.5f, 0.5f, 1f, 1f, -0.3f, 0f, -0.5f, 0.5f, 1f, 1f,
                        -0.3f, -1f, 0.5f, 0.5f, 1f, 1f));
        Piece forearm = piece(Bone.R_FOREARM, Side.PAIR, -3f, 6f, 0f, r ->
                add(r, -3.05f, 6f, 0f, 0, 0, 0, -0.4f, 0f, -1.5f, 0.6f, 1.2f, 1.2f, -0.4f, 1.3f, -0.6f, 0.6f, 1.2f, 1.2f,
                        -0.4f, 2.6f, 0.3f, 0.6f, 1.2f, 1.2f, -0.4f, 0.6f, 0.6f, 0.6f, 1.2f, 1.2f));
        RaceEntry e = new RaceEntry("draconid")
                .slot(slot("dragon_horns", ColorSource.FIXED, v("swept", swept), v("twin", twin), v("crown", crown), none()))
                .slot(slot("dragon_tail", ColorSource.FIXED, v("thick", tail), v("spiked", spiked), v("short", shortTail), none()))
                .slot(slot("scales", ColorSource.FIXED, v("cheeks_arms", cheeks, forearm), v("arms", forearm), v("cheeks", cheeks), none()));
        e.base("dragon_horns", "swept", 0xC0392B).base("dragon_tail", "thick", 0xC0392B).base("scales", "cheeks_arms", 0xC0392B);
        int[] colors = {0xC0392B, 0x9AD0EC, 0xF1C40F, 0x4CAF50, 0xB2D235, 0x1F4E8C};
        String[] subs = {"fire", "ice", "lightning", "poison", "acid", "water"};
        for (int i = 0; i < subs.length; i++) {
            e.sub(subs[i], "dragon_horns", "swept", colors[i]).sub(subs[i], "dragon_tail", "thick", colors[i])
                    .sub(subs[i], "scales", "cheeks_arms", colors[i]);
        }
        return e;
    }

    // ------------------------------------------------------------------ Centauro

    private static RaceEntry centaur() {
        // Alas plegadas en el lomo del caballo (tronco: x −5..5, y −8..2, z −17..5 desde su pivote).
        Piece wings = piece(Bone.HORSE, Side.PAIR, -5f, -8f, -8f, r -> {
            var w = add(r, -5f, -8f, -13f, 0, 0, -20, -0.6f, -0.5f, 0f, 1.2f, 4.5f, 13f);
            add(w, 0, 0, 0, 0, 0, 0, -0.5f, 3.5f, 2f, 1f, 3f, 11f, -0.4f, 6f, 5f, 0.8f, 2f, 7f);
        });
        Piece halfOpen = piece(Bone.HORSE, Side.PAIR, -5f, -8f, -8f, r -> {
            var w = add(r, -5f, -8f, -13f, 0, 0, 55, -0.6f, -0.5f, 0f, 1.2f, 5f, 13f);
            add(w, 0, 0, 0, 0, 0, 0, -0.5f, 4.5f, 2f, 1f, 3f, 11f, -0.4f, 7f, 5f, 0.8f, 3f, 7f);
        });
        Piece smallWings = piece(Bone.HORSE, Side.PAIR, -5f, -8f, -8f, r ->
                add(add(r, -5f, -8f, -11f, 0, 0, -15, -0.5f, -0.5f, 0f, 1f, 3f, 8f), 0, 0, 0, 0, 0, 0, -0.4f, 2.5f, 1.5f, 0.8f, 2f, 6f));
        Piece shortHorn = piece(Bone.HEAD, Side.CENTER, 0f, -7f, -4f, r ->
                chain(add(r, 0f, -7f, -3.5f, 40, 0, 0, -0.9f, -1f, -0.9f, 1.8f, 1f, 1.8f), 2, 1.5f, 1.4f, 0.6f, true, 0, 0, 0));
        Piece curvedHorn = piece(Bone.HEAD, Side.CENTER, 0f, -7f, -4f, r ->
                chain(add(r, 0f, -7f, -3.5f, 20, 0, 0, -1f, -1f, -1f, 2f, 1f, 2f), 4, 1.7f, 1.6f, 0.5f, true, -14, 0, 0));
        Piece ponytail = anim(piece(Bone.HEAD, Side.CENTER, 0f, -6f, 4f, r -> {
            var b = add(r, 0f, -6.5f, 4.2f, 40, 0, 0, -1.5f, 0f, -1f, 3f, 3f, 2f);
            add(add(b, 0f, 3f, 0f, -30, 0, 0, -1.2f, 0f, -0.8f, 2.4f, 4f, 1.6f), 0f, 4f, 0f, -10, 0, 0, -0.8f, 0f, -0.6f, 1.6f, 3f, 1.2f);
        }), LookParts.Anim.HAIR_SWAY);
        Piece longMane = piece(Bone.HEAD, Side.CENTER, 0f, -4f, 4f, r ->
                add(r, 0, 0, 0, 0, 0, 0, -4.2f, -8.2f, 3.8f, 8.4f, 11f, 0.8f, -3.5f, 2.8f, 3.8f, 7f, 2f, 0.8f));
        Piece horn = piece(Bone.HEAD, Side.CENTER, 0f, -7f, -4f, r ->
                chain(add(r, 0f, -7f, -3.5f, 35, 0, 0, -1f, -1f, -1f, 2f, 1f, 2f), 4, 1.6f, 1.6f, 0.5f, true, 4, 0, 0));
        Piece braid = piece(Bone.HEAD, Side.CENTER, 0f, -6f, 4f, r -> {
            var b = add(r, 0f, -6f, 4.3f, 15, 0, 0, -1f, 0f, -0.8f, 2f, 2.5f, 1.6f);
            var c = add(b, 0f, 2.5f, 0f, -10, 0, 0, -0.9f, 0f, -0.7f, 1.8f, 2.5f, 1.4f);
            var d = add(c, 0f, 2.5f, 0f, -5, 0, 0, -0.8f, 0f, -0.6f, 1.6f, 2.5f, 1.2f);
            add(d, 0f, 2.5f, 0f, 0, 0, 0, -0.6f, 0f, -0.5f, 1.2f, 2f, 1f);
        });
        // El pelo se balancea al andar.
        longMane = anim(longMane, LookParts.Anim.HAIR_SWAY);
        braid = anim(braid, LookParts.Anim.HAIR_SWAY);
        return new RaceEntry("centaur")
                .slot(slot("wings", ColorSource.FIXED, none(), v("folded", wings), v("half_open", halfOpen), v("small", smallWings)))
                .slot(slot("horn", ColorSource.FIXED, none(), v("spiral", horn), v("short", shortHorn), v("curved", curvedHorn)))
                .slot(slot("mane", ColorSource.HAIR, none(), v("braid", braid), v("ponytail", ponytail), v("long", longMane)))
                .base("wings", NONE, 0xF2F2F2).base("horn", NONE, 0xF4E9D8).base("mane", NONE, 0x5A3A22)
                .sub("pegasus", "wings", "folded", 0xF2F2F2)
                .sub("unicorn", "horn", "spiral", 0xF4E9D8)
                .sub("warrior", "mane", "braid", 0x5A3A22);
    }

    // ------------------------------------------------------------------ Aasimar

    /**
     * Ala abierta desde los omóplatos (espalda: z 2): un brazo que sube hacia fuera y plumas colgando de él, con las
     * primarias largas en la punta. {@code glow}: de luz (brillan en la oscuridad).
     */
    private static Piece wing(float size, boolean glow) {
        java.util.function.Consumer<net.minecraft.client.model.geom.builders.PartDefinition> build = r -> {
            var arm = add(r, -1.5f, 3f, 2.5f, 0, 25, 25, -10f * size, -1f, -0.5f, 10f * size, 1.5f, 1f);
            add(arm, 0, 0, 0, 0, 0, 0, -10f * size, 0.5f, -0.25f, 10f * size, 4f * size, 0.5f,
                    -8f * size, 0.5f + 4f * size, -0.25f, 7f * size, 3f * size, 0.5f);
            add(arm, 0, 0, 0, 0, 0, 0, -13f * size, -1.5f, -0.25f, 3.5f * size, 9f * size, 0.5f);
        };
        Piece p = glow ? glow(Bone.BODY_UPPER, Side.PAIR, -1.5f, 3f, 2.5f, build) : piece(Bone.BODY_UPPER, Side.PAIR, -1.5f, 3f, 2.5f, build);
        return anim(p, LookParts.Anim.FLAP);
    }

    private static RaceEntry aasimar() {
        // Halo flotando sobre la cabeza (y −10,5), con un leve vaivén. Las alas son de la Transformación (otro sistema).
        float y = -10.5f;
        Piece ring = anim(glow(Bone.HEAD, Side.CENTER, 0f, y, 0f, r ->
                add(r, 0, 0, 0, 0, 0, 0, -3f, y, -3.5f, 6f, 0.5f, 0.5f, -3f, y, 3f, 6f, 0.5f, 0.5f,
                        -3.5f, y, -3f, 0.5f, 0.5f, 6f, 3f, y, -3f, 0.5f, 0.5f, 6f)), LookParts.Anim.BOB);
        Piece broken = anim(glow(Bone.HEAD, Side.CENTER, 0f, y, 0f, r -> {
            add(r, 0, 0, 0, 0, 0, 0, -3f, y, -3.5f, 4f, 0.5f, 0.5f, -3f, y, 3f, 6f, 0.5f, 0.5f, -3.5f, y, -3f, 0.5f, 0.5f, 6f);
            add(r, 3.2f, y + 0.5f, -1f, 0, 0, 25, 0f, 0f, -2f, 0.5f, 0.5f, 3.5f);
        }), LookParts.Anim.BOB);
        Piece rays = anim(glow(Bone.HEAD, Side.CENTER, 0f, y, 0f, r -> {
            add(r, 0, 0, 0, 0, 0, 0, -3f, y, -3.5f, 6f, 0.5f, 0.5f, -3f, y, 3f, 6f, 0.5f, 0.5f,
                    -3.5f, y, -3f, 0.5f, 0.5f, 6f, 3f, y, -3f, 0.5f, 0.5f, 6f);
            add(r, 0, 0, 0, 0, 0, 0, -0.25f, y - 1.5f, -3.5f, 0.5f, 1.5f, 0.5f, -2.75f, y - 1f, -3.5f, 0.5f, 1f, 0.5f,
                    2.25f, y - 1f, -3.5f, 0.5f, 1f, 0.5f);
        }), LookParts.Anim.BOB);
        Piece feathered = wing(1f, false);
        Piece lightWings = wing(1f, true);
        Piece smallWings = wing(0.6f, false);
        Piece tattered = anim(piece(Bone.BODY_UPPER, Side.PAIR, -1.5f, 3f, 2.5f, r -> {
            var arm = add(r, -1.5f, 3f, 2.5f, 0, 25, 25, -10f, -1f, -0.5f, 10f, 1.5f, 1f);
            add(arm, 0, 0, 0, 0, 0, 0, -10f, 0.5f, -0.25f, 2.5f, 6f, 0.5f, -7f, 0.5f, -0.25f, 2f, 4f, 0.5f,
                    -4.5f, 0.5f, -0.25f, 2f, 5f, 0.5f, -2f, 0.5f, -0.25f, 1.5f, 3f, 0.5f);
            add(arm, 0, 0, 0, 0, 0, 0, -13f, -1.5f, -0.25f, 3f, 8f, 0.5f);
        }), LookParts.Anim.FLAP);
        return new RaceEntry("aasimar")
                .slot(slot("halo", ColorSource.FIXED, v("ring", ring), v("broken", broken), v("rays", rays), none()))
                .slot(transformSlot("celestial_wings", ColorSource.FIXED, v("feathered", feathered), v("light", lightWings),
                        v("small", smallWings), v("tattered", tattered), none()))
                .base("celestial_wings", "light", 0xFFF2C8)
                .sub("fallen", "celestial_wings", "feathered", 0x1E1A22)
                .sub("scourge", "celestial_wings", "light", 0xFF8A3A)
                .sub("judge", "celestial_wings", "light", 0xFFE9A8)
                .base("halo", "ring", 0xFFE7A0)
                .sub("fallen", "halo", "broken", 0x6B5B95)
                .sub("scourge", "halo", "ring", 0xFF6A2A)
                .sub("judge", "halo", "rays", 0xFFD86B);
    }
}
