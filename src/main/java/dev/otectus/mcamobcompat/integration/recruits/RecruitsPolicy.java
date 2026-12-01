package dev.otectus.mcamobcompat.integration.recruits;

import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.Residency;

/**
 * The decisions this mod takes for a Villager Recruits recruit, free of every Minecraft and Recruits type
 * and pinned by {@code RecruitsPolicyTest}. Each one is read from Recruits 1.15.2's own rules
 * ({@code docs/NATIVE_CHARACTER_COMPATIBILITY.md}, "Parity with Guard Villagers") and never adds an order the
 * owner did not give: the stance, ranged fire and protect orders are the owner's, and Recruits' own
 * {@code canAttack} -- owner, protectee, team, ally, treaty, target blacklist, a messenger on its mission --
 * is asked as it stands.
 */
public final class RecruitsPolicy {

    /** Recruits' stances, its {@code getState()}: the owner's standing order for whom to fight. */
    public static final int NEUTRAL = 0;
    public static final int AGGRESSIVE = 1;
    public static final int RAID = 2;
    public static final int PASSIVE = 3;
    /** The stance could not be read. */
    public static final int UNKNOWN = -1;

    private RecruitsPolicy() {
    }

    /** What an add-on asked a person's actor to attack. */
    public enum TargetKind {
        PLAYER,
        /** An MCA villager, or a character's actor standing for one: never a recruit's to attack for an add-on. */
        VILLAGER,
        OTHER
    }

    /**
     * Whether a recruit takes up a threat to an MCA villager -- or a worker -- around it, as a guard is alerted.
     * Never against its stance: a passive recruit is under orders not to fight, and a raiding one is not a
     * defender; never while holding fire; never a noble, which does not fight. A player is a threat only where
     * the server asks for it ({@code againstPlayers}), and never the recruit's own owner. Recruits' own
     * {@code canAttack} decides the rest.
     */
    public static boolean defends(int stance, boolean rangedFire, boolean noble, boolean threatIsPlayer,
                                  boolean againstPlayers, boolean threatIsOwner, boolean nativeCanAttack) {
        if (noble || !rangedFire || (stance != NEUTRAL && stance != AGGRESSIVE)) {
            return false;
        }
        if (threatIsPlayer && (!againstPlayers || threatIsOwner)) {
            return false;
        }
        return nativeCanAttack;
    }

    /**
     * Whether a target an MCA add-on set on a recruit's person -- MCA: Crime's pursuit of a wanted player -- is
     * carried out by the recruit. Only for a recruit the server made law enforcement; a player target only
     * while {@code followAddonTargets} is on; never an MCA villager or a character's actor; never against the
     * recruit's stance or held fire, nor for a noble; never against a player of its own faction or one its
     * faction's diplomacy calls an ally; and only where Recruits' own {@code canAttack} would let it attack.
     * Clearing an order ({@code kind} null) is always accepted.
     */
    public static boolean acceptsAddonTarget(boolean lawEnforcement, boolean followAddonTargets, int stance,
                                             boolean rangedFire, boolean noble, TargetKind kind,
                                             boolean sameFaction, boolean allied, boolean nativeCanAttack) {
        if (!lawEnforcement) {
            return false;
        }
        if (kind == null) {
            return true;
        }
        if (kind == TargetKind.VILLAGER || noble || !rangedFire || stance == PASSIVE || stance == UNKNOWN) {
            return false;
        }
        if (kind == TargetKind.PLAYER && (!followAddonTargets || sameFaction || allied)) {
            return false;
        }
        return nativeCanAttack;
    }

    /**
     * Whether a recruit's own choice of an MCA villager as its target is cancelled, with
     * {@code preventFriendlyFire} on. The owner's raid order stands, and so does any defence: the villager is
     * attacking the recruit, its owner or the one it protects. What is left is joining a fight the owner, or the
     * recruit, started with a villager -- Recruits' "attack what the owner attacks" -- which a guard never does.
     */
    public static boolean vetoesVillagerTarget(boolean preventFriendlyFire, int stance, boolean defence) {
        return preventFriendlyFire && stance != RAID && !defence;
    }

    /**
     * Why a recruit adopted as a character left the world as discarded: Recruits' own despawn of an unowned
     * patrol member (its armed timer has run out to 0), or something nothing showed.
     */
    public static DepartureCause departure(boolean owned, int despawnTimer) {
        return !owned && despawnTimer == 0 ? DepartureCause.DESPAWN : DepartureCause.UNEXPLAINED;
    }

    /**
     * How a recruit's person belongs to the places it passes through. A patrol or caravan member -- unowned,
     * with the despawn timer Recruits arms on one -- is passing through, and takes no home; a hired recruit, or
     * an unowned one that never despawns, is a resident like any villager.
     */
    public static Residency residency(boolean owned, int despawnTimer) {
        return !owned && despawnTimer >= 0 ? Residency.VISITOR : Residency.RESIDENT;
    }
}
