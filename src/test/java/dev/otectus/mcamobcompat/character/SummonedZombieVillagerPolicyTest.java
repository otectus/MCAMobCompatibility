package dev.otectus.mcamobcompat.character;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for Z1 ({@link SummonedZombieVillagerPolicy}): covers exact vanilla conversion vs
 * visual bridge routing, MCA config respect, allowlist/denylist precedence, malformed allowlist
 * fail-closed behavior, and unknown summoner handling.
 */
final class SummonedZombieVillagerPolicyTest {

    @Test
    void autoModeConvertsExactVanillaMobSummonedZombieVillager() {
        SummonedZombieVillagerPolicy.Snapshot snap = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO, List.of(), List.of(), List.of(), List.of());

        SummonedZombieVillagerPolicy.Decision d = snap.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.0F, 0.5F);
        assertEquals(SummonedZombieVillagerPolicy.Route.CONVERT_TO_MCA, d.route());
    }

    @Test
    void autoModeUsesVisualBridgeForCustomSubclass() {
        SummonedZombieVillagerPolicy.Snapshot snap = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO,
                List.of("born_in_chaos_v1:custom_zombie_villager"),
                List.of(), List.of(), List.of());

        SummonedZombieVillagerPolicy.Decision d = snap.evaluate(
                "born_in_chaos_v1:custom_zombie_villager", false, false, true,
                "born_in_chaos_v1:missioner", true, false, false, 0.0F, 0.5F);
        assertEquals(SummonedZombieVillagerPolicy.Route.VISUAL_BRIDGE, d.route());
    }

    @Test
    void visualOnlyModeNeverConverts() {
        SummonedZombieVillagerPolicy.Snapshot snap = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.VISUAL_ONLY, List.of(), List.of(), List.of(), List.of());

        SummonedZombieVillagerPolicy.Decision d = snap.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.0F, 0.5F);
        assertEquals(SummonedZombieVillagerPolicy.Route.VISUAL_BRIDGE, d.route());
    }

    @Test
    void offModeAndNonMobSummonedAndAlreadyMcaAlwaysSkip() {
        SummonedZombieVillagerPolicy.Snapshot off = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.OFF, List.of(), List.of(), List.of(), List.of());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, off.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.0F, 0.5F).route());

        SummonedZombieVillagerPolicy.Snapshot auto = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO, List.of(), List.of(), List.of(), List.of());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, auto.evaluate(
                "minecraft:zombie_villager", true, false, false,
                null, true, false, false, 0.0F, 0.5F).route());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, auto.evaluate(
                "mca:male_zombie_villager", false, true, true,
                null, true, false, false, 0.0F, 0.5F).route());
    }

    @Test
    void respectsMcaOverwriteDimensionTagAndVanillaFraction() {
        SummonedZombieVillagerPolicy.Snapshot auto = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO, List.of(), List.of(), List.of(), List.of());

        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, auto.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, false, false, false, 0.0F, 0.5F).route());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, auto.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, true, false, 0.0F, 0.5F).route());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, auto.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, true, 0.0F, 0.5F).route());
        // Fraction 0.25: roll 0.10 stays vanilla, roll 0.50 converts
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, auto.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.25F, 0.10F).route());
        assertEquals(SummonedZombieVillagerPolicy.Route.CONVERT_TO_MCA, auto.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.25F, 0.50F).route());
    }

    @Test
    void malformedAllowlistsFailClosedAndDenylistsWin() {
        SummonedZombieVillagerPolicy.Snapshot badInclude = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO,
                List.of("not-a-valid-id"),
                List.of(), List.of(), List.of());
        assertFalse(badInclude.warnings().isEmpty());
        assertTrue(badInclude.includeTypesSpecified());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, badInclude.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.0F, 0.5F).route());

        // Exclude always wins over include
        SummonedZombieVillagerPolicy.Snapshot conflict = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO,
                List.of("minecraft:zombie_villager"),
                List.of("minecraft:zombie_villager"),
                List.of("born_in_chaos_v1:missioner"),
                List.of("born_in_chaos_v1:missioner"));
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, conflict.evaluate(
                "minecraft:zombie_villager", true, false, true,
                "born_in_chaos_v1:missioner", true, false, false, 0.0F, 0.5F).route());

        // Non-empty includeSummoners skips unknown summoner provenance (no proximity guessing)
        SummonedZombieVillagerPolicy.Snapshot summonerAllow = SummonedZombieVillagerPolicy.compile(
                SummonedZombieVillagerMode.AUTO,
                List.of(), List.of(),
                List.of("born_in_chaos_v1:missioner"),
                List.of());
        assertEquals(SummonedZombieVillagerPolicy.Route.SKIP, summonerAllow.evaluate(
                "minecraft:zombie_villager", true, false, true,
                null, true, false, false, 0.0F, 0.5F).route());
        assertEquals(SummonedZombieVillagerPolicy.Route.CONVERT_TO_MCA, summonerAllow.evaluate(
                "minecraft:zombie_villager", true, false, true,
                "born_in_chaos_v1:missioner", true, false, false, 0.0F, 0.5F).route());
    }
}
