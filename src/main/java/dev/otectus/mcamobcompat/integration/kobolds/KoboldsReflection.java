package dev.otectus.mcamobcompat.integration.kobolds;

import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unobfuscated runtime state reader for Kobolds! without linking Kobolds classes.
 */
public final class KoboldsReflection {

    private static final Map<Class<?>, Handles> CACHE = new ConcurrentHashMap<>();

    private record Handles(Method isEnchanter, Method isEngineer, Method isWarrior, Method isDiamond,
                           Field isFound) {
    }

    private KoboldsReflection() {
    }

    public static boolean isEnchanter(LivingEntity entity) {
        return entity != null && invokeBool(handles(entity.getClass()).isEnchanter(), entity);
    }

    public static boolean isEngineer(LivingEntity entity) {
        return entity != null && invokeBool(handles(entity.getClass()).isEngineer(), entity);
    }

    public static boolean isWarrior(LivingEntity entity) {
        return entity != null && invokeBool(handles(entity.getClass()).isWarrior(), entity);
    }

    public static boolean isDiamond(LivingEntity entity) {
        return entity != null && invokeBool(handles(entity.getClass()).isDiamond(), entity);
    }

    public static boolean isFound(LivingEntity entity) {
        if (entity == null) {
            return true;
        }
        Field f = handles(entity.getClass()).isFound();
        if (f == null) {
            return true;
        }
        try {
            return f.getBoolean(entity);
        } catch (IllegalAccessException | RuntimeException failure) {
            return true;
        }
    }

    private static boolean invokeBool(Method method, Object target) {
        if (method == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.invoke(target));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    private static Handles handles(Class<?> cls) {
        return CACHE.computeIfAbsent(cls, type -> new Handles(
                optionalMethod(type, "isEnchanter"),
                optionalMethod(type, "isEngineer"),
                optionalMethod(type, "isWarrior"),
                optionalMethod(type, "isDiamond"),
                optionalField(type, "isFound")
        ));
    }

    private static Method optionalMethod(Class<?> type, String name) {
        try {
            Method m = type.getMethod(name);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException | RuntimeException absent) {
            return null;
        }
    }

    private static Field optionalField(Class<?> type, String name) {
        try {
            Field f = type.getField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException | RuntimeException absent) {
            return null;
        }
    }
}
