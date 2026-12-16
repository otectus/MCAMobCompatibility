package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.character.CharacterActions;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * The trader-standing hook: MCA's {@code Constraint#allMatching}, read once on its way out, so the person of an
 * actor that keeps a shop of its own stands as one of MCA's traders.
 *
 * <p><b>Why a hook at all.</b> MCA's screen shows its Trade button only for a villager meeting its {@code trader}
 * constraint: a trading profession, or offers of the villager's own. A Wandering Trader's person has neither -- it
 * carries no profession, and the trader's offers stay on the trader -- so MCA's screen had no Trade button, a
 * plain click on a trader opened that screen, and the trader no longer traded unless the player knew another way.
 * The constraints MCA tests are computed on the server ({@code GetInteractDataRequest}) and sent to the client
 * with no event between, and loosening the constraint itself would reach every MCA villager. So the set MCA built
 * is read on return, and only for such a person is anything changed: {@code TRADER} added and {@code NOT_TRADER}
 * removed, in MCA's own set (see {@code mca.McaBinding#admitTrader}). MCA's Trade then sends MCA's own
 * {@code trade} command, which the command hook turns into the actor's own merchant screen.
 *
 * <p>Three targets, as for the other MCA hooks: one exists in any MCA jar and {@code hook.HookPlugin} skips the
 * others. Selected by name: the descriptor names MCA's {@code VillagerLike}, under a different root in each, which
 * the handler takes as an {@code Object} ({@code @Coerce}). {@code require = 0}: where it does not land, MCA's
 * screen shows no Trade button for such a person, and {@code /mcamobcompat characters adapters} says so. This
 * class holds MCA's dotted package names and is the exact allowlist entry for them; it names no MCA type.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.interaction.Constraint",
        "forge.net.conczin.mca.entity.interaction.Constraint",
        "net.conczin.mca.entity.interaction.Constraint"
}, remap = false)
public abstract class McaTraderConstraintHook {

    @Inject(method = "allMatching", at = @At("RETURN"), remap = false, require = 0)
    private static void mcamobcompat$traderConstraint(@Coerce Object villager, ServerPlayer player,
                                                      CallbackInfoReturnable<Set<?>> callback) {
        CharacterActions.traderConstraint(villager, player, callback.getReturnValue());
    }
}
