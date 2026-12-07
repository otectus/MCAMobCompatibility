package dev.otectus.mcamobcompat.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the pure halves of {@link GuardProxySync#mirrorTargets}: when an attack target another addon set
 * on the hidden proxy may be pushed up to the guard, and which way one tick of the mirror goes. No entity is
 * needed; the live method reduces to these booleans.
 */
class GuardProxySyncTargetTest {

    @Test
    void aPlayerTargetFollowsTheConfigSwitch() {
        assertTrue(GuardProxySync.acceptsOrder(true, false, true, true),
                "followAddonTargets on: MCACrime's pursuit of a wanted player reaches the guard");
        assertFalse(GuardProxySync.acceptsOrder(true, false, false, true),
                "followAddonTargets off: a guard never turns on a player at an addon's request");
    }

    @Test
    void aHostileMobTargetIsAlwaysPushedUp() {
        assertTrue(GuardProxySync.acceptsOrder(false, false, false, true));
        assertTrue(GuardProxySync.acceptsOrder(false, false, true, false));
    }

    @Test
    void anMcaVillagerTargetRespectsFriendlyFirePrevention() {
        assertFalse(GuardProxySync.acceptsOrder(false, true, true, true),
                "friendly-fire prevention would cancel it next tick, so the pair must not churn");
        assertTrue(GuardProxySync.acceptsOrder(false, true, true, false),
                "with friendly-fire prevention off, a thief villager MCACrime names is a lawful target");
    }

    @Test
    void theActorsOwnFightIsNeverClearedFromThePersonsSide() {
        // The person lost its target (cleared, or another mod vetoed the downward set) while the actor fights on.
        assertEquals(GuardProxySync.TargetStep.DOWN,
                GuardProxySync.targetStep(false, false, true, true, false, false, false),
                "an empty person is not an order: the actor keeps its enemy and the person is given it again");
        assertEquals(GuardProxySync.TargetStep.DOWN,
                GuardProxySync.targetStep(false, false, true, false, false, false, true),
                "nothing goes up while the bridge does not mirror");
    }

    @Test
    void anAddonWithdrawsOnlyItsOwnOrder() {
        assertEquals(GuardProxySync.TargetStep.WITHDRAW,
                GuardProxySync.targetStep(false, false, true, true, false, false, true),
                "MCA: Crime calling off its pursuit clears the target it had pushed up");
        assertEquals(GuardProxySync.TargetStep.DOWN,
                GuardProxySync.targetStep(false, true, true, true, false, false, true),
                "the actor changed its target since: the actor wins, as in every tie");
    }

    @Test
    void anAcceptedAddonTargetGoesUpAndTheActorWinsTies() {
        assertEquals(GuardProxySync.TargetStep.UP,
                GuardProxySync.targetStep(false, false, true, true, true, true, false));
        assertEquals(GuardProxySync.TargetStep.DOWN,
                GuardProxySync.targetStep(false, false, true, true, true, false, false),
                "a target the adapter refuses stays on the person's side only until it is replaced");
        assertEquals(GuardProxySync.TargetStep.DOWN,
                GuardProxySync.targetStep(false, true, true, true, true, true, false));
        assertEquals(GuardProxySync.TargetStep.AGREE,
                GuardProxySync.targetStep(true, false, false, true, true, true, true));
    }
}
