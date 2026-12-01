package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.integration.IntegrationModule;

/**
 * Minecraft's own Pillagers, Witches and Wandering Traders as MCA characters. Built in: it needs no optional mod,
 * is available on every platform, and is never a namespace that switching a module off suppresses --
 * turning one vanilla integration off must not make the others, cows or horses invisible to this addon.
 *
 * <p>The module itself is always on; each integration is switched by its own server option, read by its
 * adapter ({@link PillagerAdapter}, {@link WitchAdapter}, {@link WanderingTraderAdapter}), so they are
 * fully independent.
 */
public final class VanillaCharactersModule extends IntegrationModule {

    public VanillaCharactersModule() {
        super("minecraft", "minecraft", "Minecraft (Pillagers, Illagers, Witches, Wandering Traders)");
    }

    @Override
    public boolean isBuiltIn() {
        return true;
    }

    /** Always: the switches are each adapter's own server option. */
    @Override
    public boolean isEnabled() {
        return true;
    }
}
