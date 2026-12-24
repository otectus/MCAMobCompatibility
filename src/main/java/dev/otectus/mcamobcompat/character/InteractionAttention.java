package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.ProxyEffects;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ambush.AmbushContext;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaMemories;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.PositionTracker;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.trading.Merchant;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative attention controller for all mobs bridged by MCA: Mob Compatibility.
 *
 * <p>While a player is actively interacting or conversing with a bridged character's MCA identity
 * (via vanilla MCA screens/dialogue, {@code MCA: Conversations} GUI or chat mode, or another
 * companion mod writing {@code LOOK_TARGET} onto the hidden proxy), the visible native actor:
 * <ul>
 *   <li>Stops self-directed locomotion without setting {@code NoAI}, altering attributes, mutating
 *       native orders/work state, or disabling survival behaviors (gravity, knockback, water
 *       floating, threat detection).</li>
 *   <li>Smoothly turns its head and body to face and continue tracking the interacting player.</li>
 *   <li>Excludes currently hostile mobs and releases immediately on the exact tick hostility,
 *       targeting, damage, fire/lava/freezing/suffocation/drowning, panic, or an imminent threat
 *       appears.</li>
 *   <li>Restores normal AI cleanly on every termination path: menu close, conversation end,
 *       disconnect, death, dimension change, range exit, actor unload/discard, config toggle,
 *       multiplayer takeover, or server stop.</li>
 * </ul>
 *
 * <p><b>Layered mechanism for universal compatibility:</b>
 * <ol>
 *   <li><b>Temporary {@link InteractionAttentionGoal}</b> (priority {@code -2}, {@code MOVE + LOOK})
 *       attached only while held and detached immediately on release — cleanly suspends all
 *       properly-flagged goals without wasting pathfinding CPU.</li>
 *   <li><b>Narrow {@code Mob#serverAiStep} hook ({@code MobAttentionHook})</b> gated by an O(1)
 *       {@link #hasActiveLocks()} check — catches third-party goals that omit {@code Goal.Flag.MOVE}
 *       or {@code Goal.Flag.LOOK} (e.g. Recruits, Workers, Guard Villagers checkpoint return, Kobolds),
 *       Brain-based mobs executing in {@code customServerAiStep()}, and custom {@code MoveControl}s
 *       right before {@code moveControl.tick()} and {@code lookControl.tick()} run.</li>
 * </ol>
 */
public final class InteractionAttention {

    /** Living-attacker hurt recency window (ticks) treated as an active combat emergency. */
    private static final int RECENT_ATTACKER_TICKS = 100;

    /** Stale unverified lock expiry (ticks) if a held actor stops ticking (unload/throttle). */
    private static final long STALE_LOCK_TICKS = 40L;

    /** Periodic cadence (ticks) for swelling-creeper checks on actively held actors only. */
    private static final int THREAT_CHECK_INTERVAL = 4;

    /** Radius (blocks) within which an ignited/swelling creeper breaks an active hold. */
    private static final double SWELLING_CREEPER_RANGE = 8.0D;

    /** Squared radius (6 blocks) within which an approaching mob targeting the actor breaks an active hold. */
    private static final double ATTACKER_APPROACH_RANGE_SQR = 36.0D;

    /** Active attention locks keyed by native actor UUID. Empty when nobody is interacting. */
    private static final Map<UUID, ActiveLock> ACTIVE = new ConcurrentHashMap<>();

    /** Per-actor danger lockout expiry (gameTime) preventing immediate re-capture after damage. */
    private static final Map<UUID, Long> DANGER_LOCKOUT = new ConcurrentHashMap<>();

    /** Rolling 2-tick lease for unrecognized external addons writing LOOK_TARGET onto a NoAI proxy. */
    private static final Map<UUID, FallbackLease> FALLBACK_LOOK_LEASES = new ConcurrentHashMap<>();

    /** Cached mapping-independent handle to {@link MoveControl}'s protected {@code Operation} field and {@code WAIT} constant. */
    private static volatile Field moveOperationField;
    private static volatile Object moveOperationWait;
    private static volatile boolean moveOperationResolved;

    private record FallbackLease(UUID playerId, long untilTick) {
    }

    private static final class ActiveLock {
        final UUID actorId;
        final UUID proxyId;
        volatile UUID playerId;
        volatile InteractionAttentionPolicy.Source source;
        volatile InteractionAttentionPolicy.Mode mode;
        volatile double maxRangeSqr;
        volatile WeakReference<Mob> actorRef;
        volatile WeakReference<Villager> proxyRef;
        volatile WeakReference<InteractionAttentionGoal> goalRef;
        volatile boolean wroteActorBrainLook;
        volatile long lastVerifiedTick;
        volatile long lastAppliedTick;

        ActiveLock(Mob actor, Villager proxy, UUID playerId,
                   InteractionAttentionPolicy.Source source,
                   InteractionAttentionPolicy.Mode mode,
                   double maxRangeSqr,
                   long gameTime) {
            this.actorId = actor.getUUID();
            this.proxyId = proxy.getUUID();
            this.playerId = playerId;
            this.source = source;
            this.mode = mode;
            this.maxRangeSqr = maxRangeSqr;
            this.actorRef = new WeakReference<>(actor);
            this.proxyRef = new WeakReference<>(proxy);
            this.lastVerifiedTick = gameTime;
            this.lastAppliedTick = Long.MIN_VALUE;
        }
    }

    private InteractionAttention() {
    }

    // ----------------------------------------------------------------------------- fast-path queries

    /** O(1) check used by {@code MobAttentionHook} so idle worlds pay zero per-mob overhead. */
    public static boolean hasActiveLocks() {
        return !ACTIVE.isEmpty();
    }

    /** Whether {@code actor} currently has movement suppressed for an active interaction/conversation. */
    public static boolean isHoldingMovement(Mob actor) {
        if (actor == null || ACTIVE.isEmpty()) {
            return false;
        }
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        return lock != null && lock.mode == InteractionAttentionPolicy.Mode.HOLD;
    }

    /** Whether {@code actor} is currently attending to a player (holding or facing). */
    public static boolean isAttending(Mob actor) {
        if (actor == null || ACTIVE.isEmpty()) {
            return false;
        }
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        return lock != null && lock.mode != InteractionAttentionPolicy.Mode.NONE;
    }

    /** The live player {@code actor} is currently attending to in the same level, or {@code null}. */
    public static ServerPlayer attendedPlayer(Mob actor) {
        if (actor == null || ACTIVE.isEmpty()) {
            return null;
        }
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        if (lock == null || lock.mode == InteractionAttentionPolicy.Mode.NONE) {
            return null;
        }
        return resolveLivePlayer(actor, lock.playerId);
    }

    /** Called by {@link InteractionAttentionGoal#canUse()} and {@code canContinueToUse()} (read-only). */
    static boolean isGoalActive(Mob actor) {
        if (actor == null || !actor.isAlive() || actor.isRemoved() || actor.isNoAi()
                || SurrenderState.isCalm(actor) || ACTIVE.isEmpty()) {
            return false;
        }
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        if (lock == null || lock.mode != InteractionAttentionPolicy.Mode.HOLD) {
            return false;
        }
        if (actor.getTarget() != null || actor.hurtTime > 0 || actor.isOnFire() || actor.isFreezing()
                || actor.isInLava() || actor.isInWall() || actor.isSleeping() || actor.isAggressive()) {
            return false;
        }
        return resolveLivePlayer(actor, lock.playerId) != null;
    }

    /** Called by {@link InteractionAttentionGoal#start()} and {@code tick()} (never mutates goalSelector). */
    static void applyGoalHold(Mob actor) {
        if (actor == null || ACTIVE.isEmpty()) {
            return;
        }
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        if (lock == null || lock.mode != InteractionAttentionPolicy.Mode.HOLD) {
            return;
        }
        ServerPlayer player = resolveLivePlayer(actor, lock.playerId);
        if (player == null) {
            return;
        }
        stopLocomotion(actor);
        resetMoveControl(actor);
        holdControlledMount(actor);
        facePlayer(actor, player, lock);
    }

    // ----------------------------------------------------------------------------- interaction events

    /**
     * Called from {@code GuardBridgeHandler} immediately after forwarding a click to {@code proxy}.
     * Engages attention on tick 0 if MCA actually opened an interaction session for {@code player},
     * and releases any older MCA interaction lock {@code player} still held on another actor.
     */
    public static void onInteractionForwarded(Mob actor, Villager proxy, ServerPlayer player) {
        if (actor == null || proxy == null || player == null
                || !(actor.level() instanceof ServerLevel level)) {
            return;
        }
        Optional<Player> interacting = McaBinding.interactingPlayer(proxy);
        if (interacting.isEmpty() || !player.getUUID().equals(interacting.get().getUUID())) {
            return;
        }
        // A player can only have one MCA InteractScreen open at a time: release any prior mob immediately.
        releaseOtherMcaInteractionsForPlayer(actor.getUUID(), player.getUUID());
        tickPair(level, actor, proxy);
    }

    /**
     * Head of MCA's {@code InteractionCloseRequest}. Returns {@code true} to cancel a stale,
     * tokenless close packet from an earlier player after another player has taken over this bridged
     * character's interaction; otherwise releases the sender's lock synchronously and lets MCA close.
     */
    public static boolean shouldCancelNativeClose(Object request, ServerPlayer player) {
        if (player == null || request == null) {
            return false;
        }
        UUID villagerId = McaBinding.dialogueVillager(request).orElse(null);
        if (villagerId == null || !(player.serverLevel().getEntity(villagerId) instanceof Villager proxy)) {
            return false;
        }
        if (!GuardProxy.isProxy(proxy)) {
            return false;
        }
        Hooks.called(Hooks.MCA_INTERACTION_CLOSE);
        Optional<Player> current = McaBinding.interactingPlayer(proxy);
        if (current.isPresent() && !current.get().getUUID().equals(player.getUUID())) {
            McaMobCompat.debug("Ignored stale InteractionCloseRequest for proxy {} from {} (owned by {}).",
                    villagerId, player.getGameProfile().getName(), current.get().getGameProfile().getName());
            return true;
        }
        Mob actor = GuardProxy.guardOf(proxy);
        if (actor != null) {
            releaseIfOwned(actor, player.getUUID(), InteractionAttentionPolicy.Source.MCA_INTERACTION);
        }
        return false;
    }

    /** Called when an explicit command/action exits MCA's screen (Go Home, Other, Trade, Settle, Redeem). */
    public static void onCommandReleased(Mob actor) {
        if (actor != null) {
            release(actor);
        }
    }

    /**
     * Called when a bridged actor takes confirmed damage: immediately releases any active attention
     * lock and starts a brief danger lockout so the actor can react freely without being recaptured.
     */
    public static void onActorDamaged(Mob actor, boolean livingAttacker) {
        if (actor == null || actor.level().isClientSide) {
            return;
        }
        long now = actor.level().getGameTime();
        DANGER_LOCKOUT.put(actor.getUUID(), now + InteractionAttentionPolicy.DAMAGE_LOCKOUT_TICKS);
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        if (lock == null) {
            return;
        }
        Villager proxy = lock.proxyRef.get();
        UUID ownerId = lock.playerId;
        InteractionAttentionPolicy.Source source = lock.source;
        release(actor);
        if (livingAttacker && source == InteractionAttentionPolicy.Source.MCA_INTERACTION
                && proxy != null && proxy.isAlive()
                && !ConversationsAttentionBridge.query(proxy.getUUID()).isPresent()) {
            // Unmanaged vanilla MCA screen: close cleanly if still pointing at the same player.
            McaBinding.interactingPlayer(proxy)
                    .filter(p -> p.getUUID().equals(ownerId))
                    .ifPresent(ignored -> {
                        McaBinding.stopInteracting(proxy);
                        McaBinding.clearInteractingPlayer(proxy);
                    });
        }
    }

    // ----------------------------------------------------------------------------- per-tick driver

    /**
     * Evaluates and updates interaction attention for one live bridged pair during
     * {@code GuardProxySync.tick}. Cheap when nobody is interacting with this character.
     */
    public static void tickPair(ServerLevel level, Mob actor, Villager proxy) {
        if (level == null || actor == null || proxy == null) {
            return;
        }
        long now = level.getGameTime();
        InteractionAttentionPolicy.Candidate mcaCandidate = resolveMcaCandidate(proxy);
        InteractionAttentionPolicy.Candidate convCandidate = resolveConversationsCandidate(proxy);
        InteractionAttentionPolicy.Candidate fallbackCandidate =
                resolveProxyLookFallback(actor, proxy, now, convCandidate != null);

        InteractionAttentionPolicy.Candidate selected = InteractionAttentionPolicy.selectCandidate(
                mcaCandidate, convCandidate, fallbackCandidate);
        if (selected == null) {
            if (ACTIVE.containsKey(actor.getUUID())) {
                release(actor);
            }
            return;
        }

        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        boolean adapterActive = adapter != null && adapter.isActive() && adapter.mcaSocialBehavior();
        boolean actorUsable = actor.isAlive() && !actor.isRemoved() && !actor.isNoAi() && !actor.isSleeping();

        ServerPlayer player = resolveLivePlayer(actor, selected.playerId());
        boolean playerUsable = player != null;

        double maxRangeSqr = InteractionAttentionPolicy.maxRangeSqr(selected);
        boolean withinRange = playerUsable && actor.distanceToSqr(player) <= maxRangeSqr;

        boolean calmSurrender = SurrenderState.isCalm(actor);
        boolean hostile = isHostile(actor, adapter, player, calmSurrender);
        boolean socialAllowed = adapterActive && playerUsable
                && adapter.socialAccess(actor, player).allowed()
                && AmbushContext.socialAccess(actor, player).allowed();
        boolean emergency = isEmergency(level, actor, adapter);

        Long lockoutUntil = DANGER_LOCKOUT.get(actor.getUUID());
        boolean dangerLockedOut = lockoutUntil != null && now < lockoutUntil;
        if (lockoutUntil != null && now >= lockoutUntil) {
            DANGER_LOCKOUT.remove(actor.getUUID(), lockoutUntil);
        }

        boolean configEnabled = ConfigAccess.bool(McaMobCompatConfig.SERVER.holdDuringInteraction, true);
        boolean restrained = ProxyEffects.isHeld(actor);

        InteractionAttentionPolicy.Context ctx = new InteractionAttentionPolicy.Context(
                configEnabled,
                actorUsable,
                adapterActive,
                playerUsable,
                withinRange,
                hostile,
                socialAllowed,
                emergency,
                dangerLockedOut,
                selected.source(),
                selected.requestsMovementHold(),
                restrained);

        InteractionAttentionPolicy.Decision decision = InteractionAttentionPolicy.decide(ctx);
        if (!decision.isActive()) {
            boolean wasActive = ACTIVE.containsKey(actor.getUUID());
            if (wasActive) {
                release(actor);
            }
            if (decision.triggersDangerLockout() && actor.hurtTime > 0) {
                DANGER_LOCKOUT.put(actor.getUUID(), now + InteractionAttentionPolicy.DAMAGE_LOCKOUT_TICKS);
            }
            // Clear stale MCA interactingPlayer on disconnect, death, dimension change, or far out-of-range
            // (when not managed by MCA: Conversations' distance grace band).
            if (decision.shouldClearStaleMcaSession()
                    && selected.source() == InteractionAttentionPolicy.Source.MCA_INTERACTION
                    && convCandidate == null) {
                boolean clearRange = decision == InteractionAttentionPolicy.Decision.RELEASE_INVALID_PLAYER
                        || (player != null && actor.distanceToSqr(player)
                        > InteractionAttentionPolicy.STALE_MCA_SESSION_CLEAR_RANGE
                        * InteractionAttentionPolicy.STALE_MCA_SESSION_CLEAR_RANGE);
                if (clearRange) {
                    clearStaleMcaSessionIfOwner(proxy, selected.playerId(),
                            decision == InteractionAttentionPolicy.Decision.RELEASE_OUT_OF_RANGE);
                }
            }
            return;
        }

        engageOrUpdate(actor, proxy, player, selected, decision.mode(), maxRangeSqr, now);
    }

    /**
     * Called from {@code MobAttentionHook} inside {@code Mob#serverAiStep()} immediately BEFORE
     * {@code moveControl.tick()} and {@code lookControl.tick()} execute.
     *
     * <p>Zero-cost fast path for non-locked mobs. For an actively held mob, catches unflagged
     * third-party goals, Brain behaviors in {@code customServerAiStep()}, and queued
     * {@code MoveControl} commands, while instantaneously releasing if {@code targetSelector}
     * acquired an enemy or an emergency occurred during this tick.
     */
    public static void beforeControls(Mob mob) {
        if (mob == null || ACTIVE.isEmpty() || mob.level().isClientSide) {
            return;
        }
        ActiveLock lock = ACTIVE.get(mob.getUUID());
        if (lock == null) {
            if (isMountOfHeldRider(mob)) {
                stopLocomotion(mob);
                resetMoveControl(mob);
            }
            return;
        }
        Hooks.called(Hooks.MOB_ATTENTION);
        long now = mob.level().getGameTime();
        ServerPlayer player = resolveLivePlayer(mob, lock.playerId);
        if (!fastStillValid(mob, player, lock, now)) {
            release(mob);
            return;
        }
        lock.lastAppliedTick = now;
        if (lock.mode == InteractionAttentionPolicy.Mode.HOLD) {
            stopLocomotion(mob);
            resetMoveControl(mob);
            holdControlledMount(mob);
        }
        facePlayer(mob, player, lock);
    }

    /**
     * Called from {@code MobAttentionHook} at {@code TAIL} of {@code Mob#serverAiStep()}, right
     * after {@code moveControl.tick()} and {@code lookControl.tick()} ran.
     *
     * <p>Guards against exotic custom {@code MoveControl} subclasses that ignore
     * {@code Operation.WAIT}, and smoothly aligns entity yaw toward head yaw when unmounted so
     * renderers and {@code GuardProxySync#pin} agree without snapping.
     */
    public static void afterControls(Mob mob) {
        if (mob == null || ACTIVE.isEmpty() || mob.level().isClientSide) {
            return;
        }
        ActiveLock lock = ACTIVE.get(mob.getUUID());
        if (lock == null) {
            if (isMountOfHeldRider(mob)) {
                mob.setZza(0.0F);
                mob.setXxa(0.0F);
                if (!mob.getNavigation().isDone()) {
                    mob.getNavigation().stop();
                }
            }
            return;
        }
        if (lock.lastAppliedTick != mob.level().getGameTime()) {
            return;
        }
        if (lock.mode == InteractionAttentionPolicy.Mode.HOLD) {
            mob.setZza(0.0F);
            mob.setXxa(0.0F);
            if (!mob.getNavigation().isDone()) {
                mob.getNavigation().stop();
            }
        }
        if (!mob.isPassenger() && !mob.isSleeping()) {
            float aligned = InteractionAttentionPolicy.rotateTowards(
                    mob.getYRot(), mob.getYHeadRot(), InteractionAttentionPolicy.BODY_YAW_STEP_DEGREES);
            mob.setYRot(aligned);
        }
    }

    // ----------------------------------------------------------------------------- lifecycle cleanup

    /** Releases any active lock on {@code actor} and detaches its temporary attention goal cleanly. */
    public static void release(Mob actor) {
        if (actor == null) {
            return;
        }
        ActiveLock removed = ACTIVE.remove(actor.getUUID());
        FALLBACK_LOOK_LEASES.remove(actor.getUUID());
        if (removed != null) {
            cleanupLock(actor, removed);
        } else {
            detachAnyGoal(actor);
        }
    }

    /** Releases an active lock by actor UUID (for unload/death/sweep when Mob ref may be weak). */
    public static void release(UUID actorId) {
        if (actorId == null) {
            return;
        }
        ActiveLock removed = ACTIVE.remove(actorId);
        FALLBACK_LOOK_LEASES.remove(actorId);
        if (removed != null) {
            cleanupLock(removed.actorRef.get(), removed);
        }
    }

    /**
     * Called from {@code GuardProxyHandler#onLeaveLevel} for any mob (native actor or hidden proxy)
     * leaving a server level for any reason (unload, dimension change, Carry On, discard, death).
     */
    public static void onEntityLeaving(Mob mob) {
        if (mob == null) {
            return;
        }
        if (GuardProxy.isProxy(mob)) {
            UUID actorId = GuardProxy.linkedGuardUuid(mob);
            if (actorId != null) {
                ActiveLock lock = ACTIVE.get(actorId);
                if (lock != null && lock.proxyId.equals(mob.getUUID())) {
                    UUID owner = lock.playerId;
                    release(actorId);
                    if (mob instanceof Villager proxy) {
                        clearStaleMcaSessionIfOwner(proxy, owner, false);
                    }
                }
            }
            return;
        }
        ActiveLock lock = ACTIVE.get(mob.getUUID());
        if (lock != null) {
            Villager proxy = lock.proxyRef.get();
            UUID owner = lock.playerId;
            release(mob);
            if (proxy != null && !proxy.isRemoved()) {
                clearStaleMcaSessionIfOwner(proxy, owner, false);
            }
        } else {
            detachAnyGoal(mob);
        }
    }

    /** Releases {@code actor}'s lock only if currently owned by {@code playerId} and {@code source}. */
    private static void releaseIfOwned(Mob actor, UUID playerId, InteractionAttentionPolicy.Source source) {
        if (actor == null || playerId == null) {
            return;
        }
        ActiveLock existing = ACTIVE.get(actor.getUUID());
        if (existing != null && playerId.equals(existing.playerId) && existing.source == source) {
            release(actor);
        }
    }

    /** Called on player logout, dimension change, respawn, or death. */
    public static void onPlayerInvalidated(MinecraftServer server, UUID playerId) {
        if (playerId == null || ACTIVE.isEmpty()) {
            return;
        }
        for (ActiveLock lock : java.util.List.copyOf(ACTIVE.values())) {
            if (!playerId.equals(lock.playerId)) {
                continue;
            }
            Villager proxy = lock.proxyRef.get();
            Mob actor = lock.actorRef.get();
            release(lock.actorId);
            if (proxy != null && !proxy.isRemoved()) {
                clearStaleMcaSessionIfOwner(proxy, playerId, false);
            } else if (actor != null && !actor.isRemoved()) {
                Villager resolved = GuardProxy.proxyOf(actor);
                if (resolved != null) {
                    clearStaleMcaSessionIfOwner(resolved, playerId, false);
                }
            }
        }
    }

    /** Releases all active locks whose actor lives in an unloading {@link ServerLevel}. */
    public static void onLevelUnload(ServerLevel level) {
        if (level == null || ACTIVE.isEmpty()) {
            return;
        }
        for (ActiveLock lock : java.util.List.copyOf(ACTIVE.values())) {
            Mob actor = lock.actorRef.get();
            if (actor == null || actor.level() == level) {
                release(lock.actorId);
            }
        }
    }

    /** Releases all active holds immediately when {@code [characters] holdDuringInteraction} turns off. */
    public static void onConfigDisabled() {
        if (ACTIVE.isEmpty()) {
            return;
        }
        for (UUID actorId : java.util.List.copyOf(ACTIVE.keySet())) {
            release(actorId);
        }
    }

    /** Periodic O(active-locks) sweep for GC'd, unloaded, frozen, or player-less locks. */
    public static void onServerTickEnd(MinecraftServer server) {
        if (server == null || server.getTickCount() % 20 != 0) {
            return;
        }
        long overworldTime = server.overworld().getGameTime();
        if (!ACTIVE.isEmpty()) {
            for (ActiveLock lock : java.util.List.copyOf(ACTIVE.values())) {
                Mob actor = lock.actorRef.get();
                if (actor == null || !actor.isAlive() || actor.isRemoved()) {
                    release(lock.actorId);
                    continue;
                }
                long actorTime = actor.level().getGameTime();
                if (actorTime - lock.lastVerifiedTick > STALE_LOCK_TICKS) {
                    release(actor);
                    continue;
                }
                ServerPlayer player = resolveLivePlayer(actor, lock.playerId);
                if (player == null) {
                    Villager proxy = lock.proxyRef.get();
                    UUID staleOwner = lock.playerId;
                    release(actor);
                    if (proxy != null && !proxy.isRemoved()) {
                        clearStaleMcaSessionIfOwner(proxy, staleOwner, false);
                    }
                }
            }
        }
        if (!DANGER_LOCKOUT.isEmpty()) {
            DANGER_LOCKOUT.entrySet().removeIf(entry -> overworldTime >= entry.getValue());
        }
        if (!FALLBACK_LOOK_LEASES.isEmpty()) {
            FALLBACK_LOOK_LEASES.entrySet().removeIf(entry -> overworldTime > entry.getValue().untilTick());
        }
    }

    /** Drops all transient state on server stop (integrated server world switch safety). */
    public static void clear() {
        for (ActiveLock lock : java.util.List.copyOf(ACTIVE.values())) {
            cleanupLock(lock.actorRef.get(), lock);
        }
        ACTIVE.clear();
        DANGER_LOCKOUT.clear();
        FALLBACK_LOOK_LEASES.clear();
        ConversationsAttentionBridge.clear();
    }

    /** Diagnostics/test helper: current number of active attention locks. */
    static int activeCountForTest() {
        return ACTIVE.size();
    }

    // ----------------------------------------------------------------------------- internals

    private static void engageOrUpdate(Mob actor, Villager proxy, ServerPlayer player,
                                       InteractionAttentionPolicy.Candidate selected,
                                       InteractionAttentionPolicy.Mode mode,
                                       double maxRangeSqr,
                                       long now) {
        ActiveLock lock = ACTIVE.get(actor.getUUID());
        if (lock == null) {
            lock = new ActiveLock(actor, proxy, player.getUUID(), selected.source(), mode, maxRangeSqr, now);
            ACTIVE.put(actor.getUUID(), lock);
        } else {
            // Seamless in-place update or multiplayer handoff with zero unheld tick gap.
            lock.playerId = player.getUUID();
            lock.source = selected.source();
            lock.mode = mode;
            lock.maxRangeSqr = maxRangeSqr;
            lock.actorRef = new WeakReference<>(actor);
            lock.proxyRef = new WeakReference<>(proxy);
            lock.lastVerifiedTick = now;
        }

        if (mode == InteractionAttentionPolicy.Mode.HOLD && !SurrenderState.isCalm(actor)) {
            attachGoalIfNeeded(actor, lock);
            stopLocomotion(actor);
            holdControlledMount(actor);
        } else {
            detachGoal(actor, lock);
        }
        facePlayer(actor, player, lock);
    }

    private static void releaseOtherMcaInteractionsForPlayer(UUID keepActorId, UUID playerId) {
        if (ACTIVE.isEmpty()) {
            return;
        }
        for (ActiveLock lock : java.util.List.copyOf(ACTIVE.values())) {
            if (lock.source == InteractionAttentionPolicy.Source.MCA_INTERACTION
                    && playerId.equals(lock.playerId)
                    && !keepActorId.equals(lock.actorId)) {
                Villager oldProxy = lock.proxyRef.get();
                release(lock.actorId);
                if (oldProxy != null && !oldProxy.isRemoved()) {
                    clearStaleMcaSessionIfOwner(oldProxy, playerId, false);
                }
            }
        }
    }

    private static InteractionAttentionPolicy.Candidate resolveMcaCandidate(Villager proxy) {
        Optional<Player> talking = McaBinding.interactingPlayer(proxy);
        if (talking.isEmpty() || !(talking.get() instanceof ServerPlayer player)) {
            return null;
        }
        return new InteractionAttentionPolicy.Candidate(
                player.getUUID(),
                InteractionAttentionPolicy.Source.MCA_INTERACTION,
                true,
                InteractionAttentionPolicy.DEFAULT_MAX_RANGE);
    }

    private static InteractionAttentionPolicy.Candidate resolveConversationsCandidate(Villager proxy) {
        Optional<ConversationsAttentionBridge.ExternalHold> hold =
                ConversationsAttentionBridge.query(proxy.getUUID());
        if (hold.isEmpty()) {
            return null;
        }
        ConversationsAttentionBridge.ExternalHold ext = hold.get();
        InteractionAttentionPolicy.Source source = ext.ownsMovement()
                ? InteractionAttentionPolicy.Source.CONVERSATIONS_HOLD
                : InteractionAttentionPolicy.Source.CONVERSATIONS_GLANCE;
        return new InteractionAttentionPolicy.Candidate(ext.playerId(), source, ext.ownsMovement(), ext.maxRange());
    }

    /**
     * Reads and consumes any fresh {@code MemoryModuleType.LOOK_TARGET} pointing to a
     * {@link ServerPlayer} written onto the {@code NoAI} hidden proxy by an external conversation
     * addon. Consuming the memory on every tick guarantees it can never go stale once the external
     * addon stops refreshing it.
     */
    private static InteractionAttentionPolicy.Candidate resolveProxyLookFallback(Mob actor, Villager proxy,
                                                                                 long now,
                                                                                 boolean conversationsBoundHold) {
        UUID observedPlayer = null;
        if (McaMemories.registers(proxy, MemoryModuleType.LOOK_TARGET)) {
            Brain<?> brain = proxy.getBrain();
            PositionTracker tracker = brain.getMemory(MemoryModuleType.LOOK_TARGET).orElse(null);
            if (tracker instanceof EntityTracker entityTracker
                    && entityTracker.getEntity() instanceof ServerPlayer player) {
                observedPlayer = player.getUUID();
                // Always consume on the NoAI proxy so the memory cannot linger after the addon releases.
                brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
            }
        }
        if (conversationsBoundHold) {
            FALLBACK_LOOK_LEASES.remove(actor.getUUID());
            return null;
        }
        if (observedPlayer != null) {
            FALLBACK_LOOK_LEASES.put(actor.getUUID(),
                    new FallbackLease(observedPlayer, now + InteractionAttentionPolicy.FALLBACK_LOOK_LEASE_TICKS));
            return new InteractionAttentionPolicy.Candidate(
                    observedPlayer,
                    InteractionAttentionPolicy.Source.PROXY_LOOK_FALLBACK,
                    true,
                    InteractionAttentionPolicy.DEFAULT_MAX_RANGE);
        }
        FallbackLease lease = FALLBACK_LOOK_LEASES.get(actor.getUUID());
        if (lease != null) {
            if (now <= lease.untilTick()) {
                return new InteractionAttentionPolicy.Candidate(
                        lease.playerId(),
                        InteractionAttentionPolicy.Source.PROXY_LOOK_FALLBACK,
                        true,
                        InteractionAttentionPolicy.DEFAULT_MAX_RANGE);
            }
            FALLBACK_LOOK_LEASES.remove(actor.getUUID(), lease);
        }
        return null;
    }

    private static ServerPlayer resolveLivePlayer(Mob actor, UUID playerId) {
        if (actor == null || playerId == null) {
            return null;
        }
        MinecraftServer server = actor.getServer();
        if (server == null) {
            return null;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null && actor.level().getPlayerByUUID(playerId) instanceof ServerPlayer inLevel) {
            player = inLevel;
        }
        if (player == null || player.hasDisconnected() || !player.isAlive()
                || player.isRemoved() || player.isSpectator() || player.level() != actor.level()) {
            return null;
        }
        return player;
    }

    private static boolean isHostile(Mob actor, NativeCharacterAdapter adapter, ServerPlayer player,
                                     boolean calmSurrender) {
        if (actor.getTarget() != null || SurrenderState.isRetaliating(actor)) {
            return true;
        }
        if (!calmSurrender && actor.isAggressive()) {
            return true;
        }
        if (actor instanceof NeutralMob neutral && (neutral.isAngry()
                || (player != null && neutral.isAngryAt(player)))) {
            return true;
        }
        if (adapter != null) {
            if (player != null && adapter.isHostileTo(actor, player)) {
                return true;
            }
            if (!calmSurrender && adapter.isCurrentlyHostile(actor)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isEmergency(ServerLevel level, Mob actor, NativeCharacterAdapter adapter) {
        if (actor.hurtTime > 0 || actor.isOnFire() || actor.isFreezing()
                || actor.isInLava() || actor.isInWall()) {
            return true;
        }
        if (!actor.canBreatheUnderwater() && actor.getMaxAirSupply() > 0
                && actor.getAirSupply() < actor.getMaxAirSupply() / 2) {
            return true;
        }
        LivingEntity attacker = actor.getLastHurtByMob();
        if (attacker != null && attacker.isAlive()
                && actor.tickCount - actor.getLastHurtByMobTimestamp() < RECENT_ATTACKER_TICKS) {
            return true;
        }
        if (actor instanceof Merchant merchant && merchant.getTradingPlayer() != null) {
            return true;
        }
        if (adapter != null && adapter.socialPauseInterrupted(actor)) {
            return true;
        }
        if (AmbushContext.blocksSocialPause(actor)) {
            return true;
        }
        Brain<?> brain = actor.getBrain();
        if (brain.isActive(Activity.PANIC) || brain.isActive(Activity.AVOID) || brain.isActive(Activity.FIGHT)) {
            return true;
        }
        // If a vanilla PanicGoal or AvoidEntityGoal is already running, do not interrupt fleeing.
        for (WrappedGoal running : actor.goalSelector.getAvailableGoals()) {
            if (running.isRunning()) {
                Goal goal = running.getGoal();
                if (goal instanceof PanicGoal || goal instanceof AvoidEntityGoal<?>) {
                    return true;
                }
            }
        }
        if ((actor.tickCount + actor.getId()) % THREAT_CHECK_INTERVAL == 0
                && hasImminentThreat(level, actor)) {
            return true;
        }
        return false;
    }

    private static boolean hasImminentThreat(ServerLevel level, Mob actor) {
        return !level.getEntitiesOfClass(Mob.class,
                actor.getBoundingBox().inflate(SWELLING_CREEPER_RANGE),
                other -> {
                    if (other == actor || !other.isAlive()) {
                        return false;
                    }
                    if (other instanceof Creeper creeper
                            && (creeper.isIgnited() || creeper.getSwellDir() > 0)) {
                        return true;
                    }
                    return other.getTarget() == actor
                            && other.distanceToSqr(actor) <= ATTACKER_APPROACH_RANGE_SQR;
                }).isEmpty();
    }

    /** Fast inline re-check inside {@code Mob#serverAiStep()} right after target/goal/brain ticking. */
    private static boolean fastStillValid(Mob mob, ServerPlayer player, ActiveLock lock, long now) {
        if (player == null || !mob.isAlive() || mob.isRemoved() || mob.isNoAi() || mob.isSleeping()) {
            return false;
        }
        if (mob.distanceToSqr(player) > lock.maxRangeSqr) {
            return false;
        }
        if (mob.getTarget() != null || mob.hurtTime > 0 || mob.isOnFire() || mob.isFreezing()
                || mob.isInLava() || mob.isInWall() || SurrenderState.isRetaliating(mob)) {
            return false;
        }
        if (!SurrenderState.isCalm(mob) && mob.isAggressive()) {
            return false;
        }
        if (mob instanceof NeutralMob neutral && neutral.isAngry()) {
            return false;
        }
        if (mob instanceof Merchant merchant && merchant.getTradingPlayer() != null) {
            return false;
        }
        if (!mob.canBreatheUnderwater() && mob.getMaxAirSupply() > 0
                && mob.getAirSupply() < mob.getMaxAirSupply() / 2) {
            return false;
        }
        Brain<?> brain = mob.getBrain();
        if (brain.isActive(Activity.PANIC) || brain.isActive(Activity.AVOID) || brain.isActive(Activity.FIGHT)) {
            return false;
        }
        Long lockoutUntil = DANGER_LOCKOUT.get(mob.getUUID());
        return lockoutUntil == null || now >= lockoutUntil;
    }

    private static void stopLocomotion(Mob mob) {
        if (!mob.getNavigation().isDone()) {
            mob.getNavigation().stop();
        }
        if (McaMemories.registers(mob, MemoryModuleType.WALK_TARGET)) {
            mob.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        }
    }

    private static void holdControlledMount(Mob rider) {
        if (!rider.isPassenger()) {
            return;
        }
        Entity vehicle = rider.getVehicle();
        if (vehicle instanceof Mob mount
                && (mount.getControllingPassenger() == rider || mount.getFirstPassenger() == rider)
                && isMountSafeToHold(mount)) {
            stopLocomotion(mount);
            resetMoveControl(mount);
        }
    }

    private static boolean isMountOfHeldRider(Mob mount) {
        if (!mount.isVehicle() || !isMountSafeToHold(mount)) {
            return false;
        }
        Entity passenger = mount.getControllingPassenger();
        if (!(passenger instanceof Mob)) {
            passenger = mount.getFirstPassenger();
        }
        return passenger instanceof Mob rider && isHoldingMovement(rider);
    }

    private static boolean isMountSafeToHold(Mob mount) {
        return mount.isAlive() && !mount.isRemoved() && !mount.isNoAi()
                && mount.getTarget() == null && mount.hurtTime == 0
                && !mount.isOnFire() && !mount.isInLava() && !mount.isFreezing() && !mount.isInWall();
    }

    private static void facePlayer(Mob mob, ServerPlayer player, ActiveLock lock) {
        float yawSpeed = Math.max(InteractionAttentionPolicy.LOOK_YAW_SPEED, (float) mob.getHeadRotSpeed());
        float pitchSpeed = Math.max(InteractionAttentionPolicy.LOOK_PITCH_SPEED, (float) mob.getMaxHeadXRot());
        mob.getLookControl().setLookAt(player, yawSpeed, pitchSpeed);
        if (McaMemories.registers(mob, MemoryModuleType.LOOK_TARGET)) {
            mob.getBrain().setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true));
            lock.wroteActorBrainLook = true;
        }
    }

    /**
     * Resets {@link MoveControl}'s protected {@code operation} field to {@code WAIT} and zeroes
     * forward/strafe inputs so paths or strafes queued by unflagged third-party goals do not walk,
     * jump-step, or twist {@code yRot} away from the player, while preserving subclass buoyancy
     * ({@code SmoothSwimmingMoveControl}) and hovering ({@code FlyingMoveControl}).
     */
    static void resetMoveControl(Mob mob) {
        MoveControl control = mob.getMoveControl();
        if (control != null) {
            resolveMoveOperation();
            Field opField = moveOperationField;
            Object waitValue = moveOperationWait;
            if (opField != null && waitValue != null) {
                try {
                    if (opField.get(control) != waitValue) {
                        opField.set(control, waitValue);
                    }
                } catch (IllegalAccessException | RuntimeException ignored) {
                }
            }
        }
        mob.setZza(0.0F);
        mob.setXxa(0.0F);
        mob.setSpeed(0.0F);
    }

    private static void resolveMoveOperation() {
        if (moveOperationResolved) {
            return;
        }
        Field found = null;
        Object waitConstant = null;
        for (Field field : MoveControl.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && field.getType().isEnum()) {
                Object[] constants = field.getType().getEnumConstants();
                if (constants != null && constants.length > 0) {
                    Object matched = constants[0];
                    for (Object constant : constants) {
                        if (constant instanceof Enum<?> enumVal && "WAIT".equals(enumVal.name())) {
                            matched = constant;
                            break;
                        }
                    }
                    field.setAccessible(true);
                    found = field;
                    waitConstant = matched;
                    break;
                }
            }
        }
        moveOperationField = found;
        moveOperationWait = waitConstant;
        moveOperationResolved = true;
    }

    private static void attachGoalIfNeeded(Mob actor, ActiveLock lock) {
        InteractionAttentionGoal existing = lock.goalRef == null ? null : lock.goalRef.get();
        if (existing != null) {
            for (WrappedGoal wg : actor.goalSelector.getAvailableGoals()) {
                if (wg.getGoal() == existing) {
                    return;
                }
            }
        }
        for (WrappedGoal wg : actor.goalSelector.getAvailableGoals()) {
            if (wg.getGoal() instanceof InteractionAttentionGoal found) {
                lock.goalRef = new WeakReference<>(found);
                return;
            }
        }
        InteractionAttentionGoal created = new InteractionAttentionGoal(actor);
        actor.goalSelector.addGoal(InteractionAttentionGoal.PRIORITY, created);
        lock.goalRef = new WeakReference<>(created);
    }

    private static void detachGoal(Mob actor, ActiveLock lock) {
        if (actor == null) {
            return;
        }
        InteractionAttentionGoal goal = lock.goalRef == null ? null : lock.goalRef.get();
        if (goal != null) {
            actor.goalSelector.removeGoal(goal);
            lock.goalRef = null;
        } else {
            detachAnyGoal(actor);
        }
    }

    private static void detachAnyGoal(Mob actor) {
        if (actor != null) {
            actor.goalSelector.removeAllGoals(goal -> goal instanceof InteractionAttentionGoal);
        }
    }

    private static void cleanupLock(Mob actor, ActiveLock lock) {
        if (actor == null) {
            return;
        }
        detachGoal(actor, lock);
        if (lock.wroteActorBrainLook && McaMemories.registers(actor, MemoryModuleType.LOOK_TARGET)) {
            Brain<?> brain = actor.getBrain();
            PositionTracker tracker = brain.getMemory(MemoryModuleType.LOOK_TARGET).orElse(null);
            if (tracker instanceof EntityTracker entityTracker
                    && entityTracker.getEntity().getUUID().equals(lock.playerId)) {
                brain.eraseMemory(MemoryModuleType.LOOK_TARGET);
            }
        }
    }

    private static void clearStaleMcaSessionIfOwner(Villager proxy, UUID expectedPlayerId, boolean closeContainer) {
        if (proxy == null || expectedPlayerId == null) {
            return;
        }
        McaBinding.interactingPlayer(proxy)
                .filter(p -> p.getUUID().equals(expectedPlayerId))
                .ifPresent(ignored -> {
                    if (closeContainer) {
                        McaBinding.stopInteracting(proxy);
                    }
                    McaBinding.clearInteractingPlayer(proxy);
                });
    }
}
