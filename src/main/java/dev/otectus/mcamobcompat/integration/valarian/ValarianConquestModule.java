package dev.otectus.mcamobcompat.integration.valarian;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Valarian Conquest ({@code valarian_conquest}) integration module.
 */
public final class ValarianConquestModule extends IntegrationModule {

    public ValarianConquestModule() {
        super(ModIds.VALARIAN_CONQUEST, ModIds.VALARIAN_CONQUEST, "Valarian Conquest");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.VALARIAN_CONQUEST)
                && safeBoolean(McaMobCompatConfig.COMMON.valarianConquestModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.valarianConquestMcaCharacters, true);
    }

    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.valarianConquestAppearance, AppearanceMode.MCA);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.valarianConquestShowNameTag, false);
    }
}
