package dev.otectus.mcamobcompat.integration.bountiful;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Bountiful Villager ({@code bountiful_npc}) integration module for Receptionist MCA villagers.
 */
public final class BountifulVillagerModule extends IntegrationModule {

    public BountifulVillagerModule() {
        super(ModIds.BOUNTIFUL_NPC, ModIds.BOUNTIFUL_NPC, "Bountiful Villager");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.BOUNTIFUL_NPC)
                && safeBoolean(McaMobCompatConfig.COMMON.bountifulVillagerModule, true);
    }

    public static boolean isReceptionistBridgeEnabled() {
        return ModIntegrations.bountifulVillager().isActive()
                && safeBoolean(McaMobCompatConfig.SERVER.bountifulVillagerEnabled, true);
    }
}
