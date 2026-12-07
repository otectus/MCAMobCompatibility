package dev.otectus.mcamobcompat.integration.bettermobcombat;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Better Mob Combat integration module (mod id {@code bettermobcombat}).
 *
 * <p>No Better Mob Combat class is statically referenced here. Client animation state leasing and MCA model
 * alignment are handled by {@code client.AnimationBridge}; MCA 7.7 server-side attack range/windup bridging
 * is handled reflectively by {@link BetterMobCombatBridge}.
 */
public final class BetterMobCombatModule extends IntegrationModule {

    private static volatile BetterMobCombatModule instance;

    public BetterMobCombatModule() {
        super(ModIds.BETTER_MOB_COMBAT, ModIds.BETTER_MOB_COMBAT, "Better Mob Combat");
        instance = this;
    }

    /** {@code [modules] betterMobCombat}: off disables Better Mob Combat animation and task bridging. */
    @Override
    public boolean isEnabled() {
        return safeBoolean(McaMobCompatConfig.COMMON.betterMobCombatModule, true);
    }

    /** Lightweight runtime activity check that avoids static {@code ModIntegrations} initialization in unit tests. */
    public static boolean isModuleActive() {
        BetterMobCombatModule module = instance;
        return module != null && module.isPresent() && module.isEnabled();
    }

    /** Whether the installed build matches an audited release on this platform. */
    public boolean audited() {
        return isActive() && installedVersion().map(version -> PlatformArtifacts.auditedVersion(modId(), version))
                .orElse(false);
    }
}
