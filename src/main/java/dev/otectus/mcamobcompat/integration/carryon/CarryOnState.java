package dev.otectus.mcamobcompat.integration.carryon;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

/**
 * What Carry On is doing with one player, read from the player's own synced entity data: whether the carry key
 * is held, whether something is carried and what.
 *
 * <p>Carry On keeps a player's carry state as one {@code CompoundTag} in the player's synced entity data, written
 * by its {@code CarryOnData#getNbt}: {@code type} (its {@code CarryType} name: {@code INVALID} when nothing is
 * carried, {@code BLOCK}, {@code ENTITY} or {@code PLAYER}), {@code keyPressed}, {@code tick}, and the carried
 * entity's own save data under {@code entity}. The value is synced to every client and set locally by Carry
 * On's client tick as the key goes down, so both sides read the same state the same way, and no Carry On class
 * is named. The tag is recognised by its keys, never by position; a Carry On whose format no longer matches is
 * read as "not carrying and no key held", which makes every character simply not carriable.
 *
 * <p>The key names are pinned against the audited Carry On jar by {@code CarryOnProbeTest}.
 *
 * <p>On NeoForge, Carry On 2.2 keeps the same state as a data attachment, {@code carryon:carry_on_data}, which it
 * sets on the client as the key goes down and syncs to every client. It is found by that registry id and read
 * through its own {@code getNbt}, by name. Its tag carries only what was set, so a key never pressed and nothing
 * carried leave out {@code keyPressed} and {@code type}: a tag from the attachment is Carry On's by where it came
 * from, and an absent key reads as nothing held and nothing carried.
 */
public final class CarryOnState {

    static final String TYPE = "type";
    static final String KEY_PRESSED = "keyPressed";
    static final String TICK = "tick";
    static final String ENTITY = "entity";

    /** Carry On's {@code CarryType} names. */
    static final String NOTHING = "INVALID";
    static final String CARRIES_ENTITY = "ENTITY";
    static final String CARRIES_PLAYER = "PLAYER";

    private CarryOnState() {
    }

    /** Carry On's data attachment on NeoForge. */
    private static final ResourceLocation ATTACHMENT = McaMobCompat.location("carryon", "carry_on_data");

    /** The attachment's {@code getNbt}, resolved on first use; retired (and the attachment ignored) if it fails. */
    private static volatile Method attachmentNbt;
    private static volatile boolean attachmentRetired;

    /** The player's Carry On state, or null when this player has none Carry On wrote. */
    public static CompoundTag tag(Player player) {
        if (player == null) {
            return null;
        }
        CompoundTag attached = attachmentTag(player);
        if (attached != null) {
            return attached;
        }
        List<SynchedEntityData.DataValue<?>> values = player.getEntityData().getNonDefaultValues();
        if (values == null) {
            return null;
        }
        for (SynchedEntityData.DataValue<?> value : values) {
            if (value.value() instanceof CompoundTag tag && isCarryTag(tag)) {
                return tag;
            }
        }
        return null;
    }

    /** Carry On's attachment on this player as its tag, or null: none, Carry On absent, or its format changed. */
    private static CompoundTag attachmentTag(Player player) {
        if (attachmentRetired) {
            return null;
        }
        AttachmentType<?> type = NeoForgeRegistries.ATTACHMENT_TYPES.get(ATTACHMENT);
        if (type == null) {
            return null;
        }
        Object data = player.getExistingDataOrNull(type);
        if (data == null) {
            return null;
        }
        try {
            Method method = attachmentNbt;
            if (method == null || method.getDeclaringClass() != data.getClass()) {
                method = data.getClass().getMethod("getNbt");
                attachmentNbt = method;
            }
            return method.invoke(data) instanceof CompoundTag tag ? tag : null;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            attachmentRetired = true;
            McaMobCompat.LOGGER.warn("Carry On's carry_on_data attachment could not be read; characters will not be "
                    + "carriable", failure);
            return null;
        }
    }

    /** Whether this tag is Carry On's carry state: it always writes its type, key and tick. */
    static boolean isCarryTag(CompoundTag tag) {
        return tag.contains(TYPE, Tag.TAG_STRING) && tag.contains(KEY_PRESSED) && tag.contains(TICK);
    }

    /** Whether the player holds Carry On's carry key, by Carry On's own reckoning. */
    public static boolean keyPressed(Player player) {
        CompoundTag tag = tag(player);
        return tag != null && tag.getBoolean(KEY_PRESSED);
    }

    /** Whether the player carries anything at all: a block, an entity or a player. */
    public static boolean carrying(Player player) {
        CompoundTag tag = tag(player);
        return tag != null && carrying(tag);
    }

    static boolean carrying(CompoundTag tag) {
        String type = tag.getString(TYPE);
        return !type.isEmpty() && !type.equals(NOTHING);
    }

    /**
     * Whether the player carries an entity or a player: what Carry On stacks onto the entity the player clicks
     * next, instead of picking that one up.
     */
    public static boolean carryingEntity(Player player) {
        CompoundTag tag = tag(player);
        if (tag == null) {
            return false;
        }
        String type = tag.getString(TYPE);
        return type.equals(CARRIES_ENTITY) || type.equals(CARRIES_PLAYER);
    }

    /** The UUID of the entity the player carries, or null. */
    public static UUID carriedEntity(Player player) {
        CompoundTag tag = tag(player);
        return tag == null ? null : carriedEntity(tag);
    }

    static UUID carriedEntity(CompoundTag tag) {
        if (!CARRIES_ENTITY.equals(tag.getString(TYPE)) || !tag.contains(ENTITY, Tag.TAG_COMPOUND)) {
            return null;
        }
        CompoundTag entity = tag.getCompound(ENTITY);
        return entity.hasUUID("UUID") ? entity.getUUID("UUID") : null;
    }

    /**
     * Whether this click is Carry On's pick-up gesture: the carry key held, both hands empty, nothing carried,
     * and a game mode that may pick things up. Carry On applies its own rules after this -- its lists, sizes,
     * hostile mobs, scripts -- so a gesture is an attempt, which Carry On may still decline.
     */
    public static boolean pickupGesture(Player player) {
        if (player == null || player.isSpectator() || !player.getAbilities().mayBuild
                || !player.getMainHandItem().isEmpty() || !player.getOffhandItem().isEmpty()) {
            return false;
        }
        CompoundTag tag = tag(player);
        return tag != null && tag.getBoolean(KEY_PRESSED) && !carrying(tag);
    }
}
