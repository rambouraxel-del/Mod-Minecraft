package fr.azerya.worldgen.triceratops;

/**
 * Pure decision rules of the Triceratops AI, free of Minecraft types so they can be
 * checked by {@code TriceratopsChecks}.
 */
public final class HerdRules {
    private HerdRules() {}

    public enum Condition { HEALTHY, LIGHT, SEVERE }

    /**
     * Condition from health ratio and injuries. A mortal wound or two injury levels are
     * always severe.
     */
    public static Condition condition(double healthRatio, int injuryLevel, boolean mortalWound) {
        if (mortalWound || injuryLevel >= 2 || healthRatio < 0.40) return Condition.SEVERE;
        if (injuryLevel == 1 || healthRatio < 0.75) return Condition.LIGHT;
        return Condition.HEALTHY;
    }

    /** Fighting strength used for duels and threat estimates, 0..1 for an adult. */
    public static double strength(double healthRatio, int injuryLevel, boolean mortalWound) {
        double s = clamp(healthRatio, 0, 1) * (1.0 - 0.15 * Math.min(injuryLevel, 3));
        return mortalWound ? s * 0.7 : s;
    }

    /** Estimated probability that the challenger wins, from both strengths. */
    public static double estimatedWinChance(double challengerStrength, double dominantStrength) {
        double total = challengerStrength + dominantStrength;
        return total <= 0 ? 0.5 : challengerStrength / total;
    }

    /**
     * Daily chance that a subordinate male challenges the dominant.
     * Base 5/15/35 % by dominant condition, modulated by the challenger's condition and
     * by the estimated win chance. Returns 0 while either cooldown is running.
     */
    public static double dailyChallengeChance(TriceratopsConfig c,
                                              Condition dominant, Condition challenger,
                                              double winChance,
                                              boolean challengerOnCooldown, boolean dominantOnCooldown) {
        if (challengerOnCooldown || dominantOnCooldown) return 0;
        double base = switch (dominant) {
            case HEALTHY -> c.challengeChanceHealthy;
            case LIGHT -> c.challengeChanceLight;
            case SEVERE -> c.challengeChanceSevere;
        };
        double self = switch (challenger) {
            case HEALTHY -> 1.0;
            case LIGHT -> 0.5;
            case SEVERE -> 0.1;
        };
        // 50 % estimated win chance leaves the base unchanged; clear inferiority damps it.
        double odds = clamp(2.0 * winChance, 0.25, 1.5);
        return clamp(base * self * odds, 0, 1);
    }

    /** True when a duellist at this health ratio gives up. */
    public static boolean surrenders(TriceratopsConfig c, double healthRatio) {
        return healthRatio <= c.surrenderHealthRatio;
    }

    /**
     * Damage a duel hit may actually deal: an ordinary duel never takes a duellist below
     * 1 health point. Death from a duel only comes later through a mortal wound.
     */
    public static float clampDuelDamage(float health, float damage) {
        return Math.max(0f, Math.min(damage, health - 1f));
    }

    /** Health lost at the n-th tick (n starting at 1) of a progressive mortal wound. */
    public static float mortalWoundDamage(TriceratopsConfig c, int stage) {
        return c.mortalWoundDamageStep * Math.max(1, stage);
    }

    public enum Reaction { FIGHT, FLEE }

    /**
     * Fight-or-flight choice. {@code allyStrength} is the summed strength of nearby herd
     * members (excluding self), {@code threatStrength} the summed strength of the threats
     * in the same unit (one healthy adult Triceratops = 1).
     */
    public static Reaction react(TriceratopsConfig c, boolean male, double ownHealthRatio,
                                 double ownStrength, double allyStrength, double threatStrength) {
        if (ownHealthRatio < c.fleeHealthRatio) return Reaction.FLEE;
        double courage = male ? c.courageMale : c.courageFemale;
        if (allyStrength < 0.5) courage *= c.soloCourageFactor;
        return (ownStrength + allyStrength) * courage >= threatStrength ? Reaction.FIGHT : Reaction.FLEE;
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : Math.min(v, hi);
    }
}
