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

    /** ¿Le da esta clase algo al jugador (como principal o como segunda clase con puntos)? */
    public static boolean hasClass(ServerPlayer player, String classId) {
        Loadout l = loadout(player);
        return l != null && l.hasClass(classId);
    }

    private ClassAccess() {}
}
