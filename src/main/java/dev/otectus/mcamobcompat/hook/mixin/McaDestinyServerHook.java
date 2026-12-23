package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Server-side MCA Destiny lifecycle hook (NeoForge 1.21.1): observes {@code ServerInteractionManager.launchDestiny}
 * to defer when Tensura first-join race selection is active and to push our server-authoritative settlement offer,
 * and intercepts {@code DestinyMessage.handle(Player)} so managed or protected settlements always flow
 * through Mob Compat's single ownership, citizenship, and safe-landing pipeline.
 *
 * <p>Holds MCA's dotted package names and is the exact allowlist entry for them; names no MCA type.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.server.ServerInteractionManager",
        "forge.net.conczin.mca.server.ServerInteractionManager",
        "net.conczin.mca.server.ServerInteractionManager",
        "forge.net.mca.network.c2s.DestinyMessage",
        "forge.net.conczin.mca.network.c2s.DestinyMessage",
        "net.conczin.mca.network.c2s.DestinyMessage"
}, remap = false)
public abstract class McaDestinyServerHook {

    @Inject(method = "launchDestiny(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private static void mcamobcompat$destinyLaunchHead(ServerPlayer player, CallbackInfo callback) {
        Hooks.called(Hooks.MCA_DESTINY_SERVER);
        if (SettlementStartCoordinator.shouldDeferLaunchForTensura(player)) {
            callback.cancel();
        }
    }

    @Inject(method = "launchDestiny(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("TAIL"),
            remap = false, require = 0)
    private static void mcamobcompat$destinyLaunchTail(ServerPlayer player, CallbackInfo callback) {
        SettlementStartCoordinator.onDestinyLaunched(player);
    }

    @Inject(method = "handle(Lnet/minecraft/world/entity/player/Player;)V", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private void mcamobcompat$destinyMessage(Player player, CallbackInfo callback) {
        Hooks.called(Hooks.MCA_DESTINY_SERVER);
        if (player instanceof ServerPlayer serverPlayer
                && SettlementStartCoordinator.interceptNativeDestinyMessage(serverPlayer, this)) {
            callback.cancel();
        }
    }
}
