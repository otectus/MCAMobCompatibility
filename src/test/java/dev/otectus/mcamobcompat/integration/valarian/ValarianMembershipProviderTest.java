package dev.otectus.mcamobcompat.integration.valarian;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.destiny.FactionMembershipProvider;
import dev.otectus.mcamobcompat.destiny.ValarianStartCost;
import dev.otectus.mcamobcompat.destiny.ValarianStartMode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValarianMembershipProviderTest {

    @Test
    void neutralAndEmptyTeamsAreBothUnalignedNewcomers() {
        assertEquals(FactionMembershipProvider.MembershipKind.UNALIGNED,
                ValarianMembershipProvider.classifyTeam(null).kind());
        assertEquals(FactionMembershipProvider.MembershipKind.UNALIGNED,
                ValarianMembershipProvider.classifyTeam("").kind());
        assertEquals(FactionMembershipProvider.MembershipKind.UNALIGNED,
                ValarianMembershipProvider.classifyTeam("Neutral").kind());
        assertEquals(FactionMembershipProvider.MembershipKind.MEMBER,
                ValarianMembershipProvider.classifyTeam("Burgundians").kind());
        assertEquals(FactionMembershipProvider.MembershipKind.MEMBER,
                ValarianMembershipProvider.classifyTeam("Valarians").kind());
        assertEquals(FactionMembershipProvider.MembershipKind.HOSTILE_FACTION,
                ValarianMembershipProvider.classifyTeam("Bandits").kind());
        assertEquals(FactionMembershipProvider.MembershipKind.HOSTILE_FACTION,
                ValarianMembershipProvider.classifyTeam("Undead").kind());
        assertEquals(FactionMembershipProvider.MembershipKind.EXTERNAL_TEAM,
                ValarianMembershipProvider.classifyTeam("my_custom_rpg_guild").kind());
    }

    @Test
    void coversAllVerifiedValarianStructures() {
        assertEquals(7 + 8, ValarianMembershipProvider.STRUCTURE_FACTIONS.size());
        assertEquals("Burgundians", ValarianMembershipProvider.INSTANCE
                .staticFaction(McaMobCompat.location("valarian_conquest", "burgundian_castle")).orElse(""));
        assertEquals("Bohemians", ValarianMembershipProvider.INSTANCE
                .staticFaction(McaMobCompat.location("valarian_conquest", "bohemian_outpost")).orElse(""));
        assertEquals(3, ValarianMembershipProvider.NEUTRAL_STRUCTURES.size());
        assertEquals(3, ValarianMembershipProvider.HOSTILE_STRUCTURES.size());
    }

    @Test
    void previewPolicyEnforcesCitizenshipRulesAndProtectsExternalTeams() {
        var unaligned = new FactionMembershipProvider.PlayerMembership(
                FactionMembershipProvider.MembershipKind.UNALIGNED, "Neutral", "team:Neutral");
        var alreadyBurg = new FactionMembershipProvider.PlayerMembership(
                FactionMembershipProvider.MembershipKind.MEMBER, "Burgundians", "team:Burgundians");
        var rivalVal = new FactionMembershipProvider.PlayerMembership(
                FactionMembershipProvider.MembershipKind.MEMBER, "Valarians", "team:Valarians");
        var external = new FactionMembershipProvider.PlayerMembership(
                FactionMembershipProvider.MembershipKind.EXTERNAL_TEAM, "OtherModTeam", "team:OtherModTeam");
        var bandit = new FactionMembershipProvider.PlayerMembership(
                FactionMembershipProvider.MembershipKind.HOSTILE_FACTION, "Bandits", "team:Bandits");

        // Eligible first-start newcomer gets free starter citizenship offer
        var freeOffer = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of(), List.of(), unaligned, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.MAY_JOIN_FREE, freeOffer.outcome());
        assertTrue(freeOffer.grantsCitizenship());
        assertTrue(freeOffer.playable());

        // Already citizen reuses membership with no grant/cost
        var citizen = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.MEMBERS_ONLY,
                ValarianStartCost.FREE_START, List.of(), List.of(), alreadyBurg, "Burgundians", false, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.ALREADY_CITIZEN, citizen.outcome());
        assertFalse(citizen.grantsCitizenship());
        assertTrue(citizen.playable());

        // Rival faction blocked — no forced switch!
        var rival = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of(), List.of(), rivalVal, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.BLOCKED_CONFLICT, rival.outcome());
        assertFalse(rival.playable());

        // External mod team preserved — never overwritten!
        var ext = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of(), List.of(), external, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.BLOCKED_CONFLICT, ext.outcome());
        assertFalse(ext.playable());

        // Hostile Bandit allegiance blocked
        var host = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of(), List.of(), bandit, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.BLOCKED_CONFLICT, host.outcome());

        // Returning player (not first start) cannot farm free citizenship
        var notFirst = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of(), List.of(), unaligned, "Burgundians", false, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.BLOCKED_NOT_FIRST_START, notFirst.outcome());

        // Denied list takes precedence over allowed list
        var denied = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of("Burgundians"), List.of("Burgundians"), unaligned, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.BLOCKED_POLICY, denied.outcome());

        // Native cost checks affordability before mutating
        var cantAfford = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.NATIVE_COST, List.of(), List.of(), unaligned, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.BLOCKED_FUNDS, cantAfford.outcome());
        var canAfford = ValarianMembershipProvider.evaluatePreview(true, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.NATIVE_COST, List.of(), List.of(), unaligned, "Burgundians", true, true);
        assertEquals(FactionMembershipProvider.PreviewOutcome.MAY_JOIN_PAID, canAfford.outcome());

        // Unavailable provider blocks safely
        var unavail = ValarianMembershipProvider.evaluatePreview(false, ValarianStartMode.OFFER_CITIZENSHIP,
                ValarianStartCost.FREE_START, List.of(), List.of(), unaligned, "Burgundians", true, false);
        assertEquals(FactionMembershipProvider.PreviewOutcome.UNAVAILABLE, unavail.outcome());
        assertFalse(unavail.playable());
    }
}
