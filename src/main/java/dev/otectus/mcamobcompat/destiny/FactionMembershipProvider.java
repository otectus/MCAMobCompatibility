package dev.otectus.mcamobcompat.destiny;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.Optional;

/**
 * Narrow server-side contract for faction membership providers participating in safe settlement starts.
 *
 * <p>Datapacks may reference an approved provider id and constrain an expected faction, but may never
 * implement new privilege-granting logic or declare arbitrary teams safe.
 */
public interface FactionMembershipProvider {

    /** Stable provider identifier (e.g. {@code "valarian_conquest"}). */
    String providerId();

    /** Human-readable provider display name. */
    String displayName();

    /** Whether the backing mod and bindings are currently loaded and verified on this server. */
    boolean isAvailable();

    /** Precise reason why this provider is unavailable, or empty when operational. */
    Optional<String> unavailableReason();

    /** Whether {@code structureId} is a known faction-controlled or hostile settlement owned by this provider. */
    boolean ownsStructure(ResourceLocation structureId);

    /** Returns the verified static faction id for {@code structureId}, if one exists. */
    Optional<String> staticFaction(ResourceLocation structureId);

    /** Resolves controlling faction for a concrete structure start (dynamic live state wins over static worldgen). */
    OwnerResolution resolveOwner(ServerLevel level, StructureStart start, ResourceLocation structureId, BlockPos center);

    /** Reads authoritative membership state for {@code player} without mutating anything. */
    PlayerMembership inspect(ServerPlayer player);

    /** Computes a dry-run preview of starting in {@code factionId} for {@code player}. No mutations. */
    MembershipPreview preview(ServerPlayer player, String factionId, boolean firstStartEligible);

    /** Executes the proven native server transition once under authorized starter terms. */
    JoinReceipt joinStarter(ServerPlayer player, String factionId, ValarianStartCost costMode);

    /** Reads back authoritative membership and verifies live defender targeting predicates around {@code landing}. */
    VerifyResult verify(ServerPlayer player, String factionId, ServerLevel level, BlockPos landing);

    /** Recovers from an interrupted transaction without blindly re-running charges or overwriting later changes. */
    ReconcileResult reconcile(SettlementStartRecord record, ServerPlayer player, boolean allowUndo);

    enum OwnerKind {
        CONTROLLED,
        NEUTRAL,
        HOSTILE_UNJOINABLE,
        AMBIGUOUS,
        UNAVAILABLE
    }

    record OwnerResolution(OwnerKind kind, String factionId, String displayName, String evidence) {
        public static OwnerResolution controlled(String factionId, String displayName, String evidence) {
            return new OwnerResolution(OwnerKind.CONTROLLED, factionId, displayName, evidence);
        }

        public static OwnerResolution neutral(String evidence) {
            return new OwnerResolution(OwnerKind.NEUTRAL, "", "", evidence);
        }

        public static OwnerResolution hostile(String factionId, String evidence) {
            return new OwnerResolution(OwnerKind.HOSTILE_UNJOINABLE, factionId, factionId, evidence);
        }

        public static OwnerResolution ambiguous(String evidence) {
            return new OwnerResolution(OwnerKind.AMBIGUOUS, "", "", evidence);
        }

        public static OwnerResolution unavailable(String evidence) {
            return new OwnerResolution(OwnerKind.UNAVAILABLE, "", "", evidence);
        }
    }

    enum MembershipKind {
        UNALIGNED,
        MEMBER,
        HOSTILE_FACTION,
        EXTERNAL_TEAM
    }

    record PlayerMembership(MembershipKind kind, String teamName, String fingerprint) {
    }

    enum PreviewOutcome {
        ALREADY_CITIZEN,
        MAY_JOIN_FREE,
        MAY_JOIN_PAID,
        BLOCKED_POLICY,
        BLOCKED_CONFLICT,
        BLOCKED_FUNDS,
        BLOCKED_NOT_FIRST_START,
        UNCERTAIN,
        UNAVAILABLE
    }

    record MembershipPreview(PreviewOutcome outcome, String factionId, String factionDisplayName,
                             boolean grantsCitizenship, String costSummary, String reasonKey, String detail) {

        public boolean playable() {
            return outcome == PreviewOutcome.ALREADY_CITIZEN
                    || outcome == PreviewOutcome.MAY_JOIN_FREE
                    || outcome == PreviewOutcome.MAY_JOIN_PAID;
        }
    }

    record JoinReceipt(boolean success, boolean mutated, String priorTeam, String grantedFaction,
                       String costSummary, int costAmountDeducted, String errorKey, String detail) {

        public static JoinReceipt ok(boolean mutated, String priorTeam, String grantedFaction,
                                     String costSummary, int costAmountDeducted) {
            return new JoinReceipt(true, mutated, priorTeam == null ? "" : priorTeam,
                    grantedFaction == null ? "" : grantedFaction,
                    costSummary == null ? "" : costSummary, costAmountDeducted, "", "");
        }

        public static JoinReceipt fail(String errorKey, String detail) {
            return new JoinReceipt(false, false, "", "", "", 0, errorKey, detail == null ? "" : detail);
        }
    }

    record VerifyResult(boolean safe, boolean membershipConfirmed, int friendlyDefendersChecked,
                        int hostileDefendersFound, String reasonKey, String detail) {

        public static VerifyResult ok(int friendlyDefendersChecked) {
            return new VerifyResult(true, true, friendlyDefendersChecked, 0, "", "");
        }

        public static VerifyResult fail(boolean membershipConfirmed, int friendly, int hostile,
                                        String reasonKey, String detail) {
            return new VerifyResult(false, membershipConfirmed, friendly, hostile, reasonKey, detail);
        }
    }

    record ReconcileResult(boolean resolved, boolean reverted, boolean retainedMembership, String summary) {
    }
}
