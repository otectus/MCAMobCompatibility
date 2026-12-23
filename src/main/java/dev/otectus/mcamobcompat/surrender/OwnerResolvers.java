package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Side-safe, explicitly scoped owner resolution for freshly spawned attacks, projectiles, and
 * combat summons during surrender suppression.
 *
 * <p>Never performs speculative reflection on arbitrary entity classes (such as boats, ships,
 * decorations, pickups, pets, or mounts). Only mapped vanilla APIs ({@link TraceableEntity},
 * {@link Vex}, and combat-eligible {@link OwnableEntity}) plus explicitly registered, side-safe
 * optional adapters for verified spell/summon namespaces are consulted.
 */
public final class OwnerResolvers {

    static final int MAX_CACHE_ENTRIES = 1024;
    static final int MAX_CHAIN_DEPTH = 4;

    /** Explicit verified optional-mod namespaces that spawn non-Traceable combat summons/spells. */
    static final List<AdapterSpec> OPTIONAL_ADAPTERS = List.of(
            new AdapterSpec("goety_summon", "goety", List.of("getTrueOwner", "getMasterOwner", "getOwner", "getOwnerId")),
            new AdapterSpec("irons_spellbooks_summon", "irons_spellbooks", List.of("getSummoner", "getOwner")),
            new AdapterSpec("irons_artifice_summon", "irons_artifice", List.of("getSummoner", "getOwner")),
            new AdapterSpec("ars_nouveau_summon", "ars_nouveau", List.of("getOwner", "getOwnerUUID")),
            new AdapterSpec("illageandspillage_summon", "illageandspillage", List.of("getOwner")),
            new AdapterSpec("cataclysm_summon", "cataclysm", List.of("getOwner", "getCaster"))
    );

    private static final Map<String, AdapterSpec> BY_NAMESPACE = buildNamespaceIndex();

    private static Map<String, AdapterSpec> buildNamespaceIndex() {
        Map<String, AdapterSpec> map = new ConcurrentHashMap<>();
        for (AdapterSpec spec : OPTIONAL_ADAPTERS) {
            map.put(spec.namespace(), spec);
        }
        return map;
    }

    /** Immutable descriptor for one verified optional-mod summon/spell owner adapter. */
    record AdapterSpec(String id, String namespace, List<String> methodNames) {
    }

    /** Cached lookup outcome for one {@code (adapterId, runtimeClass)} pair. */
    private record CacheKey(String adapterId, Class<?> type) {
    }

    private enum AccessorKind {
        NONE,
        DISABLED,
        ENTITY,
        UUID
    }

    private record Accessor(AccessorKind kind, Method method) {
        static final Accessor NONE = new Accessor(AccessorKind.NONE, null);
        static final Accessor DISABLED = new Accessor(AccessorKind.DISABLED, null);
    }

    /** Result of a single owner-lookup step: either a direct entity, a UUID, or neither. */
    public record OwnerStep(Entity entity, UUID uuid) {
        public static final OwnerStep NONE = new OwnerStep(null, null);

        public boolean isEmpty() {
            return entity == null && uuid == null;
        }
    }

    private static final Map<CacheKey, Accessor> ACCESSORS = new ConcurrentHashMap<>();
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private OwnerResolvers() {
    }

    /**
     * Strict attack/summon eligibility gate evaluated BEFORE any owner lookup.
     *
     * <p>Vehicles (vanilla boats, Small Ships vessels extending {@link Boat}, minecarts), players,
     * item pickups, XP orbs, decorations, armor stands, displays, ordinary villagers, golems,
     * mounts, and ordinary tameable pets are rejected immediately with zero reflective probes.
     */
    public static boolean isCandidateAttackOrSummon(Entity spawned) {
        if (spawned == null) {
            return false;
        }
        if (isAlwaysExcludedKind(spawned)) {
            return false;
        }
        if (spawned instanceof Projectile
                || spawned instanceof EvokerFangs
                || spawned instanceof AreaEffectCloud
                || spawned instanceof LightningBolt
                || spawned instanceof Vex
                || spawned instanceof Enemy) {
            return true;
        }
        ResourceLocation key = EntityType.getKey(spawned.getType());
        return key != null && BY_NAMESPACE.containsKey(key.getNamespace());
    }

    /** Whether {@code entity} belongs to a non-combat category that surrender must never probe or cancel. */
    static boolean isAlwaysExcludedKind(Entity entity) {
        return entity instanceof Player
                || entity instanceof Boat
                || entity instanceof AbstractMinecart
                || entity instanceof ItemEntity
                || entity instanceof ExperienceOrb
                || entity instanceof HangingEntity
                || entity instanceof ArmorStand
                || entity instanceof FallingBlockEntity
                || entity instanceof Display
                || entity instanceof Marker
                || entity instanceof Interaction
                || entity instanceof AbstractVillager
                || entity instanceof AbstractGolem
                || entity instanceof AbstractHorse
                || entity instanceof TamableAnimal
                || (entity instanceof Animal && !(entity instanceof Enemy));
    }

    /**
     * Whether an {@link OwnableEntity} is eligible for mapped UUID ownership checks. Ordinary pets
     * and mounts are excluded by {@link #isAlwaysExcludedKind} so only hostile/combat summons qualify.
     */
    static boolean isCombatOwnable(Entity entity) {
        return entity instanceof OwnableEntity && !isAlwaysExcludedKind(entity)
                && (entity instanceof Enemy || hasOptionalAdapter(entity));
    }

    private static boolean hasOptionalAdapter(Entity entity) {
        ResourceLocation key = EntityType.getKey(entity.getType());
        return key != null && BY_NAMESPACE.containsKey(key.getNamespace());
    }

    /**
     * Resolves one step of ownership for a candidate entity using mapped vanilla interfaces first,
     * then the verified optional adapter registered for its namespace (if any).
     */
    public static OwnerStep resolveDirectOwner(Entity current) {
        if (current == null || isAlwaysExcludedKind(current)) {
            return OwnerStep.NONE;
        }
        if (current instanceof TraceableEntity traceable) {
            Entity owner = traceable.getOwner();
            if (owner != null) {
                return new OwnerStep(owner, owner.getUUID());
            }
        }
        if (current instanceof Vex vex) {
            Entity owner = vex.getOwner();
            if (owner != null) {
                return new OwnerStep(owner, owner.getUUID());
            }
        }
        if (isCombatOwnable(current)) {
            OwnableEntity ownable = (OwnableEntity) current;
            UUID ownerId = ownable.getOwnerUUID();
            if (ownerId != null) {
                return new OwnerStep(null, ownerId);
            }
        }
        ResourceLocation key = EntityType.getKey(current.getType());
        if (key == null) {
            return OwnerStep.NONE;
        }
        AdapterSpec adapter = BY_NAMESPACE.get(key.getNamespace());
        if (adapter == null) {
            return OwnerStep.NONE;
        }
        Object raw = invokeAdapter(adapter, current, Entity.class);
        if (raw instanceof Entity entity) {
            return new OwnerStep(entity, entity.getUUID());
        }
        if (raw instanceof UUID uuid) {
            return new OwnerStep(null, uuid);
        }
        return OwnerStep.NONE;
    }

    /**
     * Isolated, side-safe optional-adapter invocation boundary. Package-private for unit tests.
     *
     * <p>A {@code null} return value on an instance is normal (an unowned summon) and does not
     * disable the accessor. Linkage failures, dist-cleaner runtime errors, and access errors disable
     * only the affected {@code (adapter, class)} entry and log once in debug mode. Fatal VM errors
     * ({@link VirtualMachineError}, {@link ThreadDeath}) are always rethrown.
     */
    static Object invokeAdapter(AdapterSpec adapter, Object target, Class<?> entityBaseType) {
        if (adapter == null || target == null || entityBaseType == null) {
            return null;
        }
        Class<?> type = target.getClass();
        CacheKey key = new CacheKey(adapter.id(), type);
        Accessor accessor = ACCESSORS.get(key);
        if (accessor == null) {
            accessor = discover(adapter, type, entityBaseType);
            putBounded(key, accessor);
        }
        if (accessor.kind() == AccessorKind.NONE || accessor.kind() == AccessorKind.DISABLED || accessor.method() == null) {
            return null;
        }
        try {
            Object value = accessor.method().invoke(target);
            if (value == null) {
                return null;
            }
            if (accessor.kind() == AccessorKind.ENTITY && entityBaseType.isInstance(value)) {
                return value;
            }
            if (accessor.kind() == AccessorKind.UUID && value instanceof UUID) {
                return value;
            }
            return null;
        } catch (VirtualMachineError | ThreadDeath fatal) {
            throw fatal;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof VirtualMachineError fatal) {
                throw fatal;
            }
            if (cause instanceof ThreadDeath fatal) {
                throw fatal;
            }
            if (isLinkageOrAccessFailure(cause)) {
                putBounded(key, Accessor.DISABLED);
                warnOnce(adapter.id(), type, cause);
            } else {
                warnOnce(adapter.id(), type, cause);
            }
            return null;
        } catch (IllegalAccessException | LinkageError | RuntimeException e) {
            putBounded(key, Accessor.DISABLED);
            warnOnce(adapter.id(), type, e);
            return null;
        }
    }

    private static Accessor discover(AdapterSpec adapter, Class<?> type, Class<?> entityBaseType) {
        boolean sawFailure = false;
        Throwable lastFailure = null;
        for (String name : adapter.methodNames()) {
            for (Class<?> cls = type; cls != null && cls != Object.class; cls = cls.getSuperclass()) {
                try {
                    Method m = cls.getMethod(name);
                    if (m.getParameterCount() != 0) {
                        break;
                    }
                    Class<?> ret = m.getReturnType();
                    if (entityBaseType.isAssignableFrom(ret)) {
                        return new Accessor(AccessorKind.ENTITY, m);
                    }
                    if (UUID.class == ret) {
                        return new Accessor(AccessorKind.UUID, m);
                    }
                    break;
                } catch (VirtualMachineError | ThreadDeath fatal) {
                    throw fatal;
                } catch (NoSuchMethodException ignored) {
                    break;
                } catch (LinkageError | RuntimeException failure) {
                    sawFailure = true;
                    lastFailure = failure;
                    // Client-only type in another method of this class (e.g. Forge dist cleaner / NoClassDefFoundError):
                    // skip this class and try its superclass without crashing the server.
                }
            }
        }
        if (sawFailure) {
            warnOnce(adapter.id(), type, lastFailure);
            return Accessor.DISABLED;
        }
        return Accessor.NONE;
    }

    private static boolean isLinkageOrAccessFailure(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur instanceof LinkageError || cur instanceof IllegalAccessException || cur instanceof SecurityException) {
                return true;
            }
        }
        return false;
    }

    private static void putBounded(CacheKey key, Accessor value) {
        if (ACCESSORS.size() >= MAX_CACHE_ENTRIES && !ACCESSORS.containsKey(key)) {
            ACCESSORS.clear();
        }
        ACCESSORS.put(key, value);
    }

    private static void warnOnce(String adapterId, Class<?> type, Throwable cause) {
        String key = adapterId + ":" + type.getName();
        if (WARNED.add(key)) {
            McaMobCompat.debug("Disabled surrender owner accessor for {} via adapter '{}' ({})",
                    type.getName(), adapterId, cause == null ? "unknown" : cause.toString());
        }
    }

    /** Diagnostic cache size for tests and performance checks. */
    public static int cacheSize() {
        return ACCESSORS.size();
    }

    /**
     * Pure chain-resolution algorithm used by {@link SurrenderSystem} and unit-tested directly
     * without requiring a live Minecraft server instance.
     */
    static <T> T resolveChain(T start,
                              java.util.function.Function<T, T> directOwner,
                              java.util.function.Predicate<T> isPlayer,
                              java.util.function.Predicate<T> isProvenCalmMob) {
        if (start == null) {
            return null;
        }
        Set<T> visited = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        T current = start;
        for (int depth = 0; depth < MAX_CHAIN_DEPTH && current != null; depth++) {
            if (!visited.add(current)) {
                return null;
            }
            T next = directOwner.apply(current);
            if (next == null || isPlayer.test(next)) {
                return null;
            }
            if (isProvenCalmMob.test(next)) {
                return next;
            }
            current = next;
        }
        return null;
    }

    /** Clears cached reflective accessors and one-time warning keys on server shutdown. */
    public static void clear() {
        ACCESSORS.clear();
        WARNED.clear();
    }
}
