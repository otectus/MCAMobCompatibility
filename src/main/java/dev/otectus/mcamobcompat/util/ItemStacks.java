package dev.otectus.mcamobcompat.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.UUID;

/**
 * Item stacks to and from NBT, exactly -- count, damage, name, enchantments and every other tag -- the one
 * place this mod serializes a stack. Loader-specific by necessity: Minecraft 1.20.1 writes a stack's tag
 * directly, 1.21.1 through codecs that need the server's registries. Neutral code calls this and stays
 * byte-identical on both.
 */
public final class ItemStacks {

    private static final UUID FALLBACK_WITCH_DRINKING_UUID =
            UUID.fromString("5CD17E52-A79A-43D3-A529-90FDE04B181E");
    private static volatile UUID witchDrinkingUuid = resolveWitchDrinkingUuid();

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

    /** Whether this stack grants a positive main-hand attack damage bonus. */
    public static boolean hasAttackDamageBonus(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        for (AttributeModifier modifier : stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE)) {
            if (modifier.getAmount() > 0.0D) {
                return true;
            }
        }
        return false;
    }

    /** Whether this stack is edible food. */
    public static boolean isEdible(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.isEdible();
    }

    /** Removes the slowness modifier applied while a Witch drinks a potion. */
    public static void clearWitchDrinkingModifier(Witch witch) {
        if (witch == null) {
            return;
        }
        AttributeInstance speed = witch.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && witchDrinkingUuid != null) {
            speed.removeModifier(witchDrinkingUuid);
        }
    }

    private static UUID resolveWitchDrinkingUuid() {
        for (String name : new String[]{"SPEED_MODIFIER_DRINKING_UUID", "f_34126_"}) {
            try {
                Field field = Witch.class.getDeclaredField(name);
                field.setAccessible(true);
                if (field.get(null) instanceof UUID id) {
                    return id;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return FALLBACK_WITCH_DRINKING_UUID;
    }
}
