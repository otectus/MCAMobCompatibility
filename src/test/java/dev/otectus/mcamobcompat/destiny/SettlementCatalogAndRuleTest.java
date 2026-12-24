package dev.otectus.mcamobcompat.destiny;

import com.google.gson.JsonParser;
import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettlementCatalogAndRuleTest {

    @Test
    void parsesValidSchema1FixtureRule() {
        String json = """
                {
                  "schema": 1,
                  "enabled": true,
                  "requires": ["minecraft"],
                  "dimension": "minecraft:overworld",
                  "structure": "minecraft:village_plains",
                  "label": "example.destiny.plains",
                  "group": "minecraft",
                  "arrival": {
                    "strategy": "PUBLIC_PATH",
                    "require_dry_floor": true,
                    "max_offset_blocks": 24
                  },
                  "membership": {
                    "provider": "none"
                  },
                  "allow_random": true
                }
                """;
        var res = SettlementRule.parseJson(McaMobCompat.location("example", "plains"),
                JsonParser.parseString(json).getAsJsonObject());
        assertTrue(res.ok(), "Valid schema 1 rule must parse: " + res.errorField() + " " + res.errorReason());
        assertEquals(McaMobCompat.location("minecraft", "village_plains"), res.rule().structure());
        assertEquals(ArrivalStrategy.PUBLIC_PATH, res.rule().arrivalStrategy());
        assertTrue(res.rule().allowRandom());
    }

    @Test
    void rejectsMalformedOrBothStructureAndTagRules() {
        String badBoth = """
                {
                  "schema": 1,
                  "dimension": "minecraft:overworld",
                  "structure": "minecraft:village_plains",
                  "structure_tag": "minecraft:village"
                }
                """;
        var r1 = SettlementRule.parseJson(McaMobCompat.id("bad_both"), JsonParser.parseString(badBoth).getAsJsonObject());
        assertFalse(r1.ok());

        String badSchema = """
                {"schema": 99, "dimension": "minecraft:overworld", "structure": "minecraft:village_plains"}
                """;
        var r2 = SettlementRule.parseJson(McaMobCompat.id("bad_schema"), JsonParser.parseString(badSchema).getAsJsonObject());
        assertFalse(r2.ok());
        assertEquals("schema", r2.errorField());

        String badOffset = """
                {
                  "schema": 1,
                  "dimension": "minecraft:overworld",
                  "structure": "minecraft:village_plains",
                  "label": "test.bad_offset",
                  "arrival": {"strategy": "PUBLIC_PATH", "max_offset_blocks": 500}
                }
                """;
        var r3 = SettlementRule.parseJson(McaMobCompat.id("bad_offset"), JsonParser.parseString(badOffset).getAsJsonObject());
        assertFalse(r3.ok());
        assertEquals("arrival.max_offset_blocks", r3.errorField());
    }

    @Test
    void datapackCannotStripProtectionFromKnownCastlesOrHostileSites() {
        String stripCastle = """
                {
                  "schema": 1,
                  "enabled": true,
                  "dimension": "minecraft:overworld",
                  "structure": "valarian_conquest:burgundian_castle",
                  "label": "pack.unsafe_castle",
                  "membership": {"provider": "none"}
                }
                """;
        var parsedCastle = SettlementRule.parseJson(McaMobCompat.location("pack", "unsafe_castle"),
                JsonParser.parseString(stripCastle).getAsJsonObject());
        assertTrue(parsedCastle.ok());
        String violation = SettlementCatalog.validateSecurityInvariants(parsedCastle.rule());
        assertFalse(violation.isEmpty(), "Datapack must NEVER remap a known Valarian castle to provider=none!");

        String enableBandits = """
                {
                  "schema": 1,
                  "enabled": true,
                  "dimension": "minecraft:overworld",
                  "structure": "valarian_conquest:bandit_camp",
                  "label": "pack.bandit_camp",
                  "membership": {"provider": "none"}
                }
                """;
        var parsedBandit = SettlementRule.parseJson(McaMobCompat.location("pack", "bandit_camp"),
                JsonParser.parseString(enableBandits).getAsJsonObject());
        assertTrue(parsedBandit.ok());
        String banditViolation = SettlementCatalog.validateSecurityInvariants(parsedBandit.rule());
        assertFalse(banditViolation.isEmpty(), "Datapack must NEVER re-enable a hard-blocked bandit camp!");
    }

    @Test
    void filterModesAndPrecedenceWorkCorrectly() {
        ResourceLocation castle = McaMobCompat.location("valarian_conquest", "burgundian_castle");
        SettlementRule rule = SettlementCatalog.findRule(McaMobCompat.location("minecraft", "overworld"), castle)
                .orElseThrow();
        assertTrue(SettlementCatalog.passesConfigFilters(rule, SettlementStartMode.CURATED,
                List.of(), List.of(), List.of(), List.of()));
        assertFalse(SettlementCatalog.passesConfigFilters(rule, SettlementStartMode.PROTECT_EXISTING,
                List.of("valarian_conquest"), List.of(), List.of(), List.of()));
        assertFalse(SettlementCatalog.passesConfigFilters(rule, SettlementStartMode.ALLOWLIST,
                List.of(), List.of(), List.of(), List.of()));
        assertTrue(SettlementCatalog.passesConfigFilters(rule, SettlementStartMode.ALLOWLIST,
                List.of("valarian_conquest"), List.of(), List.of(), List.of()));
        // Exclude wins over include!
        assertFalse(SettlementCatalog.passesConfigFilters(rule, SettlementStartMode.ALLOWLIST,
                List.of("valarian_conquest"), List.of("valarian_conquest"), List.of(), List.of()));
        assertFalse(SettlementCatalog.passesConfigFilters(rule, SettlementStartMode.CURATED,
                List.of(), List.of(), List.of(), List.of("valarian_conquest:burgundian_castle")));
    }

    @Test
    void anchorRotationTransformsLocalOffsetsAccurately() {
        BlockPos local = new BlockPos(4, 2, -6);
        assertEquals(new BlockPos(4, 2, -6), SafeLandingEvaluator.rotateOffset(local, Rotation.NONE));
        assertEquals(new BlockPos(6, 2, 4), SafeLandingEvaluator.rotateOffset(local, Rotation.CLOCKWISE_90));
        assertEquals(new BlockPos(-4, 2, 6), SafeLandingEvaluator.rotateOffset(local, Rotation.CLOCKWISE_180));
        assertEquals(new BlockPos(-6, 2, -4), SafeLandingEvaluator.rotateOffset(local, Rotation.COUNTERCLOCKWISE_90));
    }

    @Test
    void settlementStartRecordSurvivesNbtRoundTripAndCompaction() {
        UUID player = UUID.randomUUID();
        UUID tx = UUID.randomUUID();
        SettlementStartRecord initial = SettlementStartRecord.initial(
                player, tx, 2, "valarian_conquest", "4.2.2",
                "valarian_conquest:burgundian_castle", "Burgundians",
                "team:Neutral", "FREE_START",
                McaMobCompat.location("minecraft", "overworld"), new BlockPos(10, 64, -20), 100L);
        SettlementStartRecord granted = initial.withMembershipGranted("team:Neutral", "Burgundians", 0, 105L);
        CompoundTag tag = granted.toNbt();
        SettlementStartRecord loaded = SettlementStartRecord.fromNbt(tag);
        assertNotNull(loaded);
        assertEquals(granted, loaded);
        assertEquals(SettlementStartRecord.Stage.MEMBERSHIP_VERIFIED, loaded.stage());
        assertTrue(loaded.membershipGranted());
        assertFalse(loaded.consumed());

        SettlementStartRecord completed = loaded.compactCompleted(120L);
        assertTrue(completed.consumed());
        assertEquals(SettlementStartRecord.Stage.COMPLETED, completed.stage());
        assertEquals("", completed.priorTeamFingerprint());
    }

    @Test
    void pendingNativeDestinySelectionDefersConsumptionUntilCompletedOrClosed() {
        UUID player = UUID.randomUUID();
        SettlementStartCoordinator.clear(null);
        try {
            SettlementStartCoordinator.notePendingNativeSelection(player, "minecraft:village_plains");
            assertEquals("minecraft:village_plains",
                    SettlementStartCoordinator.pendingNativeSelectionForTest(player));

            // Async native lookup not completed yet -> do NOT consume eligibility!
            assertEquals(null, SettlementStartCoordinator.consumePendingNativeIfCompleted(player, false));
            assertEquals("minecraft:village_plains",
                    SettlementStartCoordinator.pendingNativeSelectionForTest(player));

            // Once MCA reports Destiny completed, consume the pending native destination.
            assertEquals("minecraft:village_plains",
                    SettlementStartCoordinator.consumePendingNativeIfCompleted(player, true));
            assertEquals(null, SettlementStartCoordinator.pendingNativeSelectionForTest(player));

            // Closing without a pending native selection records "skipped"; with one records that location.
            assertEquals("skipped", SettlementStartCoordinator.resolveCloseDestination(player));
            SettlementStartCoordinator.notePendingNativeSelection(player, "minecraft:village_desert");
            assertEquals("minecraft:village_desert", SettlementStartCoordinator.resolveCloseDestination(player));
            assertEquals(null, SettlementStartCoordinator.pendingNativeSelectionForTest(player));
        } finally {
            SettlementStartCoordinator.clear(null);
        }
    }

    @Test
    void nativeDestinyLocationPathAndGlobalDetectionMatchMca() {
        assertTrue(SettlementStartCoordinator.isGlobalNativeLocation("somewhere"));
        assertTrue(SettlementStartCoordinator.isGlobalNativeLocation("random"));
        assertFalse(SettlementStartCoordinator.isGlobalNativeLocation("minecraft:village_plains"));

        assertEquals("somewhere", SettlementStartCoordinator.mcaLocationPath("somewhere"));
        assertEquals("shipwreck_beached", SettlementStartCoordinator.mcaLocationPath("minecraft:shipwreck_beached"));
        assertEquals("village_plains", SettlementStartCoordinator.mcaLocationPath("minecraft:village_plains"));
        assertEquals("village", SettlementStartCoordinator.mcaLocationPath("#minecraft:village"));
        assertEquals("Village Plains", SettlementStartCoordinator.prettifyMcaIdentifier("village_plains"));
    }
}
