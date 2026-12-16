package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.bridge.ActorSoundRouting;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Upgrades bridged actors' vocal {@link Entity#playSound(SoundEvent, float, float)} emissions
 * (e.g. nonlethal fall hurt cries and ambient vocals) from position-only sound packets to exact
 * entity-bound routing, avoiding vertical fall-tick lag and adjacent-mob cross-talk.
 */
@Mixin(value = Entity.class, remap = false)
public abstract class EntitySoundHook {

    @Inject(method = {
            "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V",
            "m_5496_(Lnet/minecraft/sounds/SoundEvent;FF)V"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$entityPlaySound(SoundEvent sound, float volume, float pitch, CallbackInfo callback) {
        if (ActorSoundRouting.routeEntitySound((Entity) (Object) this, sound, volume, pitch)) {
            Hooks.called(Hooks.ENTITY_SOUND);
            callback.cancel();
        }
    }
}
