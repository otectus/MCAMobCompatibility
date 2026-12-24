package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.character.InteractionAttention;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Narrow optional server-AI hook on vanilla {@link Mob#serverAiStep()} ({@code m_6140_} on Forge
 * SRG) so actively held bridged actors stay stationary and smoothly face their interacting player
 * even when third-party mods use unflagged AI goals, Brain behaviors in {@code customServerAiStep},
 * or custom {@code MoveControl} subclasses.
 *
 * <p>Short-circuits immediately via an O(1) {@link InteractionAttention#hasActiveLocks()} check so
 * mobs with no active interaction pay effectively zero overhead.
 */
@Mixin(value = Mob.class, remap = false)
public abstract class MobAttentionHook {

    @Inject(method = "serverAiStep()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/control/MoveControl;tick()V"),
            remap = false, require = 0)
    private void mcamobcompat$mobAttentionBefore(CallbackInfo callback) {
        if (InteractionAttention.hasActiveLocks()) {
            InteractionAttention.beforeControls((Mob) (Object) this);
        }
    }

    @Inject(method = "m_6140_()V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/control/MoveControl;m_8126_()V"),
            remap = false, require = 0)
    private void mcamobcompat$mobAttentionBeforeSrg(CallbackInfo callback) {
        if (InteractionAttention.hasActiveLocks()) {
            InteractionAttention.beforeControls((Mob) (Object) this);
        }
    }

    @Inject(method = {
            "serverAiStep()V",
            "m_6140_()V"
    }, at = @At("TAIL"), remap = false, require = 0)
    private void mcamobcompat$mobAttentionAfter(CallbackInfo callback) {
        if (InteractionAttention.hasActiveLocks()) {
            InteractionAttention.afterControls((Mob) (Object) this);
        }
    }
}
