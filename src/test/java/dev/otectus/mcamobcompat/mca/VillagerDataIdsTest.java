package dev.otectus.mcamobcompat.mca;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillagerDataIdsTest {

    @Test
    void vanillaLayoutIncludesBabyVillagerDataAndMcaParametersButNotMobFlagsOrUnhappy() {
        // Vanilla: Entity=0..7, LivingEntity=8..14, Mob.FLAGS=15, Ageable.BABY=16, AbstractVillager.UNHAPPY=17, Villager.DATA=18
        int maxBase = 18;
        int baby = 16;
        int villagerData = 18;

        assertFalse(VillagerDataIds.isAppearanceDataId(15, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(16, maxBase, baby, villagerData));
        assertFalse(VillagerDataIds.isAppearanceDataId(17, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(18, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(19, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(53, maxBase, baby, villagerData));
    }

    @Test
    void citadelShiftedLayoutExcludesCitadelMobFlagsAndUnhappyCounter() {
        // Citadel-shifted: CITADEL_DATA=15, Mob.FLAGS=16, Ageable.BABY=17, AbstractVillager.UNHAPPY=18, Villager.DATA=19
        int maxBase = 19;
        int baby = 17;
        int villagerData = 19;

        assertFalse(VillagerDataIds.isAppearanceDataId(-1, maxBase, baby, villagerData));
        assertFalse(VillagerDataIds.isAppearanceDataId(0, maxBase, baby, villagerData));
        assertFalse(VillagerDataIds.isAppearanceDataId(15, maxBase, baby, villagerData));
        assertFalse(VillagerDataIds.isAppearanceDataId(16, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(17, maxBase, baby, villagerData));
        assertFalse(VillagerDataIds.isAppearanceDataId(18, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(19, maxBase, baby, villagerData));
        assertTrue(VillagerDataIds.isAppearanceDataId(20, maxBase, baby, villagerData));
    }
}
