package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.api.MobRole;
import dev.otectus.mcamobcompat.api.event.CharacterIdentityCreatedEvent;
import dev.otectus.mcamobcompat.api.event.CharacterInteractEvent;
import dev.otectus.mcamobcompat.api.event.GuardInteractEvent;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.combat.CombatRelations;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsAdapter;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsPolicy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.bus.api.Event;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Villager Recruits at parity with Guard Villagers (0.3.1), with real recruits and Recruits' own rules: a
 * recruit defends an MCA villager on its own terms -- its stance, held fire, ownership -- and never against an
 * order its owner gave; the friendly-fire veto is the server's choice and leaves a raid and a defence alone; a
 * restrained person's recruit is held through Recruits' own hold and given its order back; a law-enforcement
 * recruit takes up MCA: Crime's pursuit; a nameplate follows its own option; a patrol member passes through as a
 * visitor and, when Recruits despawns it, leaves no trace unless somebody knew them; a recruit's click is offered
 * to the addon suite; and factions at war still fight while a stray arrow spares a villager. Runs with
 * {@code -PwithRecruits}.
 */
@GameTestHolder(McaMobCompatTests.RECRUITS)
@PrefixGameTestTemplate(false)
public final class RecruitsParityGameTests {

    private static final String ROOT = "com.talhanation.recruits.";

    private RecruitsParityGameTests() {
    }

    // -------------------------------------------------------------------------------------- batches

    @BeforeBatch(batch = "recruits_law")
    public static void beforeLaw(ServerLevel level) {
        ConfigAccess.pin(McaMobCompatConfig.SERVER.recruitsLawEnforcement, true);
    }

    @AfterBatch(batch = "recruits_law")
    public static void afterLaw(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.recruitsLawEnforcement);
    }

    @BeforeBatch(batch = "recruits_names")
    public static void beforeNames(ServerLevel level) {
        ConfigAccess.pin(McaMobCompatConfig.SERVER.recruitsShowNameTag, true);
    }

    @AfterBatch(batch = "recruits_names")
    public static void afterNames(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.recruitsShowNameTag);
    }

    private static Difficulty raidSavedDifficulty;
    private static Object activeRaidTargetWatch;

    @BeforeBatch(batch = "recruits_raid")
    public static void beforeRaid(ServerLevel level) {
        if (raidSavedDifficulty == null) {
            raidSavedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "recruits_raid")
    public static void afterRaid(ServerLevel level) {
        if (activeRaidTargetWatch != null) {
            stop(activeRaidTargetWatch);
            activeRaidTargetWatch = null;
        }
        if (raidSavedDifficulty != null) {
            level.getServer().setDifficulty(raidSavedDifficulty, true);
            raidSavedDifficulty = null;
        }
        TestPlayers.clearLeftovers(level);
    }

    @BeforeBatch(batch = "recruits_raid_control")
    public static void beforeRaidControl(ServerLevel level) {
        ConfigAccess.pin(McaMobCompatConfig.SERVER.recruitsCharacters, false);
        beforeRaid(level);
    }

    @AfterBatch(batch = "recruits_raid_control")
    public static void afterRaidControl(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.recruitsCharacters);
        afterRaid(level);
    }

    // ----------------------------------------------------------------------------------- helpers

    /** A recruit of this type at a spot, initialised by Recruits, hired by {@code owner} if given, without AI. */
    static Mob recruit(GameTestHelper h, String id, BlockPos at, ServerPlayer owner) {
        Mob mob = (Mob) RecruitsGameTests.type(id).create(h.getLevel());
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        RecruitsBinding.initSpawn(mob);
        if (owner != null) {
            List<Object> groups = RecruitsBinding.playerGroups(owner);
            h.assertTrue(!groups.isEmpty() && RecruitsBinding.handleRecruiting(owner, groups.get(0), mob),
                    "Recruits refused the hire of " + id);
        }
        mob.setNoAi(true);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    static Object invoke(Object target, String name, Class<?>[] types, Object... args) {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Method method = type.getDeclaredMethod(name, types);
                method.setAccessible(true);
                return method.invoke(target, args);
            } catch (NoSuchMethodException next) {
                type = type.getSuperclass();
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(name + " failed", failure);
            }
        }
        throw new IllegalStateException(name + " is not a member of " + target.getClass());
    }

    /** Recruits' own stance order: 0 neutral, 1 aggressive, 2 raid, 3 passive. */
    static void stance(Mob recruit, int stance) {
        invoke(recruit, "setAggroState", new Class<?>[]{int.class}, stance);
    }

    /** Recruits' own ranged-fire order; false is the owner's "hold fire". */
    static void rangedFire(Mob recruit, boolean on) {
        invoke(recruit, "setShouldRanged", new Class<?>[]{boolean.class}, on);
    }

    static void despawnTimer(Mob recruit, int ticks) {
        try {
            Field field = Class.forName(ROOT + "entities.AbstractRecruitEntity").getField("despawnTimer");
            field.setInt(recruit, ticks);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Recruits' despawn timer is not reachable", failure);
        }
    }

    /**
     * Recruits' own despawn check, run until it removes the recruit: it removes an unowned recruit whose timer
     * ran out, with no player in its no-despawn distance, on a one-in-eight-hundred roll.
     */
    static void despawnAsRecruitsDoes(GameTestHelper h, Mob recruit) {
        despawnTimer(recruit, 0);
        for (int i = 0; i < 40000 && !recruit.isRemoved(); i++) {
            invoke(recruit, "recruitCheckDespawn", new Class<?>[0]);
        }
        h.assertTrue(recruit.isRemoved(), "Recruits' own despawn check never removed the recruit");
    }

    /** Recruits' own diplomacy between two factions (team names): ALLY, NEUTRAL or ENEMY. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void relation(ServerLevel level, String team, String other, String status) {
        try {
            Object manager = Class.forName(ROOT + "FactionEvents").getField("recruitsDiplomacyManager").get(null);
            Class statusType = Class.forName(ROOT + "world.RecruitsDiplomacyManager$DiplomacyStatus");
            Object value = Enum.valueOf(statusType, status);
            manager.getClass().getMethod("setRelation", String.class, String.class, statusType, ServerLevel.class)
                    .invoke(manager, team, other, value, level);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Recruits' diplomacy is not reachable", failure);
        }
    }

    private static <T extends Event> Consumer<T> listen(Class<T> type, Consumer<T> listener) {
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, true, type, listener);
        return listener;
    }

    private static void stop(Object listener) {
        NeoForge.EVENT_BUS.unregister(listener);
    }

    private static GuardIdentityData store(GameTestHelper h) {
        return GuardIdentityStore.get(h.getLevel().getServer());
    }

    private static Villager quietVillager(GameTestHelper h, BlockPos at) {
        Villager villager = ProxyGameTests.mcaVillager(h, at);
        villager.setNoAi(true);
        return villager;
    }

    private static void hurtBy(Villager villager, ServerPlayer player) {
        villager.invulnerableTime = 0;
        villager.hurt(villager.level().damageSources().playerAttack(player), 0.5F);
        villager.setHealth(villager.getMaxHealth());
    }

    private static void clear(Mob... mobs) {
        for (Mob mob : mobs) {
            mob.setTarget(null);
        }
    }

    // ------------------------------------------------------------------------------ village defence

    /**
     * A recruit beside an attacked MCA villager is alerted, as a guard is -- but only on Recruits' own terms:
     * a neutral recruit answers a wolf, which its stance would never pick on its own; a passive one (the owner's
     * order not to fight), one holding fire and a raiding one stay out of it; nobody answers with
     * {@code protectMcaVillagers} off; a player is a threat only under {@code retaliateAgainstPlayers}, and
     * never the recruits' own owner.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 120)
    public static void aRecruitDefendsAnMcaVillagerOnItsOwnTerms(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Villager villager = quietVillager(h, new BlockPos(5, 1, 5));
        ServerPlayer owner = RecruitsGameTests.player(h, "Marshal");
        ServerPlayer stranger = RecruitsGameTests.player(h, "Brawler");
        Mob neutral = recruit(h, "recruits:recruit", new BlockPos(8, 1, 5), owner);
        Mob second = recruit(h, "recruits:recruit_shieldman", new BlockPos(9, 1, 8), owner);
        Mob passive = recruit(h, "recruits:recruit", new BlockPos(2, 1, 5), owner);
        Mob holdFire = recruit(h, "recruits:bowman", new BlockPos(5, 1, 8), owner);
        Mob raider = recruit(h, "recruits:recruit", new BlockPos(5, 1, 2), owner);
        Wolf wolf = EntityType.WOLF.create(h.getLevel());
        wolf.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 1, 2))));
        wolf.setNoAi(true);
        h.getLevel().addFreshEntity(wolf);
        h.runAtTickTime(5, () -> {
            stance(passive, RecruitsPolicy.PASSIVE);
            rangedFire(holdFire, false);
            stance(raider, RecruitsPolicy.RAID);
            Mob[] all = {neutral, second, passive, holdFire, raider};
            // Only an idle recruit is ever alerted, and a recruit's own AI may have picked a target of its own in these
            // five ticks (natural spawning is on in the test world): start every check from idle recruits.
            clear(all);

            // A player, by default: never.
            hurtBy(villager, stranger);
            for (Mob mob : all) {
                h.assertTrue(mob.getTarget() != stranger, "A recruit was set on a player without retaliateAgainstPlayers");
            }
            clear(all);
            // With the option: the defending recruits answer -- and never against their own owner.
            ConfigAccess.override(McaMobCompatConfig.SERVER.recruitsRetaliateAgainstPlayers, true, () -> hurtBy(villager, owner));
            for (Mob mob : all) {
                h.assertTrue(mob.getTarget() != owner, "A recruit was set on its own owner");
            }
            clear(all);
            ConfigAccess.override(McaMobCompatConfig.SERVER.recruitsRetaliateAgainstPlayers, true, () -> hurtBy(villager, stranger));
            h.assertTrue(neutral.getTarget() == stranger && second.getTarget() == stranger,
                    "The neutral recruits did not answer a player's attack with retaliateAgainstPlayers on");
            h.assertTrue(passive.getTarget() != stranger && holdFire.getTarget() != stranger && raider.getTarget() != stranger,
                    "A passive, hold-fire or raiding recruit was pulled into the fight");
            clear(all);

            // A wolf: nobody with the option off; the defending recruits with it on, the rest not.
            ConfigAccess.override(McaMobCompatConfig.SERVER.recruitsProtectMcaVillagers, false, () -> wolf.setTarget(villager));
            for (Mob mob : all) {
                h.assertTrue(mob.getTarget() != wolf, "A recruit answered with protectMcaVillagers off");
            }
            clear(all);
            wolf.setTarget(null);
            wolf.setTarget(villager);
            h.assertTrue(neutral.getTarget() == wolf && second.getTarget() == wolf,
                    "A neutral recruit beside an attacked MCA villager was not alerted");
            h.assertTrue(passive.getTarget() != wolf, "A passive recruit was pulled into a fight");
            h.assertTrue(holdFire.getTarget() != wolf, "A recruit holding fire was pulled into a fight");
            h.assertTrue(raider.getTarget() != wolf, "A raiding recruit was sent to defend a villager");
            for (Mob mob : all) {
                mob.discard();
            }
            wolf.discard();
            villager.discard();
            h.succeed();
        });
    }

    /**
     * Recruits' own "attack what the owner attacks" -- a recruit choosing an MCA villager its owner struck -- is
     * Recruits' behaviour by default and cancelled with {@code [recruits] preventFriendlyFire}; with it on, the
     * owner's raid stance and a defence (the villager attacking the owner) still stand.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void theFriendlyFireVetoIsTheServersChoice(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Villager villager = quietVillager(h, new BlockPos(5, 1, 5));
        ServerPlayer owner = RecruitsGameTests.player(h, "Hothead");
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(8, 1, 5), owner);
        h.runAtTickTime(5, () -> {
            hurtBy(villager, owner);
            recruit.setTarget(villager);
            h.assertTrue(recruit.getTarget() == villager, "By default Recruits' own behaviour was changed");
            recruit.setTarget(null);

            ConfigAccess.override(McaMobCompatConfig.SERVER.recruitsPreventFriendlyFire, true, () -> recruit.setTarget(villager));
            h.assertTrue(recruit.getTarget() == null, "preventFriendlyFire did not stop the recruit joining its owner's fight");

            stance(recruit, RecruitsPolicy.RAID);
            ConfigAccess.override(McaMobCompatConfig.SERVER.recruitsPreventFriendlyFire, true, () -> recruit.setTarget(villager));
            h.assertTrue(recruit.getTarget() == villager, "The veto overrode the owner's raid order");
            recruit.setTarget(null);
            stance(recruit, RecruitsPolicy.NEUTRAL);

            villager.setTarget(owner);
            ConfigAccess.override(McaMobCompatConfig.SERVER.recruitsPreventFriendlyFire, true, () -> recruit.setTarget(villager));
            h.assertTrue(recruit.getTarget() == villager, "The veto stopped a recruit defending its owner");
            recruit.discard();
            villager.discard();
            h.succeed();
        });
    }

    /**
     * A restrained person's recruit is put on Recruits' own hold and given back the order it had -- unless its owner
     * gave it a new one meanwhile, which stands.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void aRestrainedRecruitIsHeldThroughItsOwnHold(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Jailer");
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), owner);
        h.runAtTickTime(5, () -> {
            RecruitsBinding.setFollowState(recruit, 1);
            RecruitsAdapter.INSTANCE.holdForRestraint(recruit, true);
            h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == 2, "The restrained recruit was not held");
            RecruitsAdapter.INSTANCE.holdForRestraint(recruit, true);
            h.assertTrue(RecruitsAdapter.INSTANCE.heldForRestraint(recruit), "The hold was not recorded on the recruit");
            RecruitsAdapter.INSTANCE.holdForRestraint(recruit, false);
            h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == 1 && !RecruitsAdapter.INSTANCE.heldForRestraint(recruit),
                    "The recruit did not get its follow order back");

            RecruitsAdapter.INSTANCE.holdForRestraint(recruit, true);
            RecruitsBinding.setFollowState(recruit, 0);
            RecruitsAdapter.INSTANCE.holdForRestraint(recruit, false);
            h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == 0, "The release overwrote the owner's newer order");
            recruit.discard();
            h.succeed();
        });
    }

    /** With {@code lawEnforcement} on, MCA: Crime's pursuit -- a target on the person -- reaches the recruit, within its orders. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_law", timeoutTicks = 200)
    public static void aLawEnforcementRecruitPursuesAWantedPlayer(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Constable");
        ServerPlayer wanted = RecruitsGameTests.player(h, "Wanted");
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), owner);
        Mob passive = recruit(h, "recruits:recruit", new BlockPos(9, 1, 5), owner);
        h.runAtTickTime(50, () -> {
            stance(passive, RecruitsPolicy.PASSIVE);
            Villager person = GuardProxy.proxyOf(recruit);
            Villager passivePerson = GuardProxy.proxyOf(passive);
            h.assertTrue(person != null && passivePerson != null, "The recruits have no persons yet");
            h.assertTrue("mca:guard".equals(net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION
                    .getKey(person.getVillagerData().getProfession()).toString()), "A law-enforcement recruit's person is no guard");
            h.assertTrue(RecruitsAdapter.INSTANCE.capabilities(recruit).contains(dev.otectus.mcamobcompat.character.Capability.ADDON_TARGETS),
                    "The capability does not say add-on targets reach it");
            // As MCA: Crime orders a responder after a wanted player: a target on the villager it can see.
            person.setTarget(wanted);
            passivePerson.setTarget(wanted);
            h.assertFalse(RecruitsAdapter.INSTANCE.acceptsAddonTarget(recruit, owner), "A recruit would pursue its own owner");
        });
        h.runAtTickTime(60, () -> {
            h.assertTrue(recruit.getTarget() == wanted, "The recruit did not take up the pursuit");
            h.assertTrue(passive.getTarget() == null, "A passive recruit was set on a player");
            recruit.discard();
            passive.discard();
            h.succeed();
        });
    }

    /** {@code [recruits] showNameTag} on: a recruit's MCA name is shown for good, as a guard's is. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_names", timeoutTicks = 200)
    public static void aRecruitsNameplateFollowsItsOwnOption(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        h.succeedWhen(() -> {
            Villager person = GuardProxy.proxyOf(recruit);
            h.assertTrue(person != null && recruit.hasCustomName(), "The recruit has no person or name yet");
            h.assertTrue(recruit.isCustomNameVisible(), "showNameTag did not show the recruit's name");
            recruit.discard();
        });
    }

    /** By default, a recruit's nameplate stays as Recruits leaves it: not shown for good. */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 200)
    public static void aRecruitsNameplateStaysHiddenByDefault(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        h.runAtTickTime(110, () -> {
            h.assertTrue(GuardProxy.proxyOf(recruit) != null && recruit.hasCustomName(), "The recruit has no person or name");
            h.assertFalse(recruit.isCustomNameVisible(), "A recruit gained a permanent nameplate by default");
            recruit.discard();
            h.succeed();
        });
    }

    // ----------------------------------------------------------------------------------- lifecycle

    /**
     * A patrol member -- unowned, its despawn timer armed -- is a visitor to MCA: its person takes no home. Hired,
     * it becomes a resident, and this mod's mark comes off it; its standing is service throughout.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 500)
    public static void aPatrolMemberIsAVisitorUntilHired(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob patrol = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        despawnTimer(patrol, 72000);
        ServerPlayer hirer = RecruitsGameTests.player(h, "Recruiter");
        Villager[] person = new Villager[1];
        boolean[] hired = new boolean[1];
        h.succeedWhen(() -> {
            h.assertTrue(hired[0], "The patrol member has not been hired yet");
            h.assertFalse(McaBinding.isMarkedVisitor(person[0]), "The hired recruit's person is still a visitor to MCA");
            patrol.discard();
        });
        h.runAtTickTime(50, () -> {
            person[0] = GuardProxy.proxyOf(patrol);
            h.assertTrue(person[0] != null, "The patrol member has no person");
            h.assertTrue(McaBinding.isMarkedVisitor(person[0]) && !McaBinding.hasHomeVillage(person[0]),
                    "A patrol member's person is not passing through");
            CharacterInfo info = MobCompatibilityAPI.characterInfo(patrol).orElse(null);
            h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.SERVICE && !info.nativeTrading(),
                    "A patrol soldier is reported as something other than in service: " + info);
            List<Object> groups = RecruitsBinding.playerGroups(hirer);
            h.assertTrue(RecruitsBinding.handleRecruiting(hirer, groups.get(0), patrol), "Recruits refused the hire");
            h.assertTrue(RecruitsBinding.despawnTimer(patrol).orElse(0) == -1, "Recruits' hire did not disarm the timer");
            hired[0] = true;
        });
    }

    /**
     * Recruits' own despawn of a patrol member is a departure, never a death: a person nobody met leaves no
     * record, one somebody knew is archived with their own data.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_despawn", timeoutTicks = 120)
    public static void aDespawnedPatrolMemberLeavesNoTraceUnlessSomebodyKnewThem(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob unmet = recruit(h, "recruits:bowman", new BlockPos(3, 1, 5), null);
        Mob known = recruit(h, "recruits:recruit", new BlockPos(9, 1, 5), null);
        despawnTimer(unmet, 72000);
        despawnTimer(known, 72000);
        ServerPlayer friend = RecruitsGameTests.player(h, "Pen-friend");
        // Recruits' check needs a player somewhere, beyond the no-despawn distance.
        ServerPlayer far = TestPlayers.join(h.getLevel(), "Faraway", h.absoluteVec(new Vec3(5.5D, 1.0D, 90.5D)), false);
        UUID unmetId = unmet.getUUID();
        UUID knownId = known.getUUID();
        List<Object> deaths = new ArrayList<>();
        h.runAtTickTime(50, () -> {
            Villager unmetPerson = GuardProxy.proxyOf(unmet);
            Villager knownPerson = GuardProxy.proxyOf(known);
            h.assertTrue(unmetPerson != null && knownPerson != null, "The patrol has no persons yet");
            McaBinding.modHearts(knownPerson, friend, 5);
            Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
                if (event.getEntity() == unmetPerson || event.getEntity() == knownPerson) {
                    deaths.add(event);
                }
            });
            despawnAsRecruitsDoes(h, unmet);
            despawnAsRecruitsDoes(h, known);
            stop(listener);
            TestPlayers.leave(far);
            h.assertTrue(deaths.isEmpty(), "A despawn was a death");
            h.assertTrue(unmetPerson.isRemoved() && knownPerson.isRemoved(), "A despawned recruit's person stayed behind");
            h.assertTrue(store(h).find(unmetId) == null, "A patrol member nobody met left its record behind");
            GuardIdentityData.Entry entry = store(h).find(knownId);
            h.assertTrue(entry != null && entry.state() == CharacterState.DEPARTED && entry.departure() == DepartureCause.DESPAWN
                    && entry.hasArchive(), "The patrol member somebody knew was not archived as despawned: " + entry);
            h.assertTrue(knownPerson.getUUID().equals(entry.archive().getUUID("Identity")), "The archive is not the person's");
            h.assertTrue(!McaBinding.hasHomeVillage(knownPerson), "The departed person kept a home");
            h.succeed();
        });
    }

    /** An enlisted person's recruit discarded outside a transition sends the person home, as a guard's does. */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 100)
    public static void aDiscardedEnlistedRecruitSendsThePersonHome(GameTestHelper h) throws Exception {
        RecruitsGameTests.floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(5, 1, 5));
        UUID person = villager.getUUID();
        ServerPlayer player = RecruitsGameTests.player(h, "Deserted");
        RecruitsGameTests.nobleHire(h, villager, "recruits:recruit", player);
        Mob recruit = GuardProxy.guardOf(villager);
        h.assertTrue(recruit != null, "No recruit stands behind the person");
        recruit.discard();
        h.assertTrue(villager.isAlive() && person.equals(villager.getUUID()) && !villager.isInvisible()
                && !GuardProxy.isProxy(villager), "The person did not come home when the recruit left");
        GuardIdentityData.Entry entry = store(h).find(recruit.getUUID());
        h.assertTrue(entry != null && entry.state() == CharacterState.RELEASED, "The record does not say they came home");
        villager.discard();
        h.succeed();
    }

    // ------------------------------------------------------------------------------- classification, API

    /** Recruits are humanoid NPCs and never guards; the API tells the adapters apart. */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 100)
    public static void aRecruitIsAHumanoidNpcAndNeverAGuard(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        // Every entity type Recruits registers, read from the registry: each recruit is claimed by the Recruits
        // adapter, and nothing else of Recruits' is claimed at all.
        List<String> recruits = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (net.minecraft.resources.ResourceLocation id : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.keySet()) {
            if (!"recruits".equals(id.getNamespace())) {
                continue;
            }
            Entity entity;
            try {
                entity = RecruitsGameTests.type(id.toString()).create(h.getLevel());
            } catch (RuntimeException needsAnOwner) {
                others.add(id.getPath());
                continue;
            }
            if (entity instanceof Mob mob && RecruitsBinding.isRecruit(mob)) {
                recruits.add(id.getPath());
                h.assertTrue(NativeCharacterAdapters.claimant(mob) == RecruitsAdapter.INSTANCE,
                        id + " is not claimed by the Recruits adapter");
            } else {
                others.add(id.getPath());
                h.assertTrue(entity == null || NativeCharacterAdapters.claimant(entity) == null, id + " was claimed as a character");
            }
            if (entity != null) {
                entity.discard();
            }
        }
        dev.otectus.mcamobcompat.McaMobCompat.LOGGER.info("RECRUITS_TYPES recruits={} others={}", recruits, others);
        List<String> audited = List.of("recruit", "recruit_shieldman", "bowman", "crossbowman", "nomad", "horseman", "messenger",
                "scout", "patrol_leader", "captain", "siege_engineer", "villager_noble");
        h.assertTrue(recruits.containsAll(audited), "A recruit type of the audited build is gone: " + recruits);
        for (String id : recruits) {
            Set<MobRole> roles = MobCompatibilityAPI.getRoles(RecruitsGameTests.type("recruits:" + id));
            h.assertTrue(roles.contains(MobRole.HUMANOID_NPC), "recruits:" + id + " is not a humanoid NPC");
            h.assertFalse(roles.contains(MobRole.GUARD), "recruits:" + id + " became a guard");
        }
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        h.succeedWhen(() -> {
            h.assertTrue(GuardProxy.proxyOf(recruit) != null, "The recruit has no person yet");
            CharacterInfo info = MobCompatibilityAPI.characterInfo(recruit).orElse(null);
            h.assertTrue(info != null && CharacterInfo.RECRUITS.equals(info.adapter()), "The API does not name the recruit's adapter");
            h.assertFalse(MobCompatibilityAPI.isGuard(recruit) || MobCompatibilityAPI.isBridgedGuard(recruit), "A recruit is a guard");
            recruit.discard();
        });
    }

    /**
     * A recruit's new person is announced to sibling add-ons once, as a {@link CharacterIdentityCreatedEvent} naming
     * the recruit, the person and the recruit's adapter.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 120)
    public static void aRecruitsNewPersonIsAnnounced(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        List<CharacterIdentityCreatedEvent> seen = new ArrayList<>();
        Mob[] recruit = new Mob[1];
        Consumer<CharacterIdentityCreatedEvent> listener = listen(CharacterIdentityCreatedEvent.class, event -> {
            if (recruit[0] != null && event.getActor() == recruit[0]) {
                seen.add(event);
            }
        });
        recruit[0] = recruit(h, "recruits:bowman", new BlockPos(5, 1, 5), null);
        h.succeedWhen(() -> {
            Villager person = GuardProxy.proxyOf(recruit[0]);
            h.assertTrue(person != null, "The recruit has no person yet");
            h.assertTrue(seen.size() == 1 && seen.get(0).getIdentity() == person
                    && CharacterInfo.RECRUITS.equals(seen.get(0).getAdapter().toString()),
                    "The new person was not announced once, naming the Recruits adapter: " + seen.size() + " event(s)");
            stop(listener);
            recruit[0].discard();
        });
    }

    /**
     * A recruit's plain click is offered to the addon suite as a {@link CharacterInteractEvent} naming its
     * adapter, before MCA's screen opens -- and never as a guard's {@link GuardInteractEvent}.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_interact", timeoutTicks = 120)
    public static void aRecruitsClickIsOfferedToTheAddonSuite(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        ServerPlayer clicker = TestPlayers.join(h.getLevel(), "Caller", h.absoluteVec(new Vec3(6.5D, 1.0D, 5.5D)), false);
        List<CharacterInteractEvent> seen = new ArrayList<>();
        List<GuardInteractEvent> guards = new ArrayList<>();
        h.runAtTickTime(50, () -> {
            Villager person = GuardProxy.proxyOf(recruit);
            h.assertTrue(person != null, "The recruit has no person yet");
            Consumer<CharacterInteractEvent> taking = listen(CharacterInteractEvent.class, event -> {
                if (event.getActor() == recruit) {
                    seen.add(event);
                    event.setCanceled(true);
                }
            });
            Consumer<GuardInteractEvent> guarding = listen(GuardInteractEvent.class, guards::add);
            CommonHooks.onInteractEntity(clicker, recruit, InteractionHand.MAIN_HAND);
            stop(taking);
            stop(guarding);
            TestPlayers.leave(clicker);
            h.assertTrue(seen.size() == 1 && "mcamobcompat:recruits".equals(seen.get(0).getAdapter().toString()),
                    "The recruit's click was not offered once, naming its adapter: " + seen.size());
            h.assertTrue(guards.isEmpty(), "A recruit's click was offered as a guard's");
            h.assertTrue(McaBinding.interactingPlayer(person).isEmpty(), "MCA's screen opened although an add-on took the click");
            recruit.discard();
            h.succeed();
        });
    }

    /**
     * A crouching click is no longer the native controls': the owner's crouching click -- before the pose catches up,
     * and after -- opens no Recruits screen and leaves the follow order alone (Recruits' standing branch would toggle
     * it). MCA's Other button, MCA's own command {@code mcamobcompat_other} sent by a standing player, opens the owner's
     * screen through Recruits' own crouching gesture, closes MCA's session first, and also leaves the follow order
     * alone; the player's own flag and pose are back afterwards.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_interact", timeoutTicks = 120)
    public static void aCrouchingClickIsNotTheControlsAndMcasOtherButtonOpensThem(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        h.runAtTickTime(50, () -> {
            Villager person = GuardProxy.proxyOf(recruit);
            ServerPlayer owner = TestPlayers.join(h.getLevel(), "Croucher", h.absoluteVec(new Vec3(6.5D, 1.0D, 5.5D)), false);
            try {
                h.assertTrue(person != null, "The recruit has no person yet");
                hireBy(h, recruit, owner);
                int follow = RecruitsBinding.followState(recruit).orElse(-1);
                for (Pose pose : new Pose[] {Pose.STANDING, Pose.CROUCHING}) {
                    owner.setShiftKeyDown(true);
                    owner.setPose(pose);
                    CommonHooks.onInteractEntityAt(owner, recruit, Vec3.ZERO, InteractionHand.MAIN_HAND);
                    h.assertTrue(owner.containerMenu == owner.inventoryMenu,
                            "A crouching click (" + pose + ") opened " + owner.containerMenu.getClass().getName());
                    h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == follow,
                            "A crouching click (" + pose + ") changed the follow order from " + follow);
                }
                owner.setShiftKeyDown(false);
                owner.setPose(Pose.STANDING);
                h.assertTrue(dev.otectus.mcamobcompat.hook.Hooks.armed(dev.otectus.mcamobcompat.hook.Hooks.MCA_COMMAND),
                        "MCA's command hook did not land");
                boolean handled;
                try {
                    Object handler = person.getClass().getMethod("getInteractions").invoke(person);
                    handled = (Boolean) handler.getClass().getMethod("handle", ServerPlayer.class, String.class)
                            .invoke(handler, owner, "mcamobcompat_other");
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("MCA's command handler is not reachable", failure);
                }
                String menu = owner.containerMenu.getClass().getName();
                h.assertTrue(menu.endsWith("RecruitInventoryMenu"), "MCA's Other button opened " + menu);
                h.assertFalse(handled, "MCA was told to close its session after the native screen opened");
                h.assertTrue(McaBinding.interactingPlayer(person).isEmpty(), "MCA's session was left open");
                h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == follow,
                        "MCA's Other button changed the follow order from " + follow);
                h.assertTrue(!owner.isShiftKeyDown() && owner.getPose() == Pose.STANDING,
                        "The button left the player's sneak flag or pose changed");
            } finally {
                owner.closeContainer();
                TestPlayers.leave(owner);
            }
            recruit.discard();
            h.succeed();
        });
    }

    /**
     * The reverse: a sneak let go just before the click, the pose still crouched, is a plain click -- MCA's own screen
     * through the person, never Recruits' owner screen, and the follow order untouched.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_interact", timeoutTicks = 120)
    public static void aClickJustAfterLettingGoOfSneakIsAPlainClick(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob recruit = recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), null);
        h.runAtTickTime(50, () -> {
            Villager person = GuardProxy.proxyOf(recruit);
            ServerPlayer owner = TestPlayers.join(h.getLevel(), "Releaser", h.absoluteVec(new Vec3(6.5D, 1.0D, 5.5D)), false);
            try {
                h.assertTrue(person != null, "The recruit has no person yet");
                hireBy(h, recruit, owner);
                int follow = RecruitsBinding.followState(recruit).orElse(-1);
                owner.setShiftKeyDown(false);
                owner.setPose(Pose.CROUCHING);
                CommonHooks.onInteractEntityAt(owner, recruit, Vec3.ZERO, InteractionHand.MAIN_HAND);
                h.assertTrue(owner.containerMenu == owner.inventoryMenu,
                        "A plain click opened " + owner.containerMenu.getClass().getName());
                h.assertTrue(McaBinding.interactingPlayer(person).isPresent(), "MCA's screen did not open on a plain click");
                h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == follow,
                        "The plain click changed the follow order from " + follow);
            } finally {
                owner.closeContainer();
                TestPlayers.leave(owner);
            }
            recruit.discard();
            h.succeed();
        });
    }

    /**
     * Hires a recruit to a test player through Recruits' own {@code hire(Player, group, message)}, found by its name:
     * a test player has no Recruits group for the group-based hire.
     */
    private static void hireBy(GameTestHelper h, Mob recruit, ServerPlayer owner) {
        for (java.lang.reflect.Method method : recruit.getClass().getMethods()) {
            if (method.getName().equals("hire") && method.getParameterCount() == 3
                    && method.getParameterTypes()[0] == net.minecraft.world.entity.player.Player.class) {
                try {
                    h.assertTrue(Boolean.TRUE.equals(method.invoke(recruit, owner, null, false)),
                            "Recruits refused the hire");
                    return;
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Recruits' hire failed", failure);
                }
            }
        }
        throw new IllegalStateException("Recruits has no hire(Player, group, message)");
    }

    // ---------------------------------------------------------------------- crossfire and factions

    /**
     * A recruit's stray arrow through an MCA villager is cancelled (the [combat] policy); an arrow it means for
     * the villager -- under its owner's raid -- lands. Between Recruits factions, a hit between factions at war
     * lands and is no assault on the person, and an ally's hit is spared.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 100)
    public static void aStrayArrowSparesAVillagerAndFactionsAtWarStillFight(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Villager villager = quietVillager(h, new BlockPos(5, 1, 5));
        Mob archer = recruit(h, "recruits:bowman", new BlockPos(9, 1, 5), null);
        Mob red = recruit(h, "recruits:recruit", new BlockPos(3, 1, 9), null);
        Mob blue = recruit(h, "recruits:recruit", new BlockPos(7, 1, 9), null);
        ServerLevel level = h.getLevel();
        Scoreboard scoreboard = level.getScoreboard();
        String suffix = Long.toString(System.nanoTime() % 1000000L);
        PlayerTeam redTeam = scoreboard.addPlayerTeam("mmc_red_" + suffix);
        PlayerTeam blueTeam = scoreboard.addPlayerTeam("mmc_blue_" + suffix);
        h.runAtTickTime(50, () -> {
            Villager bluePerson = GuardProxy.proxyOf(blue);
            h.assertTrue(bluePerson != null, "The blue recruit has no person yet");
            Arrow stray = EntityType.ARROW.create(level);
            stray.setOwner(archer);
            float before = villager.getHealth();
            villager.invulnerableTime = 0;
            villager.hurt(level.damageSources().arrow(stray, archer), 2.0F);
            h.assertTrue(villager.getHealth() == before, "A recruit's stray arrow hurt an MCA villager");
            stance(archer, RecruitsPolicy.RAID);
            archer.setTarget(villager);
            villager.invulnerableTime = 0;
            villager.hurt(level.damageSources().arrow(stray, archer), 2.0F);
            h.assertTrue(villager.getHealth() < before, "An arrow aimed at its raid's target was cancelled");
            // The raid on the villager alerted the other recruits to the archer; they are let off again.
            clear(red, blue, archer);

            scoreboard.addPlayerToTeam(red.getStringUUID(), redTeam);
            scoreboard.addPlayerToTeam(blue.getStringUUID(), blueTeam);
            relation(level, redTeam.getName(), blueTeam.getName(), "ENEMY");
            List<Object> relayed = new ArrayList<>();
            Consumer<LivingDamageEvent.Pre> watch = listen(LivingDamageEvent.Pre.class, event -> {
                if (event.getEntity() == bluePerson) {
                    relayed.add(event);
                }
            });
            CombatRelations.Hit war = CombatRelations.resolve(red, blue);
            h.assertTrue(war != null && war.relation() == CombatPolicy.Relation.ENEMY && !war.protectedHit(),
                    "Factions at war were judged otherwise: " + (war == null ? null : war.relation()));
            float blueBefore = blue.getHealth();
            blue.invulnerableTime = 0;
            blue.hurt(level.damageSources().mobAttack(red), 2.0F);
            h.assertTrue(blue.getHealth() < blueBefore, "A hit between factions at war did not land");
            h.assertTrue(relayed.isEmpty(), "A hit in a war was relayed to MCA as an assault on the person");
            // The war's hit turned the blue recruit on the red one; that is over before the treaty is tried.
            clear(red, blue);

            relation(level, redTeam.getName(), blueTeam.getName(), "ALLY");
            CombatRelations.Hit allies = CombatRelations.resolve(red, blue);
            h.assertTrue(allies != null && allies.relation() == CombatPolicy.Relation.ALLY && allies.protectedHit(),
                    "Allied factions were not spared");
            float allyBefore = blue.getHealth();
            blue.invulnerableTime = 0;
            blue.hurt(level.damageSources().mobAttack(red), 2.0F);
            h.assertTrue(blue.getHealth() == allyBefore, "An ally's hit landed");
            stop(watch);
            relation(level, redTeam.getName(), blueTeam.getName(), "NEUTRAL");
            scoreboard.removePlayerTeam(redTeam);
            scoreboard.removePlayerTeam(blueTeam);
            archer.discard();
            red.discard();
            blue.discard();
            villager.discard();
            h.succeed();
        });
    }

    // ----------------------------------------------------------------------------------- journeys

    /**
     * An enlisted person's recruit crosses into the Nether with its person, the same person, still hidden, and comes
     * home there. The Nether has no spawn chunks, so the arrival is generated first, on the server thread, and the
     * crossing waits until it ticks: on a server that ticks unthrottled (NeoForge's GameTest server) the generation
     * of its neighbours would otherwise outlast the test's ticks, and an entity added there stays out of sight.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_world", timeoutTicks = 1200)
    public static void anEnlistedRecruitTravelsWithItsPerson(GameTestHelper h) throws Exception {
        RecruitsGameTests.floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(5, 1, 5));
        UUID personId = villager.getUUID();
        ServerPlayer player = RecruitsGameTests.player(h, "Wayfarer");
        RecruitsGameTests.nobleHire(h, villager, "recruits:recruit", player);
        Mob recruit = GuardProxy.guardOf(villager);
        h.assertTrue(recruit != null, "No recruit stands behind the person");
        UUID recruitId = recruit.getUUID();
        ServerLevel nether = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(nether != null, "No Nether in the test server");
        BlockPos arrival = new BlockPos(40, 121, 40);
        nether.setChunkForced(2, 2, true);
        for (int cx = 0; cx <= 4; cx++) {
            for (int cz = 0; cz <= 4; cz++) {
                nether.getChunk(cx, cz);
            }
        }
        for (int x = 32; x < 48; x++) {
            for (int z = 32; z < 48; z++) {
                nether.setBlock(new BlockPos(x, 120, z), Blocks.STONE.defaultBlockState(), 3);
                for (int y = 121; y < 124; y++) {
                    nether.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(nether.isPositionEntityTicking(arrival), "The arrival is not ticking yet"))
                .thenExecute(() -> h.assertTrue(recruit.teleportTo(nether, 40.5D, 121.0D, 40.5D, Set.of(), 0.0F, 0.0F),
                        "Could not change dimension"))
                .thenWaitUntil(() -> {
                    Entity moved = nether.getEntity(recruitId);
                    h.assertTrue(moved instanceof Mob, "The recruit has not arrived (the first one removed "
                            + recruit.getRemovalReason() + ")");
                    Villager carried = GuardProxy.proxyOf((Mob) moved);
                    h.assertTrue(carried != null && carried.level() == nether && personId.equals(carried.getUUID()) && carried.isInvisible(),
                            "The person did not follow the recruit, or was replaced or shown");
                    GuardIdentityData.Entry entry = store(h).find(recruitId);
                    h.assertTrue(entry != null && entry.origin() == CharacterOrigin.ENLISTED_PERSON && entry.state() == CharacterState.ACTIVE,
                            "The journey changed the character");
                    // The owner goes too: the way home is given by a player beside the recruit.
                    ServerPlayer there = net.neoforged.neoforge.common.util.FakePlayerFactory.get(nether, player.getGameProfile());
                    there.moveTo(moved.getX() + 1.0D, moved.getY(), moved.getZ());
                    CharacterTransitions.Outcome home = CharacterTransitions.returnToCivilian(there, (Mob) moved);
                    h.assertTrue(home.done(), "The way home was refused in the Nether: " + home.messageKey());
                    h.assertTrue(moved.isRemoved() && carried.isAlive() && !carried.isInvisible() && !GuardProxy.isProxy(carried),
                            "The person did not come home in the Nether");
                    carried.discard();
                    nether.setChunkForced(2, 2, false);
                })
                .thenSucceed();
    }

    /**
     * In Recruits' Raid stance ({@code 2}) with hold-fire off and no incoming attack, bridged recruits
     * (including adopted and enlisted crossbowmen, alongside bowmen and melee recruits in a 10+ allied squad)
     * must proactively acquire visible eligible targets rather than repeatedly selecting their own or allied
     * hidden MCA proxies via {@code AbstractRecruitEntity#targetingConditions}, retain targets across sync
     * cycles, switch on target defeat, engage Raid-allowed MCA villagers while sparing them in Neutral stance,
     * respect Passive and hold-fire orders, and survive save/reload.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_raid", timeoutTicks = 600)
    public static void raidCrossbowmanProactivelyAcquiresTargetsWithoutIncomingHit(GameTestHelper h) throws Exception {
        ServerLevel level = h.getLevel();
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
        // Clear any stray natural spawns near the arena before starting.
        level.getEntitiesOfClass(Mob.class, new AABB(h.absolutePos(new BlockPos(8, 1, 8))).inflate(44.0D))
                .forEach(Entity::discard);

        ServerPlayer commander = RecruitsGameTests.player(h, "RaiderCmd");
        Scoreboard scoreboard = level.getScoreboard();
        PlayerTeam squadTeam = scoreboard.addPlayerTeam("mmc_raid_" + (System.nanoTime() % 1000000L));
        scoreboard.addPlayerToTeam(commander.getStringUUID(), squadTeam);

        List<Mob> squad = new ArrayList<>();
        List<Villager> strayPersons = new ArrayList<>();

        // 1. Adopted crossbowman
        Mob adoptedXbow = (Mob) RecruitsGameTests.type("recruits:crossbowman").create(level);
        adoptedXbow.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 3))));
        RecruitsBinding.initSpawn(adoptedXbow);
        List<Object> groups = RecruitsBinding.playerGroups(commander);
        h.assertTrue(!groups.isEmpty() && RecruitsBinding.handleRecruiting(commander, groups.get(0), adoptedXbow),
                "Could not hire adopted crossbowman");
        adoptedXbow.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(adoptedXbow);
        squad.add(adoptedXbow);

        // 2. Enlisted-from-MCA-villager crossbowman
        Villager enlistedVillager = ProxyGameTests.mcaVillager(h, new BlockPos(5, 1, 3));
        RecruitsGameTests.nobleHire(h, enlistedVillager, "recruits:crossbowman", commander);
        Mob enlistedXbow = GuardProxy.guardOf(enlistedVillager);
        h.assertTrue(enlistedXbow != null, "Enlisted crossbowman did not spawn");
        squad.add(enlistedXbow);

        // 3. Comparison bowman and melee recruit + 7 more allied squadmates (11 total > Recruits' top-10 pool!)
        Mob bowman = recruit(h, "recruits:bowman", new BlockPos(7, 1, 3), commander);
        bowman.setNoAi(false);
        squad.add(bowman);
        Mob melee = recruit(h, "recruits:recruit", new BlockPos(9, 1, 3), commander);
        melee.setNoAi(false);
        squad.add(melee);
        for (int i = 0; i < 7; i++) {
            Mob wing = recruit(h, "recruits:crossbowman", new BlockPos(2 + i, 1, 2), commander);
            squad.add(wing);
        }

        for (Mob member : squad) {
            scoreboard.addPlayerToTeam(member.getStringUUID(), squadTeam);
            stance(member, RecruitsPolicy.RAID);
            rangedFire(member, true);
        }

        List<LivingEntity> proxyTargetAttempts = new ArrayList<>();
        Consumer<net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent> targetWatch = listen(
                net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent.class, event -> {
                    LivingEntity candidate = event.getNewAboutToBeSetTarget();
                    if (squad.contains(event.getEntity()) && candidate != null && GuardProxy.isProxy(candidate)) {
                        proxyTargetAttempts.add(candidate);
                    }
                });
        activeRaidTargetWatch = targetWatch;

        Mob[] husk1 = new Mob[1];
        Mob[] husk2 = new Mob[1];
        Villager[] raidVillager = new Villager[1];
        long[] acquireTick = {-1L};

        h.startSequence()
                // Wait until all 11 squadmates are paired with MCA proxies and in Raid stance with hold fire off.
                .thenWaitUntil(() -> {
                    for (Mob member : squad) {
                        h.assertTrue(GuardProxy.proxyOf(member) != null, "Squad recruit has no proxy yet: " + member.getUUID());
                        h.assertTrue(RecruitsBinding.stance(member).orElse(-1) == RecruitsPolicy.RAID,
                                "Squad recruit lost Raid stance");
                    }
                })
                .thenExecute(() -> {
                    for (Mob member : squad) {
                        member.setTarget(null);
                    }
                    proxyTargetAttempts.clear();
                    acquireTick[0] = h.getTick();
                    husk1[0] = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(3, 1, 10));
                    husk1[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0D);
                    husk1[0].setHealth(400.0F);
                })
                // Natural acquisition without incoming hit: wait for Recruits' search cycle (20t).
                .thenWaitUntil(() -> {
                    h.assertTrue(proxyTargetAttempts.isEmpty(),
                            "Raid recruit targeted a hidden MCA proxy instead of eligible targets: " + proxyTargetAttempts.size());
                    h.assertTrue(adoptedXbow.getTarget() == husk1[0],
                            "Adopted Raid crossbowman did not proactively acquire husk1 (target=" + adoptedXbow.getTarget() + ")");
                    h.assertTrue(enlistedXbow.getTarget() == husk1[0],
                            "Enlisted Raid crossbowman did not proactively acquire husk1 (target=" + enlistedXbow.getTarget() + ")");
                    h.assertTrue(bowman.getTarget() == husk1[0] && melee.getTarget() == husk1[0],
                            "Comparison bowman/melee did not proactively acquire husk1");
                    h.assertTrue(adoptedXbow.hurtTime == 0 && enlistedXbow.hurtTime == 0
                            && adoptedXbow.getLastHurtByMob() == null && enlistedXbow.getLastHurtByMob() == null,
                            "Recruit was hurt before acquiring target");
                })
                // Hold target across > 1 SLOW_INTERVAL sync cycle and verify real proactive attack deals damage.
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(adoptedXbow.getTarget() == husk1[0] && enlistedXbow.getTarget() == husk1[0],
                            "Raid target dropped during GuardProxySync cycle");
                })
                .thenWaitUntil(() -> h.assertTrue(husk1[0].getHealth() < 400.0F,
                        "Proactively targeted Raid recruits did no damage to husk1 (hp=" + husk1[0].getHealth() + ")"))
                .thenExecute(() -> {
                    McaMobCompat.LOGGER.info("RECRUITS_RAID bridged first acquisition in {} ticks; husk1 hp={}",
                            h.getTick() - acquireTick[0], husk1[0].getHealth());
                    husk1[0].discard();
                    husk2[0] = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 1, 11));
                    husk2[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0D);
                    husk2[0].setHealth(400.0F);
                })
                .thenWaitUntil(() -> h.assertTrue(
                        adoptedXbow.getTarget() == husk2[0] && enlistedXbow.getTarget() == husk2[0],
                        "Raid crossbowman did not switch to second target"))
                // Line-of-sight loss clears target; restoring sight reacquires it proactively.
                .thenExecute(() -> {
                    adoptedXbow.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 3))));
                    adoptedXbow.getNavigation().stop();
                    enlistedXbow.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 3))));
                    enlistedXbow.getNavigation().stop();
                    for (int x = 1; x < 15; x++) {
                        for (int y = 1; y <= 4; y++) {
                            h.setBlock(new BlockPos(x, y, 7), Blocks.STONE);
                        }
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(
                        adoptedXbow.getTarget() == null && enlistedXbow.getTarget() == null,
                        "Line-of-sight loss did not clear Raid target"))
                .thenExecute(() -> {
                    for (int x = 1; x < 15; x++) {
                        for (int y = 1; y <= 4; y++) {
                            h.setBlock(new BlockPos(x, y, 7), Blocks.AIR);
                        }
                    }
                })
                .thenWaitUntil(() -> h.assertTrue(
                        adoptedXbow.getTarget() == husk2[0] && enlistedXbow.getTarget() == husk2[0],
                        "Raid crossbowman did not reacquire target after regaining line of sight"))
                // Passive order clears/stops acquisition; Raid + hold-fire off re-enables; Neutral spares MCA villager.
                .thenExecute(() -> {
                    husk2[0].discard();
                    stance(adoptedXbow, RecruitsPolicy.PASSIVE);
                    stance(enlistedXbow, RecruitsPolicy.PASSIVE);
                    stance(bowman, RecruitsPolicy.PASSIVE);
                    stance(melee, RecruitsPolicy.PASSIVE);
                    raidVillager[0] = quietVillager(h, new BlockPos(5, 1, 10));
                    raidVillager[0].getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0D);
                    raidVillager[0].setHealth(400.0F);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(adoptedXbow.getTarget() == null && enlistedXbow.getTarget() == null,
                            "Passive recruit acquired/kept target in Passive stance");
                    stance(adoptedXbow, RecruitsPolicy.NEUTRAL);
                    stance(enlistedXbow, RecruitsPolicy.NEUTRAL);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    h.assertTrue(adoptedXbow.getTarget() == null && enlistedXbow.getTarget() == null,
                            "Neutral recruit proactively attacked an ordinary MCA villager");
                    rangedFire(adoptedXbow, false);
                    stance(adoptedXbow, RecruitsPolicy.RAID);
                    stance(enlistedXbow, RecruitsPolicy.RAID);
                })
                .thenWaitUntil(() -> h.assertTrue(
                        enlistedXbow.getTarget() == raidVillager[0] && adoptedXbow.getTarget() == raidVillager[0],
                        "Raid recruit did not proactively acquire ordinary MCA villager"))
                .thenExecute(() -> {
                    // Hold fire false allows targeting but keeps hold fire respected natively; toggling back preserves Raid.
                    h.assertFalse(RecruitsBinding.rangedFire(adoptedXbow).orElse(true), "Hold fire order was overwritten");
                    rangedFire(adoptedXbow, true);
                    h.assertTrue(RecruitsBinding.rangedFire(adoptedXbow).orElse(false), "Could not re-enable ranged fire");

                    // Save & reload continuity on enlisted crossbowman + person.
                    Villager person = GuardProxy.proxyOf(enlistedXbow);
                    UUID actorId = enlistedXbow.getUUID();
                    UUID personId = person.getUUID();
                    squad.remove(enlistedXbow);
                    enlistedXbow.setTarget(null);
                    CompoundTag savedActor = new CompoundTag();
                    CompoundTag savedPerson = new CompoundTag();
                    h.assertTrue(enlistedXbow.save(savedActor) && person.save(savedPerson), "Save failed");
                    enlistedXbow.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    person.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    Entity reloadedPerson = EntityType.loadEntityRecursive(savedPerson, level, e -> e);
                    Entity reloadedActor = EntityType.loadEntityRecursive(savedActor, level, e -> e);
                    h.assertTrue(reloadedActor instanceof Mob && reloadedPerson instanceof Villager, "Reload failed");
                    level.addWorldGenChunkEntities(Stream.of(reloadedPerson, reloadedActor));
                    Mob reloadedMob = (Mob) reloadedActor;
                    strayPersons.add((Villager) reloadedPerson);
                    squad.add(reloadedMob);
                    h.assertTrue(actorId.equals(reloadedMob.getUUID()) && personId.equals(reloadedPerson.getUUID()),
                            "Reload changed UUIDs");
                    h.assertTrue(RecruitsBinding.stance(reloadedMob).orElse(-1) == RecruitsPolicy.RAID,
                            "Reload lost Raid stance");
                })
                .thenWaitUntil(() -> {
                    Mob reloadedMob = squad.get(squad.size() - 1);
                    h.assertTrue(GuardProxy.proxyOf(reloadedMob) != null && reloadedMob.getTarget() == raidVillager[0],
                            "Reloaded Raid crossbowman failed to pair and reacquire target");
                })
                .thenExecute(() -> {
                    stop(targetWatch);
                    activeRaidTargetWatch = null;
                    scoreboard.removePlayerTeam(squadTeam);
                    raidVillager[0].discard();
                    squad.forEach(m -> {
                        Villager p = GuardProxy.proxyOf(m);
                        m.discard();
                        if (p != null) {
                            p.discard();
                        }
                    });
                    strayPersons.forEach(p -> {
                        if (!p.isRemoved()) {
                            p.discard();
                        }
                    });
                })
                .thenSucceed();
    }

    /** Native unbridged control for Raid acquisition timing, with {@code [recruits] mcaCharacters = false}. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "recruits_raid_control", timeoutTicks = 400)
    public static void raidCrossbowmanNativeControlMatchesRaidBehavior(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        level.getEntitiesOfClass(Mob.class, new AABB(h.absolutePos(new BlockPos(8, 1, 8))).inflate(44.0D))
                .forEach(Entity::discard);

        ServerPlayer commander = RecruitsGameTests.player(h, "NativeRaidCmd");
        Mob nativeXbow = (Mob) RecruitsGameTests.type("recruits:crossbowman").create(level);
        nativeXbow.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 3))));
        RecruitsBinding.initSpawn(nativeXbow);
        List<Object> groups = RecruitsBinding.playerGroups(commander);
        h.assertTrue(!groups.isEmpty() && RecruitsBinding.handleRecruiting(commander, groups.get(0), nativeXbow),
                "Could not hire native control crossbowman");
        nativeXbow.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(nativeXbow);
        stance(nativeXbow, RecruitsPolicy.RAID);
        rangedFire(nativeXbow, true);
        Mob husk = h.spawnWithNoFreeWill(EntityType.HUSK, new BlockPos(5, 1, 10));
        husk.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0D);
        husk.setHealth(400.0F);
        long start = h.getTick();
        h.startSequence()
                .thenWaitUntil(() -> {
                    h.assertTrue(GuardProxy.proxyOf(nativeXbow) == null, "Native control should have no proxy");
                    h.assertTrue(nativeXbow.getTarget() == husk, "Native Raid crossbowman did not acquire husk");
                })
                .thenWaitUntil(() -> h.assertTrue(husk.getHealth() < 400.0F, "Native Raid crossbowman did not damage husk"))
                .thenExecute(() -> {
                    McaMobCompat.LOGGER.info("RECRUITS_RAID control damage in {} ticks; husk hp={}",
                            h.getTick() - start, husk.getHealth());
                    nativeXbow.discard();
                    husk.discard();
                })
                .thenSucceed();
    }
}
