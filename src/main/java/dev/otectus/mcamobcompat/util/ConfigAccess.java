package dev.otectus.mcamobcompat.util;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reads config values without letting a not-yet-loaded spec throw.
 *
 * <p>Server config is world-scoped, so it is genuinely absent on the main menu and during early
 * startup -- and this mod is asked questions from damage handling and classification, either of
 * which can run before the config exists in a malformed setup. Returning the shipped default there
 * is correct; a crash is not (spec section 25: never crash).
 *
 * <p>{@link #override} exists for GameTests. Setting a {@code ForgeConfigSpec} value writes the
 * file, and Forge's watcher then reloads that file on its own thread while the server keeps
 * reading; mid-reload a read can briefly see no value and fall back to the default. A test that
 * flips an option that way is racing the watcher. An override is confined to the calling thread
 * and to one synchronous block, touches no file, and is empty in normal play.
 */
public final class ConfigAccess {

    private static final ThreadLocal<Map<ForgeConfigSpec.ConfigValue<?>, Object>> OVERRIDES =
            ThreadLocal.withInitial(IdentityHashMap::new);

    /**
     * Values pinned for every thread until unpinned: for a GameTest batch that must run with an option
     * changed across many ticks -- an unbridged control raid -- which {@link #override} cannot give, since it
     * covers one synchronous block on one thread. Set only by a batch's {@code @BeforeBatch} and cleared by
     * its {@code @AfterBatch}, around a batch that runs alone. Empty in normal play, which costs one check.
     */
    private static final Map<ForgeConfigSpec.ConfigValue<?>, Object> PINNED = new ConcurrentHashMap<>();

    private ConfigAccess() {
    }

    /** The value forced for this read, by this thread's override first, then by a pin; null for none. */
    private static Object forced(ForgeConfigSpec.ConfigValue<?> value) {
        Object forced = OVERRIDES.get().get(value);
        return forced != null || PINNED.isEmpty() ? forced : PINNED.get(value);
    }

    public static boolean bool(ForgeConfigSpec.BooleanValue value, boolean fallback) {
        Object forced = forced(value);
        if (forced instanceof Boolean flag) {
            return flag;
        }
        try {
            Boolean current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    @SuppressWarnings("unchecked")
    public static List<? extends String> strings(ForgeConfigSpec.ConfigValue<List<? extends String>> value,
                                                 List<? extends String> fallback) {
        Object forced = forced(value);
        if (forced instanceof List<?> list) {
            return (List<? extends String>) list;
        }
        try {
            List<? extends String> current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    public static int integer(ForgeConfigSpec.IntValue value, int fallback) {
        Object forced = forced(value);
        if (forced instanceof Integer number) {
            return number;
        }
        try {
            Integer current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    public static double doubleValue(ForgeConfigSpec.DoubleValue value, double fallback) {
        Object forced = forced(value);
        if (forced instanceof Number number) {
            return number.doubleValue();
        }
        try {
            Double current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    public static String string(ForgeConfigSpec.ConfigValue<String> value, String fallback) {
        Object forced = forced(value);
        if (forced instanceof String text) {
            return text;
        }
        try {
            String current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    public static <E extends Enum<E>> E enumValue(ForgeConfigSpec.EnumValue<E> value, E fallback) {
        Object forced = forced(value);
        if (fallback.getDeclaringClass().isInstance(forced)) {
            return fallback.getDeclaringClass().cast(forced);
        }
        try {
            E current = value.get();
            return current == null ? fallback : current;
        } catch (IllegalStateException e) {
            return fallback;
        }
    }

    /**
     * Runs {@code body} on this thread with {@code value} reading as {@code replacement}, then
     * restores whatever was in force before. For GameTests; gameplay never calls it.
     */
    public static <T> void override(ForgeConfigSpec.ConfigValue<T> value, T replacement, Runnable body) {
        Map<ForgeConfigSpec.ConfigValue<?>, Object> overrides = OVERRIDES.get();
        boolean had = overrides.containsKey(value);
        Object previous = overrides.put(value, replacement);
        try {
            body.run();
        } finally {
            if (had) {
                overrides.put(value, previous);
            } else {
                overrides.remove(value);
            }
        }
    }

    /**
     * Pins {@code value} to {@code replacement} on every thread until {@link #unpin}: a GameTest batch's
     * {@code @BeforeBatch}, for a batch that runs alone. Gameplay never calls it.
     */
    public static <T> void pin(ForgeConfigSpec.ConfigValue<T> value, T replacement) {
        PINNED.put(value, replacement);
    }

    /** Releases a pin; the batch's {@code @AfterBatch}, which runs however its tests ended. */
    public static void unpin(ForgeConfigSpec.ConfigValue<?> value) {
        PINNED.remove(value);
    }
}
