package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatModule;
import dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule;
import dev.otectus.mcamobcompat.integration.mobplayeranimator.MobPlayerAnimatorModule;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;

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
    private static final Map<Class<?>, McaModelLayout> MODEL_LAYOUTS = new ConcurrentHashMap<>();

    private static volatile boolean bound;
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
        return !failed
                && ConfigAccess.bool(McaMobCompatConfig.COMMON.betterMobCombatModule, true)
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
        if (!(actor instanceof Mob mob) || mob == view || !shouldAnimateEntity(actor)) {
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
     * Captures the combat-animated arm rotations immediately after {@code HumanoidModel#setupAnim}
     * finishes, before MCA's {@code isPanicking()} block runs.
     */
    public static void onPostSuperSetupAnim(HumanoidModel<?> model, LivingEntity entity) {
        SetupSnapshot snapshot = SETUP_SNAPSHOT.get();
        snapshot.active = false;
        if (model == null || !isAnimating(entity)) {
            return;
        }
        snapshot.active = true;
        snapshot.leftX = model.leftArm.xRot;
        snapshot.leftY = model.leftArm.yRot;
        snapshot.leftZ = model.leftArm.zRot;
        snapshot.rightX = model.rightArm.xRot;
        snapshot.rightY = model.rightArm.yRot;
        snapshot.rightZ = model.rightArm.zRot;
        snapshot.riding = model.riding && entity.isPassenger();
    }

    /**
     * Finishes MCA's {@code setupAnim} when a combat animation is active: restores arm rotations
     * clobbered by MCA panic waving, keeps mounted legs seated, anchors child heads, and aligns
     * female breast geometry with torso rotations on MCA 1.20.1.
     */
    public static void onPostMcaSetupAnim(HumanoidModel<?> model, LivingEntity entity) {
        SetupSnapshot snapshot = SETUP_SNAPSHOT.get();
        if (!snapshot.active || model == null || entity == null) {
            return;
        }
        snapshot.active = false;

        model.leftArm.setRotation(snapshot.leftX, snapshot.leftY, snapshot.leftZ);
        model.rightArm.setRotation(snapshot.rightX, snapshot.rightY, snapshot.rightZ);

        if (snapshot.riding) {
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
        }

        McaModelLayout layout = layoutOf(model.getClass());
        ModelPart breasts = layout.breasts(model);
        if (!layout.hasSyncWearParts && breasts != null) {
            alignBreastsToBody(model.body, breasts);
        }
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
        if (model == null || !isEnabled()) {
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

    private static synchronized boolean ensureBound() {
        if (failed) {
            return false;
        }
        if (testBound) {
            return bound && (leasedFields.length > 0 || rangedReleaseStates != null);
        }
        boolean mpaWanted = MobPlayerAnimatorModule.isModuleActive() || BetterMobCombatModule.isModuleActive();
        boolean bmcrWanted = BetterMobCombatReimaginedModule.isModuleActive();
        if (!mpaWanted && !bmcrWanted) {
            return false;
        }
        if (bound) {
            return leasedFields.length > 0 || rangedReleaseStates != null;
        }
        bindFrom(Mob.class, AnimationBridge.class.getClassLoader(), mpaWanted, bmcrWanted);
        bound = true;
        return leasedFields.length > 0 || rangedReleaseStates != null;
    }

    static boolean bindForTest(Class<?> mobClass, ClassLoader loader, boolean mpaWanted, boolean bmcrWanted) {
        reset();
        testBound = true;
        bindFrom(mobClass, loader, mpaWanted, bmcrWanted);
        bound = true;
        return leasedFields.length > 0 || rangedReleaseStates != null;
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
    static void reset() {
        bound = false;
        testBound = false;
        failed = false;
        clearBindings();
        MODEL_LAYOUTS.clear();
        SETUP_SNAPSHOT.remove();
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
        boolean active;
        float leftX;
        float leftY;
        float leftZ;
        float rightX;
        float rightY;
        float rightZ;
        boolean riding;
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
            return part(bodyWearField, model);
        }

        ModelPart leftArmwear(Object model) {
            return part(leftArmwearField, model);
        }

        ModelPart rightArmwear(Object model) {
            return part(rightArmwearField, model);
        }

        ModelPart leftLegwear(Object model) {
            return part(leftLegwearField, model);
        }

        ModelPart rightLegwear(Object model) {
            return part(rightLegwearField, model);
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
