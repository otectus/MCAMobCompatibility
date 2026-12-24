package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.character.InteractionAttention;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;

/**
 * High-priority goal attached only while an actor is surrendered, holding movement, look and target
 * selection calmly without mutating native goal instances permanently. Leaves {@link Goal.Flag#JUMP}
 * free so {@code FloatGoal} keeps the actor afloat in water.
 */
public final class SurrenderCalmGoal extends Goal {

    private final Mob mob;
    private int scanTicks;

    public SurrenderCalmGoal(Mob mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        return SurrenderConfig.enabled() && SurrenderState.isCalm(mob) && mob.isAlive();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        scanTicks = 0;
        mob.targetSelector.disableControlFlag(Goal.Flag.TARGET);
        SurrenderCombat.interruptActiveCombat(mob);
    }

    @Override
    public void stop() {
        mob.targetSelector.enableControlFlag(Goal.Flag.TARGET);
    }

    @Override
    public void tick() {
        SurrenderCombat.interruptActiveCombat(mob);
        Player attended = InteractionAttention.attendedPlayer(mob);
        Player lookTarget = attended != null ? attended : mob.level().getNearestPlayer(mob, 8.0D);
        if (lookTarget != null) {
            mob.getLookControl().setLookAt(lookTarget, 30.0F, 30.0F);
        }
        if ((scanTicks++ % 10) == 0 && mob.level() instanceof ServerLevel level) {
            SurrenderCombat.disengageDefenders(level, mob, 16.0D);
        }
    }

    /** Ensures {@link SurrenderCalmGoal} is attached to {@code mob} without duplicates. */
    public static void attachIfAbsent(Mob mob) {
        if (mob == null || mob.level().isClientSide) {
            return;
        }
        for (WrappedGoal wg : mob.goalSelector.getAvailableGoals()) {
            if (wg.getGoal() instanceof SurrenderCalmGoal) {
                return;
            }
        }
        mob.goalSelector.addGoal(-1, new SurrenderCalmGoal(mob));
    }

    /** Removes {@link SurrenderCalmGoal} cleanly and re-enables target selection. */
    public static void detach(Mob mob) {
        if (mob == null || mob.level().isClientSide) {
            return;
        }
        mob.targetSelector.enableControlFlag(Goal.Flag.TARGET);
        mob.goalSelector.removeAllGoals(goal -> goal instanceof SurrenderCalmGoal);
    }
}
