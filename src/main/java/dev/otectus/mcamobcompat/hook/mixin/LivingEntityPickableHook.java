package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps hidden MCA identity proxies unpickable to raycasts, crosshair picking, vanilla projectiles,
 * and custom projectile queries (such as TaCZ's {@code EntityUtil.PROJECTILE_TARGETS}) without altering
 * ordinary MCA villagers or revealed identities.
 */
@Mixin(value = LivingEntity.class, remap = false)
public abstract class LivingEntityPickableHook {

    @Inject(method = {
            "isPickable()Z",
            "m_6087_()Z"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$livingProxyPickable(CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof Villager villager && GuardProxy.isHiddenProxy(villager)) {
            Hooks.called(Hooks.LIVING_PROXY_PICKABLE);
            callback.setReturnValue(false);
        }
    }
}
