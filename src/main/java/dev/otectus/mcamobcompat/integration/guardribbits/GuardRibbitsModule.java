package dev.otectus.mcamobcompat.integration.guardribbits;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Guard Ribbits ({@code guardribbits}) integration module.
 */
public final class GuardRibbitsModule extends IntegrationModule {

    public GuardRibbitsModule() {
        super(ModIds.GUARD_RIBBITS, ModIds.GUARD_RIBBITS, "Guard Ribbits");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.GUARD_RIBBITS)
                && safeBoolean(McaMobCompatConfig.COMMON.guardRibbitsModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.guardRibbitsMcaCharacters, true);
    }

    public boolean usesGuardRibbitMcaAppearance() {
        return safeBoolean(McaMobCompatConfig.SERVER.useGuardRibbitMcaAppearance, false);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.guardRibbitsShowNameTag, false);
    }
}
