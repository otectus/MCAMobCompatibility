package dev.otectus.mcamobcompat.character;

/**
 * What to do with evidence of a transition that may not have finished, decided without touching the
 * world: pure, and pinned by {@code TransitionRecoveryTest} for every stage.
 *
 * <p><b>The guarantee, stated exactly.</b> A transition runs within one server tick, and Minecraft
 * never saves in the middle of a tick, so a single save is never half a transition. What Minecraft
 * does not do is save everything at once: the store, each entity's chunk and each player's inventory
 * are written at different times, so after an unclean stop they may each be from either side of a
 * transition. This mod therefore never relies on the store alone: the transaction id and the
 * association generation are stamped on both entities, the store is authoritative for which actor is
 * current, and recovery rolls forward wherever both sides agree a commit happened. It does not
 * restore inventories and never refunds or charges on its own: a payment's fate after an unclean stop
 * is not knowable from the world, and a guess would duplicate or delete items.
 */
public final class TransitionRecovery {

    private TransitionRecovery() {
    }

    /** How an entity's stamped generation relates to the store's for the same character. */
    public enum Comparison {
        /** Both name the same association. */
        SAME,
        /** The store moved on (a replacement committed); the entity is a stale actor from an unsaved removal. */
        STORE_NEWER,
        /** The entity saw a commit the store never saved; the store rolls forward to it. */
        ENTITY_NEWER,
        /** The entity carries no stamp, as every entity from before 0.3.0 does. */
        UNSTAMPED
    }

    /** What to do about one pair the store and an entity disagree on. */
    public enum Action {
        /** Nothing is wrong. */
        NONE,
        /** Record the pair the entities agree on: they saw a commit the store lost. */
        ROLL_FORWARD,
        /** Leave this actor alone and unbridged: a newer actor carries the character now. */
        IGNORE_STALE,
        /** Two records want the same person. Preserve both; an operator decides. */
        QUARANTINE
    }

    /**
     * The terminal stage an operator's {@code settle} closes an open transition with: forward if its
     * association was committed, back otherwise. A transition stopped for repair is closed as rolled back
     * with its actor kept: settling it is the operator's decision that nothing more will be done.
     */
    public static TransitionStage settle(TransitionStage open) {
        if (open == null || open.isTerminal()) {
            return open;
        }
        return open.isCommitted() ? TransitionStage.CLEANED : TransitionStage.ROLLED_BACK;
    }

    /** What server start does with one transition it finds open. */
    public enum StartAction {
        /** The association was committed: complete it. */
        ROLL_FORWARD,
        /** An enlistment that did not commit: resolve it from the entities' own stamps as they load. */
        RESOLVE_FROM_ENTITIES,
        /** Stopped for repair on purpose: leave it open for an operator. */
        KEEP_FOR_REPAIR,
        /** Undo the bookkeeping and record what may have changed in the world, for an operator. */
        ROLL_BACK_WITH_REPAIR,
        /** A replacement already moved the record to its new actor: complete it there. */
        ROLL_FORWARD_TO_TARGET,
        /**
         * A transition that changes nothing in the world before its commit (a settlement) and never
         * committed: undone in the store alone, with nothing to repair.
         */
        ROLL_BACK_UNCHANGED
    }

    /**
     * Server start found a transition open. Nothing in the world is touched by this decision; an enlistment
     * that did not commit is never settled by the journal alone, because only the entities can say whether
     * the person was stamped and hidden.
     *
     * @param rekeyed for a host replacement: whether the record is already keyed by its target actor
     */
    public static StartAction atStart(TransitionKind kind, TransitionStage stage, boolean rekeyed) {
        if (stage == null || stage.isTerminal()) {
            return StartAction.ROLL_FORWARD;
        }
        if (stage == TransitionStage.REPAIR_REQUIRED) {
            return StartAction.KEEP_FOR_REPAIR;
        }
        if (stage.isCommitted()) {
            return StartAction.ROLL_FORWARD;
        }
        if (kind == TransitionKind.ENLIST) {
            return StartAction.RESOLVE_FROM_ENTITIES;
        }
        if (kind == TransitionKind.HOST_REPLACEMENT && rekeyed) {
            return StartAction.ROLL_FORWARD_TO_TARGET;
        }
        if (kind == TransitionKind.SETTLE || kind == TransitionKind.REDEEM) {
            return StartAction.ROLL_BACK_UNCHANGED;
        }
        return StartAction.ROLL_BACK_WITH_REPAIR;
    }

    /** What one entity's own stamps say about an enlistment the store could not settle. */
    public enum Evidence {
        /** The entity has not loaded since the operation opened. */
        UNSEEN,
        /** It names its partner with this enlistment's transaction: it saw the commit. */
        COMMITTED,
        /** It exists without that stamp: it was saved before the commit. */
        UNCOMMITTED;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Evidence parse(String id) {
            for (Evidence evidence : values()) {
                if (evidence.id().equals(id)) {
                    return evidence;
                }
            }
            return UNSEEN;
        }
    }

    /** The decision on an enlistment resolved from its entities. */
    public enum Resolution {
        /** Not enough evidence yet: keep waiting for the other entity, unpaired. */
        WAIT,
        /** Both entities saw the commit: the pair is real; commit the pending identity. */
        ROLL_FORWARD,
        /** One of them never saw it: remove the actor as a role change and reveal the person. */
        ROLL_BACK;

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public static Resolution parse(String id) {
            for (Resolution resolution : values()) {
                if (resolution.id().equals(id)) {
                    return resolution;
                }
            }
            return WAIT;
        }
    }

    /**
     * Resolves an interrupted enlistment from both entities' evidence. Idempotent and order-free: actor
     * first, person first or both at once reach the same decision, and a decision once reached is final.
     * A single unstamped entity is proof the commit never reached the world in full, so it rolls back; a
     * roll forward needs both.
     */
    public static Resolution resolveEnlist(Evidence actor, Evidence person) {
        if (actor == Evidence.UNCOMMITTED || person == Evidence.UNCOMMITTED) {
            return Resolution.ROLL_BACK;
        }
        if (actor == Evidence.COMMITTED && person == Evidence.COMMITTED) {
            return Resolution.ROLL_FORWARD;
        }
        return Resolution.WAIT;
    }

    public static Comparison compare(int storeGeneration, int entityGeneration) {
        if (entityGeneration <= 0) {
            return Comparison.UNSTAMPED;
        }
        if (storeGeneration == entityGeneration) {
            return Comparison.SAME;
        }
        return storeGeneration > entityGeneration ? Comparison.STORE_NEWER : Comparison.ENTITY_NEWER;
    }

    /**
     * An actor whose persistent data names an identity, checked against the identity and the store.
     * The identity is the authority on whom it belongs to: it is the person, and it is stamped in the
     * same tick as its actor.
     *
     * @param recordLinksPair     the store has a record keyed by this actor naming this identity
     * @param identityNamesActor  the identity's own persistent data names this actor
     * @param otherRecord         some <em>other</em> actor's record names this identity
     * @param comparison          this actor's stamped generation against that other record's
     */
    public static Action forLinkedActor(boolean recordLinksPair, boolean identityNamesActor, boolean otherRecord,
                                        Comparison comparison) {
        if (recordLinksPair) {
            return Action.NONE;
        }
        if (!identityNamesActor) {
            // The person names some other body: this one is a stale copy from an unsaved removal.
            return Action.IGNORE_STALE;
        }
        if (!otherRecord) {
            return Action.ROLL_FORWARD;
        }
        return comparison == Comparison.ENTITY_NEWER ? Action.ROLL_FORWARD : Action.QUARANTINE;
    }
}
