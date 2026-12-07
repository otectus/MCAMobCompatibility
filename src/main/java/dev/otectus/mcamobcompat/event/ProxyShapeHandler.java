package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterTransport;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;

/**
 * Gives every proxy a narrow collision box nested inside its guard's.
 *
 * <p>A guard and its proxy stand on the same spot, and a projectile, a player's pick and a melee
 * swing each select the <em>nearest</em> entity along their ray. With two boxes of the same size
 * that choice is arbitrary, and a projectile that selects the proxy is skipped past both: the
 * arrow flies through the guard as though nothing were there. A proxy box strictly inside the
 * guard's makes the guard the nearest hit on every ray that crosses it, so vanilla's own hit code
 * -- piercing, potion effects, trident loyalty, knockback, attribution -- lands on the entity that
 * actually fights, with no rerouting at all.
 *
 * <p>When the actor is being carried by a player (no actor entity stands around the proxy), the
 * proxy's box shrinks to {@link #CARRIED_PROXY_SIZE} alongside its carrier offset, so no stray ray
 * or close-range pick can intercept the hidden identity.
 *
 * <p>{@link EntityEvent.Size} is the only mixin-free way to change an entity's box that survives
 * every {@code setPos}. It fires on both sides; the client knows a proxy from the explicit pairing
 * packet, which triggers a refresh on arrival. Eye height is left alone, so MCA's look-at and
 * reach logic are unaffected, and entity searches that inflate an area around a player still find
 * the proxy.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class ProxyShapeHandler {

    /** Box width and height of a hidden proxy whose actor is currently being carried via Carry On. */
    public static final float CARRIED_PROXY_SIZE = 0.01F;

    private ProxyShapeHandler() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onSize(EntityEvent.Size event) {
        // The registry-id check first: this fires for every entity whose pose changes.
        Entity entity = event.getEntity();
        if (!McaEntities.isMcaVillager(entity) || !GuardProxy.isProxy(entity)) {
            return;
        }
        var actor = GuardProxy.nearbyGuardOf(entity);
        boolean actorless = entity.level().isClientSide
                ? (ProxyPairs.isClientCarriedProxy(entity) || actor == null)
                : CharacterTransport.isCarriedProxy(entity);
        event.setNewSize(actorless ? carriedDimensions(event.getNewSize())
                : proxyDimensions(actor, event.getNewSize()));
    }

    /**
     * The collision shape a proxy gets instead of the one MCA gives it: no wider than
     * {@link GuardProxy#PROXY_WIDTH} and strictly inside its paired actor's bounding box so narrower or
     * aquatic actors remain the outer target for every raycast and attack.
     * The eye height is carried over, since on this version it is part of the dimensions.
     */
    public static EntityDimensions proxyDimensions(Entity actor, EntityDimensions original) {
        if (actor == null) {
            return proxyDimensions(original);
        }
        float width = Math.min(GuardProxy.PROXY_WIDTH, Math.max(0.05F, actor.getBbWidth() * 0.5F));
        float height = Math.min(original.height() * 0.9F, Math.max(0.2F, actor.getBbHeight() * 0.8F));
        return EntityDimensions.scalable(width, height).withEyeHeight(original.eyeHeight());
    }

    /**
     * The collision shape a proxy gets instead of the one MCA gives it: no wider than
     * {@link GuardProxy#PROXY_WIDTH} and a little shorter, so it sits wholly inside the guard's box.
     * The eye height is carried over, since on this version it is part of the dimensions.
     */
    public static EntityDimensions proxyDimensions(EntityDimensions original) {
        return EntityDimensions.scalable(Math.min(GuardProxy.PROXY_WIDTH, original.width()), original.height() * 0.9F)
                .withEyeHeight(original.eyeHeight());
    }

    /** The minimal collision shape a proxy takes while its actor is being carried. */
    public static EntityDimensions carriedDimensions(EntityDimensions original) {
        return EntityDimensions.fixed(CARRIED_PROXY_SIZE, CARRIED_PROXY_SIZE).withEyeHeight(original.eyeHeight());
    }
}
