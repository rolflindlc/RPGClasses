package io.github.rpgclasses.content;

import com.google.gson.JsonObject;
import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.MechanicService;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Habilidades de las clases base de Bárbaro y Paladín. Los efectos sobre el daño
 * (Baluarte, Furia Berserker, Guardia Firme, reducción de Provocación) se aplican en DamagePipeline.
 */
public final class CombatAbilities {
    public static final String TAUNT = Ids.NS + ":taunt";
    public static final String STEADY_GUARD = Ids.NS + ":steady_guard";
    public static final String BULWARK = Ids.NS + ":bulwark";
    public static final String BLOODTHIRST = Ids.NS + ":bloodthirst";
    public static final String CHARGE = Ids.NS + ":charge";
    public static final String BERSERKER_RAGE = Ids.NS + ":berserker_rage";
    /** Paladín (rev. 2.22): cada N golpes cuerpo a cuerpo añaden daño sagrado; más contra no-muertos y mobs del Nether. */
    public static final String DIVINE_SMITE = Ids.NS + ":divine_smite";
    private static final String SMITE_COUNTER = "divine_smite_hits";

    public static final TagKey<EntityType<?>> TAUNT_IMMUNE = TagKey.create(Registries.ENTITY_TYPE, RpgClasses.id("taunt_immune"));
    public static final TagKey<EntityType<?>> STUN_IMMUNE = TagKey.create(Registries.ENTITY_TYPE, RpgClasses.id("stun_immune"));

    /** Daño propio de Embestida: está en el tag no_proc, así que no recibe críticos ni otros bonus. */
    public static final ResourceKey<DamageType> CHARGE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, RpgClasses.id("charge"));

    /** Estado de una Embestida en curso. */
    private record Charging(int untilTick, Vec3 direction, double speed, Set<Integer> alreadyHit) {}

    private static final Map<UUID, Charging> CHARGING = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    private static final int CHARGE_WINDOW_TICKS = 12;
    private static final int STUN_TICKS = 40;

    public static void register() {
        AbilityService.register(TAUNT, CombatAbilities::taunt);
        AbilityService.register(BULWARK, CombatAbilities::bulwark);
        AbilityService.register(CHARGE, CombatAbilities::charge);
        AbilityService.register(BERSERKER_RAGE, CombatAbilities::berserkerRage);
        // Estampida (−25 %) y Carga Demoledora (+30 %) se multiplican: 20 s -> 15 s -> 19,5 s.
        AbilityService.registerCooldownModifier(CHARGE, player ->
                (1 + MechanicService.number(player, BarbarianPerks.CHARGE_UPGRADE, "cooldown_change", 0))
                        * (1 + MechanicService.number(player, BarbarianPerks.CRUSHING_CHARGE, "cooldown_change", 0)));
    }

    // --- Paladín ---

    private static boolean taunt(ServerPlayer player, JsonObject p) {
        double radius = AbilityService.number(p, "radius", 20);
        int slowTicks = AbilityService.ticks(p, "slow_seconds", 3);
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius),
                m -> m.isAlive() && !m.getType().is(TAUNT_IMMUNE) && !io.github.rpgclasses.server.Allies.isAlly(player, m))) {
            mob.setTarget(player);
            mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slowTicks, 0));
            mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, slowTicks, 0, false, false)); // quién ha caído en la provocación
            ClassFx.burst(mob, ParticleTypes.ANGRY_VILLAGER, 2, 0);
        }
        // Onda de la provocación: anillos que se abren.
        for (double r = 1.5; r <= Math.min(radius, 8); r += 1.5) ClassFx.ring(player, ParticleTypes.CRIT, r, 0.2, (int) (r * 8));
        player.addEffect(new MobEffectInstance(ModEffects.TAUNT_GUARD.get(), AbilityService.ticks(p, "reduction_seconds", 4), 0));
        sound(player, SoundEvents.RAVAGER_ROAR);
        return true;
    }

    private static boolean bulwark(ServerPlayer player, JsonObject p) {
        double t = subclassProgress(player);
        double seconds = lerp(AbilityService.number(p, "duration_min_seconds", 6), AbilityService.number(p, "duration_max_seconds", 8), t);
        int ticks = (int) Math.round(seconds * 20);
        player.addEffect(new MobEffectInstance(ModEffects.BULWARK.get(), ticks, 0));
        PaladinSubclasses.onBulwark(player, ticks);
        ClassFx.burst(player, ClassFx.SHIELD, 30, 0.05);
        ClassFx.ring(player, ParticleTypes.END_ROD, 1.2, 1.0, 16);
        sound(player, SoundEvents.SHIELD_BLOCK);
        return true;
    }

    /** Reducción de Baluarte: del mínimo al máximo según el nivel de subclase. */
    public static double bulwarkReduction(ServerPlayer player) {
        JsonObject p = AbilityService.params(BULWARK);
        return lerp(AbilityService.number(p, "damage_reduction_min", 0.4), AbilityService.number(p, "damage_reduction_max", 0.5),
                subclassProgress(player));
    }

    // --- Bárbaro ---

    private static boolean charge(ServerPlayer player, JsonObject p) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1.0E-4) return false; // mirando recto arriba o abajo
        // Velocidad inicial aproximada para recorrer la distancia configurada [MEDIR].
        double distance = AbilityService.number(p, "distance", 6)
                * (1 + MechanicService.number(player, BarbarianPerks.CHARGE_UPGRADE, "distance_bonus", 0));
        double speed = distance * 0.25;
        player.setDeltaMovement(flat.normalize().scale(speed).add(0, 0.15, 0));
        player.hurtMarked = true; // envía la velocidad al cliente
        CHARGING.put(player.getUUID(), new Charging(player.server.getTickCount() + CHARGE_WINDOW_TICKS, flat.normalize(), speed, new HashSet<>()));
        sound(player, SoundEvents.PLAYER_ATTACK_SWEEP);
        io.github.rpgclasses.gear.SetEffects.onBarbarianAbility(player, false);
        return true;
    }

    private static boolean berserkerRage(ServerPlayer player, JsonObject p) {
        player.addEffect(new MobEffectInstance(ModEffects.BERSERKER_RAGE.get(), AbilityService.ticks(p, "duration_seconds", 10), 0));
        // Rev. 2.7b: Debilidad I a los enemigos cercanos (hostiles, jugadores no aliados o mobs que le atacan).
        double radius = AbilityService.number(p, "weakness_radius", 6);
        int weaknessTicks = AbilityService.ticks(p, "weakness_seconds", 6);
        for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                t -> canHit(player, t) && t.distanceToSqr(player) <= radius * radius
                        && (t instanceof net.minecraft.world.entity.monster.Enemy || t instanceof net.minecraft.world.entity.player.Player
                            || (t instanceof Mob m && m.getTarget() == player)))) {
            e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, weaknessTicks, 0), player);
            ClassFx.burst(e, ParticleTypes.SMOKE, 6, 0.02);
        }
        ClassFx.burst(player, ClassFx.RED, 40, 0.1);
        ClassFx.ring(player, ClassFx.RED, radius, 0.2, 36);
        sound(player, SoundEvents.WOLF_GROWL);
        // Rev. 2.22: el grito hace huir a los mobs normales cercanos (no a los jefes ni a los jugadores).
        int fearTicks = AbilityService.ticks(p, "fear_seconds", 2);
        if (fearTicks > 0) {
            long until = player.level().getGameTime() + fearTicks;
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius),
                    m -> canHit(player, m) && m.distanceToSqr(player) <= radius * radius
                            && !m.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES))) {
                FEARED.put(mob.getUUID(), new Fear(player.getUUID(), until));
                flee(mob, player);
            }
        }
        io.github.rpgclasses.gear.SetEffects.onBarbarianAbility(player, true);
        return true;
    }

    /** Embestida: cada enemigo alcanzado durante la carga recibe daño, empuje y aturdimiento (una vez). */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        Charging charging = CHARGING.get(player.getUUID());
        if (charging == null) return;
        JsonObject p = AbilityService.params(CHARGE);
        float damage = (float) AbilityService.number(p, "hit_damage", 2);
        double knockback = AbilityService.number(p, "knockback_strength", 1.0);
        ActiveMechanic unstoppable = MechanicService.find(player, BarbarianPerks.UNSTOPPABLE_CHARGE);
        ActiveMechanic crushing = MechanicService.find(player, BarbarianPerks.CRUSHING_CHARGE);
        if (player.server.getTickCount() > charging.untilTick() || !player.isAlive()) {
            CHARGING.remove(player.getUUID());
            // Carga Demoledora: la carga termina con una onda de daño alrededor del Bárbaro.
            if (crushing != null && player.isAlive()) {
                double radius = crushing.number("wave_radius", 3);
                for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                        e -> canHit(player, e) && e.distanceToSqr(player) <= radius * radius)) {
                    if (damage > 0) target.hurt(chargeDamage(player), damage);
                    Vec3 away = target.position().subtract(player.position());
                    if (knockback > 0 && away.horizontalDistanceSqr() > 1.0E-4) target.knockback(knockback * 0.5, -away.x, -away.z);
                }
                ClassFx.ring(player, ParticleTypes.EXPLOSION, radius * 0.7, 0.3, 6);
                sound(player, SoundEvents.GENERIC_EXPLODE);
            }
            return;
        }
        Vec3 dir = charging.direction();
        player.serverLevel().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.2, player.getZ(), 3, 0.2, 0.1, 0.2, 0.01);
        // Carga Imparable: atraviesa (mantiene el impulso), 60 % del daño y sin aturdir.
        if (unstoppable != null) {
            Vec3 v = player.getDeltaMovement();
            double horizontal = Math.sqrt(v.x * v.x + v.z * v.z);
            if (horizontal < charging.speed()) {
                player.setDeltaMovement(dir.x * charging.speed(), v.y, dir.z * charging.speed());
                player.hurtMarked = true;
            }
        }
        float hitDamage = unstoppable == null ? damage : (float) (damage * unstoppable.number("damage_fraction", 0.6));
        int stunTicks = unstoppable != null ? 0 : (int) Math.round(STUN_TICKS * (crushing == null ? 1 : crushing.number("stun_factor", 2)));
        for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(0.8),
                e -> canHit(player, e))) {
            if (!charging.alreadyHit().add(target.getId())) continue;
            // Con la embestida del Centauro o el Baluarte del Juggernaut a la vez: cuenta solo el choque más fuerte.
            float dealt = RamOverlap.share(player, target, Math.max(hitDamage, 0.01f), RamOverlap.BARBARIAN);
            if (dealt <= 0) continue;
            if (hitDamage > 0) target.hurt(chargeDamage(player), Math.min(hitDamage, dealt));
            // knockback() empuja en sentido contrario al vector dado: se pasa la dirección de la carga invertida.
            if (knockback > 0 && unstoppable == null) target.knockback(knockback, -dir.x, -dir.z);
            if (stunTicks > 0) stun(target, stunTicks);
            ClassFx.burst(target, ParticleTypes.CRIT, 12, 0.2);
            if (unstoppable == null) {
                // Rev. 2.7f: la Embestida base se frena contra el primer enemigo y rebota un poco hacia atrás.
                double bounce = AbilityService.number(p, "bounce_strength", 0.4);
                player.setDeltaMovement(-dir.x * bounce, 0.2, -dir.z * bounce);
                player.hurtMarked = true;
                CHARGING.put(player.getUUID(), new Charging(player.server.getTickCount(), dir, charging.speed(), charging.alreadyHit()));
                sound(player, SoundEvents.SHIELD_BLOCK);
                break;
            }
        }
    }

    /** Objetivo válido para un efecto ofensivo del jugador: enemigo según el sistema de aliados. */
    public static boolean canHit(ServerPlayer player, LivingEntity e) {
        return io.github.rpgclasses.server.Allies.isEnemy(player, e);
    }

    public static DamageSource chargeDamage(ServerPlayer player) {
        return new DamageSource(player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(CHARGE_DAMAGE), player);
    }

    /** Sed de Sangre: curación al matar. */
    @SubscribeEvent
    public void onDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (event.getEntity() == player || !AbilityService.has(player, BLOODTHIRST)) return;
        if (AbilityService.remainingTicks(player, BLOODTHIRST) > 0) return;
        JsonObject p = AbilityService.params(BLOODTHIRST);
        player.heal((float) (player.getMaxHealth() * AbilityService.number(p, "heal_fraction", 0.1)));
        ClassFx.line(event.getEntity(), player, ClassFx.BLOOD, 8);
        ClassFx.burst(player, ParticleTypes.HEART, 3, 0);
        AbilityService.setCooldown(player, BLOODTHIRST, AbilityService.ticks(p, "icd_seconds", 1));
    }

    // ------------------------------------------------------------------ miedo (Furia Berserker, rev. 2.22)

    private record Fear(UUID from, long until) {}

    private static final Map<UUID, Fear> FEARED = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    /** El mob corre en dirección contraria al Bárbaro y deja de atacarle. */
    private static void flee(Mob mob, LivingEntity from) {
        if (mob.getTarget() == from) mob.setTarget(null);
        Vec3 away = mob.position().subtract(from.position()).multiply(1, 0, 1);
        if (away.lengthSqr() < 1.0e-4) away = new Vec3(1, 0, 0);
        Vec3 dest = mob.position().add(away.normalize().scale(8));
        mob.getNavigation().moveTo(dest.x, dest.y, dest.z, 1.4);
    }

    @SubscribeEvent
    public void onLivingTick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        if (FEARED.isEmpty() || !(event.getEntity() instanceof Mob mob) || mob.level().isClientSide) return;
        Fear fear = FEARED.get(mob.getUUID());
        if (fear == null) return;
        if (!mob.isAlive() || mob.level().getGameTime() > fear.until()) {
            FEARED.remove(mob.getUUID());
            return;
        }
        if (mob.tickCount % 5 == 0 && mob.level() instanceof net.minecraft.server.level.ServerLevel level
                && level.getEntity(fear.from()) instanceof LivingEntity from) flee(mob, from);
    }

    /** Castigo Divino: cada {@code every_hits} golpes cuerpo a cuerpo, fracción del golpe como daño sagrado extra. */
    public static double divineSmiteBonus(ServerPlayer attacker, LivingEntity target) {
        if (!AbilityService.has(attacker, DIVINE_SMITE)) return 0;
        PlayerClassData data = PlayerClassDataProvider.get(attacker);
        if (data == null) return 0;
        JsonObject p = AbilityService.params(DIVINE_SMITE);
        int every = Math.max(1, (int) Math.round(AbilityService.number(p, "every_hits", 4)));
        int hits = data.counters.getOrDefault(SMITE_COUNTER, 0) + 1;
        if (hits < every) {
            data.counters.put(SMITE_COUNTER, hits);
            return 0;
        }
        data.counters.remove(SMITE_COUNTER);
        double bonus = AbilityService.number(p, "damage_bonus", 0.4);
        if (target.getMobType() == net.minecraft.world.entity.MobType.UNDEAD || target.getType().is(PaladinPerks.NETHER_MOBS)) {
            bonus *= AbilityService.number(p, "undead_nether_multiplier", 2);
        }
        if (attacker.level() instanceof net.minecraft.server.level.ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 10, 0.25, 0.4, 0.25, 0.04);
            level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.9f, 1.4f);
        }
        return bonus;
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        CHARGING.remove(event.getEntity().getUUID());
    }

    // --- Utilidades ---

    /**
     * Aturdimiento real de Epic Fight (lo pone EpicFightCompat si el mod está instalado). Devuelve false si la
     * criatura no tiene parche de Epic Fight o animación de aturdimiento: entonces se usa el simulado.
     */
    public static java.util.function.BiPredicate<LivingEntity, Integer> epicFightStun;
    /** Guardia de Epic Fight (la pone EpicFightCompat si el mod está): en modo combate no se usa el escudo vanilla. */
    public static java.util.function.Predicate<net.minecraft.world.entity.player.Player> epicFightGuard;

    /**
     * ¿Se está cubriendo? El escudo vanilla levantado o, con Epic Fight en modo combate, su habilidad de guardia
     * (Guardia, Guardia de Impacto o Parada), que no pasa por {@code isBlocking()}.
     */
    public static boolean guarding(net.minecraft.world.entity.player.Player player) {
        return player.isBlocking() || (epicFightGuard != null && epicFightGuard.test(player));
    }

    /**
     * Aturdimiento de las habilidades (Embestida, Puño de Inhabilitación, Piedra del Monje): con Epic Fight, su
     * estado de aturdimiento real; sin él, casi inmóvil y sin fuerza durante unos instantes.
     */
    public static void stun(LivingEntity target, int ticks) {
        if (target.getType().is(STUN_IMMUNE) || ticks <= 0) return;
        if (target instanceof Mob mob) mob.getNavigation().stop();
        if (epicFightStun != null && epicFightStun.test(target, ticks)) return;
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 2));
    }

    /**
     * Impide saltar durante {@code ticks}. Solo a jugadores: Salto 128 llega a su cliente como un byte con signo (−128) y
     * le quita el salto, pero en el servidor el nivel sigue siendo 128, y un mob (que salta en el servidor) saldría
     * disparado por los aires. A los mobs basta con la Lentitud del enraizamiento.
     */
    public static void preventJump(LivingEntity target, int ticks, boolean visible) {
        if (!(target instanceof net.minecraft.world.entity.player.Player) || ticks <= 0) return;
        target.addEffect(new MobEffectInstance(MobEffects.JUMP, ticks, 128, false, visible, visible));
    }

    /** 0 sin subclase, 1 con la subclase al nivel 10. */
    private static double subclassProgress(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data == null ? 0 : Math.min(1.0, data.state.subclassLevel / 10.0);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static void sound(ServerPlayer player, net.minecraft.sounds.SoundEvent sound) {
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 1.0f, 1.0f);
    }
}
