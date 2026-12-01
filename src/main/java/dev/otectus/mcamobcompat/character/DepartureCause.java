package dev.otectus.mcamobcompat.character;

import java.util.Locale;

/**
 * Why an actor left the world for good without dying, as far as the evidence at its removal shows. A
 * removal is never labelled natural travel by default: {@link #UNEXPLAINED} is what anything else is.
 */
public enum DepartureCause {

    /** A Wandering Trader's own timer ran out and it left, as vanilla traders do. */
    DEPARTURE,

    /** A hostile mob's ordinary despawn: far from every player, or after its idle chance. */
    DESPAWN,

    /** Removed because the difficulty is Peaceful. */
    PEACEFUL,

    /** Discarded by a command or another mod; nothing showed it was the native mob's own departure. */
    UNEXPLAINED;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static DepartureCause parse(String id) {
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
