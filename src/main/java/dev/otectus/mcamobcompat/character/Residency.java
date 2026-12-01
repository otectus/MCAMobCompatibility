package dev.otectus.mcamobcompat.character;

import java.util.Locale;

/**
 * How a character's person belongs to the places its actor passes through. Separate from identity: a
 * raider has a name and a face without being one of the village it attacks.
 */
public enum Residency {

    /** An ordinary member of the community it lives in: MCA gives it a home village, as for any villager. */
    RESIDENT,

    /**
     * Passing through: never given a home, a workplace or a village's population, and marked to MCA as
     * temporary so MCA's own residency never takes one either. Can settle by an explicit transition.
     */
    VISITOR,

    /** Belongs to no community at all and never will in its role: a raider. */
    NONE;

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether the person may be given a home village. */
    public boolean seeksHome() {
        return this == RESIDENT;
    }
}
