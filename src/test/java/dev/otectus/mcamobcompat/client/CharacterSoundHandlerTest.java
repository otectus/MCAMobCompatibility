package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterSoundHandlerTest {

    @Test
    void classifiesExactNpcVoiceEvents() {
        assertKindAndFamily("guardvillagers", "entity.guard.ambient",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.GUARD);
        assertKindAndFamily("guardvillagers", "entity.guard.hurt",
                CharacterVoices.SoundKind.HURT, CharacterVoices.SoundFamily.GUARD);
        assertKindAndFamily("guardvillagers", "entity.guard.death",
                CharacterVoices.SoundKind.DEATH, CharacterVoices.SoundFamily.GUARD);
        assertKindAndFamily("guardvillagers", "entity.guard.yes",
                CharacterVoices.SoundKind.YES, CharacterVoices.SoundFamily.GUARD);
        assertKindAndFamily("guardvillagers", "entity.guard.no",
                CharacterVoices.SoundKind.NO, CharacterVoices.SoundFamily.GUARD);

        assertKindAndFamily("minecraft", "entity.villager.ambient",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.VILLAGER);
        assertKindAndFamily("minecraft", "entity.generic.hurt",
                CharacterVoices.SoundKind.HURT, CharacterVoices.SoundFamily.GENERIC);
        assertKindAndFamily("minecraft", "entity.generic.death",
                CharacterVoices.SoundKind.DEATH, CharacterVoices.SoundFamily.GENERIC);

        assertKindAndFamily("minecraft", "entity.wandering_trader.yes",
                CharacterVoices.SoundKind.YES, CharacterVoices.SoundFamily.WANDERING_TRADER);
        assertKindAndFamily("minecraft", "entity.pillager.celebrate",
                CharacterVoices.SoundKind.CELEBRATE, CharacterVoices.SoundFamily.PILLAGER);
        assertKindAndFamily("minecraft", "entity.witch.death",
                CharacterVoices.SoundKind.DEATH, CharacterVoices.SoundFamily.WITCH);
        assertKindAndFamily("minecraft", "entity.vindicator.ambient",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.ILLAGER);
        assertKindAndFamily("minecraft", "entity.evoker.celebrate",
                CharacterVoices.SoundKind.CELEBRATE, CharacterVoices.SoundFamily.ILLAGER);
        assertKindAndFamily("minecraft", "entity.illusioner.hurt",
                CharacterVoices.SoundKind.HURT, CharacterVoices.SoundFamily.ILLAGER);
        assertKindAndFamily("minecraft", "entity.squid.ambient",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.SEA_DWELLER);
        assertKindAndFamily("minecraft", "entity.glow_squid.ambient",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.SEA_DWELLER);
        assertKindAndFamily("minecraft", "entity.guardian.hurt",
                CharacterVoices.SoundKind.HURT, CharacterVoices.SoundFamily.SEA_DWELLER);
        assertKindAndFamily("minecraft", "entity.guardian.death",
                CharacterVoices.SoundKind.DEATH, CharacterVoices.SoundFamily.SEA_DWELLER);

        assertNull(CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.player.hurt")));
        assertNull(CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.evoker.cast_spell")));
        assertNull(CharacterVoices.classify(McaMobCompat.location("minecraft", "item.shield.block")));
        assertNull(CharacterVoices.classify(McaMobCompat.location("mca", "villager.male.hurt")));
    }

    @Test
    void classifiesModdedIllagerVoiceEventsAndIgnoresSpellEffects() {
        CharacterVoices.Classification provokerAmbient =
                CharacterVoices.classify(McaMobCompat.location("illagerinvasion", "entity.provoker.ambient"));
        assertNotNull(provokerAmbient);
        assertEquals(CharacterVoices.SoundKind.AMBIENT, provokerAmbient.kind());
        assertEquals(CharacterVoices.SoundFamily.MODDED_ILLAGER, provokerAmbient.family());
        assertEquals("illagerinvasion", provokerAmbient.namespace());
        assertEquals("provoker", provokerAmbient.entityHint());

        CharacterVoices.Classification iceologerIdle =
                CharacterVoices.classify(McaMobCompat.location("friendsandfoes", "entity.iceologer.idle"));
        assertNotNull(iceologerIdle);
        assertEquals(CharacterVoices.SoundKind.AMBIENT, iceologerIdle.kind());

        CharacterVoices.Classification enchanterCelebrate =
                CharacterVoices.classify(McaMobCompat.location("enchantwithmob", "entity.enchanter.celebrate"));
        assertNotNull(enchanterCelebrate);
        assertEquals(CharacterVoices.SoundKind.CELEBRATE, enchanterCelebrate.kind());

        assertNull(CharacterVoices.classify(McaMobCompat.location("enchantwithmob", "entity.enchanter.spell")));
        assertNull(CharacterVoices.classify(McaMobCompat.location("illagerinvasion", "entity.invoker.fangs.attack")));
        assertNull(CharacterVoices.classify(McaMobCompat.location("savage_and_ravage", "item.creeper_spores.throw")));
    }

    @Test
    void enforcesStrictFamilyMatchingAndCategoryMapping() {
        assertEquals(CharacterVoices.VoiceCategory.GUARD_VILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("guardvillagers")));
        assertEquals(CharacterVoices.VoiceCategory.RECRUITS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("recruits")));
        assertEquals(CharacterVoices.VoiceCategory.WORKERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("workers")));
        assertEquals(CharacterVoices.VoiceCategory.WANDERING_TRADERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("wandering_traders")));
        assertEquals(CharacterVoices.VoiceCategory.PILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("pillagers")));
        assertEquals(CharacterVoices.VoiceCategory.WITCHES,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("witches")));
        assertEquals(CharacterVoices.VoiceCategory.ILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("illager_invasion")));
        assertEquals(CharacterVoices.VoiceCategory.ILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("vindicators")));
        assertEquals(CharacterVoices.VoiceCategory.SEA_DWELLERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("sea_dwellers")));

        CharacterVoices.Classification guardHurt =
                CharacterVoices.classify(McaMobCompat.location("guardvillagers", "entity.guard.hurt"));
        assertTrue(CharacterVoices.matches(guardHurt, CharacterVoices.VoiceCategory.GUARD_VILLAGERS,
                McaMobCompat.location("guardvillagers", "guard")));
        assertFalse(CharacterVoices.matches(guardHurt, CharacterVoices.VoiceCategory.RECRUITS,
                McaMobCompat.location("recruits", "recruit")));

        CharacterVoices.Classification genericHurt =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.generic.hurt"));
        assertTrue(CharacterVoices.matches(genericHurt, CharacterVoices.VoiceCategory.RECRUITS,
                McaMobCompat.location("recruits", "recruit")));
        assertTrue(CharacterVoices.matches(genericHurt, CharacterVoices.VoiceCategory.WORKERS,
                McaMobCompat.location("workers", "farmer")));
        assertFalse(CharacterVoices.matches(genericHurt, CharacterVoices.VoiceCategory.GUARD_VILLAGERS,
                McaMobCompat.location("guardvillagers", "guard")));
        assertFalse(CharacterVoices.matches(genericHurt, CharacterVoices.VoiceCategory.PILLAGERS,
                McaMobCompat.location("minecraft", "pillager")));

        CharacterVoices.Classification vindicatorAmbient =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.vindicator.ambient"));
        assertTrue(CharacterVoices.matches(vindicatorAmbient, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("minecraft", "vindicator")));
        assertFalse(CharacterVoices.matches(vindicatorAmbient, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("minecraft", "evoker")));
        assertFalse(CharacterVoices.matches(vindicatorAmbient, CharacterVoices.VoiceCategory.PILLAGERS,
                McaMobCompat.location("minecraft", "pillager")));

        CharacterVoices.Classification moddedSound =
                CharacterVoices.classify(McaMobCompat.location("illagerinvasion", "entity.firecaller.hurt"));
        assertTrue(CharacterVoices.matches(moddedSound, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("illagerinvasion", "firecaller")));
        assertFalse(CharacterVoices.matches(moddedSound, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("savage_and_ravage", "griefer")));

        CharacterVoices.Classification pillagerHurt =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.pillager.hurt"));
        assertTrue(CharacterVoices.matches(pillagerHurt, CharacterVoices.VoiceCategory.PILLAGERS,
                McaMobCompat.location("minecraft", "pillager")));
        assertTrue(CharacterVoices.matches(pillagerHurt, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("illagerinvasion", "marauder")));
        assertFalse(CharacterVoices.matches(pillagerHurt, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("minecraft", "vindicator")));

        CharacterVoices.Classification seaDwellerHurt =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.guardian.hurt"));
        assertTrue(CharacterVoices.matches(seaDwellerHurt, CharacterVoices.VoiceCategory.SEA_DWELLERS,
                McaMobCompat.location("seadwellers", "mermorph")));
        assertFalse(CharacterVoices.matches(seaDwellerHurt, CharacterVoices.VoiceCategory.GUARD_VILLAGERS,
                McaMobCompat.location("guardvillagers", "guard")));

        assertEquals(CharacterVoices.VoiceCategory.IRONS_WIZARDS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("irons_wizards")));
        assertEquals(CharacterVoices.VoiceCategory.ILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("irons_spellbooks")));
        assertEquals(CharacterVoices.VoiceCategory.ILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("irons_artifice")));
        assertEquals(CharacterVoices.VoiceCategory.ILLAGERS,
                CharacterVoices.categoryOfAdapter(McaMobCompat.id("goety")));

        CharacterVoices.Classification villagerAmbient =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.villager.ambient"));
        assertTrue(CharacterVoices.matches(villagerAmbient, CharacterVoices.VoiceCategory.IRONS_WIZARDS,
                McaMobCompat.location("irons_spellbooks", "priest")));
        assertTrue(CharacterVoices.matches(villagerAmbient, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("irons_spellbooks", "archevoker")));
        assertFalse(CharacterVoices.matches(villagerAmbient, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("irons_artifice", "illificer")));

        CharacterVoices.Classification traderYes =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.wandering_trader.yes"));
        assertTrue(CharacterVoices.matches(traderYes, CharacterVoices.VoiceCategory.IRONS_WIZARDS,
                McaMobCompat.location("irons_spellbooks", "pyromancer")));

        assertKindAndFamily("minecraft", "entity.villager.trade",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.VILLAGER);
        assertKindAndFamily("minecraft", "entity.wandering_trader.trade",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.WANDERING_TRADER);
        assertKindAndFamily("minecraft", "entity.piglin.ambient",
                CharacterVoices.SoundKind.AMBIENT, CharacterVoices.SoundFamily.PIGLIN);
        assertKindAndFamily("minecraft", "entity.piglin.hurt",
                CharacterVoices.SoundKind.HURT, CharacterVoices.SoundFamily.PIGLIN);
        assertKindAndFamily("minecraft", "entity.piglin.death",
                CharacterVoices.SoundKind.DEATH, CharacterVoices.SoundFamily.PIGLIN);
        assertKindAndFamily("minecraft", "entity.piglin.admiring_item",
                CharacterVoices.SoundKind.YES, CharacterVoices.SoundFamily.PIGLIN);
        assertKindAndFamily("minecraft", "entity.piglin.jealous",
                CharacterVoices.SoundKind.NO, CharacterVoices.SoundFamily.PIGLIN);
        assertKindAndFamily("minecraft", "entity.piglin_brute.angry",
                CharacterVoices.SoundKind.NO, CharacterVoices.SoundFamily.PIGLIN);
        assertKindAndFamily("irons_spellbooks", "entity.generic.trader.yes",
                CharacterVoices.SoundKind.YES, CharacterVoices.SoundFamily.MODDED_ILLAGER);
        assertKindAndFamily("irons_spellbooks", "entity.generic.trader.no",
                CharacterVoices.SoundKind.NO, CharacterVoices.SoundFamily.MODDED_ILLAGER);
        assertKindAndFamily("irons_spellbooks", "entity.wizard.yes",
                CharacterVoices.SoundKind.YES, CharacterVoices.SoundFamily.MODDED_ILLAGER);
        assertKindAndFamily("irons_spellbooks", "entity.wizard.no",
                CharacterVoices.SoundKind.NO, CharacterVoices.SoundFamily.MODDED_ILLAGER);
        assertNull(CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.piglin.step")));

        CharacterVoices.Classification piglinAmbient =
                CharacterVoices.classify(McaMobCompat.location("minecraft", "entity.piglin.ambient"));
        assertTrue(CharacterVoices.matches(piglinAmbient, CharacterVoices.VoiceCategory.IRONS_WIZARDS,
                McaMobCompat.location("irons_spellbooks", "apothecarist")));
        assertFalse(CharacterVoices.matches(piglinAmbient, CharacterVoices.VoiceCategory.IRONS_WIZARDS,
                McaMobCompat.location("irons_spellbooks", "priest")));
        assertFalse(CharacterVoices.matches(piglinAmbient, CharacterVoices.VoiceCategory.ILLAGERS,
                McaMobCompat.location("irons_spellbooks", "archevoker")));
        assertFalse(CharacterVoices.matches(piglinAmbient, CharacterVoices.VoiceCategory.WANDERING_TRADERS,
                McaMobCompat.location("minecraft", "wandering_trader")));

        assertEquals("minecraft:entity.villager.yes",
                CharacterVoices.vanillaVillagerSoundLocation(CharacterVoices.SoundKind.YES).toString());
        assertEquals("minecraft:entity.villager.no",
                CharacterVoices.vanillaVillagerSoundLocation(CharacterVoices.SoundKind.NO).toString());
        assertEquals("minecraft:entity.villager.hurt",
                CharacterVoices.vanillaVillagerSoundLocation(CharacterVoices.SoundKind.HURT).toString());
    }

    @Test
    void mapsSoundKindAndGenderToMcaSoundIds() {
        assertNull(CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.AMBIENT, false, false));
        assertEquals("mca:villager.male.snore",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.AMBIENT, false, true).toString());
        assertEquals("mca:villager.female.snore",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.AMBIENT, true, true).toString());
        assertEquals("mca:villager.male.hurt",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.HURT, false, false).toString());
        assertEquals("mca:villager.female.hurt",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.HURT, true, false).toString());
        assertEquals("mca:villager.male.scream",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.DEATH, false, false).toString());
        assertEquals("mca:villager.female.scream",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.DEATH, true, false).toString());
        assertEquals("mca:villager.male.yes",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.YES, false, false).toString());
        assertEquals("mca:villager.female.no",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.NO, true, false).toString());
        assertEquals("mca:villager.male.celebrate",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.CELEBRATE, false, false).toString());
        assertEquals("mca:villager.female.celebrate",
                CharacterVoices.mcaSoundLocation(CharacterVoices.SoundKind.CELEBRATE, true, false).toString());
    }

    @Test
    void syntheticRenderViewIdsAreNegativeAndUnique() {
        int first = CharacterRenderViews.nextSyntheticViewId();
        int second = CharacterRenderViews.nextSyntheticViewId();
        assertTrue(first <= -100_001, "Synthetic render view IDs must stay well below zero: " + first);
        assertTrue(second < first, "Subsequent synthetic render view IDs must remain distinct: " + second);
    }

    private static void assertKindAndFamily(String namespace, String path,
                                            CharacterVoices.SoundKind kind, CharacterVoices.SoundFamily family) {
        ResourceLocation id = McaMobCompat.location(namespace, path);
        CharacterVoices.Classification c = CharacterVoices.classify(id);
        assertNotNull(c, "Expected classification for " + id);
        assertEquals(kind, c.kind(), id.toString());
        assertEquals(family, c.family(), id.toString());
    }
}
