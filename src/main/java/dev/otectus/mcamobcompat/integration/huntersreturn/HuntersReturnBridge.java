package dev.otectus.mcamobcompat.integration.huntersreturn;

import dev.otectus.mcamobcompat.surrender.SurrenderWeapons;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflective state and weapon-lifecycle bridge for Hunter's Return ({@code hunters_return:hunter}
 * and its returning {@code hunters_return:boomerang} projectile).
 */
public final class HuntersReturnBridge {

    public static final String HUNTER_PATH = "hunter";
    public static final String BOOMERANG_PATH = "boomerang";
    private static final double BOOMERANG_SEARCH_RANGE = 64.0D;

    private static final Map<Class<?>, Optional<Field>> INVENTORY_FIELDS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Optional<Method>> DROP_METHODS = new ConcurrentHashMap<>();

    private HuntersReturnBridge() {
    }

    public static boolean isHunter(Mob mob) {
        if (mob == null) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(mob.getType());
        return id != null && ModIds.HUNTERS_RETURN.equals(id.getNamespace()) && HUNTER_PATH.equals(id.getPath());
    }

    public static boolean isBoomerangEntity(Projectile projectile) {
        if (projectile == null) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(projectile.getType());
        return id != null && ModIds.HUNTERS_RETURN.equals(id.getNamespace()) && BOOMERANG_PATH.equals(id.getPath());
    }

    /**
     * Whether {@code hunter} still has an active combat weapon in its internal inventory slots, in
     * mid-flight as a returning boomerang, or currently in active use (eating, drawing bow, horn).
     */
    public static boolean hasSecondaryOrInFlightWeapon(Mob actor) {
        if (!isHunter(actor)) {
            return false;
        }
        if (actor.isUsingItem()) {
            return true;
        }
        SimpleContainer inv = internalInventory(actor);
        if (inv != null) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                if (SurrenderWeapons.isUsableWeapon(inv.getItem(i))) {
                    return true;
                }
            }
        }
        return !ownedBoomerangs(actor).isEmpty();
    }

    /**
     * Disarms {@code hunter}'s internal secondary weapons and in-flight boomerang projectiles once.
     * Preserves non-weapon items (such as food) for transfer upon redemption.
     */
    public static int disarmHunter(Mob actor, boolean dropItems) {
        if (!isHunter(actor) || actor.level().isClientSide) {
            return 0;
        }
        int removed = 0;
        SimpleContainer inv = internalInventory(actor);
        if (inv != null) {
            for (int i = 0; i < inv.getContainerSize(); i++) {
                ItemStack stack = inv.getItem(i);
                if (!SurrenderWeapons.isUsableWeapon(stack)) {
                    continue;
                }
                ItemStack copy = stack.copy();
                inv.setItem(i, ItemStack.EMPTY);
                removed++;
                if (dropItems && !copy.isEmpty()) {
                    spawnDisarmedDrop(actor, copy);
                }
            }
        }
        for (Projectile boomerang : ownedBoomerangs(actor)) {
            if (!boomerang.isAlive()) {
                continue;
            }
            removed++;
            if (dropItems) {
                dropBoomerangProjectile(boomerang);
            } else {
                boomerang.discard();
            }
        }
        return removed;
    }

    /**
     * Prevents an in-flight boomerang thrown just before calm surrender from returning to injure
     * players or re-arm the calmed Hunter.
     */
    public static void suppressCalmSurrenderBoomerang(Mob actor) {
        if (!isHunter(actor) || actor.level().isClientSide) {
            return;
        }
        for (Projectile boomerang : ownedBoomerangs(actor)) {
            if (boomerang.isAlive()) {
                dropBoomerangProjectile(boomerang);
            }
        }
    }

    /** Copies remaining internal inventory stacks for preservation upon redemption. */
    public static List<ItemStack> inventoryStacks(Mob actor) {
        if (!isHunter(actor)) {
            return List.of();
        }
        SimpleContainer inv = internalInventory(actor);
        if (inv == null) {
            return List.of();
        }
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack stack = inv.getItem(i);
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    /** Clears the Hunter's internal inventory after possessions transfer. */
    public static void clearInventory(Mob actor) {
        if (!isHunter(actor)) {
            return;
        }
        SimpleContainer inv = internalInventory(actor);
        if (inv != null) {
            inv.clearContent();
        }
    }

    private static List<Projectile> ownedBoomerangs(Mob actor) {
        if (actor.level() == null) {
            return List.of();
        }
        return actor.level().getEntitiesOfClass(Projectile.class,
                actor.getBoundingBox().inflate(BOOMERANG_SEARCH_RANGE),
                p -> p.isAlive() && isBoomerangEntity(p) && p.getOwner() == actor);
    }

    private static void spawnDisarmedDrop(Mob actor, ItemStack stack) {
        ItemEntity dropped = new ItemEntity(actor.level(),
                actor.getX(), actor.getEyeY() - 0.3D, actor.getZ(), stack);
        dropped.setPickUpDelay(20);
        double vx = (actor.getRandom().nextDouble() - 0.5D) * 0.12D;
        double vz = (actor.getRandom().nextDouble() - 0.5D) * 0.12D;
        dropped.setDeltaMovement(vx, 0.18D, vz);
        actor.level().addFreshEntity(dropped);
    }

    private static void dropBoomerangProjectile(Projectile boomerang) {
        Method dropMethod = DROP_METHODS.computeIfAbsent(boomerang.getClass(), cls -> {
            try {
                Method m = cls.getMethod("drop", double.class, double.class, double.class);
                return Optional.of(m);
            } catch (NoSuchMethodException | SecurityException ignored) {
                return Optional.empty();
            }
        }).orElse(null);
        if (dropMethod != null) {
            try {
                dropMethod.invoke(boomerang, boomerang.getX(), boomerang.getY(), boomerang.getZ());
                return;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        boomerang.discard();
    }

    private static SimpleContainer internalInventory(Mob actor) {
        Field field = INVENTORY_FIELDS.computeIfAbsent(actor.getClass(), cls -> {
            Class<?> cur = cls;
            while (cur != null && Mob.class.isAssignableFrom(cur)) {
                try {
                    Field f = cur.getDeclaredField("inventory");
                    if (SimpleContainer.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        return Optional.of(f);
                    }
                } catch (NoSuchFieldException | SecurityException ignored) {
                }
                cur = cur.getSuperclass();
            }
            return Optional.empty();
        }).orElse(null);
        if (field == null) {
            return null;
        }
        try {
            return field.get(actor) instanceof SimpleContainer sc ? sc : null;
        } catch (IllegalAccessException | RuntimeException ignored) {
            return null;
        }
    }
}
