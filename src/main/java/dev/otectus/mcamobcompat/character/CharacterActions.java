package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Every MCA action on the person of a character whose adapter decides MCA's actions for it (the vanilla
 * Pillager and Wandering Trader), checked on the server, at MCA's own command boundary, before MCA spends
 * anything or changes the person.
 *
 * <p>A button hidden or shown on a client is not the rule. Each command MCA's handler receives for such a
 * person -- from MCA's screen, its dialogue, another mod's shortcut or a packet a client made up -- is
 * revalidated here for the player who sent it: the actor alive and in their level and reach, the person
 * still this actor's linked identity at the record's generation, no transition in progress, the integration
 * switched on, and this player's social access at this moment. Then the adapter's decision
 * ({@link NativeCharacterAdapter#mcaAction}) is carried out: MCA's own handling; a refusal with its reason;
 * a resident-only refusal with the way to settle offered; MCA's Trade carried to the actor's own merchant
 * screen; or a request to stay carried to the settlement transition. Nothing is ever applied to the hidden
 * person in place of the native actor.
 *
 * <p>An MCA session the world has overtaken is closed the way MCA closes it: a Pillager that takes a
 * target, a trader that starts trading or runs, an integration switched off, a player gone or out of reach.
 */
public final class CharacterActions {

    /** How far an MCA request's sender may stand from the actor: MCA's own screen is used well within it. */
    private static final double RANGE_SQR = 12.0D * 12.0D;

    /**
     * One-shot answer name admitted for the active {@code Dialogues#selectAnswer} call on this thread, so
     * {@code Answer#isValidForConstraint} accepts an answer this mod legitimately added to the question's menu.
     */
    private static final ThreadLocal<String> ADMITTED_SELECTION = new ThreadLocal<>();

    /** MCA dialogue answers representing romantic or intimate warmth withheld during a fresh truce. */
    public static final Set<String> SURRENDER_GATED_ANSWERS = Set.of(
            "flirt", "kiss", "hug", "procreate", "procreate_engaged", "adopt", "divorceInitiate", "divorcePapers");

    /** MCA command strings representing romantic/intimate actions withheld while a stranger is under truce. */
    public static final Set<String> SURRENDER_GATED_COMMANDS = Set.of(
            "flirt", "kiss", "hug", "propose", "engage", "ask_to_marry", "move_in",
            "procreate", "procreate_engaged", "adopt");

    private CharacterActions() {
    }

    /**
     * MCA's command handler is about to handle {@code command} from {@code player} for {@code identity},
     * the person of an actor whose adapter decides MCA actions. Answers null to let MCA handle it, or the
     * value MCA's handler returns for a command handled here instead.
     */
    public static Boolean onCommand(NativeCharacterAdapter adapter, Mob actor, Villager identity, ServerPlayer player,
                                    String command) {
        return onCommand(adapter, actor, identity, player, command, null);
    }

    /**
     * As {@link #onCommand(NativeCharacterAdapter, Mob, Villager, ServerPlayer, String)}, with the action already
     * decided ({@code decided}, or null to ask the adapter): how MCA's Trade reaches the shop of an actor whose
     * adapter decides no other action -- a Workers merchant, a noble -- under the same checks.
     */
    static Boolean onCommand(NativeCharacterAdapter adapter, Mob actor, Villager identity, ServerPlayer player,
                             String command, McaAction decided) {
        String unavailable = unavailable(adapter, actor, identity, player);
        McaAction action = unavailable != null ? McaAction.refuse(unavailable)
                : decided != null ? decided : adapter.mcaAction(actor, player, command);
        if (action == null) {
            return null;
        }
        if (unavailable == null && blockGatedCommand(actor, identity, player, command)) {
            return Boolean.TRUE;
        }
        switch (action.kind()) {
            case MCA -> {
                return null;
            }
            case NATIVE_TRADE -> {
                // MCA's Trade on such a person is the actor's own shop, never the person's: MCA's screen closes,
                // and the actor's own interaction opens its merchant screen and keeps one customer.
                McaBinding.stopInteracting(identity);
                McaBinding.clearInteractingPlayer(identity);
                InteractionAttention.onCommandReleased(actor);
                adapter.openNativeTrade(player, actor);
                return Boolean.TRUE;
            }
            case SETTLE -> {
                InteractionAttention.onCommandReleased(actor);
                CharacterSettlement.Outcome outcome = CharacterSettlement.settle(player, actor, false);
                tellSettlement(player, actor, outcome);
                return Boolean.TRUE;
            }
            case RESIDENT_ONLY -> {
                player.displayClientMessage(CharacterSettlement.residentOnlyOffer(player, actor, action.reasonKey()), false);
                return Boolean.TRUE;
            }
            case REFUSE -> {
                if (!action.reasonKey().isEmpty()) {
                    player.displayClientMessage(Component.translatable(action.reasonKey(), actor == null
                            ? identity.getName() : actor.getName()), true);
                }
                return Boolean.TRUE;
            }
        }
        return Boolean.TRUE;
    }

    /**
     * The dialogue hook's head: MCA is about to open a conversation or apply a chosen answer for the villager
     * {@code request} names. False refuses it before MCA reads anything: the person of a character whose
     * adapter decides MCA actions, for a sender who may not talk to it now. Everybody else's dialogue passes.
     */
    public static boolean mayDialogue(Object request, ServerPlayer player) {
        if (player == null) {
            return true;
        }
        UUID id = McaBinding.dialogueVillager(request).orElse(null);
        if (id == null || !(player.serverLevel().getEntity(id) instanceof Villager identity)) {
            return true;
        }
        if (!GuardProxy.isProxy(identity)) {
            SocialAccess ambushSub = dev.otectus.mcamobcompat.integration.ambush.AmbushContext
                    .socialAccess(identity, player);
            if (!ambushSub.allowed()) {
                dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE);
                closeDialogueSession(player, identity);
                player.displayClientMessage(Component.translatable(ambushSub.reasonKey(), identity.getName()), true);
                return false;
            }
            return true;
        }
        Mob actor = GuardProxy.guardOf(identity);
        if (actor != null) {
            SocialAccess ambushAccess = dev.otectus.mcamobcompat.integration.ambush.AmbushContext
                    .socialAccess(actor, player);
            if (!ambushAccess.allowed()) {
                dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE);
                closeDialogueSession(player, identity);
                player.displayClientMessage(Component.translatable(ambushAccess.reasonKey(), actor.getName()), true);
                return false;
            }
        }
        NativeCharacterAdapter adapter = actor != null ? NativeCharacterAdapters.claimant(actor)
                : adapterOfIdentity(player.getServer(), identity.getUUID());
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE);
            closeDialogueSession(player, identity);
            player.displayClientMessage(Component.translatable("message.mcamobcompat.command.actor_unavailable",
                    identity.getName()), true);
            return false;
        }
        if (!CharacterBridge.routesToMca(actor)) {
            dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE);
            closeDialogueSession(player, identity);
            return false;
        }
        if (adapter == null || !adapter.decidesMcaActions()) {
            return true;
        }
        dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE);
        String reason = unavailable(adapter, actor, identity, player);
        if (reason == null) {
            SocialAccess access = adapter.socialAccess(actor, player);
            reason = access.allowed() ? null : access.reasonKey();
        }
        if (reason == null) {
            return true;
        }
        closeDialogueSession(player, identity);
        player.displayClientMessage(Component.translatable(reason, actor.getName()), true);
        return false;
    }

    private static void closeDialogueSession(ServerPlayer player, Villager identity) {
        Mob actor = GuardProxy.guardOf(identity);
        if (actor != null) {
            InteractionAttention.onCommandReleased(actor);
        }
        McaBinding.stopInteracting(identity);
        McaBinding.clearInteractingPlayer(identity);
        player.closeContainer();
    }

    /**
     * The dialogue-answers hook's return: MCA listed {@code valid} as the answers to {@code question} it offers
     * {@code player} for {@code villager}. For the person of a character whose adapter decides MCA actions, the
     * answers MCA ships but its constraints do not admit for that role are added where the adapter admits them
     * ({@link NativeCharacterAdapter#admittedDialogueAnswers}), in MCA's own order.
     *
     * <p>The answers are rewritten <em>into MCA's own list</em>, never into a new one. MCA sends that list to
     * the client inside a Java-serialized packet, and MCA 7.7.2 accepts only the collection class it builds
     * itself there ({@code PacketFilter}: a {@code LinkedList} for {@code InteractionDialogueResponse}); any
     * other list disconnects the player. If MCA's list cannot be changed, nothing is admitted. Returns
     * whether the list was changed -- never for an ordinary villager, nor when nothing is admitted.
     */
    public static boolean dialogueAnswers(Object question, ServerPlayer player, Villager villager,
                                          List<String> valid) {
        if (player == null || villager == null || valid == null) {
            return false;
        }
        boolean gateIntimate = SurrenderDialogue.gatesIntimateTopics(villager, player);
        if (!GuardProxy.isProxy(villager)) {
            return false;
        }
        Mob actor = GuardProxy.guardOf(villager);
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.claimant(actor);
        if (adapter == dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter.INSTANCE && actor != null) {
            var cls = dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter.classify(actor);
            var cfg = dev.otectus.mcamobcompat.integration.ModIntegrations.tensura().snapshotConfig();
            if (!dev.otectus.mcamobcompat.integration.tensura.TensuraPolicy.allowsRomance(cls, cfg)) {
                gateIntimate = true;
            } else if (!dev.otectus.mcamobcompat.integration.tensura.TensuraPolicy.allowsParenting(cls, cfg)) {
                try {
                    valid.removeIf(a -> "procreate".equals(a) || "procreate_engaged".equals(a) || "adopt".equals(a));
                } catch (RuntimeException ignored) {
                }
            }
        }
        String name = McaBinding.questionName(question).orElse(null);
        Set<String> admitted = adapter != null && adapter.decidesMcaActions()
                && unavailable(adapter, actor, villager, player) == null && name != null
                ? adapter.admittedDialogueAnswers(actor, player, name)
                : Set.of();
        if (admitted.isEmpty()) {
            if (!gateIntimate) {
                return false;
            }
            boolean stripped = false;
            try {
                stripped = valid.removeIf(SURRENDER_GATED_ANSWERS::contains);
            } catch (RuntimeException ignored) {
                return false;
            }
            if (stripped) {
                dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE_ANSWERS);
            }
            return stripped;
        }
        List<String> offered = new ArrayList<>(valid.size() + admitted.size());
        boolean added = false;
        boolean removed = false;
        for (String answer : McaBinding.answerNames(question)) {
            if (offered.contains(answer)) {
                continue;
            }
            if (gateIntimate && SURRENDER_GATED_ANSWERS.contains(answer)) {
                if (valid.contains(answer)) {
                    removed = true;
                }
                continue;
            }
            if (valid.contains(answer)) {
                offered.add(answer);
            } else if (admitted.contains(answer)) {
                offered.add(answer);
                added = true;
            }
        }
        if (!added && !removed) {
            return false;
        }
        for (String answer : valid) {
            if ((!gateIntimate || !SURRENDER_GATED_ANSWERS.contains(answer)) && !offered.contains(answer)) {
                offered.add(answer);
            }
        }
        List<String> original = new ArrayList<>(valid);
        try {
            valid.clear();
            valid.addAll(offered);
        } catch (RuntimeException fixedList) {
            // An unmodifiable list throws before it changes; anything else gets MCA's own answers back.
            if (!valid.equals(original)) {
                try {
                    valid.clear();
                    valid.addAll(original);
                } catch (RuntimeException ignored) {
                    // Nothing left to restore with.
                }
            }
            return false;
        }
        dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE_ANSWERS);
        return true;
    }

    /**
     * The trader-standing hook's return: MCA's {@code Constraint#allMatching} found {@code constraints} for
     * {@code villager} and {@code player}. The person of an actor that keeps a shop of its own -- a Wandering
     * Trader's offers, a Workers merchant's stall, a noble's hiring ({@link NativeCharacterAdapter#tradesNatively})
     * -- stands as one of MCA's traders, so MCA's screen shows its Trade button; MCA's {@code trade} command is then
     * that shop ({@code CharacterCommandRouter}, {@link #onCommand}). Changed in MCA's own set, never replaced.
     * Nothing changes for any other villager, for a sender this person's actions are unavailable to, or while
     * the actor keeps no shop. Returns whether the set was changed.
     */
    public static boolean traderConstraint(Object villager, ServerPlayer player, Set<?> constraints) {
        if (!(villager instanceof Villager identity) || player == null || constraints == null
                || identity.level().isClientSide || !GuardProxy.isProxy(identity)) {
            return false;
        }
        Mob actor = GuardProxy.guardOf(identity);
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.bridging(actor);
        if (adapter == null || !adapter.tradesNatively(actor, player) || unavailable(adapter, actor, identity, player) != null) {
            return false;
        }
        if (!McaBinding.admitTrader(constraints)) {
            return false;
        }
        dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_TRADER_CONSTRAINT);
        return true;
    }

    /**
     * Brackets {@code Dialogues#selectAnswer}: handles deterministic standalone surrender/redemption root
     * greetings, blocks intimate dialogue selections for a calmly surrendered stranger, and lets MCA 7.8+
     * {@code Answer#isValidForConstraint} accept admitted role-specific answers. Returning {@code true}
     * cancels MCA's normal {@code selectAnswer} dispatch.
     */
    public static boolean beginDialogueSelection(Villager villager, ServerPlayer player, String question, String answer) {
        ADMITTED_SELECTION.remove();
        if (player == null || villager == null || question == null) {
            return false;
        }
        if (SurrenderDialogue.interceptRootIfNeeded(villager, player, question)) {
            return true;
        }
        if (answer != null && SurrenderDialogue.gatesIntimateTopics(villager, player)
                && SURRENDER_GATED_ANSWERS.contains(answer)) {
            Mob actor = GuardProxy.isProxy(villager) ? GuardProxy.guardOf(villager) : null;
            player.displayClientMessage(Component.translatable("message.mcamobcompat.surrender.too_soon",
                    actor != null ? actor.getName() : villager.getName()), true);
            return true;
        }
        if (answer == null || !GuardProxy.isProxy(villager)) {
            return false;
        }
        Mob actor = GuardProxy.guardOf(villager);
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.claimant(actor);
        if (adapter == dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter.INSTANCE && actor != null) {
            var cls = dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter.classify(actor);
            var cfg = dev.otectus.mcamobcompat.integration.ModIntegrations.tensura().snapshotConfig();
            if (("procreate".equals(answer) || "procreate_engaged".equals(answer) || "adopt".equals(answer))
                    && !dev.otectus.mcamobcompat.integration.tensura.TensuraPolicy.allowsParenting(cls, cfg)) {
                player.displayClientMessage(Component.translatable("message.mcamobcompat.tensura.parenting_disabled",
                        actor.getName()), true);
                return true;
            }
            if (SURRENDER_GATED_ANSWERS.contains(answer)
                    && !dev.otectus.mcamobcompat.integration.tensura.TensuraPolicy.allowsRomance(cls, cfg)) {
                player.displayClientMessage(Component.translatable("message.mcamobcompat.tensura.romance_unavailable",
                        actor.getName()), true);
                return true;
            }
        }
        if (adapter == null || !adapter.decidesMcaActions() || unavailable(adapter, actor, villager, player) != null) {
            return false;
        }
        if (adapter.admittedDialogueAnswers(actor, player, question).contains(answer)) {
            ADMITTED_SELECTION.set(answer);
        }
        return false;
    }

    /** Blocks intimate MCA commands while a stranger remains calmly surrendered under truce. */
    public static boolean blockGatedCommand(Mob actor, Villager identity, ServerPlayer player, String command) {
        if (identity == null || player == null || command == null) {
            return false;
        }
        String verb = command.trim().toLowerCase(java.util.Locale.ROOT);
        if (!SURRENDER_GATED_COMMANDS.contains(verb) || !SurrenderDialogue.gatesIntimateTopics(identity, player)) {
            return false;
        }
        player.displayClientMessage(Component.translatable("message.mcamobcompat.surrender.too_soon",
                actor != null ? actor.getName() : identity.getName()), true);
        return true;
    }

    /** Clears any active admitted-answer selection when {@code Dialogues#selectAnswer} ends or lists new answers. */
    public static void endDialogueSelection() {
        ADMITTED_SELECTION.remove();
    }

    /**
     * One-shot check inside {@code Answer#isValidForConstraint}: true when {@code answer} is the answer
     * currently admitted by {@link #beginDialogueSelection}, consuming it immediately so follow-up checks
     * are unaffected.
     */
    public static boolean admitSelectedAnswer(Object answer) {
        String admitted = ADMITTED_SELECTION.get();
        if (admitted == null) {
            return false;
        }
        ADMITTED_SELECTION.remove();
        return admitted.equals(McaBinding.answerName(answer).orElse(null));
    }

    /**
     * Why no MCA request for this person can be carried out for this player at all right now, or null. Every
     * request is checked afresh: an open screen is not continuing authority.
     */
    static String unavailable(NativeCharacterAdapter adapter, Mob actor, Villager identity, ServerPlayer player) {
        if (actor == null || !actor.isAlive() || actor.isRemoved() || player == null || !player.isAlive()) {
            return "message.mcamobcompat.command.actor_unavailable";
        }
        if (NativeCharacterAdapters.bridging(actor) != adapter) {
            return "message.mcamobcompat.character.suspended";
        }
        MinecraftServer server = actor.getServer();
        GuardIdentityData data = server == null ? null : GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data == null ? null : data.find(actor.getUUID());
        if (entry == null || !identity.getUUID().equals(entry.proxyUuid()) || entry.openTransition() != null
                || data.blocksPairing(actor.getUUID()) || stampedGeneration(identity) > entry.generation()) {
            return "message.mcamobcompat.command.actor_unavailable";
        }
        if (actor.level() != player.level() || player.distanceToSqr(actor) > RANGE_SQR) {
            return "message.mcamobcompat.character.too_far";
        }
        return null;
    }

    private static int stampedGeneration(Villager identity) {
        return identity.getPersistentData().getInt(CharacterTransitions.KEY_GENERATION);
    }

    /**
     * Closes MCA's session with this person when the world has overtaken it. Run from the pair's heartbeat;
     * cheap when nobody is talking. Answers whether it closed one.
     */
    public static boolean closeOvertakenSession(Mob actor, Villager identity, NativeCharacterAdapter owner) {
        Optional<Player> talking = McaBinding.interactingPlayer(identity);
        if (talking.isEmpty() || !(talking.get() instanceof ServerPlayer player) || owner == null) {
            return false;
        }
        if (actor instanceof Merchant merchant && merchant.getTradingPlayer() == player) {
            // The same player transitioned into this actor's native trading screen; clear MCA's lingering
            // interactingPlayer reference quietly so their active trade menu stays open.
            McaBinding.clearInteractingPlayer(identity);
            return false;
        }
        String reason = unavailable(owner, actor, identity, player);
        if (reason == null) {
            SocialAccess access = owner.socialAccess(actor, player);
            reason = access.allowed() ? null : access.reasonKey();
        }
        if (reason == null) {
            return false;
        }
        closeDialogueSession(player, identity);
        player.displayClientMessage(Component.translatable(reason, actor.getName()), true);
        McaMobCompat.debug("Closed {}'s MCA session with {}: {}", player.getName().getString(), identity.getUUID(), reason);
        return true;
    }

    /** Tells the player how a settlement they asked for went. */
    public static void tellSettlement(ServerPlayer player, Mob actor, CharacterSettlement.Outcome outcome) {
        if (outcome.done()) {
            player.displayClientMessage(Component.translatable(outcome.messageKey(), actor.getName()), false);
            if (outcome.llamas() > 0) {
                String companionKey = WanderingTraderAdapter.isVineryWinemaker(actor)
                        ? "message.mcamobcompat.settle.mules"
                        : "message.mcamobcompat.settle.llamas";
                player.displayClientMessage(Component.translatable(companionKey, outcome.llamas()), false);
            }
        } else {
            player.displayClientMessage(Component.translatable(outcome.messageKey(), actor.getName()), false);
        }
    }

    /** The adapter deciding MCA actions for the person with this UUID, from its record; null for none. */
    public static NativeCharacterAdapter adapterOfIdentity(MinecraftServer server, UUID identity) {
        if (server == null || identity == null) {
            return null;
        }
        GuardIdentityData.Entry entry = GuardIdentityStore.get(server).findByProxy(identity);
        return entry == null ? null : NativeCharacterAdapters.byId(entry.adapter()).orElse(null);
    }
}
