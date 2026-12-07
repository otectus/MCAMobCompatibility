package dev.otectus.mcamobcompat.bridge;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Pins the scoreboard tag {@link GuardProxy#TAG_HOSTILE} puts on a hostile character's hidden person.
 *
 * <p>A contract by string with another repository: MCA: Conversations reads the tag by this exact name
 * ({@code compat/mobcompat/MobCompatPersons}) to keep a raider's person out of its greetings, chat replies and
 * attention, and names no class of this mod. The contract is recorded in
 * {@code MCAReputation/docs/FAMILY_COMPATIBILITY.md}, rule 8; renaming the tag means changing that record, this test
 * and Conversations' {@code MobCompatPersonsTest} together, or raiders greet players again without any error.
 */
class HostileTagContractTest {

    @Test
    void theHostileTagIsTheOneMcaConversationsReads() {
        assertEquals("mcamobcompat_hostile", GuardProxy.TAG_HOSTILE, "GuardProxy.TAG_HOSTILE drifted from the tag "
                + "MCA: Conversations reads (MCAReputation/docs/FAMILY_COMPATIBILITY.md, rule 8)");
    }
}
