package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole;
import dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders original gill slits, scale patterns, webbed fins, and subtle bioluminescent accents
 * over MCA villager proxies paired with eligible Sea Dwellers when aquatic appearance is enabled.
 */
public final class AquaticRenderLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {

    public record DrawState(LivingEntity view, LivingEntity actor, ProxyPairs.Pair pair) {
    }

    private static final ThreadLocal<DrawState> CURRENT = new ThreadLocal<>();
    private static final Map<String, ResourceLocation> TEXTURES = new ConcurrentHashMap<>();

    private final PlayerModel<LivingEntity> skinModel;
    private final PlayerModel<LivingEntity> finModel;

    public AquaticRenderLayer(RenderLayerParent<T, M> renderer) {
        super(renderer);
        this.skinModel = buildModel(0.025F, false);
        this.finModel = buildModel(0.085F, true);
    }

    public static DrawState beginDraw(LivingEntity view, LivingEntity actor, ProxyPairs.Pair pair) {
        DrawState previous = CURRENT.get();
        CURRENT.set(new DrawState(view, actor, pair));
        return previous;
    }

    public static void endDraw(DrawState previous) {
        if (previous == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(previous);
        }
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, T entity,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        DrawState state = CURRENT.get();
        if (state == null || state.view() != entity || state.pair() == null
                || !(state.actor() instanceof Mob actor)) {
            return;
        }
        if (!state.pair().mcaAppearance() || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaAppearance, true)) {
            return;
        }
        if (TownsteadRenderBridge.usesAlternateRig(entity)) {
            return;
        }
        SeaDwellerRole role = SeaDwellersAdapter.resolveRole(actor);
        if (role == null || !(getParentModel() instanceof HumanoidModel<?> parentHumanoid)) {
            return;
        }

        int variation = SeaDwellerRole.skinVariation(state.pair().character());
        ResourceLocation overlay = TEXTURES.computeIfAbsent(role.lineage().overlayTexture(variation),
                AquaticRenderLayer::parseLocation);
        ResourceLocation glow = TEXTURES.computeIfAbsent(role.lineage().glowTexture(),
                AquaticRenderLayer::parseLocation);
        if (overlay == null) {
            return;
        }

        copyPose(parentHumanoid, skinModel);
        copyPose(parentHumanoid, finModel);

        int overlayCoords = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);
        VertexConsumer overlayConsumer = bufferSource.getBuffer(RenderType.entityTranslucent(overlay));
        skinModel.renderToBuffer(poseStack, overlayConsumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        finModel.renderToBuffer(poseStack, overlayConsumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);

        if (glow != null) {
            VertexConsumer glowConsumer = bufferSource.getBuffer(RenderType.entityTranslucentEmissive(glow));
            skinModel.renderToBuffer(poseStack, glowConsumer, LightTexture.FULL_BRIGHT, overlayCoords,
                    1.0F, 1.0F, 1.0F, 0.85F);
            finModel.renderToBuffer(poseStack, glowConsumer, LightTexture.FULL_BRIGHT, overlayCoords,
                    1.0F, 1.0F, 1.0F, 0.85F);
        }
    }

    private static PlayerModel<LivingEntity> buildModel(float inflation, boolean finsOnly) {
        LayerDefinition layer = LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(inflation), false), 64, 64);
        PlayerModel<LivingEntity> model = new PlayerModel<>(layer.bakeRoot(), false);
        model.young = false;
        boolean innerVisible = !finsOnly;
        model.head.visible = innerVisible;
        model.body.visible = innerVisible;
        model.rightArm.visible = innerVisible;
        model.leftArm.visible = innerVisible;
        model.rightLeg.visible = innerVisible;
        model.leftLeg.visible = innerVisible;
        model.hat.visible = finsOnly;
        model.jacket.visible = false;
        model.rightSleeve.visible = finsOnly;
        model.leftSleeve.visible = finsOnly;
        model.rightPants.visible = finsOnly;
        model.leftPants.visible = finsOnly;
        return model;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void copyPose(HumanoidModel<?> from, PlayerModel<LivingEntity> to) {
        ((HumanoidModel) from).copyPropertiesTo((HumanoidModel) to);
        to.head.copyFrom(from.head);
        to.body.copyFrom(from.body);
        to.rightArm.copyFrom(from.rightArm);
        to.leftArm.copyFrom(from.leftArm);
        to.rightLeg.copyFrom(from.rightLeg);
        to.leftLeg.copyFrom(from.leftLeg);
        to.hat.copyFrom(from.head);
        to.jacket.copyFrom(from.body);
        to.rightSleeve.copyFrom(from.rightArm);
        to.leftSleeve.copyFrom(from.leftArm);
        to.rightPants.copyFrom(from.rightLeg);
        to.leftPants.copyFrom(from.leftLeg);
    }

    private static ResourceLocation parseLocation(String id) {
        int sep = id.indexOf(':');
        return sep < 0 ? McaMobCompat.id(id) : McaMobCompat.location(id.substring(0, sep), id.substring(sep + 1));
    }
}
