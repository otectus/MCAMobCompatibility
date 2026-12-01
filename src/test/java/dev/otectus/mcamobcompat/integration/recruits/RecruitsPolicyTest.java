package dev.otectus.mcamobcompat.integration.recruits;

import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.Residency;
import org.junit.jupiter.api.Test;

import static dev.otectus.mcamobcompat.integration.recruits.RecruitsPolicy.AGGRESSIVE;
import static dev.otectus.mcamobcompat.integration.recruits.RecruitsPolicy.NEUTRAL;
import static dev.otectus.mcamobcompat.integration.recruits.RecruitsPolicy.PASSIVE;
import static dev.otectus.mcamobcompat.integration.recruits.RecruitsPolicy.RAID;
import static dev.otectus.mcamobcompat.integration.recruits.RecruitsPolicy.UNKNOWN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the recruit rules of {@link RecruitsPolicy}: what a recruit defends, which add-on target it takes,
 * which villager target is vetoed, and how a departure and a residency are read. None of them may ever add an
 * order its owner did not give.
 */
class RecruitsPolicyTest {

    @Test
    void aRecruitDefendsOnlyInADefendingStanceWithItsFireOn() {
        assertTrue(RecruitsPolicy.defends(NEUTRAL, true, false, false, false, false, true));
        assertTrue(RecruitsPolicy.defends(AGGRESSIVE, true, false, false, false, false, true));
        // Passive is the owner's order not to fight; raid is not a defence; an unread stance is no licence.
        assertFalse(RecruitsPolicy.defends(PASSIVE, true, false, false, false, false, true));
        assertFalse(RecruitsPolicy.defends(RAID, true, false, false, false, false, true));
        assertFalse(RecruitsPolicy.defends(UNKNOWN, true, false, false, false, false, true));
        // Held fire, a noble, and Recruits' own refusal (an ally, its owner's team, a treaty...) all stand.
        assertFalse(RecruitsPolicy.defends(NEUTRAL, false, false, false, false, false, true));
        assertFalse(RecruitsPolicy.defends(NEUTRAL, true, true, false, false, false, true));
        assertFalse(RecruitsPolicy.defends(NEUTRAL, true, false, false, false, false, false));
    }

    @Test
    void aPlayerIsAThreatOnlyWhenTheServerSaysSoAndNeverTheOwner() {
        assertFalse(RecruitsPolicy.defends(NEUTRAL, true, false, true, false, false, true));
        assertTrue(RecruitsPolicy.defends(NEUTRAL, true, false, true, true, false, true));
        assertFalse(RecruitsPolicy.defends(NEUTRAL, true, false, true, true, true, true));
    }

    @Test
    void addOnTargetsNeedLawEnforcementAndRespectTheOrders() {
        RecruitsPolicy.TargetKind player = RecruitsPolicy.TargetKind.PLAYER;
        RecruitsPolicy.TargetKind other = RecruitsPolicy.TargetKind.OTHER;
        assertFalse(RecruitsPolicy.acceptsAddonTarget(false, true, NEUTRAL, true, false, player, false, false, true),
                "Without lawEnforcement nothing an add-on sets reaches a recruit");
        assertFalse(RecruitsPolicy.acceptsAddonTarget(false, true, NEUTRAL, true, false, null, false, false, true));
        assertTrue(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, true, false, null, false, false, false),
                "Clearing an order is always accepted");
        assertTrue(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, true, false, player, false, false, true));
        assertTrue(RecruitsPolicy.acceptsAddonTarget(true, false, NEUTRAL, true, false, other, false, false, true),
                "followAddonTargets governs players only, as for guards");
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, false, NEUTRAL, true, false, player, false, false, true));
    }

    @Test
    void addOnTargetsNeverOverrideTheOwnersOrdersOrFaction() {
        RecruitsPolicy.TargetKind player = RecruitsPolicy.TargetKind.PLAYER;
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, PASSIVE, true, false, player, false, false, true));
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, UNKNOWN, true, false, player, false, false, true));
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, false, false, player, false, false, true));
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, true, true, player, false, false, true));
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, true, false, player, true, false, true));
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, true, false, player, false, true, true));
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, NEUTRAL, true, false, player, false, false, false),
                "Recruits' own canAttack (its owner, the one it protects, creative...) decides last");
        assertFalse(RecruitsPolicy.acceptsAddonTarget(true, true, AGGRESSIVE, true, false,
                RecruitsPolicy.TargetKind.VILLAGER, false, false, true), "Never an MCA villager or a character");
        assertTrue(RecruitsPolicy.acceptsAddonTarget(true, true, RAID, true, false, player, false, false, true));
    }

    @Test
    void theVetoLeavesARaidAndEveryDefenceAlone() {
        assertFalse(RecruitsPolicy.vetoesVillagerTarget(false, NEUTRAL, false), "Off by default: Recruits' own behaviour");
        assertTrue(RecruitsPolicy.vetoesVillagerTarget(true, NEUTRAL, false), "Joining the owner's fight is vetoed");
        assertTrue(RecruitsPolicy.vetoesVillagerTarget(true, AGGRESSIVE, false));
        assertFalse(RecruitsPolicy.vetoesVillagerTarget(true, RAID, false), "The owner's raid order stands");
        assertFalse(RecruitsPolicy.vetoesVillagerTarget(true, NEUTRAL, true), "Defending itself, its owner or ward stands");
    }

    @Test
    void onlyAnUnownedRecruitWhoseTimerRanOutDespawned() {
        assertEquals(DepartureCause.DESPAWN, RecruitsPolicy.departure(false, 0));
        assertEquals(DepartureCause.UNEXPLAINED, RecruitsPolicy.departure(true, 0));
        assertEquals(DepartureCause.UNEXPLAINED, RecruitsPolicy.departure(false, -1));
        assertEquals(DepartureCause.UNEXPLAINED, RecruitsPolicy.departure(false, 1200));
    }

    @Test
    void aPatrolMemberIsPassingThroughAndAHiredRecruitLivesHere() {
        assertEquals(Residency.VISITOR, RecruitsPolicy.residency(false, 72000));
        assertEquals(Residency.VISITOR, RecruitsPolicy.residency(false, 0));
        assertEquals(Residency.RESIDENT, RecruitsPolicy.residency(false, -1));
        assertEquals(Residency.RESIDENT, RecruitsPolicy.residency(true, -1));
        assertEquals(Residency.RESIDENT, RecruitsPolicy.residency(true, 72000));
    }
}
