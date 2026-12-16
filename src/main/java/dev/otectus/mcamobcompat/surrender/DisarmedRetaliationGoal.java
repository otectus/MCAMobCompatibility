package dev.otectus.mcamobcompat.surrender;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.UUID;

/**
 * Unarmed melee retaliation goal used when a disarmed actor (such as a Pillager whose crossbow was
 * knocked away) has its truce broken, so it can chase and punch its aggressor without creating a new
 * weapon item.
 */
public final class DisarmedRetaliationGoal extends Goal {

    private static final int ATTACK_INTERVAL_TICKS = 20;

    private final Mob mob;
    private LivingEntity target;
    private int attackCooldown;
    private int recalcPathTicks;

    public DisarmedRetaliationGoal(Mob mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!SurrenderConfig.enabled() || !SurrenderState.isRetaliating(mob) || !mob.isAlive()
                || !SurrenderWeapons.heldWeaponSlots(mob).isEmpty()) {
            return false;
        }
        LivingEntity resolved = resolveAggressor();
        if (!validTarget(resolved)) {
            return false;
        }
        this.target = resolved;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return SurrenderConfig.enabled() && SurrenderState.isRetaliating(mob) && mob.isAlive()
                && SurrenderWeapons.heldWeaponSlots(mob).isEmpty() && validTarget(resolveAggressor());
    }

    @Override
    public void start() {
        this.attackCooldown = 0;
        this.recalcPathTicks = 0;
        if (target != null) {
            mob.setTarget(target);
            mob.setAggressive(true);
        }
    }

    @Override
    public void stop() {
        this.target = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        LivingEntity aggressor = resolveAggressor();
        if (!validTarget(aggressor)) {
            this.target = null;
            return;
        }
        this.target = aggressor;
        mob.setTarget(aggressor);
        mob.setAggressive(true);
        mob.getLookControl().setLookAt(aggressor, 30.0F, 30.0F);
        double distSqr = mob.distanceToSqr(aggressor);
        if (--recalcPathTicks <= 0) {
            recalcPathTicks = 4;
            mob.getNavigation().moveTo(aggressor, 1.15D);
        }
        if (attackCooldown > 0) {
            attackCooldown--;
        }
        double reach = (double) (mob.getBbWidth() * 2.0F * mob.getBbWidth() * 2.0F + aggressor.getBbWidth()) + 1.0D;
        if (distSqr <= reach && attackCooldown <= 0) {
            attackCooldown = ATTACK_INTERVAL_TICKS;
            mob.swing(InteractionHand.MAIN_HAND);
            if (mob.getAttribute(Attributes.ATTACK_DAMAGE) != null) {
                mob.doHurtTarget(aggressor);
            } else {
                aggressor.hurt(mob.damageSources().mobAttack(mob), 2.0F);
            }
        }
    }

    private LivingEntity resolveAggressor() {
        UUID id = SurrenderState.aggressor(mob);
        if (id != null && mob.level() instanceof ServerLevel level) {
            Entity entity = level.getEntity(id);
            if (entity instanceof LivingEntity living && validTarget(living)) {
                return living;
            }
        }
        LivingEntity currentTarget = mob.getTarget();
        return validTarget(currentTarget) ? currentTarget : null;
    }

    private boolean validTarget(LivingEntity candidate) {
        if (candidate == null || !candidate.isAlive() || candidate.level() != mob.level()) {
            return false;
        }
        if (candidate instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        return true;
    }

    /** Attaches {@link DisarmedRetaliationGoal} once on {@code mob}. */
    public static void attachIfAbsent(Mob mob) {
        if (mob == null || mob.level().isClientSide) {
            return;
        }
        for (WrappedGoal wg : mob.goalSelector.getAvailableGoals()) {
            if (wg.getGoal() instanceof DisarmedRetaliationGoal) {
                return;
            }
        }
        mob.goalSelector.addGoal(2, new DisarmedRetaliationGoal(mob));
    }

    /** Detaches {@link DisarmedRetaliationGoal} cleanly. */
    public static void detach(Mob mob) {
        if (mob == null || mob.level().isClientSide) {
            return;
        }
        mob.goalSelector.removeAllGoals(goal -> goal instanceof DisarmedRetaliationGoal);
    }
}
