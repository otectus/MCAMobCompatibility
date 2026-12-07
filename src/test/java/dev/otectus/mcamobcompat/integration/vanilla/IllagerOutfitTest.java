package dev.otectus.mcamobcompat.integration.vanilla;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins how an Illager's person is dressed for its kind ({@link IllagerOutfit#of(String, String, IllagerOutfit,
 * boolean, boolean, IllagerOutfit.Weapon)}): the vanilla four apart at a glance, every curated Illager Invasion type
 * named, a datapack's tag first, and an unknown Illager guessed from its name, then its spells, armour and weapon.
 */
class IllagerOutfitTest {

    private static IllagerOutfit known(String namespace, String path) {
        return IllagerOutfit.of(namespace, path, null, false, false, IllagerOutfit.Weapon.NONE);
    }

    @Test
    void theVanillaIllagersEachWearTheirOwn() {
        Set<IllagerOutfit> kinds = EnumSet.of(known("minecraft", "pillager"), known("minecraft", "vindicator"),
                known("minecraft", "evoker"), known("minecraft", "illusioner"));
        assertEquals(4, kinds.size(), "two vanilla Illagers share an outfit: " + kinds);
        assertEquals(IllagerOutfit.RAIDER, known("minecraft", "pillager"));
        assertEquals(IllagerOutfit.BRUTE, known("minecraft", "vindicator"));
        assertEquals(IllagerOutfit.CONJURER, known("minecraft", "evoker"));
        assertEquals(IllagerOutfit.ILLUSIONIST, known("minecraft", "illusioner"));
    }

    @Test
    void everyCuratedIllagerInvasionTypeIsDressed() {
        for (String path : VanillaPolicy.KNOWN_ILLAGER_INVASION) {
            // A curated type never reaches the guess: even holding nothing, it is the kind the table names.
            IllagerOutfit kind = known("illagerinvasion", path);
            IllagerOutfit guessed = IllagerOutfit.of("illagerinvasion", path, null, true, true, IllagerOutfit.Weapon.POTION);
            assertEquals(kind, guessed, path + " is decided by its equipment, not the table");
        }
        assertEquals(IllagerOutfit.HEAVY, known("illagerinvasion", "basher"));
        assertEquals(IllagerOutfit.HEAVY, known("illagerinvasion", "inquisitor"));
        assertEquals(IllagerOutfit.NECROMANCER, known("illagerinvasion", "necromancer"));
        assertEquals(IllagerOutfit.ALCHEMIST, known("illagerinvasion", "alchemist"));
        assertEquals(IllagerOutfit.PYROMANCER, known("illagerinvasion", "firecaller"));
        assertEquals(IllagerOutfit.SCHOLAR, known("illagerinvasion", "archivist"));
        assertEquals(IllagerOutfit.CONJURER, known("illagerinvasion", "sorcerer"));
        assertEquals(IllagerOutfit.CONJURER, known("illagerinvasion", "invoker"));
        assertEquals(IllagerOutfit.BRUTE, known("illagerinvasion", "marauder"));
        assertEquals(IllagerOutfit.RAIDER, known("illagerinvasion", "provoker"));
    }

    @Test
    void everyCuratedIllagerOfEveryModHasAKindOfItsOwn() {
        // The curated lists the Illager adapters claim by, under the namespaces those mods register their types in.
        Map<String, Set<String>> curated = Map.ofEntries(
                Map.entry("illagerinvasion", VanillaPolicy.KNOWN_ILLAGER_INVASION),
                Map.entry("savage_and_ravage", VanillaPolicy.KNOWN_SAVAGE_AND_RAVAGE),
                Map.entry("takesapillage", VanillaPolicy.KNOWN_IT_TAKES_A_PILLAGE),
                Map.entry("friendsandfoes", VanillaPolicy.KNOWN_FRIENDS_AND_FOES),
                Map.entry("enchantwithmob", VanillaPolicy.KNOWN_ENCHANT_WITH_MOB),
                Map.entry("illageandspillage", VanillaPolicy.KNOWN_ILLAGE_AND_SPILLAGE),
                Map.entry("illagerrevolutionmod", VanillaPolicy.KNOWN_ILLAGER_REVOLUTION),
                Map.entry("dungeons_mobs", VanillaPolicy.KNOWN_DUNGEONS_MOBS),
                Map.entry("illager_additions", VanillaPolicy.KNOWN_ILLAGER_ADDITIONS),
                Map.entry("irons_spellbooks", VanillaPolicy.KNOWN_IRONS_SPELLBOOKS_HOSTILES),
                Map.entry("irons_artifice", VanillaPolicy.KNOWN_IRONS_ARTIFICE_ILLAGERS),
                Map.entry("goety", VanillaPolicy.KNOWN_GOETY_ILLAGERS));
        curated.forEach((namespace, paths) -> {
            for (String path : paths) {
                assertTrue(VanillaPolicy.isKnownModdedIllager(namespace, path),
                        namespace + ":" + path + " is not curated under that namespace");
                assertNotNull(IllagerOutfit.curated(namespace, path),
                        namespace + ":" + path + " is curated but has no kind of its own, so it is only guessed");
            }
        });
    }

    @Test
    void aDatapackTagComesFirst() {
        assertEquals(IllagerOutfit.SCHOLAR,
                IllagerOutfit.of("minecraft", "vindicator", IllagerOutfit.SCHOLAR, false, false, IllagerOutfit.Weapon.MELEE));
    }

    @Test
    void anUnknownIllagerIsJudgedByItsNameFirst() {
        assertEquals(IllagerOutfit.CRYOMANCER, known("somemod", "frost_archer"), "the magic is more telling than the bow");
        assertEquals(IllagerOutfit.NECROMANCER, known("somemod", "bone_knight"));
        assertEquals(IllagerOutfit.PYROMANCER, known("somemod", "flame_warden"));
        assertEquals(IllagerOutfit.HEAVY, known("somemod", "shield_bearer"));
        assertEquals(IllagerOutfit.ENGINEER, known("somemod", "bomb_thrower"));
        assertEquals(IllagerOutfit.ENGINEER, known("somemod", "clockwork_sapper"));
        assertEquals(IllagerOutfit.RAIDER, known("somemod", "musket_raider"));
        assertEquals(IllagerOutfit.BRUTE, known("somemod", "berserker"));
        assertEquals(IllagerOutfit.ENGINEER, known("irons_artifice", "illificer"));
        assertEquals(IllagerOutfit.RAIDER, known("irons_artifice", "gunslinger"));
        assertEquals(IllagerOutfit.CONJURER, known("irons_spellbooks", "archevoker"));
        assertEquals(IllagerOutfit.NECROMANCER, known("irons_spellbooks", "cultist"));
        assertEquals(IllagerOutfit.BRUTE, known("goety", "crusher"));
        assertEquals(IllagerOutfit.HEAVY, known("goety", "piker"));
        assertEquals(IllagerOutfit.CONJURER, known("goety", "storm_caster"));
        assertEquals(IllagerOutfit.CRYOMANCER, known("goety", "cryologer"));
        assertEquals(IllagerOutfit.SCHOLAR, known("goety", "preacher"));
        assertEquals(IllagerOutfit.ALCHEMIST, known("goety", "inquillager"));
        assertEquals(IllagerOutfit.RAIDER, known("goety", "conquillager"));
    }

    @Test
    void thenBySpellsArmourAndWeapon() {
        assertEquals(IllagerOutfit.CONJURER, IllagerOutfit.of("m", "zorbo", null, true, true, IllagerOutfit.Weapon.MELEE));
        assertEquals(IllagerOutfit.ALCHEMIST, IllagerOutfit.of("m", "zorbo", null, false, true, IllagerOutfit.Weapon.POTION));
        assertEquals(IllagerOutfit.HEAVY, IllagerOutfit.of("m", "zorbo", null, false, true, IllagerOutfit.Weapon.MELEE));
        assertEquals(IllagerOutfit.RAIDER, IllagerOutfit.of("m", "zorbo", null, false, false, IllagerOutfit.Weapon.RANGED));
        assertEquals(IllagerOutfit.BRUTE, IllagerOutfit.of("m", "zorbo", null, false, false, IllagerOutfit.Weapon.MELEE));
        assertEquals(IllagerOutfit.RAIDER, IllagerOutfit.of("m", "zorbo", null, false, false, IllagerOutfit.Weapon.NONE),
                "with nothing to go on, a raider, as every Illager was dressed before");
    }

    @Test
    void outfitsAreStablePerPersonAndRecognisable() {
        UUID person = UUID.fromString("0f2b1c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d");
        String outfit = IllagerOutfit.BRUTE.outfit(person);
        assertEquals(outfit, IllagerOutfit.BRUTE.outfit(person));
        assertTrue(outfit.startsWith("mcamobcompat:skins/clothing/illager_brute/"), outfit);
        assertTrue(IllagerOutfit.BRUTE.wears(outfit));
        assertFalse(IllagerOutfit.RAIDER.wears(outfit));
        assertTrue(IllagerOutfit.RAIDER.wears("mcamobcompat:skins/clothing/pillager/2.png"),
                "a person in the Pillager coat an older build gave every Illager is recognised for re-dressing");
        assertFalse(IllagerOutfit.RAIDER.wears("mca:skins/clothing/normal/male/peasant/0.png"));
        assertFalse(IllagerOutfit.RAIDER.wears(null));
    }
}
