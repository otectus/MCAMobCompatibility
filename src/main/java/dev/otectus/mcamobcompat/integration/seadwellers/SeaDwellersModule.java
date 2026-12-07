package dev.otectus.mcamobcompat.integration.seadwellers;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Realm RPG: Sea Dwellers ({@code seadwellers}). Keeps every Mermorph reference in registry ids, item
 * tags, and unobfuscated synced-data field names so Sea Dwellers stays completely optional.
 */
public final class SeaDwellersModule extends IntegrationModule {

    /** Items that convert an underwater adult villager with Water Breathing into a Mermorph ({@code minecraft:heart_of_the_sea}). */
    public static final TagKey<Item> TURN_ITEMS = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.SEA_DWELLERS, "mermorph_turn_items"));

    /** 1.21.1 random variant Seashell tag ({@code seadwellers:seashell_of_random}). */
    public static final TagKey<Item> SEASHELL_RANDOM = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.SEA_DWELLERS, "seashell_random"));

    public static final TagKey<Item> CURRENCY_AQUAMARINE = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.SEA_DWELLERS, "mermorph_currency_aquamarine"));

    public static final TagKey<Item> CURRENCY_FISH = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.SEA_DWELLERS, "mermorph_currency_fish"));

    public static final TagKey<Item> CURRENCY_NAUTILUS = TagKey.create(Registries.ITEM,
            McaMobCompat.location(ModIds.SEA_DWELLERS, "mermorph_currency_nautilus"));

    /** Mob effect applied when a player harms Mermorphs; Mermorphs refuse barter and turn hostile while active. */
    public static final ResourceLocation MERMORPH_RAGE_ID = McaMobCompat.location(ModIds.SEA_DWELLERS, "mermorph_rage");

    public SeaDwellersModule() {
        super(ModIds.SEA_DWELLERS, ModIds.SEA_DWELLERS, "Realm RPG: Sea Dwellers");
    }

    @Override
    public boolean isEnabled() {
        return PlatformArtifacts.verified(ModIds.SEA_DWELLERS) && safeBoolean(McaMobCompatConfig.COMMON.seaDwellersModule, true);
    }

    public boolean bridgesCharacters() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.seaDwellersMcaCharacters, true);
    }

    public boolean opensMcaInteraction() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.seaDwellersMcaInteraction, true);
    }

    public boolean usesAquaticMcaAppearance() {
        return safeBoolean(McaMobCompatConfig.SERVER.useAquaticMcaAppearance, false);
    }

    public boolean blocksVillagerConversion() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.seaDwellersBlockVillagerConversion, true);
    }

    public boolean showsNameTag() {
        return isActive() && safeBoolean(McaMobCompatConfig.SERVER.seaDwellersShowNameTag, false);
    }
}
