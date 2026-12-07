package dev.otectus.mcamobcompat.integration.guardvillagers;

import dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatBridge;
import dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatModule;
import dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.AABB;

import java.util.EnumSet;

/**
 * Zero-flag follow-up goal for Guard Villagers guards when Better Mob Combat (or Reimagined) is active.
 *
 * <p>{@code Guard$GuardMeleeGoal} stops navigation at 2.0-2.5 blocks, strafes backward inside 3.0
 * blocks, and starts melee swings at vanilla/inflated distances while Better Combat weapons delay
 * damage into a shorter oriented hitbox. Ticking strictly after {@code GuardMeleeGoal} lets a
 * melee guard finish closing into the weapon's reach and hold steady through windup without
 * altering native reach, cooldown, or bow/crossbow behavior.
 */
public final class GuardMeleeCombatGoal extends Goal {

    /** Matches Guard Villagers' {@code GuardMeleeGoal} movement speed modifier. */
    private static final double APPROACH_SPEED = 0.8D;
    private static final int GOAL_PRIORITY = 4;

    private final Mob guard;
    private int repathDelay;

    public GuardMeleeCombatGoal(Mob guard) {
        this.guard = guard;
        this.setFlags(EnumSet.noneOf(Flag.class));
    }

    /** Idempotently attaches this goal after native guard goals when a Better Mob Combat mod is active. */
    public static void attachIfNeeded(Mob mob) {
        if ((!BetterMobCombatModule.isModuleActive() && !BetterMobCombatReimaginedModule.isModuleActive())
                || !GuardReflection.isGuardVillagersGuard(mob)) {
            return;
        }
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof GuardMeleeCombatGoal) {
                return;
            }
        }
        mob.goalSelector.addGoal(GOAL_PRIORITY, new GuardMeleeCombatGoal(mob));
    }

    @Override
    public boolean canUse() {
        if (!guard.isAlive() || guard.isUsingItem()) {
            return false;
        }
        LivingEntity target = guard.getTarget();
        if (target == null || !target.isAlive() || guard.distanceTo(target) > 4.5F) {
            return false;
        }
        return !Double.isNaN(BetterMobCombatBridge.effectiveGuardMeleeReach(guard));
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        repathDelay = 0;
    }

    @Override
    public void stop() {
        repathDelay = 0;
    }

    @Override
    public void tick() {
        LivingEntity target = guard.getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }
        double reach = BetterMobCombatBridge.effectiveGuardMeleeReach(guard);
        if (Double.isNaN(reach)) {
            return;
        }
        AABB guardBox = guard.getBoundingBox();
        AABB targetBox = target.getBoundingBox();
        double verticalGap = Math.max(0.0D,
                Math.max(targetBox.minY - guardBox.maxY, guardBox.minY - targetBox.maxY));
        if (verticalGap > 1.5D) {
            return;
        }
        double dx = Math.max(0.0D, Math.max(targetBox.minX - guard.getX(), guard.getX() - targetBox.maxX));
        double dz = Math.max(0.0D, Math.max(targetBox.minZ - guard.getZ(), guard.getZ() - targetBox.maxZ));
        double horizDistToBox = Math.hypot(dx, dz);

        double engageReach = Math.max(0.65D, reach - 0.45D);
        double closeFloor = Math.min(0.75D, engageReach * 0.40D);

        if (horizDistToBox > engageReach) {
            guard.getMoveControl().strafe(0.0F, 0.0F);
            guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
            guard.lookAt(target, 30.0F, 30.0F);
            if (guard.getNavigation().isDone() || --repathDelay <= 0) {
                guard.getNavigation().moveTo(target, APPROACH_SPEED);
                repathDelay = 4;
            }
            if (guard.getNavigation().isDone()) {
                guard.getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), APPROACH_SPEED);
            }
        } else if (horizDistToBox >= closeFloor) {
            guard.getMoveControl().strafe(0.0F, 0.0F);
            guard.getNavigation().stop();
            guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
            guard.lookAt(target, 30.0F, 30.0F);
            repathDelay = 0;
        }
    }
}
