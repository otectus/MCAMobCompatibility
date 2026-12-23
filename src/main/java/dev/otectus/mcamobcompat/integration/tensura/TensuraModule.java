package dev.otectus.mcamobcompat.integration.tensura;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Integration module for Tensura: Reincarnated (ManasMods).
 *
 * <p>Available on NeoForge 1.21.1 (verified against 2.0.1.5); on Forge 1.20.1 ManasMods targets 1.19.2,
 * so {@link PlatformArtifacts} cleanly marks this module unavailable on Forge 1.20.1.
 */
public final class TensuraModule extends IntegrationModule {

    public TensuraModule() {
        super(ModIds.TENSURA, ModIds.TENSURA, "Tensura: Reincarnated");
    }

    @Override
    public boolean isEnabled() {
        return platformProblem().isEmpty()
                && ConfigAccess.bool(McaMobCompatConfig.COMMON.tensuraModule, true);
    }

    public Optional<String> platformProblem() {
        return PlatformArtifacts.unavailable(modId(), displayName());
    }

    @Override
    protected void onActivated() {
        TensuraBinding.probe();
    }

    public boolean mcaCharacters() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraMcaCharacters, true);
    }

    public boolean mcaInteraction() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraMcaInteraction, true);
    }

    public boolean useMcaAppearance() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.useTensuraMcaAppearance, false);
    }

    public boolean civilianCharacters() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraCivilianCharacters, true);
    }

    public boolean merchantCharacters() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraMerchantCharacters, true);
    }

    public boolean defenderCharacters() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraDefenderCharacters, true);
    }

    public boolean visitorCharacters() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraVisitorCharacters, true);
    }

    public boolean ownedCharacters() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraOwnedCharacters, false);
    }

    public boolean animalRecognition() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraAnimalRecognition, true);
    }

    public boolean romanceEnabled() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraRomance, true);
    }

    public boolean parentingEnabled() {
        return romanceEnabled() && ConfigAccess.bool(McaMobCompatConfig.SERVER.tensuraParenting, false);
    }

    public List<String> excludedEntityTypes() {
        return new ArrayList<>(ConfigAccess.strings(McaMobCompatConfig.SERVER.tensuraExcludedEntityTypes, List.of()));
    }

    public TensuraPolicy.Config snapshotConfig() {
        return new TensuraPolicy.Config(
                mcaCharacters(), useMcaAppearance(),
                civilianCharacters(), merchantCharacters(), defenderCharacters(),
                visitorCharacters(), ownedCharacters(),
                romanceEnabled(), parentingEnabled(),
                excludedEntityTypes());
    }
}
