package dev.otectus.mcamobcompat.gametest;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterSettlement;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.OperationKind;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.core.Direction;
import net.minecraft.world.level.levelgen.PatrolSpawner;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Vanilla Pillagers and Wandering Traders in the world around them, each against the real thing rather than
 * a placed stand-in: a real raid run wave by wave to its victory, a real patrol spawned by vanilla's own
 * spawner, a captain spawned the way an outpost spawns one -- each beside an unbridged control run of the same
 * mechanics, in a batch of its own with the integration pinned off -- then unloading and reloading in either
 * order, a change of dimension, a departure while the person is not loaded, MCA's own "stay" answer, a settled
 * resident's ordinary MCA life, and what the bridge costs a busy server.
 *
 * <p><b>Controls.</b> A control batch pins its integration off for every thread for the whole batch
 * ({@code ConfigAccess.pin}), which {@code ConfigAccess.override} cannot do across ticks; its
 * {@code @AfterBatch} unpins it however the batch ended. Each control test asserts the same native mechanics
 * as its bridged twin, and both log the measured run (waves, raiders by type, leaders, rewards, store size),
 * so the two can be compared line for line.
 *
 * <p><b>On 1.21.1</b> the same mechanics are checked as this version has them: a raid starts from Raid Omen,
 * and a captain killed outside a raid drops an Ominous Bottle (its own loot table) rather than giving Bad
 * Omen, while a raid's own captain drops none.
 *
 * <p><b>Batches of their own.</b> A raid, a patrol and a timing run change what is around them -- a raid takes
 * every village point within 96 blocks, a captain's reward depends on no raid being near, a timing run must
 * not share ticks -- so each runs alone, and the batches that change the difficulty or the time restore it.
 */
@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class VanillaWorldGameTests {

    /**
     * The land's wait ({@link #RAID_LOAD_WAIT}), then five waves at Normal: each waits out vanilla's 300-tick
     * break, then is checked and fought.
     */
    private static final int RAID_TIMEOUT = 23600;

    /**
     * How far around a raid's village its land is kept ticking, in chunks. A player keeps the land around them
     * ticking (a server's simulation distance); this test server ticks only each test's own chunks, so a wave
     * spawned at their edge could be pushed out of them and stand frozen, never living the ticks that give its
     * Pillagers their people. A wave spawns within 70 blocks of its village; six chunks leave at least 26 more.
     */
    private static final int RAID_TICKING_CHUNKS = 6;

    /** The chunks of a raid's kept land. */
    private static final int RAID_LAND_CHUNKS = (2 * RAID_TICKING_CHUNKS + 1) * (2 * RAID_TICKING_CHUNKS + 1);

    /**
     * How long, in ticks, a raid's village is given for its kept land to start ticking. A test server can place
     * a run's tests far from any earlier run's, where the land is generated first, and it ticks as fast as it
     * can, often in a millisecond: the wait is counted in ticks, and given plenty of them.
     */
    private static final int RAID_LOAD_WAIT = 20000;


    /** How long after its spawn a wave is given to be bridged: the grace, a heartbeat, and slack. */
    private static final int BRIDGE_WAIT = GuardProxy.CREATE_GRACE_TICKS + 40;

    /** Cleanups owed by the batch now running, done by its {@code @AfterBatch} if a test did not get to them. */
    private static final List<Runnable> CLEANUP = new ArrayList<>();

    private static Difficulty savedDifficulty;
    private static Long savedDayTime;
    private static Boolean savedTraderSpawning;
    private static Boolean savedMobSpawning;
    private static Boolean savedPatrolSpawning;

    private VanillaWorldGameTests() {
    }

    // ------------------------------------------------------------------------------------ batches

    @BeforeBatch(batch = "vanilla_raid")
    public static void beforeRaid(ServerLevel level) {
        normal(level);
        noTraderArrivals(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
    }

    @AfterBatch(batch = "vanilla_raid")
    public static void afterRaid(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_raid_control")
    public static void beforeRaidControl(ServerLevel level) {
        normal(level);
        noTraderArrivals(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersEnabled, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.witchesEnabled, false);
        // A raid's Vindicators and Evokers are characters too since 0.3.2: the control bridges none of its raiders.
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersEnabled, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.huntersReturnMcaCharacters, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.valarianConquestMcaCharacters, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.magicRealmsMcaCharacters, false);
        dev.otectus.mcamobcompat.classification.ClassificationCache.invalidate();
    }

    @AfterBatch(batch = "vanilla_raid_control")
    public static void afterRaidControl(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.magicRealmsMcaCharacters);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.valarianConquestMcaCharacters);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.huntersReturnMcaCharacters);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.witchesEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.pillagersEnabled);
        dev.otectus.mcamobcompat.classification.ClassificationCache.invalidate();
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_patrol")
    public static void beforePatrol(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
    }

    @AfterBatch(batch = "vanilla_patrol")
    public static void afterPatrol(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_patrol_control")
    public static void beforePatrolControl(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersEnabled, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersEnabled, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.huntersReturnMcaCharacters, false);
        dev.otectus.mcamobcompat.classification.ClassificationCache.invalidate();
    }

    @AfterBatch(batch = "vanilla_patrol_control")
    public static void afterPatrolControl(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.huntersReturnMcaCharacters);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.pillagersEnabled);
        dev.otectus.mcamobcompat.classification.ClassificationCache.invalidate();
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_profile_pillagers")
    public static void beforeProfilePillagers(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "vanilla_profile_pillagers")
    public static void afterProfilePillagers(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_profile_pillagers_control")
    public static void beforeProfilePillagersControl(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersEnabled, false);
    }

    @AfterBatch(batch = "vanilla_profile_pillagers_control")
    public static void afterProfilePillagersControl(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.pillagersEnabled);
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_profile_traders")
    public static void beforeProfileTraders(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "vanilla_profile_traders")
    public static void afterProfileTraders(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_profile_traders_control")
    public static void beforeProfileTradersControl(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.wanderingTradersEnabled, false);
    }

    @AfterBatch(batch = "vanilla_profile_traders_control")
    public static void afterProfileTradersControl(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.wanderingTradersEnabled);
        restore(level);
    }

    @BeforeBatch(batch = "vanilla_resident")
    public static void beforeResident(ServerLevel level) {
        peaceful(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "vanilla_resident")
    public static void afterResident(ServerLevel level) {
        restore(level);
    }

    @AfterBatch(batch = "vanilla_world")
    public static void afterWorld(ServerLevel level) {
        restore(level);
    }

    /** Normal difficulty for the batch: a five-wave raid, and Pillagers that stay in the world. */
    private static void normal(ServerLevel level) {
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
    }

    /**
     * Peaceful for the batch. This world spawns monsters, and its tests stand underground in the dark: one near a
     * villager would send it running from its bed, which is MCA's own behaviour and not the life under test.
     */
    private static void peaceful(ServerLevel level) {
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
    }

    /**
     * No wandering trader arrives during a raid batch. Vanilla's trader spawner seeks out a village's bell, and a
     * trader arriving in the middle of a raid is a new character the raid's own count of records would charge to it.
     */
    private static void noTraderArrivals(ServerLevel level) {
        GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_DO_TRADER_SPAWNING);
        if (savedTraderSpawning == null) {
            savedTraderSpawning = rule.get();
        }
        rule.set(false, level.getServer());
        GameRules.BooleanValue mobSpawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        if (savedMobSpawning == null) {
            savedMobSpawning = mobSpawning.get();
        }
        mobSpawning.set(false, level.getServer());
        GameRules.BooleanValue patrolSpawning = level.getGameRules().getRule(GameRules.RULE_DO_PATROL_SPAWNING);
        if (savedPatrolSpawning == null) {
            savedPatrolSpawning = patrolSpawning.get();
        }
        patrolSpawning.set(false, level.getServer());
    }

    /** Runs every cleanup a test left owing, and puts the difficulty and the time back. */
    private static void restore(ServerLevel level) {
        List<Runnable> owed = new ArrayList<>(CLEANUP);
        CLEANUP.clear();
        for (Runnable cleanup : owed) {
            try {
                cleanup.run();
            } catch (RuntimeException failure) {
                McaMobCompat.LOGGER.warn("A GameTest cleanup failed", failure);
            }
        }
        if (savedDifficulty != null) {
            level.getServer().setDifficulty(savedDifficulty, true);
            savedDifficulty = null;
        }
        if (savedDayTime != null) {
            level.setDayTime(savedDayTime);
            savedDayTime = null;
        }
        if (savedTraderSpawning != null) {
            level.getGameRules().getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(savedTraderSpawning, level.getServer());
            savedTraderSpawning = null;
        }
        if (savedMobSpawning != null) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(savedMobSpawning, level.getServer());
            savedMobSpawning = null;
        }
        if (savedPatrolSpawning != null) {
            level.getGameRules().getRule(GameRules.RULE_DO_PATROL_SPAWNING).set(savedPatrolSpawning, level.getServer());
            savedPatrolSpawning = null;
        }
    }

    // ---------------------------------------------------------------------------------- fixtures

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, BlockPos relative, boolean noAi) {
        T mob = type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + EntityType.getKey(type));
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        mob.setNoAi(noAi);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return owned(mob);
    }

    private static Villager person(GameTestHelper h, Mob actor) {
        Villager person = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(person != null, "No MCA person was made for " + EntityType.getKey(actor.getType()));
        return owned(person);
    }

    private static ServerPlayer fake(GameTestHelper h, String name) {
        UUID id = UUID.nameUUIDFromBytes(("mcamobcompat-world-" + name).getBytes());
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(id, name));
        player.moveTo(h.absoluteVec(new Vec3(8.5D, 1.0D, 3.5D)));
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        return player;
    }

    /** A real player in the level -- one a raid can make its hero, MCA can follow -- removed again by cleanup. */
    private static ServerPlayer inLevelPlayer(GameTestHelper h, String name, Vec3 relative) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), name, h.absoluteVec(relative), true);
        CLEANUP.add(() -> TestPlayers.leave(player));
        return player;
    }

    /** Owed to the batch's cleanup: discarded however its test ended. */
    private static <T extends Entity> T owned(T entity) {
        CLEANUP.add(() -> {
            if (!entity.isRemoved()) {
                entity.discard();
            }
        });
        return entity;
    }

    private static GuardIdentityData store(GameTestHelper h) {
        return GuardIdentityStore.get(h.getLevel().getServer());
    }

    private static <T extends net.neoforged.bus.api.Event> Consumer<T> listen(Class<T> type, Consumer<T> listener) {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, type, listener);
        CLEANUP.add(() -> NeoForge.EVENT_BUS.unregister(listener));
        return listener;
    }

    /** What a chunk unload does to one entity: it is written out, then removed as unloaded -- never killed. */
    private static CompoundTag unload(Entity entity) {
        CompoundTag saved = new CompoundTag();
        if (!entity.save(saved)) {
            throw new IllegalStateException("Could not save " + entity);
        }
        entity.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        return saved;
    }

    /** What a chunk load does: the saved entity read back and added as loaded from disk. */
    private static Entity reload(GameTestHelper h, CompoundTag saved) {
        Entity loaded = EntityType.loadEntityRecursive(saved, h.getLevel(), entity -> entity);
        h.assertTrue(loaded != null, "Could not read a saved entity back");
        h.getLevel().addWorldGenChunkEntities(Stream.of(loaded));
        return loaded;
    }

    private static long villagersNaming(ServerLevel level, AABB box, UUID actor) {
        return level.getEntitiesOfClass(Villager.class, box, v -> v.isAlive()
                && actor.equals(GuardProxy.linkedGuardUuid(v))).size();
    }

    private static Tag offers(WanderingTrader trader) {
        return trader.saveWithoutId(new CompoundTag()).get("Offers");
    }

    /** The goals a mob is running, by class, for a failure message (the selector is protected; tests run in dev). */
    private static String runningGoals(Mob mob) {
        try {
            java.lang.reflect.Field field = Mob.class.getDeclaredField("goalSelector");
            field.setAccessible(true);
            net.minecraft.world.entity.ai.goal.GoalSelector selector =
                    (net.minecraft.world.entity.ai.goal.GoalSelector) field.get(mob);
            return selector.getAvailableGoals().stream().filter(net.minecraft.world.entity.ai.goal.WrappedGoal::isRunning)
                    .map(goal -> goal.getGoal().getClass().getSimpleName()).toList().toString();
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return "unreadable (" + failure + ")";
        }
    }

    /** Whether a Pillager is patrolling, as it saves itself (the getter is protected). */
    private static boolean patrolling(Mob mob) {
        return mob.saveWithoutId(new CompoundTag()).getBoolean("Patrolling");
    }

    /** The ominous banner, as 1.21 builds it from the registry's banner patterns. */
    private static ItemStack ominousBanner(ServerLevel level) {
        return Raid.getLeaderBannerInstance(level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN));
    }

    private static boolean isBanner(ServerLevel level, ItemStack stack) {
        return ItemStack.matches(stack, ominousBanner(level));
    }

    private static int bannersOnTheGround(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(ItemEntity.class, box, item -> isBanner(level, item.getItem())).size();
    }

    /** 1.21's reward for a captain's death: the Ominous Bottle its own loot table drops for a captain. */
    private static int bottlesOnTheGround(ServerLevel level, AABB box) {
        return level.getEntitiesOfClass(ItemEntity.class, box, item -> item.getItem().is(net.minecraft.world.item.Items.OMINOUS_BOTTLE)).size();
    }

    // -------------------------------------------------------------------------------------- raids

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_raid", timeoutTicks = RAID_TIMEOUT)
    public static void aRealRaidRunsEveryWaveToVictoryWithItsPillagersBridged(GameTestHelper h) {
        raid(h, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_raid_control", timeoutTicks = RAID_TIMEOUT)
    public static void theSameRaidWithoutTheBridgeIsItsControl(GameTestHelper h) {
        raid(h, false);
    }

    /**
     * A raid as the game makes one: a village (a bell whose meeting point a villager would hold), a player
     * carrying Bad Omen, and vanilla's own {@code createOrExtendRaid} -- what the effect calls each tick a
     * player stands in a village. Then every wave vanilla spawns is checked once bridged (or, in the control,
     * left alone) and fought by the player to the end: membership, leaders and their banners, the wave-5
     * ravager's Pillager rider, the raid's own counts and health, nobody choosing a person as a target, every
     * person dying with its Pillager, and the Hero of the Village reward at the victory.
     */
    private static void raid(GameTestHelper h, boolean bridged) {
        ServerLevel level = h.getLevel();
        // A raid spawns its waves on the world's surface, where a village stands; this world keeps its tests
        // underground, and a raider more than 112 blocks from its village leaves the raid. So the village is a
        // platform on the highest ground above this test's own loaded chunks, as a village would be built.
        BlockPos corner = h.absolutePos(BlockPos.ZERO);
        int top = level.getMinBuildHeight();
        for (int x = -4; x < 20; x++) {
            for (int z = -4; z < 20; z++) {
                top = Math.max(top, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                        corner.getX() + x, corner.getZ() + z));
            }
        }
        int platform = Math.min(top, level.getMaxBuildHeight() - 8);
        for (int x = -4; x < 20; x++) {
            for (int z = -4; z < 20; z++) {
                level.setBlock(new BlockPos(corner.getX() + x, platform, corner.getZ() + z), Blocks.STONE.defaultBlockState(), 3);
                for (int y = 1; y <= 4; y++) {
                    level.setBlock(new BlockPos(corner.getX() + x, platform + y, corner.getZ() + z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        BlockPos bell = new BlockPos(corner.getX() + 8, platform + 1, corner.getZ() + 8);
        level.getPoiManager().getInRange(holder -> true, bell, 96,
                net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY)
                .map(net.minecraft.world.entity.ai.village.poi.PoiRecord::getPos)
                .map(BlockPos::immutable)
                .toList()
                .forEach(pos -> level.getPoiManager().remove(pos));
        level.setBlock(bell, Blocks.BELL.defaultBlockState(), 3);
        CLEANUP.add(() -> {
            // The village's claim first, while its point of interest still exists; then the platform.
            if (level.getPoiManager().existsAtPosition(PoiTypes.MEETING, bell)) {
                level.getPoiManager().release(bell);
            }
            level.getPoiManager().remove(bell);
            for (int x = -4; x < 20; x++) {
                for (int z = -4; z < 20; z++) {
                    for (int y = 0; y <= 4; y++) {
                        level.setBlock(new BlockPos(corner.getX() + x, platform + y, corner.getZ() + z), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
        });
        // The village's land ticks as it would around the player standing in it (see RAID_TICKING_CHUNKS).
        ChunkPos village = new ChunkPos(bell);
        List<ChunkPos> forced = new ArrayList<>();
        for (int dx = -RAID_TICKING_CHUNKS; dx <= RAID_TICKING_CHUNKS; dx++) {
            for (int dz = -RAID_TICKING_CHUNKS; dz <= RAID_TICKING_CHUNKS; dz++) {
                if (level.setChunkForced(village.x + dx, village.z + dz, true)) {
                    forced.add(new ChunkPos(village.x + dx, village.z + dz));
                }
            }
        }
        CLEANUP.add(() -> forced.forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, false)));
        ServerPlayer hero = TestPlayers.join(level, bridged ? "RaidHero" : "RaidHeroControl",
                new Vec3(corner.getX() + 8.5D, platform + 1.0D, corner.getZ() + 3.5D), true);
        CLEANUP.add(() -> TestPlayers.leave(hero));
        int storeBefore = store(h).size();
        RaidRun run = new RaidRun(h, level, bridged, hero, bell, storeBefore);
        h.onEachTick(run::tick);
    }

    private static final class RaidRun {
        final GameTestHelper h;
        final ServerLevel level;
        final boolean bridged;
        final ServerPlayer hero;
        final BlockPos bell;
        final int storeBefore;
        final long start;
        final AABB area;
        int stage;
        long ready;
        boolean ticket;
        Raid raid;
        int waves;
        int wave;
        long waveSeen;
        int waveCount;
        boolean riderSeen;
        int leadersKilled;
        int bannersDropped;
        int bottlesDropped;
        int personsMade;
        final Map<Integer, String> compositions = new TreeMap<>();
        final List<Raider> fighting = new ArrayList<>();
        final Map<UUID, Villager> persons = new HashMap<>();
        final List<Object> personDeaths = new ArrayList<>();
        final Map<UUID, String> raiderDeaths = new HashMap<>();

        RaidRun(GameTestHelper h, ServerLevel level, boolean bridged, ServerPlayer hero, BlockPos bell, int storeBefore) {
            this.h = h;
            this.level = level;
            this.bridged = bridged;
            this.hero = hero;
            this.bell = bell;
            this.storeBefore = storeBefore;
            this.start = h.getTick();
            this.area = new AABB(bell).inflate(96.0D);
            listen(LivingDeathEvent.class, event -> {
                if (event.getEntity() instanceof Villager villager && persons.containsValue(villager)) {
                    personDeaths.add(villager.getUUID());
                }
                if (event.getEntity() instanceof Raider raider && raid != null && raider.getCurrentRaid() == raid) {
                    raiderDeaths.put(raider.getUUID(), event.getSource().getMsgId() + " by "
                            + (event.getSource().getEntity() == null ? "nobody" : EntityType.getKey(event.getSource().getEntity().getType()))
                            + " at " + raider.blockPosition() + " (center " + raid.getCenter() + ") tick " + h.getTick());
                }
            });
            // Who takes a raider out of the world without killing it: the first frames that are not the removal itself.
            listen(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent.class, event -> {
                if (event.getEntity() instanceof Raider raider && raid != null && raider.getRemovalReason() == Entity.RemovalReason.DISCARDED
                        && !raiderDeaths.containsKey(raider.getUUID()) && raider.getWave() > 0) {
                    StringBuilder trace = new StringBuilder(EntityType.getKey(raider.getType()) + " discarded at "
                            + raider.blockPosition() + " tick " + h.getTick() + " via");
                    int shown = 0;
                    for (StackTraceElement frame : new Throwable().getStackTrace()) {
                        String name = frame.getClassName();
                        if (name.startsWith("net.neoforged.bus") || name.contains("VanillaWorldGameTests")
                                || name.startsWith("java.") || name.startsWith("jdk.")) {
                            continue;
                        }
                        trace.append(' ').append(name.substring(name.lastIndexOf('.') + 1)).append('.')
                                .append(frame.getMethodName()).append(':').append(frame.getLineNumber());
                        if (++shown >= 10) {
                            break;
                        }
                    }
                    raiderDeaths.put(raider.getUUID(), trace.toString());
                    McaMobCompat.LOGGER.warn("RAID_DISCARD {}", trace);
                }
            });
        }

        void tick() {
            long now = h.getTick();
            switch (stage) {
                case 0 -> {
                    // The village's land ticks first, as it does around the player standing in it. The bell's point
                    // of interest is added by a server task after the block; then a villager's claim makes it a
                    // village point, which is what the game's raid check counts.
                    if (now < start + 2 || !landTicks()) {
                        h.assertTrue(now < start + RAID_LOAD_WAIT, "The village's land never started ticking: "
                                + tickingChunks() + " of " + RAID_LAND_CHUNKS + " chunks after " + (now - start) + " ticks");
                        return;
                    }
                    ready = now;
                    ticket = level.getPoiManager().take(holder -> holder.is(PoiTypes.MEETING),
                            (holder, pos) -> pos.equals(bell), bell, 2).isPresent();
                    h.assertTrue(ticket, "The bell is not a meeting point");
                    stage = 1;
                }
                case 1 -> {
                    if (!level.isVillage(bell)) {
                        h.assertTrue(now < ready + 100, "The bell never made a village");
                        return;
                    }
                    // 1.21: Bad Omen turns into Raid Omen in a village, which starts the raid where the player is.
                    hero.addEffect(new MobEffectInstance(MobEffects.RAID_OMEN, 600, 0));
                    raid = level.getRaids().createOrExtendRaid(hero, hero.blockPosition());
                    h.assertTrue(raid != null && level.isVillage(raid.getCenter()) && raid.getCenter().closerThan(bell, 64.0D),
                            "No raid began at the village");
                    Raid started = raid;
                    CLEANUP.add(started::stop);
                    h.assertTrue(raid.getRaidOmenLevel() == 1, "The raid did not take the player's Raid Omen");
                    hero.removeEffect(MobEffects.RAID_OMEN);
                    waves = raid.getNumGroups(level.getDifficulty());
                    h.assertTrue(waves == 5, "A Normal raid has five waves, not " + waves);
                    stage = 2;
                }
                case 2 -> {
                    // Vanilla's own break between waves, then its own spawn.
                    noPersonIsATarget();
                    if (raid.getGroupsSpawned() <= wave) {
                        h.assertTrue(!raid.isStopped(), "The raid stopped before wave " + (wave + 1));
                        return;
                    }
                    wave = raid.getGroupsSpawned();
                    waveSeen = now;
                    fighting.clear();
                    for (Raider raider : raid.getAllRaiders()) {
                        if (raider.getWave() == wave) {
                            fighting.add(raider);
                        }
                    }
                    h.assertTrue(!fighting.isEmpty(), "Wave " + wave + " brought nobody");
                    stage = 3;
                }
                case 3 -> {
                    noPersonIsATarget();
                    boolean due = now >= waveSeen + BRIDGE_WAIT;
                    if (!due) {
                        return;
                    }
                    // A raider whose chunk was saved and loaded again since the wave spawned starts its ticks over,
                    // and gets its person after the same grace as any actor that loads: it is waited for, not failed.
                    boolean reloaded = bridged && fighting.stream().anyMatch(raider ->
                            (raider instanceof Pillager || raider instanceof net.minecraft.world.entity.monster.Witch)
                                    && raider.isAlive() && GuardProxy.proxyOf(raider) == null
                                    && raider.tickCount < GuardProxy.CREATE_GRACE_TICKS + 25);
                    if (reloaded && now < waveSeen + BRIDGE_WAIT + 200) {
                        return;
                    }
                    checkWave();
                    fightWave();
                    stage = 4;
                }
                case 4 -> {
                    if (raid.getTotalRaidersAlive() > 0 || !personsGone()) {
                        h.assertTrue(now < waveSeen + BRIDGE_WAIT + 200, "Wave " + wave + " did not end: "
                                + raid.getTotalRaidersAlive() + " raiders, persons gone " + personsGone());
                        return;
                    }
                    stage = wave >= waves ? 5 : 2;
                }
                case 5 -> {
                    if (!raid.isVictory()) {
                        h.assertTrue(!raid.isLoss() && !raid.isStopped(), "The raid ended without a victory");
                        return;
                    }
                    finish();
                }
                default -> {
                }
            }
        }

        /** How many chunks of the village's kept land tick their entities. */
        int tickingChunks() {
            ChunkPos village = new ChunkPos(bell);
            int ticking = 0;
            for (int dx = -RAID_TICKING_CHUNKS; dx <= RAID_TICKING_CHUNKS; dx++) {
                for (int dz = -RAID_TICKING_CHUNKS; dz <= RAID_TICKING_CHUNKS; dz++) {
                    ChunkPos chunk = new ChunkPos(village.x + dx, village.z + dz);
                    if (level.isPositionEntityTicking(chunk.getMiddleBlockPosition(bell.getY()))) {
                        ticking++;
                    }
                }
            }
            return ticking;
        }

        /** Every chunk of the village's kept land ticks its entities. */
        boolean landTicks() {
            return tickingChunks() == RAID_LAND_CHUNKS;
        }

        /** A raider never chooses a hidden person, and a person never holds a target. */
        void noPersonIsATarget() {
            if (raid == null) {
                return;
            }
            for (Raider raider : raid.getAllRaiders()) {
                if (raider.getTarget() instanceof Villager target && GuardProxy.isProxy(target)) {
                    throw new IllegalStateException(EntityType.getKey(raider.getType()) + " chose the hidden person "
                            + target.getUUID() + " as its target");
                }
            }
            for (Villager person : persons.values()) {
                h.assertTrue(person.getTarget() == null, "A raider's person holds a target");
            }
        }

        void checkWave() {
            Map<String, Integer> types = new TreeMap<>();
            Raider leader = raid.getLeader(wave);
            h.assertTrue(leader != null && leader.isAlive() && isBanner(level, leader.getItemBySlot(EquipmentSlot.HEAD)),
                    "Wave " + wave + " has no living captain carrying the ominous banner: " + (leader == null ? "none"
                            : EntityType.getKey(leader.getType()) + " alive " + leader.isAlive() + " removed "
                            + leader.getRemovalReason() + " died " + raiderDeaths.get(leader.getUUID())) + "; wave seen at "
                            + waveSeen + ", the wave now " + fighting.stream().map(r -> EntityType.getKey(r.getType()).getPath()
                            + (r.getCurrentRaid() == raid ? "" : "(left the raid)") + (r.isAlive() ? "" : "(gone)") + "@"
                            + r.blockPosition().getY()).toList() + " center " + raid.getCenter() + ", deaths " + raiderDeaths.values());
            float health = 0.0F;
            int alive = 0;
            for (Raider raider : raid.getAllRaiders()) {
                if (raider.isAlive()) {
                    health += raider.getHealth();
                    alive++;
                }
            }
            h.assertTrue(raid.getTotalRaidersAlive() == alive, "The raid counts " + raid.getTotalRaidersAlive()
                    + " raiders, but " + alive + " are alive");
            h.assertTrue(Math.abs(raid.getHealthOfLivingRaiders() - health) < 0.01F,
                    "The raid's health is not its raiders' health");
            for (Raider raider : fighting) {
                types.merge(EntityType.getKey(raider.getType()).getPath(), 1, Integer::sum);
                h.assertTrue(raider.getCurrentRaid() == raid && raider.hasActiveRaid(),
                        "A raider of wave " + wave + " left its raid: " + EntityType.getKey(raider.getType()).getPath()
                                + " alive " + raider.isAlive() + ", removed " + raider.getRemovalReason() + ", at "
                                + raider.blockPosition() + ", " + (int) Math.sqrt(raid.getCenter().distSqr(raider.blockPosition()))
                                + " blocks from the center " + raid.getCenter() + ", in a raid " + (raider.getCurrentRaid() != null)
                                + ", the raid active " + raid.isActive() + (raid.isLoss() ? " and lost" : "")
                                + (raiderDeaths.containsKey(raider.getUUID()) ? ", died " + raiderDeaths.get(raider.getUUID()) : ""));
                if (raider instanceof Ravager ravager && !ravager.getPassengers().isEmpty()) {
                    h.assertTrue(ravager.getPassengers().size() == 1 && ravager.getPassengers().get(0) instanceof Raider rider
                            && rider.getCurrentRaid() == raid, "The ravager's rider is not one raider of the raid: "
                            + ravager.getPassengers());
                    riderSeen |= ravager.getPassengers().get(0) instanceof Pillager;
                }
                // Every raider that is a character: Pillagers and Witches, and since 0.3.2 Vindicators and Evokers.
                if (!(raider instanceof net.minecraft.world.entity.monster.AbstractIllager)
                        && !(raider instanceof net.minecraft.world.entity.monster.Witch)) {
                    continue;
                }
                Villager person = GuardProxy.proxyOf(raider);
                if (bridged) {
                    h.assertTrue(person != null, "A raider of wave " + wave + " has no MCA person " + raider.tickCount
                            + " ticks after it spawned (at " + raider.blockPosition() + ", ticking "
                            + level.isPositionEntityTicking(raider.blockPosition()) + ", removed "
                            + raider.getRemovalReason() + ")");
                    h.assertTrue(person.isInvisible() && person.isInvulnerable() && !person.isPassenger()
                                    && McaBinding.isMarkedVisitor(person) && !McaBinding.hasHomeVillage(person),
                            "A raider's person is not hidden, isolated and homeless: invisible " + person.isInvisible()
                                    + ", invulnerable " + person.isInvulnerable() + ", passenger " + person.isPassenger()
                                    + ", visitor " + McaBinding.isMarkedVisitor(person) + ", home village "
                                    + McaBinding.hasHomeVillage(person) + ", person ticks " + person.tickCount
                                    + ", raider ticks " + raider.tickCount + (raider.isPassenger() ? ", riding "
                                    + EntityType.getKey(raider.getVehicle().getType()) : ""));
                    persons.put(raider.getUUID(), person);
                    personsMade++;
                } else {
                    h.assertTrue(person == null && GuardIdentityStore.record(raider) == null,
                            "The control raid's raider was bridged");
                }
            }
            compositions.put(wave, types + " leader=" + EntityType.getKey(leader.getType()).getPath());
        }

        /** The player fights the wave: the captain first, then everybody else, riders before their mounts. */
        void fightWave() {
            Raider leader = raid.getLeader(wave);
            AABB around = new AABB(leader.blockPosition()).inflate(4.0D);
            int before = bannersOnTheGround(level, around);
            int bottlesBefore = bottlesOnTheGround(level, around);
            leader.hurt(leader.damageSources().playerAttack(hero), 1000.0F);
            h.assertTrue(!leader.isAlive(), "The captain survived");
            leadersKilled++;
            int dropped = bannersOnTheGround(level, around) - before;
            h.assertTrue(dropped == 1, "The captain dropped " + dropped + " ominous banners");
            bannersDropped += dropped;
            // 1.21: a captain's loot table drops its Ominous Bottle only for a captain outside a raid
            // (RaiderPredicate has_raid false), so a raid's captain drops none.
            int bottles = bottlesOnTheGround(level, around) - bottlesBefore;
            h.assertTrue(bottles == 0, "A raid's captain dropped " + bottles + " ominous bottles; on 1.21 only a "
                    + "captain outside a raid drops one");
            bottlesDropped += bottles;
            h.assertTrue(raid.getLeader(wave) == null, "The raid still names a dead captain");
            List<Raider> rest = new ArrayList<>(raid.getAllRaiders());
            rest.sort((a, b) -> Boolean.compare(a.isVehicle(), b.isVehicle()));
            for (Raider raider : rest) {
                if (raider.isAlive()) {
                    raider.hurt(raider.damageSources().playerAttack(hero), 1000.0F);
                }
            }
        }

        boolean personsGone() {
            for (Map.Entry<UUID, Villager> entry : persons.entrySet()) {
                Villager person = entry.getValue();
                if (person.isAlive() && !person.isRemoved()) {
                    return false;
                }
            }
            return true;
        }

        void finish() {
            h.assertTrue(raid.getGroupsSpawned() == waves, "The raid spawned " + raid.getGroupsSpawned() + " waves");
            h.assertTrue(hero.hasEffect(MobEffects.HERO_OF_THE_VILLAGE), "The victory gave no Hero of the Village");
            h.assertTrue(riderSeen, "No ravager carried a Pillager in the final wave");
            h.assertTrue(leadersKilled == waves && bannersDropped == waves && bottlesDropped == 0, "Captains "
                    + leadersKilled + ", banners " + bannersDropped + ", ominous bottles " + bottlesDropped);
            int storeAfter = store(h).size();
            if (bridged) {
                h.assertTrue(personDeaths.size() == personsMade, personsMade + " persons were made and "
                        + personDeaths.size() + " died: each must die once, with its Pillager");
                for (UUID pillager : persons.keySet()) {
                    h.assertTrue(store(h).find(pillager) == null, "A raider nobody met left a record");
                }
            } else {
                h.assertTrue(personsMade == 0, "The control made persons");
            }
            h.assertTrue(storeAfter == storeBefore, "The store grew from " + storeBefore + " to " + storeAfter);
            McaMobCompat.LOGGER.info("RAID {} waves={} {} riderPillager={} captainsKilled={} bannersDropped={} "
                            + "ominousBottles={} heroOfTheVillage={} personsMade={} personDeaths={} store={}->{} land={}t ticks={}",
                    bridged ? "bridged" : "control", raid.getGroupsSpawned(), compositions, riderSeen, leadersKilled,
                    bannersDropped, bottlesDropped, hero.hasEffect(MobEffects.HERO_OF_THE_VILLAGE), personsMade,
                    personDeaths.size(), storeBefore, storeAfter, ready - start, h.getTick() - start);
            raid.stop();
            level.getEntitiesOfClass(ItemEntity.class, area.inflate(0.0D, 256.0D, 0.0D), item -> true).forEach(Entity::discard);
            stage = 6;
            h.succeed();
        }
    }

    // ------------------------------------------------------------------------------------ patrols

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_patrol", timeoutTicks = 1000)
    public static void aRealPatrolKeepsItsCaptainBannerAndMarchWithItsPillagersBridged(GameTestHelper h) {
        patrol(h, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_patrol_control", timeoutTicks = 1000)
    public static void theSamePatrolWithoutTheBridgeIsItsControl(GameTestHelper h) {
        patrol(h, false);
    }

    /**
     * A patrol as vanilla's patrol spawner makes one, through its own member spawn (spawn rules, the loader's
     * spawn check, {@code finalizeSpawn} as a patrol): a captain with the ominous banner and a patrol target,
     * and members it leads. Bridged or not, the same things hold: every member patrols, the captain marches
     * and hands its waypoints on to its members -- nobody counts a hidden person as a patrol companion -- and the
     * captain killed by a player outside any raid gives that player Bad Omen and drops its banner.
     *
     * <p>Vanilla aims a new patrol at a point up to 500 blocks off, whose first waypoint can fall outside the
     * few chunks a GameTest keeps loaded; the captain is given a target thirty blocks on instead, which its own
     * goal then marches to exactly as it would to any other.
     */
    private static void patrol(GameTestHelper h, boolean bridged) {
        floor(h);
        ServerLevel level = h.getLevel();
        List<net.minecraft.world.entity.monster.AbstractIllager> patrol = new ArrayList<>();
        try {
            Method member = PatrolSpawner.class.getDeclaredMethod("spawnPatrolMember", ServerLevel.class,
                    BlockPos.class, RandomSource.class, boolean.class);
            member.setAccessible(true);
            PatrolSpawner spawner = new PatrolSpawner();
            BlockPos[] at = {new BlockPos(8, 1, 4), new BlockPos(6, 1, 4), new BlockPos(10, 1, 4), new BlockPos(8, 1, 2)};
            for (int i = 0; i < at.length; i++) {
                boolean spawned = (boolean) member.invoke(spawner, level, h.absolutePos(at[i]), level.getRandom(), i == 0);
                h.assertTrue(spawned, "Vanilla's patrol spawner refused member " + i);
            }
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Vanilla's patrol member spawn is not reachable", failure);
        }
        AABB box = new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(16, 8, 16);
        patrol.addAll(level.getEntitiesOfClass(net.minecraft.world.entity.monster.AbstractIllager.class, box, Entity::isAlive));
        patrol.forEach(VanillaWorldGameTests::owned);
        h.assertTrue(patrol.size() == 4, "The patrol is " + patrol.size() + " patrol raiders");
        net.minecraft.world.entity.monster.AbstractIllager captain = patrol.stream().filter(Raider::isPatrolLeader).findFirst().orElse(null);
        h.assertTrue(captain != null && isBanner(level, captain.getItemBySlot(EquipmentSlot.HEAD)) && captain.hasPatrolTarget(),
                "The patrol has no captain carrying the banner toward a target");
        for (net.minecraft.world.entity.monster.AbstractIllager member : patrol) {
            h.assertTrue(patrolling(member), "A patrol member is not patrolling");
        }
        captain.setPatrolTarget(captain.blockPosition().offset(0, 0, 30));
        BlockPos target = captain.getPatrolTarget();
        Vec3 origin = captain.position();
        ServerPlayer player = fake(h, bridged ? "PatrolHunter" : "PatrolHunterControl");
        player.removeEffect(MobEffects.BAD_OMEN);
        long start = h.getTick();
        int[] stage = {0};
        long[] led = {0};
        long[] killedAt = {0};
        double[] marched = new double[1];
        Villager[] captainsPerson = new Villager[1];
        AABB[] around = new AABB[1];
        UUID captainId = captain.getUUID();
        h.onEachTick(() -> {
            long now = h.getTick();
            if (stage[0] == 0) {
                // Bridged, every member has its person by now; led, every member has the captain's waypoint.
                boolean ready = now >= start + BRIDGE_WAIT;
                boolean everyoneLed = patrol.stream().filter(p -> p != captain).allMatch(Raider::hasPatrolTarget);
                if (!ready || !everyoneLed) {
                    h.assertTrue(now < start + 600, "The captain did not lead its members: captain at "
                            + captain.blockPosition() + " (from " + BlockPos.containing(origin) + ") toward " + target
                            + ", running " + runningGoals(captain) + ", members led "
                            + patrol.stream().filter(Raider::hasPatrolTarget).count());
                    return;
                }
                led[0] = now - start;
                for (net.minecraft.world.entity.monster.AbstractIllager member : patrol) {
                    h.assertTrue(member.isAlive() && patrolling(member), "A patrol member stopped patrolling");
                    h.assertTrue(member.getCurrentRaid() == null, "A patrol member joined a raid");
                    Villager person = GuardProxy.proxyOf(member);
                    if (bridged) {
                        h.assertTrue(person != null && person.isInvisible() && person.isInvulnerable(),
                                "A patrol member has no hidden person");
                    } else {
                        h.assertTrue(person == null && GuardIdentityStore.record(member) == null,
                                "The control patrol was bridged");
                    }
                }
                h.assertTrue(captain.getPatrolTarget().equals(target), "The captain's target changed");
                marched[0] = captain.position().distanceTo(origin);
                stage[0] = 1;
            } else if (stage[0] == 1) {
                if (captain.position().distanceTo(origin) < 3.0D) {
                    h.assertTrue(now < start + 900, "The captain has not marched: "
                            + String.format("%.1f", captain.position().distanceTo(origin)) + " blocks");
                    return;
                }
                marched[0] = captain.position().distanceTo(origin);
                around[0] = new AABB(captain.blockPosition()).inflate(4.0D);
                captainsPerson[0] = GuardProxy.proxyOf(captain);
                captain.hurt(captain.damageSources().playerAttack(player), 1000.0F);
                h.assertTrue(!captain.isAlive(), "The captain survived");
                int expectedBottles = "irons_artifice:illificer".equals(String.valueOf(BuiltInRegistries.ENTITY_TYPE
                        .getKey(captain.getType()))) ? 0 : 1;
                h.assertTrue(!player.hasEffect(MobEffects.BAD_OMEN)
                                && bottlesOnTheGround(level, around[0]) == expectedBottles,
                        "Killing the patrol captain did not drop its Ominous Bottle (1.21's reward), or gave Bad Omen");
                h.assertTrue(bannersOnTheGround(level, around[0]) == 1, "The captain did not drop its banner");
                stage[0] = 2;
                killedAt[0] = now;
            } else if (stage[0] == 2 && now >= killedAt[0] + 6) {
                if (bridged) {
                    h.assertTrue(captainsPerson[0] != null && (captainsPerson[0].isRemoved() || captainsPerson[0].isDeadOrDying()),
                            "The captain's person outlived it");
                    h.assertTrue(store(h).find(captainId) == null, "A captain nobody met left a record");
                }
                int expectedBottles = "irons_artifice:illificer".equals(String.valueOf(BuiltInRegistries.ENTITY_TYPE
                        .getKey(captain.getType()))) ? 0 : 1;
                McaMobCompat.LOGGER.info("PATROL {} members={} membersLedAfter={}t marched={} ominousBottle={} banner=1",
                        bridged ? "bridged" : "control", patrol.size(), led[0],
                        String.format("%.1f", marched[0]), expectedBottles);
                stage[0] = 3;
                patrol.forEach(Entity::discard);
                level.getEntitiesOfClass(ItemEntity.class, around[0].inflate(8.0D), item -> true).forEach(Entity::discard);
                player.removeEffect(MobEffects.BAD_OMEN);
                h.succeed();
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_patrol", timeoutTicks = 300)
    public static void aCaptainSpawnedAsAnOutpostSpawnsOneIsStillACaptainBridged(GameTestHelper h) {
        outpostCaptain(h, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_patrol_control", timeoutTicks = 300)
    public static void theSameOutpostCaptainWithoutTheBridgeIsItsControl(GameTestHelper h) {
        outpostCaptain(h, false);
    }

    /**
     * An outpost fills itself through its natural spawn table: each Pillager is finalized as a natural spawn,
     * and a few in a hundred become captains, with the banner. This spawns one that way (the captaincy
     * chosen rather than rolled): it keeps the banner and its raid eligibility, it is not made persistent by
     * its person, and killed by a player away from any raid it gives Bad Omen and drops its banner.
     */
    private static void outpostCaptain(GameTestHelper h, boolean bridged) {
        floor(h);
        ServerLevel level = h.getLevel();
        // Vanilla's own roll: natural spawns until one comes out a captain (6 in 100), the rest never added.
        Pillager captain = null;
        int rolled = 0;
        while (captain == null && rolled < 600) {
            Pillager candidate = EntityType.PILLAGER.create(level);
            h.assertTrue(candidate != null, "No Pillager");
            candidate.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 8))));
            EventHooks.finalizeMobSpawn(candidate, level, level.getCurrentDifficultyAt(candidate.blockPosition()),
                    MobSpawnType.NATURAL, null);
            rolled++;
            if (candidate.isPatrolLeader()) {
                captain = candidate;
            }
        }
        h.assertTrue(captain != null, "Vanilla rolled no captain in " + rolled + " natural spawns");
        level.addFreshEntity(captain);
        owned(captain);
        h.assertTrue(isBanner(level, captain.getItemBySlot(EquipmentSlot.HEAD)), "A natural captain has no banner: "
                + captain.getItemBySlot(EquipmentSlot.HEAD) + " " + captain.getItemBySlot(EquipmentSlot.HEAD).getComponents());
        h.assertTrue(captain.canJoinRaid(), "A natural captain cannot join a raid");
        h.assertTrue(!patrolling(captain), "A natural captain patrols");
        ServerPlayer player = fake(h, bridged ? "OutpostHunter" : "OutpostHunterControl");
        player.removeEffect(MobEffects.BAD_OMEN);
        Pillager rolledCaptain = captain;
        h.runAfterDelay(BRIDGE_WAIT, () -> {
            Pillager captain2 = rolledCaptain;
            Villager person = GuardProxy.proxyOf(captain2);
            h.assertTrue(bridged == (person != null), bridged ? "The captain has no person" : "The control was bridged");
            h.assertTrue(!captain2.isPersistenceRequired() && captain2.removeWhenFarAway(16384.0D + 1.0D),
                    "The captain's person changed whether it despawns");
            AABB around = new AABB(captain2.blockPosition()).inflate(4.0D);
            captain2.hurt(captain2.damageSources().playerAttack(player), 1000.0F);
            h.assertTrue(!player.hasEffect(MobEffects.BAD_OMEN) && bottlesOnTheGround(level, around) == 1
                    && bannersOnTheGround(level, around) == 1,
                    "The outpost captain's death did not drop its Ominous Bottle and banner (1.21), or gave Bad Omen");
            McaMobCompat.LOGGER.info("OUTPOST_CAPTAIN {} person={} ominousBottle=1 banner=1", bridged ? "bridged" : "control",
                    person != null);
            level.getEntitiesOfClass(ItemEntity.class, around.inflate(8.0D), item -> true).forEach(Entity::discard);
            player.removeEffect(MobEffects.BAD_OMEN);
            h.succeed();
        });
    }

    // ---------------------------------------------------------------------------- the world around

    /**
     * Unloading and loading back, as chunks do, in both orders. A trader comes back before its person and is
     * left a whole grace period and more without it -- nothing makes a second person -- then the person loads
     * and the pair is whole again. A Pillager's person comes back first and waits, never deleted on a timer,
     * until its Pillager loads. Both pairs are the same people, in the same clothes, with the shop untouched.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_world", timeoutTicks = 400)
    public static void unloadedAndReloadedInEitherOrderTheyAreTheSamePeople(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(4, 1, 5), true);
        trader.getOffers();
        Tag shop = offers(trader);
        Villager traderPerson = person(h, trader);
        Pillager pillager = spawn(h, EntityType.PILLAGER, new BlockPos(11, 1, 5), true);
        Villager raiderPerson = person(h, pillager);
        UUID traderId = trader.getUUID();
        UUID traderPersonId = traderPerson.getUUID();
        UUID pillagerId = pillager.getUUID();
        UUID raiderPersonId = raiderPerson.getUUID();
        String traderClothes = McaBinding.clothes(traderPerson).orElse("");
        String raiderClothes = McaBinding.clothes(raiderPerson).orElse("");
        int traderGeneration = store(h).find(traderId).generation();
        AABB box = new AABB(h.absolutePos(BlockPos.ZERO)).expandTowards(16, 8, 16);

        CompoundTag savedTrader = unload(trader);
        CompoundTag savedTraderPerson = unload(traderPerson);
        CompoundTag savedPillager = unload(pillager);
        CompoundTag savedRaiderPerson = unload(raiderPerson);
        h.assertTrue(store(h).find(traderId).state() == CharacterState.ACTIVE
                && store(h).find(pillagerId).state() == CharacterState.ACTIVE, "Unloading ended a character");

        WanderingTrader[] reloadedTrader = new WanderingTrader[1];
        Villager[] reloadedRaiderPerson = new Villager[1];
        h.runAfterDelay(2, () -> {
            // Order one: the trader first, its person not yet.
            reloadedTrader[0] = (WanderingTrader) reload(h, savedTrader);
            // Order two: the raider's person first, its Pillager not yet.
            reloadedRaiderPerson[0] = (Villager) reload(h, savedRaiderPerson);
        });
        Villager[] reloadedTraderPerson = new Villager[1];
        Pillager[] reloadedPillager = new Pillager[1];
        h.runAfterDelay(2 + GuardProxy.CREATE_GRACE_TICKS + 60, () -> {
            h.assertTrue(reloadedTrader[0].tickCount > GuardProxy.CREATE_GRACE_TICKS,
                    "The reloaded trader has not ticked past its grace");
            h.assertTrue(villagersNaming(level, box, traderId) == 0 && GuardProxy.proxyOf(reloadedTrader[0]) == null,
                    "A trader whose person was not loaded yet was given a new one");
            h.assertTrue(!reloadedRaiderPerson[0].isRemoved() && reloadedRaiderPerson[0].isInvisible(),
                    "A person whose Pillager was not loaded yet was removed or shown");
            reloadedTraderPerson[0] = (Villager) reload(h, savedTraderPerson);
            reloadedPillager[0] = (Pillager) reload(h, savedPillager);
        });
        h.runAfterDelay(2 + GuardProxy.CREATE_GRACE_TICKS + 120, () -> {
            Villager traderNow = GuardProxy.proxyOf(reloadedTrader[0]);
            Villager raiderNow = GuardProxy.proxyOf(reloadedPillager[0]);
            h.assertTrue(traderNow != null && traderNow.getUUID().equals(traderPersonId),
                    "The trader is not paired with its own person again");
            h.assertTrue(raiderNow != null && raiderNow.getUUID().equals(raiderPersonId),
                    "The Pillager is not paired with its own person again");
            h.assertTrue(villagersNaming(level, box, traderId) == 1 && villagersNaming(level, box, pillagerId) == 1,
                    "A character has more than one person");
            h.assertTrue(traderClothes.equals(McaBinding.clothes(traderNow).orElse(""))
                    && raiderClothes.equals(McaBinding.clothes(raiderNow).orElse("")), "A reload rerolled clothes");
            h.assertTrue(shop.equals(offers(reloadedTrader[0])), "A reload changed the trader's offers");
            h.assertTrue(traderNow.isInvisible() && traderNow.isInvulnerable() && McaBinding.isMarkedVisitor(traderNow)
                            && raiderNow.isInvisible() && raiderNow.isInvulnerable() && McaBinding.isMarkedVisitor(raiderNow),
                    "A reloaded person is no longer hidden, isolated and temporary");
            GuardIdentityData.Entry entry = store(h).find(traderId);
            h.assertTrue(entry.state() == CharacterState.ACTIVE && entry.generation() == traderGeneration
                    && traderPersonId.equals(entry.proxyUuid()), "A reload changed the trader's record");
            GuardIdentityData.Entry raider = store(h).find(pillagerId);
            h.assertTrue(raider.state() == CharacterState.ACTIVE && raiderPersonId.equals(raider.proxyUuid()),
                    "A reload changed the Pillager's record");
            reloadedTrader[0].discard();
            reloadedPillager[0].discard();
            h.succeed();
        });
    }

    /**
     * A change of dimension: the trader and the Pillager each arrive in the Nether with the same UUID, and
     * each person follows its own actor there, the same person, still hidden; the shop is the same shop.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_world", timeoutTicks = 600)
    public static void aChangeOfDimensionTakesEachPersonWithItsActor(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(4, 1, 5), true);
        trader.getOffers();
        Tag shop = offers(trader);
        Villager traderPerson = person(h, trader);
        Pillager pillager = spawn(h, EntityType.PILLAGER, new BlockPos(11, 1, 5), true);
        Villager raiderPerson = person(h, pillager);
        UUID traderId = trader.getUUID();
        UUID pillagerId = pillager.getUUID();
        UUID traderPersonId = traderPerson.getUUID();
        UUID raiderPersonId = raiderPerson.getUUID();
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether in the test server");
        nether.setChunkForced(1, 1, true);
        CLEANUP.add(() -> nether.setChunkForced(1, 1, false));
        for (int x = -1; x <= 3; x++) {
            for (int z = -1; z <= 3; z++) {
                nether.getChunk(x, z);
            }
        }
        for (int x = 16; x < 32; x++) {
            for (int z = 16; z < 32; z++) {
                nether.setBlock(new BlockPos(x, 120, z), Blocks.STONE.defaultBlockState(), 3);
                for (int y = 121; y < 124; y++) {
                    nether.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        h.assertTrue(trader.teleportTo(nether, 20.5D, 121.0D, 20.5D, Set.of(), 0.0F, 0.0F)
                && pillager.teleportTo(nether, 26.5D, 121.0D, 26.5D, Set.of(), 0.0F, 0.0F), "Could not change dimension");
        h.succeedWhen(() -> {
            Entity movedTrader = nether.getEntity(traderId);
            Entity movedPillager = nether.getEntity(pillagerId);
            h.assertTrue(movedTrader instanceof WanderingTrader && movedPillager instanceof Pillager,
                    "The actors have not arrived");
            Villager carriedTrader = GuardProxy.proxyOf((Mob) movedTrader);
            Villager carriedRaider = GuardProxy.proxyOf((Mob) movedPillager);
            h.assertTrue(carriedTrader != null && carriedTrader.level() == nether && traderPersonId.equals(carriedTrader.getUUID()),
                    "The trader's person did not follow it, or was replaced");
            h.assertTrue(carriedRaider != null && carriedRaider.level() == nether && raiderPersonId.equals(carriedRaider.getUUID()),
                    "The Pillager's person did not follow it, or was replaced");
            h.assertTrue(carriedTrader.isInvisible() && carriedRaider.isInvisible() && carriedRaider.isInvulnerable(),
                    "A person arrived visible");
            h.assertTrue(shop.equals(offers((WanderingTrader) movedTrader)), "The journey changed the shop");
            h.assertTrue(store(h).find(traderId).state() == CharacterState.ACTIVE
                    && store(h).find(pillagerId).state() == CharacterState.ACTIVE, "The journey ended a character");
            movedTrader.discard();
            movedPillager.discard();
            carriedTrader.discard();
            carriedRaider.discard();
        });
    }

    /**
     * A trader leaves while its person is not loaded: the departure is recorded at once, from the trader's own
     * timer, and owed to that person as an operation -- nothing searches for it or forces a chunk. When exactly
     * that person loads, it is archived once and taken out of the world; it never dies, and the trader never
     * gets another person.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_world", timeoutTicks = 300)
    public static void aDepartureWhileThePersonIsUnloadedFinishesWhenItLoads(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(6, 1, 6), true);
        Villager person = person(h, trader);
        ServerPlayer friend = fake(h, "Correspondent");
        McaBinding.modHearts(person, friend, 4);
        UUID actorId = trader.getUUID();
        UUID personId = person.getUUID();
        List<Object> deaths = new ArrayList<>();
        listen(LivingDeathEvent.class, event -> {
            if (event.getEntity().getUUID().equals(personId)) {
                deaths.add(event);
            }
        });
        CompoundTag savedPerson = unload(person);
        trader.setDespawnDelay(3);
        Villager[] reloaded = new Villager[1];
        h.runAfterDelay(30, () -> {
            h.assertTrue(trader.isRemoved(), "The trader did not leave");
            GuardIdentityData data = store(h);
            GuardIdentityData.Entry entry = data.find(actorId);
            h.assertTrue(entry != null && entry.state() == CharacterState.DEPARTED
                    && entry.departure() == DepartureCause.DEPARTURE && !entry.hasArchive(),
                    "The departure was not recorded from the trader's own timer, or archived without its person");
            GuardIdentityData.Operation owed = data.pendingOperation(OperationKind.FINISH_DEPARTURE, actorId);
            h.assertTrue(owed != null && personId.equals(owed.identity()), "No departure is owed to the unloaded person");
            h.assertTrue(h.getLevel().getEntity(personId) == null, "Something loaded the person");
            reloaded[0] = (Villager) reload(h, savedPerson);
        });
        h.runAfterDelay(30 + 60, () -> {
            GuardIdentityData data = store(h);
            GuardIdentityData.Entry entry = data.find(actorId);
            h.assertTrue(reloaded[0].isRemoved() && reloaded[0].getRemovalReason() == Entity.RemovalReason.DISCARDED,
                    "The person that loaded was not taken out of the world");
            h.assertTrue(deaths.isEmpty(), "The departed person died");
            h.assertTrue(entry != null && entry.state() == CharacterState.DEPARTED && entry.hasArchive()
                    && personId.equals(entry.archive().getUUID("Identity"))
                    && entry.archive().getCompound("Data").contains("Pos"), "The person was not archived once loaded");
            h.assertTrue(data.pendingOperation(OperationKind.FINISH_DEPARTURE, actorId) == null,
                    "The finished departure is still owed");
            h.succeed();
        });
    }

    /**
     * MCA's own "stay" -- the answer MCA reserves for its adventurers -- is offered on MCA's main menu to a
     * player whom a visiting trader's person likes, and to nobody else: not a stranger, not about an ordinary
     * villager or a Pillager's person, not while the trader is trading or in danger, not with settlement
     * switched off. Chosen, it runs MCA's own answer: with no village around, MCA's own "no room" reply, and
     * the visitor stays a visitor.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_world", timeoutTicks = 100)
    public static void mcasOwnStayIsOfferedToAVisitorOnlyWhileItWouldBeHonoured(GameTestHelper h) {
        floor(h);
        h.assertTrue(Hooks.armed(Hooks.MCA_DIALOGUE_ANSWERS), "The MCA dialogue-answers hook did not land: "
                + Hooks.describe());
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(6, 1, 6), true);
        trader.getOffers();
        Villager person = person(h, trader);
        EntityType<?> mcaType = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("mca", "male_villager")).orElseThrow();
        Villager ordinary = owned((Villager) mcaType.create(h.getLevel()));
        ordinary.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 6))));
        ordinary.setNoAi(true);
        h.getLevel().addFreshEntity(ordinary);
        ServerPlayer player = fake(h, "Host");
        ServerPlayer stranger = fake(h, "Passerby");
        player.moveTo(h.absoluteVec(new Vec3(6.5D, 1.0D, 3.5D)));
        stranger.moveTo(h.absoluteVec(new Vec3(7.5D, 1.0D, 3.5D)));
        Object dialogues;
        Method answers;
        Object main;
        try {
            dialogues = Class.forName(McaBinding.packageRoot().orElseThrow() + ".resources.Dialogues")
                    .getMethod("getInstance").invoke(null);
            main = dialogues.getClass().getMethod("getQuestion", String.class).invoke(dialogues, "main");
            h.assertTrue(main != null, "MCA has no main dialogue");
            answers = Arrays.stream(main.getClass().getMethods()).filter(m -> m.getName().equals("getValidAnswers"))
                    .findFirst().orElseThrow();
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's dialogue is not reachable", failure);
        }
        java.util.function.BiFunction<ServerPlayer, Villager, List<?>> ask = (who, villager) -> {
            try {
                return (List<?>) answers.invoke(main, who, villager);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
        };
        h.assertTrue(!ask.apply(stranger, person).contains("stay"), "A stranger was offered to ask a visitor to stay");
        McaBinding.modHearts(person, player, 30);
        McaBinding.modHearts(ordinary, player, 30);
        List<?> offered = ask.apply(player, person);
        h.assertTrue(offered.contains("stay"), "A friend was not offered MCA's own stay: " + offered
                + " (settlement refusal: " + CharacterSettlement.refusal(player, trader, false) + ")");
        h.assertTrue(!offered.contains("hire"), "MCA's mercenary hire came with it: " + offered);
        h.assertTrue(offered.indexOf("stay") < offered.indexOf("chat"), "The answer is not in MCA's own order: " + offered);
        // MCA serializes this list to the client, and MCA 7.7.2's packet filter admits only the list class MCA
        // builds itself: a different one disconnected the player on Talk (0.3.2).
        List<?> plain = ask.apply(player, ordinary);
        h.assertTrue(offered.getClass() == plain.getClass(), "The answers left MCA's own list class: "
                + offered.getClass().getName() + ", MCA builds " + plain.getClass().getName());
        String decoded = dialoguePacketRoundTrip(main, player, person);
        h.assertTrue(decoded == null, "MCA's dialogue packet does not reach the client: " + decoded);
        h.assertTrue(!plain.contains("stay"), "An ordinary villager was asked to stay");
        ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersAllowSettlement, false,
                () -> h.assertTrue(!ask.apply(player, person).contains("stay"), "Offered with settlement off"));
        trader.setTradingPlayer(stranger);
        h.assertTrue(!ask.apply(player, person).contains("stay"), "Offered while the trader is trading");
        trader.setTradingPlayer(null);
        // MCA's own answer, chosen: with no village around, MCA's own refusal for want of room.
        try {
            dialogues.getClass().getMethod("selectAnswer", mcaVillagerClass(), ServerPlayer.class, String.class, String.class)
                    .invoke(dialogues, person, player, "main", "stay");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's dialogue is not reachable", failure);
        }
        h.assertTrue(!trader.isRemoved() && GuardProxy.isProxy(person) && person.isInvisible(),
                "MCA's own no-room answer settled the visitor anyway");
        h.assertTrue(CharacterSettlement.refusal(player, trader, false).endsWith("no_space"), "Expected only want of room");
        // A Pillager in sight puts the trader in danger: nothing is offered then, and nothing for a raider.
        Pillager pillager = spawn(h, EntityType.PILLAGER, new BlockPos(9, 1, 3), true);
        Villager raider = person(h, pillager);
        McaBinding.modHearts(raider, player, 30);
        h.assertTrue(!ask.apply(player, person).contains("stay"), "Offered while the trader is in danger");
        h.assertTrue(!ask.apply(player, raider).contains("stay"), "A raider's person was asked to stay");
        trader.discard();
        pillager.discard();
        ordinary.discard();
        h.succeed();
    }

    @BeforeBatch(batch = "vanilla_settle")
    public static void beforeSettle(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "vanilla_settle")
    public static void afterSettle(ServerLevel level) {
        restore(level);
    }

    /**
     * The whole of MCA's own way to keep a visitor: a house MCA itself recognises (an enclosed room with a bed,
     * found by MCA's own building scan) makes a village with room, the player is in it as MCA records players,
     * the visitor's person likes them, and MCA's own "stay" is offered. MCA's agreeing answer sends its
     * {@code stay_in_village} command; for a player, not an operator, that settles the trader through every
     * check, and MCA then gives the new resident its home in that village through its own residency.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_settle", timeoutTicks = 200)
    public static void mcasOwnStaySettlesAVisitorWhereMcaFindsRoom(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        Object manager = villageManager(level);
        BlockPos inside = h.absolutePos(new BlockPos(6, 1, 6));
        // MCA adds a house to any village within 64 blocks of it. This test world is kept from run to run, and so
        // are MCA's villages in it, each keeping on its roll the residents whose bodies an earlier run removed:
        // the house makes a village of its own, as on fresh land, and leaves none behind.
        clearVillages(manager, inside);
        CLEANUP.add(() -> {
            clearVillages(manager, inside);
            for (BlockPos poi : List.of(h.absolutePos(new BlockPos(5, 1, 6)), h.absolutePos(new BlockPos(5, 1, 7)))) {
                level.getPoiManager().remove(poi);
                level.setBlock(poi, Blocks.AIR.defaultBlockState(), 3);
            }
        });
        // A house: stone walls and roof around a 3 x 3 room, a door, and a bed inside.
        for (int x = 4; x <= 8; x++) {
            for (int z = 4; z <= 8; z++) {
                for (int y = 1; y <= 4; y++) {
                    boolean shell = x == 4 || x == 8 || z == 4 || z == 8 || y == 4;
                    h.setBlock(new BlockPos(x, y, z), shell ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
        h.setBlock(new BlockPos(6, 1, 4), Blocks.OAK_DOOR.defaultBlockState());
        h.setBlock(new BlockPos(6, 2, 4), Blocks.OAK_DOOR.defaultBlockState().setValue(
                net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        h.setBlock(new BlockPos(5, 1, 6), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                .setValue(BedBlock.PART, BedPart.FOOT));
        h.setBlock(new BlockPos(5, 1, 7), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                .setValue(BedBlock.PART, BedPart.HEAD));
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(10, 1, 6), true);
        Villager person = person(h, trader);
        ServerPlayer player = fake(h, "Host" + UUID.randomUUID().toString().substring(0, 6));
        player.moveTo(h.absoluteVec(new Vec3(11.5D, 1.0D, 6.5D)));
        String root = McaBinding.packageRoot().orElseThrow();
        Object building;
        try {
            // MCA's own building scan: (pos, enforce, strict) on the 7.6 line, (pos) where that is the only form.
            Method scan = Arrays.stream(manager.getClass().getMethods())
                    .filter(m -> m.getName().equals("processBuilding") && m.getParameterCount() == 3).findFirst().orElse(null);
            building = scan != null ? scan.invoke(manager, inside, true, false)
                    : manager.getClass().getMethod("processBuilding", BlockPos.class).invoke(manager, inside);
            Object saved = Class.forName(root + ".server.world.data.PlayerSaveData").getMethod("get", ServerPlayer.class)
                    .invoke(null, player);
            saved.getClass().getMethod("updateLastSeenVillage", manager.getClass(), ServerPlayer.class).invoke(saved, manager, player);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's villages are not reachable", failure);
        }
        h.assertTrue(McaBinding.villageHasSpace(person, player).orElse(false),
                "MCA found no village with room around the house (its building scan said " + building + ")");
        McaBinding.modHearts(person, player, 20);
        h.assertTrue(CharacterSettlement.refusal(player, trader, false).isEmpty(),
                "A liked visitor with room was still refused: " + CharacterSettlement.refusal(player, trader, false));
        UUID personId = person.getUUID();
        // Select MCA's "stay" dialogue answer through Dialogues#selectAnswer: on MCA 7.8+ this re-validates
        // constraints and would silently reject "stay" unless our hook admits it; either it settles directly
        // or records asked_to_stay on the random fail roll.
        try {
            Object dialogues = Class.forName(root + ".resources.Dialogues").getMethod("getInstance").invoke(null);
            dialogues.getClass().getMethod("selectAnswer", mcaVillagerClass(), ServerPlayer.class, String.class, String.class)
                    .invoke(dialogues, person, player, "main", "stay");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's dialogue is not reachable", failure);
        }
        CompoundTag afterDialogue = new CompoundTag();
        person.addAdditionalSaveData(afterDialogue);
        boolean asked = afterDialogue.getCompound("longTermMemory").getAllKeys().stream()
                .anyMatch(key -> key.startsWith("asked_to_stay"))
                || afterDialogue.getCompound("long_term_memory").getAllKeys().stream()
                .anyMatch(key -> key.startsWith("asked_to_stay"));
        h.assertTrue(trader.isRemoved() || asked,
                "MCA's Dialogues#selectAnswer rejected or ignored the admitted \"stay\" answer");
        if (!trader.isRemoved()) {
            // If the dialogue rolled stay.fail, invoke MCA's agreeing command deterministically.
            try {
                Object interactions = person.getClass().getMethod("getInteractions").invoke(person);
                interactions.getClass().getMethod("handle", ServerPlayer.class, String.class)
                        .invoke(interactions, player, "stay_in_village");
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("MCA's command handler is not reachable", failure);
            }
        }
        h.assertTrue(trader.isRemoved() && !person.isRemoved() && personId.equals(person.getUUID()),
                "MCA's own stay did not settle the visitor as the same person");
        h.assertTrue(!GuardProxy.isProxy(person) && !person.isInvisible() && !person.isNoAi() && !McaBinding.isMarkedVisitor(person),
                "The settled person is still a hidden visitor");
        h.succeedWhen(() -> h.assertTrue(McaBinding.hasHomeVillage(person),
                "MCA did not give the new resident a home in the village"));
    }

    /** MCA's village manager for {@code level}. */
    private static Object villageManager(ServerLevel level) {
        try {
            return Class.forName(McaBinding.packageRoot().orElseThrow() + ".server.world.data.VillageManager")
                    .getMethod("get", ServerLevel.class).invoke(null, level);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's villages are not reachable", failure);
        }
    }

    /** Removes every MCA village whose border, widened past MCA's own 64-block reach, takes in {@code pos}. */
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
            throw new IllegalStateException("MCA's villages are not reachable", failure);
        }
    }

    private static Class<?> mcaVillagerClass() throws ClassNotFoundException {
        return Class.forName(McaBinding.packageRoot().orElseThrow() + ".entity.VillagerEntityMCA");
    }

    /**
     * Builds MCA's own answer packet for {@code question}, as MCA does on Talk, encodes it and decodes it the way a
     * client does. Null when it arrives offering "stay", or when this MCA has no typed decode (before 7.7.2 MCA
     * read its packets with no class filter, and NeoForge MCA writes them with a stream codec, so there is
     * nothing to check); otherwise what went wrong.
     */
    private static String dialoguePacketRoundTrip(Object question, ServerPlayer player, Villager person) {
        String root = McaBinding.packageRoot().orElseThrow();
        Class<?> response;
        Class<?> message;
        Method decode;
        try {
            response = Class.forName(root + ".network.s2c.InteractionDialogueResponse");
            message = Class.forName(root + ".cobalt.network.Message");
            decode = message.getMethod("decode", net.minecraft.network.FriendlyByteBuf.class, Class.class);
        } catch (ReflectiveOperationException untyped) {
            return null;
        }
        try {
            java.lang.reflect.Constructor<?> create = Arrays.stream(response.getConstructors())
                    .filter(c -> c.getParameterCount() == 3).findFirst().orElseThrow();
            Object packet = create.newInstance(question, player, person);
            net.minecraft.network.FriendlyByteBuf buffer =
                    new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
            message.getMethod("encode", net.minecraft.network.FriendlyByteBuf.class).invoke(packet, buffer);
            Object received = decode.invoke(null, buffer, response);
            Object answers = response.getField("answers").get(received);
            return answers instanceof List<?> list && list.contains("stay") ? null : "arrived as " + answers;
        } catch (java.lang.reflect.InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            return cause + (cause != null && cause.getCause() != null ? " caused by " + cause.getCause() : "");
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return failure.toString();
        }
    }

    // ----------------------------------------------------------------------------- resident life

    /**
     * A settled visitor lives as any MCA villager does, with nothing hidden: it follows a player on MCA's own
     * order, walking with its own legs; it takes a workplace and the profession it gives; it claims a bed and
     * sleeps in it at night; and MCA's own wedding ring marries it to the player who gives it.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_resident", timeoutTicks = 2400)
    public static void aSettledResidentLivesAnOrdinaryMcaLife(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        if (savedDayTime == null) {
            savedDayTime = level.getDayTime();
        }
        level.setDayTime(1000L);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(4, 1, 4), true);
        Villager person = person(h, trader);
        ServerPlayer player = inLevelPlayer(h, "Neighbour", new Vec3(13.5D, 1.0D, 13.5D));
        CharacterSettlement.Outcome settled = CharacterSettlement.settle(fake(h, "Mayor"), trader, true);
        h.assertTrue(settled.done(), "Could not settle the visitor: " + settled.messageKey());
        h.assertTrue(!person.isNoAi() && !person.isInvisible() && !GuardProxy.isProxy(person), "The resident is still hidden");
        UUID residentId = person.getUUID();
        LifeRun life = new LifeRun(h, level, person, player);
        h.onEachTick(life::tick);
        CLEANUP.add(() -> {
            if (!person.isRemoved()) {
                person.discard();
            }
            for (BlockPos poi : List.of(h.absolutePos(new BlockPos(2, 1, 10)),
                    h.absolutePos(new BlockPos(5, 1, 12)), h.absolutePos(new BlockPos(5, 1, 13)))) {
                level.getPoiManager().remove(poi);
                level.setBlock(poi, Blocks.AIR.defaultBlockState(), 3);
            }
        });
        McaMobCompat.debug("Resident {} settled for the life test", residentId);
    }

    private static final class LifeRun {
        final GameTestHelper h;
        final ServerLevel level;
        final Villager resident;
        final ServerPlayer player;
        final long start;
        int stage;
        long since;
        double startDistance;
        String report = "";

        LifeRun(GameTestHelper h, ServerLevel level, Villager resident, ServerPlayer player) {
            this.h = h;
            this.level = level;
            this.resident = resident;
            this.player = player;
            this.start = h.getTick();
        }

        void tick() {
            long now = h.getTick();
            switch (stage) {
                case 0 -> {
                    // Following, on MCA's own order, with its own legs.
                    startDistance = resident.distanceTo(player);
                    h.assertTrue(command("follow"), "MCA did not take the order");
                    since = now;
                    stage = 1;
                }
                case 1 -> {
                    double distance = resident.distanceTo(player);
                    if (distance > 3.5D) {
                        h.assertTrue(now < since + 400, "The resident did not follow: " + String.format("%.1f", distance)
                                + " blocks away after " + (now - since) + " ticks, move state "
                                + McaBinding.moveState(resident).orElse("?"));
                        return;
                    }
                    report += "followed " + String.format("%.1f->%.1f", startDistance, distance) + " in " + (now - since) + "t; ";
                    McaMobCompat.LOGGER.info("RESIDENT_LIFE progress: {}", report);
                    command("move");
                    // A workplace and a bed beside it: what any villager claims for itself.
                    h.setBlock(new BlockPos(2, 1, 10), Blocks.LECTERN);
                    BlockPos foot = new BlockPos(5, 1, 12);
                    h.setBlock(foot, Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                            .setValue(BedBlock.PART, BedPart.FOOT));
                    h.setBlock(foot.south(), Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.SOUTH)
                            .setValue(BedBlock.PART, BedPart.HEAD));
                    since = now;
                    stage = 2;
                }
                case 2 -> {
                    String profession = String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(
                            resident.getVillagerData().getProfession()));
                    if (!"minecraft:librarian".equals(profession)) {
                        h.assertTrue(now < since + 900, "The resident took no workplace: still " + profession);
                        return;
                    }
                    report += "took the lectern as " + profession + " in " + (now - since) + "t; ";
                    McaMobCompat.LOGGER.info("RESIDENT_LIFE progress: {}", report);
                    since = now;
                    level.setDayTime(13000L);
                    stage = 3;
                }
                case 3 -> {
                    if (!resident.isSleeping()) {
                        if (now >= since + 900) {
                            var home = resident.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.HOME);
                            h.fail("The resident did not sleep at night (home " + home + ", bed "
                                    + home.map(pos -> level.getBlockState(pos.pos()).getOptionalValue(BedBlock.OCCUPIED)
                                    .map(occupied -> occupied ? "occupied" : "free").orElse("gone")).orElse("none")
                                    + ", activity " + resident.getBrain().getActiveNonCoreActivity().orElse(null)
                                    + ", day time " + level.getDayTime() + ", difficulty " + level.getDifficulty()
                                    + ", monsters near " + level.getEntitiesOfClass(net.minecraft.world.entity.monster.Monster.class,
                                    resident.getBoundingBox().inflate(16.0D)).stream().map(m -> EntityType.getKey(m.getType()).getPath()).toList()
                                    + ")");
                        }
                        return;
                    }
                    report += "slept at night after " + (now - since) + "t; ";
                    McaMobCompat.LOGGER.info("RESIDENT_LIFE progress: {}", report);
                    level.setDayTime(1000L);
                    resident.stopSleeping();
                    marry();
                    stage = 4;
                }
                default -> {
                }
            }
        }

        void marry() {
            Object handler;
            try {
                ItemStack ring = new ItemStack(BuiltInRegistries.ITEM.get(McaMobCompat.location("mca", "wedding_ring")));
                h.assertTrue(!ring.isEmpty(), "No wedding ring");
                Object config = Class.forName(McaBinding.packageRoot().orElseThrow() + ".Config").getMethod("getInstance").invoke(null);
                int required = config.getClass().getField("marriageHeartsRequirement").getInt(config);
                // The test player never went through MCA's Destiny screen, so it has no MCA gender for MCA's own
                // attraction check; that check, which has nothing to do with this bridge, is set aside for the ring.
                java.lang.reflect.Field genderField = config.getClass().getField("enableGenderCheckForPlayers");
                boolean genderCheck = genderField.getBoolean(config);
                genderField.setBoolean(config, false);
                CLEANUP.add(() -> {
                    try {
                        genderField.setBoolean(config, genderCheck);
                    } catch (IllegalAccessException ignored) {
                        // a public field
                    }
                });
                McaBinding.modHearts(resident, player, required + 10);
                player.setItemInHand(InteractionHand.MAIN_HAND, ring);
                h.assertTrue(command("gift"), "MCA did not take the gift");
                Object relationships = resident.getClass().getMethod("getRelationships").invoke(resident);
                boolean married = (boolean) relationships.getClass().getMethod("isMarried").invoke(relationships);
                h.assertTrue(married && player.getMainHandItem().isEmpty(), "MCA's wedding ring did not marry the resident"
                        + " (ring " + player.getMainHandItem() + ")");
                report += "married with MCA's wedding ring (" + required + " hearts required)";
                genderField.setBoolean(config, genderCheck);
                handler = relationships;
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("MCA's relationships are not reachable", failure);
            }
            McaMobCompat.LOGGER.info("RESIDENT_LIFE {} {}", resident.getUUID(), report);
            McaMobCompat.debug("Relationships {}", handler);
            resident.discard();
            h.succeed();
        }

        boolean command(String command) {
            try {
                Object interactions = resident.getClass().getMethod("getInteractions").invoke(resident);
                Method handle = interactions.getClass().getMethod("handle", ServerPlayer.class, String.class);
                return (boolean) handle.invoke(interactions, player, command);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("MCA's command handler is not reachable", failure);
            }
        }
    }

    // ---------------------------------------------------------------------------------- profiling

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_profile_pillagers", timeoutTicks = 600)
    public static void manyBridgedPillagersCostLittleTickTime(GameTestHelper h) {
        profile(h, EntityType.PILLAGER, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_profile_pillagers_control", timeoutTicks = 600)
    public static void theSamePillagersWithoutTheBridgeAreTheControl(GameTestHelper h) {
        profile(h, EntityType.PILLAGER, false);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_profile_traders", timeoutTicks = 600)
    public static void manyBridgedTradersCostLittleTickTime(GameTestHelper h) {
        profile(h, EntityType.WANDERING_TRADER, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_profile_traders_control", timeoutTicks = 600)
    public static void theSameTradersWithoutTheBridgeAreTheControl(GameTestHelper h) {
        profile(h, EntityType.WANDERING_TRADER, false);
    }

    private static final int PROFILE_ACTORS = 48;
    private static final int PROFILE_WARMUP = 120;
    private static final int PROFILE_SAMPLES = 300;

    /**
     * A busy world of one kind, with their own AI: forty-eight actors, bridged or (the control) not, and the
     * server's own tick times over three hundred ticks once every person exists. Logged, not asserted: a
     * timing on a shared machine is a measurement, and its comparison is read from the two runs' lines. What
     * is asserted is the bridge's bookkeeping: exactly one person per actor, and a store that holds one record
     * each and no more.
     */
    private static void profile(GameTestHelper h, EntityType<? extends Mob> type, boolean bridged) {
        floor(h);
        // Walled in, the same for both runs: forty-eight mobs with their own AI wander, and nothing past the
        // floor whose ticks are measured -- the world beyond the test's cleared margin -- belongs in the run.
        for (int i = 0; i < 16; i++) {
            for (int y = 1; y <= 3; y++) {
                h.setBlock(new BlockPos(i, y, 0), Blocks.STONE);
                h.setBlock(new BlockPos(i, y, 15), Blocks.STONE);
                h.setBlock(new BlockPos(0, y, i), Blocks.STONE);
                h.setBlock(new BlockPos(15, y, i), Blocks.STONE);
            }
        }
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        List<Mob> actors = new ArrayList<>();
        // How an actor that leaves the run died, for the failure to say.
        Map<UUID, String> deaths = new HashMap<>();
        listen(LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof Mob mob && actors.contains(mob)) {
                deaths.put(mob.getUUID(), event.getSource().getMsgId() + " by " + (event.getSource().getEntity() == null
                        ? "nobody" : EntityType.getKey(event.getSource().getEntity().getType())) + " at "
                        + h.relativePos(mob.blockPosition()) + " at tick " + h.getTick());
            }
        });
        for (int i = 0; i < PROFILE_ACTORS; i++) {
            BlockPos at = new BlockPos(1 + (i % 7) * 2, 1, 1 + (i / 7) * 2);
            Mob mob = type.create(level);
            h.assertTrue(mob != null, "Could not create " + EntityType.getKey(type));
            mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
            EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                    MobSpawnType.MOB_SUMMONED, null);
            if (mob instanceof WanderingTrader trader) {
                trader.setDespawnDelay(48000);
            }
            level.addFreshEntity(mob);
            actors.add(owned(mob));
        }
        long[] samples = new long[PROFILE_SAMPLES];
        int[] taken = new int[1];
        long first = h.getTick() + PROFILE_WARMUP;
        h.onEachTick(() -> {
            long now = h.getTick();
            if (now <= first || taken[0] >= PROFILE_SAMPLES) {
                return;
            }
            // The tick just finished, as the server measured it.
            long[] times = server.getTickTimesNanos();
            samples[taken[0]++] = times[(server.getTickCount() - 1 + times.length) % times.length];
            if (taken[0] < PROFILE_SAMPLES) {
                return;
            }
            int persons = 0;
            int records = 0;
            for (Mob actor : actors) {
                h.assertTrue(actor.isAlive(), "An actor left the timing run: " + actor.getRemovalReason() + ", died "
                        + deaths.getOrDefault(actor.getUUID(), "unseen") + ", last hurt by "
                        + actor.getLastDamageSource() + ", players in the level " + level.players().stream()
                        .map(player -> player.getGameProfile().getName() + "@" + player.blockPosition()).toList());
                Villager person = GuardProxy.proxyOf(actor);
                if (person != null) {
                    persons++;
                    h.assertTrue(villagersNaming(level, actor.getBoundingBox().inflate(8.0D), actor.getUUID()) == 1,
                            "An actor has more than one person");
                }
                if (store(h).find(actor.getUUID()) != null) {
                    records++;
                }
            }
            h.assertTrue(bridged ? persons == actors.size() : persons == 0,
                    (bridged ? "Not every actor has a person: " : "The control has persons: ") + persons);
            h.assertTrue(records == (bridged ? actors.size() : 0), "The store holds " + records + " records for "
                    + actors.size() + " actors");
            long[] sorted = samples.clone();
            Arrays.sort(sorted);
            double mean = Arrays.stream(samples).average().orElse(0.0D) / 1.0E6D;
            McaMobCompat.LOGGER.info("PROFILE {} {} actors={} persons={} meanTickMs={} medianTickMs={} p95TickMs={} "
                            + "maxTickMs={} records={}", EntityType.getKey(type).getPath(), bridged ? "bridged" : "control",
                    actors.size(), persons, String.format("%.3f", mean), String.format("%.3f", sorted[sorted.length / 2] / 1.0E6D),
                    String.format("%.3f", sorted[(int) (sorted.length * 0.95D)] / 1.0E6D),
                    String.format("%.3f", sorted[sorted.length - 1] / 1.0E6D), records);
            for (Mob actor : actors) {
                Villager person = GuardProxy.proxyOf(actor);
                actor.discard();
                if (person != null) {
                    person.discard();
                }
            }
            h.succeed();
        });
    }
}
