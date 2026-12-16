package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterActions;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterSettlement;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * [Let's Do] Vinery Wandering Winemaker GameTests on Forge 1.20.1 ({@code -PwithVinery}): verifies
 * {@code vinery:wandering_winemaker} visitor bridging, {@code vinery:mule} non-character exclusion,
 * multi-Winemaker distinctness and chunk/SavedData reload, legacy generic-trader upgrade, shared live
 * offers across MCA Trade and MCA's Other button, active-customer lock, config toggles, client appearance
 * policy sync, natural departure archiving, and settlement releasing caravan mules without dropping leads.
 */
@GameTestHolder(McaMobCompatTests.VINERY)
@PrefixGameTestTemplate(false)
public final class VineryGameTests {

    private static final List<Runnable> SETTLE_CLEANUP = new ArrayList<>();

    private VineryGameTests() {
    }

    @BeforeBatch(batch = "vinery_quiet")
    public static void beforeQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "vinery_quiet")
    public static void afterQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
        ProxyPairs.clearClient();
    }

    @BeforeBatch(batch = "vinery_settle")
    public static void beforeSettle(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "vinery_settle")
    public static void afterSettle(ServerLevel level) {
        for (Runnable action : SETTLE_CLEANUP) {
            action.run();
        }
        SETTLE_CLEANUP.clear();
        TestPlayers.clearLeftovers(level);
        ProxyPairs.clearClient();
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static EntityType<?> requireVineryType(GameTestHelper h, String path) {
        ResourceLocation id = McaMobCompat.location("vinery", path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Expected Vinery entity type " + id + " to be registered");
        return type;
    }

    private static WanderingTrader spawnWinemaker(GameTestHelper h, BlockPos relative, boolean noAi) {
        Entity entity = requireVineryType(h, "wandering_winemaker").create(h.getLevel());
        h.assertTrue(entity instanceof WanderingTrader, "vinery:wandering_winemaker must extend WanderingTrader");
        WanderingTrader winemaker = (WanderingTrader) entity;
        winemaker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        winemaker.setNoAi(noAi);
        winemaker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(winemaker);
        return winemaker;
    }

    private static AbstractChestedHorse spawnMule(GameTestHelper h, BlockPos relative, WanderingTrader owner) {
        Entity entity = requireVineryType(h, "mule").create(h.getLevel());
        h.assertTrue(entity instanceof AbstractChestedHorse, "vinery:mule must extend AbstractChestedHorse");
        AbstractChestedHorse mule = (AbstractChestedHorse) entity;
        mule.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        mule.setNoAi(true);
        h.getLevel().addFreshEntity(mule);
        if (owner != null) {
            mule.setLeashedTo(owner, true);
        }
        return mule;
    }

    private static Villager person(GameTestHelper h, Mob actor) {
        Villager person = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(person != null, "No MCA person was created for " + EntityType.getKey(actor.getType()));
        return person;
    }

    private static GuardIdentityData store(GameTestHelper h) {
        return GuardIdentityStore.get(h.getLevel().getServer());
    }

    private static ServerPlayer joinShopper(GameTestHelper h, String name, BlockPos relative) {
        return TestPlayers.join(h.getLevel(), name, h.absoluteVec(new Vec3(relative.getX() + 0.5D, relative.getY(), relative.getZ() + 0.5D)), false);
    }

    private static void guardPlayersCatchOnly(List<ServerPlayer> players, Runnable body) {
        try {
            body.run();
        } catch (Throwable failure) {
            players.forEach(TestPlayers::leave);
            throw failure;
        }
    }

    private static void guardPlayers(List<ServerPlayer> players, Runnable body) {
        try {
            body.run();
        } finally {
            players.forEach(TestPlayers::leave);
        }
    }

    private static boolean click(ServerPlayer player, Entity target, boolean crouch) {
        player.setShiftKeyDown(crouch);
        try {
            var click = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target);
            MinecraftForge.EVENT_BUS.post(click);
            return click.isCanceled();
        } finally {
            player.setShiftKeyDown(false);
        }
    }

    private static <T extends Event> Consumer<T> listen(Class<T> type, Consumer<T> listener) {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, type, listener);
        return listener;
    }

    private static boolean mcaCommand(Villager person, ServerPlayer player, String command) {
        try {
            Object handler = person.getClass().getMethod("getInteractions").invoke(person);
            Method handle = handler.getClass().getMethod("handle", ServerPlayer.class, String.class);
            return (boolean) handle.invoke(handler, player, command);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA command handler is not reachable", failure);
        }
    }

    private static Set<String> constraints(Villager villager, ServerPlayer player) {
        try {
            String root = McaBinding.packageRoot().orElseThrow();
            Class<?> constraint = Class.forName(root + ".entity.interaction.Constraint");
            Class<?> villagerLike = Class.forName(root + ".entity.VillagerLike");
            Object found = constraint.getMethod("allMatching", villagerLike, ServerPlayer.class).invoke(null, villager, player);
            Set<String> names = new TreeSet<>();
            for (Object value : (Set<?>) found) {
                names.add(((Enum<?>) value).name());
            }
            return names;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA constraint matching is not reachable", failure);
        }
    }

    static int appendVintageOffer(WanderingTrader winemaker, String customTitle, int maxUses) {
        MerchantOffers offers = winemaker.getOffers();
        ItemStack result = new ItemStack(Items.GLASS_BOTTLE);
        result.setHoverName(Component.literal(customTitle));
        offers.add(new MerchantOffer(new ItemStack(Items.EMERALD, 6), ItemStack.EMPTY, result, 0, maxUses, 2, 0.05F));
        return offers.size() - 1;
    }

    static void buySingleViaOpenMenu(GameTestHelper h, ServerPlayer player, int offerIndex) {
        h.assertTrue(player.containerMenu instanceof MerchantMenu,
                "Expected open MerchantMenu, found " + player.containerMenu.getClass().getName());
        MerchantMenu menu = (MerchantMenu) player.containerMenu;
        menu.setSelectionHint(offerIndex);
        menu.tryMoveItems(offerIndex);
        menu.quickMoveStack(player, 2);
        player.closeContainer();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_quiet", timeoutTicks = 60)
    public static void winemakerIsBridgedAsVisitorAndMuleCompanionNeverGetsAnIdentity(GameTestHelper h) {
        floor(h);
        WanderingTrader winemaker = spawnWinemaker(h, new BlockPos(5, 1, 5), true);
        AbstractChestedHorse mule = spawnMule(h, new BlockPos(8, 1, 5), winemaker);

        h.assertTrue(NativeCharacterAdapters.claimant(winemaker) == WanderingTraderAdapter.INSTANCE,
                "WanderingTraderAdapter did not claim vinery:wandering_winemaker");
        h.assertTrue(NativeCharacterAdapters.bridging(winemaker) == WanderingTraderAdapter.INSTANCE,
                "WanderingTraderAdapter did not bridge vinery:wandering_winemaker");
        h.assertTrue(WanderingTraderAdapter.isVineryWinemaker(winemaker), "isVineryWinemaker returned false");
        h.assertTrue(WanderingTraderAdapter.isVineryMule(mule), "isVineryMule returned false");

        Villager person = person(h, winemaker);
        h.assertTrue(person.isInvisible() && person.isNoAi() && person.isInvulnerable(),
                "Winemaker person was not isolated");
        h.assertTrue(McaBinding.isMarkedVisitor(person) && !McaBinding.hasHomeVillage(person),
                "Winemaker person is not an MCA visitor");
        h.assertTrue(!person.isBaby(), "Winemaker person must be an adult");
        String clothes = McaBinding.clothes(person).orElse("");
        h.assertTrue(clothes.startsWith("mcamobcompat:skins/clothing/wandering_winemaker/"),
                "Unexpected Winemaker clothing pool: " + clothes);

        GuardIdentityData.Entry entry = store(h).find(winemaker.getUUID());
        h.assertTrue(entry != null && CharacterInfo.WANDERING_TRADERS.equals(entry.adapter())
                        && "vinery:wandering_winemaker".equals(entry.actorType())
                        && entry.state() == CharacterState.ACTIVE
                        && person.getUUID().equals(entry.proxyUuid()),
                "Unexpected GuardIdentityData entry for Winemaker");

        CharacterInfo info = MobCompatibilityAPI.characterInfo(winemaker).orElse(null);
        h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.VISITOR
                        && info.lifecycle() == CharacterInfo.Lifecycle.ACTIVE,
                "Unexpected CharacterInfo for Winemaker: " + info);

        h.assertTrue(NativeCharacterAdapters.claimant(mule) == null
                        && NativeCharacterAdapters.bridging(mule) == null
                        && GuardProxy.create(h.getLevel(), mule) == null
                        && GuardIdentityStore.record(mule) == null
                        && MobCompatibilityAPI.characterInfo(mule).isEmpty(),
                "Caravan mule acquired a character identity");

        mule.discard();
        winemaker.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_quiet", timeoutTicks = 80)
    public static void twoWinemakersStayDistinctReloadCleanlyAndUpgradeLegacyTraderOutfits(GameTestHelper h) {
        floor(h);
        WanderingTrader first = spawnWinemaker(h, new BlockPos(4, 1, 5), true);
        WanderingTrader second = spawnWinemaker(h, new BlockPos(9, 1, 5), true);
        int customIdx = appendVintageOffer(first, "Estate Reserve", 5);
        first.setDespawnDelay(18000);
        second.setDespawnDelay(12000);

        Villager firstPerson = person(h, first);
        Villager secondPerson = person(h, second);
        ServerPlayer player = joinShopper(h, "Sommelier", new BlockPos(6, 1, 7));

        guardPlayers(List.of(player), () -> {
            h.assertTrue(!firstPerson.getUUID().equals(secondPerson.getUUID()),
                    "Two Winemakers shared one MCA person");
            McaBinding.modHearts(firstPerson, player, 18);
            McaBinding.modHearts(secondPerson, player, 4);
            h.assertTrue(McaBinding.hearts(firstPerson, player.getUUID()).orElse(0)
                            != McaBinding.hearts(secondPerson, player.getUUID()).orElse(0),
                    "Heart changes bled between distinct Winemakers");

            // SavedData round-trip check
            GuardIdentityData loadedData = GuardIdentityData.load(store(h).save(new CompoundTag()));
            GuardIdentityData.Entry roundTripped = loadedData.find(first.getUUID());
            h.assertTrue(roundTripped != null
                            && firstPerson.getUUID().equals(roundTripped.proxyUuid())
                            && "vinery:wandering_winemaker".equals(roundTripped.actorType()),
                    "SavedData round-trip lost Winemaker record or actorType");

            // Chunk save & entity reload check (simulate UNLOADED_TO_CHUNK, not DISCARDED)
            UUID firstActorId = first.getUUID();
            UUID firstPersonId = firstPerson.getUUID();
            CompoundTag savedEntity = new CompoundTag();
            h.assertTrue(first.save(savedEntity), "Failed to save Winemaker NBT");
            first.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertTrue(first.isRemoved(), "First Winemaker was not unloaded before reload");

            Entity reloadedEntity = EntityType.loadEntityRecursive(savedEntity, h.getLevel(), entity -> entity);
            h.assertTrue(reloadedEntity instanceof WanderingTrader, "Reloaded entity was not a Winemaker");
            WanderingTrader reloaded = (WanderingTrader) reloadedEntity;
            h.getLevel().addWorldGenChunkEntities(Stream.of(reloaded));
            GuardIdentityStore.synchronize(reloaded);

            Villager reattached = GuardProxy.proxyOf(reloaded);
            h.assertTrue(reloaded.getUUID().equals(firstActorId), "Reloaded Winemaker changed UUID");
            h.assertTrue(reattached == firstPerson && firstPersonId.equals(reattached.getUUID()),
                    "Chunk reload created a different MCA person");
            h.assertTrue(McaBinding.hearts(reattached, player.getUUID()).orElse(0) >= 18,
                    "Hearts were lost across chunk reload");
            h.assertTrue(reloaded.getOffers().size() > customIdx
                            && "Estate Reserve".equals(reloaded.getOffers().get(customIdx).getResult().getHoverName().getString()),
                    "Custom offer did not survive chunk reload");
            h.assertTrue(reloaded.getDespawnDelay() == 18000, "Despawn delay changed on reload");

            // Legacy generic-trader outfit upgrade check on second Winemaker
            McaBinding.setClothes(secondPerson, "mcamobcompat:skins/clothing/wandering_trader/0");
            WanderingTraderAdapter.INSTANCE.maintainIdentity(second, secondPerson);
            String upgraded = McaBinding.clothes(secondPerson).orElse("");
            h.assertTrue(upgraded.startsWith("mcamobcompat:skins/clothing/wandering_winemaker/"),
                    "Legacy generic trader outfit did not upgrade to wandering_winemaker: " + upgraded);
            h.assertTrue(GuardProxy.proxyOf(second) == secondPerson, "Outfit upgrade changed MCA person");

            reloaded.discard();
            second.discard();
        });
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_quiet", timeoutTicks = 120)
    public static void socialTradeAndCrouchMerchantShareLiveOffersRespectCustomerLockAndConfigToggles(GameTestHelper h) {
        floor(h);
        WanderingTrader winemaker = spawnWinemaker(h, new BlockPos(5, 1, 5), true);
        Villager person = person(h, winemaker);
        int customIdx = appendVintageOffer(winemaker, "Vintage Red", 5);
        int initialSize = winemaker.getOffers().size();
        h.assertTrue(initialSize >= 2 && Hooks.armed(Hooks.MCA_TRADER_CONSTRAINT),
                "Missing Vinery offers or MCA trader-constraint hook: " + Hooks.describe());

        ServerPlayer buyer = joinShopper(h, "WineBuyer", new BlockPos(5, 1, 6));
        ServerPlayer other = joinShopper(h, "OtherShopper", new BlockPos(6, 1, 6));
        List<ServerPlayer> players = List.of(buyer, other);

        // Step 1 (tick + 1): plain click opens MCA, verify TRADER constraint
        h.runAtTickTime(h.getTick() + 1, () -> guardPlayersCatchOnly(players, () -> {
            h.assertTrue(click(buyer, winemaker, false), "Plain click was not routed to MCA");
            h.assertTrue(winemaker.getTradingPlayer() == null, "Plain click opened native merchant directly");
            McaBinding.modHearts(person, buyer, 12);
            h.assertTrue(constraints(person, buyer).contains("TRADER")
                            && !constraints(person, buyer).contains("NOT_TRADER"),
                    "Winemaker's person lacks MCA TRADER constraint: " + constraints(person, buyer));
            h.assertTrue(CharacterActions.traderConstraint(person, buyer, new HashSet<>()),
                    "CharacterActions.traderConstraint should accept Winemaker's proxy");
        }));

        h.runAtTickTime(h.getTick() + 2, () -> guardPlayersCatchOnly(players, () -> {
            buyer.getInventory().add(new ItemStack(Items.EMERALD, 6));
            h.assertTrue(mcaCommand(person, buyer, "trade"), "MCA Trade command was refused");
            h.assertTrue(winemaker.getTradingPlayer() == buyer, "MCA Trade did not set active customer");
            buySingleViaOpenMenu(h, buyer, customIdx);
            h.assertTrue(winemaker.getTradingPlayer() == null, "Closing menu did not clear customer");
            h.assertTrue(winemaker.getOffers().get(customIdx).getUses() == 1,
                    "Expected 1 use after MCA Trade purchase, got " + winemaker.getOffers().get(customIdx).getUses());

            // Respect native busy lock when another customer is trading
            winemaker.setTradingPlayer(other);
            h.assertFalse(WanderingTraderAdapter.INSTANCE.socialAccess(winemaker, buyer).allowed(),
                    "Social access should be refused while serving another customer");
            mcaCommand(person, buyer, "trade");
            h.assertTrue(winemaker.getTradingPlayer() == other, "Trade stole active customer");
            winemaker.setTradingPlayer(null);
        }));

        // Step 2 (tick + 5): MCA's Other button opens same live menu, sees uses == 1, buys 2nd unit -> uses == 2
        h.runAtTickTime(h.getTick() + 5, () -> guardPlayers(players, () -> {
            buyer.getInventory().add(new ItemStack(Items.EMERALD, 6));
            h.assertFalse(mcaCommand(person, buyer, "mcamobcompat_other"),
                    "MCA was told to close its session after the Vinery shop opened");
            h.assertTrue(winemaker.getTradingPlayer() == buyer, "MCA's Other button did not open Vinery merchant screen");
            MerchantMenu menu = (MerchantMenu) buyer.containerMenu;
            h.assertTrue(menu.getOffers().get(customIdx).getUses() == 1,
                    "Other-opened merchant menu did not reflect prior MCA Trade purchase");
            buySingleViaOpenMenu(h, buyer, customIdx);
            h.assertTrue(winemaker.getOffers().get(customIdx).getUses() == 2,
                    "Expected 2 uses after Other-button purchase");

            // Config toggles suspend Winemaker cleanly & keep vanilla Vinery trading working while leaving vanilla traders bridged
            WanderingTrader realVanilla = EntityType.WANDERING_TRADER.create(h.getLevel());
            realVanilla.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 5))));
            realVanilla.setNoAi(true);
            realVanilla.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            h.getLevel().addFreshEntity(realVanilla);

            ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersIncludeVinery, false, () -> {
                h.assertFalse(CharacterBridge.routesToMca(winemaker), "Routed Winemaker while includeVinery=false");
                h.assertTrue(GuardProxy.create(h.getLevel(), realVanilla) != null,
                        "Vanilla trader stopped bridging when only includeVinery=false");
                buyer.setShiftKeyDown(false);
                buyer.interactOn(winemaker, InteractionHand.MAIN_HAND);
                h.assertTrue(winemaker.getTradingPlayer() == buyer,
                        "Native Vinery trade did not work while includeVinery=false");
                buyer.closeContainer();
            });
            ConfigAccess.override(McaMobCompatConfig.COMMON.vineryModule, false, () -> {
                h.assertTrue(NativeCharacterAdapters.bridging(winemaker) == null,
                        "Bridged Winemaker while [modules] vinery=false");
                buyer.setShiftKeyDown(false);
                buyer.interactOn(winemaker, InteractionHand.MAIN_HAND);
                h.assertTrue(winemaker.getTradingPlayer() == buyer,
                        "Native Vinery trade failed while [modules] vinery=false");
                buyer.closeContainer();
            });
            h.assertTrue(GuardProxy.proxyOf(winemaker) == person,
                    "Winemaker did not resume same MCA person after re-enabling config");

            realVanilla.discard();
            winemaker.discard();
            h.succeed();
        }));
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_quiet", timeoutTicks = 60)
    public static void appearanceModeAndClientPolicySyncFollowServerSettings(GameTestHelper h) {
        floor(h);
        WanderingTrader winemaker = spawnWinemaker(h, new BlockPos(5, 1, 5), true);
        WanderingTrader vanilla = EntityType.WANDERING_TRADER.create(h.getLevel());
        vanilla.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 5))));
        vanilla.setNoAi(true);
        h.getLevel().addFreshEntity(vanilla);
        try {
            ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersAppearance, AppearanceMode.MCA, () -> {
                ProxyPairs.storePolicy(ProxyPairs.describePolicy());
                Integer flags = ProxyPairs.describePolicy().flags(CharacterInfo.WANDERING_TRADERS);
                h.assertTrue(flags != null && (flags & ProxyPairs.Policy.VINERY_WINEMAKERS) != 0,
                        "Expected VINERY_WINEMAKERS policy flag");
                h.assertTrue(WanderingTraderAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA
                                && WanderingTraderAdapter.INSTANCE.capabilities(winemaker).contains(Capability.MCA_APPEARANCE),
                        "Expected MCA appearance when configured to MCA");
                h.assertTrue(ProxyPairs.clientExpectsMcaAppearance(winemaker)
                                && ProxyPairs.clientRoutes(winemaker),
                        "Client policy should expect MCA appearance and MCA routing for Winemaker");
            });

            ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersAppearance, AppearanceMode.NATIVE, () -> {
                ProxyPairs.storePolicy(ProxyPairs.describePolicy());
                h.assertTrue(WanderingTraderAdapter.INSTANCE.appearanceMode() == AppearanceMode.NATIVE
                                && !WanderingTraderAdapter.INSTANCE.capabilities(winemaker).contains(Capability.MCA_APPEARANCE),
                        "Expected native Vinery appearance when configured to NATIVE");
                h.assertFalse(ProxyPairs.clientExpectsMcaAppearance(winemaker),
                        "Client must keep native Vinery model under AppearanceMode.NATIVE");
                h.assertTrue(ProxyPairs.clientRoutes(winemaker),
                        "Social routing must remain active under AppearanceMode.NATIVE");
            });

            ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersIncludeVinery, false, () -> {
                ProxyPairs.storePolicy(ProxyPairs.describePolicy());
                Integer flags = ProxyPairs.describePolicy().flags(CharacterInfo.WANDERING_TRADERS);
                h.assertTrue(flags != null && (flags & ProxyPairs.Policy.VINERY_WINEMAKERS) == 0,
                        "VINERY_WINEMAKERS flag remained set when includeVinery=false");
                h.assertFalse(ProxyPairs.clientRoutes(winemaker),
                        "Client routed Winemaker when server disabled includeVinery");
                h.assertTrue(ProxyPairs.clientRoutes(vanilla),
                        "Client stopped routing vanilla trader when only includeVinery=false");
            });
        } finally {
            ProxyPairs.clearClient();
            vanilla.discard();
            winemaker.discard();
        }
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_quiet", timeoutTicks = 100)
    public static void naturalDepartureCleansUpStrangerAndArchivesFriendWithoutDeath(GameTestHelper h) {
        floor(h);
        WanderingTrader unmet = spawnWinemaker(h, new BlockPos(3, 1, 5), true);
        Villager unmetPerson = person(h, unmet);
        AbstractChestedHorse mule = spawnMule(h, new BlockPos(4, 1, 6), unmet);
        WanderingTrader friend = spawnWinemaker(h, new BlockPos(9, 1, 5), true);
        Villager friendPerson = person(h, friend);
        ServerPlayer player = joinShopper(h, "DepartureHost", new BlockPos(9, 1, 7));
        McaBinding.modHearts(friendPerson, player, 6);

        UUID unmetId = unmet.getUUID();
        UUID friendId = friend.getUUID();
        List<LivingDeathEvent> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
            if (event.getEntity() == unmetPerson || event.getEntity() == friendPerson) {
                deaths.add(event);
            }
        });

        unmet.setDespawnDelay(4);
        friend.setDespawnDelay(4);
        h.succeedWhen(() -> {
            h.assertTrue(unmet.isRemoved() && friend.isRemoved(), "Winemakers have not departed yet");
            MinecraftForge.EVENT_BUS.unregister(listener);
            TestPlayers.leave(player);
            mule.discard();
            h.assertTrue(deaths.isEmpty(), "Natural Winemaker departure triggered a death event");
            h.assertTrue(unmetPerson.isRemoved() && friendPerson.isRemoved(),
                    "Departed Winemaker's hidden person remained loaded");
            h.assertTrue(store(h).find(unmetId) == null,
                    "Stranger Winemaker left an identity entry after departure");
            GuardIdentityData.Entry archived = store(h).find(friendId);
            h.assertTrue(archived != null && archived.state() == CharacterState.DEPARTED
                            && archived.departure() == DepartureCause.DEPARTURE && archived.hasArchive(),
                    "Known Winemaker was not archived cleanly on departure");
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vinery_settle", timeoutTicks = 200)
    public static void settlementHonorsSettingsReleasesMulesWithoutLeadDropsAndWorksViaMcaStay(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        Object manager = villageManager(level);
        BlockPos inside = h.absolutePos(new BlockPos(6, 1, 6));
        clearVillages(manager, inside);
        SETTLE_CLEANUP.add(() -> clearVillages(manager, inside));

        for (int x = 4; x <= 8; x++) {
            for (int z = 4; z <= 8; z++) {
                for (int y = 1; y <= 4; y++) {
                    boolean shell = x == 4 || x == 8 || z == 4 || z == 8 || y == 4;
                    h.setBlock(new BlockPos(x, y, z), shell ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        h.setBlock(new BlockPos(6, 1, 4), Blocks.OAK_DOOR.defaultBlockState());
        h.setBlock(new BlockPos(6, 2, 4), Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(new BlockPos(5, 1, 6), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                .setValue(BedBlock.PART, BedPart.FOOT));
        h.setBlock(new BlockPos(5, 1, 7), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                .setValue(BedBlock.PART, BedPart.HEAD));

        WanderingTrader winemaker = spawnWinemaker(h, new BlockPos(10, 1, 6), true);
        Villager person = person(h, winemaker);
        UUID personId = person.getUUID();
        AbstractChestedHorse mule1 = spawnMule(h, new BlockPos(11, 1, 5), winemaker);
        AbstractChestedHorse mule2 = spawnMule(h, new BlockPos(11, 1, 7), winemaker);

        ServerPlayer player = joinShopper(h, "WinemakerHost", new BlockPos(10, 1, 8));
        String root = McaBinding.packageRoot().orElseThrow();
        Object building;
        try {
            Method scan = Arrays.stream(manager.getClass().getMethods())
                    .filter(m -> m.getName().equals("processBuilding") && m.getParameterCount() == 3)
                    .findFirst().orElse(null);
            building = scan != null ? scan.invoke(manager, inside, true, false)
                    : manager.getClass().getMethod("processBuilding", BlockPos.class).invoke(manager, inside);
            Object saved = Class.forName(root + ".server.world.data.PlayerSaveData")
                    .getMethod("get", ServerPlayer.class).invoke(null, player);
            saved.getClass().getMethod("updateLastSeenVillage", manager.getClass(), ServerPlayer.class)
                    .invoke(saved, manager, player);
            Optional<?> nearestVillage = (Optional<?>) manager.getClass()
                    .getMethod("findNearestVillage", Entity.class).invoke(manager, player);
            if (nearestVillage.isPresent()) {
                try {
                    nearestVillage.get().getClass().getMethod("updateMaxPopulation").invoke(nearestVillage.get());
                } catch (NoSuchMethodException ignored) {
                }
            }
        } catch (ReflectiveOperationException failure) {
            TestPlayers.leave(player);
            throw new IllegalStateException("MCA village setup unreachable", failure);
        }

        guardPlayers(List.of(player), () -> {
            h.assertTrue(McaBinding.villageHasSpace(person, player).orElse(false),
                    "MCA found no village with room (scan=" + building + ", playerPos=" + player.blockPosition()
                            + ", inside=" + inside + ")");
            // Check refusal when allowSettlement = false and before hearts
            ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersAllowSettlement, false, () -> {
                CharacterSettlement.Outcome disabled = CharacterSettlement.settle(player, winemaker, true);
                h.assertTrue(!disabled.done() && "message.mcamobcompat.settle.disabled".equals(disabled.messageKey()),
                        "Settlement succeeded while allowSettlement=false");
            });
            CharacterSettlement.Outcome strangerRefused = CharacterSettlement.settle(player, winemaker, false);
            h.assertTrue(!strangerRefused.done() && "message.mcamobcompat.settle.not_liked".equals(strangerRefused.messageKey()),
                    "Stranger settled Winemaker: " + strangerRefused.messageKey());

            // Now build hearts and settle through MCA's "stay" dialogue (with deterministic stay_in_village fallback)
            McaBinding.modHearts(person, player, 25);
            h.assertTrue(CharacterSettlement.refusal(player, winemaker, false).isEmpty(),
                    "Settlement refused despite hearts & room: " + CharacterSettlement.refusal(player, winemaker, false));
            try {
                Object dialogues = Class.forName(root + ".resources.Dialogues").getMethod("getInstance").invoke(null);
                Class<?> mcaVillager = Class.forName(root + ".entity.VillagerEntityMCA");
                dialogues.getClass().getMethod("selectAnswer", mcaVillager, ServerPlayer.class, String.class, String.class)
                        .invoke(dialogues, person, player, "main", "stay");
                if (!winemaker.isRemoved()) {
                    Object interactions = person.getClass().getMethod("getInteractions").invoke(person);
                    interactions.getClass().getMethod("handle", ServerPlayer.class, String.class)
                            .invoke(interactions, player, "stay_in_village");
                }
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("MCA stay dialogue failed", failure);
            }

            h.assertTrue(winemaker.isRemoved() && !person.isRemoved() && personId.equals(person.getUUID()),
                    "MCA stay did not reveal same MCA person on settlement");
            h.assertTrue(!GuardProxy.isProxy(person) && !person.isInvisible() && !McaBinding.isMarkedVisitor(person),
                    "Settled Winemaker person stayed a hidden visitor");
            h.assertTrue(!mule1.isLeashed() && !mule2.isLeashed(),
                    "Caravan mules remained leashed after Winemaker settled");
            h.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16),
                    item -> item.getItem().is(Items.LEAD)).isEmpty(),
                    "Unleashing caravan mules dropped Lead items");

            // Check direct CharacterSettlement outcome count with 1 mule on a second Winemaker & vanilla trader intact
            WanderingTrader second = spawnWinemaker(h, new BlockPos(9, 1, 8), true);
            Villager secondPerson = person(h, second);
            AbstractChestedHorse singleMule = spawnMule(h, new BlockPos(9, 1, 9), second);
            CharacterSettlement.Outcome outcome = CharacterSettlement.settle(player, second, true);
            h.assertTrue(outcome.done() && outcome.llamas() == 1 && !singleMule.isLeashed(),
                    "Expected administrative Winemaker settlement to count 1 unleashed mule, got " + outcome.llamas());

            secondPerson.discard();
            singleMule.discard();
            person.discard();
            mule1.discard();
            mule2.discard();
        });
        h.succeed();
    }

    private static Object villageManager(ServerLevel level) {
        try {
            return Class.forName(McaBinding.packageRoot().orElseThrow() + ".server.world.data.VillageManager")
                    .getMethod("get", ServerLevel.class).invoke(null, level);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA VillageManager unreachable", failure);
        }
    }

    private static int clearVillages(Object manager, BlockPos pos) {
        try {
            Method nearest = manager.getClass().getMethod("findNearestVillage", BlockPos.class, int.class);
            Method remove = manager.getClass().getMethod("removeVillage", int.class);
            int removed = 0;
            for (Optional<?> village = (Optional<?>) nearest.invoke(manager, pos, 96); village.isPresent();
                    village = (Optional<?>) nearest.invoke(manager, pos, 96)) {
                Object id = village.get().getClass().getMethod("getId").invoke(village.get());
                if (!Boolean.TRUE.equals(remove.invoke(manager, id))) {
                    break;
                }
                removed++;
            }
            if (removed > 0 && manager instanceof SavedData data) {
                data.setDirty();
            }
            return removed;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA villages unreachable", failure);
        }
    }
}
