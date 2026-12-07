package dev.otectus.mcamobcompat.integration.carryon;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.util.ModIds;

/**
 * Carry On. A character's actor may be picked up under Carry On's own rules, keys, lists and size limits, and
 * its hidden MCA person follows whoever carries it -- across dimensions, and after a restart -- until it is put
 * down again ({@link dev.otectus.mcamobcompat.character.CharacterTransport}). A hidden person can never be picked
 * up on its own.
 *
 * <p>Nothing of Carry On is named: the carry state is read from the player's synced data by its key names
 * ({@link CarryOnState}), and the pick-up itself is Carry On's own, reached by leaving its click alone. Whether
 * a character may be picked up at all is decided where every click on a character is routed
 * ({@code GuardBridgeHandler}), which runs before Carry On sees the click and so can refuse it.
 */
public final class CarryOnModule extends IntegrationModule {

    public CarryOnModule() {
        super(ModIds.CARRY_ON, ModIds.CARRY_ON, "Carry On");
    }

    /** {@code [modules] carryOn}: off means characters cannot be picked up, not that Carry On is ignored. */
    @Override
    public boolean isEnabled() {
        return safeBoolean(McaMobCompatConfig.COMMON.carryOnModule, true);
    }

    /**
     * Whether Carry On may pick up a character's actor: installed, the module on and {@code [carry_on]
     * carryCharacters} on. With Carry On installed and this false, every attempt on a character is refused.
     */
    public boolean allowsCarrying() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.carryCharacters, true);
    }
}
