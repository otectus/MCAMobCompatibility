package dev.otectus.mcamobcompat.integration.townstead;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TownsteadServerBridgeTest {

    @Test
    void degradesGracefullyWhenTownsteadAbsentOrNullProxy() {
        assertFalse(TownsteadServerBridge.isAvailable());
        assertFalse(TownsteadServerBridge.isHungerActive());
        assertFalse(TownsteadServerBridge.isThirstActive());
        assertFalse(TownsteadServerBridge.isFatigueActive());
        assertFalse(TownsteadServerBridge.isTemperatureActive());
        assertFalse(TownsteadServerBridge.needsCanKill());

        assertEquals(TownsteadServerBridge.NeedsSnapshot.NEUTRAL, TownsteadServerBridge.readNeeds(null));
        TownsteadServerBridge.keepNeutral(null);
        assertFalse(TownsteadServerBridge.isConsuming(null));
        assertFalse(TownsteadServerBridge.isSafeFood(null));
        assertFalse(TownsteadServerBridge.isDrink(null));
        assertFalse(TownsteadServerBridge.consumeFoodOrDrink(null, null));
        assertTrue(TownsteadServerBridge.findNearbyFoodSlot(null, null, 16, 4).isEmpty());
        assertTrue(TownsteadServerBridge.findNearbyDrinkSlot(null, null, 16, 4).isEmpty());
        assertTrue(TownsteadServerBridge.findThermalReliefSpot(null, null, false).isEmpty());
    }

    @Test
    void speedPenaltyComputesAndClampsPredictably() {
        TownsteadServerBridge.NeedsSnapshot healthy = TownsteadServerBridge.NeedsSnapshot.NEUTRAL;
        assertEquals(0.0D, TownsteadNeedsController.computeSpeedPenalty(healthy, true, true, true, true), 1e-6);

        TownsteadServerBridge.NeedsSnapshot collapsedAndStarving = new TownsteadServerBridge.NeedsSnapshot(
                0, true, 0, 0, true, 20, true, true, 410, 3, true, true, false, false, false);
        assertEquals(-0.45D, TownsteadNeedsController.computeSpeedPenalty(
                collapsedAndStarving, true, true, true, true), 1e-6);
    }
}
