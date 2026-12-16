package dev.otectus.mcamobcompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies every shipped clothing PNG and MCA clothing definition (7.6 {@code neutral.json} and 7.7
 * {@code roles.json}): valid JSON, matching entries, 64x64 RGBA PNGs, transparent inner head and face
 * opening so MCA's own face shows cleanly, and opaque clothing pixels on the body.
 */
class ClothingResourcesTest {

    private static final Path RESOURCES =
            Paths.get(System.getProperty("mcamobcompat.projectDir", "."), "src", "main", "resources");

    @Test
    void neutralAndRolesJsonAgreeAndEveryOutfitTextureIsValid() throws IOException {
        Path neutralPath = RESOURCES.resolve("clothing76/data/mcamobcompat/skins/clothing/neutral.json");
        Path rolesPath = RESOURCES.resolve("clothing77/data/mcamobcompat/skins/clothing/roles.json");
        assertTrue(Files.isRegularFile(neutralPath));
        assertTrue(Files.isRegularFile(rolesPath));

        Set<String> neutralIds = new HashSet<>();
        try (Reader reader = Files.newBufferedReader(neutralPath, StandardCharsets.UTF_8)) {
            JsonObject neutral = JsonParser.parseReader(reader).getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : neutral.entrySet()) {
                JsonObject obj = entry.getValue().getAsJsonObject();
                assertTrue(obj.get("exclude").getAsBoolean(), entry.getKey() + " must be excluded from random villager pool");
                int count = obj.get("count").getAsInt();
                for (int i = 0; i < count; i++) {
                    neutralIds.add(String.format(entry.getKey(), i));
                }
            }
        }

        Set<String> roleIds = new HashSet<>();
        try (Reader reader = Files.newBufferedReader(rolesPath, StandardCharsets.UTF_8)) {
            JsonArray roles = JsonParser.parseReader(reader).getAsJsonArray();
            for (JsonElement element : roles) {
                JsonObject obj = element.getAsJsonObject();
                assertTrue(obj.get("exclude").getAsBoolean(), obj.get("id") + " must be excluded");
                assertEquals("neutral", obj.get("gender").getAsString());
                roleIds.add(obj.get("id").getAsString());
            }
        }

        assertEquals(220, neutralIds.size(),
                "Expected 55 pools x 4 outfits (17 illager + 12 Sea Dwellers + 1 Vinery + 25 species)");
        for (dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit kind
                : dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit.values()) {
            for (int i = 0; i < dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit.OUTFITS; i++) {
                assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/" + kind.pool() + "/" + i + ".png"),
                        kind + " has no listed outfit " + i);
            }
        }
        for (int i = 0; i < dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit.OUTFITS; i++) {
            assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/wandering_winemaker/" + i + ".png"),
                    "wandering_winemaker has no listed outfit " + i);
        }
        for (dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole role
                : dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole.values()) {
            for (int i = 0; i < dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole.OUTFITS; i++) {
                assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/" + role.outfitPool() + "/" + i + ".png"),
                        role + " has no listed outfit " + i);
            }
        }
        for (dev.otectus.mcamobcompat.integration.ribbits.RibbitRole role
                : dev.otectus.mcamobcompat.integration.ribbits.RibbitRole.values()) {
            for (int i = 0; i < dev.otectus.mcamobcompat.integration.ribbits.RibbitRole.OUTFITS; i++) {
                assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/" + role.clothingPool() + "/" + i + ".png"),
                        role + " has no listed outfit " + i);
            }
        }
        for (int i = 0; i < dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitRole.OUTFITS; i++) {
            assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/guard_ribbit/" + i + ".png"),
                    "guard_ribbit has no listed outfit " + i);
        }
        for (dev.otectus.mcamobcompat.integration.kobolds.KoboldRole role
                : dev.otectus.mcamobcompat.integration.kobolds.KoboldRole.values()) {
            for (int i = 0; i < dev.otectus.mcamobcompat.integration.kobolds.KoboldRole.OUTFITS; i++) {
                assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/" + role.clothingPool() + "/" + i + ".png"),
                        role + " has no listed outfit " + i);
            }
        }
        for (dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole role
                : dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole.values()) {
            for (int i = 0; i < dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole.OUTFITS; i++) {
                assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/" + role.clothingPool() + "/" + i + ".png"),
                        role + " has no listed outfit " + i);
            }
        }
        for (dev.otectus.mcamobcompat.integration.goblins.GoblinRole role
                : dev.otectus.mcamobcompat.integration.goblins.GoblinRole.values()) {
            for (int i = 0; i < dev.otectus.mcamobcompat.integration.goblins.GoblinRole.OUTFITS; i++) {
                assertTrue(neutralIds.contains("mcamobcompat:skins/clothing/" + role.clothingPool() + "/" + i + ".png"),
                        role + " has no listed outfit " + i);
            }
        }
        assertEquals(neutralIds, roleIds, "7.6 neutral.json and 7.7 roles.json must list identical outfit ids");

        for (String id : neutralIds) {
            assertTrue(id.startsWith("mcamobcompat:skins/clothing/"), id);
            String rel = id.substring("mcamobcompat:".length());
            Path png = RESOURCES.resolve("assets/mcamobcompat").resolve(rel);
            assertTrue(Files.isRegularFile(png), "Missing clothing texture: " + png);
            BufferedImage image = ImageIO.read(png.toFile());
            assertNotNull(image, "Unreadable PNG: " + png);
            assertEquals(64, image.getWidth(), png.toString());
            assertEquals(64, image.getHeight(), png.toString());

            // Inner head (0..32, 0..16) must stay transparent so MCA's head/face renders cleanly.
            for (int y = 0; y < 16; y++) {
                for (int x = 0; x < 32; x++) {
                    assertEquals(0, (image.getRGB(x, y) >>> 24) & 0xFF,
                            png + " has non-transparent inner head pixel at (" + x + "," + y + ")");
                }
            }
            // Front face window on hat_outer (41..47, 10..16) must stay transparent so eyes/nose show cleanly
            // while still permitting 1px hood framing on the outer x=40/47 columns (e.g. wandering_trader).
            for (int y = 10; y < 16; y++) {
                for (int x = 41; x < 47; x++) {
                    assertEquals(0, (image.getRGB(x, y) >>> 24) & 0xFF,
                            png + " obscures front face at (" + x + "," + y + ")");
                }
            }
            // Body front (20..28, 20..32) must have opaque clothing pixels.
            int opaqueBody = 0;
            for (int y = 20; y < 32; y++) {
                for (int x = 20; x < 28; x++) {
                    if (((image.getRGB(x, y) >>> 24) & 0xFF) > 0) {
                        opaqueBody++;
                    }
                }
            }
            assertTrue(opaqueBody > 0, png + " has no opaque torso pixels");
        }
    }
}
