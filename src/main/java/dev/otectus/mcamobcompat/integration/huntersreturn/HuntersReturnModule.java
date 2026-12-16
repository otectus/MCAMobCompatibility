package dev.otectus.mcamobcompat.integration.huntersreturn;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Hunter's Return ({@code hunters_return}) integration module.
 */
public final class HuntersReturnModule extends IntegrationModule {

    public HuntersReturnModule() {
        super(ModIds.HUNTERS_RETURN, ModIds.HUNTERS_RETURN, "Hunter's Return");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.HUNTERS_RETURN)
                && safeBoolean(McaMobCompatConfig.COMMON.huntersReturnModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.huntersReturnMcaCharacters, true);
    }

    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.huntersReturnAppearance, AppearanceMode.MCA);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.huntersReturnShowNameTag, false);
    }
}
