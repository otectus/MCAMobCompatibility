package dev.otectus.mcamobcompat.integration.bettermobcombatreimagined;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Better Mob Combat - Reimagined integration module (mod id {@code better_mob_combat_reimagined}).
 *
 * <p>No Better Mob Combat - Reimagined class is statically referenced here. Client animation state leasing,
 * ranged release state mirroring, and MCA model alignment are handled by {@code client.AnimationBridge}.
 */
public final class BetterMobCombatReimaginedModule extends IntegrationModule {

    private static volatile BetterMobCombatReimaginedModule instance;

    public BetterMobCombatReimaginedModule() {
        super(ModIds.BETTER_MOB_COMBAT_REIMAGINED, ModIds.BETTER_MOB_COMBAT_REIMAGINED,
                "Better Mob Combat - Reimagined");
        instance = this;
    }

    /** {@code [modules] betterMobCombat}: off disables Better Mob Combat - Reimagined animation bridging. */
    @Override
    public boolean isEnabled() {
        return safeBoolean(McaMobCompatConfig.COMMON.betterMobCombatModule, true);
    }

    /** Lightweight runtime activity check that avoids static {@code ModIntegrations} initialization in unit tests. */
    public static boolean isModuleActive() {
        BetterMobCombatReimaginedModule module = instance;
        return module != null && module.isPresent() && module.isEnabled();
    }

    /** Whether the installed build matches an audited release on this platform. */
    public boolean audited() {
        return isActive() && installedVersion().map(version -> PlatformArtifacts.auditedVersion(modId(), version))
                .orElse(false);
    }
}
