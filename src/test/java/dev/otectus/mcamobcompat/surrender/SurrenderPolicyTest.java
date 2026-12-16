package dev.otectus.mcamobcompat.surrender;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic boundary checks for surrender triggers, disarm thresholds, retaliation cooldowns,
 * and server configuration clamping.
 */
class SurrenderPolicyTest {

    @Test
    void clampsNonFiniteAndOutOfBoundsConfigurationSafely() {
        assertEquals(0.10D, SurrenderPolicy.clampFraction(Double.NaN, 0.10D), 1.0E-9D);
        assertEquals(0.10D, SurrenderPolicy.clampFraction(Double.POSITIVE_INFINITY, 0.10D), 1.0E-9D);
        assertEquals(0.0D, SurrenderPolicy.clampFraction(-0.5D, 0.10D), 1.0E-9D);
        assertEquals(1.0D, SurrenderPolicy.clampFraction(1.5D, 0.10D), 1.0E-9D);

        assertEquals(4.0D, SurrenderPolicy.clampMinDamage(Double.NaN, 4.0D), 1.0E-9D);
        assertEquals(4.0D, SurrenderPolicy.clampMinDamage(-1.0D, 4.0D), 1.0E-9D);
        assertEquals(1024.0D, SurrenderPolicy.clampMinDamage(5000.0D, 4.0D), 1.0E-9D);

        assertEquals(0, SurrenderPolicy.clampRetaliationTicks(-50));
        assertEquals(72000, SurrenderPolicy.clampRetaliationTicks(100000));
        assertEquals(600, SurrenderPolicy.clampRetaliationTicks(600));
    }

    @Test
    void freshSpawnRollsOnceOnlyForEligibleNormallyArmedActors() {
        assertFalse(SurrenderPolicy.shouldStartUnarmed(false, true, false, true, 1.0D, 0.0D));
        assertFalse(SurrenderPolicy.shouldStartUnarmed(true, false, false, true, 1.0D, 0.0D));
        assertFalse(SurrenderPolicy.shouldStartUnarmed(true, true, true, true, 1.0D, 0.0D),
                "Loaded/already-rolled spawns must never reroll.");
        assertFalse(SurrenderPolicy.shouldStartUnarmed(true, true, false, false, 1.0D, 0.0D),
                "Naturally unarmed actors (witch/evoker) never trigger fresh disarm spawn.");

        assertFalse(SurrenderPolicy.shouldStartUnarmed(true, true, false, true, 0.0D, 0.0D));
        assertTrue(SurrenderPolicy.shouldStartUnarmed(true, true, false, true, 0.10D, 0.0999D));
        assertFalse(SurrenderPolicy.shouldStartUnarmed(true, true, false, true, 0.10D, 0.10D));
        assertTrue(SurrenderPolicy.shouldStartUnarmed(true, true, false, true, 1.0D, 0.9999D));
    }

    @Test
    void meleeTriggersEnforceDirectHitsMinDamageLowHealthAndLethalExclusion() {
        // Non-primary / blocked / zero / lethal hits never trigger surrender.
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, false, 6.0F, 5.0F, 20.0F, 4.0D, 1.0D, 0.25D, 0.0D));
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, true, 0.0F, 5.0F, 20.0F, 4.0D, 1.0D, 0.25D, 0.0D));
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, true, 10.0F, 0.0F, 20.0F, 4.0D, 1.0D, 0.25D, 0.0D));
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.SURRENDERED, true, 10.0F, 5.0F, 20.0F, 4.0D, 1.0D, 0.25D, 0.0D));

        // 20 max HP evoker: hit to 6 HP with 0 disarm chance keeps fighting; further 1 HP hit to 5 HP yields.
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, true, 14.0F, 6.0F, 20.0F, 4.0D, 0.0D, 0.25D, 0.5D));
        assertEquals(SurrenderPolicy.MeleeDecision.SURRENDER_LOW_HEALTH, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, true, 1.0F, 5.0F, 20.0F, 4.0D, 0.0D, 0.25D, 0.5D));

        // 3.9 HP damage below minDamage=4.0 does not roll disarm (even with 100% chance) while above 25% HP.
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, true, 3.9F, 16.1F, 20.0F, 4.0D, 1.0D, 0.25D, 0.0D));
        // 4.0 HP damage at or below chance triggers disarm.
        assertEquals(SurrenderPolicy.MeleeDecision.SURRENDER_DISARM, SurrenderPolicy.evaluateMeleeHit(
                true, true, SurrenderStage.NONE, true, 4.0F, 16.0F, 20.0F, 4.0D, 0.10D, 0.25D, 0.05D));
    }

    @Test
    void confirmedWeaponLossIgnoresTemporaryUsesAndRepeats() {
        assertFalse(SurrenderPolicy.shouldSurrenderOnWeaponLoss(true, true, SurrenderStage.NONE, false, false, true, false, false, 3, 3));
        assertFalse(SurrenderPolicy.shouldSurrenderOnWeaponLoss(true, true, SurrenderStage.NONE, false, true, true, false, true, 3, 3));
        assertFalse(SurrenderPolicy.shouldSurrenderOnWeaponLoss(true, true, SurrenderStage.NONE, false, true, true, false, false, 2, 3));
        assertFalse(SurrenderPolicy.shouldSurrenderOnWeaponLoss(true, true, SurrenderStage.NONE, true, true, true, false, false, 3, 3));
        assertTrue(SurrenderPolicy.shouldSurrenderOnWeaponLoss(true, true, SurrenderStage.NONE, false, true, true, false, false, 3, 3));
    }

    @Test
    void retaliationExcludesSameTriggerHitAndCountsDownCleanly() {
        assertEquals(SurrenderPolicy.RetaliationDecision.NONE, SurrenderPolicy.evaluateRetaliationHit(
                true, SurrenderStage.SURRENDERED, true, true, 5.0F, 10.0F, 600));
        assertEquals(SurrenderPolicy.RetaliationDecision.NONE, SurrenderPolicy.evaluateRetaliationHit(
                true, SurrenderStage.SURRENDERED, false, false, 5.0F, 10.0F, 600));
        assertEquals(SurrenderPolicy.RetaliationDecision.ENTER_OR_REFRESH, SurrenderPolicy.evaluateRetaliationHit(
                true, SurrenderStage.SURRENDERED, false, true, 2.0F, 10.0F, 600));
        assertEquals(SurrenderPolicy.RetaliationDecision.ENTER_OR_REFRESH, SurrenderPolicy.evaluateRetaliationHit(
                true, SurrenderStage.RETALIATING, false, true, 2.0F, 8.0F, 600));

        assertEquals(599, SurrenderPolicy.nextRetaliationTicks(600));
        assertEquals(0, SurrenderPolicy.nextRetaliationTicks(1));
        assertEquals(0, SurrenderPolicy.nextRetaliationTicks(0));
    }

    @Test
    void eliteAndUnarmedCastersRequireTightLowHealthCapWithNoSpawnUnarmedOrDisarm() {
        // Elites never spawn already surrendered even when normally armed at 100% chance.
        assertFalse(SurrenderPolicy.shouldStartUnarmed(true, true, true, false, true, 1.0D, 0.0D));

        // Elites never disarm on heavy opening hits or lose equipment automatically.
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, true, false, SurrenderStage.NONE, true,
                20.0F, 50.0F, 250.0F, 4.0D, 1.0D, 0.25D, 0.10D, 0.0D));
        assertFalse(SurrenderPolicy.shouldSurrenderOnWeaponLoss(
                true, true, true, SurrenderStage.NONE, false, true, true, false, false, 10, 3));

        // Elite effective threshold takes stricter of ordinary (0.25) and elite cap (0.10).
        assertEquals(0.10D, SurrenderPolicy.effectiveLowHealthFraction(true, 0.25D, 0.10D), 1.0E-9D);
        assertEquals(0.05D, SurrenderPolicy.effectiveLowHealthFraction(true, 0.05D, 0.10D), 1.0E-9D);
        assertEquals(0.0D, SurrenderPolicy.effectiveLowHealthFraction(true, 0.0D, 0.10D), 1.0E-9D);

        // 250 HP Invoker/Archevoker: at 26 HP (>10%) keeps fighting; at 25 HP (<=10%) yields; 0 HP lethal never yields.
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, true, false, SurrenderStage.NONE, true,
                10.0F, 26.0F, 250.0F, 4.0D, 1.0D, 0.25D, 0.10D, 0.0D));
        assertEquals(SurrenderPolicy.MeleeDecision.SURRENDER_LOW_HEALTH, SurrenderPolicy.evaluateMeleeHit(
                true, true, true, false, SurrenderStage.NONE, true,
                1.0F, 25.0F, 250.0F, 4.0D, 0.0D, 0.25D, 0.10D, 0.99D));
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, true, false, SurrenderStage.NONE, true,
                25.0F, 0.0F, 250.0F, 4.0D, 0.0D, 0.25D, 0.10D, 0.0D));

        // Unarmed ordinary caster (canHeavyHitDisarm=false) also cannot be disarmed on heavy hit above 25% HP.
        assertEquals(SurrenderPolicy.MeleeDecision.NONE, SurrenderPolicy.evaluateMeleeHit(
                true, true, false, false, SurrenderStage.NONE, true,
                12.0F, 14.0F, 24.0F, 4.0D, 1.0D, 0.25D, 0.10D, 0.0D));
        assertEquals(SurrenderPolicy.MeleeDecision.SURRENDER_LOW_HEALTH, SurrenderPolicy.evaluateMeleeHit(
                true, true, false, false, SurrenderStage.NONE, true,
                8.0F, 6.0F, 24.0F, 4.0D, 1.0D, 0.25D, 0.10D, 0.0D));
    }
}
