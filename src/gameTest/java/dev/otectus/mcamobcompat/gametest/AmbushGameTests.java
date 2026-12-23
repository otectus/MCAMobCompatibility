package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.ambush.AmbushBinding;
import dev.otectus.mcamobcompat.integration.ambush.AmbushContext;
import dev.otectus.mcamobcompat.integration.ambush.AmbushPolicy;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.List;

/**
 * End-to-end GameTests for Create Aeronautics: AMBUSH 1.2.0 on NeoForge 1.21.1 ({@code -PwithAmbush}).
 */
@GameTestHolder(McaMobCompatTests.AMBUSH)
@PrefixGameTestTemplate(false)
public final class AmbushGameTests {

    private AmbushGameTests() {
    }

    @AfterBatch(batch = "ambush")
    public static void afterBatch(ServerLevel level) {
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x == 0 || x == 13 || z == 0 || z == 13) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                }
            }
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "ambush", timeoutTicks = 80)
    public static void ambushCrewSurrenderImmunityCaptiveLockAndInvasionProxyExclusion(GameTestHelper h) throws Exception {
        floor(h);
        h.assertTrue(ModIntegrations.ambush().isActive(), "AMBUSH module must be active");
        h.assertTrue(AmbushBinding.isAvailable(), "AMBUSH binding failed: " + AmbushBinding.problem());
        h.assertTrue(Hooks.armed(Hooks.AMBUSH_INVASION_FILTER),
                "AMBUSH invasion resident proxy-exclusion hook must be armed");

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "AmbushTester",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))), false);

        double prevChance = McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance.get();
        McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance.set(1.0D);
        SurrenderConfig.invalidate();

        Pillager normalPillager = EntityType.PILLAGER.create(level);
        Pillager crewPillager = EntityType.PILLAGER.create(level);
        Pillager captiveActor = EntityType.PILLAGER.create(level);
        h.assertTrue(normalPillager != null && crewPillager != null && captiveActor != null, "Could not spawn test actors");

        // Keep live AI on normalPillager and crewPillager so SurrenderSystem.onFreshSpawn genuinely executes!
        normalPillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 6))));
        normalPillager.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));

        // Apply authoritative AMBUSH 1.2.0 crew tags BEFORE addFreshEntity (exactly as SableShipRuntimeAdapter does).
        crewPillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 6))));
        crewPillager.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
        crewPillager.addTag(AmbushPolicy.TAG_OWNED);
        crewPillager.addTag(AmbushPolicy.TAG_AIRSHIP_CREW);
        crewPillager.addTag(AmbushPolicy.TAG_SHIP_DECK_CREW);
        crewPillager.addTag("ambush_action_berry_test_1");
        crewPillager.addTag("ambush_faction_ambush:illagers");

        // Apply Berry Bomber captive provenance (ambush_non_crew + ambush_captive).
        captiveActor.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 6))));
        captiveActor.addTag(AmbushPolicy.TAG_OWNED);
        captiveActor.addTag(AmbushPolicy.TAG_NON_CREW);
        captiveActor.addTag(AmbushPolicy.TAG_CAPTIVE);
        captiveActor.addTag("ambush_action_berry_test_1");
        captiveActor.setNoAi(true);

        level.addFreshEntity(normalPillager);
        level.addFreshEntity(crewPillager);
        level.addFreshEntity(captiveActor);

        // Create a real standalone MCA villager to test AmbushInvasionState.resident!
        Villager realVillager = ProxyGameTests.mcaVillager(h, new BlockPos(11, 1, 6));
        h.assertTrue(realVillager != null, "Could not spawn real MCA villager");
        realVillager.setNoAi(true);

        h.runAtTickTime(5, () -> {
            try {
                // Ordinary Pillager rolled unarmed surrender on spawn at 100%, while active AMBUSH crew stayed armed & NONE!
                h.assertTrue(SurrenderSystem.isEligible(normalPillager),
                        "Ordinary Pillager must remain surrender-eligible");
                h.assertTrue(SurrenderState.stage(normalPillager) == SurrenderStage.SURRENDERED,
                        "Ordinary Pillager should surrender on spawn at 100% unarmedSpawnChance, got "
                                + SurrenderState.stage(normalPillager));
                h.assertFalse(SurrenderSystem.isEligible(crewPillager),
                        "Active AMBUSH crew must NEVER be surrender-eligible");
                h.assertTrue(SurrenderState.stage(crewPillager) == SurrenderStage.NONE,
                        "Active AMBUSH crew must stay in NONE surrender stage");
                h.assertTrue(crewPillager.getMainHandItem().is(Items.CROSSBOW),
                        "Active AMBUSH crew must keep its crossbow");
                h.assertTrue(AmbushContext.keepsNativeAppearance(crewPillager),
                        "Active AMBUSH crew must keep native appearance by default");
                h.assertFalse(CharacterCommandRouter.command(crewPillager, player, CharacterCommand.FOLLOW).applied(),
                        "Active AMBUSH crew must refuse MCA Follow orders");
                String redeemRefusal = CharacterRedemption.refusal(player, crewPillager, new ItemStack(Items.EMERALD));
                h.assertTrue(redeemRefusal != null && !redeemRefusal.isEmpty(),
                        "Active AMBUSH crew must refuse redemption");

                // Captive is classified CAPTIVE, non-crew, locked from MCA emancipation & identity adoption.
                var capSnap = AmbushContext.snapshot(captiveActor);
                h.assertTrue(capSnap.captive() && !capSnap.realCrew()
                        && capSnap.actorClass() == AmbushPolicy.ActorClass.CAPTIVE,
                        "Captive must classify as non-crew CAPTIVE");
                h.assertTrue(AmbushContext.blocksNewIdentityCreation(captiveActor),
                        "Active captive must not receive premature MCA identity adoption");
                h.assertFalse(AmbushContext.socialAccess(captiveActor, player).allowed(),
                        "Active captive must refuse MCA social emancipation");

                // AmbushInvasionState.resident MUST return false for hidden MCA identity proxies and true for real residents!
                Villager proxy = GuardProxy.createImmediate(level, normalPillager);
                h.assertTrue(proxy != null && GuardProxy.isProxy(proxy), "Could not create proxy for test");
                Class<?> invCls = Class.forName("com.tiyunsol.ambush.AmbushInvasionState");
                Method residentMeth = invCls.getDeclaredMethod("resident", LivingEntity.class);
                residentMeth.setAccessible(true);
                boolean proxyCounts = (Boolean) residentMeth.invoke(null, proxy);
                boolean realCounts = (Boolean) residentMeth.invoke(null, realVillager);
                h.assertFalse(proxyCounts, "Hidden MCA identity proxy MUST be excluded by AmbushInvasionState.resident!");
                h.assertTrue(realCounts, "Real non-proxy villager must still count in AmbushInvasionState.resident");

                // Operator diagnostics command exercises AMBUSH inspection cleanly!
                var dispatcher = level.getServer().getCommands().getDispatcher();
                var src = level.getServer().createCommandSourceStack();
                h.assertTrue(dispatcher.execute("mcamobcompat ambush inspect " + crewPillager.getStringUUID(), src) > 0,
                        "/mcamobcompat ambush inspect <crew> must succeed");

                // Simulate confirmed release: encounter restrictions clear cleanly!
                crewPillager.removeTag(AmbushPolicy.TAG_OWNED);
                crewPillager.removeTag(AmbushPolicy.TAG_AIRSHIP_CREW);
                crewPillager.removeTag(AmbushPolicy.TAG_SHIP_DECK_CREW);
                crewPillager.getPersistentData().putBoolean("ambush_captured", true);
                AmbushContext.clear();
                h.assertFalse(AmbushContext.blocksSurrender(crewPillager),
                        "Confirmed released actor must clear AMBUSH surrender block");

                h.succeed();
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance.set(prevChance);
                SurrenderConfig.invalidate();
                normalPillager.discard();
                crewPillager.discard();
                captiveActor.discard();
                realVillager.discard();
                TestPlayers.leave(player);
            }
        });
    }
}
