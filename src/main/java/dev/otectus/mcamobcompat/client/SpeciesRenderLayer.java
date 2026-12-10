package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyAdapter;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyReflection;
import dev.otectus.mcamobcompat.integration.goblins.GoblinRole;
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyAdapter;
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyReflection;
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitsAdapter;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldRole;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldsAdapter;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldsReflection;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitRole;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitsAdapter;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Renders species skin overlays and 3D traits (frog eyes/hats, guard helms/pauldrons, kobold
 * snout/horns/swaying tail/glowing eyes, braided dwarf beards/headwear, and goblin ears/noses)
 * on MCA villager views when a species themed appearance is enabled.
 */
public final class SpeciesRenderLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {

    public record DrawState(LivingEntity view, LivingEntity actor, ProxyPairs.Pair pair) {
    }

    private static final ThreadLocal<DrawState> CURRENT = new ThreadLocal<>();
    private static final Map<String, ResourceLocation> TEXTURES = new ConcurrentHashMap<>();

    private final PlayerModel<LivingEntity> skinModel;
    private final PlayerModel<LivingEntity> eyeModel;

    // Ribbit 3D parts
    private final ModelPart ribbitHead;
    private final ModelPart ribbitLilyHat;
    private final ModelPart ribbitGardenerHat;
    private final ModelPart ribbitSorcererHat;
    private final ModelPart ribbitFishermanHat;
    private final ModelPart ribbitMerchantHat;
    private final ModelPart ribbitMerchantPack;

    // Guard Ribbit 3D parts
    private final ModelPart guardRibbitHead;
    private final ModelPart guardRightPauldron;
    private final ModelPart guardLeftPauldron;

    // Kobold 3D parts
    private final ModelPart koboldHead;
    private final ModelPart koboldTricorne;
    private final ModelPart koboldHood;
    private final ModelPart koboldGoggles;
    private final ModelPart koboldBody;
    private final ModelPart koboldTailBase;
    private final ModelPart koboldTailTip;

    // Dwarf 3D parts
    private final ModelPart dwarfBeardHead;
    private final ModelPart dwarfCrown;
    private final ModelPart dwarfGuardHelm;
    private final ModelPart dwarfSmithVisor;
    private final ModelPart dwarfJewelLoupe;
    private final ModelPart dwarfCap;

    // Goblin 3D parts
    private final ModelPart goblinHead;
    private final ModelPart goblinTurban;
    private final ModelPart goblinHood;
    private final ModelPart goblinGoggles;
    private final ModelPart goblinBeret;
    private final ModelPart goblinBody;

    public SpeciesRenderLayer(RenderLayerParent<T, M> renderer) {
        super(renderer);
        this.skinModel = buildSkinModel(0.025F);
        this.eyeModel = buildEyeModel(0.035F);

        this.ribbitHead = bakeRibbitHead();
        this.ribbitLilyHat = ribbitHead.getChild("lily_hat");
        this.ribbitGardenerHat = ribbitHead.getChild("gardener_hat");
        this.ribbitSorcererHat = ribbitHead.getChild("sorcerer_hat");
        this.ribbitFishermanHat = ribbitHead.getChild("fisherman_hat");
        this.ribbitMerchantHat = ribbitHead.getChild("merchant_hat");
        this.ribbitMerchantPack = bakeRibbitPack();

        this.guardRibbitHead = bakeGuardRibbitHead();
        this.guardRightPauldron = bakeGuardPauldron(true);
        this.guardLeftPauldron = bakeGuardPauldron(false);

        this.koboldHead = bakeKoboldHead();
        this.koboldTricorne = koboldHead.getChild("tricorne");
        this.koboldHood = koboldHead.getChild("hood");
        this.koboldGoggles = koboldHead.getChild("goggles");
        this.koboldBody = bakeKoboldBody();
        this.koboldTailBase = koboldBody.getChild("tail_base");
        this.koboldTailTip = koboldTailBase.getChild("tail_tip");

        this.dwarfBeardHead = bakeDwarfBeardHead();
        ModelPart dwarfHatRoot = bakeDwarfHeadwear();
        this.dwarfCrown = dwarfHatRoot.getChild("crown");
        this.dwarfGuardHelm = dwarfHatRoot.getChild("guard_helm");
        this.dwarfSmithVisor = dwarfHatRoot.getChild("smith_visor");
        this.dwarfJewelLoupe = dwarfHatRoot.getChild("jewel_loupe");
        this.dwarfCap = dwarfHatRoot.getChild("cap");

        this.goblinHead = bakeGoblinHead();
        this.goblinTurban = goblinHead.getChild("turban");
        this.goblinHood = goblinHead.getChild("hood");
        this.goblinGoggles = goblinHead.getChild("goggles");
        this.goblinBeret = goblinHead.getChild("beret");
        this.goblinBody = bakeGoblinBody();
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
        if (TownsteadRenderBridge.usesAlternateRig(entity)
                || !(getParentModel() instanceof HumanoidModel<?> parent)) {
            return;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (key == null) {
            return;
        }
        String ns = key.getNamespace();
        String path = key.getPath();
        UUID id = state.pair().character();
        int overlayCoords = LivingEntityRenderer.getOverlayCoords(entity, 0.0F);

        if (GuardRibbitsAdapter.isEligibleEntity(ns, path)) {
            renderGuardRibbit(poseStack, bufferSource, packedLight, overlayCoords, parent, id);
            return;
        }
        if (RibbitRole.isEligibleEntity(ns, path)) {
            renderRibbit(poseStack, bufferSource, packedLight, overlayCoords, parent, actor, id);
            return;
        }
        if (KoboldRole.isEligibleEntity(ns, path)) {
            renderKobold(poseStack, bufferSource, packedLight, overlayCoords, parent, actor, id, limbSwing, ageInTicks);
            return;
        }
        if (DwarfRole.isEligibleEntity(ns, path)) {
            renderDwarf(poseStack, bufferSource, packedLight, overlayCoords, parent, actor, id);
            return;
        }
        if (GoblinRole.isEligibleEntity(ns, path)) {
            renderGoblin(poseStack, bufferSource, packedLight, overlayCoords, parent, actor, id);
        }
    }

    private void renderSkinOverlay(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                   int overlayCoords, HumanoidModel<?> parent, String texturePath) {
        ResourceLocation tex = texture(texturePath);
        if (tex == null) {
            return;
        }
        copyPose(parent, skinModel);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityTranslucent(tex));
        skinModel.renderToBuffer(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void renderRibbit(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                              int overlayCoords, HumanoidModel<?> parent, Mob actor, UUID id) {
        int variation = RibbitRole.skinVariation(id);
        renderSkinOverlay(poseStack, bufferSource, packedLight, overlayCoords, parent,
                RibbitRole.skinOverlayTexture(variation));

        ResourceLocation features = texture(RibbitRole.featureAtlasTexture());
        if (features == null) {
            return;
        }
        RibbitRole role = RibbitsAdapter.resolveRole(actor);
        ribbitHead.copyFrom(parent.head);
        ribbitLilyHat.visible = role == RibbitRole.NITWIT;
        ribbitGardenerHat.visible = role == RibbitRole.GARDENER;
        ribbitSorcererHat.visible = role == RibbitRole.SORCERER;
        ribbitFishermanHat.visible = role == RibbitRole.FISHERMAN;
        ribbitMerchantHat.visible = role == RibbitRole.MERCHANT;

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(features));
        ribbitHead.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        if (role == RibbitRole.MERCHANT) {
            ribbitMerchantPack.copyFrom(parent.body);
            ribbitMerchantPack.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private void renderGuardRibbit(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                                   int overlayCoords, HumanoidModel<?> parent, UUID id) {
        int variation = GuardRibbitsAdapter.skinVariation(id);
        renderSkinOverlay(poseStack, bufferSource, packedLight, overlayCoords, parent,
                GuardRibbitsAdapter.skinOverlayTexture(variation));

        ResourceLocation features = texture(GuardRibbitsAdapter.featureAtlasTexture());
        if (features == null) {
            return;
        }
        guardRibbitHead.copyFrom(parent.head);
        guardRightPauldron.copyFrom(parent.rightArm);
        guardLeftPauldron.copyFrom(parent.leftArm);

        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(features));
        guardRibbitHead.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        guardRightPauldron.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        guardLeftPauldron.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void renderKobold(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                              int overlayCoords, HumanoidModel<?> parent, Mob actor, UUID id,
                              float limbSwing, float ageInTicks) {
        int variation = KoboldRole.skinVariation(id);
        renderSkinOverlay(poseStack, bufferSource, packedLight, overlayCoords, parent,
                KoboldRole.skinOverlayTexture(variation));

        ResourceLocation features = texture(KoboldRole.featureAtlasTexture());
        if (features != null) {
            KoboldRole role = KoboldsAdapter.resolveRole(actor);
            koboldHead.copyFrom(parent.head);
            koboldTricorne.visible = role == KoboldRole.PIRATE || role == KoboldRole.CAPTAIN;
            koboldHood.visible = role == KoboldRole.ENCHANTER;
            koboldGoggles.visible = role == KoboldRole.ENGINEER;
            koboldBody.copyFrom(parent.body);
            float sway = Mth.sin(ageInTicks * 0.14F + limbSwing * 0.45F) * 0.22F;
            koboldTailBase.xRot = -0.45F;
            koboldTailBase.yRot = sway;
            koboldTailTip.xRot = 0.22F;
            koboldTailTip.yRot = sway * 0.6F;

            VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(features));
            koboldHead.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
            koboldBody.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        }

        ResourceLocation eyes = texture(KoboldRole.eyeTexture(KoboldsReflection.isDiamond(actor)));
        if (eyes != null) {
            copyPose(parent, eyeModel);
            VertexConsumer eyeConsumer = bufferSource.getBuffer(RenderType.entityTranslucentEmissive(eyes));
            eyeModel.renderToBuffer(poseStack, eyeConsumer, LightTexture.FULL_BRIGHT, overlayCoords,
                    1.0F, 1.0F, 1.0F, 0.95F);
        }
    }

    private void renderDwarf(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                             int overlayCoords, HumanoidModel<?> parent, Mob actor, UUID id) {
        int variation = DwarfRole.skinVariation(id);
        renderSkinOverlay(poseStack, bufferSource, packedLight, overlayCoords, parent,
                DwarfRole.skinOverlayTexture(variation));

        DwarfRole role = DwarfsTyrannyAdapter.resolveRole(actor);
        if (role == null) {
            return;
        }
        int variant = DwarfsTyrannyReflection.textureVariant(actor);
        ResourceLocation beardTex = texture(DwarfRole.beardTexture(role.beardColorIndex(variant)));
        if (beardTex != null) {
            dwarfBeardHead.copyFrom(parent.head);
            VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(beardTex));
            dwarfBeardHead.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        }

        ResourceLocation hatTex = texture(DwarfRole.headwearTexture());
        if (hatTex != null) {
            dwarfCrown.visible = role == DwarfRole.KING;
            dwarfGuardHelm.visible = role == DwarfRole.GUARD;
            dwarfSmithVisor.visible = role == DwarfRole.BLACKSMITH;
            dwarfJewelLoupe.visible = role == DwarfRole.JEWELER;
            dwarfCap.visible = role == DwarfRole.VILLAGER || role == DwarfRole.INNKEEPER;

            ModelPart activeHat = role == DwarfRole.KING ? dwarfCrown
                    : role == DwarfRole.GUARD ? dwarfGuardHelm
                    : role == DwarfRole.BLACKSMITH ? dwarfSmithVisor
                    : role == DwarfRole.JEWELER ? dwarfJewelLoupe
                    : dwarfCap;
            activeHat.copyFrom(parent.head);
            VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(hatTex));
            activeHat.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private void renderGoblin(PoseStack poseStack, MultiBufferSource bufferSource, int packedLight,
                              int overlayCoords, HumanoidModel<?> parent, Mob actor, UUID id) {
        int variation = GoblinRole.skinVariation(GoblinsTyrannyReflection.textureName(actor), id);
        renderSkinOverlay(poseStack, bufferSource, packedLight, overlayCoords, parent,
                GoblinRole.skinOverlayTexture(variation));

        GoblinRole role = GoblinsTyrannyAdapter.resolveRole(actor);
        if (role == null) {
            return;
        }
        ResourceLocation features = texture(GoblinRole.featureAtlasTexture());
        if (features != null) {
            goblinHead.copyFrom(parent.head);
            goblinTurban.visible = role == GoblinRole.MERCHANT;
            goblinHood.visible = role == GoblinRole.WANDERER;
            goblinGoggles.visible = role == GoblinRole.BLACKSMITH;
            goblinBeret.visible = role == GoblinRole.BARD || role == GoblinRole.BARTENDER;
            goblinBody.copyFrom(parent.body);

            VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(features));
            goblinHead.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
            if (role == GoblinRole.MERCHANT || role == GoblinRole.WANDERER) {
                goblinBody.getChild("pack").visible = role == GoblinRole.MERCHANT;
                goblinBody.getChild("lantern").visible = role == GoblinRole.WANDERER;
                goblinBody.render(poseStack, consumer, packedLight, overlayCoords, 1.0F, 1.0F, 1.0F, 1.0F);
            }
        }
        if (role == GoblinRole.WANDERER) {
            ResourceLocation glow = texture(GoblinRole.wandererGlowTexture());
            if (glow != null) {
                copyPose(parent, eyeModel);
                VertexConsumer glowConsumer = bufferSource.getBuffer(RenderType.entityTranslucentEmissive(glow));
                eyeModel.renderToBuffer(poseStack, glowConsumer, LightTexture.FULL_BRIGHT, overlayCoords,
                        1.0F, 1.0F, 1.0F, 0.9F);
                goblinBody.getChild("pack").visible = false;
                goblinBody.getChild("lantern").visible = true;
                goblinBody.render(poseStack, glowConsumer, LightTexture.FULL_BRIGHT, overlayCoords,
                        1.0F, 1.0F, 1.0F, 0.9F);
            }
        }
    }

    private static ModelPart bakeRibbitHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("left_eye", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(1.2F, -9.6F, -3.5F, 3.0F, 2.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("right_eye", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.2F, -9.6F, -3.5F, 3.0F, 2.0F, 3.0F),
                PartPose.ZERO);
        PartDefinition lily = root.addOrReplaceChild("lily_hat", CubeListBuilder.create()
                        .texOffs(12, 0).addBox(-4.5F, -9.0F, -4.5F, 9.0F, 1.0F, 9.0F),
                PartPose.ZERO);
        lily.addOrReplaceChild("lily_bud", CubeListBuilder.create()
                        .texOffs(48, 0).addBox(-1.0F, -11.0F, -1.0F, 2.0F, 2.0F, 2.0F),
                PartPose.ZERO);

        PartDefinition gardener = root.addOrReplaceChild("gardener_hat", CubeListBuilder.create()
                        .texOffs(0, 10).addBox(-4.5F, -9.0F, -4.5F, 9.0F, 1.0F, 9.0F),
                PartPose.ZERO);
        gardener.addOrReplaceChild("gardener_crown", CubeListBuilder.create()
                        .texOffs(36, 10).addBox(-3.0F, -12.0F, -3.0F, 6.0F, 3.0F, 6.0F),
                PartPose.ZERO);

        PartDefinition sorcerer = root.addOrReplaceChild("sorcerer_hat", CubeListBuilder.create()
                        .texOffs(0, 20).addBox(-4.5F, -9.0F, -4.5F, 9.0F, 1.0F, 9.0F),
                PartPose.ZERO);
        sorcerer.addOrReplaceChild("sorcerer_cone", CubeListBuilder.create()
                        .texOffs(36, 19).addBox(-3.0F, -12.0F, -3.0F, 6.0F, 3.0F, 6.0F),
                PartPose.ZERO);
        sorcerer.addOrReplaceChild("sorcerer_tip", CubeListBuilder.create()
                        .texOffs(36, 28).addBox(-2.0F, -15.0F, -1.0F, 4.0F, 3.0F, 4.0F),
                PartPose.rotation(-0.18F, 0.0F, 0.0F));

        PartDefinition fisherman = root.addOrReplaceChild("fisherman_hat", CubeListBuilder.create()
                        .texOffs(0, 30).addBox(-4.5F, -9.0F, -4.5F, 9.0F, 1.0F, 9.0F),
                PartPose.ZERO);
        fisherman.addOrReplaceChild("fisherman_crown", CubeListBuilder.create()
                        .texOffs(36, 35).addBox(-3.0F, -11.0F, -3.0F, 6.0F, 2.0F, 6.0F),
                PartPose.ZERO);

        root.addOrReplaceChild("merchant_hat", CubeListBuilder.create()
                        .texOffs(0, 40).addBox(-3.5F, -10.0F, -3.5F, 7.0F, 2.0F, 7.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeRibbitPack() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("pack", CubeListBuilder.create()
                        .texOffs(28, 43).addBox(-3.0F, 2.0F, 2.0F, 6.0F, 7.0F, 3.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeGuardRibbitHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("left_eye", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(1.2F, -9.6F, -3.5F, 3.0F, 2.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("right_eye", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.2F, -9.6F, -3.5F, 3.0F, 2.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("helm_dome", CubeListBuilder.create()
                        .texOffs(12, 0).addBox(-4.5F, -9.3F, -4.5F, 9.0F, 3.0F, 9.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("helm_brow", CubeListBuilder.create()
                        .texOffs(0, 12).addBox(-4.5F, -7.2F, -5.0F, 9.0F, 2.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("helm_crest", CubeListBuilder.create()
                        .texOffs(24, 12).addBox(-1.0F, -13.0F, -3.5F, 2.0F, 4.0F, 7.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeGuardPauldron(boolean right) {
        MeshDefinition mesh = new MeshDefinition();
        float x = right ? -3.5F : -1.5F;
        mesh.getRoot().addOrReplaceChild("pauldron", CubeListBuilder.create()
                        .texOffs(42, 12).addBox(x, -2.5F, -2.5F, 5.0F, 3.0F, 5.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeKoboldHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("snout", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-2.0F, -3.5F, -7.0F, 4.0F, 2.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("jaw", CubeListBuilder.create()
                        .texOffs(14, 0).addBox(-2.0F, -1.5F, -6.5F, 4.0F, 1.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("horn_r", CubeListBuilder.create()
                        .texOffs(28, 0).addBox(-3.5F, -9.5F, 0.5F, 2.0F, 2.0F, 5.0F),
                PartPose.rotation(0.45F, -0.18F, 0.0F));
        root.addOrReplaceChild("horn_l", CubeListBuilder.create()
                        .texOffs(28, 0).addBox(1.5F, -9.5F, 0.5F, 2.0F, 2.0F, 5.0F),
                PartPose.rotation(0.45F, 0.18F, 0.0F));

        PartDefinition tricorne = root.addOrReplaceChild("tricorne", CubeListBuilder.create()
                        .texOffs(28, 8).addBox(-4.5F, -9.5F, -4.5F, 9.0F, 2.0F, 9.0F),
                PartPose.ZERO);
        tricorne.addOrReplaceChild("plume", CubeListBuilder.create()
                        .texOffs(0, 5).addBox(2.5F, -12.0F, -2.0F, 1.0F, 3.0F, 4.0F),
                PartPose.rotation(-0.2F, 0.0F, 0.25F));
        root.addOrReplaceChild("hood", CubeListBuilder.create()
                        .texOffs(0, 19).addBox(-4.5F, -9.0F, -4.5F, 9.0F, 3.0F, 9.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("goggles", CubeListBuilder.create()
                        .texOffs(0, 12).addBox(-4.0F, -6.2F, -4.8F, 8.0F, 2.0F, 2.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeKoboldBody() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition tail = root.addOrReplaceChild("tail_base", CubeListBuilder.create()
                        .texOffs(42, 0).addBox(-1.5F, -1.5F, 0.0F, 3.0F, 3.0F, 5.0F),
                PartPose.offset(0.0F, 10.0F, 2.0F));
        tail.addOrReplaceChild("tail_tip", CubeListBuilder.create()
                        .texOffs(14, 4).addBox(-1.0F, -1.0F, 4.5F, 2.0F, 2.0F, 5.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeDwarfBeardHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("brow_l", CubeListBuilder.create()
                        .texOffs(0, 3).addBox(1.0F, -6.4F, -4.5F, 3.0F, 1.0F, 1.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("brow_r", CubeListBuilder.create()
                        .texOffs(0, 3).addBox(-4.0F, -6.4F, -4.5F, 3.0F, 1.0F, 1.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("mustache", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.0F, -2.5F, -5.0F, 8.0F, 2.0F, 1.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("beard_upper", CubeListBuilder.create()
                        .texOffs(18, 0).addBox(-4.0F, -0.8F, -4.8F, 8.0F, 4.0F, 2.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("beard_mid", CubeListBuilder.create()
                        .texOffs(38, 0).addBox(-3.0F, 3.0F, -4.6F, 6.0F, 4.0F, 2.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("braid_l", CubeListBuilder.create()
                        .texOffs(54, 0).addBox(0.8F, 6.8F, -4.5F, 2.0F, 3.0F, 2.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("braid_r", CubeListBuilder.create()
                        .texOffs(54, 0).addBox(-2.8F, 6.8F, -4.5F, 2.0F, 3.0F, 2.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeDwarfHeadwear() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition crown = root.addOrReplaceChild("crown", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.5F, -9.8F, -4.5F, 9.0F, 3.0F, 9.0F),
                PartPose.ZERO);
        crown.addOrReplaceChild("crown_gem", CubeListBuilder.create()
                        .texOffs(36, 0).addBox(-1.0F, -11.2F, -4.8F, 2.0F, 2.0F, 2.0F),
                PartPose.ZERO);

        PartDefinition guard = root.addOrReplaceChild("guard_helm", CubeListBuilder.create()
                        .texOffs(0, 12).addBox(-4.5F, -9.3F, -4.5F, 9.0F, 3.0F, 9.0F),
                PartPose.ZERO);
        guard.addOrReplaceChild("wing_l", CubeListBuilder.create()
                        .texOffs(44, 0).addBox(4.5F, -11.0F, -1.5F, 1.0F, 4.0F, 3.0F),
                PartPose.ZERO);
        guard.addOrReplaceChild("wing_r", CubeListBuilder.create()
                        .texOffs(44, 0).addBox(-5.5F, -11.0F, -1.5F, 1.0F, 4.0F, 3.0F),
                PartPose.ZERO);

        root.addOrReplaceChild("smith_visor", CubeListBuilder.create()
                        .texOffs(36, 7).addBox(-4.5F, -7.8F, -4.9F, 9.0F, 2.0F, 2.0F),
                PartPose.ZERO);

        PartDefinition jeweler = root.addOrReplaceChild("jewel_loupe", CubeListBuilder.create()
                        .texOffs(0, 24).addBox(-4.5F, -7.6F, -4.5F, 9.0F, 2.0F, 9.0F),
                PartPose.ZERO);
        jeweler.addOrReplaceChild("jewel_lens", CubeListBuilder.create()
                        .texOffs(52, 0).addBox(0.8F, -6.2F, -5.6F, 3.0F, 2.0F, 2.0F),
                PartPose.ZERO);

        root.addOrReplaceChild("cap", CubeListBuilder.create()
                        .texOffs(0, 35).addBox(-4.5F, -9.0F, -4.5F, 9.0F, 2.0F, 9.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeGoblinHead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("ear_l", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(4.0F, -5.5F, -1.5F, 1.0F, 3.0F, 5.0F),
                PartPose.rotation(0.15F, 0.55F, -0.15F));
        root.addOrReplaceChild("ear_r", CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-5.0F, -5.5F, -1.5F, 1.0F, 3.0F, 5.0F),
                PartPose.rotation(0.15F, -0.55F, 0.15F));
        root.addOrReplaceChild("nose", CubeListBuilder.create()
                        .texOffs(12, 0).addBox(-1.0F, -3.5F, -6.5F, 2.0F, 3.0F, 3.0F),
                PartPose.rotation(0.25F, 0.0F, 0.0F));
        root.addOrReplaceChild("turban", CubeListBuilder.create()
                        .texOffs(22, 0).addBox(-4.5F, -10.0F, -4.5F, 9.0F, 3.0F, 9.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("hood", CubeListBuilder.create()
                        .texOffs(18, 12).addBox(-4.5F, -9.5F, -4.5F, 9.0F, 3.0F, 9.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("goggles", CubeListBuilder.create()
                        .texOffs(12, 24).addBox(-4.5F, -7.2F, -4.8F, 9.0F, 2.0F, 2.0F),
                PartPose.ZERO);
        PartDefinition beret = root.addOrReplaceChild("beret", CubeListBuilder.create()
                        .texOffs(0, 28).addBox(-4.5F, -9.2F, -4.5F, 9.0F, 2.0F, 9.0F),
                PartPose.ZERO);
        beret.addOrReplaceChild("feather", CubeListBuilder.create()
                        .texOffs(54, 12).addBox(3.5F, -11.5F, -1.0F, 1.0F, 3.0F, 4.0F),
                PartPose.rotation(-0.2F, 0.0F, 0.2F));
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static ModelPart bakeGoblinBody() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        root.addOrReplaceChild("pack", CubeListBuilder.create()
                        .texOffs(0, 8).addBox(-3.0F, 2.0F, 2.0F, 6.0F, 7.0F, 3.0F),
                PartPose.ZERO);
        root.addOrReplaceChild("lantern", CubeListBuilder.create()
                        .texOffs(0, 18).addBox(2.0F, 5.5F, -3.8F, 3.0F, 4.0F, 3.0F),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot();
    }

    private static PlayerModel<LivingEntity> buildSkinModel(float inflation) {
        LayerDefinition layer = LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(inflation), false), 64, 64);
        PlayerModel<LivingEntity> model = new PlayerModel<>(layer.bakeRoot(), false);
        model.young = false;
        model.hat.visible = false;
        model.jacket.visible = false;
        model.rightSleeve.visible = false;
        model.leftSleeve.visible = false;
        model.rightPants.visible = false;
        model.leftPants.visible = false;
        return model;
    }

    private static PlayerModel<LivingEntity> buildEyeModel(float inflation) {
        LayerDefinition layer = LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(inflation), false), 64, 64);
        PlayerModel<LivingEntity> model = new PlayerModel<>(layer.bakeRoot(), false);
        model.young = false;
        model.body.visible = false;
        model.rightArm.visible = false;
        model.leftArm.visible = false;
        model.rightLeg.visible = false;
        model.leftLeg.visible = false;
        model.hat.visible = false;
        model.jacket.visible = false;
        model.rightSleeve.visible = false;
        model.leftSleeve.visible = false;
        model.rightPants.visible = false;
        model.leftPants.visible = false;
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
    }

    private static ResourceLocation texture(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        return TEXTURES.computeIfAbsent(id, SpeciesRenderLayer::parseLocation);
    }

    private static ResourceLocation parseLocation(String id) {
        int sep = id.indexOf(':');
        return sep < 0 ? McaMobCompat.id(id) : McaMobCompat.location(id.substring(0, sep), id.substring(sep + 1));
    }
}
