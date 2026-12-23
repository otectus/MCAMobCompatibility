package dev.otectus.mcamobcompat.character;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static dev.otectus.mcamobcompat.character.EffectiveActionPolicy.Action;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EffectiveActionPolicyTest {

    private static final Set<Capability> ALL_CAPS = EnumSet.of(
            Capability.IDENTITY, Capability.MCA_INTERACTION, Capability.NATIVE_INTERFACE,
            Capability.FOLLOW, Capability.STAY, Capability.MOVE, Capability.EDITOR, Capability.SETTLE);

    @Test
    void rejectsInvalidAssociationHiddenProxyAndOutOfReach() {
        var invalid = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .associationValid(false).adapterCapabilities(ALL_CAPS).build());
        assertTrue(invalid.allowed().isEmpty());

        var proxy = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .hiddenProxyDirect(true).adapterCapabilities(ALL_CAPS).build());
        assertTrue(proxy.allowed().isEmpty());
        assertEquals("message.mcamobcompat.action.hidden_proxy", proxy.refusal(Action.SOCIAL_TALK));

        var far = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .withinReach(false).adapterCapabilities(ALL_CAPS).build());
        assertTrue(far.allowed().isEmpty());
        assertEquals("message.mcamobcompat.action.out_of_reach", far.refusal(Action.SOCIAL_TALK));
    }

    @Test
    void ambushCaptiveAndEncounterCrewBlockSurrenderOrdersCarryAndEmancipation() {
        var captive = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .adapterCapabilities(ALL_CAPS)
                .encounterActive(true)
                .encounterCaptiveOrObjective(true)
                .encounterBlocksSurrender(true)
                .carryOnEnabled(true)
                .editorPermitted(true)
                .surrenderEligible(true)
                .surrenderedCalm(true)
                .moduleSettlementEnabled(true)
                .build());
        assertFalse(captive.allows(Action.SOCIAL_TALK));
        assertFalse(captive.allows(Action.EDITOR));
        assertFalse(captive.allows(Action.CARRY_ON));
        assertFalse(captive.allows(Action.SETTLE));
        assertFalse(captive.allows(Action.SURRENDER));
        assertFalse(captive.allows(Action.REDEMPTION));
        assertFalse(captive.allows(Action.ORDER_FOLLOW));
        assertFalse(captive.allows(Action.TOWNSTEAD_NEEDS));
        assertEquals("message.mcamobcompat.ambush.captive_status", captive.statusHintKey());

        var friendlyIdleCrew = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .adapterCapabilities(ALL_CAPS)
                .encounterActive(true)
                .encounterFriendlyIdleAllowed(true)
                .encounterBlocksSurrender(true)
                .carryOnEnabled(true)
                .moduleSettlementEnabled(true)
                .build());
        assertTrue(friendlyIdleCrew.allows(Action.SOCIAL_TALK));
        assertFalse(friendlyIdleCrew.allows(Action.ORDER_FOLLOW));
        assertFalse(friendlyIdleCrew.allows(Action.CARRY_ON));
        assertFalse(friendlyIdleCrew.allows(Action.SETTLE));
        assertFalse(friendlyIdleCrew.allows(Action.SOCIAL_PAUSE));
        assertFalse(friendlyIdleCrew.allows(Action.TOWNSTEAD_NEEDS));
    }

    @Test
    void nativeReputationJuvenileVisitorAndOwnershipGatesEnforced() {
        var repBlocked = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .adapterCapabilities(ALL_CAPS)
                .nativeTradeAvailable(true)
                .nativeReputationBlocked(true)
                .moduleRomanceEnabled(true)
                .moduleParentingEnabled(true)
                .build());
        assertFalse(repBlocked.allows(Action.SOCIAL_TALK));
        assertFalse(repBlocked.allows(Action.TRADE));
        assertFalse(repBlocked.allows(Action.ROMANCE));
        assertFalse(repBlocked.allows(Action.PARENTING));
        assertEquals("message.mcamobcompat.tensura.reputation_denied", repBlocked.refusal(Action.TRADE));

        var otherOwner = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .adapterCapabilities(ALL_CAPS)
                .ownedByOtherPlayer(true)
                .carryOnEnabled(true)
                .build());
        assertFalse(otherOwner.allows(Action.ORDER_FOLLOW));
        assertFalse(otherOwner.allows(Action.NATIVE_INTERFACE));
        assertFalse(otherOwner.allows(Action.CARRY_ON));
        assertFalse(otherOwner.allows(Action.ROMANCE));

        var juvenile = EffectiveActionPolicy.evaluate(EffectiveActionPolicy.Request.builder()
                .adapterCapabilities(ALL_CAPS)
                .juvenile(true)
                .nativeTradeAvailable(true)
                .moduleRomanceEnabled(true)
                .moduleParentingEnabled(true)
                .build());
        assertFalse(juvenile.allows(Action.ROMANCE));
        assertFalse(juvenile.allows(Action.PARENTING));
        assertFalse(juvenile.allows(Action.TRADE));
        assertTrue(juvenile.allows(Action.SOCIAL_TALK));
    }
}
