package dev.otectus.mcamobcompat.network;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterTransport;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.destiny.DestinyPackets;
import dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WitchAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Tells each client exactly which MCA villagers are hidden identities, which native actor each stands
 * behind, and how that actor is to be drawn and clicked.
 *
 * <p>The client cannot see the persistent data that makes an identity one. Before 0.2.1 it guessed,
 * from synced flags and from which bridged guard was nearest -- which hid a real villager an operator
 * had made invisible, and drew the wrong guard whenever two stood close together. The server says so
 * outright instead: one association per character, carrying both UUIDs and both runtime entity ids,
 * matched on both, so a reused entity id or a stale entry can never select the wrong entity.
 *
 * <p><b>Protocol 2</b> (0.3.0) carries the whole association a client needs and nothing private: the
 * character UUID, the actor's and the identity's UUIDs and runtime ids, the dimension, the association
 * generation, the public appearance revision, the adapter's capabilities, and whether a plain click
 * routes to MCA and whether the actor is drawn as its MCA person. No family tree, hearts, contract or
 * native NBT is ever sent. The generation orders messages: an association from an older generation
 * never replaces a newer one, so a promotion's messages arriving out of order cannot pair a client with
 * the old actor again. Protocol 1 clients are refused at login, as the channel is required on both
 * sides; a client without the mod sees no floating proxies because it cannot join at all.
 *
 * <p>Sent when a player starts tracking either half, when a pair is created, committed or replaced,
 * after an editor save, and on the pair's heartbeat whenever anything in it changed (new runtime ids
 * after a dimension change included). A removal is sent when the player stops tracking the identity,
 * when the identity is discarded and when the character goes back to civilian life. The client keeps a
 * small bounded cache per level and drops it on logout. The receiving side is
 * {@code client.ClientProxyPairs}, reached only on a physical client.
 *
 * <p><b>Protocol 3</b> (0.3.1) adds a second message, {@link Policy}: the server's own decision, per
 * adapter, on whether its actors are bridged, whether a plain click routes to MCA and whether they are
 * drawn as MCA persons. It covers actors the client has no pair for yet, and it is authoritative: a
 * client's own module settings never override a server that switched an integration off. It is sent at
 * login and again whenever the server's configuration changes. The pair message is unchanged.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class ProxyPairs {

    /** Bumped whenever the message shape changes; mismatched sides refuse to connect. */
    public static final String PROTOCOL = "5";

    /** Upper bound on the adapters one policy message may carry, whatever a server sends. */
    static final int POLICY_LIMIT = 64;

    /** Client side: the server's policy, adapter id to flags; null until the server sent one. */
    private static volatile Map<String, Integer> clientPolicy;

    /** Client side: server-authoritative surrender feature toggle and redemption item id. */
    private static volatile boolean clientSurrenderEnabled = true;
    private static volatile String clientRedemptionItemId = SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID;

    /** Upper bound on the client cache per level, so a pathological server cannot grow it forever. */
    private static final int CLIENT_CACHE_LIMIT = 4096;

    /** Guards client association maps against concurrent access in singleplayer or worker threads. */
    private static final Object CLIENT_LOCK = new Object();

    /** Client side: identity UUID to its association, per client level. */
    private static final Map<Level, LinkedHashMap<UUID, Pair>> CLIENT = new WeakHashMap<>();

    /** Client side: actor UUID to identity UUID, per client level, for the renderer's hot path. */
    private static final Map<Level, Map<UUID, UUID>> CLIENT_ACTORS = new WeakHashMap<>();

    private ProxyPairs() {
    }

    /**
     * One association, as the server describes it. {@code remove} retracts an earlier one. Named
     * {@code Pair} since protocol 1; {@code guard} is the actor, of whatever adapter.
     */
    public record Pair(UUID character, UUID proxy, int proxyId, UUID guard, int guardId, ResourceLocation dimension,
                       int generation, int appearanceRevision, int capabilities, boolean enabled,
                       boolean mcaAppearance, byte surrenderState, int surrenderSeq, boolean remove) implements CustomPacketPayload {

        public static final Type<Pair> TYPE = new Type<>(McaMobCompat.id("proxy_pair"));

        public static final StreamCodec<FriendlyByteBuf, Pair> CODEC =
                StreamCodec.of((buffer, pair) -> pair.encode(buffer), Pair::decode);

        @Override
        public Type<Pair> type() {
            return TYPE;
        }

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(character);
            buffer.writeUUID(proxy);
            buffer.writeVarInt(proxyId);
            buffer.writeUUID(guard);
            buffer.writeVarInt(guardId);
            buffer.writeResourceLocation(dimension);
            buffer.writeVarInt(generation);
            buffer.writeVarInt(appearanceRevision);
            buffer.writeVarInt(capabilities);
            buffer.writeBoolean(enabled);
            buffer.writeBoolean(mcaAppearance);
            buffer.writeByte(surrenderState);
            buffer.writeVarInt(surrenderSeq);
            buffer.writeBoolean(remove);
        }

        public static Pair decode(FriendlyByteBuf buffer) {
            return new Pair(buffer.readUUID(), buffer.readUUID(), buffer.readVarInt(), buffer.readUUID(),
                    buffer.readVarInt(), buffer.readResourceLocation(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(),
                    buffer.readByte(), buffer.readVarInt(), buffer.readBoolean());
        }

        /** The capabilities the server granted, as a set. */
        public Set<Capability> capabilitySet() {
            return Capability.fromMask(capabilities);
        }

        /**
         * Whether an incoming association may replace the one held for the same identity: never one
         * from an older generation (a promotion's messages may arrive out of order), never an older
         * surrender sequence within the same actor, and a removal only of the exact runtime ids it names.
         * On the record rather than the channel class, so it can be pinned by {@code ProxyPairCodecTest}
         * without a network stack.
         */
        static boolean supersedes(Pair existing, Pair incoming) {
            if (existing == null) {
                return !incoming.remove();
            }
            if (incoming.generation() < existing.generation()) {
                return false;
            }
            if (incoming.remove()) {
                return existing.proxyId() == incoming.proxyId() && existing.guardId() == incoming.guardId();
            }
            if (incoming.generation() == existing.generation() && incoming.guardId() == existing.guardId()
                    && incoming.surrenderSeq() < existing.surrenderSeq()) {
                return false;
            }
            return true;
        }
    }

    /**
     * The server's policy per adapter, by adapter id: whether it bridges its actors at all
     * ({@link #BRIDGES}), whether a plain click routes to MCA ({@link #ROUTES}) and whether the actors
     * are drawn as their MCA persons ({@link #MCA_APPEARANCE}), plus server surrender toggle and
     * redemption item id. Bounded on decode; an unknown adapter id from a newer server is simply
     * never asked about.
     */
    public record Policy(Map<String, Integer> adapters, boolean surrenderEnabled, String redemptionItem) implements CustomPacketPayload {

        public static final int BRIDGES = 1;
        public static final int ROUTES = 2;
        public static final int MCA_APPEARANCE = 4;
        public static final int ROLE_OUTFITS = 8;
        public static final int CARRY_ON = 16;
        public static final int SPECIAL_MOBS_WITCHES = 32;
        public static final int VINERY_WINEMAKERS = 64;
        public static final int SURRENDER_DIALOGUE = 128;

        public static final Type<Policy> TYPE = new Type<>(McaMobCompat.id("proxy_policy"));

        public static final StreamCodec<FriendlyByteBuf, Policy> CODEC =
                StreamCodec.of((buffer, policy) -> policy.encode(buffer), Policy::decode);

        public Policy {
            adapters = Map.copyOf(adapters);
            redemptionItem = redemptionItem == null || redemptionItem.isBlank()
                    ? SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID : redemptionItem;
        }

        public Policy(Map<String, Integer> adapters) {
            this(adapters, true, SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID);
        }

        @Override
        public Type<Policy> type() {
            return TYPE;
        }

        public void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(adapters.size());
            for (Map.Entry<String, Integer> entry : adapters.entrySet()) {
                buffer.writeUtf(entry.getKey(), 256);
                buffer.writeByte(entry.getValue());
            }
            buffer.writeBoolean(surrenderEnabled);
            buffer.writeUtf(redemptionItem, 256);
        }

        public static Policy decode(FriendlyByteBuf buffer) {
            int size = buffer.readVarInt();
            if (size < 0 || size > POLICY_LIMIT) {
                throw new IllegalArgumentException("A policy of " + size + " adapters is out of bounds");
            }
            Map<String, Integer> adapters = new LinkedHashMap<>();
            for (int i = 0; i < size; i++) {
                adapters.put(buffer.readUtf(256), buffer.readByte() & 0xFF);
            }
            boolean surrenderEnabled = buffer.readBoolean();
            String redemptionItem = buffer.readUtf(256);
            return new Policy(adapters, surrenderEnabled, redemptionItem);
        }

        /** The flags for one adapter, or null when the server named no such adapter. */
        public Integer flags(String adapter) {
            return adapters.get(adapter);
        }
    }

    public record DestinyOfferPayload(DestinyPackets.Offer offer) implements CustomPacketPayload {
        public static final Type<DestinyOfferPayload> TYPE = new Type<>(McaMobCompat.id("destiny_offer"));
        public static final StreamCodec<FriendlyByteBuf, DestinyOfferPayload> CODEC =
                StreamCodec.of((buf, p) -> p.offer().encode(buf), buf -> new DestinyOfferPayload(DestinyPackets.Offer.decode(buf)));

        @Override
        public Type<DestinyOfferPayload> type() {
            return TYPE;
        }
    }

    public record DestinySelectPayload(DestinyPackets.Select select) implements CustomPacketPayload {
        public static final Type<DestinySelectPayload> TYPE = new Type<>(McaMobCompat.id("destiny_select"));
        public static final StreamCodec<FriendlyByteBuf, DestinySelectPayload> CODEC =
                StreamCodec.of((buf, p) -> p.select().encode(buf), buf -> new DestinySelectPayload(DestinyPackets.Select.decode(buf)));

        @Override
        public Type<DestinySelectPayload> type() {
            return TYPE;
        }
    }

    public record DestinyStatusPayload(DestinyPackets.Status status) implements CustomPacketPayload {
        public static final Type<DestinyStatusPayload> TYPE = new Type<>(McaMobCompat.id("destiny_status"));
        public static final StreamCodec<FriendlyByteBuf, DestinyStatusPayload> CODEC =
                StreamCodec.of((buf, p) -> p.status().encode(buf), buf -> new DestinyStatusPayload(DestinyPackets.Status.decode(buf)));

        @Override
        public Type<DestinyStatusPayload> type() {
            return TYPE;
        }
    }

    /** Registers the messages, on the mod bus. Handled on the main thread, NeoForge's default. */
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar(PROTOCOL)
                .playToClient(Pair.TYPE, Pair.CODEC, ProxyPairs::receive)
                .playToClient(Policy.TYPE, Policy.CODEC, ProxyPairs::receivePolicy)
                .playToClient(DestinyOfferPayload.TYPE, DestinyOfferPayload.CODEC, ProxyPairs::receiveDestinyOffer)
                .playToServer(DestinySelectPayload.TYPE, DestinySelectPayload.CODEC, ProxyPairs::receiveDestinySelect)
                .playToClient(DestinyStatusPayload.TYPE, DestinyStatusPayload.CODEC, ProxyPairs::receiveDestinyStatus);
    }

    private static void receive(Pair pair, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            dev.otectus.mcamobcompat.client.ClientProxyPairs.accept(pair);
        }
    }

    private static void receivePolicy(Policy policy, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            dev.otectus.mcamobcompat.client.ClientProxyPairs.acceptPolicy(policy);
        }
    }

    private static void receiveDestinyOffer(DestinyOfferPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            dev.otectus.mcamobcompat.client.DestinyOfferClient.acceptOffer(payload.offer());
        }
    }

    private static void receiveDestinySelect(DestinySelectPayload payload, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer sender) {
            SettlementStartCoordinator.handleSelectPacket(sender, payload.select());
        }
    }

    private static void receiveDestinyStatus(DestinyStatusPayload payload, IPayloadContext context) {
        if (FMLEnvironment.dist.isClient()) {
            dev.otectus.mcamobcompat.client.DestinyOfferClient.acceptStatus(payload.status());
        }
    }

    /** Server side: sends a player-scoped settlement start offer. */
    public static void sendDestinyOffer(ServerPlayer player, DestinyPackets.Offer offer) {
        if (player != null && offer != null) {
            PacketDistributor.sendToPlayer(player, new DestinyOfferPayload(offer));
        }
    }

    /** Server side: sends settlement start progress/confirmation/completion feedback. */
    public static void sendDestinyStatus(ServerPlayer player, DestinyPackets.Status status) {
        if (player != null && status != null) {
            PacketDistributor.sendToPlayer(player, new DestinyStatusPayload(status));
        }
    }

    /** Client side: submits a settlement selection or explicit citizenship confirmation to the server. */
    public static void sendDestinySelect(DestinyPackets.Select select) {
        if (select != null) {
            PacketDistributor.sendToServer(new DestinySelectPayload(select));
        }
    }

    // ---------------------------------------------------------------- client-side cache (common types)

    /**
     * Stores or retracts an association for this client level. An association from an older generation
     * than the one held for the same identity is ignored; a removal applies only to the exact runtime
     * ids it names. Called by the client receiver only.
     */
    public static void store(Level level, Pair pair) {
        if (level == null || pair == null || !level.dimension().location().equals(pair.dimension())) {
            return;
        }
        synchronized (CLIENT_LOCK) {
            LinkedHashMap<UUID, Pair> pairs = CLIENT.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
            Map<UUID, UUID> actors = CLIENT_ACTORS.computeIfAbsent(level, ignored -> new LinkedHashMap<>());
            Pair existing = pairs.get(pair.proxy());
            if (!Pair.supersedes(existing, pair)) {
                return;
            }
            if (pair.remove()) {
                if (existing != null) {
                    pairs.remove(pair.proxy());
                    actors.remove(existing.guard(), existing.proxy());
                }
                return;
            }
            if (existing != null) {
                pairs.remove(pair.proxy());
                actors.remove(existing.guard(), existing.proxy());
            }
            pairs.put(pair.proxy(), pair);
            actors.put(pair.guard(), pair.proxy());
            while (pairs.size() > CLIENT_CACHE_LIMIT) {
                UUID eldest = pairs.keySet().iterator().next();
                Pair dropped = pairs.remove(eldest);
                if (dropped != null) {
                    actors.remove(dropped.guard(), dropped.proxy());
                }
            }
        }
    }

    /** Drops every client association and the server's policy. Called on logout. */
    public static void clearClient() {
        synchronized (CLIENT_LOCK) {
            CLIENT.clear();
            CLIENT_ACTORS.clear();
        }
        clientPolicy = null;
        clientSurrenderEnabled = true;
        clientRedemptionItemId = SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID;
    }

    /** Stores the server's policy. Called by the client receiver only. */
    public static void storePolicy(Policy policy) {
        if (policy == null) {
            clientPolicy = null;
            clientSurrenderEnabled = true;
            clientRedemptionItemId = SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID;
        } else {
            clientPolicy = policy.adapters();
            clientSurrenderEnabled = policy.surrenderEnabled();
            clientRedemptionItemId = policy.redemptionItem();
        }
    }

    /** Client side: synchronized surrender stage of {@code actor}, or {@link SurrenderStage#NONE}. */
    public static SurrenderStage clientSurrenderState(Entity actor) {
        if (actor == null || !clientSurrenderEnabled()) {
            return SurrenderStage.NONE;
        }
        Pair pair = clientPairOfActor(actor);
        if (pair == null) {
            pair = clientPairOfCarried(actor);
        }
        return pair == null ? SurrenderStage.NONE : SurrenderStage.byCode(pair.surrenderState());
    }

    /** Client side: whether the server reports {@code actor} is calmly surrendered. */
    public static boolean isClientSurrendered(Entity actor) {
        return clientSurrenderState(actor) == SurrenderStage.SURRENDERED;
    }

    /** Client side: whether the server currently has surrender/redemption enabled. */
    public static boolean clientSurrenderEnabled() {
        return clientPolicy != null ? clientSurrenderEnabled : SurrenderConfig.enabled();
    }

    /** Client side: whether {@code stack} matches the server's configured redemption item. */
    public static boolean clientMatchesRedemptionItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (clientPolicy == null) {
            return SurrenderConfig.matchesRedemptionItem(stack);
        }
        ResourceLocation heldKey = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return heldKey != null && heldKey.toString().equals(clientRedemptionItemId);
    }

    /**
     * Client side: the server's policy flags for the adapter claiming this actor, or null while the server
     * has sent none (the moments after login) or when no adapter claims it.
     */
    public static Integer clientPolicyFlags(Entity actor) {
        Map<String, Integer> policy = clientPolicy;
        NativeCharacterAdapter adapter = policy == null ? null : NativeCharacterAdapters.claimant(actor);
        return adapter == null ? null : policy.get(adapter.id().toString());
    }

    /** Client side: whether the server allows talking with calmly surrendered hostile actors. */
    public static boolean clientAllowsSurrenderDialogue(Entity actor) {
        if (!clientSurrenderEnabled()) {
            return false;
        }
        if (clientPolicy != null) {
            Integer flags = clientPolicyFlags(actor);
            return flags != null && (flags & Policy.SURRENDER_DIALOGUE) != 0;
        }
        return SurrenderConfig.allowDialogue();
    }

    /**
     * Client side: whether Carry On may pick up this actor, as the server decided.
     */
    public static boolean clientAllowsCarryOn(Entity actor) {
        if (clientPolicy != null) {
            Integer flags = clientPolicyFlags(actor);
            if (flags == null || (flags & Policy.CARRY_ON) == 0) {
                return false;
            }
            if (WitchAdapter.isSpecialMobsWitch(actor) && (flags & Policy.SPECIAL_MOBS_WITCHES) == 0) {
                return false;
            }
            if (WanderingTraderAdapter.isVineryWinemaker(actor) && (flags & Policy.VINERY_WINEMAKERS) == 0) {
                return false;
            }
            return true;
        }
        return ModIntegrations.carryOn().allowsCarrying();
    }

    /**
     * Client side: whether this freshly spawned or unlinked world actor is expected to receive an MCA
     * appearance from the server, so the client can briefly hold off drawing its native body until the pair arrives.
     */
    public static boolean clientExpectsMcaAppearance(Mob actor) {
        if (actor == null) {
            return false;
        }
        if (clientPolicy != null) {
            Integer flags = clientPolicyFlags(actor);
            if (flags == null || (flags & Policy.BRIDGES) == 0 || (flags & Policy.MCA_APPEARANCE) == 0) {
                return false;
            }
            if (WitchAdapter.isSpecialMobsWitch(actor) && (flags & Policy.SPECIAL_MOBS_WITCHES) == 0) {
                return false;
            }
            if (WanderingTraderAdapter.isVineryWinemaker(actor) && (flags & Policy.VINERY_WINEMAKERS) == 0) {
                return false;
            }
            return true;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        return adapter != null && adapter.appearanceMode() == AppearanceMode.MCA
                && adapter.capabilities(actor).contains(Capability.MCA_APPEARANCE);
    }

    /**
     * Client side: whether a plain click on this actor belongs to MCA, as the server decided. The pair
     * answers for a paired actor; otherwise the server's policy for its adapter does, so a client's own
     * module settings never override a server that switched an integration off. Only while no policy has
     * arrived yet is the client's own reading of the (server-synced) options used.
     */
    public static boolean clientRoutes(Entity actor) {
        Pair pair = clientPairOfActor(actor);
        if (pair != null) {
            return pair.enabled();
        }
        if (clientPolicy != null) {
            Integer flags = clientPolicyFlags(actor);
            if (flags == null || (flags & Policy.ROUTES) == 0) {
                return false;
            }
            if (WitchAdapter.isSpecialMobsWitch(actor) && (flags & Policy.SPECIAL_MOBS_WITCHES) == 0) {
                return false;
            }
            if (WanderingTraderAdapter.isVineryWinemaker(actor) && (flags & Policy.VINERY_WINEMAKERS) == 0) {
                return false;
            }
            return true;
        }
        return CharacterBridge.routesToMca(actor);
    }

    /** Drops one client level's associations. Called when the client unloads that level. */
    public static void clearClient(Level level) {
        if (level == null) {
            return;
        }
        synchronized (CLIENT_LOCK) {
            CLIENT.remove(level);
            CLIENT_ACTORS.remove(level);
        }
    }

    private static Pair clientPair(Entity proxy) {
        if (proxy == null || !proxy.level().isClientSide) {
            return null;
        }
        synchronized (CLIENT_LOCK) {
            Map<UUID, Pair> pairs = CLIENT.get(proxy.level());
            Pair pair = pairs == null ? null : pairs.get(proxy.getUUID());
            return pair != null && pair.proxyId() == proxy.getId() ? pair : null;
        }
    }

    /** Client side: the server's association for this exact MCA identity, or null if not paired. */
    public static Pair clientPairOfIdentity(Entity identity) {
        return clientPair(identity);
    }

    /** Client side: whether the server has paired this exact MCA villager as an identity. */
    public static boolean isClientProxy(Entity entity) {
        return entity != null && entity.level().isClientSide && McaEntities.isMcaVillager(entity)
                && clientPair(entity) != null;
    }

    /** Client side: whether this MCA villager is a hidden identity whose actor is currently being carried. */
    public static boolean isClientCarriedProxy(Entity entity) {
        if (entity == null || !entity.level().isClientSide || !McaEntities.isMcaVillager(entity)) {
            return false;
        }
        Pair pair = clientPair(entity);
        return pair != null && pair.guardId() < 0;
    }

    /** Client side: the actor the server paired with this identity, matched by UUID and runtime id. */
    public static Mob clientGuardOf(Entity proxy) {
        Pair pair = proxy == null ? null : clientPair(proxy);
        if (pair == null) {
            return null;
        }
        Entity guard = proxy.level().getEntity(pair.guardId());
        return guard instanceof Mob mob && mob.getUUID().equals(pair.guard()) && !McaEntities.isMcaVillager(mob)
                ? mob : null;
    }

    /** Client side: the association naming this exact actor, by UUID and runtime id, or null. */
    public static Pair clientPairOfActor(Entity actor) {
        if (actor == null || !actor.level().isClientSide) {
            return null;
        }
        synchronized (CLIENT_LOCK) {
            Map<UUID, UUID> actors = CLIENT_ACTORS.get(actor.level());
            UUID proxy = actors == null ? null : actors.get(actor.getUUID());
            Map<UUID, Pair> pairs = proxy == null ? null : CLIENT.get(actor.level());
            Pair pair = pairs == null ? null : pairs.get(proxy);
            return pair != null && pair.guardId() == actor.getId() ? pair : null;
        }
    }

    /**
     * Client side: the association for a carried copy of an actor (Carry On), matched by UUID when this
     * entity is not a live entity of the level. Null for live entities or when no association is known.
     */
    public static Pair clientPairOfCarried(Entity actor) {
        if (actor == null || actor.level() == null || !actor.level().isClientSide
                || actor.level().getEntity(actor.getId()) == actor) {
            return null;
        }
        synchronized (CLIENT_LOCK) {
            Map<UUID, UUID> actors = CLIENT_ACTORS.get(actor.level());
            UUID proxy = actors == null ? null : actors.get(actor.getUUID());
            Map<UUID, Pair> pairs = proxy == null ? null : CLIENT.get(actor.level());
            return pairs == null ? null : pairs.get(proxy);
        }
    }

    /** Client side: the identity villager for this association in this level, or null. */
    public static Villager clientIdentityOf(Level level, Pair pair) {
        if (level == null || !level.isClientSide || pair == null) {
            return null;
        }
        Entity identity = level.getEntity(pair.proxyId());
        return identity instanceof Villager villager && villager.getUUID().equals(pair.proxy()) ? villager : null;
    }

    /** Client side: the identity villager behind this actor, when the client has it, or null. */
    public static Villager clientIdentityOf(Entity actor) {
        if (actor == null || !actor.level().isClientSide) {
            return null;
        }
        Pair pair = clientPairOfActor(actor);
        if (pair == null) {
            pair = clientPairOfCarried(actor);
        }
        return clientIdentityOf(actor.level(), pair);
    }

    /** Client side: whether the server says a plain click on this actor is routed to its identity. */
    public static boolean clientRoutesGuard(Entity guard) {
        Pair pair = clientPairOfActor(guard);
        return pair != null && pair.enabled();
    }

    /** Client side, for diagnostics: how many associations the client knows in this level. */
    public static int clientPairCount(Level level) {
        if (level == null || !level.isClientSide) {
            return 0;
        }
        synchronized (CLIENT_LOCK) {
            Map<UUID, Pair> pairs = CLIENT.get(level);
            return pairs == null ? 0 : pairs.size();
        }
    }

    /** Client side, for diagnostics and the renderer's bookkeeping: every association in this level. */
    public static Map<UUID, Pair> clientPairs(Level level) {
        if (level == null || !level.isClientSide) {
            return Map.of();
        }
        synchronized (CLIENT_LOCK) {
            Map<UUID, Pair> pairs = CLIENT.get(level);
            return pairs == null ? Map.of() : Map.copyOf(pairs);
        }
    }

    // ---------------------------------------------------------------- server side

    private static Pair describe(Mob guard, Villager proxy, boolean remove) {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(guard);
        GuardIdentityData.Entry entry = guard.getServer() == null ? null
                : GuardIdentityStore.get(guard.getServer()).find(guard.getUUID());
        boolean enabled = adapter != null && adapter.opensMcaInteraction();
        Set<Capability> capabilities = adapter == null ? Set.of() : adapter.capabilities(guard);
        boolean appearance = adapter != null && adapter.appearanceMode() == AppearanceMode.MCA
                && capabilities.contains(Capability.MCA_APPEARANCE)
                && !dev.otectus.mcamobcompat.integration.ambush.AmbushContext.keepsNativeAppearance(guard);
        return new Pair(entry == null ? proxy.getUUID() : entry.characterUuid(), proxy.getUUID(), proxy.getId(),
                guard.getUUID(), guard.getId(), guard.level().dimension().location(),
                entry == null ? 1 : entry.generation(), entry == null ? 0 : entry.appearanceRevision(),
                Capability.mask(capabilities), enabled, appearance,
                SurrenderState.stage(guard).code(), SurrenderState.sequence(guard), remove);
    }

    /** Everything clients cache about this pair, as one string, so the heartbeat re-sends only on change. */
    public static String fingerprint(Mob guard, Villager proxy) {
        Pair pair = describe(guard, proxy, false);
        return pair.proxyId() + "/" + pair.guardId() + "/" + pair.generation() + "/" + pair.appearanceRevision()
                + "/" + pair.capabilities() + "/" + pair.enabled() + "/" + pair.mcaAppearance()
                + "/" + pair.surrenderState() + "/" + pair.surrenderSeq() + "/" + pair.dimension();
    }

    /** Server-side snapshot of the network pair payload that would be sent for {@code guard}/{@code proxy}. */
    public static Pair snapshot(Mob guard, Villager proxy) {
        return describe(guard, proxy, false);
    }

    /** The server's current policy for every adapter, as clients receive it. */
    public static Policy describePolicy() {
        Map<String, Integer> adapters = new LinkedHashMap<>();
        for (NativeCharacterAdapter adapter : NativeCharacterAdapters.all()) {
            int flags = 0;
            if (adapter.isActive() && adapter.bindingProblem().isEmpty() && adapter.bridgesActors()) {
                flags |= Policy.BRIDGES;
                if (adapter.opensMcaInteraction()) {
                    flags |= Policy.ROUTES;
                }
                if (adapter.appearanceMode() == AppearanceMode.MCA) {
                    flags |= Policy.MCA_APPEARANCE;
                }
                if (ConfigAccess.bool(McaMobCompatConfig.SERVER.roleOutfits, true) && McaBinding.canDress()) {
                    flags |= Policy.ROLE_OUTFITS;
                }
                if (ModIntegrations.carryOn().allowsCarrying()) {
                    flags |= Policy.CARRY_ON;
                }
                if (adapter == WitchAdapter.INSTANCE && WitchAdapter.includeSpecialMobs()) {
                    flags |= Policy.SPECIAL_MOBS_WITCHES;
                }
                if (adapter == WanderingTraderAdapter.INSTANCE && WanderingTraderAdapter.includeVinery()) {
                    flags |= Policy.VINERY_WINEMAKERS;
                }
                if (SurrenderConfig.allowDialogue()) {
                    flags |= Policy.SURRENDER_DIALOGUE;
                }
            }
            adapters.put(adapter.id().toString(), flags);
        }
        return new Policy(adapters, SurrenderConfig.enabled(), SurrenderConfig.redemptionItemId());
    }

    private static Pair describeCarried(GuardIdentityData.Entry entry, Villager proxy, boolean remove) {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.byId(entry.adapter()).orElse(null);
        boolean valid = adapter != null && adapter.isActive() && adapter.bindingProblem().isEmpty()
                && adapter.bridgesActorType(entry.actorType());
        boolean enabled = valid && adapter.opensMcaInteraction();
        Set<Capability> capabilities = valid
                ? Set.of(Capability.IDENTITY, Capability.EDITOR, Capability.MCA_APPEARANCE) : Set.of();
        boolean appearance = valid && adapter.appearanceMode() == AppearanceMode.MCA;
        return new Pair(entry.characterUuid(), proxy.getUUID(), proxy.getId(),
                entry.uuid(), -1, proxy.level().dimension().location(),
                entry.generation(), entry.appearanceRevision(),
                Capability.mask(capabilities), enabled, appearance, (byte) 0, 0, remove);
    }

    /** Immediately broadcasts updated pair state (including surrender status) for {@code guard} if linked. */
    public static void broadcastForActor(Mob guard) {
        if (guard == null || guard.level().isClientSide) {
            return;
        }
        Villager proxy = GuardProxy.proxyOf(guard);
        if (proxy != null && guard.level() == proxy.level()) {
            broadcast(guard, proxy);
        }
    }

    /** Sends a carried character's association to every player tracking its hidden person. */
    public static void broadcastCarried(GuardIdentityData.Entry entry, Villager proxy) {
        if (entry == null || proxy == null || proxy.level().isClientSide) {
            return;
        }
        PacketDistributor.sendToPlayersTrackingEntity(proxy, describeCarried(entry, proxy, false));
    }

    /**
     * Sends the server's policy to every connected player: after a configuration change, scheduled on the
     * server thread, never from the config watcher's. Each loaded pair's own heartbeat re-sends its
     * association within a second when anything in it changed, so nothing is scanned here.
     */
    public static void broadcastPolicy(MinecraftServer server) {
        if (server != null && !server.getPlayerList().getPlayers().isEmpty()) {
            PacketDistributor.sendToAllPlayers(describePolicy());
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, describePolicy());
        }
    }

    /** Sends this pair to every player tracking either half of it. Server side; no-op otherwise. */
    public static void broadcast(Mob guard, Villager proxy) {
        if (guard == null || proxy == null || guard.level().isClientSide || guard.level() != proxy.level()) {
            return;
        }
        Pair pair = describe(guard, proxy, false);
        PacketDistributor.sendToPlayersTrackingEntity(guard, pair);
        PacketDistributor.sendToPlayersTrackingEntity(proxy, pair);
    }

    /** Retracts this pair from every player tracking either half. */
    public static void broadcastRemoval(Mob guard, Villager proxy) {
        if (guard == null || proxy == null || proxy.level().isClientSide) {
            return;
        }
        Pair pair = describe(guard, proxy, true);
        PacketDistributor.sendToPlayersTrackingEntity(proxy, pair);
        if (guard.level() == proxy.level()) {
            PacketDistributor.sendToPlayersTrackingEntity(guard, pair);
        }
    }

    /** Retracts an actorless/unloaded pair from every player tracking its hidden identity. */
    public static void broadcastRemoval(Villager proxy, GuardIdentityData.Entry entry) {
        if (entry == null || proxy == null || proxy.level().isClientSide) {
            return;
        }
        PacketDistributor.sendToPlayersTrackingEntity(proxy, describeCarried(entry, proxy, true));
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof Mob target)) {
            return;
        }
        Mob guard;
        Villager proxy;
        if (GuardProxy.isProxy(target)) {
            proxy = (Villager) target;
            guard = GuardProxy.guardOf(target);
            if (guard == null) {
                GuardIdentityData.Entry partner = CharacterTransport.carriedEntry(proxy);
                if (partner == null) {
                    partner = unloadedPartnerEntry(proxy);
                }
                if (partner != null) {
                    PacketDistributor.sendToPlayer(player, describeCarried(partner, proxy, false));
                }
                return;
            }
        } else {
            guard = target;
            proxy = CharacterBridge.isBridgedActor(target) || target.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                    ? GuardProxy.proxyOf(target) : null;
        }
        if (guard != null && proxy != null && guard.level() == proxy.level()) {
            PacketDistributor.sendToPlayer(player, describe(guard, proxy, false));
        }
    }

    @SubscribeEvent
    public static void onStopTracking(PlayerEvent.StopTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof Villager target)
                || !GuardProxy.isProxy(target)) {
            return;
        }
        Mob guard = GuardProxy.guardOf(target);
        if (guard != null) {
            PacketDistributor.sendToPlayer(player, describe(guard, target, true));
        } else {
            GuardIdentityData.Entry partner = CharacterTransport.carriedEntry(target);
            if (partner == null) {
                partner = unloadedPartnerEntry(target);
            }
            if (partner != null) {
                PacketDistributor.sendToPlayer(player, describeCarried(partner, target, true));
            }
        }
    }

    private static GuardIdentityData.Entry unloadedPartnerEntry(Villager proxy) {
        MinecraftServer server = proxy == null ? null : proxy.getServer();
        if (server == null) {
            return null;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.findByProxy(proxy.getUUID());
        if (entry == null || entry.state().isTerminal() || !proxy.getUUID().equals(entry.proxyUuid())) {
            return null;
        }
        return entry;
    }
}
