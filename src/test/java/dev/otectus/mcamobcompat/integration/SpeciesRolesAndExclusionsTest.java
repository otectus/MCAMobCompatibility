package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole;
import dev.otectus.mcamobcompat.integration.goblins.GoblinRole;
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitRole;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldRole;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitRole;
import dev.otectus.mcamobcompat.util.ModIds;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins pure entity allowlists, exclusions, variant decoders, deterministic asset mapping, and
 * adapter selection priority across all five 0.3.8 integrations without needing Minecraft running.
 */
class SpeciesRolesAndExclusionsTest {

    @Test
    void ribbitRolesAndGuardRibbitPriorityAreDeterministic() throws IOException {
        assertTrue(RibbitRole.isEligibleEntity(ModIds.RIBBITS, "ribbit"));
        assertFalse(RibbitRole.isEligibleEntity(ModIds.GUARD_RIBBITS, "guard_ribbit"));
        assertTrue(GuardRibbitRole.isEligibleEntity(ModIds.GUARD_RIBBITS, "guard_ribbit"));

        assertEquals(RibbitRole.MERCHANT, RibbitRole.ofProfession("ribbits:merchant"));
        assertEquals(RibbitRole.FISHERMAN, RibbitRole.ofProfession("FISHERMAN"));
        assertEquals(RibbitRole.GARDENER, RibbitRole.ofProfession("ribbits:gardener"));
        assertEquals(RibbitRole.SORCERER, RibbitRole.ofProfession("ribbits:sorcerer"));
        assertEquals(RibbitRole.NITWIT, RibbitRole.ofProfession(""));
        assertEquals(RibbitRole.NITWIT, RibbitRole.ofProfession("ribbits:unknown"));

        assertTrue(RibbitRole.MERCHANT.tradesNatively());
        assertTrue(RibbitRole.FISHERMAN.tradesNatively());
        assertFalse(RibbitRole.GARDENER.tradesNatively());
        assertFalse(RibbitRole.SORCERER.tradesNatively());
        assertFalse(RibbitRole.NITWIT.tradesNatively());

        Path adaptersPath = Paths.get(System.getProperty("mcamobcompat.projectDir", "."),
                "src", "main", "java", "dev", "otectus", "mcamobcompat", "character", "NativeCharacterAdapters.java");
        String src = Files.readString(adaptersPath, StandardCharsets.UTF_8);
        int guardRibbitIndex = src.indexOf("order.add(GuardRibbitsAdapter.INSTANCE);");
        int ribbitIndex = src.indexOf("order.add(RibbitsAdapter.INSTANCE);");
        int guardVillagerIndex = src.indexOf("order.add(GuardVillagersAdapter.INSTANCE);");
        assertTrue(guardRibbitIndex >= 0 && ribbitIndex > guardRibbitIndex && guardVillagerIndex > ribbitIndex,
                "Expected GuardRibbitsAdapter -> RibbitsAdapter -> GuardVillagersAdapter order");

        UUID sample = UUID.fromString("12345678-1234-5678-9abc-def012345678");
        assertEquals(RibbitRole.SORCERER.outfit(sample), RibbitRole.SORCERER.outfit(sample));
        assertEquals(GuardRibbitRole.outfit(sample), GuardRibbitRole.outfit(sample));
        assertEquals(GuardRibbitRole.skinOverlayTexture(GuardRibbitRole.skinVariation(sample)),
                GuardRibbitRole.skinOverlayTexture(GuardRibbitRole.skinVariation(sample)));
    }

    @Test
    void koboldAllowlistExclusionsAndDynamicPrecedenceMatch() {
        for (String eligible : KoboldRole.ELIGIBLE_ENTITY_PATHS) {
            assertTrue(KoboldRole.isEligibleEntity(ModIds.KOBOLDS, eligible), eligible);
        }
        for (String excluded : KoboldRole.EXCLUDED_ENTITY_PATHS) {
            assertFalse(KoboldRole.isEligibleEntity(ModIds.KOBOLDS, excluded), excluded);
            assertNull(KoboldRole.of(excluded, true, true, true));
        }

        // Unified 1.21.1 traits resolve with enchanter > engineer > warrior > base precedence
        assertEquals(KoboldRole.ENCHANTER, KoboldRole.of("kobold", true, true, true));
        assertEquals(KoboldRole.ENGINEER, KoboldRole.of("kobold", false, true, true));
        assertEquals(KoboldRole.WARRIOR, KoboldRole.of("kobold", false, false, true));
        assertEquals(KoboldRole.BASE, KoboldRole.of("kobold", false, false, false));
        // Distinct 1.20.1 entity paths keep their specific role even if trait flags are false
        assertEquals(KoboldRole.CAPTAIN, KoboldRole.of("kobold_captain", false, false, false));
        assertEquals(KoboldRole.PIRATE, KoboldRole.of("kobold_pirate", false, false, false));
        assertEquals(KoboldRole.RASCAL, KoboldRole.of("kobold_rascal", false, false, false));

        assertTrue(KoboldRole.eyeTexture(true).endsWith("kobold_eyes_diamond.png"));
        assertTrue(KoboldRole.eyeTexture(false).endsWith("kobold_eyes_amber.png"));
    }

    @Test
    void dwarfAllowlistExclusionsAndVariantDecodingMatch() {
        assertEquals(6, DwarfRole.ELIGIBLE_ENTITY_PATHS.size());
        assertEquals(13, DwarfRole.EXCLUDED_ENTITY_PATHS.size());
        for (String eligible : DwarfRole.ELIGIBLE_ENTITY_PATHS) {
            assertTrue(DwarfRole.isEligibleEntity(ModIds.DWARFS_TYRANNY, eligible));
            assertNotNull(DwarfRole.of(ModIds.DWARFS_TYRANNY, eligible));
        }
        for (String excluded : DwarfRole.EXCLUDED_ENTITY_PATHS) {
            assertFalse(DwarfRole.isEligibleEntity(ModIds.DWARFS_TYRANNY, excluded), excluded);
            assertNull(DwarfRole.of(ModIds.DWARFS_TYRANNY, excluded));
        }

        // Non-King 0..15 variant decoding: beard = mod 4, style = variant / 4
        assertEquals(0, DwarfRole.VILLAGER.beardColorIndex(0));
        assertEquals(3, DwarfRole.VILLAGER.beardColorIndex(7));
        assertEquals(1, DwarfRole.VILLAGER.outfitStyleIndex(7, UUID.randomUUID()));
        assertEquals(3, DwarfRole.BLACKSMITH.outfitStyleIndex(15, UUID.randomUUID()));

        // King 1..4 1-based beard decoding & deterministic UUID style
        assertEquals(0, DwarfRole.KING.beardColorIndex(1));
        assertEquals(3, DwarfRole.KING.beardColorIndex(4));
        UUID kingId = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
        assertEquals(DwarfRole.KING.outfit(1, kingId), DwarfRole.KING.outfit(4, kingId));
        assertTrue(DwarfRole.beardTexture(2).endsWith("dwarf_beard_red.png"));
    }

    @Test
    void goblinAllowlistExclusionsAndMiniGobelinSkinsMatch() {
        assertEquals(6, GoblinRole.ELIGIBLE_ENTITY_PATHS.size());
        assertEquals(21, GoblinRole.EXCLUDED_ENTITY_PATHS.size());
        for (String eligible : GoblinRole.ELIGIBLE_ENTITY_PATHS) {
            assertTrue(GoblinRole.isEligibleEntity(ModIds.GOBLINS_TYRANNY, eligible));
            assertNotNull(GoblinRole.of(ModIds.GOBLINS_TYRANNY, eligible));
        }
        for (String excluded : GoblinRole.EXCLUDED_ENTITY_PATHS) {
            assertFalse(GoblinRole.isEligibleEntity(ModIds.GOBLINS_TYRANNY, excluded), excluded);
            assertNull(GoblinRole.of(ModIds.GOBLINS_TYRANNY, excluded));
        }

        UUID any = UUID.randomUUID();
        assertEquals(0, GoblinRole.skinVariation("mini_gobelin", any));
        assertEquals(1, GoblinRole.skinVariation("mini_gobelin_2", any));
        assertEquals(2, GoblinRole.skinVariation("mini_gobelin_3", any));
        assertEquals("mcamobcompat:textures/entity/goblins/goblin_wanderer_glow.png",
                GoblinRole.wandererGlowTexture());
    }
}
