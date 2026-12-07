package dev.otectus.mcamobcompat.integration.seadwellers;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeaDwellerRoleTest {

    private static final String ASSETS_PREFIX = "/assets/mcamobcompat/";

    @Test
    void mapsAllElevenEntityTypesFor1201() {
        assertEquals(11, SeaDwellerRole.ELIGIBLE_ENTITY_PATHS.size());
        assertFalse(SeaDwellerRole.ELIGIBLE_ENTITY_PATHS.contains("random_mermorph"));
        assertFalse(SeaDwellerRole.ELIGIBLE_ENTITY_PATHS.contains("ocean_dragon"));

        Set<SeaDwellerRole> resolved = new HashSet<>();
        for (String path : SeaDwellerRole.ELIGIBLE_ENTITY_PATHS) {
            assertTrue(SeaDwellerRole.isEligibleEntity("seadwellers", path), path);
            SeaDwellerRole role = SeaDwellerRole.of("seadwellers", path, 0);
            assertNotNull(role, path);
            assertEquals(path, role.entityPath120());
            resolved.add(role);
        }
        assertEquals(11, resolved.size());
    }

    @Test
    void mapsAllTwelveVariantsFor1211AndFallsBackCleanly() {
        for (int variant = 1; variant <= 12; variant++) {
            SeaDwellerRole role = SeaDwellerRole.of("seadwellers", "mermorph", variant);
            assertNotNull(role, "Variant " + variant);
            assertEquals(variant, role.variant121());
        }
        assertEquals(SeaDwellerRole.WORKER, SeaDwellerRole.of("seadwellers", "mermorph", 0));
        assertEquals(SeaDwellerRole.WORKER, SeaDwellerRole.of("seadwellers", "mermorph", -1));
        assertEquals(SeaDwellerRole.WORKER, SeaDwellerRole.of("seadwellers", "mermorph", 99));
        assertEquals(SeaDwellerRole.FARMER, SeaDwellerRole.of("seadwellers", "mermorph_farmer", 0));
    }

    @Test
    void excludesNonVillagerMobsAndOceanDragon() {
        for (String excluded : List.of("random_mermorph", "ocean_dragon", "kraken", "siren", "fish", "crab")) {
            assertFalse(SeaDwellerRole.isEligibleEntity("seadwellers", excluded), excluded);
            assertNull(SeaDwellerRole.of("seadwellers", excluded, 1), excluded);
        }
        assertFalse(SeaDwellerRole.isEligibleEntity("minecraft", "squid"));
        assertFalse(SeaDwellerRole.isEligibleEntity("minecraft", "villager"));
        assertFalse(SeaDwellerRole.isEligibleEntity("seadwellers", null));
        assertFalse(SeaDwellerRole.isEligibleEntity(null, "mermorph"));
    }

    @Test
    void currencyRulesMatchLoaderVersionsIncludingPolarDivergence() {
        assertEquals(SeaDwellerRole.CurrencyKind.FISH, SeaDwellerRole.POLAR.currency120());
        assertEquals(SeaDwellerRole.CurrencyKind.NAUTILUS, SeaDwellerRole.POLAR.currency121());

        assertEquals(SeaDwellerRole.CurrencyKind.AQUAMARINE, SeaDwellerRole.BLACKSMITH.currency120());
        assertEquals(SeaDwellerRole.CurrencyKind.AQUAMARINE, SeaDwellerRole.ARCHITECT.currency121());
        assertEquals(SeaDwellerRole.CurrencyKind.NAUTILUS, SeaDwellerRole.COLLECTOR.currency120());
        assertEquals(SeaDwellerRole.CurrencyKind.FISH, SeaDwellerRole.AXOLOTL_FARMER.currency121());
    }

    @Test
    void identifiesSeashellToolsAcrossVersions() {
        assertTrue(SeaDwellerRole.isSeashellItem("seadwellers", "seashell_of_random"));
        assertNull(SeaDwellerRole.seashellTargetEntityPath("seadwellers", "seashell_of_random"));

        assertTrue(SeaDwellerRole.isSeashellItem("seadwellers", "seashell_of_blacksmith"));
        assertEquals("mermorph_blacksmith", SeaDwellerRole.seashellTargetEntityPath("seadwellers", "seashell_of_blacksmith"));

        assertTrue(SeaDwellerRole.isSeashellItem("seadwellers", "seashell_of_worker"));
        assertEquals("mermorph", SeaDwellerRole.seashellTargetEntityPath("seadwellers", "seashell_of_worker"));

        assertFalse(SeaDwellerRole.isSeashellItem("seadwellers", "heart_of_the_sea"));
        assertFalse(SeaDwellerRole.isSeashellItem("minecraft", "seashell_of_worker"));
        assertNull(SeaDwellerRole.seashellTargetEntityPath("minecraft", "seashell_of_worker"));
    }

    @Test
    void deterministicOutfitsAndSkinVariations() {
        UUID id = UUID.fromString("12345678-9abc-4def-8123-456789abcdef");
        String first = SeaDwellerRole.BLACKSMITH.outfit(id);
        assertEquals(first, SeaDwellerRole.BLACKSMITH.outfit(id));
        assertTrue(first.startsWith("mcamobcompat:skins/clothing/sea_blacksmith/"));
        assertTrue(first.endsWith(".png"));

        int variation = SeaDwellerRole.skinVariation(id);
        assertEquals(variation, SeaDwellerRole.skinVariation(id));
        assertTrue(variation >= 0 && variation < SeaDwellerRole.SKIN_VARIATIONS);
        assertEquals(0, SeaDwellerRole.skinVariation(null));
    }

    @Test
    void everySeaDwellerTextureIs64x64AndKeepsFaceClear() throws IOException {
        for (SeaDwellerRole role : SeaDwellerRole.values()) {
            for (int i = 0; i < SeaDwellerRole.OUTFITS; i++) {
                String resource = ASSETS_PREFIX + "skins/clothing/" + role.outfitPool() + "/" + i + ".png";
                BufferedImage img = loadPng(resource);
                assertEquals(64, img.getWidth(), resource);
                assertEquals(64, img.getHeight(), resource);
            }
        }

        for (SeaDwellerRole.Lineage lineage : SeaDwellerRole.Lineage.values()) {
            for (int i = 0; i < SeaDwellerRole.SKIN_VARIATIONS; i++) {
                String resource = ASSETS_PREFIX + lineage.overlayTexture(i).replace("mcamobcompat:", "");
                assertTextureClearOnFace(resource, true);
            }
            String glowResource = ASSETS_PREFIX + lineage.glowTexture().replace("mcamobcompat:", "");
            assertTextureClearOnFace(glowResource, false);
        }
    }

    private static BufferedImage loadPng(String resource) throws IOException {
        try (InputStream stream = SeaDwellerRoleTest.class.getResourceAsStream(resource)) {
            assertNotNull(stream, "Missing classpath resource " + resource);
            BufferedImage img = ImageIO.read(stream);
            assertNotNull(img, "Unreadable PNG " + resource);
            return img;
        }
    }

    private static void assertTextureClearOnFace(String resource, boolean checkNonEmpty) throws IOException {
        BufferedImage img = loadPng(resource);
        assertEquals(64, img.getWidth(), resource);
        assertEquals(64, img.getHeight(), resource);

        for (int y = 9; y < 14; y++) {
            for (int x = 9; x < 15; x++) {
                int alpha = (img.getRGB(x, y) >>> 24) & 0xFF;
                assertEquals(0, alpha, "Inner face pixel (" + x + "," + y + ") must be transparent in " + resource);
            }
        }
        for (int y = 8; y < 16; y++) {
            for (int x = 40; x < 48; x++) {
                int alpha = (img.getRGB(x, y) >>> 24) & 0xFF;
                assertEquals(0, alpha, "Outer hat front pixel (" + x + "," + y + ") must be transparent in " + resource);
            }
        }
        if (checkNonEmpty) {
            int painted = 0;
            for (int y = 0; y < 64; y++) {
                for (int x = 0; x < 64; x++) {
                    if (((img.getRGB(x, y) >>> 24) & 0xFF) > 0) {
                        painted++;
                    }
                }
            }
            assertTrue(painted > 100, "Expected rich aquatic overlay details in " + resource);
        }
    }
}
