package dev.otectus.mcamobcompat.integration.bettermobcombat;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Method;

/**
 * Common/server-side reflective bridge from MCA 7.7+'s {@code ExtendedMeleeAttackTask} to
 * <b>Better Mob Combat</b> when Better Mob Combat is loaded without Better Mob Combat - Reimagined.
 *
 * <p>Better Mob Combat 1.3.0 only targets MCA's legacy {@code forge.net.mca} / {@code fabric.net.mca}
 * package roots; on MCA 7.7+ ({@code conczin.mca}), this bridge forwards range checks and attack
 * windups to Better Mob Combat's server APIs without statically linking any Better Mob Combat or
 * Better Combat class.
 */
public final class BetterMobCombatBridge {

    private static volatile boolean bound;
    private static volatile boolean failed;

    private static Method getServerConfigHelper;
    private static Method isBlacklistedForBetterCombat;
    private static Method weaponRegistryGetAttributes;
    private static Method weaponAttributesAttacks;
    private static Method weaponAttributesAttackRange;
    private static Method entityGetCurrentAttack;
    private static Method attackHandAttack;
    private static Method mobCombatIsAttackReady;
    private static Method mobCombatIsWithinAttackRange;
    private static Method mobCombatSetDelayedUpswing;
    private static Method mobWindupStartUpswing;
    private static Method mobWindupGetAttackCooldown;

    private static volatile Method taskGetTarget;
    private static volatile Class<?> taskGetTargetOwner;

    private BetterMobCombatBridge() {
    }

    /** Whether Better Mob Combat server-side task bridging should run right now. */
    public static boolean isActive() {
        return !failed
                && BetterMobCombatModule.isModuleActive()
                && !BetterMobCombatReimaginedModule.isModuleActive()
                && ensureBound();
    }

    /**
     * Checks Better Combat's weapon attack range for {@code attacker} against {@code target}.
     * Returns {@code null} when Better Mob Combat is inactive, the mob is blacklisted, or the held
     * item has no Better Combat weapon attributes (falling back to MCA's vanilla range check).
     */
    public static Boolean checkWithinRange(LivingEntity attacker, LivingEntity target) {
        if (!(attacker instanceof Mob mob) || target == null || !isActive()) {
            return null;
        }
        try {
            if (isBlacklisted(mob)) {
                return null;
            }
            Object attributes = weaponAttributesOf(mob);
            if (attributes == null) {
                return null;
            }
            Object currentAttack = entityGetCurrentAttack.invoke(mob);
            if (currentAttack == null) {
                return null;
            }
            Object attack = attackHandAttack.invoke(currentAttack);
            double range = ((Number) weaponAttributesAttackRange.invoke(attributes)).doubleValue();
            return Boolean.TRUE.equals(mobCombatIsWithinAttackRange.invoke(null, mob, target, attack, range));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
            return null;
        }
    }

    /**
     * Starts a Better Mob Combat delayed upswing on {@code mob} when holding a Better Combat weapon.
     * Returns {@code true} if Better Mob Combat owns the attack (cancelling vanilla instant damage),
     * or {@code false} to fall back to MCA's vanilla melee attack.
     */
    public static boolean startAttack(Object task, ServerLevel level, Mob mob) {
        if (task == null || level == null || mob == null || !isActive()) {
            return false;
        }
        try {
            if (isBlacklisted(mob)) {
                return false;
            }
            Object attributes = weaponAttributesOf(mob);
            if (attributes == null) {
                return false;
            }
            Object currentAttack = entityGetCurrentAttack.invoke(mob);
            if (currentAttack == null) {
                return false;
            }
            LivingEntity target = resolveTarget(task, mob);
            if (target != null && Boolean.TRUE.equals(mobCombatIsAttackReady.invoke(null, mob))) {
                Object attack = attackHandAttack.invoke(currentAttack);
                double range = ((Number) weaponAttributesAttackRange.invoke(attributes)).doubleValue();
                if (Boolean.TRUE.equals(mobCombatIsWithinAttackRange.invoke(null, mob, target, attack, range))) {
                    Runnable delayed = () -> triggerUpswing(mob, target, attributes);
                    mobCombatSetDelayedUpswing.invoke(null, mob, delayed);
                }
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
            return false;
        }
    }

    private static void triggerUpswing(Mob mob, LivingEntity target, Object attributes) {
        if (failed) {
            return;
        }
        try {
            BehaviorUtils.lookAtEntity(mob, target);
            mobWindupStartUpswing.invoke(mob, attributes);
            int cooldown = ((Number) mobWindupGetAttackCooldown.invoke(mob)).intValue();
            mob.getBrain().setMemoryWithExpiry(MemoryModuleType.ATTACK_COOLING_DOWN, true, cooldown);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
        }
    }

    private static boolean isBlacklisted(Mob mob) throws ReflectiveOperationException {
        if (getServerConfigHelper == null || isBlacklistedForBetterCombat == null) {
            return false;
        }
        Object helper = getServerConfigHelper.invoke(null);
        return helper != null && Boolean.TRUE.equals(isBlacklistedForBetterCombat.invoke(helper, mob));
    }

    private static Object weaponAttributesOf(Mob mob) throws ReflectiveOperationException {
        Object attributes = weaponRegistryGetAttributes.invoke(null, mob.getMainHandItem());
        if (attributes == null || weaponAttributesAttacks.invoke(attributes) == null) {
            return null;
        }
        return attributes;
    }

    private static LivingEntity resolveTarget(Object task, Mob mob) throws ReflectiveOperationException {
        Class<?> type = task.getClass();
        Method method = taskGetTarget;
        if (method == null || taskGetTargetOwner != type) {
            method = type.getDeclaredMethod("getTarget", Mob.class);
            method.setAccessible(true);
            taskGetTarget = method;
            taskGetTargetOwner = type;
        }
        Object result = method.invoke(task, mob);
        return result instanceof LivingEntity living ? living : null;
    }

    private static synchronized boolean ensureBound() {
        if (bound) {
            return mobCombatSetDelayedUpswing != null;
        }
        if (failed) {
            return false;
        }
        try {
            ClassLoader loader = BetterMobCombatBridge.class.getClassLoader();
            Class<?> bmcClass = Class.forName("me.Thelnfamous1.bettermobcombat.BetterMobCombat", false, loader);
            getServerConfigHelper = bmcClass.getMethod("getServerConfigHelper");
            isBlacklistedForBetterCombat = getServerConfigHelper.getReturnType()
                    .getMethod("isBlacklistedForBetterCombat", Entity.class);

            Class<?> weaponRegistry = Class.forName("net.bettercombat.logic.WeaponRegistry", false, loader);
            weaponRegistryGetAttributes = weaponRegistry.getMethod("getAttributes", ItemStack.class);

            Class<?> weaponAttributes = Class.forName("net.bettercombat.api.WeaponAttributes", false, loader);
            weaponAttributesAttacks = weaponAttributes.getMethod("attacks");
            weaponAttributesAttackRange = weaponAttributes.getMethod("attackRange");

            Class<?> attackClass = Class.forName("net.bettercombat.api.WeaponAttributes$Attack", false, loader);
            Class<?> playerBc = Class.forName("net.bettercombat.api.EntityPlayer_BetterCombat", false, loader);
            entityGetCurrentAttack = playerBc.getMethod("getCurrentAttack");

            Class<?> attackHand = Class.forName("net.bettercombat.api.AttackHand", false, loader);
            attackHandAttack = attackHand.getMethod("attack");

            Class<?> helper = Class.forName("me.Thelnfamous1.bettermobcombat.logic.MobCombatHelper", false, loader);
            mobCombatIsAttackReady = helper.getMethod("isAttackReady", Mob.class);
            mobCombatIsWithinAttackRange = helper.getMethod("isWithinAttackRange",
                    LivingEntity.class, Entity.class, attackClass, double.class);
            mobCombatSetDelayedUpswing = helper.getMethod("setDelayedUpswing", Mob.class, Runnable.class);

            Class<?> windup = Class.forName("me.Thelnfamous1.bettermobcombat.api.MobAttackWindup", false, loader);
            mobWindupStartUpswing = windup.getMethod("bettermobcombat$startUpswing", weaponAttributes);
            mobWindupGetAttackCooldown = windup.getMethod("bettermobcombat$getAttackCooldown");

            bound = true;
            McaMobCompat.LOGGER.info("Better Mob Combat bridge enabled for MCA 7.7+ melee tasks.");
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError | RuntimeException failure) {
            bound = true;
            disable(failure);
            return false;
        }
    }

    private static void disable(Throwable failure) {
        if (!failed) {
            failed = true;
            McaMobCompat.LOGGER.warn("Better Mob Combat melee task bridge failed and is off for this session; "
                    + "falling back to vanilla MCA melee timing.", failure);
        }
    }

    /** Clears resolved handles for tests or session resets. */
    public static void reset() {
        bound = false;
        failed = false;
        getServerConfigHelper = null;
        isBlacklistedForBetterCombat = null;
        weaponRegistryGetAttributes = null;
        weaponAttributesAttacks = null;
        weaponAttributesAttackRange = null;
        entityGetCurrentAttack = null;
        attackHandAttack = null;
        mobCombatIsAttackReady = null;
        mobCombatIsWithinAttackRange = null;
        mobCombatSetDelayedUpswing = null;
        mobWindupStartUpswing = null;
        mobWindupGetAttackCooldown = null;
        taskGetTarget = null;
        taskGetTargetOwner = null;
    }
}
