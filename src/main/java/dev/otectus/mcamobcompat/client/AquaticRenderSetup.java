package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Attaches {@link AquaticRenderLayer} onto MCA's villager renderers when MCA Reborn is installed.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class AquaticRenderSetup {

    private AquaticRenderSetup() {
    }

    @SubscribeEvent
    public static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        attach(event, McaEntities.MALE_VILLAGER);
        attach(event, McaEntities.FEMALE_VILLAGER);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void attach(EntityRenderersEvent.AddLayers event, ResourceLocation typeId) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(typeId).orElse(null);
        if (type == null) {
            return;
        }
        try {
            var renderer = event.getRenderer((EntityType<? extends LivingEntity>) type);
            if (renderer != null) {
                renderer.addLayer(new AquaticRenderLayer(renderer));
                renderer.addLayer(new SpeciesRenderLayer(renderer));
            }
        } catch (Throwable failure) {
            McaMobCompat.debug("Could not attach aquatic render layer to {}: {}", typeId, failure.toString());
        }
    }
}
