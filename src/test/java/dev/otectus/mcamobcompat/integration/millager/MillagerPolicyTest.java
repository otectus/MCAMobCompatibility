package dev.otectus.mcamobcompat.integration.millager;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.client.CharacterVoices;
import dev.otectus.mcamobcompat.util.ModIds;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exhaustive unit tests for M1 (Millager: Village Defenders, {@code millager}):
 * verifies all 13 registered entity types (8 eligible soldiers, 1 excluded construct {@code bee_golem},
 * 4 excluded projectiles), include/exclude filter precedence, malformed allowlist fail-closed
 * behavior, and preservation of Millager custom mechanical/horn/construct sound effects.
 */
final class MillagerPolicyTest {

    @Test
    void coversAll13RegisteredEntityTypes() {
        assertEquals(8, MillagerRole.SOLDIER_PATHS.size());
        assertEquals(1, MillagerRole.CONSTRUCT_PATHS.size());
        assertEquals(4, MillagerRole.PROJECTILE_PATHS.size());

        for (String soldier : Set.of("archer", "breacher", "lancer", "doctor",
                "mauler", "rioter", "swordmaster", "scouter")) {
            assertEquals(MillagerRole.Kind.DEFENDER_SOLDIER,
                    MillagerRole.classify(ModIds.MILLAGER, soldier), soldier);
            assertTrue(MillagerRole.isEligibleSoldier(ModIds.MILLAGER, soldier));
        }

        assertEquals(MillagerRole.Kind.EXCLUDED_CONSTRUCT,
                MillagerRole.classify(ModIds.MILLAGER, "bee_golem"));
        assertFalse(MillagerRole.isEligibleSoldier(ModIds.MILLAGER, "bee_golem"));

        for (String proj : Set.of("explosive_arrow", "molotov_cocktail",
                "molotov_cocktail_plus", "tnt_projectile")) {
            assertEquals(MillagerRole.Kind.EXCLUDED_PROJECTILE,
                    MillagerRole.classify(ModIds.MILLAGER, proj), proj);
            assertFalse(MillagerRole.isEligibleSoldier(ModIds.MILLAGER, proj));
        }
    }

    @Test
    void filterNeverAdmitsConstructsOrProjectilesAndHonorsExclusions() {
        MillagerRole.FilterSnapshot defaultFilter = MillagerRole.compileFilter(List.of(), List.of());
        assertTrue(defaultFilter.permits(ModIds.MILLAGER, "lancer"));
        assertTrue(defaultFilter.permits(ModIds.MILLAGER, "doctor"));
        assertFalse(defaultFilter.permits(ModIds.MILLAGER, "bee_golem"));
        assertFalse(defaultFilter.permits(ModIds.MILLAGER, "explosive_arrow"));
        assertFalse(defaultFilter.permits("minecraft", "pillager"));

        // Constructs and projectiles stay excluded even if named in includeTypes
        MillagerRole.FilterSnapshot tryConstruct = MillagerRole.compileFilter(
                List.of("millager:bee_golem", "archer"), List.of());
        assertFalse(tryConstruct.permits(ModIds.MILLAGER, "bee_golem"));
        assertTrue(tryConstruct.permits(ModIds.MILLAGER, "archer"));
        assertFalse(tryConstruct.permits(ModIds.MILLAGER, "lancer"));

        // Exclude always wins over include
        MillagerRole.FilterSnapshot conflict = MillagerRole.compileFilter(
                List.of("archer", "doctor"), List.of("millager:doctor"));
        assertTrue(conflict.permits(ModIds.MILLAGER, "archer"));
        assertFalse(conflict.permits(ModIds.MILLAGER, "doctor"));

        // Malformed non-empty allowlist fails closed
        MillagerRole.FilterSnapshot malformed = MillagerRole.compileFilter(
                List.of("wrong_mod:archer"), List.of());
        assertFalse(malformed.warnings().isEmpty());
        assertFalse(malformed.permits(ModIds.MILLAGER, "archer"));
    }

    @Test
    void millagerMechanicalSoundsStayNativeWhileVillagerVocalsRouteToMillager() {
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.MILLAGER, "reinforce_horn")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.MILLAGER, "entity.breacher.shield_bash")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.MILLAGER, "entity.bee_golem.hurt")));
        assertNull(CharacterVoices.classify(McaMobCompat.location(ModIds.MILLAGER, "entity.archer.crafting_arrow")));

        CharacterVoices.Classification villagerHurt = CharacterVoices.classify(
                McaMobCompat.location("minecraft", "entity.villager.hurt"));
        assertTrue(CharacterVoices.matches(villagerHurt, CharacterVoices.VoiceCategory.MILLAGER,
                McaMobCompat.location(ModIds.MILLAGER, "swordmaster")));
    }
}
