package io.github.rpgclasses.content;

import com.google.gson.JsonObject;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.network.Packets;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.DebugLog;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Francotirador (rev. 2.22).
 * <ul>
 *   <li><b>Escondite</b> (antes Camuflaje; revisión de balance del 07-12-2026, ya no es invisibilidad): agachado, quieto y
 *   en el suelo {@code still_seconds} (2 s). Los mobs a más de {@code hidden_range} (12) bloques no te detectan y los que
 *   te perseguían desde más lejos te pierden; los demás jugadores no ven tu nombre (paquete {@link Packets.HiddenName}).
 *   El primer disparo desde el escondite hace +{@code first_shot_bonus} (+20 %). Moverte, levantarte o disparar lo
 *   rompe.</li>
 *   <li><b>Marca de Mira:</b> mirar con el catalejo a un enemigo {@code study_seconds} (5 s) seguidos lo marca
 *   {@code mark_seconds} (30 s); solo una marca a la vez. El siguiente proyectil tuyo que lo golpea hace
 *   +{@code damage_bonus} (+50 %) y gasta la marca.</li>
 * </ul>
 */
public final class SniperTools {
    public static final String CAMOUFLAGE = Ids.NS + ":camouflage";
    public static final String SNIPER_MARK = Ids.NS + ":sniper_mark";

    private static final class State {
        double x, y, z;
        int still;
        boolean hidden;
        int aimTarget = -1;
        int aimTicks;
        UUID marked;
        long markUntil;
    }

    private static final Map<UUID, State> STATES = io.github.rpgclasses.server.SessionState.track(new HashMap<>());
    /** Proyectiles disparados desde el Escondite y su bonus (fuera de la flecha: las copias de la Volea no lo heredan). */
    private static final Map<Projectile, Double> HIDEOUT_SHOTS = io.github.rpgclasses.server.SessionState.track(new java.util.WeakHashMap<>());
    /** Cada cuánto se refresca el nombre oculto y se repasan los mobs que te persiguen (ticks). */
    private static final int HIDE_REFRESH = 20;

    private SniperTools() {}

    public static void register() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new SniperTools.Events());
    }

    public static boolean camouflaged(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        return st != null && st.hidden;
    }

    private static void reveal(ServerPlayer player, State st) {
        if (!st.hidden) return;
        st.hidden = false;
        sendHidden(player, 0);
    }

    /** Oculta (ticks > 0) o vuelve a mostrar (0) el nombre del jugador a quien lo ve. */
    private static void sendHidden(ServerPlayer player, int ticks) {
        Net.CHANNEL.send(net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(() -> player),
                new Packets.HiddenName(player.getId(), ticks));
    }

    /** Los mobs que te perseguían desde más allá del alcance del Escondite te pierden. */
    private static void loseFarMobs(ServerPlayer player, double range) {
        double r2 = range * range;
        for (net.minecraft.world.entity.Mob mob : player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                player.getBoundingBox().inflate(64), m -> m.getTarget() == player && m.distanceToSqr(player) > r2)) {
            mob.setTarget(null);
            mob.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET);
        }
    }

    private static void camouflage(ServerPlayer player, State st) {
        JsonObject p = AbilityService.params(CAMOUFLAGE);
        double dx = player.getX() - st.x, dy = player.getY() - st.y, dz = player.getZ() - st.z;
        st.x = player.getX();
        st.y = player.getY();
        st.z = player.getZ();
        boolean still = dx * dx + dy * dy + dz * dz < 1.0e-4;
        if (!player.isShiftKeyDown() || !still || !player.onGround()) {
            st.still = 0;
            reveal(player, st);
            return;
        }
        st.still++;
        int need = AbilityService.ticks(p, "still_seconds", 2);
        if (st.still < need) return;
        if (!st.hidden) {
            st.hidden = true;
            player.serverLevel().sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, player.getX(), player.getY() + 1, player.getZ(), 12, 0.3, 0.5, 0.3, 0);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.hideout.hidden"), true);
        }
        if ((st.still - need) % HIDE_REFRESH == 0) {
            loseFarMobs(player, AbilityService.number(p, "hidden_range", 12));
            sendHidden(player, HIDE_REFRESH + 10); // caduca solo si se pierde el aviso de salir
        }
    }

    private static void aim(ServerPlayer player, State st) {
        JsonObject p = AbilityService.params(SNIPER_MARK);
        long now = player.level().getGameTime();
        if (st.marked != null && now > st.markUntil) st.marked = null;
        LivingEntity target = player.isScoping() ? io.github.rpgclasses.rogue.FaceChanger.lookedAt(player, AbilityService.number(p, "range", 96)) : null;
        if (target == null || !io.github.rpgclasses.server.Allies.isEnemy(player, target)) {
            st.aimTarget = -1;
            st.aimTicks = 0;
            return;
        }
        if (target.getId() != st.aimTarget) {
            st.aimTarget = target.getId();
            st.aimTicks = 0;
        }
        st.aimTicks++;
        int need = AbilityService.ticks(p, "study_seconds", 5);
        if (st.aimTicks % 10 == 0 && st.aimTicks < need) {
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.sniper_mark.aiming", st.aimTicks * 100 / need), true);
        }
        if (st.aimTicks == need) {
            int ticks = AbilityService.ticks(p, "mark_seconds", 30);
            // Una sola marca: la anterior deja de brillar y pierde el icono al marcar otra.
            if (st.marked != null && !st.marked.equals(target.getUUID())
                    && player.serverLevel().getEntity(st.marked) instanceof LivingEntity old) {
                Net.toPlayer(player, new io.github.rpgclasses.network.DruidPackets.Glow(new int[] {old.getId()}, 0));
                Net.toPlayer(player, new Packets.MarkIcon(new int[] {old.getId()}, 0));
            }
            st.marked = target.getUUID();
            st.markUntil = now + ticks;
            Net.toPlayer(player, new io.github.rpgclasses.network.DruidPackets.Glow(new int[] {target.getId()}, ticks));
            Net.toPlayer(player, new Packets.MarkIcon(new int[] {target.getId()}, ticks));
            player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.6f);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.sniper_mark.marked", target.getDisplayName()), true);
            DebugLog.event(player, "habilidad", "Marca de Mira sobre {}", DebugLog.describe(target));
        }
    }

    public static final class Events {
        @SubscribeEvent
        public void onTick(TickEvent.PlayerTickEvent event) {
            if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player) || player instanceof FakePlayer) return;
            boolean camo = AbilityService.has(player, CAMOUFLAGE);
            boolean mark = AbilityService.has(player, SNIPER_MARK);
            if (!camo && !mark) {
                State st = STATES.remove(player.getUUID());
                if (st != null) reveal(player, st);
                return;
            }
            State st = STATES.computeIfAbsent(player.getUUID(), k -> new State());
            if (camo && player.isAlive()) camouflage(player, st);
            if (mark && player.isAlive()) aim(player, st);
        }

        /** Disparar rompe el Escondite; el disparo que sale de él lleva su bonus. */
        @SubscribeEvent
        public void onProjectile(EntityJoinLevelEvent event) {
            if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof Projectile proj)) return;
            if (!(proj.getOwner() instanceof ServerPlayer player)) return;
            State st = STATES.get(player.getUUID());
            if (st != null) {
                if (st.hidden) {
                    double bonus = AbilityService.number(AbilityService.params(CAMOUFLAGE), "first_shot_bonus", 0.2);
                    if (bonus > 0) HIDEOUT_SHOTS.put(proj, bonus);
                }
                st.still = 0;
                reveal(player, st);
            }
        }

        /** Escondite: los mobs a más de {@code hidden_range} bloques no lo detectan (de cerca, sí). */
        @SubscribeEvent
        public void onVisibility(LivingEvent.LivingVisibilityEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player) || !camouflaged(player)) return;
            Entity looker = event.getLookingEntity();
            double range = AbilityService.number(AbilityService.params(CAMOUFLAGE), "hidden_range", 12);
            if (looker != null && looker.distanceToSqr(player) > range * range) event.modifyVisibility(0);
        }

        /**
         * El primer disparo desde el Escondite hace +20 %. El primer proyectil tuyo que golpea al marcado hace +50 % y
         * gasta la marca.
         */
        @SubscribeEvent(priority = EventPriority.LOW)
        public void onHurt(LivingHurtEvent event) {
            if (!(event.getSource().getEntity() instanceof ServerPlayer player)) return;
            Entity direct = event.getSource().getDirectEntity();
            if (!(direct instanceof Projectile proj)) return;
            Double hideout = HIDEOUT_SHOTS.remove(proj);
            if (hideout != null && event.getAmount() > 0) {
                event.setAmount((float) (event.getAmount() * (1 + hideout)));
                LivingEntity t = event.getEntity();
                player.serverLevel().sendParticles(ParticleTypes.SPORE_BLOSSOM_AIR, t.getX(), t.getY() + t.getBbHeight() * 0.6, t.getZ(), 8, 0.3, 0.3, 0.3, 0);
            }
            State st = STATES.get(player.getUUID());
            if (st == null || st.marked == null || !st.marked.equals(event.getEntity().getUUID())) return;
            if (player.level().getGameTime() > st.markUntil) {
                st.marked = null;
                return;
            }
            st.marked = null;
            double bonus = AbilityService.number(AbilityService.params(SNIPER_MARK), "damage_bonus", 0.5);
            event.setAmount((float) (event.getAmount() * (1 + bonus)));
            LivingEntity t = event.getEntity();
            player.serverLevel().sendParticles(ParticleTypes.CRIT, t.getX(), t.getY() + t.getBbHeight() * 0.6, t.getZ(), 20, 0.3, 0.4, 0.3, 0.3);
            player.serverLevel().playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.ARROW_HIT_PLAYER, SoundSource.PLAYERS, 1f, 0.6f);
        }

        @SubscribeEvent
        public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            STATES.remove(event.getEntity().getUUID());
        }
    }
}
