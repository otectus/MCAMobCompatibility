package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.IllusionAppearanceMode;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.IllusionerRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Illusioner;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Draws native NPCs as their MCA persons, and decides what is drawn when something asks to draw a
 * hidden identity.
 *
 * <p><b>Three contexts, kept apart.</b>
 * <ul>
 *   <li><b>In the world</b>, an actor whose server says its character is drawn as MCA is drawn by
 *       MCA's own renderer, through its render view ({@link CharacterRenderViews}), in the actor's own
 *       pose ({@link NativePoseAdapter}): MCA's model, skin, face, hair, clothes, dyes, custom skin and
 *       genetic proportions, with the native actor's walk, swing, items, armour and mount. The native
 *       renderer is skipped for that frame; the dispatcher still draws the actor's one shadow and one
 *       fire, and any lead attached to the actor appears once (drawn natively by {@link MobRenderer} or
 *       replayed here when bypassed via {@code EntityRenderHook}).</li>
 *   <li><b>In a portrait</b> of the hidden identity -- MCA: Conversations' dialogue frame, MCA:
 *       Quests' quest menu -- the person is drawn as the person, posed as the screen posed the identity,
 *       wearing the actor's equipment. A native screen's portrait of the actor (Recruits' inventory) is
 *       simply the actor drawn as the person, posed as that screen posed it.</li>
 *   <li><b>MCA's editor</b> draws its own detached preview villagers, with the unsaved edits. They are
 *       never paired with anything and are left entirely to MCA.</li>
 * </ul>
 *
 * <p><b>Which context</b> is known without walking the call stack: entities drawn between the level
 * stages {@code AFTER_SKY} and {@code AFTER_ENTITIES} are the world's, and the flag is reset at the
 * start and end of every frame, so a mod that aborts a frame cannot leave it set. A hidden identity
 * drawn in the world is never drawn; outside the world it is drawn only while a screen is open.
 *
 * <p><b>Which entities</b> are actors and identities comes only from the server's explicit
 * association, matched by UUID and runtime id -- never from flags or nearness -- so a real villager an
 * operator made invisible still renders, and an ordinary MCA villager is never hidden.
 *
 * <p><b>A carried actor</b> (Carry On) is a copy its carrier's client makes from the carried entity's save data
 * and draws in the carrier's arms: never in the level, with the actor's UUID and a runtime id of its own. It is
 * matched to its character by that UUID alone, and only while it is not an entity of the level
 * ({@link ProxyPairs#clientPairOfCarried}); its person travels with the carrier, so it is drawn as the person.
 *
 * <p><b>Animations.</b> With {@code [rendering] animationBridge} and {@code [modules] betterMobCombat} on,
 * and Better Mob Combat (with Mob Player Animator) or Better Mob Combat - Reimagined installed, the view is lent
 * the actor's own animation state for world/actor draws ({@link AnimationBridge}), so weapon stances, swings,
 * combos, and ranged animations play cleanly on MCA's model.
 *
 * <p><b>Failure is visible, never invisible.</b> Until a view exists -- the identity has not arrived
 * on this client, the server draws this mod natively, the player turned it off or listed the actor's type
 * in {@code [rendering] nativeRenderTypes} -- the native renderer draws the actor. If MCA's renderer throws
 * for an actor type, that is logged once, the actor is drawn by its own renderer in that same frame, and that
 * type is drawn natively from then on.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CharacterRenderHandler {

    /** Re-entrancy guard: drawing a view fires this event again, for the view. */
    private static boolean substituting;

    /** Whether the level renderer is drawing the world's entities right now. */
    private static boolean inWorld;

    /** Actor types MCA's renderer failed for this session: drawn natively from then on. */
    private static final Set<EntityType<?>> FAILED = ConcurrentHashMap.newKeySet();

    /** Active detached view whose nameplate event is denied so overlays and nameplates run on the real actor instead. */
    private static Villager suppressedView;
    private static boolean suppressedNameTagReached;
    private static boolean suppressedViewPostReached;

    /** Active entity drawn inside a GUI portrait whose world nameplate must be suppressed. */
    private static LivingEntity portraitSuppressedEntity;

    /**
     * Bounded client-tick holdback ONLY when a pair has already arrived for a nearby actor and only its
     * tracked proxy entity packet is 1-2 ticks behind; never hides unpaired or distant (>64 block) actors.
     */
    private static final int PENDING_VIEW_HOLD_TICKS = 2;
    private static final double PROXY_TRACKING_HOLD_RANGE_SQR = 64.0D * 64.0D;

    /** White surrender flag cue drawn above natively-rendered surrendered actors whose models cannot raise arms. */
    private static final ResourceLocation SURRENDER_FLAG_TEXTURE =
            McaMobCompat.id("textures/gui/surrender_flag.png");

    /** World actor currently rendered as its MCA person on this frame, plus its partial tick. */
    private static LivingEntity currentWorldActor;
    private static float currentPartialTick;
    private static boolean postingMcaHooks;
    private static boolean lastNonLivingSubstituted;

    private CharacterRenderHandler() {
    }

    /** Returns the world actor currently substituted with its MCA view, or null outside world draws. */
    static LivingEntity currentRenderedActor() {
        return currentWorldActor;
    }

    /** Returns the active partial tick for the actor currently drawn as its MCA person. */
    static float currentPartialTick() {
        return currentPartialTick;
    }

    /** Clears per-session render failures so a reconnect or reload can retry MCA rendering. */
    public static void resetFailures() {
        FAILED.clear();
    }

    @SubscribeEvent
    public static void onStage(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            inWorld = true;
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            inWorld = false;
        }
    }

    @SubscribeEvent
    public static void onFrame(TickEvent.RenderTickEvent event) {
        inWorld = false;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderNameTagPre(RenderNameTagEvent event) {
        Entity entity = event.getEntity();
        if (suppressedView != null && entity == suppressedView) {
            // Suppress detached-view labels cleanly via event denial — NEVER mutate view health
            // or invisibility during rendering (health writes trigger client blood/hit trackers).
            suppressedNameTagReached = true;
            event.setResult(Event.Result.DENY);
            return;
        }
        if (!inWorld && portraitSuppressedEntity != null && entity == portraitSuppressedEntity) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderLiving(RenderLivingEvent.Pre<?, ?> event) {
        if (substituting) {
            return;
        }
        LivingEntity entity = event.getEntity();
        if (GuardProxy.isProxy(entity)) {
            // MCA's clothing, hair, face and skin layers ignore invisibility, so an invisible identity
            // would be a floating suit of clothes: the whole render is always cancelled.
            event.setCanceled(true);
            if (!inWorld && Minecraft.getInstance().screen != null) {
                portrait((Villager) entity, event);
            }
            return;
        }
        if (!(entity instanceof Mob actor)) {
            return;
        }
        if (actor instanceof net.minecraft.world.entity.monster.ZombieVillager zv && UndeadVisualBridge.handles(zv)) {
            substituting = true;
            try {
                if (UndeadVisualBridge.render(zv, event.getPartialTick(), event.getPoseStack(),
                        event.getMultiBufferSource(), event.getPackedLight())) {
                    event.setCanceled(true);
                    return;
                }
            } finally {
                substituting = false;
            }
        }
        boolean illusionDecoy = isIllusionerDecoyPass(actor, event.getRenderer());
        if (illusionDecoy) {
            if (FAILED.contains(actor.getType()) || ClientAppearancePolicy.shouldSkipAppearance(actor)) {
                return;
            }
        } else if (shouldSkipAppearance(actor)) {
            return;
        }
        ProxyPairs.Pair pair = resolveAppearancePair(actor);
        if (pair == null) {
            // Failure/delay is visible, never invisible: draw natively until the server's Pair arrives.
            return;
        }
        if (!pair.mcaAppearance()) {
            return;
        }
        Villager identity = ProxyPairs.clientIdentityOf(actor.level(), pair);
        Villager view = identity == null ? null : CharacterRenderViews.viewOf(identity, pair, actor);
        if (view == null) {
            if (inWorld && !illusionDecoy && actor.tickCount < PENDING_VIEW_HOLD_TICKS
                    && withinProxyTrackingHoldRange(actor)) {
                event.setCanceled(true);
            }
            return;
        }
        event.setCanceled(true);
        if (!draw(view, actor, actor, event, pair, illusionDecoy)) {
            drawNatively(actor, event);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        LivingEntity entity = event.getEntity();
        if (suppressedView != null && entity == suppressedView) {
            suppressedViewPostReached = true;
            return;
        }
        if (!inWorld || postingMcaHooks || substituting) {
            return;
        }
        if (entity instanceof Mob actor && !GuardProxy.isProxy(actor)
                && !(actor instanceof Illusioner && actor.isInvisible())) {
            NativeNameplates.maybeRender(actor, event.getRenderer(), event.getPartialTick(),
                    event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
            if (SurrenderPose.isSurrenderedActor(actor)) {
                renderSurrenderCue(actor, event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource());
            }
        }
    }

    /**
     * Draws saved actor and MCA identity views through the character's species layers and scale.
     * Both entities must be detached from the level. The caller sets their pose, equipment and transform.
     * This method has no server linkage and requires no live association or synthetic tracked entity.
     */
    public static boolean renderDetachedCharacter(LivingEntity body, LivingEntity identity, UUID character,
                                                  boolean roleOutfits, PoseStack poseStack,
                                                  MultiBufferSource buffers, int packedLight) {
        if (!(body instanceof Mob actor) || !(identity instanceof Villager view) || character == null
                || substituting || actor.level() != view.level() || shouldSkipAppearance(actor)) {
            return false;
        }
        ProxyPairs.Pair pair = new ProxyPairs.Pair(character, view.getUUID(), view.getId(),
                actor.getUUID(), actor.getId(), actor.level().dimension().location(), 0, 0, 0, false, true,
                (byte) 0, 0, false);
        String originalClothes = dev.otectus.mcamobcompat.mca.McaBinding.clothes(view).orElse(null);
        String outfit = originalClothes != null && roleOutfits
                && ConfigAccess.bool(McaMobCompatConfig.CLIENT.roleOutfits, true)
                && !TownsteadRenderBridge.usesAlternateRig(view)
                ? CharacterRenderViews.resolveRoleOutfit(actor, character) : null;
        if (outfit != null && !outfit.equals(originalClothes)) {
            dev.otectus.mcamobcompat.mca.McaBinding.setClothes(view, outfit);
        }
        substituting = true;
        poseStack.pushPose();
        AquaticRenderLayer.DrawState aquatic = AquaticRenderLayer.beginDraw(view, actor, pair);
        SpeciesRenderLayer.DrawState species = SpeciesRenderLayer.beginDraw(view, actor, pair);
        try {
            SpeciesRenderState.VisualScale scale = SpeciesRenderState.visualScale(actor);
            poseStack.scale(scale.x(), scale.y(), scale.z());
            var renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(view);
            renderer.render(view, view.getYRot(), 1.0F, poseStack, buffers, packedLight);
            return true;
        } finally {
            SpeciesRenderLayer.endDraw(species);
            AquaticRenderLayer.endDraw(aquatic);
            poseStack.popPose();
            substituting = false;
            if (outfit != null && !outfit.equals(originalClothes)) {
                dev.otectus.mcamobcompat.mca.McaBinding.setClothes(view, originalClothes);
            }
        }
    }

    /**
     * Handles bridged mobs rendered by non-{@link LivingEntityRenderer} renderers (such as GeckoLib's
     * {@code GeoEntityRenderer}), which never post {@link RenderLivingEvent.Pre}. Returns {@code true}
     * when this frame rendered (or intentionally held back) the actor so {@link EntityRenderDispatcher#render}
     * skips the native renderer.
     */
    public static boolean onRenderNonLivingMob(EntityRenderDispatcher dispatcher, Mob actor,
                                               double x, double y, double z, float yaw, float partialTick,
                                               PoseStack poseStack, MultiBufferSource bufferSource,
                                               int packedLight) {
        lastNonLivingSubstituted = false;
        if (substituting || dispatcher == null || actor == null || GuardProxy.isProxy(actor)
                || shouldSkipAppearance(actor)) {
            return false;
        }
        EntityRenderer<? super Mob> nativeRenderer = dispatcher.getRenderer(actor);
        if (nativeRenderer == null || nativeRenderer instanceof LivingEntityRenderer<?, ?>) {
            return false;
        }
        ProxyPairs.Pair pair = resolveAppearancePair(actor);
        if (pair == null) {
            return false;
        }
        if (!pair.mcaAppearance()) {
            return false;
        }
        Villager identity = ProxyPairs.clientIdentityOf(actor.level(), pair);
        Villager view = identity == null ? null : CharacterRenderViews.viewOf(identity, pair, actor);
        if (view == null) {
            boolean hold = inWorld && actor.tickCount < PENDING_VIEW_HOLD_TICKS && withinProxyTrackingHoldRange(actor);
            lastNonLivingSubstituted = hold;
            return hold;
        }
        boolean substituted = substituteRender(view, actor, actor, poseStack, bufferSource, partialTick, packedLight,
                nativeRenderer, dispatcher, x, y, z, yaw, pair, false);
        lastNonLivingSubstituted = substituted;
        return substituted;
    }

    /**
     * Renders native-model nameplates and surrender flag cues after non-{@link LivingEntityRenderer}
     * native draws (e.g. GeckoLib Ribbits, Guard Ribbits, Goblins, Sea Dwellers, and casters when
     * rendered natively).
     */
    public static void onPostRenderNonLivingMob(EntityRenderDispatcher dispatcher, Mob actor,
                                                double x, double y, double z, float partialTick,
                                                PoseStack poseStack, MultiBufferSource bufferSource,
                                                int packedLight) {
        boolean wasSubstituted = lastNonLivingSubstituted;
        lastNonLivingSubstituted = false;
        if (!inWorld || wasSubstituted || substituting || postingMcaHooks || dispatcher == null || actor == null
                || GuardProxy.isProxy(actor)) {
            return;
        }
        EntityRenderer<? super Mob> renderer = dispatcher.getRenderer(actor);
        if (renderer == null || renderer instanceof LivingEntityRenderer<?, ?>) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        try {
            NativeNameplates.maybeRender(actor, renderer, partialTick, poseStack, bufferSource, packedLight);
            if (SurrenderPose.isSurrenderedActor(actor)) {
                renderSurrenderCue(actor, partialTick, poseStack, bufferSource);
            }
        } finally {
            poseStack.popPose();
        }
    }

    /**
     * True only during vanilla {@link IllusionerRenderer}'s active mirror-decoy pass where vanilla
     * has already translated the pose stack to each decoy's interpolated offset and invoked
     * {@code super.render(...)}. Never bypasses general invisibility for any other mob.
     */
    static boolean isIllusionerDecoyPass(Mob actor, EntityRenderer<?> renderer) {
        return inWorld
                && actor instanceof Illusioner
                && actor.isInvisible()
                && renderer instanceof IllusionerRenderer
                && ConfigAccess.enumValue(McaMobCompatConfig.CLIENT.illusionAppearance,
                        IllusionAppearanceMode.FOLLOW_ACTOR) == IllusionAppearanceMode.FOLLOW_ACTOR;
    }

    private static boolean shouldSkipAppearance(Mob actor) {
        return actor.isInvisible() || FAILED.contains(actor.getType())
                || ClientAppearancePolicy.shouldSkipAppearance(actor);
    }

    private static boolean withinProxyTrackingHoldRange(Mob actor) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null || mc.gameRenderer.getMainCamera() == null) {
            return false;
        }
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        return cam.distanceToSqr(actor.getX(), actor.getY(), actor.getZ()) < PROXY_TRACKING_HOLD_RANGE_SQR;
    }

    private static ProxyPairs.Pair resolveAppearancePair(Mob actor) {
        ProxyPairs.Pair pair = ProxyPairs.clientPairOfActor(actor);
        return pair != null ? pair : ProxyPairs.clientPairOfCarried(actor);
    }

    /**
     * A screen is drawing the hidden identity: resolve the authoritative pair first (so delayed or
     * unloaded actors still honor the pair-only MCA fallback), then draw either the MCA person or
     * the visible native actor aligned to the portrait's head frame.
     */
    private static void portrait(Villager identity, RenderLivingEvent.Pre<?, ?> event) {
        ProxyPairs.Pair pair = ProxyPairs.clientPairOfIdentity(identity);
        Mob actor = pair != null ? ProxyPairs.clientGuardOf(identity) : GuardProxy.nearbyGuardOf(identity);
        if (pair == null && actor != null) {
            pair = ProxyPairs.clientPairOfActor(actor);
        }
        boolean allow = actor != null
                ? !FAILED.contains(actor.getType()) && ClientAppearancePolicy.shouldRenderAsMca(actor, pair)
                : pair != null && pair.mcaAppearance() && ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaAppearance, true);
        Villager view = allow ? CharacterRenderViews.viewOf(identity, pair, actor) : null;
        if (view != null) {
            if (!draw(view, actor != null ? actor : identity, identity, event, pair, false) && actor != null) {
                drawActorInsteadOf(identity, actor, event);
            }
        } else if (actor != null) {
            drawActorInsteadOf(identity, actor, event);
        }
    }

    /**
     * Draws the view with the actor's frame, through MCA's own renderer for it. False when MCA's renderer
     * failed, so the caller can draw the actor natively in the same frame instead of leaving a gap.
     */
    private static boolean draw(Villager view, LivingEntity actor, LivingEntity facing,
                                RenderLivingEvent.Pre<?, ?> event, ProxyPairs.Pair pair,
                                boolean illusionDecoy) {
        return substituteRender(view, actor, facing, event.getPoseStack(), event.getMultiBufferSource(),
                event.getPartialTick(), event.getPackedLight(), event.getRenderer(), null,
                0.0D, 0.0D, 0.0D, 0.0F, pair, illusionDecoy);
    }

    private static boolean substituteRender(Villager view, LivingEntity actor, LivingEntity facing,
                                            PoseStack poseStack, MultiBufferSource bufferSource,
                                            float partialTick, int packedLight,
                                            EntityRenderer<?> nativeRenderer, EntityRenderDispatcher dispatcher,
                                            double renderX, double renderY, double renderZ, float renderYaw,
                                            ProxyPairs.Pair pair, boolean illusionDecoy) {
        HumanoidModel<?> model = null;
        NativePoseAdapter.ArmState arms = null;
        AnimationBridge.Lease lease = null;
        AnimationBridge.ArmPoseContext previousArmPose = AnimationBridge.beginArmPose(view, actor);
        boolean drawn = false;
        Villager previousView = suppressedView;
        boolean previousReached = suppressedNameTagReached;
        boolean previousPostReached = suppressedViewPostReached;
        LivingEntity previousPortraitSuppressed = portraitSuppressedEntity;
        LivingEntity previousWorldActor = currentWorldActor;
        float previousPartialTick = currentPartialTick;
        boolean reachedNameTag = false;
        boolean portraitContext = !inWorld && facing != actor;
        SpeciesRenderState.VisualScale scale = SpeciesRenderState.visualScale(actor);
        boolean scaled = scale.isScaled();
        PortraitFraming.Transform portraitAlign = portraitContext
                ? PortraitFraming.forScaledMcaView(facing, actor, scale.y())
                : PortraitFraming.Transform.IDENTITY;
        substituting = true;
        suppressedView = view;
        suppressedNameTagReached = false;
        suppressedViewPostReached = false;
        if (portraitContext) {
            portraitSuppressedEntity = view;
        }
        currentWorldActor = facing == actor ? actor : null;
        currentPartialTick = partialTick;
        if (dispatcher == null) {
            poseStack.pushPose();
        }
        try {
            NativePoseAdapter.apply(actor, facing, view);
            if (illusionDecoy) {
                // Vanilla IllusionerRenderer already positioned this decoy copy and keeps the real
                // body hidden; clear invisibility on the detached view ONLY for this decoy draw.
                view.setInvisible(false);
            }
            if (portraitContext) {
                // Keep portraits upright and clean even if the real actor is sleeping/crouching/swimming/on fire.
                view.setInvisible(false);
                if (view.getPose() != Pose.STANDING) {
                    view.setPose(Pose.STANDING);
                }
                view.setShiftKeyDown(false);
                view.setSwimming(false);
                if (view.isPassenger()) {
                    view.stopRiding();
                }
            }
            EntityRenderer<? super Villager> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(view);
            if (!Hooks.armed(Hooks.MCA_MODEL_ANIMATION) && renderer instanceof LivingEntityRenderer<?, ?> living) {
                EntityModel<?> base = living.getModel();
                if (base instanceof HumanoidModel<?> humanoid) {
                    model = humanoid;
                    arms = NativePoseAdapter.poseArms(humanoid, actor);
                }
            }
            float yaw = Mth.lerp(partialTick, facing.yRotO, facing.getYRot());
            lease = facing == actor ? AnimationBridge.lend(actor, view) : null;
            boolean swimLean = dispatcher == null && facing == actor && actor instanceof Mob seaMob
                    && dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter.INSTANCE.supports(seaMob)
                    && (actor.isInWaterOrBubble() || actor.isSwimming()) && !actor.onGround();
            boolean applyTransform = scaled || !portraitAlign.isIdentity();
            if (applyTransform) {
                poseStack.pushPose();
                if (dispatcher != null) {
                    poseStack.translate(renderX, renderY, renderZ);
                }
                if (!portraitAlign.isIdentity()) {
                    poseStack.translate(0.0F, portraitAlign.translateY(), 0.0F);
                    poseStack.scale(portraitAlign.scale(), portraitAlign.scale(), portraitAlign.scale());
                }
                if (scaled) {
                    poseStack.scale(scale.x(), scale.y(), scale.z());
                }
            }
            if (swimLean) {
                float bodyYaw = Mth.rotLerp(partialTick, facing.yBodyRotO, facing.yBodyRot);
                float swimSpeed = Mth.clamp(actor.walkAnimation.speed(partialTick), 0.2F, 1.0F);
                poseStack.pushPose();
                poseStack.translate(0.0F, 0.85F, 0.0F);
                poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(-bodyYaw));
                poseStack.mulPose(com.mojang.math.Axis.XP.rotationDegrees(swimSpeed * 22.0F));
                poseStack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(bodyYaw));
                poseStack.translate(0.0F, -0.85F, 0.0F);
            }
            AquaticRenderLayer.DrawState previousAquatic = AquaticRenderLayer.beginDraw(view, actor, pair);
            SpeciesRenderLayer.DrawState previousSpecies = SpeciesRenderLayer.beginDraw(view, actor, pair);
            try {
                if (dispatcher != null) {
                    double drawX = applyTransform ? 0.0D : renderX;
                    double drawY = applyTransform ? 0.0D : renderY;
                    double drawZ = applyTransform ? 0.0D : renderZ;
                    dispatcher.render(view, drawX, drawY, drawZ, renderYaw, partialTick,
                            poseStack, bufferSource, packedLight);
                } else {
                    renderer.render(view, yaw, partialTick, poseStack, bufferSource, packedLight);
                }
            } finally {
                SpeciesRenderLayer.endDraw(previousSpecies);
                AquaticRenderLayer.endDraw(previousAquatic);
                if (swimLean) {
                    poseStack.popPose();
                }
                if (applyTransform) {
                    poseStack.popPose();
                }
            }
            // If another client mod silently cancelled RenderLivingEvent.Pre on our detached view,
            // fall back to native rendering instead of leaving the real actor invisible.
            drawn = !(renderer instanceof LivingEntityRenderer<?, ?>) || suppressedViewPostReached;
            reachedNameTag = suppressedNameTagReached;
        } catch (RuntimeException failure) {
            if (FAILED.add(actor.getType())) {
                McaMobCompat.LOGGER.warn("MCA's renderer failed for {}; drawing it with its own renderer from now on.",
                        EntityType.getKey(actor.getType()), failure);
            }
        } finally {
            suppressedView = previousView;
            suppressedNameTagReached = previousReached;
            suppressedViewPostReached = previousPostReached;
            portraitSuppressedEntity = previousPortraitSuppressed;
            currentWorldActor = previousWorldActor;
            currentPartialTick = previousPartialTick;
            if (lease != null) {
                lease.restore();
            }
            AnimationBridge.endArmPose(previousArmPose);
            if (model != null) {
                NativePoseAdapter.restoreArms(model, arms);
            }
            AnimationBridge.resetSetupDepth();
            if (dispatcher == null) {
                poseStack.popPose();
            }
            substituting = false;
        }
        if (drawn && inWorld && facing == actor && !illusionDecoy) {
            postActorWorldHooks(view, actor, nativeRenderer, poseStack, bufferSource, packedLight,
                    partialTick, reachedNameTag, scaled, scale.y(), dispatcher != null, renderX, renderY, renderZ, pair);
        }
        return drawn;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void postActorWorldHooks(Villager view, LivingEntity actor, EntityRenderer<?> renderer,
                                            PoseStack poseStack, MultiBufferSource bufferSource,
                                            int packedLight, float partialTick, boolean reachedNameTag,
                                            boolean scaledView, float scaleY,
                                            boolean translateToEntity, double renderX, double renderY, double renderZ,
                                            ProxyPairs.Pair pair) {
        if (reachedNameTag) {
            boolean socialEnabled = pair == null || pair.enabled();
            Component name = NativeNameplates.resolveCanonicalName(
                    actor.hasCustomName(),
                    actor.hasCustomName() ? actor.getCustomName() : null,
                    socialEnabled,
                    view.getCustomName() == null ? "" : view.getCustomName().getString());
            if (name != null) {
                Component formatted = net.minecraft.world.scores.PlayerTeam.formatNameForTeam(actor.getTeam(), name);
                if (translateToEntity) {
                    poseStack.pushPose();
                    poseStack.translate(renderX, renderY, renderZ);
                }
                try {
                    RenderNameTagEvent nameEvent = new RenderNameTagEvent(actor, formatted, renderer,
                            poseStack, bufferSource, packedLight, partialTick);
                    MinecraftForge.EVENT_BUS.post(nameEvent);
                    if (nameEvent.getResult() != Event.Result.DENY && nameEvent.getContent() != null) {
                        float tagY = scaledView
                                ? Math.max(actor.getBbHeight(), view.getBbHeight() * scaleY) + 0.45F
                                : NativeNameplates.labelHeight(actor.getBbHeight());
                        NativeNameplates.drawBillboardNameTag(actor, nameEvent.getContent(), tagY,
                                poseStack, bufferSource, packedLight);
                    }
                } finally {
                    if (translateToEntity) {
                        poseStack.popPose();
                    }
                }
            }
        }
        if (renderer instanceof LivingEntityRenderer living) {
            boolean previousHooks = postingMcaHooks;
            postingMcaHooks = true;
            try {
                NativePoseAdapter.preservingRotations(actor, () ->
                        MinecraftForge.EVENT_BUS.post(new RenderLivingEvent.Post(actor, living, partialTick,
                                poseStack, bufferSource, packedLight)));
            } finally {
                postingMcaHooks = previousHooks;
            }
        }
        if (actor instanceof Mob mob && (translateToEntity || !(renderer instanceof MobRenderer<?, ?>))) {
            Entity leashHolder = mob.getLeashHolder();
            if (leashHolder != null) {
                if (translateToEntity) {
                    poseStack.pushPose();
                    poseStack.translate(renderX, renderY, renderZ);
                }
                try {
                    renderActorLeash(mob, leashHolder, partialTick, poseStack, bufferSource);
                } finally {
                    if (translateToEntity) {
                        poseStack.popPose();
                    }
                }
            }
        }
    }

    private static void renderSurrenderCue(Mob actor, float partialTick,
                                           PoseStack poseStack, MultiBufferSource bufferSource) {
        Minecraft mc = Minecraft.getInstance();
        EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
        if (dispatcher.distanceToSqr(actor) > 4096.0D) {
            return;
        }
        float bob = Mth.sin((actor.tickCount + partialTick) * 0.1F) * 0.05F;
        float yOffset = actor.getBbHeight() + (actor.hasCustomName() ? 0.85F : 0.55F) + bob;
        float half = 0.28F;
        poseStack.pushPose();
        poseStack.translate(0.0F, yOffset, 0.0F);
        poseStack.mulPose(dispatcher.cameraOrientation());
        PoseStack.Pose last = poseStack.last();
        Matrix4f poseMatrix = last.pose();
        Matrix3f normalMatrix = last.normal();
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.entityCutoutNoCull(SURRENDER_FLAG_TEXTURE));
        consumer.vertex(poseMatrix, -half, -half, 0.0F).color(255, 255, 255, 255).uv(0.0F, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normalMatrix, 0.0F, 1.0F, 0.0F).endVertex();
        consumer.vertex(poseMatrix, half, -half, 0.0F).color(255, 255, 255, 255).uv(1.0F, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normalMatrix, 0.0F, 1.0F, 0.0F).endVertex();
        consumer.vertex(poseMatrix, half, half, 0.0F).color(255, 255, 255, 255).uv(1.0F, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normalMatrix, 0.0F, 1.0F, 0.0F).endVertex();
        consumer.vertex(poseMatrix, -half, half, 0.0F).color(255, 255, 255, 255).uv(0.0F, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(normalMatrix, 0.0F, 1.0F, 0.0F).endVertex();
        poseStack.popPose();
    }

    private static void renderActorLeash(Mob actor, Entity leashHolder, float partialTick,
                                         PoseStack poseStack, MultiBufferSource bufferSource) {
        poseStack.pushPose();
        Vec3 holderPos = leashHolder.getRopeHoldPosition(partialTick);
        double angle = (double) (Mth.lerp(partialTick, actor.yBodyRotO, actor.yBodyRot) * ((float) Math.PI / 180.0F))
                + (Math.PI / 2.0D);
        Vec3 offset = actor.getLeashOffset(partialTick);
        double cosOffset = Math.cos(angle) * offset.z + Math.sin(angle) * offset.x;
        double sinOffset = Math.sin(angle) * offset.z - Math.cos(angle) * offset.x;
        double startX = Mth.lerp(partialTick, actor.xo, actor.getX()) + cosOffset;
        double startY = Mth.lerp(partialTick, actor.yo, actor.getY()) + offset.y;
        double startZ = Mth.lerp(partialTick, actor.zo, actor.getZ()) + sinOffset;
        poseStack.translate(cosOffset, offset.y, sinOffset);
        float dx = (float) (holderPos.x - startX);
        float dy = (float) (holderPos.y - startY);
        float dz = (float) (holderPos.z - startZ);
        VertexConsumer consumer = bufferSource.getBuffer(RenderType.leash());
        Matrix4f matrix = poseStack.last().pose();
        float invHoriz = Mth.invSqrt(dx * dx + dz * dz) * 0.025F / 2.0F;
        float offsetX = dz * invHoriz;
        float offsetZ = dx * invHoriz;
        BlockPos actorEye = BlockPos.containing(actor.getEyePosition(partialTick));
        BlockPos holderEye = BlockPos.containing(leashHolder.getEyePosition(partialTick));
        int actorBlockLight = actor.isOnFire() ? 15 : actor.level().getBrightness(LightLayer.BLOCK, actorEye);
        int holderBlockLight = leashHolder.isOnFire() ? 15 : leashHolder.level().getBrightness(LightLayer.BLOCK, holderEye);
        int actorSkyLight = actor.level().getBrightness(LightLayer.SKY, actorEye);
        int holderSkyLight = leashHolder.level().getBrightness(LightLayer.SKY, holderEye);
        for (int step = 0; step <= 24; step++) {
            addLeashVertexPair(consumer, matrix, dx, dy, dz, actorBlockLight, holderBlockLight,
                    actorSkyLight, holderSkyLight, 0.025F, 0.025F, offsetX, offsetZ, step, false);
        }
        for (int step = 24; step >= 0; step--) {
            addLeashVertexPair(consumer, matrix, dx, dy, dz, actorBlockLight, holderBlockLight,
                    actorSkyLight, holderSkyLight, 0.025F, 0.0F, offsetX, offsetZ, step, true);
        }
        poseStack.popPose();
    }

    private static void addLeashVertexPair(VertexConsumer consumer, Matrix4f matrix,
                                           float dx, float dy, float dz,
                                           int actorBlockLight, int holderBlockLight,
                                           int actorSkyLight, int holderSkyLight,
                                           float thickness, float yOffset,
                                           float offsetX, float offsetZ,
                                           int step, boolean reverse) {
        float progress = (float) step / 24.0F;
        int blockLight = (int) Mth.lerp(progress, (float) actorBlockLight, (float) holderBlockLight);
        int skyLight = (int) Mth.lerp(progress, (float) actorSkyLight, (float) holderSkyLight);
        int packedLight = LightTexture.pack(blockLight, skyLight);
        float shade = step % 2 == (reverse ? 1 : 0) ? 0.7F : 1.0F;
        float r = 0.5F * shade;
        float g = 0.4F * shade;
        float b = 0.3F * shade;
        float x = dx * progress;
        float y = dy > 0.0F
                ? dy * progress * progress
                : dy - dy * (1.0F - progress) * (1.0F - progress);
        float z = dz * progress;
        consumer.vertex(matrix, x - offsetX, y + yOffset, z + offsetZ).color(r, g, b, 1.0F).uv2(packedLight).endVertex();
        consumer.vertex(matrix, x + offsetX, y + thickness - yOffset, z - offsetZ).color(r, g, b, 1.0F).uv2(packedLight).endVertex();
    }

    /**
     * Draws the actor with its own renderer, in this frame, after MCA's renderer failed for it: the frame's
     * event was already cancelled, so without this the actor would be missing for a frame.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void drawNatively(LivingEntity actor, RenderLivingEvent.Pre<?, ?> event) {
        substituting = true;
        try {
            LivingEntityRenderer renderer = event.getRenderer();
            float yaw = Mth.lerp(event.getPartialTick(), actor.yRotO, actor.getYRot());
            renderer.render(actor, yaw, event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(),
                    event.getPackedLight());
        } catch (RuntimeException failure) {
            McaMobCompat.debug("Could not draw {} natively either: {}", actor.getUUID(), failure.toString());
        } finally {
            substituting = false;
        }
    }

    /**
     * Draws the native actor where the identity was about to be drawn in a GUI portrait, aligned
     * to the portrait's head/eye frame with pose isolation (standing upright even if sleeping,
     * sitting, crouching, or swimming in the world) and full state restoration in {@code finally}.
     */
    private static void drawActorInsteadOf(LivingEntity proxy, Mob guard, RenderLivingEvent.Pre<?, ?> event) {
        float yBodyRot = guard.yBodyRot;
        float yBodyRotO = guard.yBodyRotO;
        float yHeadRot = guard.yHeadRot;
        float yHeadRotO = guard.yHeadRotO;
        float yRot = guard.getYRot();
        float yRotO = guard.yRotO;
        float xRot = guard.getXRot();
        float xRotO = guard.xRotO;
        Pose savedPose = guard.getPose();
        boolean savedShift = guard.isShiftKeyDown();
        boolean savedSwim = guard.isSwimming();
        boolean savedNameVisible = guard.isCustomNameVisible();
        LivingEntity previousPortraitSuppressed = portraitSuppressedEntity;

        PortraitFraming.Transform align = PortraitFraming.forNativeActor(proxy, guard);
        substituting = true;
        portraitSuppressedEntity = guard;
        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        try {
            if (!align.isIdentity()) {
                poseStack.translate(0.0F, align.translateY(), 0.0F);
                poseStack.scale(align.scale(), align.scale(), align.scale());
            }
            guard.yBodyRot = proxy.yBodyRot;
            guard.yBodyRotO = proxy.yBodyRotO;
            guard.yHeadRot = proxy.yHeadRot;
            guard.yHeadRotO = proxy.yHeadRotO;
            guard.setYRot(proxy.getYRot());
            guard.yRotO = proxy.yRotO;
            guard.setXRot(proxy.getXRot());
            guard.xRotO = proxy.xRotO;
            if (savedPose != Pose.STANDING) {
                guard.setPose(Pose.STANDING);
            }
            if (savedShift) {
                guard.setShiftKeyDown(false);
            }
            if (savedSwim) {
                guard.setSwimming(false);
            }
            if (savedNameVisible) {
                guard.setCustomNameVisible(false);
            }

            EntityRenderer<? super Mob> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(guard);
            renderer.render(guard, 0.0F, event.getPartialTick(), poseStack,
                    event.getMultiBufferSource(), event.getPackedLight());
        } catch (RuntimeException e) {
            McaMobCompat.debug("Could not draw actor {} in place of its identity: {}", guard.getUUID(), e.toString());
        } finally {
            poseStack.popPose();
            portraitSuppressedEntity = previousPortraitSuppressed;
            substituting = false;
            guard.yBodyRot = yBodyRot;
            guard.yBodyRotO = yBodyRotO;
            guard.yHeadRot = yHeadRot;
            guard.yHeadRotO = yHeadRotO;
            guard.setYRot(yRot);
            guard.yRotO = yRotO;
            guard.setXRot(xRot);
            guard.xRotO = xRotO;
            if (guard.getPose() != savedPose) {
                guard.setPose(savedPose);
            }
            if (guard.isShiftKeyDown() != savedShift) {
                guard.setShiftKeyDown(savedShift);
            }
            if (guard.isSwimming() != savedSwim) {
                guard.setSwimming(savedSwim);
            }
            if (guard.isCustomNameVisible() != savedNameVisible) {
                guard.setCustomNameVisible(savedNameVisible);
            }
        }
    }
}
