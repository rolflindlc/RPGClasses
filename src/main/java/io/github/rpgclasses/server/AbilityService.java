package io.github.rpgclasses.server;

import com.google.gson.JsonObject;
import io.github.rpgclasses.core.ability.UnlockResolver;
import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.definition.Definitions.AbilityDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Punto de entrada de las habilidades en el servidor: qué tiene cada jugador, cooldowns y activación.
 * Los números de cada habilidad se leen siempre de su JSON (abilities/*.json).
 */
public final class AbilityService {

    /** Comportamiento de una habilidad activa. Devuelve true si se ha usado (y debe empezar el cooldown). */
    public interface Active {
        boolean activate(ServerPlayer player, JsonObject params);
    }

    private static final Map<String, Active> ACTIVES = new HashMap<>();
    private static final Map<String, java.util.function.ToDoubleFunction<ServerPlayer>> COOLDOWN_MODIFIERS = new HashMap<>();
    private static final JsonObject NO_PARAMS = new JsonObject();

    public static void register(String id, Active active) {
        ACTIVES.put(id, active);
    }

    /** Factor sobre el cooldown de una habilidad (perks y ramas que lo cambian). */
    public static void registerCooldownModifier(String id, java.util.function.ToDoubleFunction<ServerPlayer> factor) {
        COOLDOWN_MODIFIERS.put(id, factor);
    }

    public static Set<String> unlocked(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return Set.of();
        return ClassAccess.loadout(player).unlocked(DefinitionStore.SERVER::abilityDef);
    }

    public static boolean has(ServerPlayer player, String abilityId) {
        boolean has = unlocked(player).contains(abilityId);
        if (has) DebugLog.throttled(player, "ability:" + abilityId, 15_000, "pasiva", "{} comprobada (la tiene)", abilityId);
        return has;
    }

    public static JsonObject params(String abilityId) {
        AbilityDef def = DefinitionStore.SERVER.abilityDef(abilityId);
        return def == null ? NO_PARAMS : def.params();
    }

    public static double number(JsonObject params, String key, double fallback) {
        return params.has(key) && params.get(key).isJsonPrimitive() ? params.get(key).getAsDouble() : fallback;
    }

    public static int ticks(JsonObject params, String secondsKey, double fallbackSeconds) {
        return (int) Math.round(number(params, secondsKey, fallbackSeconds) * 20);
    }

    /**
     * Como {@link #number(JsonObject, String, double)}, pero el parámetro también puede ser un valor por nivel de
     * subclase ({@code {"values": [...]}} o {@code {"from", "to"}}, 10 niveles), que se evalúa con el nivel de
     * subclase del jugador (mínimo 1).
     */
    public static double levelNumber(ServerPlayer player, JsonObject params, String key, double fallback) {
        if (!params.has(key)) return fallback;
        com.google.gson.JsonElement v = params.get(key);
        if (v.isJsonPrimitive()) return v.getAsDouble();
        if (!v.isJsonObject()) return fallback;
        try {
            return io.github.rpgclasses.core.value.LevelValue.fromJson(v.getAsJsonObject(), 10).at(Math.max(1, subclassLevel(player)));
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    public static int levelTicks(ServerPlayer player, JsonObject params, String secondsKey, double fallbackSeconds) {
        return (int) Math.round(levelNumber(player, params, secondsKey, fallbackSeconds) * 20);
    }

    public static int subclassLevel(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data == null ? 0 : data.state.subclassLevel;
    }

    // --- Cooldowns (guardados con el jugador: reconectar no los reinicia) ---

    public static long remainingTicks(ServerPlayer player, String key) {
        if (io.github.rpgclasses.content.CreativeAmuletItem.carried(player)) return 0; // Amuleto del Creativo
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return 0;
        return Math.max(0, data.cooldowns.getOrDefault(key, 0L) - player.level().getGameTime());
    }

    public static void setCooldown(ServerPlayer player, String key, int ticks) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return;
        long now = player.level().getGameTime();
        data.cooldowns.values().removeIf(end -> end <= now);
        if (ticks > 0 && !io.github.rpgclasses.content.CreativeAmuletItem.carried(player)) data.cooldowns.put(key, now + ticks);
    }

    /** Quita el enfriamiento de una habilidad (p. ej. Paso de Sombra al matar a su objetivo). */
    public static void clearCooldown(ServerPlayer player, String key) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data != null) data.cooldowns.remove(key);
    }

    /** El jugador pulsa la tecla de la ranura {@code slot} (0, 1, 2). Todo se valida aquí. */
    public static void use(ServerPlayer player, int slot) {
        if (slot < 0 || !player.isAlive() || player.isSpectator()) return;
        // Las ranuras siguen el orden sin suspensiones (no se mueven al transformarse); una activa suspendida no se usa.
        var full = ClassAccess.fullLoadout(player);
        if (full == null) return;
        List<String> actives = UnlockResolver.actives(full.unlocked(DefinitionStore.SERVER::abilityDef), DefinitionStore.SERVER::abilityDef);
        if (slot >= actives.size()) return;
        String id = actives.get(slot);
        Component name = Component.translatable(Ids.langKey("ability", id, "name"));
        if (!unlocked(player).contains(id)) {
            DebugLog.event(player, "habilidad", "{} (ranura {}) suspendida: la otra clase no funciona mientras dura la transformación", id, slot);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.ability_suspended", name), true);
            return;
        }

        Active active = ACTIVES.get(id);
        if (active == null) {
            DebugLog.warn(player, "habilidad", "{} (ranura {}) no tiene código registrado", id, slot);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.ability_not_ready", name), true);
            return;
        }
        long remaining = remainingTicks(player, id);
        if (remaining > 0) {
            DebugLog.event(player, "habilidad", "{} en enfriamiento ({} s)", id, remaining / 20.0);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.ability_cooldown", name,
                    String.format(Locale.ROOT, "%.1f", remaining / 20.0)), true);
            return;
        }
        JsonObject params = params(id);
        boolean used;
        try {
            used = active.activate(player, params);
        } catch (Throwable t) {
            DebugLog.error(player, "habilidad", t, "{} lanzó una excepción al activarse (params {})", id, params);
            player.displayClientMessage(Component.translatable("message.rites_and_paths.debug.ability_error", String.valueOf(id))
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
            return;
        }
        if (!used) {
            DebugLog.event(player, "habilidad", "{} pulsada pero no se activó (condiciones no cumplidas); vida {}, en suelo {}",
                    id, player.getHealth(), player.onGround());
            return;
        }
        {
            double factor = COOLDOWN_MODIFIERS.containsKey(id) ? Math.max(0, COOLDOWN_MODIFIERS.get(id).applyAsDouble(player)) : 1;
            setCooldown(player, id, (int) Math.round(levelTicks(player, params, "cooldown_seconds", 0) * factor));
            DebugLog.event(player, "habilidad", "{} usada; enfriamiento {} s (factor {})", id,
                    levelTicks(player, params, "cooldown_seconds", 0) * factor / 20.0, factor);
            player.displayClientMessage(Component.translatable("msg.rites_and_paths.ability_used", name), true);
            Net.syncPlayer(player);
        }
    }

    private AbilityService() {}
}
