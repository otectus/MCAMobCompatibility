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
import net.minecraft.world.item.ProjectileWeaponItem;

import java.lang.reflect.Method;

/**
 * Common/server-side reflective bridge from MCA 7.7+'s {@code ExtendedMeleeAttackTask} to
 * <b>Better Mob Combat</b> when Better Mob Combat is loaded without Better Mob Combat - Reimagined,
 * plus shared Better Combat weapon-reach queries used to keep Guard Villagers melee positioning
 * inside active Better Combat / Better Mob Combat weapon hitboxes.
 *
 * <p>Better Mob Combat 1.3.0 only targets MCA's legacy {@code forge.net.mca} / {@code fabric.net.mca}
 * package roots; on MCA 7.7+ ({@code conczin.mca}), this bridge forwards range checks and attack
 * windups to Better Mob Combat's server APIs without statically linking any Better Mob Combat or
 * Better Combat class.
 */
public final class BetterMobCombatBridge {

    private static volatile boolean betterCombatBound;
    private static volatile boolean betterCombatFailed;
    private static volatile boolean bound;
    private static volatile boolean failed;

    private static Method getServerConfigHelper;
    private static Method isBlacklistedForBetterCombat;
    private static Method weaponRegistryGetAttributes;
    private static Method weaponAttributesAttacks;
    private static Method weaponAttributesAttackRange;
    private static Method weaponAttributesRangeBonus;
    private static Method attackRangeMultiplier;
    private static Class<?> entityBetterCombatClass;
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
     * Returns Better Combat's effective melee reach in blocks for a guard holding a Better Combat melee
     * weapon while Better Mob Combat or Better Mob Combat - Reimagined is active, or {@link Double#NaN}
     * when native Guard Villagers reach applies.
     */
    public static double effectiveGuardMeleeReach(Mob guard) {
        if (guard == null || (!BetterMobCombatModule.isModuleActive()
                && !BetterMobCombatReimaginedModule.isModuleActive())) {
            return Double.NaN;
        }
        ItemStack mainHand = guard.getMainHandItem();
        if (mainHand.isEmpty() || mainHand.getItem() instanceof ProjectileWeaponItem) {
            return Double.NaN;
        }
        if (!ensureBetterCombatBound()) {
            return Double.NaN;
        }
        try {
            if (isActive() && isBlacklisted(guard)) {
                return Double.NaN;
            }
            Object attributes = weaponAttributesOf(guard);
            if (attributes == null) {
                return Double.NaN;
            }
            double range = ((Number) weaponAttributesAttackRange.invoke(attributes)).doubleValue();
            if (range <= 0.0D) {
                double bonus = weaponAttributesRangeBonus != null
                        ? ((Number) weaponAttributesRangeBonus.invoke(attributes)).doubleValue() : 0.0D;
                range = 2.5D + bonus;
            }
            double multiplier = currentAttackRangeMultiplier(guard, attributes);
            return Math.max(0.5D, range * multiplier);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            McaMobCompat.debug("Could not inspect Better Combat reach for guard {}: {}",
                    guard.getUUID(), failure.toString());
            return Double.NaN;
        }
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

    private static double currentAttackRangeMultiplier(Mob mob, Object attributes)
            throws ReflectiveOperationException {
        if (attackRangeMultiplier == null) {
            return 1.0D;
        }
        if (entityBetterCombatClass != null && entityBetterCombatClass.isInstance(mob)) {
            Object currentAttack = entityGetCurrentAttack.invoke(mob);
            if (currentAttack != null) {
                Object attack = attackHandAttack.invoke(currentAttack);
                if (attack != null) {
                    return Math.max(0.05D, ((Number) attackRangeMultiplier.invoke(attack)).doubleValue());
                }
            }
        }
        Object attacks = weaponAttributesAttacks.invoke(attributes);
        if (attacks instanceof Object[] array && array.length > 0) {
            double shortest = Double.POSITIVE_INFINITY;
            for (Object entry : array) {
                if (entry != null) {
                    shortest = Math.min(shortest,
                            Math.max(0.05D, ((Number) attackRangeMultiplier.invoke(entry)).doubleValue()));
                }
            }
            if (Double.isFinite(shortest)) {
                return shortest;
            }
        }
        return 1.0D;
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
        if (attributes == null) {
            return null;
        }
        Object attacks = weaponAttributesAttacks.invoke(attributes);
        if (attacks == null || (attacks instanceof Object[] array && array.length == 0)) {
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

    private static boolean ensureBetterCombatBound() {
        if (betterCombatBound) {
            return !betterCombatFailed && weaponRegistryGetAttributes != null;
        }
        if (betterCombatFailed) {
            return false;
        }
        return ensureBetterCombatBoundSync();
    }

    private static synchronized boolean ensureBetterCombatBoundSync() {
        if (betterCombatBound) {
            return !betterCombatFailed && weaponRegistryGetAttributes != null;
        }
        if (betterCombatFailed) {
            return false;
        }
        try {
            ClassLoader loader = BetterMobCombatBridge.class.getClassLoader();
            Class<?> weaponRegistry = Class.forName("net.bettercombat.logic.WeaponRegistry", false, loader);
            weaponRegistryGetAttributes = weaponRegistry.getMethod("getAttributes", ItemStack.class);

            Class<?> weaponAttributes = Class.forName("net.bettercombat.api.WeaponAttributes", false, loader);
            weaponAttributesAttacks = weaponAttributes.getMethod("attacks");
            weaponAttributesAttackRange = weaponAttributes.getMethod("attackRange");
            weaponAttributesRangeBonus = optionalMethod(weaponAttributes, "rangeBonus");

            Class<?> attackClass = Class.forName("net.bettercombat.api.WeaponAttributes$Attack", false, loader);
            attackRangeMultiplier = optionalMethod(attackClass, "rangeMultiplier");

            entityBetterCombatClass = Class.forName("net.bettercombat.api.EntityPlayer_BetterCombat", false, loader);
            entityGetCurrentAttack = entityBetterCombatClass.getMethod("getCurrentAttack");

            Class<?> attackHand = Class.forName("net.bettercombat.api.AttackHand", false, loader);
            attackHandAttack = attackHand.getMethod("attack");

            betterCombatBound = true;
            return true;
        } catch (ClassNotFoundException | NoSuchMethodException | LinkageError | RuntimeException failure) {
            betterCombatBound = true;
            betterCombatFailed = true;
            McaMobCompat.debug("Better Combat weapon attributes are unavailable for guard reach checks: {}",
                    failure.toString());
            return false;
        }
    }

    private static boolean ensureBound() {
        if (bound) {
            return !failed && mobCombatSetDelayedUpswing != null;
        }
        if (failed) {
            return false;
        }
        return ensureBoundSync();
    }

    private static synchronized boolean ensureBoundSync() {
        if (bound) {
            return !failed && mobCombatSetDelayedUpswing != null;
        }
        if (failed) {
            return false;
        }
        if (!ensureBetterCombatBound()) {
            bound = true;
            failed = true;
            return false;
        }
        try {
            ClassLoader loader = BetterMobCombatBridge.class.getClassLoader();
            Class<?> bmcClass = Class.forName("me.Thelnfamous1.bettermobcombat.BetterMobCombat", false, loader);
            getServerConfigHelper = bmcClass.getMethod("getServerConfigHelper");
            isBlacklistedForBetterCombat = getServerConfigHelper.getReturnType()
                    .getMethod("isBlacklistedForBetterCombat", Entity.class);

            Class<?> weaponAttributes = Class.forName("net.bettercombat.api.WeaponAttributes", false, loader);
            Class<?> attackClass = Class.forName("net.bettercombat.api.WeaponAttributes$Attack", false, loader);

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

    private static Method optionalMethod(Class<?> owner, String name) {
        try {
            return owner.getMethod(name);
        } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
            return null;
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
    public static synchronized void reset() {
        betterCombatBound = false;
        betterCombatFailed = false;
        bound = false;
        failed = false;
        getServerConfigHelper = null;
        isBlacklistedForBetterCombat = null;
        weaponRegistryGetAttributes = null;
        weaponAttributesAttacks = null;
        weaponAttributesAttackRange = null;
        weaponAttributesRangeBonus = null;
        attackRangeMultiplier = null;
        entityBetterCombatClass = null;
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
