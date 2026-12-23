package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;

import java.util.UUID;

/**
 * The end of a character whose actor leaves the world for good without dying: a Wandering Trader's
 * departure, a Pillager's despawn, or a removal nobody explained. Never a death -- no funeral, no grave,
 * no killer, no loot, and the person stays alive in MCA's family tree.
 *
 * <p><b>What is kept.</b> A person who mattered to anybody -- MCA remembers a player, they have family,
 * possessions, hearts or an edit -- is archived before their live identity leaves the world: the whole of
 * what MCA itself saves for the villager, with the departure's cause, time and association generation, in
 * the record ({@link GuardIdentityData#storeArchive}). After that there is no ticking proxy and no chunk
 * kept loaded for a visitor who has gone. A person nobody ever met -- the raider in the back of a patrol, the
 * trader nobody spoke to -- leaves no trace: its record is forgotten and the family-tree entries MCA made for
 * it are taken back under the same contract as a rejected spawn, which removes only its own entry and
 * parents MCA generated for it alone. Nobody can have named such a person, so nothing is lost; the store
 * does not grow with every raid.
 *
 * <p><b>Order-free and never guessed.</b> The actor's removal is the evidence, read when it happens
 * ({@link NativeCharacterAdapter#departureCause}). If the person is not loaded then, a
 * {@link OperationKind#FINISH_DEPARTURE} operation waits for that exact person and finishes once when it
 * loads; nothing searches the world, forces a chunk or works on a timer. A stale copy of an actor whose
 * departure the store already recorded -- an unclean stop that saved its chunk before the store -- is
 * removed again as a role change, never adopted as somebody new.
 */
public final class CharacterDepartures {

    private CharacterDepartures() {
    }

    /**
     * An actor left the world as discarded. Answers whether this handled it: false when the actor's adapter
     * does not tell native departures apart, so 0.3.0's rule applies.
     */
    public static boolean onActorDiscarded(Mob actor) {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        DepartureCause cause = adapter == null ? null : adapter.departureCause(actor);
        if (cause == null) {
            return false;
        }
        MinecraftServer server = actor.getServer();
        if (server == null) {
            return true;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        if (data.isReadOnly() || entry == null || entry.state().isTerminal() || entry.openTransition() != null) {
            // Nothing to record, or a transition owns this removal (a settlement takes its actor away itself).
            return true;
        }
        long now = actor.level().getGameTime();
        Villager person = GuardProxy.proxyOf(actor);
        if (person != null) {
            // The last snapshot of MCA's hearts, while the pair can still reach them.
            GuardIdentityStore.synchronize(actor);
        }
        data.markDeparted(entry, cause, now);
        GuardProxySync.forget(actor);
        if (person != null) {
            ProxyPairs.broadcastRemoval(actor, person);
            finish(server, data, entry, person, now);
        } else if (entry.proxyUuid() != null) {
            CompoundTag evidence = new CompoundTag();
            evidence.putString("Cause", cause.id());
            data.addOperation(OperationKind.FINISH_DEPARTURE, entry.uuid(), entry.proxyUuid(), entry.lastTransition(),
                    entry.generation(), now, "actor left (" + cause.id() + ") while its person was not loaded", evidence);
            McaMobCompat.LOGGER.info("{} {} left the world ({}) while its person {} was not loaded; the person will be "
                    + "archived when it loads.", EntityType.getKey(actor.getType()), actor.getUUID(), cause.id(),
                    entry.proxyUuid());
        } else {
            // A record whose person was never made: nothing to archive and nobody to remember.
            data.forgetDisposable(entry);
        }
        McaMobCompat.debug("{} {} left the world: {}", EntityType.getKey(actor.getType()), actor.getUUID(), cause.id());
        return true;
    }

    /**
     * Takes a departed character's person out of the world: archived first when anybody could miss them,
     * otherwise forgotten with the family-tree entries MCA made for them alone. The association ends before
     * the person leaves, so their removal is never mistaken for an identity lost.
     */
    static void finish(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Entry entry, Villager person,
                       long now) {
        boolean disposable = disposable(entry, person);
        if (McaBinding.hasHomeVillage(person)) {
            // A resident who leaves for good leaves their village first, the way MCA itself lets one go, so the
            // village keeps no resident and no home for somebody who is gone (a recruit's person has one).
            McaBinding.leaveHome(person);
        }
        if (!disposable) {
            data.storeArchive(entry, archive(person, entry, now));
        }
        GuardIdentityStore.unlink(server, entry.uuid());
        CharacterTransitions.unlinkPerson(person);
        if (disposable) {
            McaBinding.rollbackSpawn(person);
        }
        person.discard();
        if (disposable) {
            data.forgetDisposable(entry);
            McaMobCompat.debug("Departed person {} was met by nobody; nothing of it was kept.", person.getUUID());
        } else {
            McaMobCompat.LOGGER.info("Archived departed person {} ({}) of character record {}.",
                    person.getName().getString(), person.getUUID(), entry.uuid());
        }
    }

    /**
     * Whether nobody could ever miss this person: no hearts on record or pending, no hearts with any player in
     * MCA's own memories -- what talking, a gift or a slight leaves behind -- no possessions, no family MCA would
     * remember, and no transition in their history. Every reading that cannot be made counts against it. (The
     * appearance revision is no evidence either way: it also moves with MCA's own mood.)
     */
    public static boolean disposable(GuardIdentityData.Entry entry, Villager person) {
        return !heartsOnRecord(entry) && entry.pendingHeartPlayers().isEmpty() && entry.journal().isEmpty()
                && !McaBinding.hasHeartsWithAnyone(person) && person.getInventory().isEmpty()
                && !McaBinding.willBeRemembered(person);
    }

    /** Whether the record's own ledger holds non-zero hearts with anybody; a zero snapshot is nobody's standing. */
    private static boolean heartsOnRecord(GuardIdentityData.Entry entry) {
        for (UUID player : entry.knownPlayers()) {
            if (entry.hearts(player) != 0) {
                return true;
            }
        }
        return false;
    }

    /** Each reading behind {@link #disposable}, for diagnostics. */
    public static String disposability(GuardIdentityData.Entry entry, Villager person) {
        return "heartsOnRecord=" + heartsOnRecord(entry) + " pending=" + entry.pendingHeartPlayers().size()
                + " journal=" + entry.journal().size() + " hearts=" + McaBinding.hasHeartsWithAnyone(person)
                + " inventoryEmpty=" + person.getInventory().isEmpty() + " remembered=" + McaBinding.willBeRemembered(person);
    }

    /**
     * The archive of one person: everything MCA saves for the villager, exactly as MCA saves it, with what it
     * is and why it was kept. Server-side only; never sent to a client.
     */
    static CompoundTag archive(Villager person, GuardIdentityData.Entry entry, long now) {
        CompoundTag archive = new CompoundTag();
        archive.putInt("Version", GuardIdentityData.ARCHIVE_VERSION);
        archive.putString("EntityType", EntityType.getKey(person.getType()).toString());
        archive.putUUID("Identity", person.getUUID());
        if (entry.departure() != null) {
            archive.putString("Cause", entry.departure().id());
        }
        archive.putLong("Time", now);
        archive.putInt("Generation", entry.generation());
        archive.putInt("DataVersion", SharedConstants.getCurrentVersion().getDataVersion().getVersion());
        McaBinding.packageRoot().ifPresent(root -> archive.putString("McaLayout", root));
        archive.put("Data", person.saveWithoutId(new CompoundTag()));
        return archive;
    }

    /**
     * Finishes a departure whose person was not loaded when its actor left, now that exactly that person is:
     * once, and only for a person still naming that actor. Waits, without a timer, while it is not loaded.
     */
    static void finishOperation(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Operation operation) {
        Villager person = operation.identity() == null ? null : RecoveryOperations.resolvePerson(server, operation.identity());
        if (person == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        UUID named = GuardProxy.linkedGuardUuid(person);
        GuardIdentityData.Entry entry = data.find(operation.actor());
        if (!person.isAlive()) {
            data.settleOperation(operation, "the person was already gone", now);
            return;
        }
        if (named != null && !named.equals(operation.actor())) {
            data.settleOperation(operation, "the person names another actor now; nothing done", now);
            return;
        }
        if (entry == null || entry.state() != CharacterState.DEPARTED
                || (entry.proxyUuid() != null && !entry.proxyUuid().equals(person.getUUID()))) {
            data.settleOperation(operation, "the record no longer holds this departure; nothing done", now);
            return;
        }
        // Settled first: a person nobody met is forgotten with its record, which a pending operation would keep.
        data.settleOperation(operation, "the departed person loaded and was taken out of the world", now);
        finish(server, data, entry, person, now);
    }

    /**
     * Whether {@code cause} was positively observed on the actor itself at removal time, authorizing
     * {@link #onStaleActor(Mob)} to remove a rollback-stale duplicate. Proxy-side or unexplained
     * records must never delete a still-living actor.
     */
    public static boolean isActorProvenDeparture(DepartureCause cause) {
        return cause == DepartureCause.DESPAWN
                || cause == DepartureCause.PEACEFUL
                || cause == DepartureCause.DEPARTURE;
    }

    /**
     * An actor ticking although its record is terminal: a stale copy saved before the store recorded its end.
     * A departed actor is removed again as a role change -- no death, no loot -- ONLY when its departure was
     * positively observed on the actor itself ({@link #isActorProvenDeparture}). An unexplained departure
     * record never deletes a living actor; instead the record is rehabilitated so the pair can re-associate.
     */
    public static boolean onStaleActor(Mob actor) {
        MinecraftServer server = actor.getServer();
        if (server == null || actor.isRemoved()) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        if (data.isReadOnly() || entry == null) {
            return false;
        }
        if (entry.state() == CharacterState.RELEASED) {
            return CharacterSettlement.resolveStaleActor(actor, entry)
                    || CharacterRedemption.resolveStaleActor(actor, entry);
        }
        if (entry.state() != CharacterState.DEPARTED) {
            return false;
        }
        if (!isActorProvenDeparture(entry.departure())) {
            data.rehabilitateUnexplainedDeparture(entry);
            McaMobCompat.LOGGER.info("{} {} loaded alive after an unexplained departure record; preserving live "
                    + "actor and allowing re-association.", EntityType.getKey(actor.getType()), actor.getUUID());
            return false;
        }
        Villager person = stalePerson(actor, entry);
        if (person != null) {
            CharacterTransitions.unlinkPerson(person);
            person.discard();
        }
        actor.getPersistentData().remove(GuardProxy.KEY_PROXY);
        CharacterTransitions.removeAsRoleChange(actor);
        McaMobCompat.LOGGER.warn("{} {} came back after its departure was recorded (a chunk saved before the store); "
                + "removed again.", EntityType.getKey(actor.getType()), actor.getUUID());
        return true;
    }

    /**
     * A hidden person ticking for an actor whose departure the store recorded and whose archive or forgetting
     * already happened: the stale copy is taken out, never relinked. Answers whether it was.
     */
    public static boolean onStalePerson(Villager person) {
        MinecraftServer server = person.getServer();
        UUID actor = GuardProxy.linkedGuardUuid(person);
        if (server == null || actor == null || person.isRemoved()) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.find(actor);
        if (data.isReadOnly() || entry == null || entry.state() != CharacterState.DEPARTED
                || entry.proxyUuid() != null || data.pendingOperationFor(actor) != null) {
            return false;
        }
        CharacterTransitions.unlinkPerson(person);
        person.discard();
        McaMobCompat.LOGGER.warn("Person {} of departed character {} came back from a stale save; removed again.",
                person.getUUID(), actor);
        return true;
    }

    private static Villager stalePerson(Mob actor, GuardIdentityData.Entry entry) {
        CompoundTag persistent = actor.getPersistentData();
        if (!persistent.hasUUID(GuardProxy.KEY_PROXY) || !(actor.level() instanceof ServerLevel level)) {
            return null;
        }
        UUID id = persistent.getUUID(GuardProxy.KEY_PROXY);
        return level.getEntity(id) instanceof Villager villager && actor.getUUID().equals(GuardProxy.linkedGuardUuid(villager))
                ? villager : null;
    }

    /** Pure disposability predicate for a disowned/standalone helper villager. */
    public static boolean shouldRetireDisownedOrphan(boolean hasHearts, boolean hasInventory,
                                                     boolean willBeRemembered, boolean hasCivilianSnapshot) {
        return !hasHearts && !hasInventory && !willBeRemembered && !hasCivilianSnapshot;
    }

    /**
     * Whether a standalone helper villager carries no player hearts, no inventory, no family-tree
     * history MCA would remember, and no enlisted civilian snapshot.
     */
    public static boolean isPersonDisposable(Villager person) {
        if (person == null) {
            return false;
        }
        return shouldRetireDisownedOrphan(
                McaBinding.hasHeartsWithAnyone(person),
                !person.getInventory().isEmpty(),
                McaBinding.willBeRemembered(person),
                person.getPersistentData().contains(CharacterTransitions.KEY_CIVILIAN));
    }

    /**
     * Whether automatic orphan repair may retire {@code person} without risking loss of player
     * relationships, family links, inventory, or enlisted civilian state.
     */
    public static boolean canRetireConfirmedOrphan(GuardIdentityData.Entry entry, Villager person) {
        if (person == null || person.isRemoved()) {
            return false;
        }
        if (entry != null && person.getUUID().equals(entry.proxyUuid())) {
            if (entry.state() == CharacterState.DECEASED || entry.state().isTerminal()) {
                return true;
            }
            return disposable(entry, person) && !person.getPersistentData().contains(CharacterTransitions.KEY_CIVILIAN);
        }
        return isPersonDisposable(person);
    }

    /**
     * Retires a positively-confirmed orphan helper villager (either a disposable phantom helper left in an
     * older save for a denied spawn, or a disposable helper positively disowned by the store). Never discards
     * a non-disposable helper (with hearts, family history, inventory, or enlisted civilian state) even when
     * {@code entry == null} or {@code entry.proxyUuid()} differs, and never marks a live non-disposable record
     * {@link CharacterState#DEPARTED} from proxy-side evidence alone.
     *
     * @return {@code true} if the helper was retired, {@code false} if preserved or skipped
     */
    public static boolean retireConfirmedOrphan(ServerLevel level, Villager person, GuardIdentityData data,
                                                GuardIdentityData.Entry entry) {
        if (level == null || person == null || person.isRemoved() || data == null || data.isReadOnly()) {
            return false;
        }
        MinecraftServer server = level.getServer();
        long now = level.getGameTime();
        if (entry != null && person.getUUID().equals(entry.proxyUuid())) {
            if (entry.state() == CharacterState.DECEASED) {
                // Deceased records are preserved for sibling queries; only unlink and discard the stale helper.
                ProxyPairs.broadcastRemoval(person, entry);
                if (McaBinding.hasHomeVillage(person)) {
                    McaBinding.leaveHome(person);
                }
                GuardIdentityStore.unlink(server, entry.uuid());
                CharacterTransitions.unlinkPerson(person);
                person.discard();
                return true;
            }
            if (!entry.state().isTerminal()) {
                if (!disposable(entry, person) || person.getPersistentData().contains(CharacterTransitions.KEY_CIVILIAN)) {
                    McaMobCompat.LOGGER.warn("Refusing automatic orphan retirement for non-disposable helper {} "
                                    + "(actor {}, {}); keeping hidden for re-association or /mcamobcompat characters repair.",
                            person.getUUID(), entry.uuid(), disposability(entry, person));
                    return false;
                }
                ProxyPairs.broadcastRemoval(person, entry);
                if (McaBinding.hasHomeVillage(person)) {
                    McaBinding.leaveHome(person);
                }
                GuardIdentityStore.unlink(server, entry.uuid());
                CharacterTransitions.unlinkPerson(person);
                McaBinding.rollbackSpawn(person);
                person.discard();
                data.remove(entry);
                McaMobCompat.debug("Retired disposable confirmed phantom helper {} and removed its record.",
                        person.getUUID());
                return true;
            }
            ProxyPairs.broadcastRemoval(person, entry);
            finish(server, data, entry, person, now);
            return true;
        }
        if (!isPersonDisposable(person)) {
            McaMobCompat.LOGGER.warn("Refusing automatic orphan retirement for non-disposable disowned helper {} "
                            + "(linked actor {}, store entry {}); keeping hidden for re-association or /mcamobcompat characters repair.",
                    person.getUUID(), GuardProxy.linkedGuardUuid(person), entry == null ? "none" : entry.uuid());
            return false;
        }
        if (McaBinding.hasHomeVillage(person)) {
            McaBinding.leaveHome(person);
        }
        CharacterTransitions.unlinkPerson(person);
        McaBinding.rollbackSpawn(person);
        person.discard();
        McaMobCompat.debug("Retired disposable disowned helper villager {}.", person.getUUID());
        return true;
    }
}
