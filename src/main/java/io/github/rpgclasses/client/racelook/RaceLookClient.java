package io.github.rpgclasses.client.racelook;

import io.github.rpgclasses.client.racelook.LookParts.ColorSource;
import io.github.rpgclasses.client.racelook.LookParts.Fx;
import io.github.rpgclasses.client.racelook.LookParts.Piece;
import io.github.rpgclasses.client.racelook.LookParts.SlotDef;
import io.github.rpgclasses.client.racelook.LookParts.Variant;
import io.github.rpgclasses.content.race.look.RaceLook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Cliente de los rasgos visuales de raza: la raza, subraza y personalización de cada jugador (las manda el servidor),
 * qué piezas tocan a cada uno con su color, y las partículas de las formas que las tienen. Mientras el jugador local
 * edita su aspecto, se dibuja con la versión en edición ({@link #preview}).
 */
public final class RaceLookClient {
    private RaceLookClient() {}

    public record Entry(String race, String subrace, RaceLook look) {}

    /** Pieza que se dibuja, con su color final (RGB) y los ajustes finos de su ranura (o null). */
    public record Active(Piece piece, int color, RaceLook.Slot adjust) {}

    private static final Map<UUID, Entry> ENTRIES = new HashMap<>();
    /** Aspecto en edición del jugador local (pantalla de aspecto abierta), o null. */
    private static RaceLook preview;
    /** Jugadores con la Transformación Celestial activa (se ven sus alas). */
    private static final java.util.Set<UUID> TRANSFORMED = new java.util.HashSet<>();

    public static void setTransformed(UUID player, boolean active) {
        if (active) TRANSFORMED.add(player);
        else TRANSFORMED.remove(player);
    }

    /** La ranura se ve ahora: las de la Transformación solo mientras dura (o mientras editas tu aspecto). */
    private static boolean shown(AbstractClientPlayer p, SlotDef slot) {
        if (!slot.transformOnly()) return true;
        return TRANSFORMED.contains(p.getUUID()) || (preview != null && p == Minecraft.getInstance().player);
    }

    public static void receive(UUID player, String race, String subrace, RaceLook look) {
        if (race.isEmpty()) ENTRIES.remove(player);
        else ENTRIES.put(player, new Entry(race, subrace, look));
    }

    public static void reset() {
        ENTRIES.clear();
        TRANSFORMED.clear();
        preview = null;
        SkinTone.reset();
    }

    public static Entry entry(Player p) {
        return ENTRIES.get(p.getUUID());
    }

    /** Aspecto guardado del jugador local (para empezar a editarlo). */
    public static RaceLook ownLook() {
        Player me = Minecraft.getInstance().player;
        Entry e = me == null ? null : ENTRIES.get(me.getUUID());
        return e == null ? new RaceLook() : e.look().copy();
    }

    public static void setPreview(RaceLook look) {
        preview = look;
    }

    /** El aspecto que se dibuja para este jugador (la edición en curso si es el local). */
    private static RaceLook lookOf(AbstractClientPlayer p, Entry e) {
        if (preview != null && p == Minecraft.getInstance().player) return preview;
        return e.look();
    }

    /** Si se dibujan sus rasgos: tiene raza con rasgos, no los ha ocultado y no está invisible ni disfrazado. */
    public static boolean visible(AbstractClientPlayer p) {
        Entry e = ENTRIES.get(p.getUUID());
        if (e == null || RaceLookRegistry.race(e.race()) == null) return false;
        if (p.isInvisible() || p.isSpectator()) return false;
        boolean self = p == Minecraft.getInstance().player;
        boolean editing = self && preview != null;
        if (lookOf(p, e).hidden && !editing) return false;
        if (!self && !io.github.rpgclasses.config.ClientConfig.raceTraitsOthers()) return false;
        if (io.github.rpgclasses.client.rogue.DisguiseClient.disguised(p)) return false; // Cambiarrostros: se ve el disfraz
        return true;
    }

    /** Piezas que se dibujan para este jugador (vacía si no toca). */
    public static List<Active> active(AbstractClientPlayer p) {
        if (!visible(p)) return List.of();
        Entry e = ENTRIES.get(p.getUUID());
        RaceLookRegistry.RaceEntry race = RaceLookRegistry.race(e.race());
        RaceLook look = lookOf(p, e);
        List<Active> out = new ArrayList<>();
        for (SlotDef slot : race.slots) {
            if (!shown(p, slot)) continue;
            RaceLook.Slot adj = look.slot(slot.id());
            Variant v = variant(race, slot, e.subrace(), adj);
            if (v == null || v.pieces().isEmpty()) continue;
            int color = color(p, race, slot, e.subrace(), adj);
            for (Piece pc : v.pieces()) out.add(new Active(pc, color, adj));
        }
        return out;
    }

    /** Forma elegida o la de la subraza (una forma desconocida, por ejemplo de otra versión, usa la de por defecto). */
    public static Variant variant(RaceLookRegistry.RaceEntry race, SlotDef slot, String subrace, RaceLook.Slot adj) {
        Variant v = adj == null ? null : slot.variant(adj.variant);
        return v != null ? v : slot.variant(race.defaultFor(subrace, slot.id()).variant());
    }

    public static int color(AbstractClientPlayer p, RaceLookRegistry.RaceEntry race, SlotDef slot, String subrace, RaceLook.Slot adj) {
        int def = race.defaultFor(subrace, slot.id()).color();
        RaceLook.ColorMode mode = adj == null ? RaceLook.ColorMode.DEFAULT : adj.colorMode;
        return switch (mode) {
            case CUSTOM -> adj.color & 0xFFFFFF;
            case SKIN -> SkinTone.skin(p, def);
            case HAIR -> SkinTone.hair(p, def);
            case DEFAULT -> slot.source() == ColorSource.SKIN ? SkinTone.skin(p, def)
                    : slot.source() == ColorSource.HAIR ? SkinTone.hair(p, def) : def;
        };
    }

    // ------------------------------------------------------------------ partículas

    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        for (Player pl : mc.level.players()) {
            if (!(pl instanceof AbstractClientPlayer p) || p.distanceToSqr(mc.player) > 48 * 48 || !visible(p)) continue;
            Entry e = ENTRIES.get(p.getUUID());
            RaceLookRegistry.RaceEntry race = RaceLookRegistry.race(e.race());
            RaceLook look = lookOf(p, e);
            for (SlotDef slot : race.slots) {
                if (!shown(p, slot)) continue;
                RaceLook.Slot adj = look.slot(slot.id());
                Variant v = variant(race, slot, e.subrace(), adj);
                if (v == null || v.fx() == Fx.NONE) continue;
                particles(p, v.fx(), color(p, race, slot, e.subrace(), adj));
            }
            LookAmbient.tick(p, e.race(), e.subrace());
        }
        LookAmbient.cleanup(mc.level);
    }

    /** Si la ranura se ve con alguna forma: su color final (RGB); si no, −1. */
    public static int slotColor(AbstractClientPlayer p, String slotId) {
        Entry e = ENTRIES.get(p.getUUID());
        RaceLookRegistry.RaceEntry race = e == null ? null : RaceLookRegistry.race(e.race());
        if (race == null) return -1;
        RaceLook look = lookOf(p, e);
        for (SlotDef slot : race.slots) {
            if (!slot.id().equals(slotId) || !shown(p, slot)) continue;
            RaceLook.Slot adj = look.slot(slot.id());
            Variant v = variant(race, slot, e.subrace(), adj);
            if (v == null || (v.pieces().isEmpty() && v.fx() == Fx.NONE)) return -1;
            return color(p, race, slot, e.subrace(), adj);
        }
        return -1;
    }

    /** Si la ranura usa el modo de color por defecto (para elegir partículas vanilla o teñidas). */
    public static boolean defaultColor(AbstractClientPlayer p, String slotId) {
        Entry e = ENTRIES.get(p.getUUID());
        if (e == null) return true;
        RaceLook.Slot adj = lookOf(p, e).slot(slotId);
        return adj == null || adj.colorMode == RaceLook.ColorMode.DEFAULT;
    }

    private static void particles(AbstractClientPlayer p, Fx fx, int rgb) {
        var level = p.level();
        var rnd = p.getRandom();
        float s = io.github.rpgclasses.content.race.RaceTraits.scale(p);
        if (fx == Fx.FLAME_TAIL) {
            if (p.tickCount % 3 != 0) return;
            // Punta de la cola: detrás del cuerpo, a la altura de las rodillas (aprox.; la cola se mueve poco).
            double yaw = Math.toRadians(p.yBodyRot);
            double back = 0.75 * s;
            double x = p.getX() + Math.sin(yaw) * back;
            double z = p.getZ() - Math.cos(yaw) * back;
            double y = p.getY() + (p.isCrouching() ? 0.3 : 0.4) * s;
            level.addParticle(ParticleTypes.SMALL_FLAME, x, y, z, 0, 0.01, 0);
        } else if (fx == Fx.WISPS) {
            if (p.tickCount % 6 != 0) return;
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = 0.5 * s;
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, p.getX() + Math.cos(a) * r, p.getY() + (0.6 + rnd.nextDouble() * 0.9) * s,
                    p.getZ() + Math.sin(a) * r, 0, 0.015, 0);
        } else if (fx == Fx.SOOT) {
            // Hollín de la barba: alguna voluta de humo muy de vez en cuando.
            if (rnd.nextInt(45) != 0 || LookAmbient.firstPerson(p)) return;
            var pos = LookAmbient.mouth(p, 0.25);
            level.addParticle(ParticleTypes.SMOKE, pos.x, pos.y - 0.2 * s, pos.z, 0, 0.02, 0);
        } else if (fx == Fx.MIST) {
            if (p.tickCount % 2 != 0) return;
            Vector3f c = new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = (0.2 + rnd.nextDouble() * 0.3) * s;
            level.addParticle(new DustParticleOptions(c, 1.3f), p.getX() + Math.cos(a) * r, p.getY() + 0.05 + rnd.nextDouble() * 0.2,
                    p.getZ() + Math.sin(a) * r, 0, 0.01, 0);
        }
    }

}
