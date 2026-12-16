package io.github.rpgclasses.compat.irons;

import com.google.gson.JsonObject;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.server.AbilityService;
import io.github.rpgclasses.server.DebugLog;
import io.github.rpgclasses.server.MechanicService;
import io.github.rpgclasses.server.SessionState;
import io.redspace.ironsspellbooks.api.events.ModifySpellLevelEvent;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.events.SpellPreCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.registry.AttributeRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * Mago (revisión de balance del 07-12-2026): Sobrecarga y los rasgos de rama llena.
 * <ul>
 *   <li><b>Sobrecarga</b> (activa, nivel 15, en lugar de Conjuro Gratuito II): durante {@code window_seconds} (10 s) el
 *   siguiente conjuro sube {@code spell_levels} (2) niveles, aunque pase de su máximo (decisión del usuario del 07-12-2026;
 *   Iron's ya lo permite con los anillos de afinidad, que tampoco tienen tope). Se hace en {@link ModifySpellLevelEvent}
 *   del servidor, así que ese lanzamiento cuesta, tarda y pega como el nivel nuevo. Al empezar a lanzarlo se gasta y el
 *   maná deja de regenerarse {@code regen_lock_seconds} (8 s): mana_regen a −100 %.</li>
 *   <li><b>Plenitud</b> (Poder llena): los conjuros lanzados con el maná en {@code mana_threshold} (75 %) o más hacen
 *   +{@code full_mana_bonus} (+15 %) de daño (el maná se mira antes de pagar el conjuro).</li>
 *   <li><b>Segundo Aliento Arcano</b> (Reserva llena): al bajar de {@code mana_floor} (15 %) recuperas de golpe
 *   {@code restore_fraction} (30 %) del maná máximo, cada {@code cooldown_seconds} (90 s).</li>
 *   <li><b>Alternancia</b> (Cadencia llena): lanzar un conjuro de otra escuela que el anterior quita
 *   {@code cooldown_cut_seconds} (1 s) a la recarga de tus demás conjuros.</li>
 * </ul>
 */
public final class MageTraits {
    public static final String OVERLOAD = Ids.NS + ":overload";
    public static final String PLENITUDE = "plenitude";
    public static final String SECOND_WIND = "arcane_second_wind";
    public static final String ALTERNATION = "alternation";
    private static final String CD_SECOND_WIND = "rites_and_paths:arcane_second_wind";
    private static final UUID REGEN_LOCK_ID = UUID.fromString("5b1e9d27-83c4-4f0a-9e6d-2c7a41f8b390");
    /** Ventana en la que cuenta el daño de un conjuro lanzado con el maná alto (proyectiles, rayos y efectos cortos). */
    private static final int PLENITUDE_TICKS = 200;

    /** Sobrecarga preparada: jugador -> tick de juego en que caduca. */
    private static final Map<UUID, Long> ARMED = SessionState.track(new HashMap<>());
    /** Maná sin regenerar tras la Sobrecarga: jugador -> tick de juego en que se devuelve la regeneración. */
    private static final Map<UUID, Long> REGEN_LOCK = SessionState.track(new HashMap<>());
    /** Plenitud: jugador -> conjuro lanzado con el maná alto -> tick de juego hasta el que su daño cuenta. */
    private static final Map<UUID, Map<String, Long>> FULL_CASTS = SessionState.track(new HashMap<>());
    /** Alternancia: escuela del último conjuro lanzado. */
    private static final Map<UUID, String> LAST_SCHOOL = SessionState.track(new HashMap<>());

    private MageTraits() {}

    static void init() {
        AbilityService.register(OVERLOAD, MageTraits::arm);
        MinecraftForge.EVENT_BUS.register(new MageEvents());
    }

    private static boolean arm(ServerPlayer player, JsonObject params) {
        ARMED.put(player.getUUID(), player.level().getGameTime() + AbilityService.ticks(params, "window_seconds", 10));
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.8f, 1.6f);
        player.displayClientMessage(Component.translatable("msg.rites_and_paths.overload.armed"), true);
        return true;
    }

    /** Plenitud: factor de daño del conjuro {@code spellId} (1 si no se lanzó con el maná alto). */
    static double damageFactor(ServerPlayer player, String spellId) {
        Map<String, Long> casts = FULL_CASTS.get(player.getUUID());
        if (casts == null || spellId == null) return 1;
        Long until = casts.get(spellId);
        if (until == null || player.level().getGameTime() > until) return 1;
        ActiveMechanic m = MechanicService.findFull(player, PLENITUDE);
        return m == null ? 1 : 1 + m.number("full_mana_bonus", 0.15);
    }

    private static float maxMana(ServerPlayer player) {
        return (float) player.getAttributeValue(AttributeRegistry.MAX_MANA.get());
    }

    private static void lockRegen(ServerPlayer player, int ticks) {
        AttributeInstance regen = player.getAttribute(AttributeRegistry.MANA_REGEN.get());
        if (regen == null || ticks <= 0) return;
        regen.removeModifier(REGEN_LOCK_ID);
        regen.addTransientModifier(new AttributeModifier(REGEN_LOCK_ID, "rites_and_paths overload", -1.0,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
        REGEN_LOCK.put(player.getUUID(), player.level().getGameTime() + ticks);
    }

    private static void unlockRegen(ServerPlayer player) {
        AttributeInstance regen = player.getAttribute(AttributeRegistry.MANA_REGEN.get());
        if (regen != null) regen.removeModifier(REGEN_LOCK_ID);
    }

    /** Segundo Aliento Arcano: lo mira el tick del servidor cada 5 ticks. */
    private static void secondWind(ServerPlayer player) {
        ActiveMechanic m = MechanicService.findFull(player, SECOND_WIND);
        if (m == null || !player.isAlive() || player.isCreative() || AbilityService.remainingTicks(player, CD_SECOND_WIND) > 0) return;
        MagicData magic = MagicData.getPlayerMagicData(player);
        float max = maxMana(player);
        if (magic == null || max <= 0 || magic.getMana() >= max * m.number("mana_floor", 0.15)) return;
        magic.setMana(Math.min(max, magic.getMana() + max * (float) m.number("restore_fraction", 0.3)));
        IronsCompat.syncMana(player, magic);
        AbilityService.setCooldown(player, CD_SECOND_WIND, (int) Math.round(m.number("cooldown_seconds", 90) * 20));
        player.serverLevel().sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1, player.getZ(), 30, 0.4, 0.6, 0.4, 0.5);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE,
                SoundSource.PLAYERS, 1.0f, 1.2f);
        player.displayClientMessage(Component.translatable("msg.rites_and_paths.second_wind"), true);
        DebugLog.event(player, "rasgo", "Segundo Aliento Arcano: maná {} / {}", magic.getMana(), max);
    }

    public static final class MageEvents {
        /** Sobrecarga: todo cálculo de nivel del servidor sube mientras está preparada; cuenta el del lanzamiento. */
        @SubscribeEvent
        public void onSpellLevel(ModifySpellLevelEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player) || ARMED.isEmpty()) return;
            Long until = ARMED.get(player.getUUID());
            if (until == null) return;
            if (player.level().getGameTime() > until) {
                ARMED.remove(player.getUUID());
                return;
            }
            // Sin tope: puede pasar del nivel máximo del conjuro, como los anillos de afinidad de Iron's.
            int extra = (int) Math.round(AbilityService.number(AbilityService.params(OVERLOAD), "spell_levels", 2));
            if (extra > 0) event.setLevel(event.getLevel() + extra);
        }

        /** El conjuro sobrecargado empieza: la Sobrecarga se gasta y el maná deja de regenerarse. */
        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void onPreCast(SpellPreCastEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            Long until = ARMED.remove(player.getUUID());
            if (until == null || player.level().getGameTime() > until) return;
            lockRegen(player, AbilityService.ticks(AbilityService.params(OVERLOAD), "regen_lock_seconds", 8));
            AbstractSpell spell = SpellRegistry.getSpell(event.getSpellId());
            Component name = spell == null ? Component.literal(event.getSpellId()) : spell.getDisplayName(player);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.overload.cast", name, event.getSpellLevel()), true);
            player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, player.getX(), player.getY() + 1.2, player.getZ(), 20, 0.4, 0.5, 0.4, 0.2);
            DebugLog.event(player, "habilidad", "Sobrecarga: {} a nivel {}", event.getSpellId(), event.getSpellLevel());
        }

        /** Plenitud (maná antes de pagar) y Alternancia (cambio de escuela). */
        @SubscribeEvent
        public void onCast(SpellOnCastEvent event) {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            String spellId = event.getSpellId();
            if (spellId == null || "irons_spellbooks:none".equals(spellId)) return;
            ActiveMechanic plenitude = MechanicService.findFull(player, PLENITUDE);
            if (plenitude != null) {
                MagicData magic = MagicData.getPlayerMagicData(player);
                float max = maxMana(player);
                Map<String, Long> casts = FULL_CASTS.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
                long now = player.level().getGameTime();
                casts.values().removeIf(t -> t < now);
                if (magic != null && max > 0 && magic.getMana() >= max * plenitude.number("mana_threshold", 0.75)) {
                    casts.put(spellId, now + PLENITUDE_TICKS);
                } else {
                    casts.remove(spellId);
                }
            }
            ActiveMechanic alternation = MechanicService.findFull(player, ALTERNATION);
            if (alternation != null && event.getSchoolType() != null) {
                String school = event.getSchoolType().getId().toString();
                String last = LAST_SCHOOL.put(player.getUUID(), school);
                if (last != null && !last.equals(school)) {
                    int ticks = (int) Math.round(alternation.number("cooldown_cut_seconds", 1) * 20);
                    IronsCompat.cutCooldowns(player, ticks, spellId);
                }
            }
        }

        @SubscribeEvent
        public void onServerTick(TickEvent.ServerTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            MinecraftServer server = event.getServer();
            if (!REGEN_LOCK.isEmpty()) {
                for (Iterator<Map.Entry<UUID, Long>> it = REGEN_LOCK.entrySet().iterator(); it.hasNext(); ) {
                    Map.Entry<UUID, Long> e = it.next();
                    ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
                    if (p == null) {
                        it.remove();
                    } else if (p.level().getGameTime() >= e.getValue()) {
                        unlockRegen(p);
                        it.remove();
                    }
                }
            }
            if (server.getTickCount() % 5 != 0) return;
            for (ServerPlayer p : server.getPlayerList().getPlayers()) secondWind(p);
        }

        @SubscribeEvent
        public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
            UUID id = event.getEntity().getUUID();
            ARMED.remove(id);
            REGEN_LOCK.remove(id);
            FULL_CASTS.remove(id);
            LAST_SCHOOL.remove(id);
            if (event.getEntity() instanceof ServerPlayer p) unlockRegen(p);
        }
    }
}
