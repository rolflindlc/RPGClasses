package io.github.rpgclasses.content.ranger;

import io.github.rpgclasses.content.race.Races;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModAttributes;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Flecha Garfio (Ranger, sustituye al Explorador Ágil; adenda de subclases del 29-11-2026, 4).
 * <ul>
 *   <li>Flecha de cuerda clavada en un bloque: tira del Ranger hacia ella (hasta 24 bloques). En un mob pequeño, tira del
 *       mob hacia el Ranger; en uno grande o un jefe, tira del Ranger.</li>
 *   <li>Tensar el arco en el aire te deja suspendido hasta 1,5 s (una vez por salto) y ese disparo hace +25 %.</li>
 *   <li>Contrapartida: en el suelo tensas un 15 % más despacio.</li>
 * </ul>
 * El movimiento del jugador lo manda su cliente: los tirones son impulsos con {@code hurtMarked} y la suspensión es un
 * modificador de gravedad (sincronizado), como la flotación de la Danza Aérea.
 */
public final class GrappleArrow {
    public static final String MECH = "grapple_arrow";
    private static final String AIR_SHOT = "rites_and_paths:air_shot";
    private static final UUID SUSPEND_ID = UUID.fromString("9a4c1e7b-2f3d-4b6a-8e05-d71c3b9f2a18");
    private static final UUID GROUND_DRAW_ID = UUID.fromString("4e2b8d1f-6c7a-4930-b5e4-1a8f9c3d7e52");

    private static final class Air {
        long suspendUntil;
        boolean used;
        long noFallUntil;
        /** Revisión de balance del 29-11-2026: tiempo mínimo entre tirones. */
        long nextPull;
    }

    /** ¿Puede tirar ya? Si sí, empieza la espera hasta el siguiente tirón. */
    private static boolean takePull(ServerPlayer p, ActiveMechanic m) {
        Air a = AIR.computeIfAbsent(p.getUUID(), k -> new Air());
        long now = p.level().getGameTime();
        if (now < a.nextPull) return false;
        a.nextPull = now + Math.round(m.number("pull_cooldown_seconds", 3) * 20);
        return true;
    }

    private static final Map<UUID, Air> AIR = SessionState.track(new HashMap<>());

    private static ServerPlayer shooter(AbstractArrow arrow) {
        return arrow.getOwner() instanceof ServerPlayer p && MechanicService.has(p, MECH) ? p : null;
    }

    /** Clavada en un bloque: tira del Ranger hacia el punto. */
    static void onBlock(AbstractArrow arrow, Vec3 at) {
        ServerPlayer p = shooter(arrow);
        if (p == null) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        Vec3 to = at.subtract(p.position());
        if (to.length() < 1.5 || to.length() > m.number("range", 24) || !takePull(p, m)) return;
        pull(p, at, m);
    }

    /** Clavada en un mob: los pequeños vienen hacia ti; los grandes y los jefes te llevan a ti. */
    static void onEntity(AbstractArrow arrow, LivingEntity target) {
        ServerPlayer p = shooter(arrow);
        if (p == null || target == p) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        double size = target.getBbWidth() * target.getBbWidth() * target.getBbHeight();
        if (Races.isBoss(target) || size > m.number("big_volume", 2.5)) {
            Vec3 at = target.position().add(0, target.getBbHeight() / 2, 0);
            double d = at.distanceTo(p.position());
            if (d < 1.5 || d > m.number("range", 24) || !takePull(p, m)) return;
            pull(p, at, m);
            return;
        }
        Vec3 to = p.position().subtract(target.position());
        double dist = to.length();
        // Jugadores: nada si se cubren con el escudo; si no, con menos fuerza.
        if (target instanceof net.minecraft.world.entity.player.Player pl && io.github.rpgclasses.content.CombatAbilities.guarding(pl)) return;
        if (dist < 1 || dist > m.number("range", 24) || !takePull(p, m)) return;
        double factor = target instanceof net.minecraft.world.entity.player.Player ? m.number("player_pull_factor", 0.5) : 1;
        Vec3 v = to.normalize().scale(Math.min(m.number("max_pull", 2.0), 0.4 + dist * 0.12) * factor).add(0, 0.35 * factor, 0);
        target.setDeltaMovement(v);
        target.hurtMarked = true;
        rope(p.serverLevel(), p.position().add(0, 1.2, 0), target.position().add(0, target.getBbHeight() / 2, 0));
    }

    private static void pull(ServerPlayer p, Vec3 at, ActiveMechanic m) {
        Vec3 to = at.subtract(p.position());
        double dist = to.length();
        if (dist < 1.5 || dist > m.number("range", 24)) return;
        Vec3 v = to.normalize().scale(Math.min(m.number("max_pull", 2.0), 0.6 + dist * 0.12)).add(0, 0.3, 0);
        p.setDeltaMovement(v);
        p.hurtMarked = true;
        p.resetFallDistance();
        AIR.computeIfAbsent(p.getUUID(), k -> new Air()).noFallUntil = p.level().getGameTime() + 60;
        rope(p.serverLevel(), p.position().add(0, 1.2, 0), at);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1f, 0.8f);
    }

    private static void rope(ServerLevel level, Vec3 a, Vec3 b) {
        Vec3 d = b.subtract(a);
        int n = (int) Math.min(40, d.length() * 2);
        for (int i = 0; i <= n; i++) {
            Vec3 at = a.add(d.scale(i / (double) Math.max(1, n)));
            level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) {
            if (AIR.remove(p.getUUID()) != null) {
                modifier(p, ForgeMod.ENTITY_GRAVITY.get(), SUSPEND_ID, 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
                modifier(p, ModAttributes.DRAW_SPEED.get(), GROUND_DRAW_ID, 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
            }
            return;
        }
        Air air = AIR.computeIfAbsent(p.getUUID(), k -> new Air());
        long now = p.level().getGameTime();
        boolean drawing = p.isUsingItem() && p.getUseItem().getItem() instanceof ProjectileWeaponItem;
        boolean grounded = p.onGround() || p.isInWater() || p.onClimbable();
        if (grounded) air.used = false;
        // Suspendido en el aire mientras tensas (una vez por salto).
        if (!grounded && drawing && !air.used && air.suspendUntil == 0) {
            air.suspendUntil = now + Math.round(m.number("suspend_seconds", 1.5) * 20);
            Vec3 v = p.getDeltaMovement();
            p.setDeltaMovement(v.x * 0.3, 0, v.z * 0.3);
            p.hurtMarked = true;
        }
        boolean suspended = air.suspendUntil > 0 && now < air.suspendUntil && drawing && !grounded;
        if (air.suspendUntil > 0 && !suspended) {
            air.suspendUntil = 0;
            air.used = true;
        }
        modifier(p, ForgeMod.ENTITY_GRAVITY.get(), SUSPEND_ID, suspended ? -0.97 : 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(p, ModAttributes.DRAW_SPEED.get(), GROUND_DRAW_ID, grounded ? m.number("ground_draw_penalty", -0.15) : 0,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    /** ¿Está ahora suspendido tensando? (el disparo de ahora es un disparo aéreo). */
    private static boolean suspended(ServerPlayer p) {
        Air air = AIR.get(p.getUUID());
        return air != null && air.suspendUntil > p.level().getGameTime();
    }

    private static void modifier(ServerPlayer p, net.minecraft.world.entity.ai.attributes.Attribute attribute, UUID id, double amount,
                                 AttributeModifier.Operation op) {
        AttributeInstance inst = p.getAttribute(attribute);
        if (inst == null) return;
        AttributeModifier old = inst.getModifier(id);
        if (old != null && Math.abs(old.getAmount() - amount) < 1.0E-6) return;
        if (old != null) inst.removeModifier(id);
        if (amount != 0) inst.addTransientModifier(new AttributeModifier(id, "rites_and_paths:" + MECH, amount, op));
    }

    /** Las flechas disparadas suspendido llevan la marca del disparo aéreo. */
    @SubscribeEvent
    public void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof AbstractArrow arrow)) return;
        if (arrow.getOwner() instanceof ServerPlayer p && MechanicService.has(p, MECH) && suspended(p)) {
            arrow.getPersistentData().putBoolean(AIR_SHOT, true);
        }
    }

    @SubscribeEvent
    public void onHurt(LivingHurtEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof AbstractArrow arrow) || !arrow.getPersistentData().getBoolean(AIR_SHOT)) return;
        if (!(arrow.getOwner() instanceof ServerPlayer p)) return;
        event.setAmount((float) (event.getAmount() * (1 + MechanicService.number(p, MECH, "air_shot_bonus", 0.25))));
    }

    /** Tras un tirón no hay daño de caída unos segundos. */
    @SubscribeEvent
    public void onFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Air air = AIR.get(p.getUUID());
        if (air != null && p.level().getGameTime() < air.noFallUntil) event.setDistance(0);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        AIR.remove(event.getEntity().getUUID());
    }
}
