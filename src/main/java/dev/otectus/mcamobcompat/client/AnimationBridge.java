package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatModule;
import dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule;
import dev.otectus.mcamobcompat.integration.mobplayeranimator.MobPlayerAnimatorModule;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * {@code [rendering] animationBridge}: bridges combat, pose, and ranged animations from both
 * <b>Better Mob Combat</b> (via <b>Mob Player Animator</b>) and <b>Better Mob Combat - Reimagined</b>
 * onto MCA villagers and bridged actors drawn as MCA persons.
 *
 * <p><b>State leasing.</b> Detached MCA render views are never added to the level and never ticked.
 * When drawing an actor as its MCA person in the world (or in an actor-facing screen), the actor's
 * animation stack, applier, weapon pose substacks, timing/hand flags, and Reimagined ranged release
 * state are temporarily lent to the view for the single draw call and restored in {@code finally}.
 *
 * <p><b>MCA model compatibility.</b> MCA's villager models extend {@link HumanoidModel} with
 * {@code breasts}, outer {@code *wear} clothing layers, child/gender proportions, and panic arm
 * overrides. The helpers invoked from {@code McaModelAnimationHook} preserve active combat arms,
 * keep mounted riders seated and child heads anchored, align female breast parts with torso turns,
 * resynchronize {@code *wear} overlays before clothing/skin/armor layers copy them, and propagate
 * PlayerAnimator limb/body bends when custom weapon animations bend parts.
 *
 * <p>No foreign types are statically linked; every optional-mod field, class, and method is looked
 * up reflectively by string name in this top-level class alone.
 */
public final class AnimationBridge {

    private static final String[] MPA_REQUIRED_FIELDS = {
            "bettermobcombat$modAnimationData",
            "bettermobcombat$animationStack",
            "bettermobcombat$animationApplier"
    };

    private static final String[] MPA_OPTIONAL_FIELDS = {
            "bettermobcombat$attackAnimation",
            "bettermobcombat$mainHandBodyPose",
            "bettermobcombat$mainHandItemPose",
            "bettermobcombat$offHandBodyPose",
            "bettermobcombat$offHandItemPose"
    };

    private static final String[] BMCR_REQUIRED_FIELDS = {
            "bmc$associatedAnimations",
            "bmc$animationStack",
            "bmc$animationApplier"
    };

    private static final String[] BMCR_OPTIONAL_REF_FIELDS = {
            "bmc$mainHandItemPose",
            "bmc$mainHandBodyPose",
            "bmc$offHandItemPose",
            "bmc$offHandBodyPose",
            "bmc$attackAnimation"
    };

    private static final String[] BMCR_OPTIONAL_PRIMITIVE_FIELDS = {
            "bmc$renderPartialTick",
            "bmc$attackVisualTicks",
            "bmc$twoHandedAttack",
            "bmc$offHandAttack",
            "bmc$weaponBodyPoseActive",
            "bmc$twoHandedWeaponPoseActive"
    };

    private static final float SITTING_LEG_X = -1.4137167F;
    private static final float SITTING_LEG_Y = 0.31415927F;
    private static final float SITTING_LEG_Z = 0.07853982F;
    private static final float CHILD_HEAD_MIN_Y = -1.5F;
    private static final float CHILD_HEAD_MAX_Y = 2.0F;

    private static final ThreadLocal<SetupSnapshot> SETUP_SNAPSHOT =
            ThreadLocal.withInitial(SetupSnapshot::new);
    private static final ThreadLocal<RenderOverride> RENDER_OVERRIDE =
            ThreadLocal.withInitial(RenderOverride::new);
    private static final ThreadLocal<ArmPoseContext> ARM_POSE_CONTEXT = new ThreadLocal<>();
    private static final Map<Class<?>, McaModelLayout> MODEL_LAYOUTS = new ConcurrentHashMap<>();

    private static volatile boolean bound;
    private static volatile boolean hasBackend;
    private static volatile boolean testBound;
    private static volatile boolean failed;

    // Leased fields on Mob (union of active backends)
    private static Field[] leasedFields = new Field[0];
    private static Field mpaApplierField;
    private static Field bmcrApplierField;
    private static Field bmcrAttackVisualTicksField;
    private static Field bmcrWeaponBodyPoseActiveField;
    private static Map<Object, Object> rangedReleaseStates;

    // PlayerAnimator reflective handles (optional)
    private static Method paIsBendEnabled;
    private static Method paProcessorIsActive;
    private static Method paProcessorGetBend;
    private static Method paMutableGetEmoteSupplier;
    private static Method paSupplierGet;
    private static Object bendHelperInstance;
    private static Method bendHelperInitBend;
    private static Method bendHelperBend;
    private static Method bendHelperRotateMatrixStack;
    private static Method upperPartIsUpper;
    private static Method upperPartSetUpper;
    private static Method pairGetLeft;
    private static Method pairGetRight;
    private static Constructor<?> pairCtor;

    private AnimationBridge() {
    }

    /** Whether the animation bridge is enabled in config and has not failed this session. */
    public static boolean isEnabled() {
        if (failed) {
            return false;
        }
        if (!testBound
                && !IntegrationModule.isModLoaded(ModIds.MOB_PLAYER_ANIMATOR)
                && !IntegrationModule.isModLoaded(ModIds.BETTER_MOB_COMBAT)
                && !IntegrationModule.isModLoaded(ModIds.BETTER_MOB_COMBAT_REIMAGINED)) {
            return false;
        }
        return ConfigAccess.bool(McaMobCompatConfig.COMMON.betterMobCombatModule, true)
                && ConfigAccess.bool(McaMobCompatConfig.CLIENT.animationBridge, true);
    }

    /** Whether the bridge is active and bound to at least one combat animation backend. */
    public static boolean active() {
        return isEnabled() && ensureBound();
    }

    /**
     * Lends the actor's combat animation state to {@code view} for a single render pass.
     * Returns a {@link Lease} to restore afterwards, or {@code null} when nothing was lent.
     */
    static Lease lend(LivingEntity actor, Mob view) {
        if (!(actor instanceof Mob mob) || mob == view || !shouldAnimateEntity(actor)
                || SurrenderPose.isSurrenderedActor(actor)) {
            return null;
        }
        return lendObjects(mob, view);
    }

    static Lease lendObjectsForTest(Object actor, Object view) {
        if (actor == null || view == null || actor == view) {
            return null;
        }
        return lendObjects(actor, view);
    }

    private static Lease lendObjects(Object actor, Object view) {
        if (!isEnabled() || !ensureBound()) {
            return null;
        }
        Field[] fields = leasedFields;
        Map<Object, Object> releaseMap = rangedReleaseStates;
        if (fields.length == 0 && releaseMap == null) {
            return null;
        }
        Object[] own = new Object[fields.length];
        int lent = 0;
        boolean lentRanged = false;
        Object prevViewRelease = null;
        try {
            for (; lent < fields.length; lent++) {
                Field field = fields[lent];
                own[lent] = field.get(view);
                field.set(view, field.get(actor));
            }
            if (releaseMap != null) {
                Object actorRelease = releaseMap.get(actor);
                if (actorRelease != null) {
                    prevViewRelease = releaseMap.put(view, actorRelease);
                    lentRanged = true;
                }
            }
            return new Lease(view, fields, own, releaseMap, lentRanged, prevViewRelease);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            new Lease(view, fields, own, releaseMap, lentRanged, prevViewRelease).restore(lent);
            disable(failure);
            return null;
        }
    }

    /** Whether {@code entity} currently has an active combat or weapon pose animation. */
    public static boolean isAnimating(LivingEntity entity) {
        if (!shouldAnimateEntity(entity)) {
            return false;
        }
        return isObjectAnimating(entity);
    }

    static boolean isObjectAnimatingForTest(Object entity) {
        return isObjectAnimating(entity);
    }

    private static boolean isObjectAnimating(Object entity) {
        if (entity == null || !isEnabled() || !ensureBound()) {
            return false;
        }
        try {
            if (isApplierActive(mpaApplierField, entity)) {
                return true;
            }
            if (isApplierActive(bmcrApplierField, entity)) {
                return true;
            }
            if (bmcrAttackVisualTicksField != null && bmcrAttackVisualTicksField.getInt(entity) > 0) {
                return true;
            }
            if (bmcrWeaponBodyPoseActiveField != null && bmcrWeaponBodyPoseActiveField.getBoolean(entity)) {
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
        }
        return false;
    }

    private static boolean isApplierActive(Field applierField, Object entity) throws ReflectiveOperationException {
        if (applierField == null || paProcessorIsActive == null) {
            return false;
        }
        Object applier = applierField.get(entity);
        return applier != null && Boolean.TRUE.equals(paProcessorIsActive.invoke(applier));
    }

    /** Skips combat animations when sleeping or dying so MCA/vanilla poses take priority. */
    static boolean shouldAnimateEntity(LivingEntity entity) {
        return entity != null && entity.getPose() != Pose.SLEEPING && entity.deathTime <= 0;
    }

    /**
     * Initializes PlayerAnimator bend mutators and upper-part markers on MCA's {@code *wear}
     * and {@code breasts} parts when PlayerAnimator is present.
     */
    public static void initMcaModelBends(Object model) {
        if (model == null || !isEnabled() || !ensureBound()
                || bendHelperInstance == null || bendHelperInitBend == null) {
            return;
        }
        McaModelLayout layout = layoutOf(model.getClass());
        safeInitBend(layout.bodyWear(model), Direction.DOWN);
        safeInitBend(layout.leftArmwear(model), Direction.UP);
        safeInitBend(layout.rightArmwear(model), Direction.UP);
        safeInitBend(layout.leftLegwear(model), Direction.UP);
        safeInitBend(layout.rightLegwear(model), Direction.UP);
        safeSetUpperPart(layout.leftArmwear(model));
        safeSetUpperPart(layout.rightArmwear(model));
        safeSetUpperPart(layout.breasts(model));
        safeSetUpperPart(layout.breastsWear(model));
    }

    /**
     * Registers {@code (view, actor)} for the duration of one MCA renderer pass so
     * {@link #onPostPrepareMobModel} re-applies {@link NativePoseAdapter#poseArms} after MCA's own
     * {@code prepareMobModel#updateArmPoses} reset on the exact active model instance (including
     * MCA 7.8.1+ slim/wide swaps) and {@link #endArmPose} restores that exact instance afterwards.
     */
    static ArmPoseContext beginArmPose(LivingEntity view, LivingEntity actor) {
        ArmPoseContext previous = ARM_POSE_CONTEXT.get();
        if (view != null && actor != null) {
            ARM_POSE_CONTEXT.set(new ArmPoseContext(view, actor));
        } else {
            ARM_POSE_CONTEXT.remove();
        }
        return previous;
    }

    /** Restores the model posed during {@link #beginArmPose} and reinstates any outer context. */
    static void endArmPose(ArmPoseContext previous) {
        ArmPoseContext current = ARM_POSE_CONTEXT.get();
        if (current != null && current.posedModel != null) {
            NativePoseAdapter.restoreArms(current.posedModel, current.savedArms);
            current.posedModel = null;
            current.savedArms = null;
        }
        if (previous == null) {
            ARM_POSE_CONTEXT.remove();
        } else {
            ARM_POSE_CONTEXT.set(previous);
        }
    }

    /**
     * Re-applies {@link NativePoseAdapter#poseArms} on the active MCA model immediately after MCA's
     * {@code prepareMobModel} (whose {@code updateArmPoses} unconditionally resets arm poses to
     * {@code EMPTY}). Only affects detached views leased through {@link #beginArmPose}; ordinary MCA
     * villagers are untouched.
     */
    public static void onPostPrepareMobModel(HumanoidModel<?> model, LivingEntity entity) {
        if (model == null || entity == null) {
            return;
        }
        ArmPoseContext ctx = ARM_POSE_CONTEXT.get();
        if (ctx == null || ctx.view != entity || ctx.actor == null) {
            return;
        }
        if (ctx.posedModel != null && ctx.posedModel != model) {
            NativePoseAdapter.restoreArms(ctx.posedModel, ctx.savedArms);
            ctx.posedModel = null;
            ctx.savedArms = null;
        }
        NativePoseAdapter.ArmState previous = NativePoseAdapter.poseArms(model, ctx.actor);
        if (ctx.posedModel == null) {
            ctx.posedModel = model;
            ctx.savedArms = previous;
        }
        ctx.posed = true;
    }

    /**
     * Tracks nested {@code setupAnim} entry on MCA villager models so overrides fire once at outermost
     * exit, and applies {@link #onPostPrepareMobModel} as a fallback if {@code prepareMobModel} did
     * not run on {@code model} prior to {@code setupAnim}.
     */
    public static void onEnterMcaSetupAnim(HumanoidModel<?> model, LivingEntity entity) {
        SETUP_SNAPSHOT.get().setupDepth++;
        ArmPoseContext ctx = ARM_POSE_CONTEXT.get();
        if (ctx != null && !ctx.posed && ctx.view == entity) {
            onPostPrepareMobModel(model, entity);
        }
    }

    /** Tracks nested {@code setupAnim} entry on MCA villager models so overrides fire once at outermost exit. */
    public static void onEnterMcaSetupAnim() {
        SETUP_SNAPSHOT.get().setupDepth++;
    }

    /** Clears thread-local {@code setupAnim} nesting state after a substituted character render completes. */
    public static void resetSetupDepth() {
        SetupSnapshot snapshot = SETUP_SNAPSHOT.get();
        snapshot.setupDepth = 0;
        snapshot.clear();
        RENDER_OVERRIDE.get().clear();
    }

    public static void onPostSuperSetupAnim(HumanoidModel<?> model, LivingEntity entity) {
        SetupSnapshot snapshot = SETUP_SNAPSHOT.get();
        snapshot.clear();
        if (model == null) {
            return;
        }
        LivingEntity worldActor = CharacterRenderHandler.currentRenderedActor();
        boolean worldUsable = worldActor != null && shouldAnimateEntity(worldActor);
        boolean surrendered = worldUsable && SurrenderPose.isSurrenderedActor(worldActor);
        boolean goetyPose = worldUsable && !surrendered
                && (GoetyActorState.hasCustomActionAnimation(worldActor)
                    || GoetyActorState.hasReadyStance(worldActor));
        boolean bmc = !surrendered && !goetyPose && isAnimating(entity);
        boolean worldEligible = !surrendered && !bmc && worldUsable;
        boolean casting = worldEligible && !goetyPose && isActorCastingSpell(worldActor);

        ArtificeGunPose.Kind gunKind = null;
        HumanoidArm gunArm = null;
        boolean gunReloading = false;
        float gunReloadPercent = 0.0F;
        boolean gunBayonet = false;
        boolean gunScoping = false;
        if (worldEligible && !goetyPose) {
            InteractionHand gunHand = null;
            ItemStack mainStack = worldActor.getMainHandItem();
            gunKind = ArtificeGunPose.kindOf(NativePoseAdapter.customArmPose(worldActor, InteractionHand.MAIN_HAND));
            if (gunKind != null) {
                gunHand = InteractionHand.MAIN_HAND;
            } else {
                gunKind = ArtificeGunPose.kindOf(NativePoseAdapter.customArmPose(worldActor, InteractionHand.OFF_HAND));
                if (gunKind != null) {
                    gunHand = InteractionHand.OFF_HAND;
                }
            }
            if (gunHand != null) {
                ItemStack gunStack = gunHand == InteractionHand.MAIN_HAND ? mainStack : worldActor.getOffhandItem();
                gunArm = gunHand == InteractionHand.MAIN_HAND
                        ? worldActor.getMainArm() : worldActor.getMainArm().getOpposite();
                gunReloading = ArtificeGunPose.isReloading(gunStack);
                if (gunReloading) {
                    gunReloadPercent = ArtificeGunPose.reloadPercent(gunStack, CharacterRenderHandler.currentPartialTick());
                } else {
                    gunBayonet = ArtificeGunPose.hasBayonetUsePose(worldActor, gunHand, gunStack);
                    gunScoping = !gunBayonet && ArtificeGunPose.hasScopingUsePose(worldActor, gunHand, gunStack);
                }
            }
        }

        boolean customArm = gunKind != null || (worldEligible && hasCustomArmPose(worldActor));
        if (!surrendered && !bmc && !goetyPose && !casting && !customArm) {
            return;
        }
        snapshot.active = true;
        snapshot.surrendered = surrendered;
        snapshot.casting = casting;
        snapshot.goetyActor = goetyPose ? worldActor : null;
        snapshot.gunActor = gunKind != null ? worldActor : null;
        snapshot.gunKind = gunKind;
        snapshot.gunArm = gunArm;
        snapshot.gunReloading = gunReloading;
        snapshot.gunReloadPercent = gunReloadPercent;
        snapshot.gunBayonet = gunBayonet;
        snapshot.gunScoping = gunScoping;
        snapshot.leftX = model.leftArm.xRot;
        snapshot.leftY = model.leftArm.yRot;
        snapshot.leftZ = model.leftArm.zRot;
        snapshot.rightX = model.rightArm.xRot;
        snapshot.rightY = model.rightArm.yRot;
        snapshot.rightZ = model.rightArm.zRot;
        snapshot.riding = bmc && model.riding && entity != null && entity.isPassenger();
    }

    /**
     * Finishes MCA's {@code setupAnim} when a combat animation, firearm aim, Goety ability pose, or
     * spellcasting pose is active: restores arm rotations clobbered by MCA panic waving, applies Goety,
     * Artifice firearm, or spellcasting poses after animation packs, keeps mounted legs seated, anchors
     * child heads, and aligns female breast and {@code *wear} geometry.
     */
    public static void onPostMcaSetupAnim(HumanoidModel<?> model, LivingEntity entity,
                                            float netHeadYaw, float headPitch) {
        SetupSnapshot snapshot = SETUP_SNAPSHOT.get();
        if (snapshot.setupDepth > 0 && --snapshot.setupDepth > 0) {
            return;
        }
        RENDER_OVERRIDE.get().clear();
        if (!snapshot.active || model == null || entity == null) {
            snapshot.clear();
            return;
        }
        boolean surrendered = snapshot.surrendered;
        boolean casting = snapshot.casting;
        LivingEntity goetyActor = snapshot.goetyActor;
        LivingEntity gunActor = snapshot.gunActor;
        ArtificeGunPose.Kind gunKind = snapshot.gunKind;
        HumanoidArm gunArm = snapshot.gunArm;
        boolean gunReloading = snapshot.gunReloading;
        float gunReloadPercent = snapshot.gunReloadPercent;
        boolean gunBayonet = snapshot.gunBayonet;
        boolean gunScoping = snapshot.gunScoping;
        float leftX = snapshot.leftX;
        float leftY = snapshot.leftY;
        float leftZ = snapshot.leftZ;
        float rightX = snapshot.rightX;
        float rightY = snapshot.rightY;
        float rightZ = snapshot.rightZ;
        boolean riding = snapshot.riding;
        snapshot.clear();

        model.leftArm.setRotation(leftX, leftY, leftZ);
        model.rightArm.setRotation(rightX, rightY, rightZ);

        float partialTick = CharacterRenderHandler.currentPartialTick();
        boolean actorCrouching = gunActor != null && gunActor.isCrouching();
        applyActivePoseOverride(model, entity.tickCount, partialTick, surrendered, goetyActor, gunKind, gunArm,
                actorCrouching, gunReloading, gunReloadPercent, gunBayonet, gunScoping, casting,
                netHeadYaw, headPitch);
        if (CharacterRenderHandler.currentRenderedActor() != null
                && (surrendered || goetyActor != null || (gunKind != null && gunActor != null) || casting)) {
            RENDER_OVERRIDE.get().set(entity.tickCount, actorCrouching, surrendered, casting, goetyActor,
                    gunKind, gunArm, gunReloading, gunReloadPercent, gunBayonet, gunScoping,
                    netHeadYaw, headPitch);
        }

        if (riding) {
            model.leftLeg.setRotation(SITTING_LEG_X, -SITTING_LEG_Y, -SITTING_LEG_Z);
            model.rightLeg.setRotation(SITTING_LEG_X, SITTING_LEG_Y, SITTING_LEG_Z);
            model.leftLeg.y = 12.0F;
            model.rightLeg.y = 12.0F;
        }

        if (entity.isBaby()) {
            if (model.head.y < CHILD_HEAD_MIN_Y) {
                model.head.y = CHILD_HEAD_MIN_Y;
            } else if (model.head.y > CHILD_HEAD_MAX_Y) {
                model.head.y = CHILD_HEAD_MAX_Y;
            }
            model.hat.copyFrom(model.head);
        } else if (goetyActor != null) {
            model.hat.copyFrom(model.head);
        }

        McaModelLayout layout = layoutOf(model.getClass());
        ModelPart breasts = layout.breasts(model);
        if (!layout.hasSyncWearParts && breasts != null) {
            alignBreastsToBody(model.body, breasts);
        }
        ModelPart leftArmwear = layout.leftArmwear(model);
        if (leftArmwear != null) {
            leftArmwear.copyFrom(model.leftArm);
        }
        ModelPart rightArmwear = layout.rightArmwear(model);
        if (rightArmwear != null) {
            rightArmwear.copyFrom(model.rightArm);
        }
        ModelPart bodyWear = layout.bodyWear(model);
        if (bodyWear != null && (model.body.xRot != 0.0F || model.body.yRot != 0.0F || model.body.zRot != 0.0F)) {
            bodyWear.copyFrom(model.body);
        }
    }

    /**
     * Re-applies active firearm, Goety, or spellcasting arm overrides and syncs {@code *wear}
     * parts right before MCA renders body/arm geometry in {@code renderCommon}, counteracting
     * render-phase custom entity model animations (such as EMF {@code player.jem}).
     */
    public static void onBeforeRenderBodyParts(HumanoidModel<?> model) {
        if (model == null) {
            return;
        }
        RenderOverride override = RENDER_OVERRIDE.get();
        if (!override.active) {
            return;
        }
        override.applyTo(model, CharacterRenderHandler.currentPartialTick());
        syncMcaWearParts(model);
    }

    /**
     * Restores active arm overrides (when present) and re-copies {@code *wear} overlays onto
     * {@code source} before {@code copyPropertiesTo} runs, counteracting MCA's skin-layer parent
     * animation pass when render-phase model packs overwrite parent arms.
     */
    public static void onBeforeCopyProperties(HumanoidModel<?> source) {
        if (source == null) {
            return;
        }
        RenderOverride override = RENDER_OVERRIDE.get();
        if (override.active) {
            override.applyTo(source, CharacterRenderHandler.currentPartialTick());
        }
        syncMcaWearParts(source);
    }

    private static void applyActivePoseOverride(HumanoidModel<?> model, int tickCount, float partialTick,
                                                boolean surrendered, LivingEntity goetyActor,
                                                ArtificeGunPose.Kind gunKind,
                                                HumanoidArm gunArm, boolean actorCrouching,
                                                boolean gunReloading, float gunReloadPercent,
                                                boolean gunBayonet, boolean gunScoping, boolean casting,
                                                float netHeadYaw, float headPitch) {
        if (surrendered) {
            SurrenderPose.apply(model, tickCount, partialTick);
        } else if (goetyActor != null) {
            applyGoetyPose(model, goetyActor, partialTick);
        } else if (gunKind != null) {
            ArtificeGunPose.applyPostSetupAnim(model, actorCrouching, gunKind, gunArm,
                    gunReloading, gunReloadPercent, gunBayonet, gunScoping, netHeadYaw, headPitch);
        } else if (casting) {
            float age = tickCount + partialTick;
            model.rightArm.z = 0.0F;
            model.rightArm.x = -5.0F;
            model.leftArm.z = 0.0F;
            model.leftArm.x = 5.0F;
            model.rightArm.xRot = Mth.cos(age * 0.6662F) * 0.25F;
            model.leftArm.xRot = Mth.cos(age * 0.6662F) * 0.25F;
            model.rightArm.zRot = 2.3561945F;
            model.leftArm.zRot = -2.3561945F;
            model.rightArm.yRot = 0.0F;
            model.leftArm.yRot = 0.0F;
        }
    }

    static void activateGunRenderOverrideForTest(ArtificeGunPose.Kind kind, HumanoidArm arm,
                                                 boolean actorCrouching, boolean reloading,
                                                 float reloadPercent, float netHeadYaw, float headPitch) {
        RENDER_OVERRIDE.get().set(0, actorCrouching, false, false, null, kind, arm, reloading,
                reloadPercent, false, false, netHeadYaw, headPitch);
    }

    static void applyGoetyPosePartsForTest(String path, Object actor, ModelPart rightArm, ModelPart leftArm,
                                           ModelPart body, ModelPart head, float age, float partialTick) {
        applyGoetyPoseParts(path, actor, rightArm, leftArm, body, head, 0.0F, 0.0F, partialTick, age);
    }

    private static void applyGoetyPose(HumanoidModel<?> model, LivingEntity actor, float partialTick) {
        String path = GoetyActorState.goetyPath(actor);
        if (path == null) {
            return;
        }
        float age = actor.tickCount + partialTick;
        float walkSpeed = actor.walkAnimation.speed(partialTick);
        float walkPos = actor.walkAnimation.position(partialTick);
        applyGoetyPoseParts(path, actor, model.rightArm, model.leftArm, model.body, model.head,
                walkSpeed, walkPos, partialTick, age);
    }

    private static void applyGoetyPoseParts(String path, Object actor, ModelPart rightArm, ModelPart leftArm,
                                            ModelPart body, ModelPart head, float walkSpeed, float walkPos,
                                            float partialTick, float age) {
        switch (path) {
            case "crusher" -> poseCrusher(actor, rightArm, leftArm, body, head, walkSpeed, walkPos, partialTick, age);
            case "piker" -> posePiker(actor, rightArm, leftArm, body, partialTick, age);
            case "preacher" -> posePreacher(actor, rightArm, leftArm, body, head, partialTick, age);
            case "storm_caster", "cryologer", "sorcerer" ->
                    poseGoetyCaster(actor, path, rightArm, leftArm, head, age);
            default -> {
            }
        }
    }

    private static void poseCrusher(Object actor, ModelPart rightArm, ModelPart leftArm, ModelPart body,
                                    ModelPart head, float walkSpeed, float walkPos, float partialTick, float age) {
        if (!GoetyActorState.isMeleeAttackingObj(actor)) {
            float swing = Mth.cos(age * 0.25F) * 0.05F + walkSpeed * Mth.sin(walkPos * 0.6662F) * 0.25F;
            rightArm.xRot = -0.80F + swing;
            rightArm.yRot = -0.25F;
            rightArm.zRot = 0.08F;
            leftArm.xRot = -0.80F + swing;
            leftArm.yRot = 0.45F;
            leftArm.zRot = -0.05F;
            return;
        }
        float t = Mth.clamp(GoetyActorState.attackTickObj(actor) + partialTick, 0.0F, 26.0F);
        float rx, ry, rz, lx, ly, lz, bx, hx;
        if (t <= 11.0F) {
            float u = smoothstep(t / 11.0F);
            rx = Mth.lerp(u, -0.80F, -2.65F);
            ry = Mth.lerp(u, -0.25F, -0.30F);
            rz = Mth.lerp(u, 0.08F, -0.18F);
            lx = Mth.lerp(u, -0.80F, -2.45F);
            ly = 0.45F;
            lz = Mth.lerp(u, -0.05F, 0.22F);
            bx = Mth.lerp(u, 0.0F, -0.22F);
            hx = Mth.lerp(u, 0.0F, -0.18F);
        } else if (t <= 13.0F) {
            float u = (t - 11.0F) * 0.5F;
            rx = Mth.lerp(u, -2.65F, -0.42F);
            ry = Mth.lerp(u, -0.30F, -0.18F);
            rz = Mth.lerp(u, -0.18F, -0.05F);
            lx = Mth.lerp(u, -2.45F, -0.52F);
            ly = Mth.lerp(u, 0.45F, 0.36F);
            lz = Mth.lerp(u, 0.22F, 0.10F);
            bx = Mth.lerp(u, -0.22F, 0.42F);
            hx = Mth.lerp(u, -0.18F, 0.25F);
        } else if (t <= 18.0F) {
            float u = (t - 13.0F) / 5.0F;
            rx = Mth.lerp(u, -0.42F, -0.48F);
            ry = -0.18F;
            rz = -0.05F;
            lx = Mth.lerp(u, -0.52F, -0.56F);
            ly = 0.36F;
            lz = 0.10F;
            bx = Mth.lerp(u, 0.42F, 0.34F);
            hx = Mth.lerp(u, 0.25F, 0.18F);
        } else {
            float u = smoothstep((t - 18.0F) / 8.0F);
            rx = Mth.lerp(u, -0.48F, -0.80F);
            ry = Mth.lerp(u, -0.18F, -0.25F);
            rz = Mth.lerp(u, -0.05F, 0.08F);
            lx = Mth.lerp(u, -0.56F, -0.80F);
            ly = Mth.lerp(u, 0.36F, 0.45F);
            lz = Mth.lerp(u, 0.10F, -0.05F);
            bx = Mth.lerp(u, 0.34F, 0.0F);
            hx = Mth.lerp(u, 0.18F, 0.0F);
        }
        rightArm.setRotation(rx, ry, rz);
        leftArm.setRotation(lx, ly, lz);
        body.xRot = bx;
        head.xRot += hx;
    }

    private static void posePiker(Object actor, ModelPart rightArm, ModelPart leftArm, ModelPart body,
                                  float partialTick, float age) {
        if (!GoetyActorState.isMeleeAttackingObj(actor)) {
            float bob = Mth.cos(age * 0.22F) * 0.04F;
            rightArm.setRotation(-0.55F + bob, -0.05F, 0.05F);
            leftArm.setRotation(-0.85F - bob, 0.45F, 0.08F);
            return;
        }
        float t = Mth.clamp(GoetyActorState.attackTickObj(actor) + partialTick, 0.0F, 20.0F);
        float rx, lx, bx, by;
        if (t <= 7.0F) {
            float u = smoothstep(t / 7.0F);
            rx = Mth.lerp(u, -0.55F, 0.50F);
            lx = Mth.lerp(u, -0.85F, -0.95F);
            bx = 0.0F;
            by = Mth.lerp(u, 0.0F, 0.28F);
        } else if (t <= 8.5F) {
            float u = (t - 7.0F) / 1.5F;
            rx = Mth.lerp(u, 0.50F, -1.45F);
            lx = Mth.lerp(u, -0.95F, -0.55F);
            bx = Mth.lerp(u, 0.0F, 0.16F);
            by = Mth.lerp(u, 0.28F, -0.22F);
        } else {
            float u = smoothstep((t - 8.5F) / 11.5F);
            rx = Mth.lerp(u, -1.45F, -0.55F);
            lx = Mth.lerp(u, -0.55F, -0.85F);
            bx = Mth.lerp(u, 0.16F, 0.0F);
            by = Mth.lerp(u, -0.22F, 0.0F);
        }
        rightArm.setRotation(rx, -0.05F, 0.05F);
        leftArm.setRotation(lx, 0.45F, 0.08F);
        body.xRot = bx;
        body.yRot = by;
    }

    private static void posePreacher(Object actor, ModelPart rightArm, ModelPart leftArm, ModelPart body,
                                     ModelPart head, float partialTick, float age) {
        float t = Mth.clamp(GoetyActorState.healTickObj(actor) + partialTick, 0.0F, 20.0F);
        float weight;
        if (t <= 7.0F) {
            weight = smoothstep(t / 7.0F);
        } else if (t <= 14.0F) {
            weight = 1.0F;
        } else {
            weight = 1.0F - smoothstep((t - 14.0F) / 6.0F);
        }
        float pulse = Mth.cos(age * 0.45F) * 0.08F;
        rightArm.setRotation(Mth.lerp(weight, -0.65F, -2.20F + pulse), -0.15F * weight, 0.25F * weight);
        leftArm.setRotation(Mth.lerp(weight, -1.05F, -2.35F + pulse), 0.15F * weight, -0.25F * weight);
        body.xRot = -0.14F * weight;
        head.xRot -= 0.35F * weight;
    }

    private static void poseGoetyCaster(Object actor, String path, ModelPart rightArm, ModelPart leftArm,
                                        ModelPart head, float age) {
        if ("cryologer".equals(path) && GoetyActorState.isBreathingObj(actor)) {
            float wave = Mth.cos(age * 0.45F) * 0.08F;
            rightArm.setRotation(-1.52F + wave, -0.22F, 0.10F);
            leftArm.setRotation(-1.48F - wave, 0.25F, -0.10F);
            head.xRot -= 0.12F;
            return;
        }
        rightArm.xRot = -2.10F + Mth.cos(age * 0.5F) * 0.18F;
        rightArm.yRot = -0.15F;
        rightArm.zRot = 0.22F;
        leftArm.xRot = -1.55F + Mth.sin(age * 0.5F) * 0.22F;
        leftArm.yRot = 0.28F;
        leftArm.zRot = -0.35F;
    }

    private static float smoothstep(float t) {
        float c = Mth.clamp(t, 0.0F, 1.0F);
        return c * c * (3.0F - 2.0F * c);
    }

    private static boolean isActorCastingSpell(LivingEntity actor) {
        return (actor instanceof SpellcasterIllager si && si.isCastingSpell())
                || IllagerAdapter.isExternalSpellCasting(actor);
    }

    private static boolean hasCustomArmPose(LivingEntity actor) {
        return NativePoseAdapter.customArmPose(actor, InteractionHand.MAIN_HAND) != null
                || NativePoseAdapter.customArmPose(actor, InteractionHand.OFF_HAND) != null;
    }

    /**
     * Transforms {@code breasts} from {@code body}'s local space into MCA 1.20.1's unparented model
     * space when a combat animation translates or twists/tilts {@code body}.
     */
    static void alignBreastsToBody(ModelPart body, ModelPart breasts) {
        if (body == null || breasts == null) {
            return;
        }
        if (body.yRot == 0.0F && body.zRot == 0.0F && body.x == 0.0F && body.y == 0.0F && body.z == 0.0F) {
            return;
        }
        float bx = breasts.x;
        float by = breasts.y;
        float bz = breasts.z;
        float cosY = (float) Math.cos(body.yRot);
        float sinY = (float) Math.sin(body.yRot);
        float rx = bx * cosY + bz * sinY;
        float rz = -bx * sinY + bz * cosY;
        float cosZ = (float) Math.cos(body.zRot);
        float sinZ = (float) Math.sin(body.zRot);
        float fx = rx * cosZ - by * sinZ;
        float fy = rx * sinZ + by * cosZ;
        breasts.x = fx + body.x;
        breasts.y = fy + body.y;
        breasts.z = rz + body.z;
        breasts.yRot = body.yRot;
        breasts.zRot = body.zRot;
    }

    /**
     * Re-copies limb poses onto MCA's {@code *wear} parts before {@code copyPropertiesTo} runs so
     * post-{@code setupAnim} arm updates (e.g. Better Mob Combat - Reimagined's ranged aim/recoil)
     * propagate cleanly to MCA's clothing, skin, hair, and face layers.
     */
    public static void syncMcaWearParts(HumanoidModel<?> model) {
        if (model == null || (!isEnabled()
                && CharacterRenderHandler.currentRenderedActor() == null
                && !RENDER_OVERRIDE.get().active)) {
            return;
        }
        McaModelLayout layout = layoutOf(model.getClass());
        ModelPart leftLegwear = layout.leftLegwear(model);
        if (leftLegwear != null) {
            leftLegwear.copyFrom(model.leftLeg);
        }
        ModelPart rightLegwear = layout.rightLegwear(model);
        if (rightLegwear != null) {
            rightLegwear.copyFrom(model.rightLeg);
        }
        ModelPart leftArmwear = layout.leftArmwear(model);
        if (leftArmwear != null) {
            leftArmwear.copyFrom(model.leftArm);
        }
        ModelPart rightArmwear = layout.rightArmwear(model);
        if (rightArmwear != null) {
            rightArmwear.copyFrom(model.rightArm);
        }
        ModelPart bodyWear = layout.bodyWear(model);
        if (bodyWear != null) {
            bodyWear.copyFrom(model.body);
        }
        ModelPart breastsWear = layout.breastsWear(model);
        ModelPart breasts = layout.breasts(model);
        if (breastsWear != null && breasts != null) {
            breastsWear.copyFrom(breasts);
        }
    }

    /**
     * Propagates PlayerAnimator limb/torso bends from {@code source} to MCA clothing, skin, and
     * armor layer models during {@code copyPropertiesTo}, and clears bends once animations end.
     */
    public static void syncLayerBends(HumanoidModel<?> source, HumanoidModel<?> target) {
        if (source == null || target == null || !isEnabled() || !ensureBound() || !isBendEnabled()) {
            return;
        }
        Object processor = activeProcessorOf(source);
        McaModelLayout targetLayout = layoutOf(target.getClass());
        if (processor == null) {
            resetBends(target, targetLayout);
            return;
        }
        try {
            Object torsoBend = paProcessorGetBend.invoke(processor, "torso");
            Object rootBend = paProcessorGetBend.invoke(processor, "body");
            Object bodyBend = combineBends(torsoBend, rootBend);
            Object leftArmBend = paProcessorGetBend.invoke(processor, "leftArm");
            Object rightArmBend = paProcessorGetBend.invoke(processor, "rightArm");
            Object leftLegBend = paProcessorGetBend.invoke(processor, "leftLeg");
            Object rightLegBend = paProcessorGetBend.invoke(processor, "rightLeg");

            safeBend(target.body, bodyBend);
            safeBend(target.leftArm, leftArmBend);
            safeBend(target.rightArm, rightArmBend);
            safeBend(target.leftLeg, leftLegBend);
            safeBend(target.rightLeg, rightLegBend);

            safeBend(targetLayout.bodyWear(target), bodyBend);
            safeBend(targetLayout.leftArmwear(target), leftArmBend);
            safeBend(targetLayout.rightArmwear(target), rightArmBend);
            safeBend(targetLayout.leftLegwear(target), leftLegBend);
            safeBend(targetLayout.rightLegwear(target), rightLegBend);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
        }
    }

    /**
     * Renders an MCA villager model with PlayerAnimator's upper-body bend split when a custom
     * animation has a non-zero body bend. Returns {@code true} if rendered here.
     */
    @SuppressWarnings("unchecked")
    public static boolean renderMcaWithBodyBend(HumanoidModel<?> model, PoseStack poseStack,
                                                Consumer<ModelPart> partRenderer) {
        if (model == null || poseStack == null || partRenderer == null
                || !isEnabled() || !ensureBound() || !isBendEnabled()
                || bendHelperRotateMatrixStack == null || upperPartIsUpper == null) {
            return false;
        }
        Object processor = activeProcessorOf(model);
        if (processor == null) {
            return false;
        }
        try {
            Object bodyBend = paProcessorGetBend.invoke(processor, "body");
            if (bodyBend == null || !isNonZeroBend(bodyBend)) {
                return false;
            }
            McaModelLayout layout = layoutOf(model.getClass());
            if (layout.getCommonHeadParts == null || layout.getCommonBodyParts == null
                    || layout.getDimensions == null || layout.dimGetHead == null) {
                return false;
            }
            Iterable<ModelPart> headParts = (Iterable<ModelPart>) layout.getCommonHeadParts.invoke(model);
            Iterable<ModelPart> bodyParts = (Iterable<ModelPart>) layout.getCommonBodyParts.invoke(model);
            if (headParts == null || bodyParts == null) {
                return false;
            }

            if (layout.syncWearParts != null) {
                layout.syncWearParts.invoke(model);
            }

            // Lower half (legs, un-upper body parts)
            for (ModelPart part : bodyParts) {
                if (!isUpperPart(part)) {
                    partRenderer.accept(part);
                }
            }
            for (ModelPart part : headParts) {
                if (!isUpperPart(part)) {
                    partRenderer.accept(part);
                }
            }

            // Upper half rotated around the body bend pivot
            poseStack.pushPose();
            bendHelperRotateMatrixStack.invoke(null, poseStack, bodyBend);

            Object dims = layout.getDimensions.invoke(model);
            float headScale = ((Number) layout.dimGetHead.invoke(dims)).floatValue();
            poseStack.pushPose();
            poseStack.scale(headScale, headScale, headScale);
            for (ModelPart part : headParts) {
                if (isUpperPart(part)) {
                    partRenderer.accept(part);
                }
            }
            poseStack.popPose();

            for (ModelPart part : bodyParts) {
                if (isUpperPart(part)) {
                    partRenderer.accept(part);
                }
            }

            renderBreasts(model, layout, dims, poseStack, partRenderer);
            poseStack.popPose();
            return true;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static void renderBreasts(HumanoidModel<?> model, McaModelLayout layout, Object dims,
                                      PoseStack poseStack, Consumer<ModelPart> partRenderer)
            throws ReflectiveOperationException {
        if (layout.getBreastPart == null || layout.getBodyPart == null || layout.getBreastSize == null
                || layout.dimGetBreasts == null || layout.getBreastParts == null) {
            return;
        }
        ModelPart breastPart = (ModelPart) layout.getBreastPart.invoke(model);
        ModelPart bodyPart = (ModelPart) layout.getBodyPart.invoke(model);
        if (breastPart == null || bodyPart == null || !breastPart.visible || !bodyPart.visible) {
            return;
        }
        float size = ((Number) layout.getBreastSize.invoke(model)).floatValue()
                * ((Number) layout.dimGetBreasts.invoke(dims)).floatValue();
        if (size <= 0.0F) {
            return;
        }
        poseStack.pushPose();
        if (layout.hasSyncWearParts) {
            bodyPart.translateAndRotate(poseStack);
        }
        poseStack.scale(size * 0.2F + 1.05F, size * 0.75F + 0.75F, size * 0.75F + 0.75F);
        Iterable<ModelPart> breastParts = (Iterable<ModelPart>) layout.getBreastParts.invoke(model);
        if (breastParts != null) {
            for (ModelPart part : breastParts) {
                partRenderer.accept(part);
            }
        }
        poseStack.popPose();
    }

    private static boolean isUpperPart(ModelPart part) {
        if (part == null || upperPartIsUpper == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(upperPartIsUpper.invoke(part));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static void safeInitBend(ModelPart part, Direction direction) {
        if (part == null || bendHelperInstance == null || bendHelperInitBend == null) {
            return;
        }
        try {
            bendHelperInitBend.invoke(bendHelperInstance, part, direction);
        } catch (Throwable ignored) {
            // Custom or empty parts may have no bendable cuboid; leave unbent.
        }
    }

    private static void safeSetUpperPart(ModelPart part) {
        if (part == null || upperPartSetUpper == null) {
            return;
        }
        try {
            upperPartSetUpper.invoke(part, true);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static void safeBend(ModelPart part, Object bend) {
        if (part == null || bendHelperInstance == null || bendHelperBend == null) {
            return;
        }
        try {
            bendHelperBend.invoke(bendHelperInstance, part, bend);
        } catch (Throwable ignored) {
            // Unbendable or empty parts throw inside bendy-lib; ignore safely.
        }
    }

    private static void resetBends(HumanoidModel<?> target, McaModelLayout layout) {
        safeBend(target.body, null);
        safeBend(target.leftArm, null);
        safeBend(target.rightArm, null);
        safeBend(target.leftLeg, null);
        safeBend(target.rightLeg, null);
        safeBend(layout.bodyWear(target), null);
        safeBend(layout.leftArmwear(target), null);
        safeBend(layout.rightArmwear(target), null);
        safeBend(layout.leftLegwear(target), null);
        safeBend(layout.rightLegwear(target), null);
    }

    private static Object activeProcessorOf(HumanoidModel<?> model) {
        if (paMutableGetEmoteSupplier == null || paSupplierGet == null || paProcessorIsActive == null) {
            return null;
        }
        try {
            Object supplier = paMutableGetEmoteSupplier.invoke(model);
            if (supplier == null) {
                return null;
            }
            Object processor = paSupplierGet.invoke(supplier);
            if (processor != null && Boolean.TRUE.equals(paProcessorIsActive.invoke(processor))) {
                return processor;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean isBendEnabled() {
        if (paIsBendEnabled == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(paIsBendEnabled.invoke(null));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object combineBends(Object first, Object second) throws ReflectiveOperationException {
        if (first == null) {
            return second;
        }
        if (second == null || pairGetLeft == null || pairGetRight == null || pairCtor == null) {
            return first;
        }
        float left = ((Number) pairGetLeft.invoke(first)).floatValue()
                + ((Number) pairGetLeft.invoke(second)).floatValue();
        float right = ((Number) pairGetRight.invoke(first)).floatValue()
                + ((Number) pairGetRight.invoke(second)).floatValue();
        return pairCtor.newInstance(left, right);
    }

    private static boolean isNonZeroBend(Object bend) throws ReflectiveOperationException {
        if (pairGetRight == null) {
            return false;
        }
        float right = ((Number) pairGetRight.invoke(bend)).floatValue();
        return Math.abs(right) > 1.0E-4F;
    }

    private static boolean ensureBound() {
        if (failed) {
            return false;
        }
        if (bound) {
            return hasBackend;
        }
        if (!testBound
                && !IntegrationModule.isModLoaded(ModIds.MOB_PLAYER_ANIMATOR)
                && !IntegrationModule.isModLoaded(ModIds.BETTER_MOB_COMBAT)
                && !IntegrationModule.isModLoaded(ModIds.BETTER_MOB_COMBAT_REIMAGINED)) {
            return false;
        }
        return ensureBoundSync();
    }

    private static synchronized boolean ensureBoundSync() {
        if (failed) {
            return false;
        }
        if (testBound) {
            return bound && hasBackend;
        }
        boolean mpaWanted = MobPlayerAnimatorModule.isModuleActive() || BetterMobCombatModule.isModuleActive();
        boolean bmcrWanted = BetterMobCombatReimaginedModule.isModuleActive();
        if (!mpaWanted && !bmcrWanted) {
            return false;
        }
        if (bound) {
            return hasBackend;
        }
        bindFrom(Mob.class, AnimationBridge.class.getClassLoader(), mpaWanted, bmcrWanted);
        hasBackend = leasedFields.length > 0 || rangedReleaseStates != null;
        bound = true;
        return hasBackend;
    }

    static synchronized boolean bindForTest(Class<?> mobClass, ClassLoader loader, boolean mpaWanted, boolean bmcrWanted) {
        reset();
        testBound = true;
        bindFrom(mobClass, loader, mpaWanted, bmcrWanted);
        hasBackend = leasedFields.length > 0 || rangedReleaseStates != null;
        bound = true;
        return hasBackend;
    }

    @SuppressWarnings("unchecked")
    private static void bindFrom(Class<?> mobClass, ClassLoader loader, boolean mpaWanted, boolean bmcrWanted) {
        clearBindings();
        List<Field> fields = new ArrayList<>();
        List<String> boundNames = new ArrayList<>();

        if (mpaWanted) {
            List<Field> mpaFound = new ArrayList<>();
            boolean hasRequired = true;
            for (String name : MPA_REQUIRED_FIELDS) {
                Field f = findInstanceField(mobClass, name, false);
                if (f == null) {
                    hasRequired = false;
                    break;
                }
                mpaFound.add(f);
            }
            if (hasRequired) {
                fields.addAll(mpaFound);
                mpaApplierField = mpaFound.get(2);
                for (String name : MPA_OPTIONAL_FIELDS) {
                    Field f = findInstanceField(mobClass, name, false);
                    if (f != null) {
                        fields.add(f);
                    }
                }
                if (!testBound) {
                    String mpaVer = ModIntegrations.mobPlayerAnimator().installedVersion().orElse("?");
                    String bmcVer = ModIntegrations.betterMobCombat().installedVersion().orElse("none");
                    boundNames.add("Mob Player Animator " + mpaVer + " / Better Mob Combat " + bmcVer);
                }
            } else {
                McaMobCompat.LOGGER.warn("Animation bridge: Mob Player Animator / Better Mob Combat animation fields "
                        + "were not found on {}; falling back for that backend.", mobClass.getSimpleName());
            }
        }

        if (bmcrWanted) {
            List<Field> bmcrFound = new ArrayList<>();
            boolean hasRequired = true;
            for (String name : BMCR_REQUIRED_FIELDS) {
                Field f = findInstanceField(mobClass, name, false);
                if (f == null) {
                    hasRequired = false;
                    break;
                }
                bmcrFound.add(f);
            }
            if (hasRequired) {
                fields.addAll(bmcrFound);
                bmcrApplierField = bmcrFound.get(2);
                for (String name : BMCR_OPTIONAL_REF_FIELDS) {
                    Field f = findInstanceField(mobClass, name, false);
                    if (f != null) {
                        fields.add(f);
                    }
                }
                for (String name : BMCR_OPTIONAL_PRIMITIVE_FIELDS) {
                    Field f = findInstanceField(mobClass, name, true);
                    if (f != null) {
                        fields.add(f);
                        if ("bmc$attackVisualTicks".equals(name)) {
                            bmcrAttackVisualTicksField = f;
                        } else if ("bmc$weaponBodyPoseActive".equals(name)) {
                            bmcrWeaponBodyPoseActiveField = f;
                        }
                    }
                }
                try {
                    Class<?> rangedClass = Class.forName("bmc_re.better_mob_combat.client.RangedMobAnimator", false, loader);
                    Field releaseField = rangedClass.getDeclaredField("RELEASE_STATES");
                    if (Modifier.isStatic(releaseField.getModifiers())
                            && Map.class.isAssignableFrom(releaseField.getType())) {
                        releaseField.setAccessible(true);
                        Object mapObj = releaseField.get(null);
                        if (mapObj instanceof Map<?, ?>) {
                            rangedReleaseStates = (Map<Object, Object>) mapObj;
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                    rangedReleaseStates = null;
                }
                if (!testBound) {
                    String bmcrVer = ModIntegrations.betterMobCombatReimagined().installedVersion().orElse("?");
                    boundNames.add("Better Mob Combat - Reimagined " + bmcrVer);
                }
            } else {
                McaMobCompat.LOGGER.warn("Animation bridge: Better Mob Combat - Reimagined animation fields "
                        + "were not found on {}; falling back for that backend.", mobClass.getSimpleName());
            }
        }

        leasedFields = fields.toArray(new Field[0]);
        if (!fields.isEmpty() || rangedReleaseStates != null) {
            bindPlayerAnimatorHelpers(loader);
            if (!testBound) {
                McaMobCompat.LOGGER.info("Animation bridge enabled ({}); MCA characters mirror combat poses, combos, "
                        + "and weapon stances.", String.join(" + ", boundNames));
            }
        }
    }

    private static void bindPlayerAnimatorHelpers(ClassLoader loader) {
        Class<?> helperClass = loadClass("dev.kosmx.playerAnim.impl.Helper", loader);
        if (helperClass != null) {
            paIsBendEnabled = findMethod(helperClass, "isBendEnabled");
        }
        Class<?> processorClass = loadClass("dev.kosmx.playerAnim.core.impl.AnimationProcessor", loader);
        if (processorClass != null) {
            paProcessorIsActive = findMethod(processorClass, "isActive");
            paProcessorGetBend = findMethod(processorClass, "getBend", String.class);
        }
        if (paProcessorIsActive == null) {
            Class<?> applierClass = loadClass("dev.kosmx.playerAnim.impl.animation.AnimationApplier", loader);
            if (applierClass != null) {
                paProcessorIsActive = findMethod(applierClass, "isActive");
            }
        }
        Class<?> mutableClass = loadClass("dev.kosmx.playerAnim.impl.IMutableModel", loader);
        if (mutableClass != null) {
            paMutableGetEmoteSupplier = findMethod(mutableClass, "getEmoteSupplier");
        }
        Class<?> supplierClass = loadClass("dev.kosmx.playerAnim.core.util.SetableSupplier", loader);
        if (supplierClass != null) {
            paSupplierGet = findMethod(supplierClass, "get");
        }
        Class<?> pairClass = loadClass("dev.kosmx.playerAnim.core.util.Pair", loader);
        if (pairClass != null) {
            pairGetLeft = findMethod(pairClass, "getLeft");
            pairGetRight = findMethod(pairClass, "getRight");
            try {
                pairCtor = pairClass.getConstructor(Object.class, Object.class);
            } catch (NoSuchMethodException | RuntimeException ignored) {
                pairCtor = null;
            }
        }
        Class<?> bendClass = loadClass("dev.kosmx.playerAnim.impl.animation.IBendHelper", loader);
        if (bendClass != null) {
            try {
                Field instanceField = bendClass.getField("INSTANCE");
                bendHelperInstance = instanceField.get(null);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                bendHelperInstance = null;
            }
            bendHelperInitBend = findMethod(bendClass, "initBend", ModelPart.class, Direction.class);
            if (pairClass != null) {
                bendHelperBend = findMethod(bendClass, "bend", ModelPart.class, pairClass);
                bendHelperRotateMatrixStack = findMethod(bendClass, "rotateMatrixStack", PoseStack.class, pairClass);
            }
        }
        Class<?> upperClass = loadClass("dev.kosmx.playerAnim.impl.IUpperPartHelper", loader);
        if (upperClass != null) {
            upperPartIsUpper = findMethod(upperClass, "isUpperPart");
            upperPartSetUpper = findMethod(upperClass, "setUpperPart", boolean.class);
        }
    }

    private static McaModelLayout layoutOf(Class<?> modelClass) {
        return MODEL_LAYOUTS.computeIfAbsent(modelClass, AnimationBridge::resolveMcaLayout);
    }

    private static McaModelLayout resolveMcaLayout(Class<?> modelClass) {
        Field breasts = findFieldInHierarchy(modelClass, "breasts", ModelPart.class);
        Field breastsWear = findFieldInHierarchy(modelClass, "breastsWear", ModelPart.class);
        Field bodyWear = findFieldInHierarchy(modelClass, "bodyWear", ModelPart.class);
        Field leftArmwear = findFieldInHierarchy(modelClass, "leftArmwear", ModelPart.class);
        Field rightArmwear = findFieldInHierarchy(modelClass, "rightArmwear", ModelPart.class);
        Field leftLegwear = findFieldInHierarchy(modelClass, "leftLegwear", ModelPart.class);
        Field rightLegwear = findFieldInHierarchy(modelClass, "rightLegwear", ModelPart.class);

        Method syncWearParts = findMethod(modelClass, "syncWearParts");
        Method getCommonHeadParts = findMethod(modelClass, "getCommonHeadParts");
        Method getCommonBodyParts = findMethod(modelClass, "getCommonBodyParts");
        Method getBreastParts = findMethod(modelClass, "getBreastParts");
        Method getBreastPart = findMethod(modelClass, "getBreastPart");
        Method getBodyPart = findMethod(modelClass, "getBodyPart");
        Method getDimensions = findMethod(modelClass, "getDimensions");
        Method getBreastSize = findMethod(modelClass, "getBreastSize");

        Method dimGetHead = getDimensions != null ? findMethod(getDimensions.getReturnType(), "getHead") : null;
        Method dimGetBreasts = getDimensions != null ? findMethod(getDimensions.getReturnType(), "getBreasts") : null;

        return new McaModelLayout(
                breasts, breastsWear, bodyWear, leftArmwear, rightArmwear, leftLegwear, rightLegwear,
                syncWearParts != null, syncWearParts,
                getCommonHeadParts, getCommonBodyParts, getBreastParts, getBreastPart, getBodyPart,
                getDimensions, getBreastSize, dimGetHead, dimGetBreasts);
    }

    private static Field findInstanceField(Class<?> owner, String name, boolean allowPrimitive) {
        try {
            Field field = owner.getDeclaredField(name);
            if (Modifier.isStatic(field.getModifiers())) {
                return null;
            }
            if (!allowPrimitive && field.getType().isPrimitive()) {
                return null;
            }
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException | RuntimeException absent) {
            return null;
        }
    }

    private static Field findFieldInHierarchy(Class<?> owner, String name, Class<?> expectedType) {
        for (Class<?> type = owner; type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                if (!Modifier.isStatic(field.getModifiers()) && expectedType.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    return field;
                }
            } catch (NoSuchFieldException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static Class<?> loadClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError | RuntimeException absent) {
            return null;
        }
    }

    private static Method findMethod(Class<?> owner, String name, Class<?>... params) {
        try {
            Method method = owner.getMethod(name, params);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException | RuntimeException absent) {
            return null;
        }
    }

    private static void disable(Throwable failure) {
        if (!failed) {
            failed = true;
            McaMobCompat.LOGGER.warn("Animation bridge failed and is off for this session; actors drawn as MCA persons "
                    + "use MCA's own poses.", failure);
        }
    }

    /** Forgets resolved handles and failure state so a new session or test resolves cleanly. */
    static synchronized void reset() {
        bound = false;
        hasBackend = false;
        testBound = false;
        failed = false;
        clearBindings();
        MODEL_LAYOUTS.clear();
        SETUP_SNAPSHOT.remove();
        RENDER_OVERRIDE.remove();
        ARM_POSE_CONTEXT.remove();
    }

    private static void clearBindings() {
        leasedFields = new Field[0];
        mpaApplierField = null;
        bmcrApplierField = null;
        bmcrAttackVisualTicksField = null;
        bmcrWeaponBodyPoseActiveField = null;
        rangedReleaseStates = null;
        paIsBendEnabled = null;
        paProcessorIsActive = null;
        paProcessorGetBend = null;
        paMutableGetEmoteSupplier = null;
        paSupplierGet = null;
        bendHelperInstance = null;
        bendHelperInitBend = null;
        bendHelperBend = null;
        bendHelperRotateMatrixStack = null;
        upperPartIsUpper = null;
        upperPartSetUpper = null;
        pairGetLeft = null;
        pairGetRight = null;
        pairCtor = null;
    }

    private static final class SetupSnapshot {
        int setupDepth;
        boolean active;
        boolean surrendered;
        boolean casting;
        LivingEntity goetyActor;
        LivingEntity gunActor;
        ArtificeGunPose.Kind gunKind;
        HumanoidArm gunArm;
        boolean gunReloading;
        float gunReloadPercent;
        boolean gunBayonet;
        boolean gunScoping;
        float leftX;
        float leftY;
        float leftZ;
        float rightX;
        float rightY;
        float rightZ;
        boolean riding;

        void clear() {
            active = false;
            surrendered = false;
            casting = false;
            goetyActor = null;
            gunActor = null;
            gunKind = null;
            gunArm = null;
            gunReloading = false;
            gunReloadPercent = 0.0F;
            gunBayonet = false;
            gunScoping = false;
            riding = false;
        }
    }

    private static final class RenderOverride {
        boolean active;
        int tickCount;
        boolean actorCrouching;
        boolean surrendered;
        boolean casting;
        LivingEntity goetyActor;
        ArtificeGunPose.Kind gunKind;
        HumanoidArm gunArm;
        boolean gunReloading;
        float gunReloadPercent;
        boolean gunBayonet;
        boolean gunScoping;
        float netHeadYaw;
        float headPitch;

        void set(int tickCount, boolean actorCrouching, boolean surrendered, boolean casting,
                 LivingEntity goetyActor, ArtificeGunPose.Kind gunKind, HumanoidArm gunArm,
                 boolean gunReloading, float gunReloadPercent, boolean gunBayonet, boolean gunScoping,
                 float netHeadYaw, float headPitch) {
            this.active = true;
            this.tickCount = tickCount;
            this.actorCrouching = actorCrouching;
            this.surrendered = surrendered;
            this.casting = casting;
            this.goetyActor = goetyActor;
            this.gunKind = gunKind;
            this.gunArm = gunArm;
            this.gunReloading = gunReloading;
            this.gunReloadPercent = gunReloadPercent;
            this.gunBayonet = gunBayonet;
            this.gunScoping = gunScoping;
            this.netHeadYaw = netHeadYaw;
            this.headPitch = headPitch;
        }

        void applyTo(HumanoidModel<?> model, float partialTick) {
            applyActivePoseOverride(model, tickCount, partialTick, surrendered, goetyActor, gunKind, gunArm,
                    actorCrouching, gunReloading, gunReloadPercent, gunBayonet, gunScoping, casting,
                    netHeadYaw, headPitch);
        }

        void clear() {
            active = false;
            tickCount = 0;
            actorCrouching = false;
            surrendered = false;
            casting = false;
            goetyActor = null;
            gunKind = null;
            gunArm = null;
            gunReloading = false;
            gunReloadPercent = 0.0F;
            gunBayonet = false;
            gunScoping = false;
            netHeadYaw = 0.0F;
            headPitch = 0.0F;
        }
    }

    private static final class McaModelLayout {
        private final Field breastsField;
        private final Field breastsWearField;
        private final Field bodyWearField;
        private final Field leftArmwearField;
        private final Field rightArmwearField;
        private final Field leftLegwearField;
        private final Field rightLegwearField;
        final boolean hasSyncWearParts;
        final Method syncWearParts;
        final Method getCommonHeadParts;
        final Method getCommonBodyParts;
        final Method getBreastParts;
        final Method getBreastPart;
        final Method getBodyPart;
        final Method getDimensions;
        final Method getBreastSize;
        final Method dimGetHead;
        final Method dimGetBreasts;

        McaModelLayout(Field breasts, Field breastsWear, Field bodyWear, Field leftArmwear, Field rightArmwear,
                       Field leftLegwear, Field rightLegwear, boolean hasSyncWearParts, Method syncWearParts,
                       Method getCommonHeadParts, Method getCommonBodyParts, Method getBreastParts,
                       Method getBreastPart, Method getBodyPart, Method getDimensions, Method getBreastSize,
                       Method dimGetHead, Method dimGetBreasts) {
            this.breastsField = breasts;
            this.breastsWearField = breastsWear;
            this.bodyWearField = bodyWear;
            this.leftArmwearField = leftArmwear;
            this.rightArmwearField = rightArmwear;
            this.leftLegwearField = leftLegwear;
            this.rightLegwearField = rightLegwear;
            this.hasSyncWearParts = hasSyncWearParts;
            this.syncWearParts = syncWearParts;
            this.getCommonHeadParts = getCommonHeadParts;
            this.getCommonBodyParts = getCommonBodyParts;
            this.getBreastParts = getBreastParts;
            this.getBreastPart = getBreastPart;
            this.getBodyPart = getBodyPart;
            this.getDimensions = getDimensions;
            this.getBreastSize = getBreastSize;
            this.dimGetHead = dimGetHead;
            this.dimGetBreasts = dimGetBreasts;
        }

        ModelPart breasts(Object model) {
            return part(breastsField, model);
        }

        ModelPart breastsWear(Object model) {
            return part(breastsWearField, model);
        }

        ModelPart bodyWear(Object model) {
            ModelPart part = part(bodyWearField, model);
            return part != null ? part : (model instanceof PlayerModel<?> pm ? pm.jacket : null);
        }

        ModelPart leftArmwear(Object model) {
            ModelPart part = part(leftArmwearField, model);
            return part != null ? part : (model instanceof PlayerModel<?> pm ? pm.leftSleeve : null);
        }

        ModelPart rightArmwear(Object model) {
            ModelPart part = part(rightArmwearField, model);
            return part != null ? part : (model instanceof PlayerModel<?> pm ? pm.rightSleeve : null);
        }

        ModelPart leftLegwear(Object model) {
            ModelPart part = part(leftLegwearField, model);
            return part != null ? part : (model instanceof PlayerModel<?> pm ? pm.leftPants : null);
        }

        ModelPart rightLegwear(Object model) {
            ModelPart part = part(rightLegwearField, model);
            return part != null ? part : (model instanceof PlayerModel<?> pm ? pm.rightPants : null);
        }

        private static ModelPart part(Field field, Object model) {
            if (field == null || model == null) {
                return null;
            }
            try {
                return (ModelPart) field.get(model);
            } catch (IllegalAccessException | RuntimeException ignored) {
                return null;
            }
        }
    }

    /** Active arm-pose binding for one MCA render pass, tied to the exact model MCA selected. */
    static final class ArmPoseContext {
        final LivingEntity view;
        final LivingEntity actor;
        HumanoidModel<?> posedModel;
        NativePoseAdapter.ArmState savedArms;
        boolean posed;

        ArmPoseContext(LivingEntity view, LivingEntity actor) {
            this.view = view;
            this.actor = actor;
        }
    }

    /** The view's own animation state, given back when the draw ends. */
    static final class Lease {
        private final Object view;
        private final Field[] fields;
        private final Object[] own;
        private final Map<Object, Object> rangedMap;
        private final boolean lentRanged;
        private final Object prevRanged;

        Lease(Object view, Field[] fields, Object[] own, Map<Object, Object> rangedMap,
              boolean lentRanged, Object prevRanged) {
            this.view = view;
            this.fields = fields;
            this.own = own;
            this.rangedMap = rangedMap;
            this.lentRanged = lentRanged;
            this.prevRanged = prevRanged;
        }

        void restore() {
            restore(fields.length);
        }

        void restore(int count) {
            for (int i = 0; i < count; i++) {
                try {
                    fields[i].set(view, own[i]);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    disable(failure);
                }
            }
            if (lentRanged && rangedMap != null) {
                try {
                    if (prevRanged == null) {
                        rangedMap.remove(view);
                    } else {
                        rangedMap.put(view, prevRanged);
                    }
                } catch (RuntimeException failure) {
                    disable(failure);
                }
            }
        }
    }
}
