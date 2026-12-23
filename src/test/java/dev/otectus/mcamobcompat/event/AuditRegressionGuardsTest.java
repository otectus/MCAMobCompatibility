package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.CharacterDepartures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression guards for cross-loader audit findings:
 * <ul>
 *   <li>MM-004: Non-disposable orphan helpers are never retired automatically.</li>
 *   <li>MM-007: Refused-melee follow-up suppression is scoped strictly to the refused proxy and its paired actor.</li>
 *   <li>MM-009: {@link ProxySpawnHandler#capture} skips internal proxy attempts and cancelled spawns on both loaders.</li>
 *   <li>MM-012: Session-lifetime unload tracking stays bounded across 10,000+ chunk unload cycles.</li>
 * </ul>
 */
class AuditRegressionGuardsTest {

    @AfterEach
    void cleanup() {
        GuardProxyHandler.clearPending();
    }

    @Test
    void nonDisposableOrphanHelpersAreNeverRetiredAutomatically() {
        assertTrue(CharacterDepartures.shouldRetireDisownedOrphan(false, false, false, false),
                "A truly disposable orphan (no hearts, inventory, family history, or civilian state) may retire.");
        assertFalse(CharacterDepartures.shouldRetireDisownedOrphan(true, false, false, false),
                "An orphan with player hearts must NEVER be discarded.");
        assertFalse(CharacterDepartures.shouldRetireDisownedOrphan(false, true, false, false),
                "An orphan holding inventory items must NEVER be discarded.");
        assertFalse(CharacterDepartures.shouldRetireDisownedOrphan(false, false, true, false),
                "An orphan remembered by MCA's family tree must NEVER be discarded.");
        assertFalse(CharacterDepartures.shouldRetireDisownedOrphan(false, false, false, true),
                "An enlisted orphan carrying a civilian snapshot must NEVER be discarded.");
    }

    @Test
    void refusedMeleeFollowUpCancelsOnlyRefusedProxyOrPairedActorNeverUnrelatedMobs() {
        UUID attacker = UUID.randomUUID();
        UUID otherAttacker = UUID.randomUUID();
        UUID refusedProxy = UUID.randomUUID();
        UUID pairedActor = UUID.randomUUID();
        UUID unrelatedMob = UUID.randomUUID();
        long tick = 4200L;

        GuardDamageRelayHandler.RefusedMelee refused =
                new GuardDamageRelayHandler.RefusedMelee(attacker, refusedProxy, pairedActor, tick);

        assertTrue(GuardDamageRelayHandler.shouldCancelFollowUp(refused, refusedProxy, attacker, tick, false),
                "Secondary follow-up damage targeting the refused proxy itself must be cancelled.");
        assertTrue(GuardDamageRelayHandler.shouldCancelFollowUp(refused, pairedActor, attacker, tick, false),
                "Secondary follow-up damage targeting the refused proxy's paired actor must be cancelled.");
        assertFalse(GuardDamageRelayHandler.shouldCancelFollowUp(refused, unrelatedMob, attacker, tick, false),
                "Secondary/magic/AoE player damage to an unrelated mob on the same tick must NEVER be cancelled.");
        assertFalse(GuardDamageRelayHandler.shouldCancelFollowUp(refused, refusedProxy, attacker, tick + 1L, false),
                "Stale records from a prior tick must not cancel follow-up damage.");
        assertFalse(GuardDamageRelayHandler.shouldCancelFollowUp(refused, refusedProxy, otherAttacker, tick, false),
                "Follow-up damage from a different attacker must not be cancelled.");
        assertFalse(GuardDamageRelayHandler.shouldCancelFollowUp(refused, pairedActor, attacker, tick, true),
                "A fresh direct melee hit against the real actor must never be treated as a follow-up.");
    }

    @Test
    void unloadedActorsCacheStaysBoundedAcrossTenThousandUnloadCycles() {
        GuardProxyHandler.clearPending();
        UUID first = null;
        UUID last = null;
        for (int i = 0; i < 10_500; i++) {
            UUID id = new UUID(0x1234_5678L, i + 1L);
            if (first == null) {
                first = id;
            }
            last = id;
            GuardProxyHandler.markActorUnloaded(id);
            GuardProxySync.forgetTransientOnUnload(id);
        }
        assertEquals(GuardProxyHandler.MAX_UNLOADED_ACTORS, GuardProxyHandler.unloadedActorCountForTest(),
                "UNLOADED_ACTORS must stay strictly capped at MAX_UNLOADED_ACTORS.");
        assertFalse(GuardProxyHandler.isActorUnloaded(first), "Oldest unloaded actor should be evicted by LRU.");
        assertTrue(GuardProxyHandler.isActorUnloaded(last), "Most recent unloaded actor should remain cached.");
    }

    @Test
    void proxySpawnHandlerCaptureChecksAttemptBeforeRecordingAndSkipsCancelledSpawns() throws Exception {
        Path source = Paths.get(System.getProperty("mcamobcompat.projectDir", "."),
                "src", "main", "java", "dev", "otectus", "mcamobcompat", "event", "ProxySpawnHandler.java");
        String code = Files.readString(source, StandardCharsets.UTF_8);
        int captureIdx = code.indexOf("public static void capture(");
        assertTrue(captureIdx > 0, "ProxySpawnHandler#capture must exist");
        String body = code.substring(captureIdx);
        int attemptIdx = body.indexOf("Attempt attempt = ACTIVE.get()");
        int recordIdx = body.indexOf("SpawnProvenance.record(");
        assertTrue(attemptIdx > 0 && recordIdx > attemptIdx,
                "ProxySpawnHandler#capture must return early for internal ACTIVE proxy attempts before recording provenance.");
        assertTrue(body.contains("!event.isCanceled()"), "Cancelled finalize events must not record provenance.");
        assertTrue(body.contains("!event.isSpawnCancelled()"), "Spawn-cancelled events must not record provenance.");
    }
}
