package dev.otectus.mcamobcompat.integration.tensura;

import dev.otectus.mcamobcompat.character.Residency;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TensuraPolicyTest {

    @Test
    void dwarfMerchantArtisanAndRoyalGuardClassifyAccurately() {
        var cfg = TensuraPolicy.Config.defaults();

        var merchant = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "dwarf", false, false, false, false, false, false, false,
                true, "tensura:blacksmith", true, false, true), cfg);
        assertEquals(TensuraPolicy.SocialCategory.MERCHANT, merchant.category());
        assertEquals(Residency.RESIDENT, merchant.residency());
        assertTrue(merchant.socialEligible());
        assertFalse(merchant.visualEligible(), "useTensuraMcaAppearance defaults to false!");
        assertTrue(TensuraPolicy.allowsRomance(merchant, cfg));
        assertFalse(TensuraPolicy.allowsParenting(merchant, cfg), "parenting defaults to false!");

        var royalGuard = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "dwarf", false, false, false, false, false, false, false,
                true, "tensura:royal_guard", false, false, false), cfg);
        assertEquals(TensuraPolicy.SocialCategory.DEFENDER, royalGuard.category());
        assertTrue(royalGuard.combatant());
        assertTrue(royalGuard.socialEligible());
    }

    @Test
    void bossesStoryActorsClonesSummonsAndJuvenilesAreHardExcludedEvenInVisualOnlyMode() {
        var visualOnlyCfg = new TensuraPolicy.Config(
                false, true, true, true, true, true, true, true, true, Set.of());

        for (String boss : Set.of("gazel_dwargo", "hinata_sakaguchi", "shizu", "clone", "ifrit_clone",
                "orc_lord", "orc_disaster", "charybdis", "bone_golem", "training_dummy")) {
            var res = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                    "tensura", boss, false, false, false, false, false, false, false,
                    false, "", false, false, false), visualOnlyCfg);
            assertTrue(res.isHardExcluded(), boss + " must be hard excluded!");
            assertFalse(res.socialEligible());
            assertFalse(res.visualEligible(), boss + " must stay excluded even in visual-only mode!");
        }

        // Dynamic runtime checks on shared eligible humanoid type ("dwarf" / "orc")
        var babyDwarf = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "dwarf", true, false, false, false, false, false, false,
                true, "minecraft:none", false, false, false), visualOnlyCfg);
        assertEquals(TensuraPolicy.SocialCategory.EXCLUDED_JUVENILE, babyDwarf.category());
        assertFalse(babyDwarf.socialEligible());
        assertFalse(babyDwarf.visualEligible());

        var summonedOrc = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "orc", false, false, true, false, false, false, false,
                false, "", false, false, false), visualOnlyCfg);
        assertEquals(TensuraPolicy.SocialCategory.EXCLUDED_SUMMON_OR_CLONE, summonedOrc.category());
        assertFalse(summonedOrc.socialEligible());

        var arenaBossFlag = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "otherworlder", false, true, false, false, false, false, false,
                false, "", false, false, false), visualOnlyCfg);
        assertEquals(TensuraPolicy.SocialCategory.EXCLUDED_BOSS_OR_STORY, arenaBossFlag.category());
        assertFalse(arenaBossFlag.socialEligible());
    }

    @Test
    void ownedSubordinatesAreOptInAndSemanticAnimalsClassifyCleanly() {
        var defaults = TensuraPolicy.Config.defaults();
        var subordinate = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "goblin", false, false, false, false, false, true, false,
                true, "minecraft:none", false, false, false), defaults);
        assertEquals(TensuraPolicy.SocialCategory.OWNED_SUBORDINATE, subordinate.category());
        assertFalse(subordinate.socialEligible(), "ownedCharacters defaults to false");

        var optIn = new TensuraPolicy.Config(true, false, true, true, true, true, true, true, false, Set.of());
        var allowedSub = TensuraPolicy.classify(new TensuraPolicy.RuntimeState(
                "tensura", "goblin", false, false, false, false, false, true, false,
                true, "minecraft:none", false, false, false), optIn);
        assertTrue(allowedSub.socialEligible());
        assertFalse(TensuraPolicy.allowsRomance(allowedSub, optIn));

        assertEquals(TensuraPolicy.AnimalCategory.MOUNT,
                TensuraPolicy.classifyAnimal("tensura", "direwolf", true, true));
        assertEquals(TensuraPolicy.AnimalCategory.LIVESTOCK,
                TensuraPolicy.classifyAnimal("tensura", "cattledeer", false, false));
        assertEquals(TensuraPolicy.AnimalCategory.PET,
                TensuraPolicy.classifyAnimal("tensura", "cattledeer", false, true));
        assertEquals(TensuraPolicy.AnimalCategory.PET,
                TensuraPolicy.classifyAnimal("tensura", "winged_cat", false, false));

        String outfit = TensuraPolicy.outfitFor("dwarf", "tensura:blacksmith", UUID.randomUUID());
        assertTrue(outfit.startsWith("mcamobcompat:skins/clothing/dwarf_blacksmith/"));
    }
}
