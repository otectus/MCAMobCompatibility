package dev.otectus.mcamobcompat.integration.fantasyknights;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Fantasy Knights &amp; Factions ({@code villagerpatrols}) integration module.
 *
 * <p>Audited on Forge 1.20.1 ({@code 1.0.3}) and NeoForge 1.21.1 ({@code 1.0.3b}).
 */
public final class FantasyKnightsModule extends IntegrationModule {

    public FantasyKnightsModule() {
        super(ModIds.FANTASY_KNIGHTS, ModIds.FANTASY_KNIGHTS, "Fantasy Knights & Factions");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.FANTASY_KNIGHTS)
                && safeBoolean(McaMobCompatConfig.COMMON.fantasyKnightsModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.fantasyKnightsMcaCharacters, true);
    }

    public AppearanceMode appearanceMode() {
        return safeBoolean(McaMobCompatConfig.SERVER.fantasyKnightsUseMcaAppearance, false)
                ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.fantasyKnightsShowNameTag, false);
    }

    public boolean allowsSurrender() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.fantasyKnightsAllowSurrender, false);
    }
}
