package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeNameplateMode;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.Event;
import org.joml.Matrix4f;

/**
 * Renders exactly one canonical MCA nameplate above natively-rendered bridged characters
 * (Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins, Sea Dwellers, original-model recruits, etc.)
 * without forcing permanent vanilla {@code CustomName} NBT or altering mob despawn rules.
 */
public final class NativeNameplates {

    private static final float MAX_VANILLA_DISTANCE = 64.0F;
    private static final float MAX_DISCRETE_DISTANCE = 32.0F;

    private NativeNameplates() {
    }

    /**
     * Resolves the canonical character name with established precedence:
     * player custom name &gt; synced MCA identity name (social mode only) &gt; {@code null}.
     *
     * <p>Visual-only mode ({@code socialEnabled == false}) never invents an identity name.
     */
    public static Component resolveCanonicalName(boolean actorHasCustomName,
                                                 Component actorCustomName,
                                                 boolean socialEnabled,
                                                 String identityPersonName) {
        if (actorHasCustomName && actorCustomName != null && !actorCustomName.getString().isBlank()) {
            return actorCustomName;
        }
        if (!socialEnabled || identityPersonName == null || identityPersonName.isBlank()) {
            return null;
        }
        return Component.literal(identityPersonName);
    }

    /**
     * Pure eligibility check for whether Mob Compat should draw a native-model character nameplate,
     * respecting client config, HUD visibility, MCA's {@code showNameTags} and distance settings,
     * invisibility, team rules, and duplicate-label prevention when vanilla already drew the tag.
     */
    public static boolean shouldRenderSupplementalLabel(
            NativeNameplateMode mode,
            boolean hudVisible,
            boolean mcaShowNameTags,
            boolean actorAlive,
            boolean invisibleToViewer,
            boolean isCameraOrRidingViewer,
            boolean vanillaAlreadyRendered,
            double distanceSqr,
            boolean actorDiscrete,
            float mcaDistanceLimit,
            Team.Visibility teamVisibility,
            boolean sameTeam) {
        if (mode != NativeNameplateMode.FOLLOW_MCA || !hudVisible || !mcaShowNameTags) {
            return false;
        }
        if (!actorAlive || invisibleToViewer || isCameraOrRidingViewer || vanillaAlreadyRendered) {
            return false;
        }
        if (!teamAllowsVisibility(teamVisibility, sameTeam)) {
            return false;
        }
        float effectiveMax = Math.min(actorDiscrete ? MAX_DISCRETE_DISTANCE : MAX_VANILLA_DISTANCE,
                Math.max(1.0F, mcaDistanceLimit));
        return distanceSqr < (double) (effectiveMax * effectiveMax);
    }

    static boolean teamAllowsVisibility(Team.Visibility visibility, boolean sameTeam) {
        if (visibility == null) {
            return true;
        }
        return switch (visibility) {
            case ALWAYS -> true;
            case NEVER -> false;
            case HIDE_FOR_OTHER_TEAMS -> sameTeam;
            case HIDE_FOR_OWN_TEAM -> !sameTeam;
        };
    }

    /** Label anchor height above the visible actor's feet. */
    public static float labelHeight(float actorBbHeight) {
        return Math.max(0.5F, actorBbHeight) + 0.5F;
    }

    /**
     * Draws the supplemental canonical nameplate above a natively-rendered bridged {@code actor}
     * when MCA's visibility rules permit and the native renderer did not already draw one.
     */
    public static void maybeRender(Mob actor, EntityRenderer<?> renderer, float partialTick,
                                   PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        if (actor == null || renderer == null || poseStack == null || bufferSource == null) {
            return;
        }
        NativeNameplateMode mode = ConfigAccess.enumValue(
                McaMobCompatConfig.CLIENT.nativeNameplates, NativeNameplateMode.FOLLOW_MCA);
        if (mode != NativeNameplateMode.FOLLOW_MCA) {
            return;
        }
        ProxyPairs.Pair pair = ProxyPairs.clientPairOfActor(actor);
        if (pair == null) {
            return;
        }
        Villager identity = ProxyPairs.clientIdentityOf(actor.level(), pair);
        String identityName = identity == null ? "" : GuardProxy.personName(identity);
        Component rawName = resolveCanonicalName(
                actor.hasCustomName(),
                actor.hasCustomName() ? actor.getCustomName() : null,
                pair.enabled(),
                identityName);
        if (rawName == null) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Player viewer = mc.player;
        if (viewer == null || mc.level == null) {
            return;
        }
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        // If vanilla/GeckoLib already drew a custom name on this frame, never draw a second label.
        boolean vanillaAlreadyRendered = actor.hasCustomName()
                && (actor.isCustomNameVisible() || actor == dispatcher.crosshairPickEntity);

        Team actorTeam = actor.getTeam();
        Team.Visibility teamVis = actorTeam == null ? Team.Visibility.ALWAYS : actorTeam.getNameTagVisibility();
        boolean sameTeam = actorTeam != null && actorTeam.isAlliedTo(viewer.getTeam());

        boolean eligible = shouldRenderSupplementalLabel(
                mode,
                Minecraft.renderNames(),
                McaBinding.mcaShowNameTags(),
                actor.isAlive() && !actor.isRemoved(),
                actor.isInvisibleTo(viewer),
                actor == mc.getCameraEntity() || actor.getVehicle() == viewer,
                vanillaAlreadyRendered,
                dispatcher.distanceToSqr(actor),
                actor.isDiscrete(),
                McaBinding.mcaNameTagDistance(),
                teamVis,
                sameTeam);
        if (!eligible) {
            return;
        }

        Component formatted = PlayerTeam.formatNameForTeam(actorTeam, rawName);
        RenderNameTagEvent nameEvent = new RenderNameTagEvent(
                actor, formatted, renderer, poseStack, bufferSource, packedLight, partialTick);
        MinecraftForge.EVENT_BUS.post(nameEvent);
        if (nameEvent.getResult() == Event.Result.DENY || nameEvent.getContent() == null) {
            return;
        }
        drawBillboardNameTag(actor, nameEvent.getContent(), labelHeight(actor.getBbHeight()),
                poseStack, bufferSource, packedLight);
    }

    /** Shared billboard nameplate drawing used for both scaled MCA views and native-model characters. */
    public static void drawBillboardNameTag(LivingEntity actor, Component name, float yOffset,
                                            PoseStack poseStack, MultiBufferSource bufferSource,
                                            int packedLight) {
        if (actor == null || name == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        if (dispatcher.distanceToSqr(actor) > (double) (MAX_VANILLA_DISTANCE * MAX_VANILLA_DISTANCE)) {
            return;
        }
        boolean seeThrough = !actor.isDiscrete();
        int textY = "deadmau5".equals(name.getString()) ? -10 : 0;
        poseStack.pushPose();
        poseStack.translate(0.0F, yOffset, 0.0F);
        poseStack.mulPose(dispatcher.cameraOrientation());
        poseStack.scale(-0.025F, -0.025F, 0.025F);
        Matrix4f matrix = poseStack.last().pose();
        float bgAlpha = mc.options.getBackgroundOpacity(0.25F);
        int bgColor = (int) (bgAlpha * 255.0F) << 24;
        Font font = mc.font;
        float textX = (float) (-font.width(name) / 2);
        font.drawInBatch(name, textX, textY, 0x20FFFFFF, false, matrix, bufferSource,
                seeThrough ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.NORMAL, bgColor, packedLight);
        if (seeThrough) {
            font.drawInBatch(name, textX, textY, -1, false, matrix, bufferSource,
                    Font.DisplayMode.NORMAL, 0, packedLight);
        }
        poseStack.popPose();
    }
}
