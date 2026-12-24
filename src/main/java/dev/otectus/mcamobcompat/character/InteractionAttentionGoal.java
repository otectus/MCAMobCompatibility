package dev.otectus.mcamobcompat.character;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

/**
 * Temporary, high-priority native AI goal attached ONLY while a bridged mob is actively holding
 * attention for an interacting or conversing player.
 *
 * <p>Locks {@link Goal.Flag#MOVE} and {@link Goal.Flag#LOOK} so competing wander, stroll, patrol,
 * follow, work, and look-around goals are cleanly suspended without computing paths or mutating
 * their internal state. Deliberately leaves {@link Goal.Flag#JUMP} (so {@code FloatGoal} keeps the
 * mob afloat in water) and {@link Goal.Flag#TARGET} (so {@code targetSelector} still spots incoming
 * threats immediately) untouched. Never modifies {@code goalSelector} from inside its own lifecycle
 * callbacks, preventing any {@code ConcurrentModificationException} during goal iteration.
 */
public final class InteractionAttentionGoal extends Goal {

    /**
     * Higher priority than standard priority-0+ movement/look goals, while explicitly yielding to
     * {@code SurrenderCalmGoal} (priority -1) via {@link InteractionAttention#isGoalActive(Mob)}
     * so calm surrender's {@code TARGET} flag lock is never preempted.
     */
    static final int PRIORITY = -2;

    private final Mob actor;

    InteractionAttentionGoal(Mob actor) {
        this.actor = actor;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return InteractionAttention.isGoalActive(actor);
    }

    @Override
    public boolean canContinueToUse() {
        return InteractionAttention.isGoalActive(actor);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        InteractionAttention.applyGoalHold(actor);
    }

    @Override
    public void tick() {
        InteractionAttention.applyGoalHold(actor);
    }

    @Override
    public void stop() {
        // Nothing permanent was mutated on the mob; native goals resume cleanly on the next tick.
    }
}
