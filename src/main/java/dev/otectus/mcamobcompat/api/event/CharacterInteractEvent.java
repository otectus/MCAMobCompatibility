package dev.otectus.mcamobcompat.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;

/**
 * Fired on the NeoForge bus when a player's plain right-click on any character's actor -- a Guard Villagers
 * guard, a Villager Recruits recruit, a Villager Workers worker, a Pillager or a Wandering Trader -- is about
 * to open MCA's screen for its person, before anything opens.
 *
 * <p>This is how a sibling add-on puts its own screen in front of a character: a conversation, a quest offer,
 * a bounty board. Cancelling it cancels the underlying {@code PlayerInteractEvent} with
 * {@link #getCancellationResult()}, so neither MCA's screen nor the native one opens. {@link #getAdapter()}
 * says which mod's character it is (the ids {@code dev.otectus.mcamobcompat.api.CharacterInfo} lists).
 *
 * <p>A guard's click is posted as {@link GuardInteractEvent}, which extends this event: a listener for this
 * event sees every character, a listener for {@code GuardInteractEvent} sees guards only, as it always has.
 *
 * <p>Fired on <b>both</b> logical sides, once per click; a listener that only wants the server must check
 * {@code getActor().level().isClientSide} itself. Cancelling on the server alone leaves the client swinging.
 */
public class CharacterInteractEvent extends Event implements ICancellableEvent {

    private final Player player;
    private final Mob actor;
    private final InteractionHand hand;
    private final ResourceLocation adapter;

    private InteractionResult cancellationResult = InteractionResult.SUCCESS;

    public CharacterInteractEvent(Player player, Mob actor, InteractionHand hand, ResourceLocation adapter) {
        this.player = player;
        this.actor = actor;
        this.hand = hand;
        this.adapter = adapter;
    }

    /** The player who clicked. */
    public Player getPlayer() {
        return player;
    }

    /** The character's actor that was clicked: the native body, never its hidden person. */
    public Mob getActor() {
        return actor;
    }

    /** Which hand raised the click. */
    public InteractionHand getHand() {
        return hand;
    }

    /** The adapter whose character this is, such as {@code mcamobcompat:recruits}. */
    public ResourceLocation getAdapter() {
        return adapter;
    }

    /** The result the underlying interact event is cancelled with. Defaults to SUCCESS. */
    public InteractionResult getCancellationResult() {
        return cancellationResult;
    }

    /** Sets that result. Only meaningful together with {@code setCanceled(true)}. */
    public void setCancellationResult(InteractionResult cancellationResult) {
        this.cancellationResult = cancellationResult;
    }
}
