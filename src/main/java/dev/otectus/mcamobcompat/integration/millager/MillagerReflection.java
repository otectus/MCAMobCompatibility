package dev.otectus.mcamobcompat.integration.millager;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Side-safe, zero-static-link state reader for Millager: Village Defenders ({@code millager}).
 *
 * <p>Reads unobfuscated methods declared on {@code AbstractMillager} ({@code getGoetyRaidOwner},
 * {@code shouldRetaliateAgainst}, {@code isSquadLeader}, {@code getPatrolTarget}) with bounded
 * class caching and {@link LinkageError}/{@link RuntimeException} isolation.
 */
public final class MillagerReflection {

    private static final int CACHE_LIMIT = 32;
    private static final Map<Class<?>, Optional<Method>> GOETY_OWNER = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> RETALIATE_AGAINST = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> SQUAD_LEADER = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> PATROL_TARGET = new ConcurrentHashMap<>();

    private MillagerReflection() {
    }

    /** True when this Millager belongs to a Goety raid owner rather than standard village defense. */
    public static boolean isGoetyRaidOwned(Mob actor) {
        return goetyRaidOwner(actor) != null;
    }

    public static UUID goetyRaidOwner(Mob actor) {
        if (actor == null) {
            return null;
        }
        Method m = lookup(actor.getClass(), "getGoetyRaidOwner", GOETY_OWNER);
        if (m == null) {
            return null;
        }
        try {
            Object v = m.invoke(actor);
            return v instanceof UUID uuid ? uuid : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    /** True when this defender has been provoked into retaliating against {@code player}. */
    public static boolean shouldRetaliateAgainst(Mob actor, Player player) {
        if (actor == null || player == null) {
            return false;
        }
        Method m = lookup(actor.getClass(), "shouldRetaliateAgainst", RETALIATE_AGAINST, Player.class);
        if (m == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(m.invoke(actor, player));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return false;
        }
    }

    public static boolean isSquadLeader(Mob actor) {
        if (actor == null) {
            return false;
        }
        Method m = lookup(actor.getClass(), "isSquadLeader", SQUAD_LEADER);
        if (m == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(m.invoke(actor));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return false;
        }
    }

    public static boolean hasPatrolTarget(Mob actor) {
        if (actor == null) {
            return false;
        }
        Method m = lookup(actor.getClass(), "getPatrolTarget", PATROL_TARGET);
        if (m == null) {
            return false;
        }
        try {
            return m.invoke(actor) != null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return false;
        }
    }

    private static Method lookup(Class<?> type, String name, Map<Class<?>, Optional<Method>> cache,
                                 Class<?>... paramTypes) {
        Optional<Method> existing = cache.get(type);
        if (existing != null) {
            return existing.orElse(null);
        }
        Method found = null;
        try {
            found = type.getMethod(name, paramTypes);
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
        GOETY_OWNER.clear();
        RETALIATE_AGAINST.clear();
        SQUAD_LEADER.clear();
        PATROL_TARGET.clear();
    }
}
