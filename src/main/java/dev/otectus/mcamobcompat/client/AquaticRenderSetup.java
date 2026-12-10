package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/**
 * Attaches {@link AquaticRenderLayer} onto MCA's villager renderers when MCA Reborn is installed.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT)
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
            var renderer = event.getRenderer(type);
            if (renderer instanceof LivingEntityRenderer living) {
                living.addLayer(new AquaticRenderLayer(living));
                living.addLayer(new SpeciesRenderLayer(living));
            }
        } catch (Throwable failure) {
            McaMobCompat.debug("Could not attach aquatic render layer to {}: {}", typeId, failure.toString());
        }
    }
}
