package dev.otectus.mcamobcompat.api;

import dev.otectus.mcamobcompat.bridge.GuardBridge;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.classification.ProviderRegistry;
import dev.otectus.mcamobcompat.classification.TagClassifier;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.npc.Villager;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The public, read-only face of MCA: Mob Compatibility.
 *
 * <p>Deliberately tiny. Everything here is a query over the tag-and-provider classifier, so it can
 * stay source-compatible while the internals move; a bigger API in 0.1.0 would only be a bigger
 * thing to break later. Other mods should depend on this class and nothing else in this jar.
 *
 * <p>All methods are null-safe and none of them ever throw: a failed classification is an empty
 * answer, not an exception in somebody else's event handler.
 */
public final class MobCompatibilityAPI {

    /** Scoreboard tag placed on hidden MCA identity proxy villagers. */
    public static final String PROXY_TAG = GuardProxy.TAG_PROXY;

    /** Scoreboard tag placed on hidden MCA identity proxies while their actor's role is hostile. */
    public static final String HOSTILE_TAG = GuardProxy.TAG_HOSTILE;

    private MobCompatibilityAPI() {
    }

    /**
     * Whether {@code entity} is a hidden MCA villager identity standing in for a native actor
     * (side-agnostic, null-safe). External mods (e.g. witness/crime scans) should ignore proxies.
     */
    public static boolean isProxy(Entity entity) {
        try {
            return entity != null && GuardProxy.isProxy(entity);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Whether {@code entity} is an isolated hidden proxy (invulnerable to mob targeting and social
     * assault propagation, such as an outlaw Pillager or provoked wizard's identity).
     */
    public static boolean isIsolatedProxy(Entity entity) {
        try {
            return entity != null && GuardProxy.isProxy(entity) && entity.isInvulnerable();
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** A farmed animal -- a cow, sheep, pig, chicken, or any mod's replacement for one. */
    public static boolean isLivestock(Entity entity) {
        return TagClassifier.hasRole(entity, MobRole.LIVESTOCK);
    }

    /** Something a villager could ride. */
    public static boolean isMount(Entity entity) {
        return TagClassifier.hasRole(entity, MobRole.MOUNT);
    }

    /** A village defender that is an NPC, such as {@code guardvillagers:guard}. */
    public static boolean isGuard(Entity entity) {
        return TagClassifier.hasRole(entity, MobRole.GUARD);
    }

    /** An owned companion animal. */
    public static boolean isPet(Entity entity) {
        return TagClassifier.hasRole(entity, MobRole.PET);
    }

    /**
     * Whether this entity is a guard that this mod gives an MCA-style identity to.
     *
     * <p>Narrower than {@link #isGuard}: it also requires Guard Villagers to be installed, the
     * bridge option to be on, and the entity not to be an MCA villager (which has all of this from
     * MCA already).
     */
    public static boolean isBridgedGuard(Entity entity) {
        return GuardBridge.isBridgedGuard(entity);
    }

    /**
     * This guard's MCA-style identity -- name, gender, personality, hearts.
     *
     * <p><b>This call may create the identity</b> if the guard does not have one yet, which stores
     * it, may set the guard's custom name, and fires
     * {@link dev.otectus.mcamobcompat.api.event.GuardIdentityCreatedEvent} on the game event bus. Call it
     * from a listener for that event only with that re-entry in mind.
     *
     * <p>Always empty on the client, and always empty for anything
     * {@link #isBridgedGuard} rejects.
     */
    public static Optional<GuardIdentity> getGuardIdentity(Entity entity) {
        if (!(entity instanceof Mob guard)) {
            return Optional.empty();
        }
        return GuardIdentityStore.getOrCreate(guard);
    }

    /**
     * Whether this entity is a native NPC -- a Guard Villagers guard, a Villager Recruits recruit, a
     * Villager Workers worker, a vanilla Pillager or Wandering Trader -- that this mod gives a persistent MCA
     * person. Wider than {@link #isBridgedGuard}, which stays true for guards only. Side-agnostic. Being a
     * character says nothing about standing: see {@link #characterInfo}.
     */
    public static boolean isCharacterActor(Entity entity) {
        return CharacterBridge.isBridgedActor(entity);
    }

    /**
     * The hidden MCA villager that is this native actor's person, when it is loaded. Server side; empty
     * on the client and for anything else. A sibling that already knows how to talk to an MCA villager
     * can use this to reach the real one instead of assuming the visible body is the villager.
     */
    public static Optional<Mob> characterIdentity(Entity actor) {
        if (!(actor instanceof Mob mob) || actor.level().isClientSide) {
            return Optional.empty();
        }
        return Optional.ofNullable(GuardProxy.proxyOf(mob));
    }

    /**
     * The native actor whose person this hidden MCA villager is, when it is loaded: the body to aim
     * speech, escorts and restraints at. Server side; empty for an ordinary villager.
     */
    public static Optional<Mob> characterActor(Entity identity) {
        if (identity == null || identity.level().isClientSide || !GuardProxy.isProxy(identity)) {
            return Optional.empty();
        }
        return Optional.ofNullable(GuardProxy.guardOf(identity));
    }

    /**
     * The canonical UUID of the character an actor or a hidden identity belongs to: the MCA identity's
     * own UUID once it has one, which never changes across promotions, restarts or portals. Server
     * side; empty for anything that is not a character.
     */
    public static Optional<UUID> characterUuid(Entity actorOrIdentity) {
        if (actorOrIdentity == null || actorOrIdentity.level().isClientSide || actorOrIdentity.getServer() == null) {
            return Optional.empty();
        }
        GuardIdentityData data = GuardIdentityStore.get(actorOrIdentity.getServer());
        GuardIdentityData.Entry entry = data.find(actorOrIdentity.getUUID());
        if (entry == null) {
            entry = data.findByProxy(actorOrIdentity.getUUID());
        }
        if (entry != null) {
            return Optional.of(entry.characterUuid());
        }
        if (actorOrIdentity instanceof net.minecraft.world.entity.npc.Villager villager
                && (dev.otectus.mcamobcompat.character.CharacterSettlement.settledStamp(villager) != null
                || dev.otectus.mcamobcompat.character.CharacterRedemption.redeemedStamp(villager) != null)) {
            return Optional.of(villager.getUUID());
        }
        return Optional.empty();
    }

    /**
     * Everything an add-on needs to know about the character an actor or a hidden identity belongs to --
     * its standing (in service, hostile, visiting, resident), its lifecycle (active, waiting, suspended,
     * departed, deceased, released), whether it is law enforcement and whether trading means the body's own
     * merchant screen. Also answers for a released person by their own UUID. Server side; empty for anything
     * that is not a character. A hostile role is never reported as a guard or a peaceful villager.
     */
    public static Optional<CharacterInfo> characterInfo(Entity actorOrIdentity) {
        if (actorOrIdentity == null || actorOrIdentity.level().isClientSide || actorOrIdentity.getServer() == null) {
            return Optional.empty();
        }
        try {
            return dev.otectus.mcamobcompat.character.CharacterInfos.of(actorOrIdentity);
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
    }

    /**
     * Whether this player may talk to this character's person through MCA right now, as the server decides
     * it for that player at that moment (a hostile Pillager: no; a trader busy trading: no). Server side;
     * true for an ordinary villager, false for anything else that is not a character.
     */
    public static boolean maySocialize(Entity actorOrIdentity, net.minecraft.world.entity.player.Player player) {
        if (actorOrIdentity == null || player == null || actorOrIdentity.level().isClientSide) {
            return false;
        }
        try {
            return dev.otectus.mcamobcompat.character.CharacterInfos.maySocialize(actorOrIdentity, player);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Whether this is a hostile character's body or person (a bridged Pillager, Witch or Illager). Server side.
     * A hostile character's hidden person also carries the scoreboard tag {@code mcamobcompat_hostile}, which an
     * add-on that does not depend on this mod can read from the entity itself: an MCA villager with that tag is
     * a raider's person, never a villager to greet or chat with.
     */
    public static boolean isHostileCharacter(Entity actorOrIdentity) {
        return characterInfo(actorOrIdentity).map(info -> info.standing() == CharacterInfo.Standing.HOSTILE).orElse(false);
    }

    /** Whether this is a visiting character's body or person (a bridged Wandering Trader). Server side. */
    public static boolean isVisitorCharacter(Entity actorOrIdentity) {
        return characterInfo(actorOrIdentity).map(info -> info.standing() == CharacterInfo.Standing.VISITOR).orElse(false);
    }

    /** Outcome of a dialogue-triggered redemption request. */
    public record RedemptionResult(boolean succeeded, String messageKey, Optional<UUID> residentUuid) {
    }

    /** Full Surrender &amp; Redemption state snapshot for an actor, proxy, or redeemed resident villager. */
    public static Optional<SurrenderInfo> surrenderInfo(Entity actorOrIdentity) {
        if (actorOrIdentity == null) {
            return Optional.empty();
        }
        try {
            if (actorOrIdentity.level().isClientSide) {
                Mob clientActor = actorOrIdentity instanceof Mob m && !McaEntities.isMcaVillager(m) ? m
                        : ProxyPairs.isClientProxy(actorOrIdentity) ? ProxyPairs.clientGuardOf(actorOrIdentity) : null;
                if (clientActor != null) {
                    SurrenderStage stage = ProxyPairs.clientSurrenderState(clientActor);
                    if (stage != SurrenderStage.NONE) {
                        return Optional.of(new SurrenderInfo(Optional.of(actorOrIdentity.getUUID()),
                                stage.id(), "unknown", "unknown", Optional.empty(), 0, Optional.empty(),
                                false, Optional.empty(), "", "", SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID));
                    }
                }
                return Optional.empty();
            }
            if (actorOrIdentity instanceof Villager villager && CharacterRedemption.redeemedStamp(villager) != null) {
                Optional<RedemptionInfo> ri = redemptionInfo(villager);
                UUID redeemedBy = Optional.ofNullable(CharacterRedemption.redeemedBy(villager))
                        .or(() -> ri.map(RedemptionInfo::redeemedBy))
                        .orElse(null);
                String formerAdapter = CharacterRedemption.redeemedAdapter(villager);
                if (formerAdapter.isBlank() && ri.isPresent()) {
                    formerAdapter = ri.get().formerAdapter();
                }
                String formerActorType = CharacterRedemption.redeemedActorType(villager);
                if (formerActorType.isBlank() && ri.isPresent()) {
                    formerActorType = ri.get().formerActorType();
                }
                String cause = CharacterRedemption.redeemedCause(villager);
                int betrayals = CharacterRedemption.redeemedBetrayalCount(villager);
                UUID lastBetrayer = CharacterRedemption.redeemedLastBetrayer(villager);
                return Optional.of(new SurrenderInfo(
                        Optional.of(villager.getUUID()),
                        SurrenderStage.NONE.id(),
                        cause,
                        cause,
                        Optional.ofNullable(redeemedBy),
                        betrayals,
                        Optional.ofNullable(lastBetrayer),
                        true,
                        Optional.ofNullable(redeemedBy),
                        formerAdapter,
                        formerActorType,
                        SurrenderConfig.redemptionItemId()));
            }
            Mob actor = actorOrIdentity instanceof Mob m && !McaEntities.isMcaVillager(m) ? m
                    : GuardProxy.isProxy(actorOrIdentity) ? GuardProxy.guardOf(actorOrIdentity) : null;
            if (actor == null) {
                return Optional.empty();
            }
            SurrenderStage stage = SurrenderState.stage(actor);
            NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
            boolean relevant = stage != SurrenderStage.NONE || SurrenderState.hasRecord(actor)
                    || (adapter != null && adapter.hostileRole());
            if (!relevant) {
                return Optional.empty();
            }
            Optional<CharacterInfo> info = characterInfo(actor);
            Optional<UUID> charUuid = info.map(CharacterInfo::character).or(() -> Optional.of(actor.getUUID()));
            String adapterId = info.map(CharacterInfo::adapter)
                    .filter(s -> !s.isBlank())
                    .orElse(adapter != null ? String.valueOf(adapter.id()) : "");
            String actorType = info.map(CharacterInfo::actorType)
                    .filter(s -> !s.isBlank())
                    .orElse(String.valueOf(EntityType.getKey(actor.getType())));
            return Optional.of(new SurrenderInfo(
                    charUuid,
                    stage.id(),
                    SurrenderState.cause(actor),
                    SurrenderState.initialCause(actor),
                    Optional.ofNullable(SurrenderState.triggerPlayer(actor)),
                    SurrenderState.betrayalCount(actor),
                    Optional.ofNullable(SurrenderState.lastBetrayer(actor)),
                    false,
                    Optional.empty(),
                    adapterId,
                    actorType,
                    SurrenderConfig.redemptionItemId()));
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
    }

    /** Whether {@code actorOrIdentity} is currently calmly surrendered (safe on server and client). */
    public static boolean isCalmlySurrendered(Entity actorOrIdentity) {
        if (actorOrIdentity == null) {
            return false;
        }
        try {
            if (actorOrIdentity.level().isClientSide) {
                Mob actor = actorOrIdentity instanceof Mob m && !McaEntities.isMcaVillager(m) ? m
                        : ProxyPairs.isClientProxy(actorOrIdentity) ? ProxyPairs.clientGuardOf(actorOrIdentity) : null;
                return actor != null && ProxyPairs.isClientSurrendered(actor);
            }
            Mob actor = actorOrIdentity instanceof Mob m && !McaEntities.isMcaVillager(m) ? m
                    : GuardProxy.isProxy(actorOrIdentity) ? GuardProxy.guardOf(actorOrIdentity) : null;
            return actor != null && SurrenderConfig.enabled() && SurrenderState.isCalm(actor);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** Whether {@code villager} is a former hostile released into civilian life via redemption. */
    public static boolean isRedeemedCharacter(Entity villager) {
        try {
            return villager instanceof Villager v && !villager.level().isClientSide
                    && CharacterRedemption.redeemedStamp(v) != null;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** Registry id of the configured redemption item (server side, default {@code minecraft:emerald}). */
    public static String redemptionItemId() {
        try {
            return SurrenderConfig.redemptionItemId();
        } catch (RuntimeException failure) {
            return SurrenderConfig.DEFAULT_REDEMPTION_ITEM_ID;
        }
    }

    /** Localized display name of the configured redemption item. */
    public static Component redemptionItemDisplayName() {
        try {
            return SurrenderConfig.redemptionItemDisplayName();
        } catch (RuntimeException failure) {
            return Component.literal("Emerald");
        }
    }

    /**
     * Requests redemption of a calmly surrendered character from MCA dialogue, running the exact
     * same server validation and atomic item-consuming transaction as direct item right-click.
     */
    public static RedemptionResult redeemFromDialogue(ServerPlayer player, Entity actorOrIdentity) {
        if (player == null || actorOrIdentity == null || player.level().isClientSide) {
            return new RedemptionResult(false, "message.mcamobcompat.redeem.failed", Optional.empty());
        }
        try {
            Mob actor = actorOrIdentity instanceof Mob m && !McaEntities.isMcaVillager(m) ? m
                    : GuardProxy.isProxy(actorOrIdentity) ? GuardProxy.guardOf(actorOrIdentity) : null;
            if (actor == null) {
                return new RedemptionResult(false, "message.mcamobcompat.command.actor_unavailable", Optional.empty());
            }
            CharacterRedemption.Outcome outcome = CharacterRedemption.redeemFromDialogue(player, actor);
            return new RedemptionResult(outcome.done(), outcome.messageKey(), Optional.ofNullable(outcome.residentUuid()));
        } catch (RuntimeException failure) {
            return new RedemptionResult(false, "message.mcamobcompat.redeem.failed", Optional.empty());
        }
    }

    /** Whether the server currently has Surrender &amp; Redemption enabled (config-backed). */
    public static boolean isSurrenderEnabled() {
        try {
            return dev.otectus.mcamobcompat.surrender.SurrenderConfig.enabled();
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Surrender stage for a native hostile actor or its hidden MCA identity ({@code "none"},
     * {@code "surrendered"}, or {@code "retaliating"}). Side-agnostic and null-safe.
     */
    public static String surrenderStage(Entity actorOrIdentity) {
        try {
            if (actorOrIdentity == null) {
                return dev.otectus.mcamobcompat.surrender.SurrenderStage.NONE.id();
            }
            Mob actor = actorOrIdentity instanceof Mob mob && !GuardProxy.isProxy(mob) ? mob
                    : GuardProxy.isProxy(actorOrIdentity) ? GuardProxy.guardOf(actorOrIdentity) : null;
            if (actor == null) {
                return dev.otectus.mcamobcompat.surrender.SurrenderStage.NONE.id();
            }
            dev.otectus.mcamobcompat.surrender.SurrenderStage stage = actor.level().isClientSide
                    ? dev.otectus.mcamobcompat.network.ProxyPairs.clientSurrenderState(actor)
                    : dev.otectus.mcamobcompat.surrender.SurrenderState.stage(actor);
            return stage.id();
        } catch (RuntimeException failure) {
            return dev.otectus.mcamobcompat.surrender.SurrenderStage.NONE.id();
        }
    }

    /** True only while the character is calmly surrendered (truce active, redeemable). */
    public static boolean isSurrendered(Entity actorOrIdentity) {
        return dev.otectus.mcamobcompat.surrender.SurrenderStage.SURRENDERED.id().equals(surrenderStage(actorOrIdentity));
    }

    /** True while the surrendered character has temporarily broken truce to retaliate against an attacker. */
    public static boolean isRetaliating(Entity actorOrIdentity) {
        return dev.otectus.mcamobcompat.surrender.SurrenderStage.RETALIATING.id().equals(surrenderStage(actorOrIdentity));
    }

    /** True when {@code entity} is a former hostile character redeemed into resident MCA villager life. */
    public static boolean isRedeemed(Entity entity) {
        try {
            return entity instanceof net.minecraft.world.entity.npc.Villager villager
                    && !entity.level().isClientSide
                    && dev.otectus.mcamobcompat.character.CharacterRedemption.redeemedStamp(villager) != null;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /** Server-side provenance snapshot for a redeemed MCA villager, or empty otherwise. */
    public static Optional<RedemptionInfo> redemptionInfo(Entity entity) {
        try {
            return dev.otectus.mcamobcompat.character.CharacterInfos.redemptionInfo(entity);
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
    }

    /** Every role this entity holds: its type's tags plus anything the providers add. */
    public static Set<MobRole> getRoles(Entity entity) {
        return TagClassifier.rolesFor(entity);
    }

    /**
     * Every role this entity <em>type</em> holds, from tags alone.
     *
     * <p>The cheap overload: it answers straight from the per-type cache and needs no live entity,
     * so it suits menus, tooltips and bulk checks. Per-entity providers are not consulted, so a
     * tamed-only role such as {@link MobRole#MOUNT} on a modded horse will not appear here.
     */
    public static Set<MobRole> getRoles(EntityType<?> type) {
        return TagClassifier.rolesFor(type);
    }

    /**
     * The owning player's UUID, if this entity has one and reports it through vanilla.
     *
     * <p>Strictly read-only. Vanilla first, then Icy's Better Horses' own owner on the same horse,
     * read by method name when that module is active. It works for SWEM horses because
     * {@code SWEMHorseEntityBase extends AbstractHorse} and overrides the vanilla owner accessors,
     * and for the same reason it works for DragN's equines, vanilla horses, and tamed cats and
     * wolves -- without this jar naming a single class from any of those mods. Ownership is the
     * source mod's data; this reads it and never writes it.
     */
    public static Optional<UUID> getOwner(Entity entity) {
        if (entity instanceof AbstractHorse horse) {
            UUID vanilla = horse.getOwnerUUID();
            // Icy's Better Horses keeps an owner of its own on the same vanilla horse, read by name.
            return vanilla != null ? Optional.of(vanilla) : ModIntegrations.icysBetterHorses().owner(horse);
        }
        if (entity instanceof OwnableEntity ownable) {
            return Optional.ofNullable(ownable.getOwnerUUID());
        }
        return Optional.empty();
    }

    /**
     * Registers a provider that contributes per-entity roles. Call during
     * {@code FMLCommonSetupEvent}; registering later still works but earlier entities will already
     * have been classified without it.
     */
    public static void registerProvider(ClassificationProvider provider) {
        ProviderRegistry.register(provider);
    }

    /**
     * Reads MCA hearts for {@code playerId} on any bridged character (actor or hidden proxy) or MCA
     * villager. Server side, read-only, null-safe.
     */
    public static java.util.OptionalInt characterHearts(Entity actorOrIdentity, UUID playerId) {
        try {
            return GuardIdentityStore.hearts(actorOrIdentity, playerId);
        } catch (RuntimeException failure) {
            return java.util.OptionalInt.empty();
        }
    }

    /**
     * Adjusts MCA hearts for {@code player} on any bridged character (actor or hidden proxy) or MCA
     * villager on the server thread, queueing pending deltas when offline and flushing the store.
     */
    public static boolean modCharacterHearts(Entity actorOrIdentity, ServerPlayer player, int delta) {
        try {
            return GuardIdentityStore.modHearts(actorOrIdentity, player, delta);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Flushes live MCA state (hearts, custom name, personality) from a bridged character's hidden
     * identity into the persistent character store immediately after an external MCA mutation
     * (such as a companion mod delivering a gift). Server thread only; null-safe no-op otherwise.
     */
    public static boolean synchronizeCharacter(Entity actorOrIdentity) {
        try {
            return GuardIdentityStore.synchronizeEntity(actorOrIdentity);
        } catch (RuntimeException failure) {
            return false;
        }
    }

    /**
     * Reads the MCA personality identifier of any bridged character (actor or hidden proxy) or MCA
     * villager. Server side, read-only, null-safe.
     */
    public static Optional<String> characterPersonality(Entity actorOrIdentity) {
        try {
            return GuardIdentityStore.personality(actorOrIdentity);
        } catch (RuntimeException failure) {
            return Optional.empty();
        }
    }
}
