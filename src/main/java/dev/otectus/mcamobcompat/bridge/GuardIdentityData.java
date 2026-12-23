package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.GuardGender;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.OperationKind;
import dev.otectus.mcamobcompat.character.TransitionKind;
import dev.otectus.mcamobcompat.character.TransitionStage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Every bridged character's record, stored once for the whole world: the native actor, the real MCA
 * villager that carries the person, and the bookkeeping that keeps the two one character.
 *
 * <p>Kept in the <b>overworld's</b> {@code DimensionDataStorage} rather than per-level, because a
 * UUID is global and an actor can walk through a portal; a per-level store would give the same
 * character two records. Nothing here is synced -- this is server data. The storage key and the
 * class name are the 0.2 ones: this is the same store, extended, never a second one beside it.
 *
 * <p>Only NBT and plain Java types appear below, so the store can be unit-tested without
 * bootstrapping Minecraft. Everything that needs a live entity or a server lives in
 * {@link GuardIdentityStore} and the {@code character} package.
 *
 * <p>Records are keyed by the <b>current actor's UUID</b> (the "guard" of 0.2), and indexed by the
 * identity's UUID. The identity's UUID is the canonical character UUID once there is one; the actor's
 * changes when the source mod replaces it (a promotion), which {@link #rekeyActor} handles in one step.
 *
 * <p>Deceased entries are kept, not deleted: a sibling asking about the guard a player killed last
 * week should still get a name back. {@link #purgeDeceased} is the operator's broom.
 *
 * <p><b>Nothing is ever silently thrown away.</b> A record this version cannot read is kept
 * verbatim and written back unchanged; two records that claim the same actor, or the same identity,
 * are quarantined -- preserved, reported by {@code /mcamobcompat characters status}, and never
 * relinked or recreated automatically; and a file written by a newer version of this mod is loaded
 * read-only and never overwritten.
 */
public class GuardIdentityData extends SavedData {

    /** The data file name, under the world's {@code data/} folder. Unchanged since 0.1. */
    public static final String STORAGE_KEY = "mcamobcompat_guard_identities";

    /**
     * Bumped only when the on-disk shape changes; an absent version reads as 1.
     *
     * <p>Version 2 added the hidden MCA proxy villager: the proxy's UUID, whether the stored name
     * and personality have been seeded onto it, which players' stored hearts have been handed to
     * MCA's own memories, and hearts banked while the proxy was not loaded.
     *
     * <p>Version 3 separates the two heart ledgers. The version 2 writer added an offline change to
     * <em>both</em> {@code Hearts} and {@code PendingHearts}, and the reader summed them, so every
     * change made while the proxy was unloaded counted twice. Version 3 keeps {@code Hearts} as the
     * last balance read from MCA (or, before a player is migrated, the pre-proxy base) and
     * {@code PendingHearts} as the unapplied deltas only, stored as longs. Loading a version 2 file
     * subtracts each pending delta from the stored balance once, and keeps the untouched version 2
     * record under {@code LegacyV2} for audit and recovery.
     *
     * <p>Version 4 makes each record a character (0.3.0): which adapter and entity type the actor is,
     * how the character came about ({@link CharacterOrigin}), its lifecycle state, an association
     * generation bumped whenever the actor is replaced, an appearance revision, what an enlisted
     * person's civilian life looked like, and a journal of structural transitions. A record migrated
     * from versions 1 to 3 is a {@link CharacterOrigin#MIGRATED_GUARD_BRIDGE} with its existing proxy
     * UUID as the character's UUID; nothing about its hearts, names or proxy changes.
     *
     * <p>Version 5 (0.3.1) makes recovery real. An enlistment's person is held as a <em>pending</em>
     * identity until its commit -- outside the canonical index, so a transaction that never committed can
     * never authorise a person's hiding, relinking or clicks. Each transition records the state it began
     * from, the person it is about and the generation it began at. The store keeps durable recovery
     * operations ({@link OperationKind}): an interrupted enlistment resolved from the entities' own stamps,
     * a death to finish when its person loads, a transport, a quarantine and a repair, each with its
     * evidence. Loading version 4 is additive: an enlisted record whose only enlistment never committed is
     * demoted to a pending identity with an operation to resolve it, never promoted into a live pair.
     *
     * <p>Also version 5, additively (0.3.1, vanilla characters): a record can be {@link CharacterState#DEPARTED}
     * with the {@link DepartureCause} and time its actor left, and an {@code Archive} of the person's whole
     * MCA state when the person mattered to anybody; and {@link CharacterState#RELEASED} replaces the
     * {@code suspended} that 0.3.0 wrote for a civilian return, which loads as {@code released}. Absent fields
     * read as "never departed" and "no archive", so every version 4 record loads unchanged.
     */
    public static final int SCHEMA_VERSION = 5;

    /** Adapter id every pre-0.3 record belongs to: they were all Guard Villagers bridges. */
    public static final String LEGACY_ADAPTER = McaMobCompat.MOD_ID + ":guardvillagers";

    /** How many settled transitions a record keeps for diagnostics; open ones are never dropped. */
    static final int JOURNAL_LIMIT = 16;

    /** How many settled operations the store keeps for diagnostics; pending ones are never dropped. */
    static final int OPERATION_HISTORY_LIMIT = 64;

    private static final String KEY_VERSION = "Version";
    private static final String KEY_GUARDS = "Guards";
    private static final String KEY_UUID = "UUID";
    private static final String KEY_NAME = "Name";
    private static final String KEY_GENDER = "Gender";
    private static final String KEY_PERSONALITY = "Personality";
    private static final String KEY_CREATED = "Created";
    private static final String KEY_DECEASED = "Deceased";
    private static final String KEY_DECEASED_AT = "DeceasedAt";
    private static final String KEY_HEARTS = "Hearts";
    private static final String KEY_PLAYER = "Player";
    private static final String KEY_PROXY = "Proxy";
    private static final String KEY_SEEDED = "Seeded";
    private static final String KEY_HEARTS_MIGRATED = "HeartsMigrated";
    private static final String KEY_PENDING_HEARTS = "PendingHearts";
    private static final String KEY_LEGACY_V2 = "LegacyV2";
    private static final String KEY_ADAPTER = "Adapter";
    private static final String KEY_ACTOR_TYPE = "ActorType";
    private static final String KEY_ORIGIN = "Origin";
    private static final String KEY_STATE = "State";
    private static final String KEY_GENERATION = "Generation";
    private static final String KEY_APPEARANCE = "AppearanceRevision";
    private static final String KEY_CIVILIAN_PROFESSION = "CivilianProfession";
    private static final String KEY_CIVILIAN_STATE = "CivilianState";
    private static final String KEY_JOURNAL = "Journal";
    private static final String KEY_MIGRATED_FROM = "MigratedFrom";
    private static final String KEY_LAST_DIMENSION = "LastDimension";
    private static final String KEY_LAST_POS = "LastPos";
    private static final String KEY_LAST_TRANSITION = "LastTransition";
    private static final String KEY_PENDING_IDENTITY = "PendingIdentity";
    private static final String KEY_OPERATIONS = "Operations";
    private static final String KEY_DEPARTURE = "Departure";
    private static final String KEY_DEPARTED_AT = "DepartedAt";
    private static final String KEY_ARCHIVE = "Archive";

    /** The shape of an archived person, bumped if what an archive holds ever changes. */
    public static final int ARCHIVE_VERSION = 1;

    /** A whole file from a newer schema, preserved verbatim. Non-null means read-only. */
    private CompoundTag futureData;

    /** Records that could not be read, written back exactly as they were found. */
    private final ListTag rejectedRecords = new ListTag();

    /** Actors whose saved records conflict. Preserved, reported, never relinked. */
    private final Set<UUID> quarantinedGuards = new HashSet<>();

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    /**
     * Identity (proxy) UUID to actor UUID, for the hot path: {@code GuardProxy.isProxy} asks it for
     * every MCA villager that ticks, so a linear scan of the entries would cost villagers times
     * actors per tick. Maintained by {@link #linkProxy} and {@link #rekeyActor}, rebuilt on load.
     */
    private final Map<UUID, UUID> guardByProxy = new HashMap<>();

    /**
     * Pending identity UUID to actor UUID: a person an enlistment is taking, before its commit. Consulted
     * only to refuse a second claim on the same person; never by {@link #findByProxy}, so a pending person
     * is nobody's identity until the commit.
     */
    private final Map<UUID, UUID> pendingByIdentity = new HashMap<>();

    /** Durable recovery work, pending and recently settled, in creation order. */
    private final List<Operation> operations = new ArrayList<>();

    /** Reads the store back. A malformed record is preserved verbatim, never thrown over. */
    public static GuardIdentityData load(CompoundTag tag) {
        GuardIdentityData data = new GuardIdentityData();
        int version = tag.contains(KEY_VERSION) ? tag.getInt(KEY_VERSION) : 1;
        if (version < 1 || version > SCHEMA_VERSION) {
            data.futureData = tag.copy();
            McaMobCompat.LOGGER.error("Character identities use schema {}, which this version of {} does not "
                    + "understand; preserving the file read-only.", version, McaMobCompat.MOD_ID);
            return data;
        }

        ListTag guards = tag.getList(KEY_GUARDS, Tag.TAG_COMPOUND);
        Set<UUID> conflicts = new HashSet<>();
        for (int i = 0; i < guards.size(); i++) {
            CompoundTag raw = guards.getCompound(i);
            try {
                Entry entry = Entry.load(raw, version);
                if (entry == null) {
                    data.rejectedRecords.add(raw.copy());
                    continue;
                }
                if (data.entries.containsKey(entry.uuid())) {
                    data.rejectedRecords.add(raw.copy());
                    conflicts.add(entry.uuid());
                    continue;
                }
                if (version == 2) {
                    // The version 2 writer added every offline delta to both ledgers. Recover the base
                    // once, and keep the original record for anyone auditing an edited save.
                    entry.legacyV2 = raw.copy();
                    for (Map.Entry<UUID, Long> pending : entry.pendingHearts.entrySet()) {
                        entry.hearts.put(pending.getKey(),
                                bounded((long) entry.hearts(pending.getKey()) - pending.getValue()));
                    }
                }
                data.entries.put(entry.uuid(), entry);
            } catch (RuntimeException malformed) {
                data.rejectedRecords.add(raw.copy());
            }
        }

        if (version >= 5) {
            ListTag stored = tag.getList(KEY_OPERATIONS, Tag.TAG_COMPOUND);
            for (int i = 0; i < stored.size(); i++) {
                Operation operation = Operation.load(stored.getCompound(i));
                if (operation != null) {
                    data.operations.add(operation);
                }
            }
        }

        Map<UUID, UUID> conflictingIdentity = new HashMap<>();
        for (Entry entry : data.entries.values()) {
            if (entry.pendingIdentity != null) {
                data.pendingByIdentity.putIfAbsent(entry.pendingIdentity, entry.uuid());
            }
            if (entry.proxyUuid() == null) {
                continue;
            }
            UUID previous = data.guardByProxy.putIfAbsent(entry.proxyUuid(), entry.uuid());
            if (previous != null) {
                conflicts.add(previous);
                conflicts.add(entry.uuid());
                conflictingIdentity.put(previous, entry.proxyUuid());
                conflictingIdentity.put(entry.uuid(), entry.proxyUuid());
            }
            // An identity that is also some record's actor is the same entity claimed twice over.
            if (data.entries.containsKey(entry.proxyUuid())) {
                conflicts.add(entry.proxyUuid());
                conflicts.add(entry.uuid());
                conflictingIdentity.put(entry.uuid(), entry.proxyUuid());
            }
        }
        data.quarantinedGuards.addAll(conflicts);
        for (Operation operation : data.operations) {
            if (operation.kind() == OperationKind.QUARANTINE && !operation.settled()) {
                data.quarantinedGuards.add(operation.actor());
                if (operation.data().hasUUID("OtherActor")) {
                    data.quarantinedGuards.add(operation.data().getUUID("OtherActor"));
                }
            }
        }
        if (!data.quarantinedGuards.isEmpty()) {
            data.guardByProxy.values().removeIf(data.quarantinedGuards::contains);
            // A conflict found on this load is recorded as an operation, once, so it is reported with its
            // reason and survives a save even though the duplicate's raw record is all that names it.
            for (UUID actor : conflicts) {
                if (data.pendingOperation(OperationKind.QUARANTINE, actor) == null) {
                    CompoundTag evidence = new CompoundTag();
                    evidence.putString("Reason", "conflicting saved records");
                    data.operations.add(new Operation(UUID.randomUUID(), OperationKind.QUARANTINE, 0L, actor,
                            conflictingIdentity.get(actor), null, 0, "conflicting saved records", evidence));
                }
            }
            McaMobCompat.LOGGER.error("Conflicting saved actor or identity UUIDs; preserving {} record(s) "
                    + "without relinking or recreating them: {}", data.quarantinedGuards.size(),
                    data.quarantinedGuards);
        }

        if (version < 5) {
            data.demoteUncommittedEnlistments();
        }
        if (version < SCHEMA_VERSION) {
            data.setDirty();
        }
        return data;
    }

    /**
     * The version 4 migration's one judgement. Version 4 indexed an enlisted person as the record's
     * identity before the enlistment committed, and a start-up after an interrupted enlistment settled its
     * journal as rolled back while leaving that index in place. A record whose only enlistments never
     * committed is therefore contradictory evidence: its person is demoted to a pending identity, out of
     * the canonical index, and an operation resolves it from the entities' own stamps as they load. A
     * record with no enlistment in its journal (one rebuilt from both entities' stamps) is left alone.
     */
    private void demoteUncommittedEnlistments() {
        for (Entry entry : entries.values()) {
            if (entry.origin != CharacterOrigin.ENLISTED_PERSON || entry.proxyUuid == null) {
                continue;
            }
            boolean enlisted = false;
            boolean committed = false;
            UUID lastEnlist = null;
            for (Transition transition : entry.journal) {
                if (transition.kind == TransitionKind.ENLIST) {
                    enlisted = true;
                    lastEnlist = transition.id;
                    committed |= transition.stage.isCommitted();
                }
            }
            if (!enlisted || committed) {
                continue;
            }
            UUID identity = entry.proxyUuid;
            guardByProxy.remove(identity, entry.uuid);
            entry.proxyUuid = null;
            entry.pendingIdentity = identity;
            pendingByIdentity.putIfAbsent(identity, entry.uuid);
            if (!entry.deceased) {
                entry.state = CharacterState.AWAITING_ACTOR;
            }
            if (pendingOperation(OperationKind.RESOLVE_ENLIST, entry.uuid) == null) {
                CompoundTag evidence = new CompoundTag();
                evidence.putString("Decision", "wait");
                evidence.putString("Source", "schema 4 record whose enlistment never committed");
                operations.add(new Operation(UUID.randomUUID(), OperationKind.RESOLVE_ENLIST, 0L, entry.uuid,
                        identity, lastEnlist, entry.generation, "migrated from schema 4", evidence));
            }
            McaMobCompat.LOGGER.warn("Character record {} named person {} for an enlistment that never committed; "
                    + "it is held as pending and will be resolved from the entities' own stamps.", entry.uuid, identity);
        }
    }

    private void requireWritable() {
        if (futureData != null) {
            throw new IllegalStateException("Character identities use an unsupported schema; refusing to "
                    + "overwrite them");
        }
    }

    /** True when the file came from a newer schema and is being preserved untouched. */
    public boolean isReadOnly() {
        return futureData != null;
    }

    /** True when this actor's saved record conflicts with another and is preserved as-is. */
    public boolean isQuarantined(UUID guard) {
        return guard != null && quarantinedGuards.contains(guard);
    }

    public int quarantinedCount() {
        return quarantinedGuards.size();
    }

    /** The quarantined actor UUIDs, for the repair report. */
    public Set<UUID> quarantined() {
        return Collections.unmodifiableSet(new HashSet<>(quarantinedGuards));
    }

    /** Records preserved verbatim because they could not be read. */
    public int rejectedCount() {
        return rejectedRecords.size();
    }

    /** Saturating long-to-int, so heart arithmetic can never wrap round. */
    public static int bounded(long value) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }

    /** The entry for this actor, or null. Never creates; never returns a quarantined entry. */
    public Entry find(UUID uuid) {
        return uuid == null || isQuarantined(uuid) ? null : entries.get(uuid);
    }

    /** The entry whose character UUID (identity UUID, or actor UUID before there is one) this is. */
    public Entry findByCharacter(UUID character) {
        Entry byIdentity = findByProxy(character);
        return byIdentity != null ? byIdentity : find(character);
    }

    /** Creates and stores an entry for an actor adopted in place, replacing any existing one. */
    public Entry create(UUID uuid, String name, GuardGender gender, String personality, long created) {
        requireWritable();
        if (isQuarantined(uuid)) {
            throw new IllegalStateException("Character record " + uuid + " is quarantined");
        }
        Entry previous = entries.get(uuid);
        if (previous != null && previous.proxyUuid() != null) {
            guardByProxy.remove(previous.proxyUuid());
        }
        Entry entry = new Entry(uuid, name, gender, personality, created);
        entry.origin = CharacterOrigin.ADOPTED_ACTOR;
        entry.state = CharacterState.AWAITING_IDENTITY;
        entries.put(uuid, entry);
        setDirty();
        return entry;
    }

    /**
     * Creates the record of an existing MCA villager taking a native role. The identity is that
     * villager, already alive with its own name and personality, so the record is born seeded: the
     * stored roll must never be pushed onto a real person.
     *
     * <p>The person is held as the record's <em>pending</em> identity until the enlistment's
     * {@link TransitionStage#ASSOCIATION_COMMITTED} stage promotes it: an enlistment that never commits
     * can never make anybody's person look hidden, linked or routed.
     *
     * @throws IllegalStateException if either UUID already belongs to another record
     */
    public Entry createEnlisted(UUID actor, UUID identity, String name, GuardGender gender, String personality,
                                long created, String adapter, String actorType, String civilianProfession,
                                CompoundTag civilianState) {
        requireWritable();
        if (actor == null || identity == null || actor.equals(identity)) {
            throw new IllegalArgumentException("An enlisted character needs two distinct UUIDs");
        }
        if (entries.containsKey(actor) || isQuarantined(actor)) {
            throw new IllegalStateException("Actor " + actor + " already has a record");
        }
        if (guardByProxy.containsKey(identity) || pendingByIdentity.containsKey(identity)
                || entries.containsKey(identity)) {
            throw new IllegalStateException("Identity " + identity + " already belongs to a record");
        }
        Entry entry = new Entry(actor, name, gender, personality, created);
        entry.origin = CharacterOrigin.ENLISTED_PERSON;
        entry.state = CharacterState.TRANSITIONING;
        entry.adapter = adapter == null ? "" : adapter;
        entry.actorType = actorType == null ? "" : actorType;
        entry.civilianProfession = civilianProfession == null ? "" : civilianProfession;
        entry.civilianState = civilianState == null ? new CompoundTag() : civilianState.copy();
        entry.seeded = true;
        entry.pendingIdentity = identity;
        entries.put(actor, entry);
        pendingByIdentity.put(identity, actor);
        setDirty();
        return entry;
    }

    /**
     * Promotes the record's pending identity to its committed identity, indexed as the character's
     * canonical UUID. Called by the commit stage of an enlistment, and by recovery that has proven a
     * commit from both entities' stamps.
     *
     * @return false when there was nothing pending
     * @throws IllegalStateException if another record already owns that identity
     */
    public boolean commitPendingIdentity(Entry entry) {
        requireWritable();
        UUID identity = entry == null ? null : entry.pendingIdentity;
        if (identity == null) {
            return false;
        }
        UUID owner = guardByProxy.get(identity);
        if (owner != null && !owner.equals(entry.uuid())) {
            throw new IllegalStateException("Identity " + identity + " already belongs to actor " + owner);
        }
        if (entry.proxyUuid != null && !entry.proxyUuid.equals(identity)) {
            guardByProxy.remove(entry.proxyUuid, entry.uuid());
        }
        entry.proxyUuid = identity;
        entry.pendingIdentity = null;
        pendingByIdentity.remove(identity, entry.uuid());
        guardByProxy.put(identity, entry.uuid());
        setDirty();
        return true;
    }

    /** Drops a record's pending identity without committing it: the enlistment rolled back. */
    public void dropPendingIdentity(Entry entry) {
        requireWritable();
        if (entry != null && entry.pendingIdentity != null) {
            pendingByIdentity.remove(entry.pendingIdentity, entry.uuid());
            entry.pendingIdentity = null;
            setDirty();
        }
    }

    /** The record holding this person as a pending (uncommitted) identity, or null. */
    public Entry findByPendingIdentity(UUID identity) {
        UUID actor = identity == null ? null : pendingByIdentity.get(identity);
        return actor == null ? null : entries.get(actor);
    }

    /** Forgets a record outright. Only for a transition rolled back before anything was committed. */
    public void remove(Entry entry) {
        requireWritable();
        if (entry == null || entries.get(entry.uuid()) != entry) {
            return;
        }
        entries.remove(entry.uuid());
        if (entry.proxyUuid() != null) {
            guardByProxy.remove(entry.proxyUuid(), entry.uuid());
        }
        if (entry.pendingIdentity != null) {
            pendingByIdentity.remove(entry.pendingIdentity, entry.uuid());
        }
        setDirty();
    }

    /** Marks an actor dead at this game time. No-op for an actor with no entry. */
    public void markDeceased(UUID uuid, long gameTime) {
        if (isReadOnly()) {
            return;
        }
        Entry entry = find(uuid);
        if (entry == null || entry.deceased()) {
            return;
        }
        entry.deceased = true;
        entry.deceasedAt = gameTime;
        entry.state = CharacterState.DECEASED;
        setDirty();
    }

    /**
     * Records that the actor left the world for good without dying, and why. The association is the
     * caller's to end; a dead record stays dead, and a record already departed keeps its first cause.
     */
    public void markDeparted(Entry entry, DepartureCause cause, long gameTime) {
        requireWritable();
        if (entry == null || entry.deceased || entry.state == CharacterState.DEPARTED || cause == null) {
            return;
        }
        entry.departure = cause;
        entry.departedAt = gameTime;
        entry.state = CharacterState.DEPARTED;
        setDirty();
    }

    /**
     * Rehabilitates a record previously marked {@link CharacterState#DEPARTED} with
     * {@link DepartureCause#UNEXPLAINED} when its real actor proves itself alive in the world.
     * Never revives deceased records or proven actor-side departures ({@code DESPAWN},
     * {@code PEACEFUL}, {@code DEPARTURE}), and preserves any stored archive intact.
     */
    public boolean rehabilitateUnexplainedDeparture(Entry entry) {
        requireWritable();
        if (entry == null || entry.deceased || entry.state != CharacterState.DEPARTED
                || entry.departure != DepartureCause.UNEXPLAINED) {
            return false;
        }
        entry.departure = null;
        entry.departedAt = 0L;
        entry.state = entry.proxyUuid != null ? CharacterState.ACTIVE : CharacterState.AWAITING_IDENTITY;
        setDirty();
        return true;
    }

    /**
     * Keeps a departed person's whole MCA state: the entity data MCA itself saves, with what it is and why
     * it was kept. Written once; a second archive for the same record is refused.
     *
     * @return whether the archive was stored now
     */
    public boolean storeArchive(Entry entry, CompoundTag archive) {
        requireWritable();
        if (entry == null || archive == null || entry.archive != null) {
            return false;
        }
        entry.archive = archive.copy();
        setDirty();
        return true;
    }

    /**
     * Forgets a terminal record of a person nobody ever met: no hearts, memories, family or possessions, and
     * nothing pending. Such a raider or passer-by can be named by nothing, so keeping it would
     * only grow the store with every raid; a person who mattered to anybody is never forgotten this way.
     */
    public boolean forgetDisposable(Entry entry) {
        requireWritable();
        if (entry == null || entries.get(entry.uuid()) != entry || isQuarantined(entry.uuid())
                || !entry.state.isTerminal() || entry.openTransition() != null
                || pendingOperationFor(entry.uuid()) != null || entry.archive != null
                || entry.hearts.values().stream().anyMatch(hearts -> hearts != 0) || !entry.pendingHearts.isEmpty()) {
            return false;
        }
        remove(entry);
        return true;
    }

    /**
     * Removes deceased entries that died at least {@code maxAgeTicks} ago, and returns how many
     * went. Living characters are never touched, whatever their age, and neither are quarantined ones.
     */
    public int purgeDeceased(long now, long maxAgeTicks) {
        return purgeDeceased(now, maxAgeTicks, entry -> true);
    }

    /**
     * Removes deceased entries matching {@code filter} that died at least {@code maxAgeTicks} ago, and
     * returns how many went. Living, quarantined, or pending-operation records are never touched.
     */
    public int purgeDeceased(long now, long maxAgeTicks, java.util.function.Predicate<Entry> filter) {
        requireWritable();
        int removed = 0;
        Iterator<Entry> iterator = entries.values().iterator();
        while (iterator.hasNext()) {
            Entry entry = iterator.next();
            if ((filter == null || filter.test(entry)) && !isQuarantined(entry.uuid())
                    && entry.deceased() && now - entry.deceasedAt() >= maxAgeTicks
                    && pendingOperationFor(entry.uuid()) == null) {
                if (entry.proxyUuid() != null) {
                    guardByProxy.remove(entry.proxyUuid());
                }
                if (entry.pendingIdentity != null) {
                    pendingByIdentity.remove(entry.pendingIdentity);
                }
                iterator.remove();
                removed++;
            }
        }
        if (removed > 0) {
            setDirty();
        }
        return removed;
    }

    /** How many characters are known, alive and dead. */
    public int size() {
        return entries.size();
    }

    /** How many of them are dead. */
    public int deceasedCount() {
        int count = 0;
        for (Entry entry : entries.values()) {
            if (entry.deceased()) {
                count++;
            }
        }
        return count;
    }

    /** Every entry, in insertion order, quarantined ones included (they report as such). */
    public Collection<Entry> entries() {
        return List.copyOf(entries.values());
    }

    /** Every entry with a transition that has not settled, for recovery and the transitions report. */
    public List<Entry> withOpenTransitions() {
        List<Entry> open = new ArrayList<>();
        for (Entry entry : entries.values()) {
            if (entry.openTransition() != null) {
                open.add(entry);
            }
        }
        return open;
    }

    /** Applies a heart change to the stored balance and marks the store dirty. Returns the new total. */
    int addHearts(Entry entry, UUID player, int delta) {
        requireWritable();
        int updated = entry.addHearts(player, delta);
        setDirty();
        return updated;
    }

    /** Adopts a new display name for a character and marks the store dirty. */
    void rename(Entry entry, String newName) {
        requireWritable();
        if (!Objects.equals(entry.name(), newName)) {
            entry.rename(newName);
            setDirty();
        }
    }

    /**
     * Points an entry at its identity villager, or at nothing when {@code proxy} is null.
     *
     * @throws IllegalStateException if another record already owns this identity: the link is
     *                               one-to-one, and a second owner would hand one MCA villager to
     *                               two actors
     */
    void linkProxy(Entry entry, UUID proxy) {
        requireWritable();
        UUID owner = proxy == null ? null : guardByProxy.get(proxy);
        if (owner != null && !owner.equals(entry.uuid())) {
            throw new IllegalStateException("Identity " + proxy + " already belongs to actor " + owner);
        }
        if (entry.proxyUuid != null) {
            guardByProxy.remove(entry.proxyUuid);
        }
        entry.proxyUuid = proxy;
        if (proxy != null) {
            guardByProxy.put(proxy, entry.uuid());
            if (entry.state == CharacterState.AWAITING_IDENTITY) {
                entry.state = CharacterState.ACTIVE;
            }
        } else if (!entry.deceased && entry.state == CharacterState.ACTIVE) {
            entry.state = CharacterState.AWAITING_IDENTITY;
        }
        setDirty();
    }

    /**
     * Links an identity only if the record has no committed identity yet, or already has exactly this
     * one: the commit gate of a new proxy. A link another transaction made while the proxy was being added
     * to the world -- a listener of its join -- is never overwritten.
     *
     * @return whether the record now names exactly this identity
     */
    boolean linkProxyIfAbsent(Entry entry, UUID proxy) {
        requireWritable();
        if (entry == null || proxy == null || isQuarantined(entry.uuid())) {
            return false;
        }
        if (entry.proxyUuid != null) {
            return entry.proxyUuid.equals(proxy);
        }
        UUID owner = guardByProxy.get(proxy);
        if ((owner != null && !owner.equals(entry.uuid())) || pendingByIdentity.containsKey(proxy)) {
            return false;
        }
        linkProxy(entry, proxy);
        return true;
    }

    // ----------------------------------------------------------------------------------- quarantine

    /**
     * Quarantines a conflict found at runtime: two actors claiming one person, or two records claiming one
     * actor. Both actors are taken out of every lookup, the disputed identity leaves the canonical index,
     * and the conflict is recorded as an operation with its evidence, so it survives a restart and is
     * reported by {@code characters status}. Nothing is unlinked on the entities: the evidence stays.
     *
     * @return whether this was new
     */
    public boolean quarantine(UUID actor, UUID otherActor, UUID identity, int generation, int otherGeneration,
                              UUID tx, String reason, long time) {
        if (isReadOnly() || actor == null) {
            return false;
        }
        boolean added = quarantinedGuards.add(actor);
        if (otherActor != null) {
            added |= quarantinedGuards.add(otherActor);
        }
        guardByProxy.values().removeIf(quarantinedGuards::contains);
        if (pendingOperation(OperationKind.QUARANTINE, actor) == null) {
            CompoundTag evidence = new CompoundTag();
            if (otherActor != null) {
                evidence.putUUID("OtherActor", otherActor);
            }
            evidence.putInt("OtherGeneration", otherGeneration);
            evidence.putString("Reason", reason == null ? "" : reason);
            addOperation(OperationKind.QUARANTINE, actor, identity, tx, generation, time, reason, evidence);
            added = true;
        }
        if (added) {
            setDirty();
        }
        return added;
    }

    /**
     * An operator's decision on a quarantine: this actor is released, its quarantine operations settle,
     * and its record's identity returns to the canonical index if nobody else claims it. The other side of
     * the conflict stays quarantined until it is released too.
     */
    public boolean releaseQuarantine(UUID actor, long time, String note) {
        requireWritable();
        if (actor == null || !quarantinedGuards.remove(actor)) {
            return false;
        }
        for (Operation operation : List.copyOf(operations)) {
            if (operation.kind() == OperationKind.QUARANTINE && !operation.settled()
                    && (actor.equals(operation.actor()) || (operation.data().hasUUID("OtherActor")
                    && actor.equals(operation.data().getUUID("OtherActor"))))) {
                settleOperation(operation, note == null ? "released by an operator" : note, time);
            }
        }
        Entry entry = entries.get(actor);
        if (entry != null && entry.proxyUuid != null) {
            guardByProxy.putIfAbsent(entry.proxyUuid, actor);
        }
        setDirty();
        return true;
    }

    // ----------------------------------------------------------------------------------- operations

    /** Records a new durable operation and returns it. */
    public Operation addOperation(OperationKind kind, UUID actor, UUID identity, UUID tx, int generation, long time,
                                  String note, CompoundTag data) {
        requireWritable();
        Operation operation = new Operation(UUID.randomUUID(), kind, time, actor, identity, tx, generation,
                note, data == null ? new CompoundTag() : data.copy());
        operations.add(operation);
        setDirty();
        return operation;
    }

    /** Replaces an operation's evidence and note, keeping it pending. */
    public void updateOperation(Operation operation, CompoundTag data, String note, long time) {
        requireWritable();
        if (operation == null || operation.settled) {
            return;
        }
        if (data != null) {
            operation.data = data.copy();
        }
        if (note != null && !note.isBlank()) {
            operation.note = note;
        }
        operation.updated = time;
        setDirty();
    }

    /** Settles an operation: its work is done, or an operator closed it. Kept for diagnostics. */
    public void settleOperation(Operation operation, String note, long time) {
        requireWritable();
        if (operation == null || operation.settled) {
            return;
        }
        operation.settled = true;
        operation.updated = time;
        if (note != null && !note.isBlank()) {
            operation.note = note;
        }
        int settled = 0;
        for (Operation each : operations) {
            if (each.settled) {
                settled++;
            }
        }
        for (Iterator<Operation> it = operations.iterator(); it.hasNext() && settled > OPERATION_HISTORY_LIMIT; ) {
            if (it.next().settled) {
                it.remove();
                settled--;
            }
        }
        setDirty();
    }

    /** Every operation, pending and settled, oldest first. */
    public List<Operation> operations() {
        return List.copyOf(operations);
    }

    /** Every pending operation, oldest first. */
    public List<Operation> pendingOperations() {
        List<Operation> pending = new ArrayList<>();
        for (Operation operation : operations) {
            if (!operation.settled) {
                pending.add(operation);
            }
        }
        return pending;
    }

    /** The pending operation of this kind naming this actor or identity, or null. */
    public Operation pendingOperation(OperationKind kind, UUID subject) {
        if (subject == null) {
            return null;
        }
        for (Operation operation : operations) {
            if (!operation.settled && operation.kind == kind
                    && (subject.equals(operation.actor) || subject.equals(operation.identity))) {
                return operation;
            }
        }
        return null;
    }

    /** Any pending operation naming this actor or identity, or null. */
    public Operation pendingOperationFor(UUID subject) {
        if (subject == null) {
            return null;
        }
        for (Operation operation : operations) {
            if (!operation.settled && (subject.equals(operation.actor) || subject.equals(operation.identity))) {
                return operation;
            }
        }
        return null;
    }

    /**
     * Whether this actor or person must not be paired, adopted or given a new identity right now: it is
     * quarantined, or an operation still has to decide what it is.
     */
    public boolean blocksPairing(UUID subject) {
        if (subject == null) {
            return false;
        }
        if (isQuarantined(subject)) {
            return true;
        }
        Operation resolve = pendingOperation(OperationKind.RESOLVE_ENLIST, subject);
        return resolve != null && !"roll_forward".equals(resolve.data.getString("Decision"));
    }

    /**
     * Moves a record to a new actor: the source mod replaced the entity (a promotion), the character
     * did not change. One step, so no lookup ever sees the record under both keys or under neither.
     * Bumps the association generation, which is what tells clients and stale entities apart.
     *
     * @throws IllegalStateException if the new actor already has a record of its own
     */
    public void rekeyActor(Entry entry, UUID newActor) {
        requireWritable();
        if (entry == null || newActor == null || newActor.equals(entry.uuid())) {
            return;
        }
        if (entries.containsKey(newActor) || isQuarantined(newActor) || isQuarantined(entry.uuid())) {
            throw new IllegalStateException("Actor " + newActor + " already has a record");
        }
        entries.remove(entry.uuid());
        entry.uuid = newActor;
        entries.put(newActor, entry);
        if (entry.proxyUuid != null) {
            guardByProxy.put(entry.proxyUuid, newActor);
        }
        entry.generation++;
        setDirty();
    }

    /** Records which adapter and entity type this record's actor is. Idempotent. */
    public void assignActor(Entry entry, String adapter, String actorType) {
        requireWritable();
        String a = adapter == null ? "" : adapter;
        String t = actorType == null ? "" : actorType;
        if (!a.equals(entry.adapter) || !t.equals(entry.actorType)) {
            entry.adapter = a;
            entry.actorType = t;
            setDirty();
        }
    }

    /** Moves the record to a lifecycle state. A deceased record stays deceased, and a departed one departed. */
    public void setState(Entry entry, CharacterState state) {
        requireWritable();
        if (state == null || state == CharacterState.QUARANTINED || entry.state == state
                || (entry.deceased && state != CharacterState.DECEASED)
                || (entry.state == CharacterState.DEPARTED && !entry.deceased)) {
            return;
        }
        entry.state = state;
        setDirty();
    }

    /** Bumps the association generation: anything still naming the old one is stale. */
    public int bumpGeneration(Entry entry) {
        requireWritable();
        entry.generation++;
        setDirty();
        return entry.generation;
    }

    /** Bumps the public appearance revision, after an editor save or a detected appearance change. */
    public int bumpAppearance(Entry entry) {
        requireWritable();
        entry.appearanceRevision++;
        setDirty();
        return entry.appearanceRevision;
    }

    /**
     * Records where the actor was last seen, for diagnostics. Always updates the in-memory block
     * position, but only dirties the {@link SavedData} when the actor changes dimension or crosses
     * a chunk boundary so routine 1-block patrols do not trigger continuous disk flushes.
     */
    public void noteLocation(Entry entry, String dimension, long blockPos) {
        if (isReadOnly() || entry == null) {
            return;
        }
        String dim = dimension == null ? "" : dimension;
        boolean dimChanged = !dim.equals(entry.lastDimension);
        boolean chunkChanged = (BlockPos.getX(blockPos) >> 4) != (BlockPos.getX(entry.lastPos) >> 4)
                || (BlockPos.getZ(blockPos) >> 4) != (BlockPos.getZ(entry.lastPos) >> 4);
        entry.lastDimension = dim;
        entry.lastPos = blockPos;
        if (dimChanged || chunkChanged) {
            setDirty();
        }
    }

    /**
     * Opens a transition on this record and returns its id. Refuses while another is open: a
     * character goes through one structural change at a time, and recovery comes first.
     *
     * @throws IllegalStateException if a transition is already open
     */
    public UUID beginTransition(Entry entry, TransitionKind kind, UUID sourceActor, UUID player, long gameTime,
                         CompoundTag receipt) {
        requireWritable();
        if (entry.openTransition() != null) {
            throw new IllegalStateException("Character " + entry.characterUuid() + " is already in a transition");
        }
        Transition transition = new Transition(UUID.randomUUID(), kind, TransitionStage.PREPARED, gameTime,
                sourceActor, null, player, receipt == null ? new CompoundTag() : receipt.copy(), "");
        transition.priorState = entry.deceased ? CharacterState.DECEASED : entry.state;
        transition.identity = entry.proxyUuid != null ? entry.proxyUuid : entry.pendingIdentity;
        transition.generation = entry.generation;
        entry.journal.add(transition);
        entry.trimJournal();
        if (!entry.deceased) {
            entry.state = CharacterState.TRANSITIONING;
        }
        setDirty();
        return transition.id;
    }

    /**
     * Advances a transition to {@code stage}. Moving to a terminal stage restores the record's
     * lifecycle state from before the transition -- as recorded in the transition itself, so it survives a
     * restart -- unless {@code settledState} names a new one. An enlistment reaching its commit promotes
     * the pending identity in the same step.
     *
     * @return false when the transition is unknown or already settled
     * @throws IllegalStateException if the commit's identity already belongs to another record
     */
    public boolean advanceTransition(Entry entry, UUID id, TransitionStage stage, UUID targetActor, long gameTime,
                              String note, CharacterState settledState) {
        requireWritable();
        Transition transition = entry.transition(id);
        if (transition == null || transition.stage.isTerminal() || stage == null) {
            return false;
        }
        if (stage.isCommitted() && transition.kind == TransitionKind.ENLIST && entry.pendingIdentity != null) {
            commitPendingIdentity(entry);
        }
        if (stage == TransitionStage.ROLLED_BACK && transition.kind == TransitionKind.ENLIST
                && entry.pendingIdentity != null) {
            dropPendingIdentity(entry);
        }
        transition.stage = stage;
        transition.updated = gameTime;
        if (targetActor != null) {
            transition.targetActor = targetActor;
        }
        if (note != null && !note.isBlank()) {
            transition.note = note;
        }
        if (stage.isCommitted()) {
            entry.lastTransition = id;
        }
        if (stage.isTerminal() && !entry.deceased) {
            CharacterState next = settledState != null ? settledState : transition.priorState;
            entry.state = next == null || next == CharacterState.TRANSITIONING || next == CharacterState.DECEASED
                    ? entry.derivedState() : next;
            entry.trimJournal();
        }
        setDirty();
        return true;
    }

    /** Records repair evidence on an open transition: what a native operation reported, verbatim. */
    public void recordRepairEvidence(Entry entry, UUID id, CompoundTag evidence) {
        requireWritable();
        Transition transition = entry == null ? null : entry.transition(id);
        if (transition != null && evidence != null) {
            transition.evidence = evidence.copy();
            setDirty();
        }
    }

    /**
     * Rebuilds what an enlisted person's record must know from the stamps on the person themselves,
     * when the store's copy was lost to an interrupted save: the origin and the civilian life to
     * return to. Never applied to a record already an enlisted person's.
     */
    public void restoreEnlistment(Entry entry, String profession, CompoundTag state, int generation) {
        requireWritable();
        if (entry.origin == CharacterOrigin.ENLISTED_PERSON) {
            return;
        }
        entry.origin = CharacterOrigin.ENLISTED_PERSON;
        entry.seeded = true;
        entry.civilianProfession = profession == null ? "" : profession;
        entry.civilianState = state == null ? new CompoundTag() : state.copy();
        entry.generation = Math.max(entry.generation, generation);
        setDirty();
    }

    /** Records the civilian profession and the flags proxy mode will change, for a later return. */
    public void recordCivilianLife(Entry entry, String profession, CompoundTag state) {
        requireWritable();
        entry.civilianProfession = profession == null ? "" : profession;
        entry.civilianState = state == null ? new CompoundTag() : state.copy();
        setDirty();
    }

    /** Records that the stored name and personality have been pushed onto the proxy once. */
    public void markSeeded(Entry entry) {
        requireWritable();
        if (!entry.seeded) {
            entry.seeded = true;
            setDirty();
        }
    }

    /** Records that this player's stored hearts have been handed to MCA's own memories. */
    void markHeartsMigrated(Entry entry, UUID player) {
        requireWritable();
        if (player != null && entry.heartsMigrated.add(player)) {
            setDirty();
        }
    }

    /** Banks a heart change for a player until MCA can take it. Returns the new pending total. */
    int addPendingHearts(Entry entry, UUID player, int delta) {
        requireWritable();
        long updated = entry.pendingDelta(player) + delta;
        if (updated == 0L) {
            entry.pendingHearts.remove(player);
        } else {
            entry.pendingHearts.put(player, updated);
        }
        setDirty();
        return bounded(updated);
    }

    /** Clears one player's banked hearts, once MCA has taken them. */
    void clearPendingHearts(Entry entry, UUID player) {
        requireWritable();
        if (player != null && entry.pendingHearts.remove(player) != null) {
            setDirty();
        }
    }

    /** Records the balance MCA itself reports, so an unloaded character still answers correctly. */
    void snapshotHearts(Entry entry, UUID player, int balance) {
        requireWritable();
        Integer previous = entry.hearts.put(player, balance);
        if (previous == null || previous != balance) {
            setDirty();
        }
    }

    /** Records the personality MCA itself reports. */
    void snapshotPersonality(Entry entry, String value) {
        requireWritable();
        if (value != null && !Objects.equals(entry.personality, value)) {
            entry.personality = value;
            setDirty();
        }
    }

    /** The entry whose identity (proxy) this is, or null. The link is one-to-one by construction. */
    public Entry findByProxy(UUID proxy) {
        if (proxy == null) {
            return null;
        }
        UUID guard = guardByProxy.get(proxy);
        return guard == null ? null : find(guard);
    }

    /** SavedData's writer on this version; the registries are not needed for anything stored here. */
    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        return save(tag);
    }

    /** The whole store as NBT, at the current schema; a newer schema is handed back untouched. */
    public CompoundTag save(CompoundTag tag) {
        if (futureData != null) {
            return futureData.copy();
        }
        tag.putInt(KEY_VERSION, SCHEMA_VERSION);
        ListTag guards = new ListTag();
        for (Entry entry : entries.values()) {
            guards.add(entry.save());
        }
        for (Tag rejected : rejectedRecords) {
            guards.add(rejected.copy());
        }
        tag.put(KEY_GUARDS, guards);
        if (!operations.isEmpty()) {
            ListTag stored = new ListTag();
            for (Operation operation : operations) {
                stored.add(operation.save());
            }
            tag.put(KEY_OPERATIONS, stored);
        }
        return tag;
    }

    /** One structural transition of a character, as journaled in its record. */
    public static final class Transition {

        private final UUID id;
        private final TransitionKind kind;
        private final long started;
        private final UUID sourceActor;
        private final UUID player;
        private final CompoundTag receipt;
        private TransitionStage stage;
        private long updated;
        private UUID targetActor;
        private String note;
        /** The record's lifecycle state when the transition began; what a settlement returns it to. */
        private CharacterState priorState;
        /** The person the transition is about, committed or pending, when it began. */
        private UUID identity;
        /** The association generation when it began. */
        private int generation;
        /** What a native operation reported when the transition stopped for repair; empty otherwise. */
        private CompoundTag evidence = new CompoundTag();

        Transition(UUID id, TransitionKind kind, TransitionStage stage, long started, UUID sourceActor,
                   UUID targetActor, UUID player, CompoundTag receipt, String note) {
            this.id = id;
            this.kind = kind;
            this.stage = stage;
            this.started = started;
            this.updated = started;
            this.sourceActor = sourceActor;
            this.targetActor = targetActor;
            this.player = player;
            this.receipt = receipt;
            this.note = note == null ? "" : note;
        }

        static Transition load(CompoundTag tag) {
            TransitionKind kind = TransitionKind.parse(tag.getString("Kind"));
            TransitionStage stage = TransitionStage.parse(tag.getString("Stage"));
            if (!tag.hasUUID("Id") || kind == null || stage == null) {
                return null;
            }
            Transition transition = new Transition(tag.getUUID("Id"), kind, stage, tag.getLong("Started"),
                    tag.hasUUID("Source") ? tag.getUUID("Source") : null,
                    tag.hasUUID("Target") ? tag.getUUID("Target") : null,
                    tag.hasUUID("Player") ? tag.getUUID("Player") : null,
                    tag.getCompound("Receipt").copy(), tag.getString("Note"));
            transition.updated = tag.getLong("Updated");
            if (tag.contains("PriorState", Tag.TAG_STRING)) {
                transition.priorState = CharacterState.parse(tag.getString("PriorState"), null);
            }
            if (tag.hasUUID("Identity")) {
                transition.identity = tag.getUUID("Identity");
            }
            transition.generation = tag.getInt("Generation");
            transition.evidence = tag.getCompound("Evidence").copy();
            return transition;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putString("Kind", kind.id());
            tag.putString("Stage", stage.id());
            tag.putLong("Started", started);
            tag.putLong("Updated", updated);
            if (sourceActor != null) {
                tag.putUUID("Source", sourceActor);
            }
            if (targetActor != null) {
                tag.putUUID("Target", targetActor);
            }
            if (player != null) {
                tag.putUUID("Player", player);
            }
            tag.put("Receipt", receipt.copy());
            if (!note.isEmpty()) {
                tag.putString("Note", note);
            }
            if (priorState != null) {
                tag.putString("PriorState", priorState.id());
            }
            if (identity != null) {
                tag.putUUID("Identity", identity);
            }
            if (generation > 0) {
                tag.putInt("Generation", generation);
            }
            if (!evidence.isEmpty()) {
                tag.put("Evidence", evidence.copy());
            }
            return tag;
        }

        public UUID id() {
            return id;
        }

        public TransitionKind kind() {
            return kind;
        }

        public TransitionStage stage() {
            return stage;
        }

        public long started() {
            return started;
        }

        public long updated() {
            return updated;
        }

        public UUID sourceActor() {
            return sourceActor;
        }

        public UUID targetActor() {
            return targetActor;
        }

        public UUID player() {
            return player;
        }

        /** What the transition took or must give back: a copy, so a reader cannot rewrite the evidence. */
        public CompoundTag receipt() {
            return receipt.copy();
        }

        public String note() {
            return note;
        }

        /** The state the record had when this transition began, or null for one written before 0.3.1. */
        public CharacterState priorState() {
            return priorState;
        }

        /** The person this transition is about, or null for one written before 0.3.1. */
        public UUID identity() {
            return identity;
        }

        /** The association generation when it began; zero for one written before 0.3.1. */
        public int generation() {
            return generation;
        }

        /** What a native operation reported when this transition stopped for repair. A copy. */
        public CompoundTag evidence() {
            return evidence.copy();
        }
    }

    /**
     * One piece of durable recovery work: what it is about, the evidence it was opened on, and whether
     * it is still owed. See {@link OperationKind}.
     */
    public static final class Operation {

        private final UUID id;
        private final OperationKind kind;
        private final long created;
        private final UUID actor;
        private final UUID identity;
        private final UUID tx;
        private final int generation;
        private long updated;
        private boolean settled;
        private String note;
        private CompoundTag data;

        Operation(UUID id, OperationKind kind, long created, UUID actor, UUID identity, UUID tx, int generation,
                  String note, CompoundTag data) {
            this.id = id;
            this.kind = kind;
            this.created = created;
            this.updated = created;
            this.actor = actor;
            this.identity = identity;
            this.tx = tx;
            this.generation = generation;
            this.note = note == null ? "" : note;
            this.data = data == null ? new CompoundTag() : data;
        }

        static Operation load(CompoundTag tag) {
            OperationKind kind = OperationKind.parse(tag.getString("Kind"));
            if (!tag.hasUUID("Id") || kind == null) {
                return null;
            }
            Operation operation = new Operation(tag.getUUID("Id"), kind, tag.getLong("Created"),
                    tag.hasUUID("Actor") ? tag.getUUID("Actor") : null,
                    tag.hasUUID("Identity") ? tag.getUUID("Identity") : null,
                    tag.hasUUID("Tx") ? tag.getUUID("Tx") : null, tag.getInt("Generation"),
                    tag.getString("Note"), tag.getCompound("Data").copy());
            operation.updated = tag.getLong("Updated");
            operation.settled = tag.getBoolean("Settled");
            return operation;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.putString("Kind", kind.id());
            tag.putLong("Created", created);
            tag.putLong("Updated", updated);
            tag.putBoolean("Settled", settled);
            if (actor != null) {
                tag.putUUID("Actor", actor);
            }
            if (identity != null) {
                tag.putUUID("Identity", identity);
            }
            if (tx != null) {
                tag.putUUID("Tx", tx);
            }
            tag.putInt("Generation", generation);
            if (!note.isEmpty()) {
                tag.putString("Note", note);
            }
            tag.put("Data", data.copy());
            return tag;
        }

        public UUID id() {
            return id;
        }

        public OperationKind kind() {
            return kind;
        }

        public long created() {
            return created;
        }

        public long updated() {
            return updated;
        }

        /** Whether the work is done or an operator closed it. */
        public boolean settled() {
            return settled;
        }

        /** The actor this operation is about, or null. */
        public UUID actor() {
            return actor;
        }

        /** The person this operation is about, or null. */
        public UUID identity() {
            return identity;
        }

        /** The transaction it came from, or null. */
        public UUID tx() {
            return tx;
        }

        public int generation() {
            return generation;
        }

        public String note() {
            return note;
        }

        /** Its evidence and progress. A copy: change it through {@link GuardIdentityData#updateOperation}. */
        public CompoundTag data() {
            return data.copy();
        }
    }

    /**
     * One character's stored record.
     *
     * <p>Its mutators are package-private and routed through {@link GuardIdentityData}, so that
     * every change dirties the store: an entry that changed without {@code setDirty} would look
     * right until the server restarted and then quietly lose the change.
     */
    public static final class Entry {

        private UUID uuid;
        private final GuardGender gender;
        private final long created;

        /** The last MCA balance per player, or the pre-proxy base until that player is migrated. */
        private final Map<UUID, Integer> hearts = new HashMap<>();

        private final Set<UUID> heartsMigrated = new HashSet<>();

        /** Deltas MCA has not taken yet. A long, because a delta can span the whole int range. */
        private final Map<UUID, Long> pendingHearts = new HashMap<>();

        private final List<Transition> journal = new ArrayList<>();

        private String name;
        private String personality;
        private boolean deceased;
        private long deceasedAt;
        private UUID proxyUuid;
        private UUID pendingIdentity;
        private boolean seeded;
        private CompoundTag legacyV2;

        private String adapter = "";
        private String actorType = "";
        private CharacterOrigin origin = CharacterOrigin.ADOPTED_ACTOR;
        private CharacterState state = CharacterState.AWAITING_IDENTITY;
        private int generation = 1;
        private int appearanceRevision;
        private String civilianProfession = "";
        private CompoundTag civilianState = new CompoundTag();
        private int migratedFrom;
        private String lastDimension = "";
        private long lastPos;
        private UUID lastTransition;
        private DepartureCause departure;
        private long departedAt;
        private CompoundTag archive;

        Entry(UUID uuid, String name, GuardGender gender, String personality, long created) {
            this.uuid = uuid;
            this.name = name;
            this.gender = gender;
            this.personality = personality;
            this.created = created;
        }

        static Entry load(CompoundTag tag, int version) {
            if (!tag.hasUUID(KEY_UUID)) {
                return null;
            }
            GuardGender gender;
            try {
                gender = GuardGender.valueOf(tag.getString(KEY_GENDER).toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                gender = GuardGender.MALE;
            }
            Entry entry = new Entry(tag.getUUID(KEY_UUID), tag.getString(KEY_NAME), gender,
                    tag.getString(KEY_PERSONALITY), tag.getLong(KEY_CREATED));
            entry.deceased = tag.getBoolean(KEY_DECEASED);
            entry.deceasedAt = tag.getLong(KEY_DECEASED_AT);

            ListTag stored = tag.getList(KEY_HEARTS, Tag.TAG_COMPOUND);
            for (int i = 0; i < stored.size(); i++) {
                CompoundTag record = stored.getCompound(i);
                if (record.hasUUID(KEY_PLAYER) && record.contains(KEY_HEARTS, Tag.TAG_ANY_NUMERIC)) {
                    entry.hearts.put(record.getUUID(KEY_PLAYER), record.getInt(KEY_HEARTS));
                }
            }
            // Version 2 wrote pending hearts as ints; version 3 writes longs. getLong reads both.
            ListTag pending = tag.getList(KEY_PENDING_HEARTS, Tag.TAG_COMPOUND);
            for (int i = 0; i < pending.size(); i++) {
                CompoundTag record = pending.getCompound(i);
                if (record.hasUUID(KEY_PLAYER) && record.contains(KEY_HEARTS, Tag.TAG_ANY_NUMERIC)) {
                    long delta = record.getLong(KEY_HEARTS);
                    if (delta != 0L) {
                        entry.pendingHearts.put(record.getUUID(KEY_PLAYER), delta);
                    }
                }
            }

            // Absent in a version 1 file, and absent-means-default is that whole migration: an old
            // guard has no proxy yet, has never been seeded, and has migrated nobody's hearts.
            if (tag.hasUUID(KEY_PROXY)) {
                entry.proxyUuid = tag.getUUID(KEY_PROXY);
            }
            if (tag.hasUUID(KEY_PENDING_IDENTITY)) {
                entry.pendingIdentity = tag.getUUID(KEY_PENDING_IDENTITY);
            }
            entry.seeded = tag.getBoolean(KEY_SEEDED);
            ListTag migrated = tag.getList(KEY_HEARTS_MIGRATED, Tag.TAG_COMPOUND);
            for (int i = 0; i < migrated.size(); i++) {
                CompoundTag record = migrated.getCompound(i);
                if (record.hasUUID(KEY_PLAYER)) {
                    entry.heartsMigrated.add(record.getUUID(KEY_PLAYER));
                }
            }
            if (tag.contains(KEY_LEGACY_V2, Tag.TAG_COMPOUND)) {
                entry.legacyV2 = tag.getCompound(KEY_LEGACY_V2).copy();
            }

            CharacterState derived = entry.deceased ? CharacterState.DECEASED
                    : entry.proxyUuid != null ? CharacterState.ACTIVE : CharacterState.AWAITING_IDENTITY;
            if (version < 4) {
                // Every record before 0.3.0 is a Guard Villagers bridge whose proxy, when it has one,
                // is the character's identity. Nothing else is invented: the actor's type is learned
                // the next time it is seen, and the generation starts at one.
                entry.origin = CharacterOrigin.MIGRATED_GUARD_BRIDGE;
                entry.adapter = LEGACY_ADAPTER;
                entry.state = derived;
                entry.migratedFrom = version;
                return entry;
            }
            entry.adapter = tag.getString(KEY_ADAPTER);
            entry.actorType = tag.getString(KEY_ACTOR_TYPE);
            entry.origin = CharacterOrigin.parse(tag.getString(KEY_ORIGIN), CharacterOrigin.ADOPTED_ACTOR);
            entry.state = entry.deceased ? CharacterState.DECEASED : CharacterState.parse(tag.getString(KEY_STATE), derived);
            entry.generation = Math.max(1, tag.getInt(KEY_GENERATION));
            entry.appearanceRevision = Math.max(0, tag.getInt(KEY_APPEARANCE));
            entry.civilianProfession = tag.getString(KEY_CIVILIAN_PROFESSION);
            entry.civilianState = tag.getCompound(KEY_CIVILIAN_STATE).copy();
            entry.migratedFrom = tag.getInt(KEY_MIGRATED_FROM);
            entry.lastDimension = tag.getString(KEY_LAST_DIMENSION);
            entry.lastPos = tag.getLong(KEY_LAST_POS);
            if (tag.hasUUID(KEY_LAST_TRANSITION)) {
                entry.lastTransition = tag.getUUID(KEY_LAST_TRANSITION);
            }
            ListTag journal = tag.getList(KEY_JOURNAL, Tag.TAG_COMPOUND);
            for (int i = 0; i < journal.size(); i++) {
                Transition transition = Transition.load(journal.getCompound(i));
                if (transition != null) {
                    entry.journal.add(transition);
                }
            }
            if (entry.state == CharacterState.TRANSITIONING && entry.openTransition() == null) {
                // A transitioning record whose journal settled is simply in its derived state.
                entry.state = derived;
            }
            entry.departure = DepartureCause.parse(tag.getString(KEY_DEPARTURE));
            entry.departedAt = tag.getLong(KEY_DEPARTED_AT);
            if (tag.contains(KEY_ARCHIVE, Tag.TAG_COMPOUND)) {
                entry.archive = tag.getCompound(KEY_ARCHIVE).copy();
            }
            if (entry.state == CharacterState.DEPARTED && entry.departure == null) {
                // A departed record always says why; one that lost its cause says it does not know.
                entry.departure = DepartureCause.UNEXPLAINED;
            }
            return entry;
        }

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (legacyV2 != null) {
                tag.put(KEY_LEGACY_V2, legacyV2.copy());
            }
            tag.putUUID(KEY_UUID, uuid);
            tag.putString(KEY_NAME, name == null ? "" : name);
            tag.putString(KEY_GENDER, gender.id());
            tag.putString(KEY_PERSONALITY, personality == null ? "" : personality);
            tag.putLong(KEY_CREATED, created);
            tag.putBoolean(KEY_DECEASED, deceased);
            tag.putLong(KEY_DECEASED_AT, deceasedAt);

            ListTag stored = new ListTag();
            for (Map.Entry<UUID, Integer> heart : hearts.entrySet()) {
                CompoundTag record = new CompoundTag();
                record.putUUID(KEY_PLAYER, heart.getKey());
                record.putInt(KEY_HEARTS, heart.getValue());
                stored.add(record);
            }
            tag.put(KEY_HEARTS, stored);

            ListTag pending = new ListTag();
            for (Map.Entry<UUID, Long> delta : pendingHearts.entrySet()) {
                CompoundTag record = new CompoundTag();
                record.putUUID(KEY_PLAYER, delta.getKey());
                record.putLong(KEY_HEARTS, delta.getValue());
                pending.add(record);
            }
            tag.put(KEY_PENDING_HEARTS, pending);

            if (proxyUuid != null) {
                tag.putUUID(KEY_PROXY, proxyUuid);
            }
            if (pendingIdentity != null) {
                tag.putUUID(KEY_PENDING_IDENTITY, pendingIdentity);
            }
            tag.putBoolean(KEY_SEEDED, seeded);
            ListTag migrated = new ListTag();
            for (UUID player : heartsMigrated) {
                CompoundTag record = new CompoundTag();
                record.putUUID(KEY_PLAYER, player);
                migrated.add(record);
            }
            tag.put(KEY_HEARTS_MIGRATED, migrated);

            tag.putString(KEY_ADAPTER, adapter);
            tag.putString(KEY_ACTOR_TYPE, actorType);
            tag.putString(KEY_ORIGIN, origin.id());
            tag.putString(KEY_STATE, state.id());
            tag.putInt(KEY_GENERATION, generation);
            tag.putInt(KEY_APPEARANCE, appearanceRevision);
            if (!civilianProfession.isEmpty()) {
                tag.putString(KEY_CIVILIAN_PROFESSION, civilianProfession);
            }
            if (!civilianState.isEmpty()) {
                tag.put(KEY_CIVILIAN_STATE, civilianState.copy());
            }
            if (migratedFrom > 0) {
                tag.putInt(KEY_MIGRATED_FROM, migratedFrom);
            }
            if (!lastDimension.isEmpty()) {
                tag.putString(KEY_LAST_DIMENSION, lastDimension);
                tag.putLong(KEY_LAST_POS, lastPos);
            }
            if (lastTransition != null) {
                tag.putUUID(KEY_LAST_TRANSITION, lastTransition);
            }
            if (!journal.isEmpty()) {
                ListTag list = new ListTag();
                for (Transition transition : journal) {
                    list.add(transition.save());
                }
                tag.put(KEY_JOURNAL, list);
            }
            if (departure != null) {
                tag.putString(KEY_DEPARTURE, departure.id());
                tag.putLong(KEY_DEPARTED_AT, departedAt);
            }
            if (archive != null) {
                tag.put(KEY_ARCHIVE, archive.copy());
            }
            return tag;
        }

        /** Keeps every open transition and the newest settled ones, up to {@link #JOURNAL_LIMIT}. */
        private void trimJournal() {
            while (journal.size() > JOURNAL_LIMIT) {
                boolean removed = false;
                for (Iterator<Transition> it = journal.iterator(); it.hasNext(); ) {
                    if (it.next().stage.isTerminal()) {
                        it.remove();
                        removed = true;
                        break;
                    }
                }
                if (!removed) {
                    return;
                }
            }
        }

        Transition transition(UUID id) {
            if (id == null) {
                return null;
            }
            for (Transition transition : journal) {
                if (transition.id.equals(id)) {
                    return transition;
                }
            }
            return null;
        }

        /** The actor's UUID: the record's key, and the "guard" UUID of 0.2. */
        public UUID uuid() {
            return uuid;
        }

        /** The canonical character UUID: the identity's once there is one, the actor's before that. */
        public UUID characterUuid() {
            return proxyUuid != null ? proxyUuid : uuid;
        }

        public String name() {
            return name;
        }

        public GuardGender gender() {
            return gender;
        }

        public String personality() {
            return personality;
        }

        public long created() {
            return created;
        }

        public boolean deceased() {
            return deceased;
        }

        public long deceasedAt() {
            return deceasedAt;
        }

        /**
         * This player's stored balance, zero if they have never met: the last value read from MCA
         * once the player is migrated, the pre-proxy base before that. Pending deltas are separate.
         */
        public int hearts(UUID player) {
            Integer value = player == null ? null : hearts.get(player);
            return value == null ? 0 : value;
        }

        /** Every player this character has a stored balance with. */
        public Collection<UUID> knownPlayers() {
            return new ArrayList<>(hearts.keySet());
        }

        /** The MCA identity villager's UUID, or null while the character has none. */
        public UUID proxyUuid() {
            return proxyUuid;
        }

        /**
         * The person an uncommitted enlistment is taking, or null. Never the character's identity: nothing
         * may hide, relink or route a person on the strength of this alone.
         */
        public UUID pendingIdentity() {
            return pendingIdentity;
        }

        /** The state the record's facts imply, for a settlement that has no recorded prior state. */
        CharacterState derivedState() {
            if (deceased) {
                return CharacterState.DECEASED;
            }
            if (proxyUuid != null) {
                return CharacterState.ACTIVE;
            }
            return origin == CharacterOrigin.ENLISTED_PERSON ? CharacterState.AWAITING_ACTOR
                    : CharacterState.AWAITING_IDENTITY;
        }

        /** Whether the stored name and personality have been pushed onto a proxy already. */
        public boolean seeded() {
            return seeded;
        }

        /** Whether this player's stored hearts have already been handed to MCA. */
        public boolean heartsMigrated(UUID player) {
            return player != null && heartsMigrated.contains(player);
        }

        /** Hearts banked for a player until MCA takes them, saturated to an int. */
        public int pendingHearts(UUID player) {
            return bounded(pendingDelta(player));
        }

        /** The exact banked delta. A long: a delta can span the entire signed-int balance range. */
        public long pendingDelta(UUID player) {
            Long value = player == null ? null : pendingHearts.get(player);
            return value == null ? 0L : value;
        }

        /** Every player with banked hearts waiting for MCA. */
        public Set<UUID> pendingHeartPlayers() {
            return Collections.unmodifiableSet(new HashSet<>(pendingHearts.keySet()));
        }

        /** The adapter id that owns this record's actor; empty until the actor is first seen. */
        public String adapter() {
            return adapter;
        }

        /** The actor's entity type id; empty until the actor is first seen. */
        public String actorType() {
            return actorType;
        }

        public CharacterOrigin origin() {
            return origin;
        }

        public CharacterState state() {
            return state;
        }

        /** The association generation: bumped whenever the actor is replaced. Starts at one. */
        public int generation() {
            return generation;
        }

        public int appearanceRevision() {
            return appearanceRevision;
        }

        /** An enlisted person's civilian profession id, to restore on return; empty otherwise. */
        public String civilianProfession() {
            return civilianProfession;
        }

        /** The flags proxy mode changed on an enlisted person, as they were before. A copy. */
        public CompoundTag civilianState() {
            return civilianState.copy();
        }

        /** The schema this record was migrated from; zero for a record written by 0.3.0 or later. */
        public int migratedFrom() {
            return migratedFrom;
        }

        public String lastDimension() {
            return lastDimension;
        }

        public long lastPos() {
            return lastPos;
        }

        /** The last committed transition's id, or null. */
        public UUID lastTransition() {
            return lastTransition;
        }

        /** Why the actor left the world without dying, or null for one that has not. */
        public DepartureCause departure() {
            return departure;
        }

        /** When the actor left, in game time; zero for one that has not. */
        public long departedAt() {
            return departedAt;
        }

        /** The archived person, a copy, or null when nothing was archived. */
        public CompoundTag archive() {
            return archive == null ? null : archive.copy();
        }

        /** Whether an archive of the person is kept. */
        public boolean hasArchive() {
            return archive != null;
        }

        /** The journal, oldest first. */
        public List<Transition> journal() {
            return List.copyOf(journal);
        }

        /** The transition that has not settled yet, or null. There is at most one. */
        public Transition openTransition() {
            for (Transition transition : journal) {
                if (!transition.stage.isTerminal()) {
                    return transition;
                }
            }
            return null;
        }

        int addHearts(UUID player, int delta) {
            int updated = bounded((long) hearts(player) + delta);
            hearts.put(player, updated);
            return updated;
        }

        void rename(String newName) {
            this.name = newName;
        }
    }
}
