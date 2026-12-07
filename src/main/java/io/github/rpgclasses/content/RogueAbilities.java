package io.github.rpgclasses.content;

import com.google.gson.JsonObject;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import io.github.rpgclasses.registry.ModEntities;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.MechanicService;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Habilidades del Pícaro: barra de Sigilo (invisibilidad verdadera) y Señuelo. El Cambiarrostros está en {@code rogue.FaceChanger}.
 * <p>
 * Revisión de balance del 07-12-2026 (hitos 5, 15 y 30 y rasgos de rama llena):
 * <ul>
 *   <li><b>Sombra Persistente</b> (5): si el Sigilo acaba {@code break_window_seconds} (1 s) o menos después de atacar
 *   desde él, sigues invisible {@code shadow_seconds} (1,5 s) para todos menos el golpeado; el siguiente golpe a otro
 *   objetivo cuenta como desde el Sigilo (crítico seguro) y la gasta.</li>
 *   <li><b>Desvanecerse</b> (15, activa): Sigilo al instante y {@code vanish_seconds} (3 s) sin gastar barra, aunque esté
 *   vacía o bloqueada; los mobs a {@code lose_radius} (24) bloques que te perseguían te pierden y se ralentizan
 *   {@code slow_seconds} (2 s). Con el Doble de Sombras, sale también tu doble.</li>
 *   <li><b>Golpe de Gracia</b> (30, activa): el siguiente golpe cuerpo a cuerpo a un enemigo en {@code window_seconds} (5 s)
 *   suma {@code missing_health} (25 %) de la vida que le falta ({@code boss_missing_health}, 10 %, a un jefe), como mucho
 *   {@code max_bonus_damage} (40).</li>
 *   <li><b>Ciclo del Asesino</b> (Filo llena): matar con un crítico devuelve {@code bar_refill} (30 %) de la barra.</li>
 *   <li><b>Pasos Silenciosos</b> (Viento llena): tus pasos, caídas, chapoteos y nado no emiten vibraciones.</li>
 * </ul>
 */
public final class RogueAbilities {
    public static final String STEALTH = Ids.NS + ":stealth";
    public static final String DECOY = Ids.NS + ":decoy";
    public static final String PERSISTENT_SHADOW = Ids.NS + ":persistent_shadow";
    public static final String VANISH = Ids.NS + ":vanish";
    public static final String COUP_DE_GRACE = Ids.NS + ":coup_de_grace";
    public static final String ASSASSIN_CYCLE = "assassin_cycle";
    public static final String SILENT_STEPS = "silent_steps";

    /** Contadores guardados con el jugador (los lee el HUD): barra en milésimas y estado. */
    public static final String BAR_COUNTER = "stealth_bar";
    public static final String STATE_COUNTER = "stealth_state";
    public static final int STATE_OFF = 0, STATE_ACTIVE = 1, STATE_LOCKED = 2;

    private static final class State {
        double bar = 1.0;
        boolean active;
        boolean locked;
        boolean ownsInvisibility;
        /** Ataque cuerpo a cuerpo hecho desde el sigilo: se cobra al final del tick (tras calcular el crítico). */
        boolean pendingAttack;
        int lastSyncedBar = 1000;
        int lastSyncedState = STATE_OFF;
        /** Último ataque desde el Sigilo (Sombra Persistente): tick de servidor y objetivo. */
        long lastStealthHit = Long.MIN_VALUE / 2;
        int lastStealthTarget = -1;
        /** Sombra Persistente en curso: hasta qué tick, quién te ve y si ya se usó el golpe. */
        long shadowUntil;
        int shadowExcept = -1;
        boolean shadowUsed;
        int shadowTicks;
        /** Desvanecerse: Sigilo forzado y sin gasto de barra hasta este tick. */
        long vanishUntil;
    }

    private static final Map<UUID, State> STATES = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Golpe de Gracia preparado: jugador -> tick de servidor en que caduca. */
    private static final Map<UUID, Long> COUP = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Ciclo del Asesino: último crítico de cada jugador {id del objetivo, tick de servidor}. */
    private static final Map<UUID, long[]> LAST_CRIT = io.github.rpgclasses.server.SessionState.track(new HashMap<>());

    public static void register() {
        io.github.rpgclasses.rogue.FaceChanger.register();
        AbilityService.register(VANISH, RogueAbilities::vanish);
        AbilityService.register(COUP_DE_GRACE, RogueAbilities::armCoupDeGrace);
    }

    /** ¿Está el jugador ahora mismo invisible por Sigilo? (lo usan el crítico seguro, el clon y el disfraz). */
    public static boolean isStealthed(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        return st != null && st.active;
    }

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> {
            State st = new State();
            PlayerClassData data = PlayerClassDataProvider.get(player);
            if (data != null && data.counters.containsKey(BAR_COUNTER)) {
                st.bar = Math.max(0, Math.min(1000, data.counters.get(BAR_COUNTER))) / 1000.0;
                st.lastSyncedBar = (int) Math.round(st.bar * 1000);
            }
            return st;
        });
    }

    // --- Barra de Sigilo ---

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (!AbilityService.has(player, STEALTH)) {
            State st = STATES.get(player.getUUID());
            if (st != null && st.active) endStealth(player, st);
            return;
        }
        State st = state(player);
        JsonObject p = AbilityService.params(STEALTH);
        long now = player.server.getTickCount();
        if (st.pendingAttack) {
            st.pendingAttack = false;
            if (st.active) spend(player, st, AbilityService.number(p, "action_cost", 0.4));
        }
        if (st.shadowUntil > 0 && (st.shadowUsed || now >= st.shadowUntil || st.active || !player.isAlive())) endShadow(player, st);
        double drain = AbilityService.number(p, "drain_per_second", 0.10) / 20.0 * RoguePerks.stealthDrainFactor(player);
        double regen = AbilityService.number(p, "regen_per_second", 0.08) / 20.0;
        double lockoutUntil = AbilityService.number(p, "lockout_until", 0.5);

        boolean vanishing = now < st.vanishUntil;
        boolean wants = (vanishing || player.isShiftKeyDown() && !st.locked && st.bar > 0) && !player.isSpectator() && player.isAlive();
        if (wants) {
            if (!st.active) beginStealth(player, st);
            if (!vanishing) st.bar -= drain;
            if (st.bar <= 0 && !vanishing) {
                st.bar = 0;
                st.locked = true;
                endStealth(player, st);
            } else {
                // Invisible de verdad, sin partículas ni icono.
                player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 12, 0, true, false, false));
                st.ownsInvisibility = true;
                hideEffectParticles(player);
            }
        } else {
            if (st.active) endStealth(player, st);
            st.bar = Math.min(1.0, st.bar + regen);
            if (st.locked && st.bar >= lockoutUntil) st.locked = false;
        }
        publish(player, st, false);
    }

    private static void beginStealth(ServerPlayer player, State st) {
        if (st.shadowUntil > 0) endShadow(player, st); // la invisibilidad de la Sombra no se queda colgando
        st.active = true;
        publish(player, st, true);
        if (AbilityService.has(player, DECOY) && AbilityService.remainingTicks(player, DECOY) <= 0) {
            spawnDecoy(player);
            AbilityService.setCooldown(player, DECOY, AbilityService.ticks(AbilityService.params(DECOY), "cooldown_seconds", 25));
            Net.syncPlayer(player);
        }
    }

    private static void endStealth(ServerPlayer player, State st) {
        st.active = false;
        if (st.ownsInvisibility) {
            MobEffectInstance e = player.getEffect(MobEffects.INVISIBILITY);
            if (e != null && e.getDuration() <= 12 && e.isAmbient()) player.removeEffect(MobEffects.INVISIBILITY);
            st.ownsInvisibility = false;
        }
        // Sombra Persistente: el Sigilo se ha roto atacando (soltar el agachado o quedarse sin barra justo tras el golpe).
        long now = player.server.getTickCount();
        if (player.isAlive() && AbilityService.has(player, PERSISTENT_SHADOW)) {
            JsonObject sp = AbilityService.params(PERSISTENT_SHADOW);
            if (now - st.lastStealthHit <= AbilityService.ticks(sp, "break_window_seconds", 1)) {
                st.shadowTicks = AbilityService.ticks(sp, "shadow_seconds", 1.5);
                st.shadowUntil = now + st.shadowTicks;
                st.shadowExcept = st.lastStealthTarget;
                st.shadowUsed = false;
                st.lastStealthHit = Long.MIN_VALUE / 2;
                player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, st.shadowTicks, 0, true, false, false));
                hideEffectParticles(player);
            }
        }
        publish(player, st, true);
    }

    /** Fin de la Sombra Persistente: se quita la invisibilidad que puso (si sigue siendo la suya). */
    private static void endShadow(ServerPlayer player, State st) {
        MobEffectInstance e = player.getEffect(MobEffects.INVISIBILITY);
        if (!st.active && e != null && e.isAmbient() && e.getDuration() <= st.shadowTicks) player.removeEffect(MobEffects.INVISIBILITY);
        st.shadowUntil = 0;
        st.shadowExcept = -1;
        st.shadowUsed = false;
    }

    /**
     * Sombra Persistente: ¿este golpe a {@code target} cuenta como desde el Sigilo? Sí mientras dura, salvo contra quien
     * golpeaste al salir (ese te ve).
     */
    public static boolean shadowStrike(ServerPlayer attacker, net.minecraft.world.entity.LivingEntity target) {
        State st = STATES.get(attacker.getUUID());
        return st != null && st.shadowUntil > attacker.server.getTickCount() && target.getId() != st.shadowExcept;
    }

    // --- Desvanecerse y Golpe de Gracia (activas) ---

    private static boolean vanish(ServerPlayer player, JsonObject params) {
        if (!AbilityService.has(player, STEALTH)) return false;
        State st = state(player);
        st.vanishUntil = player.server.getTickCount() + AbilityService.ticks(params, "vanish_seconds", 3);
        double radius = AbilityService.number(params, "lose_radius", 24);
        int slow = AbilityService.ticks(params, "slow_seconds", 2);
        for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(radius),
                m -> m.getTarget() == player)) {
            mob.setTarget(null);
            mob.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
            mob.getNavigation().stop();
            if (slow > 0) mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, slow, 1), player);
        }
        // Con el Doble de Sombras, el doble sale también (aunque su propia recarga no haya acabado).
        boolean decoy = AbilityService.has(player, DECOY);
        if (decoy) AbilityService.clearCooldown(player, DECOY);
        if (!st.active) {
            beginStealth(player, st);
        } else if (decoy) {
            spawnDecoy(player);
            AbilityService.setCooldown(player, DECOY, AbilityService.ticks(AbilityService.params(DECOY), "cooldown_seconds", 25));
        }
        player.serverLevel().sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1, player.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.ILLUSIONER_MIRROR_MOVE,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0f, 1.0f);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.rites_and_paths.vanish"), true);
        return true;
    }

    private static boolean armCoupDeGrace(ServerPlayer player, JsonObject params) {
        COUP.put(player.getUUID(), (long) player.server.getTickCount() + AbilityService.ticks(params, "window_seconds", 5));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 0.6f);
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.rites_and_paths.coup_de_grace.armed"), true);
        return true;
    }

    /**
     * Golpe de Gracia: daño plano que suma este golpe cuerpo a cuerpo (0 si no está preparado). Lo llama DamagePipeline
     * después del crítico, y solo se gasta contra un enemigo.
     */
    public static double takeCoupDeGrace(ServerPlayer attacker, net.minecraft.world.entity.LivingEntity target) {
        Long until = COUP.get(attacker.getUUID());
        if (until == null) return 0;
        if (attacker.server.getTickCount() > until) {
            COUP.remove(attacker.getUUID());
            return 0;
        }
        if (!io.github.rpgclasses.server.Allies.isEnemy(attacker, target)) return 0;
        COUP.remove(attacker.getUUID());
        JsonObject p = AbilityService.params(COUP_DE_GRACE);
        boolean boss = io.github.rpgclasses.content.race.Races.isBoss(target);
        double missing = Math.max(0, target.getMaxHealth() - target.getHealth());
        double extra = missing * AbilityService.number(p, boss ? "boss_missing_health" : "missing_health", boss ? 0.1 : 0.25);
        extra = Math.min(extra, AbilityService.number(p, "max_bonus_damage", 40));
        if (attacker.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 8, 0.3, 0.3, 0.3, 0.1);
        }
        return extra;
    }

    /** Ciclo del Asesino: DamagePipeline apunta cada crítico para saber si el golpe que mata lo fue. */
    public static void noteCrit(ServerPlayer attacker, net.minecraft.world.entity.LivingEntity target) {
        if (MechanicService.findFull(attacker, ASSASSIN_CYCLE) != null) {
            LAST_CRIT.put(attacker.getUUID(), new long[] {target.getId(), attacker.server.getTickCount()});
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onKill(net.minecraftforge.event.entity.living.LivingDeathEvent event) {
        if (LAST_CRIT.isEmpty() || !(event.getSource().getEntity() instanceof ServerPlayer player)) return;
        long[] crit = LAST_CRIT.get(player.getUUID());
        if (crit == null || crit[0] != event.getEntity().getId() || player.server.getTickCount() - crit[1] > 1) return;
        LAST_CRIT.remove(player.getUUID());
        io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic m = MechanicService.findFull(player, ASSASSIN_CYCLE);
        if (m == null || !AbilityService.has(player, STEALTH)) return;
        State st = state(player);
        st.bar = Math.min(1.0, st.bar + m.number("bar_refill", 0.3));
        if (st.locked && st.bar >= AbilityService.number(AbilityService.params(STEALTH), "lockout_until", 0.5)) st.locked = false;
        publish(player, st, true);
        player.serverLevel().sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1, player.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
    }

    /** Pasos Silenciosos: sin vibraciones de pasos, caídas, chapoteos ni nado (sensores de sculk, Guardián). */
    @SubscribeEvent
    public void onGameEvent(net.minecraftforge.event.VanillaGameEvent event) {
        if (!(event.getCause() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        net.minecraft.world.level.gameevent.GameEvent ge = event.getVanillaEvent();
        if (ge != net.minecraft.world.level.gameevent.GameEvent.STEP && ge != net.minecraft.world.level.gameevent.GameEvent.HIT_GROUND
                && ge != net.minecraft.world.level.gameevent.GameEvent.SPLASH && ge != net.minecraft.world.level.gameevent.GameEvent.SWIM) return;
        if (MechanicService.findFull(player, SILENT_STEPS) != null) event.setCanceled(true);
    }

    /** Accesor sincronizado del color de partículas de efectos (LivingEntity, id 10); se busca por id para no depender de nombres. */
    private static net.minecraft.network.syncher.EntityDataAccessor<Integer> effectColor;
    private static boolean effectColorSearched;

    /** Sin partículas de efectos mientras dura el sigilo (al salir, quitar la invisibilidad las recalcula). */
    @SuppressWarnings("unchecked")
    private static void hideEffectParticles(ServerPlayer player) {
        if (!effectColorSearched) {
            effectColorSearched = true;
            for (java.lang.reflect.Field f : net.minecraft.world.entity.LivingEntity.class.getDeclaredFields()) {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers())
                        || f.getType() != net.minecraft.network.syncher.EntityDataAccessor.class) continue;
                try {
                    f.setAccessible(true);
                    var accessor = (net.minecraft.network.syncher.EntityDataAccessor<?>) f.get(null);
                    if (accessor.getId() == 10 && accessor.getSerializer() == net.minecraft.network.syncher.EntityDataSerializers.INT) {
                        effectColor = (net.minecraft.network.syncher.EntityDataAccessor<Integer>) accessor;
                        break;
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                }
            }
        }
        if (effectColor != null && player.getEntityData().get(effectColor) != 0) player.getEntityData().set(effectColor, 0);
    }

    /** Guarda barra y estado con el jugador y avisa al cliente solo cuando el cambio se nota. */
    private static void publish(ServerPlayer player, State st, boolean force) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return;
        int bar = (int) Math.round(st.bar * 1000);
        int s = st.locked ? STATE_LOCKED : st.active ? STATE_ACTIVE : STATE_OFF;
        data.counters.put(BAR_COUNTER, bar);
        data.counters.put(STATE_COUNTER, s);
        if (force || s != st.lastSyncedState || Math.abs(bar - st.lastSyncedBar) >= 40) {
            st.lastSyncedBar = bar;
            st.lastSyncedState = s;
            Net.syncPlayer(player);
        }
    }

    /** Cualquier ataque cuerpo a cuerpo a una entidad desde el sigilo gasta barra, haga daño o no (rev. 2.7f). */
    @SubscribeEvent
    public void onMeleeAttack(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker) || attacker instanceof FakePlayer) return;
        State st = STATES.get(attacker.getUUID());
        if (st == null) return;
        if (st.active) {
            st.pendingAttack = true;
            st.lastStealthHit = attacker.server.getTickCount();
            st.lastStealthTarget = event.getTarget().getId();
        } else if (st.shadowUntil > 0) {
            st.shadowUsed = true; // el crítico de este golpe ya cuenta; la Sombra acaba al final del tick
        }
    }

    /** Disparar desde el sigilo gasta barra al impactar; si se agota, bloqueo. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onAttack(LivingHurtEvent event) {
        DamageSource source = event.getSource();
        if (!(source.getEntity() instanceof ServerPlayer attacker) || attacker instanceof FakePlayer) return;
        Entity direct = source.getDirectEntity();
        if (!(direct instanceof Projectile)) return;
        State st = STATES.get(attacker.getUUID());
        if (st == null || !st.active || event.getAmount() <= 0) return;
        st.lastStealthHit = attacker.server.getTickCount();
        st.lastStealthTarget = event.getEntity().getId();
        spend(attacker, st, AbilityService.number(AbilityService.params(STEALTH), "action_cost", 0.4));
    }

    /** Gasto de barra por una acción (ataque o, más adelante, hechizo). */
    public static void spend(ServerPlayer player, double amount) {
        State st = STATES.get(player.getUUID());
        if (st != null && st.active) spend(player, st, amount);
    }

    /** Quita barra de Sigilo aunque no esté en sigilo (Doble de Sombras roto). */
    public static void loseBar(ServerPlayer player, double amount) {
        State st = state(player);
        if (st.active) {
            spend(player, st, amount);
            return;
        }
        st.bar = Math.max(0, st.bar - amount);
        publish(player, st, false);
    }

    private static void spend(ServerPlayer player, State st, double amount) {
        st.bar -= amount;
        if (st.bar <= 0) {
            st.bar = 0;
            st.locked = true;
            endStealth(player, st);
        } else {
            publish(player, st, false);
        }
    }

    /** Invisible de verdad: los mobs solo te ven prácticamente pegado a ellos. Con la Sombra Persistente, salvo el golpeado. */
    @SubscribeEvent
    public void onVisibility(LivingEvent.LivingVisibilityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (isStealthed(player)) {
            event.modifyVisibility(0.05);
            return;
        }
        State st = STATES.get(player.getUUID());
        Entity looker = event.getLookingEntity();
        if (st != null && st.shadowUntil > player.server.getTickCount() && (looker == null || looker.getId() != st.shadowExcept)) {
            event.modifyVisibility(0.05);
        }
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
        COUP.remove(event.getEntity().getUUID());
        LAST_CRIT.remove(event.getEntity().getUUID());
    }

    // --- Señuelo ---

    private static void spawnDecoy(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        DecoyEntity decoy = ModEntities.DECOY.get().create(level);
        if (decoy == null) return;
        Vec3 pos = player.position();
        decoy.moveTo(pos.x, pos.y, pos.z, player.getYRot(), 0);
        decoy.setOwner(player.getUUID());
        decoy.setCustomName(player.getName());
        io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic shadow =
                io.github.rpgclasses.server.MechanicService.find(player, io.github.rpgclasses.content.rogue.ShadowDouble.MECH);
        if (shadow != null) {
            // Doble de Sombras: corre hacia donde ibas (o hacia donde miras si estabas quieto).
            Vec3 run = new Vec3(player.getX() - player.xo, 0, player.getZ() - player.zo);
            if (run.lengthSqr() < 1.0E-4) run = player.getLookAngle();
            decoy.configure((int) Math.round(shadow.number("lifetime_seconds", 8) * 20), (int) shadow.number("mob_hits", 2),
                    (int) shadow.number("player_hits", 1), (int) Math.round(shadow.number("swing_seconds", 1) * 20),
                    (float) shadow.number("blind_seconds", 3), (float) shadow.number("blind_radius", 3),
                    (float) shadow.number("stealth_loss", 0.4), run);
            io.github.rpgclasses.content.rogue.ShadowDouble.track(player, decoy);
        }
        decoy.setScale(io.github.rpgclasses.content.race.RaceTraits.scale(player));
        // El clon lleva lo mismo que el jugador (armas en ambas manos y armadura); no suelta nada al morir.
        for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
            decoy.setItemSlot(slot, player.getItemBySlot(slot).copy());
            decoy.setDropChance(slot, 0f);
        }
        level.addFreshEntity(decoy);
        // Los enemigos que iban a por el jugador pasan a ir a por el clon.
        AABB area = player.getBoundingBox().inflate(24);
        for (Mob mob : level.getEntitiesOfClass(Mob.class, area, m -> m.getTarget() == player)) {
            mob.setTarget(decoy);
        }
        level.sendParticles(ParticleTypes.POOF, pos.x, pos.y + 1, pos.z, 15, 0.3, 0.5, 0.3, 0.02);
    }


}
