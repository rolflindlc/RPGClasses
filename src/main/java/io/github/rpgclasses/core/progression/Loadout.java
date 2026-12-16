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
import io.github.rpgclasses.core.stat.StatMath;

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
public record Loadout(ProgressState state, ClassDef primary, SubclassDef sub, ClassDef secondary, boolean primarySuspended) {

    public Loadout(ProgressState state, ClassDef primary, SubclassDef sub, ClassDef secondary) {
        this(state, primary, sub, secondary, false);
    }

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
        return new Loadout(state, primary, sub, null, primarySuspended);
    }

    /**
     * Mientras el jugador está transformado en bestia (Druida), solo cuenta la clase de la transformación y la otra queda
     * suspendida: sus pasivas, perks y activas no funcionan. Si la clase del Druida es la principal, se suspende la
     * segunda; si es la segunda, se suspende la principal (con su subclase). Si el Druida no aporta, no cambia nada.
     *
     * @param formClassId id de la clase que da la transformación
     */
    public Loadout whileTransformed(String formClassId) {
        if (primary != null && primary.id().equals(formClassId)) return withoutSecondary();
        if (hasSecondary() && state.secondaryLevel > 0 && secondary.id().equals(formClassId)) {
            return new Loadout(state, primary, sub, secondary, true);
        }
        return this;
    }

    /** ¿Aporta la clase principal? (no si no tiene o si está suspendida). */
    public boolean hasPrimary() {
        return primary != null && !primarySuspended;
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
        if (!primarySuspended && primary != null && classId.equals(primary.id())) return true;
        return hasSecondary() && state.secondaryLevel > 0 && classId.equals(secondary.id());
    }

    public Map<Key, Double> attributeTotals(RaceDef race, Context ctx) {
        if (primarySuspended) return StatCalculator.secondaryAttributeTotals(state, secondary, race, ctx);
        return StatCalculator.attributeTotals(state, primary, sub, secondary, race, ctx);
    }

    public List<ActiveMechanic> mechanics() {
        if (primarySuspended) return StatCalculator.secondaryMechanics(state, secondary);
        return StatCalculator.mechanics(state, primary, sub, secondary);
    }

    public double wall(RaceDef race, String discipline) {
        // Principal suspendida: solo cuenta el muro propio de la segunda clase (sin los muros fijos de la principal).
        if (primarySuspended) {
            return secondary == null ? 0 : StatMath.secondaryAdjustedWall(0, secondary.walls().getOrDefault(discipline, 0.0), state.secondaryLevel);
        }
        return StatCalculator.wall(state, primary, sub, secondary, race, discipline);
    }

    /** Furia de Heridas (daño según la vida perdida). */
    public double woundFuryBonus(double healthFraction) {
        if (primarySuspended) return StatCalculator.secondaryWoundFury(state, secondary, healthFraction);
        return StatCalculator.woundFuryBonus(state, primary, secondary, healthFraction);
    }

    /** Coraza: fracción extra de armadura [0] y dureza [1] de las piezas equipadas. */
    public double[] equippedArmorBonus() {
        if (primarySuspended) return StatCalculator.secondaryEquippedArmor(state, secondary);
        return StatCalculator.equippedArmorBonus(state, primary, secondary);
    }

    public Set<String> unlocked(Function<String, AbilityDef> abilities) {
        if (primarySuspended) return UnlockResolver.unlockedSecondaryOnly(state, secondary, abilities);
        return UnlockResolver.unlocked(state, primary, sub, secondary, abilities);
    }
}
