package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.GuardGender;
import dev.otectus.mcamobcompat.api.GuardIdentity;
import dev.otectus.mcamobcompat.api.event.GuardIdentityCreatedEvent;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The server-side door to {@link GuardIdentityData}: everything that needs a live mob or a server.
 *
 * <p>The store hangs off the <b>overworld</b>'s data storage, once per world rather than once per
 * dimension, because an actor's UUID does not change when it walks through a portal and its record
 * must not either.
 *
 * <p>Two faces. {@link #find} and {@link #getOrCreate} are the 0.2 guard API and answer for bridged
 * guards only; {@link #record} and {@link #ensureRecord} serve every adapter's actors. Every method is
 * empty-or-no-op on the client and for an entity that is not bridged, so callers do not have to
 * remember which side they are on.
 */
public final class GuardIdentityStore {

    private GuardIdentityStore() {
    }

    /** The world's identity store, created on first use. */
    public static GuardIdentityData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(GuardIdentityData::new, (tag, registries) -> GuardIdentityData.load(tag)),
                GuardIdentityData.STORAGE_KEY);
    }

    /**
     * This guard's existing identity, or empty.
     *
     * <p><b>Never creates.</b> Diagnostics and read-only questions go through here, so that merely
     * looking at a guard cannot write to the save file.
     */
    public static Optional<GuardIdentity> find(Mob guard) {
        MinecraftServer server = serverFor(guard);
        if (server == null || !GuardBridge.isBridgedGuard(guard)) {
            return Optional.empty();
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = data.find(guard.getUUID());
        return entry == null
                ? Optional.empty()
                : Optional.of(new GuardIdentityView(server, data, entry));
    }

    /**
     * This guard's identity, creating it if it has none. The 0.2 guard API: see {@link #ensureRecord},
     * which does the work for every adapter.
     */
    public static Optional<GuardIdentity> getOrCreate(Mob guard) {
        MinecraftServer server = serverFor(guard);
        if (server == null || !GuardBridge.isBridgedGuard(guard)) {
            return Optional.empty();
        }
        GuardIdentityData.Entry entry = ensureRecord(guard);
        return entry == null ? Optional.empty() : Optional.of(new GuardIdentityView(server, get(server), entry));
    }

    /** This actor's record, whatever adapter it belongs to, or null. Never creates. */
    public static GuardIdentityData.Entry record(Mob actor) {
        MinecraftServer server = serverFor(actor);
        return server == null ? null : get(server).find(actor.getUUID());
    }

    /** Whether the overworld identity store currently holds a record for {@code actorUuid}. */
    public static boolean hasRecord(MinecraftServer server, UUID actorUuid) {
        return server != null && actorUuid != null && get(server).find(actorUuid) != null;
    }

    /**
     * This actor's record, creating it if it has none. Idempotent, and the only place a record for
     * an adopted actor is born.
     *
     * <p>A guard's record rolls name, gender and personality from its UUID (see {@link GuardNames}) and
     * persists them, exactly as in 0.2, so a guard keeps the name it already had; those rolls seed the
     * hidden MCA villager once, and MCA owns the live values after that. A recruit or a worker keeps a
     * real custom name if it has one; otherwise MCA names its new person when the person is created,
     * through MCA's own initialisation, once.
     *
     * <p>A guard that already carries a custom name keeps it -- a player's name tag outranks our
     * roll -- and a name changed since last time is adopted on the next pass.
     */
    public static GuardIdentityData.Entry ensureRecord(Mob actor) {
        MinecraftServer server = serverFor(actor);
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        if (server == null || adapter == null
                || !(actor.level() instanceof ServerLevel actorLevel)
                || !GuardProxy.isPresentInLevel(actorLevel, actor)) {
            return null;
        }
        if (actor.getPersistentData().getBoolean(dev.otectus.mcamobcompat.character.EnlistContext.KEY_ENLISTING)) {
            // An enlistment is creating this actor; its record is the enlisted person's, not a new one.
            return null;
        }
        GuardIdentityData data = get(server);
        UUID uuid = actor.getUUID();
        // A newer schema is preserved untouched, and a quarantined record is never replaced by a
        // fresh roll: both are for an operator to look at, not for this mod to paper over.
        if (data.isReadOnly() || data.isQuarantined(uuid)) {
            return null;
        }
        if (data.find(uuid) == null && data.pendingOperationFor(uuid) != null) {
            // Recovery owes this actor work and its record is gone (an enlistment rolled back): never
            // adopt it as a new character with a new person.
            return null;
        }
        boolean guard = adapter == GuardVillagersAdapter.INSTANCE;
        String type = EntityType.getKey(actor.getType()).toString();
        GuardIdentityData.Entry existing = data.find(uuid);
        if (existing != null && (existing.state() == dev.otectus.mcamobcompat.character.CharacterState.DEPARTED
                || (existing.state().isTerminal() && adapter.claimsExclusively()))) {
            // A departed character's actor -- a stale copy an unclean stop saved -- is never given a new life as
            // somebody new, whatever its adapter; nor, for an exclusive adapter, a released or dead one's.
            return null;
        }
        if (existing != null) {
            Optional<String> custom = guard
                    ? (actor.hasCustomName() ? Optional.of(actor.getCustomName().getString()) : Optional.empty())
                    : adapter.meaningfulName(actor);
            custom.filter(name -> !name.isBlank() && !name.equals(existing.name()))
                    .ifPresent(name -> data.rename(existing, name));
            data.assignActor(existing, adapter.id().toString(), type);
            if (guard) {
                showNameTag(actor);
            }
            return existing;
        }

        GuardGender gender = GuardNames.gender(uuid);
        String name;
        String personality;
        if (guard) {
            name = actor.hasCustomName() && !actor.getCustomName().getString().isBlank()
                    ? actor.getCustomName().getString()
                    : GuardNames.name(uuid, gender);
            personality = GuardNames.personality(uuid);
        } else {
            name = adapter.meaningfulName(actor).orElse("");
            personality = "";
        }
        GuardIdentityData.Entry entry = data.create(uuid, name, gender, personality, actor.level().getGameTime());
        data.assignActor(entry, adapter.id().toString(), type);

        if (guard) {
            if (!actor.hasCustomName()) {
                actor.setCustomName(Component.literal(name));
            }
            showNameTag(actor);
            GuardIdentity identity = new GuardIdentityView(server, data, entry);
            McaMobCompat.debug("Gave guard {} the identity {} ({}, {})", uuid, name, gender.id(), entry.personality());
            McaMobCompat.post(new GuardIdentityCreatedEvent(actor, identity));
        } else {
            McaMobCompat.debug("Recorded {} {} for an MCA character", type, uuid);
        }
        return entry;
    }

    /**
     * Makes the actor's name visible without a name tag, the way MCA shows a villager's, under its adapter's
     * own option ({@code guardShowNameTag} for a guard).
     *
     * <p>Only ever turns visibility on. Clearing it would take away a nameplate a player set with a
     * name tag, and the option is documented as affecting new guards only for that reason.
     */
    private static void showNameTag(Mob guard) {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(guard);
        if (!guard.isCustomNameVisible() && adapter != null && adapter.showsNameTag()) {
            guard.setCustomNameVisible(true);
        }
    }

    /**
     * Points an actor's record at its identity villager, or clears the link when {@code proxy} is
     * null. No-op for an actor with no record, for a read-only store, and when another record already
     * owns that identity -- the link is one-to-one, and a conflict is reported rather than resolved.
     *
     * @return whether the store now records exactly this link
     */
    public static boolean link(MinecraftServer server, UUID guard, UUID proxy) {
        if (server == null || guard == null) {
            return false;
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = data.find(guard);
        if (entry == null || data.isReadOnly()) {
            return false;
        }
        try {
            data.linkProxy(entry, proxy);
            return true;
        } catch (IllegalStateException conflict) {
            McaMobCompat.LOGGER.warn("Not linking actor {} to identity {}: {}", guard, proxy, conflict.getMessage());
            return false;
        }
    }

    /**
     * Links an actor's record to a new identity only when the record has none yet (or has exactly this
     * one): the commit gate of a new proxy, which must never overwrite a link another transaction made.
     *
     * @return whether the store now records exactly this link
     */
    public static boolean linkIfAbsent(MinecraftServer server, UUID guard, UUID proxy) {
        if (server == null || guard == null || proxy == null) {
            return false;
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = data.find(guard);
        if (entry == null || data.isReadOnly()) {
            return false;
        }
        try {
            return data.linkProxyIfAbsent(entry, proxy);
        } catch (IllegalStateException conflict) {
            McaMobCompat.LOGGER.warn("Not linking actor {} to identity {}: {}", guard, proxy, conflict.getMessage());
            return false;
        }
    }

    /** Forgets an actor's identity. Called when the identity is discarded or the actor dies. */
    public static void unlink(MinecraftServer server, UUID guard) {
        link(server, guard, null);
    }

    /** The identity villager's UUID for this actor, or empty while it has none. */
    public static Optional<UUID> proxyUuid(MinecraftServer server, UUID guard) {
        if (server == null || guard == null) {
            return Optional.empty();
        }
        GuardIdentityData.Entry entry = get(server).find(guard);
        return entry == null ? Optional.empty() : Optional.ofNullable(entry.proxyUuid());
    }

    /** The actor this identity belongs to, or empty when no record claims it. */
    public static Optional<UUID> findByProxy(MinecraftServer server, UUID proxy) {
        if (server == null || proxy == null) {
            return Optional.empty();
        }
        GuardIdentityData.Entry entry = get(server).findByProxy(proxy);
        return entry == null ? Optional.empty() : Optional.of(entry.uuid());
    }

    /** The loaded mob with this UUID, in whichever level holds it, or null if none does. */
    public static Mob resolveLoaded(MinecraftServer server, UUID uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        for (ServerLevel level : server.getAllLevels()) {
            Entity found = level.getEntity(uuid);
            if (found instanceof Mob mob) {
                return mob;
            }
        }
        return null;
    }

    /**
     * The pair heartbeat for this actor's record: flushes queued hearts into MCA and records the
     * name, personality and balances MCA reports. No-op without a record or a loaded identity.
     */
    public static void synchronize(Mob guard) {
        MinecraftServer server = serverFor(guard);
        if (server == null) {
            return;
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = data.find(guard.getUUID());
        if (entry != null) {
            if (!data.isReadOnly()) {
                NativeCharacterAdapter claimant = NativeCharacterAdapters.claimant(guard);
                if (claimant != null) {
                    data.assignActor(entry, claimant.id().toString(),
                            EntityType.getKey(guard.getType()).toString());
                }
            }
            new GuardIdentityView(server, data, entry).synchronize();
        }
    }

    /**
     * Reads hearts for any bridged character (actor or hidden proxy) or MCA villager without creating
     * a record. Uses live MCA hearts first with offline {@link GuardIdentityData} fallback.
     */
    public static java.util.OptionalInt hearts(Entity actorOrIdentity, UUID playerId) {
        MinecraftServer server = serverFor(actorOrIdentity);
        if (server == null || playerId == null) {
            return java.util.OptionalInt.empty();
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = resolveEntry(data, actorOrIdentity);
        if (entry != null) {
            return java.util.OptionalInt.of(new GuardIdentityView(server, data, entry).hearts(playerId));
        }
        if (dev.otectus.mcamobcompat.mca.McaEntities.isMcaVillager(actorOrIdentity)) {
            return dev.otectus.mcamobcompat.mca.McaBinding.hearts(actorOrIdentity, playerId);
        }
        return java.util.OptionalInt.empty();
    }

    /**
     * Adjusts hearts for any bridged character (actor or hidden proxy) or MCA villager on the server thread,
     * applying live via MCA or queueing pending deltas and flushing the store snapshot.
     */
    public static boolean modHearts(Entity actorOrIdentity, net.minecraft.server.level.ServerPlayer player, int delta) {
        MinecraftServer server = serverFor(actorOrIdentity);
        if (server == null || player == null || delta == 0 || !server.isSameThread()) {
            return false;
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = resolveEntry(data, actorOrIdentity);
        if (entry != null) {
            if (data.isReadOnly()) {
                return false;
            }
            new GuardIdentityView(server, data, entry).modHearts(player.getUUID(), delta);
            return true;
        }
        if (dev.otectus.mcamobcompat.mca.McaEntities.isMcaVillager(actorOrIdentity)) {
            return dev.otectus.mcamobcompat.mca.McaBinding.modHearts(actorOrIdentity, player, delta);
        }
        return false;
    }

    /**
     * Immediately flushes live MCA state (hearts, name, personality) from a bridged character's hidden
     * identity into {@link GuardIdentityData} after an external MCA interaction (such as custom gifting).
     */
    public static boolean synchronizeEntity(Entity actorOrIdentity) {
        MinecraftServer server = serverFor(actorOrIdentity);
        if (server == null || !server.isSameThread()) {
            return false;
        }
        Mob actor = GuardProxy.isProxy(actorOrIdentity)
                ? GuardProxy.guardOf(actorOrIdentity)
                : (actorOrIdentity instanceof Mob mob && !dev.otectus.mcamobcompat.mca.McaEntities.isMcaVillager(mob)
                        ? mob : null);
        if (actor != null) {
            GuardIdentityData data = get(server);
            GuardIdentityData.Entry entry = data.find(actor.getUUID());
            if (entry != null) {
                synchronize(actor);
                return true;
            }
        }
        GuardIdentityData data = get(server);
        GuardIdentityData.Entry entry = resolveEntry(data, actorOrIdentity);
        if (entry != null) {
            new GuardIdentityView(server, data, entry).synchronize();
            return true;
        }
        return false;
    }

    /**
     * Reads the MCA personality name for any bridged character (actor or hidden proxy) or MCA villager,
     * preferring live MCA data and falling back to the persisted snapshot.
     */
    public static Optional<String> personality(Entity actorOrIdentity) {
        MinecraftServer server = serverFor(actorOrIdentity);
        if (server == null) {
            return Optional.empty();
        }
        Entity proxy = GuardProxy.isProxy(actorOrIdentity)
                ? actorOrIdentity
                : (actorOrIdentity instanceof Mob mob ? GuardProxy.proxyOf(mob) : null);
        if (proxy != null) {
            Optional<String> live = dev.otectus.mcamobcompat.mca.McaBinding.personality(proxy);
            if (live.isPresent() && !live.get().isBlank()) {
                return live;
            }
        } else if (dev.otectus.mcamobcompat.mca.McaEntities.isMcaVillager(actorOrIdentity)) {
            Optional<String> live = dev.otectus.mcamobcompat.mca.McaBinding.personality(actorOrIdentity);
            if (live.isPresent() && !live.get().isBlank()) {
                return live;
            }
        }
        GuardIdentityData.Entry entry = resolveEntry(get(server), actorOrIdentity);
        if (entry != null && entry.personality() != null && !entry.personality().isBlank()) {
            return Optional.of(entry.personality());
        }
        return Optional.empty();
    }

    private static GuardIdentityData.Entry resolveEntry(GuardIdentityData data, Entity actorOrIdentity) {
        if (data == null || actorOrIdentity == null) {
            return null;
        }
        GuardIdentityData.Entry entry = data.find(actorOrIdentity.getUUID());
        if (entry != null) {
            return entry;
        }
        return data.findByProxy(actorOrIdentity.getUUID());
    }

    /** The server this entity belongs to, or null when it is client-side or not in a level yet. */
    private static MinecraftServer serverFor(Entity entity) {
        if (entity == null || entity.level().isClientSide) {
            return null;
        }
        return entity.getServer();
    }
}
