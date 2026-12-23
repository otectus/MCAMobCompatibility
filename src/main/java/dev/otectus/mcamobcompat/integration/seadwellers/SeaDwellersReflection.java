package dev.otectus.mcamobcompat.integration.seadwellers;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads Sea Dwellers 1.21.1 synced entity data fields by their own unobfuscated field names
 * ({@code DATA_variant}, {@code DATA_barter}) without importing or referencing any Sea Dwellers class.
 *
 * <p>On Forge 1.20.1, each Mermorph role is its own entity type without those fields, so lookups
 * cleanly return {@link OptionalInt#empty()}.
 */
public final class SeaDwellersReflection {

    private static final Handles ABSENT = new Handles(null, null);
    private static final Map<Class<?>, Handles> CACHE = new ConcurrentHashMap<>();

    private record Handles(EntityDataAccessor<Integer> variant, EntityDataAccessor<Integer> barter) {
    }

    private SeaDwellersReflection() {
    }

    /** Live synced variant id ({@code 1..12}) on 1.21.1 {@code seadwellers:mermorph}, or empty on 1.20.1. */
    public static OptionalInt variant(Entity entity) {
        return readInt(entity, true);
    }

    /** Live barter fatigue counter ({@code 0..48000}) on 1.21.1 {@code seadwellers:mermorph}, or empty on 1.20.1. */
    public static OptionalInt barter(Entity entity) {
        return readInt(entity, false);
    }

    private static OptionalInt readInt(Entity entity, boolean variant) {
        if (entity == null) {
            return OptionalInt.empty();
        }
        Handles handles = handles(entity.getClass());
        EntityDataAccessor<Integer> accessor = variant ? handles.variant() : handles.barter();
        if (accessor == null) {
            return OptionalInt.empty();
        }
        try {
            Integer value = entity.getEntityData().get(accessor);
            return value == null ? OptionalInt.empty() : OptionalInt.of(value);
        } catch (RuntimeException failure) {
            McaMobCompat.debug("Could not read Sea Dwellers synced field from {}: {}", entity.getUUID(), failure.toString());
            return OptionalInt.empty();
        }
    }

    private static Handles handles(Class<?> type) {
        return CACHE.computeIfAbsent(type, SeaDwellersReflection::resolve);
    }

    @SuppressWarnings("unchecked")
    private static Handles resolve(Class<?> type) {
        EntityDataAccessor<Integer> variant = resolveAccessor(type, "DATA_variant");
        EntityDataAccessor<Integer> barter = resolveAccessor(type, "DATA_barter");
        return variant == null && barter == null ? ABSENT : new Handles(variant, barter);
    }

    @SuppressWarnings("unchecked")
    private static EntityDataAccessor<Integer> resolveAccessor(Class<?> type, String fieldName) {
        try {
            Field field = type.getField(fieldName);
            if (!Modifier.isStatic(field.getModifiers()) || !EntityDataAccessor.class.isAssignableFrom(field.getType())) {
                return null;
            }
            Object raw = field.get(null);
            return raw instanceof EntityDataAccessor<?> accessor ? (EntityDataAccessor<Integer>) accessor : null;
        } catch (NoSuchFieldException | IllegalAccessException | LinkageError | RuntimeException absent) {
            return null;
        }
    }
}
