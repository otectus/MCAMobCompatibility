package dev.otectus.mcamobcompat.integration.visitingvillagers;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Visiting Villagers ({@code visitingvillagers} by redstone3game) integration module.
 */
public final class VisitingVillagersModule extends IntegrationModule {

    public VisitingVillagersModule() {
        super(ModIds.VISITING_VILLAGERS, ModIds.VISITING_VILLAGERS, "Visiting Villagers");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.VISITING_VILLAGERS)
                && safeBoolean(McaMobCompatConfig.COMMON.visitingVillagersModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.visitingVillagersMcaCharacters, true);
    }

    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.visitingVillagersAppearance, AppearanceMode.NATIVE);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.visitingVillagersShowNameTag, false);
    }
}
