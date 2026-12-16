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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * End-to-end verification under {@code -PwithBountiful} (and {@code -PwithP1neroDialog}) for
 * Bountiful Villager ({@code bountiful_npc}) on Forge 1.20.1.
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
    private static ItemStack createTestBounty(ServerLevel level, BlockPos boardPos) throws Exception {
        Item bountyItem = BuiltInRegistries.ITEM.getOptional(McaMobCompat.location("bountiful", "bounty"))
                .orElseThrow();
        ItemStack stack = new ItemStack(bountyItem);

        Class<?> rarityCls = Class.forName("io.ejekta.bountiful.bounty.BountyRarity");
        Object common = Enum.valueOf((Class<? extends Enum>) rarityCls, "COMMON");

        Class<?> infoCls = Class.forName("io.ejekta.bountiful.bounty.BountyInfo");
        Object info = infoCls.getConstructor(rarityCls, long.class, long.class)
                .newInstance(common, level.getGameTime(), 24000L);
        Object infoCompanion = infoCls.getField("Companion").get(null);
        Method infoSet = null;
        for (Method m : infoCompanion.getClass().getMethods()) {
            if ("set".equals(m.getName()) && m.getParameterCount() == 2) {
                infoSet = m;
                break;
            }
        }
        infoSet.invoke(infoCompanion, stack, info);

        Class<?> jsonObjCls = Class.forName("kotlinx.serialization.json.JsonObject");
        Object emptyJson = jsonObjCls.getConstructor(Map.class).newInstance(Map.of());

        Class<?> entryCls = Class.forName("io.ejekta.bountiful.bounty.BountyDataEntry");
        Object entryCompanion = entryCls.getField("Companion").get(null);
        Method entryOf = entryCompanion.getClass().getMethod("of",
                String.class, ServerLevel.class, BlockPos.class, ResourceLocation.class, String.class,
                int.class, double.class, CompoundTag.class, String.class, ResourceLocation.class,
                boolean.class, rarityCls, jsonObjCls, jsonObjCls);

        Object objective = entryOf.invoke(entryCompanion,
                "obj_cobble", level, boardPos, McaMobCompat.location("minecraft", "item"),
                "minecraft:cobblestone", 2, 1.0D, null, "Cobblestone", null, false, common, emptyJson, null);
        Object reward = entryOf.invoke(entryCompanion,
                "rew_emerald", level, boardPos, McaMobCompat.location("minecraft", "item"),
                "minecraft:emerald", 3, 1.0D, null, "Emerald", null, false, common, emptyJson, null);

        Class<?> dataCls = Class.forName("io.ejekta.bountiful.bounty.BountyData");
        Object data = dataCls.getConstructor().newInstance();
        ((List<Object>) dataCls.getMethod("getObjectives").invoke(data)).add(objective);
        ((List<Object>) dataCls.getMethod("getRewards").invoke(data)).add(reward);
        Object dataCompanion = dataCls.getField("Companion").get(null);
        Method dataSet = null;
        for (Method m : dataCompanion.getClass().getMethods()) {
            if ("set".equals(m.getName()) && m.getParameterCount() == 2) {
                dataSet = m;
                break;
            }
        }
        dataSet.invoke(dataCompanion, stack, data);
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

        // 1. Existing MCA villager taking receptionist profession keeps its own single identity (no second proxy).
        EntityType<?> mcaType = BuiltInRegistries.ENTITY_TYPE
                .getOptional(McaMobCompat.location("mca", "female_villager")).orElse(null);
        h.assertTrue(mcaType != null, "Missing mca:female_villager entity type");
        Villager mcaVillager = (Villager) mcaType.create(level);
        h.assertTrue(mcaVillager != null, "Could not instantiate mca:female_villager");
        mcaVillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 4))));
        mcaVillager.setNoAi(true);
        ForgeEventFactory.onFinalizeSpawn(mcaVillager, level, level.getCurrentDifficultyAt(mcaVillager.blockPosition()),
                MobSpawnType.SPAWN_EGG, null, null);
        level.addFreshEntity(mcaVillager);
        UUID mcaUuid = mcaVillager.getUUID();
        mcaVillager.setVillagerData(mcaVillager.getVillagerData().setProfession(receptionistProf));
        mcaVillager.getBrain().setMemory(MemoryModuleType.JOB_SITE, GlobalPos.of(level.dimension(), boardAbs));

        // 2a. Loaded guild board tag queued through MCA's SpawnQueue binds JOB_SITE onto converted MCA villager.
        Villager guildLoaded = EntityType.VILLAGER.create(level);
        h.assertTrue(guildLoaded != null, "Could not instantiate vanilla villager");
        Vec3 loadedPos = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 10)));
        guildLoaded.moveTo(loadedPos);
        guildLoaded.setVillagerData(guildLoaded.getVillagerData().setProfession(receptionistProf));
        guildLoaded.addTag("bountiful_npc:board=" + guildBoardAbs.asLong());
        level.addFreshEntity(guildLoaded);

        // 2b. Unloaded guild board tag stays on converted MCA villager until target chunk loads.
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
                        "Receptionist profession did not carry across vanilla->MCA conversion (prof="
                                + BuiltInRegistries.VILLAGER_PROFESSION.getKey(
                                        convertedLoaded.getVillagerData().getProfession())
                                + ", tags=" + convertedLoaded.getTags()
                                + ", vanillaAlive=" + guildLoaded.isAlive()
                                + ", jobSite=" + convertedLoaded.getBrain().getMemory(MemoryModuleType.JOB_SITE) + ")");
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
                ItemStack bountyStack = createTestBounty(level, boardAbs);
                player.setItemInHand(InteractionHand.MAIN_HAND, bountyStack);
                player.getInventory().setItem(1, new ItemStack(Items.COBBLESTONE, 5));

                player.setShiftKeyDown(true);
                var sneakClick = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, mcaVillager);
                MinecraftForge.EVENT_BUS.post(sneakClick);
                h.assertTrue(sneakClick.isCanceled(),
                        "Sneak right-click on MCA receptionist must route to MCA social interaction");
                player.setShiftKeyDown(false);
                h.assertTrue(countItem(player, Items.COBBLESTONE) == 5 && countItem(player, Items.EMERALD) == 0,
                        "Sneak click must not consume bounty items or deliver bounty rewards (cobble="
                                + countItem(player, Items.COBBLESTONE) + ", emerald="
                                + countItem(player, Items.EMERALD) + ")");

                if (ModList.get().isLoaded("p1nero_dl")) {
                    BountifulVillagerBridge.registerMcaDialogueExtensionsIfNeeded();
                    Class<?> dialogueLib = Class.forName("com.p1nero.dialog_lib.DialogueLib");
                    Field mapField = dialogueLib.getField("ENTITY_EXTENSIONS_MAP");
                    @SuppressWarnings("unchecked")
                    Map<EntityType<?>, List<Object>> extMap = (Map<EntityType<?>, List<Object>>) mapField.get(null);
                    List<Object> aliases = extMap.get(mcaType);
                    h.assertTrue(aliases != null && !aliases.isEmpty(),
                            "P1nero DialogueLib ENTITY_EXTENSIONS_MAP missing MCA female_villager receptionist alias");
                    Object alias = aliases.get(0);
                    Method getModId = alias.getClass().getMethod("getModId");
                    Method canInteract = alias.getClass().getMethod("canInteractWith", Player.class, Entity.class);
                    h.assertTrue("bountiful_npc".equals(getModId.invoke(alias)),
                            "Proxy dialogue extension must report modId bountiful_npc, got " + getModId.invoke(alias));
                    player.setShiftKeyDown(false);
                    h.assertTrue(Boolean.TRUE.equals(canInteract.invoke(alias, player, mcaVillager)),
                            "Standing plain click should allow P1nero Receptionist dialogue on MCA receptionist");
                    player.setShiftKeyDown(true);
                    h.assertFalse(Boolean.TRUE.equals(canInteract.invoke(alias, player, mcaVillager)),
                            "Sneak click must yield to MCA social instead of P1nero dialogue");
                    player.setShiftKeyDown(false);

                    Class<?> extClass = Class.forName("com.p1nero.bountiful_npc.dialog.ReceptionistDialogExtension");
                    Object realExt = extClass.getConstructor().newInstance();
                    Method handleNpc = extClass.getMethod(
                            "handleNpcInteraction", Villager.class, ServerPlayer.class, int.class);
                    handleNpc.invoke(realExt, mcaVillager, player, 2);
                    h.assertTrue(player.getMainHandItem().isEmpty(),
                            "Bounty scroll must be consumed on turn-in");
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 3,
                            "Expected 5 -> 3 cobblestone after single turn-in, got "
                                    + countItem(player, Items.COBBLESTONE));
                    h.assertTrue(countItem(player, Items.EMERALD) == 3,
                            "Expected 3 emeralds rewarded on single turn-in, got "
                                    + countItem(player, Items.EMERALD));
                    handleNpc.invoke(realExt, mcaVillager, player, 2);
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 3 && countItem(player, Items.EMERALD) == 3,
                            "Duplicate turn-in check must not consume extra items or pay twice");

                    player.closeContainer();
                    handleNpc.invoke(realExt, mcaVillager, player, 1);
                    h.assertTrue(player.containerMenu != player.inventoryMenu,
                            "P1nero action 1 failed to open Bounty Board container menu");
                    player.closeContainer();
                } else {
                    var bountyTurnIn = new PlayerInteractEvent.EntityInteract(
                            player, InteractionHand.MAIN_HAND, mcaVillager);
                    MinecraftForge.EVENT_BUS.post(bountyTurnIn);
                    h.assertTrue(bountyTurnIn.isCanceled()
                                    && bountyTurnIn.getCancellationResult() == InteractionResult.CONSUME,
                            "Plain right-click with completed bounty must consume & cash in: "
                                    + bountyTurnIn.getCancellationResult());
                    h.assertTrue(player.getMainHandItem().isEmpty(),
                            "Bounty scroll must be consumed on turn-in");
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 3,
                            "Expected 5 -> 3 cobblestone after single turn-in, got "
                                    + countItem(player, Items.COBBLESTONE));
                    h.assertTrue(countItem(player, Items.EMERALD) == 3,
                            "Expected 3 emeralds rewarded on single turn-in, got "
                                    + countItem(player, Items.EMERALD));

                    player.closeContainer();
                    var openBoard = new PlayerInteractEvent.EntityInteract(
                            player, InteractionHand.MAIN_HAND, mcaVillager);
                    MinecraftForge.EVENT_BUS.post(openBoard);
                    h.assertTrue(openBoard.isCanceled(), "Plain click without bounty failed to open board");
                    h.assertTrue(player.containerMenu != player.inventoryMenu,
                            "Plain click on MCA receptionist must open Bounty Board container menu");
                    h.assertTrue(countItem(player, Items.COBBLESTONE) == 3 && countItem(player, Items.EMERALD) == 3,
                            "Opening board must not consume objective items or repeat rewards");
                    player.closeContainer();
                }

                // 4. Losing the receptionist profession removes the role-specific action immediately.
                mcaVillager.setVillagerData(mcaVillager.getVillagerData().setProfession(VillagerProfession.NONE));
                h.assertFalse(BountifulVillagerBridge.isReceptionist(mcaVillager),
                        "MCA villager must lose receptionist role once profession returns to NONE");
                player.closeContainer();
                var lostRoleClick = new PlayerInteractEvent.EntityInteract(
                        player, InteractionHand.MAIN_HAND, mcaVillager);
                MinecraftForge.EVENT_BUS.post(lostRoleClick);
                h.assertTrue(player.containerMenu == player.inventoryMenu,
                        "Losing receptionist profession must remove Bounty Board access on plain click");

                player.setShiftKeyDown(true);
                var plainVillagerSneak = new PlayerInteractEvent.EntityInteract(
                        player, InteractionHand.MAIN_HAND, mcaVillager);
                MinecraftForge.EVENT_BUS.post(plainVillagerSneak);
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
