package dev.otectus.mcamobcompat.destiny;

import dev.otectus.mcamobcompat.integration.valarian.ValarianConquestReflection;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional, tightly bounded per-player, same-faction arrival targeting safeguard.
 *
 * <p>Disabled by default ({@code arrivalGuardTicks = 0}). Only armed after authoritative membership
 * verification succeeds, scoped strictly to one player, one faction, one landing region, and
 * expires immediately upon timeout, player aggression, departure, or dimension change.
 */
public final class ArrivalGuardTracker {

    private static final double MAX_RADIUS_SQR = 96.0D * 96.0D;

    private record Entry(String factionId, ResourceLocation dimension, BlockPos landing, long expiresAtTick) {
    }

    private static final Map<UUID, Entry> ACTIVE = new ConcurrentHashMap<>();

    private ArrivalGuardTracker() {
    }

    public static void arm(ServerPlayer player, String factionId, BlockPos landing, int guardTicks) {
        if (player == null || factionId == null || factionId.isBlank() || landing == null || guardTicks <= 0) {
            return;
        }
        int bounded = Math.min(guardTicks, 100);
        long now = player.level().getGameTime();
        ACTIVE.put(player.getUUID(), new Entry(factionId, player.level().dimension().location(),
                landing.immutable(), now + bounded));
    }

    public static void disarm(UUID playerUuid) {
        if (playerUuid != null) {
            ACTIVE.remove(playerUuid);
        }
    }

    public static boolean isProtectedFrom(Mob attacker, LivingEntity target) {
        if (!(target instanceof ServerPlayer player) || attacker == null || ACTIVE.isEmpty()) {
            return false;
        }
        Entry entry = ACTIVE.get(player.getUUID());
        if (entry == null) {
            return false;
        }
        long now = player.level().getGameTime();
        if (now > entry.expiresAtTick()
                || !player.level().dimension().location().equals(entry.dimension())
                || player.blockPosition().distSqr(entry.landing()) > MAX_RADIUS_SQR) {
            ACTIVE.remove(player.getUUID());
            return false;
        }
        String attackerTeam = ValarianConquestReflection.teamName(attacker);
        String playerTeam = ValarianConquestReflection.teamName(player);
        return entry.factionId().equals(attackerTeam) && entry.factionId().equals(playerTeam);
    }

    /** Immediately expires the safeguard if the player initiates aggression. */
    public static void onPlayerAggression(UUID playerUuid) {
        disarm(playerUuid);
    }

    public static void tick(MinecraftServer server) {
        if (server == null || ACTIVE.isEmpty()) {
            return;
        }
        long overworldTime = server.overworld().getGameTime();
        Iterator<Map.Entry<UUID, Entry>> it = ACTIVE.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Entry> e = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
            if (player == null || !player.isAlive() || overworldTime > e.getValue().expiresAtTick()) {
                it.remove();
            }
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }
}
