package dev.otectus.mcamobcompat.destiny;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.valarian.ValarianMembershipProvider;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative coordinator for MCA Destiny safe settlement starts, Valarian starter
 * citizenship commit/verification, raw native Destiny interception, Tensura first-join deferral,
 * and operator recovery.
 *
 * <p>Enforces the §7.3 &amp; §8.3 invariants:
 * <ul>
 *   <li>One opaque player-and-world-scoped session created only from trusted Destiny activation.</li>
 *   <li>Single owner of structure search, citizenship transition, single teleport, and completion.</li>
 *   <li>Raw native {@code DestinyMessage} packets targeting managed or protected castles are
 *       intercepted and validated through the exact same membership/safety pipeline.</li>
 *   <li>Commit order: {@code OFFERED -> LOCATED -> PREPARED -> MEMBERSHIP_VERIFIED -> PLACED -> COMPLETED}.</li>
 * </ul>
 */
public final class SettlementStartCoordinator {

    private static final long MIN_SUBMIT_INTERVAL_TICKS = 10L;
    private static final long TENSURA_DEFER_MAX_TICKS = 2400L; // 2 minutes safety fallback

    private static final class ActiveSession {
        final UUID sessionId;
        final UUID playerUuid;
        final int catalogRevision;
        final long expiresAtTick;
        final boolean firstStartEligible;
        final Map<String, OfferedOption> optionsByToken;
        long lastSubmitTick = -100L;
        boolean inFlight;
        String pendingConfirmToken = "";
        String pendingConfirmFaction = "";

        ActiveSession(UUID sessionId, UUID playerUuid, int catalogRevision, long expiresAtTick,
                      boolean firstStartEligible, Map<String, OfferedOption> optionsByToken) {
            this.sessionId = sessionId;
            this.playerUuid = playerUuid;
            this.catalogRevision = catalogRevision;
            this.expiresAtTick = expiresAtTick;
            this.firstStartEligible = firstStartEligible;
            this.optionsByToken = optionsByToken;
        }
    }

    private record OfferedOption(
            String token,
            SettlementRule rule,
            String rawLocation,
            ResourceLocation concreteStructure,
            ResourceLocation dimension,
            String expectedFaction,
            boolean grantsCitizenship,
            ValarianStartCost costMode,
            DestinyPackets.Eligibility eligibility,
            String unavailableReasonKey,
            boolean nativeOption) {}

    private record DeferredForTensura(UUID playerUuid, long startedAtTick) {}

    private static final Map<UUID, ActiveSession> SESSIONS = new ConcurrentHashMap<>();
    private static final Map<UUID, DeferredForTensura> DEFERRED_TENSURA = new ConcurrentHashMap<>();
    private static final Set<UUID> INTERNAL_RELAUNCH = ConcurrentHashMap.newKeySet();

    /**
     * Unmanaged native MCA Destiny selections whose async structure lookup is still in flight.
     * Consumption is deferred until MCA completes Destiny or closes the Destiny screen so a failed
     * native lookup never prematurely burns first-start eligibility.
     */
    private static final Map<UUID, String> PENDING_NATIVE_DESTINY = new ConcurrentHashMap<>();

    /** Pending operator reconcile confirmation tokens: operator UUID -> target player UUID. */
    private static final Map<UUID, UUID> PENDING_RECONCILE = new ConcurrentHashMap<>();

    private SettlementStartCoordinator() {
    }

    /**
     * Called at {@code HEAD} of {@code ServerInteractionManager.launchDestiny(ServerPlayer)}.
     * Returns {@code true} if launch should be deferred until Tensura's first-join race selection finishes.
     */
    public static boolean shouldDeferLaunchForTensura(ServerPlayer player) {
        if (player == null || !SettlementCatalog.isModuleEnabled()) {
            return false;
        }
        if (INTERNAL_RELAUNCH.remove(player.getUUID())) {
            return false;
        }
        if (!ModIntegrations.tensura().isActive()) {
            return false;
        }
        if (dev.otectus.mcamobcompat.integration.tensura.TensuraBinding.needsInitialRaceSelection(player)) {
            long now = player.serverLevel().getGameTime();
            DEFERRED_TENSURA.put(player.getUUID(), new DeferredForTensura(player.getUUID(), now));
            McaMobCompat.LOGGER.info("[SettlementStarts] Deferring MCA Destiny for {} until Tensura race selection completes.",
                    player.getGameProfile().getName());
            return true;
        }
        return false;
    }

    /**
     * Called at {@code TAIL} of {@code ServerInteractionManager.launchDestiny(ServerPlayer)}.
     * Builds a fresh server-authoritative offer and sends {@link DestinyPackets.Offer} to the player.
     */
    public static void onDestinyLaunched(ServerPlayer player) {
        if (player == null || !SettlementCatalog.isModuleEnabled() || player.getServer() == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        SettlementStartData data = SettlementStartData.get(server);
        Optional<SettlementStartRecord> existing = data.find(player.getUUID());
        boolean mcaCompleted = McaBinding.isPlayerDestinyCompleted(player).orElse(false);
        boolean firstStartEligible = !mcaCompleted && !data.isConsumed(player.getUUID());

        // If an earlier interrupted transaction requires recovery, inspect before granting anything new.
        if (existing.isPresent() && existing.get().stage() == SettlementStartRecord.Stage.RECOVERY_REQUIRED) {
            firstStartEligible = false;
            player.sendSystemMessage(Component.translatable("message.mcamobcompat.starts.recovery_notice",
                    existing.get().confirmedFaction()));
        }

        ActiveSession session = buildSession(player, firstStartEligible);
        PENDING_NATIVE_DESTINY.remove(player.getUUID());
        SESSIONS.put(player.getUUID(), session);
        DestinyPackets.Offer offer = toOfferPacket(session, McaBinding.isMcaDestinyTeleportationAllowed());
        ProxyPairs.sendDestinyOffer(player, offer);
    }

    /**
     * Called at {@code HEAD} of native MCA {@code DestinyMessage} handler.
     * Returns {@code true} if Mob Compat takes ownership (cancelling stock MCA execution).
     */
    public static boolean interceptNativeDestinyMessage(ServerPlayer player, Object nativeMessage) {
        if (player == null || !SettlementCatalog.isModuleEnabled() || nativeMessage == null) {
            return false;
        }
        Optional<McaBinding.NativeDestinyRequest> reqOpt = McaBinding.extractDestinyMessage(nativeMessage);
        if (reqOpt.isEmpty()) {
            return false;
        }
        McaBinding.NativeDestinyRequest req = reqOpt.get();
        if (req.isClosing() || req.location().isBlank()) {
            // Player skipped/closed Destiny without choosing a managed settlement: close eligibility cleanly!
            closeSessionAsSkipped(player);
            return false;
        }

        ResourceLocation dim = ResourceLocation.tryParse(req.dimension());
        if (dim == null) {
            dim = McaMobCompat.location("minecraft", "overworld");
        }

        // Check whether the requested native location is a structure, tag, or random keyword that touches
        // any managed or protected settlement.
        String locRaw = req.location().trim();
        if ("random".equalsIgnoreCase(locRaw) || "somewhere".equalsIgnoreCase(locRaw)) {
            // Native random stays on vanilla/non-faction choices; drop any open managed session and wait
            // until MCA finishes or closes Destiny before marking consumed.
            notePendingNativeSelection(player.getUUID(), locRaw);
            return false;
        }

        if (locRaw.startsWith("#")) {
            ResourceLocation tagId = ResourceLocation.tryParse(locRaw.substring(1));
            if (tagId != null && tagContainsManagedOrProtected(player.getServer(), dim, tagId)) {
                PENDING_NATIVE_DESTINY.remove(player.getUUID());
                handleManagedTagSelection(player, dim, tagId);
                return true;
            }
            notePendingNativeSelection(player.getUUID(), locRaw);
            return false;
        }

        ResourceLocation structId = ResourceLocation.tryParse(locRaw);
        if (structId == null) {
            return false;
        }
        Optional<SettlementRule> ruleOpt = SettlementCatalog.findRule(dim, structId);
        if (ruleOpt.isEmpty()) {
            // Unrelated ordinary native choice (e.g. vanilla plains village): let stock MCA run!
            // Do NOT mark SettlementStartData consumed yet: if stock MCA's async lookup fails, the
            // player retains first-start eligibility for a retry.
            notePendingNativeSelection(player.getUUID(), locRaw);
            return false;
        }
        PENDING_NATIVE_DESTINY.remove(player.getUUID());

        SettlementRule rule = ruleOpt.get();
        if (rule.protectedBlocked() || !rule.enabled()) {
            player.sendSystemMessage(Component.translatable(
                    rule.blockedReasonKey().isEmpty()
                            ? "message.mcamobcompat.starts.blocked.generic"
                            : rule.blockedReasonKey(),
                    rule.labelFallback()));
            sendStatus(player, activeSessionId(player), DestinyPackets.StatusKind.FAILED_RETRY,
                    "", "", "", "", "message.mcamobcompat.starts.blocked.generic", List.of(rule.labelFallback()));
            return true;
        }

        // Managed settlement requested via raw native DestinyMessage (e.g., manual mca.json or auto-discovery):
        // enforce the exact same membership confirmation & safety pipeline!
        ActiveSession session = SESSIONS.get(player.getUUID());
        if (session == null) {
            session = buildSession(player, !McaBinding.isPlayerDestinyCompleted(player).orElse(false)
                    && !SettlementStartData.get(player.getServer()).isConsumed(player.getUUID()));
            SESSIONS.put(player.getUUID(), session);
        }
        OfferedOption matched = findOptionByStructure(session, dim, structId);
        if (matched == null) {
            player.sendSystemMessage(Component.translatable("message.mcamobcompat.starts.unavailable",
                    rule.labelFallback()));
            return true;
        }
        if (matched.eligibility() == DestinyPackets.Eligibility.UNAVAILABLE) {
            player.sendSystemMessage(Component.translatable(matched.unavailableReasonKey(),
                    matched.expectedFaction().isEmpty() ? rule.labelFallback() : matched.expectedFaction()));
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    matched.token(), matched.expectedFaction(), matched.expectedFaction(), "",
                    matched.unavailableReasonKey(), List.of(matched.expectedFaction()));
            return true;
        }
        if (matched.grantsCitizenship()) {
            // Never auto-join from an unconfirmed raw native packet! Require explicit confirmation first.
            session.pendingConfirmToken = matched.token();
            session.pendingConfirmFaction = matched.expectedFaction();
            String cost = matched.costMode() == ValarianStartCost.NATIVE_COST
                    ? ValarianMembershipProvider.nativeCostSummary(matched.expectedFaction())
                    : "Free starter citizenship";
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.CONFIRM_REQUIRED,
                    matched.token(), matched.expectedFaction(), matched.expectedFaction(), cost,
                    "message.mcamobcompat.starts.confirm_required", List.of(matched.expectedFaction()));
            return true;
        }

        beginLocateAndCommit(player, session, matched);
        return true;
    }

    /** Handles our server-authoritative {@link DestinyPackets.Select} packet on the server main thread. */
    public static void handleSelectPacket(ServerPlayer player, DestinyPackets.Select packet) {
        if (player == null || packet == null || player.getServer() == null) {
            return;
        }
        if (!SettlementCatalog.isModuleEnabled()) {
            sendStatus(player, packet.sessionId(), DestinyPackets.StatusKind.CANCELLED,
                    "", "", "", "", "message.mcamobcompat.starts.disabled", List.of());
            return;
        }

        ActiveSession session = SESSIONS.get(player.getUUID());
        long now = player.serverLevel().getGameTime();
        if (session == null || !session.sessionId.equals(packet.sessionId())) {
            sendStatus(player, packet.sessionId(), DestinyPackets.StatusKind.FAILED_RETRY,
                    "", "", "", "", "message.mcamobcompat.starts.session_invalid", List.of());
            return;
        }
        if (now > session.expiresAtTick) {
            SESSIONS.remove(player.getUUID());
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    "", "", "", "", "message.mcamobcompat.starts.session_expired", List.of());
            return;
        }
        if (session.catalogRevision != packet.catalogRevision()
                || session.catalogRevision != SettlementCatalog.revision()) {
            // Catalog changed since offer was sent: issue a fresh offer and require fresh choice!
            onDestinyLaunched(player);
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    "", "", "", "", "message.mcamobcompat.starts.catalog_changed", List.of());
            return;
        }
        if (packet.cancelOrSkip()) {
            SettlementLocator.cancel(player.getServer(), player.getUUID());
            closeSessionAsSkipped(player);
            McaBinding.finalizeMcaDestinyOnboarding(player);
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.CANCELLED,
                    "", "", "", "", "message.mcamobcompat.starts.cancelled", List.of());
            return;
        }
        if (session.inFlight) {
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.SEARCHING,
                    packet.token(), "", "", "", "message.mcamobcompat.starts.already_searching", List.of());
            return;
        }
        if (now - session.lastSubmitTick < MIN_SUBMIT_INTERVAL_TICKS) {
            return; // bounded rate-limit
        }
        session.lastSubmitTick = now;

        OfferedOption option = session.optionsByToken.get(packet.token());
        if (option == null) {
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    "", "", "", "", "message.mcamobcompat.starts.unknown_token", List.of());
            return;
        }
        if (option.eligibility() == DestinyPackets.Eligibility.UNAVAILABLE) {
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), option.expectedFaction(), option.expectedFaction(), "",
                    option.unavailableReasonKey(), List.of(option.expectedFaction()));
            return;
        }

        // Bind confirmation strictly to the exact offered faction!
        if (option.grantsCitizenship()) {
            if (!packet.confirmedCitizenship()
                    || !option.expectedFaction().equals(packet.confirmedFaction())) {
                session.pendingConfirmToken = option.token();
                session.pendingConfirmFaction = option.expectedFaction();
                String cost = option.costMode() == ValarianStartCost.NATIVE_COST
                        ? ValarianMembershipProvider.nativeCostSummary(option.expectedFaction())
                        : "Free starter citizenship";
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.CONFIRM_REQUIRED,
                        option.token(), option.expectedFaction(), option.expectedFaction(), cost,
                        "message.mcamobcompat.starts.confirm_required", List.of(option.expectedFaction()));
                return;
            }
        }

        // Native global options (e.g. "somewhere") stay at the current position without searching.
        if (option.nativeOption() && isGlobalNativeLocation(option.rawLocation())) {
            SettlementLocator.cancel(player.getServer(), player.getUUID());
            closeSessionAsSkipped(player);
            McaBinding.finalizeMcaDestinyOnboarding(player);
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.CANCELLED,
                    option.token(), "", "", "", "message.mcamobcompat.starts.cancelled", List.of());
            return;
        }
        if (option.concreteStructure() == null) {
            if (option.rawLocation() != null && option.rawLocation().startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(option.rawLocation().substring(1));
                ResourceLocation dim = option.dimension() != null
                        ? option.dimension() : McaMobCompat.location("minecraft", "overworld");
                if (tagId != null) {
                    handleManagedTagSelection(player, dim, tagId);
                    return;
                }
            }
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), "", "", "", "message.mcamobcompat.starts.unknown_token", List.of());
            return;
        }

        beginLocateAndCommit(player, session, option);
    }

    private static void beginLocateAndCommit(ServerPlayer player, ActiveSession session, OfferedOption option) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        ServerLevel targetLevel = server.getLevel(ResourceKey.create(Registries.DIMENSION, option.dimension()));
        if (targetLevel == null) {
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), option.expectedFaction(), option.expectedFaction(), "",
                    "message.mcamobcompat.starts.dimension_missing", List.of(option.dimension().toString()));
            return;
        }

        session.inFlight = true;
        PENDING_NATIVE_DESTINY.remove(player.getUUID());
        sendStatus(player, session.sessionId, DestinyPackets.StatusKind.SEARCHING,
                option.token(), option.expectedFaction(), option.expectedFaction(), "",
                "message.mcamobcompat.starts.searching", List.of(option.rule().labelFallback()));

        BlockPos origin = player.serverLevel() == targetLevel
                ? player.blockPosition()
                : targetLevel.getSharedSpawnPos();

        SettlementLocator.startSearch(player, targetLevel, option.rule(), option.concreteStructure(), origin,
                result -> onSearchFinished(server, player.getUUID(), session, option, result));
    }

    private static void onSearchFinished(MinecraftServer server, UUID playerUuid, ActiveSession session,
                                         OfferedOption option, SettlementLocator.LocatedResult result) {
        session.inFlight = false;
        ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
        if (player == null || !player.isAlive() || SESSIONS.get(playerUuid) != session) {
            SettlementLocator.releaseHandoffTickets(server, playerUuid);
            return;
        }
        if (!result.found() || result.landing() == null || result.level() == null) {
            SettlementLocator.releaseHandoffTickets(server, playerUuid);
            SettlementFailureAction onFail = ConfigAccess.enumValue(
                    McaMobCompatConfig.SERVER.settlementStartsOnFailure, SettlementFailureAction.CHOOSE_AGAIN);
            if (onFail == SettlementFailureAction.SAFE_DEFAULT) {
                BlockPos fallback = findSafeNeutralFallback(player);
                if (fallback != null) {
                    player.sendSystemMessage(Component.translatable("message.mcamobcompat.starts.safe_default_used",
                            option.rule().labelFallback()));
                    if (DestinyPlatform.teleportPlayerOnce(player, server.overworld(), fallback)) {
                        completeWithoutCitizenship(player, "safe_default");
                        sendStatus(player, session.sessionId, DestinyPackets.StatusKind.COMPLETED,
                                option.token(), "", "", "", "message.mcamobcompat.starts.safe_default_used",
                                List.of(option.rule().labelFallback()));
                        return;
                    }
                }
            }
            String reason = result.failureReason().isEmpty()
                    ? "message.mcamobcompat.starts.none_found" : result.failureReason();
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), option.expectedFaction(), option.expectedFaction(), "",
                    reason, List.of(option.rule().labelFallback()));
            return;
        }

        // Re-validate catalog revision, session expiry, dynamic faction owner, and eligibility AFTER async search!
        long now = player.serverLevel().getGameTime();
        if (now > session.expiresAtTick || session.catalogRevision != SettlementCatalog.revision()) {
            SettlementLocator.releaseHandoffTickets(server, playerUuid);
            onDestinyLaunched(player);
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), "", "", "", "message.mcamobcompat.starts.catalog_changed", List.of());
            return;
        }

        // Check dynamic owner resolution if faction-controlled!
        String resolvedFaction = option.expectedFaction();
        if (option.rule().requiresMembership()) {
            FactionMembershipProvider.OwnerResolution owner = result.owner();
            if (owner == null || owner.kind() != FactionMembershipProvider.OwnerKind.CONTROLLED) {
                SettlementLocator.releaseHandoffTickets(server, playerUuid);
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                        option.token(), "", "", "", "message.mcamobcompat.starts.owner_uncertain",
                        List.of(option.rule().labelFallback()));
                return;
            }
            resolvedFaction = owner.factionId();
            // If dynamic owner differs from the confirmed faction (e.g. captured castle), require fresh confirmation!
            if (!resolvedFaction.equals(option.expectedFaction())) {
                SettlementLocator.releaseHandoffTickets(server, playerUuid);
                session.pendingConfirmToken = option.token();
                session.pendingConfirmFaction = resolvedFaction;
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.CONFIRM_REQUIRED,
                        option.token(), resolvedFaction, owner.displayName(),
                        option.costMode() == ValarianStartCost.NATIVE_COST
                                ? ValarianMembershipProvider.nativeCostSummary(resolvedFaction)
                                : "Free starter citizenship",
                        "message.mcamobcompat.starts.faction_changed", List.of(owner.displayName()));
                return;
            }
        }

        // Re-check Tensura reputation/race safety if targeting a Tensura settlement.
        if (dev.otectus.mcamobcompat.util.ModIds.TENSURA.equals(option.rule().sourceModId())
                && ModIntegrations.tensura().isActive()
                && !dev.otectus.mcamobcompat.integration.tensura.TensuraBinding.canEnterDwarfSettlement(player)) {
            SettlementLocator.releaseHandoffTickets(server, playerUuid);
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), "", "", "", "message.mcamobcompat.tensura.settlement_hostile",
                    List.of(option.rule().labelFallback()));
            return;
        }

        executeCommitPipeline(server, player, session, option, result, resolvedFaction);
    }

    /** Executes the §8.3 commit order: PREPARED -> MEMBERSHIP_VERIFIED -> PLACED -> COMPLETED. */
    private static void executeCommitPipeline(MinecraftServer server, ServerPlayer player, ActiveSession session,
                                              OfferedOption option, SettlementLocator.LocatedResult located,
                                              String resolvedFaction) {
        long now = player.serverLevel().getGameTime();
        SettlementStartData store = SettlementStartData.get(server);
        BlockPos recoveryPos = player.blockPosition().immutable();
        ResourceLocation recoveryDim = player.serverLevel().dimension().location();

        Optional<FactionMembershipProvider> providerOpt = option.rule().requiresMembership()
                ? SettlementCatalog.provider(option.rule().membershipProviderId()) : Optional.empty();
        if (option.rule().requiresMembership() && (providerOpt.isEmpty() || !providerOpt.get().isAvailable())) {
            SettlementLocator.releaseHandoffTickets(server, player.getUUID());
            sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                    option.token(), resolvedFaction, resolvedFaction, "",
                    "message.mcamobcompat.starts.valarian.unavailable", List.of());
            return;
        }

        // Stage 1: PREPARED — persist durable intent BEFORE any non-repeatable mutation.
        String priorFingerprint = providerOpt.map(p -> p.inspect(player).fingerprint()).orElse("");
        UUID txId = UUID.randomUUID();
        SettlementStartRecord record = SettlementStartRecord.initial(
                player.getUUID(), txId, session.catalogRevision,
                option.rule().membershipProviderId(),
                ModIntegrations.valarianConquest().installedVersion().orElse(""),
                option.concreteStructure().toString(), resolvedFaction, priorFingerprint,
                option.costMode().name(), recoveryDim, recoveryPos, now);
        store.put(record);

        // Stage 2: MEMBERSHIP_VERIFIED — commit and verify native citizenship BEFORE moving the player!
        boolean mutatedMembership = false;
        if (providerOpt.isPresent()) {
            FactionMembershipProvider provider = providerOpt.get();
            FactionMembershipProvider.MembershipPreview recheck =
                    provider.preview(player, resolvedFaction, session.firstStartEligible);
            if (!recheck.playable()) {
                store.put(record.withStage(SettlementStartRecord.Stage.OFFERED, now, recheck.reasonKey()));
                SettlementLocator.releaseHandoffTickets(server, player.getUUID());
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                        option.token(), resolvedFaction, resolvedFaction, "",
                        recheck.reasonKey(), List.of(resolvedFaction));
                return;
            }
            if (recheck.grantsCitizenship()) {
                FactionMembershipProvider.JoinReceipt receipt =
                        provider.joinStarter(player, resolvedFaction, option.costMode());
                if (!receipt.success()) {
                    store.put(record.withStage(SettlementStartRecord.Stage.OFFERED, now, receipt.detail()));
                    SettlementLocator.releaseHandoffTickets(server, player.getUUID());
                    sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                            option.token(), resolvedFaction, resolvedFaction, "",
                            receipt.errorKey(), List.of(resolvedFaction));
                    return;
                }
                mutatedMembership = receipt.mutated();
                record = record.withMembershipGranted(priorFingerprint, resolvedFaction,
                        receipt.costAmountDeducted(), now);
                store.put(record);
            } else {
                record = record.withStage(SettlementStartRecord.Stage.MEMBERSHIP_VERIFIED, now, "");
                store.put(record);
            }

            // Read back membership & verify live defenders BEFORE teleporting!
            FactionMembershipProvider.VerifyResult verify =
                    provider.verify(player, resolvedFaction, located.level(), located.landing());
            if (!verify.safe()) {
                handlePostMutationFailure(server, player, store, record, provider, mutatedMembership,
                        session, option, verify.reasonKey());
                return;
            }
        }

        // Re-check physical landing safety immediately before teleport!
        boolean allowUnderwater = ConfigAccess.bool(McaMobCompatConfig.SERVER.settlementStartsAllowUnderwater, false);
        String finalSpotCheck = SafeLandingEvaluator.checkSpot(located.level(), located.landing(),
                player.getDimensions(net.minecraft.world.entity.Pose.STANDING),
                option.rule().requireDryFloor() || !allowUnderwater, player, option.rule());
        if (finalSpotCheck != null) {
            if (providerOpt.isPresent()) {
                handlePostMutationFailure(server, player, store, record, providerOpt.get(), mutatedMembership,
                        session, option, "message.mcamobcompat.starts.landing_changed");
            } else {
                SettlementLocator.releaseHandoffTickets(server, player.getUUID());
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                        option.token(), "", "", "", "message.mcamobcompat.starts.landing_changed",
                        List.of(option.rule().labelFallback()));
            }
            return;
        }

        // Optional tightly-bounded arrival safeguard (default 0 = off).
        int guardTicks = ConfigAccess.integer(McaMobCompatConfig.SERVER.valarianStartArrivalGuardTicks, 0);
        if (guardTicks > 0 && !resolvedFaction.isEmpty()) {
            ArrivalGuardTracker.arm(player, resolvedFaction, located.landing(), guardTicks);
        }

        // Stage 3: PLACED — single atomic teleport into verified safe landing!
        boolean placed = DestinyPlatform.teleportPlayerOnce(player, located.level(), located.landing());
        if (!placed) {
            ArrivalGuardTracker.disarm(player.getUUID());
            if (providerOpt.isPresent()) {
                handlePostMutationFailure(server, player, store, record, providerOpt.get(), mutatedMembership,
                        session, option, "message.mcamobcompat.starts.teleport_cancelled");
            } else {
                SettlementLocator.releaseHandoffTickets(server, player.getUUID());
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                        option.token(), "", "", "", "message.mcamobcompat.starts.teleport_cancelled",
                        List.of(option.rule().labelFallback()));
            }
            return;
        }
        record = record.withStage(SettlementStartRecord.Stage.PLACED, now, "");
        store.put(record);

        // Stage 4: COMPLETED — match MCA personal respawn (preserving existing beds/anchors, never global spawn),
        // finalize MCA Destiny once, mark consumed, release tickets!
        if (player.getRespawnPosition() == null) {
            player.setRespawnPosition(located.level().dimension(), located.landing(), player.getYRot(), true, false);
        }
        McaBinding.finalizeMcaDestinyOnboarding(player);
        store.put(record.compactCompleted(now));
        SESSIONS.remove(player.getUUID());
        SettlementLocator.releaseHandoffTickets(server, player.getUUID());

        if (mutatedMembership && !resolvedFaction.isEmpty()) {
            player.sendSystemMessage(Component.translatable("message.mcamobcompat.starts.valarian.joined",
                    resolvedFaction));
        }
        sendStatus(player, session.sessionId, DestinyPackets.StatusKind.COMPLETED,
                option.token(), resolvedFaction, resolvedFaction, "",
                "message.mcamobcompat.starts.arrived", List.of(option.rule().labelFallback()));
    }

    private static void handlePostMutationFailure(MinecraftServer server, ServerPlayer player,
                                                  SettlementStartData store, SettlementStartRecord record,
                                                  FactionMembershipProvider provider, boolean mutatedMembership,
                                                  ActiveSession session, OfferedOption option, String reasonKey) {
        long now = player.serverLevel().getGameTime();
        SettlementLocator.releaseHandoffTickets(server, player.getUUID());
        if (mutatedMembership) {
            FactionMembershipProvider.ReconcileResult rec = provider.reconcile(record, player, true);
            if (rec.reverted()) {
                store.put(record.withStage(SettlementStartRecord.Stage.OFFERED, now, "reverted:" + reasonKey));
            } else {
                // Keep verified membership intact, mark recovery required, block second grant.
                store.put(record.withStage(SettlementStartRecord.Stage.RECOVERY_REQUIRED, now, reasonKey));
                player.sendSystemMessage(Component.translatable("message.mcamobcompat.starts.membership_retained",
                        record.confirmedFaction()));
            }
        } else {
            store.put(record.withStage(SettlementStartRecord.Stage.OFFERED, now, reasonKey));
        }
        sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                option.token(), record.confirmedFaction(), record.confirmedFaction(), "",
                reasonKey, List.of(option.rule().labelFallback()));
    }

    /** Server tick hook: advances cooperative searches, arrival guard expiry, and Tensura first-join deferral. */
    public static void onServerTickEnd(MinecraftServer server) {
        if (server == null) {
            return;
        }
        SettlementLocator.tick(server);
        ArrivalGuardTracker.tick(server);
        tickDeferredTensura(server);
        tickPendingNativeDestiny(server);
    }

    private static void tickPendingNativeDestiny(MinecraftServer server) {
        if (PENDING_NATIVE_DESTINY.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, String>> it = PENDING_NATIVE_DESTINY.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, String> entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null) {
                it.remove();
                continue;
            }
            if (McaBinding.isPlayerDestinyCompleted(player).orElse(false)) {
                String loc = entry.getValue();
                it.remove();
                markConsumedNeutralFallback(player, loc);
            }
        }
    }

    private static void tickDeferredTensura(MinecraftServer server) {
        if (DEFERRED_TENSURA.isEmpty()) {
            return;
        }
        long overworldTime = server.overworld().getGameTime();
        Iterator<Map.Entry<UUID, DeferredForTensura>> it = DEFERRED_TENSURA.entrySet().iterator();
        while (it.hasNext()) {
            DeferredForTensura entry = it.next().getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.playerUuid());
            if (player == null || !player.isAlive()) {
                it.remove();
                continue;
            }
            boolean doneSelecting = !dev.otectus.mcamobcompat.integration.tensura.TensuraBinding
                    .needsInitialRaceSelection(player)
                    && player.containerMenu == player.inventoryMenu;
            boolean timedOut = overworldTime - entry.startedAtTick() > TENSURA_DEFER_MAX_TICKS;
            if (doneSelecting || timedOut) {
                it.remove();
                if (!McaBinding.isPlayerDestinyCompleted(player).orElse(false)) {
                    INTERNAL_RELAUNCH.add(player.getUUID());
                    McaBinding.launchMcaDestiny(player);
                }
            }
        }
    }

    public static void onPlayerLogout(MinecraftServer server, UUID playerUuid) {
        SESSIONS.remove(playerUuid);
        DEFERRED_TENSURA.remove(playerUuid);
        PENDING_NATIVE_DESTINY.remove(playerUuid);
        PENDING_RECONCILE.remove(playerUuid);
        ArrivalGuardTracker.disarm(playerUuid);
        SettlementLocator.cancel(server, playerUuid);
    }

    public static void onCatalogReloaded() {
        // Invalidate uncommitted sessions on datapack/config reload (in-flight commits finish under recorded terms).
        SESSIONS.values().removeIf(s -> !s.inFlight);
    }

    public static void clear(MinecraftServer server) {
        SESSIONS.clear();
        DEFERRED_TENSURA.clear();
        PENDING_NATIVE_DESTINY.clear();
        PENDING_RECONCILE.clear();
        INTERNAL_RELAUNCH.clear();
        ArrivalGuardTracker.clear();
        SettlementLocator.clear(server);
    }

    static void notePendingNativeSelection(UUID playerUuid, String nativeLoc) {
        if (playerUuid == null) {
            return;
        }
        SESSIONS.remove(playerUuid);
        if (nativeLoc != null && !nativeLoc.isBlank()) {
            PENDING_NATIVE_DESTINY.put(playerUuid, nativeLoc);
        }
    }

    static String resolveCloseDestination(UUID playerUuid) {
        String pending = playerUuid == null ? null : PENDING_NATIVE_DESTINY.remove(playerUuid);
        return (pending != null && !pending.isBlank()) ? pending : "skipped";
    }

    static String consumePendingNativeIfCompleted(UUID playerUuid, boolean mcaDestinyCompleted) {
        if (playerUuid == null || !mcaDestinyCompleted) {
            return null;
        }
        return PENDING_NATIVE_DESTINY.remove(playerUuid);
    }

    static String pendingNativeSelectionForTest(UUID playerUuid) {
        return playerUuid == null ? null : PENDING_NATIVE_DESTINY.get(playerUuid);
    }

    // ---------------------------------------------------------------- Offer construction

    private static ActiveSession buildSession(ServerPlayer player, boolean firstStartEligible) {
        MinecraftServer server = player.getServer();
        int rev = SettlementCatalog.revision();
        int timeout = Math.max(600, Math.min(24000,
                ConfigAccess.integer(McaMobCompatConfig.SERVER.settlementStartsSessionTimeoutTicks, 6000)));
        long expires = player.serverLevel().getGameTime() + timeout;
        boolean showUnavailable = ConfigAccess.bool(McaMobCompatConfig.SERVER.settlementStartsShowUnavailable, false);
        ValarianStartCost valCost = ConfigAccess.enumValue(McaMobCompatConfig.SERVER.valarianStartCost,
                ValarianStartCost.FREE_START);

        Registry<Structure> structRegistry = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<SettlementRule> managed = SettlementCatalog.activeRules(
                DestinyPlatform::isModLoaded,
                id -> structRegistry.containsKey(id),
                dim -> server.getLevel(ResourceKey.create(Registries.DIMENSION, dim)) != null);

        List<OfferedOption> managedOptions = new ArrayList<>();
        Set<String> managedKeys = new LinkedHashSet<>();

        int seq = 0;
        for (SettlementRule rule : managed) {
            List<ResourceLocation> targets = expandRuleTargets(server, rule);
            for (ResourceLocation structId : targets) {
                String dedupKey = SettlementCatalog.key(rule.dimension(), structId);
                if (!managedKeys.add(dedupKey)) {
                    continue;
                }
                String faction = rule.expectedFaction();
                boolean grants = false;
                DestinyPackets.Eligibility elig = DestinyPackets.Eligibility.AVAILABLE;
                String unavailReason = "";

                if (rule.requiresMembership()) {
                    Optional<FactionMembershipProvider> provOpt = SettlementCatalog.provider(rule.membershipProviderId());
                    if (provOpt.isEmpty() || !provOpt.get().isAvailable()) {
                        elig = DestinyPackets.Eligibility.UNAVAILABLE;
                        unavailReason = "message.mcamobcompat.starts.valarian.unavailable";
                    } else {
                        FactionMembershipProvider prov = provOpt.get();
                        if (faction.isEmpty()) {
                            faction = prov.staticFaction(structId).orElse("");
                        }
                        FactionMembershipProvider.MembershipPreview preview =
                                prov.preview(player, faction, firstStartEligible);
                        if (!preview.playable()) {
                            elig = DestinyPackets.Eligibility.UNAVAILABLE;
                            unavailReason = preview.reasonKey();
                        } else if (preview.grantsCitizenship()) {
                            elig = DestinyPackets.Eligibility.CONFIRM_CITIZENSHIP;
                            grants = true;
                        } else {
                            elig = DestinyPackets.Eligibility.AVAILABLE;
                        }
                    }
                } else if (dev.otectus.mcamobcompat.util.ModIds.TENSURA.equals(rule.sourceModId())
                        && ModIntegrations.tensura().isActive()
                        && !dev.otectus.mcamobcompat.integration.tensura.TensuraBinding.canEnterDwarfSettlement(player)) {
                    elig = DestinyPackets.Eligibility.UNAVAILABLE;
                    unavailReason = "message.mcamobcompat.tensura.settlement_hostile";
                }

                if (elig == DestinyPackets.Eligibility.UNAVAILABLE && !showUnavailable) {
                    continue;
                }
                String token = "m_" + (++seq);
                managedOptions.add(new OfferedOption(token, rule, structId.toString(), structId, rule.dimension(),
                        faction, grants, valCost, elig, unavailReason, false));
            }
        }

        // Preserve default MCA Destiny options first in MCA's original order (deduplicating managed structures
        // and excluding hard-blocked unsafe sites), then append the new managed settlements right after them.
        Map<String, OfferedOption> byToken = new LinkedHashMap<>();
        Set<String> seenNative = new LinkedHashSet<>();
        for (McaBinding.NativeDestinyOption nativeOpt : McaBinding.nativeDestinyLocations(server)) {
            String raw = nativeOpt.location() == null ? "" : nativeOpt.location().trim();
            if (raw.isEmpty()) {
                continue;
            }
            String dimStr = nativeOpt.dimension() == null ? "" : nativeOpt.dimension().trim();
            boolean global = isGlobalNativeLocation(raw) || dimStr.isEmpty();
            ResourceLocation dim = global ? null : ResourceLocation.tryParse(dimStr);
            if (!global && dim == null) {
                dim = McaMobCompat.location("minecraft", "overworld");
            }
            String nativeDedupKey = (dim == null ? "" : dim.toString()) + "|" + raw;
            if (!seenNative.add(nativeDedupKey)) {
                continue;
            }

            if (global && isGlobalNativeLocation(raw)) {
                String path = mcaLocationPath(raw);
                SettlementRule synth = new SettlementRule(
                        McaMobCompat.id("native/global/" + path),
                        true, List.of(), McaMobCompat.location("minecraft", "overworld"), null, null,
                        "gui.destiny." + path, prettifyMcaIdentifier(path),
                        "minecraft", ArrivalStrategy.PUBLIC_PATH, true, 24, BlockPos.ZERO,
                        "none", "", true, false, "", SettlementRule.Source.NATIVE_MCA, "minecraft");
                String token = "n_" + (++seq);
                byToken.put(token, new OfferedOption(token, synth, raw, null, null, "", false,
                        ValarianStartCost.FREE_START, DestinyPackets.Eligibility.AVAILABLE, "", true));
                continue;
            }

            if (raw.startsWith("#")) {
                ResourceLocation tagId = ResourceLocation.tryParse(raw.substring(1));
                if (tagId == null) {
                    continue;
                }
                String path = mcaLocationPath(raw);
                SettlementRule synth = new SettlementRule(
                        McaMobCompat.id("native/tag/" + tagId.getNamespace() + "/" + tagId.getPath()),
                        true, List.of(), dim != null ? dim : McaMobCompat.location("minecraft", "overworld"),
                        null, tagId,
                        "gui.destiny." + path, prettifyMcaIdentifier(path),
                        tagId.getNamespace(), ArrivalStrategy.PUBLIC_PATH, true, 24, BlockPos.ZERO,
                        "none", "", true, false, "", SettlementRule.Source.NATIVE_MCA, tagId.getNamespace());
                String token = "n_" + (++seq);
                byToken.put(token, new OfferedOption(token, synth, raw, null, dim, "", false,
                        ValarianStartCost.FREE_START, DestinyPackets.Eligibility.AVAILABLE, "", true));
                continue;
            }

            ResourceLocation structId = ResourceLocation.tryParse(raw);
            if (structId == null) {
                continue;
            }
            ResourceLocation checkDim = dim != null ? dim : McaMobCompat.location("minecraft", "overworld");
            String dedupKey = SettlementCatalog.key(checkDim, structId);
            if (managedKeys.contains(dedupKey)) {
                continue; // Already represented by the managed rule (never duplicated!)
            }
            Optional<SettlementRule> safetyRule = SettlementCatalog.findRule(checkDim, structId);
            if (safetyRule.isPresent() && (safetyRule.get().protectedBlocked() || !safetyRule.get().enabled())) {
                continue; // Protected unsafe site excluded from Destiny picker!
            }
            String path = mcaLocationPath(raw);
            SettlementRule synth = new SettlementRule(
                    McaMobCompat.id("native/" + structId.getNamespace() + "/" + structId.getPath()),
                    true, List.of(), checkDim, structId, null,
                    "gui.destiny." + path, prettifyMcaIdentifier(path),
                    structId.getNamespace(), ArrivalStrategy.PUBLIC_PATH, true, 24, BlockPos.ZERO,
                    "none", "", true, false, "", SettlementRule.Source.NATIVE_MCA, structId.getNamespace());
            String token = "n_" + (++seq);
            byToken.put(token, new OfferedOption(token, synth, raw, structId, dim, "", false,
                    ValarianStartCost.FREE_START, DestinyPackets.Eligibility.AVAILABLE, "", true));
        }

        for (OfferedOption managedOpt : managedOptions) {
            byToken.put(managedOpt.token(), managedOpt);
        }

        return new ActiveSession(UUID.randomUUID(), player.getUUID(), rev, expires, firstStartEligible,
                Collections.unmodifiableMap(byToken));
    }

    private static DestinyPackets.Offer toOfferPacket(ActiveSession session, boolean allowTp) {
        List<DestinyPackets.Entry> entries = new ArrayList<>(session.optionsByToken.size());
        for (OfferedOption opt : session.optionsByToken.values()) {
            String cost = opt.grantsCitizenship()
                    ? (opt.costMode() == ValarianStartCost.NATIVE_COST
                    ? ValarianMembershipProvider.nativeCostSummary(opt.expectedFaction())
                    : "Free starter citizenship")
                    : "";
            String arrivalHint = opt.nativeOption() ? ""
                    : (opt.rule().arrivalStrategy() == ArrivalStrategy.ENTRANCE
                    ? "destiny.mcamobcompat.arrival.entrance"
                    : "destiny.mcamobcompat.arrival.public_path");
            String structureStr = opt.rawLocation() != null && !opt.rawLocation().isEmpty()
                    ? opt.rawLocation()
                    : (opt.concreteStructure() != null ? opt.concreteStructure().toString() : "");
            String dimStr = opt.dimension() != null ? opt.dimension().toString() : "";
            entries.add(new DestinyPackets.Entry(
                    opt.token(),
                    opt.rule().sourceModId(),
                    SettlementCatalog.readableModName(opt.rule().sourceModId()),
                    structureStr,
                    dimStr,
                    opt.rule().labelKey(),
                    opt.rule().labelFallback(),
                    opt.rule().group(),
                    opt.expectedFaction(),
                    opt.expectedFaction(),
                    opt.grantsCitizenship(),
                    cost,
                    opt.eligibility(),
                    opt.unavailableReasonKey(),
                    arrivalHint,
                    opt.nativeOption()));
        }
        return new DestinyPackets.Offer(session.sessionId, session.catalogRevision, session.expiresAtTick,
                allowTp, false, entries);
    }

    static boolean isGlobalNativeLocation(String raw) {
        return raw != null && ("somewhere".equalsIgnoreCase(raw.trim()) || "random".equalsIgnoreCase(raw.trim()));
    }

    /** Matches MCA's {@code DestinyScreen#getPath(String)} so native labels resolve MCA's {@code gui.destiny.*} keys. */
    static String mcaLocationPath(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String trimmed = raw.trim();
        int colon = trimmed.lastIndexOf(':');
        String path = colon >= 0 && colon + 1 < trimmed.length() ? trimmed.substring(colon + 1) : trimmed;
        return path.startsWith("#") ? path.substring(1) : path;
    }

    /** Matches MCA's {@code DestinyScreen#prettifyIdentifier(String)} fallback formatting. */
    static String prettifyMcaIdentifier(String id) {
        if (id == null || id.isBlank()) {
            return "Settlement";
        }
        String[] parts = id.split("[_\\-/]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.length() == 0 ? id : sb.toString();
    }

    private static List<ResourceLocation> expandRuleTargets(MinecraftServer server, SettlementRule rule) {
        if (rule.structure() != null) {
            return List.of(rule.structure());
        }
        if (rule.structureTag() == null || server == null) {
            return List.of();
        }
        Registry<Structure> reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        TagKey<Structure> tag = TagKey.create(Registries.STRUCTURE, rule.structureTag());
        List<ResourceLocation> out = new ArrayList<>();
        for (Holder<Structure> holder : reg.getTagOrEmpty(tag)) {
            holder.unwrapKey().ifPresent(k -> out.add(k.location()));
        }
        return out;
    }

    private static boolean tagContainsManagedOrProtected(MinecraftServer server, ResourceLocation dim,
                                                         ResourceLocation tagId) {
        if (server == null) return false;
        Registry<Structure> reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        TagKey<Structure> tag = TagKey.create(Registries.STRUCTURE, tagId);
        for (Holder<Structure> holder : reg.getTagOrEmpty(tag)) {
            Optional<ResourceLocation> id = holder.unwrapKey().map(ResourceKey::location);
            if (id.isPresent() && SettlementCatalog.isManagedOrProtected(dim, id.get())) {
                return true;
            }
        }
        return false;
    }

    private static void handleManagedTagSelection(ServerPlayer player, ResourceLocation dim, ResourceLocation tagId) {
        MinecraftServer server = player.getServer();
        if (server == null) return;
        Registry<Structure> reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        TagKey<Structure> tag = TagKey.create(Registries.STRUCTURE, tagId);
        boolean allowRandomFaction = ConfigAccess.bool(McaMobCompatConfig.SERVER.settlementStartsRandomFactionStarts, false);
        ActiveSession session = SESSIONS.computeIfAbsent(player.getUUID(), id ->
                buildSession(player, !McaBinding.isPlayerDestinyCompleted(player).orElse(false)
                        && !SettlementStartData.get(server).isConsumed(player.getUUID())));
        for (Holder<Structure> holder : reg.getTagOrEmpty(tag)) {
            Optional<ResourceLocation> sid = holder.unwrapKey().map(ResourceKey::location);
            if (sid.isEmpty()) continue;
            OfferedOption opt = findOptionByStructure(session, dim, sid.get());
            if (opt == null || opt.eligibility() == DestinyPackets.Eligibility.UNAVAILABLE) continue;
            if (opt.grantsCitizenship() && !allowRandomFaction) continue;
            if (opt.grantsCitizenship()) {
                session.pendingConfirmToken = opt.token();
                session.pendingConfirmFaction = opt.expectedFaction();
                sendStatus(player, session.sessionId, DestinyPackets.StatusKind.CONFIRM_REQUIRED,
                        opt.token(), opt.expectedFaction(), opt.expectedFaction(),
                        opt.costMode() == ValarianStartCost.NATIVE_COST
                                ? ValarianMembershipProvider.nativeCostSummary(opt.expectedFaction())
                                : "Free starter citizenship",
                        "message.mcamobcompat.starts.confirm_required", List.of(opt.expectedFaction()));
                return;
            }
            beginLocateAndCommit(player, session, opt);
            return;
        }
        sendStatus(player, session.sessionId, DestinyPackets.StatusKind.FAILED_RETRY,
                "", "", "", "", "message.mcamobcompat.starts.none_found", List.of("#" + tagId));
    }

    private static OfferedOption findOptionByStructure(ActiveSession session, ResourceLocation dim,
                                                       ResourceLocation structId) {
        if (session == null || dim == null || structId == null) return null;
        for (OfferedOption opt : session.optionsByToken.values()) {
            if (dim.equals(opt.dimension()) && structId.equals(opt.concreteStructure())) {
                return opt;
            }
        }
        return null;
    }

    private static void closeSessionAsSkipped(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
        SettlementLocator.cancel(player.getServer(), player.getUUID());
        String destination = resolveCloseDestination(player.getUUID());
        if (player.getServer() != null) {
            SettlementStartData data = SettlementStartData.get(player.getServer());
            if (!data.isConsumed(player.getUUID())) {
                long now = player.serverLevel().getGameTime();
                data.put(new SettlementStartRecord(player.getUUID(), UUID.randomUUID(),
                        SettlementStartRecord.Stage.COMPLETED, SettlementCatalog.revision(),
                        "", "", destination, "", "", "", 0, false, "", null, true, now, ""));
            }
        }
    }

    private static void markConsumedNeutralFallback(ServerPlayer player, String nativeLoc) {
        SESSIONS.remove(player.getUUID());
        PENDING_NATIVE_DESTINY.remove(player.getUUID());
        if (player.getServer() != null) {
            SettlementStartData data = SettlementStartData.get(player.getServer());
            if (!data.isConsumed(player.getUUID())) {
                long now = player.serverLevel().getGameTime();
                data.put(new SettlementStartRecord(player.getUUID(), UUID.randomUUID(),
                        SettlementStartRecord.Stage.COMPLETED, SettlementCatalog.revision(),
                        "", "", nativeLoc, "", "", "", 0, false, "", null, true, now, ""));
            }
        }
    }

    private static void completeWithoutCitizenship(ServerPlayer player, String destLabel) {
        if (player.getServer() == null) return;
        long now = player.serverLevel().getGameTime();
        McaBinding.finalizeMcaDestinyOnboarding(player);
        SettlementStartData.get(player.getServer()).put(new SettlementStartRecord(
                player.getUUID(), UUID.randomUUID(), SettlementStartRecord.Stage.COMPLETED,
                SettlementCatalog.revision(), "", "", destLabel, "", "", "", 0, false,
                "", null, true, now, ""));
        SESSIONS.remove(player.getUUID());
    }

    private static BlockPos findSafeNeutralFallback(ServerPlayer player) {
        ServerLevel overworld = player.getServer() == null ? null : player.getServer().overworld();
        if (overworld == null) return null;
        BlockPos spawn = overworld.getSharedSpawnPos();
        int y = overworld.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                spawn.getX(), spawn.getZ());
        BlockPos candidate = new BlockPos(spawn.getX(), y, spawn.getZ());
        String check = SafeLandingEvaluator.checkSpot(overworld, candidate,
                player.getDimensions(net.minecraft.world.entity.Pose.STANDING), true, player, null);
        return check == null ? candidate : null;
    }

    private static UUID activeSessionId(ServerPlayer player) {
        ActiveSession s = SESSIONS.get(player.getUUID());
        return s != null ? s.sessionId : new UUID(0L, 0L);
    }

    private static void sendStatus(ServerPlayer player, UUID sessionId, DestinyPackets.StatusKind kind,
                                   String token, String factionId, String factionName, String cost,
                                   String messageKey, List<String> args) {
        ProxyPairs.sendDestinyStatus(player, new DestinyPackets.Status(
                sessionId, kind, token, factionId, factionName, cost, messageKey, args));
    }

    // ---------------------------------------------------------------- Operator reconcile (two-step preview + confirm)

    public static String previewReconcile(UUID operatorUuid, MinecraftServer server, ServerPlayer target) {
        SettlementStartData data = SettlementStartData.get(server);
        Optional<SettlementStartRecord> recOpt = data.find(target.getUUID());
        if (recOpt.isEmpty()) {
            return "No settlement start record exists for " + target.getGameProfile().getName() + ".";
        }
        SettlementStartRecord rec = recOpt.get();
        if (rec.stage() != SettlementStartRecord.Stage.RECOVERY_REQUIRED
                && rec.stage() != SettlementStartRecord.Stage.PREPARED
                && rec.stage() != SettlementStartRecord.Stage.MEMBERSHIP_VERIFIED) {
            return "Record for " + target.getGameProfile().getName() + " is already in terminal stage "
                    + rec.stage() + " (consumed=" + rec.consumed() + "). No recovery needed.";
        }
        PENDING_RECONCILE.put(operatorUuid, target.getUUID());
        return "Preview reconcile for " + target.getGameProfile().getName()
                + ": stage=" + rec.stage() + ", destination=" + rec.destinationId()
                + ", faction=" + rec.confirmedFaction() + ", membershipGranted=" + rec.membershipGranted()
                + ", failure=" + rec.failureReason()
                + ". Run '/mcamobcompat starts reconcile " + target.getGameProfile().getName()
                + " confirm' to settle this record safely without granting or switching factions.";
    }

    public static String confirmReconcile(UUID operatorUuid, MinecraftServer server, ServerPlayer target) {
        UUID expected = PENDING_RECONCILE.remove(operatorUuid);
        if (expected == null || !expected.equals(target.getUUID())) {
            return "No pending reconcile preview for " + target.getGameProfile().getName()
                    + ". Run '/mcamobcompat starts reconcile " + target.getGameProfile().getName() + "' first.";
        }
        SettlementStartData data = SettlementStartData.get(server);
        Optional<SettlementStartRecord> recOpt = data.find(target.getUUID());
        if (recOpt.isEmpty()) {
            return "No record to reconcile.";
        }
        SettlementStartRecord rec = recOpt.get();
        String summary;
        if (!rec.providerId().isEmpty()) {
            Optional<FactionMembershipProvider> prov = SettlementCatalog.provider(rec.providerId());
            summary = prov.map(p -> p.reconcile(rec, target, false).summary())
                    .orElse("Provider unavailable; marked record settled without mutation.");
        } else {
            summary = "Settled non-faction interrupted record without mutation.";
        }
        long now = target.serverLevel().getGameTime();
        data.put(rec.compactCompleted(now));
        SettlementLocator.cancel(server, target.getUUID());
        SESSIONS.remove(target.getUUID());
        return "Reconciled " + target.getGameProfile().getName() + ": " + summary;
    }
}
