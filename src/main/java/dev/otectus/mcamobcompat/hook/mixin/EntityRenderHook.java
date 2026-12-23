package dev.otectus.mcamobcompat.hook.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcamobcompat.client.CharacterRenderHandler;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-only hook on vanilla {@link EntityRenderDispatcher#render} for bridged humanoid
 * characters whose {@code EntityRenderer} does not extend {@code LivingEntityRenderer}
 * (such as GeckoLib's {@code GeoEntityRenderer} used by Iron's Spells 'n Spellbooks casters)
 * and therefore never posts {@code RenderLivingEvent.Pre}.
 */
@Mixin(value = EntityRenderDispatcher.class, remap = false)
public abstract class EntityRenderHook {

    @Inject(method = {
            "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "m_114384_(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$renderNonLivingMob(Entity entity, double x, double y, double z,
                                                 float yaw, float partialTick,
                                                 PoseStack poseStack, MultiBufferSource bufferSource,
                                                 int packedLight, CallbackInfo callback) {
        if (entity instanceof Mob actor && CharacterRenderHandler.onRenderNonLivingMob(
                (EntityRenderDispatcher) (Object) this, actor, x, y, z, yaw, partialTick,
                poseStack, bufferSource, packedLight)) {
            Hooks.called(Hooks.ENTITY_RENDER);
            callback.cancel();
        }
    }

    @Inject(method = {
            "render(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            "m_114384_(Lnet/minecraft/world/entity/Entity;DDDFFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"
    }, at = @At("RETURN"), remap = false, require = 0)
    private void mcamobcompat$postRenderNonLivingMob(Entity entity, double x, double y, double z,
                                                     float yaw, float partialTick,
                                                     PoseStack poseStack, MultiBufferSource bufferSource,
                                                     int packedLight, CallbackInfo callback) {
        if (entity instanceof Mob actor) {
            CharacterRenderHandler.onPostRenderNonLivingMob(
                    (EntityRenderDispatcher) (Object) this, actor, x, y, z, partialTick,
                    poseStack, bufferSource, packedLight);
        }
    }
}
