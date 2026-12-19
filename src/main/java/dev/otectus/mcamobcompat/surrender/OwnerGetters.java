package dev.otectus.mcamobcompat.surrender;

import java.lang.reflect.Method;
import java.util.Optional;

/** Reflective owner lookup for summons and projectiles that implement none of the vanilla owner interfaces. */
final class OwnerGetters {

    private OwnerGetters() {
    }

    /**
     * Finds a public no-argument owner getter. {@link Class#getMethod} resolves every signature the class declares, so
     * a mod entity with a client-only type in any public method makes it throw a {@link RuntimeException} (Forge's dist
     * cleaner) or a {@link LinkageError} on a dedicated server. Such a class is skipped and its superclass searched.
     */
    static Optional<Method> find(Class<?> type, Class<?> ownerType) {
        for (String name : new String[]{"getTrueOwner", "getOwner"}) {
            for (Class<?> cls = type; cls != null; cls = cls.getSuperclass()) {
                try {
                    Method m = cls.getMethod(name);
                    if (m.getParameterCount() == 0 && ownerType.isAssignableFrom(m.getReturnType())) {
                        return Optional.of(m);
                    }
                    break;
                } catch (NoSuchMethodException ignored) {
                    break;
                } catch (RuntimeException | LinkageError ignored) {
                    // unresolvable signature in this class: try the superclass
                }
            }
        }
        return Optional.empty();
    }
}
