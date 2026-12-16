package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Validated access to the server-authoritative {@code [surrender]} configuration.
 *
 * <p>Invalid item ids, negative thresholds, or out-of-range chances warn once per bad input
 * and fall back safely without throwing or corrupting gameplay.
 */
public final class SurrenderConfig {

    public static final String DEFAULT_REDEMPTION_ITEM_ID = "minecraft:emerald";

    private static final Set<String> WARNED_BAD_ITEMS = ConcurrentHashMap.newKeySet();

    private SurrenderConfig() {
    }

    public static boolean enabled() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.surrenderEnabled, true);
    }

    public static boolean allowDialogue() {
        return enabled() && ConfigAccess.bool(McaMobCompatConfig.SERVER.surrenderAllowDialogue, true);
    }

    public static double unarmedSpawnChance() {
        return SurrenderPolicy.clampFraction(
                ConfigAccess.doubleValue(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.10D), 0.10D);
    }

    public static double disarmChance() {
        return SurrenderPolicy.clampFraction(
                ConfigAccess.doubleValue(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.10D), 0.10D);
    }

    public static double disarmMinDamage() {
        return SurrenderPolicy.clampMinDamage(
                ConfigAccess.doubleValue(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage, 4.0D), 4.0D);
    }

    public static double lowHealthFraction() {
        return SurrenderPolicy.clampFraction(
                ConfigAccess.doubleValue(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D), 0.25D);
    }

    public static double eliteLowHealthFraction() {
        return SurrenderPolicy.clampFraction(
                ConfigAccess.doubleValue(McaMobCompatConfig.SERVER.surrenderEliteLowHealthFraction, 0.10D), 0.10D);
    }

    public static int retaliationTicks() {
        return SurrenderPolicy.clampRetaliationTicks(
                ConfigAccess.integer(McaMobCompatConfig.SERVER.surrenderRetaliationTicks, 600));
    }

    public static String rawRedemptionItem() {
        return ConfigAccess.string(McaMobCompatConfig.SERVER.surrenderRedemptionItem, DEFAULT_REDEMPTION_ITEM_ID);
    }

    /** Resolved item required to redeem a surrendered actor (defaults/falls back to {@link Items#EMERALD}). */
    public static Item redemptionItem() {
        String raw = rawRedemptionItem();
        if (raw == null || raw.isBlank()) {
            warnBadItem("<blank>");
            return Items.EMERALD;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        ResourceLocation id = ResourceLocation.tryParse(normalized);
        if (id == null) {
            warnBadItem(raw);
            return Items.EMERALD;
        }
        Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (item == null || item == Items.AIR || !id.equals(BuiltInRegistries.ITEM.getKey(item))) {
            warnBadItem(raw);
            return Items.EMERALD;
        }
        return item;
    }

    /** Canonical {@code namespace:path} registry id of the effective redemption item. */
    public static String redemptionItemId() {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(redemptionItem());
        return key == null ? DEFAULT_REDEMPTION_ITEM_ID : key.toString();
    }

    /** Localized item name for player hints and error messages. */
    public static Component redemptionItemDisplayName() {
        return new ItemStack(redemptionItem()).getHoverName();
    }

    /** Whether {@code stack} is the configured redemption item. */
    public static boolean matchesRedemptionItem(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(redemptionItem());
    }

    /** Clears per-value bad-item warnings on config reload or server stop. */
    public static void invalidate() {
        WARNED_BAD_ITEMS.clear();
    }

    private static void warnBadItem(String raw) {
        if (WARNED_BAD_ITEMS.add(raw)) {
            McaMobCompat.LOGGER.warn("Invalid [surrender] redemptionItem '{}'; falling back to '{}'.",
                    raw, DEFAULT_REDEMPTION_ITEM_ID);
        }
    }
}
