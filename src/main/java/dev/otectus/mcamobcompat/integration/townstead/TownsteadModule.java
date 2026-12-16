package dev.otectus.mcamobcompat.integration.townstead;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Townstead integration module.
 *
 * <p>No Townstead class is statically referenced here. Client render-view mirroring is performed
 * reflectively by {@link dev.otectus.mcamobcompat.client.TownsteadRenderBridge} so Townstead's
 * Roots appearance layers, species rigs, life-stage scaling, senior hair, livery and state forms
 * appear on bridged characters drawn as MCA persons.
 */
public final class TownsteadModule extends IntegrationModule {

    private static volatile TownsteadModule instance;

    public TownsteadModule() {
        super(ModIds.TOWNSTEAD, ModIds.TOWNSTEAD, "Townstead");
        instance = this;
    }

    /** {@code [modules] townstead}: off disables all Townstead visual layer mirroring. */
    @Override
    public boolean isEnabled() {
        return safeBoolean(McaMobCompatConfig.COMMON.townsteadModule, true);
    }

    /**
     * Lightweight runtime activity check for client code that avoids triggering {@code ModIntegrations}
     * static initialization (and thus registry bootstrapping) in unit tests, while still honoring
     * runtime {@code [modules] townstead} toggles on remote multiplayer clients.
     */
    public static boolean isModuleActive() {
        TownsteadModule module = instance;
        return module != null && module.isPresent() && module.isEnabled();
    }

    /** Whether Townstead server-side physiological needs bridging is enabled. */
    public static boolean needsEnabled() {
        return isModuleActive() && safeBoolean(McaMobCompatConfig.SERVER.townsteadNeeds, true);
    }

    /** Whether Townstead starvation/dehydration/thermal harm mirroring is enabled. */
    public static boolean needsHarmEnabled() {
        return needsEnabled() && safeBoolean(McaMobCompatConfig.SERVER.townsteadNeedsHarm, true);
    }

    /** Whether autonomous bed/rest seeking is enabled for fatigued land characters. */
    public static boolean needsRestEnabled() {
        return needsEnabled() && safeBoolean(McaMobCompatConfig.SERVER.townsteadNeedsRest, true);
    }

    /** Whether autonomous shelter/thermal relief seeking is enabled on Townstead 0.8+. */
    public static boolean needsThermalReliefEnabled() {
        return needsEnabled() && safeBoolean(McaMobCompatConfig.SERVER.townsteadNeedsThermalRelief, true);
    }
}
