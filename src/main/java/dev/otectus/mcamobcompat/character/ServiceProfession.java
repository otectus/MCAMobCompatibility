package dev.otectus.mcamobcompat.character;

import java.util.Set;

/**
 * Which MCA profession a character's person carries while it serves -- the profession MCA: Crime and MCA:
 * Reputation read to decide who is law enforcement -- worked out from the role, the person's origin and
 * the server's current policy, every time, so it can never go stale. Pure, and pinned by
 * {@code ServiceProfessionTest}.
 *
 * <p>The person's own profession is never this: it is recorded when an MCA adult enlists, and restored
 * exactly when they go home. While serving, the projection is applied, and re-applied when the policy
 * changes:
 * <ul>
 *   <li>a <b>guard</b> is a village's guard: {@code mca:guard}, always;</li>
 *   <li>a <b>recruit</b> is law enforcement only while {@code [recruits] lawEnforcement} is on
 *       ({@code mca:guard}); otherwise a civilian;</li>
 *   <li>a <b>worker</b> is never law enforcement.</li>
 * </ul>
 * A civilian projection keeps an enlisted person's own profession -- a farmer hired as a worker is still
 * a farmer to MCA -- except a policing one: a former MCA guard or archer serving as a recruit or a worker
 * is not police while serving, and is shown with no profession instead. An adopted actor's new person has
 * no profession of its own to keep. Clothing never depends on any of this.
 */
public final class ServiceProfession {

    public static final String GUARD = "mca:guard";
    public static final String ARCHER = "mca:archer";
    public static final String NONE = "minecraft:none";

    /** MCA's professions that make a person law enforcement. */
    public static final Set<String> POLICING = Set.of(GUARD, ARCHER);

    /** The role kinds this decision distinguishes. */
    public enum Role {
        GUARD,
        RECRUIT,
        WORKER
    }

    private ServiceProfession() {
    }

    /**
     * The profession id a serving person carries now.
     *
     * @param civilianProfession the person's own profession, recorded at enlistment; empty for an adopted actor
     */
    public static String serving(Role role, CharacterOrigin origin, String civilianProfession, boolean lawEnforcement) {
        if (role == Role.GUARD || (role == Role.RECRUIT && lawEnforcement)) {
            return GUARD;
        }
        if (origin != CharacterOrigin.ENLISTED_PERSON || civilianProfession == null || civilianProfession.isBlank()) {
            return NONE;
        }
        return POLICING.contains(civilianProfession) ? NONE : civilianProfession;
    }

    /** Whether a profession id makes its holder law enforcement to MCA and its add-ons. */
    public static boolean policing(String profession) {
        return profession != null && POLICING.contains(profession);
    }
}
