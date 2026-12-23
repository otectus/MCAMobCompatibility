package dev.otectus.mcamobcompat.integration.fantasyknights;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.client.CharacterVoices;
import dev.otectus.mcamobcompat.util.ModIds;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exhaustive unit tests for F1 (Fantasy Knights &amp; Factions, {@code villagerpatrols}):
 * verifies all 34 registered entity types (7 friendly combatants, 8 friendly civilians/specialists,
 * 16 hostile faction NPCs, 3 excluded helpers), include/exclude filter precedence, malformed
 * allowlist fail-closed behavior, and vocal vs music sound routing.
 */
final class FantasyKnightsPolicyTest {

    @Test
    void coversAll34RegisteredEntityTypesWithoutOverlap() {
        assertEquals(7, FantasyKnightsRole.FRIENDLY_COMBATANT_PATHS.size());
        assertEquals(8, FantasyKnightsRole.FRIENDLY_CIVILIAN_PATHS.size());
        assertEquals(16, FantasyKnightsRole.HOSTILE_FACTION_PATHS.size());
        assertEquals(3, FantasyKnightsRole.EXCLUDED_PATHS.size());

        for (String path : FantasyKnightsRole.FRIENDLY_COMBATANT_PATHS) {
            assertEquals(FantasyKnightsRole.Kind.FRIENDLY_COMBATANT,
                    FantasyKnightsRole.classify(ModIds.FANTASY_KNIGHTS, path), path);
            assertTrue(FantasyKnightsRole.isFriendly(ModIds.FANTASY_KNIGHTS, path));
            assertFalse(FantasyKnightsRole.isHostile(ModIds.FANTASY_KNIGHTS, path));
        }
        for (String path : FantasyKnightsRole.FRIENDLY_CIVILIAN_PATHS) {
            assertEquals(FantasyKnightsRole.Kind.FRIENDLY_CIVILIAN,
                    FantasyKnightsRole.classify(ModIds.FANTASY_KNIGHTS, path), path);
            assertTrue(FantasyKnightsRole.isFriendly(ModIds.FANTASY_KNIGHTS, path));
            assertFalse(FantasyKnightsRole.isHostile(ModIds.FANTASY_KNIGHTS, path));
        }
        for (String path : FantasyKnightsRole.HOSTILE_FACTION_PATHS) {
            assertEquals(FantasyKnightsRole.Kind.HOSTILE_FACTION,
                    FantasyKnightsRole.classify(ModIds.FANTASY_KNIGHTS, path), path);
            assertTrue(FantasyKnightsRole.isHostile(ModIds.FANTASY_KNIGHTS, path));
            assertFalse(FantasyKnightsRole.isFriendly(ModIds.FANTASY_KNIGHTS, path));
        }
        for (String path : Set.of("camping_seat", "wizard_magic_projectile", "shadow_rider_spawn")) {
            assertEquals(FantasyKnightsRole.Kind.EXCLUDED,
                    FantasyKnightsRole.classify(ModIds.FANTASY_KNIGHTS, path), path);
            assertFalse(FantasyKnightsRole.isFriendly(ModIds.FANTASY_KNIGHTS, path));
            assertFalse(FantasyKnightsRole.isHostile(ModIds.FANTASY_KNIGHTS, path));
        }
    }

    @Test
    void filterRespectsExcludePrecedenceAndMalformedAllowlistFailsClosed() {
        FantasyKnightsRole.FilterSnapshot defaultFilter = FantasyKnightsRole.compileFilter(List.of(), List.of());
        assertTrue(defaultFilter.permits(ModIds.FANTASY_KNIGHTS, "knight"));
        assertTrue(defaultFilter.permits(ModIds.FANTASY_KNIGHTS, "evil_knight"));
        assertFalse(defaultFilter.permits(ModIds.FANTASY_KNIGHTS, "camping_seat"));
        assertFalse(defaultFilter.permits("minecraft", "villager"));

        // Excluded helper cannot be forced in via includeTypes
        FantasyKnightsRole.FilterSnapshot tryHelper = FantasyKnightsRole.compileFilter(
                List.of("villagerpatrols:camping_seat", "knight"), List.of());
        assertFalse(tryHelper.permits(ModIds.FANTASY_KNIGHTS, "camping_seat"));
        assertTrue(tryHelper.permits(ModIds.FANTASY_KNIGHTS, "knight"));
        assertFalse(tryHelper.permits(ModIds.FANTASY_KNIGHTS, "elf"));

        // Exclude always beats include
        FantasyKnightsRole.FilterSnapshot conflict = FantasyKnightsRole.compileFilter(
                List.of("knight", "elf"), List.of("villagerpatrols:elf"));
        assertTrue(conflict.permits(ModIds.FANTASY_KNIGHTS, "knight"));
        assertFalse(conflict.permits(ModIds.FANTASY_KNIGHTS, "elf"));

        // Malformed non-empty allowlist fails closed and warns
        FantasyKnightsRole.FilterSnapshot malformed = FantasyKnightsRole.compileFilter(
                List.of("other_mod:knight"), List.of());
        assertFalse(malformed.warnings().isEmpty());
        assertFalse(malformed.permits(ModIds.FANTASY_KNIGHTS, "knight"));
    }

    @Test
    void voiceClassificationRoutesVocalsAndLeavesLuteMusicNative() {
        CharacterVoices.Classification knightHurt = CharacterVoices.classify(
                McaMobCompat.location(ModIds.FANTASY_KNIGHTS, "entity.knight.female.hurt"));
        assertNotNull(knightHurt);
        assertEquals(CharacterVoices.SoundKind.HURT, knightHurt.kind());
        assertEquals(CharacterVoices.SoundFamily.FANTASY_KNIGHTS, knightHurt.family());
        assertTrue(CharacterVoices.matches(knightHurt, CharacterVoices.VoiceCategory.FANTASY_KNIGHTS,
                McaMobCompat.location(ModIds.FANTASY_KNIGHTS, "knight")));

        CharacterVoices.Classification dwarfPos = CharacterVoices.classify(
                McaMobCompat.location(ModIds.FANTASY_KNIGHTS, "entity.dwarf.male.positive"));
        assertNotNull(dwarfPos);
        assertEquals(CharacterVoices.SoundKind.YES, dwarfPos.kind());

        // Bard lute music must NEVER be hijacked as a voice
        assertNull(CharacterVoices.classify(
                McaMobCompat.location(ModIds.FANTASY_KNIGHTS, "item.lute.bard_1")));
    }
}
