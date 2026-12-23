package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.surrender.OwnerResolvers;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * S1 real-mod dedicated-server regression test ({@code -PwithSmallShips}): spawns a real
 * {@code smallships:drakkar} (whose {@code Paddleable} interface references client-only
 * {@code ModelPart}) into a live {@link ServerLevel} while a surrendered actor is active.
 */
@GameTestHolder(McaMobCompatTests.SMALL_SHIPS)
@PrefixGameTestTemplate(false)
public final class SmallShipsGameTests {

    private SmallShipsGameTests() {
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 40)
    public static void drakkarJoinWithActiveSurrenderDoesNotCrashDedicatedServer(GameTestHelper helper) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 14; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.WATER);
            }
        }
        ServerLevel level = helper.getLevel();
        Pillager pillager = helper.spawn(EntityType.PILLAGER, 2, 3, 2);
        pillager.tickCount = GuardProxy.CREATE_GRACE_TICKS + 1;
        GuardProxy.create(level, pillager);
        SurrenderSystem.enterSurrendered(level, pillager, null, false);
        if (!SurrenderState.isCalm(pillager)) {
            helper.fail("Expected calm surrendered Pillager");
            return;
        }
        ResourceLocation drakkarId = McaMobCompat.location("smallships", "drakkar");
        EntityType<?> drakkarType = BuiltInRegistries.ENTITY_TYPE.getOptional(drakkarId).orElse(null);
        if (drakkarType == null || !drakkarId.equals(BuiltInRegistries.ENTITY_TYPE.getKey(drakkarType))) {
            helper.fail("smallships:drakkar entity type not registered");
            return;
        }
        Entity drakkar = drakkarType.create(level);
        if (drakkar == null) {
            helper.fail("Could not create smallships:drakkar");
            return;
        }
        BlockPos abs = helper.absolutePos(new BlockPos(7, 2, 7));
        drakkar.moveTo(abs.getX() + 0.5D, abs.getY(), abs.getZ() + 0.5D, 0.0F, 0.0F);
        // Must never throw NoClassDefFoundError (ModelPart) or cancel the ship!
        if (!level.addFreshEntity(drakkar)) {
            helper.fail("smallships:drakkar join was cancelled");
            return;
        }
        if (!OwnerResolvers.resolveDirectOwner(drakkar).isEmpty()) {
            helper.fail("Expected empty owner resolution for smallships:drakkar");
            return;
        }
        helper.succeed();
    }
}
