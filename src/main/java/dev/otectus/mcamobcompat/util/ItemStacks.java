package dev.otectus.mcamobcompat.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;

/**
 * Item stacks to and from NBT, exactly -- count, damage, name, enchantments and every other tag -- the one
 * place this mod serializes a stack. Loader-specific by necessity: Minecraft 1.20.1 writes a stack's tag
 * directly, 1.21.1 through codecs that need the server's registries. Neutral code calls this and stays
 * byte-identical on both.
 */
public final class ItemStacks {

    private ItemStacks() {
    }

    /** The stack as NBT; an empty stack as an empty tag. */
    public static CompoundTag save(ItemStack stack, MinecraftServer server) {
        return stack == null || stack.isEmpty() ? new CompoundTag() : stack.save(new CompoundTag());
    }

    /** Whether two stacks are the same item with the same data, whatever their counts. */
    public static boolean sameItemSameData(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameTags(a, b);
    }

    /** The stack saved by {@link #save}; empty for an empty or unreadable tag. */
    public static ItemStack load(CompoundTag tag, MinecraftServer server) {
        if (tag == null || tag.isEmpty()) {
            return ItemStack.EMPTY;
        }
        try {
            return ItemStack.of(tag);
        } catch (RuntimeException unreadable) {
            return ItemStack.EMPTY;
        }
    }
}
