package dev.otectus.mcamobcompat.combat;

/**
 * The crossfire decision, free of every Minecraft type and pinned by {@code CombatPolicyTest}: whether a
 * hit between two non-player combatants, or a combatant and a civilian, lands.
 *
 * <p><b>What it protects.</b> Accidental hits between allies -- a bowman's arrow through its own side, an
 * MCA archer's through a friendly recruit -- and incidental hits on neutral civilians -- an MCA villager or
 * a worker standing between a soldier and its quarry. <b>What it never protects.</b> A party at war with the
 * attacker (Recruits' diplomacy says {@code ENEMY}), the attacker's own deliberate target (an attack order),
 * anybody hitting back in self-defence, and anything a player or a hostile mob does: players answer to MCA's
 * and its add-ons' own justice, and monsters are monsters. Nobody becomes invulnerable by being in a team.
 *
 * <p><b>When hostility cannot be read</b> -- no diplomacy binding, no teams -- the relation is
 * {@link Relation#UNKNOWN}, and the conservative rule applies: same owner is still known to be allied, a
 * neutral civilian is still protected from incidental hits, and nothing else is assumed. Every recruit is
 * never treated as friendly by default.
 */
public final class CombatPolicy {

    private CombatPolicy() {
    }

    /** What an entity is, for this decision. */
    public enum Kind {
        /** A native NPC with an adapter that fights: a recruit, a guard (bridged or not). */
        NATIVE_COMBATANT,
        /** A native NPC with an adapter that does not fight: a worker. */
        NATIVE_CIVILIAN,
        /** An MCA villager with MCA's guard or archer profession, or one in a fight. */
        MCA_COMBATANT,
        /** Any other MCA villager. */
        MCA_CIVILIAN,
        PLAYER,
        /** Anything else: monsters, animals, other mods' mobs. */
        OTHER;

        public boolean npc() {
            return this != PLAYER && this != OTHER;
        }

        public boolean civilian() {
            return this == NATIVE_CIVILIAN || this == MCA_CIVILIAN;
        }
    }

    /** How the two parties stand. */
    public enum Relation {
        /** Same owner, same team, or factions Recruits says are allied. */
        ALLY,
        /** Known, and neither allied nor at war. */
        NEUTRAL,
        /** At war: Recruits' diplomacy says ENEMY. */
        ENEMY,
        /** Cannot be determined on this installation. */
        UNKNOWN
    }

    /** The options, from the SERVER spec's {@code [combat]} section. */
    public record Options(boolean protectAlliedFire, boolean protectNeutralCivilians) {
    }

    /**
     * Whether this hit is protected -- cancelled before it lands.
     *
     * @param attacker   what dealt the hit (a projectile's shooter, an identity's actor)
     * @param victim     what it landed on (an identity's actor)
     * @param relation   how they stand
     * @param deliberate the victim is the attacker's own current target
     * @param selfDefence the victim is currently targeting the attacker
     */
    public static boolean protects(Kind attacker, Kind victim, Relation relation, boolean deliberate,
                                   boolean selfDefence, Options options) {
        if (attacker == null || victim == null || relation == null || options == null) {
            return false;
        }
        // Only an NPC's hit on an NPC is crossfire. Players and monsters are outside this decision.
        if (!attacker.npc() || !victim.npc() || attacker.civilian()) {
            return false;
        }
        if (relation == Relation.ENEMY || deliberate || selfDefence) {
            return false;
        }
        if (relation == Relation.ALLY) {
            return options.protectAlliedFire();
        }
        // Neutral or unknown: a civilian is protected from an incidental hit; a neutral combatant is not
        // protected, since nobody declared anything about it either way.
        return victim.civilian() && options.protectNeutralCivilians();
    }

    /**
     * Whether a hit that lands counts, to MCA and its add-ons, as an assault on the victim's person: never
     * in a war (the relation is ENEMY), never in self-defence, otherwise yes. Protected hits never land, so
     * they never reach this question.
     */
    public static boolean socialConsequences(Relation relation, boolean selfDefence) {
        return relation != Relation.ENEMY && !selfDefence;
    }
}
