package dev.otectus.mcamobcompat.character;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * What a native mod's own payment took from a player, measured from the inventory before and after, so a
 * rolled-back hire refunds exactly that and nothing else.
 *
 * <p><b>Exact stacks.</b> A receipt records each distinct stack variant taken -- the item <em>and</em> its
 * data: a custom name, enchantments, a modded currency's own state -- with the amount, never a count by
 * item id that a refund would rebuild as plain default stacks. Two variants of one item stay separate.
 *
 * <p><b>Only the payment.</b> The difference of two inventories also contains anything a listener of the
 * native mod's own hire event happened to add or remove. When the native mod names its currency (Villager
 * Recruits' {@code RecruitCurrency}), only that currency is counted as payment, so a refund cannot
 * compensate an unrelated change. With no known currency every removed stack is counted, and the receipt
 * says so.
 *
 * <p><b>Once.</b> A refund marks the receipt, and a marked receipt refunds nothing, however often a
 * rollback runs. A receipt is bounded and validated on read; a receipt written before 0.3.1 (counts by item
 * id) is refunded as such, without inventing data it never recorded. Nothing here ever refunds on its own
 * after an unclean stop: that is an operator's decision.
 */
public final class PlayerReceipts {

    /** Most distinct variants one receipt keeps; a hire takes one currency, so this is generous. */
    static final int MAX_ENTRIES = 64;

    /** Largest amount of one variant a receipt believes, so a corrupted receipt cannot mint items. */
    static final int MAX_AMOUNT = 64 * 64;

    private static final String KEY_STACKS = "TakenStacks";
    private static final String KEY_LEGACY = "Taken";
    private static final String KEY_AMOUNT = "Amount";
    private static final String KEY_STACK = "Stack";

    private PlayerReceipts() {
    }

    /** Every stack in the player's inventory, copied exactly, slot by slot. */
    public static List<ItemStack> snapshot(ServerPlayer player) {
        List<ItemStack> stacks = new ArrayList<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            stacks.add(inventory.getItem(i).copy());
        }
        return stacks;
    }

    /**
     * Records into {@code receipt} what went from {@code before} to {@code after}: each exact variant that
     * fewer of remain, with how many fewer. Variants are compared by item and data together, wherever in
     * the inventory they sit, so moving a stack between slots is not a payment.
     *
     * @param payment which stacks the native mod's payment can take; null to count every removal
     */
    public static void record(List<ItemStack> before, List<ItemStack> after, CompoundTag receipt,
                              Predicate<ItemStack> payment) {
        List<Variant> was = tally(before);
        List<Variant> now = tally(after);
        ListTag taken = new ListTag();
        for (Variant variant : was) {
            if (payment != null && !payment.test(variant.prototype)) {
                continue;
            }
            int remaining = 0;
            for (Variant other : now) {
                if (dev.otectus.mcamobcompat.util.ItemStacks.sameItemSameData(variant.prototype, other.prototype)) {
                    remaining = other.amount;
                    break;
                }
            }
            int lost = variant.amount - remaining;
            if (lost > 0 && taken.size() < MAX_ENTRIES) {
                CompoundTag entry = new CompoundTag();
                entry.put(KEY_STACK, dev.otectus.mcamobcompat.util.ItemStacks.save(variant.prototype.copyWithCount(1), null));
                entry.putInt(KEY_AMOUNT, lost);
                taken.add(entry);
            }
        }
        if (!taken.isEmpty()) {
            receipt.put(KEY_STACKS, taken);
        }
        if (payment == null) {
            receipt.putBoolean("Unfiltered", true);
        }
    }

    /** The exact stacks a receipt says were taken, validated and bounded; legacy counts as plain stacks. */
    public static List<ItemStack> taken(CompoundTag receipt) {
        List<ItemStack> stacks = new ArrayList<>();
        ListTag exact = receipt.getList(KEY_STACKS, Tag.TAG_COMPOUND);
        for (int i = 0; i < exact.size() && i < MAX_ENTRIES; i++) {
            CompoundTag entry = exact.getCompound(i);
            ItemStack prototype = dev.otectus.mcamobcompat.util.ItemStacks.load(entry.getCompound(KEY_STACK), null);
            int amount = Math.min(MAX_AMOUNT, entry.getInt(KEY_AMOUNT));
            if (!prototype.isEmpty() && amount > 0) {
                stacks.addAll(split(prototype, amount));
            }
        }
        CompoundTag legacy = receipt.getCompound(KEY_LEGACY);
        int read = 0;
        for (String key : legacy.getAllKeys()) {
            if (read++ >= MAX_ENTRIES) {
                break;
            }
            ResourceLocation id = ResourceLocation.tryParse(key);
            Item item = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            int amount = Math.min(MAX_AMOUNT, legacy.getInt(key));
            if (item != null && amount > 0) {
                stacks.addAll(split(new ItemStack(item), amount));
            }
        }
        return stacks;
    }

    /** Whether this receipt was already refunded. */
    public static boolean refunded(CompoundTag receipt) {
        return receipt.getBoolean("Refunded");
    }

    /**
     * Gives back exactly what the receipt says was taken, once; anything that does not fit is dropped at
     * the player. A receipt already refunded gives nothing.
     *
     * @return how many items were given back
     */
    public static int refund(ServerPlayer player, CompoundTag receipt) {
        if (player == null || refunded(receipt)) {
            return 0;
        }
        int given = 0;
        for (ItemStack stack : taken(receipt)) {
            given += stack.getCount();
            ItemStack copy = stack.copy();
            if (!player.getInventory().add(copy) && !copy.isEmpty()) {
                player.drop(copy, false);
            }
        }
        receipt.putBoolean("Refunded", true);
        receipt.putLong("RefundedAt", player.level().getGameTime());
        return given;
    }

    /** Splits an amount of one variant into stacks no larger than the item allows. */
    private static List<ItemStack> split(ItemStack prototype, int amount) {
        List<ItemStack> stacks = new ArrayList<>();
        int max = Math.max(1, prototype.getMaxStackSize());
        while (amount > 0) {
            int batch = Math.min(amount, max);
            stacks.add(prototype.copyWithCount(batch));
            amount -= batch;
        }
        return stacks;
    }

    private static List<Variant> tally(List<ItemStack> stacks) {
        List<Variant> variants = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            Variant found = null;
            for (Variant variant : variants) {
                if (dev.otectus.mcamobcompat.util.ItemStacks.sameItemSameData(variant.prototype, stack)) {
                    found = variant;
                    break;
                }
            }
            if (found == null) {
                variants.add(new Variant(stack.copyWithCount(1), stack.getCount()));
            } else {
                found.amount += stack.getCount();
            }
        }
        return variants;
    }

    private static final class Variant {
        private final ItemStack prototype;
        private int amount;

        private Variant(ItemStack prototype, int amount) {
            this.prototype = prototype;
            this.amount = amount;
        }
    }
}
