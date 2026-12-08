package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Optional;

/**
 * One optional mod this addon knows how to work with.
 *
 * <p>A module owns three things: whether its mod is installed, whether the operator wants the
 * integration, and the entity namespace it speaks for. Everything else about a mod lives in
 * datapack tags.
 *
 * <p><b>In 0.1.0 no subclass references a single type from the mod it integrates.</b> Guard
 * Villagers is reached by cancelling NeoForge events and reading its item tag by id; SWEM ownership is
 * read through vanilla {@code AbstractHorse}; Genetic Animals and DLO are pure tag data. The
 * subpackages exist because that will not always be true -- when a later version needs to read
 * something only a foreign class can give, this is where the reflective binding goes, and the seam
 * is already drawn around it. {@code NoOptionalModStaticLinkTest} fails the build the moment a
 * foreign type appears anywhere in the jar.
 */
public abstract class IntegrationModule {

    private final String modId;
    private final String namespace;
    private final String displayName;

    private volatile boolean present;

    /** Whether {@link #onActivated} has run, successfully or not, this session. */
    private volatile boolean activated;

    /** Why activation failed, or null: a module that failed to activate is not active. */
    private volatile String activationFailure;

    protected IntegrationModule(String modId, String namespace, String displayName) {
        this.modId = modId;
        this.namespace = namespace;
        this.displayName = displayName;
    }

    /** The mod id, as it appears in the other mod's neoforge.mods.toml. */
    public final String modId() {
        return modId;
    }

    /** The resource namespace this module speaks for, which is normally the mod id. */
    public final String namespace() {
        return namespace;
    }

    /** Human-readable name, for logs and command output. */
    public final String displayName() {
        return displayName;
    }

    /** Whether the mod is installed. Only meaningful after {@link ModIntegrations#init()}. */
    public final boolean isPresent() {
        return present;
    }

    /**
     * Whether this module speaks for content that ships with Minecraft itself rather than an optional mod:
     * always present, verified on every platform, and never a namespace that switching a module off
     * suppresses -- turning one vanilla integration off must never make cows, horses or traders invisible to
     * this addon. Such a module's own switches live in its adapters, each reading its own server option.
     */
    public boolean isBuiltIn() {
        return false;
    }

    /**
     * Installed, switched on, and activated without failing. A module switched on while a world runs is
     * active only once its activation has run on the server thread; one whose activation threw stays off
     * and says why ({@link #activationProblem}).
     */
    public final boolean isActive() {
        return present && isEnabled() && activated && activationFailure == null;
    }

    /** Whether the mod is installed and switched on but its activation has not run yet. */
    public final boolean needsActivation() {
        return present && isEnabled() && !activated;
    }

    /** Why this module's activation failed, or empty. */
    public final Optional<String> activationProblem() {
        return Optional.ofNullable(activationFailure);
    }

    /**
     * Runs {@link #onActivated} once, if the mod is installed and the module switched on: from common
     * setup, and again on the server thread when the module is switched on while a world runs. Idempotent.
     *
     * @return whether the module is active afterwards
     */
    public final synchronized boolean activate() {
        if (!present || !isEnabled()) {
            return false;
        }
        if (!activated) {
            activated = true;
            try {
                onActivated();
                activationFailure = null;
            } catch (Throwable t) {
                // One broken module must never take the rest of the mod down with it (spec section 25).
                activationFailure = t.toString();
                McaMobCompat.LOGGER.error("{} integration failed to activate; continuing without it",
                        displayName, t);
            }
        }
        return activationFailure == null;
    }

    /** Whether the config asks for this integration. Read defensively -- never throws. */
    public abstract boolean isEnabled();

    /** Hook for a module that has real work to do once it is known to be active. */
    protected void onActivated() {
    }

    /** Whether any optional mod with {@code modId} is currently loaded by the mod loader. Safe in unit tests. */
    public static boolean isModLoaded(String modId) {
        if (modId == null || modId.isEmpty()) {
            return false;
        }
        try {
            ModList list = ModList.get();
            return list != null && list.isLoaded(modId);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Installed version string for {@code modId}, if loaded and reported by the mod loader. */
    public static Optional<String> modVersion(String modId) {
        if (modId == null || modId.isEmpty()) {
            return Optional.empty();
        }
        try {
            ModList list = ModList.get();
            return list == null ? Optional.empty()
                    : list.getModContainerById(modId).map(c -> c.getModInfo().getVersion().toString());
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** The installed version, when the mod is present and reports one. */
    public final Optional<String> installedVersion() {
        if (!present) {
            return Optional.empty();
        }
        return modVersion(modId);
    }

    final void detect() {
        if (isBuiltIn()) {
            present = true;
            activate();
            return;
        }
        try {
            present = ModList.get().isLoaded(modId);
        } catch (Throwable t) {
            McaMobCompat.LOGGER.warn("Could not check whether {} is loaded; assuming it is not", modId, t);
            present = false;
        }
        activate();
    }

    /**
     * Reads a boolean config value without letting a not-yet-loaded spec throw. See
     * {@link ConfigAccess}; the default passed in is what the option ships as, so an early answer
     * matches the eventual one for anyone who has not changed it.
     */
    protected static boolean safeBoolean(ModConfigSpec.BooleanValue value, boolean fallback) {
        return ConfigAccess.bool(value, fallback);
    }
}
