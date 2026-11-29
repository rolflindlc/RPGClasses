package io.github.rpgclasses.content;

import com.google.gson.JsonObject;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.MechanicService;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.common.ForgeMod;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Subclases del Paladín (adenda de subclases del 29-11-2026):
 * <ul>
 *   <li>Tierra Consagrada (id {@code unyielding_bastion}) — {@link io.github.rpgclasses.content.paladin.ConsecratedGround}.</li>
 *   <li>Égida Proyectada (id {@code blessed_guardian}) — {@link io.github.rpgclasses.content.paladin.ProjectedAegis}.</li>
 *   <li>Juggernaut de Carga — Impulso (mecánica {@code juggernaut_momentum}) y Baluarte de Embestida: Velocidad III,
 *       carrera forzada (cliente), arrastra a los enemigos delante del escudo y los estampa contra las paredes.</li>
 * </ul>
 * Los ids de las dos primeras se conservan para no perder el nivel de subclase de quien ya la tenía.
 */
public final class PaladinSubclasses {
    public static final String CHARGING_BULWARK = Ids.NS + ":charging_bulwark";
    public static final String MOMENTUM = "juggernaut_momentum";
    private static final UUID CHARGE_STEP_ID = UUID.fromString("3c1f6e2a-8b47-4d5e-9a02-7f4b1c8d6e93");

    /** Impulso del Juggernaut: valor 0..1 y dirección de la marcha. */
    private static final class Momentum {
        double value;
        Vec3 dir;
        final Map<Integer, Long> shoved = new HashMap<>();
    }

    private static final Map<UUID, Momentum> MOMENTUM_STATE = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Embestida: enemigos que lleva delante el escudo (id → tic en que se cogieron), por Paladín. */
    private static final Map<UUID, Map<Integer, Long>> CARRIED = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Baluarte de Embestida: último tick en que cada entidad fue arrollada, por Paladín. */
    private static final Map<UUID, Map<Integer, Long>> TRAMPLED = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    /** Llamado al activar Baluarte (ya aplicado su efecto). */
    public static void onBulwark(ServerPlayer player, int ticks) {
        io.github.rpgclasses.content.paladin.ConsecratedGround.onBulwark(player, ticks);
        io.github.rpgclasses.content.paladin.ProjectedAegis.onBulwark(player, ticks);
        if (AbilityService.has(player, CHARGING_BULWARK)) {
            int level = (int) AbilityService.number(AbilityService.params(CHARGING_BULWARK), "speed_level", 3);
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, Math.max(0, level - 1)));
            player.addEffect(new MobEffectInstance(ModEffects.CHARGING_BULWARK.get(), ticks, 0));
            TRAMPLED.remove(player.getUUID());
            CARRIED.remove(player.getUUID());
        }
    }

    // ------------------------------------------------------------------ Impulso (Juggernaut)

    /**
     * Impulso: andar o correr en línea recta lo sube hasta 1 en {@code build_seconds}; girar más de {@code turn_degrees}
     * de golpe o pararse lo pierde (las curvas suaves no, porque la dirección de referencia sigue a la marcha).
     */
    private static void momentumTick(ServerPlayer player, ActiveMechanic m) {
        Momentum mo = MOMENTUM_STATE.computeIfAbsent(player.getUUID(), k -> new Momentum());
        Vec3 move = new Vec3(player.getX() - player.xo, 0, player.getZ() - player.zo);
        double speed = move.length();
        if (speed < 0.06 || player.isPassenger() || player.getAbilities().flying) {
            mo.value = Math.max(0, mo.value - 0.1);
            if (mo.value == 0) mo.dir = null;
            return;
        }
        Vec3 d = move.normalize();
        if (mo.dir != null && Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, d.dot(mo.dir))))) > m.number("turn_degrees", 45)) {
            mo.value = 0;
            mo.dir = d;
        }
        mo.dir = mo.dir == null ? d : mo.dir.scale(0.8).add(d.scale(0.2)).normalize();
        double before = mo.value;
        mo.value = Math.min(1, mo.value + 1 / (m.number("build_seconds", 2) * 20));
        net.minecraft.server.level.ServerLevel level = player.serverLevel();
        if (before < 1 && mo.value >= 1) {
            level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAVAGER_STEP, SoundSource.PLAYERS, 0.8f, 0.8f);
        }
        if (mo.value < m.number("shove_threshold", 0.5)) return;
        if (player.tickCount % 4 == 0) {
            level.sendParticles(ParticleTypes.CLOUD, player.getX() - mo.dir.x * 0.6, player.getY() + 0.1, player.getZ() - mo.dir.z * 0.6,
                    2, 0.2, 0.05, 0.2, 0.01);
        }
        // Aparta a los mobs que se cruzan (empujón lateral, sin daño). Los jefes no.
        long now = level.getGameTime();
        Vec3 side = new Vec3(-mo.dir.z, 0, mo.dir.x);
        double strength = m.number("shove_strength", 0.5);
        net.minecraft.world.phys.AABB ahead = player.getBoundingBox().move(mo.dir.scale(0.8)).inflate(0.4, 0, 0.4);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, ahead, e -> CombatAbilities.canHit(player, e) && !io.github.rpgclasses.content.race.Races.isBoss(e))) {
            Long last = mo.shoved.get(e.getId());
            if (last != null && now - last < 10) continue;
            mo.shoved.put(e.getId(), now);
            double sign = e.position().subtract(player.position()).dot(side) >= 0 ? 1 : -1;
            Vec3 v = side.scale(sign * strength).add(mo.dir.scale(0.15));
            e.setDeltaMovement(v.x, Math.max(e.getDeltaMovement().y, 0.1), v.z);
            e.hurtMarked = true;
        }
        mo.shoved.values().removeIf(t -> now - t > 40);
    }

    /** Impulso actual (0..1) del Juggernaut. */
    public static double momentum(ServerPlayer player) {
        Momentum mo = MOMENTUM_STATE.get(player.getUUID());
        return mo == null ? 0 : mo.value;
    }

    /** Golpe cuerpo a cuerpo con Impulso: hasta +40 % según el impulso, y lo gasta. */
    @SubscribeEvent
    public void onMomentumHit(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || event.getSource().getDirectEntity() != player) return;
        ActiveMechanic m = MechanicService.find(player, MOMENTUM);
        Momentum mo = MOMENTUM_STATE.get(player.getUUID());
        if (m == null || mo == null || mo.value < m.number("shove_threshold", 0.5)) return;
        event.setAmount((float) (event.getAmount() * (1 + m.number("hit_bonus", 0.4) * mo.value)));
        mo.value = 0;
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.5f, 0.7f);
    }

    /** Baluarte de Embestida: daño y empuje en área a lo que el Paladín arrolla mientras corre. */
    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        ActiveMechanic jm = MechanicService.find(player, MOMENTUM);
        if (jm != null) momentumTick(player, jm);
        else MOMENTUM_STATE.remove(player.getUUID());
        boolean charging = player.hasEffect(ModEffects.CHARGING_BULWARK.get());
        chargeStep(player, charging);
        if (!charging) {
            TRAMPLED.remove(player.getUUID());
            CARRIED.remove(player.getUUID());
            return;
        }
        if (!player.isAlive()) return;
        player.setSprinting(true);
        JsonObject p = AbilityService.params(CHARGING_BULWARK);
        float damage = (float) AbilityService.number(p, "contact_damage", 3);
        double radius = AbilityService.number(p, "knockback_radius", 2.5);
        double strength = AbilityService.number(p, "knockback_strength", 1.0);
        long icd = (long) AbilityService.number(p, "hit_icd_ticks", 10);
        long now = player.level().getGameTime();
        chargeWind(player, now);
        smashBlocks(player, p);
        carry(player, p, now);

        List<LivingEntity> touched = player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(0.6),
                e -> CombatAbilities.canHit(player, e));
        if (touched.isEmpty()) return;
        Map<Integer, Long> hits = TRAMPLED.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
        boolean any = false;
        for (LivingEntity target : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(radius),
                e -> CombatAbilities.canHit(player, e) && e.distanceToSqr(player) <= radius * radius)) {
            Long last = hits.get(target.getId());
            if (last != null && now - last < icd) continue;
            hits.put(target.getId(), now);
            // Con la embestida del Centauro o la Embestida del Bárbaro a la vez: cuenta solo el choque más fuerte.
            float dealt = io.github.rpgclasses.content.RamOverlap.share(player, target, Math.max(damage, 0.01f),
                    io.github.rpgclasses.content.RamOverlap.JUGGERNAUT);
            if (dealt <= 0) continue;
            any = true;
            if (damage > 0) target.hurt(CombatAbilities.chargeDamage(player), Math.min(damage, dealt));
            // Los jefes salen empujados; los demás se quedan delante del escudo (ver carry).
            if (io.github.rpgclasses.content.race.Races.isBoss(target)) {
                Vec3 away = target.position().subtract(player.position());
                if (strength > 0 && away.horizontalDistanceSqr() > 1.0E-4) target.knockback(strength, -away.x, -away.z);
            } else {
                CARRIED.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).putIfAbsent(target.getId(), now);
            }
        }
        if (any) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK,
                    SoundSource.PLAYERS, 1.0f, 0.8f);
            hits.values().removeIf(t -> now - t > 200);
        }
    }

    /**
     * Embestida del Juggernaut: los enemigos arrollados se quedan delante del escudo y se mueven con el Paladín. Si
     * chocan contra una pared quedan aturdidos, reciben daño según la vida máxima del Paladín y se sueltan. Nadie va
     * arrastrado más de 3 s.
     */
    private static void carry(ServerPlayer player, JsonObject p, long now) {
        Map<Integer, Long> carried = CARRIED.get(player.getUUID());
        if (carried == null || carried.isEmpty()) return;
        Vec3 look = player.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) return;
        dir = dir.normalize();
        double ahead = AbilityService.number(p, "carry_distance", 1.3);
        double push = Math.max(0.3, new Vec3(player.getX() - player.xo, 0, player.getZ() - player.zo).length());
        var it = carried.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            net.minecraft.world.entity.Entity e = player.level().getEntity(entry.getKey());
            if (!(e instanceof LivingEntity target) || !target.isAlive() || now - entry.getValue() > 60 || target.distanceToSqr(player) > 16) {
                it.remove();
                continue;
            }
            Vec3 want = player.position().add(dir.scale(ahead + target.getBbWidth() / 2));
            Vec3 pull = want.subtract(target.position()).multiply(0.5, 0, 0.5).add(dir.scale(push));
            target.setDeltaMovement(pull.x, Math.min(target.getDeltaMovement().y, 0.1), pull.z);
            target.hurtMarked = true;
            if (target.horizontalCollision || blocked(target, dir)) {
                it.remove();
                slam(player, target, p);
            }
        }
    }

    private static boolean blocked(LivingEntity target, Vec3 dir) {
        net.minecraft.world.phys.AABB next = target.getBoundingBox().move(dir.scale(0.35)).deflate(0.05, 0.1, 0.05).move(0, 0.1, 0);
        return !target.level().noCollision(target, next);
    }

    private static void slam(ServerPlayer player, LivingEntity target, JsonObject p) {
        float damage = (float) (player.getMaxHealth() * AbilityService.number(p, "slam_health_fraction", 0.10));
        target.invulnerableTime = 0;
        target.hurt(CombatAbilities.chargeDamage(player), damage);
        CombatAbilities.stun(target, (int) Math.round(AbilityService.number(p, "slam_stun_seconds", 1.5) * 20));
        player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1f, 0.6f);
        ((net.minecraft.server.level.ServerLevel) player.level()).sendParticles(ParticleTypes.EXPLOSION, target.getX(), target.getY(0.5),
                target.getZ(), 1, 0, 0, 0, 0);
    }

    /** Bloques débiles que el Juggernaut rompe al embestir (hojas, cristal, puertas y vallas de madera...). Por datapack. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> CHARGE_BREAKABLE =
            net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.BLOCK, io.github.rpgclasses.RpgClasses.id("charge_breakable"));

    /** Estela de viento detrás del Paladín mientras embiste. */
    private static void chargeWind(ServerPlayer player, long now) {
        Vec3 look = player.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) return;
        dir = dir.normalize();
        net.minecraft.server.level.ServerLevel level = player.serverLevel();
        for (int i = 0; i < 3; i++) {
            Vec3 at = player.position().subtract(dir.scale(0.6 + i * 0.5)).add(0, 0.3 + player.getRandom().nextDouble() * 1.4, 0);
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, at.x, at.y, at.z, 1, 0.15, 0.1, 0.15, 0.02);
        }
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SWEEP_ATTACK, player.getX() - dir.x, player.getY() + 1.0,
                player.getZ() - dir.z, 1, 0.1, 0.2, 0.1, 0);
        if (now % 8 == 0) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_FLAP,
                    SoundSource.PLAYERS, 0.35f, 1.6f);
        }
    }

    /**
     * Al chocar contra bloques débiles (tag {@code rites_and_paths:charge_breakable}) los rompe: suena el sonido de rotura de
     * cada bloque y el Paladín recibe daño según la dureza y el número de bloques. Respeta protecciones (evento de
     * rotura de Forge) y los permisos de construir.
     */
    private static void smashBlocks(ServerPlayer player, JsonObject p) {
        if (!player.mayBuild()) return;
        Vec3 look = player.getLookAngle();
        Vec3 dir = new Vec3(look.x, 0, look.z);
        if (dir.lengthSqr() < 1.0E-4) return;
        dir = dir.normalize();
        net.minecraft.server.level.ServerLevel level = player.serverLevel();
        net.minecraft.world.phys.AABB box = player.getBoundingBox().move(dir.scale(0.45)).inflate(0.05, -0.05, 0.05);
        int max = (int) AbilityService.number(p, "smash_max_blocks", 6);
        double base = AbilityService.number(p, "smash_base_damage", 0.5);
        double perHardness = AbilityService.number(p, "smash_damage_per_hardness", 0.5);
        double damage = 0;
        int broken = 0;
        for (net.minecraft.core.BlockPos pos : net.minecraft.core.BlockPos.betweenClosed(
                net.minecraft.util.Mth.floor(box.minX), net.minecraft.util.Mth.floor(box.minY), net.minecraft.util.Mth.floor(box.minZ),
                net.minecraft.util.Mth.floor(box.maxX), net.minecraft.util.Mth.floor(box.maxY), net.minecraft.util.Mth.floor(box.maxZ))) {
            if (broken >= max) break;
            net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
            if (state.isAir() || !state.is(CHARGE_BREAKABLE)) continue;
            net.minecraft.core.BlockPos at = pos.immutable();
            // Zonas protegidas (sin disparar la rotura en área del Coloso alrededor de cada bloque).
            if (!io.github.rpgclasses.content.race.BodyTraits.mayBreak(player, at)) continue;
            float hardness = Math.max(0, state.getDestroySpeed(level, at));
            damage += base + hardness * perHardness;
            net.minecraft.world.level.block.SoundType sound = state.getSoundType(level, at, player);
            level.playSound(null, at, sound.getBreakSound(), SoundSource.BLOCKS, sound.getVolume() + 0.6f, sound.getPitch() * 0.85f);
            level.destroyBlock(at, true, player);
            broken++;
        }
        if (broken > 0 && damage > 0) {
            player.hurt(player.damageSources().flyIntoWall(), (float) damage);
            io.github.rpgclasses.server.DebugLog.event(player, "Embestida", "rompe {} bloques y recibe {} de daño", broken, damage);
        }
    }

    /** Durante la Embestida sube bloques de 1 de altura sin saltar (+0,5 de altura de paso). */
    private static void chargeStep(ServerPlayer player, boolean on) {
        AttributeInstance step = player.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get());
        if (step == null) return;
        boolean has = step.getModifier(CHARGE_STEP_ID) != null;
        if (on && !has) {
            step.addTransientModifier(new AttributeModifier(CHARGE_STEP_ID, "rites_and_paths:charge_step",
                    AbilityService.number(AbilityService.params(CHARGING_BULWARK), "step_height", 0.5), AttributeModifier.Operation.ADDITION));
        } else if (!on && has) {
            step.removeModifier(CHARGE_STEP_ID);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        TRAMPLED.remove(event.getEntity().getUUID());
        CARRIED.remove(event.getEntity().getUUID());
        MOMENTUM_STATE.remove(event.getEntity().getUUID());
    }
}
