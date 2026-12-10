package dev.otectus.mcamobcompat.integration.kobolds;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * Preserves MCA identity continuity across 1.20.1 Kobold -> Kobold Warrior native promotion.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class KoboldsEventHandler {

    private static final ResourceLocation KOBOLD_ID = McaMobCompat.location(ModIds.KOBOLDS, "kobold");
    private static final ResourceLocation WARRIOR_ID = McaMobCompat.location(ModIds.KOBOLDS, "kobold_warrior");

    private KoboldsEventHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onWarriorConversionSpawn(EntityJoinLevelEvent event) {
        if (event.loadedFromDisk() || !ModIntegrations.kobolds().isActive()
                || !(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Mob joined)) {
            return;
        }
        ResourceLocation joinedId = EntityType.getKey(joined.getType());
        if (!WARRIOR_ID.equals(joinedId) || !(joined.getMainHandItem().getItem() instanceof AxeItem)
                || !joined.getOffhandItem().is(Items.SHIELD)) {
            return;
        }
        List<Mob> candidates = level.getEntitiesOfClass(Mob.class, joined.getBoundingBox().inflate(1.5D), mob ->
                mob != joined && !mob.isRemoved()
                        && KOBOLD_ID.equals(EntityType.getKey(mob.getType()))
                        && KoboldsAdapter.INSTANCE.bridges(mob)
                        && mob.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                        && GuardIdentityStore.hasRecord(level.getServer(), mob.getUUID())
                        && mob.getOffhandItem().is(Items.SHIELD)
                        && mob.getMainHandItem().getItem() instanceof AxeItem);
        if (candidates.size() == 1) {
            CharacterTransitions.onNativeReplacement(candidates.get(0), null, joined.getType());
        }
    }
}
