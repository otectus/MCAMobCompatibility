package dev.otectus.mcamobcompat.integration.goblins;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Goblin's Tyranny ({@code goblins_tyranny}) integration module.
 */
public final class GoblinsTyrannyModule extends IntegrationModule {

    public GoblinsTyrannyModule() {
        super(ModIds.GOBLINS_TYRANNY, ModIds.GOBLINS_TYRANNY, "Goblin's Tyranny");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.GOBLINS_TYRANNY)
                && safeBoolean(McaMobCompatConfig.COMMON.goblinsTyrannyModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.goblinsTyrannyMcaCharacters, true);
    }

    public boolean usesGoblinMcaAppearance() {
        return safeBoolean(McaMobCompatConfig.SERVER.useGoblinMcaAppearance, false);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.goblinsTyrannyShowNameTag, false);
    }
}
