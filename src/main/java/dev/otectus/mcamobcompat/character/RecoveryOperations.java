package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.event.GuardDamageRelayHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;

import java.util.UUID;

/**
 * The runtime half of recovery: the durable operations {@link GuardIdentityData} keeps, carried out as
 * the entities they are about load.
 *
 * <p><b>Evidence, not timers.</b> Each operation records what it was opened on. It acts only on an
 * entity that is loaded and whose own stamps agree with that evidence, and it records each piece of work
 * as done, so it converges whatever order its entities load in -- actor first, person first, both, or
 * neither for a long time -- and running it again does nothing. Nothing is refunded, charged or restored
 * by guesswork: a payment's fate after an unclean stop is not knowable from the world.
 *
 * <ul>
 *   <li>{@link OperationKind#RESOLVE_ENLIST}: an enlistment that had not committed when the server
 *       stopped. Both entities stamped with its transaction roll it forward; either one without the stamp
 *       rolls it back, removing the actor as a role change and revealing the person with their own flags
 *       and civilian profession.</li>
 *   <li>{@link OperationKind#FINISH_DEATH}: an actor whose death was confirmed while its person was not
 *       loaded. When the person loads, MCA's own death is applied to it once, and the link is released. A
 *       death another mod cancels is not retried, as for any relayed death.</li>
 *   <li>{@link OperationKind#FINISH_DEPARTURE}: an actor that left the world natively while its person was not
 *       loaded; see {@link CharacterDepartures}.</li>
 *   <li>{@link OperationKind#RESOLVE_SETTLE}: possessions a stale actor of a recorded settlement brought back,
 *       handed over only to a person whose own stamp proves it never received them; see
 *       {@link CharacterSettlement}.</li>
 * </ul>
 *
 * <p>Both run from the server tick, once a second, over the store's pending operations, which are few.
 */
public final class RecoveryOperations {

    /** How often pending operations are tried against what is loaded. */
    private static final int INTERVAL = 20;

    private RecoveryOperations() {
    }

    // ------------------------------------------------------------------------------------- at start

    /**
     * Server start: every transition the store still has open is examined. A committed one completes; an
     * enlistment that had not committed becomes an operation decided by its entities; one stopped for
     * repair stays open for an operator; anything else is undone in the store, with a repair record of
     * what may have changed in the world. Nothing in the world is touched here.
     */
    public static void atStart(MinecraftServer server) {
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return;
        }
        for (GuardIdentityData.Entry entry : data.withOpenTransitions()) {
            GuardIdentityData.Transition open = entry.openTransition();
            boolean rekeyed = open.targetActor() != null && open.targetActor().equals(entry.uuid());
            TransitionRecovery.StartAction action = TransitionRecovery.atStart(open.kind(), open.stage(), rekeyed);
            long time = open.updated();
            switch (action) {
                case ROLL_FORWARD, ROLL_FORWARD_TO_TARGET -> {
                    if (!open.stage().isCommitted()) {
                        data.advanceTransition(entry, open.id(), TransitionStage.ASSOCIATION_COMMITTED, null, time,
                                "committed at server start: the record had already moved to its new actor", null);
                    }
                    CharacterState nextState = settledState(open.kind(), entry);
                    if (nextState == CharacterState.RELEASED) {
                        GuardIdentityStore.unlink(server, entry.uuid());
                    }
                    data.advanceTransition(entry, open.id(), TransitionStage.CLEANED, null, time,
                            "settled at server start from " + open.stage().id(), nextState);
                }
                case KEEP_FOR_REPAIR -> McaMobCompat.LOGGER.warn("Character {}: {} transition {} still needs an "
                        + "operator's repair: {}", entry.characterUuid(), open.kind().id(), open.id(), open.note());
                case ROLL_BACK_UNCHANGED -> data.advanceTransition(entry, open.id(), TransitionStage.ROLLED_BACK, null,
                        time, "rolled back at server start: nothing in the world changes before its commit", null);
                case RESOLVE_FROM_ENTITIES -> openResolution(data, entry, open);
                case ROLL_BACK_WITH_REPAIR -> {
                    CompoundTag evidence = new CompoundTag();
                    evidence.putString("Kind", open.kind().id());
                    evidence.putString("Stage", open.stage().id());
                    evidence.put("Receipt", open.receipt());
                    if (open.targetActor() != null) {
                        evidence.putUUID("Target", open.targetActor());
                    }
                    if (open.sourceActor() != null) {
                        evidence.putUUID("Source", open.sourceActor());
                    }
                    data.addOperation(OperationKind.REPAIR, entry.uuid(), entry.characterUuid(), open.id(),
                            entry.generation(), time, "interrupted " + open.kind().id() + " at " + open.stage().id()
                                    + "; possessions and native state may have changed and were not restored", evidence);
                    data.advanceTransition(entry, open.id(), TransitionStage.ROLLED_BACK, null, time,
                            "rolled back at server start from " + open.stage().id() + "; see the repair record",
                            open.kind() == TransitionKind.HOST_REPLACEMENT ? CharacterState.AWAITING_ACTOR : null);
                }
            }
            McaMobCompat.LOGGER.warn("Character {}: {} transition {} was still {} at start: {}.", entry.characterUuid(),
                    open.kind().id(), open.id(), open.stage().id(), action.name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private static CharacterState settledState(TransitionKind kind, GuardIdentityData.Entry entry) {
        return switch (kind) {
            case RETURN_TO_CIVILIAN, SETTLE, REDEEM -> CharacterState.RELEASED;
            case ENLIST, HOST_REPLACEMENT -> entry.proxyUuid() != null ? CharacterState.ACTIVE : null;
        };
    }

    /** Opens the operation that resolves an uncommitted enlistment, once, keeping its evidence. */
    static GuardIdentityData.Operation openResolution(GuardIdentityData data, GuardIdentityData.Entry entry,
                                                      GuardIdentityData.Transition open) {
        GuardIdentityData.Operation existing = data.pendingOperation(OperationKind.RESOLVE_ENLIST, entry.uuid());
        if (existing != null) {
            return existing;
        }
        UUID identity = entry.pendingIdentity() != null ? entry.pendingIdentity()
                : open.identity() != null ? open.identity() : open.sourceActor();
        CompoundTag evidence = new CompoundTag();
        evidence.putString("Decision", TransitionRecovery.Resolution.WAIT.id());
        evidence.putString("ActorEvidence", TransitionRecovery.Evidence.UNSEEN.id());
        evidence.putString("PersonEvidence", TransitionRecovery.Evidence.UNSEEN.id());
        evidence.put("Receipt", open.receipt());
        evidence.putString("CivilianProfession", entry.civilianProfession());
        evidence.put("CivilianFlags", entry.civilianState());
        if (open.player() != null) {
            evidence.putUUID("Player", open.player());
        }
        return data.addOperation(OperationKind.RESOLVE_ENLIST, entry.uuid(), identity, open.id(), entry.generation(),
                open.updated(), "enlistment interrupted before its commit", evidence);
    }

    // ---------------------------------------------------------------------------------- every second

    /** Tries every pending operation against what is loaded. Server thread, from the tick's end. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % INTERVAL != 0) {
            return;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return;
        }
        for (GuardIdentityData.Operation operation : data.pendingOperations()) {
            try {
                switch (operation.kind()) {
                    case RESOLVE_ENLIST -> resolveEnlist(server, data, operation);
                    case FINISH_DEATH -> finishDeath(server, data, operation);
                    case TRANSPORT -> CharacterTransport.tick(server, data, operation);
                    case FINISH_DEPARTURE -> CharacterDepartures.finishOperation(server, data, operation);
                    case RESOLVE_SETTLE -> CharacterSettlement.resolveOperation(server, data, operation);
                    case RESOLVE_REDEEM -> CharacterRedemption.resolveOperation(server, data, operation);
                    default -> {
                    }
                }
            } catch (RuntimeException failure) {
                McaMobCompat.LOGGER.warn("Recovery operation {} ({}) failed this time and stays pending: {}",
                        operation.id(), operation.kind().id(), failure.toString());
            }
        }
    }

    // ------------------------------------------------------------------------- interrupted enlistment

    static void resolveEnlist(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Operation operation) {
        CompoundTag evidence = operation.data();
        Mob actor = GuardIdentityStore.resolveLoaded(server, operation.actor());
        Villager person = operation.identity() == null ? null : resolvePerson(server, operation.identity());
        TransitionRecovery.Evidence actorEvidence = TransitionRecovery.Evidence.parse(evidence.getString("ActorEvidence"));
        TransitionRecovery.Evidence personEvidence = TransitionRecovery.Evidence.parse(evidence.getString("PersonEvidence"));
        boolean changed = false;
        // The first sighting is the evidence: it is the entity as it was saved. Nothing may stamp either
        // entity while the operation decides, because the pair is blocked until it does.
        if (actorEvidence == TransitionRecovery.Evidence.UNSEEN && actor != null) {
            actorEvidence = stamped(actor, GuardProxy.KEY_PROXY, operation.identity(), operation.tx())
                    ? TransitionRecovery.Evidence.COMMITTED : TransitionRecovery.Evidence.UNCOMMITTED;
            evidence.putString("ActorEvidence", actorEvidence.id());
            changed = true;
        }
        if (personEvidence == TransitionRecovery.Evidence.UNSEEN && person != null) {
            personEvidence = stamped(person, GuardProxy.KEY_GUARD, operation.actor(), operation.tx())
                    ? TransitionRecovery.Evidence.COMMITTED : TransitionRecovery.Evidence.UNCOMMITTED;
            evidence.putString("PersonEvidence", personEvidence.id());
            changed = true;
        }
        TransitionRecovery.Resolution decision = TransitionRecovery.Resolution.parse(evidence.getString("Decision"));
        if (decision == TransitionRecovery.Resolution.WAIT) {
            decision = TransitionRecovery.resolveEnlist(actorEvidence, personEvidence);
            if (decision != TransitionRecovery.Resolution.WAIT) {
                evidence.putString("Decision", decision.id());
                changed = true;
                McaMobCompat.LOGGER.warn("Interrupted enlistment {} of person {} into actor {}: actor {}, person {}; {}.",
                        operation.tx(), operation.identity(), operation.actor(), actorEvidence.id(),
                        personEvidence.id(), decision.id().replace('_', ' '));
            }
        }
        long now = server.overworld().getGameTime();
        switch (decision) {
            case WAIT -> {
            }
            case ROLL_FORWARD -> {
                GuardIdentityData.Entry entry = data.find(operation.actor());
                if (entry != null) {
                    if (entry.pendingIdentity() != null) {
                        data.commitPendingIdentity(entry);
                    }
                    GuardIdentityData.Transition open = entry.openTransition();
                    if (open != null && open.kind() == TransitionKind.ENLIST) {
                        data.advanceTransition(entry, open.id(), TransitionStage.ASSOCIATION_COMMITTED, null, now,
                                "both entities carried the commit", null);
                        data.advanceTransition(entry, open.id(), TransitionStage.CLEANED, null, now,
                                "resolved from the entities' stamps", CharacterState.ACTIVE);
                    }
                }
                data.updateOperation(operation, evidence, null, now);
                data.settleOperation(operation, "rolled forward: both entities carried the commit", now);
                return;
            }
            case ROLL_BACK -> {
                if (!evidence.getBoolean("RecordDone")) {
                    GuardIdentityData.Entry entry = data.find(operation.actor());
                    if (entry != null && entry.origin() == CharacterOrigin.ENLISTED_PERSON) {
                        GuardIdentityData.Transition open = entry.openTransition();
                        if (open != null) {
                            data.advanceTransition(entry, open.id(), TransitionStage.ROLLED_BACK, null, now,
                                    "rolled back: an entity was saved before the commit", null);
                        }
                        data.dropPendingIdentity(entry);
                        data.remove(entry);
                    }
                    evidence.putBoolean("RecordDone", true);
                    changed = true;
                }
                if (!evidence.getBoolean("ActorDone") && actor != null) {
                    CharacterTransitions.removeAsRoleChange(actor);
                    evidence.putBoolean("ActorDone", true);
                    changed = true;
                    McaMobCompat.LOGGER.warn("Removed actor {} of an enlistment that never committed. Its hire was not "
                            + "refunded automatically; the receipt is kept in operation {}.", operation.actor(), operation.id());
                }
                if (!evidence.getBoolean("PersonDone") && (person != null
                        || personEvidence == TransitionRecovery.Evidence.UNCOMMITTED)) {
                    if (person != null && operation.actor() != null
                            && operation.actor().equals(GuardProxy.linkedGuardUuid(person))) {
                        revealPerson(person, evidence);
                    }
                    evidence.putBoolean("PersonDone", true);
                    changed = true;
                }
                if (evidence.getBoolean("ActorDone") && evidence.getBoolean("PersonDone")) {
                    data.updateOperation(operation, evidence, null, now);
                    data.settleOperation(operation, "rolled back: actor removed, person revealed", now);
                    return;
                }
            }
        }
        if (changed) {
            data.updateOperation(operation, evidence, null, now);
        }
    }

    /** Whether the entity names its partner with this transaction, in its own persistent data. */
    private static boolean stamped(Entity entity, String linkKey, UUID partner, UUID tx) {
        CompoundTag persistent = entity.getPersistentData();
        return partner != null && persistent.hasUUID(linkKey) && partner.equals(persistent.getUUID(linkKey))
                && (tx == null || (persistent.hasUUID(CharacterTransitions.KEY_TX)
                && tx.equals(persistent.getUUID(CharacterTransitions.KEY_TX))));
    }

    /** Brings back a person an enlistment hid and never committed: their own flags and profession. */
    private static void revealPerson(Villager person, CompoundTag evidence) {
        CompoundTag civilian = person.getPersistentData().getCompound(CharacterTransitions.KEY_CIVILIAN);
        CompoundTag flags = civilian.contains("Flags") ? civilian.getCompound("Flags")
                : evidence.getCompound("CivilianFlags");
        String profession = !civilian.getString("Profession").isEmpty() ? civilian.getString("Profession")
                : evidence.getString("CivilianProfession");
        CharacterTransitions.unlinkPerson(person);
        GuardProxy.reveal(person, flags);
        ResourceLocation id = profession.isEmpty() ? null : ResourceLocation.tryParse(profession);
        if (id != null) {
            CharacterTransitions.restoreProfession(person, id);
        }
    }

    static Villager resolvePerson(MinecraftServer server, UUID identity) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(identity) instanceof Villager villager && !villager.isRemoved()) {
                return villager;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------- deferred death

    /**
     * Records that an actor's confirmed death still has to reach its person, who is not loaded. The
     * killer is kept as evidence -- a player by UUID -- so the death MCA sees is attributed as the relay
     * would have attributed it.
     */
    public static void deferDeath(MinecraftServer server, GuardIdentityData.Entry entry, DamageSource source,
                                  boolean socialConsequences) {
        GuardIdentityData data = GuardIdentityStore.get(server);
        UUID identity = entry.proxyUuid();
        if (data.isReadOnly() || identity == null || data.pendingOperation(OperationKind.FINISH_DEATH, entry.uuid()) != null) {
            return;
        }
        CompoundTag evidence = new CompoundTag();
        Entity killer = source == null ? null : source.getEntity();
        if (socialConsequences && killer instanceof ServerPlayer player) {
            evidence.putUUID("Killer", player.getUUID());
        }
        evidence.putString("DamageType", source == null ? "" : source.getMsgId());
        data.addOperation(OperationKind.FINISH_DEATH, entry.uuid(), identity, entry.lastTransition(), entry.generation(),
                server.overworld().getGameTime(), "actor died while its person was not loaded", evidence);
        McaMobCompat.LOGGER.info("Character {} died while its person was not loaded; MCA's death will be applied when "
                + "the person loads.", entry.characterUuid());
    }

    static void finishDeath(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Operation operation) {
        Villager person = operation.identity() == null ? null : resolvePerson(server, operation.identity());
        if (person == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        if (!person.isAlive()) {
            data.settleOperation(operation, "the person was already dead", now);
            return;
        }
        UUID named = GuardProxy.linkedGuardUuid(person);
        if (named != null && !named.equals(operation.actor())) {
            data.settleOperation(operation, "the person names another actor now; nothing applied", now);
            return;
        }
        CompoundTag evidence = operation.data();
        ServerPlayer killer = evidence.hasUUID("Killer")
                ? server.getPlayerList().getPlayer(evidence.getUUID("Killer")) : null;
        DamageSource source = killer != null ? person.damageSources().playerAttack(killer)
                : person.damageSources().generic();
        GuardIdentityData.Entry owed = data.find(operation.actor());
        NativeCharacterAdapter adapter = owed == null ? null : NativeCharacterAdapters.byId(owed.adapter()).orElse(null);
        if (adapter != null && adapter.hostileRole()) {
            // The same hostile-villager death the relay gives a raider whose person was loaded.
            GuardDamageRelayHandler.markHostileForDeath(person);
        }
        boolean died = GuardDamageRelayHandler.applyDeferredDeath(person, source);
        if (died) {
            GuardIdentityData.Entry entry = data.find(operation.actor());
            if (entry != null && operation.identity().equals(entry.proxyUuid())) {
                GuardIdentityStore.unlink(server, operation.actor());
            }
            data.settleOperation(operation, "MCA's death applied to the person"
                    + (evidence.hasUUID("Killer") && killer == null ? " (the killer was offline: no killer named)" : ""), now);
        } else {
            data.settleOperation(operation, "another mod cancelled the person's death; the link is kept for an operator",
                    now);
            McaMobCompat.LOGGER.warn("The deferred death of person {} was cancelled by another mod; keeping its link.",
                    operation.identity());
        }
    }
}
