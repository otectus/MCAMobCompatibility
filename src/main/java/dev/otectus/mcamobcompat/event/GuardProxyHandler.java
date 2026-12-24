package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardBridge;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.bridge.ProxyEffects;
import dev.otectus.mcamobcompat.character.CaravanLeashes;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterDepartures;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.CharacterSettlement;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.CharacterTransport;
import dev.otectus.mcamobcompat.character.EnlistContext;
import dev.otectus.mcamobcompat.character.InteractionAttention;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.combat.CombatRelations;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardMeleeCombatGoal;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingBreatheEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * The lifecycle of a character's hidden MCA identity: creating it, keeping it with its actor, and
 * letting it go only when one half is really gone -- for every adapter's actors.
 *
 * <p>Creation happens on <b>tick</b>, never on join, and only after {@link GuardProxy#CREATE_GRACE_TICKS}:
 * an actor and its identity are added to a loading chunk in list order, and an identity created from
 * the join event would be created before the existing one had been added -- giving every reload a
 * second one. All creation goes through {@link GuardProxy#create}, which resolves, adopts or creates,
 * and never replaces a recorded identity that is merely unloaded.
 *
 * <p><b>Nothing is deleted on a timer.</b> "The actor is not loaded" and "the actor no longer exists"
 * look identical from a ticking identity, and an identity discarded on the first of those would take a
 * family-tree node and every heart a player earned with it. An identity is let go only when its actor
 * is discarded (and it was made for that actor), when the actor dies (see
 * {@link GuardDamageRelayHandler}), or by an operator. An enlisted person is never let go with their
 * body: a discarded actor sends them home ({@link CharacterTransitions#onActorDiscarded}), and a
 * promotion's discard is a replacement, not an abandonment.
 *
 * <p>The identity shares the actor's position, so everything that can select an entity is taught to
 * select the actor: its narrow box ({@code ProxyShapeHandler}) makes the actor the nearest hit for
 * picks and projectiles, and the handlers below re-aim a melee swing and a mob's target choice as a
 * fallback. What is left -- the plain click -- is exactly the one gesture the identity exists to
 * receive, and {@link GuardBridgeHandler} routes even that through the actor.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class GuardProxyHandler {

    /** How often an actor without an identity tries to get one, after its grace period. */
    private static final int CREATE_INTERVAL = 20;

    /** Persistent-data key the orphan timer of builds before 0.2.1 left on proxies; removed on sight. */
    private static final String LEGACY_ORPHAN_KEY = McaMobCompat.MOD_ID + ":orphaned";

    /** Upper bound on fresh spawns queued per level for same-tick identity creation. */
    private static final int PENDING_LIMIT = 1024;

    private static final Map<ServerLevel, Queue<WeakReference<Mob>>> PENDING_IMMEDIATE =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** Actor UUIDs currently queued in {@link #PENDING_IMMEDIATE} (prevents duplicate queueing on repeat notifications). */
    private static final Set<UUID> PENDING_ACTORS = ConcurrentHashMap.newKeySet();

    /** Maximum session-lifetime unloaded-actor entries retained (bounded LRU to prevent unbounded heap growth). */
    static final int MAX_UNLOADED_ACTORS = 8192;

    /** Maximum one-shot non-disposable orphan warning entries retained per session. */
    private static final int MAX_ORPHAN_WARNINGS = 1024;

    /** Actors observed unloading cleanly this session (chunk unload, dimension change, Carry On unload). */
    private static final Map<UUID, Boolean> UNLOADED_ACTORS = Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(256, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > MAX_UNLOADED_ACTORS;
                }
            });

    /** Non-disposable orphan proxies already logged once this session so repeated ticks do not spam logs. */
    private static final Map<UUID, Boolean> NON_DISPOSABLE_ORPHAN_WARNED = Collections.synchronizedMap(
            new java.util.LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > MAX_ORPHAN_WARNINGS;
                }
            });

    /** Consecutive 20-tick probes during which a proxy had no loaded actor before background orphan repair runs. */
    private static final int ORPHAN_AUTO_REPAIR_STRIKES = 3;

    /** Server uptime grace ticks after startup before background phantom-orphan repair may run. */
    private static final int ORPHAN_STARTUP_GRACE_TICKS = 200;

    /** Temporary 5-minute despawn grace (inside 128 blocks) for player-caused calm surrenders. */
    private static final long SURRENDER_REDEMPTION_DESPAWN_GRACE_TICKS = 6000L;

    /** Consecutive missing-actor probe count per proxy UUID for automatic background orphan checks. */
    private static final Map<UUID, Integer> ORPHAN_STRIKES = new ConcurrentHashMap<>();

    private GuardProxyHandler() {
    }

    /** Clears pending immediate-creation queues and transient session tracking. Called when a server stops. */
    public static void clearPending() {
        PENDING_IMMEDIATE.clear();
        PENDING_ACTORS.clear();
        UNLOADED_ACTORS.clear();
        NON_DISPOSABLE_ORPHAN_WARNED.clear();
        ORPHAN_STRIKES.clear();
        CaravanLeashes.clear();
    }

    /** Clears pending immediate-creation queues belonging to an unloading server level. */
    public static void clearLevel(ServerLevel level) {
        if (level == null) {
            return;
        }
        GuardProxySync.clearLevel(level);
        Queue<WeakReference<Mob>> queue = PENDING_IMMEDIATE.remove(level);
        if (queue != null) {
            WeakReference<Mob> ref;
            while ((ref = queue.poll()) != null) {
                Mob queued = ref.get();
                if (queued != null) {
                    PENDING_ACTORS.remove(queued.getUUID());
                }
            }
        }
        CaravanLeashes.clearLevel(level);
    }

    /** Clears the in-memory unloaded-chunk marker for {@code actorId} (used when simulating a fresh server start in tests). */
    public static void forgetUnloadedActor(UUID actorId) {
        if (actorId != null) {
            UNLOADED_ACTORS.remove(actorId);
        }
    }

    /** Records an actor UUID as unloaded cleanly in the bounded LRU session cache. */
    static void markActorUnloaded(UUID actorId) {
        if (actorId != null) {
            UNLOADED_ACTORS.put(actorId, Boolean.TRUE);
        }
    }

    static boolean isActorUnloaded(UUID actorId) {
        return actorId != null && UNLOADED_ACTORS.containsKey(actorId);
    }

    static int unloadedActorCountForTest() {
        return UNLOADED_ACTORS.size();
    }

    /**
     * The pair's heartbeat, from either side.
     *
     * <p>Gated hard and cheaply at the top, because this runs for every living entity in the world:
     * a registry-id check, then one persistent-data key or the cached adapter claim.
     */
    @SubscribeEvent
    public static void onLivingTick(LivingEvent.LivingTickEvent event) {
        if (!(event.getEntity() instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
            return;
        }
        if (McaEntities.isMcaVillager(mob)) {
            if (mob instanceof Villager villager && GuardProxy.isProxy(villager)) {
                tickProxy(villager);
            }
            return;
        }
        NativeCharacterAdapter claimant = NativeCharacterAdapters.claimant(mob);
        if ((claimant != null && claimant.hostileRole()) || mob instanceof AbstractIllager || mob instanceof Witch
                || WanderingTraderAdapter.INSTANCE.supports(mob)) {
            // The start of a hostile/visitor actor's tick: its despawn check is over, and a trader's timer is
            // read before its own countdown runs (see VanillaDepartures).
            VanillaDepartures.onTickStart(mob);
        }
        if ((claimant != null && claimant.hostileRole()) || SurrenderState.hasRecord(mob)) {
            SurrenderSystem.onEligibleActorTick(level, mob);
        }
        boolean linked = mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY);
        if (claimant == null && !linked && !GuardIdentityStore.hasRecord(level.getServer(), mob.getUUID())) {
            return;
        }
        NativeCharacterAdapter adapter = CharacterBridge.adapterOf(mob);
        if (!linked && adapter == null) {
            return;
        }
        if (mob.tickCount % CREATE_INTERVAL == 0 && CharacterDepartures.onStaleActor(mob)) {
            // A stale copy of an actor whose end the store already recorded: removed, never adopted again.
            return;
        }

        Villager proxy = GuardProxy.proxyOf(mob);
        if (proxy != null) {
            if (proxy.level() != level && proxy.isAlive() && mob.isAlive()) {
                // The actor crossed a dimension first. Moved, never recreated: see onGuardJoinLevel.
                proxy.teleportTo(level, mob.getX(), mob.getY(), mob.getZ(), Set.of(), mob.getYRot(), mob.getXRot());
                proxy = GuardProxy.proxyOf(mob);
            }
            if (proxy != null && proxy.level() == level && proxy.isAlive() && mob.isAlive()) {
                if (mob.tickCount % CREATE_INTERVAL == 0 && !GuardIdentityStore.proxyUuid(level.getServer(),
                        mob.getUUID()).map(proxy.getUUID()::equals).orElse(false)) {
                    // The entities name each other and the store does not: an unclean stop saved them
                    // after a commit the store never saw. Record the pair again, never re-roll it.
                    CharacterTransitions.repairLink(mob, proxy);
                }
                GuardProxySync.tick(level, mob, proxy);
            }
            return;
        }
        // A person is created apart from whether anyone may talk to it: a hostile Pillager has one too.
        if (mob.tickCount % CREATE_INTERVAL == 0 && mob.isAlive()) {
            if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksNewIdentityCreation(mob)) {
                return;
            }
            if (GuardBridge.isBridgedGuard(mob)) {
                GuardIdentityStore.ensureRecord(mob);
            }
            if (adapter != null && adapter.createsIdentity(mob)) {
                GuardProxy.create(level, mob);
            }
        }
    }

    /**
     * An identity's own tick: keep it hidden, and pinned to its actor if the actor is here.
     *
     * <p>Pinning from both ticks means whichever of the two ticks later has the actor's latest
     * position, which keeps the narrow identity box inside the actor's between ticks.
     */
    private static void tickProxy(Villager proxy) {
        if (!proxy.isAlive()) {
            return;
        }
        if (proxy.tickCount % CREATE_INTERVAL == 0 && CharacterDepartures.onStalePerson(proxy)) {
            return;
        }
        Mob guard = GuardProxy.guardOf(proxy);
        GuardProxy.hide(proxy, guard);
        if (proxy.getPersistentData().contains(LEGACY_ORPHAN_KEY)) {
            proxy.getPersistentData().remove(LEGACY_ORPHAN_KEY);
        }
        if (guard != null && guard.level() == proxy.level() && guard.isAlive()) {
            ORPHAN_STRIKES.remove(proxy.getUUID());
            if (proxy.isPassenger()) {
                proxy.stopRiding();
            }
            GuardProxySync.pin(guard, proxy);
            return;
        }
        if (guard == null && proxy.tickCount >= GuardProxy.CREATE_GRACE_TICKS
                && proxy.tickCount % CREATE_INTERVAL == 0
                && proxy.level() instanceof ServerLevel level) {
            MinecraftServer server = level.getServer();
            if (server == null || server.getTickCount() < ORPHAN_STARTUP_GRACE_TICKS) {
                return;
            }
            int strikes = ORPHAN_STRIKES.merge(proxy.getUUID(), 1, Integer::sum);
            if (strikes >= ORPHAN_AUTO_REPAIR_STRIKES) {
                ORPHAN_STRIKES.remove(proxy.getUUID());
                tryRepairConfirmedOrphan(level, proxy);
            }
        }
    }

    /**
     * Safely repairs an orphaned helper villager left behind in a save (e.g. a denied spawn from 0.3.2–0.3.5
     * or a helper positively disowned by the identity store) using strictly verified ownership and loaded-chunk
     * evidence. Never removes legitimate MCA villagers, settled residents, enlisted persons, or unloaded owners.
     */
    public static boolean tryRepairConfirmedOrphan(ServerLevel level, Villager proxy) {
        if (level == null || proxy == null || !proxy.isAlive() || proxy.isRemoved()
                || !McaEntities.isMcaVillager(proxy)) {
            return false;
        }
        if (CharacterSettlement.settledStamp(proxy) != null
                || CharacterRedemption.redeemedStamp(proxy) != null
                || proxy.getPersistentData().contains(CharacterTransitions.KEY_CIVILIAN)) {
            return false;
        }
        MinecraftServer server = level.getServer();
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return false;
        }
        UUID tagGuardId = GuardProxy.linkedGuardUuid(proxy);
        GuardIdentityData.Entry byProxy = data.findByProxy(proxy.getUUID());
        boolean markedProxy = tagGuardId != null || proxy.getTags().contains(GuardProxy.TAG_PROXY) || byProxy != null;
        if (!markedProxy) {
            return false;
        }
        if (byProxy != null && byProxy.origin() == CharacterOrigin.ENLISTED_PERSON) {
            return false;
        }
        UUID guardId = tagGuardId != null ? tagGuardId : (byProxy != null ? byProxy.uuid() : null);
        if (GuardProxy.guardOf(proxy) != null) {
            return false;
        }
        if (guardId != null && (GuardIdentityStore.resolveLoaded(server, guardId) != null
                || isActorUnloaded(guardId))) {
            return false;
        }
        if (CharacterTransport.isCarried(server, guardId, proxy.getUUID())
                || data.pendingOperationFor(proxy.getUUID()) != null) {
            return false;
        }
        GuardIdentityData.Entry entry = guardId != null ? data.find(guardId) : byProxy;
        if (entry != null && (entry.origin() == CharacterOrigin.ENLISTED_PERSON
                || data.isQuarantined(entry.uuid())
                || entry.openTransition() != null
                || data.pendingOperationFor(entry.uuid()) != null)) {
            return false;
        }

        boolean storeDisowns = entry == null
                || (entry.proxyUuid() != null && !entry.proxyUuid().equals(proxy.getUUID()))
                || (entry.state().isTerminal() && entry.proxyUuid() == null);
        boolean confirmedMissingPhantom = false;
        if (!storeDisowns && entry.origin() == CharacterOrigin.ADOPTED_ACTOR
                && proxy.getUUID().equals(entry.proxyUuid())
                && !isActorUnloaded(entry.uuid())
                && CharacterDepartures.disposable(entry, proxy)
                && allNeighbourChunksEntitiesLoaded(level, proxy.chunkPosition())) {
            String lastDim = entry.lastDimension();
            // Fail closed when lastDimension is empty (legacy pre-0.4.3 record) or points to a different
            // dimension / distant stale chunk; genuine denied-spawn phantoms sit in the same loaded neighborhood.
            if (!lastDim.isEmpty()) {
                ServerLevel ownerLevel = levelMatchingDimension(server, lastDim);
                if (ownerLevel == level) {
                    ChunkPos ownerChunk = new ChunkPos(BlockPos.of(entry.lastPos()));
                    ChunkPos proxyChunk = proxy.chunkPosition();
                    boolean coLocated = Math.abs(ownerChunk.x - proxyChunk.x) <= 1
                            && Math.abs(ownerChunk.z - proxyChunk.z) <= 1;
                    if (coLocated && allNeighbourChunksEntitiesLoaded(ownerLevel, ownerChunk)
                            && ownerLevel.getEntity(entry.uuid()) == null) {
                        confirmedMissingPhantom = true;
                    }
                }
            }
        }
        if (!storeDisowns && !confirmedMissingPhantom) {
            return false;
        }
        if (!CharacterDepartures.canRetireConfirmedOrphan(entry, proxy)) {
            ORPHAN_STRIKES.remove(proxy.getUUID());
            if (NON_DISPOSABLE_ORPHAN_WARNED.put(proxy.getUUID(), Boolean.TRUE) == null) {
                McaMobCompat.LOGGER.warn("Preserving non-disposable orphan helper villager {} "
                                + "(actor {}, disowns={}); keeping hidden for re-association or /mcamobcompat characters repair.",
                        proxy.getUUID(), guardId, storeDisowns);
            }
            return false;
        }
        ORPHAN_STRIKES.remove(proxy.getUUID());
        boolean retired = CharacterDepartures.retireConfirmedOrphan(level, proxy, data, entry);
        if (retired) {
            NON_DISPOSABLE_ORPHAN_WARNED.remove(proxy.getUUID());
            McaMobCompat.LOGGER.info("Retiring confirmed orphan helper villager {} (actor {}, disowns={}, phantom={}).",
                    proxy.getUUID(), guardId, storeDisowns, confirmedMissingPhantom);
        }
        return retired;
    }

    private static boolean allNeighbourChunksEntitiesLoaded(ServerLevel level, ChunkPos center) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!level.areEntitiesLoaded(ChunkPos.asLong(center.x + dx, center.z + dz))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static ServerLevel levelMatchingDimension(MinecraftServer server, String dimId) {
        if (server == null || dimId == null || dimId.isEmpty()) {
            return null;
        }
        for (ServerLevel candidate : server.getAllLevels()) {
            if (candidate.dimension().location().toString().equals(dimId)) {
                return candidate;
            }
        }
        return null;
    }

    /** Prevents underwater proxies from consuming air and dirtying SynchedEntityData every tick. */
    @SubscribeEvent
    public static void onProxyBreathe(LivingBreatheEvent event) {
        if (GuardProxy.isProxy(event.getEntity())) {
            event.setCanBreathe(true);
        }
    }

    /** Blocks splash/lingering potion effects on hidden proxies unless mirrored by MCA: Crime. */
    @SubscribeEvent
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof Villager proxy && GuardProxy.isProxy(proxy)
                && !ProxyEffects.isMirroredEffect(event.getEffectInstance(), proxy)) {
            event.setResult(Event.Result.DENY);
        }
    }

    /**
     * A person's effects changed. Vanilla works out its invisibility again in the person's own tick, after the
     * start of tick that hides it, so the person is hidden again once its level has ticked: see
     * {@link GuardProxySync#noteEffectsChanged}.
     */
    @SubscribeEvent
    public static void onEffectAdded(MobEffectEvent.Added event) {
        GuardProxySync.noteEffectsChanged(event.getEntity());
    }

    @SubscribeEvent
    public static void onEffectRemoved(MobEffectEvent.Remove event) {
        GuardProxySync.noteEffectsChanged(event.getEntity());
    }

    @SubscribeEvent
    public static void onEffectExpired(MobEffectEvent.Expired event) {
        GuardProxySync.noteEffectsChanged(event.getEntity());
    }

    /** The end of a level's tick: flush fresh-spawn identities and hide persons whose effects changed. */
    @SubscribeEvent
    public static void onLevelTickEnd(TickEvent.LevelTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
            drainImmediate(level);
            CaravanLeashes.drain(level);
            GuardProxySync.endOfLevelTick(level);
        }
    }

    /**
     * End of the whole server tick: also drains spawns queued after level ticking (e.g. spawn eggs and
     * commands handled during player packet processing) on that very same server tick.
     */
    @SubscribeEvent
    public static void onServerTickEnd(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        CaravanLeashes.onServerTickEnd();
        List<ServerLevel> levels;
        synchronized (PENDING_IMMEDIATE) {
            if (PENDING_IMMEDIATE.isEmpty()) {
                return;
            }
            levels = new ArrayList<>(PENDING_IMMEDIATE.keySet());
        }
        for (ServerLevel level : levels) {
            drainImmediate(level);
        }
    }

    /** Opens a spawn-join tracking frame so replacement spawns can inherit post-join leashes. */
    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void onMobJoinStart(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() && event.getLevel() instanceof ServerLevel level
                && event.getEntity() instanceof Mob mob) {
            CaravanLeashes.onJoinStart(level, mob);
        }
    }

    /**
     * Fresh non-loaded spawns (spawn eggs, summons, natural/raid spawns) are queued at {@code LOWEST}
     * once spawn-replacing mods have finalized and accepted the entity, so their MCA person exists on
     * that same server tick without waiting two seconds.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onFreshActorJoin(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Mob mob) || McaEntities.isMcaVillager(mob)
                || !mob.isAlive() || mob.isRemoved()
                || (CharacterBridge.adapterOf(mob) == null && !GuardBridge.isBridgedGuard(mob))
                || mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                || mob.getPersistentData().getBoolean(EnlistContext.KEY_ENLISTING)) {
            return;
        }
        UNLOADED_ACTORS.remove(mob.getUUID());
        Queue<WeakReference<Mob>> queue = PENDING_IMMEDIATE.computeIfAbsent(level, ignored -> new ConcurrentLinkedQueue<>());
        if (queue.size() < PENDING_LIMIT && PENDING_ACTORS.add(mob.getUUID())) {
            queue.add(new WeakReference<>(mob));
        }
    }

    private static void drainImmediate(ServerLevel level) {
        Queue<WeakReference<Mob>> queue = PENDING_IMMEDIATE.get(level);
        if (queue == null || queue.isEmpty()) {
            PENDING_IMMEDIATE.remove(level);
            return;
        }
        int processed = 0;
        WeakReference<Mob> ref;
        while (processed < PENDING_LIMIT && (ref = queue.poll()) != null) {
            processed++;
            Mob mob = ref.get();
            if (mob == null) {
                continue;
            }
            PENDING_ACTORS.remove(mob.getUUID());
            if (!GuardProxy.isPresentInLevel(level, mob)
                    || CharacterTransitions.isLeavingForTransition(mob)
                    || mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                    || mob.getPersistentData().getBoolean(EnlistContext.KEY_ENLISTING)) {
                continue;
            }
            UNLOADED_ACTORS.remove(mob.getUUID());
            if (GuardBridge.isBridgedGuard(mob)) {
                GuardIdentityStore.ensureRecord(mob);
            }
            NativeCharacterAdapter adapter = CharacterBridge.adapterOf(mob);
            if (adapter != null && adapter.createsIdentity(mob)) {
                GuardProxy.createImmediate(level, mob);
            }
            SurrenderSystem.onFreshSpawn(level, mob);
        }
        if (queue.isEmpty()) {
            PENDING_IMMEDIATE.remove(level);
        }
    }

    private static void removePending(ServerLevel level, Mob mob) {
        if (level == null || mob == null || !PENDING_ACTORS.remove(mob.getUUID())) {
            return;
        }
        Queue<WeakReference<Mob>> queue = PENDING_IMMEDIATE.get(level);
        if (queue != null) {
            queue.removeIf(ref -> {
                Mob queued = ref.get();
                return queued == null || queued == mob;
            });
            if (queue.isEmpty()) {
                PENDING_IMMEDIATE.remove(level);
            }
        }
    }

    /**
     * An actor that changed level takes its identity with it.
     *
     * <p>Moved, never recreated: a new identity would be a different villager to MCA, losing the
     * family-tree node, the memories and every heart the character had earned.
     */
    @SubscribeEvent
    public static void onGuardJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getEntity() instanceof Mob guard) || McaEntities.isMcaVillager(guard)) {
            return;
        }
        if (!event.isCanceled()) {
            UNLOADED_ACTORS.remove(guard.getUUID());
            SurrenderSystem.onActorJoinLevel(level, guard, event.loadedFromDisk());
        }
        GuardMeleeCombatGoal.attachIfNeeded(guard);
        if ((NativeCharacterAdapters.claimant(guard) == null
                && !GuardIdentityStore.hasRecord(level.getServer(), guard.getUUID()))
                || !guard.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)) {
            return;
        }
        CharacterTransport.onActorPlaced(level, guard);
        Villager proxy = GuardProxy.proxyOf(guard);
        if (proxy == null || proxy.level() == level || !proxy.isAlive()) {
            return;
        }
        proxy.teleportTo(level, guard.getX(), guard.getY(), guard.getZ(), Set.of(),
                guard.getYRot(), guard.getXRot());
    }

    /**
     * A native mod replacing an actor -- a Recruits promotion -- adds the new actor inside the same
     * call that discarded the old one; the transition reads it against its open bracket. Last, and
     * cancelled joins included, so the bracket sees exactly what Recruits got; canceled fresh joins are
     * evicted immediately from {@link #PENDING_IMMEDIATE}.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onReplacementJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof Mob mob) {
            if (!event.loadedFromDisk()) {
                CaravanLeashes.onJoinEnd(level, mob, event.isCanceled());
            }
            if (!McaEntities.isMcaVillager(mob)) {
                if (event.isCanceled()) {
                    removePending(level, mob);
                }
                CharacterTransitions.onActorJoined(mob, event.isCanceled());
            }
        }
    }

    /**
     * Lets a pair go when one half is really gone -- and only then.
     *
     * <p>{@code KILLED} and {@code DISCARDED} are the two reasons that mean an entity will not be
     * back; unloading and changing dimension use different ones, and acting on those would destroy
     * MCA state every time a player walked away.
     *
     * <ul>
     *   <li>An <b>actor discarded</b> by one of this mod's own transitions is a role change. One
     *       discarded inside a native replacement is handed on to its replacement. An enlisted
     *       person's actor discarded any other way sends the person home. Any other discarded actor
     *       takes the identity made for it along, as in 0.2.</li>
     *   <li>An <b>actor killed</b> has its death confirmed by the damage relay, which relays it onto
     *       the identity so MCA's own death handling runs.</li>
     *   <li>An <b>identity</b> that is really gone -- an operator's {@code /kill}, or the end of a
     *       relayed death -- is unlinked on both sides, so its actor can be given a new one later
     *       instead of waiting forever for a villager that no longer exists.</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onLeaveLevel(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        removePending(level, mob);
        ORPHAN_STRIKES.remove(mob.getUUID());
        InteractionAttention.onEntityLeaving(mob);
        dev.otectus.mcamobcompat.integration.townstead.TownsteadNeedsController.onLeave(mob);
        Entity.RemovalReason reason = mob.getRemovalReason();
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == Entity.RemovalReason.CHANGED_DIMENSION
                || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            if (!McaEntities.isMcaVillager(mob) && (mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                    || CharacterBridge.adapterOf(mob) != null
                    || GuardIdentityStore.hasRecord(level.getServer(), mob.getUUID()))) {
                markActorUnloaded(mob.getUUID());
                if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
                    GuardProxySync.forgetTransientOnUnload(mob);
                }
            }
            if (reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER
                    && !McaEntities.isMcaVillager(mob)
                    && (mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                    || CharacterBridge.isBridgedActor(mob))) {
                CharacterTransport.onActorUnloadedWithPlayer(level, mob);
            }
            return;
        }
        if (reason != Entity.RemovalReason.KILLED && reason != Entity.RemovalReason.DISCARDED) {
            return;
        }
        if (McaEntities.isMcaVillager(mob)) {
            if (GuardProxy.isProxy(mob)) {
                if (mob.getServer() != null && GuardIdentityStore.get(mob.getServer()).isReadOnly()) {
                    return;
                }
                Mob guard = GuardProxy.guardOf(mob);
                if (guard != null) {
                    GuardProxy.unlink(guard);
                } else if (mob.getServer() != null) {
                    GuardIdentityStore.findByProxy(mob.getServer(), mob.getUUID())
                            .ifPresent(owner -> GuardIdentityStore.unlink(mob.getServer(), owner));
                }
                McaMobCompat.debug("Identity {} left the world ({}); its link is released", mob.getUUID(), reason);
            }
            return;
        }
        if (reason == Entity.RemovalReason.DISCARDED && mob instanceof Villager vanillaVillager) {
            CaravanLeashes.onVanillaVillagerDiscarded(level, vanillaVillager);
        }
        if (!mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY) && !CharacterBridge.isBridgedActor(mob)) {
            return;
        }
        if (GuardIdentityStore.get(level.getServer()).isReadOnly()) {
            GuardProxySync.forget(mob);
            VanillaDepartures.forget(mob);
            return;
        }
        if (reason == Entity.RemovalReason.KILLED) {
            GuardDamageRelayHandler.confirmRemoval(mob);
        } else if (!CharacterTransitions.onActorDiscarded(mob) && !CharacterDepartures.onActorDiscarded(mob)) {
            // 0.2's rule, for an adapter whose actors never leave natively: the person made for it goes with it.
            Villager proxy = GuardProxy.proxyOf(mob);
            if (proxy != null && !proxy.getPersistentData().contains(CharacterTransitions.KEY_CIVILIAN)) {
                GuardProxy.discard(proxy);
            }
        }
        GuardProxySync.forget(mob);
        VanillaDepartures.forget(mob);
        SurrenderSystem.onActorRemoved(mob);
    }

    /**
     * The loader asks whether a mob may despawn from inside vanilla's despawn check, just before the mob
     * ticks; a Pillager discarded before its tick starts was discarded by that check. Player-caused calm
     * surrenders receive a bounded redemption grace window ({@code DENY}) inside 128 blocks; all other
     * outcomes are left untouched and hostile checks are recorded for {@link VanillaDepartures}.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDespawnCheck(MobSpawnEvent.AllowDespawn event) {
        Mob mob = event.getEntity();
        if (event.getResult() == Event.Result.DENY) {
            return;
        }
        if (shouldPreservePlayerSurrenderedMob(mob)) {
            event.setResult(Event.Result.DENY);
            return;
        }
        if (mob instanceof AbstractIllager || mob instanceof Witch || isHostileClaimant(mob)) {
            VanillaDepartures.noteDespawnCheck(mob);
        }
    }

    /**
     * Briefly protects a player-caused calm surrendered mob from 32-128 block random despawn during
     * its redemption window so a player fetching a redemption item does not lose it, while preserving
     * Peaceful removal, >128-block instant despawn, and normal despawning for unattended spawn_unarmed mobs.
     */
    private static boolean shouldPreservePlayerSurrenderedMob(Mob mob) {
        if (mob == null || !SurrenderState.isCalm(mob) || SurrenderState.triggerPlayer(mob) == null
                || mob.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
            return false;
        }
        long elapsed = mob.level().getGameTime() - SurrenderState.surrenderedAt(mob);
        if (elapsed < 0L || elapsed >= SURRENDER_REDEMPTION_DESPAWN_GRACE_TICKS) {
            return false;
        }
        Player nearest = mob.level().getNearestPlayer(mob, -1.0D);
        return nearest != null && mob.distanceToSqr(nearest) < 128.0D * 128.0D;
    }

    private static boolean isHostileClaimant(Mob mob) {
        NativeCharacterAdapter claimant = NativeCharacterAdapters.claimant(mob);
        return claimant != null && claimant.hostileRole();
    }

    /**
     * A swing that landed on the identity is re-aimed at the actor.
     *
     * <p>Server side only, deliberately: cancelling on the client swallows the attack packet, so
     * the hit would never reach the server at all.
     */
    @SubscribeEvent
    public static void onAttackProxy(AttackEntityEvent event) {
        Player player = event.getEntity();
        if (player.level().isClientSide || !GuardProxy.isProxy(event.getTarget())) {
            return;
        }
        Mob guard = GuardProxy.guardOf(event.getTarget());
        event.setCanceled(true);
        if (guard != null) {
            player.attack(guard);
        }
    }

    /**
     * A mob that picked an identity. Never the identity itself; and never an actor that choice would invent.
     *
     * <ul>
     *   <li>An <b>isolated</b> identity (a vanilla Pillager's or trader's) is never anybody's target: the
     *       choice is cancelled. Its actor stands where it is and is picked natively, or not, on its own
     *       merits -- a villager-hunting goal that saw a villager-shaped person must not invent a raider as
     *       its new target.</li>
     *   <li>Otherwise the actor is picked instead, as since 0.2 -- the actor is the one that fights -- but
     *       only an actor the attacker would attack itself: never the attacker, never its ally, never one
     *       its own rules refuse.</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity target = event.getNewTarget();
        if (target == null || target.level().isClientSide || !GuardProxy.isProxy(target)) {
            return;
        }
        LivingEntity attacker = event.getEntity();
        Mob actor = GuardProxy.guardOf(target);
        NativeCharacterAdapter owner = actor == null ? null : NativeCharacterAdapters.claimant(actor);
        if (actor == null || (owner != null && owner.isolatesIdentity()) || actor == attacker || !actor.isAlive()
                || attacker.isAlliedTo(actor) || !attacker.canAttack(actor)) {
            event.setCanceled(true);
            return;
        }
        CombatRelations.Hit hit = CombatRelations.resolve(attacker, actor);
        if (hit != null && hit.attackerKind().npc() && hit.victimKind().npc()
                && hit.relation() != CombatPolicy.Relation.ENEMY && !hit.selfDefence()) {
            event.setCanceled(true);
            return;
        }
        event.setNewTarget(actor);
    }

    /**
     * The fallback for a projectile that still selects the identity -- one fired from exactly where
     * the narrow box pokes out between two ticks. It passes through, and cannot hurt the person.
     */
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit && GuardProxy.isProxy(hit.getEntity())) {
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        }
    }
}
