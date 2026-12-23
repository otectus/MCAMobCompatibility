package dev.otectus.mcamobcompat.integration.ribbits;

import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection helper reading unobfuscated Ribbits synced state without linking Ribbits classes.
 */
public final class RibbitsReflection {

    private static final Map<Class<?>, Handles> CACHE = new ConcurrentHashMap<>();

    private record Handles(Method getRibbitData) {
    }

    private RibbitsReflection() {
    }

    /** Returns the Ribbit's profession registry id string (e.g. {@code "ribbits:merchant"}), or empty. */
    public static Optional<String> professionId(LivingEntity entity) {
        if (entity == null) {
            return Optional.empty();
        }
        try {
            Method getter = handles(entity.getClass()).getRibbitData();
            if (getter == null) {
                return Optional.empty();
            }
            Object data = getter.invoke(entity);
            if (data == null) {
                return Optional.empty();
            }
            Method getProfession = data.getClass().getMethod("getProfession");
            Object profession = getProfession.invoke(data);
            if (profession == null) {
                return Optional.empty();
            }
            Method getId = profession.getClass().getMethod("getId");
            Object id = getId.invoke(profession);
            return id == null ? Optional.empty() : Optional.of(id.toString());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException failure) {
            return Optional.empty();
        }
    }

    private static Handles handles(Class<?> cls) {
        return CACHE.computeIfAbsent(cls, type -> {
            try {
                Method m = type.getMethod("getRibbitData");
                m.setAccessible(true);
                return new Handles(m);
            } catch (NoSuchMethodException | LinkageError | RuntimeException absent) {
                return new Handles(null);
            }
        });
    }
}
