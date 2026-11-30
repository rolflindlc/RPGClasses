package io.github.rpgclasses.stage;

import io.github.rpgclasses.RpgClasses;
import io.github.rpgclasses.network.Net;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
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
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Etapas de progresión del modpack ({@code claude/adenda_etapas_progresion.md}): 8 etapas, cada una con un jefe y
 * varios minijefes. Se identifican por etiquetas de datapack ({@code rites_and_paths:stage_<n>_boss} y
 * {@code stage_<n>_miniboss}, n de 1 a 8) en vez de IDs de entidad fijos en el código, para poder confirmar o
 * cambiar qué entidad de cada mod es cada jefe sin tocar Java.
 * <p>
 * Mientras una etapa no esté completa (su jefe muerto y al menos {@link #MINIBOSS_REQUIRED} de sus minijefes),
 * el nivel de clase del jugador no puede superar el tope de esa etapa ({@link #STAGE_MAX_LEVEL}), aunque le sobre
 * XP o puntos de clase: el sobrante se queda guardado y se gasta al completarla. Es por jugador, no por equipo.
 * No depende de que FTB Quests esté instalado: esto solo controla el tope de nivel del mod; los capítulos de
 * FTB Quests son una guía aparte que usa sus propias misiones de "matar al jefe" para las recompensas.
 */
public final class StageService {
    public static final int STAGE_COUNT = 8;
    /** Nivel de clase (0-40) al que llega cada etapa. Coincide con el desbloqueo de subclase (15) y el tope de la clase base (30). */
    public static final int[] STAGE_MAX_LEVEL = {5, 10, 15, 20, 25, 30, 35, 40};
    /** Minijefes que hace falta matar (de los etiquetados en esa etapa) para poder avanzar a la siguiente. */
    public static final int[] MINIBOSS_REQUIRED = {2, 2, 3, 3, 3, 4, 4, 4};

    private StageService() {}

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

    /** Nivel de clase máximo (0-40) al que puede llegar el jugador mientras no complete su etapa actual. */
    public static int maxAllowedLevel(ServerPlayer player) {
        return STAGE_MAX_LEVEL[stage(player)];
    }

    /** Si el jugador ya mató al jefe y al mínimo de minijefes de su etapa actual. */
    public static boolean stageRequirementsMet(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return false;
        int st = clampStage(data.stage);
        if (!data.stageBossesKilled.contains(st)) return false;
        return countMinibosses(data, st) >= MINIBOSS_REQUIRED[st];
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

    /** Pasa a la siguiente etapa si el jugador ya llegó al tope de nivel de la actual y la cumple entera. No hace nada si no. */
    public static void tryAdvance(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return;
        int st = clampStage(data.stage);
        if (st >= STAGE_COUNT - 1) return;
        if (data.state.totalLevel() < STAGE_MAX_LEVEL[st]) return;
        if (!stageRequirementsMet(player)) return;
        data.stage = st + 1;
        player.sendSystemMessage(Component.translatable("msg.rites_and_paths.stage_advance", st + 2).withStyle(ChatFormatting.GOLD));
        player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1f, 1f);
        Net.syncProgress(player);
    }

    /** Apunta la muerte de un jefe o minijefe de etapa si lo mata un jugador, e intenta avanzar de etapa. */
    @SubscribeEvent
    public void onDeath(LivingDeathEvent event) {
        LivingEntity dead = event.getEntity();
        if (dead.level().isClientSide || event.isCanceled()) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(dead.getType());
        if (id == null) return;
        PlayerClassData data = PlayerClassDataProvider.get(player);
        if (data == null) return;
        int st = clampStage(data.stage);
        boolean changed = false;
        if (dead.getType().is(bossTag(st)) && data.stageBossesKilled.add(st)) changed = true;
        if (dead.getType().is(minibossTag(st)) && data.minibossesKilled.add(id.toString())) changed = true;
        if (changed) {
            tryAdvance(player);
            Net.syncProgress(player);
        }
    }
}
