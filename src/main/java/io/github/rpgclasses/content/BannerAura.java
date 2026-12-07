package io.github.rpgclasses.content;

import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.MechanicService;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Rama Estandarte del Paladín (rev. 2.7c): aura alrededor del Paladín para él y sus aliados.
 * Se recalcula una vez por segundo. Las auras de varios Paladines no se apilan: cuenta el valor más alto de cada campo.
 * <ul>
 *   <li>Rama: +armadura y −duración de efectos negativos (la duración la aplica EffectRules).</li>
 *   <li>Estandarte de Guerra: +daño a los aliados (no al Paladín; lo aplica DamagePipeline).</li>
 *   <li>Estandarte de Vida (07-12-2026): guarda una parte del daño que reciben los aliados (no el Paladín) y se la
 *   devuelve como curación unos segundos después, si siguen vivos. Antes regeneraba como el Halo del Ángel.</li>
 * </ul>
 * Aliados = los jugadores que el Paladín tiene como aliados (sistema de aliados, /aliados) y las mascotas e
 * invocaciones suyas y de esos aliados.
 */
public final class BannerAura {
    public static final String AURA = "banner_aura";
    public static final String WAR = "war_banner";
    public static final String LIFE = "life_banner";
    private static final UUID ARMOR_ID = UUID.fromString("0f6b8d52-3c1e-4d9a-a8f1-6b2c9e0d4a71");
    /** No empieza por "rites_and_paths:" a propósito: StatEngine no debe borrarlo al recalcular. */
    private static final String ARMOR_NAME = "rites_and_paths_aura:banner";
    private static final int PERIOD_TICKS = 20;

    /** Lo que recibe un jugador del aura más fuerte que le alcanza. */
    public record Aura(double armor, double debuffDuration, double damage, double store, int delayTicks) {
        Aura max(Aura o) {
            return new Aura(Math.max(armor, o.armor), Math.min(debuffDuration, o.debuffDuration),
                    Math.max(damage, o.damage), Math.max(store, o.store), store >= o.store ? delayTicks : o.delayTicks);
        }
    }

    /** Curación diferida del Estandarte de Vida: a quién, cuánto y en qué tick. */
    private record Pending(LivingEntity target, float amount, long dueTick) {}
    private static final java.util.List<Pending> PENDING = io.github.rpgclasses.server.SessionState.track(new java.util.ArrayList<>());

    private static final Map<UUID, Aura> ACTIVE = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Entidades que reciben el aura (jugadores y mascotas), para quitársela al salir. */
    private static final Map<UUID, LivingEntity> HOLDERS = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    /** Aura que afecta al jugador ahora mismo (o null). */
    public static Aura of(LivingEntity player) {
        return ACTIVE.get(player.getUUID());
    }

    /** Cambio de duración de los efectos negativos por el aura (negativo = más cortos). */
    public static double debuffDurationChange(LivingEntity player) {
        Aura a = ACTIVE.get(player.getUUID());
        return a == null ? 0 : a.debuffDuration();
    }

    /** Estandarte de Guerra: bonus de daño del aliado. */
    public static double damageBonus(LivingEntity player) {
        Aura a = ACTIVE.get(player.getUUID());
        return a == null ? 0 : a.damage();
    }

    /** Estandarte de Vida: guarda la parte del daño recibido que se devolverá como curación. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public void onAllyDamaged(net.minecraftforge.event.entity.living.LivingDamageEvent event) {
        if (ACTIVE.isEmpty() || event.getAmount() <= 0) return;
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        Aura a = ACTIVE.get(victim.getUUID());
        if (a == null || a.store() <= 0) return;
        float amount = (float) (Math.min(event.getAmount(), victim.getHealth()) * a.store());
        if (amount > 0) PENDING.add(new Pending(victim, amount, victim.level().getGameTime() + Math.max(1, a.delayTicks())));
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (!PENDING.isEmpty()) deliverPending();
        if (server.getTickCount() % PERIOD_TICKS != 0) return;

        Map<UUID, Aura> next = new HashMap<>();
        Map<UUID, LivingEntity> holders = new HashMap<>();
        for (ServerPlayer paladin : server.getPlayerList().getPlayers()) {
            if (paladin instanceof FakePlayer || !paladin.isAlive() || paladin.isSpectator()) continue;
            ActiveMechanic aura = MechanicService.find(paladin, AURA);
            if (aura == null) continue;
            double radius = aura.number("radius", 8);
            double armor = aura.number("aura_armor", 0);
            double debuff = aura.number("aura_debuff_duration", 0);
            double allyDamage = MechanicService.number(paladin, WAR, "ally_damage", 0);
            ActiveMechanic life = MechanicService.find(paladin, LIFE);
            double store = life == null ? 0 : life.number("store_fraction", 0.15);
            int delay = life == null ? 0 : (int) Math.round(life.number("heal_delay_seconds", 3) * 20);
            for (LivingEntity target : io.github.rpgclasses.server.Allies.alliesAround(paladin, radius, true)) {
                boolean self = target == paladin;
                Aura given = new Aura(armor, debuff, self ? 0 : allyDamage, self ? 0 : store, delay);
                next.merge(target.getUUID(), given, Aura::max);
                holders.put(target.getUUID(), target);
            }
        }

        // Quitar el aura a quien ya no la recibe.
        for (Map.Entry<UUID, LivingEntity> old : HOLDERS.entrySet()) {
            if (!next.containsKey(old.getKey()) && old.getValue() != null) setArmor(old.getValue(), 0);
        }
        ACTIVE.clear();
        ACTIVE.putAll(next);
        HOLDERS.clear();
        HOLDERS.putAll(holders);
        for (Map.Entry<UUID, Aura> e : next.entrySet()) {
            LivingEntity p = holders.get(e.getKey());
            if (p == null || !p.isAlive()) continue;
            Aura a = e.getValue();
            setArmor(p, a.armor());
            p.addEffect(new MobEffectInstance(ModEffects.BANNER.get(), PERIOD_TICKS + 15, 0, true, false, true));
        }
    }

    /** Entrega las curaciones diferidas que ya tocan (si el aliado sigue vivo). */
    private static void deliverPending() {
        java.util.Iterator<Pending> it = PENDING.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            LivingEntity t = p.target();
            if (t.isRemoved() || !t.isAlive()) {
                it.remove();
                continue;
            }
            if (t.level().getGameTime() < p.dueTick()) continue;
            it.remove();
            // Un aliado caído (Milagro del Clérigo) no se cura con esto: lo levanta el Clérigo.
            if (io.github.rpgclasses.cleric.Miracle.isDowned(t)) continue;
            if (t.getHealth() < t.getMaxHealth()) {
                t.heal(p.amount());
                if (t.level() instanceof net.minecraft.server.level.ServerLevel level) {
                    level.sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, t.getX(), t.getY() + t.getBbHeight() + 0.3, t.getZ(), 1, 0.2, 0.1, 0.2, 0);
                }
            }
        }
    }

    /** Aliado del Paladín según el sistema de aliados (lista propia o mismo equipo de scoreboard). */
    public static boolean isAlly(ServerPlayer paladin, ServerPlayer other) {
        return io.github.rpgclasses.server.Allies.isAlly(paladin, other);
    }

    private static void setArmor(LivingEntity player, double fraction) {
        AttributeInstance armor = player.getAttribute(Attributes.ARMOR);
        if (armor == null) return;
        armor.removeModifier(ARMOR_ID);
        if (fraction != 0) {
            armor.addTransientModifier(new AttributeModifier(ARMOR_ID, ARMOR_NAME, fraction, AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        ACTIVE.remove(event.getEntity().getUUID());
        HOLDERS.remove(event.getEntity().getUUID());
    }

    /** Estandarte de Guerra en las mascotas (el de los jugadores lo aplica DamagePipeline). */
    @SubscribeEvent
    public void onPetHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (ACTIVE.isEmpty() || !(event.getSource().getEntity() instanceof LivingEntity pet) || pet instanceof net.minecraft.world.entity.player.Player) return;
        double war = damageBonus(pet);
        if (war != 0) event.setAmount((float) (event.getAmount() * (1 + war)));
    }
}
