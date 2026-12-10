package dev.otectus.mcamobcompat.integration.dwarfstyranny;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Dwarf's Tyranny ({@code dwarfs_tyranny}) integration module.
 */
public final class DwarfsTyrannyModule extends IntegrationModule {

    public DwarfsTyrannyModule() {
        super(ModIds.DWARFS_TYRANNY, ModIds.DWARFS_TYRANNY, "Dwarf's Tyranny");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.DWARFS_TYRANNY)
                && safeBoolean(McaMobCompatConfig.COMMON.dwarfsTyrannyModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.dwarfsTyrannyMcaCharacters, true);
    }

    public boolean usesDwarfMcaAppearance() {
        return safeBoolean(McaMobCompatConfig.SERVER.useDwarfMcaAppearance, false);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.dwarfsTyrannyShowNameTag, false);
    }
}
