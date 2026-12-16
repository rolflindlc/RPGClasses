package io.github.rpgclasses.core.stat;

/** Fórmulas de muros, críticos, topes y daño. Lógica pura; la usan StatEngine y DamagePipeline. */
public final class StatMath {
    public static final double SPEED_BONUS_CAP = 1.0;
    public static final double JUMP_BONUS_CAP = 1.5;
    /** Regla 7: la vida máxima ya no tiene tope (adenda de razas 0.7, decisión del usuario); solo el suelo. */
    public static final double MAX_HEALTH_PCT_CAP = Double.POSITIVE_INFINITY;
    /** Suelos (anexo de razas, regla 8): vida mínima 10 HP (−50 % de 20) y velocidad total mínima −25 %. */
    public static final double MAX_HEALTH_PCT_FLOOR = -0.5;
    public static final double SPEED_PENALTY_FLOOR = -0.25;
    public static final double BASE_CRIT_MULTIPLIER = 1.5;

    /** Penalización de muro: el máximo completo desde que se elige la clase (no escala con los puntos). */
    public static double wallPenalty(double wallMax) {
        return clamp01(wallMax);
    }

    /** Muro tras una pasiva de mitigación (Armonía Marcial / Arcana): mitigation 1.0 lo anula. */
    public static double mitigatedWall(double penalty, double mitigation) {
        return clamp01(penalty) * (1 - clamp01(mitigation));
    }

    /** Máxima rebaja del muro de la clase principal que da una segunda clase afín a esa disciplina (con 10 puntos). */
    public static final double SECONDARY_MAX_MITIGATION = 0.5;
    /** Puntos de segunda clase con los que su rebaja es la máxima. */
    public static final int SECONDARY_FULL_POINTS = 10;
    /** El muro propio de la segunda clase escala con sus puntos hasta un tercio (puntos / 30). */
    public static final int SECONDARY_OWN_WALL_POINTS = 30;

    /**
     * Muro con segunda clase (propuesta_multiclase.md, sec. 7): el de la principal, rebajado hasta un 50 % si la segunda
     * clase es afín a la disciplina ({@code 1 - 0,5 x puntos/10}), y el muro propio de la segunda clase a escala
     * {@code puntos/30}; vale el mayor de los dos.
     *
     * @param primaryWall    muro ya calculado de la clase principal (0..1)
     * @param secondaryWall  muro de la segunda clase en esa disciplina (0 = afín)
     * @param secondaryPoints puntos de segunda clase
     */
    public static double secondaryAdjustedWall(double primaryWall, double secondaryWall, int secondaryPoints) {
        int p = Math.max(0, secondaryPoints);
        double own = clamp01(secondaryWall);
        double mitigated = clamp01(primaryWall);
        if (own <= 0) mitigated *= 1 - SECONDARY_MAX_MITIGATION * Math.min(1.0, p / (double) SECONDARY_FULL_POINTS);
        double ownScaled = own * Math.min(1.0, p / (double) SECONDARY_OWN_WALL_POINTS);
        return Math.max(mitigated, ownScaled);
    }

    /** Multiplicador de daño (o de poder de hechizo) que deja un muro. */
    public static double wallDamageFactor(double penalty) {
        return 1 - clamp01(penalty);
    }

    /** Muro de Escudos: el cooldown de recuperación crece el doble que el muro. */
    public static double shieldCooldownFactor(double penalty) {
        return 1 + 2 * clamp01(penalty);
    }

    public static double shieldDurabilityFactor(double penalty) {
        return 1 + clamp01(penalty);
    }

    /** Tope global: solo se suman aquí los bonus del propio mod. */
    public static double capSpeedBonus(double modBonusSum) {
        return Math.max(SPEED_PENALTY_FLOOR, Math.min(modBonusSum, SPEED_BONUS_CAP));
    }

    public static double capJumpBonus(double modBonusSum) {
        return Math.min(modBonusSum, JUMP_BONUS_CAP);
    }

    public static double capHealthPctBonus(double modBonusSum) {
        return Math.max(MAX_HEALTH_PCT_FLOOR, Math.min(modBonusSum, MAX_HEALTH_PCT_CAP));
    }

    public static double critChance(double base, double classBonus, boolean guaranteed) {
        return guaranteed ? 1.0 : clamp01(base + classBonus);
    }

    /** Multiplicador de un golpe crítico: x1,5 más los bonus de daño crítico de las ramas. */
    public static double critMultiplier(double critDamageBonusSum) {
        return BASE_CRIT_MULTIPLIER + Math.max(0, critDamageBonusSum);
    }

    /** Bonus aditivos: se suman entre sí antes de multiplicar. (0,30 + 1,00) -> x2,3. */
    public static double additiveFactor(double... bonuses) {
        double sum = 0;
        for (double b : bonuses) sum += b;
        return Math.max(0, 1 + sum);
    }

    /** Última línea de defensa del pipeline: nunca NaN, infinito ni negativo. */
    public static float sanitizeDamage(double damage) {
        if (!Double.isFinite(damage) || damage < 0) return 0f;
        return (float) Math.min(damage, Float.MAX_VALUE);
    }

    private static double clamp01(double v) {
        if (!Double.isFinite(v)) return 0;
        return Math.max(0, Math.min(1, v));
    }

    private StatMath() {}
}
