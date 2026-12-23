package dev.otectus.mcamobcompat.integration.ambush;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.trading.Merchant;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Live server/client facade resolving Create Aeronautics: AMBUSH encounter context for any actor.
 *
 * <p>Stores only small immutable {@link AmbushPolicy.ActorSnapshot} entries keyed by entity UUID and
 * game time — never retains live {@code Level}, {@code Ship}, or {@code Entity} references.
 */
public final class AmbushContext {

    private static final int CACHE_MAX = 2048;

    private record Cached(long tick, AmbushPolicy.ActorSnapshot snapshot) {
    }

    private static final Map<UUID, Cached> CACHE = new ConcurrentHashMap<>();

    private AmbushContext() {
    }

    public static boolean isModuleActive() {
        return ModIntegrations.ambush().isActive();
    }

    /** Resolves an immutable encounter snapshot for {@code entity} without holding entity refs. */
    public static AmbushPolicy.ActorSnapshot snapshot(Entity entity) {
        if (entity == null || !isModuleActive()) {
            return AmbushPolicy.ActorSnapshot.NONE;
        }
        long tick = entity.level() == null ? 0L : entity.level().getGameTime();
        Cached cached = CACHE.get(entity.getUUID());
        if (cached != null && cached.tick() == tick) {
            return cached.snapshot();
        }
        AmbushPolicy.ActorSnapshot computed = compute(entity);
        if (CACHE.size() > CACHE_MAX) {
            CACHE.clear();
        }
        CACHE.put(entity.getUUID(), new Cached(tick, computed));
        return computed;
    }

    private static AmbushPolicy.ActorSnapshot compute(Entity entity) {
        Set<String> tags = entity.getTags();
        CompoundTag data = entity.getPersistentData();
        String actionId = data.getString("ambush_action_id");
        String encounterId = data.getString("ambush_encounter_instance_id");
        String convoyId = data.getString("ambush_convoy_id");
        String convoyRole = data.getString("ambush_convoy_role");
        String skirmishSide = data.getString("ambush_skirmish_side");
        boolean bounty = data.contains("ambush_bounty_offer") || data.contains("ambush_restitution");
        boolean capturedOrDefeated = data.getBoolean("ambush_captured") || data.getBoolean("ambush_defeated");
        boolean activeConvoyRescue = data.contains("ambush_convoy_rescue");
        boolean mcaSub = AmbushBinding.isMcaSubstitute(entity);
        boolean isMca = McaEntities.isMcaVillager(entity);
        boolean isMerchant = entity instanceof Merchant;
        boolean isHostile = entity instanceof Enemy;
        boolean seated = entity.isPassenger();

        String runtimeFaction = "";
        boolean runtimeInvasionObj = false;
        String runtimeObjStatus = "";

        if (entity.level() instanceof ServerLevel serverLevel) {
            MinecraftServer server = serverLevel.getServer();
            Optional<ResourceLocation> fac = AmbushBinding.entityFaction(serverLevel, entity);
            if (fac.isPresent()) {
                runtimeFaction = fac.get().toString();
            }
            runtimeInvasionObj = AmbushBinding.isInvasionObjective(server, entity.getUUID());
            runtimeObjStatus = AmbushBinding.objectiveStatus(server, entity.getUUID());
        }

        List<String> excluded = new java.util.ArrayList<>(
                ConfigAccess.strings(McaMobCompatConfig.SERVER.ambushExcludedEncounterIds, List.of()));

        return AmbushPolicy.classify(new AmbushPolicy.RawProvenance(
                tags, actionId, encounterId, convoyId, convoyRole, skirmishSide,
                bounty, capturedOrDefeated, activeConvoyRescue, mcaSub, isMca,
                isMerchant, isHostile, seated, runtimeFaction, runtimeInvasionObj,
                runtimeObjStatus, excluded));
    }

    /** True when {@code actor} is an active AMBUSH encounter actor, captive, or objective. */
    public static boolean isEncounterControlled(Entity entity) {
        return snapshot(entity).isEncounterControlled();
    }

    /** True when AMBUSH forbids surrender, disarm, weapon-loss yield, or redemption on {@code actor}. */
    public static boolean blocksSurrender(Entity entity) {
        return AmbushPolicy.blocksSurrender(snapshot(entity));
    }

    /** True when AMBUSH forbids follow/stay/move/hire/release/settle/editor orders on {@code actor}. */
    public static boolean blocksOrdersAndMovement(Entity entity) {
        return AmbushPolicy.blocksOrdersAndMovement(snapshot(entity));
    }

    /** True when AMBUSH forbids Carry On pickup of {@code actor}. */
    public static boolean blocksCarryOn(Entity entity) {
        return AmbushPolicy.blocksOrdersAndMovement(snapshot(entity));
    }

    /** True when AMBUSH forbids Townstead physiological needs AI from pulling {@code actor} off duty. */
    public static boolean blocksTownsteadNeeds(Entity entity) {
        return AmbushPolicy.blocksOrdersAndMovement(snapshot(entity));
    }

    /** True when AMBUSH forbids social pause from halting {@code actor}. */
    public static boolean blocksSocialPause(Entity entity) {
        return AmbushPolicy.blocksOrdersAndMovement(snapshot(entity));
    }

    /** True when AMBUSH forbids creating a new MCA identity for {@code actor}. */
    public static boolean blocksNewIdentityCreation(Entity entity) {
        AmbushPolicy.ActorSnapshot snap = snapshot(entity);
        if (!snap.isEncounterActor()) {
            return false;
        }
        boolean crewChars = ConfigAccess.bool(McaMobCompatConfig.SERVER.ambushCrewCharacters, true);
        return !AmbushPolicy.allowsNewSocialAdoption(snap, crewChars);
    }

    /** True when {@code actor} should render with its native appearance while on AMBUSH duty. */
    public static boolean keepsNativeAppearance(Entity entity) {
        AmbushPolicy.ActorSnapshot snap = snapshot(entity);
        AmbushDutyAppearance pref = ConfigAccess.enumValue(
                McaMobCompatConfig.SERVER.ambushDutyAppearance, AmbushDutyAppearance.NATIVE);
        return AmbushPolicy.keepsNativeAppearance(snap, pref);
    }

    /** Evaluates social interaction permission for {@code player} on an AMBUSH actor. */
    public static SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        AmbushPolicy.ActorSnapshot snap = snapshot(actor);
        if (!snap.isEncounterControlled()) {
            return SocialAccess.ALLOWED;
        }
        AmbushSocialMode mode = ConfigAccess.enumValue(
                McaMobCompatConfig.SERVER.ambushFriendlySocial, AmbushSocialMode.IDLE_ONLY);
        boolean busyOrCombat = actor.getTarget() != null || actor.isAggressive();
        boolean hostileToPlayer = actor.getTarget() == player;
        if (!hostileToPlayer && actor.level() instanceof ServerLevel sl && player != null) {
            Optional<Boolean> mayTarget = AmbushBinding.mayPlayerTargetEntity(sl, player.getUUID(), actor);
            if (mayTarget.isPresent() && mayTarget.get() && snap.actorClass() == AmbushPolicy.ActorClass.HOSTILE_CREW) {
                hostileToPlayer = true;
            }
        }
        String refusal = AmbushPolicy.socialRefusalKey(snap, mode, busyOrCombat, hostileToPlayer);
        return refusal.isEmpty() ? SocialAccess.ALLOWED : SocialAccess.refused(refusal);
    }

    /** True if released survivor may settle under existing rules. */
    public static boolean allowsSettlement(Entity entity) {
        AmbushPolicy.ActorSnapshot snap = snapshot(entity);
        if (!snap.isEncounterActor()) {
            return true;
        }
        AmbushReleasedSettlement policy = ConfigAccess.enumValue(
                McaMobCompatConfig.SERVER.ambushReleasedSettlement, AmbushReleasedSettlement.EXISTING_RULES);
        return AmbushPolicy.allowsReleasedSettlement(snap, policy);
    }

    /** True if opposing AMBUSH fleets/skirmishers are engaging each other intentionally. */
    public static boolean allowEncounterHostileCombat(Entity attacker, Entity victim) {
        if (!isModuleActive() || attacker == null || victim == null) {
            return false;
        }
        AmbushPolicy.ActorSnapshot a = snapshot(attacker);
        AmbushPolicy.ActorSnapshot b = snapshot(victim);
        if (!a.isEncounterControlled() && !b.isEncounterControlled()) {
            return false;
        }
        String rel = "";
        ResourceLocation fa = ResourceLocation.tryParse(a.factionId());
        ResourceLocation fb = ResourceLocation.tryParse(b.factionId());
        if (fa != null && fb != null) {
            rel = AmbushBinding.factionRelation(fa, fb).orElse("");
        }
        return AmbushPolicy.allowEncounterHostileCombat(a, b, rel);
    }

    public static void clear() {
        CACHE.clear();
    }
}
