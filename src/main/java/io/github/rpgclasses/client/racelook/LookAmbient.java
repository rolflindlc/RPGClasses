package io.github.rpgclasses.client.racelook;

import io.github.rpgclasses.content.race.RaceTraits;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Detalles ambientales de cada raza: partículas sutiles que no dependen de una forma concreta (las de las formas van en
 * {@link LookParts.Fx}). Siguen las mismas reglas que los rasgos (ocultos, invisibles, disfrazados, opción de no ver
 * los de otros) porque solo se llaman para jugadores con rasgos visibles. Con partículas en "mínimas" no sale ninguna.
 *
 * <p>Por raza: Slime salpica gelatina al aterrizar (como los slimes vanilla) y gotea al moverse; Tritón gotea agua un
 * rato al salir y suelta burbujas nadando; Infernal humea bajo la lluvia o mojado; No-muerto suelta alguna mota de
 * ceniza; Elfo Arcano atrae runas de encantamiento y Elfo Silvano deja algún brote al andar; Coloso levanta polvo del
 * bloque al pisar; Dracónido echa por la nariz una bocanada de su elemento; Centauro Unicornio destella en el cuerno y
 * Pegaso deja nubecillas al planear; Aasimar destella en el halo y suelta plumas con las alas desplegadas.</p>
 */
public final class LookAmbient {
    private LookAmbient() {}

    /** Por jugador: ticks seguidos en el aire, ticks desde que salió del agua y último paso (para el Coloso). */
    private static final class State {
        int airTicks;
        float fallDistance;
        int dryTicks = 1000;
        double stride;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private static final Vector3f ASH = new Vector3f(0.35f, 0.33f, 0.32f);
    private static final Vector3f POISON = new Vector3f(0.30f, 0.69f, 0.31f);
    private static final Vector3f ACID = new Vector3f(0.70f, 0.82f, 0.21f);

    static void tick(AbstractClientPlayer p, String race, String subrace) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        State st = STATES.computeIfAbsent(p.getUUID(), k -> new State());
        boolean landed = p.onGround() && st.airTicks > 2;
        float fell = st.fallDistance;
        st.airTicks = p.onGround() || p.isInWater() ? 0 : st.airTicks + 1;
        st.fallDistance = p.onGround() ? 0 : Math.max(st.fallDistance, p.fallDistance);
        st.dryTicks = p.isInWater() ? 0 : st.dryTicks + 1;
        boolean moving = p.getDeltaMovement().horizontalDistanceSqr() > 0.0025 || p.walkDist != p.walkDistO;
        switch (race) {
            case "slime" -> slime(p, landed, fell, moving);
            case "triton" -> triton(p, st);
            case "infernal" -> infernal(p);
            case "undead" -> undead(p);
            case "elf" -> elf(p, subrace, moving);
            case "colossus" -> colossus(p, st, landed);
            case "draconid" -> draconid(p, subrace);
            case "centaur" -> centaur(p, subrace);
            case "aasimar" -> aasimar(p);
            default -> { }
        }
    }

    /** Olvida a los jugadores que ya no están en el mundo. */
    static void cleanup(ClientLevel level) {
        if (level.getGameTime() % 200 != 0) return;
        STATES.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
    }

    // ------------------------------------------------------------------ razas

    private static void slime(AbstractClientPlayer p, boolean landed, float fell, boolean moving) {
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        ParticleOptions goo = goo(p);
        if (landed) {
            // Como el slime vanilla al caer: un anillo de gelatina en el suelo, más grande cuanto más alto.
            int n = Math.min(16, 5 + (int) (fell * 1.5f));
            for (int i = 0; i < n; i++) {
                double a = rnd.nextDouble() * Math.PI * 2;
                double r = (0.3 + rnd.nextDouble() * 0.3) * s;
                p.level().addParticle(goo, p.getX() + Math.sin(a) * r, p.getY() + 0.05, p.getZ() + Math.cos(a) * r, 0, 0, 0);
            }
        } else if (moving && p.onGround() && rnd.nextInt(14) == 0) {
            p.level().addParticle(goo, p.getX() + (rnd.nextDouble() - 0.5) * 0.5 * s, p.getY() + rnd.nextDouble() * 0.8 * s,
                    p.getZ() + (rnd.nextDouble() - 0.5) * 0.5 * s, 0, 0, 0);
        }
    }

    /** Gelatina vanilla si el Slime lleva su color por defecto; si lo ha cambiado, gotas de su color. */
    private static ParticleOptions goo(AbstractClientPlayer p) {
        int rgb = RaceLookClient.slotColor(p, "shell");
        if (rgb < 0 || RaceLookClient.defaultColor(p, "shell")) return ParticleTypes.ITEM_SLIME;
        return new DustParticleOptions(rgb(rgb), 1.0f);
    }

    private static void triton(AbstractClientPlayer p, State st) {
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        if (p.isInWater()) {
            if (p.isSwimming() && rnd.nextInt(12) == 0) {
                Vec3 m = mouth(p, 0.3);
                p.level().addParticle(ParticleTypes.BUBBLE, m.x, m.y, m.z, 0, 0.05, 0);
            }
            return;
        }
        // Gotea al salir del agua: mucho al principio y cada vez menos, unos 6 s.
        if (st.dryTicks < 120 && rnd.nextInt(2 + st.dryTicks / 15) == 0) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = 0.3 * s;
            p.level().addParticle(ParticleTypes.FALLING_WATER, p.getX() + Math.cos(a) * r,
                    p.getY() + (0.3 + rnd.nextDouble() * 1.3) * s, p.getZ() + Math.sin(a) * r, 0, 0, 0);
        }
    }

    private static void infernal(AbstractClientPlayer p) {
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        // Chisporrotea bajo la lluvia o en el agua: vapor que sube de los hombros y la cabeza.
        boolean wet = p.isInWater() || p.level().isRainingAt(BlockPos.containing(p.getX(), p.getEyeY() + 0.5, p.getZ()));
        if (wet && rnd.nextInt(4) == 0 && !(p.isUnderWater())) {
            double a = rnd.nextDouble() * Math.PI * 2;
            p.level().addParticle(ParticleTypes.SMOKE, p.getX() + Math.cos(a) * 0.3 * s, p.getY() + (1.3 + rnd.nextDouble() * 0.6) * s,
                    p.getZ() + Math.sin(a) * 0.3 * s, 0, 0.04, 0);
        }
    }

    private static void undead(AbstractClientPlayer p) {
        RandomSource rnd = p.getRandom();
        if (rnd.nextInt(40) != 0) return;
        float s = RaceTraits.scale(p);
        p.level().addParticle(new DustParticleOptions(ASH, 0.7f), p.getX() + (rnd.nextDouble() - 0.5) * 0.6 * s,
                p.getY() + (0.4 + rnd.nextDouble()) * s, p.getZ() + (rnd.nextDouble() - 0.5) * 0.6 * s, 0, 0, 0);
    }

    private static void elf(AbstractClientPlayer p, String subrace, boolean moving) {
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        if ("arcane".equals(subrace)) {
            // Runas de la mesa de encantamientos que vuelan hacia él (la partícula viaja hasta la posición dada).
            if (rnd.nextInt(18) != 0) return;
            p.level().addParticle(ParticleTypes.ENCHANT, p.getX(), p.getY() + 1.2 * s, p.getZ(),
                    (rnd.nextDouble() - 0.5) * 2, rnd.nextDouble() * 0.8, (rnd.nextDouble() - 0.5) * 2);
        } else if ("sylvan".equals(subrace)) {
            if (!moving || !p.onGround() || rnd.nextInt(16) != 0) return;
            p.level().addParticle(ParticleTypes.COMPOSTER, p.getX() + (rnd.nextDouble() - 0.5) * 0.5, p.getY() + 0.1,
                    p.getZ() + (rnd.nextDouble() - 0.5) * 0.5, 0, 0.02, 0);
        }
    }

    private static void colossus(AbstractClientPlayer p, State st, boolean landed) {
        if (!p.onGround()) return;
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
        BlockState state = p.level().getBlockState(below);
        if (state.getRenderShape() == RenderShape.INVISIBLE) return;
        // Cada zancada levanta un poco de polvo del bloque que pisa (y más al aterrizar).
        st.stride += Math.sqrt(p.getDeltaMovement().horizontalDistanceSqr());
        double step = 1.1 * s;
        int n = 0;
        if (landed) n = 10;
        else if (st.stride >= step) {
            st.stride = 0;
            n = 4;
        }
        BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, state).setPos(below);
        for (int i = 0; i < n; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double r = (0.2 + rnd.nextDouble() * 0.4) * s;
            p.level().addParticle(dust, p.getX() + Math.cos(a) * r, p.getY() + 0.05, p.getZ() + Math.sin(a) * r,
                    Math.cos(a) * 0.08, 0.06, Math.sin(a) * 0.08);
        }
    }

    private static void draconid(AbstractClientPlayer p, String subrace) {
        RandomSource rnd = p.getRandom();
        if (rnd.nextInt(70) != 0 || firstPerson(p)) return;
        // Una bocanada de su elemento por la nariz de vez en cuando.
        Vec3 m = mouth(p, 0.3);
        Vec3 look = p.getViewVector(1f).scale(0.03);
        for (int i = 0; i < 3; i++) {
            ParticleOptions o = switch (subrace) {
                case "ice" -> ParticleTypes.SNOWFLAKE;
                case "lightning" -> ParticleTypes.ELECTRIC_SPARK;
                case "poison" -> new DustParticleOptions(POISON, 0.8f);
                case "acid" -> new DustParticleOptions(ACID, 0.8f);
                case "water" -> ParticleTypes.SPLASH;
                default -> i == 0 && rnd.nextInt(3) == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.SMOKE;
            };
            p.level().addParticle(o, m.x + (rnd.nextDouble() - 0.5) * 0.08, m.y, m.z + (rnd.nextDouble() - 0.5) * 0.08,
                    look.x, look.y + 0.01, look.z);
        }
    }

    private static void centaur(AbstractClientPlayer p, String subrace) {
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        if ("unicorn".equals(subrace)) {
            if (rnd.nextInt(50) != 0 || firstPerson(p) || RaceLookClient.slotColor(p, "horn") < 0) return;
            Vec3 m = mouth(p, 0.25).add(0, 0.45 * s, 0);
            p.level().addParticle(ParticleTypes.END_ROD, m.x, m.y, m.z, 0, 0.01, 0);
        } else if ("pegasus".equals(subrace)) {
            // Nubecillas bajo el cuerpo mientras cae planeando.
            if (p.onGround() || p.getDeltaMovement().y > -0.05 || p.tickCount % 3 != 0) return;
            p.level().addParticle(ParticleTypes.CLOUD, p.getX() + (rnd.nextDouble() - 0.5) * s, p.getY(),
                    p.getZ() + (rnd.nextDouble() - 0.5) * s, 0, -0.02, 0);
        }
    }

    private static void aasimar(AbstractClientPlayer p) {
        RandomSource rnd = p.getRandom();
        float s = RaceTraits.scale(p);
        if (RaceLookClient.slotColor(p, "halo") >= 0 && rnd.nextInt(60) == 0 && !firstPerson(p)) {
            double a = rnd.nextDouble() * Math.PI * 2;
            p.level().addParticle(ParticleTypes.END_ROD, p.getX() + Math.cos(a) * 0.25 * s, p.getEyeY() + 0.55 * s,
                    p.getZ() + Math.sin(a) * 0.25 * s, 0, 0.005, 0);
        }
        // Con las alas desplegadas caen plumas (o motas de luz) de su color detrás de la espalda.
        int wings = RaceLookClient.slotColor(p, "celestial_wings");
        if (wings >= 0 && rnd.nextInt(5) == 0) {
            double yaw = Math.toRadians(p.yBodyRot);
            double side = (rnd.nextDouble() - 0.5) * 1.6 * s;
            double back = 0.4 * s;
            double x = p.getX() + Math.sin(yaw) * back + Math.cos(yaw) * side;
            double z = p.getZ() - Math.cos(yaw) * back + Math.sin(yaw) * side;
            p.level().addParticle(new DustParticleOptions(rgb(wings), 0.9f), x, p.getY() + (0.8 + rnd.nextDouble() * 0.9) * s, z,
                    0, -0.03, 0);
        }
    }

    // ------------------------------------------------------------------ utilidades

    /** Delante de la cara, un poco por debajo de los ojos. */
    static Vec3 mouth(AbstractClientPlayer p, double forward) {
        float s = RaceTraits.scale(p);
        Vec3 look = p.getViewVector(1f);
        return new Vec3(p.getX() + look.x * forward * s, p.getEyeY() - 0.15 * s + look.y * forward * s,
                p.getZ() + look.z * forward * s);
    }

    /** El jugador local en primera persona: nada delante de la cara para no estorbar la vista. */
    static boolean firstPerson(AbstractClientPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        return p == mc.player && mc.options.getCameraType().isFirstPerson();
    }

    private static Vector3f rgb(int rgb) {
        return new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f);
    }
}
