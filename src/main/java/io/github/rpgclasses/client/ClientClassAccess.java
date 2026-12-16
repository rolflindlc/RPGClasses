package io.github.rpgclasses.client;

import io.github.rpgclasses.core.definition.DefinitionStore;
import io.github.rpgclasses.core.progression.Loadout;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.core.ability.UnlockResolver;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.Set;

/**
 * Lo mismo que {@code server.ClassAccess} para el jugador local, con los datos sincronizados: qué clases le dan cosas
 * (principal, subclase y segunda clase) y qué queda suspendido mientras está transformado en bestia.
 */
public final class ClientClassAccess {
    private static Loadout of(ProgressState s) {
        DefinitionStore defs = DefinitionStore.CLIENT;
        return Loadout.of(s, defs::classDef, defs::subclassDef);
    }

    /** Sin suspensiones: el orden fijo de las ranuras. */
    public static Loadout fullLoadout() {
        return of(ClientHandlers.LOCAL_DATA.state);
    }

    /** Lo que aporta ahora al jugador local (con la transformación de Druida aplicada). */
    public static Loadout loadout() {
        Loadout full = fullLoadout();
        var player = Minecraft.getInstance().player;
        return player != null && io.github.rpgclasses.druid.WildShape.inForm(player)
                ? full.whileTransformed(io.github.rpgclasses.druid.Druid.CLASS) : full;
    }

    /** Habilidades desbloqueadas que funcionan ahora. */
    public static Set<String> unlocked() {
        return loadout().unlocked(DefinitionStore.CLIENT::abilityDef);
    }

    /** Activas en orden de ranura, siempre con el orden sin suspensiones. */
    public static List<String> slots() {
        return UnlockResolver.actives(fullLoadout().unlocked(DefinitionStore.CLIENT::abilityDef), DefinitionStore.CLIENT::abilityDef);
    }

    /** ¿Funciona ahora esta activa? (false si la suspende la transformación). */
    public static boolean working(String abilityId) {
        return unlocked().contains(abilityId);
    }

    private ClientClassAccess() {}
}
