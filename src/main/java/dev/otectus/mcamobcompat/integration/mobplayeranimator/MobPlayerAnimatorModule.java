package dev.otectus.mcamobcompat.integration.mobplayeranimator;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Mob Player Animator, the library Better Mob Combat animates mobs with. An actor drawn as its MCA person keeps
 * the animations its own mob plays -- a sword swing, a bow draw -- through {@code client.AnimationBridge} and
 * {@code [rendering] animationBridge}.
 *
 * <p>Controlled by the common {@code [modules] betterMobCombat} switch and the client
 * {@code [rendering] animationBridge} toggle.
 */
public final class MobPlayerAnimatorModule extends IntegrationModule {

    private static volatile MobPlayerAnimatorModule instance;

    public MobPlayerAnimatorModule() {
        super(ModIds.MOB_PLAYER_ANIMATOR, ModIds.MOB_PLAYER_ANIMATOR, "Mob Player Animator");
        instance = this;
    }

    @Override
    public boolean isEnabled() {
        return safeBoolean(McaMobCompatConfig.COMMON.betterMobCombatModule, true);
    }

    /** Lightweight runtime activity check that avoids static {@code ModIntegrations} initialization in unit tests. */
    public static boolean isModuleActive() {
        MobPlayerAnimatorModule module = instance;
        return module != null && module.isPresent() && module.isEnabled();
    }

    /** Whether the installed build matches an audited release on this platform. */
    public boolean audited() {
        return isActive() && installedVersion().map(version -> PlatformArtifacts.auditedVersion(modId(), version))
                .orElse(false);
    }

    /** Whether Mob Player Animator is installed and active for animation bridging. */
    public boolean supported() {
        return isActive();
    }
}
