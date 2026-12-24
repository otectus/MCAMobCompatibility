package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.character.InteractionAttention;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The command hook: MCA's own villager command handler, entered once at its head, so MCA's Follow, Stay
 * and Move reach a bridged character's actor with the player who actually sent them.
 *
 * <p><b>Why a hook at all.</b> MCA records an order as a movement state on the villager, with nobody
 * recorded for Stay and Move, and posts no event. Reading that state afterwards cannot say who gave an
 * order, nor tell a new click from an old state, so two players with the same screen open could act
 * under each other's name. MCA's network message calls this handler with the server player who sent it:
 * the one authenticated sender there is.
 *
 * <p>Every other command, and every command to an ordinary villager, passes straight through:
 * {@code onMcaCommand} answers null, and MCA runs as it always does. For a bridged character's movement
 * command, the native order is tried first; MCA's own handler then runs only if the native mod accepted
 * it, so MCA's screen never shows an order nobody carries out.
 *
 * <p>Three targets, as for the editor hook: one exists in any MCA jar and {@code hook.HookPlugin} skips
 * the others. {@code remap = false} -- these are MCA's own names; {@code require = 0} -- a reshaped MCA
 * gets no injection, which {@code HookPlugin} counts, and the orders then fall back to the heartbeat with
 * only what MCA itself attributes (see {@code CharacterCommandRouter}). This class holds MCA's dotted
 * package names and is the exact allowlist entry for them; it names no MCA type.
 * <p>Priority {@code 1200} (security-gate band) ensures this mixin applies after lower-priority
 * presentation/routing add-ons (e.g. {@code 950}) and therefore executes first at {@code @At("HEAD")}
 * before sibling command/gift interceptors can run.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.interaction.VillagerCommandHandler",
        "forge.net.conczin.mca.entity.interaction.VillagerCommandHandler",
        "net.conczin.mca.entity.interaction.VillagerCommandHandler",
        "forge.net.mca.network.c2s.InteractionCloseRequest",
        "forge.net.conczin.mca.network.c2s.InteractionCloseRequest",
        "net.conczin.mca.network.c2s.InteractionCloseRequest"
}, priority = 1200, remap = false)
public abstract class McaCommandHook {

    @Inject(method = "handle(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/String;)Z", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void mcamobcompat$command(ServerPlayer player, String command, CallbackInfoReturnable<Boolean> callback) {
        Boolean handled = CharacterCommandRouter.onMcaCommand(this, player, command);
        if (handled != null) {
            callback.setReturnValue(handled);
        }
    }

    @Inject(method = {
            "receive(Lnet/minecraft/server/level/ServerPlayer;)V",
            "handleServer(Lnet/minecraft/server/level/ServerPlayer;)V"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$interactionClose(ServerPlayer player, CallbackInfo callback) {
        if (InteractionAttention.shouldCancelNativeClose(this, player)) {
            callback.cancel();
        }
    }
}
