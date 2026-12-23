package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.client.DestinyOfferClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-side MCA Destiny picker hook: intercepts {@code DestinyScreen#setPage(String)} when
 * entering the {@code "destiny"} location page so players see the merged, server-authoritative
 * settlement picker with mod badges and explicit faction citizenship confirmations.
 *
 * <p>Holds MCA's dotted package names and is the exact allowlist entry for them; names no MCA type.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.client.gui.DestinyScreen",
        "forge.net.conczin.mca.client.gui.DestinyScreen",
        "net.conczin.mca.client.gui.DestinyScreen"
}, remap = false)
public abstract class McaDestinyClientHook {

    @Inject(method = "setPage(Ljava/lang/String;)V", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$destinySetPage(String page, CallbackInfo callback) {
        if (DestinyOfferClient.onDestinySetPageHead(this, page)) {
            callback.cancel();
        }
    }
}
