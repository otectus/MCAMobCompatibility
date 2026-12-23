package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.destiny.SafeLandingEvaluator;
import dev.otectus.mcamobcompat.destiny.SettlementCatalog;
import dev.otectus.mcamobcompat.destiny.SettlementStartData;
import dev.otectus.mcamobcompat.destiny.SettlementStartRecord;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Core GameTests for safe MCA Destiny settlement starts: Destiny server hook arming,
 * safe-landing hazard rejection (lava, void, suffocation, deep water), and world-scoped
 * transaction record persistence/consumption.
 */
@GameTestHolder(McaMobCompatTests.CORE)
@PrefixGameTestTemplate(false)
public final class SettlementStartsGameTests {

    private SettlementStartsGameTests() {
    }

    @AfterBatch(batch = "settlement_starts")
    public static void afterBatch(ServerLevel level) {
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "settlement_starts", timeoutTicks = 60)
    public static void destinyHookArmedAndSafeLandingRejectsHazards(GameTestHelper h) {
        h.assertTrue(Hooks.armed(Hooks.MCA_DESTINY_SERVER),
                "MCA Destiny server hook must be armed on supported MCA builds");
        h.assertTrue(SettlementCatalog.isModuleEnabled(),
                "Settlement starts module should be enabled by default");

        // Build a 10x10 courtyard with stone floor, a lava pit, a fire hazard, a deep water pit, and a suffocation wall.
        for (int x = 1; x <= 10; x++) {
            for (int z = 1; z <= 10; z++) {
                h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                h.setBlock(new BlockPos(x, 2, z), Blocks.AIR);
                h.setBlock(new BlockPos(x, 3, z), Blocks.AIR);
            }
        }
        h.setBlock(new BlockPos(3, 1, 3), Blocks.LAVA);
        h.setBlock(new BlockPos(5, 2, 3), Blocks.FIRE);
        h.setBlock(new BlockPos(7, 2, 3), Blocks.STONE);
        h.setBlock(new BlockPos(7, 3, 3), Blocks.STONE);
        h.setBlock(new BlockPos(9, 1, 3), Blocks.WATER);

        ServerLevel level = h.getLevel();
        EntityDimensions playerDims = EntityDimensions.fixed(0.6F, 1.8F);

        String safeCourtyard = SafeLandingEvaluator.checkSpot(level, h.absolutePos(new BlockPos(5, 2, 7)),
                playerDims, true, null, null);
        h.assertTrue(safeCourtyard == null, "Open dry stone courtyard must pass safe landing check: " + safeCourtyard);

        String lavaSpot = SafeLandingEvaluator.checkSpot(level, h.absolutePos(new BlockPos(3, 2, 3)),
                playerDims, true, null, null);
        h.assertTrue(lavaSpot != null, "Lava floor must be rejected by safe landing evaluator");

        String fireSpot = SafeLandingEvaluator.checkSpot(level, h.absolutePos(new BlockPos(5, 2, 3)),
                playerDims, true, null, null);
        h.assertTrue(fireSpot != null, "Fire hazard must be rejected by safe landing evaluator");

        String wallSpot = SafeLandingEvaluator.checkSpot(level, h.absolutePos(new BlockPos(7, 2, 3)),
                playerDims, true, null, null);
        h.assertTrue(wallSpot != null, "Solid wall cavity must be rejected by safe landing evaluator");

        String waterSpot = SafeLandingEvaluator.checkSpot(level, h.absolutePos(new BlockPos(9, 2, 3)),
                playerDims, true, null, null);
        h.assertTrue(waterSpot != null, "Water spot must be rejected when requireDryFloor=true");

        // Verify durable world-scoped consumption record prevents duplicate grants.
        SettlementStartData store = SettlementStartData.get(level.getServer());
        UUID fakePlayer = UUID.randomUUID();
        h.assertFalse(store.isConsumed(fakePlayer), "Fresh player must not be marked consumed");
        SettlementStartRecord rec = SettlementStartRecord.initial(
                fakePlayer, UUID.randomUUID(), SettlementCatalog.revision(),
                "valarian_conquest", "4.2.2", "valarian_conquest:burgundian_castle", "Burgundians",
                "team:Neutral", "FREE_START", McaMobCompat.location("minecraft", "overworld"),
                h.absolutePos(new BlockPos(5, 2, 7)), level.getGameTime());
        store.put(rec.compactCompleted(level.getGameTime()));
        h.assertTrue(store.isConsumed(fakePlayer), "Completed start record must mark player consumed");
        store.remove(fakePlayer);

        // Verify a player cannot be sent to a hard-blocked hostile bandit camp, and all 0.4.4 operator commands execute.
        ServerPlayer player = TestPlayers.join(level, "DestinySafe",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 2, 7))), false);
        try {
            var banditRule = SettlementCatalog.findRule(McaMobCompat.location("minecraft", "overworld"),
                    McaMobCompat.location("valarian_conquest", "bandit_camp"));
            h.assertTrue(banditRule.isPresent() && banditRule.get().protectedBlocked(),
                    "Bandit camp must remain hard-blocked in SettlementCatalog");

            var dispatcher = level.getServer().getCommands().getDispatcher();
            var src = level.getServer().createCommandSourceStack().withEntity(player);
            h.assertTrue(dispatcher.execute("mcamobcompat compat status", src) > 0,
                    "/mcamobcompat compat status must succeed");
            h.assertTrue(dispatcher.execute("mcamobcompat starts list", src) > 0,
                    "/mcamobcompat starts list must succeed");
            h.assertTrue(dispatcher.execute("mcamobcompat starts explain valarian_conquest:burgundian_castle", src) > 0,
                    "/mcamobcompat starts explain must succeed");
            h.assertTrue(dispatcher.execute("mcamobcompat starts status @s", src) > 0,
                    "/mcamobcompat starts status must succeed");
            h.assertTrue(dispatcher.execute("mcamobcompat starts reconcile @s", src) > 0,
                    "/mcamobcompat starts reconcile preview must succeed");
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new RuntimeException("Operator command failed", e);
        } finally {
            TestPlayers.leave(player);
        }
        h.succeed();
    }
}
