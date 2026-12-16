package dev.otectus.mcamobcompat.integration.townstead;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TownsteadNeedsProfileTest {

    @Test
    void classifiesAllResidentVisitorAquaticHostileAndSuspendedRoles() {
        for (String resident : new String[]{
                "guard_villagers", "recruits", "workers", "magic_realms",
                "valarian_conquest", "dwarfs_tyranny", "goblins_tyranny",
                "kobolds", "ribbits", "guard_ribbits", "irons_wizards"}) {
            TownsteadNeedsProfile profile = TownsteadNeedsProfile.classify(
                    resident, true, false, false, false, false);
            assertTrue(profile.participates(), resident);
            assertTrue(profile.hunger(), resident);
            assertTrue(profile.thirst(), resident);
            assertTrue(profile.fatigue(), resident);
            assertTrue(profile.temperature(), resident);
            assertTrue(profile.autonomousRest(), resident);
            assertTrue(profile.autonomousThermalRelief(), resident);
            assertFalse(profile.aquaticHydration(), resident);
            assertFalse(profile.visitorGuest(), resident);
        }

        TownsteadNeedsProfile merfolk = TownsteadNeedsProfile.classify(
                "sea_dwellers", true, false, false, false, false);
        assertTrue(merfolk.participates());
        assertTrue(merfolk.hunger());
        assertTrue(merfolk.thirst());
        assertTrue(merfolk.aquaticHydration());
        assertFalse(merfolk.autonomousRest());
        assertFalse(merfolk.autonomousThermalRelief());

        for (String visitor : new String[]{"wandering_traders", "visiting_villagers"}) {
            TownsteadNeedsProfile guest = TownsteadNeedsProfile.classify(
                    visitor, true, false, false, false, true);
            assertTrue(guest.participates(), visitor);
            assertTrue(guest.visitorGuest(), visitor);
            assertTrue(guest.autonomousRest(), visitor);
        }

        for (String hostile : new String[]{"pillagers", "witches", "illagers", "hunters_return", "magic_realms_hostile"}) {
            TownsteadNeedsProfile excluded = TownsteadNeedsProfile.classify(
                    hostile, true, false, true, false, false);
            assertFalse(excluded.participates(), hostile);
            assertEquals("hostile", excluded.exclusionReason(), hostile);
        }

        TownsteadNeedsProfile currentlyHostile = TownsteadNeedsProfile.classify(
                "valarian_conquest", true, false, false, true, false);
        assertFalse(currentlyHostile.participates());
        assertEquals("hostile", currentlyHostile.exclusionReason());

        TownsteadNeedsProfile suspended = TownsteadNeedsProfile.classify(
                "guard_villagers", false, true, false, false, false);
        assertFalse(suspended.participates());
        assertEquals("suspended", suspended.exclusionReason());
    }

    @Test
    void identifiesEmergencyThresholdsProperly() {
        TownsteadNeedsProfile res = TownsteadNeedsProfile.RESIDENT_STANDARD;
        assertFalse(res.isEmergency(60, 15, true, false, false));
        assertTrue(res.isEmergency(20, 15, true, false, false));
        assertTrue(res.isEmergency(60, 4, true, false, false));
        assertFalse(res.isEmergency(60, 4, false, false, false));
        assertTrue(res.isEmergency(60, 15, true, true, false));
        assertTrue(res.isEmergency(60, 15, true, false, true));

        assertFalse(TownsteadNeedsProfile.EXCLUDED_HOSTILE.isEmergency(0, 0, true, true, true));
    }
}
