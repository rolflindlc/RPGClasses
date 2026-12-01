package io.github.rpgclasses.content.paladin;

import io.github.rpgclasses.content.CombatAbilities;
import io.github.rpgclasses.content.Hostility;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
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
 * Égida Proyectada (Paladín, sustituye al Guardián Bendito; adenda de subclases del 29-11-2026, 1.2).
 *
 * <p>Con el escudo levantado, un muro de luz delante del Paladín para los proyectiles enemigos que lo cruzan y echa
 * hacia atrás a los enemigos que intentan pasarlo, así que también cubre a los aliados que van detrás. No es una
 * entidad ni bloques: es una zona que se comprueba cada tic (nada que se pueda romper o duplicar). El muro tiene vida
 * (armadura × 3); se recarga con el escudo bajado y, si se rompe, no vuelve hasta recargarse del todo. Cada proyectil
 * parado da una carga; con 5, el siguiente golpe aturde. Con Baluarte (nivel 5) el muro se cierra en una cúpula.
 * En vanilla el escudo levantado ya frena al 20 % y no deja atacar: esa es la contrapartida. Con Epic Fight en modo
 * combate cuenta su habilidad de guardia ({@link CombatAbilities#guarding}).
 */
public final class ProjectedAegis {
    public static final String MECH = "projected_aegis";
    public static final String DOME = Ids.NS + ":dome_bulwark";
    private static final DustParticleOptions LIGHT = new DustParticleOptions(new Vector3f(0.75f, 0.9f, 1f), 1.0f);

    private static final class Wall {
        float hp = -1;
        boolean broken;
        int charges;
        long domeUntil;
    }

    private static final Map<UUID, Wall> WALLS = SessionState.track(new HashMap<>());

    private static float maxHp(ServerPlayer p, ActiveMechanic m) {
        return (float) Math.max(m.number("min_health", 10), p.getAttributeValue(Attributes.ARMOR) * m.number("health_per_armor", 3));
    }

    public static void onBulwark(ServerPlayer p, int ticks) {
        if (!AbilityService.has(p, DOME) || MechanicService.find(p, MECH) == null) return;
        Wall w = WALLS.computeIfAbsent(p.getUUID(), k -> new Wall());
        w.domeUntil = p.level().getGameTime() + AbilityService.ticks(AbilityService.params(DOME), "dome_seconds", 5);
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1f, 1.3f);
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) {
            WALLS.remove(p.getUUID());
            return;
        }
        Wall w = WALLS.computeIfAbsent(p.getUUID(), k -> new Wall());
        float max = maxHp(p, m);
        if (w.hp < 0) w.hp = max;
        w.hp = Math.min(w.hp, max);
        long now = p.level().getGameTime();
        if (!p.isAlive()) return;
        boolean raised = CombatAbilities.guarding(p); // escudo vanilla o guardia de Epic Fight
        if (raised && !w.broken && w.hp > 0) {
            front(p, m, w, now);
        } else if (!raised) {
            w.hp = Math.min(max, w.hp + max / (float) (m.number("recharge_seconds", 6) * 20));
            if (w.broken && w.hp >= max) {
                w.broken = false;
                p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.5f, 1.8f);
            }
        }
        if (now < w.domeUntil) dome(p, now);
    }

    /** Muro delantero: un rectángulo vertical a {@code distance} bloques, de {@code width} × {@code height}. */
    private static void front(ServerPlayer p, ActiveMechanic m, Wall w, long now) {
        ServerLevel level = p.serverLevel();
        double yaw = Math.toRadians(p.getYHeadRot());
        Vec3 f = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 r = new Vec3(-f.z, 0, f.x);
        double d = m.number("distance", 2), half = m.number("width", 4) / 2, height = m.number("height", 3);
        Vec3 o = p.position();
        AABB box = p.getBoundingBox().inflate(d + 6, 4, d + 6);
        for (Projectile proj : level.getEntitiesOfClass(Projectile.class, box)) {
            Entity owner = proj.getOwner();
            if (owner == p || (owner != null && Allies.isAlly(p, owner))) continue;
            Vec3 a = proj.position().subtract(o), b = a.add(proj.getDeltaMovement());
            double fa = a.dot(f), fb = b.dot(f);
            if (!(fa >= d - 0.1 && fb <= d + 0.1 && fa > fb)) continue;
            double t = Math.max(0, Math.min(1, (fa - d) / (fa - fb)));
            Vec3 hit = a.add(b.subtract(a).scale(t));
            if (Math.abs(hit.dot(r)) > half + 0.2 || hit.y < -0.5 || hit.y > height + 0.2) continue;
            Vec3 at = o.add(hit);
            level.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 6, 0.1, 0.1, 0.1, 0.05);
            level.playSound(null, at.x, at.y, at.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8f, 1.3f);
            w.hp -= damageOf(proj);
            proj.discard();
            int need = (int) m.number("charges_for_stun", 5);
            if (w.charges < need && ++w.charges == need) {
                level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6f, 2f);
            }
            if (w.hp <= 0) {
                w.hp = 0;
                w.broken = true;
                level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
                p.displayClientMessage(Component.translatable("message.rites_and_paths.aegis_broken"), true);
                return;
            }
        }
        // Los enemigos no pasan: se les empuja hacia fuera del muro.
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> Hostility.hostile(p, e))) {
            Vec3 rel = e.position().subtract(o);
            double fe = rel.dot(f);
            if (fe < d - 0.9 || fe > d + 0.7 || Math.abs(rel.dot(r)) > half + e.getBbWidth() / 2 || rel.y > height || rel.y < -1) continue;
            Vec3 v = e.getDeltaMovement();
            e.setDeltaMovement(f.x * 0.45, Math.max(v.y, 0.05), f.z * 0.45);
            e.hurtMarked = true;
        }
        if (now % 3 == 0) {
            for (double x = -half; x <= half + 1e-3; x += 0.8) {
                for (double y = 0.2; y <= height; y += 0.7) {
                    Vec3 at = o.add(f.scale(d)).add(r.scale(x)).add(0, y, 0);
                    level.sendParticles(LIGHT, at.x, at.y, at.z, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    /** Cúpula del Baluarte: para todos los proyectiles enemigos que entran y echa fuera a los enemigos. */
    private static void dome(ServerPlayer p, long now) {
        ServerLevel level = p.serverLevel();
        double radius = AbilityService.number(AbilityService.params(DOME), "dome_radius", 3);
        Vec3 c = p.position().add(0, 1, 0);
        AABB box = p.getBoundingBox().inflate(radius + 6);
        for (Projectile proj : level.getEntitiesOfClass(Projectile.class, box)) {
            Entity owner = proj.getOwner();
            if (owner == p || (owner != null && Allies.isAlly(p, owner))) continue;
            double a = proj.position().distanceTo(c), b = proj.position().add(proj.getDeltaMovement()).distanceTo(c);
            if (a >= radius - 0.3 && b < radius + 0.3 && b < a) {
                level.sendParticles(ParticleTypes.END_ROD, proj.getX(), proj.getY(), proj.getZ(), 6, 0.1, 0.1, 0.1, 0.05);
                proj.discard();
            }
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> Hostility.hostile(p, e))) {
            Vec3 out = e.position().add(0, e.getBbHeight() / 2, 0).subtract(c);
            if (out.length() > radius + 0.5 || out.lengthSqr() < 1.0E-4) continue;
            out = out.multiply(1, 0, 1).normalize();
            e.setDeltaMovement(out.x * 0.6, 0.15, out.z * 0.6);
            e.hurtMarked = true;
        }
        if (now % 4 == 0) {
            for (int i = 0; i < 24; i++) {
                double th = Math.PI * 2 * i / 24;
                for (double ph = 0.2; ph < Math.PI / 2; ph += 0.45) {
                    double x = c.x + Math.cos(th) * Math.cos(ph) * radius, z = c.z + Math.sin(th) * Math.cos(ph) * radius;
                    level.sendParticles(LIGHT, x, c.y - 1 + Math.sin(ph) * radius, z, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    private static float damageOf(Projectile proj) {
        if (proj instanceof AbstractArrow arrow) return (float) Math.max(1, Math.ceil(arrow.getBaseDamage() * arrow.getDeltaMovement().length()));
        return 4;
    }

    /** Con 5 cargas, el siguiente golpe cuerpo a cuerpo aturde. */
    @SubscribeEvent
    public void onHit(LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getSource().getDirectEntity() != p) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        Wall w = WALLS.get(p.getUUID());
        if (m == null || w == null || w.charges < (int) m.number("charges_for_stun", 5)) return;
        w.charges = 0;
        CombatAbilities.stun(event.getEntity(), (int) Math.round(m.number("stun_seconds", 1) * 20));
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        WALLS.remove(event.getEntity().getUUID());
    }
}
