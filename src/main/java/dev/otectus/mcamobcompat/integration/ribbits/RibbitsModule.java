package dev.otectus.mcamobcompat.integration.ribbits;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Ribbits ({@code ribbits}) integration module.
 *
 * <p>Uses entity registry ids and unobfuscated synced-data methods ({@code getRibbitData}) so the
 * optional dependency stays completely unlinked.
 */
public final class RibbitsModule extends IntegrationModule {

    public RibbitsModule() {
        super(ModIds.RIBBITS, ModIds.RIBBITS, "Ribbits");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.RIBBITS)
                && safeBoolean(McaMobCompatConfig.COMMON.ribbitsModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.ribbitsMcaCharacters, true);
    }

    public boolean usesRibbitMcaAppearance() {
        return safeBoolean(McaMobCompatConfig.SERVER.useRibbitMcaAppearance, false);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.ribbitsShowNameTag, false);
    }
}
