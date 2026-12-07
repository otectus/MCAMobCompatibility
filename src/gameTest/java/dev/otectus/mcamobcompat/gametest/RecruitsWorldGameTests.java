package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.McaEditorBridge;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Villager Recruits and Workers at scale, beside unbridged controls (0.3.1): native combat bridged and not, the
 * server's tick time with 20, 100 and 250 recruits and with 100 workers, bridged and not, and one continuous
 * journey of one person through a native role. A control batch pins {@code mcaCharacters} off for the whole
 * batch ({@code ConfigAccess.pin}) and runs alone. Timings are logged, not asserted: a timing on a shared
 * machine is a measurement, read from the paired runs' lines; what is asserted is the bookkeeping -- one person
 * per actor and one record each, and none for a control -- and that native combat still wins.
 */
@GameTestHolder(McaMobCompatTests.RECRUITS)
@PrefixGameTestTemplate(false)
public final class RecruitsWorldGameTests {

    private static final int PROFILE_WARMUP = 120;
    private static final int PROFILE_SAMPLES = 300;

    private static Difficulty savedDifficulty;

    private RecruitsWorldGameTests() {
    }

    // -------------------------------------------------------------------------------------- batches

    private static void normal(ServerLevel level) {
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        TestPlayers.clearLeftovers(level);
    }

    private static void restore(ServerLevel level) {
        if (savedDifficulty != null) {
            level.getServer().setDifficulty(savedDifficulty, true);
            savedDifficulty = null;
        }
    }

    private static void control(ServerLevel level) {
        normal(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.recruitsCharacters, false);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.workersCharacters, false);
    }

    private static void endControl(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.recruitsCharacters);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.workersCharacters);
        restore(level);
    }

    @BeforeBatch(batch = "recruits_combat")
    public static void beforeCombat(ServerLevel level) {
        normal(level);
    }

    @AfterBatch(batch = "recruits_combat")
    public static void afterCombat(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "recruits_combat_control")
    public static void beforeCombatControl(ServerLevel level) {
        control(level);
    }

    @AfterBatch(batch = "recruits_combat_control")
    public static void afterCombatControl(ServerLevel level) {
        endControl(level);
    }

    @BeforeBatch(batch = "recruits_profile_20")
    public static void beforeProfile20(ServerLevel level) {
        normal(level);
    }

    @AfterBatch(batch = "recruits_profile_20")
    public static void afterProfile20(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "recruits_profile_20_control")
    public static void beforeProfile20Control(ServerLevel level) {
        control(level);
    }

    @AfterBatch(batch = "recruits_profile_20_control")
    public static void afterProfile20Control(ServerLevel level) {
        endControl(level);
    }

    @BeforeBatch(batch = "recruits_profile_100")
    public static void beforeProfile100(ServerLevel level) {
        normal(level);
    }

    @AfterBatch(batch = "recruits_profile_100")
    public static void afterProfile100(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "recruits_profile_100_control")
    public static void beforeProfile100Control(ServerLevel level) {
        control(level);
    }

    @AfterBatch(batch = "recruits_profile_100_control")
    public static void afterProfile100Control(ServerLevel level) {
        endControl(level);
    }

    @BeforeBatch(batch = "recruits_profile_250")
    public static void beforeProfile250(ServerLevel level) {
        normal(level);
    }

    @AfterBatch(batch = "recruits_profile_250")
    public static void afterProfile250(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "recruits_profile_250_control")
    public static void beforeProfile250Control(ServerLevel level) {
        control(level);
    }

    @AfterBatch(batch = "recruits_profile_250_control")
    public static void afterProfile250Control(ServerLevel level) {
        endControl(level);
    }

    // ------------------------------------------------------------------------------------- combat

    /** Four recruits with their own AI against four zombies, bridged: they still win, as natively. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_combat", timeoutTicks = 1400)
    public static void bridgedRecruitsFightAsNativeOnes(GameTestHelper h) {
        combat(h, true);
    }

    /** The control: the same fight with no MCA person behind any recruit. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_combat_control", timeoutTicks = 1400)
    public static void unbridgedRecruitsFightTheSameFight(GameTestHelper h) {
        combat(h, false);
    }

    private static void combat(GameTestHelper h, boolean bridged) {
        arena(h);
        ServerLevel level = h.getLevel();
        List<Mob> recruits = new ArrayList<>();
        List<Zombie> zombies = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Mob recruit = (Mob) RecruitsGameTests.type("recruits:recruit").create(level);
            recruit.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3 + i * 3, 1, 3))));
            RecruitsBinding.initSpawn(recruit);
            recruit.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            level.addFreshEntity(recruit);
            recruits.add(recruit);
            Zombie zombie = EntityType.ZOMBIE.create(level);
            zombie.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3 + i * 3, 1, 12))));
            zombie.setPersistenceRequired();
            level.addFreshEntity(zombie);
            zombies.add(zombie);
        }
        long start = h.getTick();
        h.succeedWhen(() -> {
            long persons = recruits.stream().filter(recruit -> GuardProxy.proxyOf(recruit) != null).count();
            h.assertTrue(zombies.stream().noneMatch(Zombie::isAlive), "The zombies are still standing ("
                    + zombies.stream().filter(Zombie::isAlive).count() + " left, " + persons + " persons)");
            long survivors = recruits.stream().filter(Mob::isAlive).count();
            h.assertTrue(survivors > 0, "Every recruit fell");
            h.assertTrue(bridged ? persons == survivors : persons == 0,
                    (bridged ? "A recruit fought without its person: " : "The control has persons: ") + persons);
            McaMobCompat.LOGGER.info("COMBAT recruits {} won in {} ticks, {} of 4 recruits standing, persons={}",
                    bridged ? "bridged" : "control", h.getTick() - start, survivors, persons);
            recruits.forEach(recruit -> {
                Villager person = GuardProxy.proxyOf(recruit);
                recruit.discard();
                if (person != null) {
                    person.discard();
                }
            });
        });
    }

    // ------------------------------------------------------------------------------------- timing

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_profile_20", timeoutTicks = 700)
    public static void twentyBridgedRecruitsCostLittleTickTime(GameTestHelper h) {
        profile(h, "recruits:recruit", 20, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_profile_20_control", timeoutTicks = 700)
    public static void twentyUnbridgedRecruitsAreTheControl(GameTestHelper h) {
        profile(h, "recruits:recruit", 20, false);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_profile_100", timeoutTicks = 700)
    public static void aHundredBridgedRecruitsCostLittleTickTime(GameTestHelper h) {
        profile(h, "recruits:recruit", 100, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_profile_100_control", timeoutTicks = 700)
    public static void aHundredUnbridgedRecruitsAreTheControl(GameTestHelper h) {
        profile(h, "recruits:recruit", 100, false);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_profile_250", timeoutTicks = 900)
    public static void twoHundredFiftyBridgedRecruitsCostLittleTickTime(GameTestHelper h) {
        profile(h, "recruits:recruit", 250, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_profile_250_control", timeoutTicks = 900)
    public static void twoHundredFiftyUnbridgedRecruitsAreTheControl(GameTestHelper h) {
        profile(h, "recruits:recruit", 250, false);
    }

    /**
     * {@code count} actors of one type with their own AI, bridged or (the control) not, one to a block on a walled
     * floor, and the server's own tick times over three hundred ticks once every person exists.
     */
    static void profile(GameTestHelper h, String type, int count, boolean bridged) {
        arena(h);
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        List<Mob> actors = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BlockPos at = new BlockPos(1 + (i % 14), 1, 1 + (i / 14) % 14);
            Mob mob = (Mob) RecruitsGameTests.type(type).create(level);
            mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)).add(0.0D, (i / 196) * 0.01D, 0.0D));
            RecruitsBinding.initSpawn(mob);
            mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            level.addFreshEntity(mob);
            actors.add(mob);
        }
        long[] samples = new long[PROFILE_SAMPLES];
        int[] taken = new int[1];
        long first = h.getTick() + PROFILE_WARMUP;
        h.onEachTick(() -> {
            long now = h.getTick();
            if (now <= first || taken[0] >= PROFILE_SAMPLES) {
                return;
            }
            long[] times = server.getTickTimesNanos();
            samples[taken[0]++] = times[(server.getTickCount() - 1 + times.length) % times.length];
            if (taken[0] < PROFILE_SAMPLES) {
                return;
            }
            int persons = 0;
            int records = 0;
            int alive = 0;
            GuardIdentityData data = GuardIdentityStore.get(server);
            for (Mob actor : actors) {
                if (!actor.isAlive()) {
                    continue;
                }
                alive++;
                if (GuardProxy.proxyOf(actor) != null) {
                    persons++;
                }
                if (data.find(actor.getUUID()) != null) {
                    records++;
                }
            }
            h.assertTrue(alive == actors.size(), "An actor left the timing run: " + (actors.size() - alive));
            h.assertTrue(bridged ? persons == alive && records == alive : persons == 0 && records == 0,
                    (bridged ? "Not every actor has exactly its person and record: " : "The control has persons or records: ")
                            + persons + " persons, " + records + " records, " + alive + " actors");
            long[] sorted = samples.clone();
            Arrays.sort(sorted);
            double mean = Arrays.stream(samples).average().orElse(0.0D) / 1.0E6D;
            McaMobCompat.LOGGER.info("PROFILE {} {} actors={} persons={} meanTickMs={} medianTickMs={} p95TickMs={} "
                            + "maxTickMs={} records={}", type, bridged ? "bridged" : "control", actors.size(), persons,
                    String.format("%.3f", mean), String.format("%.3f", sorted[sorted.length / 2] / 1.0E6D),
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

    /** A stone floor walled in, the same for every run and its control. */
    private static void arena(GameTestHelper h) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        for (int i = 0; i < 16; i++) {
            for (int y = 1; y <= 3; y++) {
                h.setBlock(new BlockPos(i, y, 0), Blocks.STONE);
                h.setBlock(new BlockPos(i, y, 15), Blocks.STONE);
                h.setBlock(new BlockPos(0, y, i), Blocks.STONE);
                h.setBlock(new BlockPos(15, y, i), Blocks.STONE);
            }
        }
    }

    // ------------------------------------------------------------------------------------ journey

    private static float gene(Villager person) {
        CompoundTag saved = new CompoundTag();
        person.addAdditionalSaveData(saved);
        return saved.contains("gene_size") ? saved.getFloat("gene_size") : saved.getFloat("GeneSize");
    }

    private static void setGene(Villager person, float gene) {
        CompoundTag saved = new CompoundTag();
        person.addAdditionalSaveData(saved);
        saved.putFloat(saved.contains("gene_size") ? "gene_size" : "GeneSize", gene);
        person.readAdditionalSaveData(saved);
    }

    private static CompoundTag editorPayload(Villager person, float gene) {
        CompoundTag data = new CompoundTag();
        person.addAdditionalSaveData(data);
        data.putFloat(data.contains("gene_size") ? "gene_size" : "GeneSize", gene);
        return data;
    }

    /** MCA's own editor save payload, handled as its network hands it over ({@code CharacterGameTests}). */
    private static void editorSave(Villager person, ServerPlayer player, CompoundTag data) {
        try {
            String root = McaBinding.packageRoot().orElseThrow();
            Class<?> type = Class.forName(root + ".network.c2s.VillagerEditorSyncRequest");
            Object request = type.getConstructor(String.class, UUID.class, CompoundTag.class)
                    .newInstance("sync", person.getUUID(), data);
            type.getMethod("handleServer", ServerPlayer.class).invoke(request, player);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static CompoundTag unload(Entity entity) {
        CompoundTag saved = new CompoundTag();
        if (!entity.save(saved)) {
            throw new IllegalStateException("Could not save " + entity);
        }
        entity.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        return saved;
    }

    private static Entity reload(GameTestHelper h, CompoundTag saved) {
        Entity loaded = EntityType.loadEntityRecursive(saved, h.getLevel(), entity -> entity);
        h.assertTrue(loaded != null, "Could not read a saved entity back");
        h.getLevel().addWorldGenChunkEntities(Stream.of(loaded));
        return loaded;
    }

    /**
     * One person's whole journey in one world: a named adult with an edited gene, clothes, a personality, things
     * of their own and hearts with a player is hired by a noble's hire as a recruit, edited in MCA's own editor
     * while serving, promoted to a captain, unloaded and loaded again, and sent home -- and at the end is the same
     * person, with everything that was theirs. (A server restart and a family link are outside one GameTest; see
     * docs/VALIDATION.md.)
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 400)
    public static void onePersonsWholeJourneyThroughARecruitsLife(GameTestHelper h) throws Exception {
        RecruitsGameTests.floor(h);
        ServerPlayer player = RecruitsGameTests.player(h, "Patron");
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(5, 1, 5));
        UUID personId = villager.getUUID();
        villager.setCustomName(Component.literal("Edda"));
        setGene(villager, 0.62F);
        McaBinding.setPersonality(villager, "friendly");
        String clothes = ProxyGameTests.dress(h, villager);
        villager.getInventory().addItem(new ItemStack(Items.BREAD, 3));
        McaBinding.modHearts(villager, player, 6);
        int hearts = McaBinding.hearts(villager, player.getUUID()).orElse(0);
        float edited = gene(villager);

        RecruitsGameTests.nobleHire(h, villager, "recruits:recruit", player);
        Mob recruit = GuardProxy.guardOf(villager);
        h.assertTrue(recruit != null && villager.isInvisible(), "The noble's hire did not enlist the person");
        UUID firstActor = recruit.getUUID();

        // Edited in MCA's own editor while serving, through the editor's session.
        ItemStack editor = new ItemStack(BuiltInRegistries.ITEM.get(McaEditorBridge.EDITOR_ITEM));
        player.setItemInHand(InteractionHand.MAIN_HAND, editor);
        McaEditorBridge.open(player, recruit, villager, InteractionHand.MAIN_HAND);
        editorSave(villager, player, editorPayload(villager, 0.71F));
        h.assertTrue(Math.abs(gene(villager) - 0.71F) < 1.0E-4F, "The editor save while serving was not applied");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);

        // Promoted: the person moves to the captain.
        Class<?> recruitClass = Class.forName("com.talhanation.recruits.entities.AbstractRecruitEntity");
        Class.forName("com.talhanation.recruits.RecruitEvents").getMethod("promoteRecruit", recruitClass, int.class,
                String.class, ServerPlayer.class).invoke(null, recruit, 3, "Edda", player);
        Mob captain = GuardProxy.guardOf(villager);
        h.assertTrue(captain != null && !captain.getUUID().equals(firstActor), "The person was not moved to the captain");
        UUID captainId = captain.getUUID();

        // Unloaded and loaded again, the person first.
        CompoundTag savedPerson = unload(villager);
        CompoundTag savedCaptain = unload(captain);
        Villager[] person = new Villager[1];
        Mob[] actor = new Mob[1];
        h.runAfterDelay(5, () -> {
            person[0] = (Villager) reload(h, savedPerson);
            actor[0] = (Mob) reload(h, savedCaptain);
        });
        h.runAfterDelay(80, () -> {
            h.assertTrue(GuardProxy.proxyOf(actor[0]) == person[0], "The captain and the person did not pair again");
            GuardIdentityData.Entry entry = GuardIdentityStore.get(h.getLevel().getServer()).find(captainId);
            h.assertTrue(entry != null && entry.origin() == CharacterOrigin.ENLISTED_PERSON
                    && entry.state() == CharacterState.ACTIVE && personId.equals(entry.characterUuid()), "The record changed");
            // The captain has its own AI and may have walked off since it loaded: the player walks up to it.
            player.moveTo(actor[0].getX() + 1.0D, actor[0].getY(), actor[0].getZ());
            CharacterTransitions.Outcome home = CharacterTransitions.returnToCivilian(player, actor[0]);
            h.assertTrue(home.done(), "The way home was refused: " + home.messageKey());
            Villager edda = person[0];
            h.assertTrue(actor[0].isRemoved() && edda.isAlive() && !edda.isInvisible() && !GuardProxy.isProxy(edda),
                    "Edda did not come home");
            h.assertTrue(personId.equals(edda.getUUID()) && "Edda".equals(edda.getName().getString()), "Edda is not Edda");
            h.assertTrue(Math.abs(gene(edda) - 0.71F) < 1.0E-4F && edited != gene(edda), "The edit made while serving was lost");
            h.assertTrue(clothes.equals(McaBinding.clothes(edda).orElse("")), "Edda's clothes changed");
            h.assertTrue(McaBinding.hearts(edda, player.getUUID()).orElse(0) == hearts, "Edda's hearts with the player changed");
            h.assertTrue(edda.getInventory().countItem(Items.BREAD) == 3, "Edda's own bread is gone");
            edda.discard();
            h.succeed();
        });
    }
}
