package io.github.rpgclasses.core.ability;

import io.github.rpgclasses.core.definition.Definitions.AbilityDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.definition.Definitions.MilestoneDef;
import io.github.rpgclasses.core.definition.Definitions.SubclassDef;
import io.github.rpgclasses.core.progression.ProgressState;
import io.github.rpgclasses.core.progression.ProgressionRules;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Habilidades que tiene un jugador, calculadas siempre a partir de su progreso.
 * No existe una lista guardada que pueda desfasarse tras un respec. Lógica pura.
 */
public final class UnlockResolver {

    /** Habilidades desbloqueadas, en el orden de los hitos (primero la clase, luego la subclase). */
    public static Set<String> unlocked(ProgressState s, ClassDef c, SubclassDef sub) {
        Set<String> out = new LinkedHashSet<>();
        if (c == null || !c.id().equals(s.classId)) return out;
        for (MilestoneDef m : c.milestones()) {
            if (s.primaryLevel() >= m.level()) out.add(m.grants());
        }
        if (sub != null && sub.id().equals(s.subclassId)) {
            for (MilestoneDef m : sub.milestones()) {
                boolean reached = m.subclassLevel() ? s.subclassLevel >= m.level() : s.primaryLevel() >= m.level();
                // Una mejora queda latente hasta tener la habilidad base que modifica.
                if (reached && (m.upgrades() == null || out.contains(m.upgrades()))) out.add(m.grants());
            }
        }
        return out;
    }

    /**
     * Como {@link #unlocked(ProgressState, ClassDef, SubclassDef)}, añadiendo al final las activas de la segunda clase: sus
     * dos primeras habilidades de tecla (en el orden de sus hitos, sin las mejoras de subclase), la 1.ª con 5 puntos de
     * segunda clase y la 2.ª con 10. Primero van las de la principal, así que ocupan las primeras ranuras.
     *
     * @param secondary definición de la segunda clase (null si no tiene o ya no existe)
     * @param lookup    busca una habilidad por id para saber si es pasiva
     */
    public static Set<String> unlocked(ProgressState s, ClassDef c, SubclassDef sub, ClassDef secondary, Function<String, AbilityDef> lookup) {
        Set<String> out = unlocked(s, c, sub);
        if (c == null || !c.id().equals(s.classId)) return out;
        addSecondaryActives(out, s, secondary, lookup);
        return out;
    }

    /** Solo las activas de la segunda clase (la principal está suspendida, p. ej. con la forma de Druida). */
    public static Set<String> unlockedSecondaryOnly(ProgressState s, ClassDef secondary, Function<String, AbilityDef> lookup) {
        Set<String> out = new LinkedHashSet<>();
        if (s.classId != null) addSecondaryActives(out, s, secondary, lookup);
        return out;
    }

    /**
     * Las activas que da una clase como segunda clase: sus dos primeras habilidades de tecla en el orden de sus hitos (sin
     * las mejoras de subclase ni las pasivas). La 1.ª llega con {@link ProgressionRules#SECONDARY_ACTIVE_1} puntos y la 2.ª con
     * {@link ProgressionRules#SECONDARY_ACTIVE_2}.
     */
    public static List<String> secondaryActives(ClassDef secondary, Function<String, AbilityDef> lookup) {
        List<String> out = new ArrayList<>();
        if (secondary == null) return out;
        for (MilestoneDef m : secondary.milestones()) {
            if (out.size() >= 2) break;
            if (m.subclassLevel() || m.upgrades() != null) continue;
            AbilityDef def = lookup.apply(m.grants());
            if (def == null || isPassive(def)) continue;
            if (!out.contains(m.grants())) out.add(m.grants());
        }
        return out;
    }

    private static void addSecondaryActives(Set<String> out, ProgressState s, ClassDef secondary, Function<String, AbilityDef> lookup) {
        if (secondary == null || !secondary.id().equals(s.secondaryClassId)) return;
        int[] thresholds = {ProgressionRules.SECONDARY_ACTIVE_1, ProgressionRules.SECONDARY_ACTIVE_2};
        List<String> actives = secondaryActives(secondary, lookup);
        for (int i = 0; i < actives.size(); i++) {
            if (s.secondaryLevel >= thresholds[i]) out.add(actives.get(i));
        }
    }

    /** De las desbloqueadas, las que se activan con tecla (las no pasivas), en orden: ranura 0, 1, 2... */
    public static List<String> actives(Set<String> unlocked, Function<String, AbilityDef> lookup) {
        List<String> out = new ArrayList<>();
        for (String id : unlocked) {
            AbilityDef def = lookup.apply(id);
            if (def != null && !isPassive(def)) out.add(id);
        }
        return out;
    }

    public static boolean isPassive(AbilityDef def) {
        return def.params().has("passive") && def.params().get("passive").getAsBoolean();
    }

    private UnlockResolver() {}
}
