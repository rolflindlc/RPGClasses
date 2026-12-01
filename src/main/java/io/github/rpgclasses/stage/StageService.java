package io.github.rpgclasses.stage;

import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.config.ServerConfig;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import io.github.rpgclasses.server.Allies;
import io.github.rpgclasses.server.SessionState;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.tags.ITagManager;

/**
 * Etapas de progresión del modpack ({@code claude/adenda_etapas_progresion.md}): 8 etapas, cada una con un jefe y
 * varios minijefes. Se identifican por etiquetas de datapack ({@code rites_and_paths:stage_<n>_boss} y
 * {@code stage_<n>_miniboss}, n de 1 a 8) en vez de IDs de entidad fijos en el código, para poder confirmar o
 * cambiar qué entidad de cada mod es cada jefe sin tocar Java.
 * <p>
 * Mientras una etapa no esté completa (su jefe muerto y al menos {@link #MINIBOSS_REQUIRED} de sus minijefes),
 * el nivel de clase del jugador no puede superar el tope de esa etapa ({@link #STAGE_MAX_LEVEL}), aunque le sobre
 * XP o puntos de clase: el sobrante se queda guardado y se gasta al completarla. Es por jugador, no por equipo: cada
 * jugador que le hizo daño al jefe (él o lo suyo: mascotas, invocaciones, torretas…) se lo apunta, como los puntos por
 * jefe de {@code ClassPoints}.
 * <p>
 * Una etapa solo limita si la etiqueta de su jefe tiene alguna entidad y el sistema está activo en la config
 * ({@code progression.stages.enabled}): sin el datapack de etapas, el mod no pone ningún tope. No depende de que
 * FTB Quests esté instalado: esto solo controla el tope de nivel del mod; los capítulos de FTB Quests son una guía
 * aparte que usa sus propias misiones de "matar al jefe" para las recompensas.
 */
public final class StageService {
    public static final int STAGE_COUNT = 8;
    /** Nivel de clase (0-40) al que llega cada etapa. Coincide con el desbloqueo de subclase (15) y el tope de la clase base (30). */
    public static final int[] STAGE_MAX_LEVEL = {5, 10, 15, 20, 25, 30, 35, 40};
    /** Minijefes que hace falta matar (de los etiquetados en esa etapa) para poder avanzar a la siguiente. */
    public static final int[] MINIBOSS_REQUIRED = {2, 2, 3, 3, 3, 4, 4, 4};
    /** Sin ninguna etapa que limite, el tope lo ponen solo las reglas de la clase. */
    private static final int NO_CAP = Integer.MAX_VALUE;

    /** Jugadores que han hecho daño a cada jefe o minijefe de etapa vivo (se apuntan todos al morir). */
    private static final Map<UUID, Set<UUID>> PARTICIPANTS = SessionState.track(new HashMap<>());

    /** Instancia solo para el bus de eventos. */
    public StageService() {
    }

    public static TagKey<EntityType<?>> bossTag(int stage) {
        return TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(RpgClasses.MODID, "stage_" + (stage + 1) + "_boss"));
    }

    public static TagKey<EntityType<?>> minibossTag(int stage) {
        return TagKey.create(Registries.ENTITY_TYPE, new ResourceLocation(RpgClasses.MODID, "stage_" + (stage + 1) + "_miniboss"));
    }

    /** Etapa actual del jugador (0-7). */
    public static int stage(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data == null ? 0 : clampStage(data.stage);
    }

    private static int clampStage(int stage) {
        return Math.max(0, Math.min(STAGE_COUNT - 1, stage));
    }

    /** Entidades de una etiqueta (0 si no existe o aún no se han cargado las etiquetas). */
    private static int tagSize(TagKey<EntityType<?>> tag) {
        ITagManager<EntityType<?>> tags = ForgeRegistries.ENTITY_TYPES.tags();
        return tags == null ? 0 : tags.getTag(tag).size();
    }

    /** ¿Esta etapa limita el nivel? Solo con el sistema activo y algún jefe en su etiqueta. */
    public static boolean gated(int stage) {
        return ServerConfig.STAGES_ENABLED.get() && tagSize(bossTag(stage)) > 0;
    }

    /** Minijefes que exige la etapa: nunca más de los que tiene su etiqueta (si no, no se podría completar). */
    public static int minibossesRequired(int stage) {
        return Math.min(MINIBOSS_REQUIRED[stage], tagSize(minibossTag(stage)));
    }

    /**
     * Nivel de clase máximo al que puede llegar el jugador ahora: el tope de la primera etapa que limita a partir de la
     * suya ({@link #NO_CAP} si ninguna limita).
     */
    public static int maxAllowedLevel(ServerPlayer player) {
        for (int st = stage(player); st < STAGE_COUNT; st++) {
            if (gated(st)) return STAGE_MAX_LEVEL[st];
        }
        return NO_CAP;
    }

    /** Si el jugador ya mató al jefe y al mínimo de minijefes de su etapa actual. */
    public static boolean stageRequirementsMet(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data != null && requirementsMet(data, clampStage(data.stage));
    }

    private static boolean requirementsMet(PlayerClassData data, int stage) {
        return data.stageBossesKilled.contains(stage) && countMinibosses(data, stage) >= minibossesRequired(stage);
    }

    /** Minijefes de esta etapa que el jugador ya ha matado (para {@code /clase etapa}). */
    public static int minibossesKilled(ServerPlayer player, int stage) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data == null ? 0 : countMinibosses(data, clampStage(stage));
    }

    private static int countMinibosses(PlayerClassData data, int stage) {
        TagKey<EntityType<?>> tag = minibossTag(stage);
        int count = 0;
        for (String id : data.minibossesKilled) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            EntityType<?> type = rl == null ? null : ForgeRegistries.ENTITY_TYPES.getValue(rl);
            if (type != null && type.is(tag)) count++;
        }
        return count;
    }

    /**
     * Avanza todas las etapas que el jugador ya tiene superadas: las que no limitan, en cuanto llega a su tope de nivel;
     * las que limitan, además con su jefe y sus minijefes. No hace nada si no puede avanzar.
     */
    public static void tryAdvance(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return;
        int start = clampStage(data.stage);
        int st = start;
        while (st < STAGE_COUNT - 1 && data.state.totalLevel() >= STAGE_MAX_LEVEL[st] && (!gated(st) || requirementsMet(data, st))) {
            st++;
        }
        if (st == start) return;
        data.stage = st;
        player.sendSystemMessage(Component.translatable("msg.rites_and_paths.stage_advance", st + 1).withStyle(ChatFormatting.GOLD));
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1f);
        Net.syncProgress(player);
    }

    /** ¿Es jefe o minijefe de alguna etapa? */
    private static boolean isStageEntity(EntityType<?> type) {
        for (int st = 0; st < STAGE_COUNT; st++) {
            if (type.is(bossTag(st)) || type.is(minibossTag(st))) return true;
        }
        return false;
    }

    /** Apunta a cada jugador que hace daño a un jefe o minijefe de etapa. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onHurt(LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide || event.isCanceled() || !isStageEntity(target.getType())) return;
        // También el daño de sus mascotas, invocaciones, torretas y larvas.
        UUID player = Allies.creditedPlayer(event.getSource());
        if (player != null) PARTICIPANTS.computeIfAbsent(target.getUUID(), k -> new HashSet<>()).add(player);
    }

    /**
     * Apunta la muerte de un jefe o minijefe a todos los jugadores que le hicieron daño (y a quien lo mató), sea de la
     * etapa que sea: si alguien se adelanta, no tiene que volver a matarlo al llegar. Luego intenta avanzar de etapa.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide || event.isCanceled() || dead.getServer() == null) return;
        Set<UUID> players = PARTICIPANTS.remove(dead.getUUID());
        if (!isStageEntity(dead.getType())) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(dead.getType());
        if (id == null) return;
        Set<UUID> credited = players == null ? new HashSet<>() : players;
        UUID killer = Allies.creditedPlayer(event.getSource());
        if (killer != null) credited.add(killer);
        for (UUID uuid : credited) {
            ServerPlayer player = dead.getServer().getPlayerList().getPlayer(uuid);
            PlayerClassData data = player == null ? null : PlayerClassDataProvider.get(player);
            if (data == null) continue;
            boolean changed = false;
            for (int st = 0; st < STAGE_COUNT; st++) {
                if (dead.getType().is(bossTag(st)) && data.stageBossesKilled.add(st)) changed = true;
                if (dead.getType().is(minibossTag(st)) && data.minibossesKilled.add(id.toString())) changed = true;
            }
            if (changed) {
                tryAdvance(player);
                Net.syncProgress(player);
            }
        }
    }
}
