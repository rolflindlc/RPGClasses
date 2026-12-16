package io.github.rpgclasses.server;

import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.progression.Loadout;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.player.PlayerClassData;
import io.github.rpgclasses.player.PlayerClassDataProvider;
import net.minecraft.server.level.ServerPlayer;

/**
 * Punto único del servidor para saber qué clases dan cosas a un jugador (principal, subclase y segunda clase). El código
 * nuevo debe usar esto y no leer {@code data.state.classId} directamente. Ver {@link Loadout}.
 */
public final class ClassAccess {
    /**
     * Lo que aporta el jugador ahora mismo; null si no tiene datos. Transformado en bestia (Druida), solo cuenta la clase del
     * Druida y la otra queda suspendida ({@link Loadout#whileTransformed}).
     */
    public static Loadout loadout(ServerPlayer player) {
        Loadout full = fullLoadout(player);
        if (full == null) return null;
        return io.github.rpgclasses.druid.WildShape.inForm(player) ? full.whileTransformed(io.github.rpgclasses.druid.Druid.CLASS) : full;
    }

    /** Lo que tendría el jugador sin ninguna suspensión (para el orden fijo de las ranuras de habilidad). */
    public static Loadout fullLoadout(ServerPlayer player) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data == null ? null : loadout(data.state);
    }

    public static Loadout loadout(ProgressState s) {
        DefinitionStore defs = DefinitionStore.SERVER;
        return Loadout.of(s, defs::classDef, defs::subclassDef);
    }

    /** En el cliente: ¿le da esta clase algo al jugador local? Lo registra {@code ClientSetup}. */
    public static java.util.function.BiPredicate<net.minecraft.world.entity.player.Player, String> clientHas = (p, id) -> false;

    /**
     * ¿Le da esta clase algo al jugador (principal, o segunda clase con puntos), sin la que suspende la transformación de
     * Druida? Vale para servidor y cliente. Es lo que deben usar las comprobaciones "¿es Bardo/Clérigo/Druida...?".
     */
    public static boolean has(net.minecraft.world.entity.player.Player player, String classId) {
        if (player == null) return false;
        if (player instanceof ServerPlayer sp) return hasClass(sp, classId);
        return player.level().isClientSide && clientHas.test(player, classId);
    }

    /** Nivel con el que cuenta esa clase para el jugador (el de la principal o el de la segunda clase). */
    public static int classLevel(ServerPlayer player, String classId) {
        PlayerClassData data = PlayerClassDataProvider.get(player);
        return data == null ? 0 : data.state.classLevel(classId);
    }

    /** ¿Le da esta clase algo al jugador (como principal o como segunda clase con puntos)? */
    public static boolean hasClass(ServerPlayer player, String classId) {
        Loadout l = loadout(player);
        return l != null && l.hasClass(classId);
    }

    private ClassAccess() {}
}
