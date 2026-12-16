package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.integration.townstead.TownsteadNeedsController;
import dev.otectus.mcamobcompat.integration.townstead.TownsteadNeedsGoal;
import dev.otectus.mcamobcompat.integration.townstead.TownsteadNeedsProfile;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class NeedsLifecycleGameTests {
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 40)
    public static void replacementWithSameUuidRetainsExactlyOneGoal(GameTestHelper helper) {
        Mob original = EntityType.WANDERING_TRADER.create(helper.getLevel());
        Mob replacement = EntityType.WANDERING_TRADER.create(helper.getLevel());
        replacement.setUUID(original.getUUID());
        try {
            TownsteadNeedsController.ensureGoalInstalled(original, TownsteadNeedsProfile.VISITOR_GUEST);
            helper.assertTrue(count(original) == 1, "original missing goal");
            TownsteadNeedsController.ensureGoalInstalled(replacement, TownsteadNeedsProfile.VISITOR_GUEST);
            helper.assertTrue(count(original) == 0, "original retained its goal");
            TownsteadNeedsController.onLeave(original);
            TownsteadNeedsController.ensureGoalInstalled(replacement, TownsteadNeedsProfile.RESIDENT_STANDARD);
            helper.assertTrue(count(replacement) == 1, "late leave dropped or duplicated the replacement goal");
            TownsteadNeedsController.onLeave(replacement);
            helper.assertTrue(count(replacement) == 0, "goal leaked after unload");
            TownsteadNeedsController.ensureGoalInstalled(replacement, TownsteadNeedsProfile.VISITOR_GUEST);
            helper.assertTrue(count(replacement) == 1, "goal missing on re-entry");
        } finally {
            TownsteadNeedsController.onLeave(replacement);
            TownsteadNeedsController.onLeave(original);
        }
        helper.succeed();
    }

    private static long count(Mob actor) {
        return actor.goalSelector.getAvailableGoals().stream()
                .filter(w -> w.getGoal() instanceof TownsteadNeedsGoal).count();
    }
}
