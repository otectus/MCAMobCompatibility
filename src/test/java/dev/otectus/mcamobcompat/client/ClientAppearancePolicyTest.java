package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies precedence between server appearance rules, {@code rendering.mcaAppearance},
 * {@code rendering.nativeRenderTypes}, and {@code rendering.keepOriginalGuardRecruitWorkerModels},
 * and confirms Guard/Recruit/Worker origin matching excludes unrelated adapters like Guard Ribbits.
 */
class ClientAppearancePolicyTest {

    @Test
    void keepOriginalModelsAppliesOnlyToGuardVillagersRecruitsAndWorkers() {
        assertTrue(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("guardvillagers")));
        assertTrue(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("recruits")));
        assertTrue(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("workers")));

        assertFalse(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("guard_ribbits")));
        assertFalse(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("ribbits")));
        assertFalse(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("magic_realms")));
        assertFalse(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("valarian_conquest")));
        assertFalse(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(McaMobCompat.id("visitingvillagers")));
        assertFalse(ClientAppearancePolicy.isGuardRecruitOrWorkerAdapterId(null));
    }

    @Test
    void precedenceHonorsServerClientPerTypeAndToggleSwitchBack() {
        // Default: server allows, client MCA appearance on, not native-typed, keep-original off -> MCA model.
        assertTrue(ClientAppearancePolicy.resolveShouldRenderAsMca(true, true, false, false, true));
        assertTrue(ClientAppearancePolicy.resolveShouldRenderAsMca(true, true, false, false, false));

        // Keep-original on -> native models only for Guard Villagers / Recruits / Workers; Guard Ribbits stay MCA.
        assertFalse(ClientAppearancePolicy.resolveShouldRenderAsMca(true, true, false, true, true));
        assertTrue(ClientAppearancePolicy.resolveShouldRenderAsMca(true, true, false, true, false));

        // Server refusal, client global disable, or nativeRenderTypes always overrides to native model.
        assertFalse(ClientAppearancePolicy.resolveShouldRenderAsMca(false, true, false, false, false));
        assertFalse(ClientAppearancePolicy.resolveShouldRenderAsMca(true, false, false, false, false));
        assertFalse(ClientAppearancePolicy.resolveShouldRenderAsMca(true, true, true, false, false));

        // Switching keep-original back off recovers MCA rendering cleanly.
        assertTrue(ClientAppearancePolicy.resolveShouldRenderAsMca(true, true, false, false, true));
    }
}
