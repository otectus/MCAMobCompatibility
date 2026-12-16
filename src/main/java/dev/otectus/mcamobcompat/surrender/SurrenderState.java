package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import java.util.UUID;

/**
 * Persistent server-side surrender state stored on an actor under {@link #KEY_ROOT}.
 *
 * <p>Survives chunk reloads, dimension transfers and world restarts without separate world-level
 * tables, and gracefully treats pre-0.4.0 entities without the tag as normal fighting actors.
 */
public final class SurrenderState {

    public static final String KEY_ROOT = McaMobCompat.MOD_ID + ":surrender";

    private static final String KEY_STATE = "State";
    private static final String KEY_SEQ = "Seq";
    private static final String KEY_SPAWN_ROLLED = "SpawnRolled";
    private static final String KEY_DISARMED = "Disarmed";
    private static final String KEY_LEFT_RAID = "LeftRaid";
    private static final String KEY_RETALIATE_TICKS = "RetaliateTicks";
    private static final String KEY_AGGRESSOR = "Aggressor";
    private static final String KEY_HAD_WEAPON = "HadWeapon";
    private static final String KEY_WEAPON_LOST_TICKS = "WeaponLostTicks";
    private static final String KEY_HAS_PICKUP_SNAPSHOT = "HasPickupSnapshot";
    private static final String KEY_SAVED_PICKUP_LOOT = "SavedPickupLoot";
    private static final String KEY_EVER_SURRENDERED = "EverSurrendered";
    private static final String KEY_CAUSE = "Cause";
    private static final String KEY_INITIAL_CAUSE = "InitialCause";
    private static final String KEY_TRIGGER_PLAYER = "TriggerPlayer";
    private static final String KEY_BETRAYAL_COUNT = "BetrayalCount";
    private static final String KEY_LAST_BETRAYER = "LastBetrayer";
    private static final String KEY_SURRENDERED_AT = "SurrenderedAt";

    private SurrenderState() {
    }

    private static CompoundTag readOnly(Entity entity) {
        if (!(entity instanceof Mob mob) || mob.level().isClientSide) {
            return null;
        }
        CompoundTag persistent = mob.getPersistentData();
        return persistent.contains(KEY_ROOT, Tag.TAG_COMPOUND) ? persistent.getCompound(KEY_ROOT) : null;
    }

    private static CompoundTag getOrCreate(Mob mob) {
        CompoundTag persistent = mob.getPersistentData();
        if (!persistent.contains(KEY_ROOT, Tag.TAG_COMPOUND)) {
            persistent.put(KEY_ROOT, new CompoundTag());
        }
        return persistent.getCompound(KEY_ROOT);
    }

    /** Whether {@code mob} carries any persisted surrender compound tag. */
    public static boolean hasRecord(Entity entity) {
        return readOnly(entity) != null;
    }

    /** Current server-side surrender stage ({@link SurrenderStage#NONE} when absent). */
    public static SurrenderStage stage(Entity entity) {
        CompoundTag tag = readOnly(entity);
        return tag == null ? SurrenderStage.NONE : SurrenderStage.byCode(tag.getByte(KEY_STATE));
    }

    /** True only while calmly surrendered and non-hostile. */
    public static boolean isCalm(Entity entity) {
        return stage(entity) == SurrenderStage.SURRENDERED;
    }

    /** True once this actor has entered calm surrender at least once (preserved across retaliation). */
    public static boolean hasEverSurrendered(Entity entity) {
        CompoundTag tag = readOnly(entity);
        return tag != null && tag.getBoolean(KEY_EVER_SURRENDERED);
    }

    /** True while temporarily breaking truce to retaliate against a living aggressor. */
    public static boolean isRetaliating(Entity entity) {
        return stage(entity) == SurrenderStage.RETALIATING;
    }

    /** True in either {@link SurrenderStage#SURRENDERED} or {@link SurrenderStage#RETALIATING}. */
    public static boolean isActive(Entity entity) {
        return stage(entity) != SurrenderStage.NONE;
    }

    /** Monotonically increasing per-actor state revision sent in {@code ProxyPairs.Pair}. */
    public static int sequence(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag == null ? 0 : Math.max(0, tag.getInt(KEY_SEQ));
    }

    public static boolean isSpawnRolled(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag != null && tag.getBoolean(KEY_SPAWN_ROLLED);
    }

    public static void markSpawnRolled(Mob mob) {
        getOrCreate(mob).putBoolean(KEY_SPAWN_ROLLED, true);
    }

    public static boolean isDisarmed(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag != null && tag.getBoolean(KEY_DISARMED);
    }

    public static void setDisarmed(Mob mob, boolean disarmed) {
        getOrCreate(mob).putBoolean(KEY_DISARMED, disarmed);
    }

    public static boolean hasLeftRaid(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag != null && tag.getBoolean(KEY_LEFT_RAID);
    }

    public static void markLeftRaid(Mob mob) {
        getOrCreate(mob).putBoolean(KEY_LEFT_RAID, true);
    }

    public static boolean hadUsableWeapon(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag != null && tag.getBoolean(KEY_HAD_WEAPON);
    }

    public static void markHadUsableWeapon(Mob mob) {
        CompoundTag tag = getOrCreate(mob);
        if (!tag.getBoolean(KEY_HAD_WEAPON)) {
            tag.putBoolean(KEY_HAD_WEAPON, true);
        }
    }

    public static int weaponLostTicks(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag == null ? 0 : Math.max(0, tag.getInt(KEY_WEAPON_LOST_TICKS));
    }

    public static int incrementWeaponLostTicks(Mob mob) {
        CompoundTag tag = getOrCreate(mob);
        int next = Math.max(0, tag.getInt(KEY_WEAPON_LOST_TICKS)) + 1;
        tag.putInt(KEY_WEAPON_LOST_TICKS, next);
        return next;
    }

    public static void resetWeaponLostTicks(Mob mob) {
        CompoundTag tag = readOnly(mob);
        if (tag != null && tag.contains(KEY_WEAPON_LOST_TICKS)) {
            tag.putInt(KEY_WEAPON_LOST_TICKS, 0);
        }
    }

    public static int retaliateTicks(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag == null ? 0 : Math.max(0, tag.getInt(KEY_RETALIATE_TICKS));
    }

    public static void setRetaliateTicks(Mob mob, int ticks) {
        getOrCreate(mob).putInt(KEY_RETALIATE_TICKS, Math.max(0, ticks));
    }

    public static UUID aggressor(Mob mob) {
        CompoundTag tag = readOnly(mob);
        return tag != null && tag.hasUUID(KEY_AGGRESSOR) ? tag.getUUID(KEY_AGGRESSOR) : null;
    }

    /** Most recent surrender trigger reason id, or {@code "unknown"} if absent. */
    public static String cause(Entity entity) {
        CompoundTag tag = readOnly(entity);
        if (tag == null) {
            return "unknown";
        }
        String raw = tag.getString(KEY_CAUSE);
        return raw == null || raw.isBlank() ? "unknown" : raw;
    }

    /** Original surrender trigger reason id (preserved across retaliation cooldowns). */
    public static String initialCause(Entity entity) {
        CompoundTag tag = readOnly(entity);
        if (tag == null) {
            return "unknown";
        }
        String raw = tag.getString(KEY_INITIAL_CAUSE);
        return raw == null || raw.isBlank() ? cause(entity) : raw;
    }

    /** Player UUID associated with entering surrender, or null. */
    public static UUID triggerPlayer(Entity entity) {
        CompoundTag tag = readOnly(entity);
        return tag != null && tag.hasUUID(KEY_TRIGGER_PLAYER) ? tag.getUUID(KEY_TRIGGER_PLAYER) : null;
    }

    /** Number of times this actor was struck while calmly surrendered. */
    public static int betrayalCount(Entity entity) {
        CompoundTag tag = readOnly(entity);
        return tag == null ? 0 : Math.max(0, tag.getInt(KEY_BETRAYAL_COUNT));
    }

    /** Last aggressor UUID that broke a calm surrender truce, or null. */
    public static UUID lastBetrayer(Entity entity) {
        CompoundTag tag = readOnly(entity);
        return tag != null && tag.hasUUID(KEY_LAST_BETRAYER) ? tag.getUUID(KEY_LAST_BETRAYER) : null;
    }

    /** World game time when this actor last entered calm surrender, or 0. */
    public static long surrenderedAt(Entity entity) {
        CompoundTag tag = readOnly(entity);
        return tag == null ? 0L : Math.max(0L, tag.getLong(KEY_SURRENDERED_AT));
    }

    /** Captures {@code mob.canPickUpLoot()} once before disabling pickup while disarmed. */
    public static void snapshotPickupLoot(Mob mob) {
        CompoundTag tag = getOrCreate(mob);
        if (!tag.getBoolean(KEY_HAS_PICKUP_SNAPSHOT)) {
            tag.putBoolean(KEY_HAS_PICKUP_SNAPSHOT, true);
            tag.putBoolean(KEY_SAVED_PICKUP_LOOT, mob.canPickUpLoot());
        }
    }

    /** Restores {@code canPickUpLoot()} if previously snapshotted and clears the snapshot. */
    public static void restorePickupLootIfSnapshotted(Mob mob) {
        CompoundTag tag = readOnly(mob);
        if (tag != null && tag.getBoolean(KEY_HAS_PICKUP_SNAPSHOT)) {
            mob.setCanPickUpLoot(tag.getBoolean(KEY_SAVED_PICKUP_LOOT));
            tag.remove(KEY_HAS_PICKUP_SNAPSHOT);
            tag.remove(KEY_SAVED_PICKUP_LOOT);
        }
    }

    /** Transitions {@code mob} to calm {@link SurrenderStage#SURRENDERED} and bumps sequence. */
    public static void enterSurrendered(Mob mob) {
        enterSurrendered(mob, "unknown", null);
    }

    /** Transitions {@code mob} to calm {@link SurrenderStage#SURRENDERED}, recording provenance. */
    public static void enterSurrendered(Mob mob, String causeReason, UUID triggerPlayerId) {
        CompoundTag tag = getOrCreate(mob);
        String cleanCause = causeReason == null || causeReason.isBlank() ? "unknown" : causeReason;
        tag.putBoolean(KEY_SPAWN_ROLLED, true);
        tag.putBoolean(KEY_EVER_SURRENDERED, true);
        tag.putByte(KEY_STATE, SurrenderStage.SURRENDERED.code());
        tag.putInt(KEY_SEQ, Math.max(0, tag.getInt(KEY_SEQ)) + 1);
        tag.putInt(KEY_RETALIATE_TICKS, 0);
        tag.remove(KEY_AGGRESSOR);
        tag.putInt(KEY_WEAPON_LOST_TICKS, 0);
        tag.putString(KEY_CAUSE, cleanCause);
        String existingInitial = tag.getString(KEY_INITIAL_CAUSE);
        if (existingInitial == null || existingInitial.isBlank() || "unknown".equals(existingInitial)) {
            tag.putString(KEY_INITIAL_CAUSE, cleanCause);
        }
        if (triggerPlayerId != null) {
            tag.putUUID(KEY_TRIGGER_PLAYER, triggerPlayerId);
        }
        tag.putLong(KEY_SURRENDERED_AT, mob.level().getGameTime());
    }

    /** Transitions/refreshes {@code mob} into {@link SurrenderStage#RETALIATING} against {@code aggressorId}. */
    public static void enterRetaliating(Mob mob, UUID aggressorId, int durationTicks) {
        enterRetaliating(mob, aggressorId, durationTicks, isCalm(mob));
    }

    /** Transitions/refreshes {@code mob} into {@link SurrenderStage#RETALIATING}, counting truce betrayals. */
    public static void enterRetaliating(Mob mob, UUID aggressorId, int durationTicks, boolean wasCalm) {
        CompoundTag tag = getOrCreate(mob);
        tag.putBoolean(KEY_SPAWN_ROLLED, true);
        tag.putByte(KEY_STATE, SurrenderStage.RETALIATING.code());
        tag.putInt(KEY_SEQ, Math.max(0, tag.getInt(KEY_SEQ)) + 1);
        tag.putInt(KEY_RETALIATE_TICKS, Math.max(0, durationTicks));
        if (aggressorId != null) {
            tag.putUUID(KEY_AGGRESSOR, aggressorId);
        }
        if (wasCalm) {
            tag.putInt(KEY_BETRAYAL_COUNT, Math.max(0, tag.getInt(KEY_BETRAYAL_COUNT)) + 1);
            if (aggressorId != null) {
                tag.putUUID(KEY_LAST_BETRAYER, aggressorId);
            }
        }
        tag.putInt(KEY_WEAPON_LOST_TICKS, 0);
    }

    /** Removes all surrender state owned by this feature (e.g. redemption or feature disable). */
    public static void clearAll(Mob mob) {
        if (mob != null && mob.getPersistentData().contains(KEY_ROOT)) {
            mob.getPersistentData().remove(KEY_ROOT);
        }
    }
}
