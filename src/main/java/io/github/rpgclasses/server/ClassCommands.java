package io.github.rpgclasses.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.rpgclasses.config.ServerConfig;
import io.github.rpgclasses.core.Ids;
import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.definition.Definitions.BranchDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.core.progression.ProgressionRules;
import io.github.rpgclasses.core.stat.StatCalculator;
import io.github.rpgclasses.core.stat.StatMath;
import io.github.rpgclasses.registry.ModAttributes;
import io.github.rpgclasses.network.Packets.ClassAction.Action;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * /clase  (cualquier jugador): elegir, punto, subclase, subpunto, reiniciar, info.
 * /clases (operadores): info, reset, validar.
 * Los comandos de jugador pasan por ProgressionService, igual que hará la interfaz gráfica.
 */
public final class ClassCommands {

    private static final SuggestionProvider<CommandSourceStack> CLASS_IDS =
            (ctx, builder) -> SharedSuggestionProvider.suggest(DefinitionStore.SERVER.classIds(), builder);

    private static final SuggestionProvider<CommandSourceStack> BRANCH_IDS = (ctx, builder) -> {
        List<String> ids = new ArrayList<>();
        ServerPlayer player = ctx.getSource().getPlayer();
        PlayerClassData data = player == null ? null : PlayerClassDataProvider.get(player);
        ClassDef def = data == null ? null : DefinitionStore.SERVER.classDef(data.state.classId);
        if (def != null) for (BranchDef b : def.branches()) ids.add(b.id());
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    private static final SuggestionProvider<CommandSourceStack> SUBCLASS_IDS = (ctx, builder) -> {
        ServerPlayer player = ctx.getSource().getPlayer();
        PlayerClassData data = player == null ? null : PlayerClassDataProvider.get(player);
        ClassDef def = data == null ? null : DefinitionStore.SERVER.classDef(data.state.classId);
        return SharedSuggestionProvider.suggest(def == null ? List.<String>of() : def.subclasses(), builder);
    };

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("clase")
                .then(Commands.literal("elegir").then(Commands.argument("id", ResourceLocationArgument.id()).suggests(CLASS_IDS)
                        .executes(c -> act(c, Action.CHOOSE_CLASS, ResourceLocationArgument.getId(c, "id").toString()))))
                .then(Commands.literal("punto").then(Commands.argument("rama", StringArgumentType.word()).suggests(BRANCH_IDS)
                        .executes(c -> act(c, Action.SPEND_BRANCH, StringArgumentType.getString(c, "rama")))))
                .then(Commands.literal("subclase").then(Commands.argument("id", ResourceLocationArgument.id()).suggests(SUBCLASS_IDS)
                        .executes(c -> act(c, Action.CHOOSE_SUBCLASS, ResourceLocationArgument.getId(c, "id").toString()))))
                .then(Commands.literal("subpunto").executes(c -> act(c, Action.SPEND_SUBCLASS, "")))
                // Segunda clase (multiclase): ocupa el hueco de la subclase. Hasta que haya pantalla, se maneja por comandos.
                .then(Commands.literal("segunda").then(Commands.argument("id", ResourceLocationArgument.id()).suggests(CLASS_IDS)
                        .then(Commands.argument("rama", StringArgumentType.word())
                                .executes(c -> act(c, Action.CHOOSE_SECONDARY, ResourceLocationArgument.getId(c, "id") + "/"
                                        + StringArgumentType.getString(c, "rama"))))))
                .then(Commands.literal("segundapunto").executes(c -> act(c, Action.SPEND_SECONDARY, "")))
                .then(Commands.literal("segundaperk").then(Commands.argument("perk", StringArgumentType.word())
                        .executes(c -> act(c, Action.CHOOSE_SECONDARY_PERK, StringArgumentType.getString(c, "perk")))))
                .then(Commands.literal("comprar").executes(c -> act(c, Action.BUY_POINTS, "1"))
                        .then(Commands.literal("todos").executes(c -> act(c, Action.BUY_POINTS, "max"))))
                .then(Commands.literal("reiniciar")
                        .then(Commands.literal("clase").executes(c -> act(c, Action.RESPEC_CLASS, "")))
                        .then(Commands.literal("subclase").executes(c -> act(c, Action.RESPEC_SUBCLASS, "")))
                        .then(Commands.literal("segunda").executes(c -> act(c, Action.RESPEC_SECONDARY, ""))))
                .then(Commands.literal("info").executes(c -> info(c.getSource(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("etapa").executes(c -> stageInfo(c.getSource(), c.getSource().getPlayerOrException()))));

        // /raza (cualquier jugador): la raza es permanente; aquí solo se consulta o se elige (también hay pantalla).
        dispatcher.register(Commands.literal("raza")
                .then(Commands.literal("info").executes(c -> raceInfo(c.getSource(), c.getSource().getPlayerOrException())))
                .then(Commands.literal("ritos").executes(c -> {
                    io.github.rpgclasses.content.race.Rites.showStatus(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("elegir").then(Commands.argument("raza", ResourceLocationArgument.id()).suggests(RACE_IDS)
                        .then(Commands.argument("subraza", StringArgumentType.word())
                                .executes(c -> act(c, Action.CHOOSE_RACE, ResourceLocationArgument.getId(c, "raza") + "/"
                                        + StringArgumentType.getString(c, "subraza"))))))
                .then(Commands.literal("muro").then(Commands.argument("disciplina", ResourceLocationArgument.id())
                        .suggests((c, b) -> SharedSuggestionProvider.suggest(Ids.DISCIPLINES, b))
                        .executes(c -> act(c, Action.CHOOSE_WALL, ResourceLocationArgument.getId(c, "disciplina").toString())))));

        dispatcher.register(Commands.literal("clases").requires(s -> s.hasPermission(2))
                .then(Commands.literal("raza")
                        .then(Commands.literal("set").then(Commands.argument("jugador", EntityArgument.player())
                                .then(Commands.argument("raza", ResourceLocationArgument.id()).suggests(RACE_IDS)
                                        .then(Commands.argument("subraza", StringArgumentType.word())
                                                .executes(c -> adminRace(c, 0))
                                                .then(Commands.argument("rango", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                                                        .executes(c -> adminRace(c, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "rango"))))))))
                        .then(Commands.literal("rango").then(Commands.argument("jugador", EntityArgument.player())
                                .then(Commands.argument("rango", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 3))
                                        .executes(c -> {
                                            ServerPlayer target = EntityArgument.getPlayer(c, "jugador");
                                            boolean ok = ProgressionService.adminSetRank(target,
                                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "rango"));
                                            return raceInfoOrFail(c.getSource(), target, ok);
                                        }))))
                        .then(Commands.literal("quitar").then(Commands.argument("jugador", EntityArgument.player())
                                .executes(c -> {
                                    ServerPlayer target = EntityArgument.getPlayer(c, "jugador");
                                    return raceInfoOrFail(c.getSource(), target, ProgressionService.adminSetRace(target, null, null, 0));
                                }))))
                .then(Commands.literal("info").then(Commands.argument("jugador", EntityArgument.player())
                        .executes(c -> info(c.getSource(), EntityArgument.getPlayer(c, "jugador")))))
                .then(Commands.literal("reset").then(Commands.argument("jugador", EntityArgument.player())
                        .executes(c -> {
                            ServerPlayer target = EntityArgument.getPlayer(c, "jugador");
                            ProgressionService.adminReset(target);
                            c.getSource().sendSuccess(() -> Component.translatable("msg.rites_and_paths.reset_done", target.getDisplayName()), true);
                            return 1;
                        })))
                .then(Commands.literal("validar").executes(c -> validate(c.getSource())))
                .then(Commands.literal("puntos").then(Commands.argument("jugador", EntityArgument.player())
                        .then(Commands.argument("cantidad", com.mojang.brigadier.arguments.IntegerArgumentType.integer(-40, 40))
                                .executes(c -> givePoints(c.getSource(), EntityArgument.getPlayer(c, "jugador"),
                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "cantidad"))))))
                .then(io.github.rpgclasses.difficulty.DifficultyMenu.command())
                .then(io.github.rpgclasses.druid.BestiaryCommand.command())
                .then(Commands.literal("debug")
                        .then(Commands.literal("item").executes(c -> debugItem(c.getSource())))
                        .then(Commands.literal("stats").executes(c -> debugStats(c.getSource())))
                        .then(Commands.literal("log")
                                .then(Commands.literal("on").executes(c -> setLog(c.getSource(), true)))
                                .then(Commands.literal("off").executes(c -> setLog(c.getSource(), false)))
                                .then(Commands.literal("ver").executes(c -> showLog(c.getSource(), 15))
                                        .then(Commands.argument("lineas", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 100))
                                                .executes(c -> showLog(c.getSource(),
                                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c, "lineas"))))))
                        .then(Commands.literal("volcar").executes(c -> dump(c.getSource(), c.getSource().getPlayerOrException()))
                                .then(Commands.argument("jugador", EntityArgument.player())
                                        .executes(c -> dump(c.getSource(), EntityArgument.getPlayer(c, "jugador")))))));
    }

    private static final SuggestionProvider<CommandSourceStack> RACE_IDS =
            (ctx, builder) -> SharedSuggestionProvider.suggest(io.github.rpgclasses.core.definition.RaceStore.SERVER.ids(), builder);

    private static int adminRace(CommandContext<CommandSourceStack> c, int rank) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(c, "jugador");
        boolean ok = ProgressionService.adminSetRace(target, ResourceLocationArgument.getId(c, "raza").toString(),
                StringArgumentType.getString(c, "subraza"), rank);
        return raceInfoOrFail(c.getSource(), target, ok);
    }

    private static int raceInfoOrFail(CommandSourceStack source, ServerPlayer target, boolean ok) {
        if (!ok) {
            source.sendFailure(Component.translatable("msg.rites_and_paths.result.unknown_race"));
            return 0;
        }
        return raceInfo(source, target);
    }

    private static int raceInfo(CommandSourceStack source, ServerPlayer target) {
        PlayerClassData data = PlayerClassDataProvider.get(target);
        if (data == null) return 0;
        ProgressState s = data.state;
        if (s.raceId == null) {
            source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.race_none", target.getDisplayName()), false);
            return 1;
        }
        List<String> walls = new ArrayList<>();
        for (String w : s.humanWalls) walls.add(Component.translatable(Ids.langKey("discipline", w, "name")).getString());
        source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.race_info", target.getDisplayName(),
                Component.translatable(Ids.langKey("race", s.raceId, "name")),
                Component.translatable(Ids.langKey("subrace", s.raceId + "." + s.subraceId, "name")), s.raceRank,
                walls.isEmpty() ? "" : " | " + String.join(", ", walls)), false);
        return 1;
    }

    private static int act(CommandContext<CommandSourceStack> ctx, Action action, String arg) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        return ProgressionService.performAndReport(player, action, arg).ok() ? 1 : 0;
    }

    /** Administración: suma (o quita, con negativo) puntos al saldo, sin pasar de 40 en total ni bajar de 0. */
    private static int givePoints(CommandSourceStack source, ServerPlayer target, int amount) {
        PlayerClassData data = PlayerClassDataProvider.get(target);
        if (data == null) return 0;
        ProgressState s = data.state;
        int changed = amount >= 0 ? ProgressionRules.addPoints(s, amount) : -Math.min(s.pointBalance, -amount);
        if (amount < 0) s.pointBalance += changed;
        ClassPoints.touch(target);
        io.github.rpgclasses.network.Net.syncProgress(target);
        source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.points_admin", target.getDisplayName(), changed, s.pointBalance), true);
        return changed;
    }

    private static int info(CommandSourceStack source, ServerPlayer target) {
        PlayerClassData data = PlayerClassDataProvider.get(target);
        if (data == null) return 0;
        ProgressState s = data.state;
        Component none = Component.translatable("msg.rites_and_paths.none");
        Component className = s.classId == null ? none : Component.translatable(Ids.langKey("class", s.classId, "name"));
        Component subName = s.subclassId == null ? none : Component.translatable(Ids.langKey("subclass", s.subclassId, "name"));
        int cap = ProgressionRules.subclassCap(s.basePoints());
        Component next = s.ownedPoints() >= ProgressionRules.MAX_POINTS
                ? Component.translatable("msg.rites_and_paths.max_level")
                : Component.translatable("msg.rites_and_paths.next_cost",
                        ProgressionRules.nextCost(s, ServerConfig.XP_COST_MULTIPLIER.get(), ClassPoints.discount(target)));
        source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.info",
                className, s.basePoints(), subName, s.subclassLevel, cap, next), false);
        source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.points_info", s.pointBalance, s.ownedPoints(),
                ProgressionRules.MAX_POINTS, s.bossesCredited.size()), false);
        ClassPoints.Balance balance = ClassPoints.balance(target);
        if (balance != null) {
            long pct = Math.round(-balance.discount() * 100);
            Component price = pct == 0 ? Component.translatable("msg.rites_and_paths.catch_up_normal")
                    : Component.literal((pct > 0 ? "+" : "−") + Math.abs(pct) + " %");
            source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.catch_up_info", balance.activeOthers(),
                    ServerConfig.CATCH_UP_MIN_PLAYERS.get(), String.format(java.util.Locale.ROOT, "%.1f", balance.average()), price), false);
        }
        if (s.classId != null && DefinitionStore.SERVER.classDef(s.classId) == null) {
            source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.suspended").withStyle(ChatFormatting.YELLOW), false);
        }
        return 1;
    }

    /** Diagnóstico de la etapa de progresión del modpack (adenda_etapas_progresion.md). */
    private static int stageInfo(CommandSourceStack source, ServerPlayer target) {
        PlayerClassData data = PlayerClassDataProvider.get(target);
        if (data == null) return 0;
        int stage = io.github.rpgclasses.stage.StageService.stage(target);
        int maxLevel = io.github.rpgclasses.stage.StageService.maxAllowedLevel(target);
        String key = "msg." + io.github.rpgclasses.RpgClasses.MODID + ".stage_info";
        Object cap = maxLevel == Integer.MAX_VALUE ? Component.translatable(key + ".no_cap") : maxLevel;
        Component head = Component.translatable(key, stage + 1, io.github.rpgclasses.stage.StageService.STAGE_COUNT, cap,
                data.state.totalLevel());
        Component detail;
        if (io.github.rpgclasses.stage.StageService.gated(stage)) {
            boolean bossDead = data.stageBossesKilled.contains(stage);
            boolean ready = io.github.rpgclasses.stage.StageService.stageRequirementsMet(target);
            detail = Component.translatable(key + ".gated",
                    Component.translatable(key + (bossDead ? ".boss_dead" : ".boss_alive")),
                    io.github.rpgclasses.stage.StageService.minibossesKilled(target, stage),
                    io.github.rpgclasses.stage.StageService.minibossesRequired(stage),
                    Component.translatable(key + (ready ? ".ready" : ".not_ready")));
        } else {
            detail = Component.translatable(key + ".ungated");
        }
        source.sendSuccess(() -> head, false);
        source.sendSuccess(() -> detail, false);
        return 1;
    }

    private static int validate(CommandSourceStack source) {
        Map<String, List<String>> errors = DefinitionStore.SERVER.errors();
        if (errors.isEmpty()) {
            int count = DefinitionStore.SERVER.classIds().size();
            source.sendSuccess(() -> Component.translatable("msg.rites_and_paths.validate_ok", count), false);
            return 1;
        }
        for (Map.Entry<String, List<String>> e : errors.entrySet()) {
            for (String message : e.getValue()) {
                source.sendFailure(Component.literal(e.getKey() + ": " + message));
            }
        }
        return 0;
    }

    /** Disciplina del objeto en la mano principal y la regla que la decide. */
    private static int debugItem(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        WeaponClassifier.Classification c = WeaponClassifier.classify(player.getMainHandItem());
        String discipline = c.unarmed() ? "desarmado" : c.discipline() == null ? "ninguna" : c.discipline();
        source.sendSuccess(() -> Component.literal(discipline + " (" + c.rule() + ")"), false);
        return 1;
    }

    /** Modificadores activos del mod, muros, crítico y desglose del último golpe. */
    private static int debugStats(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        PlayerClassData data = PlayerClassDataProvider.get(player);
        ClassDef def = data == null ? null : DefinitionStore.SERVER.classDef(data.state.classId);
        if (def == null) {
            source.sendFailure(ProgressionService.resultMessage(ProgressionRules.Result.NO_CLASS));
            return 0;
        }
        StatEngine.recompute(player);
        List<String> lines = new ArrayList<>(StatEngine.describe(player));
        for (String discipline : new java.util.TreeSet<>(Ids.DISCIPLINES)) {
            double wall = ClassAccess.loadout(data.state).wall(StatEngine.race(data.state), discipline);
            if (wall > 0) lines.add(String.format(java.util.Locale.ROOT, "muro %s: -%.1f%%", discipline, wall * 100));
        }
        lines.add(String.format(java.util.Locale.ROOT, "crítico: %.0f%% x%.2f | sin armadura: %s",
                StatMath.critChance(ServerConfig.BASE_CRIT_CHANCE.get(),
                        def.critChanceBonus() + ModAttributes.value(player, ModAttributes.CRIT_CHANCE), false) * 100,
                StatMath.critMultiplier(ModAttributes.value(player, ModAttributes.CRIT_DAMAGE)),
                StatEngine.isWearingArmor(player) ? "no" : "sí"));
        String last = DamagePipeline.lastBreakdown(player);
        if (last != null) lines.add("último golpe: " + last);
        for (String line : lines) source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int setLog(CommandSourceStack source, boolean on) {
        DebugLog.setEnabled(on);
        source.sendSuccess(() -> Component.translatable(on ? "message.rites_and_paths.debug.log_on" : "message.rites_and_paths.debug.log_off"), true);
        return 1;
    }

    private static int showLog(CommandSourceStack source, int lines) {
        ServerPlayer player = source.getPlayer();
        List<String> recent = DebugLog.recent(player == null ? null : player.getUUID(), lines);
        if (recent.isEmpty()) source.sendSuccess(() -> Component.translatable("message.rites_and_paths.debug.log_empty"), false);
        for (String line : recent) source.sendSuccess(() -> Component.literal(line).withStyle(ChatFormatting.GRAY), false);
        return recent.size();
    }

    private static int dump(CommandSourceStack source, ServerPlayer target) {
        try {
            java.nio.file.Path file = DebugDump.write(target);
            source.sendSuccess(() -> DebugDump.link(file), false);
            return 1;
        } catch (Throwable t) {
            DebugLog.error(target, "volcado", t, "no se pudo escribir");
            source.sendFailure(Component.translatable("message.rites_and_paths.debug.dump_failed", String.valueOf(t)));
            return 0;
        }
    }

    private ClassCommands() {}
}
