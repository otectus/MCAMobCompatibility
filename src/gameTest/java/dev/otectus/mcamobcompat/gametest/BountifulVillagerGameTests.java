package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.bountiful.BountifulVillagerBridge;
import dev.otectus.mcamobcompat.integration.bountiful.BountifulVillagerModule;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

/**
 * End-to-end verification under {@code -PwithBountiful} for Bountiful Villager
 * ({@code bountiful_npc}) on NeoForge 1.21.1.
 */
@GameTestHolder(McaMobCompatTests.BOUNTIFUL)
@PrefixGameTestTemplate(false)
public final class BountifulVillagerGameTests {

    private BountifulVillagerGameTests() {
    }

    @AfterBatch(batch = "bountiful_villager")
    public static void afterBatch(ServerLevel level) {
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x == 0 || z == 0 || x == 13 || z == 13) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                }
            }
        }
    }

    private static Villager findConvertedMcaNear(ServerLevel level, Vec3 pos, Villager... exclude) {
        for (Villager candidate : level.getEntitiesOfClass(Villager.class,
                new AABB(pos.x - 4.0D, pos.y - 2.0D, pos.z - 4.0D,
                        pos.x + 4.0D, pos.y + 3.0D, pos.z + 4.0D))) {
            if (!McaEntities.isMcaVillager(candidate)) {
                continue;
            }
            boolean skipped = false;
            for (Villager ex : exclude) {
                if (candidate == ex) {
                    skipped = true;
                    break;
                }
            }
            if (!skipped) {
                return candidate;
            }
        }
        return null;
    }

    private static int countItem(ServerPlayer player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(item)) {
                total += s.getCount();
            }
        }
        return total;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ItemStack createTestBounty(ServerLevel level) throws Exception {
        Item bountyItem = BuiltInRegistries.ITEM.getOptional(McaMobCompat.location("bountiful", "bounty"))
                .orElseThrow();
        ItemStack stack = new ItemStack(bountyItem);

        Class<?> rarityCls = Class.forName("io.ejekta.bountiful.bounty.BountyRarity");
        Object common = Enum.valueOf((Class<? extends Enum>) rarityCls, "COMMON");

        long now = level.getGameTime();
        Class<?> infoCls = Class.forName("io.ejekta.bountiful.components.BountyInfo");
        Object info = infoCls.getConstructor(rarityCls, long.class, long.class, long.class,
                        List.class, List.class, Double.class)
                .newInstance(common, now, 24000L, now, List.of(100), List.of(100), 1.0D);

        Class<?> jsonObjCls = Class.forName("com.google.gson.JsonObject");
        Class<?> entryCls = Class.forName("io.ejekta.bountiful.components.BountyDataEntry");
        Constructor<?> entryCtor = entryCls.getConstructor(String.class, String.class, rarityCls,
                String.class, int.class, String.class, jsonObjCls);
        Object objective = entryCtor.newInstance(
                "obj_cobble", "minecraft:cobblestone", common, "item", 2, "Cobblestone", null);
        Object reward = entryCtor.newInstance(
                "rew_emerald", "minecraft:emerald", common, "item", 3, "Emerald", null);

        Class<?> bountyStackCls = Class.forName("io.ejekta.bountiful.components.BountyStack");
        Object bountyStack = bountyStackCls.getConstructor(ItemStack.class).newInstance(stack);
        bountyStackCls.getMethod("setInfo", infoCls).invoke(bountyStack, info);
        bountyStackCls.getMethod("setObjs", List.class).invoke(bountyStack, List.of(objective));
        bountyStackCls.getMethod("setRews", List.class).invoke(bountyStack, List.of(reward));
        bountyStackCls.getMethod("setPickedUp", long.class).invoke(bountyStack, now);
        return stack;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "bountiful_villager", timeoutTicks = 100)
    public static void receptionistProfessionGuildBoardConversionAndActionRouting(GameTestHelper h) {
        floor(h);
        h.assertTrue(ModIntegrations.bountifulVillager().isActive(), "Bountiful Villager module must be active");
        h.assertTrue(BountifulVillagerModule.isReceptionistBridgeEnabled(),
                "Receptionist bridge must be enabled");

        VillagerProfession receptionistProf = BuiltInRegistries.VILLAGER_PROFESSION
                .getOptional(BountifulVillagerBridge.RECEPTIONIST_PROFESSION).orElse(null);
        h.assertTrue(receptionistProf != null, "Missing profession bountiful_npc:receptionist");
        PoiType boardPoi = BuiltInRegistries.POINT_OF_INTEREST_TYPE
                .getOptional(McaMobCompat.location("bountiful_npc", "board_poi")).orElse(null);
        h.assertTrue(boardPoi != null && !boardPoi.matchingStates().isEmpty(),
                "Missing POI bountiful_npc:board_poi");
        BlockState boardState = boardPoi.matchingStates().iterator().next();
        BlockPos boardRel = new BlockPos(6, 1, 4);
        h.setBlock(boardRel, boardState);
        BlockPos boardAbs = h.absolutePos(boardRel);

        BlockPos guildBoardRel = new BlockPos(3, 1, 8);
        h.setBlock(guildBoardRel, boardState);
        BlockPos guildBoardAbs = h.absolutePos(guildBoardRel);

        ServerLevel level = h.getLevel();

        EntityType<?> mcaType = BuiltInRegistries.ENTITY_TYPE
                .getOptional(McaMobCompat.location("mca", "female_villager")).orElse(null);
        h.assertTrue(mcaType != null, "Missing mca:female_villager entity type");
        Villager mcaVillager = (Villager) mcaType.create(level);
        h.assertTrue(mcaVillager != null, "Could not instantiate mca:female_villager");
        mcaVillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 4))));
        mcaVillager.setNoAi(true);
        EventHooks.finalizeMobSpawn(mcaVillager, level, level.getCurrentDifficultyAt(mcaVillager.blockPosition()),
                MobSpawnType.SPAWN_EGG, null);
        level.addFreshEntity(mcaVillager);
        UUID mcaUuid = mcaVillager.getUUID();
        mcaVillager.setVillagerData(mcaVillager.getVillagerData().setProfession(receptionistProf));
        mcaVillager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(level.dimension(), boardAbs));

        Villager guildLoaded = EntityType.VILLAGER.create(level);
        h.assertTrue(guildLoaded != null, "Could not instantiate vanilla villager");
        Vec3 loadedPos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 10)));
        guildLoaded.moveTo(loadedPos);
        guildLoaded.setVillagerData(guildLoaded.getVillagerData().setProfession(receptionistProf));
        guildLoaded.addTag("bountiful_npc:board=" + guildBoardAbs.asLong());
        level.addFreshEntity(guildLoaded);

        String unloadedTag = "bountiful_npc:board=" + new BlockPos(20000, 64, 20000).asLong();
        Villager guildUnloaded = EntityType.VILLAGER.create(level);
        h.assertTrue(guildUnloaded != null, "Could not instantiate unloaded guild villager");
        Vec3 unloadedPos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 1, 10)));
        guildUnloaded.moveTo(unloadedPos);
        guildUnloaded.setVillagerData(guildUnloaded.getVillagerData().setProfession(receptionistProf));
        guildUnloaded.addTag(unloadedTag);
        level.addFreshEntity(guildUnloaded);

        h.runAtTickTime(5, () -> {
            ServerPlayer player = TestPlayers.join(level, "BountifulTester",
                    Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 4))), false);
            try {
                h.assertTrue(BountifulVillagerBridge.isReceptionist(mcaVillager),
                        "MCA villager must adopt bountiful_npc:receptionist profession");
                h.assertFalse(GuardProxy.isProxy(mcaVillager),
                        "MCA villager must reuse its own identity rather than becoming a proxy");
                h.assertTrue(GuardProxy.proxyOf(mcaVillager) == null,
                        "MCA villager receptionist must NOT spawn a duplicate hidden proxy");
                h.assertTrue(mcaUuid.equals(mcaVillager.getUUID()), "MCA villager UUID changed");

                Villager convertedLoaded = findConvertedMcaNear(level, loadedPos, mcaVillager);
                h.assertTrue(convertedLoaded != null,
                        "MCA SpawnQueue did not convert guildLoaded vanilla villager into an MCA villager");
                h.assertTrue(BountifulVillagerBridge.isReceptionist(convertedLoaded),
                        "Receptionist profession did not carry across vanilla->MCA conversion");
                h.assertTrue(GlobalPos.of(level.dimension(), guildBoardAbs).equals(
                                convertedLoaded.getBrain().getMemory(MemoryModuleType.JOB_SITE).orElse(null)),
                        "Loaded guild board tag must bind JOB_SITE on converted MCA villager");

                Villager convertedUnloaded = findConvertedMcaNear(level, unloadedPos, mcaVillager, convertedLoaded);
                h.assertTrue(convertedUnloaded != null,
                        "MCA SpawnQueue did not convert guildUnloaded vanilla villager into an MCA villager");
                h.assertTrue(convertedUnloaded.getTags().contains(unloadedTag),
                        "Unloaded guild board tag did not carry across vanilla->MCA conversion");
                h.assertTrue(BountifulVillagerBridge.isReceptionist(convertedUnloaded),
                        "Receptionist profession missing on converted unloaded-board MCA villager");

                // 3. Plain vs sneak click routing + real single bounty submission / item consumption / board access.
                player.getInventory().clearContent();
                player.setItemInHand(InteractionHand.MAIN_HAND, createTestBounty(level));
                player.getInventory().setItem(1, new ItemStack(Items.COBBLESTONE, 5));

                player.setShiftKeyDown(true);
                var sneakClick = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, mcaVillager);
                NeoForge.EVENT_BUS.post(sneakClick);
                h.assertTrue(sneakClick.isCanceled(),
                        "Sneak right-click on MCA receptionist must be routed into MCA social interaction");
                player.setShiftKeyDown(false);
                h.assertTrue(countItem(player, Items.COBBLESTONE) == 5 && countItem(player, Items.EMERALD) == 0,
                        "Sneak click must not consume bounty items or pay rewards");

                Class<?> configCls = Class.forName("com.p1nero.bountiful_npc.config.BountifulNpcConfig");
                Field enableDialogueField = configCls.getField("ENABLE_DIALOGUE");
                ModConfigSpec.BooleanValue enableDialogue =
                        (ModConfigSpec.BooleanValue) enableDialogueField.get(null);
                boolean previousDialogue = enableDialogue.get();

                Class<?> interactionCls = Class.forName("com.p1nero.bountiful_npc.dialog.ReceptionistInteraction");
                Method handleInteraction = interactionCls.getMethod(
                        "handle", Villager.class, ServerPlayer.class, int.class);

                try {
                    enableDialogue.set(true);
                    var dialogueClick = new PlayerInteractEvent.EntityInteract(
                            player, InteractionHand.MAIN_HAND, mcaVillager);
                    NeoForge.EVENT_BUS.post(dialogueClick);
                    h.assertTrue(dialogueClick.isCanceled()
                                    && dialogueClick.getCancellationResult() == InteractionResult.SUCCESS,
                            "Plain click with enable_dialogue=true should open Bountiful NPC dialogue ("
                                    + dialogueClick.getCancellationResult() + ")");
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 5 && countItem(player, Items.EMERALD) == 0,
                            "Opening Bountiful NPC dialogue screen must not prematurely consume items");

                    h.assertTrue(Boolean.TRUE.equals(handleInteraction.invoke(null, mcaVillager, player, 2)),
                            "ReceptionistInteraction action 2 failed to cash in held bounty");
                    h.assertTrue(player.getMainHandItem().isEmpty(),
                            "Bounty scroll must be consumed on turn-in");
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 3,
                            "Expected 5 -> 3 cobblestone after single turn-in, got "
                                    + countItem(player, Items.COBBLESTONE));
                    h.assertTrue(countItem(player, Items.EMERALD) == 3,
                            "Expected 3 emeralds rewarded on single turn-in, got "
                                    + countItem(player, Items.EMERALD));
                    h.assertFalse(Boolean.TRUE.equals(handleInteraction.invoke(null, mcaVillager, player, 2)),
                            "Duplicate turn-in check must return false and not consume/pay twice");
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 3 && countItem(player, Items.EMERALD) == 3,
                            "Duplicate turn-in check changed player item counts");

                    player.closeContainer();
                    h.assertTrue(Boolean.TRUE.equals(handleInteraction.invoke(null, mcaVillager, player, 1)),
                            "ReceptionistInteraction action 1 failed to open Bounty Board");
                    h.assertTrue(player.containerMenu != player.inventoryMenu,
                            "Action 1 failed to open Bounty Board container menu");
                    player.closeContainer();

                    // Also exercise enable_dialogue=false direct plain-click path.
                    enableDialogue.set(false);
                    player.setItemInHand(InteractionHand.MAIN_HAND, createTestBounty(level));
                    var directTurnIn = new PlayerInteractEvent.EntityInteract(
                            player, InteractionHand.MAIN_HAND, mcaVillager);
                    NeoForge.EVENT_BUS.post(directTurnIn);
                    h.assertTrue(directTurnIn.isCanceled()
                                    && directTurnIn.getCancellationResult() == InteractionResult.CONSUME,
                            "Plain click with enable_dialogue=false and held bounty must cash in: "
                                    + directTurnIn.getCancellationResult());
                    h.assertTrue(player.getMainHandItem().isEmpty()
                                    && countItem(player, Items.COBBLESTONE) == 1
                                    && countItem(player, Items.EMERALD) == 6,
                            "Direct plain click turn-in item counts wrong (cobble="
                                    + countItem(player, Items.COBBLESTONE) + ", emerald="
                                    + countItem(player, Items.EMERALD) + ")");

                    var openBoardPlain = new PlayerInteractEvent.EntityInteract(
                            player, InteractionHand.MAIN_HAND, mcaVillager);
                    NeoForge.EVENT_BUS.post(openBoardPlain);
                    h.assertTrue(openBoardPlain.isCanceled()
                                    && openBoardPlain.getCancellationResult() == InteractionResult.CONSUME,
                            "Plain click without bounty failed to open board: "
                                    + openBoardPlain.getCancellationResult());
                    h.assertTrue(player.containerMenu != player.inventoryMenu,
                            "Direct plain click failed to open Bounty Board menu");
                    player.closeContainer();
                } finally {
                    enableDialogue.set(previousDialogue);
                }

                // 4. Losing the receptionist profession removes role-specific actions & interception.
                mcaVillager.setVillagerData(mcaVillager.getVillagerData().setProfession(VillagerProfession.NONE));
                h.assertFalse(BountifulVillagerBridge.isReceptionist(mcaVillager),
                        "MCA villager must lose receptionist role once profession returns to NONE");
                h.assertFalse(Boolean.TRUE.equals(handleInteraction.invoke(null, mcaVillager, player, 1)),
                        "Losing receptionist profession must remove ReceptionistInteraction board access");
                h.assertTrue(player.containerMenu == player.inventoryMenu,
                        "Non-receptionist villager must not open a Bounty Board container");

                player.setShiftKeyDown(true);
                var plainVillagerSneak = new PlayerInteractEvent.EntityInteract(
                        player, InteractionHand.MAIN_HAND, mcaVillager);
                NeoForge.EVENT_BUS.post(plainVillagerSneak);
                h.assertFalse(plainVillagerSneak.isCanceled(),
                        "Non-receptionist MCA villager must not trigger BountifulVillagerHandler interception");

                mcaVillager.discard();
                convertedLoaded.discard();
                convertedUnloaded.discard();
                h.succeed();
            } catch (Exception e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                McaMobCompat.LOGGER.error("Bountiful GameTest failure", cause);
                h.fail("Unexpected Bountiful GameTest exception: " + cause);
            } finally {
                TestPlayers.leave(player);
            }
        });
    }
}
