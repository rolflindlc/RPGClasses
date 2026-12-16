package io.github.rpgclasses.content.paladin;

import com.google.gson.JsonObject;
import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.content.ClassFx;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.DebugLog;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Protector (Paladín, sustituye a la Égida Proyectada con el id {@code blessed_guardian}; rework del 16-12-2026).
 * <ul>
 *   <li><b>Égida Sagrada:</b> absorción (corazones dorados) de una fracción de la vida máxima que se rellena entera tras
 *       unos segundos sin recibir daño. Solo sube la absorción hasta su tope: nunca quita la de otras fuentes.</li>
 *   <li><b>Custodia</b> (habilidad activa): mirando a un aliado lo custodias (1; 2 en el nivel 10; al pasar del máximo
 *       se suelta el más antiguo). Mirando a un custodiado lo sueltas; mirando a nada, los sueltas a todos. Mientras esté
 *       cerca, una parte del daño que recibe te llega a ti como daño normal: lo reducen tu armadura y tus defensas
 *       (y tu Égida lo absorbe primero).</li>
 *   <li><b>Baluarte Compartido</b> (hito 5): el Baluarte protege también a los custodiados cercanos y saltas junto al
 *       más lejano de ellos.</li>
 *   <li>Contrapartida: menos daño infligido ({@link #damageDealtFactor}).</li>
 * </ul>
 */
public final class Protector {
    public static final String MECH = "protector";
    public static final String WARD = Ids.NS + ":ward";
    public static final String SHARED = Ids.NS + ":shared_bulwark";
    /** Daño que el Protector recibe en lugar de su custodiado (lo reduce su armadura; no dispara efectos de clase). */
    public static final ResourceKey<DamageType> GUARDED = ResourceKey.create(Registries.DAMAGE_TYPE, RpgClasses.id("guarded"));

    private static final class Guard {
        final List<UUID> wards = new ArrayList<>();
        /** Absorción que puso la Égida (la parte de otras fuentes no se toca). */
        float own;
        long lastHurt = Long.MIN_VALUE / 2;
    }

    private static final Map<UUID, Guard> GUARDS = SessionState.track(new HashMap<>());
    /** Custodiado → Protector (cada aliado tiene como mucho un Protector: el último que lo custodió). */
    private static final Map<UUID, UUID> WARDED_BY = SessionState.track(new HashMap<>());
    /** Se está pasando daño a un Protector ahora mismo (evita cadenas entre Protectores). */
    private static boolean redirecting;

    public Protector() {}

    public static void register() {
        AbilityService.register(WARD, Protector::press);
    }

    // ------------------------------------------------------------------ Custodia

    private static boolean press(ServerPlayer player, JsonObject p) {
        ActiveMechanic m = MechanicService.find(player, MECH);
        if (m == null) return false;
        Guard g = GUARDS.computeIfAbsent(player.getUUID(), k -> new Guard());
        LivingEntity target = io.github.rpgclasses.rogue.FaceChanger.lookedAt(player, AbilityService.number(p, "cast_range", 16));
        if (target == null || !Allies.isAlly(player, target) || target == player) {
            if (target == null && !g.wards.isEmpty()) {
                for (UUID id : new ArrayList<>(g.wards)) release(player, g, id);
                player.displayClientMessage(Component.translatable("msg.rites_and_paths.ward.released_all"), true);
            } else {
                player.displayClientMessage(Component.translatable("msg.rites_and_paths.ward.no_target"), true);
            }
            return false;
        }
        if (g.wards.contains(target.getUUID())) {
            release(player, g, target.getUUID());
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.ward.released", target.getDisplayName()), true);
            return true;
        }
        int max = Math.max(1, (int) Math.floor(m.number("max_wards", 1) + 1.0E-6));
        while (g.wards.size() >= max) release(player, g, g.wards.get(0));
        UUID previous = WARDED_BY.put(target.getUUID(), player.getUUID());
        if (previous != null && !previous.equals(player.getUUID())) {
            Guard other = GUARDS.get(previous);
            if (other != null) other.wards.remove(target.getUUID());
        }
        g.wards.add(target.getUUID());
        ClassFx.line(player, target, ClassFx.GOLD, 16);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8f, 1.5f);
        player.displayClientMessage(Component.translatable("msg.rites_and_paths.ward.linked", target.getDisplayName()), true);
        if (target instanceof ServerPlayer ally) {
            ally.displayClientMessage(Component.translatable("msg.rites_and_paths.ward.protected", player.getDisplayName()), true);
        }
        DebugLog.event(player, "Protector", "custodia a {}", DebugLog.describe(target));
        return true;
    }

    private static void release(ServerPlayer player, Guard g, UUID id) {
        g.wards.remove(id);
        WARDED_BY.remove(id, player.getUUID());
    }

    private static LivingEntity find(ServerLevel level, UUID id) {
        Entity e = level.getEntity(id);
        return e instanceof LivingEntity le && le.isAlive() ? le : null;
    }

    // ------------------------------------------------------------------ Égida Sagrada

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(p, MECH);
        if (m == null) {
            Guard old = GUARDS.remove(p.getUUID());
            if (old != null) {
                for (UUID id : old.wards) WARDED_BY.remove(id, p.getUUID());
                p.setAbsorptionAmount(Math.max(0, p.getAbsorptionAmount() - Math.min(old.own, p.getAbsorptionAmount())));
            }
            return;
        }
        if (!p.isAlive()) return;
        Guard g = GUARDS.computeIfAbsent(p.getUUID(), k -> new Guard());
        long now = p.level().getGameTime();
        g.own = Math.min(g.own, p.getAbsorptionAmount());
        float cap = (float) (p.getMaxHealth() * m.number("aegis_fraction", 0.1));
        if (now - g.lastHurt >= m.number("aegis_recharge_seconds", 5) * 20 && g.own < cap - 0.01f) {
            float add = cap - g.own;
            p.setAbsorptionAmount(p.getAbsorptionAmount() + add);
            g.own = cap;
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7f, 1.6f);
            ClassFx.burst(p, ClassFx.GOLD, 10, 0.02);
        }
        if (now % 10 == 0 && !g.wards.isEmpty()) {
            double range = m.number("ward_range", 12);
            for (UUID id : g.wards) {
                LivingEntity ward = find(p.serverLevel(), id);
                if (ward != null && ward.distanceToSqr(p) <= range * range) ClassFx.line(p, ward, ClassFx.GOLD, 6);
            }
        }
    }

    // ------------------------------------------------------------------ daño

    /** Daño recibido por un custodiado: una parte pasa al Protector (antes de la armadura del custodiado). */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onWardHurt(LivingHurtEvent event) {
        if (redirecting || event.getAmount() <= 0 || WARDED_BY.isEmpty()) return;
        LivingEntity ward = event.getEntity();
        UUID protectorId = WARDED_BY.get(ward.getUUID());
        if (protectorId == null || !(ward.level() instanceof ServerLevel level)) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(GUARDED)
                || source.is(io.github.rpgclasses.cleric.BloodBond.BOND_DAMAGE)) return;
        if (!(level.getPlayerByUUID(protectorId) instanceof ServerPlayer protector) || protector == ward || !protector.isAlive()) return;
        if (source.getEntity() == protector) return;
        ActiveMechanic m = MechanicService.find(protector, MECH);
        if (m == null) return;
        double range = m.number("ward_range", 12);
        if (protector.distanceToSqr(ward) > range * range) return;
        float moved = (float) (event.getAmount() * m.number("redirect_fraction", 0.3));
        if (moved <= 0) return;
        event.setAmount(event.getAmount() - moved);
        DamageSource guarded = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(GUARDED),
                source.getDirectEntity(), source.getEntity());
        redirecting = true;
        try {
            int prev = protector.invulnerableTime;
            protector.invulnerableTime = 0;
            protector.hurt(guarded, moved);
            protector.invulnerableTime = Math.max(prev, protector.invulnerableTime);
        } finally {
            redirecting = false;
        }
        if (level.getGameTime() % 4 == 0) ClassFx.line(ward, protector, ClassFx.GOLD, 8);
        DebugLog.event(protector, "Protector", "recibe {} del daño de {}", moved, DebugLog.describe(ward));
    }

    /** Cualquier daño que recibe el Protector retrasa la recarga de su Égida. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onProtectorHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0 || !(event.getEntity() instanceof ServerPlayer p)) return;
        Guard g = GUARDS.get(p.getUUID());
        if (g != null) g.lastHurt = p.level().getGameTime();
    }

    /** Contrapartida del Protector: multiplicador del daño que inflige con armas y proyectiles. */
    public static double damageDealtFactor(ServerPlayer attacker) {
        ActiveMechanic m = MechanicService.find(attacker, MECH);
        return m == null ? 1 : Math.max(0, 1 - m.number("damage_penalty", 0.15));
    }

    // ------------------------------------------------------------------ Baluarte Compartido

    public static void onBulwark(ServerPlayer p, int ticks) {
        if (!AbilityService.has(p, SHARED) || MechanicService.find(p, MECH) == null) return;
        Guard g = GUARDS.get(p.getUUID());
        if (g == null || g.wards.isEmpty()) return;
        double range = AbilityService.number(AbilityService.params(SHARED), "leap_range", 12);
        LivingEntity farthest = null;
        for (UUID id : g.wards) {
            LivingEntity ward = find(p.serverLevel(), id);
            if (ward == null || ward.distanceToSqr(p) > range * range) continue;
            if (ward instanceof ServerPlayer ally) ally.addEffect(new MobEffectInstance(ModEffects.BULWARK.get(), ticks, 0));
            else ward.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, ticks, 1)); // mascotas: −40 %
            ClassFx.burst(ward, ClassFx.SHIELD, 20, 0.05);
            if (farthest == null || ward.distanceToSqr(p) > farthest.distanceToSqr(p)) farthest = ward;
        }
        if (farthest != null && farthest.distanceToSqr(p) > 9 && farthest.level() == p.level()) {
            ClassFx.line(p, farthest, ClassFx.GOLD, 16);
            p.teleportTo(farthest.getX(), farthest.getY(), farthest.getZ());
            p.fallDistance = 0;
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6f, 1.4f);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        Guard g = GUARDS.remove(id);
        if (g != null) for (UUID w : g.wards) WARDED_BY.remove(w, id);
        UUID by = WARDED_BY.remove(id);
        if (by != null && GUARDS.get(by) != null) GUARDS.get(by).wards.remove(id);
    }
}
