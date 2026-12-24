package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.event.CharacterInteractEvent;
import dev.otectus.mcamobcompat.api.event.GuardInteractEvent;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.InteractionAttention;
import dev.otectus.mcamobcompat.character.McaEditorBridge;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.carryon.CarryOnState;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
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
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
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
 *   <li><b>Any other click</b>, standing or crouching, empty-handed or holding a gift, a ring or any other
 *       MCA item: forwarded to the hidden person, so <b>MCA's own</b> screen and items work exactly as on
 *       any villager -- unless the actor is hostile to this player right now. The native mod's own screen
 *       (Guard Villagers' inventory, Recruits' and Workers' orders, a shop) is the <b>Other</b> button on
 *       MCA's screen, or {@code /mcamobcompat character controls}.</li>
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
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class GuardBridgeHandler {

    /** Slack added to the player's entity reach, as vanilla allows for a click that lands late. */
    private static final double REACH_PADDING = 1.0D;

    /** Set while a click is being replayed, so the replay's own events are left alone. */
    private static final ThreadLocal<Boolean> FORWARDING = ThreadLocal.withInitial(() -> false);

    /** The game time of each player's last routed click, so the two packets of one click route once. */
    private static final Map<UUID, Long> LAST_ROUTED = new ConcurrentHashMap<>();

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

    /**
     * A pick-up click on an actor that Carry On, listening between this router and vanilla, did not take. Where
     * Carry On's key overlaps sneak, as it does by default, every empty-handed crouching click is also a pick-up
     * attempt, so the router leaves it to Carry On; one Carry On declines under its own rules (distance, size, a
     * hostile mob) is a plain click again, as it is without Carry On, rather than vanilla's.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onEntityInteractAfterCarryOn(PlayerInteractEvent.EntityInteract event) {
        if (FORWARDING.get() || event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND
                || !ModIntegrations.carryOn().isPresent()
                || !(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof Mob actor)
                || GuardProxy.isProxy(actor) || McaEntities.isMcaVillager(actor)
                || !CarryOnState.pickupGesture(player) || CarryOnState.carrying(player)
                || !carryOnAllowed(event, actor)) {
            return;
        }
        route(event, actor, true, false);
    }

    private static void route(PlayerInteractEvent event, Entity selected) {
        route(event, selected, false, false);
    }

    /**
     * Routes one click. {@code pastCarryOn} skips Carry On's gesture, for a pick-up Carry On has declined or this
     * mod refuses, which is a plain click again; {@code counted} says this click has already been counted against
     * the player's one routed click per tick.
     */
    private static void route(PlayerInteractEvent event, Entity selected, boolean pastCarryOn, boolean counted) {
        if (FORWARDING.get()) {
            return;
        }
        boolean client = event.getLevel().isClientSide;
        boolean selectedProxy = GuardProxy.isProxy(selected);
        Mob actor = selectedProxy
                ? GuardProxy.nearbyGuardOf(selected)
                : selected instanceof Mob mob && !McaEntities.isMcaVillager(mob) ? mob : null;
        if (actor != null && tryHandleRedemption(event, selectedProxy, actor, counted)) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            // A failed or empty-handed MAIN_HAND click falls back to OFF_HAND, which would otherwise
            // bypass routing and let vanilla or Carry On act directly on a hidden identity or a
            // disallowed character actor.
            if (selectedProxy) {
                cancel(event, client ? InteractionResult.SUCCESS : InteractionResult.FAIL);
            } else if (ModIntegrations.carryOn().isPresent() && selected instanceof Mob offhandActor
                    && !McaEntities.isMcaVillager(offhandActor)) {
                Player offhandPlayer = event.getEntity();
                // The main hand's click was Carry On's, or the character's once Carry On declined it: its off-hand
                // fallback never reaches the native mod either. Carry On reads no hand, so it has already done
                // with the main hand whatever it would do with this one.
                if ((CarryOnState.pickupGesture(offhandPlayer) || CarryOnState.carryingEntity(offhandPlayer))
                        && isCharacterActor(offhandActor) && (!carryOnAllowed(event, offhandActor)
                        || (client ? ProxyPairs.clientRoutes(offhandActor) : CharacterBridge.routesToMca(offhandActor)))) {
                    cancel(event, client ? InteractionResult.SUCCESS : InteractionResult.FAIL);
                }
            }
            return;
        }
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
        if (!pastCarryOn && ModIntegrations.carryOn().isPresent()) {
            boolean pickup = CarryOnState.pickupGesture(player);
            boolean carrying = CarryOnState.carrying(player);
            if (selectedProxy && (pickup || carrying)) {
                boolean allowed = carryOnAllowed(event, actor);
                if (pickup && allowed && !client && player instanceof ServerPlayer serverPlayer
                        && reachable(serverPlayer, actor) && firstRouteThisTick(serverPlayer)) {
                    InteractionResult picked = forwarding(
                            () -> ForgeHooks.onInteractEntity(serverPlayer, actor, event.getHand()));
                    if (picked == null && !CarryOnState.carrying(serverPlayer)) {
                        route(event, selected, true, true); // Carry On declined the pick-up: a plain click again
                        if (isCanceled(event)) {
                            return;
                        }
                    }
                } else if (pickup && !allowed && !client && player instanceof ServerPlayer serverPlayer) {
                    route(event, selected, true, false); // no pick-up here: a plain click
                    if (isCanceled(event)) {
                        return;
                    }
                    if (isCharacterActor(actor)) {
                        serverPlayer.displayClientMessage(
                                Component.translatable("message.mcamobcompat.carryon.disabled", actor.getName()), true);
                    }
                }
                cancel(event, InteractionResult.SUCCESS);
                return;
            }
            if (!selectedProxy && (pickup || CarryOnState.carryingEntity(player))) {
                if (carryOnAllowed(event, actor)) {
                    return; // Carry On's to take; onEntityInteractAfterCarryOn routes a pick-up it declines
                }
                if (isCharacterActor(actor)) {
                    if (!client && player instanceof ServerPlayer serverPlayer) {
                        if (pickup) {
                            route(event, selected, true, false); // no pick-up here: a plain click
                            if (isCanceled(event)) {
                                return; // cancelled, so Carry On never sees it
                            }
                        }
                        if (pickup || firstRouteThisTick(serverPlayer)) {
                            serverPlayer.displayClientMessage(
                                    Component.translatable("message.mcamobcompat.carryon.disabled", actor.getName()),
                                    true);
                        }
                    }
                    cancel(event, client ? InteractionResult.SUCCESS : InteractionResult.FAIL);
                    return;
                }
            }
        }
        boolean routed = client ? ProxyPairs.clientRoutes(actor) : CharacterBridge.routesToMca(actor);
        boolean guard = adapter == GuardVillagersAdapter.INSTANCE;

        if (!routed) {
            if (selectedProxy) {
                // An existing identity stays inert with the bridge off: its click is the actor's.
                if (client) {
                    cancel(event, InteractionResult.SUCCESS);
                } else if (player instanceof ServerPlayer serverPlayer && reachable(serverPlayer, actor)
                        && firstRoute(serverPlayer, counted)) {
                    cancel(event, forward(serverPlayer, actor, event.getHand()));
                } else {
                    cancel(event, InteractionResult.FAIL);
                }
                return;
            }
            // The pre-proxy behaviour: offer a character's plain click to the addon suite, nothing more. With the
            // bridge off a crouching click is still the native mod's own gesture; the click's own sneak flag, which
            // its packet carries, says which it is on both sides, a tick before the pose does.
            if (event instanceof PlayerInteractEvent.EntityInteract && !player.isSecondaryUseActive() && adapter != null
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
                && !adapter.clientMayTalk(actor)) {
            // Nothing to open: an actor that cannot talk (a hostile raider). The click stays entirely native on both
            // sides -- a shield raised at a Pillager still rises.
            return;
        }
        if (editorHand == null && nativeTool(adapter, actor, player, event.getHand(), player.getMainHandItem())) {
            if (!selectedProxy) {
                return; // the native mod's and vanilla's own click, untouched
            }
            if (client) {
                cancel(event, InteractionResult.SUCCESS);
            } else if (player instanceof ServerPlayer serverPlayer && reachable(serverPlayer, actor)
                    && firstRoute(serverPlayer, counted)) {
                cancel(event, forward(serverPlayer, actor, event.getHand()));
            } else {
                cancel(event, InteractionResult.FAIL);
            }
            return;
        }

        if (client) {
            if (editorHand != null || adapter == null) {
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
        if (!firstRoute(serverPlayer, counted)) {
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
        SocialAccess ambushAccess = dev.otectus.mcamobcompat.integration.ambush.AmbushContext
                .socialAccess(actor, serverPlayer);
        if (!ambushAccess.allowed()) {
            var snap = dev.otectus.mcamobcompat.integration.ambush.AmbushContext.snapshot(actor);
            if (snap.captive() || snap.actorClass() == dev.otectus.mcamobcompat.integration.ambush.AmbushPolicy.ActorClass.NEUTRAL_TRADER) {
                // Allow native rescue or convoy trade gesture on the real actor; show localized status hint.
                serverPlayer.displayClientMessage(Component.translatable(ambushAccess.reasonKey(), actor.getName()), true);
                if (selectedProxy) {
                    cancel(event, forward(serverPlayer, actor, event.getHand()));
                }
                return;
            }
            if (selectedProxy) {
                cancel(event, InteractionResult.FAIL);
            } else if (snap.actorClass() != dev.otectus.mcamobcompat.integration.ambush.AmbushPolicy.ActorClass.HOSTILE_CREW) {
                serverPlayer.displayClientMessage(Component.translatable(ambushAccess.reasonKey(), actor.getName()), true);
                cancel(event, InteractionResult.FAIL);
            }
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
        InteractionResult forwarded = forward(serverPlayer, proxy, event.getHand());
        InteractionAttention.onInteractionForwarded(actor, proxy, serverPlayer);
        cancel(event, forwarded);
    }

    /**
     * Routes an emerald (or configured item) right-click in either hand on a surrendered hostile actor
     * before gifts, dialogue, Carry On, or native actions. Preserves unrelated clicks cleanly.
     */
    private static boolean tryHandleRedemption(PlayerInteractEvent event, boolean selectedProxy, Mob actor,
                                                 boolean counted) {
        Player player = event.getEntity();
        boolean client = event.getLevel().isClientSide;
        boolean featureEnabled = client ? ProxyPairs.clientSurrenderEnabled() : SurrenderConfig.enabled();
        if (!featureEnabled) {
            return false;
        }
        SurrenderStage knownStage = client ? ProxyPairs.clientSurrenderState(actor) : SurrenderState.stage(actor);
        if (knownStage == SurrenderStage.NONE) {
            return false;
        }
        InteractionHand clickHand = event.getHand();
        ItemStack handStack = player.getItemInHand(clickHand);
        boolean matchesHand = client
                ? ProxyPairs.clientMatchesRedemptionItem(handStack)
                : SurrenderConfig.matchesRedemptionItem(handStack);

        InteractionHand effectiveHand = clickHand;
        if (!matchesHand && clickHand == InteractionHand.MAIN_HAND
                && !McaEditorBridge.isAppearanceTool(handStack)) {
            ItemStack offStack = player.getOffhandItem();
            boolean matchesOff = client
                    ? ProxyPairs.clientMatchesRedemptionItem(offStack)
                    : SurrenderConfig.matchesRedemptionItem(offStack);
            boolean handBusyWithNative = handStack.is(Items.LEAD) || handStack.is(Items.NAME_TAG)
                    || handStack.getItem() instanceof net.minecraft.world.item.SpawnEggItem
                    || handStack.getItem() instanceof net.minecraft.world.item.ShieldItem;
            if (matchesOff && (selectedProxy || (handStack.isEmpty() && !handBusyWithNative))) {
                effectiveHand = InteractionHand.OFF_HAND;
                matchesHand = true;
            }
        }
        if (!matchesHand) {
            if (knownStage == SurrenderStage.SURRENDERED && clickHand == InteractionHand.MAIN_HAND
                    && handStack.isEmpty() && !player.isSecondaryUseActive()) {
                boolean dialogueAllowed = client
                        ? ProxyPairs.clientAllowsSurrenderDialogue(actor) && ProxyPairs.clientRoutes(actor)
                        : SurrenderConfig.allowDialogue() && CharacterBridge.routesToMca(actor);
                if (dialogueAllowed) {
                    if (!client && player instanceof ServerPlayer sp && reachable(sp, actor)) {
                        SurrenderSystem.sendManualSurrenderHint(sp, actor);
                    }
                    return false;
                }
            }
            if (!client && selectedProxy && clickHand == InteractionHand.MAIN_HAND && handStack.isEmpty()
                    && knownStage == SurrenderStage.SURRENDERED && player instanceof ServerPlayer sp
                    && reachable(sp, actor) && firstRoute(sp, counted)) {
                SurrenderSystem.sendManualSurrenderHint(sp, actor);
                cancel(event, InteractionResult.SUCCESS);
                return true;
            }
            if (!client && !selectedProxy && clickHand == InteractionHand.MAIN_HAND && handStack.isEmpty()
                    && !player.isSecondaryUseActive() && knownStage == SurrenderStage.SURRENDERED
                    && player instanceof ServerPlayer sp && reachable(sp, actor) && firstRoute(sp, counted)) {
                SurrenderSystem.sendManualSurrenderHint(sp, actor);
            }
            return false;
        }
        if (client) {
            cancel(event, InteractionResult.SUCCESS);
            return true;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return false;
        }
        if (!reachable(serverPlayer, actor)) {
            serverPlayer.displayClientMessage(Component.translatable("message.mcamobcompat.redeem.too_far",
                    actor.getName()), true);
            cancel(event, InteractionResult.FAIL);
            return true;
        }
        if (!firstRoute(serverPlayer, counted)) {
            cancel(event, InteractionResult.SUCCESS);
            return true;
        }
        CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(serverPlayer, actor, effectiveHand);
        if (!outcome.done() && ("message.mcamobcompat.redeem.retaliating".equals(outcome.messageKey())
                || "message.mcamobcompat.redeem.not_surrendered".equals(outcome.messageKey())
                || "message.mcamobcompat.redeem.wrong_item".equals(outcome.messageKey()))) {
            Component msg = "message.mcamobcompat.redeem.wrong_item".equals(outcome.messageKey())
                    ? Component.translatable(outcome.messageKey(), SurrenderConfig.redemptionItemDisplayName(), actor.getName())
                    : Component.translatable(outcome.messageKey(), actor.getName(), SurrenderConfig.redemptionItemDisplayName());
            serverPlayer.displayClientMessage(msg, true);
        } else {
            serverPlayer.displayClientMessage(Component.translatable(outcome.messageKey(), actor.getName()), true);
        }
        cancel(event, outcome.done() ? InteractionResult.CONSUME : InteractionResult.FAIL);
        return true;
    }

    /** The plain-click event for this character: a guard's {@link GuardInteractEvent}, anyone else's plain one. */
    private static CharacterInteractEvent offer(Player player, Mob actor, InteractionHand hand,
                                                NativeCharacterAdapter adapter, boolean guard) {
        return guard ? new GuardInteractEvent(player, actor, hand)
                : new CharacterInteractEvent(player, actor, hand, adapter.id());
    }

    private static boolean carryOnAllowed(PlayerInteractEvent event, Mob actor) {
        if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksCarryOn(actor)) {
            return false;
        }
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

    private static boolean reachable(ServerPlayer player, Mob guard) {
        return guard.isAlive() && guard.level() == player.level() && player.canReach(guard, REACH_PADDING);
    }

    private static boolean firstRoute(ServerPlayer player, boolean counted) {
        return counted || firstRouteThisTick(player);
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
     * <p>Both Forge hooks are fired by hand first, because an addon listening for them on an MCA
     * villager -- which is how MCAQuests notices a conversation -- would otherwise never see this
     * click: nothing else raises them for the identity. A non-null result means a listener took the
     * click. {@code interactAt} next, because that is where MCA opens its screen; vanilla's item
     * fallback only if that passed, without posting the hook a second time.
     */
    private static InteractionResult forward(ServerPlayer player, Mob target, InteractionHand hand) {
        // Carry On takes the plain hook on whatever it is fired for; with its pick-up gesture held it would carry
        // the hidden person away, so that one hook is left out of such a click.
        boolean carryGesture = ModIntegrations.carryOn().isPresent()
                && (CarryOnState.pickupGesture(player) || CarryOnState.carrying(player));
        return forwarding(() -> {
            InteractionResult hooked = ForgeHooks.onInteractEntityAt(player, target, Vec3.ZERO, hand);
            if (hooked != null) {
                return hooked;
            }
            hooked = carryGesture ? null : ForgeHooks.onInteractEntity(player, target, hand);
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

    private static boolean isCanceled(PlayerInteractEvent event) {
        return event instanceof PlayerInteractEvent.EntityInteract interact ? interact.isCanceled()
                : event instanceof PlayerInteractEvent.EntityInteractSpecific specific && specific.isCanceled();
    }

    /** Drops per-player click bookkeeping; called when the server stops. */
    public static void clear() {
        LAST_ROUTED.clear();
    }
}
