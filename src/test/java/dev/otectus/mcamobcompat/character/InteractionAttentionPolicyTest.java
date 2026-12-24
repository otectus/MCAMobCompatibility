package dev.otectus.mcamobcompat.character;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure policy tests for {@link InteractionAttentionPolicy}: candidate precedence, multiplayer merging,
 * hostility/emergency/range/config gating, and angle math across the +/-180 degree wrap seam.
 */
class InteractionAttentionPolicyTest {

    private static final UUID PLAYER_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID PLAYER_B = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private static InteractionAttentionPolicy.Context baseContext(InteractionAttentionPolicy.Source source,
                                                                  boolean requestsHold) {
        return new InteractionAttentionPolicy.Context(
                true, true, true, true, true, false, true, false, false, source, requestsHold, false);
    }

    @Test
    void candidateSelectionPrefersMcaThenConversationsThenFallback() {
        assertNull(InteractionAttentionPolicy.selectCandidate(null, null, null));

        var fallback = new InteractionAttentionPolicy.Candidate(
                PLAYER_B, InteractionAttentionPolicy.Source.PROXY_LOOK_FALLBACK, true, 12.0D);
        var glance = new InteractionAttentionPolicy.Candidate(
                PLAYER_B, InteractionAttentionPolicy.Source.CONVERSATIONS_GLANCE, false, 12.0D);
        var convHold = new InteractionAttentionPolicy.Candidate(
                PLAYER_B, InteractionAttentionPolicy.Source.CONVERSATIONS_HOLD, true, 16.0D);
        var mca = new InteractionAttentionPolicy.Candidate(
                PLAYER_A, InteractionAttentionPolicy.Source.MCA_INTERACTION, true, 12.0D);

        assertEquals(fallback, InteractionAttentionPolicy.selectCandidate(null, null, fallback));
        assertEquals(glance, InteractionAttentionPolicy.selectCandidate(null, glance, fallback));
        assertEquals(convHold, InteractionAttentionPolicy.selectCandidate(null, convHold, fallback));
        assertEquals(mca, InteractionAttentionPolicy.selectCandidate(mca, convHold, fallback));
    }

    @Test
    void samePlayerMcaAndConversationsMergeRangeAndPreserveHold() {
        var mca = new InteractionAttentionPolicy.Candidate(
                PLAYER_A, InteractionAttentionPolicy.Source.MCA_INTERACTION, true, 12.0D);
        var convWider = new InteractionAttentionPolicy.Candidate(
                PLAYER_A, InteractionAttentionPolicy.Source.CONVERSATIONS_HOLD, true, 18.0D);
        var convGlance = new InteractionAttentionPolicy.Candidate(
                PLAYER_A, InteractionAttentionPolicy.Source.CONVERSATIONS_GLANCE, false, 14.0D);

        var mergedHold = InteractionAttentionPolicy.selectCandidate(mca, convWider, null);
        assertNotNull(mergedHold);
        assertEquals(PLAYER_A, mergedHold.playerId());
        assertEquals(InteractionAttentionPolicy.Source.MCA_INTERACTION, mergedHold.source());
        assertTrue(mergedHold.requestsMovementHold());
        assertEquals(18.0D, mergedHold.maxRange(), 1.0E-6);

        var mergedGlance = InteractionAttentionPolicy.selectCandidate(mca, convGlance, null);
        assertNotNull(mergedGlance);
        assertTrue(mergedGlance.requestsMovementHold(),
                "A typing glance while an MCA screen is open must not downgrade movement hold.");
        assertEquals(InteractionAttentionPolicy.DEFAULT_MAX_RANGE, mergedGlance.maxRange(), 1.0E-6);
    }

    @Test
    void decideGrantsHoldAndFaceModesAppropriately() {
        var hold = InteractionAttentionPolicy.decide(
                baseContext(InteractionAttentionPolicy.Source.MCA_INTERACTION, true));
        assertEquals(InteractionAttentionPolicy.Decision.APPLY_HOLD, hold);
        assertTrue(hold.isActive());
        assertTrue(hold.holdsMovement());
        assertEquals(InteractionAttentionPolicy.Mode.HOLD, hold.mode());

        var chatHold = InteractionAttentionPolicy.decide(
                baseContext(InteractionAttentionPolicy.Source.CONVERSATIONS_HOLD, true));
        assertEquals(InteractionAttentionPolicy.Decision.APPLY_HOLD, chatHold);

        var glance = InteractionAttentionPolicy.decide(
                baseContext(InteractionAttentionPolicy.Source.CONVERSATIONS_GLANCE, false));
        assertEquals(InteractionAttentionPolicy.Decision.APPLY_FACE, glance);
        assertTrue(glance.isActive());
        assertFalse(glance.holdsMovement());
        assertTrue(glance.facesPlayer());
        assertEquals(InteractionAttentionPolicy.Mode.FACE, glance.mode());

        var restrained = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, true, true, true, true, false, true, false, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, true));
        assertEquals(InteractionAttentionPolicy.Decision.APPLY_FACE, restrained,
                "Crime-restrained actors keep facing without attaching competing movement holds.");
    }

    @Test
    void decideEnforcesSafetyAndTerminationPrecedence() {
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_ENDED, InteractionAttentionPolicy.decide(null));

        var unavailable = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, false, true, false, false, true, false, true, true,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_UNAVAILABLE, unavailable);
        assertFalse(unavailable.isActive());
        assertFalse(unavailable.shouldClearStaleMcaSession());

        var invalidPlayer = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, true, true, false, false, false, false, false, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_INVALID_PLAYER, invalidPlayer);
        assertTrue(invalidPlayer.shouldClearStaleMcaSession());

        var outOfRange = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, true, true, true, false, false, true, false, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_OUT_OF_RANGE, outOfRange);
        assertTrue(outOfRange.shouldClearStaleMcaSession());

        var hostile = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, true, true, true, true, true, true, true, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_HOSTILE, hostile);

        var socialDenied = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, true, true, true, true, false, false, false, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_HOSTILE, socialDenied);

        var emergency = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                false, true, true, true, true, false, true, true, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_EMERGENCY, emergency);
        assertTrue(emergency.triggersDangerLockout());

        var lockout = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                true, true, true, true, true, false, true, false, true,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_EMERGENCY, lockout);

        var disabled = InteractionAttentionPolicy.decide(new InteractionAttentionPolicy.Context(
                false, true, true, true, true, false, true, false, false,
                InteractionAttentionPolicy.Source.MCA_INTERACTION, true, false));
        assertEquals(InteractionAttentionPolicy.Decision.RELEASE_DISABLED, disabled);
    }

    @Test
    void rangeClampingHandlesInvalidAndExtremeValues() {
        assertEquals(InteractionAttentionPolicy.DEFAULT_MAX_RANGE,
                InteractionAttentionPolicy.clampRange(Double.NaN), 1.0E-6);
        assertEquals(InteractionAttentionPolicy.DEFAULT_MAX_RANGE,
                InteractionAttentionPolicy.clampRange(0.0D), 1.0E-6);
        assertEquals(InteractionAttentionPolicy.DEFAULT_MAX_RANGE,
                InteractionAttentionPolicy.clampRange(-5.0D), 1.0E-6);
        assertEquals(InteractionAttentionPolicy.DEFAULT_MAX_RANGE,
                InteractionAttentionPolicy.clampRange(1.0D), 1.0E-6);
        assertEquals(InteractionAttentionPolicy.MAX_CONVERSATIONS_RANGE,
                InteractionAttentionPolicy.clampRange(200.0D), 1.0E-6);
        assertEquals(16.0D, InteractionAttentionPolicy.clampRange(16.0D), 1.0E-6);

        var candidate = new InteractionAttentionPolicy.Candidate(
                PLAYER_A, InteractionAttentionPolicy.Source.CONVERSATIONS_HOLD, true, 16.0D);
        assertEquals(256.0D, InteractionAttentionPolicy.maxRangeSqr(candidate), 1.0E-6);
    }

    @Test
    void rotateTowardsTakesShortestArcAcross180DegreeSeam() {
        assertEquals(-175.0F, InteractionAttentionPolicy.wrapDegrees(185.0F), 1.0E-4F);
        assertEquals(175.0F, InteractionAttentionPolicy.wrapDegrees(-185.0F), 1.0E-4F);

        float steppedForward = InteractionAttentionPolicy.rotateTowards(175.0F, -175.0F, 6.0F);
        assertEquals(-179.0F, InteractionAttentionPolicy.wrapDegrees(steppedForward), 1.0E-4F);

        float reached = InteractionAttentionPolicy.rotateTowards(175.0F, -175.0F, 12.0F);
        assertEquals(-175.0F, InteractionAttentionPolicy.wrapDegrees(reached), 1.0E-4F);

        float steppedBackward = InteractionAttentionPolicy.rotateTowards(-175.0F, 175.0F, 6.0F);
        assertEquals(179.0F, InteractionAttentionPolicy.wrapDegrees(steppedBackward), 1.0E-4F);

        assertEquals(45.0F, InteractionAttentionPolicy.rotateTowards(45.0F, Float.NaN, 12.0F), 1.0E-4F);
        assertEquals(0.0F, InteractionAttentionPolicy.rotateTowards(Float.NaN, 10.0F, 12.0F), 1.0E-4F);
    }
}
