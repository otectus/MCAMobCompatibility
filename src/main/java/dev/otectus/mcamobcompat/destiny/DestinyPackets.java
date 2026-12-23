package dev.otectus.mcamobcompat.destiny;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Bounded network message records for server-authoritative MCA Destiny settlement starts.
 *
 * <p>Registered on the existing {@code mcamobcompat:proxy_pair} channel under protocol 5 so both
 * loaders share identical wire semantics and strict version negotiation.
 */
public final class DestinyPackets {

    public static final int MAX_ENTRIES = 128;
    public static final int MAX_STR = 160;
    public static final int MAX_ARGS = 4;

    private DestinyPackets() {
    }

    /** Eligibility status of one destination option as evaluated on the server for this player. */
    public enum Eligibility {
        AVAILABLE,
        CONFIRM_CITIZENSHIP,
        UNAVAILABLE
    }

    /** Lifecycle status sent from server to client after a player submits a choice. */
    public enum StatusKind {
        SEARCHING,
        CONFIRM_REQUIRED,
        COMPLETED,
        FAILED_RETRY,
        CANCELLED
    }

    /** One display entry inside a server {@link Offer}. Coordinates are never sent to clients. */
    public record Entry(
            String token,
            String sourceModId,
            String sourceModName,
            String structureId,
            String dimensionId,
            String labelKey,
            String labelFallback,
            String group,
            String factionId,
            String factionName,
            boolean grantsCitizenship,
            String costSummary,
            Eligibility eligibility,
            String unavailableReasonKey,
            String arrivalHintKey,
            boolean nativeOption) {

        public void encode(FriendlyByteBuf buf) {
            buf.writeUtf(clamp(token), MAX_STR);
            buf.writeUtf(clamp(sourceModId), MAX_STR);
            buf.writeUtf(clamp(sourceModName), MAX_STR);
            buf.writeUtf(clamp(structureId), MAX_STR);
            buf.writeUtf(clamp(dimensionId), MAX_STR);
            buf.writeUtf(clamp(labelKey), MAX_STR);
            buf.writeUtf(clamp(labelFallback), MAX_STR);
            buf.writeUtf(clamp(group), MAX_STR);
            buf.writeUtf(clamp(factionId), MAX_STR);
            buf.writeUtf(clamp(factionName), MAX_STR);
            buf.writeBoolean(grantsCitizenship);
            buf.writeUtf(clamp(costSummary), MAX_STR);
            buf.writeEnum(eligibility == null ? Eligibility.UNAVAILABLE : eligibility);
            buf.writeUtf(clamp(unavailableReasonKey), MAX_STR);
            buf.writeUtf(clamp(arrivalHintKey), MAX_STR);
            buf.writeBoolean(nativeOption);
        }

        public static Entry decode(FriendlyByteBuf buf) {
            return new Entry(
                    buf.readUtf(MAX_STR), buf.readUtf(MAX_STR), buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR), buf.readUtf(MAX_STR), buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR), buf.readUtf(MAX_STR), buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR), buf.readBoolean(), buf.readUtf(MAX_STR),
                    buf.readEnum(Eligibility.class), buf.readUtf(MAX_STR),
                    buf.readUtf(MAX_STR), buf.readBoolean());
        }
    }

    /** S2C: server-scoped Destiny settlement offer for one player session. */
    public record Offer(
            UUID sessionId,
            int catalogRevision,
            long expiresGameTime,
            boolean allowTeleportation,
            boolean allowRandom,
            List<Entry> entries) {

        public Offer {
            entries = entries == null ? List.of() : List.copyOf(entries);
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(sessionId);
            buf.writeVarInt(catalogRevision);
            buf.writeVarLong(expiresGameTime);
            buf.writeBoolean(allowTeleportation);
            buf.writeBoolean(allowRandom);
            int count = Math.min(entries.size(), MAX_ENTRIES);
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                entries.get(i).encode(buf);
            }
        }

        public static Offer decode(FriendlyByteBuf buf) {
            UUID sid = buf.readUUID();
            int rev = buf.readVarInt();
            long exp = buf.readVarLong();
            boolean tp = buf.readBoolean();
            boolean rand = buf.readBoolean();
            int count = buf.readVarInt();
            if (count < 0 || count > MAX_ENTRIES) {
                throw new IllegalArgumentException("Destiny offer entry count out of bounds: " + count);
            }
            List<Entry> list = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                list.add(Entry.decode(buf));
            }
            return new Offer(sid, rev, exp, tp, rand, list);
        }
    }

    /** C2S: player selection or explicit citizenship confirmation bound to session + revision + token. */
    public record Select(
            UUID sessionId,
            int catalogRevision,
            String token,
            String confirmedFaction,
            boolean confirmedCitizenship,
            boolean cancelOrSkip) {

        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(sessionId);
            buf.writeVarInt(catalogRevision);
            buf.writeUtf(clamp(token), MAX_STR);
            buf.writeUtf(clamp(confirmedFaction), MAX_STR);
            buf.writeBoolean(confirmedCitizenship);
            buf.writeBoolean(cancelOrSkip);
        }

        public static Select decode(FriendlyByteBuf buf) {
            return new Select(
                    buf.readUUID(), buf.readVarInt(),
                    buf.readUtf(MAX_STR), buf.readUtf(MAX_STR),
                    buf.readBoolean(), buf.readBoolean());
        }
    }

    /** S2C: search progress, re-confirmation request, completion, or actionable retry feedback. */
    public record Status(
            UUID sessionId,
            StatusKind kind,
            String token,
            String factionId,
            String factionName,
            String costSummary,
            String messageKey,
            List<String> args) {

        public Status {
            args = args == null ? List.of() : List.copyOf(args);
        }

        public void encode(FriendlyByteBuf buf) {
            buf.writeUUID(sessionId);
            buf.writeEnum(kind == null ? StatusKind.FAILED_RETRY : kind);
            buf.writeUtf(clamp(token), MAX_STR);
            buf.writeUtf(clamp(factionId), MAX_STR);
            buf.writeUtf(clamp(factionName), MAX_STR);
            buf.writeUtf(clamp(costSummary), MAX_STR);
            buf.writeUtf(clamp(messageKey), MAX_STR);
            int count = Math.min(args.size(), MAX_ARGS);
            buf.writeVarInt(count);
            for (int i = 0; i < count; i++) {
                buf.writeUtf(clamp(args.get(i)), MAX_STR);
            }
        }

        public static Status decode(FriendlyByteBuf buf) {
            UUID sid = buf.readUUID();
            StatusKind kind = buf.readEnum(StatusKind.class);
            String token = buf.readUtf(MAX_STR);
            String factionId = buf.readUtf(MAX_STR);
            String factionName = buf.readUtf(MAX_STR);
            String costSummary = buf.readUtf(MAX_STR);
            String messageKey = buf.readUtf(MAX_STR);
            int count = buf.readVarInt();
            if (count < 0 || count > MAX_ARGS) {
                throw new IllegalArgumentException("Destiny status args out of bounds: " + count);
            }
            List<String> args = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                args.add(buf.readUtf(MAX_STR));
            }
            return new Status(sid, kind, token, factionId, factionName, costSummary, messageKey, args);
        }
    }

    private static String clamp(String value) {
        if (value == null) return "";
        return value.length() <= MAX_STR ? value : value.substring(0, MAX_STR);
    }
}
