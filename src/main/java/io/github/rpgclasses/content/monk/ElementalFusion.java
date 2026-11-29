package io.github.rpgclasses.content.monk;

import io.github.rpgclasses.content.Hostility;
import io.github.rpgclasses.content.MonkCharges;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.SessionState;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * Fusión Elemental (Monje, sustituye al Guardián Trimundial; adenda de subclases del 29-11-2026, 3.2). Al cambiar de
 * postura, la anterior se queda de secundaria con la mitad de sus cargas (ver {@code MonkCharges}); mientras las dos
 * tienen cargas, cada pareja tiene su efecto:
 * <ul>
 *   <li><b>Vapor</b> (Fuego + Agua): los golpes sueltan nubes que ciegan y queman a su alrededor.</li>
 *   <li><b>Magma</b> (Fuego + Piedra): rastro de suelo ardiente y golpes que quitan armadura (Corrosión).</li>
 *   <li><b>Barro</b> (Agua + Piedra): los golpes enraízan y frenan a los enemigos cercanos.</li>
 * </ul>
 */
public final class ElementalFusion {
    public static final String MECH = "elemental_fusion";
    public static final int VAPOR = 1, MAGMA = 2, MUD = 3;
    private static final Map<UUID, Deque<long[]>> TRAILS = SessionState.track(new HashMap<>());

    private ElementalFusion() {
    }

    /** Pareja de dos posturas ({@link MonkCharges#WATER}, STONE, FIRE), o 0. */
    public static int pair(int a, int b) {
        if (a == b || a == MonkCharges.NONE || b == MonkCharges.NONE) return 0;
        int mask = (1 << a) | (1 << b);
        if (mask == ((1 << MonkCharges.FIRE) | (1 << MonkCharges.WATER))) return VAPOR;
        if (mask == ((1 << MonkCharges.FIRE) | (1 << MonkCharges.STONE))) return MAGMA;
        return MUD;
    }

    public static void onHit(ServerPlayer attacker, LivingEntity target, int pair, ActiveMechanic m) {
        ServerLevel level = attacker.serverLevel();
        switch (pair) {
            case VAPOR -> {
                double radius = m.number("vapor_radius", 2);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(radius),
                        e -> e == target || Hostility.hostile(attacker, e))) {
                    e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, (int) Math.round(m.number("vapor_blind_seconds", 1) * 20), 0), attacker);
                    e.setSecondsOnFire((int) Math.max(1, m.number("vapor_burn_seconds", 2)));
                }
                level.sendParticles(ParticleTypes.CLOUD, target.getX(), target.getY(0.6), target.getZ(), 20, 0.6, 0.4, 0.6, 0.03);
                level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            case MAGMA -> {
                int ticks = (int) Math.round(m.number("magma_armor_seconds", 4) * 20);
                int level5 = Math.max(0, (int) Math.round(m.number("magma_armor_reduction", 0.10) / 0.05) - 1);
                target.addEffect(new MobEffectInstance(ModEffects.CORROSION.get(), ticks, level5), attacker);
                level.sendParticles(ParticleTypes.LAVA, target.getX(), target.getY(0.5), target.getZ(), 6, 0.3, 0.3, 0.3, 0);
            }
            case MUD -> {
                int root = (int) Math.round(m.number("mud_root_seconds", 1) * 20);
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, root, 6), attacker);
                target.addEffect(new MobEffectInstance(MobEffects.JUMP, root, 128), attacker); // no puede saltar
                double radius = m.number("mud_radius", 3);
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, attacker.getBoundingBox().inflate(radius),
                        e -> e != target && Hostility.hostile(attacker, e))) {
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0), attacker);
                }
                level.sendParticles(ParticleTypes.FALLING_DRIPSTONE_WATER, target.getX(), target.getY(0.2), target.getZ(), 12, 0.4, 0.1, 0.4, 0);
            }
            default -> { }
        }
    }

    /** Magma: deja un rastro de suelo ardiente que quema a los enemigos que lo pisan. */
    public static void tick(ServerPlayer p, int pair, ActiveMechanic m) {
        long now = p.level().getGameTime();
        Deque<long[]> trail = TRAILS.get(p.getUUID());
        if (pair == MAGMA && now % 5 == 0 && p.onGround()
                && p.position().subtract(p.xo, p.yo, p.zo).horizontalDistanceSqr() > 1.0E-3) {
            if (trail == null) TRAILS.put(p.getUUID(), trail = new ArrayDeque<>());
            BlockPos below = p.blockPosition();
            if (trail.isEmpty() || trail.peekLast()[0] != below.asLong()) {
                trail.addLast(new long[] {below.asLong(), now + Math.round(m.number("magma_trail_seconds", 3) * 20)});
            }
        }
        if (trail == null || trail.isEmpty()) return;
        while (!trail.isEmpty() && trail.peekFirst()[1] <= now) trail.pollFirst();
        if (now % 5 != 0) return;
        ServerLevel level = p.serverLevel();
        for (long[] t : trail) {
            BlockPos pos = BlockPos.of(t[0]);
            level.sendParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, 1, 0.3, 0, 0.3, 0.005);
            if (now % 10 != 0) continue;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(pos).expandTowards(0, 1, 0),
                    e -> Hostility.hostile(p, e))) {
                e.setSecondsOnFire((int) Math.max(1, m.number("magma_burn_seconds", 2)));
            }
        }
    }

    public static void clear(UUID player) {
        TRAILS.remove(player);
    }
}
