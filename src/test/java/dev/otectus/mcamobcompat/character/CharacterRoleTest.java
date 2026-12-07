package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CharacterRoleTest {

    @Test
    void mapsNativeEntityTypesToRolesAndLeavesVanillaOut() {
        assertEquals(CharacterRole.GUARD, CharacterRole.of(McaMobCompat.location("guardvillagers", "guard")));
        assertNull(CharacterRole.of("guardvillagers", "other"));
        assertEquals(CharacterRole.RECRUIT, CharacterRole.of("recruits", "bowman"));
        assertEquals(CharacterRole.NOBLE, CharacterRole.of("recruits", "villager_noble"));
        assertEquals(CharacterRole.WORKER, CharacterRole.of("workers", "farmer"));
        assertEquals(CharacterRole.COOK, CharacterRole.of("workers", "cook"));
        assertNull(CharacterRole.of("minecraft", "pillager"));
        assertNull(CharacterRole.of("minecraft", "witch"));
        assertNull(CharacterRole.of("minecraft", "wandering_trader"));
        assertNull(CharacterRole.of(null));
    }

    @Test
    void parsesIdsCaseInsensitively() {
        assertEquals(CharacterRole.GUARD, CharacterRole.parse(" guard "));
        assertEquals(CharacterRole.RECRUIT, CharacterRole.parse("RECRUIT"));
        assertEquals(CharacterRole.COOK, CharacterRole.parse("cook"));
        assertNull(CharacterRole.parse("witch"));
        assertNull(CharacterRole.parse(null));
    }

    @Test
    void outfitsAreDeterministicAndMatchShippedPaths() {
        UUID id = UUID.fromString("12345678-1234-5678-9abc-def012345678");
        assertFalse(CharacterRole.GUARD.hasOutfit());
        assertNull(CharacterRole.GUARD.outfit(id));
        for (CharacterRole role : new CharacterRole[]{
                CharacterRole.RECRUIT, CharacterRole.NOBLE, CharacterRole.WORKER, CharacterRole.COOK}) {
            assertTrue(role.hasOutfit(), role.id());
            String path = role.outfit(id);
            assertNotNull(path, role.id());
            assertEquals(path, role.outfit(id), "Outfit selection must be deterministic.");
            assertTrue(path.startsWith("mcamobcompat:skins/clothing/" + role.id() + "/"), path);
            assertTrue(path.endsWith(".png"), path);
            assertNull(role.outfit(null));
        }
    }
}
