package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.integration.huntersreturn.HuntersReturnBridge;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.util.ItemStacks;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MilkBucketItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Weapon classification, drop-safe disarming, innate-attacker checks, and real-possession collection
 * for surrendering and redeemed hostile characters.
 */
public final class SurrenderWeapons {

    private static final EquipmentSlot[] HAND_SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final Field HAND_DROP_CHANCES = resolveHandDropChancesField();
    private static final Map<Class<?>, Boolean> CUSTOM_FIREARM_ITEM_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> EXTERNAL_CASTER_CACHE = new ConcurrentHashMap<>();

    private SurrenderWeapons() {
    }

    /**
     * Whether {@code stack} represents a usable combat weapon rather than a potion, banner, shield,
     * armor piece, food, or temporary cosmetic prop.
     */
    public static boolean isUsableWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof PotionItem || item instanceof BannerItem || item instanceof ShieldItem
                || item instanceof ArmorItem || item instanceof SpawnEggItem || item instanceof MilkBucketItem
                || ItemStacks.isEdible(stack)) {
            return false;
        }
        if (item instanceof ProjectileWeaponItem || item instanceof SwordItem || item instanceof AxeItem
                || item instanceof TridentItem) {
            return true;
        }
        UseAnim useAnim = stack.getUseAnimation();
        if (useAnim == UseAnim.BOW || useAnim == UseAnim.CROSSBOW || useAnim == UseAnim.SPEAR) {
            return true;
        }
        if (isCustomFirearmItem(item.getClass())) {
            return true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(item);
        if (itemId != null && ModIds.HUNTERS_RETURN.equals(itemId.getNamespace())
                && HuntersReturnBridge.BOOMERANG_PATH.equals(itemId.getPath())) {
            return true;
        }
        return ItemStacks.hasAttackDamageBonus(stack);
    }

    private static boolean isCustomFirearmItem(Class<?> itemClass) {
        return CUSTOM_FIREARM_ITEM_CACHE.computeIfAbsent(itemClass, cls -> {
            Class<?> cur = cls;
            while (cur != null && cur != Item.class && Item.class.isAssignableFrom(cur)) {
                try {
                    Method m = cur.getDeclaredMethod("isReloading", ItemStack.class);
                    if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == boolean.class) {
                        return true;
                    }
                } catch (NoSuchMethodException | RuntimeException ignored) {
                }
                cur = cur.getSuperclass();
            }
            return false;
        });
    }

    /** Hand slots currently holding a usable weapon on {@code actor}. */
    public static List<EquipmentSlot> heldWeaponSlots(Mob actor) {
        if (actor == null) {
            return List.of();
        }
        List<EquipmentSlot> slots = new ArrayList<>(2);
        for (EquipmentSlot slot : HAND_SLOTS) {
            if (isUsableWeapon(actor.getItemBySlot(slot))) {
                slots.add(slot);
            }
        }
        return slots;
    }

    /** Whether {@code actor} is currently carrying at least one usable weapon in its hands. */
    public static boolean isNormallyArmed(Mob actor) {
        return !heldWeaponSlots(actor).isEmpty();
    }

    /** Whether {@code actor} holds or retains any usable weapon (hands, internal reserve, or returning projectile). */
    public static boolean hasAnyUsableWeapon(Mob actor) {
        return isNormallyArmed(actor) || HuntersReturnBridge.hasSecondaryOrInFlightWeapon(actor);
    }

    /**
     * Whether {@code actor} attacks innately via magic/potions/abilities rather than depending on a held
     * weapon item (Witches, Evokers, Illusioners, Iron's Spells casters, Goety casters/crushers without real items).
     */
    public static boolean isInnateAttacker(Mob actor) {
        if (actor == null) {
            return false;
        }
        if (actor instanceof Witch || actor instanceof SpellcasterIllager) {
            return true;
        }
        if (GoetyActorState.goetyPath(actor) != null && !isNormallyArmed(actor)) {
            return true;
        }
        return EXTERNAL_CASTER_CACHE.computeIfAbsent(actor.getClass(), cls -> {
            for (String methodName : new String[]{"isCasting", "getMagicData"}) {
                try {
                    cls.getMethod(methodName);
                    return true;
                } catch (NoSuchMethodException | SecurityException ignored) {
                }
            }
            return false;
        });
    }

    /** Whether {@code actor} relies on a held usable weapon and can surrender upon losing its last one. */
    public static boolean isWeaponDependent(Mob actor) {
        if (actor == null || isInnateAttacker(actor)) {
            return false;
        }
        return actor instanceof Pillager || actor instanceof CrossbowAttackMob || SurrenderState.hadUsableWeapon(actor);
    }

    /**
     * Disarms {@code actor} idempotently: clears held usable weapons (both hands), leaves armor and
     * banners/inventory intact, snapshots and disables {@code canPickUpLoot}, and drops intact items
     * into the level when {@code dropItems} is true and drop chance allows.
     */
    public static int disarm(Mob actor, boolean dropItems) {
        if (actor == null || actor.level().isClientSide || SurrenderState.isDisarmed(actor)) {
            return 0;
        }
        SurrenderState.setDisarmed(actor, true);
        SurrenderState.snapshotPickupLoot(actor);
        actor.setCanPickUpLoot(false);
        actor.stopUsingItem();
        if (actor instanceof CrossbowAttackMob crossbowMob) {
            crossbowMob.setChargingCrossbow(false);
        }
        int removed = 0;
        for (EquipmentSlot slot : HAND_SLOTS) {
            ItemStack held = actor.getItemBySlot(slot);
            if (!isUsableWeapon(held)) {
                continue;
            }
            ItemStack copy = held.copy();
            actor.setItemSlot(slot, ItemStack.EMPTY);
            removed++;
            if (dropItems && handDropChance(actor, slot) > 0.0F) {
                ItemEntity dropped = new ItemEntity(actor.level(),
                        actor.getX(), actor.getEyeY() - 0.3D, actor.getZ(), copy);
                dropped.setPickUpDelay(20);
                double vx = (actor.getRandom().nextDouble() - 0.5D) * 0.12D;
                double vz = (actor.getRandom().nextDouble() - 0.5D) * 0.12D;
                dropped.setDeltaMovement(vx, 0.18D, vz);
                actor.level().addFreshEntity(dropped);
            }
        }
        removed += HuntersReturnBridge.disarmHunter(actor, dropItems);
        return removed;
    }

    /** Collects real transferable possessions on {@code actor} without inventing items or losing metadata. */
    public static List<ItemStack> collectRealPossessions(Mob actor, NativeCharacterAdapter adapter) {
        if (actor == null) {
            return List.of();
        }
        List<ItemStack> collected = new ArrayList<>();
        if (adapter != null) {
            for (ItemStack stack : adapter.possessions(actor)) {
                if (stack != null && !stack.isEmpty()) {
                    collected.add(stack.copy());
                }
            }
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = actor.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            if (slot == EquipmentSlot.MAINHAND && actor instanceof Witch witch && witch.isDrinkingPotion()
                    && stack.getItem() instanceof PotionItem) {
                continue;
            }
            if (!containsMatchingCopy(collected, stack)) {
                collected.add(stack.copy());
            }
        }
        if (actor instanceof InventoryCarrier carrier) {
            SimpleContainer container = carrier.getInventory();
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) {
                    collected.add(stack.copy());
                }
            }
        }
        return collected;
    }

    /** Clears all equipment and carried inventory stacks from {@code actor} after transfer. */
    public static void clearRealPossessions(Mob actor, NativeCharacterAdapter adapter) {
        if (actor == null) {
            return;
        }
        if (adapter != null) {
            adapter.clearPossessions(actor);
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!actor.getItemBySlot(slot).isEmpty()) {
                actor.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        if (actor instanceof InventoryCarrier carrier) {
            carrier.getInventory().clearContent();
        }
    }

    private static boolean containsMatchingCopy(List<ItemStack> list, ItemStack candidate) {
        for (ItemStack existing : list) {
            if (existing.getCount() == candidate.getCount() && ItemStacks.sameItemSameData(existing, candidate)) {
                return true;
            }
        }
        return false;
    }

    /** Reads {@code Mob#handDropChances[slot.getIndex()]}, preserving drop-restriction semantics. */
    static float handDropChance(Mob actor, EquipmentSlot slot) {
        if (HAND_DROP_CHANCES != null && slot.getType() == EquipmentSlot.Type.HAND) {
            try {
                if (HAND_DROP_CHANCES.get(actor) instanceof float[] chances) {
                    int idx = slot.getIndex();
                    if (idx >= 0 && idx < chances.length) {
                        return chances[idx];
                    }
                }
            } catch (IllegalAccessException | RuntimeException ignored) {
            }
        }
        return 0.085F;
    }

    private static Field resolveHandDropChancesField() {
        for (String name : new String[]{"handDropChances", "f_21347_"}) {
            try {
                Field field = Mob.class.getDeclaredField(name);
                if (field.getType() == float[].class) {
                    field.setAccessible(true);
                    return field;
                }
            } catch (NoSuchFieldException | RuntimeException ignored) {
            }
        }
        return null;
    }
}
