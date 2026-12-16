package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.util.ModIds;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins voice category mappings, exact vocal classifications, and non-interception of music,
 * ambient effects, and combat/tool sounds for all 0.3.8 species integrations.
 */
class SpeciesVoicesTest {

    @Test
    void adapterCategoriesAndVocalEventsMatchSpeciesFamilies() {
        assertEquals(CharacterVoices.VoiceCategory.RIBBITS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("ribbits")));
        assertEquals(CharacterVoices.VoiceCategory.GUARD_RIBBITS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("guard_ribbits")));
        assertEquals(CharacterVoices.VoiceCategory.KOBOLDS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("kobolds")));
        assertEquals(CharacterVoices.VoiceCategory.DWARFS_TYRANNY,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("dwarfs_tyranny")));
        assertEquals(CharacterVoices.VoiceCategory.GOBLINS_TYRANNY,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("goblins_tyranny")));

        CharacterVoices.Classification ribbitAmbient = CharacterVoices.classify(
                McaMobCompat.location(ModIds.RIBBITS, "entity.ribbit.ambient"));
        assertNotNull(ribbitAmbient);
        assertEquals(CharacterVoices.SoundFamily.RIBBIT, ribbitAmbient.family());
        assertEquals(CharacterVoices.SoundKind.AMBIENT, ribbitAmbient.kind());
        assertTrue(CharacterVoices.matches(ribbitAmbient, CharacterVoices.VoiceCategory.RIBBITS,
                McaMobCompat.location(ModIds.RIBBITS, "ribbit")));
        assertTrue(CharacterVoices.matches(ribbitAmbient, CharacterVoices.VoiceCategory.GUARD_RIBBITS,
                McaMobCompat.location(ModIds.GUARD_RIBBITS, "guard_ribbit")));
        assertFalse(CharacterVoices.matches(ribbitAmbient, CharacterVoices.VoiceCategory.KOBOLDS,
                McaMobCompat.location(ModIds.KOBOLDS, "kobold")));

        CharacterVoices.Classification koboldTrade = CharacterVoices.classify(
                McaMobCompat.location(ModIds.KOBOLDS, "kobold_trade"));
        assertNotNull(koboldTrade);
        assertEquals(CharacterVoices.SoundFamily.KOBOLD, koboldTrade.family());
        assertEquals(CharacterVoices.SoundKind.YES, koboldTrade.kind());
        assertTrue(CharacterVoices.matches(koboldTrade, CharacterVoices.VoiceCategory.KOBOLDS,
                McaMobCompat.location(ModIds.KOBOLDS, "kobold")));

        CharacterVoices.Classification dwarfHurt = CharacterVoices.classify(
                McaMobCompat.location(ModIds.DWARFS_TYRANNY, "dwarf_hurt"));
        assertNotNull(dwarfHurt);
        assertEquals(CharacterVoices.SoundFamily.DWARF, dwarfHurt.family());
        assertEquals(CharacterVoices.SoundKind.HURT, dwarfHurt.kind());
        assertTrue(CharacterVoices.matches(dwarfHurt, CharacterVoices.VoiceCategory.DWARFS_TYRANNY,
                McaMobCompat.location(ModIds.DWARFS_TYRANNY, "dwarf_blacksmith")));

        CharacterVoices.Classification goblinHurt = CharacterVoices.classify(
                McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "merchant_hurt"));
        assertNotNull(goblinHurt);
        assertEquals(CharacterVoices.SoundFamily.GOBLIN, goblinHurt.family());
        assertEquals(CharacterVoices.SoundKind.HURT, goblinHurt.kind());
        assertTrue(CharacterVoices.matches(goblinHurt, CharacterVoices.VoiceCategory.GOBLINS_TYRANNY,
                McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "merchant")));

        CharacterVoices.Classification genericHurt = CharacterVoices.classify(
                McaMobCompat.location("minecraft", "entity.generic.hurt"));
        assertTrue(CharacterVoices.matches(genericHurt, CharacterVoices.VoiceCategory.GUARD_RIBBITS,
                McaMobCompat.location(ModIds.GUARD_RIBBITS, "guard_ribbit")));
        assertTrue(CharacterVoices.matches(genericHurt, CharacterVoices.VoiceCategory.GOBLINS_TYRANNY,
                McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "bartender_goblin")));
    }

    @Test
    void musicStepsAndToolEffectsStayUnintercepted() {
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.RIBBITS, "entity.ribbit.step")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.RIBBITS, "music.ribbit.bongo")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.KOBOLDS, "music_kobblestone")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.DWARFS_TYRANNY, "anvil_smith")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "bard_music")));
    }

    @Test
    void newIntegrationsCategoriesFallHurtRoutingAndImpactExclusionMatch() {
        assertEquals(CharacterVoices.VoiceCategory.MAGIC_REALMS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("magic_realms")));
        assertEquals(CharacterVoices.VoiceCategory.MAGIC_REALMS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("magic_realms_hostiles")));
        assertEquals(CharacterVoices.VoiceCategory.HUNTERS_RETURN,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("hunters_return")));
        assertEquals(CharacterVoices.VoiceCategory.VALARIAN_CONQUEST,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("valarian_conquest")));
        assertEquals(CharacterVoices.VoiceCategory.VISITING_VILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("visitingvillagers")));

        assertTrue(CharacterVoices.isRoutableVocalSound(McaMobCompat.location("minecraft", "entity.pillager.hurt")));
        assertTrue(CharacterVoices.isRoutableVocalSound(McaMobCompat.location("minecraft", "entity.hostile.hurt")));
        assertTrue(CharacterVoices.isRoutableVocalSound(McaMobCompat.location(ModIds.HUNTERS_RETURN, "mob.hunterillager.hurt")));
        assertTrue(CharacterVoices.isRoutableVocalSound(McaMobCompat.location(ModIds.VALARIAN_CONQUEST, "malehurt")));
        assertFalse(CharacterVoices.isRoutableVocalSound(McaMobCompat.location("minecraft", "entity.hostile.small_fall")));
        assertFalse(CharacterVoices.isRoutableVocalSound(McaMobCompat.location("minecraft", "entity.hostile.big_fall")));
        assertFalse(CharacterVoices.isRoutableVocalSound(McaMobCompat.location("minecraft", "entity.player.big_fall")));

        CharacterVoices.Classification hostileHurt = CharacterVoices.classify(
                McaMobCompat.location("minecraft", "entity.hostile.hurt"));
        assertTrue(CharacterVoices.matches(hostileHurt, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("illagerinvasion", "invoker")));
        assertTrue(CharacterVoices.matches(hostileHurt, CharacterVoices.VoiceCategory.MAGIC_REALMS,
                McaMobCompat.location(ModIds.MAGIC_REALMS, "bandit")));
        assertFalse(CharacterVoices.matches(hostileHurt, CharacterVoices.VoiceCategory.VALARIAN_CONQUEST,
                McaMobCompat.location(ModIds.VALARIAN_CONQUEST, "soldier")));
    }
}
