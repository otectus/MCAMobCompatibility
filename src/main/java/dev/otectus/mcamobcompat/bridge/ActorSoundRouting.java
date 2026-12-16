package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.client.CharacterVoices;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * Upgrades bridged actors' server-side vocal {@link Entity#playSound(SoundEvent, float, float)}
 * calls (e.g. nonlethal fall hurt cries and ambient vocals) from position-only sound packets to
 * exact entity-bound broadcasts so vertical fall/movement lag never breaks actor attribution.
 *
 * <p>Client-side {@code Entity#playSound} invocations are intentionally left untouched so vanilla's
 * no-op client hurt/death damage-event path never double-plays alongside the server broadcast.
 */
public final class ActorSoundRouting {

    private static final ThreadLocal<Boolean> SERVER_ROUTING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private ActorSoundRouting() {
    }

    /**
     * Upgrades a server-side vocal sound played via {@link Entity#playSound(SoundEvent, float, float)}
     * when the entity is a bridged actor, returning {@code true} if the original position-only call
     * should be cancelled. Client-side calls, fall impact thuds, and non-vocal effects pass through.
     */
    public static boolean routeEntitySound(Entity entity, SoundEvent sound, float volume, float pitch) {
        if (sound == null || !(entity instanceof Mob actor) || actor.level().isClientSide() || actor.isSilent()) {
            return false;
        }
        ResourceLocation soundId = BuiltInRegistries.SOUND_EVENT.getKey(sound);
        if (!CharacterVoices.isRoutableVocalSound(soundId)) {
            return false;
        }
        if (SERVER_ROUTING.get() || GuardProxy.proxyOf(actor) == null) {
            return false;
        }
        SERVER_ROUTING.set(Boolean.TRUE);
        try {
            actor.level().playSound(null, actor, sound, actor.getSoundSource(), volume, pitch);
        } finally {
            SERVER_ROUTING.set(Boolean.FALSE);
        }
        return true;
    }
}
