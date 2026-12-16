package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.client.OtherButton;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * The Other-button hook (client only): MCA's {@code MCAScreens#getScreen}, read on its way out, so the main page of a
 * bridged person whose actor has native controls -- Guard Villagers' inventory, Recruits' and Workers' orders, a
 * shop -- shows an Other button that opens them.
 *
 * <p><b>Why a hook at all.</b> MCA builds its screen's buttons from its {@code api/gui} layouts, keyed by path alone,
 * so a resource pack can only replace MCA's own {@code main} layout, never add to it, and it builds them inside
 * {@code setLayout}, with no event between the layout and the widgets. The layout MCA returns is read on return and,
 * only for such a person, returned with one more of MCA's own buttons (see {@code client.OtherButton}). MCA sends it
 * to the server as its own command, which the command hook turns into the actor's native controls.
 *
 * <p>Three targets, as for the other MCA hooks: one exists in any MCA jar and {@code hook.HookPlugin} skips the
 * others. {@code require = 0}: where it does not land, MCA's screen has no Other button, {@code /mcamobcompat
 * characters adapters} says so, and {@code /mcamobcompat character controls} still opens the controls. This class
 * holds MCA's dotted package names and is the exact allowlist entry for them; it names no MCA type.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.client.gui.MCAScreens",
        "forge.net.conczin.mca.client.gui.MCAScreens",
        "net.conczin.mca.client.gui.MCAScreens"
}, remap = false)
public abstract class McaScreenButtonHook {

    @Inject(method = "getScreen(Ljava/lang/String;)Ljava/util/Optional;", at = @At("RETURN"), cancellable = true,
            remap = false, require = 0)
    private void mcamobcompat$otherButton(String key, CallbackInfoReturnable<Optional<?>> callback) {
        Optional<?> extended = OtherButton.extend(key, callback.getReturnValue());
        if (extended != null) {
            callback.setReturnValue(extended);
        }
    }
}
