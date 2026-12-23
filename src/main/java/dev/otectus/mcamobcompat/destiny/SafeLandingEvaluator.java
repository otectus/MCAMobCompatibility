package dev.otectus.mcamobcompat.destiny;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Evaluates placed structure pieces and candidate landing coordinates for safe player arrival.
 *
 * <p>Prefers authored public paths, plazas, courtyards, doorways, and entrances over geometric
 * bounding-box centers; transforms local anchors by piece rotation; checks player-dimension clearance,
 * solid floor, hazard exclusion, walkable exit, and nearby live threats (including active AMBUSH
 * encounters and hostile mobs).
 */
public final class SafeLandingEvaluator {

    private static final double THREAT_RADIUS = 18.0D;
    private static final double AMBUSH_DANGER_RADIUS = 64.0D;

    /** Piece name fragments indicating restricted/dangerous interior rooms to avoid for landings. */
    private static final List<String> AVOID_PIECE_FRAGMENTS = List.of(
            "prison", "royal_tower", "throne", "arena", "dungeon", "boss", "vault", "crypt",
            "trap", "underground_bottom", "strong_room", "ruined");

    /** Piece name fragments preferred for PUBLIC_PATH landings. */
    private static final List<String> PUBLIC_PATH_FRAGMENTS = List.of(
            "town_center", "plaza", "street", "road", "path", "square", "market", "courtyard",
            "center", "main", "start", "meeting", "camp");

    /** Piece name fragments preferred for ENTRANCE landings. */
    private static final List<String> ENTRANCE_FRAGMENTS = List.of(
            "entrance", "enter", "gate", "bridge", "door", "front", "courtyard", "start", "main", "outpost");

    public record Evaluation(boolean safe, BlockPos landing, String reason, List<String> rejectedReasons) {
        public static Evaluation ok(BlockPos pos, String detail, List<String> rejected) {
            return new Evaluation(true, pos.immutable(), detail, List.copyOf(rejected));
        }

        public static Evaluation fail(String reason, List<String> rejected) {
            return new Evaluation(false, null, reason, List.copyOf(rejected));
        }
    }

    private SafeLandingEvaluator() {
    }

    /** Pure rotation helper transforming a local anchor offset by a piece's {@link Rotation}. */
    public static BlockPos rotateOffset(BlockPos localOffset, Rotation rotation) {
        if (localOffset == null || localOffset.equals(BlockPos.ZERO) || rotation == null) {
            return localOffset == null ? BlockPos.ZERO : localOffset;
        }
        int x = localOffset.getX();
        int y = localOffset.getY();
        int z = localOffset.getZ();
        return switch (rotation) {
            case CLOCKWISE_90 -> new BlockPos(-z, y, x);
            case CLOCKWISE_180 -> new BlockPos(-x, y, -z);
            case COUNTERCLOCKWISE_90 -> new BlockPos(z, y, -x);
            default -> localOffset;
        };
    }

    /** Evaluates a concrete loaded {@link StructureStart} and returns the best safe landing if one exists. */
    public static Evaluation evaluateStructure(ServerLevel level, StructureStart start, SettlementRule rule,
                                               ServerPlayer player, boolean allowUnderwater) {
        List<String> rejected = new ArrayList<>();
        if (level == null || start == null || !start.isValid() || rule == null) {
            return Evaluation.fail("invalid_structure_start", rejected);
        }
        EntityDimensions dims = player != null ? player.getDimensions(Pose.STANDING) : EntityDimensions.fixed(0.6F, 1.8F);
        boolean canSurviveWater = allowUnderwater && player != null && canSurviveUnderwater(player);
        boolean requireDry = rule.requireDryFloor() || !canSurviveWater;

        List<BlockPos> seeds = extractCandidateAnchors(start, rule);
        int maxOffset = Math.min(Math.max(4, rule.maxOffsetBlocks()), SettlementRule.MAX_OFFSET_CAP);

        for (BlockPos seed : seeds) {
            if (!level.getWorldBorder().isWithinBounds(seed)) {
                rejected.add("outside_world_border@" + seed.toShortString());
                continue;
            }
            BlockPos found = searchNearAnchor(level, seed, maxOffset, dims, requireDry, player, rule, rejected);
            if (found != null) {
                return Evaluation.ok(found, "verified_" + rule.arrivalStrategy().name().toLowerCase(Locale.ROOT), rejected);
            }
        }
        return Evaluation.fail("no_safe_landing", rejected);
    }

    /** Extracts prioritized candidate anchor points from placed structure pieces. */
    static List<BlockPos> extractCandidateAnchors(StructureStart start, SettlementRule rule) {
        List<StructurePiece> pieces = start.getPieces();
        record ScoredPiece(StructurePiece piece, int score, String name) {}
        List<ScoredPiece> scored = new ArrayList<>();
        for (StructurePiece piece : pieces) {
            String name = describePiece(piece).toLowerCase(Locale.ROOT);
            if (matchesAny(name, AVOID_PIECE_FRAGMENTS)) {
                continue;
            }
            int score = 0;
            if (rule.arrivalStrategy() == ArrivalStrategy.PUBLIC_PATH && matchesAny(name, PUBLIC_PATH_FRAGMENTS)) {
                score += 20;
            } else if (rule.arrivalStrategy() == ArrivalStrategy.ENTRANCE && matchesAny(name, ENTRANCE_FRAGMENTS)) {
                score += 20;
            } else if (rule.arrivalStrategy() == ArrivalStrategy.ANCHOR) {
                score += 10;
            }
            // Prefer lower, ground-level pieces over high towers/roofs.
            score -= Math.max(0, piece.getBoundingBox().minY() - start.getBoundingBox().minY()) / 4;
            scored.add(new ScoredPiece(piece, score, name));
        }
        scored.sort(Comparator.comparingInt(ScoredPiece::score).reversed());

        List<BlockPos> anchors = new ArrayList<>();
        int limit = Math.min(scored.size(), 6);
        for (int i = 0; i < limit; i++) {
            StructurePiece piece = scored.get(i).piece();
            BoundingBox bb = piece.getBoundingBox();
            BlockPos center = new BlockPos(bb.getCenter().getX(), bb.minY() + 1, bb.getCenter().getZ());
            if (rule.arrivalStrategy() == ArrivalStrategy.ANCHOR && !rule.anchorOffset().equals(BlockPos.ZERO)) {
                Rotation rot = piece.getRotation();
                BlockPos transformed = rotateOffset(rule.anchorOffset(), rot);
                anchors.add(center.offset(transformed));
            }
            if (rule.arrivalStrategy() == ArrivalStrategy.ENTRANCE) {
                // Probe outer edges of entrance/castle bounding box (courtyard / outside gate) before center.
                anchors.add(new BlockPos(bb.getCenter().getX(), bb.minY() + 1, bb.minZ() - 2));
                anchors.add(new BlockPos(bb.getCenter().getX(), bb.minY() + 1, bb.maxZ() + 2));
                anchors.add(new BlockPos(bb.minX() - 2, bb.minY() + 1, bb.getCenter().getZ()));
                anchors.add(new BlockPos(bb.maxX() + 2, bb.minY() + 1, bb.getCenter().getZ()));
            }
            anchors.add(center);
        }
        if (anchors.isEmpty()) {
            BoundingBox bb = start.getBoundingBox();
            anchors.add(new BlockPos(bb.getCenter().getX(), bb.minY() + 1, bb.getCenter().getZ()));
        }
        return anchors;
    }

    private static BlockPos searchNearAnchor(ServerLevel level, BlockPos anchor, int maxRadius,
                                             EntityDimensions dims, boolean requireDry,
                                             ServerPlayer player, SettlementRule rule,
                                             List<String> rejected) {
        int[] radii = {0, 3, 6, 10, 16, Math.min(24, maxRadius)};
        for (int r : radii) {
            if (r > maxRadius) continue;
            int step = r == 0 ? 1 : Math.max(2, r / 2);
            for (int dx = -r; dx <= r; dx += step) {
                for (int dz = -r; dz <= r; dz += step) {
                    if (r > 0 && Math.abs(dx) < r && Math.abs(dz) < r) {
                        continue;
                    }
                    int x = anchor.getX() + dx;
                    int z = anchor.getZ() + dz;
                    if (!level.hasChunk(x >> 4, z >> 4)) {
                        continue;
                    }
                    // Try both the piece's own interior floor Y and surface heightmap Y.
                    int surfaceY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                    BlockPos[] candidates = {
                            new BlockPos(x, surfaceY, z),
                            new BlockPos(x, anchor.getY(), z),
                            new BlockPos(x, anchor.getY() + 2, z),
                            new BlockPos(x, anchor.getY() - 2, z)
                    };
                    for (BlockPos pos : candidates) {
                        String fail = checkSpot(level, pos, dims, requireDry, player, rule);
                        if (fail == null) {
                            return pos;
                        }
                        if (rejected.size() < 24) {
                            rejected.add(fail + "@" + pos.toShortString());
                        }
                    }
                }
            }
        }
        return null;
    }

    /** Validates one exact standing position; returns null when safe, or a short refusal code. */
    public static String checkSpot(ServerLevel level, BlockPos feet, EntityDimensions dims,
                                   boolean requireDry, ServerPlayer player, SettlementRule rule) {
        if (feet.getY() <= level.getMinBuildHeight() + 2 || feet.getY() >= level.getMaxBuildHeight() - 3) {
            return "out_of_world_y";
        }
        if (!level.getWorldBorder().isWithinBounds(feet)) {
            return "outside_border";
        }
        BlockPos below = feet.below();
        BlockState floor = level.getBlockState(below);
        if (!floor.isFaceSturdy(level, below, Direction.UP) || isHazardBlock(floor)) {
            return "unsafe_floor";
        }
        // Avoid high roof/tree canopy landings where surrounding columns drop off sharply.
        if (floor.is(BlockTags.LEAVES) || floor.is(BlockTags.FENCES) || floor.is(BlockTags.WALLS)) {
            return "canopy_or_wall_top";
        }

        int heightCells = Math.max(2, (int) Math.ceil(DestinyPlatform.entityHeight(dims)));
        int halfWidth = DestinyPlatform.entityWidth(dims) > 1.0F ? 1 : 0;
        for (int dy = 0; dy < heightCells; dy++) {
            for (int dx = -halfWidth; dx <= halfWidth; dx++) {
                for (int dz = -halfWidth; dz <= halfWidth; dz++) {
                    BlockPos p = feet.offset(dx, dy, dz);
                    BlockState state = level.getBlockState(p);
                    if (isHazardBlock(state)) {
                        return "hazard_in_body";
                    }
                    if (!state.getCollisionShape(level, p).isEmpty()) {
                        return "blocked_clearance";
                    }
                    if (state.getFluidState().is(FluidTags.LAVA)) {
                        return "lava_fluid";
                    }
                    if (requireDry && state.getFluidState().is(FluidTags.WATER)) {
                        return "wet_floor";
                    }
                }
            }
        }

        // Require at least one adjacent walkable exit without a lethal drop (> 3 blocks).
        boolean hasExit = false;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos adj = feet.relative(dir);
            if (!level.getBlockState(adj).getCollisionShape(level, adj).isEmpty()) continue;
            if (!level.getBlockState(adj.above()).getCollisionShape(level, adj.above()).isEmpty()) continue;
            for (int drop = 1; drop <= 3; drop++) {
                BlockPos dropFloor = adj.below(drop);
                BlockState dfState = level.getBlockState(dropFloor);
                if (dfState.isFaceSturdy(level, dropFloor, Direction.UP) && !isHazardBlock(dfState)) {
                    hasExit = true;
                    break;
                }
            }
            if (hasExit) break;
        }
        if (!hasExit) {
            return "no_walkable_exit";
        }

        // Check nearby active threats & AMBUSH encounters!
        if (hasActiveAmbushDanger(level, feet)) {
            return "active_ambush_encounter";
        }
        if (hasImmediateHostileThreat(level, feet, player, rule)) {
            return "hostile_threat_nearby";
        }
        return null;
    }

    public static boolean isHazardBlock(BlockState state) {
        if (state == null) return true;
        return state.is(Blocks.LAVA) || state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE)
                || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CAMPFIRE) || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.POINTED_DRIPSTONE)
                || state.is(BlockTags.FIRE);
    }

    private static boolean hasActiveAmbushDanger(ServerLevel level, BlockPos pos) {
        AABB box = new AABB(pos).inflate(AMBUSH_DANGER_RADIUS);
        List<Mob> ambushMobs = level.getEntitiesOfClass(Mob.class, box,
                m -> m.isAlive() && m.getTags().contains("ambush_owned")
                        && !m.getTags().contains("ambush_captive"));
        return !ambushMobs.isEmpty();
    }

    private static boolean hasImmediateHostileThreat(ServerLevel level, BlockPos pos,
                                                     ServerPlayer player, SettlementRule rule) {
        AABB box = new AABB(pos).inflate(THREAT_RADIUS);
        String expectedFaction = rule != null ? rule.expectedFaction() : "";
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, Mob::isAlive)) {
            if (mob instanceof Enemy) {
                // Allow same-faction Valarian guards that will be allied post-join; reject Bandits / monsters.
                if (!expectedFaction.isEmpty()
                        && expectedFaction.equals(dev.otectus.mcamobcompat.integration.valarian
                        .ValarianConquestReflection.teamName(mob))) {
                    continue;
                }
                return true;
            }
            if (player != null && mob.getTarget() == player) {
                return true;
            }
        }
        return false;
    }

    public static boolean canSurviveUnderwater(ServerPlayer player) {
        return player.hasEffect(MobEffects.WATER_BREATHING) || player.hasEffect(MobEffects.CONDUIT_POWER);
    }

    private static String describePiece(StructurePiece piece) {
        if (piece instanceof PoolElementStructurePiece pool) {
            return String.valueOf(pool.getElement());
        }
        return piece.getClass().getSimpleName();
    }

    private static boolean matchesAny(String text, List<String> fragments) {
        for (String f : fragments) {
            if (text.contains(f)) {
                return true;
            }
        }
        return false;
    }
}
