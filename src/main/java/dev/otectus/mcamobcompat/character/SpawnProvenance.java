package dev.otectus.mcamobcompat.character;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Ephemeral server-side provenance tracker recording the real {@link MobSpawnType} observed at
 * {@code FinalizeSpawn} for newly spawned mobs without mutating every world entity's NBT.
 *
 * <p>Used by trait-generation diagnostics (T1) and summoned zombie villager handling (Z1). Missing
 * provenance is treated as {@code null} (unknown).
 */
public final class SpawnProvenance {

    private static final int MAX_ENTRIES = 8192;
    private static final Map<Entity, MobSpawnType> REASONS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private SpawnProvenance() {
    }

    /** Records {@code spawnType} for {@code entity} on the server thread. */
    public static void record(Entity entity, MobSpawnType spawnType) {
        if (entity == null || spawnType == null || entity.level().isClientSide) {
            return;
        }
        synchronized (REASONS) {
            if (REASONS.size() >= MAX_ENTRIES) {
                REASONS.clear();
            }
            REASONS.put(entity, spawnType);
        }
    }

    /** Returns the captured {@link MobSpawnType} for {@code entity}, or {@code null} if unknown. */
    public static MobSpawnType of(Entity entity) {
        return entity == null ? null : REASONS.get(entity);
    }

    /** Human-readable spawn reason name, or {@code "unknown"} when unavailable. */
    public static String describe(Entity entity) {
        MobSpawnType type = of(entity);
        return type == null ? "unknown" : type.name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Clears all cached provenance on server shutdown. */
    public static void clear() {
        REASONS.clear();
    }
}
