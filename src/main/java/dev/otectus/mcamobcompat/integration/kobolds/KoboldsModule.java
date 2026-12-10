package dev.otectus.mcamobcompat.integration.kobolds;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Kobolds! ({@code kobolds}) integration module.
 */
public final class KoboldsModule extends IntegrationModule {

    public static final TagKey<Item> CAPTAIN_TIER_ONE = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.KOBOLDS, "captain_tier_one"));
    public static final TagKey<Item> CAPTAIN_TIER_TWO = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.KOBOLDS, "captain_tier_two"));
    public static final TagKey<Item> CAPTAIN_TIER_THREE = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.KOBOLDS, "captain_tier_three"));

    public KoboldsModule() {
        super(ModIds.KOBOLDS, ModIds.KOBOLDS, "Kobolds!");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.KOBOLDS)
                && safeBoolean(McaMobCompatConfig.COMMON.koboldsModule, true);
    }

    public boolean mcaCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.koboldsMcaCharacters, true);
    }

    public boolean usesKoboldMcaAppearance() {
        return safeBoolean(McaMobCompatConfig.SERVER.useKoboldMcaAppearance, false);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.koboldsShowNameTag, false);
    }
}
