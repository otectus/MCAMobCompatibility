package dev.otectus.mcamobcompat.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Players for GameTests that need one in the level, which a fake player is not: a raid's hero (the raid
 * finds its heroes in the level), a player MCA's own Follow walks after (MCA finds them in the level), and an
 * offender MCA: Crime will charge (it ignores fake players, as automation). They are made the way the
 * Forge 1.20.1 build must make them, where vanilla's own {@code makeMockServerPlayerInLevel} throws, so both
 * builds' tests meet the same player.
 *
 * <p>Each is an ordinary {@code ServerPlayer} on a fake player's network handler, which sends nothing, added to
 * the level as a player joining would be, and taken out again with {@link #leave}.
 */
final class TestPlayers {

    private TestPlayers() {
    }

    /**
     * A new player, under a new UUID each time: MCA and MCA: Crime keep what happens to a player in the world's
     * save, so a name reused across runs would arrive already married, wanted or remembered.
     */
    static ServerPlayer join(ServerLevel level, String name, Vec3 at, boolean creative) {
        GameProfile profile = new GameProfile(UUID.randomUUID(), name);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, profile, ClientInformation.createDefault());
        // A mock connection with an active EmbeddedChannel and NeoForge attributes so mod menus and
        // CustomPacketPayloads work without NPE, while dropping all outgoing packets silently.
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player,
                CommonListenerCookie.createInitial(profile, false)) {
            @Override
            public void tick() {
            }

            @Override
            public void resetPosition() {
            }

            @Override
            public void disconnect(Component message) {
            }

            @Override
            public void send(Packet<?> packet) {
            }

            @Override
            public void send(Packet<?> packet, @Nullable PacketSendListener listener) {
            }
        };
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (creative) {
            player.setGameMode(GameType.CREATIVE);
        }
        level.addNewPlayer(player);
        return player;
    }

    static void leave(ServerPlayer player) {
        if (player.connection != null && player.connection.getConnection().channel() instanceof EmbeddedChannel ch) {
            ch.finishAndReleaseAll();
        }
        if (!player.isRemoved()) {
            player.serverLevel().removePlayerImmediately(player, Entity.RemovalReason.DISCARDED);
        }
    }

    /**
     * Discards what earlier batches left standing in the loaded world -- mobs, dropped items, projectiles --
     * so a batch that must run in a quiet world (a raid, a patrol, a timing run) is not met by another test's
     * Pillager still hunting, or another's trader still wandering. GameTest worlds are disposable; players are
     * left alone.
     */
    static int clearLeftovers(ServerLevel level) {
        List<Entity> leftovers = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity instanceof Mob || entity instanceof ItemEntity || entity instanceof Projectile) {
                leftovers.add(entity);
            }
        }
        leftovers.forEach(Entity::discard);
        return leftovers.size();
    }
}
