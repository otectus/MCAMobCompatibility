package dev.otectus.mcamobcompat.api;

import dev.otectus.mcamobcompat.api.event.CharacterRedeemedEvent;
import dev.otectus.mcamobcompat.api.event.CharacterSurrenderedEvent;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.TransitionKind;
import dev.otectus.mcamobcompat.character.TransitionStage;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the public 0.4.0 Surrender &amp; Redemption API surface, null-safety, event contracts,
 * and redemption journal persistence without requiring a running Minecraft server.
 */
class SurrenderRedemptionApiTest {

    @Test
    void apiQueriesAreNullSafeWithoutLevel() {
        assertEquals("none", MobCompatibilityAPI.surrenderStage(null));
        assertFalse(MobCompatibilityAPI.isSurrendered(null));
        assertFalse(MobCompatibilityAPI.isRetaliating(null));
        assertFalse(MobCompatibilityAPI.isRedeemed(null));
        assertEquals(Optional.empty(), MobCompatibilityAPI.redemptionInfo(null));
    }

    @Test
    void redemptionInfoExposesExpectedProvenanceFields() {
        UUID charId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        RedemptionInfo info = new RedemptionInfo(
                charId, actorId, "mcamobcompat:pillagers", "minecraft:pillager",
                playerId, 12345L, txId);

        assertEquals(charId, info.character());
        assertEquals(actorId, info.formerActor());
        assertEquals("mcamobcompat:pillagers", info.formerAdapter());
        assertEquals("minecraft:pillager", info.formerActorType());
        assertEquals(playerId, info.redeemedBy());
        assertEquals(12345L, info.redeemedAt());
        assertEquals(txId, info.transactionId());
    }

    @Test
    void publicSurrenderAndRedemptionEventsExposeStableGetters() {
        Set<String> surrenderMethods = java.util.Arrays.stream(CharacterSurrenderedEvent.class.getMethods())
                .map(Method::getName)
                .collect(java.util.stream.Collectors.toSet());
        assertTrue(surrenderMethods.containsAll(Set.of(
                "getLevel", "getActor", "getIdentity", "getCause",
                "getCharacterUuid", "getAdapter", "getActorType",
                "isInitialSurrender", "getTriggerReason")));

        Set<String> redeemMethods = java.util.Arrays.stream(CharacterRedeemedEvent.class.getMethods())
                .map(Method::getName)
                .collect(java.util.stream.Collectors.toSet());
        assertTrue(redeemMethods.containsAll(Set.of(
                "getLevel", "getPlayer", "getFormerActor", "getRedeemedPerson",
                "getCharacterUuid", "getFormerActorUuid", "getFormerAdapter",
                "getFormerActorType", "getTransactionId")));
    }

    @Test
    void redeemTransitionJournalPersistsPlayerAndIdentityAcrossSaveAndLoad() {
        GuardIdentityData data = new GuardIdentityData();
        UUID actorId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();
        UUID playerId = UUID.randomUUID();

        GuardIdentityData.Entry entry = data.create(
                actorId, "Taron", GuardGender.MALE, "curious", 100L);
        data.assignActor(entry, "mcamobcompat:pillagers", "minecraft:pillager");

        CompoundTag receipt = new CompoundTag();
        receipt.putUUID("Person", personId);
        UUID tx = data.beginTransition(entry, TransitionKind.REDEEM, actorId, playerId, 500L, receipt);
        data.advanceTransition(entry, tx, TransitionStage.ASSOCIATION_COMMITTED, null, 500L, "redeeming", null);
        data.advanceTransition(entry, tx, TransitionStage.CLEANED, null, 500L, "redeemed", CharacterState.RELEASED);

        CompoundTag saved = data.save(new CompoundTag());
        GuardIdentityData reloaded = GuardIdentityData.load(saved);
        GuardIdentityData.Entry restored = reloaded.find(actorId);
        assertEquals(CharacterState.RELEASED, restored.state());
        assertTrue(restored.journal().stream().anyMatch(t ->
                t.kind() == TransitionKind.REDEEM
                        && tx.equals(t.id())
                        && playerId.equals(t.player())));
    }
}
