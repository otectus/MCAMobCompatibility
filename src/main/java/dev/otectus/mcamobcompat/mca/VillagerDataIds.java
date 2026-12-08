package dev.otectus.mcamobcompat.mca;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Runtime resolution of synced data IDs that define an MCA character's appearance.
 *
 * <p>Mod-injected base-class accessors (such as Citadel's {@code CITADEL_DATA} on {@link LivingEntity})
 * shift {@link Mob}, {@link AgeableMob}, {@link AbstractVillager}, and {@link Villager} data IDs above
 * vanilla's fixed index 16. Hardcoding {@code id >= 16} misclassifies non-appearance base accessors
 * (like {@code Mob.DATA_MOB_FLAGS_ID} and {@code AbstractVillager.DATA_UNHAPPY_COUNTER}) as appearance
 * state, triggering spurious render-view replacements whenever those flags return to their defaults.
 */
public final class VillagerDataIds {

    private static final int FALLBACK_FIRST_SUBCLASS_ID = 19;

    private static volatile Bounds resolved;

    private record Bounds(int maxVillagerBaseId, int babyDataId, int villagerDataId) {
    }

    private VillagerDataIds() {
    }

    /**
     * Returns whether synced data {@code id} belongs to a villager's copied visual appearance
     * ({@code AgeableMob} baby flag, {@code Villager} profession/type data, or {@code VillagerEntityMCA}
     * subclass parameters).
     */
    public static boolean isAppearanceDataId(int id) {
        Bounds bounds = resolved;
        if (bounds == null) {
            bounds = resolve();
            resolved = bounds;
        }
        return isAppearanceDataId(id, bounds.maxVillagerBaseId(), bounds.babyDataId(), bounds.villagerDataId());
    }

    /**
     * Pure testable form of {@link #isAppearanceDataId(int)}.
     */
    public static boolean isAppearanceDataId(int id, int maxVillagerBaseId, int babyDataId, int villagerDataId) {
        if (id < 0) {
            return false;
        }
        return id > maxVillagerBaseId
                || (babyDataId >= 0 && id == babyDataId)
                || (villagerDataId >= 0 && id == villagerDataId);
    }

    private static Bounds resolve() {
        int maxId = -1;
        int babyId = Integer.MAX_VALUE;
        int villagerDataId = Integer.MAX_VALUE;
        Class<?>[] hierarchy = {
                Entity.class,
                LivingEntity.class,
                Mob.class,
                AgeableMob.class,
                AbstractVillager.class,
                Villager.class
        };
        for (Class<?> owner : hierarchy) {
            try {
                for (Field field : owner.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())
                            || !EntityDataAccessor.class.isAssignableFrom(field.getType())) {
                        continue;
                    }
                    try {
                        field.setAccessible(true);
                        Object value = field.get(null);
                        if (!(value instanceof EntityDataAccessor<?> accessor)) {
                            continue;
                        }
                        int id = accessor.getId();
                        if (id > maxId) {
                            maxId = id;
                        }
                        if (owner == AgeableMob.class
                                && accessor.getSerializer() == EntityDataSerializers.BOOLEAN
                                && id < babyId) {
                            babyId = id;
                        } else if (owner == Villager.class
                                && accessor.getSerializer() == EntityDataSerializers.VILLAGER_DATA
                                && id < villagerDataId) {
                            villagerDataId = id;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (maxId < 0) {
            return new Bounds(FALLBACK_FIRST_SUBCLASS_ID - 1, -1, -1);
        }
        return new Bounds(
                maxId,
                babyId == Integer.MAX_VALUE ? -1 : babyId,
                villagerDataId == Integer.MAX_VALUE ? -1 : villagerDataId
        );
    }
}
