package io.github.rpgclasses.content;

import com.google.gson.JsonObject;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import io.github.rpgclasses.registry.ModAttributes;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.MechanicService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.core.particles.ParticleTypes;
import io.github.rpgclasses.content.race.Races;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Subclases del Monje (rev. 2.7d) y la Marcha Elemental de Paso Ligero:
 * <ul>
 *   <li>Danza Aérea (id {@code breeze_master}; adenda de subclases del 29-11-2026, 3.1) — en Agua los golpes levantan al
 *       enemigo; en el aire cada golpe te deja flotando y suma daño; agachado en el aire lo estrellas contra el suelo.
 *       Impulso de Viento: dash horizontal en el aire.</li>
 *   <li>Palma Pesada — empuje desarmado (atributo unarmed_knockback) y Puño de Inhabilitación ({@code disabling_fist}).</li>
 *   <li>Fusión Elemental (id {@code triworld_guardian}) — en {@code MonkCharges} y {@code content.monk.ElementalFusion}.</li>
 *   <li>Paso Ligero (Nivel Total 30): caminar sobre el agua, y sobre la lava en Postura de Fuego. El movimiento es del cliente.</li>
 * </ul>
 */
public final class MonkSubclasses {
    public static final String WIND_DASH = Ids.NS + ":wind_dash";
    public static final String DISABLING_FIST = "disabling_fist";
    public static final String AERIAL = "aerial_dance";
    private static final UUID FLOAT_ID = UUID.fromString("2b7d0c4e-61a9-4f83-9d2e-5c8a1f3b7e04");

    /** Danza Aérea: golpes seguidos en el aire y hasta cuándo flota. */
    private static final class Air {
        int hits;
        long floatUntil;
    }

    private static final Map<UUID, Air> AIR = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Golpes de este tic que levantan o estrellan al objetivo (se aplica al final del tic, tras el empuje vanilla). */
    private static final Map<LivingEntity, Double> LAUNCH = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    private static final String TAG_FIST_UNTIL = "rites_and_paths.disabling_fist.";
    /** Golpe desarmado de este tick: el empuje se multiplica en LivingKnockBackEvent. */
    private static final Map<Integer, Double> KNOCKBACK = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    public static void register() {
        AbilityService.register(WIND_DASH, MonkSubclasses::windDash);
    }

    // --- Impulso de Viento ---

    private static boolean windDash(ServerPlayer player, JsonObject p) {
        if (player.onGround() || player.isInWater() || player.isPassenger() || player.getAbilities().flying) return false;
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0, look.z);
        if (flat.lengthSqr() < 1.0E-4) return false;
        double speed = AbilityService.number(p, "dash_speed", 1.3); // [MEDIR] ~6 bloques
        player.setDeltaMovement(flat.normalize().scale(speed).add(0, 0.12, 0));
        player.hurtMarked = true;
        player.resetFallDistance();
        // Con 1 carga, la recarga es un cooldown normal.
        AbilityService.setCooldown(player, WIND_DASH, AbilityService.ticks(p, "recharge_seconds", 10));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.PLAYERS, 1.0f, 1.4f);
        return true;
    }

    // --- Golpes desarmados ---

    public static final String CHARGED_PALM = "charged_palm";
    public static final String IMPACT = "palm_impact";

    /** Palma Pesada: ticks seguidos agachado (carga del Golpe Cargado). */
    private static final Map<UUID, Integer> CROUCH = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Objetivos lanzados por la Palma: pueden chocar contra un bloque u otro enemigo durante un momento. */
    private record Thrown(UUID attacker, long until, double hit) {}
    private static final Map<Integer, Thrown> THROWN = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    /**
     * Llamado por DamagePipeline tras un golpe desarmado del Monje. Devuelve el factor de daño (Golpe Cargado de
     * Palma Pesada) y prepara el empuje y el Impacto.
     */
    public static double onUnarmedHit(ServerPlayer attacker, LivingEntity target, double hit) {
        double factor = 1;
        double knock = ModAttributes.value(attacker, ModAttributes.UNARMED_KNOCKBACK);

        // Golpe Cargado: agachado, la palma se carga hasta 1 s; más daño y empuje, y a carga completa rompe la guardia.
        ActiveMechanic charged = MechanicService.find(attacker, CHARGED_PALM);
        if (charged != null && attacker.isShiftKeyDown()) {
            double f = Math.min(1, CROUCH.getOrDefault(attacker.getUUID(), 0) / (charged.number("charge_seconds", 1) * 20));
            CROUCH.put(attacker.getUUID(), 0);
            if (f > 0.1) {
                factor *= 1 + f * charged.number("damage_bonus", 0.5);
                knock = (1 + knock) * (1 + f * charged.number("knockback_bonus", 1.0)) - 1;
                ClassFx.burst(target, ParticleTypes.CLOUD, (int) (6 + 14 * f), 0.15);
                attacker.level().playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1f, 0.6f);
                if (f >= 1 && target instanceof Player blocker && blocker.isBlocking()) {
                    blocker.disableShield(true); // rompe la guardia
                }
            }
        }
        if (knock > 0) KNOCKBACK.put(target.getId(), 1 + knock);

        // Impacto: el objetivo lanzado que choca contra un bloque o un enemigo recibe daño y queda aturdido.
        ActiveMechanic impact = MechanicService.find(attacker, IMPACT);
        if (impact != null && target.isAlive() && !Races.isBoss(target)) {
            THROWN.put(target.getId(), new Thrown(attacker.getUUID(),
                    attacker.level().getGameTime() + Math.round(impact.number("window_seconds", 1) * 20), hit * factor));
        }

        ActiveMechanic aerial = MechanicService.find(attacker, AERIAL);
        if (aerial != null) factor *= aerialDance(attacker, target, hit * factor, aerial);
        return factor;
    }

    /**
     * Danza Aérea: en el suelo −15 %; en Agua el golpe levanta al enemigo (los jefes no); en el aire cada golpe suma daño
     * (hasta +40 %) y te deja flotando un momento; agachado en el aire lo estrella contra el suelo con daño por altura.
     */
    private static double aerialDance(ServerPlayer attacker, LivingEntity target, double hit, ActiveMechanic m) {
        long now = attacker.level().getGameTime();
        Air air = AIR.computeIfAbsent(attacker.getUUID(), k -> new Air());
        if (attacker.onGround()) {
            air.hits = 0;
            if ("water".equals(stance(attacker)) && !Races.isBoss(target)) LAUNCH.put(target, m.number("launch_velocity", 0.55));
            return 1 + m.number("ground_penalty", -0.15);
        }
        if (attacker.isShiftKeyDown() && !Races.isBoss(target)) {
            double height = heightAboveGround(target);
            double slam = Math.min(m.number("slam_max", 8), height * m.number("slam_per_block", 1));
            LAUNCH.put(target, -1.6);
            air.hits = 0;
            ClassFx.burst(target, ParticleTypes.EXPLOSION, 1, 0);
            attacker.level().playSound(null, target.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.3f);
            return hit <= 0 ? 1 : (hit + slam) / hit;
        }
        air.hits++;
        air.floatUntil = now + Math.round(m.number("float_seconds", 0.5) * 20);
        floating(attacker, true);
        Vec3 v = attacker.getDeltaMovement();
        attacker.setDeltaMovement(v.x, Math.max(v.y, 0.05), v.z);
        attacker.hurtMarked = true;
        if ("water".equals(stance(attacker)) && !Races.isBoss(target)) LAUNCH.put(target, 0.3);
        return 1 + Math.min(m.number("air_max_bonus", 0.4), air.hits * m.number("air_per_hit", 0.08));
    }

    private static double heightAboveGround(LivingEntity e) {
        BlockPos pos = e.blockPosition();
        for (int i = 0; i < 12; i++) {
            BlockPos below = pos.below(i + 1);
            if (!e.level().getBlockState(below).getCollisionShape(e.level(), below).isEmpty()) return Math.max(0, e.getY() - (below.getY() + 1));
        }
        return 12;
    }

    /** Flotar: casi sin gravedad mientras dura (el atributo se sincroniza con el cliente, que es quien mueve al jugador). */
    private static void floating(ServerPlayer p, boolean on) {
        AttributeInstance gravity = p.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        if (gravity == null) return;
        boolean has = gravity.getModifier(FLOAT_ID) != null;
        if (on && !has) gravity.addTransientModifier(new AttributeModifier(FLOAT_ID, "rites_and_paths:aerial_float", -0.9,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
        else if (!on && has) gravity.removeModifier(FLOAT_ID);
    }

    /** Cada tic: los objetivos lanzados que chocan contra un bloque u otro enemigo sufren el Impacto. */
    @SubscribeEvent
    public void onImpactTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || THROWN.isEmpty()) return;
        var server = event.getServer();
        var it = THROWN.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Thrown t = e.getValue();
            ServerPlayer attacker = server.getPlayerList().getPlayer(t.attacker());
            if (attacker == null || attacker.level().getGameTime() > t.until()) {
                it.remove();
                continue;
            }
            if (!(attacker.level().getEntity(e.getKey()) instanceof LivingEntity target) || !target.isAlive()) {
                it.remove();
                continue;
            }
            LivingEntity other = null;
            for (LivingEntity o : attacker.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(0.2),
                    o -> o != target && o != attacker && CombatAbilities.canHit(attacker, o))) {
                other = o;
                break;
            }
            if (!target.horizontalCollision && other == null) continue;
            it.remove();
            impact(attacker, target, t.hit());
            if (other != null) impact(attacker, other, t.hit());
        }
    }

    private static void impact(ServerPlayer attacker, LivingEntity target, double hit) {
        ActiveMechanic m = MechanicService.find(attacker, IMPACT);
        if (m == null) return;
        float damage = (float) (m.number("flat_damage", 2) + hit * m.number("damage_fraction", 0.4));
        target.invulnerableTime = 0;
        target.hurt(attacker.damageSources().flyIntoWall(), damage);
        // Puño de Inhabilitación: ahora sale con cada Impacto (comparte el registro de aturdimientos, regla 6).
        ActiveMechanic fist = MechanicService.find(attacker, DISABLING_FIST);
        int ticks = (int) Math.round((fist != null ? fist.number("duration_seconds", 1.5) : m.number("stun_seconds", 1)) * 20);
        int icd = (int) Math.round((fist != null ? fist.number("icd_seconds", 6) : 6) * 20);
        if (MonkCharges.tryStun(attacker, target, icd)) {
            if (fist != null) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 1), attacker);
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, ticks, 0), attacker);
            }
            CombatAbilities.stun(target, ticks);
        }
        if (attacker.level() instanceof net.minecraft.server.level.ServerLevel level) {
            level.sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 1, 0, 0, 0, 0);
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 15, 0.4, 0.4, 0.4, 0.3);
        }
        attacker.level().playSound(null, target.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.6f, 0.7f);
    }

    @SubscribeEvent
    public void onKnockback(LivingKnockBackEvent event) {
        Double factor = KNOCKBACK.remove(event.getEntity().getId());
        if (factor != null) event.setStrength((float) (event.getStrength() * factor));
    }

    // --- Estado por postura (cada segundo) y lava ---

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        // Golpe Cargado: cuenta el tiempo agachado (con la mano vacía).
        if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && MechanicService.has(player, CHARGED_PALM)) {
            int c = CROUCH.merge(player.getUUID(), 1, Integer::sum);
            if (c == 20) player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5f, 0.6f);
        } else {
            CROUCH.remove(player.getUUID());
        }
        // Danza Aérea: al tocar el suelo se reinicia la racha; la flotación dura lo suyo.
        Air air = AIR.get(player.getUUID());
        if (air != null) {
            if (player.onGround()) air.hits = 0;
            if (player.level().getGameTime() >= air.floatUntil) floating(player, false);
        }
    }

    /** Marcha Elemental: sobre la lava en Postura de Fuego no hay daño de lava ni de quemadura. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        DamageSource s = event.getSource();
        if (!(s.is(DamageTypes.LAVA) || s.is(DamageTypes.ON_FIRE) || s.is(DamageTypes.IN_FIRE) || s.is(DamageTypes.HOT_FLOOR))) return;
        if (!AbilityService.has(player, MonkAbilities.LIGHT_STEP) || !"fire".equals(stance(player))) return;
        if (!nearLava(player)) return;
        event.setCanceled(true);
        player.clearFire();
    }

    private static boolean nearLava(Player p) {
        BlockPos feet = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
        return p.level().getFluidState(feet).is(FluidTags.LAVA) || p.level().getFluidState(feet.above()).is(FluidTags.LAVA)
                || p.isInLava();
    }

    /**
     * Movimiento de Marcha Elemental (cliente): sin agacharse, el jugador se queda sobre la superficie del agua
     * (y de la lava si {@code lava}). Agacharse permite hundirse.
     */
    public static void fluidWalk(Player p, boolean lava) {
        fluidWalk(p, true, lava);
    }

    /** Caminar sobre fluidos: agua y/o lava (Marcha Elemental, Caminalava del Infernal Fundidor). */
    public static void fluidWalk(Player p, boolean water, boolean lava) {
        if (p.isShiftKeyDown() || p.isPassenger() || p.getAbilities().flying || p.isFallFlying()) return;
        Vec3 v = p.getDeltaMovement();
        BlockPos at = BlockPos.containing(p.getX(), p.getY() + 0.05, p.getZ());
        BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.05, p.getZ());
        FluidState here = p.level().getFluidState(at);
        FluidState under = p.level().getFluidState(below);
        if (walkable(here, water, lava) && p.level().getFluidState(at.above()).isEmpty()) {
            // Metido un poco en el fluido: subir a la superficie.
            double surface = at.getY() + here.getHeight(p.level(), at);
            if (surface - p.getY() < 0.7) p.setDeltaMovement(v.x, Math.min(0.25, Math.max(v.y, surface - p.getY() + 0.02)), v.z);
            p.resetFallDistance();
        } else if (walkable(under, water, lava) && v.y <= 0) {
            double surface = below.getY() + under.getHeight(p.level(), below);
            if (p.getY() - surface < 0.1) {
                p.setDeltaMovement(v.x, 0, v.z);
                p.setOnGround(true);
                p.resetFallDistance();
            }
        }
    }

    private static boolean walkable(FluidState f, boolean water, boolean lava) {
        return !f.isEmpty() && ((water && f.is(FluidTags.WATER)) || (lava && f.is(FluidTags.LAVA)));
    }

    /** Postura actual ("none", "water", "stone", "fire"). */
    public static String stance(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return "none";
        int i = data.counters.getOrDefault(MonkAbilities.STANCE_COUNTER, 0);
        return i > 0 && i < MonkAbilities.STANCE_NAMES.length ? MonkAbilities.STANCE_NAMES[i] : "none";
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        KNOCKBACK.clear();
        // Danza Aérea: levantar o estrellar tras el empuje vanilla del golpe.
        LAUNCH.forEach((e, vy) -> {
            if (!e.isAlive()) return;
            Vec3 v = e.getDeltaMovement();
            e.setDeltaMovement(v.x * 0.3, vy, v.z * 0.3);
            e.hurtMarked = true;
        });
        LAUNCH.clear();
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        AIR.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer p) floating(p, false);
    }
}
