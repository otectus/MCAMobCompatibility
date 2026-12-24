package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.client.DestinyOfferClient;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-side MCA Destiny integration hook: augments MCA's own {@code DestinyScreen} in place so
 * the default MCA Destiny menu keeps its native background, header, layout, pagination, and story
 * flow while seamlessly adding managed settlements, mod tooltips, in-menu citizenship confirmation,
 * and non-pausing cooperative search feedback.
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

    @Inject(method = {
            "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
            "m_88315_(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"
    }, at = @At("TAIL"), remap = false, require = 0)
    private void mcamobcompat$destinyRender(GuiGraphics graphics, int mouseX, int mouseY, float partialTick,
                                            CallbackInfo callback) {
        DestinyOfferClient.onDestinyRenderTail(this, graphics);
    }

    @Inject(method = "shouldDrawEntity()Z", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$destinyShouldDrawEntity(CallbackInfoReturnable<Boolean> callback) {
        if (DestinyOfferClient.shouldSuppressEntityDraw(this)) {
            callback.setReturnValue(false);
        }
    }

    @Inject(method = {
            "isPauseScreen()Z",
            "m_7043_()Z"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$destinyIsPauseScreen(CallbackInfoReturnable<Boolean> callback) {
        if (DestinyOfferClient.shouldDisablePause(this)) {
            callback.setReturnValue(false);
        }
    }
}
