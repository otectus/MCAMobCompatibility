package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.InteractionAttention;
import dev.otectus.mcamobcompat.character.InteractionAttentionPolicy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

/**
 * Live ticking-server GameTests verifying server-authoritative interaction attention across:
 * unflagged third-party AI goals, continuous player tracking, multiplayer takeover &amp; stale
 * {@code InteractionCloseRequest} cancellation, hostile exclusion vs calm surrender attention,
 * emergency combat/damage/threat release, termination cleanup, water floating preservation, and
 * external {@code LOOK_TARGET} fallback leases (MCA: Conversations chat-mode path).
 */
@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class InteractionAttentionGameTests {

    private static final String BATCH = "interaction_attention";
    private static final String BATCH_CONFIG = "interaction_attention_config";

    private InteractionAttentionGameTests() {
    }

    @BeforeBatch(batch = BATCH)
    public static void beforeBatch(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.holdDuringInteraction);
        InteractionAttention.clear();
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = BATCH)
    public static void afterBatch(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.holdDuringInteraction);
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
        InteractionAttention.clear();
    }

    @BeforeBatch(batch = BATCH_CONFIG)
    public static void beforeConfigBatch(ServerLevel level) {
        beforeBatch(level);
    }

    @AfterBatch(batch = BATCH_CONFIG)
    public static void afterConfigBatch(ServerLevel level) {
        afterBatch(level);
    }

    // ---------------------------------------------------------------------------------- helpers

    private static void walledFloor(GameTestHelper h) {
        for (int x = 0; x < 15; x++) {
            for (int z = 0; z < 15; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        for (int i = 0; i < 15; i++) {
            for (int y = 1; y <= 2; y++) {
                h.setBlock(new BlockPos(i, y, 0), Blocks.STONE);
                h.setBlock(new BlockPos(i, y, 14), Blocks.STONE);
                h.setBlock(new BlockPos(0, y, i), Blocks.STONE);
                h.setBlock(new BlockPos(14, y, i), Blocks.STONE);
            }
        }
    }

    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, BlockPos relative) {
        T mob = type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + EntityType.getKey(type));
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        mob.setNoAi(false);
        mob.setPersistenceRequired();
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static Villager pair(GameTestHelper h, Mob actor) {
        Villager proxy = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(proxy != null, "Expected MCA proxy for " + EntityType.getKey(actor.getType()));
        return proxy;
    }

    private static boolean click(ServerPlayer player, Entity target) {
        var event = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target);
        NeoForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    private static void sendMcaCloseRequest(GameTestHelper h, ServerPlayer player, Villager proxy) {
        try {
            String root = McaBinding.packageRoot().orElseThrow(() -> new IllegalStateException("MCA root missing"));
            Class<?> cls = Class.forName(root + ".network.c2s.InteractionCloseRequest", false,
                    InteractionAttentionGameTests.class.getClassLoader());
            Constructor<?> ctor = cls.getConstructor(UUID.class);
            Object packet = ctor.newInstance(proxy.getUUID());
            Method handler;
            try {
                handler = cls.getMethod("receive", ServerPlayer.class);
            } catch (NoSuchMethodException ignored) {
                handler = cls.getMethod("handleServer", ServerPlayer.class);
            }
            handler.invoke(packet, player);
        } catch (ReflectiveOperationException e) {
            h.fail("Failed to dispatch MCA InteractionCloseRequest: " + e);
        }
    }

    private static boolean hasAttentionGoal(Mob mob) {
        return mob.goalSelector.getAvailableGoals().stream()
                .anyMatch(wg -> "InteractionAttentionGoal".equals(wg.getGoal().getClass().getSimpleName()));
    }

    private static float yawErrorTo(Mob mob, Entity target, float actualYaw) {
        double dx = target.getX() - mob.getX();
        double dz = target.getZ() - mob.getZ();
        float expected = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        return Math.abs(InteractionAttentionPolicy.wrapDegrees(actualYaw - expected));
    }

    /**
     * Simulates an aggressive third-party AI goal (such as Recruits/Workers/Guard Villagers) that
     * omits both {@code Goal.Flag.MOVE} and {@code Goal.Flag.LOOK} while driving navigation and look
     * control every single tick.
     */
    private static final class UnflaggedWanderAndLookGoal extends Goal {
        private final Mob mob;
        private final Vec3 destination;

        UnflaggedWanderAndLookGoal(Mob mob, Vec3 destination) {
            this.mob = mob;
            this.destination = destination;
            this.setFlags(EnumSet.noneOf(Flag.class));
        }

        @Override
        public boolean canUse() {
            return mob.distanceToSqr(destination) > 1.0D;
        }

        @Override
        public boolean canContinueToUse() {
            return canUse();
        }

        @Override
        public void tick() {
            mob.getNavigation().moveTo(destination.x, destination.y, destination.z, 0.8D);
            mob.getLookControl().setLookAt(destination.x, destination.y + 1.0D, destination.z, 30.0F, 30.0F);
        }
    }

    // ---------------------------------------------------------------------------------- tests

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH, timeoutTicks = 120)
    public static void traderStopsUnflaggedGoalTracksMovingPlayerAndResumesOnClose(GameTestHelper h) {
        walledFloor(h);
        h.assertTrue(Hooks.armed(Hooks.MOB_ATTENTION), "MobAttentionHook must be armed on live server");
        h.assertTrue(Hooks.armed(Hooks.MCA_INTERACTION_CLOSE), "McaCommandHook close handler must be armed");

        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(10, 1, 7));
        trader.setYRot(90.0F);
        trader.setYHeadRot(90.0F);
        trader.yBodyRot = 90.0F;
        Villager proxy = pair(h, trader);

        Vec3 westDest = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 7)));
        trader.goalSelector.addGoal(0, new UnflaggedWanderAndLookGoal(trader, westDest));

        ServerPlayer player = TestPlayers.join(h.getLevel(), "attn_track",
                h.absoluteVec(new Vec3(12.5D, 1.0D, 7.5D)), false);
        Vec3 startPos = trader.position();

        h.assertTrue(click(player, trader), "Expected bridged click to route to MCA");
        h.assertTrue(McaBinding.interactingPlayer(proxy).map(p -> p.getUUID().equals(player.getUUID())).orElse(false),
                "MCA proxy should record interacting player");
        h.assertTrue(InteractionAttention.isHoldingMovement(trader), "Trader should hold immediately on click");
        h.assertTrue(hasAttentionGoal(trader), "Temporary InteractionAttentionGoal should attach while held");

        // After 16 ticks, trader must stay stationary despite unflagged goal and have turned 180 deg to face East.
        h.runAtTickTime(16, () -> {
            h.assertTrue(InteractionAttention.isHoldingMovement(trader), "Trader should remain held");
            double drift = trader.position().distanceTo(startPos);
            h.assertTrue(drift < 0.35D, "Unflagged goal moved held trader by " + drift + " blocks");
            float headErr = yawErrorTo(trader, player, trader.getYHeadRot());
            float bodyErr = yawErrorTo(trader, player, trader.getYRot());
            h.assertTrue(headErr < 25.0F, "Expected head facing East player, err=" + headErr);
            h.assertTrue(bodyErr < 30.0F, "Expected body yaw facing East player, err=" + bodyErr);

            // Move player to North and verify continuous tracking while remaining stationary.
            player.moveTo(h.absoluteVec(new Vec3(10.5D, 1.0D, 4.5D)));
        });

        h.runAtTickTime(32, () -> {
            double drift = trader.position().distanceTo(startPos);
            h.assertTrue(drift < 0.35D, "Trader drifted while tracking moving player: " + drift);
            float headErr = yawErrorTo(trader, player, trader.getYHeadRot());
            float bodyErr = yawErrorTo(trader, player, trader.getYRot());
            h.assertTrue(headErr < 25.0F, "Expected head tracking North player, err=" + headErr);
            h.assertTrue(bodyErr < 30.0F, "Expected body yaw tracking North player, err=" + bodyErr);

            // Close interaction via real MCA packet; lock and goal must clear immediately.
            sendMcaCloseRequest(h, player, proxy);
            h.assertFalse(InteractionAttention.isHoldingMovement(trader),
                    "Lock must release immediately when MCA InteractionCloseRequest runs");
            h.assertFalse(hasAttentionGoal(trader),
                    "InteractionAttentionGoal must detach immediately on release");
            h.assertTrue(McaBinding.interactingPlayer(proxy).isEmpty(),
                    "MCA interactingPlayer should be cleared after owner close");
        });

        // Verify normal AI resumes and trader walks West toward its goal destination.
        h.runAtTickTime(65, () -> {
            double moved = trader.position().distanceTo(startPos);
            h.assertTrue(moved > 1.0D, "Trader failed to resume moving after close; moved=" + moved);
            TestPlayers.leave(player);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH, timeoutTicks = 100)
    public static void multiplayerTakeoverAndStaleClosePreservesNewOwner(GameTestHelper h) {
        walledFloor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(7, 1, 7));
        Villager proxy = pair(h, trader);

        ServerPlayer playerA = TestPlayers.join(h.getLevel(), "attn_a",
                h.absoluteVec(new Vec3(10.5D, 1.0D, 7.5D)), false);
        ServerPlayer playerB = TestPlayers.join(h.getLevel(), "attn_b",
                h.absoluteVec(new Vec3(4.5D, 1.0D, 7.5D)), false);

        h.assertTrue(click(playerA, trader), "Player A click should open MCA");
        h.assertTrue(InteractionAttention.attendedPlayer(trader) == playerA, "Trader should attend Player A");

        h.runAtTickTime(5, () -> {
            // Player B takes over the same character.
            h.assertTrue(click(playerB, trader), "Player B click should take over MCA");
            h.assertTrue(InteractionAttention.attendedPlayer(trader) == playerB,
                    "Takeover should seamlessly attend Player B");

            // Stale tokenless close packet from Player A must be cancelled by McaCommandHook.
            sendMcaCloseRequest(h, playerA, proxy);
            h.assertTrue(McaBinding.interactingPlayer(proxy).map(p -> p.getUUID().equals(playerB.getUUID())).orElse(false),
                    "Stale close from Player A must not clear Player B's MCA session");
            h.assertTrue(InteractionAttention.isHoldingMovement(trader),
                    "Stale close from Player A must not drop Player B's attention lock");
            h.assertTrue(InteractionAttention.attendedPlayer(trader) == playerB,
                    "Trader must still attend Player B after stale close");
        });

        h.runAtTickTime(25, () -> {
            float errB = yawErrorTo(trader, playerB, trader.getYHeadRot());
            h.assertTrue(errB < 25.0F, "Trader should have turned to face Player B, err=" + errB);

            // Legitimate close from Player B releases immediately.
            sendMcaCloseRequest(h, playerB, proxy);
            h.assertFalse(InteractionAttention.isHoldingMovement(trader),
                    "Owner close from Player B must release hold");
            h.assertFalse(hasAttentionGoal(trader), "Goal must detach on owner close");
            h.assertTrue(McaBinding.interactingPlayer(proxy).isEmpty(), "MCA session must clear on owner close");
            TestPlayers.leave(playerA);
            TestPlayers.leave(playerB);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH, timeoutTicks = 100)
    public static void hostileExcludedAndCalmSurrenderTracksAttendedPlayerUntilHit(GameTestHelper h) {
        walledFloor(h);
        Pillager pillager = spawn(h, EntityType.PILLAGER, new BlockPos(7, 1, 7));
        Villager proxy = pair(h, pillager);

        ServerPlayer playerA = TestPlayers.join(h.getLevel(), "attn_parley",
                h.absoluteVec(new Vec3(10.5D, 1.0D, 7.5D)), false);
        ServerPlayer closerBystander = TestPlayers.join(h.getLevel(), "attn_bystander",
                h.absoluteVec(new Vec3(7.5D, 1.0D, 5.5D)), false);

        // Hostile pillager must never be held even if proxy LOOK_TARGET is injected externally.
        proxy.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(playerA, true));

        h.runAtTickTime(3, () -> {
            h.assertFalse(InteractionAttention.isHoldingMovement(pillager),
                    "Active hostile Pillager must never be locked by interaction attention");
            h.assertFalse(hasAttentionGoal(pillager), "Hostile Pillager must never receive attention goal");

            // Calmly surrender and open MCA parley with Player A (East), while closerBystander stands North.
            SurrenderSystem.enterSurrendered(h.getLevel(), pillager, playerA, false);
            h.assertTrue(SurrenderState.isCalm(pillager), "Pillager should be calmly surrendered");
            h.assertTrue(click(playerA, pillager), "Calm surrendered Pillager should open MCA dialogue");
            h.assertTrue(InteractionAttention.isHoldingMovement(pillager),
                    "Calm surrendered Pillager should attend interacting player");
            h.assertFalse(hasAttentionGoal(pillager),
                    "SurrenderCalmGoal must remain unpreempted (InteractionAttentionGoal must yield while calm)");
            h.assertTrue(InteractionAttention.attendedPlayer(pillager) == playerA,
                    "Surrendered Pillager must attend Player A, not bystander");
        });

        h.runAtTickTime(20, () -> {
            float errPlayerA = yawErrorTo(pillager, playerA, pillager.getYHeadRot());
            h.assertTrue(errPlayerA < 25.0F,
                    "Calm surrendered Pillager should face interacting Player A over closer bystander, err=" + errPlayerA);

            // Living-attacker damage breaks calm surrender and must immediately release attention.
            pillager.hurt(h.getLevel().damageSources().playerAttack(playerA), 2.0F);
            h.assertFalse(InteractionAttention.isAttending(pillager),
                    "Damaging a surrendered Pillager must immediately release interaction attention");
            TestPlayers.leave(playerA);
            TestPlayers.leave(closerBystander);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH, timeoutTicks = 90)
    public static void emergencyDamageAndApproachingAttackerReleaseImmediately(GameTestHelper h) {
        walledFloor(h);
        WanderingTrader damagedTrader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(4, 1, 7));
        pair(h, damagedTrader);

        WanderingTrader threatenedTrader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(10, 1, 7));
        pair(h, threatenedTrader);

        ServerPlayer playerA = TestPlayers.join(h.getLevel(), "attn_emg_a",
                h.absoluteVec(new Vec3(4.5D, 1.0D, 9.5D)), false);
        ServerPlayer playerB = TestPlayers.join(h.getLevel(), "attn_emg_b",
                h.absoluteVec(new Vec3(10.5D, 1.0D, 9.5D)), false);

        h.assertTrue(click(playerA, damagedTrader), "Click should lock damagedTrader");
        h.assertTrue(click(playerB, threatenedTrader), "Click should lock threatenedTrader");
        h.assertTrue(InteractionAttention.isHoldingMovement(damagedTrader), "damagedTrader should start held");
        h.assertTrue(InteractionAttention.isHoldingMovement(threatenedTrader), "threatenedTrader should start held");

        h.runAtTickTime(4, () -> {
            // 1. Confirmed damage immediately releases damagedTrader and triggers danger lockout.
            damagedTrader.hurt(h.getLevel().damageSources().magic(), 1.0F);
            h.assertFalse(InteractionAttention.isHoldingMovement(damagedTrader),
                    "Damage must immediately release attention lock");
            h.assertFalse(hasAttentionGoal(damagedTrader), "Goal must detach immediately on damage");

            // 2. Approaching hostile mob targeting threatenedTrader releases hold before first hit.
            Zombie zombie = spawn(h, EntityType.ZOMBIE, new BlockPos(10, 1, 4));
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            zombie.setTarget(threatenedTrader);
        });

        h.runAtTickTime(12, () -> {
            h.assertFalse(InteractionAttention.isHoldingMovement(damagedTrader),
                    "Danger lockout must prevent immediate re-pinning after damage");
            h.assertFalse(InteractionAttention.isHoldingMovement(threatenedTrader),
                    "Approaching mob targeting a peaceful actor must release hold proactively");
            h.assertFalse(hasAttentionGoal(threatenedTrader),
                    "Goal must detach when imminent attacker approaches");
            TestPlayers.leave(playerA);
            TestPlayers.leave(playerB);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH_CONFIG, timeoutTicks = 90)
    public static void invalidatedTerminationsAndConfigToggleCleanUpWithoutLeaks(GameTestHelper h) {
        walledFloor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(7, 1, 7));
        Villager proxy = pair(h, trader);
        ServerPlayer player = TestPlayers.join(h.getLevel(), "attn_clean",
                h.absoluteVec(new Vec3(9.5D, 1.0D, 7.5D)), false);

        h.assertTrue(click(player, trader), "Initial click should lock trader");
        h.assertTrue(InteractionAttention.isHoldingMovement(trader), "Trader should be held");

        // 1. Out-of-range releases and clears stale MCA session (>20 blocks).
        h.runAtTickTime(4, () -> player.moveTo(h.absoluteVec(new Vec3(32.0D, 1.0D, 7.5D))));

        h.runAtTickTime(8, () -> {
            h.assertFalse(InteractionAttention.isHoldingMovement(trader), "Out of range must release lock");
            h.assertFalse(hasAttentionGoal(trader), "Out of range must detach goal");
            h.assertTrue(McaBinding.interactingPlayer(proxy).isEmpty(),
                    "Far out-of-range player must clear stale MCA interactingPlayer");

            // 2. Player invalidation (logout / dimension change / death) releases immediately.
            player.moveTo(h.absoluteVec(new Vec3(9.5D, 1.0D, 7.5D)));
            h.assertTrue(click(player, trader), "Re-click in range should lock again");
            h.assertTrue(InteractionAttention.isHoldingMovement(trader), "Trader should re-lock");
            InteractionAttention.onPlayerInvalidated(h.getLevel().getServer(), player.getUUID());
            h.assertFalse(InteractionAttention.isHoldingMovement(trader), "Player invalidation must release lock");
            h.assertTrue(McaBinding.interactingPlayer(proxy).isEmpty(),
                    "Player invalidation must clear stale MCA session");
        });

        h.runAtTickTime(12, () -> {
            // 3. Config disabled live releases immediately.
            h.assertTrue(click(player, trader), "Re-click should lock before config toggle");
            h.assertTrue(InteractionAttention.isHoldingMovement(trader), "Trader should lock before config toggle");
            ConfigAccess.pin(McaMobCompatConfig.SERVER.holdDuringInteraction, false);
        });

        h.runAtTickTime(16, () -> {
            h.assertFalse(InteractionAttention.isHoldingMovement(trader),
                    "Disabling holdDuringInteraction must release lock");
            h.assertFalse(hasAttentionGoal(trader), "Disabling holdDuringInteraction must detach goal");
            ConfigAccess.unpin(McaMobCompatConfig.SERVER.holdDuringInteraction);

            // 4. Discarding actor releases without leaking lock entries.
            h.assertTrue(click(player, trader), "Re-click after restoring config should lock");
            h.assertTrue(InteractionAttention.isHoldingMovement(trader), "Trader should lock before discard");
            trader.discard();
            h.assertFalse(InteractionAttention.isHoldingMovement(trader), "Discarding actor must release lock");
            TestPlayers.leave(player);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH, timeoutTicks = 90)
    public static void waterFloatingPreservedAndProxyLookFallbackExpiresCleanly(GameTestHelper h) {
        walledFloor(h);
        // Build a 3x3 water tank (y=1..2 water, walls around it, ledge on East for player).
        for (int x = 2; x <= 6; x++) {
            for (int z = 2; z <= 6; z++) {
                boolean rim = x == 2 || x == 6 || z == 2 || z == 6;
                for (int y = 1; y <= 2; y++) {
                    h.setBlock(new BlockPos(x, y, z), rim ? Blocks.STONE : Blocks.WATER);
                }
            }
        }
        WanderingTrader swimmer = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(4, 2, 4));
        pair(h, swimmer);
        ServerPlayer poolPlayer = TestPlayers.join(h.getLevel(), "attn_pool",
                h.absoluteVec(new Vec3(6.5D, 3.0D, 4.5D)), false);
        h.assertTrue(click(poolPlayer, swimmer), "Pool player click should lock swimming trader");

        // Second trader on dry stone for external proxy LOOK_TARGET (Conversations chat-mode fallback).
        WanderingTrader chatTrader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(10, 1, 10));
        Villager chatProxy = pair(h, chatTrader);
        ServerPlayer chatPlayer = TestPlayers.join(h.getLevel(), "attn_chat",
                h.absoluteVec(new Vec3(12.5D, 1.0D, 10.5D)), false);

        // Simulate external conversation addon refreshing LOOK_TARGET on proxy on ticks 1..4.
        for (int t = 1; t <= 4; t++) {
            h.runAtTickTime(t, () -> chatProxy.getBrain()
                    .setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(chatPlayer, true)));
        }

        h.runAtTickTime(5, () -> {
            h.assertTrue(InteractionAttention.isHoldingMovement(chatTrader),
                    "External proxy LOOK_TARGET should engage fallback hold");
            h.assertTrue(InteractionAttention.attendedPlayer(chatTrader) == chatPlayer,
                    "Fallback hold should track chatPlayer");
        });

        h.runAtTickTime(24, () -> {
            // Fallback lease (2 ticks) must have expired cleanly once external refreshes stopped.
            h.assertFalse(InteractionAttention.isHoldingMovement(chatTrader),
                    "Proxy LOOK_TARGET fallback must expire automatically when refreshes stop");
            h.assertFalse(hasAttentionGoal(chatTrader), "Fallback goal must detach after lease expiry");

            // Swimming locked trader must have floated (Goal.Flag.JUMP unblocked) and not drowned.
            h.assertTrue(swimmer.isAlive(), "Locked trader in water must survive");
            h.assertTrue(swimmer.getAirSupply() > swimmer.getMaxAirSupply() / 2,
                    "Locked trader must keep floating instead of drowning; air=" + swimmer.getAirSupply());
            double minFloatY = h.absolutePos(new BlockPos(4, 1, 4)).getY() + 0.8D;
            h.assertTrue(swimmer.getY() >= minFloatY,
                    "Expected FloatGoal to keep swimmer afloat above " + minFloatY + ", y=" + swimmer.getY());
            TestPlayers.leave(poolPlayer);
            TestPlayers.leave(chatPlayer);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, templateNamespace = McaMobCompatTests.CORE,
            batch = BATCH, timeoutTicks = 110)
    public static void mountedActorHoldsMountAndResumesWhenClosed(GameTestHelper h) {
        walledFloor(h);
        net.minecraft.world.entity.animal.horse.Horse horse = spawn(h, EntityType.HORSE, new BlockPos(10, 1, 7));
        horse.setTamed(true);
        Vec3 westDest = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 7)));
        horse.goalSelector.addGoal(0, new UnflaggedWanderAndLookGoal(horse, westDest));

        WanderingTrader rider = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(10, 2, 7));
        rider.setYRot(90.0F);
        rider.setYHeadRot(90.0F);
        rider.yBodyRot = 90.0F;
        h.assertTrue(rider.startRiding(horse, true), "Expected trader to mount horse");
        Villager proxy = pair(h, rider);

        ServerPlayer player = TestPlayers.join(h.getLevel(), "attn_mount",
                h.absoluteVec(new Vec3(12.5D, 1.0D, 7.5D)), false);
        Vec3 horseStart = horse.position();

        h.assertTrue(click(player, rider), "Expected click on mounted trader to open MCA");
        h.assertTrue(InteractionAttention.isHoldingMovement(rider), "Mounted rider should be held");

        h.runAtTickTime(18, () -> {
            double mountDrift = horse.position().distanceTo(horseStart);
            h.assertTrue(mountDrift < 0.45D,
                    "Mount should stay stationary while conversing rider is held; drift=" + mountDrift);
            float headErr = yawErrorTo(rider, player, rider.getYHeadRot());
            h.assertTrue(headErr < 25.0F, "Mounted rider should turn head to face player; err=" + headErr);

            sendMcaCloseRequest(h, player, proxy);
            h.assertFalse(InteractionAttention.isHoldingMovement(rider), "Closing should release mounted rider");
        });

        h.runAtTickTime(55, () -> {
            double mountMoved = horse.position().distanceTo(horseStart);
            h.assertTrue(mountMoved > 1.0D,
                    "Mount should resume normal movement once rider interaction closes; moved=" + mountMoved);
            TestPlayers.leave(player);
            h.succeed();
        });
    }
}
