package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Optional server-side combat hook for MCA 7.7+ ({@code conczin.mca}) guards when Better Mob Combat
 * is installed without Better Mob Combat - Reimagined.
 *
 * <p>Better Mob Combat 1.3.0 targets MCA's legacy {@code forge.net.mca} / {@code fabric.net.mca} roots;
 * this hook bridges MCA 7.7+'s {@code ExtendedMeleeAttackTask} to {@link BetterMobCombatBridge} so
 * weapon attack reach and delayed upswing animations work identically on MCA 7.7+ villagers/guards.
 * When Better Mob Combat is absent (or Reimagined is loaded instead), every call passes straight through.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.conczin.mca.entity.ai.brain.tasks.ExtendedMeleeAttackTask",
        "net.conczin.mca.entity.ai.brain.tasks.ExtendedMeleeAttackTask"
}, remap = false)
public abstract class McaCombatTaskHook {

    @Inject(method = "withinRange(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)Z",
            at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$bmcWithinRange(LivingEntity attacker, LivingEntity target,
                                             CallbackInfoReturnable<Boolean> callback) {
        Boolean inRange = BetterMobCombatBridge.checkWithinRange(attacker, target);
        if (inRange != null) {
            Hooks.called(Hooks.MCA_COMBAT_TASK);
            callback.setReturnValue(inRange);
        }
    }

    @Inject(method = {
            "start(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;J)V",
            "m_6735_(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;J)V"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$bmcStart(ServerLevel level, Mob mob, long gameTime, CallbackInfo callback) {
        if (BetterMobCombatBridge.startAttack(this, level, mob)) {
            Hooks.called(Hooks.MCA_COMBAT_TASK);
            callback.cancel();
        }
    }
}
