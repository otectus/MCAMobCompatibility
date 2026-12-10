package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole;
import dev.otectus.mcamobcompat.integration.goblins.GoblinRole;
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitRole;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldRole;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitRole;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every shipped 0.3.8 species skin overlay, feature atlas, beard sheet, headwear sheet,
 * and emissive overlay is present, 64x64 RGBA, non-empty, and keeps clothed torso areas clear.
 */
class SpeciesAssetsTest {

    private static final Path ASSETS = Paths.get(System.getProperty("mcamobcompat.projectDir", "."),
            "src", "main", "resources", "assets", "mcamobcompat");

    @Test
    void allTwentySixSpeciesTexturesExistAndAreValid64x64Rgba() throws IOException {
        List<String> skinOverlays = new ArrayList<>();
        for (int i = 0; i < RibbitRole.SKIN_VARIATIONS; i++) {
            skinOverlays.add(RibbitRole.skinOverlayTexture(i));
        }
        for (int i = 0; i < GuardRibbitRole.SKIN_VARIATIONS; i++) {
            skinOverlays.add(GuardRibbitRole.skinOverlayTexture(i));
        }
        for (int i = 0; i < KoboldRole.SKIN_VARIATIONS; i++) {
            skinOverlays.add(KoboldRole.skinOverlayTexture(i));
        }
        for (int i = 0; i < DwarfRole.SKIN_VARIATIONS; i++) {
            skinOverlays.add(DwarfRole.skinOverlayTexture(i));
        }
        for (int i = 0; i < GoblinRole.SKIN_VARIATIONS; i++) {
            skinOverlays.add(GoblinRole.skinOverlayTexture(i));
        }
        assertEquals(14, skinOverlays.size());

        List<String> featureAndEmissive = List.of(
                RibbitRole.featureAtlasTexture(),
                GuardRibbitRole.featureAtlasTexture(),
                KoboldRole.featureAtlasTexture(),
                KoboldRole.eyeTexture(false),
                KoboldRole.eyeTexture(true),
                DwarfRole.beardTexture(0),
                DwarfRole.beardTexture(1),
                DwarfRole.beardTexture(2),
                DwarfRole.beardTexture(3),
                DwarfRole.headwearTexture(),
                GoblinRole.featureAtlasTexture(),
                GoblinRole.wandererGlowTexture()
        );
        assertEquals(12, featureAndEmissive.size());

        for (String id : skinOverlays) {
            BufferedImage img = loadValid64(id);
            // Mid/lower torso front (20..28, 22..32) must stay transparent so MCA role clothing renders cleanly.
            for (int y = 22; y < 32; y++) {
                for (int x = 20; x < 28; x++) {
                    assertEquals(0, (img.getRGB(x, y) >>> 24) & 0xFF,
                            id + " occludes clothed torso at (" + x + "," + y + ")");
                }
            }
        }
        for (String id : featureAndEmissive) {
            loadValid64(id);
        }
    }

    private static BufferedImage loadValid64(String resourceId) throws IOException {
        assertTrue(resourceId.startsWith("mcamobcompat:"), resourceId);
        Path file = ASSETS.resolve(resourceId.substring("mcamobcompat:".length()));
        assertTrue(Files.isRegularFile(file), "Missing species texture: " + file);
        BufferedImage img = ImageIO.read(file.toFile());
        assertNotNull(img, "Unreadable PNG: " + file);
        assertEquals(64, img.getWidth(), file.toString());
        assertEquals(64, img.getHeight(), file.toString());
        int opaque = 0;
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                if (((img.getRGB(x, y) >>> 24) & 0xFF) > 0) {
                    opaque++;
                }
            }
        }
        assertTrue(opaque > 0, "Texture has no visible pixels: " + file);
        return img;
    }
}
