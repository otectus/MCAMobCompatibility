package dev.otectus.mcamobcompat.character;

import java.util.Locale;

/**
 * Where a character's two halves stand: the native actor that moves and fights, and the real MCA
 * villager that carries the person.
 *
 * <p>A gameplay state, kept apart from the store's read-only and quarantine handling: a record
 * from a newer schema is never given a state at all, and a quarantined record keeps whatever state
 * it had when it was quarantined.
 *
 * <p>Plain Java on purpose, so the store and its migration can be unit-tested without Minecraft.
 */
public enum CharacterState {

    /** Both halves exist and are linked. The normal state. */
    ACTIVE,

    /** The identity exists but its actor is not resolved: unloaded, or gone without a confirmed death. */
    AWAITING_ACTOR,

    /** The actor exists but has no MCA identity yet; one is created only from the actor's own tick. */
    AWAITING_IDENTITY,

    /** A journaled transition is in progress; no other transition may start until it settles. */
    TRANSITIONING,

    /**
     * Legacy: what 0.3.0 wrote for a character whose association ended in a civilian return. Read as
     * {@link #RELEASED}; never written since 0.3.1. Switching an integration off is not a lifecycle state at
     * all -- it is an overlay the adapters report live, so a toggle can never make a departed or dead
     * character look active, nor an active one look gone.
     */
    SUSPENDED,

    /** The actor's death was confirmed and relayed. Kept so siblings can still resolve the name. */
    DECEASED,

    /** The record conflicts with another one. Reported only; the store never assigns it. */
    QUARANTINED,

    /**
     * The association ended through a transition -- a civilian return, a visitor settling down -- and the
     * person lives on as an ordinary MCA villager. Terminal for the record, which is kept for its history.
     */
    RELEASED,

    /**
     * The actor left the world for good without dying: a Wandering Trader's departure, a Pillager's
     * despawn, or a removal this mod could not explain. The person is not dead and never mourned; their
     * live identity is archived and taken out of the world, and the record keeps why. Terminal.
     */
    DEPARTED;

    /** Whether nothing further happens to the record's association: dead, released or departed. */
    public boolean isTerminal() {
        return this == DECEASED || this == RELEASED || this == DEPARTED || this == SUSPENDED;
    }

    /** The persisted form: the lower-case constant name. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Parses a persisted id, or returns {@code fallback} for anything this version does not know. */
    public static CharacterState parse(String id, CharacterState fallback) {
        if (id == null || id.isBlank()) {
            return fallback;
        }
        try {
            CharacterState state = valueOf(id.trim().toUpperCase(Locale.ROOT));
            // 0.3.0 wrote 'suspended' only for a character returned to civilian life.
            return state == SUSPENDED ? RELEASED : state;
        } catch (IllegalArgumentException unknown) {
            return fallback;
        }
    }
}
