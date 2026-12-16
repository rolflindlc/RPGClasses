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
    /** Lo que aporta el jugador; {@link Loadout#none} si no tiene datos o clase. */
    public static Loadout loadout(ServerPlayer player) {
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
