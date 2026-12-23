package dev.otectus.mcamobcompat.character;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Deterministic T1 tests for {@link TraitPolicy}: ID normalization, namespace isolation,
 * malformed/unavailable entries, precedence, and 2,000-sample seeded distribution parity.
 */
class TraitPolicyTest {

    private static final Set<String> MCA_REGISTERED = Set.of(
            "mca:dwarfism",
            "mca:infertile",
            "mca:coeliac_disease",
            "mca:left_handed",
            "mca:weak",
            "mca:tough",
            "mca:albinism",
            "mca:lactose_intolerance",
            "mca:vegetarian",
            "mca:rainbow",
            "addon:sparkle"
    );

    @Test
    void normalizesWhitespaceLegacySpellingsAndPreservesNamespaces() {
        assertEquals("mca:dwarfism", TraitPolicy.normalizeTraitId("  DWARFISM  "));
        assertEquals("mca:coeliac_disease", TraitPolicy.normalizeTraitId("celiac_disease"));
        assertEquals("mca:coeliac_disease", TraitPolicy.normalizeTraitId("MCA:Coeliac_Disease"));
        assertEquals("mca:infertile", TraitPolicy.normalizeTraitId("infertility"));
        assertEquals("addon:sparkle", TraitPolicy.normalizeTraitId("addon:sparkle"));
        assertEquals("addon:dwarfism", TraitPolicy.normalizeTraitId("addon:dwarfism"));
        assertNull(TraitPolicy.normalizeTraitId("   "));
        assertNull(TraitPolicy.normalizeTraitId("bad:id:extra"));
        assertNull(TraitPolicy.normalizeTraitId("bad space:trait"));
    }

    @Test
    void rejectsMalformedAndUnavailableEntriesWithBoundedWarnings() {
        TraitPolicy.Snapshot snap = TraitPolicy.compile(
                false,
                List.of("mca:dwarfism", "mca:dwarfism", "mca:not_real", "bad::id", "addon:dwarfism"),
                List.of("recruits", "bad:role"),
                List.of("recruits:recruit", "missing_namespace"),
                List.of("recruits=mca:coeliac_disease", "malformed_rule"),
                List.of("recruits:bowman=mca:infertile"),
                MCA_REGISTERED);

        assertEquals(Set.of("mca:dwarfism"), snap.globalBlacklist());
        assertEquals(Set.of("recruits"), snap.disabledRoles());
        assertEquals(Set.of("recruits:recruit"), snap.disabledTypes());
        assertTrue(snap.warnings().stream().anyMatch(w -> w.contains("mca:not_real")));
        assertTrue(snap.warnings().stream().anyMatch(w -> w.contains("bad::id")));
        assertTrue(snap.warnings().stream().anyMatch(w -> w.contains("addon:dwarfism")));
        assertTrue(snap.warnings().stream().anyMatch(w -> w.contains("malformed_rule")));
    }

    @Test
    void globalExclusionsRemainBindingAndNamespaceIsolated() {
        TraitPolicy.Snapshot snap = TraitPolicy.compile(
                false,
                List.of("dwarfism"),
                List.of(),
                List.of(),
                List.of("recruits=mca:infertile,mca:coeliac_disease"),
                List.of(),
                MCA_REGISTERED);

        TraitPolicy.Decision recruit = snap.evaluate("recruits", "recruits:recruit");
        assertFalse(recruit.disableAll());
        assertTrue(recruit.isBlocked("mca:dwarfism"));
        assertTrue(recruit.isBlocked("mca:infertile"));
        assertTrue(recruit.isBlocked("mca:coeliac_disease"));
        assertFalse(recruit.isBlocked("addon:dwarfism"), "Bare 'dwarfism' must never match another mod's namespace");
        assertFalse(recruit.isBlocked("mca:left_handed"));

        TraitPolicy.Decision guard = snap.evaluate("guard_villagers", "guardvillagers:guard");
        assertTrue(guard.isBlocked("mca:dwarfism"));
        assertFalse(guard.isBlocked("mca:infertile"));
        assertFalse(guard.isBlocked("mca:coeliac_disease"));
    }

    @Test
    void disableAllBlocksAddonTraitsWhileKeepingBlacklistIntact() {
        TraitPolicy.Snapshot snap = TraitPolicy.compile(
                true,
                List.of("mca:dwarfism", "mca:infertile", "mca:coeliac_disease"),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                MCA_REGISTERED);

        assertEquals(Set.of("mca:dwarfism", "mca:infertile", "mca:coeliac_disease"), snap.globalBlacklist());
        TraitPolicy.Decision decision = snap.evaluate("recruits", "recruits:recruit");
        assertTrue(decision.disableAll());
        assertTrue(decision.isBlocked("addon:sparkle"));
        assertTrue(decision.filterGenerated(List.of("mca:left_handed", "addon:sparkle")).isEmpty());
    }

    @Test
    void twoThousandSeededCreationsPreserveAllowedTraitProbabilitiesWithoutRerolls() {
        // Simulates MCA's exact Traits.randomize() loop: each trait is rolled independently with
        // p_i = traitChance * weight_i / totalWeight.
        Map<String, Float> weights = new LinkedHashMap<>();
        weights.put("mca:dwarfism", 1.0F);
        weights.put("mca:infertile", 1.0F);
        weights.put("mca:coeliac_disease", 1.0F);
        weights.put("mca:left_handed", 1.0F);
        weights.put("mca:weak", 1.0F);
        weights.put("mca:tough", 1.0F);
        weights.put("mca:albinism", 1.0F);
        weights.put("addon:sparkle", 0.5F);
        float totalWeight = 0.0F;
        for (float w : weights.values()) {
            totalWeight += w;
        }
        float mcaTraitChance = 0.25F;
        int samples = 2000;

        TraitPolicy.Snapshot defaultPolicy = TraitPolicy.compile(
                false, List.of(), List.of(), List.of(), List.of(), List.of(), MCA_REGISTERED);
        TraitPolicy.Snapshot threeBlocked = TraitPolicy.compile(
                false, List.of("mca:dwarfism", "mca:infertile", "mca:coeliac_disease"),
                List.of(), List.of(), List.of(), List.of(), MCA_REGISTERED);
        TraitPolicy.Snapshot allDisabled = TraitPolicy.compile(
                true, List.of("mca:dwarfism", "mca:infertile", "mca:coeliac_disease"),
                List.of(), List.of(), List.of(), List.of(), MCA_REGISTERED);

        Map<String, Integer> defaultCounts = new LinkedHashMap<>();
        Map<String, Integer> filteredCounts = new LinkedHashMap<>();
        Map<String, Integer> disabledCounts = new LinkedHashMap<>();
        int defaultEmpty = 0;
        int filteredEmpty = 0;
        int disabledEmpty = 0;

        TraitPolicy.Decision dDefault = defaultPolicy.evaluate("recruits", "recruits:recruit");
        TraitPolicy.Decision dFiltered = threeBlocked.evaluate("recruits", "recruits:recruit");
        TraitPolicy.Decision dDisabled = allDisabled.evaluate("recruits", "recruits:recruit");

        Random rng = new Random(0x04032026L);
        for (int i = 0; i < samples; i++) {
            List<String> rolled = new ArrayList<>();
            for (Map.Entry<String, Float> e : weights.entrySet()) {
                float p = (mcaTraitChance / totalWeight) * e.getValue();
                if (rng.nextFloat() < p) {
                    rolled.add(e.getKey());
                }
            }
            List<String> outDefault = dDefault.filterGenerated(rolled);
            List<String> outFiltered = dFiltered.filterGenerated(rolled);
            List<String> outDisabled = dDisabled.filterGenerated(rolled);

            if (outDefault.isEmpty()) defaultEmpty++;
            if (outFiltered.isEmpty()) filteredEmpty++;
            if (outDisabled.isEmpty()) disabledEmpty++;

            for (String t : outDefault) defaultCounts.merge(t, 1, Integer::sum);
            for (String t : outFiltered) filteredCounts.merge(t, 1, Integer::sum);
            for (String t : outDisabled) disabledCounts.merge(t, 1, Integer::sum);
        }

        // Default run produced each reported trait in 2,000 samples.
        assertTrue(defaultCounts.getOrDefault("mca:dwarfism", 0) > 0);
        assertTrue(defaultCounts.getOrDefault("mca:infertile", 0) > 0);
        assertTrue(defaultCounts.getOrDefault("mca:coeliac_disease", 0) > 0);

        // Blacklist run has ZERO occurrences of the three blocked traits AND identical counts for every allowed trait.
        assertEquals(0, filteredCounts.getOrDefault("mca:dwarfism", 0));
        assertEquals(0, filteredCounts.getOrDefault("mca:infertile", 0));
        assertEquals(0, filteredCounts.getOrDefault("mca:coeliac_disease", 0));
        assertEquals(defaultCounts.get("mca:left_handed"), filteredCounts.get("mca:left_handed"));
        assertEquals(defaultCounts.get("mca:weak"), filteredCounts.get("mca:weak"));
        assertEquals(defaultCounts.get("mca:tough"), filteredCounts.get("mca:tough"));
        assertEquals(defaultCounts.get("mca:albinism"), filteredCounts.get("mca:albinism"));
        assertEquals(defaultCounts.get("addon:sparkle"), filteredCounts.get("addon:sparkle"));
        assertTrue(filteredEmpty > defaultEmpty, "Filtering without reroll must increase zero-trait count");

        // DisableAll produces zero traits across all 2,000 creations, including add-on traits.
        assertTrue(disabledCounts.isEmpty());
        assertEquals(samples, disabledEmpty);
    }
}
