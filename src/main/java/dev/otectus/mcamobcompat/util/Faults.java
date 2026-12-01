package dev.otectus.mcamobcompat.util;

import java.util.Map;
import java.util.function.Supplier;

/**
 * A thread-local fault seam for the GameTests, next to {@link ConfigAccess#override}: lets a test make
 * one named native binding behave as missing, or throw, for the length of one call on its own thread.
 *
 * <p>It exists because the failures the 0.3.1 review asks to be proven -- a dismissal that throws
 * half-way, a worker's home that cannot be released, an inventory that cannot be read -- cannot be
 * produced with the audited native mods, which do not fail. Every point is named where it is checked,
 * and nothing outside a test ever sets one: with no override in place each check is a single
 * {@link ThreadLocal#get} that finds nothing.
 */
public final class Faults {

    /** How a named point misbehaves. */
    public enum Mode {
        /** Normal behaviour. */
        NONE,
        /** The binding behaves as if it had not resolved: nothing is called. */
        MISSING,
        /** The binding is called and throws, as a native method failing part-way would. */
        THROW
    }

    /** Recruits' dismissal ({@code disband}). */
    public static final String RECRUITS_DISBAND = "recruits.disband";
    /** Recruits' inventory accessor. */
    public static final String RECRUITS_INVENTORY = "recruits.inventory";
    /** Workers' release of the current work area. */
    public static final String WORKERS_WORK_AREA = "workers.work_area";
    /** Workers' release of the home area. */
    public static final String WORKERS_HOME = "workers.home";
    /** The store's acceptance of a new identity link (the proxy commit gate). */
    public static final String STORE_LINK = "store.link";

    private static final ThreadLocal<Map<String, Mode>> ACTIVE = new ThreadLocal<>();

    private Faults() {
    }

    /** How this point behaves on this thread right now. */
    public static Mode mode(String point) {
        Map<String, Mode> active = ACTIVE.get();
        return active == null ? Mode.NONE : active.getOrDefault(point, Mode.NONE);
    }

    /** Throws the injected failure when this point is set to {@link Mode#THROW}. */
    public static void maybeThrow(String point) {
        if (mode(point) == Mode.THROW) {
            throw new InjectedFault(point);
        }
    }

    /**
     * Whether a failure was injected here rather than real. An injected failure is reported like a real
     * one but never retires the binding for the session, so one test's fault cannot leak into the next.
     */
    public static boolean injected(Throwable failure) {
        Throwable cause = failure instanceof java.lang.reflect.InvocationTargetException wrapped
                && wrapped.getCause() != null ? wrapped.getCause() : failure;
        return cause instanceof InjectedFault;
    }

    /** The exception an injected fault throws. */
    public static final class InjectedFault extends IllegalStateException {
        InjectedFault(String point) {
            super("injected fault at " + point);
        }
    }

    /** Runs {@code body} with these faults in place on this thread, restoring the previous set after. */
    public static <T> T with(Map<String, Mode> faults, Supplier<T> body) {
        Map<String, Mode> previous = ACTIVE.get();
        ACTIVE.set(Map.copyOf(faults));
        try {
            return body.get();
        } finally {
            if (previous == null) {
                ACTIVE.remove();
            } else {
                ACTIVE.set(previous);
            }
        }
    }
}
