package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterSettlement;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * Multi-JVM save/restart and pre-change world upgrade verification for {@code vinery:wandering_winemaker} on NeoForge 1.21.1,
 * activated via {@code -PwithVinery -PvineryRestartPhase=save|verify|stageLegacy|verifyLegacy}.
 */
@GameTestHolder(McaMobCompatTests.VINERY_RESTART)
@PrefixGameTestTemplate(false)
public final class VineryRestartGameTests {

    private static final String MARKER_FILE = "vinery_restart_state.nbt";
    private static final BlockPos SAVE_ANCHOR = new BlockPos(2056, -55, 2056);
    private static final BlockPos LEGACY_ANCHOR = new BlockPos(2088, -55, 2056);

    private VineryRestartGameTests() {
    }

    private static EntityType<?> requireVineryType(GameTestHelper h, String path) {
        ResourceLocation id = McaMobCompat.location("vinery", path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing Vinery type " + id);
        return type;
    }

    private static void layPad(ServerLevel level, BlockPos center) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlockAndUpdate(center.below().offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy <= 2; dy++) {
                    level.setBlockAndUpdate(center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void clearArea(ServerLevel level, BlockPos center) {
        for (Entity entity : level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(8))) {
            entity.discard();
        }
    }

    private static ChunkPos forceAndLoadHalo(ServerLevel level, BlockPos anchor) {
        ChunkPos chunk = new ChunkPos(anchor);
        level.setChunkForced(chunk.x, chunk.z, true);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.getChunk(chunk.x + dx, chunk.z + dz);
            }
        }
        return chunk;
    }

    private static WanderingTrader spawnWinemakerAt(GameTestHelper h, ServerLevel level, BlockPos pos) {
        WanderingTrader trader = (WanderingTrader) requireVineryType(h, "wandering_winemaker").create(level);
        h.assertTrue(trader != null, "Could not create vinery:wandering_winemaker");
        trader.moveTo(Vec3.atBottomCenterOf(pos));
        trader.setNoAi(true);
        trader.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(trader);
        return trader;
    }

    private static AbstractChestedHorse spawnMuleAt(GameTestHelper h, ServerLevel level, BlockPos pos, WanderingTrader owner) {
        AbstractChestedHorse mule = (AbstractChestedHorse) requireVineryType(h, "mule").create(level);
        h.assertTrue(mule != null, "Could not create vinery:mule");
        mule.moveTo(Vec3.atBottomCenterOf(pos));
        mule.setNoAi(true);
        level.addFreshEntity(mule);
        mule.setLeashedTo(owner, true);
        return mule;
    }

    private static boolean mcaCommand(Villager person, ServerPlayer player, String command) {
        try {
            Object handler = person.getClass().getMethod("getInteractions").invoke(person);
            Method handle = handler.getClass().getMethod("handle", ServerPlayer.class, String.class);
            return (boolean) handle.invoke(handler, player, command);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA command handler unreachable", failure);
        }
    }

    private static Path markerPath(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(MARKER_FILE);
    }

    private static void writeMarker(ServerLevel level, CompoundTag tag) {
        try {
            NbtIo.writeCompressed(tag, markerPath(level));
        } catch (IOException error) {
            throw new IllegalStateException("Failed to write restart marker", error);
        }
    }

    private static CompoundTag readMarker(ServerLevel level) {
        try {
            return NbtIo.readCompressed(markerPath(level), NbtAccounter.unlimitedHeap());
        } catch (IOException error) {
            throw new IllegalStateException("Failed to read restart marker", error);
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_restart", timeoutTicks = 400)
    public static void vineryRestartPhase(GameTestHelper h) {
        String phase = System.getProperty("vinery.restart.phase", "");
        ServerLevel level = h.getLevel();
        switch (phase) {
            case "save" -> runSave(h, level);
            case "verify" -> runVerify(h, level);
            case "stageLegacy" -> runStageLegacy(h, level);
            case "verifyLegacy" -> runVerifyLegacy(h, level);
            default -> h.fail("Unsupported vinery.restart.phase: '" + phase + "'");
        }
    }

    private static void runSave(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceAndLoadHalo(level, SAVE_ANCHOR);

        boolean[] stage0Done = {false};
        WanderingTrader[] winemakerRef = {null};
        AbstractChestedHorse[] muleRef = {null};
        Villager[] personRef = {null};
        ServerPlayer[] buyerRef = {null};
        int[] offerIdxRef = {-1};

        h.succeedWhen(() -> {
            h.assertTrue(level.isPositionEntityTicking(SAVE_ANCHOR), "Waiting for chunk entity section to track");
            if (!stage0Done[0]) {
                clearArea(level, SAVE_ANCHOR);
                layPad(level, SAVE_ANCHOR);
                WanderingTrader winemaker = spawnWinemakerAt(h, level, SAVE_ANCHOR);
                AbstractChestedHorse mule = spawnMuleAt(h, level, SAVE_ANCHOR.east(2), winemaker);
                Villager person = GuardProxy.create(level, winemaker);
                h.assertTrue(person != null, "Expected MCA person in save phase");
                offerIdxRef[0] = VineryGameTests.appendVintageOffer(winemaker, "Cellar Vintage", 5);
                winemaker.setDespawnDelay(36000);
                buyerRef[0] = TestPlayers.join(level, "RestartBuyer", Vec3.atBottomCenterOf(SAVE_ANCHOR.south(2)), false);
                h.assertTrue(level.getEntity(winemaker.getUUID()) == winemaker
                                && GuardProxy.guardOf(person) == winemaker,
                        "Winemaker and MCA person did not index in tracked entity section");
                winemakerRef[0] = winemaker;
                muleRef[0] = mule;
                personRef[0] = person;
                stage0Done[0] = true;
                h.assertTrue(false, "Advancing one tick after spawning Winemaker and buyer");
            }

            WanderingTrader winemaker = winemakerRef[0];
            AbstractChestedHorse mule = muleRef[0];
            Villager person = personRef[0];
            ServerPlayer buyer = buyerRef[0];
            int offerIdx = offerIdxRef[0];
            try {
                McaBinding.modHearts(person, buyer, 15);
                int hearts = McaBinding.hearts(person, buyer.getUUID()).orElse(0);
                buyer.getInventory().add(new ItemStack(Items.EMERALD, 6));
                h.assertTrue(mcaCommand(person, buyer, "trade"), "MCA Trade failed during save phase");
                h.assertTrue(winemaker.getTradingPlayer() == buyer,
                        "MCA Trade did not open shop in save phase: tradingPlayer=" + winemaker.getTradingPlayer()
                                + ", social=" + WanderingTraderAdapter.INSTANCE.socialAccess(winemaker, buyer).reasonKey()
                                + ", menu=" + buyer.containerMenu.getClass().getName());
                VineryGameTests.buySingleViaOpenMenu(h, buyer, offerIdx);
                h.assertTrue(winemaker.getOffers().get(offerIdx).getUses() == 1, "Expected 1 use saved");

                CompoundTag marker = new CompoundTag();
                marker.putUUID("actorUuid", winemaker.getUUID());
                marker.putUUID("personUuid", person.getUUID());
                marker.putUUID("muleUuid", mule.getUUID());
                marker.putUUID("buyerUuid", buyer.getUUID());
                marker.putInt("buyerHearts", hearts);
                marker.putInt("offerIdx", offerIdx);
                writeMarker(level, marker);
            } finally {
                TestPlayers.leave(buyer);
            }
            level.getServer().saveEverything(true, true, true);
        });
    }

    private static void runVerify(GameTestHelper h, ServerLevel level) {
        CompoundTag marker = readMarker(level);
        UUID actorUuid = marker.getUUID("actorUuid");
        UUID personUuid = marker.getUUID("personUuid");
        UUID muleUuid = marker.getUUID("muleUuid");
        UUID buyerUuid = marker.getUUID("buyerUuid");
        int expectedHearts = marker.getInt("buyerHearts");
        int offerIdx = marker.getInt("offerIdx");

        ChunkPos chunk = forceAndLoadHalo(level, SAVE_ANCHOR);

        h.succeedWhen(() -> {
            h.assertTrue(level.isPositionEntityTicking(SAVE_ANCHOR), "Waiting for saved chunk entity section");
            Entity actorEntity = level.getEntity(actorUuid);
            Entity muleEntity = level.getEntity(muleUuid);
            h.assertTrue(actorEntity instanceof WanderingTrader, "Saved Winemaker did not reload after restart");
            h.assertTrue(muleEntity instanceof AbstractChestedHorse, "Saved mule did not reload after restart");
            WanderingTrader winemaker = (WanderingTrader) actorEntity;
            AbstractChestedHorse mule = (AbstractChestedHorse) muleEntity;

            Villager person = GuardProxy.proxyOf(winemaker);
            h.assertTrue(person != null && personUuid.equals(person.getUUID()),
                    "Reloaded Winemaker did not keep the same MCA person UUID");
            h.assertTrue(McaBinding.hearts(person, buyerUuid).orElse(0) == expectedHearts,
                    "Hearts were not preserved across server restart");
            h.assertTrue(mule.isLeashed() && mule.getLeashHolder() == winemaker,
                    "Caravan mule leash did not survive server restart");
            h.assertTrue(winemaker.getDespawnDelay() > 0, "Winemaker despawn timer was lost across restart");

            ServerPlayer crouchBuyer = TestPlayers.join(level, "VerifyCrouch", Vec3.atBottomCenterOf(SAVE_ANCHOR.south(2)), false);
            try {
                crouchBuyer.setShiftKeyDown(true);
                crouchBuyer.interactOn(winemaker, InteractionHand.MAIN_HAND);
                crouchBuyer.setShiftKeyDown(false);
                h.assertTrue(crouchBuyer.containerMenu instanceof MerchantMenu,
                        "Crouch-click after restart did not open Vinery merchant menu");
                MerchantMenu menu = (MerchantMenu) crouchBuyer.containerMenu;
                h.assertTrue(menu.getOffers().size() > offerIdx
                                && menu.getOffers().get(offerIdx).getUses() == 1
                                && menu.getOffers().get(offerIdx).getMaxUses() == 5,
                        "Offer uses/maxUses did not survive restart: "
                                + (menu.getOffers().size() > offerIdx ? menu.getOffers().get(offerIdx).getUses() : -1));
                crouchBuyer.closeContainer();
            } finally {
                TestPlayers.leave(crouchBuyer);
            }

            mule.discard();
            winemaker.discard();
            person.discard();
            level.setChunkForced(chunk.x, chunk.z, false);
            try {
                Files.deleteIfExists(markerPath(level));
            } catch (IOException ignored) {
            }
        });
    }

    private static void runStageLegacy(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceAndLoadHalo(level, LEGACY_ANCHOR);

        h.succeedWhen(() -> {
            h.assertTrue(level.isPositionEntityTicking(LEGACY_ANCHOR), "Waiting for legacy chunk to track entities");
            clearArea(level, LEGACY_ANCHOR);
            layPad(level, LEGACY_ANCHOR);

            // 1. Pre-change unbridged Winemaker (no MCA identity staged at all)
            WanderingTrader[] unbridgedHolder = new WanderingTrader[1];
            ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersIncludeVinery, false, () -> {
                WanderingTrader raw = spawnWinemakerAt(h, level, LEGACY_ANCHOR.west(2));
                VineryGameTests.appendVintageOffer(raw, "Old Barrel", 4);
                raw.getOffers().get(raw.getOffers().size() - 1).increaseUses();
                raw.setDespawnDelay(24000);
                unbridgedHolder[0] = raw;
            });

            // 2. Legacy generically linked Winemaker (actorType = minecraft:wandering_trader, wandering_trader/0 outfit)
            WanderingTrader genericLinked = spawnWinemakerAt(h, level, LEGACY_ANCHOR.east(2));
            Villager genericPerson = GuardProxy.create(level, genericLinked);
            h.assertTrue(genericPerson != null, "Could not create person to stage legacy generic trader link");
            int genericOfferIdx = VineryGameTests.appendVintageOffer(genericLinked, "Legacy Reserve", 6);
            genericLinked.getOffers().get(genericOfferIdx).increaseUses();
            genericLinked.getOffers().get(genericOfferIdx).increaseUses();
            genericLinked.setDespawnDelay(24000);

            h.assertTrue(level.getEntity(unbridgedHolder[0].getUUID()) == unbridgedHolder[0]
                            && level.getEntity(genericLinked.getUUID()) == genericLinked,
                    "Legacy Winemakers did not index in tracked entity section");

            ServerPlayer legacyFriend = TestPlayers.join(level, "LegacyFriend", Vec3.atBottomCenterOf(LEGACY_ANCHOR.south(2)), false);
            int savedHearts;
            try {
                McaBinding.modHearts(genericPerson, legacyFriend, 11);
                savedHearts = McaBinding.hearts(genericPerson, legacyFriend.getUUID()).orElse(0);
                McaBinding.setClothes(genericPerson, "mcamobcompat:skins/clothing/wandering_trader/0.png");
                GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                GuardIdentityData.Entry entry = data.find(genericLinked.getUUID());
                h.assertTrue(entry != null, "Missing identity entry when staging legacy Winemaker");
                data.assignActor(entry, CharacterInfo.WANDERING_TRADERS, "minecraft:wandering_trader");

                CompoundTag marker = new CompoundTag();
                marker.putUUID("unbridgedUuid", unbridgedHolder[0].getUUID());
                marker.putInt("unbridgedOfferIdx", unbridgedHolder[0].getOffers().size() - 1);
                marker.putUUID("genericUuid", genericLinked.getUUID());
                marker.putUUID("genericPersonUuid", genericPerson.getUUID());
                marker.putUUID("friendUuid", legacyFriend.getUUID());
                marker.putInt("friendHearts", savedHearts);
                marker.putInt("genericOfferIdx", genericOfferIdx);
                writeMarker(level, marker);
            } finally {
                TestPlayers.leave(legacyFriend);
            }
            level.getServer().saveEverything(true, true, true);
        });
    }

    private static void runVerifyLegacy(GameTestHelper h, ServerLevel level) {
        CompoundTag marker = readMarker(level);
        UUID unbridgedUuid = marker.getUUID("unbridgedUuid");
        int unbridgedOfferIdx = marker.getInt("unbridgedOfferIdx");
        UUID genericUuid = marker.getUUID("genericUuid");
        UUID genericPersonUuid = marker.getUUID("genericPersonUuid");
        UUID friendUuid = marker.getUUID("friendUuid");
        int expectedHearts = marker.getInt("friendHearts");
        int genericOfferIdx = marker.getInt("genericOfferIdx");

        ChunkPos chunk = forceAndLoadHalo(level, LEGACY_ANCHOR);

        boolean[] triggeredDeparture = {false};
        UUID[] archivedActorUuid = {unbridgedUuid};

        h.succeedWhen(() -> {
            h.assertTrue(level.isPositionEntityTicking(LEGACY_ANCHOR), "Waiting for legacy chunk entity section");
            Entity eGeneric = level.getEntity(genericUuid);
            if (!triggeredDeparture[0]) {
                Entity eUnbridged = level.getEntity(unbridgedUuid);
                h.assertTrue(eUnbridged instanceof WanderingTrader, "Pre-change unbridged Winemaker did not load");
                h.assertTrue(eGeneric instanceof WanderingTrader, "Legacy generically linked Winemaker did not load");
                WanderingTrader unbridged = (WanderingTrader) eUnbridged;
                WanderingTrader generic = (WanderingTrader) eGeneric;

                Villager bridgedNew = GuardProxy.proxyOf(unbridged);
                Villager bridgedOld = GuardProxy.proxyOf(generic);
                h.assertTrue(bridgedNew != null, "Pre-change Winemaker has not gained MCA bridging yet");
                h.assertTrue(bridgedOld != null && genericPersonUuid.equals(bridgedOld.getUUID()),
                        "Legacy generically linked Winemaker did not reuse its MCA person");
                h.assertTrue(McaBinding.hearts(bridgedOld, friendUuid).orElse(0) == expectedHearts,
                        "Legacy Winemaker lost hearts on load");
                String clothes = McaBinding.clothes(bridgedOld).orElse("");
                h.assertTrue(clothes.startsWith("mcamobcompat:skins/clothing/wandering_winemaker/"),
                        "Legacy Winemaker outfit did not upgrade to wandering_winemaker: " + clothes);

                h.assertTrue(unbridged.getOffers().size() > unbridgedOfferIdx
                                && unbridged.getOffers().get(unbridgedOfferIdx).getUses() == 1
                                && "Old Barrel".equals(unbridged.getOffers().get(unbridgedOfferIdx).getResult().getHoverName().getString())
                                && unbridged.getDespawnDelay() > 0,
                        "Pre-change Winemaker lost its offers or visit timer on load");
                h.assertTrue(generic.getOffers().size() > genericOfferIdx
                                && generic.getOffers().get(genericOfferIdx).getUses() == 2
                                && generic.getDespawnDelay() > 0,
                        "Legacy generically linked Winemaker lost its offers or visit timer on load");

                ServerPlayer admin = TestPlayers.join(level, "LegacySettler", Vec3.atBottomCenterOf(LEGACY_ANCHOR.south(2)), false);
                try {
                    CharacterSettlement.Outcome settled = CharacterSettlement.settle(admin, generic, true);
                    h.assertTrue(settled.done() && !bridgedOld.isRemoved()
                                    && genericPersonUuid.equals(bridgedOld.getUUID())
                                    && !GuardProxy.isProxy(bridgedOld) && !McaBinding.isMarkedVisitor(bridgedOld),
                            "Settlement of legacy-loaded Winemaker failed: " + settled.messageKey());
                    bridgedOld.discard();

                    McaBinding.modHearts(bridgedNew, admin, 5);
                } finally {
                    TestPlayers.leave(admin);
                }
                unbridged.setDespawnDelay(3);
                triggeredDeparture[0] = true;
            }

            Entity afterDepart = level.getEntity(archivedActorUuid[0]);
            h.assertTrue(afterDepart == null || afterDepart.isRemoved(),
                    "Waiting for pre-change Winemaker natural departure");
            GuardIdentityData.Entry archived = GuardIdentityStore.get(level.getServer()).find(archivedActorUuid[0]);
            h.assertTrue(archived != null && archived.state() == CharacterState.DEPARTED
                            && archived.departure() == DepartureCause.DEPARTURE && archived.hasArchive(),
                    "Departed pre-change Winemaker was not archived cleanly");

            level.setChunkForced(chunk.x, chunk.z, false);
            try {
                Files.deleteIfExists(markerPath(level));
            } catch (IOException ignored) {
            }
        });
    }
}
