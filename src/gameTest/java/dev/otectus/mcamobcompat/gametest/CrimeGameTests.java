package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * MCA: Crime's effects on a bridged guard's hidden proxy reach the visible guard (0.2.2), run with the
 * real MCA: Crime jar: {@code -PwithCrime -PcrimeJar=<path>} (the NeoForge 1.21.1 build of MCA: Crime).
 *
 * <p>MCA: Crime acts on the villager it can see, which for a bridged guard is the invisible proxy, so a
 * cuff or a sand bottle lands there. {@code bridge/ProxyEffects} copies the effects in its
 * {@code MIRRORED} list onto the guard on the slow tick and takes them off again when the proxy loses
 * them. The unit test {@code ProxyEffectsContractTest} pins which ids those are; this checks that they
 * are real, registered effects and that the copy happens, against the Crime build named in the run.
 *
 * <p>Since 0.3.1 it also runs MCA: Crime beside the vanilla characters, reading what Crime itself concludes
 * from its own {@code CrimeCommittedEvent} and heat, by name (this mod and its tests name no Crime type): a
 * Pillager killed in battle is no crime, a visiting trader struck is an assault on its person, and a
 * raider's hidden person is never a witness. Crime ignores fake players, so the offender is a real player
 * in the level; and Crime forgives one light hit on a villager as an accident (its minor-harm grace, up to
 * 2 damage by default), so each blow here is a real assault's.
 */
@GameTestHolder(McaMobCompatTests.CRIME)
@PrefixGameTestTemplate(false)
public final class CrimeGameTests {

    /** Two slow ticks of the pair (GuardProxySync's slow interval is one second), plus slack. */
    private static final int MIRROR_WAIT_TICKS = 45;

    private CrimeGameTests() {
    }

    private static Holder<MobEffect> crimeEffect(GameTestHelper h, String name) {
        Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.getHolder(McaMobCompat.location("mcacrime", name)).orElse(null);
        h.assertTrue(effect != null, "mcacrime:" + name + " is not registered; run with -PwithCrime -PcrimeJar=<jar>");
        return effect;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 3 * MIRROR_WAIT_TICKS)
    public static void restrainedOnTheProxyReachesTheGuardAndLeavesWithIt(GameTestHelper h) {
        Holder<MobEffect> restrained = crimeEffect(h, "restrained");
        Mob guard = ProxyGameTests.guard(h);
        Villager proxy = ProxyGameTests.proxy(h, guard);
        // What MCA: Crime's RestrainedBadge puts on a subject that is wearing something.
        proxy.addEffect(new MobEffectInstance(restrained, MobEffectInstance.INFINITE_DURATION, 0, true, false, true));

        h.runAfterDelay(MIRROR_WAIT_TICKS, () -> {
            h.assertTrue(guard.hasEffect(restrained), "the proxy's restrained badge never reached the guard");
            proxy.removeEffect(restrained);
            h.runAfterDelay(MIRROR_WAIT_TICKS, () -> {
                h.assertFalse(guard.hasEffect(restrained), "the guard kept restrained after the proxy lost it");
                h.succeed();
            });
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 2 * MIRROR_WAIT_TICKS)
    public static void sandBlindnessOnTheProxyReachesTheGuard(GameTestHelper h) {
        Holder<MobEffect> blinded = crimeEffect(h, "sand_blinded");
        Mob guard = ProxyGameTests.guard(h);
        Villager proxy = ProxyGameTests.proxy(h, guard);
        proxy.addEffect(new MobEffectInstance(blinded, 600));

        h.runAfterDelay(MIRROR_WAIT_TICKS, () -> {
            h.assertTrue(guard.hasEffect(blinded), "a sand bottle's blindness on the proxy never reached the guard");
            h.succeed();
        });
    }

    // ------------------------------------------------------------------- vanilla characters (0.3.1)

    private static final String COMMITTED = "dev.otectus.mcacrime.api.event.CrimeCommittedEvent";
    private static final String API = "dev.otectus.mcacrime.api.McaCrimeApi";

    /** One crime as MCA: Crime announced it: its type, its victim, and who witnessed it. */
    private record Crime(String type, UUID victim, Collection<?> witnesses) {
    }

    /** Collects every crime MCA: Crime commits for this offender until the returned listener is removed. */
    @SuppressWarnings("unchecked")
    private static Consumer<Event> watchCrimes(ServerPlayer offender, List<Crime> seen) {
        try {
            Class<Event> type = (Class<Event>) Class.forName(COMMITTED);
            Method player = type.getMethod("getPlayer");
            Method crime = type.getMethod("getCrimeType");
            Method victim = type.getMethod("getVictim");
            Method witnesses = type.getMethod("getWitnessIds");
            Consumer<Event> listener = event -> {
                try {
                    if (player.invoke(event) == offender) {
                        seen.add(new Crime(String.valueOf(crime.invoke(event)), (UUID) victim.invoke(event),
                                (Collection<?>) witnesses.invoke(event)));
                    }
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException(failure);
                }
            };
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, type, listener);
            return listener;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA: Crime's committed-crime event is not reachable", failure);
        }
    }

    private static long heat(ServerPlayer player) {
        try {
            return (long) Class.forName(API).getMethod("getHeat", ServerPlayer.class).invoke(null, player);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA: Crime's API is not reachable", failure);
        }
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static <T extends Mob> T vanilla(GameTestHelper h, EntityType<T> type, BlockPos at) {
        T mob = type.create(h.getLevel());
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static Villager personOf(GameTestHelper h, Mob actor) {
        Villager person = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(person != null, "No MCA person for " + EntityType.getKey(actor.getType()));
        return person;
    }

    private static ServerPlayer offender(GameTestHelper h, String name, BlockPos at) {
        return TestPlayers.join(h.getLevel(), name, Vec3.atBottomCenterOf(h.absolutePos(at)), true);
    }

    /** A blow Crime charges as an assault: above its minor-harm grace (2 damage by default), never lethal. */
    private static final float ASSAULT = 6.0F;

    private static void leave(GameTestHelper h, ServerPlayer player, Consumer<Event> listener) {
        NeoForge.EVENT_BUS.unregister(listener);
        TestPlayers.leave(player);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "crime_players", timeoutTicks = 120)
    public static void killingABridgedPillagerIsNoCrimeToMcaCrime(GameTestHelper h) {
        floor(h);
        Mob pillager = vanilla(h, EntityType.PILLAGER, new BlockPos(8, 1, 8));
        Villager person = personOf(h, pillager);
        ServerPlayer player = offender(h, "Defender", new BlockPos(8, 1, 5));
        List<Crime> crimes = new ArrayList<>();
        Consumer<Event> listener = watchCrimes(player, crimes);
        long before = heat(player);
        pillager.hurt(pillager.damageSources().playerAttack(player), 1000.0F);
        h.runAfterDelay(40, () -> {
            try {
                h.assertTrue(!pillager.isAlive() && (person.isRemoved() || person.isDeadOrDying()),
                        "The Pillager or its person survived");
                h.assertTrue(crimes.isEmpty(), "MCA: Crime charged the defender: " + crimes);
                h.assertTrue(heat(player) == before, "MCA: Crime raised the defender's heat");
            } finally {
                leave(h, player, listener);
            }
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "crime_players", timeoutTicks = 120)
    public static void killingABridgedWitchIsNoCrimeToMcaCrime(GameTestHelper h) {
        floor(h);
        Mob witch = vanilla(h, EntityType.WITCH, new BlockPos(8, 1, 8));
        Villager person = personOf(h, witch);
        ServerPlayer player = offender(h, "WitchHunter", new BlockPos(8, 1, 5));
        List<Crime> crimes = new ArrayList<>();
        Consumer<Event> listener = watchCrimes(player, crimes);
        long before = heat(player);
        witch.hurt(witch.damageSources().playerAttack(player), 1000.0F);
        h.runAfterDelay(40, () -> {
            try {
                h.assertTrue(!witch.isAlive() && (person.isRemoved() || person.isDeadOrDying()),
                        "The Witch or its person survived");
                h.assertTrue(crimes.isEmpty(), "MCA: Crime charged the Witch hunter: " + crimes);
                h.assertTrue(heat(player) == before, "MCA: Crime raised the Witch hunter's heat");
            } finally {
                leave(h, player, listener);
            }
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "crime_players", timeoutTicks = 120)
    public static void strikingAVisitingTraderIsAnAssaultOnItsPersonToMcaCrime(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = vanilla(h, EntityType.WANDERING_TRADER, new BlockPos(8, 1, 8));
        Villager person = personOf(h, trader);
        ServerPlayer player = offender(h, "Brute", new BlockPos(8, 1, 6));
        List<Crime> crimes = new ArrayList<>();
        Consumer<Event> listener = watchCrimes(player, crimes);
        trader.hurt(trader.damageSources().playerAttack(player), ASSAULT);
        h.runAfterDelay(40, () -> {
            try {
                h.assertTrue(trader.isAlive() && person.isAlive() && person.isInvisible(), "The pair did not survive the blow");
                h.assertTrue(crimes.stream().anyMatch(crime -> person.getUUID().equals(crime.victim())),
                        "MCA: Crime saw no crime against the visitor's person: " + crimes);
                h.assertTrue(crimes.stream().noneMatch(crime -> trader.getUUID().equals(crime.victim())),
                        "MCA: Crime charged the blow twice, once against the trader's body: " + crimes);
            } finally {
                leave(h, player, listener);
                trader.discard();
            }
            h.succeed();
        });
    }

    /**
     * A raider's hidden person stands where its Pillager stands, an MCA villager to anybody who looks. MCA:
     * Crime's witnesses are the MCA villagers that can see a crime, so whether it would count the person of a
     * Pillager watching a player strike a villager is MCA: Crime's rule to apply, not this mod's to hide.
     * This records what it does.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "crime_players", timeoutTicks = 120, required = false)
    public static void aRaidersHiddenPersonIsNoWitnessToMcaCrime(GameTestHelper h) {
        floor(h);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("mca", "male_villager")).orElseThrow();
        Villager victim = (Villager) type.create(h.getLevel());
        victim.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 8))));
        victim.setNoAi(true);
        h.getLevel().addFreshEntity(victim);
        Mob pillager = vanilla(h, EntityType.PILLAGER, new BlockPos(11, 1, 8));
        pillager.setYRot(90.0F);
        Villager raider = personOf(h, pillager);
        ServerPlayer player = offender(h, "Bully", new BlockPos(6, 1, 8));
        List<Crime> crimes = new ArrayList<>();
        Consumer<Event> listener = watchCrimes(player, crimes);
        victim.hurt(victim.damageSources().playerAttack(player), ASSAULT);
        h.runAfterDelay(40, () -> {
            try {
                h.assertTrue(!crimes.isEmpty(), "MCA: Crime saw no assault on the villager");
                boolean witnessed = crimes.stream().anyMatch(crime -> crime.witnesses() != null
                        && crime.witnesses().contains(raider.getUUID()));
                McaMobCompat.LOGGER.info("CRIME_WITNESS raiderPersonWitnessed={} crimes={}", witnessed, crimes);
                h.assertTrue(!witnessed, "MCA: Crime counted a raider's hidden person as a witness: " + crimes);
            } finally {
                leave(h, player, listener);
                victim.discard();
                pillager.discard();
            }
            h.succeed();
        });
    }
}
