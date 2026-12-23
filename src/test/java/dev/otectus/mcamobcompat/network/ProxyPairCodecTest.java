package dev.otectus.mcamobcompat.network;

import dev.otectus.mcamobcompat.McaMobCompat;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the association message's wire shape, protocol 2, and the order the client accepts it in. The
 * client matches an identity and its actor on both UUID and runtime id, so every field has to come
 * back exactly; a change here also needs {@code ProxyPairs.PROTOCOL} bumped (protocol 2 since 0.3.0).
 */
class ProxyPairCodecTest {

    private static final ResourceLocation OVERWORLD = McaMobCompat.location("minecraft", "overworld");

    private static ProxyPairs.Pair pair(UUID proxy, int proxyId, int guardId, int generation,
                                        byte surrenderState, int surrenderSeq, boolean remove) {
        return new ProxyPairs.Pair(proxy, proxy, proxyId, UUID.randomUUID(), guardId, OVERWORLD, generation, 3,
                0b1011, true, true, surrenderState, surrenderSeq, remove);
    }

    private static ProxyPairs.Pair pair(UUID proxy, int proxyId, int guardId, int generation, boolean remove) {
        return pair(proxy, proxyId, guardId, generation, (byte) 0, 0, remove);
    }

    @Test
    void everyFieldSurvivesTheRoundTrip() {
        ProxyPairs.Pair sent = new ProxyPairs.Pair(UUID.randomUUID(), UUID.randomUUID(), 4242, UUID.randomUUID(), 17,
                OVERWORLD, 5, 9, 0x1FFF, true, false, (byte) 1, 7, false);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        sent.encode(buffer);
        ProxyPairs.Pair received = ProxyPairs.Pair.decode(buffer);
        assertEquals(sent, received);
        assertFalse(buffer.isReadable(), "Nothing may be left over for the next message.");
    }

    @Test
    void aRemovalKeepsItsIdentity() {
        ProxyPairs.Pair removal = pair(UUID.randomUUID(), 1, 2, 1, true);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        removal.encode(buffer);
        assertEquals(removal, ProxyPairs.Pair.decode(buffer));
    }

    @Test
    void anOlderGenerationOrSurrenderSequenceNeverReplacesANewerOne() {
        UUID proxy = UUID.randomUUID();
        ProxyPairs.Pair promoted = pair(proxy, 10, 21, 2, (byte) 1, 5, false);
        ProxyPairs.Pair stale = pair(proxy, 10, 20, 1, (byte) 2, 99, false);
        ProxyPairs.Pair staleSeq = pair(proxy, 10, 21, 2, (byte) 0, 4, false);
        ProxyPairs.Pair newerSeq = pair(proxy, 10, 21, 2, (byte) 2, 6, false);
        assertFalse(ProxyPairs.Pair.supersedes(promoted, stale), "A promotion's old association arrived late and won.");
        assertFalse(ProxyPairs.Pair.supersedes(promoted, staleSeq), "An older surrender sequence overwrote newer state.");
        assertTrue(ProxyPairs.Pair.supersedes(promoted, newerSeq), "A newer surrender sequence update was rejected.");
        assertTrue(ProxyPairs.Pair.supersedes(stale, promoted));
        assertTrue(ProxyPairs.Pair.supersedes(promoted, pair(proxy, 10, 21, 2, (byte) 1, 5, false)), "A revision update was refused.");
    }

    @Test
    void aRemovalRetractsOnlyTheExactIdsItNames() {
        UUID proxy = UUID.randomUUID();
        ProxyPairs.Pair held = pair(proxy, 10, 21, 2, false);
        assertFalse(ProxyPairs.Pair.supersedes(held, pair(proxy, 11, 21, 2, true)), "A reused runtime id retracted a live pair.");
        assertTrue(ProxyPairs.Pair.supersedes(held, pair(proxy, 10, 21, 2, true)));
        assertFalse(ProxyPairs.Pair.supersedes(null, pair(proxy, 10, 21, 2, true)), "A removal of nothing stored something.");
    }

    @Test
    void capabilitiesSurviveAsAMask() {
        java.util.Set<dev.otectus.mcamobcompat.character.Capability> set =
                java.util.EnumSet.of(dev.otectus.mcamobcompat.character.Capability.IDENTITY,
                        dev.otectus.mcamobcompat.character.Capability.LAW_ENFORCEMENT);
        assertEquals(set, dev.otectus.mcamobcompat.character.Capability.fromMask(
                dev.otectus.mcamobcompat.character.Capability.mask(set)));
    }

    @Test
    void thePolicySurvivesTheRoundTripAndIsBounded() {
        java.util.Map<String, Integer> adapters = new java.util.LinkedHashMap<>();
        adapters.put("mcamobcompat:pillagers",
                ProxyPairs.Policy.BRIDGES | ProxyPairs.Policy.ROUTES | ProxyPairs.Policy.ROLE_OUTFITS | ProxyPairs.Policy.CARRY_ON);
        adapters.put("mcamobcompat:witches",
                ProxyPairs.Policy.BRIDGES | ProxyPairs.Policy.MCA_APPEARANCE | ProxyPairs.Policy.SPECIAL_MOBS_WITCHES);
        adapters.put("mcamobcompat:wandering_traders", 0);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        new ProxyPairs.Policy(adapters, false, "minecraft:gold_ingot").encode(buffer);
        ProxyPairs.Policy decoded = ProxyPairs.Policy.decode(buffer);
        assertEquals(adapters, decoded.adapters());
        assertFalse(decoded.surrenderEnabled());
        assertEquals("minecraft:gold_ingot", decoded.redemptionItem());
        assertEquals(0, decoded.flags("mcamobcompat:wandering_traders"), "A switched-off integration is known, not unknown.");
        assertEquals(null, decoded.flags("mcamobcompat:unknown"));

        FriendlyByteBuf oversized = new FriendlyByteBuf(Unpooled.buffer());
        oversized.writeVarInt(ProxyPairs.POLICY_LIMIT + 1);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ProxyPairs.Policy.decode(oversized), "A server cannot make a client allocate without bound.");
    }

    @Test
    void protocolFiveIsRequiredOnBothSides() {
        assertEquals("5", ProxyPairs.PROTOCOL, "Destiny settlement start packets bumped the channel to protocol 5.");
    }

    @Test
    void destinyPacketsSurviveRoundTripAndEnforceBounds() {
        java.util.UUID sid = java.util.UUID.randomUUID();
        var entry = new dev.otectus.mcamobcompat.destiny.DestinyPackets.Entry(
                "m_1", "valarian_conquest", "Valarian Conquest",
                "valarian_conquest:burgundian_castle", "minecraft:overworld",
                "destiny.mcamobcompat.valarian.burgundian_castle", "Burgundian Castle",
                "valarian_conquest", "Burgundians", "Burgundians", true,
                "Free starter citizenship",
                dev.otectus.mcamobcompat.destiny.DestinyPackets.Eligibility.CONFIRM_CITIZENSHIP,
                "", "destiny.mcamobcompat.arrival.entrance", false);
        var offer = new dev.otectus.mcamobcompat.destiny.DestinyPackets.Offer(
                sid, 3, 12000L, true, false, java.util.List.of(entry));
        FriendlyByteBuf ob = new FriendlyByteBuf(Unpooled.buffer());
        offer.encode(ob);
        assertEquals(offer, dev.otectus.mcamobcompat.destiny.DestinyPackets.Offer.decode(ob));
        assertFalse(ob.isReadable());

        var select = new dev.otectus.mcamobcompat.destiny.DestinyPackets.Select(
                sid, 3, "m_1", "Burgundians", true, false);
        FriendlyByteBuf sb = new FriendlyByteBuf(Unpooled.buffer());
        select.encode(sb);
        assertEquals(select, dev.otectus.mcamobcompat.destiny.DestinyPackets.Select.decode(sb));
        assertFalse(sb.isReadable());

        var status = new dev.otectus.mcamobcompat.destiny.DestinyPackets.Status(
                sid, dev.otectus.mcamobcompat.destiny.DestinyPackets.StatusKind.CONFIRM_REQUIRED,
                "m_1", "Burgundians", "Burgundians", "Free starter citizenship",
                "message.mcamobcompat.starts.confirm_required", java.util.List.of("Burgundians"));
        FriendlyByteBuf stb = new FriendlyByteBuf(Unpooled.buffer());
        status.encode(stb);
        assertEquals(status, dev.otectus.mcamobcompat.destiny.DestinyPackets.Status.decode(stb));
        assertFalse(stb.isReadable());

        FriendlyByteBuf oversized = new FriendlyByteBuf(Unpooled.buffer());
        oversized.writeUUID(sid);
        oversized.writeVarInt(1);
        oversized.writeVarLong(10L);
        oversized.writeBoolean(true);
        oversized.writeBoolean(false);
        oversized.writeVarInt(dev.otectus.mcamobcompat.destiny.DestinyPackets.MAX_ENTRIES + 1);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> dev.otectus.mcamobcompat.destiny.DestinyPackets.Offer.decode(oversized));
    }

    @Test
    void vineryWinemakerPolicyFlagIsDistinctAndSurvivesRoundTrip() {
        int traderFlags = ProxyPairs.Policy.BRIDGES | ProxyPairs.Policy.ROUTES
                | ProxyPairs.Policy.CARRY_ON | ProxyPairs.Policy.MCA_APPEARANCE
                | ProxyPairs.Policy.VINERY_WINEMAKERS;
        assertEquals(64, ProxyPairs.Policy.VINERY_WINEMAKERS);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        new ProxyPairs.Policy(java.util.Map.of("mcamobcompat:wandering_traders", traderFlags)).encode(buffer);
        ProxyPairs.Policy decoded = ProxyPairs.Policy.decode(buffer);
        assertEquals(traderFlags, decoded.flags("mcamobcompat:wandering_traders"));
        assertFalse((decoded.flags("mcamobcompat:wandering_traders") & ProxyPairs.Policy.ROLE_OUTFITS) != 0);
    }

    @Test
    void surrenderDialoguePolicyFlagIsDistinctAndSurvivesRoundTrip() {
        int illagerFlags = ProxyPairs.Policy.BRIDGES | ProxyPairs.Policy.ROUTES
                | ProxyPairs.Policy.MCA_APPEARANCE | ProxyPairs.Policy.SURRENDER_DIALOGUE;
        assertEquals(128, ProxyPairs.Policy.SURRENDER_DIALOGUE);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        new ProxyPairs.Policy(java.util.Map.of("mcamobcompat:pillagers", illagerFlags), true, "minecraft:emerald")
                .encode(buffer);
        ProxyPairs.Policy decoded = ProxyPairs.Policy.decode(buffer);
        assertEquals(illagerFlags, decoded.flags("mcamobcompat:pillagers"));
        assertTrue((decoded.flags("mcamobcompat:pillagers") & ProxyPairs.Policy.SURRENDER_DIALOGUE) != 0);
    }

}
