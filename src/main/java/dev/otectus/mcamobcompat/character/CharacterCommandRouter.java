package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaMemories;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Carries MCA's Follow, Stay and Move buttons out through the actor's own mod, under the name of the
 * player who actually pressed them.
 *
 * <p><b>Authenticated at MCA's own command boundary.</b> MCA's network message hands each command to
 * the villager's command handler together with the server player who sent it, and the command hook
 * ({@code hook.mixin.McaCommandHook}) enters that handler at its head. For a bridged character's
 * movement command the order is evaluated there, once, for that sender: the actor must be alive and
 * loaded, in the sender's level and within reach, still paired with this person, and the native mod's
 * own rules must accept the sender -- a recruit takes orders from its owner only. Accepted, MCA's handler
 * then runs as usual, so MCA's state matches what the actor does; refused or unsupported, MCA's handler
 * is skipped, MCA's state stays as it was, and the sender is told why. Every press is a new order, so the
 * same order given again after a native one works, and a duplicate packet in the same tick is applied
 * once. Nothing is attributed to whoever opened the screen last, to a cached follow target or to an old
 * editor session.
 *
 * <p><b>Without the hook</b> -- an MCA build whose handler has another shape -- orders fall back to the
 * heartbeat, which reads MCA's movement state once a second and applies a change. Only what MCA itself
 * attributes is used: Follow carries the player in MCA's own follow memory, set by MCA from the sender;
 * Stay and Move carry nobody, so they are applied only by adapters whose native rules need no owner
 * (Guard Villagers' guards) and refused, with MCA's state put back, elsewhere. Tracking starts when the
 * association is created, so an order given before the first heartbeat is not mistaken for the
 * baseline. A Follow whose player is offline is consumed without an order: the native mod's own policy for
 * an absent leader stands, and the player's return never overwrites a native order given meanwhile.
 *
 * <p>The optional social pause is here too: a recruit or worker a player is talking to through MCA's
 * screen can be held still briefly, released by distance, damage, the player leaving or a time limit,
 * after which its native order simply carries on.
 */
public final class CharacterCommandRouter {

    /** Persistent-data key on the identity: whom it follows, so a restart keeps the order. */
    private static final String KEY_FOLLOW_TARGET = "mcamobcompat:follow_target";

    /**
     * Persistent-data key on the identity: the movement intent last applied, so a restart does not
     * apply an order a second time over whatever the native mod was told since.
     */
    private static final String KEY_APPLIED_MOVE = "mcamobcompat:applied_move";

    /** Longest social pause: thirty seconds. */
    private static final long PAUSE_TICKS = 600L;

    /** Distance at which a social pause ends, squared. */
    private static final double PAUSE_RANGE_SQR = 8.0D * 8.0D;

    /** How far an order's sender may be from the actor: MCA's own screen is used within this. */
    private static final double ORDER_RANGE_SQR = 16.0D * 16.0D;

    /** The last order applied to each actor, by actor UUID: who, what and when, to apply a press once. */
    private static final Map<UUID, Order> LAST_ORDER = new ConcurrentHashMap<>();

    /** The movement intent the heartbeat fallback last saw applied, per actor. */
    private static final Map<UUID, String> LAST_MOVE = new ConcurrentHashMap<>();

    /** Actors held still while a player talks to them. */
    private static final Map<UUID, Pause> PAUSES = new ConcurrentHashMap<>();

    /** The native order MCA last would not take on each actor's person, by actor UUID: not offered again until it changes. */
    private static final Map<UUID, String> MCA_REFUSED = new ConcurrentHashMap<>();

    private static final AtomicLong SEQUENCE = new AtomicLong();

    private record Pause(UUID player, long until) {
    }

    private record Order(UUID player, CharacterCommand command, long tick, long sequence) {
    }

    private CharacterCommandRouter() {
    }

    /** Whether orders carry an authenticated sender on this installation: the command hook landed. */
    public static boolean authenticatedOrders() {
        return Hooks.armed(Hooks.MCA_COMMAND) && McaBinding.canReadCommandHandler();
    }

    /** The order an MCA command string is, or null for a command that is not a movement order. */
    static CharacterCommand movementOrder(String command) {
        if (command == null) {
            return null;
        }
        return switch (command.trim().toLowerCase(Locale.ROOT)) {
            case "follow" -> CharacterCommand.FOLLOW;
            case "stay" -> CharacterCommand.STAY;
            case "move" -> CharacterCommand.MOVE;
            default -> null;
        };
    }

    // ------------------------------------------------------------------------------- the command hook

    /**
     * The command hook's head: MCA's villager command handler is about to handle {@code command} from
     * {@code player}. Answers null to let MCA handle it as always -- every command to an ordinary villager,
     * every command that is not Follow, Stay or Move, and an order the native mod accepted -- or the value
     * MCA's handler returns, having handled it here, when the order was refused.
     */
    public static Boolean onMcaCommand(Object handler, ServerPlayer player, String command) {
        if (command == null || player == null) {
            return null;
        }
        Entity entity = McaBinding.commandHandlerEntity(handler).orElse(null);
        if (!(entity instanceof Villager identity) || identity.level().isClientSide) {
            return null;
        }
        if (!GuardProxy.isProxy(identity)) {
            // Live MCA villager spawned directly by AMBUSH as an encounter substitute: guard duty-sensitive commands!
            if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksOrdersAndMovement(identity)) {
                String verb = command.trim().toLowerCase(Locale.ROOT);
                if (movementOrder(verb) != null || GO_HOME.equals(verb) || "set_home".equals(verb)
                        || "chores".equals(verb) || "work".equals(verb) || "propose".equals(verb)
                        || "ask_to_marry".equals(verb) || "move_in".equals(verb)) {
                    Hooks.called(Hooks.MCA_COMMAND);
                    tell(player, "message.mcamobcompat.ambush.on_duty", identity);
                    return Boolean.TRUE;
                }
            }
            return null;
        }
        Mob owner = GuardProxy.guardOf(identity);
        if (owner != null && dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksOrdersAndMovement(owner)) {
            String verb = command.trim().toLowerCase(Locale.ROOT);
            if (movementOrder(verb) != null || GO_HOME.equals(verb) || "set_home".equals(verb)
                    || "chores".equals(verb) || "work".equals(verb)) {
                Hooks.called(Hooks.MCA_COMMAND);
                tell(player, "message.mcamobcompat.ambush.on_duty", owner);
                return Boolean.TRUE;
            }
        }
        if (OTHER.equals(command.trim().toLowerCase(Locale.ROOT))) {
            Hooks.called(Hooks.MCA_COMMAND);
            return openOther(owner, identity, player);
        }
        if (CharacterActions.blockGatedCommand(owner, identity, player, command)) {
            Hooks.called(Hooks.MCA_COMMAND);
            return Boolean.TRUE;
        }
        NativeCharacterAdapter deciding = owner != null ? NativeCharacterAdapters.claimant(owner)
                : CharacterActions.adapterOfIdentity(player.getServer(), identity.getUUID());
        if (deciding != null && deciding.decidesMcaActions()) {
            // Every MCA action of such a person is checked, not only the orders (see CharacterActions).
            Hooks.called(Hooks.MCA_COMMAND);
            return CharacterActions.onCommand(deciding, owner, identity, player, command);
        }
        if (deciding != null && owner != null && "trade".equals(command.trim().toLowerCase(Locale.ROOT))
                && deciding.tradesNatively(owner, player)) {
            // MCA's Trade on the person of an actor with a shop of its own -- a Workers merchant, a noble -- is that
            // shop, never the person's: checked for this sender as every vanilla character's actions are.
            Hooks.called(Hooks.MCA_COMMAND);
            return CharacterActions.onCommand(deciding, owner, identity, player, command, McaAction.of(McaAction.Kind.NATIVE_TRADE));
        }
        if (GO_HOME.equals(command.trim().toLowerCase(Locale.ROOT))) {
            Hooks.called(Hooks.MCA_COMMAND);
            return goHome(identity, player);
        }
        CharacterCommand order = movementOrder(command);
        if (order == null) {
            return null;
        }
        Hooks.called(Hooks.MCA_COMMAND);
        if (!ConfigAccess.bool(McaMobCompatConfig.SERVER.forwardMcaCommands, true)) {
            // The server switched forwarding off: MCA's buttons are MCA's alone, as documented.
            return null;
        }
        Mob actor = GuardProxy.guardOf(identity);
        CharacterCommand.Result result = evaluate(actor, identity, player, order);
        if (result == null) {
            // A duplicate of an order already applied this tick: handled, and not applied again.
            return Boolean.TRUE;
        }
        if (result.applied()) {
            remember(actor, identity, intent(order, order == CharacterCommand.FOLLOW ? player.getUUID() : null));
            if (order == CharacterCommand.FOLLOW) {
                identity.getPersistentData().putUUID(KEY_FOLLOW_TARGET, player.getUUID());
            } else {
                identity.getPersistentData().remove(KEY_FOLLOW_TARGET);
            }
            return null;
        }
        tell(player, result.reasonKey(), actor == null ? identity : actor);
        return Boolean.TRUE;
    }

    /**
     * The command MCA sends for this mod's Other button on its screen ({@code client.OtherButton}): the button's
     * identifier, {@code gui.button.mcamobcompat_other}, without MCA's prefix.
     */
    public static final String OTHER = "mcamobcompat_other";

    /**
     * MCA's Other button: the actor's native controls, opened as {@code /mcamobcompat character controls} opens them,
     * with the same checks. MCA's own session with the player is closed first, as MCA's own Trade does, and MCA is
     * answered {@code false}, so it closes nothing after the native screen has opened.
     */
    private static Boolean openOther(Mob actor, Villager identity, ServerPlayer player) {
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.bridging(actor);
        if (adapter == null || !adapter.hasNativeInterface(actor)) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.character.not_bridged"), true);
            return Boolean.TRUE;
        }
        if (!actor.isAlive() || actor.isRemoved()) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.command.actor_unavailable",
                    identity.getName()), true);
            return Boolean.TRUE;
        }
        if (actor.level() != player.level() || player.distanceToSqr(actor) > 8.0D * 8.0D) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.character.too_far"), true);
            return Boolean.TRUE;
        }
        SocialAccess access = adapter.socialAccess(actor, player);
        if (!access.allowed()) {
            player.displayClientMessage(Component.translatable(access.reasonKey(), actor.getName()), true);
            return Boolean.TRUE;
        }
        McaBinding.stopInteracting(identity);
        McaBinding.clearInteractingPlayer(identity);
        adapter.openNativeControls(player, actor);
        return Boolean.FALSE;
    }

    /** MCA's Go Home command, from its Locations page. */
    private static final String GO_HOME = "gohome";

    /**
     * MCA's Go Home for a bridged character's person. MCA sets its own order to Move and gives the villager a walk
     * target home, which a person without AI never walks; before 0.3.4 MCA said the villager was on its way and
     * nothing moved. An actor whose adapter walks paths MCA lays (a Guard Villagers guard) is released to Move
     * through the native mod first, then MCA runs and its walk home is replayed onto the actor
     * ({@code GuardProxySync}); any other actor goes where its own mod sends it, so the command is refused with the
     * reason rather than answered with a walk nobody takes.
     */
    private static Boolean goHome(Villager identity, ServerPlayer player) {
        if (!ConfigAccess.bool(McaMobCompatConfig.SERVER.forwardMcaCommands, true)) {
            return null;
        }
        Mob actor = GuardProxy.guardOf(identity);
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.bridging(actor);
        if (adapter == null || !adapter.relaysNavigation()) {
            tell(player, "message.mcamobcompat.command.native_orders", actor == null ? identity : actor);
            return Boolean.TRUE;
        }
        CharacterCommand.Result result = evaluate(actor, identity, player, CharacterCommand.MOVE);
        if (result == null) {
            return Boolean.TRUE;
        }
        if (!result.applied()) {
            tell(player, result.reasonKey(), actor);
            return Boolean.TRUE;
        }
        remember(actor, identity, intent(CharacterCommand.MOVE, null));
        identity.getPersistentData().remove(KEY_FOLLOW_TARGET);
        return null;
    }

    /**
     * Evaluates one order from one authenticated sender against the live actor. Null for a duplicate of
     * the order this actor last applied in this same tick from the same sender.
     */
    private static CharacterCommand.Result evaluate(Mob actor, Villager identity, ServerPlayer player,
                                                    CharacterCommand order) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return CharacterCommand.Result.refused("message.mcamobcompat.command.actor_unavailable");
        }
        if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksOrdersAndMovement(actor)) {
            return CharacterCommand.Result.refused("message.mcamobcompat.ambush.on_duty");
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        if (adapter == null || !adapter.opensMcaInteraction()) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
        }
        MinecraftServer server = actor.getServer();
        GuardIdentityData data = server == null ? null : GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data == null ? null : data.find(actor.getUUID());
        if (entry == null || !identity.getUUID().equals(entry.proxyUuid()) || entry.openTransition() != null
                || data.blocksPairing(actor.getUUID())) {
            return CharacterCommand.Result.refused("message.mcamobcompat.command.actor_unavailable");
        }
        if (actor.level() != player.level() || player.distanceToSqr(actor) > ORDER_RANGE_SQR) {
            return CharacterCommand.Result.refused("message.mcamobcompat.character.too_far");
        }
        long tick = actor.level().getGameTime();
        Order last = LAST_ORDER.get(actor.getUUID());
        if (last != null && last.tick() == tick && last.command() == order && last.player().equals(player.getUUID())) {
            return null;
        }
        long sequence = SEQUENCE.incrementAndGet();
        CharacterCommand.Result result = adapter.applyCommand(
                new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, player.getUUID(), sequence), actor, order);
        if (result.applied()) {
            LAST_ORDER.put(actor.getUUID(), new Order(player.getUUID(), order, tick, sequence));
        }
        return result;
    }

    // ----------------------------------------------------------------- the heartbeat: one order, two screens

    /**
     * Keeps MCA's order on the person and the native order on the actor one order, once a second and whenever a
     * player opens MCA's screen on the actor. Whichever side changed since the order last agreed wins, as names and
     * targets do; the actor wins a tie, because it is the one a player can see.
     *
     * <ul>
     *   <li><b>The native side changed</b> -- the native mod's own screen, whistle or command gave an order, or its
     *       own rules dropped one -- and MCA's state is set to match, with the player followed as MCA's own Follow
     *       records it. MCA's screen offers Follow, Stay and Move from that state, so before 0.3.4 a guard told to
     *       follow through Guard Villagers' screen, or a person enlisted while following someone, showed no Follow
     *       button at all on MCA's screen.</li>
     *   <li><b>MCA's side changed</b> without the command hook seeing it -- an MCA build the hook did not land on,
     *       or MCA itself (its Go Home, its chat commands) -- and the change is applied through the adapter, with
     *       only what MCA itself attributes: Follow carries the player in MCA's own follow memory, set by MCA from
     *       the sender; Stay and Move carry nobody, so they are applied only by adapters whose native rules need no
     *       owner (Guard Villagers' guards) and refused, with MCA's state put back, elsewhere. A Follow whose player
     *       is offline is consumed without an order: the native mod's own policy for an absent leader stands.</li>
     * </ul>
     * Tracking starts when the association is created ({@link #rebind}), so an order given before the first
     * heartbeat is not mistaken for the baseline.
     */
    public static void reconcileMovement(Mob actor, Villager identity, NativeCharacterAdapter adapter) {
        if (adapter == null || actor == null || identity == null
                || !ConfigAccess.bool(McaMobCompatConfig.SERVER.forwardMcaCommands, true)) {
            return;
        }
        Optional<String> state = McaBinding.moveState(identity);
        if (state.isEmpty()) {
            return;
        }
        String movement = state.get();
        UUID followTarget = null;
        if ("FOLLOW".equals(movement)) {
            // MCA sets this memory from the sender of its own Follow command: the one sender MCA records.
            followTarget = McaMemories.followTarget(identity).orElse(null);
            if (followTarget == null && identity.getPersistentData().hasUUID(KEY_FOLLOW_TARGET)) {
                followTarget = identity.getPersistentData().getUUID(KEY_FOLLOW_TARGET);
            }
        }
        String intent = intent(order(movement), followTarget);
        String applied = LAST_MOVE.get(actor.getUUID());
        if (applied == null) {
            // The first look since this actor loaded. The identity remembers what was last applied, and the
            // association recorded the baseline when it was made (see rebind), so a state that merely
            // persisted is not a new order and the native mod's own order stands until MCA's changes.
            CompoundTag data = identity.getPersistentData();
            applied = data.contains(KEY_APPLIED_MOVE) ? data.getString(KEY_APPLIED_MOVE) : intent;
            remember(actor, identity, applied);
        }
        CharacterCommand.Movement nativeOrder = adapter.nativeMovement(actor).orElse(null);
        String nativeIntent = nativeOrder == null ? null : intent(nativeOrder.command(), nativeOrder.leader());
        switch (MovementStep.of(intent.equals(applied), nativeIntent == null || nativeIntent.equals(applied),
                nativeIntent != null && nativeIntent.equals(intent))) {
            case AGREE -> {
            }
            case SETTLED -> remember(actor, identity, intent);
            case TO_MCA -> showOnMca(actor, identity, nativeOrder, nativeIntent);
            case TO_NATIVE -> applyToNative(actor, identity, adapter, order(movement), followTarget, applied, intent);
        }
    }

    /** One look of the heartbeat: which way the order goes. */
    enum MovementStep {
        /** Nothing changed on either side. */
        AGREE,
        /** Both sides changed to the same order: recorded, nothing to carry. */
        SETTLED,
        /** The native side changed (alone, or with MCA's, and wins the tie): MCA is set to it. */
        TO_MCA,
        /** MCA's side changed alone: the order is carried out through the adapter. */
        TO_NATIVE;

        /**
         * The pure decision of {@link #reconcileMovement}, pinned by {@code MovementReconcileTest}: {@code mcaSame}
         * and {@code nativeSame} say whether each side still holds the order last agreed (an unreadable native side
         * counts as unchanged), {@code agree} whether the two sides hold the same order now.
         */
        static MovementStep of(boolean mcaSame, boolean nativeSame, boolean agree) {
            if (mcaSame && nativeSame) {
                return AGREE;
            }
            if (agree) {
                return SETTLED;
            }
            return nativeSame ? TO_NATIVE : TO_MCA;
        }
    }

    /**
     * Sets MCA's order on the person to the native one, with the player followed, and records it as agreed -- only
     * once MCA really holds it. A Follow whose player is not in the actor's level is not written (MCA records a
     * Follow by its player, and drops one that names nobody); an order MCA would not take is not tried again until
     * the native order changes. Either way MCA's own state stays as it was and is not mistaken for a new order.
     */
    private static void showOnMca(Mob actor, Villager identity, CharacterCommand.Movement order, String intent) {
        if (intent.equals(MCA_REFUSED.get(actor.getUUID()))) {
            return;
        }
        UUID leader = order.command() == CharacterCommand.FOLLOW ? order.leader() : null;
        Player player = leader == null ? null : actor.level().getPlayerByUUID(leader);
        if (order.command() == CharacterCommand.FOLLOW && player == null) {
            return;
        }
        boolean set = McaBinding.setMoveState(identity, order.command().name(), player);
        if (!set || !order.command().name().equals(McaBinding.moveState(identity).orElse(null))) {
            MCA_REFUSED.put(actor.getUUID(), intent);
            return;
        }
        MCA_REFUSED.remove(actor.getUUID());
        if (leader != null) {
            identity.getPersistentData().putUUID(KEY_FOLLOW_TARGET, leader);
        } else {
            identity.getPersistentData().remove(KEY_FOLLOW_TARGET);
        }
        remember(actor, identity, intent);
    }

    /** Carries a change of MCA's order out through the adapter, with only the sender MCA itself recorded. */
    private static void applyToNative(Mob actor, Villager identity, NativeCharacterAdapter adapter,
                                      CharacterCommand command, UUID followTarget, String applied, String intent) {
        if (command == CharacterCommand.FOLLOW) {
            if (followTarget != null) {
                identity.getPersistentData().putUUID(KEY_FOLLOW_TARGET, followTarget);
            }
            ServerPlayer leader = followTarget == null || actor.getServer() == null ? null
                    : actor.getServer().getPlayerList().getPlayer(followTarget);
            if (leader == null) {
                // Nobody to follow right now, or nobody MCA named: consumed without an order. The native
                // mod's own policy for an absent leader stands, and a return never overrides a newer order.
                remember(actor, identity, intent);
                return;
            }
        } else {
            identity.getPersistentData().remove(KEY_FOLLOW_TARGET);
        }
        UUID sender = command == CharacterCommand.FOLLOW ? followTarget : null;
        if (sender == null && adapter != GuardVillagersAdapter.INSTANCE) {
            // Stay and Move carry no sender in MCA's state, and this adapter's native rules need one.
            refuseFallback(actor, identity, applied, intent);
            return;
        }
        CharacterCommand.Result result = adapter.applyCommand(
                new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, sender, SEQUENCE.incrementAndGet()),
                actor, command);
        if (result.applied()) {
            remember(actor, identity, intent);
            return;
        }
        refuseFallback(actor, identity, applied, intent);
        if (sender != null && actor.getServer() != null) {
            ServerPlayer target = actor.getServer().getPlayerList().getPlayer(sender);
            tell(target, result.reasonKey(), actor);
        }
    }

    /** Puts MCA's state back to the order last applied, so MCA's screen tells the truth, once. */
    private static void refuseFallback(Mob actor, Villager identity, String applied, String refused) {
        String previous = applied.contains(":") ? applied.substring(0, applied.indexOf(':')) : applied;
        String restore = "FOLLOW".equals(previous) ? "MOVE" : previous;
        if (McaBinding.setMoveState(identity, restore)) {
            remember(actor, identity, intent(order(restore), null));
        } else {
            // MCA's state could not be put back: remember the refused intent, so it is not re-tried every second.
            remember(actor, identity, refused);
        }
    }

    private static CharacterCommand order(String movement) {
        return switch (movement) {
            case "FOLLOW" -> CharacterCommand.FOLLOW;
            case "STAY" -> CharacterCommand.STAY;
            default -> CharacterCommand.MOVE;
        };
    }

    private static String intent(CharacterCommand command, UUID follow) {
        return command.name() + ":" + follow;
    }

    /** Applies a command from a role action, with the same native rules as MCA's buttons. */
    public static CharacterCommand.Result command(Mob actor, ServerPlayer player, CharacterCommand command) {
        if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksOrdersAndMovement(actor)) {
            return CharacterCommand.Result.refused("message.mcamobcompat.ambush.on_duty");
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        if (adapter == null) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.character.not_bridged");
        }
        return adapter.applyCommand(new CharacterCommand.Context(CharacterCommand.Source.COMMAND, player.getUUID(),
                SEQUENCE.incrementAndGet()), actor, command);
    }

    private static void tell(ServerPlayer player, String reasonKey, Entity subject) {
        if (player != null && reasonKey != null && !reasonKey.isEmpty()) {
            player.displayClientMessage(Component.translatable(reasonKey,
                    subject == null ? Component.literal("?") : subject.getName()), true);
        }
    }

    // --------------------------------------------------------------------------------- association

    /**
     * Starts order tracking for a new association -- an enlistment, a promotion, a transport's arrival:
     * MCA's state as it stands now is recorded as already applied, so the next change is a new order and
     * an order given before the first heartbeat is not mistaken for the baseline.
     */
    public static void rebind(Villager identity) {
        if (identity == null) {
            return;
        }
        String movement = McaBinding.moveState(identity).orElse("MOVE");
        UUID follow = "FOLLOW".equals(movement) ? McaMemories.followTarget(identity).orElse(null) : null;
        identity.getPersistentData().putString(KEY_APPLIED_MOVE, intent(order(movement), follow));
        UUID actor = GuardProxy.linkedGuardUuid(identity);
        if (actor != null) {
            LAST_MOVE.remove(actor);
            LAST_ORDER.remove(actor);
            MCA_REFUSED.remove(actor);
        }
    }

    /**
     * Forgets the orders an identity carried in its last role, when it goes back to civilian life, so
     * MCA's state at that moment is the starting point rather than an order.
     */
    public static void resetOrders(Villager identity) {
        if (identity != null) {
            identity.getPersistentData().remove(KEY_APPLIED_MOVE);
            identity.getPersistentData().remove(KEY_FOLLOW_TARGET);
        }
    }

    private static void remember(Mob actor, Villager identity, String intent) {
        if (actor != null) {
            LAST_MOVE.put(actor.getUUID(), intent);
        }
        identity.getPersistentData().putString(KEY_APPLIED_MOVE, intent);
    }

    // --------------------------------------------------------------------------------- social pause

    /** Starts a social pause, when the server wants one, for a player who opened this actor's MCA screen. */
    public static void noteInteraction(Mob actor, UUID player) {
        if (actor == null || player == null
                || dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksSocialPause(actor)) {
            return;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        long ticks = adapter == null ? 0L : Math.min(PAUSE_TICKS, (long) adapter.socialPauseTicks(actor));
        if (ticks > 0 && ConfigAccess.bool(McaMobCompatConfig.SERVER.socialPause, false)
                && !adapter.socialPauseInterrupted(actor)) {
            PAUSES.put(actor.getUUID(), new Pause(player, actor.level().getGameTime() + ticks));
        }
    }

    /** Whether {@code actor} is currently paused for an open MCA conversation. */
    public static boolean isPaused(Mob actor) {
        return actor != null && PAUSES.containsKey(actor.getUUID());
    }

    /** Holds a paused actor still for this tick, or ends the pause. */
    public static void tickPause(Mob actor) {
        Pause pause = PAUSES.get(actor.getUUID());
        if (pause == null) {
            return;
        }
        MinecraftServer server = actor.getServer();
        ServerPlayer player = server == null ? null : server.getPlayerList().getPlayer(pause.player());
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        if (player == null || player.level() != actor.level() || actor.level().getGameTime() > pause.until()
                || actor.hurtTime > 0 || actor.getTarget() != null || player.distanceToSqr(actor) > PAUSE_RANGE_SQR
                || adapter == null || adapter.socialPauseInterrupted(actor)
                || dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksSocialPause(actor)) {
            // Danger and the actor's own business always come first; a switched-off integration holds nobody.
            PAUSES.remove(actor.getUUID());
            return;
        }
        actor.getNavigation().stop();
        actor.getLookControl().setLookAt(player, 30.0F, 30.0F);
    }

    /** Forgets an actor's transient state. */
    public static void forget(Mob actor) {
        if (actor != null) {
            UUID id = actor.getUUID();
            LAST_ORDER.remove(id);
            LAST_MOVE.remove(id);
            PAUSES.remove(id);
            MCA_REFUSED.remove(id);
        }
    }

    public static void clear() {
        LAST_ORDER.clear();
        LAST_MOVE.clear();
        PAUSES.clear();
        MCA_REFUSED.clear();
    }
}
