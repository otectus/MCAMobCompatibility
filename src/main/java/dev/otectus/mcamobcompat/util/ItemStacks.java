package dev.otectus.mcamobcompat.util;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Item stacks to and from NBT, exactly -- count, damage, name, enchantments and every other component -- the
 * one place this mod serializes a stack. Loader-specific by necessity: Minecraft 1.20.1 writes a stack's tag
 * directly, 1.21.1 through codecs that need the server's registries. Neutral code calls this and stays
 * byte-identical on both.
 *
 * <p>A caller without a server at hand passes null: the running server's registries are used, and only with
 * no server at all the built-in ones, which encode every component that names no data-driven registry.
 */
public final class ItemStacks {

    private static final ResourceLocation WITCH_DRINKING_MODIFIER_ID =
            ResourceLocation.withDefaultNamespace("drinking");

    private ItemStacks() {
    }

    /** The stack as NBT; an empty stack as an empty tag. */
    public static CompoundTag save(ItemStack stack, MinecraftServer server) {
        if (stack == null || stack.isEmpty()) {
            return new CompoundTag();
        }
        Tag saved = stack.saveOptional(registries(server));
        return saved instanceof CompoundTag compound ? compound : new CompoundTag();
    }

    /** Whether two stacks are the same item with the same data, whatever their counts. */
    public static boolean sameItemSameData(ItemStack a, ItemStack b) {
        return ItemStack.isSameItemSameComponents(a, b);
    }

    /** The stack saved by {@link #save}; empty for an empty or unreadable tag. */
    public static ItemStack load(CompoundTag tag, MinecraftServer server) {
        if (tag == null || tag.isEmpty()) {
            return ItemStack.EMPTY;
        }
        try {
            return ItemStack.parseOptional(registries(server), tag);
        } catch (RuntimeException unreadable) {
            return ItemStack.EMPTY;
        }
    }

    /** Whether this stack grants a positive main-hand attack damage bonus. */
    public static boolean hasAttackDamageBonus(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        AtomicBoolean positive = new AtomicBoolean(false);
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.amount() > 0.0D) {
                positive.set(true);
            }
        });
        return positive.get();
    }

    /** Whether this stack is edible food. */
    public static boolean isEdible(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.has(DataComponents.FOOD);
    }

    /** Removes the slowness modifier applied while a Witch drinks a potion. */
    public static void clearWitchDrinkingModifier(Witch witch) {
        if (witch == null) {
            return;
        }
        AttributeInstance speed = witch.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) {
            speed.removeModifier(WITCH_DRINKING_MODIFIER_ID);
        }
    }

    private static HolderLookup.Provider registries(MinecraftServer server) {
        MinecraftServer running = server != null ? server : ServerLifecycleHooks.getCurrentServer();
        return running != null ? running.registryAccess() : RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }
}
