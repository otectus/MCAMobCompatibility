package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Preserves caravan animal leads and villager follow goals across spawn-time entity replacements and
 * villager conversions, using only vanilla entity primitives and {@link RecruitsBinding}.
 *
 * <ul>
 *   <li><b>Post-spawn animal replacements:</b> {@code WanderingTraderSpawner.tryToSpawnLlamaFor} spawns a
 *       {@code TraderLlama} (firing {@code EntityJoinLevelEvent}) before calling {@code setLeashedTo}. An
 *       overhaul mod that replaces the llama inside {@code EntityJoinLevelEvent} therefore sees an
 *       unleashed llama, while vanilla's subsequent {@code setLeashedTo} lands on the discarded llama.
 *       Nesting join frames captures the immediate replacement so end-of-tick draining transfers any leash
 *       attached after join onto the live replacement.</li>
 *   <li><b>MCA villager conversion:</b> when MCA's {@code SpawnQueue} discards a newly spawned vanilla
 *       caravan villager and immediately spawns an MCA villager at the same position, incoming animal
 *       leads and Recruits' {@code FollowCaravanOwner} goal are re-attached before {@code tickLeash} drops
 *       the leads.</li>
 * </ul>
 */
public final class CaravanLeashes {

    private static final int REPLACEMENT_LIMIT = 256;
    private static final int VILLAGER_CONVERSION_LIMIT = 64;
    private static final double REPLACEMENT_POS_SQR = 4.0D;
    private static final double CONVERSION_POS_SQR = 0.25D;
    private static final double CARAVAN_FOLLOWER_RANGE = 16.0D;
    private static final int FRESH_VILLAGER_MAX_TICKS = 20;

    private static final ThreadLocal<Deque<JoinFrame>> JOIN_STACK = ThreadLocal.withInitial(ArrayDeque::new);

    private static final Map<ServerLevel, Queue<ReplacedSpawn>> PENDING_REPLACEMENTS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<ServerLevel, List<PendingVillagerConversion>> PENDING_VILLAGER_CONVERSIONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<ServerLevel, Queue<MatchedVillagerConversion>> PENDING_MATCHED_CONVERSIONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private CaravanLeashes() {
    }

    private static final class JoinFrame {
        final ServerLevel level;
        final Mob original;
        final long tick;
        Mob replacement;

        JoinFrame(ServerLevel level, Mob original, long tick) {
            this.level = level;
            this.original = original;
            this.tick = tick;
        }
    }

    private record ReplacedSpawn(WeakReference<Mob> original, WeakReference<Mob> replacement) {
    }

    private record PendingVillagerConversion(long tick, WeakReference<Villager> oldVillager, Vec3 pos,
                                             List<WeakReference<Mob>> followers, UUID caravanLeader) {
    }

    private record MatchedVillagerConversion(WeakReference<Villager> mcaVillager,
                                             List<WeakReference<Mob>> followers, UUID caravanLeader) {
    }

    /** Records entry into a non-disk {@code EntityJoinLevelEvent} for a {@link Mob}. */
    public static void onJoinStart(ServerLevel level, Mob mob) {
        if (level == null || mob == null) {
            return;
        }
        Deque<JoinFrame> stack = JOIN_STACK.get();
        long tick = level.getGameTime();
        if (!stack.isEmpty()) {
            JoinFrame top = stack.peek();
            if (top.level != level || top.tick != tick) {
                stack.clear();
            }
        }
        if (stack.size() < 8) {
            stack.push(new JoinFrame(level, mob, tick));
        }
    }

    /** Completes a non-disk {@code EntityJoinLevelEvent}, capturing replacements and staging conversions. */
    public static void onJoinEnd(ServerLevel level, Mob mob, boolean canceled) {
        if (level == null || mob == null) {
            return;
        }
        Deque<JoinFrame> stack = JOIN_STACK.get();
        JoinFrame frame = null;
        while (!stack.isEmpty()) {
            JoinFrame candidate = stack.pop();
            if (candidate.original == mob) {
                frame = candidate;
                break;
            }
        }

        // EntityJoinLevelEvent fires before PersistentEntitySectionManager adds the entity to its UUID lookup.
        boolean joining = !canceled && mob.level() == level && mob.isAlive() && !mob.isRemoved();
        if (joining) {
            if (!McaEntities.isMcaVillager(mob)) {
                JoinFrame parent = stack.peek();
                if (parent != null && parent.level == level && parent.original != mob
                        && parent.replacement == null
                        && mob.position().distanceToSqr(parent.original.position()) <= REPLACEMENT_POS_SQR) {
                    parent.replacement = mob;
                }
            } else if (mob instanceof Villager mcaVillager && !GuardProxy.isProxy(mcaVillager)) {
                stageVillagerConversion(level, mcaVillager);
            }
        }

        if (frame != null && (canceled || !mob.isAlive() || mob.isRemoved())
                && frame.replacement != null && frame.replacement.level() == level
                && frame.replacement.isAlive() && !frame.replacement.isRemoved()) {
            Queue<ReplacedSpawn> queue = PENDING_REPLACEMENTS.computeIfAbsent(level, ignored -> new ConcurrentLinkedQueue<>());
            if (queue.size() < REPLACEMENT_LIMIT) {
                queue.add(new ReplacedSpawn(new WeakReference<>(mob), new WeakReference<>(frame.replacement)));
            }
        }
    }

    /** Snapshots incoming caravan leashes and Recruits follow goals when a fresh vanilla villager is discarded. */
    public static void onVanillaVillagerDiscarded(ServerLevel level, Villager villager) {
        if (level == null || villager == null || McaEntities.isMcaVillager(villager)
                || villager.tickCount > FRESH_VILLAGER_MAX_TICKS) {
            return;
        }
        List<Mob> followers = level.getEntitiesOfClass(Mob.class,
                villager.getBoundingBox().inflate(CARAVAN_FOLLOWER_RANGE),
                candidate -> candidate != villager && candidate.isAlive() && !candidate.isRemoved()
                        && candidate.getLeashHolder() == villager);
        UUID caravanLeader = ModIntegrations.recruits().isActive()
                ? RecruitsBinding.caravanLeaderUuid(villager).orElse(null)
                : null;
        if (followers.isEmpty() && caravanLeader == null) {
            return;
        }
        List<WeakReference<Mob>> followerRefs = new ArrayList<>(followers.size());
        for (Mob follower : followers) {
            followerRefs.add(new WeakReference<>(follower));
        }
        synchronized (PENDING_VILLAGER_CONVERSIONS) {
            List<PendingVillagerConversion> pending =
                    PENDING_VILLAGER_CONVERSIONS.computeIfAbsent(level, ignored -> new ArrayList<>());
            if (pending.size() < VILLAGER_CONVERSION_LIMIT) {
                pending.add(new PendingVillagerConversion(level.getGameTime(), new WeakReference<>(villager),
                        villager.position(), List.copyOf(followerRefs), caravanLeader));
            }
        }
    }

    private static void stageVillagerConversion(ServerLevel level, Villager mcaVillager) {
        long tick = level.getGameTime();
        PendingVillagerConversion matched = null;
        synchronized (PENDING_VILLAGER_CONVERSIONS) {
            List<PendingVillagerConversion> list = PENDING_VILLAGER_CONVERSIONS.get(level);
            if (list != null && !list.isEmpty()) {
                Iterator<PendingVillagerConversion> iterator = list.iterator();
                while (iterator.hasNext()) {
                    PendingVillagerConversion candidate = iterator.next();
                    if (candidate.tick() == tick
                            && mcaVillager.position().distanceToSqr(candidate.pos()) <= CONVERSION_POS_SQR) {
                        matched = candidate;
                        iterator.remove();
                        break;
                    }
                }
                if (list.isEmpty()) {
                    PENDING_VILLAGER_CONVERSIONS.remove(level);
                }
            }
        }

        Set<Mob> followers = new LinkedHashSet<>();
        UUID caravanLeader = matched == null ? null : matched.caravanLeader();
        Villager matchedOldVillager = matched == null ? null : matched.oldVillager().get();
        if (matched != null && matchedOldVillager != null) {
            for (WeakReference<Mob> ref : matched.followers()) {
                Mob follower = ref.get();
                if (GuardProxy.isPresentInLevel(level, follower)
                        && follower.getLeashHolder() == matchedOldVillager) {
                    followers.add(follower);
                }
            }
        }

        // MCA's SpawnQueue intercepts unadded villagers in MixinServerWorld before a level callback is
        // attached, so discarding them skips EntityLeaveLevelEvent; scan live followers directly too.
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class,
                mcaVillager.getBoundingBox().inflate(CARAVAN_FOLLOWER_RANGE),
                candidate -> candidate != mcaVillager && candidate.isAlive() && !candidate.isRemoved()
                        && candidate.getLeashHolder() instanceof Villager oldVillager
                        && !McaEntities.isMcaVillager(oldVillager)
                        && oldVillager.getRemovalReason() == Entity.RemovalReason.DISCARDED
                        && oldVillager.tickCount <= FRESH_VILLAGER_MAX_TICKS
                        && oldVillager.position().distanceToSqr(mcaVillager.position()) <= CONVERSION_POS_SQR);
        for (Mob follower : nearby) {
            followers.add(follower);
            if (caravanLeader == null && ModIntegrations.recruits().isActive()
                    && follower.getLeashHolder() instanceof Villager oldVillager) {
                caravanLeader = RecruitsBinding.caravanLeaderUuid(oldVillager).orElse(null);
            }
        }

        if (followers.isEmpty() && caravanLeader == null) {
            return;
        }
        List<WeakReference<Mob>> matchedFollowers = new ArrayList<>(followers.size());
        for (Mob follower : followers) {
            // Re-point the server reference immediately so tickLeash cannot snap before end of tick.
            follower.setLeashedTo(mcaVillager, false);
            matchedFollowers.add(new WeakReference<>(follower));
        }
        Queue<MatchedVillagerConversion> queue = PENDING_MATCHED_CONVERSIONS.computeIfAbsent(
                level, ignored -> new ConcurrentLinkedQueue<>());
        if (queue.size() < VILLAGER_CONVERSION_LIMIT) {
            queue.add(new MatchedVillagerConversion(new WeakReference<>(mcaVillager),
                    List.copyOf(matchedFollowers), caravanLeader));
        }
    }

    /** Transfers any post-join leashes and staged villager conversions once registered in {@code level}. */
    public static void drain(ServerLevel level) {
        if (level == null) {
            return;
        }
        Queue<ReplacedSpawn> replacements = PENDING_REPLACEMENTS.get(level);
        if (replacements != null && !replacements.isEmpty()) {
            int processed = 0;
            ReplacedSpawn entry;
            while (processed < REPLACEMENT_LIMIT && (entry = replacements.poll()) != null) {
                processed++;
                Mob original = entry.original().get();
                Mob replacement = entry.replacement().get();
                if (original == null || replacement == null) {
                    continue;
                }
                Entity holder = original.getLeashHolder();
                if (holder != null) {
                    original.dropLeash(false, false);
                    if (GuardProxy.isPresentInLevel(level, holder)
                            && GuardProxy.isPresentInLevel(level, replacement)
                            && !replacement.isLeashed()) {
                        replacement.setLeashedTo(holder, true);
                    }
                }
            }
        }
        if (replacements != null && replacements.isEmpty()) {
            PENDING_REPLACEMENTS.remove(level);
        }
        Queue<MatchedVillagerConversion> conversions = PENDING_MATCHED_CONVERSIONS.get(level);
        if (conversions != null && !conversions.isEmpty()) {
            int processed = 0;
            MatchedVillagerConversion entry;
            while (processed < VILLAGER_CONVERSION_LIMIT && (entry = conversions.poll()) != null) {
                processed++;
                Villager mcaVillager = entry.mcaVillager().get();
                if (!GuardProxy.isPresentInLevel(level, mcaVillager)) {
                    continue;
                }
                for (WeakReference<Mob> ref : entry.followers()) {
                    Mob follower = ref.get();
                    if (GuardProxy.isPresentInLevel(level, follower)
                            && follower.getLeashHolder() == mcaVillager) {
                        follower.setLeashedTo(mcaVillager, true);
                    }
                }
                if (entry.caravanLeader() != null && ModIntegrations.recruits().isActive()) {
                    RecruitsBinding.attachCaravanFollowGoal(mcaVillager, entry.caravanLeader());
                }
            }
        }
        if (conversions != null && conversions.isEmpty()) {
            PENDING_MATCHED_CONVERSIONS.remove(level);
        }
        synchronized (PENDING_VILLAGER_CONVERSIONS) {
            PENDING_VILLAGER_CONVERSIONS.remove(level);
        }
    }

    /** Drops any buffered entries associated with an unloading server level. */
    public static void clearLevel(ServerLevel level) {
        if (level == null) {
            return;
        }
        PENDING_REPLACEMENTS.remove(level);
        PENDING_MATCHED_CONVERSIONS.remove(level);
        synchronized (PENDING_VILLAGER_CONVERSIONS) {
            PENDING_VILLAGER_CONVERSIONS.remove(level);
        }
        Deque<JoinFrame> stack = JOIN_STACK.get();
        if (!stack.isEmpty() && stack.peek().level == level) {
            stack.clear();
        }
    }

    /** Drains all pending replacement leashes and conversions across levels and clears single-tick buffers. */
    public static void onServerTickEnd() {
        Set<ServerLevel> levels = new LinkedHashSet<>();
        synchronized (PENDING_REPLACEMENTS) {
            levels.addAll(PENDING_REPLACEMENTS.keySet());
        }
        synchronized (PENDING_MATCHED_CONVERSIONS) {
            levels.addAll(PENDING_MATCHED_CONVERSIONS.keySet());
        }
        for (ServerLevel level : levels) {
            drain(level);
        }
        synchronized (PENDING_VILLAGER_CONVERSIONS) {
            PENDING_VILLAGER_CONVERSIONS.clear();
        }
        JOIN_STACK.remove();
    }

    /** Clears all transient caravan leash state on server shutdown. */
    public static void clear() {
        PENDING_REPLACEMENTS.clear();
        PENDING_VILLAGER_CONVERSIONS.clear();
        PENDING_MATCHED_CONVERSIONS.clear();
        JOIN_STACK.remove();
    }
}
