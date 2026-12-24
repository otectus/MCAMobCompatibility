package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.character.CharacterActions;
import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.character.CharacterSync;
import dev.otectus.mcamobcompat.character.InteractionAttention;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.townstead.TownsteadNeedsController;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.npc.Villager;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps a native actor and its hidden MCA identity the same character, once per tick.
 *
 * <p>Position, rotation and the hiding flags go down every tick, because anything less is visible:
 * an identity one tick behind opens MCA's screen out of reach, and a flag MCA's own tick cleared shows
 * a floating villager. The expensive half -- profession, orders, names, hearts, the client
 * association -- runs once a second, which is far faster than a player can notice and cheap enough
 * for a village full of NPCs.
 *
 * <p>The interesting direction is upward. MCA drives an NPC by setting a movement state and by pathing
 * it, and the identity has no AI and cannot walk; so MCA's orders are carried out by the actor's
 * adapter through the native mod's own controls ({@link CharacterCommandRouter}), which also keeps MCA's
 * state to the order the actor actually carries out, and -- for Guard Villagers' guards only -- any path or
 * walk MCA gives the identity is replayed onto the guard's navigation and then cancelled. That is what makes
 * MCA's Go Home, and MCA: Crime's escort, move a guard; MCA's Follow moves it through the adapter's own orders
 * ({@code tickOrders}). A recruit's or a worker's path is dropped instead: it would fight the formation or the
 * job the owner set.
 * Targets travel both ways where the adapter allows it, for the same reason: MCA: Crime orders a guard
 * to close on a wanted player through {@code setTarget} on the villager it can see, which is the
 * identity -- see {@link #mirrorTargets}.
 *
 * <p>An existing pair keeps being hidden and pinned even when the bridge options are turned off:
 * switching an option must never expose a hidden villager. Only the upward mirroring stops.
 */
public final class GuardProxySync {

    /** How often the slow half runs. One second: unnoticeable to a player, cheap for a village. */
    private static final int SLOW_INTERVAL = 20;

    /** How often a homeless proxy asks MCA for a village again: a village search, so not every second. */
    private static final int HOMING_INTERVAL = SLOW_INTERVAL * 10;

    /** Speed the guard is given when it is replaying a path MCA laid for the proxy. */
    private static final double RELAY_SPEED = 1.0D;

    /** The name last agreed between the pair, to tell which side changed it. */
    private static final Map<UUID, String> LAST_NAME = new ConcurrentHashMap<>();

    /** The association last sent to clients, so it is only re-sent when something in it changed. */
    private static final Map<UUID, String> LAST_PAIRING = new ConcurrentHashMap<>();

    /** The target (entity id) last agreed between the pair, so the side that changed it can be told. */
    private static final Map<UUID, Integer> LAST_TARGET = new ConcurrentHashMap<>();

    /** The agreed value for "no target". */
    private static final int NO_TARGET = -1;

    /**
     * Actors whose agreed target is an add-on's order pushed up from the person (MCA: Crime's pursuit), by UUID:
     * the only target the person's side may also take away again. The actor's own fight is never cleared from the
     * person's side.
     */
    private static final java.util.Set<UUID> ADDON_ORDERS = ConcurrentHashMap.newKeySet();

    /**
     * The actor's target (entity id) the person last refused to take -- another mod vetoed it on the person -- by
     * actor UUID, so the refusal is retried once a second rather than every tick.
     */
    private static final Map<UUID, Integer> DOWN_REFUSED = new ConcurrentHashMap<>();

    /**
     * Persons whose effects changed, each with how many more ends of its level's tick it is hidden again at.
     * Vanilla works out a living entity's invisibility again from its effects, in that entity's own tick and
     * after the start of tick where the pair hides it: an effect arriving on a person, renewed, removed or
     * running out (a raid witch's splash reaches the person beside its Pillager; an add-on's effect lands on
     * the person by design) would leave it shown until the next tick. Two ends of tick cover a change made
     * before the person's own tick and one made after it. Server thread only.
     */
    private static final Map<Villager, Integer> EFFECTS_CHANGED = new WeakHashMap<>();

    /**
     * Pairs ticked during the current level tick so any actor that crossed a chunk boundary during
     * post-event movement ({@code Mob#aiStep}) re-pins its proxy and updates {@code lastPos} at
     * end-of-level-tick, even when activation-range mods skip the proxy's own tick. Server thread only.
     */
    private record TickedPair(Mob guard, Villager proxy) {
    }

    private static final Map<ServerLevel, List<TickedPair>> TICKED_PAIRS = new WeakHashMap<>();

    private GuardProxySync() {
    }

    /**
     * Records who opened an actor's MCA screen. Called from the interaction router, just before MCA's screen is
     * opened on the person: MCA's order is brought to the actor's own first, so the screen offers Follow, Stay and
     * Move as the actor actually stands rather than as the last heartbeat saw it.
     */
    public static void noteInteraction(Mob guard, UUID player) {
        CharacterCommandRouter.noteInteraction(guard, player);
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(guard);
        Villager proxy = adapter != null && adapter.opensMcaInteraction() ? GuardProxy.proxyOf(guard) : null;
        if (proxy != null) {
            CharacterCommandRouter.reconcileMovement(guard, proxy, adapter);
        }
    }

    /** Forgets an actor's transient state, so the maps cannot outlive the world's NPCs. */
    public static void forget(Mob guard) {
        if (guard != null) {
            InteractionAttention.release(guard);
            ProxyEffects.forget(guard);
            TownsteadNeedsController.forget(guard.getUUID());
            CharacterCommandRouter.forget(guard);
            forgetTransientOnUnload(guard.getUUID());
            ADDON_ORDERS.remove(guard.getUUID());
        }
    }

    /**
     * Evicts cheap per-entity synchronization caches when an actor unloads to a chunk so
     * long-running servers do not retain session-lifetime map entries for every explored NPC.
     * Everything evicted here recomputes cleanly on reload.
     */
    public static void forgetTransientOnUnload(Mob guard) {
        if (guard != null) {
            InteractionAttention.release(guard);
            forgetTransientOnUnload(guard.getUUID());
        }
    }

    public static void forgetTransientOnUnload(UUID id) {
        if (id != null) {
            CharacterSync.forget(id);
            LAST_NAME.remove(id);
            LAST_PAIRING.remove(id);
            LAST_TARGET.remove(id);
            DOWN_REFUSED.remove(id);
        }
    }

    static int transientMapSizeForTest() {
        return LAST_NAME.size() + LAST_PAIRING.size() + LAST_TARGET.size() + DOWN_REFUSED.size();
    }

    /** Logs, once per server start, which MCA: Crime effects will be mirrored onto bridged actors. */
    public static void logMirroredEffects() {
        ProxyEffects.logResolution();
    }

    /** Notes that a person's effects changed, from the loader's effect events; see {@link #EFFECTS_CHANGED}. */
    public static void noteEffectsChanged(LivingEntity entity) {
        if (entity instanceof Villager person && !person.level().isClientSide && GuardProxy.isProxy(person)) {
            EFFECTS_CHANGED.put(person, 2);
        }
    }

    /** At the end of a level's tick: re-pin chunk-crossing actors and hide persons whose effects changed. */
    public static void endOfLevelTick(ServerLevel level) {
        List<TickedPair> ticked = TICKED_PAIRS.remove(level);
        if (ticked != null && !ticked.isEmpty()) {
            for (int i = 0, n = ticked.size(); i < n; i++) {
                TickedPair pair = ticked.get(i);
                Mob guard = pair.guard();
                Villager proxy = pair.proxy();
                if (guard.isAlive() && !guard.isRemoved() && proxy.isAlive() && !proxy.isRemoved()
                        && guard.level() == level && proxy.level() == level
                        && !guard.chunkPosition().equals(proxy.chunkPosition())) {
                    pin(guard, proxy);
                    CharacterSync.noteLocationImmediate(level, guard);
                }
            }
        }
        if (EFFECTS_CHANGED.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Villager, Integer>> changed = EFFECTS_CHANGED.entrySet().iterator();
        while (changed.hasNext()) {
            Map.Entry<Villager, Integer> entry = changed.next();
            Villager person = entry.getKey();
            if (person.level() != level && !person.isRemoved()) {
                continue;
            }
            if (person.isAlive() && GuardProxy.isProxy(person)) {
                person.setInvisible(true);
            }
            if (entry.getValue() <= 1 || person.isRemoved()) {
                changed.remove();
            } else {
                entry.setValue(entry.getValue() - 1);
            }
        }
    }

    /** Drops transient per-level tick tracking when a level unloads. */
    public static void clearLevel(ServerLevel level) {
        if (level != null) {
            TICKED_PAIRS.remove(level);
            InteractionAttention.onLevelUnload(level);
        }
    }

    /** Drops all transient state. Called when the server stops. */
    public static void clear() {
        TICKED_PAIRS.clear();
        EFFECTS_CHANGED.clear();
        InteractionAttention.clear();
        ProxyEffects.clear();
        TownsteadNeedsController.clear();
        CharacterCommandRouter.clear();
        CharacterSync.clear();
        LAST_NAME.clear();
        LAST_PAIRING.clear();
        LAST_TARGET.clear();
        ADDON_ORDERS.clear();
        DOWN_REFUSED.clear();
    }

    /**
     * One tick of the pair. Server side; both entities are alive, linked and in the same level.
     *
     * <p>A vanilla integration switched off is <em>suspended</em>, not undone: the pair is still hidden,
     * pinned, isolated and kept a visitor to MCA, and its bookkeeping (hearts, the client association that
     * now says "native") continues; but nothing of MCA reaches the actor or is copied between them --
     * no orders, targets, profession, names, effects or pauses -- until it is switched on again, when the
     * same person resumes.
     */
    public static void tick(ServerLevel level, Mob guard, Villager proxy) {
        // MCA's 'ride horse' order can put the proxy on a mount. It has no business riding anything,
        // and dismounting it is also what neutralises that option.
        if (proxy.isPassenger()) {
            proxy.stopRiding();
        }
        pin(guard, proxy);
        TICKED_PAIRS.computeIfAbsent(level, ignored -> new ArrayList<>()).add(new TickedPair(guard, proxy));
        ProxyLookGuard.tick(guard);
        if (proxy.getAirSupply() < proxy.getMaxAirSupply() - 20) {
            proxy.setAirSupply(proxy.getMaxAirSupply());
        }

        // Key all periodic cadences on the actor's tick count rather than proxy.tickCount: activation-range
        // mods (such as ServerCore) can throttle villager ticks while raiders remain active, which would
        // otherwise freeze lastPos/sync updates or fire slow-interval work 20x per second on a frozen modulo.
        int actorTick = guard.tickCount;

        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(guard);
        NativeCharacterAdapter owner = adapter != null ? adapter : NativeCharacterAdapters.claimant(guard);
        boolean readOnly = level.getServer() != null && GuardIdentityStore.get(level.getServer()).isReadOnly();
        boolean socialActive = adapter != null && adapter.mcaSocialBehavior();
        boolean suspended = !socialActive
                && (owner != null || (level.getServer() != null && GuardIdentityStore.hasRecord(level.getServer(), guard.getUUID())));
        boolean isolated = owner != null && owner.isolatesIdentity();
        GuardProxy.isolate(proxy, owner);
        GuardProxy.markHostile(proxy, owner != null && owner.isCurrentlyHostile(guard));
        boolean mirroring = adapter != null && adapter.opensMcaInteraction();
        if (isolated) {
            // An isolated person never holds a target: nothing of MCA may read it as attacking anybody.
            if (proxy.getTarget() != null) {
                proxy.setTarget(null);
            }
        } else {
            mirrorTargets(guard, proxy, mirroring, adapter);
        }
        if (!suspended) {
            ProxyEffects.tick(guard, proxy, actorTick % SLOW_INTERVAL == 0);
        }
        InteractionAttention.tickPair(level, guard, proxy);
        boolean holdingMovement = InteractionAttention.isHoldingMovement(guard);
        if (mirroring && adapter.relaysNavigation() && !holdingMovement) {
            relayNavigation(guard, proxy);
        } else if (!proxy.getNavigation().isDone()) {
            // Nobody may walk an identity, and its own path must not be left to look like an order.
            proxy.getNavigation().stop();
        }
        TownsteadNeedsController.tick(level, guard, proxy, owner, socialActive, suspended);
        if (mirroring && !suspended && !holdingMovement) {
            adapter.tickOrders(guard);
        }
        if (owner != null && owner.closesOvertakenSessions() && actorTick % 4 == 0) {
            CharacterActions.closeOvertakenSession(guard, proxy, owner);
        }

        Residency residency = !socialActive ? Residency.VISITOR
                : (owner == null ? Residency.RESIDENT : owner.residency(guard));
        if (residency.seeksHome()) {
            if (actorTick % HOMING_INTERVAL == 0 && !McaBinding.hasHomeVillage(proxy)) {
                // A visitor who became a resident -- a patrol's soldier, hired -- loses this mod's mark first, so
                // MCA's residency takes a village for them again.
                McaBinding.clearVisitorMark(proxy);
                // The actor may have been made outside any village and walked into one since.
                McaBinding.seekHome(proxy);
            }
        } else if (actorTick % SLOW_INTERVAL == 0) {
            // A raider or a visitor stays temporary to MCA, whose residency would otherwise home it; and a home
            // it somehow has (a world from before this mark) is given back the way MCA itself leaves one.
            McaBinding.markVisitor(proxy, true);
            if (McaBinding.hasHomeVillage(proxy)) {
                McaBinding.leaveHome(proxy);
            }
        }

        if (actorTick % SLOW_INTERVAL == 0) {
            boolean visualOnly = adapter != null && adapter.appearanceMode() == dev.otectus.mcamobcompat.character.AppearanceMode.MCA;
            if (!readOnly && (!suspended || visualOnly)) {
                reassertProfession(guard, proxy);
            }
            if (!suspended && !readOnly && adapter != null) {
                adapter.maintainIdentity(guard, proxy);
            }
            if (mirroring) {
                CharacterCommandRouter.reconcileMovement(guard, proxy, adapter);
            }
            if (!suspended && !readOnly) {
                reconcileNames(guard, proxy, owner);
            }
            if (!suspended) {
                GuardIdentityStore.synchronize(guard);
            }
            CharacterSync.observe(level, guard, proxy);
            sendPairingIfChanged(guard, proxy);
        }
    }

    /**
     * Keeps one target across the pair, in both directions.
     *
     * <p>Downward is the older rule: MCA and its addons read the proxy's target to decide whether a
     * villager was defending itself (MCACrime does), so the actor's enemy becomes the proxy's.
     * Upward is what lets an addon's order reach the entity that can act on it. MCACrime makes a guard
     * pursue a wanted player by calling {@code setTarget} on the villager it selected as a responder,
     * and for a bridged guard that villager is the proxy: NoAI, unable to move, and until 0.2.2 wiped
     * back to the guard's own target on the very next tick, so Guard Villagers guards never enforced
     * Crime's law while Crime believed a responder was assigned.
     *
     * <p>Whichever side changed since the last agreed target wins, exactly as {@link #reconcileNames}
     * decides names. The actor wins a tie, because it is the one in combat. An order is pushed up only
     * while the bridge is mirroring at all, and only when the actor's adapter accepts it: a guard takes
     * a non-player target, and a player target only under {@code followAddonTargets}; a recruit takes
     * one only when the server made recruits law enforcement; a worker never does.
     *
     * <p><b>An empty person is not an order (0.3.4).</b> A person whose target was cleared, or who refused the
     * actor's target because another mod vetoed it on a villager, says nothing about the actor's fight. Until
     * 0.3.4 that empty target went up like an order and cleared the actor's own target mid-fight -- every other
     * tick, where a veto kept refusing it -- so a recruit or a guard could lose its enemy over and over. Now the person's
     * side clears the actor's target only to withdraw an add-on's own order that it had pushed up; otherwise the
     * actor's target is put back on the person, a refusal retried once a second. See {@link #targetStep}.
     */
    static void mirrorTargets(Mob guard, Villager proxy, boolean mirroring, NativeCharacterAdapter adapter) {
        LivingEntity guardTarget = guard.getTarget();
        LivingEntity proxyTarget = proxy.getTarget();
        UUID key = guard.getUUID();
        int agreed = LAST_TARGET.getOrDefault(key, NO_TARGET);
        boolean guardChanged = targetId(guardTarget) != agreed;
        boolean proxyChanged = targetId(proxyTarget) != agreed;
        boolean accepted = proxyTarget != null && mirroring && !guardChanged && proxyChanged
                && adapter.acceptsAddonTarget(guard, proxyTarget);
        switch (targetStep(guardTarget == proxyTarget, guardChanged, proxyChanged, mirroring, proxyTarget != null,
                accepted, ADDON_ORDERS.contains(key))) {
            case AGREE -> DOWN_REFUSED.remove(key);
            case UP -> {
                guard.setTarget(proxyTarget);
                if (guard.getTarget() == proxyTarget) {
                    ADDON_ORDERS.add(key);
                }
            }
            case WITHDRAW -> {
                guard.setTarget(null);
                ADDON_ORDERS.remove(key);
            }
            case DOWN -> {
                if (guardChanged) {
                    // The actor chose a target of its own since: whatever an add-on ordered is over.
                    ADDON_ORDERS.remove(key);
                }
                int wanted = targetId(guardTarget);
                Integer refused = DOWN_REFUSED.get(key);
                // Only on change, or once a second after a refusal: every setTarget posts an event.
                if (refused == null || refused != wanted || guard.tickCount % SLOW_INTERVAL == 0) {
                    proxy.setTarget(guardTarget);
                    if (proxy.getTarget() == guardTarget) {
                        DOWN_REFUSED.remove(key);
                    } else {
                        DOWN_REFUSED.put(key, wanted);
                    }
                }
            }
        }
        LAST_TARGET.put(key, targetId(guard.getTarget()));
    }

    /** One tick of the target mirror: what {@link #mirrorTargets} does. */
    enum TargetStep {
        /** The pair agree already. */
        AGREE,
        /** An add-on's target on the person goes up to the actor. */
        UP,
        /** The person's side withdrew the add-on order it had pushed up: the actor's target is cleared. */
        WITHDRAW,
        /** The actor's target goes down to the person. */
        DOWN
    }

    /**
     * The pure decision of the target mirror, pinned by {@code GuardProxySyncTargetTest}. Up only for a target the
     * person changed to on its own side, the actor did not, the bridge mirrors and the adapter accepts; cleared from
     * the person's side only when what it clears is an add-on's order pushed up before; down in every other case.
     */
    static TargetStep targetStep(boolean same, boolean guardChanged, boolean proxyChanged, boolean mirroring,
                                 boolean proxyHasTarget, boolean accepted, boolean addonOrder) {
        if (same) {
            return TargetStep.AGREE;
        }
        if (proxyChanged && !guardChanged && mirroring) {
            if (proxyHasTarget && accepted) {
                return TargetStep.UP;
            }
            if (!proxyHasTarget && addonOrder) {
                return TargetStep.WITHDRAW;
            }
        }
        return TargetStep.DOWN;
    }

    /** The pure half of the guards' upward rule, pinned by GuardProxySyncTargetTest. */
    static boolean acceptsOrder(boolean playerTarget, boolean mcaVillagerTarget,
                                boolean followAddonTargets, boolean preventsFriendlyFire) {
        if (playerTarget) {
            return followAddonTargets;
        }
        return !(mcaVillagerTarget && preventsFriendlyFire);
    }

    /** Whether a target an add-on set on a guard's identity may be pushed up to the guard. */
    public static boolean acceptsAddonTarget(LivingEntity target) {
        if (target == null) {
            return true; // clearing an order is always allowed
        }
        return acceptsOrder(target instanceof Player, McaEntities.isMcaVillager(target),
                ModIntegrations.guardVillagers().followsAddonTargets(),
                ModIntegrations.guardVillagers().preventsFriendlyFire());
    }

    private static int targetId(LivingEntity target) {
        return target == null ? NO_TARGET : target.getId();
    }

    /** Puts the proxy exactly where the actor is, facing where it faces, and keeps it hidden. */
    public static void pin(Mob guard, Villager proxy) {
        proxy.moveTo(guard.getX(), guard.getY(), guard.getZ(), guard.getYRot(), guard.getXRot());
        proxy.setYHeadRot(guard.getYHeadRot());
        proxy.setYBodyRot(guard.yBodyRot);
        GuardProxy.hide(proxy, guard);
    }

    private static void sendPairingIfChanged(Mob guard, Villager proxy) {
        String state = ProxyPairs.fingerprint(guard, proxy);
        if (!state.equals(LAST_PAIRING.put(guard.getUUID(), state))) {
            ProxyPairs.broadcast(guard, proxy);
        }
    }

    /** Re-sends this pair's association on the next heartbeat, after something clients cache changed. */
    public static void invalidatePairing(UUID actor) {
        if (actor != null) {
            LAST_PAIRING.remove(actor);
        }
    }

    /**
     * Replays a path MCA gave the proxy onto the guard, then cancels it.
     *
     * <p>This is the whole mechanism behind MCACrime's escort and anything else that calls
     * {@code getNavigation().moveTo} on a villager: the proxy is brainless and would stand still
     * forever, so the destination is handed to the entity that can actually walk there. A guard in
     * combat keeps fighting; the path is dropped rather than queued.
     *
     * <p>MCA's own walks -- its Go Home -- are not paths but a walk target in the villager's brain, which a brainless
     * person never walks either (0.3.4): a walk to a place is replayed the same way, and a walk to an entity (MCA
     * restoring a guard's walk to its enemy) is only dropped, since the guard's own combat already decides that.
     */
    private static void relayNavigation(Mob guard, Villager proxy) {
        PathNavigation navigation = proxy.getNavigation();
        if (!navigation.isDone() && navigation.getPath() != null) {
            BlockPos target = navigation.getTargetPos();
            if (target != null && guard.getTarget() == null) {
                guard.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, RELAY_SPEED);
            }
            navigation.stop();
        }
        if (!dev.otectus.mcamobcompat.mca.McaMemories.registers(proxy, MemoryModuleType.WALK_TARGET)) {
            return;
        }
        WalkTarget walk = proxy.getBrain().getMemory(MemoryModuleType.WALK_TARGET).orElse(null);
        if (walk == null) {
            return;
        }
        proxy.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
        if (walk.getTarget() instanceof BlockPosTracker place && guard.getTarget() == null) {
            BlockPos target = place.currentBlockPosition();
            guard.getNavigation().moveTo(target.getX() + 0.5D, target.getY(), target.getZ() + 0.5D, RELAY_SPEED);
        }
    }

    /**
     * Puts the identity's profession back if anything moved it.
     *
     * <p>MCA's own profession-change option operates on the identity like any other villager, and a
     * guard's identity that became a farmer would stop being a guard to every addon that keys off the
     * profession -- including MCA's own guard quota. An adapter that names no profession (an enlisted
     * recruit's person keeps their own) is left alone.
     */
    private static void reassertProfession(Mob guard, Villager proxy) {
        ResourceLocation wanted = GuardProxy.wantedProfession(guard);
        if (wanted == null) {
            return;
        }
        ResourceLocation current =
                BuiltInRegistries.VILLAGER_PROFESSION.getKey(proxy.getVillagerData().getProfession());
        if (!wanted.equals(current)) {
            GuardProxy.applyVillagerData(proxy, guard, true);
        }
    }

    /**
     * Keeps one name across the pair, in both directions.
     *
     * <p>Whichever side changed since the last agreed name wins: a name tag used on the actor goes up
     * into MCA, and a rename made in MCA's own screen or editor comes down to the actor. If both changed
     * in the same second, the actor's wins, because it is the one a player can see being renamed. A
     * label the native mod gives every one of its NPCs ("Recruit", "Farmer") is not a name and never
     * goes up: the person's MCA name replaces it.
     */
    private static void reconcileNames(Mob guard, Villager proxy, NativeCharacterAdapter adapter) {
        String proxyName = GuardProxy.personName(proxy);
        String guardName = guard.hasCustomName() ? guard.getCustomName().getString() : "";
        boolean meaningful = adapter == null || adapter.meaningfulName(guard).isPresent();
        // An adapter that keeps the person's name off the actor still takes a name tag up into MCA; it never
        // writes MCA's name down onto the actor, so the actor's own name stays exactly what it was given.
        boolean down = adapter == null || adapter.namesActor();
        String previous = LAST_NAME.get(guard.getUUID());
        if (previous == null) {
            GuardIdentityData.Entry entry = guard.getServer() == null ? null
                    : GuardIdentityStore.get(guard.getServer()).find(guard.getUUID());
            previous = !down ? guardName : entry == null ? proxyName : entry.name();
        }
        if (meaningful && !guardName.isBlank() && !guardName.equals(previous) && !guardName.equals(proxyName)) {
            proxy.setCustomName(guard.getCustomName());
        } else if (down && !proxyName.isBlank() && !proxyName.equals(guardName)) {
            GuardProxy.copyNameToGuard(guard, proxy);
        }
        LAST_NAME.put(guard.getUUID(), !down ? guardName
                : !GuardProxy.personName(proxy).isEmpty() ? GuardProxy.personName(proxy) : guardName);
        if (down && adapter != null && adapter.showsNameTag() && guard.hasCustomName() && !guard.isCustomNameVisible()) {
            // The adapter's nameplate option, switched on since the name was written: only ever turned on.
            guard.setCustomNameVisible(true);
        }
    }
}
