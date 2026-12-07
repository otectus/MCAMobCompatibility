package dev.otectus.mcamobcompat.character;

/**
 * What happens to one command MCA's own handler is about to carry out for a character's person, decided
 * by the actor's adapter for that player at that moment, before anything is consumed or changed.
 *
 * @param kind      the decision
 * @param reasonKey a translation key for a refusal; empty otherwise
 */
public record McaAction(Kind kind, String reasonKey) {

    public enum Kind {
        /** MCA carries it out on the person, exactly as on any villager. */
        MCA,
        /** Refused before MCA runs: nothing is spent and nothing about the person changes. */
        REFUSE,
        /**
         * Refused because only a resident can do it; the player is offered the way to make the person a
         * resident instead, where that is allowed.
         */
        RESIDENT_ONLY,
        /** Carried out on the actor instead: its own merchant screen, never the person's. */
        NATIVE_TRADE,
        /** The person is asked to settle down: the settlement transition, never MCA's own flag change. */
        SETTLE
    }

    public static final McaAction PASS = new McaAction(Kind.MCA, "");

    public McaAction {
        reasonKey = reasonKey == null ? "" : reasonKey;
    }

    public static McaAction refuse(String reasonKey) {
        return new McaAction(Kind.REFUSE, reasonKey);
    }

    public static McaAction residentOnly(String reasonKey) {
        return new McaAction(Kind.RESIDENT_ONLY, reasonKey);
    }

    public static McaAction of(Kind kind) {
        return new McaAction(kind, "");
    }
}
