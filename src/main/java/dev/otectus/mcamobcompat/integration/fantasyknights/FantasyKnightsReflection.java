package dev.otectus.mcamobcompat.integration.fantasyknights;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Side-safe, zero-static-link state reader for Fantasy Knights &amp; Factions ({@code villagerpatrols}).
 *
 * <p>Uses only persistent NBT keys written by {@code AbstractWorldEvent} and unobfuscated zero-arg
 * methods ({@code isPrisonerRestrained}, {@code isFemale}) cached per entity class with a strict
 * entry bound and {@link LinkageError}/{@link RuntimeException} isolation.
 */
public final class FantasyKnightsReflection {

    /** Persistent-data key set by {@code villagerpatrols} world events on temporary patrol/event mobs. */
    public static final String KEY_EVENT_ENTITY = "villagerpatrols_event_entity";
    public static final String KEY_GROUP_TYPE = "villagerpatrols_group_type";
    public static final String KEY_GROUP_ROLE = "villagerpatrols_group_role";

    private static final int CACHE_LIMIT = 64;
    private static final Map<Class<?>, Optional<Method>> PRISONER_METHOD = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> FEMALE_METHOD = new ConcurrentHashMap<>();

    private FantasyKnightsReflection() {
    }

    /** True when {@code actor} was spawned by a temporary Fantasy Knights world event. */
    public static boolean isWorldEventEntity(Entity actor) {
        if (actor == null) {
            return false;
        }
        CompoundTag data = actor.getPersistentData();
        return data.getBoolean(KEY_EVENT_ENTITY);
    }

    /** Optional group type string stamped by Fantasy Knights world events, or empty. */
    public static String groupType(Entity actor) {
        if (actor == null) {
            return "";
        }
        return actor.getPersistentData().getString(KEY_GROUP_TYPE);
    }

    /** True when {@code actor} is a currently restrained prisoner awaiting rescue. */
    public static boolean isPrisonerRestrained(Mob actor) {
        if (actor == null) {
            return false;
        }
        Method m = lookupBoolMethod(actor.getClass(), "isPrisonerRestrained", PRISONER_METHOD);
        if (m == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(m.invoke(actor));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return false;
        }
    }

    /** Reads {@code isFemale()} when present on the actor class, or empty if unavailable. */
    public static Optional<Boolean> isFemale(Mob actor) {
        if (actor == null) {
            return Optional.empty();
        }
        Method m = lookupBoolMethod(actor.getClass(), "isFemale", FEMALE_METHOD);
        if (m == null) {
            return Optional.empty();
        }
        try {
            Object v = m.invoke(actor);
            return v instanceof Boolean b ? Optional.of(b) : Optional.empty();
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return Optional.empty();
        }
    }

    private static Method lookupBoolMethod(Class<?> type, String name, Map<Class<?>, Optional<Method>> cache) {
        Optional<Method> existing = cache.get(type);
        if (existing != null) {
            return existing.orElse(null);
        }
        Method found = null;
        try {
            Method candidate = type.getMethod(name);
            if (candidate.getReturnType() == boolean.class || candidate.getReturnType() == Boolean.class) {
                found = candidate;
            }
        } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
            found = null;
        }
        if (cache.size() >= CACHE_LIMIT) {
            cache.clear();
        }
        cache.put(type, Optional.ofNullable(found));
        return found;
    }

    public static void clear() {
        PRISONER_METHOD.clear();
        FEMALE_METHOD.clear();
    }
}
