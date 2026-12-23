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
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitsAdapter;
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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Ribbits ({@code -PwithRibbits}) GameTests on Forge 1.20.1: default settings (MCA behavior ON,
 * themed appearance OFF), interaction routing + single-item Amethyst home set, Follow/Stay, all four
 * configuration combinations (including behavior OFF + appearance ON), and save/reload persistence.
 */
@GameTestHolder(McaMobCompatTests.RIBBITS)
@PrefixGameTestTemplate(false)
public final class RibbitsGameTests {

    private RibbitsGameTests() {
    }

    @BeforeBatch(batch = "ribbits_quiet")
    public static void beforeQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "ribbits_quiet")
    public static void afterQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static Mob spawnRibbitByEgg(GameTestHelper h, String eggPath, BlockPos at) {
        ResourceLocation itemId = McaMobCompat.location("ribbits", eggPath);
        Item egg = BuiltInRegistries.ITEM.getOptional(itemId).orElse(null);
        h.assertTrue(egg != null, "Missing spawn egg " + itemId);
        BlockPos absSupport = h.absolutePos(at.below());
        ServerPlayer spawner = TestPlayers.join(h.getLevel(), "RibbitSpawner",
                Vec3.atCenterOf(absSupport.above()), true);
        try {
            ItemStack stack = new ItemStack(egg, 1);
            spawner.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(absSupport), Direction.UP, absSupport, false);
            stack.useOn(new UseOnContext(spawner, InteractionHand.MAIN_HAND, hit));
            List<Mob> found = h.getLevel().getEntitiesOfClass(Mob.class,
                    new AABB(absSupport).inflate(2.5D),
                    e -> RibbitsAdapter.INSTANCE.supports(e));
            h.assertTrue(found.size() == 1, "Expected 1 spawned Ribbit from " + itemId + ", got " + found.size());
            Mob mob = found.get(0);
            mob.setNoAi(true);
            mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            return mob;
        } finally {
            TestPlayers.leave(spawner);
        }
    }

    private static void guardPlayers(List<ServerPlayer> players, Runnable body) {
        try {
            body.run();
        } catch (Throwable failure) {
            players.forEach(TestPlayers::leave);
            throw failure;
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "ribbits_quiet", timeoutTicks = 120)
    public static void defaultExperienceInteractionRoutingAndOrders(GameTestHelper h) {
        floor(h);
        h.assertTrue(RibbitsAdapter.INSTANCE.mcaSocialBehavior(), "Expected Ribbits MCA behavior default ON");
        h.assertTrue(RibbitsAdapter.INSTANCE.appearanceMode() == AppearanceMode.NATIVE,
                "Expected Ribbits themed appearance default OFF");

        Mob merchant = spawnRibbitByEgg(h, "ribbit_merchant_spawn_egg", new BlockPos(6, 1, 6));
        Mob frog = EntityType.FROG.create(h.getLevel());
        h.assertTrue(frog != null, "Vanilla frog missing");
        frog.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 9))));
        frog.setNoAi(true);
        frog.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(frog);

        h.assertTrue(NativeCharacterAdapters.claimant(merchant) == RibbitsAdapter.INSTANCE,
                "Merchant Ribbit not claimed by RibbitsAdapter");
        h.assertTrue(NativeCharacterAdapters.claimant(frog) == null && GuardProxy.create(h.getLevel(), frog) == null,
                "Vanilla Frog must remain unbridged");

        Villager person = GuardProxy.create(h.getLevel(), merchant);
        h.assertTrue(person != null, "No MCA person created for Ribbit");
        GuardProxySync.tick(h.getLevel(), merchant, person);
        h.assertTrue(!McaBinding.isMarkedVisitor(person), "Ribbit should default to RESIDENT");
        h.assertTrue(!RibbitsAdapter.INSTANCE.capabilities(merchant).contains(Capability.MCA_APPEARANCE),
                "MCA_APPEARANCE should be absent while toggle is OFF");
        h.assertTrue(RibbitsAdapter.INSTANCE.tradesNatively(merchant),
                "Merchant Ribbit must report native trading capability");

        ServerPlayer player = TestPlayers.join(h.getLevel(), "RibbitFriend",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 6.0D)), false);
        List<ServerPlayer> players = List.of(player);

        h.runAtTickTime(h.getTick() + 2, () -> guardPlayers(players, () -> {
            // Plain right-click opens MCA menu
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.interactOn(merchant, InteractionHand.MAIN_HAND);
            h.assertTrue(McaBinding.interactingPlayer(person).orElse(null) == player,
                    "Plain click did not open MCA screen on Ribbit");
            McaBinding.stopInteracting(person);

            // Native merchant trade remains reachable via MCA Trade route
            player.closeContainer();
            RibbitsAdapter.INSTANCE.openNativeTrade(player, merchant);
            h.assertTrue(player.containerMenu != player.inventoryMenu,
                    "Native merchant trade menu did not open for Merchant Ribbit");
            player.closeContainer();

            // Hearts & orders work
            McaBinding.modHearts(person, player, 20);
            h.assertTrue(McaBinding.hearts(person, player.getUUID()).orElse(0) == 20, "Hearts did not persist");
            CharacterCommand.Result follow = RibbitsAdapter.INSTANCE.applyCommand(
                    new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, player.getUUID(), 1L),
                    merchant, CharacterCommand.FOLLOW);
            h.assertTrue(follow.applied(), "Follow command failed: " + follow.reasonKey());
            h.assertTrue(RibbitsAdapter.INSTANCE.nativeMovement(merchant)
                    .map(m -> m.command() == CharacterCommand.FOLLOW).orElse(false),
                    "Follow order missing on Ribbit");
        }));

        h.runAtTickTime(h.getTick() + 5, () -> guardPlayers(players, () -> {
            // Distinct tick: crouch + Amethyst Shard consumes at most 1 item
            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.AMETHYST_SHARD, 2));
            player.interactOn(merchant, InteractionHand.MAIN_HAND);
            player.setShiftKeyDown(false);
            h.assertTrue(player.getMainHandItem().getCount() == 1,
                    "Expected Amethyst home-set to consume exactly 1 shard, remaining: "
                            + player.getMainHandItem().getCount());

            TestPlayers.leave(player);
            merchant.discard();
            frog.discard();
            h.succeed();
        }));
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "ribbits_quiet", timeoutTicks = 120)
    public static void allFourConfigCombinationsAndReloadPersistence(GameTestHelper h) {
        floor(h);
        Mob ribbit = spawnRibbitByEgg(h, "ribbit_sorcerer_spawn_egg", new BlockPos(6, 1, 6));
        ribbit.setCustomName(Component.literal("Pippin"));
        UUID actorId = ribbit.getUUID();

        // Combo 1: Behavior OFF, Appearance OFF -> existing world NPC unbridged until enabled
        ConfigAccess.override(McaMobCompatConfig.SERVER.ribbitsMcaCharacters, false, () ->
                ConfigAccess.override(McaMobCompatConfig.SERVER.useRibbitMcaAppearance, false, () -> {
                    h.assertTrue(GuardProxy.create(h.getLevel(), ribbit) == null,
                            "Expected no proxy when both settings are OFF");
                }));

        // Existing NPC gains default MCA behavior (Behavior ON, Appearance OFF) without respawning
        Villager person = GuardProxy.create(h.getLevel(), ribbit);
        h.assertTrue(person != null, "Existing Ribbit failed to gain MCA identity when enabled");
        UUID personId = person.getUUID();
        GuardProxySync.tick(h.getLevel(), ribbit, person);
        ServerPlayer player = TestPlayers.join(h.getLevel(), "RibbitConfig",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 6.0D)), false);
        List<ServerPlayer> players = List.of(player);

        try {
            McaBinding.modHearts(person, player, 35);
            int heartsBefore = McaBinding.hearts(person, player.getUUID()).orElse(0);

            // Combo 2: Behavior ON, Appearance ON
            ConfigAccess.override(McaMobCompatConfig.SERVER.useRibbitMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), ribbit, person);
                Integer flags = ProxyPairs.describePolicy().adapters().get(RibbitsAdapter.INSTANCE.id().toString());
                h.assertTrue(flags != null && (flags & ProxyPairs.Policy.BRIDGES) != 0
                                && (flags & ProxyPairs.Policy.ROUTES) != 0
                                && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0
                                && ProxyPairs.fingerprint(ribbit, person).endsWith("/true/true/0/0/" + h.getLevel().dimension().location()),
                        "Expected social + MCA appearance pair in ON/ON mode");
                h.assertTrue(McaBinding.clothes(person).orElse("").startsWith("mcamobcompat:skins/clothing/ribbit_sorcerer/"),
                        "Expected Sorcerer role outfit, got " + McaBinding.clothes(person).orElse(""));
            });

            // Combo 3: Behavior OFF, Appearance ON
            ConfigAccess.override(McaMobCompatConfig.SERVER.ribbitsMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useRibbitMcaAppearance, true, () -> {
                        GuardProxySync.tick(h.getLevel(), ribbit, person);
                        Integer flags = ProxyPairs.describePolicy().adapters().get(RibbitsAdapter.INSTANCE.id().toString());
                        h.assertTrue(flags != null && (flags & ProxyPairs.Policy.BRIDGES) != 0
                                        && (flags & ProxyPairs.Policy.ROUTES) == 0
                                        && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0
                                        && ProxyPairs.fingerprint(ribbit, person).endsWith("/false/true/0/0/" + h.getLevel().dimension().location()),
                                "Expected visual-only pair in OFF/ON mode");
                        h.assertTrue(McaBinding.isMarkedVisitor(person),
                                "Visual-only proxy must be marked VISITOR");
                        CharacterInfo info = MobCompatibilityAPI.characterInfo(ribbit).orElse(null);
                        h.assertTrue(info != null && info.lifecycle() == CharacterInfo.Lifecycle.SUSPENDED,
                                "Expected SUSPENDED lifecycle when MCA behavior is OFF, got " + info);

                        player.setShiftKeyDown(false);
                        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                        player.interactOn(ribbit, InteractionHand.MAIN_HAND);
                        h.assertTrue(McaBinding.interactingPlayer(person).isEmpty(),
                                "Plain click must not open MCA screen while behavior is OFF");
                    }));

            // Restore defaults -> identity, custom name, and hearts intact!
            GuardProxySync.tick(h.getLevel(), ribbit, person);
            h.assertTrue(McaBinding.hearts(person, player.getUUID()).orElse(0) == heartsBefore,
                    "Hearts lost across config toggles");
            h.assertTrue("Pippin".equals(ribbit.getCustomName() == null ? "" : ribbit.getCustomName().getString()),
                    "Custom name altered by config toggles");

            // Chunk save & reload simulation
            CompoundTag actorTag = new CompoundTag();
            CompoundTag personTag = new CompoundTag();
            h.assertTrue(ribbit.save(actorTag) && person.save(personTag), "Failed to save Ribbit/proxy NBT");
            ribbit.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            person.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);

            Entity loadedActor = EntityType.loadEntityRecursive(actorTag, h.getLevel(), e -> e);
            Entity loadedPerson = EntityType.loadEntityRecursive(personTag, h.getLevel(), e -> e);
            h.assertTrue(loadedActor instanceof Mob && loadedPerson instanceof Villager, "Reload type mismatch");
            h.getLevel().addWorldGenChunkEntities(Stream.of(loadedPerson, loadedActor));
            Mob reloadedMob = (Mob) loadedActor;
            Villager reloadedPerson = (Villager) loadedPerson;
            GuardProxySync.tick(h.getLevel(), reloadedMob, reloadedPerson);
            h.assertTrue(actorId.equals(reloadedMob.getUUID()) && personId.equals(reloadedPerson.getUUID()),
                    "UUID continuity broken after chunk reload");
            h.assertTrue(McaBinding.hearts(reloadedPerson, player.getUUID()).orElse(0) == heartsBefore,
                    "Hearts lost across chunk reload");

            // Unmet visual-only death does not create a DECEASED social record
            Mob unmet = spawnRibbitByEgg(h, "ribbit_nitwit_spawn_egg", new BlockPos(10, 1, 6));
            ConfigAccess.override(McaMobCompatConfig.SERVER.ribbitsMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useRibbitMcaAppearance, true, () -> {
                        Villager visualProxy = GuardProxy.create(h.getLevel(), unmet);
                        h.assertTrue(visualProxy != null, "Expected visual proxy for OFF/ON cleanup test");
                        GuardProxySync.tick(h.getLevel(), unmet, visualProxy);
                        unmet.hurt(h.getLevel().damageSources().genericKill(), 1000.0F);
                        GuardIdentityData.Entry deadEntry = GuardIdentityStore.get(h.getLevel().getServer()).find(unmet.getUUID());
                        h.assertTrue(deadEntry == null || deadEntry.state() != CharacterState.DECEASED,
                                "Unmet visual-only proxy recorded social DECEASED state");
                    }));

            reloadedMob.discard();
            h.succeed();
        } finally {
            TestPlayers.leave(player);
        }
    }
}
