package dev.otectus.mcamobcompat.api;

import java.util.Optional;
import java.util.UUID;

/**
 * What an MCA add-on needs to know about one native character, read-only and side-free: who it is, what
 * its body is doing in the world, and what may be asked of it. Returned by
 * {@link MobCompatibilityAPI#characterInfo}; a snapshot, never a handle.
 *
 * <p>Standing and lifecycle are separate questions. A Pillager has a person and is still a raider; a
 * departed trader's person is gone from the world without being dead; a character whose integration a
 * server switched off is suspended, not ended. A registry tag never answers any of these.
 *
 * @param character      the canonical character UUID: the MCA person's own UUID once there is one
 * @param actor          the native body's UUID (the record's key; a released character's last body)
 * @param identity       the MCA person's UUID while it is linked, or empty
 * @param adapter        the adapter id, such as {@code mcamobcompat:pillagers}
 * @param actorType      the native body's entity type id
 * @param generation     the association generation: bumped whenever the body is replaced
 * @param standing       what the character is to the people around it
 * @param lifecycle      where the character stands in its life
 * @param lawEnforcement whether MCA and its add-ons should treat the person as law enforcement
 * @param nativeTrading  whether trading means the body's own merchant screen (a wandering trader)
 */
public record CharacterInfo(UUID character, UUID actor, Optional<UUID> identity, String adapter, String actorType,
                            int generation, Standing standing, Lifecycle lifecycle, boolean lawEnforcement,
                            boolean nativeTrading) {

    /** {@link #adapter()} of a Guard Villagers guard (and of another mod's NPC a pack tags as a guard). */
    public static final String GUARD_VILLAGERS = "mcamobcompat:guardvillagers";
    /** {@link #adapter()} of a Villager Recruits recruit, companion or noble. */
    public static final String RECRUITS = "mcamobcompat:recruits";
    /** {@link #adapter()} of a Villager Workers worker. */
    public static final String WORKERS = "mcamobcompat:workers";
    /** {@link #adapter()} of a vanilla Pillager. */
    public static final String PILLAGERS = "mcamobcompat:pillagers";
    /** {@link #adapter()} of a vanilla Witch. */
    public static final String WITCHES = "mcamobcompat:witches";
    /** {@link #adapter()} of a vanilla Wandering Trader. */
    public static final String WANDERING_TRADERS = "mcamobcompat:wandering_traders";

    /** What the character is to the people around it. */
    public enum Standing {
        /** A native NPC in service: a guard, a recruit, a worker. */
        SERVICE,
        /** A hostile native role (a Pillager): never a civilian, a victim to defend, a resident or police. */
        HOSTILE,
        /** Passing through (a Wandering Trader): a peaceful person with no home, work or village. */
        VISITOR,
        /** An ordinary MCA resident whose native role ended (a returned or settled person). */
        RESIDENT
    }

    /** Where the character stands in its life. */
    public enum Lifecycle {
        /** Body and person both linked. */
        ACTIVE,
        /** One half is not loaded or not made yet; nothing is ever assumed about it. */
        WAITING,
        /** The server switched the integration off: kept as it was, inert, resumed unchanged when switched on. */
        SUSPENDED,
        /** The body left the world for good without dying; the person was archived or never met anybody. */
        DEPARTED,
        /** The body died and MCA had the person's death. */
        DECEASED,
        /** The role ended through a transition; the person lives on as an ordinary villager. */
        RELEASED,
        /** Two records conflict; an operator decides. */
        QUARANTINED
    }

    /** Whether the person is a peaceful civilian: not hostile and not law enforcement. */
    public boolean civilian() {
        return standing != Standing.HOSTILE && !lawEnforcement;
    }

    /**
     * Whether an add-on may treat the person as a giver of ordinary civilian quests right now: an active,
     * peaceful resident or visitor. A visitor leaves when its timer runs out, so a quest given by one must
     * expect {@link Lifecycle#DEPARTED}; a hostile role never gives one.
     */
    public boolean questGiver() {
        return lifecycle == Lifecycle.ACTIVE && civilian()
                && (standing == Standing.VISITOR || standing == Standing.RESIDENT || standing == Standing.SERVICE);
    }

    /** Whether MCA's resident-only actions -- home, work, following, marriage -- can be real for the person. */
    public boolean residentActions() {
        return standing == Standing.RESIDENT && lifecycle == Lifecycle.RELEASED;
    }
}
