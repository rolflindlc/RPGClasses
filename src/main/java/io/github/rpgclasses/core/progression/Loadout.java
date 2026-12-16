package io.github.rpgclasses.core.progression;

import io.github.rpgclasses.core.ability.UnlockResolver;
import io.github.rpgclasses.core.definition.Definitions.AbilityDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.definition.Definitions.RaceDef;
import io.github.rpgclasses.core.definition.Definitions.SubclassDef;
import io.github.rpgclasses.core.stat.StatCalculator;
import io.github.rpgclasses.core.stat.StatCalculator.ActiveMechanic;
import io.github.rpgclasses.core.stat.StatCalculator.Context;
import io.github.rpgclasses.core.stat.StatCalculator.Key;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Las definiciones que aportan a un jugador: clase principal, subclase y segunda clase (propuesta_multiclase.md),
 * resueltas una sola vez a partir de su progreso. Es el único sitio por el que el servidor y el cliente deben preguntar
 * "qué da la clase del jugador", en lugar de leer {@code state.classId} cada uno por su lado. Lógica pura.
 *
 * <p>Cada campo es null si el jugador no lo tiene o la definición ya no existe ("en suspenso"). La segunda clase solo
 * cuenta si hay clase principal.
 */
public record Loadout(ProgressState state, ClassDef primary, SubclassDef sub, ClassDef secondary) {

    /** Sin clase: nada aporta. */
    public static Loadout none(ProgressState s) {
        return new Loadout(s, null, null, null);
    }

    public static Loadout of(ProgressState s, Function<String, ClassDef> classes, Function<String, SubclassDef> subclasses) {
        ClassDef primary = s.classId == null ? null : classes.apply(s.classId);
        if (primary == null) return none(s);
        SubclassDef sub = s.subclassId == null ? null : subclasses.apply(s.subclassId);
        ClassDef secondary = s.secondaryClassId == null ? null : classes.apply(s.secondaryClassId);
        return new Loadout(s, primary, sub, secondary);
    }

    /** Lo mismo sin la segunda clase (p. ej. mientras otra mecánica la suspende). */
    public Loadout withoutSecondary() {
        return new Loadout(state, primary, sub, null);
    }

    public boolean hasPrimary() {
        return primary != null;
    }

    public boolean hasSecondary() {
        return secondary != null && StatCalculator.secondaryBranch(state, secondary) != null;
    }

    /**
     * ¿Aporta esta clase al jugador? La principal siempre; la segunda solo cuando ya tiene al menos un punto en ella
     * (con 0 puntos solo está "elegida", todavía no da nada).
     */
    public boolean hasClass(String classId) {
        if (classId == null) return false;
        if (primary != null && classId.equals(primary.id())) return true;
        return hasSecondary() && state.secondaryLevel > 0 && classId.equals(secondary.id());
    }

    public Map<Key, Double> attributeTotals(RaceDef race, Context ctx) {
        return StatCalculator.attributeTotals(state, primary, sub, secondary, race, ctx);
    }

    public List<ActiveMechanic> mechanics() {
        return StatCalculator.mechanics(state, primary, sub, secondary);
    }

    public double wall(RaceDef race, String discipline) {
        return StatCalculator.wall(state, primary, sub, secondary, race, discipline);
    }

    public Set<String> unlocked(Function<String, AbilityDef> abilities) {
        return UnlockResolver.unlocked(state, primary, sub, secondary, abilities);
    }
}
