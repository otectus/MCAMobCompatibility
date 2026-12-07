package dev.otectus.mcamobcompat.integration.vinery;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * [Let's Do] Vinery ({@code vinery}). Optional integration for Vinery's {@code vinery:wandering_winemaker}
 * visiting trader and {@code vinery:mule} caravan mount classification, using registry IDs and vanilla
 * supertypes only so Vinery stays completely optional.
 */
public final class VineryModule extends IntegrationModule {

    public VineryModule() {
        super(ModIds.VINERY, ModIds.VINERY, "[Let's Do] Vinery");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.VINERY)
                && safeBoolean(McaMobCompatConfig.COMMON.vineryModule, true);
    }
}
