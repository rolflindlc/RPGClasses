package io.github.rpgclasses.content.paladin;

import io.github.rpgclasses.content.Hostility;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Vector3f;

/**
 * Tierra Consagrada (Paladín, sustituye al Bastión Inflexible; adenda de subclases del 29-11-2026, 1.1).
 *
 * <p>Quieto (con un margen de un bloque) el Paladín consagra el suelo: un círculo que crece hasta su radio máximo.
 * Dentro, los aliados reciben menos daño y regeneran, los enemigos van más despacio y los no-muertos arden; el
 * Paladín es inmune al empuje. Si se aleja del centro, el círculo se apaga poco a poco y vuelve a crecer donde se
 * pare. Con Baluarte (nivel de subclase 5) el borde se vuelve una muralla que para los proyectiles enemigos y
 * echa fuera a los enemigos.
 */
public final class ConsecratedGround {
    public static final String MECH = "consecrated_ground";
    public static final String LIGHT_WALL = io.github.rpgclasses.core.Ids.NS + ":light_wall_bulwark";
    private static final UUID ANCHOR = UUID.fromString("6d0f2c1e-9a4b-4e8d-b3c7-1f5a8e2d4c60");
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f, 0.85f, 0.35f), 1.2f);

    private static final class Circle {
        Vec3 center;
        long start;
        long fadeStart = -1;
        double fadeFrom;
        long wallUntil;
        double radius;
    }

    private static final Map<UUID, Circle> CIRCLES = SessionState.track(new HashMap<>());

    /** Radio actual del círculo del Paladín (0 si no hay). */
    public static double radius(ServerPlayer p) {
        Circle c = CIRCLES.get(p.getUUID());
        return c == null ? 0 : c.radius;
    }

    /** Baluarte activado: con la mejora, el borde se vuelve muralla y echa fuera a los enemigos que hay dentro. */
    public static void onBulwark(ServerPlayer p, int ticks) {
        if (!AbilityService.has(p, LIGHT_WALL)) return;
        Circle c = CIRCLES.get(p.getUUID());
        if (c == null || c.radius < 1 || c.fadeStart >= 0) return;
        var params = AbilityService.params(LIGHT_WALL);
        c.wallUntil = p.level().getGameTime() + AbilityService.ticks(params, "wall_seconds", 5);
        double push = AbilityService.number(params, "push_strength", 0.9);
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, new AABB(c.center, c.center).inflate(c.radius),
                e -> Hostility.hostile(p, e) && flat(e.position(), c.center) < c.radius)) {
            Vec3 out = e.position().subtract(c.center).multiply(1, 0, 1);
            if (out.lengthSqr() < 1.0E-4) out = new Vec3(1, 0, 0);
            e.knockback(push * 1.5, -out.x, -out.z);
        }
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 1.4f);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null || !p.isAlive() || p.isSpectator()) {
            if (CIRCLES.remove(p.getUUID()) != null) anchor(p, false);
            return;
        }
        long now = p.level().getGameTime();
        Circle c = CIRCLES.computeIfAbsent(p.getUUID(), k -> new Circle());
        double max = m.number("radius", 6);
        double tolerance = m.number("move_tolerance", 1.0);
        if (c.center == null) {
            // Empieza donde el Paladín está parado (casi sin moverse este tic).
            if (p.position().subtract(p.xo, p.yo, p.zo).horizontalDistance() > 0.08) return;
            c.center = p.position();
            c.start = now;
            c.fadeStart = -1;
        }
        boolean away = flat(p.position(), c.center) > tolerance || Math.abs(p.getY() - c.center.y) > 2.5;
        if (away && c.fadeStart < 0) {
            c.fadeStart = now;
            c.fadeFrom = c.radius;
            c.wallUntil = 0;
        }
        if (c.fadeStart >= 0) {
            double fade = m.number("fade_seconds", 2) * 20;
            c.radius = c.fadeFrom * Math.max(0, 1 - (now - c.fadeStart) / fade);
            if (c.radius <= 0.05) {
                c.center = null;
                c.radius = 0;
                anchor(p, false);
                return;
            }
        } else {
            c.radius = max * Math.min(1, (now - c.start) / (m.number("grow_seconds", 6) * 20));
        }
        anchor(p, c.fadeStart < 0 && c.radius > 0.5);
        ServerLevel level = p.serverLevel();
        boolean wall = now < c.wallUntil;
        if (wall) wallTick(p, c);
        if (now % 10 != 0 || c.radius < 0.5) return;
        // Efectos cada medio segundo.
        for (LivingEntity ally : Allies.alliesAround(p, c.radius + 2, true)) {
            if (flat(ally.position(), c.center) > c.radius) continue;
            ally.addEffect(new MobEffectInstance(ModEffects.CONSECRATED.get(), 15, 0, true, true));
            if (ally.getHealth() < ally.getMaxHealth()) ally.heal((float) (m.number("ally_heal_per_second", 0.5) / 2));
        }
        int slow = (int) m.number("enemy_slow_level", 1);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(c.center, c.center).inflate(c.radius, 3, c.radius),
                e -> Hostility.hostile(p, e) && flat(e.position(), c.center) <= c.radius)) {
            e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, slow, true, true));
            if (e.getMobType() == MobType.UNDEAD && now % 20 == 0) e.setSecondsOnFire((int) m.number("undead_fire_seconds", 3));
        }
        ring(level, c, wall);
    }

    /** Muralla: para los proyectiles de fuera que van a entrar y echa a los enemigos que intentan cruzar el borde. */
    private static void wallTick(ServerPlayer p, Circle c) {
        ServerLevel level = p.serverLevel();
        AABB box = new AABB(c.center, c.center).inflate(c.radius + 4, 4, c.radius + 4);
        for (Projectile proj : level.getEntitiesOfClass(Projectile.class, box)) {
            Entity owner = proj.getOwner();
            if (owner == p || (owner != null && Allies.isAlly(p, owner))) continue;
            double now = flat(proj.position(), c.center), next = flat(proj.position().add(proj.getDeltaMovement()), c.center);
            if (now >= c.radius - 0.3 && next < c.radius + 0.3 && next < now) {
                level.sendParticles(ParticleTypes.END_ROD, proj.getX(), proj.getY(), proj.getZ(), 6, 0.1, 0.1, 0.1, 0.05);
                proj.discard();
            }
        }
        double push = AbilityService.number(AbilityService.params(LIGHT_WALL), "push_strength", 0.9);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> Hostility.hostile(p, e))) {
            double d = flat(e.position(), c.center);
            if (d > c.radius + 0.6 || d < c.radius - 1.2) continue;
            Vec3 out = e.position().subtract(c.center).multiply(1, 0, 1);
            if (out.lengthSqr() < 1.0E-4) continue;
            Vec3 v = e.getDeltaMovement();
            if (v.dot(out) < 0.02 || d < c.radius) {
                out = out.normalize();
                e.setDeltaMovement(out.x * push, Math.max(v.y, 0.15), out.z * push);
                e.hurtMarked = true;
            }
        }
    }

    private static void ring(ServerLevel level, Circle c, boolean wall) {
        int n = (int) Math.max(8, c.radius * 7);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            double x = c.center.x + Math.cos(a) * c.radius, z = c.center.z + Math.sin(a) * c.radius;
            level.sendParticles(GOLD, x, c.center.y + 0.1, z, 1, 0, 0, 0, 0);
            if (wall) {
                for (double y = 0.5; y < 2.6; y += 0.7) level.sendParticles(ParticleTypes.END_ROD, x, c.center.y + y, z, 1, 0, 0, 0, 0);
            }
        }
    }

    /** Dentro de su círculo (y sin apagarse), el Paladín es inmune al empuje. */
    private static void anchor(ServerPlayer p, boolean on) {
        AttributeInstance kb = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (kb == null) return;
        boolean has = kb.getModifier(ANCHOR) != null;
        if (on && !has) kb.addTransientModifier(new AttributeModifier(ANCHOR, "rites_and_paths:consecrated_anchor", 1.0, AttributeModifier.Operation.ADDITION));
        else if (!on && has) kb.removeModifier(ANCHOR);
    }

    /** Reducción del daño que reciben los aliados dentro del círculo (el efecto lo marca). */
    @SubscribeEvent
    public void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        MobEffectInstance mark = victim.getEffect(ModEffects.CONSECRATED.get());
        if (mark == null) return;
        double reduction = 0;
        // El porcentaje lo da el Paladín que consagra; si hay varios cerca cuenta el mayor.
        for (ServerPlayer p : victim.getServer() == null ? java.util.List.<ServerPlayer>of() : victim.getServer().getPlayerList().getPlayers()) {
            ActiveMechanic m = MechanicService.find(p, MECH);
            Circle c = CIRCLES.get(p.getUUID());
            if (m == null || c == null || c.center == null || p.level() != victim.level()) continue;
            if (flat(victim.position(), c.center) <= c.radius + 1) reduction = Math.max(reduction, m.number("ally_reduction", 0.20));
        }
        if (reduction > 0) event.setAmount(event.getAmount() * (float) (1 - reduction));
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CIRCLES.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer p) anchor(p, false);
    }

    private static double flat(Vec3 a, Vec3 b) {
        double dx = a.x - b.x, dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }
}
