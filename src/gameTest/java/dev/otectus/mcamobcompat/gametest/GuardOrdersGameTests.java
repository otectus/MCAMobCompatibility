package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardReflection;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.OptionalInt;

/**
 * A guard's orders through MCA (0.3.4): MCA's Follow makes a Guard Villagers guard follow the player who gave it
 * though they are no Hero of the Village; an order given on Guard Villagers' own flags shows on MCA's screen; and
 * the person's side of the target mirror never ends the guard's own fight. A hit that was never the guard's -- a
 * sweep reaching its person -- is refused before MCA reacts, while the guard's own hit still reaches MCA.
 */
@GameTestHolder(McaMobCompatTests.CORE)
@PrefixGameTestTemplate(false)
public final class GuardOrdersGameTests {

    private static Difficulty savedDifficulty;
    private static Boolean savedMobSpawning;

    private GuardOrdersGameTests() {
    }

    @BeforeBatch(batch = "guard_follow")
    public static void beforeGuardFollow(ServerLevel level) {
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        GameRules.BooleanValue mobSpawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        if (savedMobSpawning == null) {
            savedMobSpawning = mobSpawning.get();
        }
        mobSpawning.set(false, level.getServer());
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_follow")
    public static void afterGuardFollow(ServerLevel level) {
        if (savedDifficulty != null) {
            level.getServer().setDifficulty(savedDifficulty, true);
            savedDifficulty = null;
        }
        if (savedMobSpawning != null) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(savedMobSpawning, level.getServer());
            savedMobSpawning = null;
        }
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static Mob guard(GameTestHelper h, BlockPos at, boolean noAi) {
        EntityType<?> type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                .getOptional(McaMobCompat.location("guardvillagers", "guard")).orElse(null);
        h.assertTrue(type != null, "Guard Villagers is not installed");
        Mob guard = (Mob) type.create(h.getLevel());
        guard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        guard.setNoAi(noAi);
        guard.setPersistenceRequired();
        guard.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(guard);
        return guard;
    }

    /**
     * A player in the level for this test, who leaves just before its timeout whatever happens: one left behind by a
     * failed test would keep chunks loaded and make far mobs despawn in every batch after it.
     */
    private static ServerPlayer join(GameTestHelper h, String name, Vec3 at, boolean creative, int timeoutTicks) {
        ServerPlayer player = TestPlayers.join(h.getLevel(), name, h.absoluteVec(at), creative);
        h.runAtTickTime(timeoutTicks - 1, () -> TestPlayers.leave(player));
        return player;
    }

    private static Villager person(GameTestHelper h, Mob guard) {
        Villager person = GuardProxy.create(h.getLevel(), guard);
        h.assertTrue(person != null, "No MCA person was made for the guard");
        return person;
    }

    /**
     * In a batch of its own: the guard has its AI, and Guard Villagers' guards attack every hostile mob within reach,
     * another test's zombies included -- and a guard with an enemy fights before it follows.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_follow", timeoutTicks = 400)
    public static void aGuardFollowsItsPlayerWithoutHeroOfTheVillage(GameTestHelper h) {
        floor(h);
        Mob guard = guard(h, new BlockPos(2, 1, 2), false);
        Villager person = person(h, guard);
        ServerPlayer player = join(h, "Captain", new Vec3(12.5D, 1.0D, 12.5D), false, 400);
        player.getAbilities().invulnerable = true;
        h.assertFalse(player.hasEffect(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE), "The player is a hero");
        CharacterCommand.Result[] refused = new CharacterCommand.Result[1];
        ConfigAccess.override(McaMobCompatConfig.SERVER.guardFollowWithoutHero, false,
                () -> refused[0] = CharacterCommandRouter.command(guard, player, CharacterCommand.FOLLOW));
        CharacterCommand.Result result = CharacterCommandRouter.command(guard, player, CharacterCommand.FOLLOW);
        if (refused[0].applied() || !result.applied()) {
            TestPlayers.leave(player);
        }
        h.assertTrue(!refused[0].applied() && "message.mcamobcompat.command.guard_needs_hero".equals(refused[0].reasonKey()),
                "With Guard Villagers' own rule, a Follow it would not carry out was not refused: " + refused[0]);
        h.assertTrue(result.applied(), "Follow was refused: " + result.reasonKey());
        h.succeedWhen(() -> {
            h.assertTrue(guard.distanceTo(player) < 5.0F, "The guard did not come to its player: "
                    + String.format("%.1f", guard.distanceTo(player)) + " blocks away");
            h.assertTrue("FOLLOW".equals(McaBinding.moveState(person).orElse("")),
                    "MCA's screen does not show the guard following: " + McaBinding.moveState(person).orElse("?"));
            TestPlayers.leave(player);
            guard.discard();
            person.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_orders", timeoutTicks = 200)
    public static void anOrderOnGuardVillagersOwnFlagsShowsOnMcasScreen(GameTestHelper h) {
        floor(h);
        Mob guard = guard(h, new BlockPos(5, 1, 5), true);
        Villager person = person(h, guard);
        ServerPlayer player = join(h, "Watcher", new Vec3(8.5D, 1.0D, 8.5D), true, 200);
        // Guard Villagers' own screen: its follow button sets the owner and the flag.
        GuardReflection.setOwnerId(guard, player.getUUID());
        GuardReflection.setPatrolling(guard, false);
        GuardReflection.setFollowing(guard, true);
        h.runAtTickTime(50, () -> {
            h.assertTrue("FOLLOW".equals(McaBinding.moveState(person).orElse("")),
                    "MCA still shows " + McaBinding.moveState(person).orElse("?") + " for a following guard");
            // Its patrol button: hold this spot.
            GuardReflection.setFollowing(guard, false);
            GuardReflection.setPatrolPos(guard, guard.blockPosition());
            GuardReflection.setPatrolling(guard, true);
        });
        h.runAtTickTime(100, () -> {
            h.assertTrue("STAY".equals(McaBinding.moveState(person).orElse("")),
                    "MCA still shows " + McaBinding.moveState(person).orElse("?") + " for a patrolling guard");
            GuardReflection.setPatrolling(guard, false);
        });
        h.runAtTickTime(150, () -> {
            h.assertTrue("MOVE".equals(McaBinding.moveState(person).orElse("")),
                    "MCA still shows " + McaBinding.moveState(person).orElse("?") + " for a released guard");
            TestPlayers.leave(player);
            guard.discard();
            person.discard();
            h.succeed();
        });
    }

    /** In a batch of its own: its zombies would draw in a neighbouring test's guard, and its guard is a defender. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_mirror", timeoutTicks = 120)
    public static void anEmptyPersonNeverEndsTheGuardsFight(GameTestHelper h) {
        floor(h);
        Mob guard = guard(h, new BlockPos(4, 1, 4), true);
        Villager person = person(h, guard);
        Zombie zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 9))));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        h.getLevel().addFreshEntity(zombie);
        guard.setTarget(zombie);
        Zombie[] wanted = new Zombie[1];
        int[] tick = {0};
        h.onEachTick(() -> {
            tick[0]++;
            if (tick[0] >= 10 && tick[0] <= 40) {
                // Something clears the person's target -- a veto on villagers, an add-on, a command -- tick after tick.
                person.setTarget(null);
            }
        });
        h.runAtTickTime(45, () -> {
            h.assertTrue(guard.getTarget() == zombie, "Clearing the person's target ended the guard's own fight");
        });
        h.runAtTickTime(70, () -> {
            h.assertTrue(person.getTarget() == zombie, "The person was not given the guard's target again");
            // An add-on's own order, set on the person and taken up by the guard, may be withdrawn from that side.
            wanted[0] = EntityType.ZOMBIE.create(h.getLevel());
            wanted[0].moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 1, 4))));
            wanted[0].setNoAi(true);
            wanted[0].setPersistenceRequired();
            h.getLevel().addFreshEntity(wanted[0]);
            person.setTarget(wanted[0]);
        });
        h.runAtTickTime(80, () -> {
            h.assertTrue(guard.getTarget() == wanted[0], "An add-on's target on the person did not reach the guard");
            person.setTarget(null);
        });
        h.runAtTickTime(90, () -> {
            h.assertTrue(guard.getTarget() == null, "An add-on could not withdraw its own order");
            guard.discard();
            person.discard();
            zombie.discard();
            wanted[0].discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_orders", timeoutTicks = 60)
    public static void aHitThatWasNeverTheGuardsIsRefusedBeforeMca(GameTestHelper h) {
        floor(h);
        Mob guard = guard(h, new BlockPos(5, 1, 5), true);
        Villager person = person(h, guard);
        ServerPlayer player = join(h, "Swordsman", new Vec3(7.5D, 1.0D, 7.5D), false, 60);
        try {
            OptionalInt before = McaBinding.hearts(person, player.getUUID());
            h.assertFalse(person.hurt(person.damageSources().playerAttack(player), 3.0F),
                    "The guard's person took a sweep meant for something beside it");
            h.assertTrue(McaBinding.hearts(person, player.getUUID()).equals(before), "MCA took hearts for a hit on nobody");
            // The guard's own hit is relayed, and MCA's own reaction to an assault on its person still runs.
            guard.hurt(guard.damageSources().playerAttack(player), 2.0F);
            int after = McaBinding.hearts(person, player.getUUID()).orElse(0);
            h.assertTrue(after < before.orElse(0), "A hit on the guard no longer reaches MCA as an assault: " + after);
        } finally {
            TestPlayers.leave(player);
        }
        guard.discard();
        person.discard();
        h.succeed();
    }
}
