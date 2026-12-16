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
 * Keeps an actor's look goals, target goals, and actor-held targeting conditions from choosing hidden MCA persons.
 *
 * <p>The person is pinned inside the actor's hitbox. Vanilla's look goals ({@code LookAtPlayerGoal} and every goal
 * built on it) and native targeting scans -- including target-selector goals and instance-held conditions such as
 * Villager Recruits' {@code AbstractRecruitEntity#targetingConditions} in Raid stance -- pick entities passing their
 * {@link TargetingConditions}, where an invisible entity passes within two blocks or whenever visibility/LOS testing
 * is disabled. When a hidden person wins a nearest-entity search, look goals freeze the actor's head and target scans
 * repeatedly select an invalid or allied proxy instead of real enemies.
 *
 * <p>Each non-shared {@code TargetingConditions} instance on the actor, its {@code goalSelector}, and its
 * {@code targetSelector} has its {@code selector} narrowed in place to keep its existing predicate and exclude hidden
 * persons, discovered reflectively by field type across mappings while skipping static/shared defaults.
 */
public final class ProxyLookGuard {

    /** Re-check an actor's goals this often (ticks): native mods add goals as a role changes. */
    private static final int RESCAN_INTERVAL = 100;

    private static final Predicate<LivingEntity> NOT_A_PERSON =
            entity -> entity != null && !entity.getTags().contains(GuardProxy.TAG_PROXY) && !GuardProxy.isHiddenProxy(entity);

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

    /**
     * Narrows every non-static {@link TargetingConditions} on the actor itself, its look/behavior goals,
     * and its target goals to exclude hidden MCA persons.
     */
    public static void guard(Mob actor) {
        if (disabled || actor == null) {
            return;
        }
        try {
            narrowHolder(actor);
            for (WrappedGoal wrapped : actor.goalSelector.getAvailableGoals()) {
                narrowHolder(wrapped.getGoal());
            }
            for (WrappedGoal wrapped : actor.targetSelector.getAvailableGoals()) {
                narrowHolder(wrapped.getGoal());
            }
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disabled = true;
            McaMobCompat.LOGGER.warn("Could not keep bridged characters' targeting conditions off hidden persons; "
                    + "look or target selection may pick hidden identities.", failure);
        }
    }

    private static void narrowHolder(Object holder) throws IllegalAccessException {
        if (holder == null) {
            return;
        }
        for (Field field : conditionFields(holder.getClass())) {
            if (field.get(holder) instanceof TargetingConditions conditions) {
                narrow(conditions);
            }
        }
    }

    @SuppressWarnings("unchecked")
    static void narrow(TargetingConditions conditions) throws IllegalAccessException {
        if (conditions == null || conditions == TargetingConditions.DEFAULT) {
            return;
        }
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

    /** Every instance field of type TargetingConditions in a goal or mob class below Goal/LivingEntity. */
    public static List<Field> conditionFields(Class<?> type) {
        return CONDITION_FIELDS.computeIfAbsent(type, start -> {
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = start; c != null && c != Goal.class && c != LivingEntity.class && c != Object.class;
                 c = c.getSuperclass()) {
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
