package dev.otectus.mcamobcompat.integration.ambush;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Optional;

/**
 * Integration module for Create Aeronautics: AMBUSH.
 *
 * <p>Available on NeoForge 1.21.1 (verified against AMBUSH 1.2.0); on Forge 1.20.1 no matching
 * upstream build exists, so {@link PlatformArtifacts} cleanly marks it unavailable without crashing.
 */
public final class AmbushModule extends IntegrationModule {

    public AmbushModule() {
        super(ModIds.AMBUSH, ModIds.AMBUSH, "Create Aeronautics: AMBUSH");
    }

    @Override
    public boolean isEnabled() {
        return platformProblem().isEmpty()
                && ConfigAccess.bool(McaMobCompatConfig.COMMON.ambushModule, true);
    }

    public Optional<String> platformProblem() {
        return PlatformArtifacts.unavailable(modId(), displayName());
    }

    @Override
    protected void onActivated() {
        AmbushBinding.probe();
    }
}
