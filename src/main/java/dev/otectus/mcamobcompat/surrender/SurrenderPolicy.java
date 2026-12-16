package dev.otectus.mcamobcompat.surrender;

/**
 * Pure, deterministic rules for surrender, disarming, weapon loss, and retaliation.
 *
 * <p>Contains zero level or entity dependencies so every boundary condition is unit-tested
 * without bootstrapping a world.
 */
public final class SurrenderPolicy {

    /** Result of evaluating a hit on a fighting actor. */
    public enum MeleeDecision {
        NONE,
        SURRENDER_DISARM,
        SURRENDER_LOW_HEALTH
    }

    /** Result of evaluating a hit on an already surrendered or retaliating actor. */
    public enum RetaliationDecision {
        NONE,
        ENTER_OR_REFRESH
    }

    private SurrenderPolicy() {
    }

    /** Clamps a probability or health fraction into {@code [0.0, 1.0]}, falling back if non-finite. */
    public static double clampFraction(double value, double fallback) {
        if (!Double.isFinite(value)) {
            return fallback;
        }
        return Math.max(0.0D, Math.min(1.0D, value));
    }

    /** Clamps a non-negative floating threshold, falling back if NaN/infinite/negative. */
    public static double clampMinDamage(double value, double fallback) {
        if (!Double.isFinite(value) || value < 0.0D) {
            return fallback;
        }
        return Math.min(1024.0D, value);
    }

    /** Clamps a tick duration into {@code [0, 72000]}. */
    public static int clampRetaliationTicks(int value) {
        return Math.max(0, Math.min(72000, value));
    }

    /** Effective low-health threshold for ordinary vs elite enemies (strictest applicable cap). */
    public static double effectiveLowHealthFraction(boolean elite, double lowHealthFraction,
                                                    double eliteLowHealthFraction) {
        double ordinary = clampFraction(lowHealthFraction, 0.25D);
        if (!elite) {
            return ordinary;
        }
        double eliteCap = clampFraction(eliteLowHealthFraction, 0.10D);
        if (ordinary <= 0.0D || eliteCap <= 0.0D) {
            return 0.0D;
        }
        return Math.min(ordinary, eliteCap);
    }

    /** Whether a freshly spawned normally armed ordinary actor starts surrendered without a free drop. */
    public static boolean shouldStartUnarmed(boolean enabled, boolean eligible, boolean spawnRolled,
                                             boolean normallyArmed, double chance, double roll) {
        return shouldStartUnarmed(enabled, eligible, false, spawnRolled, normallyArmed, chance, roll);
    }

    /**
     * Whether a freshly spawned normally armed actor starts surrendered without a free drop.
     * Eligible elites and minibosses ({@code elite == true}) never spawn already surrendered.
     */
    public static boolean shouldStartUnarmed(boolean enabled, boolean eligible, boolean elite,
                                             boolean spawnRolled, boolean normallyArmed,
                                             double chance, double roll) {
        if (!enabled || !eligible || elite || spawnRolled || !normallyArmed) {
            return false;
        }
        double clamped = clampFraction(chance, 0.10D);
        if (clamped <= 0.0D) {
            return false;
        }
        if (clamped >= 1.0D) {
            return true;
        }
        return roll >= 0.0D && roll < clamped;
    }

    /** Evaluates whether a surviving direct primary player melee hit triggers surrender (ordinary preset). */
    public static MeleeDecision evaluateMeleeHit(boolean enabled, boolean eligible,
                                                 SurrenderStage currentStage,
                                                 boolean directPrimaryPlayerMelee,
                                                 float actualDamage, float remainingHealth,
                                                 float maxHealth, double minDamage,
                                                 double disarmChance, double lowHealthFraction,
                                                 double roll) {
        return evaluateMeleeHit(enabled, eligible, false, true, currentStage, directPrimaryPlayerMelee,
                actualDamage, remainingHealth, maxHealth, minDamage, disarmChance,
                lowHealthFraction, lowHealthFraction, roll);
    }

    /**
     * Evaluates whether a surviving direct primary player melee hit triggers surrender.
     *
     * <p>Elites/minibosses ({@code elite == true}) and unarmed/innate attackers
     * ({@code canHeavyHitDisarm == false}) never roll heavy-hit disarm; elites additionally use the
     * stricter of {@code lowHealthFraction} and {@code eliteLowHealthFraction}.
     */
    public static MeleeDecision evaluateMeleeHit(boolean enabled, boolean eligible,
                                                 boolean elite, boolean canHeavyHitDisarm,
                                                 SurrenderStage currentStage,
                                                 boolean directPrimaryPlayerMelee,
                                                 float actualDamage, float remainingHealth,
                                                 float maxHealth, double minDamage,
                                                 double disarmChance, double lowHealthFraction,
                                                 double eliteLowHealthFraction, double roll) {
        if (!enabled || !eligible || currentStage != SurrenderStage.NONE
                || !directPrimaryPlayerMelee || actualDamage <= 0.0F || remainingHealth <= 0.0F) {
            return MeleeDecision.NONE;
        }
        if (!elite && canHeavyHitDisarm) {
            double threshold = clampMinDamage(minDamage, 4.0D);
            double chance = clampFraction(disarmChance, 0.10D);
            if ((double) actualDamage >= threshold && chance > 0.0D
                    && (chance >= 1.0D || (roll >= 0.0D && roll < chance))) {
                return MeleeDecision.SURRENDER_DISARM;
            }
        }
        double fraction = effectiveLowHealthFraction(elite, lowHealthFraction, eliteLowHealthFraction);
        if (fraction > 0.0D && maxHealth > 0.0F
                && (double) remainingHealth <= (double) maxHealth * fraction + 1.0E-5D) {
            return MeleeDecision.SURRENDER_LOW_HEALTH;
        }
        return MeleeDecision.NONE;
    }

    /** Evaluates confirmed loss of the last usable weapon for a weapon-dependent fighter. */
    public static boolean shouldSurrenderOnWeaponLoss(boolean enabled, boolean eligible,
                                                      SurrenderStage currentStage,
                                                      boolean alreadyDisarmed,
                                                      boolean weaponDependent,
                                                      boolean hadUsableWeapon,
                                                      boolean currentlyHasWeapon,
                                                      boolean busyUsingItem,
                                                      int lostTicks, int confirmTicks) {
        return shouldSurrenderOnWeaponLoss(enabled, eligible, false, currentStage, alreadyDisarmed,
                weaponDependent, hadUsableWeapon, currentlyHasWeapon, busyUsingItem, lostTicks, confirmTicks);
    }

    /** Elites/minibosses never automatically yield due to missing or displaced equipment. */
    public static boolean shouldSurrenderOnWeaponLoss(boolean enabled, boolean eligible, boolean elite,
                                                      SurrenderStage currentStage,
                                                      boolean alreadyDisarmed,
                                                      boolean weaponDependent,
                                                      boolean hadUsableWeapon,
                                                      boolean currentlyHasWeapon,
                                                      boolean busyUsingItem,
                                                      int lostTicks, int confirmTicks) {
        return enabled && eligible && !elite
                && currentStage == SurrenderStage.NONE
                && !alreadyDisarmed
                && weaponDependent
                && hadUsableWeapon
                && !currentlyHasWeapon
                && !busyUsingItem
                && lostTicks >= Math.max(1, confirmTicks);
    }

    /** Evaluates whether a subsequent damaging hit breaks or refreshes the surrendered truce. */
    public static RetaliationDecision evaluateRetaliationHit(boolean enabled,
                                                             SurrenderStage currentStage,
                                                             boolean sameTriggerHit,
                                                             boolean livingAggressor,
                                                             float actualDamage,
                                                             float remainingHealth,
                                                             int retaliationTicks) {
        if (!enabled || currentStage == SurrenderStage.NONE || sameTriggerHit
                || !livingAggressor || actualDamage <= 0.0F || remainingHealth <= 0.0F
                || clampRetaliationTicks(retaliationTicks) <= 0) {
            return RetaliationDecision.NONE;
        }
        return RetaliationDecision.ENTER_OR_REFRESH;
    }

    /** Decrements the remaining retaliation tick count by 1, floored at 0. */
    public static int nextRetaliationTicks(int remainingTicks) {
        return remainingTicks <= 1 ? 0 : remainingTicks - 1;
    }
}
