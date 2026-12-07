package dev.otectus.mcamobcompat.gametest;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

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
        // A network handler that sends nothing, borrowed from a fake player of its own.
        player.connection = FakePlayerFactory.get(level,
                new GameProfile(UUID.nameUUIDFromBytes(("mcamobcompat-net-" + name).getBytes()), name + "~")).connection;
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        if (creative) {
            player.setGameMode(GameType.CREATIVE);
        }
        level.addNewPlayer(player);
        return player;
    }

    static void leave(ServerPlayer player) {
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
