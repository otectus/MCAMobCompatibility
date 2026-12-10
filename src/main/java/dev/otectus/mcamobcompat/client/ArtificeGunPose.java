package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional client-side support for Iron's Arms 'n Artifice firearm poses without static linkage.
 *
 * <p>Resolves firearm arm poses by {@link HumanoidModel.ArmPose#name()}, checks native mob aiming,
 * firing, and reloading state so calm mobs lower their firearms while combat-engaged actors raise
 * and aim them, and re-applies the 1H pistol, 2H rifle, and reload kinematics after MCA and any
 * client animation packs finish {@code setupAnim}.
 */
public final class ArtificeGunPose {

    public enum Kind {
        PISTOL,
        RIFLE
    }

    private static final String POSE_PISTOL = "IRONS_ARTIFICE_PISTOL";
    private static final String POSE_RIFLE = "IRONS_ARTIFICE_RIFLE";
    private static final ResourceLocation ID_RELOAD_STATE = McaMobCompat.location("irons_artifice", "reload_state");
    private static final ResourceLocation ID_FIRE_DELAY = McaMobCompat.location("irons_artifice", "fire_delay");
    private static final ResourceLocation ID_GUN_SPYGLASS = McaMobCompat.location("irons_artifice", "gun_spyglass");
    private static final ResourceLocation ID_KINETIC_WEAPON = McaMobCompat.location("irons_lib", "kinetic_weapon");
    private static final float QUARTER_PI = Mth.PI / 4.0F;

    private static final Map<Class<?>, Optional<Method>> IS_RELOADING_METHODS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<ReloadAccessors>> RELOAD_ACCESSORS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<DelayAccessors>> FIRE_DELAY_ACCESSORS = new ConcurrentHashMap<>();

    private record ReloadAccessors(Method isFinished, Method percent) {
    }

    private record DelayAccessors(Method progress, Method duration) {
    }

    private ArtificeGunPose() {
    }

    /** Returns the firearm kind for an {@link HumanoidModel.ArmPose}, or {@code null} for non-firearm poses. */
    public static Kind kindOf(HumanoidModel.ArmPose pose) {
        return pose == null ? null : kindOfName(pose.name());
    }

    /** Pure string classifier for unit tests without initializing {@link HumanoidModel.ArmPose}. */
    public static Kind kindOfName(String armPoseName) {
        if (POSE_PISTOL.equals(armPoseName)) {
            return Kind.PISTOL;
        }
        if (POSE_RIFLE.equals(armPoseName)) {
            return Kind.RIFLE;
        }
        return null;
    }

    /** Whether a mob holding an Artifice firearm should keep it raised/reloading rather than lowered at rest. */
    public static boolean shouldRaiseForMobState(boolean aggressive, boolean usingItem,
                                                 boolean reloading, boolean fireDelayActive,
                                                 boolean illagerAiming) {
        return shouldRaiseForMobState(true, aggressive, usingItem, reloading, fireDelayActive, illagerAiming);
    }

    /**
     * As above, for a mob whose own AI may or may not fire Artifice guns. Aggression alone raises the gun only for
     * a {@code nativeGunner} -- Artifice's own Illificers and Gunslingers. Villager Recruits and Guard Villagers
     * fire bows, crossbows and Musket Mod guns, not Artifice guns: one of theirs holding an Artifice gun only
     * melees with it, so it is drawn as its own model draws it, lowered, unless it is actually using, reloading
     * or firing the gun.
     */
    public static boolean shouldRaiseForMobState(boolean nativeGunner, boolean aggressive, boolean usingItem,
                                                 boolean reloading, boolean fireDelayActive,
                                                 boolean illagerAiming) {
        return (nativeGunner && aggressive) || usingItem || reloading || fireDelayActive || illagerAiming;
    }

    /** Whether this mob's own AI fires Artifice guns: Arms 'n Artifice's own mobs. */
    static boolean isNativeGunner(Mob mob) {
        return ARTIFICE_NAMESPACE.equals(net.minecraft.world.entity.EntityType.getKey(mob.getType()).getNamespace());
    }

    private static final String ARTIFICE_NAMESPACE = "irons_artifice";

    /** Whether {@code actor}'s gun in {@code hand} should currently be raised, aiming, or reloading. */
    public static boolean shouldRaiseGun(LivingEntity actor, InteractionHand hand, ItemStack stack) {
        if (actor == null || hand == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!(actor instanceof Mob mob)) {
            return true;
        }
        boolean reloading = isReloading(stack);
        boolean fireDelayActive = isFireDelayActive(actor);
        boolean usingItem = actor.isUsingItem() && actor.getUsedItemHand() == hand;
        boolean illagerAiming = NativePoseAdapter.illagerPose(actor) != null;
        return shouldRaiseForMobState(isNativeGunner(mob), mob.isAggressive(), usingItem, reloading, fireDelayActive,
                illagerAiming);
    }

    /** Returns whether {@code stack} is actively reloading via cached {@code GunItem.isReloading(ItemStack)}. */
    public static boolean isReloading(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Optional<Method> method = IS_RELOADING_METHODS.computeIfAbsent(stack.getItem().getClass(), cls -> {
            Class<?> cur = cls;
            while (cur != null && cur != Item.class && Item.class.isAssignableFrom(cur)) {
                try {
                    Method m = cur.getDeclaredMethod("isReloading", ItemStack.class);
                    if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                        m.setAccessible(true);
                        return Optional.of(m);
                    }
                } catch (NoSuchMethodException | RuntimeException ignored) {
                }
                cur = cur.getSuperclass();
            }
            return Optional.empty();
        });
        if (method.isEmpty()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.get().invoke(null, stack));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    /** Computes reload progress {@code [0, 1]} matching {@code ReloadState#percent(float)}, or {@code 0}. */
    public static float reloadPercent(ItemStack stack, float partialTick) {
        if (stack == null || stack.isEmpty()) {
            return 0.0F;
        }
        DataComponentType<?> componentType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ID_RELOAD_STATE);
        if (componentType == null) {
            return 0.0F;
        }
        Object state = stack.get(componentType);
        if (state == null) {
            return 0.0F;
        }
        Optional<ReloadAccessors> accessors = RELOAD_ACCESSORS.computeIfAbsent(state.getClass(), cls -> {
            try {
                Method finished = cls.getMethod("isFinished");
                Method percent = cls.getMethod("percent", float.class);
                if (finished.getReturnType() == boolean.class && percent.getReturnType() == float.class) {
                    return Optional.of(new ReloadAccessors(finished, percent));
                }
            } catch (NoSuchMethodException | RuntimeException ignored) {
            }
            return Optional.empty();
        });
        if (accessors.isEmpty()) {
            return 0.0F;
        }
        try {
            if (Boolean.TRUE.equals(accessors.get().isFinished().invoke(state))) {
                return 0.0F;
            }
            return Mth.clamp((float) accessors.get().percent().invoke(state, partialTick), 0.0F, 1.0F);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 0.0F;
        }
    }

    static float computeReloadPercent(double progress, double duration, double skipAt, double skipTo, float partialTick) {
        double skipLen = Math.max(0.0D, skipTo - skipAt);
        double effectiveDuration = duration - skipLen;
        if (effectiveDuration <= 0.0D) {
            return 1.0F;
        }
        double interpolated = progress + partialTick / 20.0D;
        if (skipTo > skipAt && interpolated >= skipAt && interpolated < skipTo) {
            interpolated = skipTo;
        }
        double effectiveProgress = (skipTo > skipAt && interpolated >= skipTo)
                ? interpolated - skipLen
                : interpolated;
        return Mth.clamp((float) (effectiveProgress / effectiveDuration), 0.0F, 1.0F);
    }

    /** Returns whether {@code actor} currently has an active firearm fire-delay cycle. */
    public static boolean isFireDelayActive(LivingEntity actor) {
        if (actor == null) {
            return false;
        }
        AttachmentType<?> type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ID_FIRE_DELAY);
        if (type == null || !actor.hasData(type)) {
            return false;
        }
        Object state = actor.getData(type);
        if (state == null) {
            return false;
        }
        Optional<DelayAccessors> accessors = FIRE_DELAY_ACCESSORS.computeIfAbsent(state.getClass(), cls -> {
            try {
                Method p = cls.getMethod("progress");
                Method d = cls.getMethod("duration");
                if (p.getReturnType() == int.class && d.getReturnType() == int.class) {
                    return Optional.of(new DelayAccessors(p, d));
                }
            } catch (NoSuchMethodException | RuntimeException ignored) {
            }
            return Optional.empty();
        });
        if (accessors.isEmpty()) {
            return false;
        }
        try {
            int duration = (int) accessors.get().duration().invoke(state);
            if (duration <= 0) {
                return false;
            }
            int progress = (int) accessors.get().progress().invoke(state);
            return progress < duration;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    /** Whether {@code stack} currently triggers bayonet thrust adjustment while in active item use. */
    public static boolean hasBayonetUsePose(LivingEntity actor, InteractionHand hand, ItemStack stack) {
        if (actor == null || stack == null || stack.isEmpty() || !actor.isUsingItem() || actor.getUsedItemHand() != hand) {
            return false;
        }
        DataComponentType<?> componentType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ID_KINETIC_WEAPON);
        return componentType != null && stack.has(componentType);
    }

    /** Whether {@code stack} currently triggers gun spyglass adjustment while in active item use. */
    public static boolean hasScopingUsePose(LivingEntity actor, InteractionHand hand, ItemStack stack) {
        if (actor == null || stack == null || stack.isEmpty() || !actor.isUsingItem() || actor.getUsedItemHand() != hand) {
            return false;
        }
        DataComponentType<?> componentType = BuiltInRegistries.DATA_COMPONENT_TYPE.get(ID_GUN_SPYGLASS);
        return componentType != null && stack.has(componentType);
    }

    /**
     * Applies firearm aiming or reloading rotations and shoulder coordinates to {@code model} after MCA
     * and any client animation packs (Fresh Animations, Townstead) have finished {@code setupAnim}.
     */
    public static void applyPostSetupAnim(HumanoidModel<?> model, LivingEntity view, LivingEntity actor,
                                          Kind kind, HumanoidArm gunArm, boolean reloading, float reloadPercent,
                                          boolean bayonet, boolean scoping, float netHeadYaw, float headPitch) {
        if (model == null || view == null || actor == null || kind == null || gunArm == null) {
            return;
        }
        applyPostSetupAnim(model, actor.isCrouching(), kind, gunArm, reloading, reloadPercent,
                bayonet, scoping, netHeadYaw, headPitch);
    }

    static void applyPostSetupAnim(HumanoidModel<?> model, boolean actorCrouching,
                                   Kind kind, HumanoidArm gunArm, boolean reloading, float reloadPercent,
                                   boolean bayonet, boolean scoping, float netHeadYaw, float headPitch) {
        if (model == null || kind == null || gunArm == null) {
            return;
        }
        boolean rightHanded = gunArm == HumanoidArm.RIGHT;
        ModelPart gunArmPart = rightHanded ? model.rightArm : model.leftArm;
        ModelPart supportArmPart = rightHanded ? model.leftArm : model.rightArm;

        resetShoulderPivot(gunArmPart, model.body, model.crouching, rightHanded);
        gunArmPart.zRot = 0.0F;
        if (reloading || kind == Kind.RIFLE) {
            resetShoulderPivot(supportArmPart, model.body, model.crouching, !rightHanded);
            supportArmPart.zRot = 0.0F;
        }

        float headYawRad = Mth.wrapDegrees(netHeadYaw) * Mth.DEG_TO_RAD;
        float headPitchRad = headPitch * Mth.DEG_TO_RAD;
        boolean crouched = actorCrouching || model.crouching;

        if (reloading) {
            applyReloadPose(model.rightArm, model.leftArm, reloadPercent, rightHanded);
        } else if (kind == Kind.PISTOL) {
            gunArmPart.yRot = headYawRad;
            gunArmPart.xRot = -1.5F + headPitchRad - (crouched ? 0.4F : 0.0F);
            applyUseOffset(gunArmPart, rightHanded, bayonet, scoping);
        } else {
            applyRifleAim(gunArmPart, supportArmPart, rightHanded, headYawRad, headPitchRad, crouched, bayonet, scoping);
        }

        if (kind == Kind.RIFLE) {
            supportArmPart.y += 1.0F;
            gunArmPart.y += 2.0F;
        }
    }

    private static void resetShoulderPivot(ModelPart arm, ModelPart body, boolean crouching, boolean isRightArm) {
        float baseX = isRightArm ? -5.0F : 5.0F;
        float cosB = Mth.cos(body.yRot);
        float sinB = Mth.sin(body.yRot);
        arm.x = baseX * cosB + body.x;
        arm.z = -baseX * sinB + body.z;
        arm.y = body.y != 0.0F ? body.y + 2.0F : (crouching ? 5.2F : 2.0F);
    }

    static void applyReloadPose(ModelPart rightArm, ModelPart leftArm, float percent, boolean rightHanded) {
        ModelPart gunArm = rightHanded ? rightArm : leftArm;
        ModelPart supportArm = rightHanded ? leftArm : rightArm;
        gunArm.yRot = rightHanded ? -0.8F : 0.8F;
        gunArm.xRot = -0.97079635F;
        supportArm.xRot = gunArm.xRot;
        float clamped = Mth.clamp(percent, 0.0F, 1.0F);
        float wave = Mth.sin(clamped * Mth.TWO_PI) * 0.5F + 0.5F;
        supportArm.yRot = Mth.lerp(wave, 0.4F, 0.85F) * (rightHanded ? 1.0F : -1.0F);
        supportArm.xRot = Mth.lerp(wave, supportArm.xRot, -Mth.HALF_PI);
    }

    static void applyRifleAim(ModelPart gunArm, ModelPart supportArm, boolean rightHanded,
                              float headYawRad, float headPitchRad, boolean crouched,
                              boolean bayonet, boolean scoping) {
        gunArm.z += 1.0F;
        gunArm.yRot = headYawRad;
        gunArm.xRot = -Mth.HALF_PI + headPitchRad + 0.1F;

        supportArm.yRot = (rightHanded ? 0.8F : -0.8F) + headYawRad;
        supportArm.xRot = -1.5F + headPitchRad;
        supportArm.z -= 3.0F;

        float wrapYaw = Mth.wrapDegrees(headYawRad * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
        float inward = rightHanded ? wrapYaw : -wrapYaw;
        float signedClamp = Mth.clamp(inward, -QUARTER_PI, QUARTER_PI) / QUARTER_PI;
        if (inward > 0.0F) {
            supportArm.x += (rightHanded ? -1.0F : 1.0F) * signedClamp * 4.0F;
            supportArm.z -= signedClamp * 2.0F;
            gunArm.z += signedClamp * 2.0F;
        } else {
            supportArm.z -= signedClamp * 4.0F;
        }

        if (crouched) {
            supportArm.xRot -= 0.4F;
            gunArm.xRot -= 0.4F;
        }
        applyUseOffset(gunArm, rightHanded, bayonet, scoping);
    }

    private static void applyUseOffset(ModelPart gunArm, boolean rightHanded, boolean bayonet, boolean scoping) {
        if (bayonet) {
            gunArm.x += 4.0F * (rightHanded ? 1.0F : -1.0F);
            gunArm.z -= 4.0F;
        } else if (scoping) {
            gunArm.x += 3.0F * (rightHanded ? 1.0F : -1.0F);
            gunArm.z -= 1.0F;
            gunArm.y -= 1.0F;
        }
    }

    /** Clears reflection caches during client reset. */
    static void clear() {
        McaMobCompat.debug("Cleared Artifice firearm pose caches ({} item types)", IS_RELOADING_METHODS.size());
        IS_RELOADING_METHODS.clear();
        RELOAD_ACCESSORS.clear();
        FIRE_DELAY_ACCESSORS.clear();
    }
}
