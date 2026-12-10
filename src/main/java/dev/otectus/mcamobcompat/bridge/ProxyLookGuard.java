package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Keeps an actor's look goals from choosing its own hidden person.
 *
 * <p>The person is pinned inside the actor's hitbox. Vanilla's look goals -- {@code LookAtPlayerGoal} for
 * {@code Mob.class} or {@code LivingEntity.class}, and every goal built on it -- pick the nearest living entity
 * that passes the goal's {@link TargetingConditions}, and an invisible entity still passes within two blocks
 * ({@code max(range * visibility, 2.0)}). So the nearest one was always the actor's own person, at distance
 * zero, and {@code LookControl} turns no head toward a point with no horizontal offset: the actor stopped
 * turning its head, and an idle body follows the head, so the actor kept the yaw it had when it last moved --
 * a freshly spawned or loaded mob's yaw 0, south. A plain MCA villager has no person inside it, which is why
 * only bridged characters froze.
 *
 * <p>Each goal builds its own {@code TargetingConditions}, and {@code TargetingConditions#selector} narrows it in
 * place; the goal's existing selector is kept and "is not a hidden person" is added to it. Both fields are found
 * by type, never by name, so the same code runs on every mapping. Nothing else about the goals changes.
 */
public final class ProxyLookGuard {

    /** Re-check an actor's goals this often (ticks): native mods add goals as a role changes. */
    private static final int RESCAN_INTERVAL = 100;

    private static final Predicate<LivingEntity> NOT_A_PERSON = entity -> !entity.getTags().contains(GuardProxy.TAG_PROXY);

    /** Conditions already narrowed, by identity. */
    private static final Set<TargetingConditions> GUARDED = Collections.newSetFromMap(new WeakHashMap<>());

    private static final Map<Class<?>, List<Field>> CONDITION_FIELDS = new ConcurrentHashMap<>();

    /** Actors seen at least once, so each is guarded on its first bridged tick and then periodically. */
    private static final Set<Mob> SEEN = Collections.newSetFromMap(new WeakHashMap<>());

    private static volatile Field selectorField;
    private static volatile boolean disabled;

    private ProxyLookGuard() {
    }

    /** From the actor's server tick; cheap except every {@link #RESCAN_INTERVAL} ticks per actor. */
    public static void tick(Mob actor) {
        if (disabled) {
            return;
        }
        boolean first;
        synchronized (SEEN) {
            first = SEEN.add(actor);
        }
        if (!first && (actor.tickCount + actor.getId()) % RESCAN_INTERVAL != 0) {
            return;
        }
        guard(actor);
    }

    /** Narrows every targeting condition of the actor's goals to exclude hidden persons. */
    public static void guard(Mob actor) {
        if (disabled) {
            return;
        }
        try {
            for (WrappedGoal wrapped : actor.goalSelector.getAvailableGoals()) {
                Goal goal = wrapped.getGoal();
                for (Field field : conditionFields(goal.getClass())) {
                    if (field.get(goal) instanceof TargetingConditions conditions) {
                        narrow(conditions);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disabled = true;
            McaMobCompat.LOGGER.warn("Could not keep bridged characters' look goals off their hidden persons; they may "
                    + "stop turning their heads while idle.", failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static void narrow(TargetingConditions conditions) throws IllegalAccessException {
        synchronized (GUARDED) {
            if (!GUARDED.add(conditions)) {
                return;
            }
        }
        Field selector = selectorField();
        Predicate<LivingEntity> existing = selector == null ? null : (Predicate<LivingEntity>) selector.get(conditions);
        conditions.selector(existing == null ? NOT_A_PERSON : existing.and(NOT_A_PERSON));
    }

    /** TargetingConditions' one {@code Predicate} field: the selector. */
    private static Field selectorField() {
        Field found = selectorField;
        if (found == null) {
            for (Field field : TargetingConditions.class.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && Predicate.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    found = field;
                    break;
                }
            }
            if (found == null) {
                throw new IllegalStateException("TargetingConditions has no selector field");
            }
            selectorField = found;
        }
        return found;
    }

    /** Every instance field of type TargetingConditions in a goal class and its superclasses below Goal. */
    public static List<Field> conditionFields(Class<?> type) {
        return CONDITION_FIELDS.computeIfAbsent(type, start -> {
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = start; c != null && c != Goal.class && c != Object.class; c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && field.getType() == TargetingConditions.class) {
                        field.setAccessible(true);
                        fields.add(field);
                    }
                }
            }
            return List.copyOf(fields);
        });
    }
}
