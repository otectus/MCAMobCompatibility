package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.character.NativeNameplateMode;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Team;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for B1 (zero render-time health writes), N1 (canonical nameplate precedence &amp; visibility),
 * and P1 (portrait framing alignment and config validation).
 */
class RenderHealthNameplateAndPortraitTest {

    @Test
    void characterRenderHandlerNeverCallsSetHealthOrSavesHealth() throws Exception {
        Path source = Paths.get(System.getProperty("mcamobcompat.projectDir", "."),
                "src", "main", "java", "dev", "otectus", "mcamobcompat", "client", "CharacterRenderHandler.java");
        String code = Files.readString(source, StandardCharsets.UTF_8);
        assertFalse(code.contains("setHealth("),
                "CharacterRenderHandler must NEVER call setHealth() during rendering (triggers Simple Blood false bursts)");
        assertFalse(code.contains("suppressedSavedHealth"),
                "Legacy health-zeroing suppression state must remain completely removed");
        // Cross-loader parity invariants (MM-005): decoy visibility, portrait dismount/visibility,
        // team nameplate formatting, scaledView guard, and portrait nameplate suppression.
        assertTrue(code.contains("if (illusionDecoy)"), "Illusioner decoy visibility guard must be present");
        assertTrue(code.contains("view.stopRiding()"), "Portrait dismount isolation must be present");
        assertTrue(code.contains("PlayerTeam.formatNameForTeam("), "Team formatting on world nameplates must be present");
        assertTrue(code.contains("portraitSuppressedEntity = view"), "Portrait nameplate suppression on view must be present");
        assertTrue(code.contains("guard.setCustomNameVisible(false)"), "Portrait nameplate suppression on actor must be present");
    }

    @Test
    void entityVitalsMirrorNonHealthCopiesMaxHealthAndAbsorptionWithoutSetHealth() throws Exception {
        Path source = Paths.get(System.getProperty("mcamobcompat.projectDir", "."),
                "src", "main", "java", "dev", "otectus", "mcamobcompat", "bridge", "EntityVitalsMirror.java");
        String code = Files.readString(source, StandardCharsets.UTF_8);
        int idx = code.indexOf("public static void mirrorNonHealthVitals(");
        assertTrue(idx > 0, "EntityVitalsMirror#mirrorNonHealthVitals must exist");
        String body = code.substring(idx);
        assertTrue(body.contains("Attributes.MAX_HEALTH"), "mirrorNonHealthVitals must sync MAX_HEALTH on both loaders");
        assertTrue(body.contains("setAbsorptionAmount("), "mirrorNonHealthVitals must sync absorption on both loaders");
        assertFalse(body.contains("setHealth("), "mirrorNonHealthVitals must NEVER mutate DATA_HEALTH_ID");
    }

    @Test
    void undeadVisualBridgeDeterministicAppearanceSeedsClothesAndHairStably() {
        java.util.UUID id = java.util.UUID.fromString("22222222-3333-4444-8555-666666666666");
        String clothesA = UndeadVisualBridge.deterministicClothes(id, true, "farmer", r -> true);
        String clothesB = UndeadVisualBridge.deterministicClothes(id, true, "farmer", r -> true);
        assertEquals(clothesA, clothesB, "Clothes selection must be deterministic per UUID");
        assertTrue(clothesA.startsWith("mca:skins/clothing/normal/female/farmer/"), "Unexpected clothes id: " + clothesA);

        // Falls back cleanly to none/0.png when specific variants do not exist in the resource pack.
        String fallbackClothes = UndeadVisualBridge.deterministicClothes(id, false, "unknown_mod_job", r -> false);
        assertEquals("mca:skins/clothing/normal/male/none/0.png", fallbackClothes);

        String hairA = UndeadVisualBridge.deterministicHair(id, true, r -> true);
        String hairB = UndeadVisualBridge.deterministicHair(id, true, r -> true);
        assertEquals(hairA, hairB, "Hair selection must be deterministic per UUID");
        assertTrue(hairA.startsWith("mca:skins/hair/female/"), "Unexpected hair id: " + hairA);
        assertEquals("mca:skins/hair/male/0.png", UndeadVisualBridge.deterministicHair(id, false, r -> false));
    }

    @Test
    void nameplateCanonicalPrecedenceRespectsVisualOnlyAndCustomRename() {
        // Player custom name always takes precedence over MCA identity name.
        Component renamed = NativeNameplates.resolveCanonicalName(true, Component.literal("Ribbert"), true, "Alden");
        assertNotNull(renamed);
        assertEquals("Ribbert", renamed.getString());

        // Without custom name, social mode uses MCA identity name.
        Component social = NativeNameplates.resolveCanonicalName(false, null, true, "Alden");
        assertNotNull(social);
        assertEquals("Alden", social.getString());

        // Visual-only mode (socialEnabled=false) MUST NOT invent an identity name.
        assertNull(NativeNameplates.resolveCanonicalName(false, null, false, "Alden"));

        // Visual-only mode still respects an explicit player-assigned custom name.
        Component visualRenamed = NativeNameplates.resolveCanonicalName(true, Component.literal("Froggy"), false, "Alden");
        assertNotNull(visualRenamed);
        assertEquals("Froggy", visualRenamed.getString());
    }

    @Test
    void nameplateVisibilityHonorsMcaDistanceHudInvisibilityTeamsAndDuplicatePrevention() {
        assertTrue(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, false, false, false,
                100.0D, false, 20.0F, Team.Visibility.ALWAYS, false));

        // Duplicate prevention: vanilla already rendered -> skip supplemental label.
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, false, false, true,
                100.0D, false, 20.0F, Team.Visibility.ALWAYS, false));

        // HUD hidden / MCA showNameTags off / mode NATIVE_ONLY or OFF / invisible -> skip.
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.NATIVE_ONLY, true, true, true, false, false, false,
                25.0D, false, 20.0F, Team.Visibility.ALWAYS, false));
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, false, true, true, false, false, false,
                25.0D, false, 20.0F, Team.Visibility.ALWAYS, false));
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, false, true, false, false, false,
                25.0D, false, 20.0F, Team.Visibility.ALWAYS, false));
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, true, false, false,
                25.0D, false, 20.0F, Team.Visibility.ALWAYS, false));

        // Beyond MCA nameTagDistance (20 blocks -> 400 sqr) -> skip.
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, false, false, false,
                401.0D, false, 20.0F, Team.Visibility.ALWAYS, false));

        // Team rules.
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, false, false, false,
                25.0D, false, 20.0F, Team.Visibility.NEVER, true));
        assertFalse(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, false, false, false,
                25.0D, false, 20.0F, Team.Visibility.HIDE_FOR_OTHER_TEAMS, false));
        assertTrue(NativeNameplates.shouldRenderSupplementalLabel(
                NativeNameplateMode.FOLLOW_MCA, true, true, true, false, false, false,
                25.0D, false, 20.0F, Team.Visibility.HIDE_FOR_OTHER_TEAMS, true));
    }

    @Test
    void portraitFramingCentersRibbitsChildrenDwarvesAndTallMobsWithoutDoubleScaling() {
        // Native Ribbit (~0.85m tall, eye height ~0.62m) mapped to adult villager eye height (1.62m)
        PortraitFraming.Transform ribbit = PortraitFraming.alignNativeActor(1.62F, 0.62F, 0.85F, null);
        assertTrue(ribbit.scale() > 1.0F && ribbit.scale() <= 1.55F, "Short Ribbit should scale up moderately");
        float mappedRibbitEyeY = ribbit.translateY() + 0.62F * ribbit.scale();
        assertEquals(1.62F, mappedRibbitEyeY, 1.0E-4F, "Ribbit eyes must align to reference portrait eye height");

        // Adult original-model Recruit (~1.95m, eye height 1.62m) -> identity transform
        PortraitFraming.Transform recruit = PortraitFraming.alignNativeActor(1.62F, 1.62F, 1.95F, null);
        assertTrue(recruit.isIdentity());

        // Species-scaled MCA Ribbit view (scaleY = 0.78F) aligns eyes upward once without double-scaling
        PortraitFraming.Transform scaledMca = PortraitFraming.alignScaledMcaView(1.62F, 0.78F, null);
        assertEquals(1.0F, scaledMca.scale(), 1.0E-4F);
        assertEquals(1.62F, scaledMca.translateY() + 1.62F * 0.78F, 1.0E-4F);

        // Config override parser validates finite bounds and warns on invalid entries
        List<String> warnings = new ArrayList<>();
        Map<String, PortraitFraming.SpeciesOverride> parsed = PortraitFraming.parseOverrides(
                List.of("ribbits:ribbit=1.2,0.1", "no_namespace=1.0,0.0", "bad:val=NaN,0.0", "out:range=9.0,0.0"),
                warnings::add);
        assertEquals(1, parsed.size());
        assertEquals(1.2F, parsed.get("ribbits:ribbit").scaleMultiplier(), 1.0E-4F);
        assertEquals(0.1F, parsed.get("ribbits:ribbit").yOffsetBlocks(), 1.0E-4F);
        assertEquals(3, warnings.size());
    }
}
