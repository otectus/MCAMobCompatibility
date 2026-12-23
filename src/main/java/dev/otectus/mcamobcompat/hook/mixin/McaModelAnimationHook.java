package dev.otectus.mcamobcompat.hook.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcamobcompat.client.AnimationBridge;
import dev.otectus.mcamobcompat.hook.Hooks;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-only optional hook for MCA's villager models: {@code VillagerEntityBaseModelMCA} and
 * {@code VillagerEntityModelMCA} (MCA 7.6-7.8.0 across all three roots), plus
 * {@code VillagerPlayerModel} and {@code VillagerOverlayModel} (MCA 7.8.1+).
 *
 * <p>Registered strictly under {@code "client"} in {@code mcamobcompat.mixins.json} so dedicated
 * servers never load it. Re-applies bridged actor arm poses after MCA's {@code prepareMobModel}
 * reset on the active model instance (including slim/wide swaps), preserves active combat
 * animations against MCA's panic arm override, keeps mounted riders seated and child heads
 * anchored, aligns female breast geometry with torso rotation, resynchronizes wear/sleeve
 * overlays before MCA layers copy them, and propagates PlayerAnimator bends.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.client.model.VillagerEntityBaseModelMCA",
        "forge.net.conczin.mca.client.model.VillagerEntityBaseModelMCA",
        "net.conczin.mca.client.model.VillagerEntityBaseModelMCA",
        "forge.net.mca.client.model.VillagerEntityModelMCA",
        "forge.net.conczin.mca.client.model.VillagerEntityModelMCA",
        "net.conczin.mca.client.model.VillagerEntityModelMCA",
        "net.conczin.mca.client.model.VillagerPlayerModel",
        "net.conczin.mca.client.model.VillagerOverlayModel"
}, priority = 2000, remap = false)
public abstract class McaModelAnimationHook {

    @Inject(method = "<init>(Lnet/minecraft/client/model/geom/ModelPart;)V", at = @At("RETURN"),
            remap = false, require = 0)
    private void mcamobcompat$initWearBends(ModelPart root, CallbackInfo callback) {
        AnimationBridge.initMcaModelBends(this);
    }

    @Inject(method = "<init>(Lnet/minecraft/client/model/geom/ModelPart;ZZ)V", at = @At("RETURN"),
            remap = false, require = 0)
    private void mcamobcompat$initPlayerModelBends(ModelPart root, boolean slim, boolean overlay,
                                                   CallbackInfo callback) {
        AnimationBridge.initMcaModelBends(this);
    }

    @Inject(method = {
            "prepareMobModel(Lnet/minecraft/world/entity/LivingEntity;FFF)V",
            "m_6839_(Lnet/minecraft/world/entity/LivingEntity;FFF)V"
    }, at = @At("RETURN"), remap = false, require = 0)
    private void mcamobcompat$postPrepareMobModel(LivingEntity entity, float limbSwing,
                                                  float limbSwingAmount, float partialTick,
                                                  CallbackInfo callback) {
        AnimationBridge.onPostPrepareMobModel((HumanoidModel<?>) (Object) this, entity);
    }

    @Inject(method = {
            "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
            "m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"
    }, at = @At("HEAD"), remap = false, require = 0)
    private void mcamobcompat$enterSetupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                              float ageInTicks, float netHeadYaw, float headPitch,
                                              CallbackInfo callback) {
        AnimationBridge.onEnterMcaSetupAnim((HumanoidModel<?>) (Object) this, entity);
    }

    @Inject(method = {
            "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
            "m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"
    }, at = {
            @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/model/HumanoidModel;setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
                    shift = At.Shift.AFTER),
            @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/model/HumanoidModel;m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
                    shift = At.Shift.AFTER),
            @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/model/PlayerModel;setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
                    shift = At.Shift.AFTER),
            @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/model/PlayerModel;m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
                    shift = At.Shift.AFTER)
    }, remap = false, require = 0)
    private void mcamobcompat$postSuperSetupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                                 float ageInTicks, float netHeadYaw, float headPitch,
                                                 CallbackInfo callback) {
        AnimationBridge.onPostSuperSetupAnim((HumanoidModel<?>) (Object) this, entity);
    }

    @Inject(method = {
            "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V",
            "m_6973_(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V"
    }, at = @At("RETURN"), remap = false, require = 0)
    private void mcamobcompat$postSetupAnim(LivingEntity entity, float limbSwing, float limbSwingAmount,
                                            float ageInTicks, float netHeadYaw, float headPitch,
                                            CallbackInfo callback) {
        Hooks.called(Hooks.MCA_MODEL_ANIMATION);
        AnimationBridge.onPostMcaSetupAnim((HumanoidModel<?>) (Object) this, entity, netHeadYaw, headPitch);
    }

    @Inject(method = {
            "copyPropertiesTo(Lnet/minecraft/client/model/HumanoidModel;)V",
            "m_102872_(Lnet/minecraft/client/model/HumanoidModel;)V"
    }, at = @At("HEAD"), remap = false, require = 0)
    private void mcamobcompat$copyPropertiesHead(HumanoidModel<?> target, CallbackInfo callback) {
        AnimationBridge.onBeforeCopyProperties((HumanoidModel<?>) (Object) this);
    }

    @Inject(method = {
            "copyPropertiesTo(Lnet/minecraft/client/model/HumanoidModel;)V",
            "m_102872_(Lnet/minecraft/client/model/HumanoidModel;)V"
    }, at = @At("TAIL"), remap = false, require = 0)
    private void mcamobcompat$copyPropertiesTail(HumanoidModel<?> target, CallbackInfo callback) {
        AnimationBridge.syncLayerBends((HumanoidModel<?>) (Object) this, target);
    }

    @Inject(method = "copyFrom(Lnet/minecraft/client/model/PlayerModel;)V", at = @At("HEAD"),
            remap = false, require = 0)
    private void mcamobcompat$copyPropertiesHeadOverlay(PlayerModel<?> parent, CallbackInfo callback) {
        AnimationBridge.onBeforeCopyProperties(parent);
    }

    @Inject(method = "copyFrom(Lnet/minecraft/client/model/PlayerModel;)V", at = @At("RETURN"),
            remap = false, require = 0)
    private void mcamobcompat$copyPropertiesTailOverlay(PlayerModel<?> parent, CallbackInfo callback) {
        AnimationBridge.syncLayerBends(parent, (HumanoidModel<?>) (Object) this);
    }

    @Inject(method = "getCommonBodyParts()Ljava/lang/Iterable;", at = @At("HEAD"),
            remap = false, require = 0)
    private void mcamobcompat$beforeCommonBodyParts(CallbackInfoReturnable<Iterable<ModelPart>> callback) {
        AnimationBridge.onBeforeRenderBodyParts((HumanoidModel<?>) (Object) this);
    }

    @Inject(method = {
            "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V",
            "m_7695_(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$renderWithBend(PoseStack poseStack, VertexConsumer consumer,
                                             int packedLight, int packedOverlay,
                                             float red, float green, float blue, float alpha,
                                             CallbackInfo callback) {
        if (AnimationBridge.renderMcaWithBodyBend((HumanoidModel<?>) (Object) this, poseStack,
                part -> part.render(poseStack, consumer, packedLight, packedOverlay, red, green, blue, alpha))) {
            callback.cancel();
        }
    }
}
