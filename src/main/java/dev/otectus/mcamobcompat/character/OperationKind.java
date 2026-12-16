package dev.otectus.mcamobcompat.character;

import java.util.Locale;

/**
 * The durable recovery work the identity store can owe the world: things that must happen to an
 * entity that is not loaded yet, kept in the store until that entity loads and the work is done, or an
 * operator settles it.
 *
 * <p>An operation is never a timer and never a guess. It records the evidence it was opened on and the
 * decision it reached, and it acts only on an entity whose own stamps agree with that evidence. Plain
 * Java on purpose, so the store and its migration stay unit-testable without Minecraft.
 */
public enum OperationKind {

    /**
     * An enlistment found before its commit after an unclean stop. Decided from the entities' own
     * transaction stamps as they load: both stamped rolls the commit forward; either unstamped rolls the
     * enlistment back, removing the actor as a role change and revealing the person.
     */
    RESOLVE_ENLIST,

    /** An actor's confirmed death whose person was not loaded: MCA's death is applied when it loads. */
    FINISH_DEATH,

    /** An actor carried or moved away from its person (Carry On, a player's vehicle): the person follows. */
    TRANSPORT,

    /** Two records claim one actor or one person. Preserved and reported; an operator decides. */
    QUARANTINE,

    /** An upstream operation changed native state part-way. The actor is kept; an operator decides. */
    REPAIR,

    /**
     * An actor's native departure or despawn was confirmed while its person was not loaded: when that exact
     * person loads, its live identity is archived and taken out of the world, once. Never a death.
     */
    FINISH_DEPARTURE,

    /**
     * A settlement committed in the store, found against entities saved before it: the stale actor is
     * removed as a role change and the person revealed, moving the actor's possessions only when the
     * person's own stamp proves it had not received them.
     */
    RESOLVE_SETTLE,

    /**
     * A redemption committed in the store, found against entities saved before it: the stale hostile actor
     * is removed as a role change and the redeemed person revealed, transferring possessions once if unstamped.
     */
    RESOLVE_REDEEM;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static OperationKind parse(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            return valueOf(id.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            return null;
        }
    }
}
