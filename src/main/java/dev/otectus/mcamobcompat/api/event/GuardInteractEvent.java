package dev.otectus.mcamobcompat.api.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.eventbus.api.Cancelable;

/**
 * Fired on the Forge bus when a player right-clicks a bridged guard, before the guard's own mod
 * sees the click.
 *
 * <p>This is how a sibling addon puts its own screen in front of a guard -- a conversation, a quest
 * offer, a bounty board -- without touching Guard Villagers. Cancelling it cancels the underlying
 * {@code PlayerInteractEvent.EntityInteract} with {@link #getCancellationResult()}, so the guard's
 * own GUI does not open.
 *
 * <p>Guards only, as since 0.2: a Villager Recruits recruit's or a Villager Workers worker's click is never
 * a guard's. Since 0.3.1 this event extends {@link CharacterInteractEvent}, which is posted for every
 * character's click, so a listener for that event sees guards too -- through this one.
 *
 * <p>Fired on <b>both</b> logical sides, once per hand. A listener that only wants the server must
 * check {@code getGuard().level().isClientSide} itself; one that only wants a single fire per click
 * should check {@link #getHand()}. Cancelling on the server alone leaves the client swinging.
 */
@Cancelable
public class GuardInteractEvent extends CharacterInteractEvent {

    public GuardInteractEvent(Player player, Mob guard, InteractionHand hand) {
        super(player, guard, hand, McaMobCompat.id("guardvillagers"));
    }

    /** The guard that was clicked. It has an identity; {@code MobCompatibilityAPI} will hand it over. */
    public Mob getGuard() {
        return getActor();
    }
}
