package dev.otectus.mcamobcompat.destiny;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.neoforged.fml.ModList;

import java.util.Set;

/**
 * Tiny NeoForge 1.21.1 platform adapter for {@code ChunkStatus}, {@code EntityDimensions}, and
 * {@code ModList} so the rest of the {@code destiny} package stays byte-identical across loaders.
 */
public final class DestinyPlatform {

    private DestinyPlatform() {
    }

    public static boolean isModLoaded(String modId) {
        if ("minecraft".equals(modId)) {
            return true;
        }
        try {
            return ModList.get().isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static float entityWidth(EntityDimensions dims) {
        return dims == null ? 0.6F : dims.width();
    }

    public static float entityHeight(EntityDimensions dims) {
        return dims == null ? 1.8F : dims.height();
    }

    public static ChunkAccess getStructureStartsChunk(ServerLevel level, int chunkX, int chunkZ, boolean load) {
        return level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.STRUCTURE_STARTS, load);
    }

    public static StructureCheckResult checkStructurePresence(ServerLevel level, ChunkPos pos, Structure structure,
                                                              StructurePlacement placement, boolean skipKnown) {
        return placement == null
                ? StructureCheckResult.CHUNK_LOAD_NEEDED
                : level.structureManager().checkStructurePresence(pos, structure, placement, skipKnown);
    }

    public static ChunkAccess getFullChunk(ServerLevel level, int chunkX, int chunkZ, boolean load) {
        return level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, load);
    }

    public static boolean teleportPlayerOnce(ServerPlayer player, ServerLevel targetLevel, BlockPos landing) {
        if (player == null || targetLevel == null || landing == null) {
            return false;
        }
        double x = landing.getX() + 0.5D;
        double y = landing.getY();
        double z = landing.getZ() + 0.5D;
        boolean ok = player.teleportTo(targetLevel, x, y, z, Set.of(), player.getYRot(), player.getXRot());
        if (!ok) {
            return false;
        }
        // Synthetic test players may borrow a FakePlayer's no-op connection whose player field differs.
        if (player.serverLevel() == targetLevel && player.connection != null && player.connection.player != player) {
            player.moveTo(x, y, z, player.getYRot(), player.getXRot());
        }
        return player.serverLevel() == targetLevel
                && player.blockPosition().distSqr(landing) <= 16.0D;
    }

    public static void clearDestinyEffects(ServerPlayer player) {
        if (player == null) return;
        player.removeEffect(net.minecraft.world.effect.MobEffects.INVISIBILITY);
        player.removeEffect(net.minecraft.world.effect.MobEffects.HEALTH_BOOST);
    }
}
