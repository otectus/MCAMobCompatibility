package dev.otectus.mcamobcompat.integration.dwarfstyranny;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads Dwarf's Tyranny variant, reputation standing, and daily gem requests via runtime-package
 * sibling resolution without naming any foreign package root in bytecode.
 */
public final class DwarfsTyrannyReflection {

    private static final Map<Class<?>, Handles> CACHE = new ConcurrentHashMap<>();

    private record Handles(Method getTextureVariant, Method getReputation, Method getRequestedGem) {
    }

    private DwarfsTyrannyReflection() {
    }

    public static int textureVariant(LivingEntity dwarf) {
        if (dwarf == null) {
            return 0;
        }
        Method method = handles(dwarf.getClass()).getTextureVariant();
        if (method == null) {
            return 0;
        }
        try {
            Object value = method.invoke(dwarf);
            return value instanceof Number number ? number.intValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return 0;
        }
    }

    public static double reputation(LivingEntity dwarf, Player player) {
        if (dwarf == null || player == null) {
            return 0.0D;
        }
        Method method = handles(dwarf.getClass()).getReputation();
        if (method == null) {
            return 0.0D;
        }
        try {
            Object value = method.invoke(null, player);
            return value instanceof Number number ? number.doubleValue() : 0.0D;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return 0.0D;
        }
    }

    /** Returns the requested gem item id string (e.g. {@code "minecraft:diamond"}), or {@code ""}. */
    public static String requestedGem(LivingEntity dwarf) {
        if (dwarf == null) {
            return "";
        }
        Method method = handles(dwarf.getClass()).getRequestedGem();
        if (method == null) {
            return "";
        }
        try {
            Object value = method.invoke(null, dwarf);
            return value instanceof String text ? text : "";
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return "";
        }
    }

    private static Handles handles(Class<?> cls) {
        return CACHE.computeIfAbsent(cls, type -> {
            Method variant = optionalMethod(type, "getTextureVariant");
            Method rep = null;
            Method gem = null;
            String pkg = type.getPackageName();
            ClassLoader loader = type.getClassLoader();
            if (!pkg.isEmpty() && loader != null) {
                try {
                    Class<?> repCls = Class.forName(pkg + ".DwarfReputationReaction", false, loader);
                    rep = repCls.getMethod("getReputation", Player.class);
                    rep.setAccessible(true);
                } catch (ReflectiveOperationException | RuntimeException absent) {
                    rep = null;
                }
                String rootPkg = pkg.endsWith(".entity") ? pkg.substring(0, pkg.length() - ".entity".length()) : pkg;
                try {
                    Class<?> gemCls = Class.forName(rootPkg + ".gemrequest.DwarfGemRequestSystem", false, loader);
                    gem = gemCls.getMethod("getRequestedGem", LivingEntity.class);
                    gem.setAccessible(true);
                } catch (ReflectiveOperationException | RuntimeException absent) {
                    gem = null;
                }
            }
            return new Handles(variant, rep, gem);
        });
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
}
