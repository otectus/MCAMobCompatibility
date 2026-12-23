package dev.otectus.mcamobcompat.destiny;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * Durable world-scoped record for one player's settlement start transaction.
 *
 * <p>Stored in {@code mcamobcompat_settlement_starts} (schema 1), strictly separate from character
 * identity data. Transient details are purged upon {@link Stage#COMPLETED}; the compact durable
 * {@code consumed} marker remains so upgraded or returning players never receive duplicate grants.
 */
public record SettlementStartRecord(
        UUID playerUuid,
        UUID transactionId,
        Stage stage,
        int catalogRevision,
        String providerId,
        String providerVersion,
        String destinationId,
        String confirmedFaction,
        String priorTeamFingerprint,
        String costMode,
        int costDeducted,
        boolean membershipGranted,
        String safeRecoveryDimension,
        BlockPos safeRecoveryPos,
        boolean consumed,
        long updatedGameTime,
        String failureReason) {

    public enum Stage {
        OFFERED,
        LOCATED,
        PREPARED,
        MEMBERSHIP_VERIFIED,
        PLACED,
        COMPLETED,
        RECOVERY_REQUIRED
    }

    public SettlementStartRecord withStage(Stage nextStage, long gameTime, String reason) {
        return new SettlementStartRecord(
                playerUuid, transactionId, nextStage, catalogRevision, providerId, providerVersion,
                destinationId, confirmedFaction, priorTeamFingerprint, costMode, costDeducted,
                membershipGranted, safeRecoveryDimension, safeRecoveryPos,
                nextStage == Stage.COMPLETED || consumed, gameTime, reason == null ? "" : reason);
    }

    public SettlementStartRecord withMembershipGranted(String priorFingerprint, String faction,
                                                       int deducted, long gameTime) {
        return new SettlementStartRecord(
                playerUuid, transactionId, Stage.MEMBERSHIP_VERIFIED, catalogRevision, providerId, providerVersion,
                destinationId, faction == null ? "" : faction,
                priorFingerprint == null ? "" : priorFingerprint,
                costMode, deducted, true, safeRecoveryDimension, safeRecoveryPos,
                consumed, gameTime, "");
    }

    /** Purges transient fields after completion while keeping the durable consumed marker. */
    public SettlementStartRecord compactCompleted(long gameTime) {
        return new SettlementStartRecord(
                playerUuid, transactionId, Stage.COMPLETED, catalogRevision, providerId, providerVersion,
                destinationId, confirmedFaction, "", costMode, 0,
                membershipGranted, "", null, true, gameTime, "");
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("Player", playerUuid);
        if (transactionId != null) tag.putUUID("Tx", transactionId);
        tag.putString("Stage", stage.name());
        tag.putInt("CatalogRev", catalogRevision);
        if (!providerId.isEmpty()) tag.putString("Provider", providerId);
        if (!providerVersion.isEmpty()) tag.putString("ProviderVer", providerVersion);
        if (!destinationId.isEmpty()) tag.putString("Dest", destinationId);
        if (!confirmedFaction.isEmpty()) tag.putString("Faction", confirmedFaction);
        if (!priorTeamFingerprint.isEmpty()) tag.putString("PriorTeam", priorTeamFingerprint);
        if (!costMode.isEmpty()) tag.putString("CostMode", costMode);
        if (costDeducted > 0) tag.putInt("CostDeducted", costDeducted);
        if (membershipGranted) tag.putBoolean("MembershipGranted", true);
        if (!safeRecoveryDimension.isEmpty()) tag.putString("RecoveryDim", safeRecoveryDimension);
        if (safeRecoveryPos != null) {
            tag.putInt("RecX", safeRecoveryPos.getX());
            tag.putInt("RecY", safeRecoveryPos.getY());
            tag.putInt("RecZ", safeRecoveryPos.getZ());
        }
        tag.putBoolean("Consumed", consumed);
        tag.putLong("Updated", updatedGameTime);
        if (!failureReason.isEmpty()) tag.putString("Failure", failureReason);
        return tag;
    }

    public static SettlementStartRecord fromNbt(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("Player")) {
            return null;
        }
        UUID player = tag.getUUID("Player");
        UUID tx = tag.hasUUID("Tx") ? tag.getUUID("Tx") : null;
        Stage stage;
        try {
            stage = Stage.valueOf(tag.getString("Stage"));
        } catch (IllegalArgumentException ex) {
            stage = Stage.RECOVERY_REQUIRED;
        }
        BlockPos recPos = tag.contains("RecX")
                ? new BlockPos(tag.getInt("RecX"), tag.getInt("RecY"), tag.getInt("RecZ"))
                : null;
        return new SettlementStartRecord(
                player, tx, stage, tag.getInt("CatalogRev"),
                tag.getString("Provider"), tag.getString("ProviderVer"),
                tag.getString("Dest"), tag.getString("Faction"),
                tag.getString("PriorTeam"), tag.getString("CostMode"),
                tag.getInt("CostDeducted"), tag.getBoolean("MembershipGranted"),
                tag.getString("RecoveryDim"), recPos,
                tag.getBoolean("Consumed"), tag.getLong("Updated"),
                tag.getString("Failure"));
    }

    public static SettlementStartRecord initial(UUID playerUuid, UUID txId, int catalogRevision,
                                                String providerId, String providerVersion,
                                                String destinationId, String confirmedFaction,
                                                String priorFingerprint, String costMode,
                                                ResourceLocation recoveryDim, BlockPos recoveryPos,
                                                long gameTime) {
        return new SettlementStartRecord(
                playerUuid, txId, Stage.PREPARED, catalogRevision,
                providerId == null ? "" : providerId,
                providerVersion == null ? "" : providerVersion,
                destinationId == null ? "" : destinationId,
                confirmedFaction == null ? "" : confirmedFaction,
                priorFingerprint == null ? "" : priorFingerprint,
                costMode == null ? "" : costMode,
                0, false,
                recoveryDim == null ? "" : recoveryDim.toString(),
                recoveryPos, false, gameTime, "");
    }
}
