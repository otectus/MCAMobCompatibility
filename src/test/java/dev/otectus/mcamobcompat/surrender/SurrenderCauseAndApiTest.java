package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.api.SurrenderCause;
import dev.otectus.mcamobcompat.api.SurrenderInfo;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurrenderCauseAndApiTest {

    @Test
    void surrenderCauseRoundTripsCanonicalIdsAndAliases() {
        for (SurrenderCause cause : SurrenderCause.values()) {
            assertEquals(cause, SurrenderCause.byId(cause.id()));
            assertEquals(cause, SurrenderCause.byId(cause.name()));
        }
        assertEquals(SurrenderCause.UNARMED_SPAWN, SurrenderCause.byId("unarmed_spawn"));
        assertEquals(SurrenderCause.DISARM, SurrenderCause.byId("disarm"));
        assertEquals(SurrenderCause.RETALIATION_COOLED, SurrenderCause.byId("retaliation_cooled"));
        assertEquals(SurrenderCause.UNKNOWN, SurrenderCause.byId("not_a_real_cause"));
        assertEquals(SurrenderCause.UNKNOWN, SurrenderCause.byId(null));
    }

    @Test
    void surrenderInfoStageHelpersAndDefaults() {
        UUID charId = UUID.randomUUID();
        SurrenderInfo surrendered = new SurrenderInfo(
                Optional.of(charId), "surrendered", "low_health", "", Optional.empty(),
                0, Optional.empty(), false, Optional.empty(), "mcamobcompat:pillagers", "minecraft:pillager", "");
        assertTrue(surrendered.calmSurrendered());
        assertFalse(surrendered.retaliating());
        assertEquals("low_health", surrendered.initialCause());
        assertEquals("minecraft:emerald", surrendered.redemptionItemId());

        SurrenderInfo retaliating = new SurrenderInfo(
                Optional.of(charId), "retaliating", "melee_disarm", "melee_disarm", Optional.empty(),
                2, Optional.of(UUID.randomUUID()), false, Optional.empty(),
                "mcamobcompat:witches", "minecraft:witch", "minecraft:gold_ingot");
        assertFalse(retaliating.calmSurrendered());
        assertTrue(retaliating.retaliating());
        assertEquals(2, retaliating.betrayalCount());
    }
}
