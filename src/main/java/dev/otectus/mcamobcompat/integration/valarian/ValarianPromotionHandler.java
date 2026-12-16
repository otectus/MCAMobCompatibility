package dev.otectus.mcamobcompat.integration.valarian;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.EnlistContext;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks Valarian Conquest citizen-to-fighter promotions across Valarian's 1-tick async discard so
 * the promoted soldier or archer inherits the citizen's exact MCA identity instead of spawning a duplicate.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class ValarianPromotionHandler {

    private record PendingPromotion(UUID targetUuid, ServerLevel level, long joinedTick) {
    }

    private static final Map<UUID, PendingPromotion> PENDING = new ConcurrentHashMap<>();
    private static final double PROMOTION_SEARCH_RADIUS_SQR = 36.0D;
    private static final long MAX_PENDING_AGE_TICKS = 5L;

    private ValarianPromotionHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!ModIntegrations.valarianConquest().mcaCharacters()
                || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Mob fighter)
                || event.loadedFromDisk()) {
            return;
        }
        ResourceLocation id = EntityType.getKey(fighter.getType());
        if (id == null || !ModIds.VALARIAN_CONQUEST.equals(id.getNamespace())
                || (!ValarianConquestAdapter.SOLDIER.equals(id.getPath())
                && !ValarianConquestAdapter.ARCHER.equals(id.getPath()))) {
            return;
        }
        String selectedRaw = ValarianConquestReflection.worldSelectedUuid(level);
        if (selectedRaw == null || selectedRaw.isBlank()) {
            return;
        }
        UUID citizenUuid;
        try {
            citizenUuid = UUID.fromString(selectedRaw);
        } catch (IllegalArgumentException ignored) {
            return;
        }
        Entity entity = level.getEntity(citizenUuid);
        if (!(entity instanceof Mob source) || !source.isAlive() || source == fighter) {
            return;
        }
        ResourceLocation sourceId = EntityType.getKey(source.getType());
        if (sourceId == null || !ModIds.VALARIAN_CONQUEST.equals(sourceId.getNamespace())
                || !ValarianConquestAdapter.MALE_CITIZEN.equals(sourceId.getPath())) {
            return;
        }
        if (source.distanceToSqr(fighter) > PROMOTION_SEARCH_RADIUS_SQR) {
            return;
        }
        fighter.getPersistentData().putBoolean(EnlistContext.KEY_ENLISTING, true);
        PENDING.put(citizenUuid, new PendingPromotion(fighter.getUUID(), level, level.getGameTime()));
    }

    /** Transfers the citizen's MCA person onto its promoted fighter when the citizen discards. */
    public static boolean onActorDiscarded(Mob actor) {
        if (actor == null || PENDING.isEmpty()) {
            return false;
        }
        PendingPromotion pending = PENDING.remove(actor.getUUID());
        if (pending == null) {
            return false;
        }
        Entity targetEntity = pending.level().getEntity(pending.targetUuid());
        if (!(targetEntity instanceof Mob target) || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        target.getPersistentData().remove(EnlistContext.KEY_ENLISTING);
        return CharacterTransitions.commitNativePromotion(actor, target);
    }

    /** Clears expired promotion brackets if the citizen never discarded within 5 ticks. */
    public static void onServerTickEnd(MinecraftServer server) {
        if (server == null || PENDING.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, PendingPromotion>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            PendingPromotion pending = it.next().getValue();
            if (pending.level().getGameTime() - pending.joinedTick() > MAX_PENDING_AGE_TICKS) {
                Entity targetEntity = pending.level().getEntity(pending.targetUuid());
                if (targetEntity != null) {
                    targetEntity.getPersistentData().remove(EnlistContext.KEY_ENLISTING);
                }
                it.remove();
            }
        }
    }

    public static void clear() {
        PENDING.clear();
    }
}
