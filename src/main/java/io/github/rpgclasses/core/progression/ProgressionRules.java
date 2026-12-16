package io.github.rpgclasses.core.progression;

import io.github.rpgclasses.core.definition.Definitions.BranchDef;
import io.github.rpgclasses.core.definition.Definitions.ClassDef;
import io.github.rpgclasses.core.definition.Definitions.SubclassDef;

/**
 * Todas las reglas de progresión del documento de diseño (sección 1), como funciones puras.
 * Patrón: un método check* que no modifica nada y devuelve un {@link Result}, y un método
 * de aplicación que solo debe llamarse tras un check con resultado OK.
 */
public final class ProgressionRules {
    public static final int BRANCH_MAX = 10;
    /** Ramas que tiene cada clase (regla 13). */
    public static final int BRANCHES_PER_CLASS = 5;
    /** Ramas que puede usar un jugador: al poner puntos en tantas, las demás se bloquean (regla 13). */
    public static final int BRANCHES_USABLE = 3;
    public static final int BASE_MAX = BRANCH_MAX * BRANCHES_USABLE;
    /** Perks por rama (regla 11). */
    public static final int PERKS_PER_BRANCH = 2;
    public static final int SUBCLASS_MAX = 10;
    public static final int SUBCLASS_UNLOCK = 15;
    /** La segunda clase usa el mismo hueco, el mismo desbloqueo y el mismo tope que la subclase. */
    public static final int SECONDARY_MAX = SUBCLASS_MAX;
    public static final int SECONDARY_UNLOCK = SUBCLASS_UNLOCK;
    /** Puntos de segunda clase con los que llega su primera y su segunda activa. */
    public static final int SECONDARY_ACTIVE_1 = 5;
    public static final int SECONDARY_ACTIVE_2 = 10;
    /** Puntos de clase que se pueden tener como máximo (gastados + saldo): 30 de base y 10 de subclase. */
    public static final int MAX_POINTS = BASE_MAX + SUBCLASS_MAX;

    public enum Result {
        OK, NO_CLASS, ALREADY_HAS_CLASS, UNKNOWN_CLASS, UNKNOWN_BRANCH, BRANCH_FULL,
        SUBCLASS_LOCKED, UNKNOWN_SUBCLASS, ALREADY_HAS_SUBCLASS, NO_SUBCLASS, SUBCLASS_CAP,
        NOT_ENOUGH_XP, NO_POINTS, POINTS_MAXED, XP_PURCHASE_DISABLED, UNKNOWN_BUILD, NO_OBLIVION_BOOK, IN_COMBAT, CLASS_DISABLED, BRANCH_LOCKED, UNKNOWN_PERK, PERK_UNAVAILABLE, PERK_ALREADY_CHOSEN,
        NO_RACE, ALREADY_HAS_RACE, UNKNOWN_RACE, UNKNOWN_SUBRACE, SUBRACE_UNAVAILABLE, NOT_HUMAN, WALL_INVALID, WALL_SLOTS_FULL,
        /** Tope de nivel de la etapa actual del modpack (adenda_etapas_progresion.md): hay que matar a su jefe y sus minijefes para seguir subiendo. */
        STAGE_LOCKED,
        /** Segunda clase (propuesta_multiclase.md). */
        SECONDARY_LOCKED, ALREADY_HAS_SECONDARY, NO_SECONDARY, SECONDARY_CAP, SECONDARY_SAME_CLASS, SECONDARY_BRANCH_NOT_ALLOWED,
        /** Ya hay subclase (o segunda clase): ocupan el mismo hueco. */
        SECONDARY_BLOCKED_BY_SUBCLASS, SUBCLASS_BLOCKED_BY_SECONDARY;

        public boolean ok() {
            return this == OK;
        }
    }

    /** Niveles de subclase permitidos: 0 antes de 15 puntos de base; luego floor((base - 10) / 2), máximo 10. */
    public static int subclassCap(int basePoints) {
        if (basePoints < SUBCLASS_UNLOCK) return 0;
        return Math.min(SUBCLASS_MAX, (Math.min(basePoints, BASE_MAX) - 10) / 2);
    }

    /** Niveles de segunda clase permitidos: la misma fórmula que la subclase. */
    public static int secondaryCap(int basePoints) {
        return subclassCap(basePoints);
    }

    /**
     * Precio en XP del siguiente punto de clase: el del nivel n de la curva (80 + 6n) x multiplicador, con n = puntos que
     * ya tiene (gastados + saldo, vengan de XP, libros o jefes) + 1.
     */
    public static int nextCost(ProgressState s, double multiplier) {
        return XpMath.costOfLevel(Math.min(s.ownedPoints(), MAX_POINTS - 1) + 1, multiplier);
    }

    /**
     * Precio con el equilibrio de puntos ({@link CatchUp}): descuento con signo, positivo abarata (hasta −95 %) y negativo
     * encarece (−0,5 = +50 %, hasta +1000 %).
     */
    public static int nextCost(ProgressState s, double multiplier, double discount) {
        double d = Double.isFinite(discount) ? Math.max(-10, Math.min(.95, discount)) : 0;
        return (int) Math.round(nextCost(s, multiplier) * (1 - d));
    }

    // --- Saldo de puntos ---

    public static Result checkBuyPoint(ProgressState s, long availableXp, int cost) {
        if (s.ownedPoints() >= MAX_POINTS) return Result.POINTS_MAXED;
        if (availableXp < cost) return Result.NOT_ENOUGH_XP;
        return Result.OK;
    }

    public static void buyPoint(ProgressState s) {
        s.pointBalance++;
    }

    /** Suma puntos al saldo (libros, jefes) sin pasar del máximo. @return los que se han sumado. */
    public static int addPoints(ProgressState s, int amount) {
        int added = Math.max(0, Math.min(amount, MAX_POINTS - s.ownedPoints()));
        s.pointBalance += added;
        return added;
    }

    /** Puntos que se devuelven al reiniciar {@code points} con esa pérdida (redondeo al más cercano). */
    public static int refundPoints(int points, double lossFraction) {
        double loss = Double.isFinite(lossFraction) ? Math.max(0, Math.min(1, lossFraction)) : 0;
        return (int) Math.round(points * (1 - loss));
    }

    // --- Raza (anexo de razas): permanente ---

    public static final int RACE_MAX_RANK = 3;

    public static Result checkChooseRace(ProgressState s, io.github.rpgclasses.core.definition.Definitions.RaceDef race, String subraceId) {
        if (s.raceId != null) return Result.ALREADY_HAS_RACE;
        if (race == null) return Result.UNKNOWN_RACE;
        io.github.rpgclasses.core.definition.Definitions.SubraceDef sub = race.subrace(subraceId);
        if (sub == null) return Result.UNKNOWN_SUBRACE;
        if (!sub.available()) return Result.SUBRACE_UNAVAILABLE;
        return Result.OK;
    }

    public static void chooseRace(ProgressState s, io.github.rpgclasses.core.definition.Definitions.RaceDef race, String subraceId) {
        s.raceId = race.id();
        s.subraceId = subraceId;
        s.raceRank = 0;
        s.humanWalls.clear();
        s.riteProgress.clear();
    }

    /** Humano: elegir el muro (o el segundo, el Polivalente) al que se aplica Adaptable. */
    public static Result checkChooseWall(ProgressState s, ClassDef def, io.github.rpgclasses.core.definition.Definitions.RaceDef race, String discipline) {
        if (s.classId == null) return Result.NO_CLASS;
        if (def == null || !def.id().equals(s.classId)) return Result.UNKNOWN_CLASS;
        int slots = io.github.rpgclasses.core.stat.StatCalculator.humanWallSlots(s, race);
        if (slots <= 0) return Result.NOT_HUMAN;
        if (s.humanWalls.size() >= slots) return Result.WALL_SLOTS_FULL;
        if (def.walls().getOrDefault(discipline, 0.0) <= 0 || s.humanWalls.contains(discipline)) return Result.WALL_INVALID;
        return Result.OK;
    }

    // --- Elegir clase ---

    public static Result checkChooseClass(ProgressState s, ClassDef def) {
        if (s.classId != null) return Result.ALREADY_HAS_CLASS;
        if (def == null) return Result.UNKNOWN_CLASS;
        return Result.OK;
    }

    public static void chooseClass(ProgressState s, ClassDef def) {
        s.classId = def.id();
        s.branchPoints.clear();
        for (BranchDef b : def.branches()) s.branchPoints.put(b.id(), 0);
        s.perks.clear();
        s.subclassId = null;
        s.subclassLevel = 0;
        s.xpPaidBase = 0;
        s.xpPaidSubclass = 0;
        clearSecondary(s);
        s.kitGranted = false;
    }

    // --- Puntos de rama ---

    /** @param def definición de la clase del jugador; null si la clase ya no existe ("en suspenso"). */
    public static Result checkSpendBranch(ProgressState s, ClassDef def, String branchId) {
        if (s.classId == null) return Result.NO_CLASS;
        if (def == null || !def.id().equals(s.classId)) return Result.UNKNOWN_CLASS;
        BranchDef branch = def.branch(branchId);
        if (branch == null) return Result.UNKNOWN_BRANCH;
        if (s.pointsIn(branchId) >= branch.maxPoints()) return Result.BRANCH_FULL;
        if (isBranchLocked(s, branchId)) return Result.BRANCH_LOCKED;
        if (s.pointBalance < 1) return Result.NO_POINTS;
        return Result.OK;
    }

    /** Gasta un punto del saldo en la rama. @return puntos gastados (1). */
    public static int spendBranch(ProgressState s, String branchId) {
        s.branchPoints.merge(branchId, 1, Integer::sum);
        s.pointBalance--;
        return 1;
    }

    /** Regla 13: una rama sin puntos queda bloqueada en cuanto hay puntos en 3 ramas distintas. */
    public static boolean isBranchLocked(ProgressState s, String branchId) {
        return s.pointsIn(branchId) == 0 && s.usedBranches() >= BRANCHES_USABLE;
    }

    // --- Perks (regla 11) ---

    /** true si la rama está llena y aún no se ha elegido su perk. */
    public static boolean perkPending(ProgressState s, BranchDef b) {
        return !b.perks().isEmpty() && s.pointsIn(b.id()) >= b.maxPoints() && s.perkIn(b.id()) == null;
    }

    public static Result checkChoosePerk(ProgressState s, ClassDef def, String branchId, String perkId) {
        if (s.classId == null) return Result.NO_CLASS;
        if (def == null || !def.id().equals(s.classId)) return Result.UNKNOWN_CLASS;
        BranchDef branch = def.branch(branchId);
        if (branch == null) return Result.UNKNOWN_BRANCH;
        if (branch.perk(perkId) == null) return Result.UNKNOWN_PERK;
        if (s.pointsIn(branchId) < branch.maxPoints()) return Result.PERK_UNAVAILABLE;
        if (s.perkIn(branchId) != null) return Result.PERK_ALREADY_CHOSEN;
        return Result.OK;
    }

    /** El perk es gratis y fijo hasta reiniciar la clase. */
    public static void choosePerk(ProgressState s, String branchId, String perkId) {
        s.perks.put(branchId, perkId);
    }

    // --- Subclase ---

    public static Result checkChooseSubclass(ProgressState s, ClassDef classDef, SubclassDef subDef) {
        if (s.classId == null) return Result.NO_CLASS;
        if (classDef == null || !classDef.id().equals(s.classId)) return Result.UNKNOWN_CLASS;
        if (s.subclassId != null) return Result.ALREADY_HAS_SUBCLASS;
        if (s.secondaryClassId != null) return Result.SUBCLASS_BLOCKED_BY_SECONDARY;
        if (subDef == null || !classDef.subclasses().contains(subDef.id())) return Result.UNKNOWN_SUBCLASS;
        if (s.basePoints() < SUBCLASS_UNLOCK) return Result.SUBCLASS_LOCKED;
        return Result.OK;
    }

    public static void chooseSubclass(ProgressState s, SubclassDef subDef) {
        s.subclassId = subDef.id();
        s.subclassLevel = 0;
        s.xpPaidSubclass = 0;
    }

    public static Result checkSpendSubclass(ProgressState s) {
        if (s.classId == null) return Result.NO_CLASS;
        if (s.subclassId == null) return Result.NO_SUBCLASS;
        if (s.subclassLevel >= subclassCap(s.basePoints())) return Result.SUBCLASS_CAP;
        if (s.pointBalance < 1) return Result.NO_POINTS;
        return Result.OK;
    }

    /** Gasta un punto del saldo en la subclase. @return puntos gastados (1). */
    public static int spendSubclass(ProgressState s) {
        s.subclassLevel++;
        s.pointBalance--;
        return 1;
    }

    // --- Segunda clase (multiclase): ocupa el hueco de la subclase ---

    /**
     * @param primary    definición de la clase principal del jugador
     * @param secondary  clase que se quiere como segunda
     * @param branchId   única rama de esa clase que se usará
     */
    public static Result checkChooseSecondary(ProgressState s, ClassDef primary, ClassDef secondary, String branchId) {
        if (s.classId == null) return Result.NO_CLASS;
        if (primary == null || !primary.id().equals(s.classId)) return Result.UNKNOWN_CLASS;
        if (s.secondaryClassId != null) return Result.ALREADY_HAS_SECONDARY;
        if (s.subclassId != null) return Result.SECONDARY_BLOCKED_BY_SUBCLASS;
        if (secondary == null) return Result.UNKNOWN_CLASS;
        if (secondary.id().equals(s.classId)) return Result.SECONDARY_SAME_CLASS;
        BranchDef branch = secondary.branch(branchId);
        if (branch == null) return Result.UNKNOWN_BRANCH;
        if (!branch.allowedAsSecondary()) return Result.SECONDARY_BRANCH_NOT_ALLOWED;
        if (s.basePoints() < SECONDARY_UNLOCK) return Result.SECONDARY_LOCKED;
        return Result.OK;
    }

    public static void chooseSecondary(ProgressState s, ClassDef secondary, String branchId) {
        s.secondaryClassId = secondary.id();
        s.secondaryBranch = branchId;
        s.secondaryPerk = null;
        s.secondaryLevel = 0;
        s.xpPaidSecondary = 0;
    }

    /** @param secondary definición de la segunda clase del jugador; null si ya no existe */
    public static Result checkSpendSecondary(ProgressState s, ClassDef secondary) {
        if (s.classId == null) return Result.NO_CLASS;
        if (s.secondaryClassId == null) return Result.NO_SECONDARY;
        if (secondary == null || !secondary.id().equals(s.secondaryClassId)) return Result.UNKNOWN_CLASS;
        BranchDef branch = secondary.branch(s.secondaryBranch);
        if (branch == null) return Result.UNKNOWN_BRANCH;
        if (s.secondaryLevel >= Math.min(branch.maxPoints(), SECONDARY_MAX)) return Result.BRANCH_FULL;
        if (s.secondaryLevel >= secondaryCap(s.basePoints())) return Result.SECONDARY_CAP;
        if (s.pointBalance < 1) return Result.NO_POINTS;
        return Result.OK;
    }

    /** Gasta un punto del saldo en la segunda clase. @return puntos gastados (1). */
    public static int spendSecondary(ProgressState s) {
        s.secondaryLevel++;
        s.pointBalance--;
        return 1;
    }

    /** true si la rama de la segunda clase está llena y aún no se ha elegido su perk. */
    public static boolean secondaryPerkPending(ProgressState s, ClassDef secondary) {
        if (s.secondaryClassId == null || secondary == null || s.secondaryPerk != null) return false;
        BranchDef b = secondary.branch(s.secondaryBranch);
        return b != null && !b.perks().isEmpty() && s.secondaryLevel >= b.maxPoints();
    }

    public static Result checkChooseSecondaryPerk(ProgressState s, ClassDef secondary, String perkId) {
        if (s.classId == null) return Result.NO_CLASS;
        if (s.secondaryClassId == null) return Result.NO_SECONDARY;
        if (secondary == null || !secondary.id().equals(s.secondaryClassId)) return Result.UNKNOWN_CLASS;
        BranchDef branch = secondary.branch(s.secondaryBranch);
        if (branch == null) return Result.UNKNOWN_BRANCH;
        if (branch.perk(perkId) == null) return Result.UNKNOWN_PERK;
        if (s.secondaryLevel < branch.maxPoints()) return Result.PERK_UNAVAILABLE;
        if (s.secondaryPerk != null) return Result.PERK_ALREADY_CHOSEN;
        return Result.OK;
    }

    public static void chooseSecondaryPerk(ProgressState s, String perkId) {
        s.secondaryPerk = perkId;
    }

    public static Result checkRespecSecondary(ProgressState s, boolean inCombat) {
        if (s.classId == null) return Result.NO_CLASS;
        if (s.secondaryClassId == null) return Result.NO_SECONDARY;
        if (inCombat) return Result.IN_COMBAT;
        return Result.OK;
    }

    /** Quita la segunda clase, como el reinicio de subclase (devuelve sus puntos menos la pérdida). @return puntos devueltos. */
    public static int respecSecondary(ProgressState s, double lossFraction) {
        int back = refundPoints(s.secondaryLevel, lossFraction);
        clearSecondary(s);
        s.pointBalance += back;
        return back;
    }

    private static void clearSecondary(ProgressState s) {
        s.secondaryClassId = null;
        s.secondaryBranch = null;
        s.secondaryPerk = null;
        s.secondaryLevel = 0;
        s.xpPaidSecondary = 0;
    }

    // --- Respec ---

    public static Result checkRespecSubclass(ProgressState s, boolean inCombat) {
        if (s.classId == null) return Result.NO_CLASS;
        if (s.subclassId == null) return Result.NO_SUBCLASS;
        if (inCombat) return Result.IN_COMBAT;
        return Result.OK;
    }

    /**
     * Quita la subclase (se podrá elegir otra). Sin límite de usos. Sus puntos vuelven al saldo menos la fracción
     * {@code lossFraction} (los perdidos se pueden volver a conseguir, y más baratos).
     * @return puntos devueltos al saldo.
     */
    public static int respecSubclass(ProgressState s, double lossFraction) {
        int back = refundPoints(s.subclassLevel, lossFraction);
        s.subclassId = null;
        s.subclassLevel = 0;
        s.xpPaidSubclass = 0;
        s.pointBalance += back;
        return back;
    }

    public static Result checkRespecClass(ProgressState s, boolean inCombat) {
        if (s.classId == null) return Result.NO_CLASS;
        if (inCombat) return Result.IN_COMBAT;
        return Result.OK;
    }

    /** Quita clase, subclase y segunda clase (se podrá elegir otra clase). Sin límite de usos. @return puntos devueltos al saldo. */
    public static int respecClass(ProgressState s, double lossFraction) {
        int back = refundPoints(s.totalLevel(), lossFraction);
        s.classId = null;
        s.branchPoints.clear();
        s.perks.clear();
        s.subclassId = null;
        s.subclassLevel = 0;
        s.xpPaidBase = 0;
        s.xpPaidSubclass = 0;
        clearSecondary(s);
        s.kitGranted = false;
        s.humanWalls.clear();
        s.pointBalance += back;
        return back;
    }

    /** true si ya no queda ningún punto por comprar (30 de base y 10 de subclase). */
    public static boolean isMaxed(ProgressState s) {
        return s.basePoints() >= BASE_MAX && s.subclassLevel + s.secondaryLevel >= SUBCLASS_MAX;
    }

    private ProgressionRules() {}
}
