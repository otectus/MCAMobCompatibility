package dev.otectus.mcamobcompat.destiny;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Cooperative, non-blocking, server-thread structure locator with a hard 2 ms/tick budget, bounded
 * concurrency, bounded temporary chunk tickets, brief candidate caching, and read-only dry-run probes.
 *
 * <p>Never performs off-thread live-level reads and never blocks the server thread waiting on a
 * full-world synchronous locate call. Every temporary region ticket is released on completion,
 * failure, timeout, cancellation, logout, or server stop.
 */
public final class SettlementLocator {

    /** Hard cooperative processing budget per server tick across all active jobs (2 ms). */
    private static final long TICK_BUDGET_NANOS = 2_000_000L;

    /** Brief candidate cache TTL in game ticks (2 minutes) and max entries. */
    private static final long CACHE_TTL_TICKS = 2400L;
    private static final int CACHE_LIMIT = 64;

    private static final TicketType<ChunkPos> START_TICKET =
            TicketType.create(McaMobCompat.MOD_ID + "_start", Comparator.comparingLong(ChunkPos::toLong), 200);

    private record CacheKey(ResourceLocation dimension, long seed, int catalogRevision,
                            ResourceLocation structureId, int regionX, int regionZ) {}

    private record CacheEntry(List<ChunkPos> candidates, long expiresAtTick) {}

    public record LocatedResult(boolean found, ServerLevel level, ResourceLocation structureId,
                                ChunkPos chunkPos, StructureStart start, BlockPos landing,
                                FactionMembershipProvider.OwnerResolution owner,
                                String failureReason, List<String> rejectedReasons) {
        public static LocatedResult failed(String reason, List<String> rejected) {
            return new LocatedResult(false, null, null, null, null, null, null, reason,
                    rejected == null ? List.of() : List.copyOf(rejected));
        }
    }

    private static final class SearchJob {
        final UUID playerUuid;
        final ResourceKey<net.minecraft.world.level.Level> dimKey;
        final SettlementRule rule;
        final ResourceLocation targetStructureId;
        final BlockPos origin;
        final boolean allowNewChunks;
        final boolean allowUnderwater;
        final int maxCandidates;
        final long deadlineTick;
        final Deque<ChunkPos> candidateChunks;
        final StructurePlacement placement;
        final Set<ChunkPos> heldTickets = new LinkedHashSet<>();
        final List<String> rejectedReasons = new ArrayList<>();
        final Consumer<LocatedResult> callback;
        int inspectedCandidates;
        boolean finished;

        SearchJob(UUID playerUuid, ResourceKey<net.minecraft.world.level.Level> dimKey,
                  SettlementRule rule, ResourceLocation targetStructureId, BlockPos origin,
                  boolean allowNewChunks, boolean allowUnderwater, int maxCandidates,
                  long deadlineTick, Deque<ChunkPos> candidateChunks, StructurePlacement placement,
                  Consumer<LocatedResult> callback) {
            this.playerUuid = playerUuid;
            this.dimKey = dimKey;
            this.rule = rule;
            this.targetStructureId = targetStructureId;
            this.origin = origin;
            this.allowNewChunks = allowNewChunks;
            this.allowUnderwater = allowUnderwater;
            this.maxCandidates = maxCandidates;
            this.deadlineTick = deadlineTick;
            this.candidateChunks = candidateChunks;
            this.placement = placement;
            this.callback = callback;
        }
    }

    private static final Map<UUID, SearchJob> ACTIVE_JOBS = new LinkedHashMap<>();
    private static final Map<CacheKey, CacheEntry> CANDIDATE_CACHE = new LinkedHashMap<>();
    private static final Map<UUID, Set<ChunkPos>> HANDOFF_TICKETS = new HashMap<>();
    private static final Map<UUID, ResourceKey<net.minecraft.world.level.Level>> HANDOFF_DIMS = new HashMap<>();

    private SettlementLocator() {
    }

    public static int activeSearchCount() {
        return ACTIVE_JOBS.size();
    }

    public static int heldTicketCount() {
        int total = 0;
        for (SearchJob job : ACTIVE_JOBS.values()) {
            total += job.heldTickets.size();
        }
        for (Set<ChunkPos> set : HANDOFF_TICKETS.values()) {
            total += set.size();
        }
        return total;
    }

    /** Enqueues a bounded cooperative structure search for {@code player}. */
    public static boolean startSearch(ServerPlayer player, ServerLevel targetLevel,
                                      SettlementRule rule, ResourceLocation concreteStructureId,
                                      BlockPos origin, Consumer<LocatedResult> callback) {
        if (player == null || targetLevel == null || rule == null || concreteStructureId == null || callback == null) {
            return false;
        }
        cancel(player.getServer(), player.getUUID());

        int maxConcurrent = ConfigAccess.integer(McaMobCompatConfig.SERVER.settlementStartsMaxConcurrentSearches, 2);
        if (ACTIVE_JOBS.size() >= Math.max(1, Math.min(4, maxConcurrent))) {
            callback.accept(LocatedResult.failed("message.mcamobcompat.starts.search_busy", List.of("concurrency_limit")));
            return false;
        }
        if (!targetLevel.structureManager().shouldGenerateStructures()) {
            callback.accept(LocatedResult.failed("message.mcamobcompat.starts.structures_disabled",
                    List.of("structures_disabled")));
            return false;
        }

        Registry<Structure> registry = targetLevel.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<Holder.Reference<Structure>> holderOpt =
                registry.getHolder(ResourceKey.create(Registries.STRUCTURE, concreteStructureId));
        if (holderOpt.isEmpty()) {
            callback.accept(LocatedResult.failed("message.mcamobcompat.starts.structure_missing",
                    List.of("missing_registry_entry:" + concreteStructureId)));
            return false;
        }

        int radiusChunks = Math.max(1, Math.min(512,
                ConfigAccess.integer(McaMobCompatConfig.SERVER.settlementStartsSearchRadiusChunks, 96)));
        int maxCandidates = Math.max(1, Math.min(32,
                ConfigAccess.integer(McaMobCompatConfig.SERVER.settlementStartsMaxCandidates, 8)));
        int timeoutTicks = Math.max(40, Math.min(2400,
                ConfigAccess.integer(McaMobCompatConfig.SERVER.settlementStartsSearchTimeoutTicks, 400)));
        boolean allowNewChunks = ConfigAccess.bool(McaMobCompatConfig.SERVER.settlementStartsAllowNewChunks, true);
        boolean allowUnderwater = ConfigAccess.bool(McaMobCompatConfig.SERVER.settlementStartsAllowUnderwater, false);

        Deque<ChunkPos> candidates = enumerateCandidateChunks(targetLevel, holderOpt.get(), concreteStructureId,
                origin, radiusChunks, maxCandidates * 6);
        if (candidates.isEmpty()) {
            callback.accept(LocatedResult.failed("message.mcamobcompat.starts.none_found",
                    List.of("no_placement_candidates")));
            return false;
        }

        List<StructurePlacement> placements =
                targetLevel.getChunkSource().getGeneratorState().getPlacementsForStructure(holderOpt.get());
        StructurePlacement primaryPlacement = placements.isEmpty() ? null : placements.get(0);
        long now = targetLevel.getGameTime();
        SearchJob job = new SearchJob(player.getUUID(), targetLevel.dimension(), rule, concreteStructureId,
                origin.immutable(), allowNewChunks, allowUnderwater, maxCandidates,
                now + timeoutTicks, candidates, primaryPlacement, callback);
        ACTIVE_JOBS.put(player.getUUID(), job);
        return true;
    }

    /** Advances active cooperative search jobs within the 2 ms/tick server budget. */
    public static void tick(MinecraftServer server) {
        if (server == null || ACTIVE_JOBS.isEmpty()) {
            return;
        }
        long deadlineNanos = System.nanoTime() + TICK_BUDGET_NANOS;
        Iterator<Map.Entry<UUID, SearchJob>> it = ACTIVE_JOBS.entrySet().iterator();
        while (it.hasNext() && System.nanoTime() < deadlineNanos) {
            SearchJob job = it.next().getValue();
            ServerLevel level = server.getLevel(job.dimKey);
            ServerPlayer player = server.getPlayerList().getPlayer(job.playerUuid);
            if (level == null || player == null || !player.isAlive()) {
                releaseJobTickets(level, job);
                it.remove();
                continue;
            }
            if (level.getGameTime() > job.deadlineTick) {
                releaseJobTickets(level, job);
                it.remove();
                job.finished = true;
                job.callback.accept(LocatedResult.failed("message.mcamobcompat.starts.search_timeout",
                        job.rejectedReasons));
                continue;
            }

            stepJob(level, player, job, deadlineNanos);
            if (job.finished) {
                it.remove();
            }
        }
    }

    private static void stepJob(ServerLevel level, ServerPlayer player, SearchJob job, long deadlineNanos) {
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Structure structure = registry.get(job.targetStructureId);
        if (structure == null) {
            releaseJobTickets(level, job);
            job.finished = true;
            job.callback.accept(LocatedResult.failed("message.mcamobcompat.starts.structure_missing",
                    job.rejectedReasons));
            return;
        }

        while (!job.candidateChunks.isEmpty() && job.inspectedCandidates < job.maxCandidates
                && System.nanoTime() < deadlineNanos) {
            ChunkPos cpos = job.candidateChunks.pollFirst();
            if (cpos == null) break;
            if (!level.getWorldBorder().isWithinBounds(cpos)) {
                job.rejectedReasons.add("border@" + cpos);
                continue;
            }

            // Fast negative check before touching chunk generation!
            StructureCheckResult check = DestinyPlatform.checkStructurePresence(
                    level, cpos, structure, job.placement, false);
            if (check == StructureCheckResult.START_NOT_PRESENT) {
                continue;
            }
            if (!job.allowNewChunks && !level.hasChunk(cpos.x, cpos.z)) {
                job.rejectedReasons.add("unloaded_chunk@" + cpos);
                continue;
            }

            job.inspectedCandidates++;
            holdTicket(level, job, cpos);
            ChunkAccess startChunk = DestinyPlatform.getStructureStartsChunk(level, cpos.x, cpos.z, job.allowNewChunks);
            if (startChunk == null) {
                releaseTicket(level, job, cpos);
                job.rejectedReasons.add("chunk_unavailable@" + cpos);
                continue;
            }
            StructureStart start = startChunk.getStartForStructure(structure);
            if (start == null || !start.isValid()) {
                releaseTicket(level, job, cpos);
                continue;
            }

            // Load the landing chunk to FULL only after confirming a valid StructureStart!
            ChunkAccess fullChunk = DestinyPlatform.getFullChunk(level, cpos.x, cpos.z, job.allowNewChunks);
            if (fullChunk == null) {
                releaseTicket(level, job, cpos);
                job.rejectedReasons.add("full_chunk_unavailable@" + cpos);
                continue;
            }

            BlockPos center = start.getBoundingBox().getCenter();
            FactionMembershipProvider.OwnerResolution owner = null;
            if (job.rule.requiresMembership()) {
                Optional<FactionMembershipProvider> provOpt = SettlementCatalog.provider(job.rule.membershipProviderId());
                if (provOpt.isEmpty() || !provOpt.get().isAvailable()) {
                    releaseJobTickets(level, job);
                    job.finished = true;
                    job.callback.accept(LocatedResult.failed("message.mcamobcompat.starts.valarian.unavailable",
                            job.rejectedReasons));
                    return;
                }
                owner = provOpt.get().resolveOwner(level, start, job.targetStructureId, center);
                if (owner.kind() == FactionMembershipProvider.OwnerKind.HOSTILE_UNJOINABLE
                        || owner.kind() == FactionMembershipProvider.OwnerKind.AMBIGUOUS
                        || owner.kind() == FactionMembershipProvider.OwnerKind.UNAVAILABLE) {
                    releaseTicket(level, job, cpos);
                    job.rejectedReasons.add("owner_" + owner.kind().name().toLowerCase() + "@" + cpos);
                    continue;
                }
            }

            SafeLandingEvaluator.Evaluation eval = SafeLandingEvaluator.evaluateStructure(
                    level, start, job.rule, player, job.allowUnderwater);
            if (!eval.safe() || eval.landing() == null) {
                releaseTicket(level, job, cpos);
                job.rejectedReasons.add(eval.reason() + "@" + cpos);
                continue;
            }

            // Hold handoff ticket on landing chunk and release search job tickets.
            ChunkPos landingChunk = new ChunkPos(eval.landing());
            holdHandoffTicket(level, job.playerUuid, landingChunk);
            releaseJobTickets(level, job);
            recordCacheHit(level, job.targetStructureId, job.origin, cpos);
            job.finished = true;
            job.callback.accept(new LocatedResult(true, level, job.targetStructureId, cpos, start,
                    eval.landing(), owner, "", job.rejectedReasons));
            return;
        }

        if (job.candidateChunks.isEmpty() || job.inspectedCandidates >= job.maxCandidates) {
            releaseJobTickets(level, job);
            job.finished = true;
            job.callback.accept(LocatedResult.failed("message.mcamobcompat.starts.none_found", job.rejectedReasons));
        }
    }

    /**
     * Bounded read-only dry-run probe using already-generated chunks ONLY (zero generation, zero teleport,
     * zero membership or Destiny mutation). Used by {@code /mcamobcompat starts probe <id>}.
     */
    public static LocatedResult probeExistingTerrain(ServerLevel level, BlockPos origin,
                                                     SettlementRule rule, ResourceLocation structureId,
                                                     ServerPlayer viewer) {
        List<String> rejected = new ArrayList<>();
        if (level == null || rule == null || structureId == null) {
            return LocatedResult.failed("invalid_probe_arguments", rejected);
        }
        Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Optional<Holder.Reference<Structure>> holderOpt =
                registry.getHolder(ResourceKey.create(Registries.STRUCTURE, structureId));
        if (holderOpt.isEmpty()) {
            return LocatedResult.failed("structure_not_registered:" + structureId, rejected);
        }
        int radius = Math.min(96, ConfigAccess.integer(McaMobCompatConfig.SERVER.settlementStartsSearchRadiusChunks, 96));
        Deque<ChunkPos> candidates = enumerateCandidateChunks(level, holderOpt.get(), structureId, origin, radius, 48);
        Structure structure = holderOpt.get().value();
        boolean allowUnderwater = ConfigAccess.bool(McaMobCompatConfig.SERVER.settlementStartsAllowUnderwater, false);

        int checked = 0;
        while (!candidates.isEmpty() && checked < 16) {
            ChunkPos cpos = candidates.pollFirst();
            if (cpos == null || !level.hasChunk(cpos.x, cpos.z)) {
                continue;
            }
            checked++;
            ChunkAccess chunk = DestinyPlatform.getStructureStartsChunk(level, cpos.x, cpos.z, false);
            if (chunk == null) continue;
            StructureStart start = chunk.getStartForStructure(structure);
            if (start == null || !start.isValid()) continue;

            FactionMembershipProvider.OwnerResolution owner = null;
            if (rule.requiresMembership()) {
                Optional<FactionMembershipProvider> prov = SettlementCatalog.provider(rule.membershipProviderId());
                owner = prov.map(p -> p.resolveOwner(level, start, structureId, start.getBoundingBox().getCenter()))
                        .orElse(FactionMembershipProvider.OwnerResolution.unavailable("missing_provider"));
            }
            SafeLandingEvaluator.Evaluation eval = SafeLandingEvaluator.evaluateStructure(
                    level, start, rule, viewer, allowUnderwater);
            if (eval.safe()) {
                return new LocatedResult(true, level, structureId, cpos, start, eval.landing(), owner, "", rejected);
            }
            rejected.add(eval.reason() + "@" + cpos);
        }
        return LocatedResult.failed("no_loaded_safe_candidate (inspected " + checked + " loaded chunk(s))", rejected);
    }

    private static Deque<ChunkPos> enumerateCandidateChunks(ServerLevel level, Holder<Structure> holder,
                                                            ResourceLocation structureId, BlockPos origin,
                                                            int radiusChunks, int cap) {
        Deque<ChunkPos> queue = new ArrayDeque<>();
        Set<ChunkPos> seen = new LinkedHashSet<>();

        // Check brief candidate cache first (never caches permissions or live threats).
        CacheKey ckey = cacheKey(level, structureId, origin);
        CacheEntry cached = CANDIDATE_CACHE.get(ckey);
        if (cached != null && level.getGameTime() <= cached.expiresAtTick()) {
            for (ChunkPos cp : cached.candidates()) {
                if (seen.add(cp)) queue.addLast(cp);
            }
        }

        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        List<StructurePlacement> placements = state.getPlacementsForStructure(holder);
        int originChunkX = origin.getX() >> 4;
        int originChunkZ = origin.getZ() >> 4;

        for (StructurePlacement placement : placements) {
            if (placement instanceof ConcentricRingsStructurePlacement rings) {
                List<ChunkPos> ringPositions = state.getRingPositionsFor(rings);
                if (ringPositions != null) {
                    List<ChunkPos> sorted = new ArrayList<>(ringPositions);
                    sorted.sort(Comparator.comparingLong(cp -> chunkDistSq(cp, originChunkX, originChunkZ)));
                    for (ChunkPos cp : sorted) {
                        if (Math.abs(cp.x - originChunkX) <= radiusChunks
                                && Math.abs(cp.z - originChunkZ) <= radiusChunks
                                && seen.add(cp)) {
                            queue.addLast(cp);
                            if (queue.size() >= cap) return queue;
                        }
                    }
                }
            } else if (placement instanceof RandomSpreadStructurePlacement spread) {
                int spacing = Math.max(1, spread.spacing());
                int centerRegX = Math.floorDiv(originChunkX, spacing);
                int centerRegZ = Math.floorDiv(originChunkZ, spacing);
                int maxRegRadius = Math.max(1, (radiusChunks / spacing) + 1);
                long seed = state.getLevelSeed();

                for (int r = 0; r <= maxRegRadius && queue.size() < cap; r++) {
                    for (int dx = -r; dx <= r && queue.size() < cap; dx++) {
                        for (int dz = -r; dz <= r && queue.size() < cap; dz++) {
                            if (r > 0 && Math.abs(dx) != r && Math.abs(dz) != r) continue;
                            ChunkPos cp = spread.getPotentialStructureChunk(seed, centerRegX + dx, centerRegZ + dz);
                            if (Math.abs(cp.x - originChunkX) <= radiusChunks
                                    && Math.abs(cp.z - originChunkZ) <= radiusChunks
                                    && seen.add(cp)) {
                                queue.addLast(cp);
                            }
                        }
                    }
                }
            }
        }
        return queue;
    }

    private static void holdTicket(ServerLevel level, SearchJob job, ChunkPos pos) {
        if (level != null && job.heldTickets.add(pos)) {
            level.getChunkSource().addRegionTicket(START_TICKET, pos, 1, pos);
        }
    }

    private static void releaseTicket(ServerLevel level, SearchJob job, ChunkPos pos) {
        if (level != null && job.heldTickets.remove(pos)) {
            level.getChunkSource().removeRegionTicket(START_TICKET, pos, 1, pos);
        }
    }

    private static void releaseJobTickets(ServerLevel level, SearchJob job) {
        if (level == null || job == null) return;
        for (ChunkPos pos : job.heldTickets) {
            level.getChunkSource().removeRegionTicket(START_TICKET, pos, 1, pos);
        }
        job.heldTickets.clear();
    }

    public static void holdHandoffTicket(ServerLevel level, UUID playerUuid, ChunkPos pos) {
        if (level == null || playerUuid == null || pos == null) return;
        Set<ChunkPos> set = HANDOFF_TICKETS.computeIfAbsent(playerUuid, ignored -> new LinkedHashSet<>());
        HANDOFF_DIMS.put(playerUuid, level.dimension());
        if (set.add(pos)) {
            level.getChunkSource().addRegionTicket(START_TICKET, pos, 2, pos);
        }
    }

    public static void releaseHandoffTickets(MinecraftServer server, UUID playerUuid) {
        Set<ChunkPos> set = HANDOFF_TICKETS.remove(playerUuid);
        ResourceKey<net.minecraft.world.level.Level> dim = HANDOFF_DIMS.remove(playerUuid);
        if (server == null || set == null || dim == null) return;
        ServerLevel level = server.getLevel(dim);
        if (level == null) return;
        for (ChunkPos pos : set) {
            level.getChunkSource().removeRegionTicket(START_TICKET, pos, 2, pos);
        }
    }

    public static void cancel(MinecraftServer server, UUID playerUuid) {
        SearchJob job = ACTIVE_JOBS.remove(playerUuid);
        if (job != null && server != null) {
            releaseJobTickets(server.getLevel(job.dimKey), job);
            job.finished = true;
        }
        releaseHandoffTickets(server, playerUuid);
    }

    public static void clear(MinecraftServer server) {
        if (server != null) {
            for (SearchJob job : ACTIVE_JOBS.values()) {
                releaseJobTickets(server.getLevel(job.dimKey), job);
            }
            for (UUID playerUuid : new ArrayList<>(HANDOFF_TICKETS.keySet())) {
                releaseHandoffTickets(server, playerUuid);
            }
        }
        ACTIVE_JOBS.clear();
        HANDOFF_TICKETS.clear();
        HANDOFF_DIMS.clear();
        CANDIDATE_CACHE.clear();
    }

    public static void invalidateCache() {
        CANDIDATE_CACHE.clear();
    }

    private static CacheKey cacheKey(ServerLevel level, ResourceLocation structureId, BlockPos origin) {
        return new CacheKey(level.dimension().location(), level.getSeed(), SettlementCatalog.revision(),
                structureId, origin.getX() >> 9, origin.getZ() >> 9);
    }

    private static void recordCacheHit(ServerLevel level, ResourceLocation structureId,
                                       BlockPos origin, ChunkPos hit) {
        CacheKey key = cacheKey(level, structureId, origin);
        if (CANDIDATE_CACHE.size() >= CACHE_LIMIT) {
            Iterator<CacheKey> it = CANDIDATE_CACHE.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        CANDIDATE_CACHE.put(key, new CacheEntry(List.of(hit), level.getGameTime() + CACHE_TTL_TICKS));
    }

    private static long chunkDistSq(ChunkPos cp, int ox, int oz) {
        long dx = cp.x - ox;
        long dz = cp.z - oz;
        return dx * dx + dz * dz;
    }
}
