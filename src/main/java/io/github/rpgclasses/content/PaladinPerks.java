package io.github.rpgclasses.content;

import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.registry.ModEffects;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.MechanicService;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Rama Castigo del Paladín y sus perks Juicio / Condena (rev. 2.7c). DamagePipeline pide los factores aquí.
 * El daño sagrado es del Paladín: no pasa por el muro de Magia y está en el tag no_proc.
 */
public final class PaladinPerks {
    public static final String SMITE = "smite";
    public static final String JUDGEMENT = "judgement";
    public static final String CONDEMN = "condemn";
    public static final String SHOCKWAVE = "shockwave";
    public static final String SHIELD_COUNTER = "shield_counter";
    public static final ResourceKey<DamageType> SHOCKWAVE_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, RpgClasses.id("shockwave"));
    private static final String SHIELD_COUNTER_COOLDOWN = "rites_and_paths:shield_counter";
    public static final TagKey<EntityType<?>> NETHER_MOBS = TagKey.create(Registries.ENTITY_TYPE, RpgClasses.id("nether_mobs"));
    public static final ResourceKey<DamageType> HOLY_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, RpgClasses.id("holy"));

    /** Paladín -> marca de Juramento activa (antes Condena). */
    private record Mark(UUID target, long untilTick) {}
    /** Hay un Juramento devolviendo daño ahora mismo (hilo del servidor). */
    private static boolean inOath;
    private static final Map<UUID, Mark> MARKS = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    /** Castigo: +daño contra no-muertos y mobs del Nether, y +daño general sin escudo en las manos. */
    public static double smiteBonus(ServerPlayer attacker, LivingEntity target) {
        ActiveMechanic m = MechanicService.find(attacker, SMITE);
        if (m == null) return 0;
        double bonus = 0;
        if (target.getMobType() == MobType.UNDEAD || target.getType().is(NETHER_MOBS)) bonus += m.number("undead_nether_damage", 0);
        if (!isShield(attacker.getMainHandItem()) && !isShield(attacker.getOffhandItem())) bonus += m.number("no_shield_damage", 0);
        return bonus;
    }

    private static boolean isShield(ItemStack stack) {
        return !stack.isEmpty() && stack.canPerformAction(ToolActions.SHIELD_BLOCK);
    }

    /**
     * Juicio (07-12-2026: ya no cuenta golpes): cada Castigo Divino alcanza también a los enemigos a {@code radius}
     * bloques del objetivo con {@code area_fraction} de su daño sagrado ({@code smiteHoly}: lo que el Castigo añadió).
     */
    public static void judgementArea(ServerPlayer attacker, LivingEntity target, float smiteHoly) {
        ActiveMechanic m = MechanicService.find(attacker, JUDGEMENT);
        if (m == null || smiteHoly <= 0) return;
        double radius = m.number("radius", 2);
        float holyDamage = (float) (smiteHoly * m.number("area_fraction", 0.6));
        if (holyDamage <= 0) return;
        DamageSource source = new DamageSource(attacker.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(HOLY_DAMAGE), attacker);
        for (LivingEntity e : attacker.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(radius),
                e -> e != target && CombatAbilities.canHit(attacker, e) && e.distanceToSqr(target) <= radius * radius)) {
            e.hurt(source, holyDamage);
        }
        if (attacker.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.END_ROD, target.getX(), target.getY() + target.getBbHeight() / 2, target.getZ(),
                    16, radius / 2, 0.3, radius / 2, 0.02);
        }
        attacker.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.0f, 0.8f);
    }

    /**
     * Juramento (antes Condena, 07-12-2026): el golpe marca al objetivo si no hay otra marca activa (una a la vez).
     * La marca ya no da daño: castiga al marcado cuando ataca a un aliado del Paladín ({@link #onOathHurt}).
     */
    public static void condemnMark(ServerPlayer attacker, LivingEntity target) {
        ActiveMechanic m = MechanicService.find(attacker, CONDEMN);
        if (m == null || !io.github.rpgclasses.server.Allies.isEnemy(attacker, target)) return;
        long now = attacker.level().getGameTime();
        Mark mark = MARKS.get(attacker.getUUID());
        if (mark != null && mark.untilTick() > now) return;
        int ticks = (int) Math.round(m.number("duration_seconds", 6) * 20);
        MARKS.put(attacker.getUUID(), new Mark(target.getUUID(), now + ticks));
        target.addEffect(new MobEffectInstance(ModEffects.CONDEMNED.get(), ticks, 0), attacker);
    }

    /**
     * Juramento: si el marcado daña a un aliado del Paladín (no al Paladín), recibe {@code oath_fraction} de ese daño
     * como daño sagrado del Paladín y {@code slow_seconds} de Lentitud I.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onOathHurt(net.minecraftforge.event.entity.living.LivingDamageEvent event) {
        if (MARKS.isEmpty() || event.getAmount() <= 0) return;
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof LivingEntity marked) || marked == victim) return;
        net.minecraft.server.MinecraftServer server = victim.getServer();
        if (server == null) return;
        long now = victim.level().getGameTime();
        for (Map.Entry<UUID, Mark> e : MARKS.entrySet()) {
            Mark mark = e.getValue();
            if (mark.untilTick() <= now || !mark.target().equals(marked.getUUID())) continue;
            ServerPlayer paladin = server.getPlayerList().getPlayer(e.getKey());
            if (paladin == null || paladin == victim || paladin.level() != victim.level()) continue;
            if (!io.github.rpgclasses.server.Allies.isAlly(paladin, victim)) continue;
            ActiveMechanic m = MechanicService.find(paladin, CONDEMN);
            if (m == null) continue;
            float holy = (float) (event.getAmount() * m.number("oath_fraction", 0.2));
            int slow = (int) Math.round(m.number("slow_seconds", 1) * 20);
            DamageSource source = new DamageSource(paladin.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(HOLY_DAMAGE), paladin);
            // Como las Espinas: se devuelve en el acto. El guard evita cadenas si el daño sagrado dispara otro Juramento.
            if (inOath) return;
            inOath = true;
            try {
                if (holy > 0) marked.hurt(source, holy);
                if (slow > 0 && marked.isAlive()) {
                    marked.addEffect(new MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, slow, 0), paladin);
                }
            } finally {
                inOath = false;
            }
            if (marked.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.END_ROD, marked.getX(), marked.getY() + marked.getBbHeight() * 0.6, marked.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
            }
            return;
        }
    }

    /**
     * Onda de Choque (07-12-2026: ya no cuenta golpes): cada Castigo Divino empuja a los enemigos a {@code radius}
     * bloques del Paladín, sin daño extra.
     */
    public static void smiteShockwave(ServerPlayer attacker) {
        ActiveMechanic m = MechanicService.find(attacker, SHOCKWAVE);
        if (m == null) return;
        double radius = m.number("radius", 3);
        double strength = m.number("knockback_strength", 0.8);
        for (LivingEntity e : attacker.level().getEntitiesOfClass(LivingEntity.class, attacker.getBoundingBox().inflate(radius),
                e -> CombatAbilities.canHit(attacker, e) && e.distanceToSqr(attacker) <= radius * radius)) {
            pushAway(attacker, e, strength);
        }
        if (attacker.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.SWEEP_ATTACK, attacker.getX(), attacker.getY() + 0.5, attacker.getZ(), 8, radius / 2, 0.1, radius / 2, 0);
        }
        attacker.level().playSound(null, attacker.getX(), attacker.getY(), attacker.getZ(), SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    /** Contragolpe de Escudo: al bloquear un golpe cuerpo a cuerpo, el atacante sale despedido. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onShieldBlock(ShieldBlockEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        ActiveMechanic m = MechanicService.find(player, SHIELD_COUNTER);
        DamageSource source = event.getDamageSource();
        if (m == null || !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker) return;
        if (attacker == player || AbilityService.remainingTicks(player, SHIELD_COUNTER_COOLDOWN) > 0) return;
        if (!CombatAbilities.canHit(player, attacker)) return; // no se empuja a un aliado
        // Fuerza aproximada: ~1 de knockback por cada 3 bloques [MEDIR].
        pushAway(player, attacker, m.number("knockback_blocks", 3) / 3.0);
        AbilityService.setCooldown(player, SHIELD_COUNTER_COOLDOWN, (int) Math.round(m.number("icd_seconds", 3) * 20));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    /** Empuja a {@code target} alejándolo de {@code from}. */
    private static void pushAway(LivingEntity from, LivingEntity target, double strength) {
        double dx = target.getX() - from.getX();
        double dz = target.getZ() - from.getZ();
        if (dx * dx + dz * dz < 1.0E-4) {
            dx = from.getLookAngle().x;
            dz = from.getLookAngle().z;
        }
        // knockback() empuja en sentido contrario al vector dado.
        target.knockback(strength, -dx, -dz);
        target.hurtMarked = true;
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MARKS.remove(event.getEntity().getUUID());
    }
}
