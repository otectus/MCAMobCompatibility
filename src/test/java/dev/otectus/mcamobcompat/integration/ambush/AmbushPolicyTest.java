package dev.otectus.mcamobcompat.integration.ambush;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmbushPolicyTest {

    @Test
    void nonAmbushEntityIsUntouched() {
        var snap = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of("some_other_tag"), "", "", "", "", "",
                false, false, false, false, false, false, true, true, "", false, "", List.of()));
        assertFalse(snap.isEncounterActor());
        assertFalse(AmbushPolicy.blocksSurrender(snap));
        assertFalse(AmbushPolicy.blocksOrdersAndMovement(snap));
        assertTrue(AmbushPolicy.allowsNewSocialAdoption(snap, true));
    }

    @Test
    void realHostileCrewBlocksSurrenderOrdersAndKeepsNativeAppearanceByDefault() {
        var crew = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of(AmbushPolicy.TAG_OWNED, AmbushPolicy.TAG_AIRSHIP_CREW, AmbushPolicy.TAG_SHIP_DECK_CREW,
                        "ambush_faction_ambush:illagers", "ambush_action_berry_1"),
                "berry_1", "enc_42", "", "", "",
                false, false, false, false, false, false, true, false,
                "ambush:illagers", false, "active", List.of()));
        assertTrue(crew.realCrew());
        assertFalse(crew.captive());
        assertEquals(AmbushPolicy.DutyState.ACTIVE_ENCOUNTER, crew.dutyState());
        assertEquals(AmbushPolicy.ActorClass.HOSTILE_CREW, crew.actorClass());
        assertTrue(AmbushPolicy.blocksSurrender(crew));
        assertTrue(AmbushPolicy.blocksRedemptionOrConversion(crew));
        assertTrue(AmbushPolicy.blocksOrdersAndMovement(crew));
        assertTrue(AmbushPolicy.keepsNativeAppearance(crew, AmbushDutyAppearance.NATIVE));
        assertFalse(AmbushPolicy.keepsNativeAppearance(crew, AmbushDutyAppearance.ADAPTER));
        assertFalse(AmbushPolicy.allowsSocialInteraction(crew, AmbushSocialMode.IDLE_ONLY, false, true));
    }

    @Test
    void seatedNonCrewCaptiveIsNotRealCrewAndBlocksEmancipation() {
        var captive = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of(AmbushPolicy.TAG_OWNED, AmbushPolicy.TAG_NON_CREW, AmbushPolicy.TAG_CAPTIVE),
                "berry_1", "enc_42", "", "", "",
                false, false, false, false, false, false, false, true,
                "", false, "active", List.of()));
        assertFalse(captive.realCrew(), "Seated captive with ambush_non_crew must NEVER be treated as real crew!");
        assertTrue(captive.seated());
        assertTrue(captive.captive());
        assertEquals(AmbushPolicy.ActorClass.CAPTIVE, captive.actorClass());
        assertTrue(AmbushPolicy.blocksSurrender(captive));
        assertTrue(AmbushPolicy.blocksOrdersAndMovement(captive));
        assertFalse(AmbushPolicy.allowsNewSocialAdoption(captive, true));
        assertFalse(AmbushPolicy.allowsSocialInteraction(captive, AmbushSocialMode.IDLE_ONLY, false, false));
        assertEquals("message.mcamobcompat.ambush.captive_locked",
                AmbushPolicy.socialRefusalKey(captive, AmbushSocialMode.IDLE_ONLY, false, false));
    }

    @Test
    void excludedEncounterStillKeepsSafetyActiveWhileSkippingNewSocialAdoption() {
        var crew = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of(AmbushPolicy.TAG_OWNED, AmbushPolicy.TAG_AIRSHIP_CREW),
                "act_1", "ambush:berry_bomber", "", "", "",
                false, false, false, false, false, false, true, false,
                "ambush:illagers", false, "", List.of("ambush:berry_bomber")));
        assertTrue(crew.excludedEncounter());
        assertFalse(AmbushPolicy.allowsNewSocialAdoption(crew, true));
        assertTrue(AmbushPolicy.blocksSurrender(crew), "Safety MUST remain active even for excludedEncounterIds!");
        assertTrue(AmbushPolicy.blocksOrdersAndMovement(crew));
    }

    @Test
    void confirmedReleasedSurvivorRestoresSettlementEligibilityAndOpposingFleetsCanFight() {
        var released = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of(AmbushPolicy.TAG_CONVOY_SURVIVOR),
                "", "enc_9", "", "", "",
                false, true, false, false, false, false, false, false,
                "", false, "released", List.of()));
        assertEquals(AmbushPolicy.DutyState.RELEASED, released.dutyState());
        assertTrue(AmbushPolicy.allowsReleasedSettlement(released, AmbushReleasedSettlement.EXISTING_RULES));
        assertFalse(AmbushPolicy.allowsReleasedSettlement(released, AmbushReleasedSettlement.NEVER));

        var fleetA = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of(AmbushPolicy.TAG_OWNED, AmbushPolicy.TAG_AIRSHIP_CREW),
                "a", "e1", "", "", "", false, false, false, false, false, false, false, false,
                "ambush:faction_a", false, "", List.of()));
        var fleetB = AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                Set.of(AmbushPolicy.TAG_OWNED, AmbushPolicy.TAG_AIRSHIP_CREW),
                "b", "e2", "", "", "", false, false, false, false, false, false, false, false,
                "ambush:faction_b", false, "", List.of()));
        assertTrue(AmbushPolicy.allowEncounterHostileCombat(fleetA, fleetB, "HOSTILE"));
        assertFalse(AmbushPolicy.allowEncounterHostileCombat(fleetA, fleetA, "ALLY"));
    }
}
