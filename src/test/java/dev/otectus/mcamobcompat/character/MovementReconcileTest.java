package dev.otectus.mcamobcompat.character;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pins the pure decision of {@link CharacterCommandRouter#reconcileMovement}: which way one look of the heartbeat
 * carries a character's order between MCA's state on the person and the native mod's on the actor.
 */
class MovementReconcileTest {

    @Test
    void nothingChangedNothingMoves() {
        assertEquals(CharacterCommandRouter.MovementStep.AGREE, CharacterCommandRouter.MovementStep.of(true, true, true));
        assertEquals(CharacterCommandRouter.MovementStep.AGREE, CharacterCommandRouter.MovementStep.of(true, true, false),
                "an unreadable native side counts as unchanged");
    }

    @Test
    void aNativeOrderIsShownOnMcasScreen() {
        // A guard told to follow through Guard Villagers' screen, or a person enlisted while following someone.
        assertEquals(CharacterCommandRouter.MovementStep.TO_MCA, CharacterCommandRouter.MovementStep.of(true, false, false));
    }

    @Test
    void anMcaOrderTheHookDidNotSeeIsCarriedOut() {
        assertEquals(CharacterCommandRouter.MovementStep.TO_NATIVE, CharacterCommandRouter.MovementStep.of(false, true, false));
    }

    @Test
    void theActorWinsATieAndAnAgreedChangeIsOnlyRecorded() {
        assertEquals(CharacterCommandRouter.MovementStep.TO_MCA, CharacterCommandRouter.MovementStep.of(false, false, false),
                "both changed to different orders: the actor is what a player sees");
        assertEquals(CharacterCommandRouter.MovementStep.SETTLED, CharacterCommandRouter.MovementStep.of(false, false, true),
                "both changed to the same order");
    }
}
