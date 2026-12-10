package dev.otectus.mcamobcompat.integration.goblins;

import net.minecraft.world.entity.LivingEntity;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unobfuscated variant reader for Goblin's Tyranny entities without linking foreign classes.
 */
public final class GoblinsTyrannyReflection {

    private static final Map<Class<?>, Handles> CACHE = new ConcurrentHashMap<>();

    private record Handles(Method getTexture) {
    }

    private GoblinsTyrannyReflection() {
    }

    public static String textureName(LivingEntity goblin) {
        if (goblin == null) {
            return "";
        }
        Method m = handles(goblin.getClass()).getTexture();
        if (m == null) {
            return "";
        }
        try {
            Object val = m.invoke(goblin);
            return val instanceof String text ? text : "";
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return "";
        }
    }

    private static Handles handles(Class<?> cls) {
        return CACHE.computeIfAbsent(cls, type -> {
            try {
                Method m = type.getMethod("getTexture");
                m.setAccessible(true);
                return new Handles(m);
            } catch (NoSuchMethodException | RuntimeException absent) {
                return new Handles(null);
            }
        });
    }
}
