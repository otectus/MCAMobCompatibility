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
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter;
import dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersReflection;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Realm RPG: Sea Dwellers GameTests on NeoForge 1.21.1 ({@code -PwithSeaDwellers}): verifies Mermorph
 * variants ({@code DATA_variant}), exclusions and untouched {@code ocean_dragon} quests, nested bounds,
 * underwater air maintenance on hidden proxies, 1-for-1 barter routing (MCA Trade + Other button), Heart
 * of the Sea conversion guard, {@code seashell_of_random} continuity, live {@code useAquaticMcaAppearance}
 * toggles, underwater Follow/Stay, multiplayer hearts, damage, and lethal cleanup.
 */
@GameTestHolder(McaMobCompatTests.SEA_DWELLERS)
@PrefixGameTestTemplate(false)
public final class SeaDwellersGameTests {

    private SeaDwellersGameTests() {
    }

    @BeforeBatch(batch = "seadwellers_quiet")
    public static void beforeQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "seadwellers_quiet")
    public static void cleanupPlayers(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    private static void guardPlayers(List<ServerPlayer> players, Runnable body) {
        try {
            body.run();
        } catch (Throwable failure) {
            players.forEach(TestPlayers::leave);
            throw failure;
        }
    }

    private static void waterPool(GameTestHelper h) {
        for (int x = 1; x <= 12; x++) {
            for (int z = 1; z <= 12; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                boolean wall = x == 1 || x == 12 || z == 1 || z == 12;
                for (int y = 1; y <= 3; y++) {
                    h.setBlock(new BlockPos(x, y, z), wall ? Blocks.STONE : Blocks.WATER);
                }
                if (wall) {
                    h.setBlock(new BlockPos(x, 4, z), Blocks.STONE);
                }
            }
        }
    }

    private static Mob spawnSeaEntity(GameTestHelper h, String path, BlockPos at, boolean noAi, int variant) {
        ResourceLocation id = McaMobCompat.location("seadwellers", path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null && id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type)),
                id + " is not registered");
        Mob mob = (Mob) type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + id);
        if (variant > 0) {
            setSynchedInt(mob, "DATA_variant", variant);
        }
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        mob.setNoAi(noAi);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    @SuppressWarnings("unchecked")
    private static void setSynchedInt(Entity entity, String fieldName, int value) {
        try {
            EntityDataAccessor<Integer> accessor = (EntityDataAccessor<Integer>) entity.getClass().getField(fieldName).get(null);
            entity.getEntityData().set(accessor, value);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not set " + fieldName + " on " + entity.getClass(), failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static int getSynchedInt(Entity entity, String fieldName) {
        try {
            EntityDataAccessor<Integer> accessor = (EntityDataAccessor<Integer>) entity.getClass().getField(fieldName).get(null);
            Integer val = entity.getEntityData().get(accessor);
            return val == null ? 0 : val;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not read " + fieldName + " on " + entity.getClass(), failure);
        }
    }

    private static Item seaItem(GameTestHelper h, String path) {
        ResourceLocation id = McaMobCompat.location("seadwellers", path);
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        h.assertTrue(item != null && id.equals(BuiltInRegistries.ITEM.getKey(item)), id + " item missing");
        return item;
    }

    private static Villager person(GameTestHelper h, Mob actor) {
        Villager person = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(person != null, "No MCA person created for " + EntityType.getKey(actor.getType()));
        return person;
    }

    private static GuardIdentityData store(GameTestHelper h) {
        return GuardIdentityStore.get(h.getLevel().getServer());
    }

    private static ServerPlayer joinInPool(GameTestHelper h, String name, BlockPos at) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), name, h.absoluteVec(new Vec3(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D)), false);
        player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 400, 0, false, false));
        player.setShiftKeyDown(false);
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        return player;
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
            throw new IllegalStateException("MCA Constraint.allMatching unreachable", failure);
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "seadwellers_quiet", timeoutTicks = 80)
    public static void defaultIntegrationIdentityAirAndExclusions(GameTestHelper h) {
        waterPool(h);
        h.assertTrue(SeaDwellersAdapter.INSTANCE.appearanceMode() == AppearanceMode.NATIVE,
                "Expected default aquatic MCA appearance off");

        Mob worker = spawnSeaEntity(h, "mermorph", new BlockPos(4, 1, 6), true, 1);
        Mob blacksmith = spawnSeaEntity(h, "mermorph", new BlockPos(8, 1, 6), true, 3);
        Mob dragon = spawnSeaEntity(h, "ocean_dragon", new BlockPos(9, 1, 9), true, 0);
        Mob squid = EntityType.SQUID.create(h.getLevel());
        squid.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 9))));
        squid.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(squid);

        h.assertTrue(NativeCharacterAdapters.claimant(worker) == SeaDwellersAdapter.INSTANCE, "Worker not claimed");
        h.assertTrue(NativeCharacterAdapters.claimant(blacksmith) == SeaDwellersAdapter.INSTANCE, "Blacksmith variant not claimed");
        h.assertTrue(NativeCharacterAdapters.claimant(dragon) == null && GuardProxy.create(h.getLevel(), dragon) == null,
                "ocean_dragon must remain unbridged");
        h.assertTrue(NativeCharacterAdapters.claimant(squid) == null && GuardProxy.create(h.getLevel(), squid) == null,
                "Vanilla squid must remain unbridged");

        Villager workerPerson = person(h, worker);
        Villager blacksmithPerson = person(h, blacksmith);
        UUID firstWorkerPersonId = workerPerson.getUUID();
        ServerPlayer dragonQuester = joinInPool(h, "DragonQuester", new BlockPos(8, 1, 9));

        h.runAtTickTime(h.getTick() + 2, () -> guardPlayers(List.of(dragonQuester), () -> {
            GuardProxySync.tick(h.getLevel(), worker, workerPerson);
            GuardProxySync.tick(h.getLevel(), blacksmith, blacksmithPerson);

            h.assertTrue(GuardProxy.create(h.getLevel(), worker) == workerPerson
                    && firstWorkerPersonId.equals(workerPerson.getUUID()),
                    "Duplicate or changed identity across repeated calls/ticks");
            GuardIdentityData.Entry entry = store(h).find(worker.getUUID());
            h.assertTrue(entry != null && "mcamobcompat:sea_dwellers".equals(entry.adapter())
                    && entry.state() == CharacterState.ACTIVE && firstWorkerPersonId.equals(entry.proxyUuid()),
                    "Missing live identity entry for Sea Dweller");
            h.assertTrue(workerPerson.isInvisible() && workerPerson.isNoAi() && workerPerson.isInvulnerable(),
                    "Sea Dweller person not hidden/isolated");
            h.assertTrue(!McaBinding.isMarkedVisitor(workerPerson), "Sea Dweller should be RESIDENT");
            h.assertTrue(workerPerson.getAirSupply() >= workerPerson.getMaxAirSupply() - 2,
                    "Hidden proxy lost air underwater: " + workerPerson.getAirSupply());
            h.assertTrue(workerPerson.getBbWidth() < worker.getBbWidth() && workerPerson.getBbHeight() < worker.getBbHeight(),
                    "Worker proxy hitbox not strictly nested inside actor");
            h.assertTrue(blacksmithPerson.getBbWidth() < blacksmith.getBbWidth() && blacksmithPerson.getBbHeight() < blacksmith.getBbHeight(),
                    "Blacksmith proxy hitbox not strictly nested inside actor");
            h.assertTrue(McaBinding.clothes(workerPerson).orElse("").startsWith("mcamobcompat:skins/clothing/sea_worker/"),
                    "Unexpected worker clothes: " + McaBinding.clothes(workerPerson).orElse(""));
            h.assertTrue(McaBinding.clothes(blacksmithPerson).orElse("").startsWith("mcamobcompat:skins/clothing/sea_blacksmith/"),
                    "Unexpected blacksmith clothes: " + McaBinding.clothes(blacksmithPerson).orElse(""));

            CharacterInfo info = MobCompatibilityAPI.characterInfo(worker).orElse(null);
            h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.SERVICE
                    && info.civilian() && info.questGiver() && SeaDwellersAdapter.INSTANCE.tradesNatively(worker),
                    "Unexpected API CharacterInfo: " + info);

            // Verify Ocean Dragon native quest remains completely untouched
            int questsBefore = getSynchedInt(dragon, "DATA_quests");
            h.assertTrue(questsBefore == 1, "Expected initial Ocean Dragon DATA_quests == 1, got " + questsBefore);
            dragonQuester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COD, 4));
            dragonQuester.interactOn(dragon, InteractionHand.MAIN_HAND);
            h.assertTrue(dragonQuester.getMainHandItem().getCount() == 3,
                    "Ocean Dragon quest did not consume 1 cod (left: " + dragonQuester.getMainHandItem().getCount() + ")");
            h.assertTrue(getSynchedInt(dragon, "DATA_quests") > questsBefore,
                    "Ocean Dragon quest stage did not advance");

            TestPlayers.leave(dragonQuester);
            worker.discard();
            blacksmith.discard();
            dragon.discard();
            squid.discard();
            h.succeed();
        }));
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "seadwellers_quiet", timeoutTicks = 120)
    public static void routingSingleItemBarterConversionGuardAndSeashellContinuity(GameTestHelper h) {
        waterPool(h);
        Mob worker = spawnSeaEntity(h, "mermorph", new BlockPos(6, 1, 6), true, 1);
        Villager person = person(h, worker);
        UUID personId = person.getUUID();

        Villager mcaVillager = ProxyGameTests.mcaVillager(h, new BlockPos(8, 1, 8));
        mcaVillager.setBaby(false);
        mcaVillager.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 400, 0));

        ServerPlayer player = joinInPool(h, "SeaTrader", new BlockPos(5, 1, 6));
        List<ServerPlayer> players = List.of(player);

        h.runAtTickTime(h.getTick() + 2, () -> guardPlayers(players, () -> {
            // 1. Plain click opens MCA screen
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.interactOn(worker, InteractionHand.MAIN_HAND);
            h.assertTrue(McaBinding.interactingPlayer(person).orElse(null) == player,
                    "Plain click did not open MCA screen");
            McaBinding.stopInteracting(person);

            // 2. MCA Trade button eligibility & 1-for-1 barter (stack 8 -> 7, DATA_barter 0 -> 1200)
            if (Hooks.armed(Hooks.MCA_TRADER_CONSTRAINT)) {
                h.assertTrue(constraints(person, player).contains("TRADER"),
                        "MCA Trader constraint missing for Sea Dweller: " + constraints(person, player));
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COD, 8));
            if (Hooks.armed(Hooks.MCA_COMMAND)) {
                mcaCommand(person, player, "trade");
            } else {
                SeaDwellersAdapter.INSTANCE.openNativeTrade(player, worker);
            }
            h.assertTrue(player.getMainHandItem().getCount() == 7,
                    "MCA Trade did not barter 1-for-1 (remaining cod: " + player.getMainHandItem().getCount() + ")");
            h.assertTrue(SeaDwellersReflection.barter(worker).orElse(0) == 1200,
                    "Expected DATA_barter == 1200 after first trade, got " + SeaDwellersReflection.barter(worker));
        }));

        h.runAtTickTime(h.getTick() + 4, () -> guardPlayers(players, () -> {
            // MCA's Other button: the native barter, 1-for-1
            if (Hooks.armed(Hooks.MCA_COMMAND)) {
                mcaCommand(person, player, "mcamobcompat_other");
            } else {
                SeaDwellersAdapter.INSTANCE.openNativeControls(player, worker);
            }
            h.assertTrue(player.getMainHandItem().getCount() == 6,
                    "MCA's Other button did not barter 1-for-1 (remaining cod: " + player.getMainHandItem().getCount() + ")");
            int barter2 = SeaDwellersReflection.barter(worker).orElse(0);
            h.assertTrue(barter2 >= 2390 && barter2 <= 2400,
                    "Expected DATA_barter in 2390..2400 after second trade, got " + barter2);

            // 3. Heart of the Sea conversion block on MCA villager
            h.assertTrue(mcaVillager.isInWaterRainOrBubble(), "Test setup: MCA villager not in water");
            player.moveTo(h.absoluteVec(new Vec3(7.5D, 1.0D, 8.0D)));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HEART_OF_THE_SEA, 2));
            player.interactOn(mcaVillager, InteractionHand.MAIN_HAND);
            h.assertTrue(!mcaVillager.isRemoved() && player.getMainHandItem().getCount() == 2,
                    "Heart of the Sea converted an MCA villager");

            // 4. Seashell of Random variant switch keeps same MCA identity & hearts
            McaBinding.modHearts(person, player, 25);
            int heartsBefore = McaBinding.hearts(person, player.getUUID()).orElse(0);
            String nameBefore = person.getName().getString();
            player.moveTo(h.absoluteVec(new Vec3(5.5D, 1.0D, 6.0D)));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(seaItem(h, "seashell_of_random"), 1));
            player.interactOn(worker, InteractionHand.MAIN_HAND);
            h.assertTrue(player.getMainHandItem().isEmpty(), "seashell_of_random was not consumed");
            int newVariant = SeaDwellersReflection.variant(worker).orElse(0);
            h.assertTrue(newVariant >= 1 && newVariant <= 12, "Unexpected DATA_variant after seashell: " + newVariant);
            GuardProxySync.tick(h.getLevel(), worker, person);
            h.assertTrue(GuardProxy.proxyOf(worker) == person && personId.equals(person.getUUID()),
                    "seashell_of_random lost MCA identity");
            h.assertTrue(nameBefore.equals(person.getName().getString()), "Name changed after seashell");
            h.assertTrue(McaBinding.hearts(person, player.getUUID()).orElse(0) == heartsBefore,
                    "Hearts changed after seashell");

            TestPlayers.leave(player);
            worker.discard();
            mcaVillager.discard();
            h.succeed();
        }));
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "seadwellers_quiet", timeoutTicks = 80)
    public static void liveAquaticAppearanceTogglePreservesIdentityHeartsAndRole(GameTestHelper h) {
        waterPool(h);
        Mob blacksmith = spawnSeaEntity(h, "mermorph", new BlockPos(6, 1, 6), true, 3);
        Villager person = person(h, blacksmith);
        ServerPlayer player = joinInPool(h, "ToggleTester", new BlockPos(5, 1, 6));
        guardPlayers(List.of(player), () -> {
            McaBinding.modHearts(person, player, 40);

            UUID actorUuid = blacksmith.getUUID();
            UUID personUuid = person.getUUID();
            String nameBefore = person.getName().getString();
            String clothesBefore = McaBinding.clothes(person).orElse("");
            int heartsBefore = McaBinding.hearts(person, player.getUUID()).orElse(0);

            h.assertTrue(SeaDwellersAdapter.INSTANCE.appearanceMode() == AppearanceMode.NATIVE,
                    "Expected NATIVE appearance by default");
            h.assertTrue(!SeaDwellersAdapter.INSTANCE.capabilities(blacksmith).contains(Capability.MCA_APPEARANCE),
                    "MCA_APPEARANCE capability exposed while toggle off");

            ConfigAccess.override(McaMobCompatConfig.SERVER.useAquaticMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), blacksmith, person);
                h.assertTrue(SeaDwellersAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA,
                        "Toggle on did not switch adapter appearance mode to MCA");
                h.assertTrue(SeaDwellersAdapter.INSTANCE.capabilities(blacksmith).contains(Capability.MCA_APPEARANCE),
                        "Toggle on did not expose MCA_APPEARANCE capability");
                Integer flags = ProxyPairs.describePolicy().adapters().get(SeaDwellersAdapter.INSTANCE.id().toString());
                h.assertTrue(flags != null && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0,
                        "Policy packet missing MCA_APPEARANCE when toggle on");
                h.assertTrue(GuardProxy.proxyOf(blacksmith) == person && personUuid.equals(person.getUUID())
                        && actorUuid.equals(blacksmith.getUUID()) && SeaDwellersReflection.variant(blacksmith).orElse(0) == 3,
                        "Toggle on changed entity, proxy identity, or variant");
                h.assertTrue(nameBefore.equals(person.getName().getString())
                        && clothesBefore.equals(McaBinding.clothes(person).orElse(""))
                        && McaBinding.hearts(person, player.getUUID()).orElse(0) == heartsBefore,
                        "Toggle on mutated name, outfit, or hearts");
            });

            GuardProxySync.tick(h.getLevel(), blacksmith, person);
            h.assertTrue(SeaDwellersAdapter.INSTANCE.appearanceMode() == AppearanceMode.NATIVE,
                    "Toggle back off did not restore NATIVE mode");
            h.assertTrue(GuardProxy.proxyOf(blacksmith) == person
                    && SeaDwellersReflection.variant(blacksmith).orElse(0) == 3
                    && McaBinding.hearts(person, player.getUUID()).orElse(0) == heartsBefore,
                    "Toggle off lost person, variant, or hearts");

            TestPlayers.leave(player);
            blacksmith.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "seadwellers_quiet", timeoutTicks = 120)
    public static void underwaterFollowStayMultiplayerHeartsAndDeathCleanup(GameTestHelper h) {
        waterPool(h);
        Mob worker = spawnSeaEntity(h, "mermorph", new BlockPos(3, 1, 6), false, 1);
        Villager person = person(h, worker);
        ServerPlayer playerA = joinInPool(h, "SwimmerA", new BlockPos(10, 2, 6));
        List<ServerPlayer> playersA = List.of(playerA);
        double startDistSq = worker.distanceToSqr(playerA);

        guardPlayers(playersA, () -> {
            CharacterCommand.Result follow = SeaDwellersAdapter.INSTANCE.applyCommand(
                    new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, playerA.getUUID(), 1L),
                    worker, CharacterCommand.FOLLOW);
            h.assertTrue(follow.applied(), "Follow command refused: " + follow.reasonKey());
            h.assertTrue(SeaDwellersAdapter.INSTANCE.nativeMovement(worker)
                            .map(m -> m.command() == CharacterCommand.FOLLOW && playerA.getUUID().equals(m.leader()))
                            .orElse(false),
                    "Follow movement state not stored");
        });

        h.runAtTickTime(h.getTick() + 50, () -> guardPlayers(playersA, () -> {
            h.assertTrue(worker.isAlive(), "Worker died underwater while following");
            h.assertTrue(person.getAirSupply() >= person.getMaxAirSupply() - 2,
                    "Proxy air dropped while swimming: " + person.getAirSupply());
            h.assertTrue(worker.distanceToSqr(playerA) < startDistSq - 1.5D,
                    "Mermorph did not swim toward following player (" + worker.distanceToSqr(playerA) + " vs " + startDistSq + ")");

            CharacterCommand.Result stay = SeaDwellersAdapter.INSTANCE.applyCommand(
                    new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, playerA.getUUID(), 2L),
                    worker, CharacterCommand.STAY);
            h.assertTrue(stay.applied(), "Stay command refused");
            h.assertTrue(SeaDwellersAdapter.INSTANCE.nativeMovement(worker)
                    .map(m -> m.command() == CharacterCommand.STAY).orElse(false),
                    "Stay movement state not stored");

            // Post-command trading still works
            playerA.moveTo(worker.position().add(1.0D, 0.0D, 0.0D));
            playerA.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COD, 4));
            SeaDwellersAdapter.INSTANCE.openNativeTrade(playerA, worker);
            h.assertTrue(playerA.getMainHandItem().getCount() == 3,
                    "Original trade broken after underwater Follow/Stay");
            h.assertTrue(SeaDwellersReflection.barter(worker).orElse(0) == 1200,
                    "DATA_barter did not increment after underwater Follow/Stay trade");

            // Multiplayer per-player hearts on single shared identity
            ServerPlayer playerB = joinInPool(h, "SwimmerB", new BlockPos(9, 2, 6));
            List<ServerPlayer> bothPlayers = List.of(playerA, playerB);
            guardPlayers(bothPlayers, () -> {
                McaBinding.modHearts(person, playerA, 30);
                McaBinding.modHearts(person, playerB, 10);
                h.assertTrue(GuardProxy.proxyOf(worker) == person, "Second player created duplicate identity");
                int heartsA = McaBinding.hearts(person, playerA.getUUID()).orElse(0);
                int heartsB = McaBinding.hearts(person, playerB.getUUID()).orElse(0);
                h.assertTrue(heartsA - heartsB == 20, "Independent per-player hearts failed: A=" + heartsA + ", B=" + heartsB);

                // Damage + lethal death cleanup
                float hpBefore = worker.getHealth();
                worker.hurt(h.getLevel().damageSources().playerAttack(playerA), 6.0F);
                h.assertTrue(worker.isAlive() && worker.getHealth() < hpBefore, "Damage did not land on actor");
                h.assertTrue(GuardProxy.proxyOf(worker) == person, "Non-lethal damage unlinked person");

                worker.hurt(h.getLevel().damageSources().genericKill(), 1000.0F);
                h.runAtTickTime(h.getTick() + 2, () -> guardPlayers(bothPlayers, () -> {
                    h.assertTrue(worker.isRemoved() || worker.isDeadOrDying(), "Actor did not die");
                    h.assertTrue(person.isRemoved() || person.isDeadOrDying(), "Hidden proxy did not die with actor");
                    GuardIdentityData.Entry dead = store(h).find(worker.getUUID());
                    h.assertTrue(dead != null && dead.state() == CharacterState.DECEASED,
                            "Death did not mark identity record DECEASED");
                    TestPlayers.leave(playerA);
                    TestPlayers.leave(playerB);
                    h.succeed();
                }));
            });
        }));
    }
}
