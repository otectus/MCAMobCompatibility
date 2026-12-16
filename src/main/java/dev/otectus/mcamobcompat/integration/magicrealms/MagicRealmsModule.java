package dev.otectus.mcamobcompat.integration.magicrealms;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Magic Realms ({@code magic_realms}) integration module.
 *
 * <p>Verified on NeoForge 1.21.1 ({@code 1.5} with Iron's Spells 'n Spellbooks + RPG Dialogue);
 * remains dormant on Forge 1.20.1 via {@link PlatformArtifacts#verified(String)}.
 */
public final class MagicRealmsModule extends IntegrationModule {

    public MagicRealmsModule() {
        super(ModIds.MAGIC_REALMS, ModIds.MAGIC_REALMS, "Magic Realms");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.MAGIC_REALMS)
                && safeBoolean(McaMobCompatConfig.COMMON.magicRealmsModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.magicRealmsMcaCharacters, true);
    }

    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.magicRealmsAppearance, AppearanceMode.MCA);
    }

    public boolean banditsEnabled() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.magicRealmsBandits, true);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.magicRealmsShowNameTag, false);
    }
}
