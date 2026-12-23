package dev.otectus.mcamobcompat.destiny;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * World-scoped {@link SavedData} storing settlement start records and durable consumed markers
 * (NeoForge 1.21.1). Kept under {@code mcamobcompat_settlement_starts}, separate from character records.
 */
public final class SettlementStartData extends SavedData {

    public static final String STORAGE_KEY = "mcamobcompat_settlement_starts";
    public static final int SCHEMA_VERSION = 1;

    private static final Factory<SettlementStartData> FACTORY =
            new Factory<>(SettlementStartData::new, SettlementStartData::load);

    private final Map<UUID, SettlementStartRecord> records = new LinkedHashMap<>();
    private boolean readOnlyNewerSchema;

    public SettlementStartData() {
    }

    public static SettlementStartData get(MinecraftServer server) {
        if (server == null || server.overworld() == null) {
            return new SettlementStartData();
        }
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, STORAGE_KEY);
    }

    public static SettlementStartData load(CompoundTag tag, HolderLookup.Provider registries) {
        return loadFromTag(tag);
    }

    public static SettlementStartData loadFromTag(CompoundTag tag) {
        SettlementStartData data = new SettlementStartData();
        int version = tag.getInt("Version");
        if (version > SCHEMA_VERSION) {
            data.readOnlyNewerSchema = true;
            return data;
        }
        ListTag list = tag.getList("Records", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            SettlementStartRecord record = SettlementStartRecord.fromNbt(list.getCompound(i));
            if (record != null) {
                data.records.put(record.playerUuid(), record);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return saveToTag(tag);
    }

    public CompoundTag saveToTag(CompoundTag tag) {
        tag.putInt("Version", SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (SettlementStartRecord record : records.values()) {
            list.add(record.toNbt());
        }
        tag.put("Records", list);
        return tag;
    }

    public Optional<SettlementStartRecord> find(UUID playerUuid) {
        return playerUuid == null ? Optional.empty() : Optional.ofNullable(records.get(playerUuid));
    }

    public boolean isConsumed(UUID playerUuid) {
        SettlementStartRecord rec = records.get(playerUuid);
        return rec != null && rec.consumed();
    }

    public void put(SettlementStartRecord record) {
        if (record == null || readOnlyNewerSchema) {
            return;
        }
        records.put(record.playerUuid(), record);
        setDirty();
    }

    public void remove(UUID playerUuid) {
        if (playerUuid == null || readOnlyNewerSchema) {
            return;
        }
        if (records.remove(playerUuid) != null) {
            setDirty();
        }
    }

    public Map<UUID, SettlementStartRecord> all() {
        return Collections.unmodifiableMap(records);
    }

    public boolean isReadOnlyNewerSchema() {
        return readOnlyNewerSchema;
    }
}
