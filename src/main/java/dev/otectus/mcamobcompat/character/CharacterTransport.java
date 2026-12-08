package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.event.ProxyShapeHandler;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.carryon.CarryOnState;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps a character's hidden MCA person with its actor while the actor is serialized out of the level --
 * carried by a player through Carry On -- and reunites the exact pair when the actor is put back down
 * ({@link OperationKind#TRANSPORT}).
 *
 * <p><b>Never recreated, never leaked.</b> Carry On removes a picked-up actor with
 * {@code UNLOADED_WITH_PLAYER} before setting the player's carry tag, and places a fresh instance from the
 * actor's NBT when put down, possibly in another chunk or dimension or after a restart. This opens a durable
 * {@link OperationKind#TRANSPORT} operation the moment the actor leaves with a player, follows the carrier
 * so both carrier and observers still see the character's MCA appearance, uses at most a short, bounded chunk
 * ticket when the person was left in an unloaded chunk, and settles only once the exact person is reunited
 * with the placed actor.
 */
public final class CharacterTransport {

    private static final String KEY_CARRIER = "Carrier";
    private static final String KEY_SOURCE_DIM = "SourceDimension";
    private static final String KEY_SOURCE_X = "SourceX";
    private static final String KEY_SOURCE_Y = "SourceY";
    private static final String KEY_SOURCE_Z = "SourceZ";
    private static final String KEY_DEST_DIM = "DestinationDimension";
    private static final String KEY_DEST_X = "DestinationX";
    private static final String KEY_DEST_Y = "DestinationY";
    private static final String KEY_DEST_Z = "DestinationZ";
    private static final String KEY_MISSING_TICKS = "MissingCarrierTicks";
    private static final int ABANDONED_TRANSPORT_TICKS = 3;

    /** How often active carriers are synced with the person they carry, in server ticks. */
    private static final int CARRIER_SYNC_INTERVAL = 5;

    /** Hard ceiling on how long a temporary rendezvous chunk ticket may stay forced, in server ticks. */
    private static final long TICKET_TIMEOUT_TICKS = 100L;

    /**
     * Vertical offset (blocks above the carrier) where a carried actor's hidden identity waits. Keeping
     * it in the same chunk lets clients track its synced MCA appearance while lifting it clear of the
     * carrier's eyes, crosshair and reach so it can never intercept block placement or interaction rays.
     */
    public static final double CARRIER_Y_OFFSET = 12.0D;

    private record TicketKey(ResourceKey<Level> dimension, ChunkPos chunk) {
    }

    /** Chunks that THIS class forced (so we never unforce another mod's ticket), mapped to expiry game time. */
    private static final Map<TicketKey, Long> TICKETS = new ConcurrentHashMap<>();

    private CharacterTransport() {
    }

    /**
     * An actor left a server level with {@code UNLOADED_WITH_PLAYER} (Carry On pickup). Records the durable
     * transport operation with the person's current location so it can be found even after a chunk unload or
     * dimension change.
     */
    public static void onActorUnloadedWithPlayer(ServerLevel level, Mob actor) {
        if (level == null || actor == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return;
        }
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        if (entry == null || entry.proxyUuid() == null || data.isQuarantined(actor.getUUID())) {
            return;
        }
        Villager proxy = GuardProxy.proxyOf(actor);
        if (proxy == null) {
            proxy = RecoveryOperations.resolvePerson(server, entry.proxyUuid());
        }
        CompoundTag evidence = new CompoundTag();
        if (proxy != null) {
            GuardProxy.hide(proxy);
            writeSource(evidence, proxy.level().dimension().location(), proxy.getX(), proxy.getY(), proxy.getZ());
        } else {
            writeSource(evidence, level.dimension().location(), actor.getX(), actor.getY(), actor.getZ());
        }
        ServerPlayer carrier = findCarrier(server, actor.getUUID());
        if (carrier != null) {
            evidence.putUUID(KEY_CARRIER, carrier.getUUID());
        }
        long now = server.overworld().getGameTime();
        GuardIdentityData.Operation existing = data.pendingOperation(OperationKind.TRANSPORT, actor.getUUID());
        if (existing == null) {
            data.addOperation(OperationKind.TRANSPORT, actor.getUUID(), entry.proxyUuid(),
                    entry.lastTransition(), entry.generation(), now, "actor picked up for transport", evidence);
        } else {
            data.updateOperation(existing, evidence, "actor picked up for transport", now);
        }
        if (proxy != null && proxy.isAlive()) {
            if (carrier != null) {
                followCarrier(proxy, carrier);
            } else {
                GuardProxy.hide(proxy);
                proxy.moveTo(proxy.getX(), proxy.getY() + CARRIER_Y_OFFSET, proxy.getZ(),
                        proxy.getYRot(), proxy.getXRot());
                proxy.setDeltaMovement(0.0D, 0.0D, 0.0D);
                proxy.refreshDimensions();
            }
            ProxyPairs.broadcastCarried(entry, proxy);
        }
    }

    /**
     * An actor with a link joined a server level. If it has a pending transport operation (it was just placed
     * back into the world), reunites it with its exact person immediately or opens a bounded chunk ticket at
     * the person's last known position.
     */
    public static void onActorPlaced(ServerLevel level, Mob actor) {
        if (level == null || actor == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return;
        }
        GuardIdentityData.Operation operation = data.pendingOperation(OperationKind.TRANSPORT, actor.getUUID());
        if (operation == null) {
            return;
        }
        if (reunite(server, data, operation, actor)) {
            return;
        }
        CompoundTag evidence = operation.data();
        writeDestination(evidence, level.dimension().location(), actor.getX(), actor.getY(), actor.getZ());
        long now = server.overworld().getGameTime();
        data.updateOperation(operation, evidence, "actor placed; locating person", now);
        ensureSourceLoaded(server, evidence, now);
        reunite(server, data, operation, actor);
    }

    /**
     * Periodic server-tick maintenance: expires temporary chunk tickets and keeps each carried actor's hidden
     * person moving with its carrier so observers and the carrier still draw the MCA character.
     */
    public static void onServerTick(MinecraftServer server) {
        if (server == null || server.getTickCount() % CARRIER_SYNC_INTERVAL != 0) {
            return;
        }
        long now = server.overworld().getGameTime();
        releaseExpiredTickets(server, now);
        if (!ModIntegrations.carryOn().isPresent()) {
            return;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID carried = CarryOnState.carriedEntity(player);
            if (carried == null) {
                continue;
            }
            GuardIdentityData.Entry entry = data.find(carried);
            if (entry == null || entry.proxyUuid() == null || data.isQuarantined(carried)) {
                continue;
            }
            GuardIdentityData.Operation operation = data.pendingOperation(OperationKind.TRANSPORT, carried);
            CompoundTag evidence = operation == null ? new CompoundTag() : operation.data();
            boolean changed = false;
            if (!evidence.hasUUID(KEY_CARRIER) || !player.getUUID().equals(evidence.getUUID(KEY_CARRIER))) {
                evidence.putUUID(KEY_CARRIER, player.getUUID());
                changed = true;
            }
            if (!evidence.contains(KEY_SOURCE_DIM)) {
                writeSource(evidence, player.level().dimension().location(),
                        player.getX(), player.getY(), player.getZ());
                changed = true;
            }
            if (operation == null) {
                operation = data.addOperation(OperationKind.TRANSPORT, carried, entry.proxyUuid(),
                        entry.lastTransition(), entry.generation(), now, "carrying actor", evidence);
                changed = false;
            }
            Villager person = resolveOrLoadPerson(server, entry.proxyUuid(), evidence, now);
            if (person != null && person.isAlive()) {
                followCarrier(person, player);
                String currentDim = player.level().dimension().location().toString();
                if (!currentDim.equals(evidence.getString(KEY_SOURCE_DIM))
                        || distanceSq(evidence, player.getX(), player.getY(), player.getZ()) > 16.0D) {
                    writeSource(evidence, player.level().dimension().location(),
                            player.getX(), player.getY(), player.getZ());
                    changed = true;
                }
                ProxyPairs.broadcastCarried(entry, person);
            }
            if (changed) {
                data.updateOperation(operation, evidence, null, now);
            }
        }
    }

    /** Recovery tick (once a second): finishes any pending transport whose actor or carrier has reappeared. */
    static void tick(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Operation operation) {
        long now = server.overworld().getGameTime();
        releaseExpiredTickets(server, now);
        Mob actor = GuardIdentityStore.resolveLoaded(server, operation.actor());
        if (actor != null && actor.isAlive()) {
            if (!reunite(server, data, operation, actor)) {
                CompoundTag evidence = operation.data();
                ensureSourceLoaded(server, evidence, now);
                reunite(server, data, operation, actor);
            }
            return;
        }
        CompoundTag evidence = operation.data();
        if (evidence.hasUUID(KEY_CARRIER) && operation.actor() != null) {
            ServerPlayer carrier = server.getPlayerList().getPlayer(evidence.getUUID(KEY_CARRIER));
            if (carrier != null) {
                if (operation.actor().equals(CarryOnState.carriedEntity(carrier))) {
                    if (evidence.contains(KEY_MISSING_TICKS)) {
                        evidence.remove(KEY_MISSING_TICKS);
                        data.updateOperation(operation, evidence, null, now);
                    }
                    Villager person = operation.identity() == null ? null
                            : resolveOrLoadPerson(server, operation.identity(), evidence, now);
                    if (person != null && person.isAlive()) {
                        followCarrier(person, carrier);
                        GuardIdentityData.Entry entry = data.find(operation.actor());
                        if (entry != null) {
                            ProxyPairs.broadcastCarried(entry, person);
                        }
                    }
                    return;
                }
                ServerPlayer reboundCarrier = findCarrier(server, operation.actor());
                if (reboundCarrier != null) {
                    evidence.putUUID(KEY_CARRIER, reboundCarrier.getUUID());
                    evidence.remove(KEY_MISSING_TICKS);
                    data.updateOperation(operation, evidence, "carrier changed", now);
                    return;
                }
                int missing = evidence.getInt(KEY_MISSING_TICKS) + 1;
                if (missing == 1) {
                    ensureSourceLoaded(server, evidence, now);
                    Mob reloaded = GuardIdentityStore.resolveLoaded(server, operation.actor());
                    if (reloaded != null && reloaded.isAlive()) {
                        reunite(server, data, operation, reloaded);
                        return;
                    }
                }
                if (missing >= ABANDONED_TRANSPORT_TICKS) {
                    releaseTicketFor(server, evidence);
                    data.settleOperation(operation,
                            "carrier no longer holds actor and actor did not appear; transport closed", now);
                    GuardIdentityData.Entry entry = data.find(operation.actor());
                    if (entry != null && entry.origin() == CharacterOrigin.ENLISTED_PERSON) {
                        Villager person = operation.identity() == null ? null
                                : RecoveryOperations.resolvePerson(server, operation.identity());
                        if (person != null && person.isAlive() && carrier.level() instanceof ServerLevel dest) {
                            if (person.level() != dest) {
                                person.teleportTo(dest, carrier.getX(), carrier.getY(), carrier.getZ(),
                                        Set.of(), carrier.getYRot(), carrier.getXRot());
                            } else {
                                person.moveTo(carrier.getX(), carrier.getY(), carrier.getZ(),
                                        carrier.getYRot(), carrier.getXRot());
                            }
                        }
                        data.setState(entry, CharacterState.AWAITING_ACTOR);
                        McaMobCompat.LOGGER.warn("Carry On transport for enlisted character {} ended without placing "
                                + "its actor; see /mcamobcompat characters repair.", entry.characterUuid());
                    }
                    return;
                }
                evidence.putInt(KEY_MISSING_TICKS, missing);
                data.updateOperation(operation, evidence, null, now);
            }
        }
    }

    /** Server side: whether an online player currently holds this transport operation's actor. */
    public static boolean isActivelyCarried(MinecraftServer server, GuardIdentityData.Operation operation) {
        return server != null && operation != null && operation.actor() != null
                && ModIntegrations.carryOn().isPresent() && findCarrier(server, operation.actor()) != null;
    }

    /**
     * The character entry a hidden identity belongs to while its actor is being transported (and therefore
     * unloaded from the level), or null. Used when a player starts or stops tracking the person.
     */
    public static GuardIdentityData.Entry carriedEntry(Villager proxy) {
        if (proxy == null || proxy.getServer() == null) {
            return null;
        }
        GuardIdentityData data = GuardIdentityStore.get(proxy.getServer());
        GuardIdentityData.Operation operation = data.pendingOperation(OperationKind.TRANSPORT, proxy.getUUID());
        return operation == null || operation.actor() == null ? null : data.find(operation.actor());
    }

    /** Server side: whether this hidden MCA identity belongs to an actor currently being carried. */
    public static boolean isCarriedProxy(Entity entity) {
        return entity instanceof Villager proxy && !proxy.level().isClientSide && carriedEntry(proxy) != null;
    }

    /** Server side: whether {@code actor} or {@code proxy} is currently held in Carry On transport or by a carrier. */
    public static boolean isCarried(MinecraftServer server, UUID actor, UUID proxy) {
        if (server == null) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if ((actor != null && data.pendingOperation(OperationKind.TRANSPORT, actor) != null)
                || (proxy != null && data.pendingOperation(OperationKind.TRANSPORT, proxy) != null)) {
            return true;
        }
        return actor != null && ModIntegrations.carryOn().isPresent() && findCarrier(server, actor) != null;
    }

    /** Releases every temporary chunk ticket held by this transport helper. Called on server stop. */
    public static void clear(MinecraftServer server) {
        if (server != null) {
            for (TicketKey key : List.copyOf(TICKETS.keySet())) {
                ServerLevel level = server.getLevel(key.dimension());
                if (level != null) {
                    level.setChunkForced(key.chunk().x, key.chunk().z, false);
                }
            }
        }
        TICKETS.clear();
    }

    /** How many temporary transport chunk tickets are currently forced, for diagnostics and tests. */
    public static int activeTicketCount() {
        return TICKETS.size();
    }

    // ------------------------------------------------------------------------------------- internals

    private static boolean reunite(MinecraftServer server, GuardIdentityData data,
                                   GuardIdentityData.Operation operation, Mob actor) {
        UUID identity = operation.identity();
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        long now = server.overworld().getGameTime();
        if (entry == null || data.isQuarantined(actor.getUUID()) || identity == null) {
            releaseTicketFor(server, operation.data());
            data.settleOperation(operation, "actor record missing or quarantined; transport closed", now);
            return true;
        }
        if (!identity.equals(entry.proxyUuid())) {
            releaseTicketFor(server, operation.data());
            data.settleOperation(operation, "character record no longer names this identity; transport closed", now);
            return true;
        }
        Villager person = RecoveryOperations.resolvePerson(server, identity);
        if (person == null || !person.isAlive()) {
            return false;
        }
        UUID named = GuardProxy.linkedGuardUuid(person);
        if (named != null && !named.equals(actor.getUUID())) {
            releaseTicketFor(server, operation.data());
            data.settleOperation(operation, "identity names another actor; transport closed without overwriting", now);
            return true;
        }
        if (person.level() != actor.level() && actor.level() instanceof ServerLevel dest) {
            person.teleportTo(dest, actor.getX(), actor.getY(), actor.getZ(), Set.of(),
                    actor.getYRot(), actor.getXRot());
            person = RecoveryOperations.resolvePerson(server, identity);
            if (person == null) {
                return false;
            }
        }
        releaseTicketFor(server, operation.data());
        data.settleOperation(operation, "actor placed; person reunited", now);
        GuardProxy.hide(person);
        person.refreshDimensions();
        GuardProxySync.pin(actor, person);
        ProxyPairs.broadcast(actor, person);
        return true;
    }

    private static void followCarrier(Villager person, ServerPlayer carrier) {
        double targetY = carrier.getY() + CARRIER_Y_OFFSET;
        if (person.level() != carrier.level() && carrier.level() instanceof ServerLevel dest) {
            person.teleportTo(dest, carrier.getX(), targetY, carrier.getZ(), Set.of(),
                    carrier.getYRot(), carrier.getXRot());
            person = RecoveryOperations.resolvePerson(carrier.getServer(), person.getUUID());
            if (person == null) {
                return;
            }
        }
        if (person.isPassenger()) {
            person.stopRiding();
        }
        GuardProxy.hide(person);
        person.moveTo(carrier.getX(), targetY, carrier.getZ(), carrier.getYRot(), carrier.getXRot());
        person.setDeltaMovement(0.0D, 0.0D, 0.0D);
        if (person.getBbWidth() > ProxyShapeHandler.CARRIED_PROXY_SIZE + 1.0E-3F
                || person.getBbHeight() > ProxyShapeHandler.CARRIED_PROXY_SIZE + 1.0E-3F) {
            person.refreshDimensions();
        }
    }

    private static Villager resolveOrLoadPerson(MinecraftServer server, UUID identity, CompoundTag evidence, long now) {
        Villager person = RecoveryOperations.resolvePerson(server, identity);
        if (person != null) {
            releaseTicketFor(server, evidence);
            return person;
        }
        ensureSourceLoaded(server, evidence, now);
        return RecoveryOperations.resolvePerson(server, identity);
    }

    private static void ensureSourceLoaded(MinecraftServer server, CompoundTag evidence, long now) {
        TicketKey key = ticketKey(evidence);
        if (key == null) {
            return;
        }
        ServerLevel level = server.getLevel(key.dimension());
        if (level == null) {
            return;
        }
        if (TICKETS.containsKey(key)) {
            TICKETS.put(key, now + TICKET_TIMEOUT_TICKS);
            return;
        }
        if (level.setChunkForced(key.chunk().x, key.chunk().z, true)) {
            TICKETS.put(key, now + TICKET_TIMEOUT_TICKS);
        }
    }

    private static void releaseTicketFor(MinecraftServer server, CompoundTag evidence) {
        TicketKey key = ticketKey(evidence);
        if (key != null && TICKETS.remove(key) != null) {
            ServerLevel level = server.getLevel(key.dimension());
            if (level != null) {
                level.setChunkForced(key.chunk().x, key.chunk().z, false);
            }
        }
    }

    private static void releaseExpiredTickets(MinecraftServer server, long now) {
        for (Iterator<Map.Entry<TicketKey, Long>> it = TICKETS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<TicketKey, Long> entry = it.next();
            if (entry.getValue() <= now) {
                it.remove();
                ServerLevel level = server.getLevel(entry.getKey().dimension());
                if (level != null) {
                    level.setChunkForced(entry.getKey().chunk().x, entry.getKey().chunk().z, false);
                }
            }
        }
    }

    private static TicketKey ticketKey(CompoundTag evidence) {
        if (evidence == null || !evidence.contains(KEY_SOURCE_DIM)) {
            return null;
        }
        ResourceLocation dimId = ResourceLocation.tryParse(evidence.getString(KEY_SOURCE_DIM));
        if (dimId == null) {
            return null;
        }
        BlockPos pos = BlockPos.containing(evidence.getDouble(KEY_SOURCE_X),
                evidence.getDouble(KEY_SOURCE_Y), evidence.getDouble(KEY_SOURCE_Z));
        return new TicketKey(ResourceKey.create(Registries.DIMENSION, dimId), new ChunkPos(pos));
    }

    private static ServerPlayer findCarrier(MinecraftServer server, UUID actor) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (actor.equals(CarryOnState.carriedEntity(player))) {
                return player;
            }
        }
        return null;
    }

    private static void writeSource(CompoundTag tag, ResourceLocation dim, double x, double y, double z) {
        tag.putString(KEY_SOURCE_DIM, dim.toString());
        tag.putDouble(KEY_SOURCE_X, x);
        tag.putDouble(KEY_SOURCE_Y, y);
        tag.putDouble(KEY_SOURCE_Z, z);
    }

    private static void writeDestination(CompoundTag tag, ResourceLocation dim, double x, double y, double z) {
        tag.putString(KEY_DEST_DIM, dim.toString());
        tag.putDouble(KEY_DEST_X, x);
        tag.putDouble(KEY_DEST_Y, y);
        tag.putDouble(KEY_DEST_Z, z);
    }

    private static double distanceSq(CompoundTag tag, double x, double y, double z) {
        double dx = tag.getDouble(KEY_SOURCE_X) - x;
        double dy = tag.getDouble(KEY_SOURCE_Y) - y;
        double dz = tag.getDouble(KEY_SOURCE_Z) - z;
        return dx * dx + dy * dy + dz * dz;
    }
}
