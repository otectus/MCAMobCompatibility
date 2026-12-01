package dev.otectus.mcamobcompat.character;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the network and the save files depend on: capability bits keep their ordinals (they are the wire
 * mask), and lifecycle names parse the way every earlier version wrote them.
 */
class CharacterWireTest {

    @Test
    void capabilityBitsNeverMove() {
        Capability[] expected = {Capability.IDENTITY, Capability.MCA_INTERACTION, Capability.MCA_APPEARANCE,
                Capability.EDITOR, Capability.NATIVE_INTERFACE, Capability.FOLLOW, Capability.STAY, Capability.MOVE,
                Capability.ENLIST, Capability.RETURN_TO_CIVILIAN, Capability.HOST_REPLACEMENT, Capability.ADDON_TARGETS,
                Capability.LAW_ENFORCEMENT, Capability.SETTLE};
        for (int i = 0; i < expected.length; i++) {
            assertEquals(i, expected[i].ordinal(), expected[i] + " moved: protocol 2 clients read these bits.");
        }
        assertEquals(expected.length, Capability.values().length, "A new capability is appended, never inserted.");
    }

    @Test
    void theMaskRoundTripsAndIgnoresBitsANewerServerSends() {
        Set<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.NATIVE_INTERFACE, Capability.SETTLE);
        assertEquals(set, Capability.fromMask(Capability.mask(set)));
        assertEquals(set, Capability.fromMask(Capability.mask(set) | (1 << 30)));
    }

    @Test
    void lifecycleNamesParseAsEveryVersionWroteThem() {
        assertEquals(CharacterState.RELEASED, CharacterState.parse("suspended", CharacterState.ACTIVE),
                "0.3.0 wrote 'suspended' for a civilian return.");
        assertEquals(CharacterState.DEPARTED, CharacterState.parse("departed", CharacterState.ACTIVE));
        assertEquals(CharacterState.ACTIVE, CharacterState.parse("from_the_future", CharacterState.ACTIVE));
        assertTrue(CharacterState.DEPARTED.isTerminal());
        assertTrue(CharacterState.RELEASED.isTerminal());
        assertTrue(CharacterState.DECEASED.isTerminal());
        assertFalse(CharacterState.ACTIVE.isTerminal());
        assertFalse(CharacterState.AWAITING_ACTOR.isTerminal(), "An unloaded partner is never assumed gone.");
    }

    @Test
    void departureCausesRoundTrip() {
        for (DepartureCause cause : DepartureCause.values()) {
            assertEquals(cause, DepartureCause.parse(cause.id()));
        }
        assertEquals(null, DepartureCause.parse("teleported"));
    }
}
