package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.event.CharacterInteractEvent;
import dev.otectus.mcamobcompat.api.event.GuardInteractEvent;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.McaEditorBridge;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.carryon.CarryOnState;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps every bridged actor's record up to date, and routes every click on an actor or its identity.
 *
 * <p><b>One router for both halves of the pair, and for every adapter.</b> A click can select the
 * actor or, where the two overlap, its identity; and it can arrive as {@code EntityInteractSpecific}
 * (the positional packet the client sends first) or {@code EntityInteract}. All four combinations go
 * through {@link #route}, which resolves the visible actor and decides the gesture once, in this
 * order:
 * <ol>
 *   <li><b>MCA's editor item</b>, in either hand: MCA's own editor for the person, if the server's
 *       editor policy allows this player (see {@link McaEditorBridge}).</li>
 *   <li><b>A native tool</b> -- one of the actor's own mod's items, a lead or a name tag: the click is
 *       left to the native mod and to vanilla, untouched.</li>
 *   <li><b>A crouching click</b>: the native mod's own screen -- Guard Villagers' inventory,
 *       Recruits' and Workers' orders and inventory for the owner, Recruits' hire screen for an unhired
 *       recruit -- through the adapter, which knows the gesture its mod expects.</li>
 *   <li><b>Any other click</b>, empty-handed or holding a gift, a ring or any other MCA item: forwarded
 *       to the hidden person, so <b>MCA's own</b> screen and items work exactly as on any villager --
 *       unless the actor is hostile to this player right now.</li>
 * </ol>
 * With MCA interaction switched off for the actor's mod, a click does what it did before the bridge
 * existed, and a click that lands on an existing identity runs the actor's stock gesture instead.
 *
 * <p>Every character's plain click is offered to the addon suite first as a {@link CharacterInteractEvent};
 * a guard's as the {@link GuardInteractEvent} that extends it, as 0.2 promised, so a guard listener still sees
 * guards only and a recruit's or a worker's click is never a guard's.
 *
 * <p>Server authority: the client only cancels the click (it cannot open MCA's screen itself, and must
 * not let vanilla run the click locally); every decision with an effect is the server's, after
 * checking the actor is alive, in the player's level and within the player's own entity reach. Each
 * click is handled at most once per player per tick, whichever of the two packets carries it.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class GuardBridgeHandler {

    /** Slack added to the player's entity reach, as vanilla allows for a click that lands late. */
    private static final double REACH_PADDING = 1.0D;

    /** Set while a click is being replayed, so the replay's own events are left alone. */
    private static final ThreadLocal<Boolean> FORWARDING = ThreadLocal.withInitial(() -> false);

    /** The game time of each player's last routed click, so the two packets of one click route once. */
    private static final Map<UUID, Long> LAST_ROUTED = new ConcurrentHashMap<>();

    /** Players already shown the native-controls hint this session. */
    private static final Set<String> HINTED = ConcurrentHashMap.newKeySet();

    private GuardBridgeHandler() {
    }

    /**
     * A guard entering a server level gets a record if it has none: eagerly, so it has a name the
     * moment a player can see it, as in 0.2. Other adapters' actors get theirs from their first
     * heartbeat instead: a native mod that replaces an actor (a Recruits promotion) adds the new one
     * inside the very call the character moves over in, and a record made at its join would compete.
     */
    /**
     * Previously created guard identity records synchronously during {@code EntityJoinLevelEvent};
     * deferred to post-join accepted-entity tick/drain in {@link GuardProxyHandler} so spawns denied
     * by spawn-control mods never leak persistent records or creation events.
     */
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        // Intentional no-op: record creation waits until the entity is confirmed present in ServerLevel.
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        route(event, event.getTarget());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        route(event, event.getTarget());
    }

    private static void route(PlayerInteractEvent event, Entity selected) {
        if (FORWARDING.get()) {
            return;
        }
        boolean client = event.getLevel().isClientSide;
        boolean selectedProxy = GuardProxy.isProxy(selected);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            // A failed or empty-handed MAIN_HAND click falls back to OFF_HAND, which would otherwise
            // bypass routing and let vanilla or Carry On act directly on a hidden identity or a
            // disallowed character actor.
            if (selectedProxy) {
                cancel(event, client ? InteractionResult.SUCCESS : InteractionResult.FAIL);
            } else if (ModIntegrations.carryOn().isPresent() && selected instanceof Mob offhandActor
                    && !McaEntities.isMcaVillager(offhandActor)) {
                Player offhandPlayer = event.getEntity();
                if ((CarryOnState.pickupGesture(offhandPlayer) || CarryOnState.carryingEntity(offhandPlayer))
                        && !carryOnAllowed(event, offhandActor) && isCharacterActor(offhandActor)) {
                    cancel(event, client ? InteractionResult.SUCCESS : InteractionResult.FAIL);
                }
            }
            return;
        }
        Mob actor = selectedProxy
                ? GuardProxy.nearbyGuardOf(selected)
                : selected instanceof Mob mob && !McaEntities.isMcaVillager(mob) ? mob : null;
        if (selectedProxy && actor == null) {
            // An identity whose actor is not here: never open MCA for an actorless or invisible helper,
            // and clean up positively-confirmed orphan helpers on the server.
            if (!client && selected instanceof Villager orphanCandidate
                    && event.getLevel() instanceof ServerLevel serverLevel) {
                GuardProxyHandler.tryRepairConfirmedOrphan(serverLevel, orphanCandidate);
            }
            cancel(event, InteractionResult.SUCCESS);
            return;
        }
        if (actor == null) {
            return;
        }

        Player player = event.getEntity();
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        if (ModIntegrations.carryOn().isPresent()) {
            boolean pickup = CarryOnState.pickupGesture(player);
            boolean carrying = CarryOnState.carrying(player);
            if (selectedProxy && (pickup || carrying)) {
                boolean allowed = carryOnAllowed(event, actor);
                if (pickup && allowed && !client && player instanceof ServerPlayer serverPlayer
                        && reachable(serverPlayer, actor) && firstRouteThisTick(serverPlayer)) {
                    forwarding(() -> {
                        InteractionResult result = CommonHooks.onInteractEntity(serverPlayer, actor, event.getHand());
                        return result == null ? InteractionResult.PASS : result;
                    });
                } else if (pickup && !allowed && !client && player instanceof ServerPlayer serverPlayer
                        && firstRouteThisTick(serverPlayer) && isCharacterActor(actor)) {
                    serverPlayer.displayClientMessage(
                            Component.translatable("message.mcamobcompat.carryon.disabled", actor.getName()), true);
                }
                cancel(event, InteractionResult.SUCCESS);
                return;
            }
            if (!selectedProxy && (pickup || CarryOnState.carryingEntity(player))) {
                if (carryOnAllowed(event, actor)) {
                    return;
                }
                if (isCharacterActor(actor)) {
                    if (!client && player instanceof ServerPlayer serverPlayer && firstRouteThisTick(serverPlayer)) {
                        serverPlayer.displayClientMessage(
                                Component.translatable("message.mcamobcompat.carryon.disabled", actor.getName()), true);
                    }
                    cancel(event, client ? InteractionResult.SUCCESS : InteractionResult.FAIL);
                    return;
                }
            }
        }
        boolean routed = client ? ProxyPairs.clientRoutes(actor) : CharacterBridge.routesToMca(actor);
        boolean crouch = player.isCrouching() || player.isShiftKeyDown();
        boolean guard = adapter == GuardVillagersAdapter.INSTANCE;

        if (!routed) {
            if (selectedProxy) {
                // An existing identity stays inert with the bridge off: its click is the actor's.
                if (client) {
                    cancel(event, InteractionResult.SUCCESS);
                } else if (player instanceof ServerPlayer serverPlayer && reachable(serverPlayer, actor)
                        && firstRouteThisTick(serverPlayer)) {
                    cancel(event, forward(serverPlayer, actor, event.getHand()));
                } else {
                    cancel(event, InteractionResult.FAIL);
                }
                return;
            }
            // The pre-proxy behaviour: offer a character's plain click to the addon suite, nothing more.
            if (event instanceof PlayerInteractEvent.EntityInteract && !crouch && adapter != null
                    && adapter.mcaSocialBehavior() && CharacterBridge.isBridgedActor(actor)) {
                if (!client && guard) {
                    GuardIdentityStore.getOrCreate(actor);
                }
                CharacterInteractEvent offered = offer(player, actor, event.getHand(), adapter, guard);
                if (McaMobCompat.post(offered)) {
                    cancel(event, offered.getCancellationResult());
                }
            }
            return;
        }

        InteractionHand editorHand = McaEditorBridge.isAppearanceTool(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
                : McaEditorBridge.isAppearanceTool(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
        if (editorHand == null && !selectedProxy && adapter != null
                && (crouch ? !adapter.hasNativeInterface() : !adapter.clientMayTalk(actor))) {
            // Nothing to open: an actor with no native controls crouched at, or one that cannot talk (a hostile
            // raider). The click stays entirely native on both sides -- a shield raised at a Pillager still rises.
            return;
        }
        if (editorHand == null && nativeTool(adapter, actor, player, event.getHand(), player.getMainHandItem())) {
            if (!selectedProxy) {
                return; // the native mod's and vanilla's own click, untouched
            }
            if (client) {
                cancel(event, InteractionResult.SUCCESS);
            } else if (player instanceof ServerPlayer serverPlayer && reachable(serverPlayer, actor)
                    && firstRouteThisTick(serverPlayer)) {
                cancel(event, forward(serverPlayer, actor, event.getHand()));
            } else {
                cancel(event, InteractionResult.FAIL);
            }
            return;
        }

        if (client) {
            if (editorHand != null || crouch || adapter == null) {
                cancel(event, InteractionResult.SUCCESS);
                return;
            }
            CharacterInteractEvent offered = offer(player, actor, event.getHand(), adapter, guard);
            cancel(event, McaMobCompat.post(offered)
                    ? offered.getCancellationResult() : InteractionResult.SUCCESS);
            return;
        }

        if (!(player instanceof ServerPlayer serverPlayer) || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!reachable(serverPlayer, actor)) {
            cancel(event, InteractionResult.FAIL);
            return;
        }
        if (!firstRouteThisTick(serverPlayer)) {
            cancel(event, InteractionResult.SUCCESS);
            return;
        }
        if (editorHand != null) {
            GuardIdentityStore.ensureRecord(actor);
            Villager proxy = GuardProxy.create(level, actor);
            if (proxy == null || !proxy.isAlive() || proxy.level() != level) {
                serverPlayer.displayClientMessage(Component.translatable("message.mcamobcompat.proxy_pending"), true);
                cancel(event, InteractionResult.SUCCESS);
                return;
            }
            cancel(event, forwarding(() -> McaEditorBridge.open(serverPlayer, actor, proxy, editorHand)));
            return;
        }
        if (crouch) {
            cancel(event, forwarding(() -> adapter == null
                    ? GuardInteractions.delegateToGuardVillagers(serverPlayer, actor, event.getHand())
                    : adapter.openNativeInterface(serverPlayer, actor, event.getHand())));
            return;
        }
        SocialAccess access = adapter == null ? SocialAccess.ALLOWED : adapter.socialAccess(actor, serverPlayer);
        if (!access.allowed()) {
            if (adapter.hostileRole()) {
                // A hostile actor's click is its own: never taken, never answered with a message per click.
                // If the ray still hit the hidden proxy, cancel it so vanilla or Carry On cannot act on it.
                if (selectedProxy) {
                    cancel(event, InteractionResult.FAIL);
                }
                return;
            }
            serverPlayer.displayClientMessage(Component.translatable(access.reasonKey(), actor.getName()), true);
            cancel(event, InteractionResult.FAIL);
            return;
        }

        if (guard) {
            GuardIdentityStore.getOrCreate(actor);
        } else {
            GuardIdentityStore.ensureRecord(actor);
        }
        if (adapter != null) {
            CharacterInteractEvent offered = offer(player, actor, event.getHand(), adapter, guard);
            if (McaMobCompat.post(offered)) {
                // An addon has taken this click. Honour its result and stay out of the way.
                cancel(event, offered.getCancellationResult());
                return;
            }
        }

        // Resolves the existing identity first; creates one only when that is safe.
        Villager proxy = GuardProxy.create(level, actor);
        if (proxy == null || !proxy.isAlive() || proxy.level() != level) {
            serverPlayer.displayClientMessage(Component.translatable("message.mcamobcompat.proxy_pending"), true);
            cancel(event, InteractionResult.SUCCESS);
            return;
        }
        GuardProxySync.noteInteraction(actor, player.getUUID());
        // Queued hearts reach MCA before its screen reads them, rather than on the next heartbeat.
        GuardIdentityStore.synchronize(actor);
        hintOnce(serverPlayer, actor, adapter);
        cancel(event, forward(serverPlayer, proxy, event.getHand()));
    }

    /** The plain-click event for this character: a guard's {@link GuardInteractEvent}, anyone else's plain one. */
    private static CharacterInteractEvent offer(Player player, Mob actor, InteractionHand hand,
                                                NativeCharacterAdapter adapter, boolean guard) {
        return guard ? new GuardInteractEvent(player, actor, hand)
                : new CharacterInteractEvent(player, actor, hand, adapter.id());
    }

    private static boolean carryOnAllowed(PlayerInteractEvent event, Mob actor) {
        if (event.getLevel().isClientSide) {
            return ProxyPairs.clientAllowsCarryOn(actor);
        }
        return ModIntegrations.carryOn().allowsCarrying()
                && (event.getLevel() instanceof ServerLevel serverLevel
                && !GuardIdentityStore.get(serverLevel.getServer()).isQuarantined(actor.getUUID()));
    }

    private static boolean isCharacterActor(Mob actor) {
        return NativeCharacterAdapters.claimant(actor) != null
                || CharacterBridge.isBridgedActor(actor)
                || actor.getPersistentData().hasUUID(GuardProxy.KEY_PROXY);
    }

    /** Whether the held item or context belongs to the native mod's own controls on the actor itself. */
    private static boolean nativeTool(NativeCharacterAdapter adapter, Mob actor, Player player,
                                      InteractionHand hand, ItemStack stack) {
        if (adapter != null && adapter.passesThroughNativeInteract(actor, player, hand)) {
            return true;
        }
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.is(Items.LEAD) || stack.is(Items.NAME_TAG)) {
            return true;
        }
        return adapter != null && adapter.isNativeTool(actor, stack);
    }

    /**
     * Tells a player once per session how to reach the native controls and the role actions: once per kind
     * of hint, so a trader's "sneak to trade" is not lost to a recruit's hint shown earlier, and never spam.
     */
    private static void hintOnce(ServerPlayer player, Mob actor, NativeCharacterAdapter adapter) {
        String key = adapter == null ? "message.mcamobcompat.character.hint" : adapter.hintKey(actor, player);
        if (HINTED.add(player.getUUID() + "|" + key)) {
            player.displayClientMessage(Component.translatable(key, actor.getType().getDescription()), false);
        }
    }

    private static boolean reachable(ServerPlayer player, Mob guard) {
        return guard.isAlive() && guard.level() == player.level() && player.canInteractWithEntity(guard, REACH_PADDING);
    }

    private static boolean firstRouteThisTick(ServerPlayer player) {
        long now = player.level().getGameTime();
        Long previous = LAST_ROUTED.put(player.getUUID(), now);
        return previous == null || previous != now;
    }

    /** Runs one replayed interaction with the router stood down, so its own events are left alone. */
    private static InteractionResult forwarding(java.util.function.Supplier<InteractionResult> interaction) {
        boolean previous = FORWARDING.get();
        FORWARDING.set(true);
        try {
            return interaction.get();
        } finally {
            FORWARDING.set(previous);
        }
    }

    /**
     * Replays the click onto this entity exactly as though the player had clicked it.
     *
     * <p>Both NeoForge hooks are fired by hand first, because an addon listening for them on an MCA
     * villager -- which is how MCAQuests notices a conversation -- would otherwise never see this
     * click: nothing else raises them for the identity. A non-null result means a listener took the
     * click. {@code interactAt} next, because that is where MCA opens its screen; vanilla's item
     * fallback only if that passed, without posting the hook a second time.
     */
    private static InteractionResult forward(ServerPlayer player, Mob target, InteractionHand hand) {
        return forwarding(() -> {
            InteractionResult hooked = CommonHooks.onInteractEntityAt(player, target, Vec3.ZERO, hand);
            if (hooked != null) {
                return hooked;
            }
            hooked = CommonHooks.onInteractEntity(player, target, hand);
            if (hooked != null) {
                return hooked;
            }
            InteractionResult result = target.interactAt(player, Vec3.ZERO, hand);
            return result == InteractionResult.PASS
                    ? GuardInteractions.interactAfterHook(player, target, hand) : result;
        });
    }

    /** Cancels either click event with a consuming result, so the client sends no second packet. */
    private static void cancel(PlayerInteractEvent event, InteractionResult result) {
        InteractionResult consuming = result == InteractionResult.PASS ? InteractionResult.SUCCESS : result;
        if (event instanceof PlayerInteractEvent.EntityInteract interact) {
            interact.setCanceled(true);
            interact.setCancellationResult(consuming);
        } else if (event instanceof PlayerInteractEvent.EntityInteractSpecific specific) {
            specific.setCanceled(true);
            specific.setCancellationResult(consuming);
        }
    }

    /** Drops per-player click bookkeeping; called when the server stops. */
    public static void clear() {
        LAST_ROUTED.clear();
        HINTED.clear();
    }
}
