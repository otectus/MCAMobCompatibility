package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Excludes hidden MCA identity proxies from Create Aeronautics: AMBUSH's invasion resident scans
 * ({@code AmbushInvasionState.resident(LivingEntity)}), so bridged guards, soldiers, or visitors
 * never count twice toward defended village population, supplies, or casualties.
 *
 * <p>Holds AMBUSH's dotted package name and is the exact allowlist entry for it; names no AMBUSH type.
 */
@Pseudo
@Mixin(targets = "com.tiyunsol.ambush.AmbushInvasionState", remap = false)
public abstract class AmbushInvasionHook {

    @Inject(method = "resident(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"),
            cancellable = true, remap = false, require = 0)
    private static void mcamobcompat$ambushInvasionResident(LivingEntity entity,
                                                            CallbackInfoReturnable<Boolean> callback) {
        if (GuardProxy.isProxy(entity)) {
            Hooks.called(Hooks.AMBUSH_INVASION_FILTER);
            callback.setReturnValue(false);
        }
    }
}
