package io.github.rpgclasses.content.race;

import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.SessionState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Deva (adenda rev. 0.8): Luz Propia, Transformación Celestial y los efectos de las subrazas Caído (miedo y
 * velocidad), Azote (aura abrasadora con rastro quemado) y Juez (Sentencia y luz que revela a los invisibles).
 * Las alas son solo partículas por ahora; el modelo lo pone el sistema de rasgos visuales de raza.
 */
public final class DevaForms {
    private static final UUID SPEED_ID = UUID.fromString("0b7c6e0e-8b1d-4b8e-9f3c-2d6f1a5c7e41");
    private static final String TEMP_TAG = "rites_and_paths.temp"; // lo limpia RaceAbilities al cargar de disco
    private static final long SCORCH_TICKS = 30 * 20L;
    private static final int SCORCH_MAX_PER_PLAYER = 80;

    private static final class Form {
        long end;
        BlockPos lastScorch;
    }

    private record Fear(UUID owner, long end) {}

    private record Mark(UUID owner, long end, double bonus, boolean chain) {}

    private record Scorch(Entity entity, UUID owner, long end) {}

    private static final Map<UUID, Form> FORMS = SessionState.track(new HashMap<>());
    private static final Map<UUID, Fear> FEAR = SessionState.track(new HashMap<>());
    private static final Map<UUID, Mark> MARKS = SessionState.track(new HashMap<>());
    private static final List<Scorch> SCORCHES = SessionState.track(new ArrayList<>());

    public static boolean isActive(Entity e) {
        return FORMS.containsKey(e.getUUID());
    }

    // ------------------------------------------------------------------ activar

    /** Tecla racial 1: empieza la Transformación Celestial. */
    static boolean start(ServerPlayer p, ActiveMechanic m) {
        if (isActive(p) || p.isSleeping()) return false;
        long now = p.level().getGameTime();
        Form f = new Form();
        f.end = now + Math.round(m.number("duration_seconds", 10) * 20);
        FORMS.put(p.getUUID(), f);
        io.github.rpgclasses.content.race.look.RaceLooks.setForm(p, true); // alas con modelo (rasgos visuales)

        ActiveMechanic wings = Races.find(p, "race_fallen_wings");
        if (wings != null) {
            AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                speed.removeModifier(SPEED_ID);
                speed.addTransientModifier(new AttributeModifier(SPEED_ID, "deva_wings",
                        wings.number("deva_wing_speed", 0.2), AttributeModifier.Operation.MULTIPLY_BASE));
            }
            p.removeEffect(MobEffects.NIGHT_VISION); // el Caído apaga su luz mientras dura
        }
        ActiveMechanic sentence = Races.find(p, "race_judge_sentence");
        if (sentence != null) markTargets(p, sentence, f.end);
        p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1f, 1.4f);
        return true;
    }

    private static void finish(ServerPlayer p, Form f) {
        FORMS.remove(p.getUUID());
        io.github.rpgclasses.content.race.look.RaceLooks.setForm(p, false);
        removeSpeed(p);
        ActiveMechanic wings = Races.find(p, "race_fallen_wings");
        if (wings != null) {
            int invis = (int) Math.round(wings.number("deva_after_invis_seconds", 0) * 20);
            int speed = (int) Math.round(wings.number("deva_after_speed_seconds", 0) * 20);
            if (invis > 0) p.addEffect(Races.hidden(MobEffects.INVISIBILITY, invis, 0));
            if (speed > 0) p.addEffect(Races.hidden(MobEffects.MOVEMENT_SPEED, speed, 1));
        }
        ActiveMechanic aura = Races.find(p, "race_scourge_aura");
        if (aura != null) {
            double burst = aura.number("deva_burst_factor", 0);
            if (burst > 0) burst(p, aura.number("deva_aura_damage", 3) * burst, 4);
        }
        MARKS.values().removeIf(mark -> mark.owner().equals(p.getUUID()));
        p.level().playSound(null, p.blockPosition(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1f, 1.4f);
    }

    /** Sin efectos finales (muerte, desconexión). */
    private static void abort(ServerPlayer p) {
        if (FORMS.remove(p.getUUID()) == null) return;
        io.github.rpgclasses.content.race.look.RaceLooks.setForm(p, false);
        removeSpeed(p);
        MARKS.values().removeIf(mark -> mark.owner().equals(p.getUUID()));
    }

    private static void removeSpeed(ServerPlayer p) {
        AttributeInstance speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SPEED_ID);
    }

    // ------------------------------------------------------------------ tick del jugador

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.side.isClient()) return;
        if (!(event.player instanceof ServerPlayer p) || p instanceof FakePlayer) return;
        long t = p.level().getGameTime();
        Form f = FORMS.get(p.getUUID());
        if (f != null) {
            if (!p.isAlive() || t >= f.end) finish(p, f);
            else tickForm(p, f, t);
        }
        // Luz Propia: ve mejor en la oscuridad (efecto oculto; el Caído lo pierde mientras está transformado).
        if (t % 20 == 0 && Races.has(p, "race_radiance") && !(f != null && Races.has(p, "race_fallen_wings"))) {
            p.addEffect(Races.hidden(MobEffects.NIGHT_VISION, 260, 0));
        }
        // Luz Reveladora (Juez): nadie con invisibilidad dentro de su luz, él incluido.
        if (t % 2 == 0) {
            ActiveMechanic light = Races.find(p, "race_revealing_light");
            if (light != null) reveal(p, light.number("deva_reveal_radius", 8));
        }
    }

    private static void tickForm(ServerPlayer p, Form f, long t) {
        ServerLevel level = p.serverLevel();
        if (t % 4 == 0) wingParticles(p, level);

        ActiveMechanic wings = Races.find(p, "race_fallen_wings");
        if (wings != null && t % 10 == 0) scare(p, wings, t);

        ActiveMechanic aura = Races.find(p, "race_scourge_aura");
        if (aura != null) {
            if (p.onGround() && (f.lastScorch == null || !f.lastScorch.equals(p.blockPosition()))) {
                f.lastScorch = p.blockPosition();
                scorch(p, level, t);
            }
            if (t % 20 == 0) burn(p, aura);
        }

        if (Races.has(p, "race_judge_sentence") && t % 10 == 0) tether(p);
    }

    // ------------------------------------------------------------------ alas (partículas)

    private static void wingParticles(ServerPlayer p, ServerLevel level) {
        ParticleOptions type = Races.has(p, "race_fallen_wings") ? ParticleTypes.ASH
                : Races.has(p, "race_scourge_aura") ? ParticleTypes.FLAME : ParticleTypes.END_ROD;
        double yaw = Math.toRadians(p.yBodyRot);
        double sideX = Math.cos(yaw), sideZ = Math.sin(yaw);
        double backX = Math.sin(yaw), backZ = -Math.cos(yaw);
        for (int i = 0; i < 4; i++) {
            double out = 0.3 + 0.25 * i;
            double up = p.getY() + 1.25 + 0.18 * i;
            for (int s = -1; s <= 1; s += 2) {
                level.sendParticles(type, p.getX() + sideX * out * s + backX * 0.3, up, p.getZ() + sideZ * out * s + backZ * 0.3,
                        1, 0.02, 0.02, 0.02, 0.0);
            }
        }
    }

    // ------------------------------------------------------------------ Caído: miedo

    private static void scare(ServerPlayer p, ActiveMechanic wings, long t) {
        double radius = wings.number("deva_terror_radius", 8);
        long ticks = Math.round(wings.number("deva_terror_seconds", 3) * 20);
        List<LivingEntity> near = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                e -> e != p && e.isAlive() && e.distanceToSqr(p) <= radius * radius);
        for (LivingEntity e : near) {
            if (Races.isBoss(e) || Allies.isAlly(p, e)) continue;
            if (e instanceof Player other) {
                if (!Allies.isEnemy(p, other)) continue;
                other.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, (int) ticks, 1, true, true, true));
                other.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, (int) ticks, 0, true, true, true));
            } else if (e instanceof Mob mob && (mob instanceof Enemy || mob.getTarget() != null) && Allies.ownerOf(mob) == null
                    && !(mob instanceof TamableAnimal tamed && tamed.isTame())) {
                if (!FEAR.containsKey(mob.getUUID())) FEAR.put(mob.getUUID(), new Fear(p.getUUID(), t + ticks));
            }
        }
    }

    /** Los mobs asustados no eligen objetivo mientras dura el miedo. */
    @SubscribeEvent
    public void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() != null && FEAR.containsKey(event.getEntity().getUUID())) event.setCanceled(true);
    }

    // ------------------------------------------------------------------ Azote: aura y rastro

    private static boolean hostileTo(ServerPlayer p, LivingEntity e) {
        if (e == p || !e.isAlive() || Allies.isAlly(p, e) || Allies.ownerOf(e) != null) return false;
        if (e instanceof Player other) return Allies.isEnemy(p, other);
        return e instanceof Enemy && !(e instanceof TamableAnimal tamed && tamed.isTame());
    }

    private static DamageSource lightDamage(ServerPlayer p) {
        return p.damageSources().indirectMagic(p, p);
    }

    private static void burn(ServerPlayer p, ActiveMechanic aura) {
        if (p.getHealth() <= 2.0f) return; // no se mata a sí mismo: la aura se apaga
        double radius = aura.number("deva_aura_radius", 3);
        double damage = aura.number("deva_aura_damage", 3);
        List<LivingEntity> hit = p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                e -> e.distanceToSqr(p) <= radius * radius && hostileTo(p, e));
        p.setHealth(Math.max(2.0f, p.getHealth() - (float) aura.number("deva_self_cost", 1)));
        for (LivingEntity e : hit) {
            boolean undead = e.getMobType() == MobType.UNDEAD;
            e.hurt(lightDamage(p), (float) (undead ? damage * 1.5 : damage));
            if (undead) e.setSecondsOnFire(3);
        }
    }

    private static void burst(ServerPlayer p, double damage, double radius) {
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 1, p.getZ(), 60, radius / 2, 0.5, radius / 2, 0.05);
        List<LivingEntity> hit = level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                e -> e.distanceToSqr(p) <= radius * radius && hostileTo(p, e));
        for (LivingEntity e : hit) e.hurt(lightDamage(p), (float) damage);
    }

    /** Textura de quemado sobre el suelo: un bloque oscuro aplastado que se borra a los 30 s (solo visual). */
    private static void scorch(ServerPlayer p, ServerLevel level, long t) {
        int owned = 0;
        Scorch oldest = null;
        for (Scorch s : SCORCHES) {
            if (!s.owner().equals(p.getUUID())) continue;
            owned++;
            if (oldest == null) oldest = s;
        }
        if (owned >= SCORCH_MAX_PER_PLAYER && oldest != null) {
            oldest.entity().discard();
            SCORCHES.remove(oldest);
        }
        Display.BlockDisplay display = EntityType.BLOCK_DISPLAY.create(level);
        if (display == null) return;
        CompoundTag tag = new CompoundTag();
        tag.put("block_state", NbtUtils.writeBlockState(Blocks.BLACK_CONCRETE.defaultBlockState()));
        CompoundTag transformation = new CompoundTag();
        transformation.put("scale", floats(1.0f, 0.03f, 1.0f));
        transformation.put("translation", floats(0f, 0f, 0f));
        transformation.put("left_rotation", floats(0f, 0f, 0f, 1f));
        transformation.put("right_rotation", floats(0f, 0f, 0f, 1f));
        tag.put("transformation", transformation);
        display.load(tag);
        display.setPos(Math.floor(p.getX()), p.getY() + 0.005, Math.floor(p.getZ()));
        display.getPersistentData().putBoolean(TEMP_TAG, true);
        level.addFreshEntity(display);
        SCORCHES.add(new Scorch(display, p.getUUID(), t + SCORCH_TICKS));
    }

    private static ListTag floats(float... values) {
        ListTag list = new ListTag();
        for (float v : values) list.add(FloatTag.valueOf(v));
        return list;
    }

    // ------------------------------------------------------------------ Juez: sentencia y luz

    private static void markTargets(ServerPlayer p, ActiveMechanic sentence, long end) {
        int marks = Math.max(1, (int) sentence.number("deva_marks", 1));
        double bonus = sentence.number("deva_sentence_bonus", 0.2);
        boolean chain = sentence.number("deva_chain", 0) > 0;
        Vec3 look = p.getLookAngle();
        List<LivingEntity> candidates = new ArrayList<>(p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(16),
                e -> e.distanceToSqr(p) <= 256 && hostileTo(p, e) && p.hasLineOfSight(e)
                        && e.position().subtract(p.position()).normalize().dot(look) > 0.85));
        candidates.sort(Comparator.comparingDouble(e -> -e.position().subtract(p.position()).normalize().dot(look)));
        for (int i = 0; i < Math.min(marks, candidates.size()); i++) {
            LivingEntity e = candidates.get(i);
            MARKS.put(e.getUUID(), new Mark(p.getUUID(), end, bonus, chain));
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY() + e.getBbHeight() + 0.3, e.getZ(), 12, 0.2, 0.2, 0.2, 0.02);
        }
    }

    /** El marcado no se aleja más de la distancia de la Sentencia (los jefes se resisten). */
    private static void tether(ServerPlayer p) {
        ActiveMechanic sentence = Races.find(p, "race_judge_sentence");
        if (sentence == null) return;
        double max = sentence.number("deva_tether", 16);
        for (Map.Entry<UUID, Mark> entry : MARKS.entrySet()) {
            if (!entry.getValue().owner().equals(p.getUUID())) continue;
            Entity e = p.serverLevel().getEntity(entry.getKey());
            if (!(e instanceof LivingEntity target) || !target.isAlive() || Races.isBoss(target)) continue;
            if (target.distanceToSqr(p) <= max * max) continue;
            Vec3 pull = p.position().subtract(target.position()).normalize().scale(0.7);
            target.setDeltaMovement(pull.x, 0.25, pull.z);
            target.hurtMarked = true;
        }
    }

    private static void reveal(ServerPlayer p, double radius) {
        p.removeEffect(MobEffects.INVISIBILITY);
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(radius),
                e -> e.distanceToSqr(p) <= radius * radius && e.hasEffect(MobEffects.INVISIBILITY))) {
            e.removeEffect(MobEffects.INVISIBILITY);
        }
    }

    @SubscribeEvent
    public void onHurt(LivingHurtEvent event) {
        Mark mark = MARKS.get(event.getEntity().getUUID());
        if (mark == null) return;
        if (event.getEntity().level().getGameTime() >= mark.end()) {
            MARKS.remove(event.getEntity().getUUID());
            return;
        }
        event.setAmount((float) (event.getAmount() * (1 + mark.bonus())));
    }

    @SubscribeEvent
    public void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide()) return;
        FEAR.remove(dead.getUUID());
        if (dead instanceof ServerPlayer sp) abort(sp);
        Mark mark = MARKS.remove(dead.getUUID());
        if (mark == null || !(dead.level() instanceof ServerLevel level)) return;
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(mark.owner());
        if (owner == null) return;
        Form form = FORMS.get(owner.getUUID());
        if (form == null) return;
        ActiveMechanic sentence = Races.find(owner, "race_judge_sentence");
        if (sentence == null) return;
        int reward = (int) Math.round(sentence.number("deva_reward_seconds", 5) * 20);
        owner.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, reward, 0));
        owner.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, reward, 0));
        Rites.count(owner, "sentence_kill", 1);
        if (mark.chain()) {
            LivingEntity next = level.getEntitiesOfClass(LivingEntity.class, dead.getBoundingBox().inflate(8),
                            e -> e != dead && hostileTo(owner, e) && !MARKS.containsKey(e.getUUID()))
                    .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(dead))).orElse(null);
            if (next != null) MARKS.put(next.getUUID(), new Mark(owner.getUUID(), mark.end(), mark.bonus(), false));
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) abort(sp);
    }

    // ------------------------------------------------------------------ tick del servidor

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        long time = server.overworld().getGameTime();

        for (Iterator<Scorch> it = SCORCHES.iterator(); it.hasNext(); ) {
            Scorch s = it.next();
            if (time < s.end() && s.entity().isAlive()) continue;
            s.entity().discard();
            it.remove();
        }
        MARKS.values().removeIf(mark -> time >= mark.end());

        if (time % 10 != 0 || FEAR.isEmpty()) return;
        for (Iterator<Map.Entry<UUID, Fear>> it = FEAR.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Fear> entry = it.next();
            Fear fear = entry.getValue();
            Mob mob = null;
            if (time < fear.end()) {
                for (ServerLevel level : server.getAllLevels()) {
                    if (level.getEntity(entry.getKey()) instanceof Mob found) {
                        mob = found;
                        break;
                    }
                }
            }
            if (mob == null || !mob.isAlive()) {
                it.remove();
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(fear.owner());
            Vec3 origin = owner != null ? owner.position() : mob.position().add(1, 0, 0);
            Vec3 away = mob.position().subtract(origin);
            away = away.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : away.normalize().scale(10);
            mob.setTarget(null);
            mob.getNavigation().moveTo(mob.getX() + away.x, mob.getY(), mob.getZ() + away.z, 1.4);
        }
    }
}
