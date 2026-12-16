package dev.otectus.mcamobcompat.api;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Immutable provenance record for a formerly hostile character that has been redeemed into
 * resident MCA villager life via {@code CharacterRedemption}.
 *
 * @param character       canonical UUID of the preserved MCA villager
 * @param formerActor     UUID of the retired hostile native actor
 * @param formerAdapter   owning adapter id (e.g. {@code mcamobcompat:pillagers})
 * @param formerActorType native entity type id (e.g. {@code minecraft:pillager})
 * @param redeemedBy      UUID of the redeeming player when recorded in the world journal
 * @param redeemedAt      world game time when redemption committed ({@code 0} if unknown)
 * @param transactionId   redemption transaction UUID stamped on the villager
 */
public record RedemptionInfo(
        UUID character,
        UUID formerActor,
        String formerAdapter,
        String formerActorType,
        @Nullable UUID redeemedBy,
        long redeemedAt,
        UUID transactionId) {
}
