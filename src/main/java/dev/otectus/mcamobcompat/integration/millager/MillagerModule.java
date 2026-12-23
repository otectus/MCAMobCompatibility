package dev.otectus.mcamobcompat.integration.millager;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Millager: Village Defenders ({@code millager}) integration module.
 *
 * <p>Audited at {@code 0.7.7} on both Forge 1.20.1 and NeoForge 1.21.1.
 */
public final class MillagerModule extends IntegrationModule {

    public MillagerModule() {
        super(ModIds.MILLAGER, ModIds.MILLAGER, "Millager: Village Defenders");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.MILLAGER)
                && safeBoolean(McaMobCompatConfig.COMMON.millagerModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.millagerMcaCharacters, true);
    }

    public AppearanceMode appearanceMode() {
        return safeBoolean(McaMobCompatConfig.SERVER.millagerUseMcaAppearance, false)
                ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.millagerShowNameTag, false);
    }
}
