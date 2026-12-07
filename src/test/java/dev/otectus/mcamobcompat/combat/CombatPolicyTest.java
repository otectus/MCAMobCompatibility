package dev.otectus.mcamobcompat.combat;

import org.junit.jupiter.api.Test;

import static dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.MCA_CIVILIAN;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.MCA_COMBATANT;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.NATIVE_CIVILIAN;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.NATIVE_COMBATANT;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.OTHER;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.PLAYER;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Relation.ALLY;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Relation.ENEMY;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Relation.NEUTRAL;
import static dev.otectus.mcamobcompat.combat.CombatPolicy.Relation.UNKNOWN;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the crossfire decision ({@link CombatPolicy}): an NPC's accidental hit on an ally, or its incidental hit
 * on a neutral civilian, is cancelled; a war, a deliberate target, self-defence, and anything a player or a
 * monster does always land. A recruit's stray arrow through an MCA villager or a worker is the case it exists for.
 */
class CombatPolicyTest {

    private static final CombatPolicy.Options ON = new CombatPolicy.Options(true, true);
    private static final CombatPolicy.Options OFF = new CombatPolicy.Options(false, false);

    @Test
    void anAlliedOrCivilianStrayHitIsCancelled() {
        assertTrue(CombatPolicy.protects(NATIVE_COMBATANT, MCA_CIVILIAN, ALLY, false, false, ON),
                "A recruit's arrow through a villager of a village it is not fighting");
        assertTrue(CombatPolicy.protects(MCA_COMBATANT, NATIVE_COMBATANT, ALLY, false, false, ON),
                "An MCA archer's arrow through a friendly recruit");
        assertTrue(CombatPolicy.protects(NATIVE_COMBATANT, NATIVE_CIVILIAN, NEUTRAL, false, false, ON),
                "A soldier's stray hit on a neutral worker");
        assertTrue(CombatPolicy.protects(NATIVE_COMBATANT, MCA_CIVILIAN, UNKNOWN, false, false, ON),
                "A civilian stays protected when hostility cannot be read");
    }

    @Test
    void warDeliberateTargetsAndSelfDefenceAlwaysLand() {
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, NATIVE_COMBATANT, ENEMY, false, false, ON));
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, MCA_CIVILIAN, ALLY, true, false, ON),
                "The attacker's own target is no accident: a raid on a village lands");
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, MCA_COMBATANT, ALLY, false, true, ON),
                "Hitting back at whoever attacks you lands");
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, NATIVE_COMBATANT, NEUTRAL, false, false, ON),
                "A neutral combatant is not protected: nobody declared anything about it");
    }

    @Test
    void playersMonstersAndCiviliansAreOutsideCrossfire() {
        assertFalse(CombatPolicy.protects(PLAYER, MCA_CIVILIAN, ALLY, false, false, ON));
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, PLAYER, ALLY, false, false, ON));
        assertFalse(CombatPolicy.protects(OTHER, MCA_CIVILIAN, NEUTRAL, false, false, ON));
        assertFalse(CombatPolicy.protects(NATIVE_CIVILIAN, MCA_CIVILIAN, ALLY, false, false, ON),
                "A civilian's hit is never crossfire");
    }

    @Test
    void theOptionsSwitchEachProtectionOff() {
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, MCA_CIVILIAN, ALLY, false, false, OFF));
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, NATIVE_CIVILIAN, NEUTRAL, false, false, OFF));
        assertFalse(CombatPolicy.protects(NATIVE_COMBATANT, NATIVE_CIVILIAN, NEUTRAL, false, false,
                new CombatPolicy.Options(true, false)));
    }

    @Test
    void aWarOrSelfDefenceIsNoAssault() {
        assertFalse(CombatPolicy.socialConsequences(ENEMY, false));
        assertFalse(CombatPolicy.socialConsequences(ALLY, true));
        assertTrue(CombatPolicy.socialConsequences(NEUTRAL, false));
        assertTrue(CombatPolicy.socialConsequences(UNKNOWN, false));
    }
}
