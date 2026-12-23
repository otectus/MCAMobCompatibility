package dev.otectus.mcamobcompat.integration.ambush;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pure classification and gameplay restriction policy for Create Aeronautics: AMBUSH encounters.
 *
 * <p>Follows §5.1–§5.4 invariants strictly:
 * <ul>
 *   <li>Uses authoritative AMBUSH provenance tags, persistent keys, and runtime state — never infers
 *       encounter membership from entity type, altitude, proximity, generic team, or a Create seat.</li>
 *   <li>Distinguishes real crew, seated passenger, captive, non-crew, trader, MCA substitute, and
 *       protected objective independently.</li>
 *   <li>Encounter safety stays active while the module is enabled even when extra crew social features
 *       are switched off or an encounter ID is in {@code excludedEncounterIds}.</li>
 * </ul>
 */
public final class AmbushPolicy {

    /** Authoritative AMBUSH 1.2.0 scoreboard tags (verified from SableShipRuntimeAdapter & AmbushRuntime). */
    public static final String TAG_OWNED = "ambush_owned";
    public static final String TAG_AIRSHIP_CREW = "ambush_airship_crew";
    public static final String TAG_SHIP_SEATED_CREW = "ambush_ship_seated_crew";
    public static final String TAG_SHIP_DECK_CREW = "ambush_ship_deck_crew";
    public static final String TAG_STRUCTURE_SEATED_CREW = "ambush_structure_seated_crew";
    public static final String TAG_NON_CREW = "ambush_non_crew";
    public static final String TAG_CAPTIVE = "ambush_captive";
    public static final String TAG_CONVOY_SURVIVOR = "ambush_convoy_survivor";
    public static final String TAG_GROUND_PATROL = "ambush_ground_patrol";
    public static final String TAG_ROLLING_CANNON = "ambush_rolling_cannon";
    public static final String TAG_QUEST_GUIDE = "ambush_quest_guide";
    public static final String TAG_STATIONARY = "ambush_stationary";

    public static final String PREFIX_ACTION = "ambush_action_";
    public static final String PREFIX_FACTION = "ambush_faction_";
    public static final String PREFIX_INVASION = "ambush_invasion_";
    public static final String PREFIX_RAID = "ambush_raid_";

    private AmbushPolicy() {
    }

    public enum DutyState {
        NONE,
        ACTIVE_ENCOUNTER,
        RESOLVING,
        RELEASED,
        DEPARTED,
        UNKNOWN
    }

    public enum ActorClass {
        NONE,
        HOSTILE_CREW,
        FRIENDLY_CREW,
        NEUTRAL_TRADER,
        CAPTIVE,
        MCA_SUBSTITUTE,
        PROTECTED_OBJECTIVE,
        INVASION_RESIDENT
    }

    /** Immutable per-actor encounter classification snapshot (holds zero live entity/level/ship refs). */
    public record ActorSnapshot(
            DutyState dutyState,
            ActorClass actorClass,
            String encounterId,
            String vesselActionId,
            String factionId,
            boolean realCrew,
            boolean seated,
            boolean captive,
            boolean nonCrew,
            boolean convoySurvivor,
            boolean mcaSubstitute,
            boolean invasionObjective,
            boolean excludedEncounter,
            String classificationSource) {

        public static final ActorSnapshot NONE = new ActorSnapshot(
                DutyState.NONE, ActorClass.NONE, "", "", "",
                false, false, false, false, false, false, false, false, "none");

        public boolean isEncounterActor() {
            return dutyState != DutyState.NONE || actorClass != ActorClass.NONE;
        }

        public boolean isEncounterControlled() {
            return dutyState == DutyState.ACTIVE_ENCOUNTER || dutyState == DutyState.RESOLVING
                    || captive || invasionObjective;
        }
    }

    /** Pure inputs extracted from an entity for deterministic classification and unit testing. */
    public record RawProvenance(
            Set<String> tags,
            String persistentActionId,
            String persistentEncounterId,
            String persistentConvoyId,
            String persistentConvoyRole,
            String persistentSkirmishSide,
            boolean hasBountyOrRestitution,
            boolean markedCapturedOrDefeated,
            boolean hasActiveConvoyRescue,
            boolean mcaSubstitute,
            boolean isMcaVillager,
            boolean isMerchantEntity,
            boolean isHostileMob,
            boolean isVehicleSeated,
            String runtimeFactionId,
            boolean runtimeInvasionObjective,
            String runtimeObjectiveStatus,
            Collection<String> excludedEncounterIds) {
    }

    /** Classifies an actor purely from verified AMBUSH provenance signals. */
    public static ActorSnapshot classify(RawProvenance raw) {
        if (raw == null) {
            return ActorSnapshot.NONE;
        }
        Set<String> tags = raw.tags() == null ? Set.of() : raw.tags();

        String actionTagId = firstSuffix(tags, PREFIX_ACTION);
        String factionTagId = firstSuffix(tags, PREFIX_FACTION);
        String invasionTagId = firstSuffix(tags, PREFIX_INVASION);
        String raidTagId = firstSuffix(tags, PREFIX_RAID);

        boolean owned = tags.contains(TAG_OWNED);
        boolean airshipCrew = tags.contains(TAG_AIRSHIP_CREW);
        boolean shipSeated = tags.contains(TAG_SHIP_SEATED_CREW);
        boolean shipDeck = tags.contains(TAG_SHIP_DECK_CREW);
        boolean structSeated = tags.contains(TAG_STRUCTURE_SEATED_CREW);
        boolean nonCrew = tags.contains(TAG_NON_CREW);
        boolean captive = tags.contains(TAG_CAPTIVE) || raw.hasActiveConvoyRescue();
        boolean survivor = tags.contains(TAG_CONVOY_SURVIVOR);
        boolean patrol = tags.contains(TAG_GROUND_PATROL) || tags.contains(TAG_ROLLING_CANNON);
        boolean questGuide = tags.contains(TAG_QUEST_GUIDE);

        String vesselActionId = !nonEmpty(raw.persistentActionId()).isEmpty() ? raw.persistentActionId() : actionTagId;
        String encounterId = !nonEmpty(raw.persistentEncounterId()).isEmpty()
                ? raw.persistentEncounterId()
                : (!invasionTagId.isEmpty() ? "invasion:" + invasionTagId
                : (!raidTagId.isEmpty() ? "raid:" + raidTagId
                : (!nonEmpty(raw.persistentConvoyId()).isEmpty() ? "convoy:" + raw.persistentConvoyId()
                : vesselActionId)));
        String factionId = !nonEmpty(raw.runtimeFactionId()).isEmpty() ? raw.runtimeFactionId() : factionTagId;

        boolean anyAmbushSignal = owned || airshipCrew || shipSeated || shipDeck || structSeated
                || nonCrew || captive || survivor || patrol || questGuide
                || !vesselActionId.isEmpty() || !encounterId.isEmpty()
                || raw.mcaSubstitute() || raw.runtimeInvasionObjective()
                || !nonEmpty(raw.runtimeObjectiveStatus()).isEmpty()
                || raw.hasBountyOrRestitution() || !nonEmpty(raw.persistentSkirmishSide()).isEmpty();

        if (!anyAmbushSignal) {
            return ActorSnapshot.NONE;
        }

        // Real crew is distinct from seated passengers and captives (§5.1):
        // ambush_non_crew and ambush_captive are NEVER real crew even if occupying a seat!
        boolean realCrew = !nonCrew && !captive
                && (airshipCrew || shipSeated || shipDeck || structSeated || patrol
                || (owned && !questGuide && !survivor && !raw.isMerchantEntity()));

        boolean excluded = matchesExcluded(encounterId, vesselActionId, raw.excludedEncounterIds());

        // Determine duty lifecycle state cleanly.
        DutyState dutyState;
        String statusLower = nonEmpty(raw.runtimeObjectiveStatus()).toLowerCase(Locale.ROOT);
        if (raw.markedCapturedOrDefeated()
                || "completed".equals(statusLower) || "released".equals(statusLower) || "failed".equals(statusLower)) {
            dutyState = captive ? DutyState.RESOLVING : DutyState.RELEASED;
        } else if (survivor && !captive && !owned && !raw.runtimeInvasionObjective()) {
            dutyState = DutyState.RELEASED;
        } else if (owned || realCrew || captive || raw.runtimeInvasionObjective()
                || !vesselActionId.isEmpty() || !invasionTagId.isEmpty() || !raidTagId.isEmpty()) {
            dutyState = DutyState.ACTIVE_ENCOUNTER;
        } else {
            dutyState = DutyState.UNKNOWN;
        }

        // Classify actor role.
        ActorClass actorClass;
        String source;
        if (captive) {
            actorClass = ActorClass.CAPTIVE;
            source = tags.contains(TAG_CAPTIVE) ? "tag:ambush_captive" : "nbt:convoy_rescue";
        } else if (questGuide || raw.runtimeInvasionObjective() || tags.contains(TAG_ROLLING_CANNON)) {
            actorClass = ActorClass.PROTECTED_OBJECTIVE;
            source = raw.runtimeInvasionObjective() ? "runtime:invasion_objective" : "tag:protected_objective";
        } else if (raw.mcaSubstitute() || raw.isMcaVillager()) {
            actorClass = ActorClass.MCA_SUBSTITUTE;
            source = raw.mcaSubstitute() ? "nbt:ambush_mca_villager_substitute" : "ambush_mca_villager";
        } else if (raw.isMerchantEntity() || raw.hasBountyOrRestitution()
                || "merchant".equalsIgnoreCase(nonEmpty(raw.persistentConvoyRole()))
                || "supplier".equalsIgnoreCase(nonEmpty(raw.persistentConvoyRole()))) {
            actorClass = ActorClass.NEUTRAL_TRADER;
            source = "ambush:trader_or_supplier";
        } else if (realCrew && raw.isHostileMob()) {
            actorClass = ActorClass.HOSTILE_CREW;
            source = "ambush:hostile_crew";
        } else if (realCrew) {
            actorClass = ActorClass.FRIENDLY_CREW;
            source = "ambush:friendly_crew";
        } else {
            actorClass = ActorClass.HOSTILE_CREW;
            source = "ambush:owned_actor";
        }

        return new ActorSnapshot(
                dutyState, actorClass, encounterId, vesselActionId, factionId,
                realCrew, raw.isVehicleSeated() || shipSeated || structSeated,
                captive, nonCrew, survivor, raw.mcaSubstitute(), raw.runtimeInvasionObjective(),
                excluded, source);
    }

    /** Active hostile/encounter crew, captives, and objectives must NEVER surrender, disarm, or yield prematurely. */
    public static boolean blocksSurrender(ActorSnapshot snap) {
        return snap != null && (snap.isEncounterControlled()
                || snap.actorClass() == ActorClass.CAPTIVE
                || snap.actorClass() == ActorClass.PROTECTED_OBJECTIVE);
    }

    /** Blocks redemption, conversion, or emancipation while encounter-controlled or captive. */
    public static boolean blocksRedemptionOrConversion(ActorSnapshot snap) {
        return blocksSurrender(snap);
    }

    /**
     * Blocks follow/stay/move/hire/release/settle/carry/social-pause/Townstead-needs/editor actions
     * that would remove crew or captives from vessels or encounter control.
     */
    public static boolean blocksOrdersAndMovement(ActorSnapshot snap) {
        if (snap == null || !snap.isEncounterActor()) {
            return false;
        }
        return snap.isEncounterControlled()
                || snap.actorClass() == ActorClass.CAPTIVE
                || snap.actorClass() == ActorClass.PROTECTED_OBJECTIVE
                || snap.actorClass() == ActorClass.NEUTRAL_TRADER;
    }

    /** Whether a newly encountered actor may be adopted for MCA identity creation. */
    public static boolean allowsNewSocialAdoption(ActorSnapshot snap, boolean crewCharactersEnabled) {
        if (snap == null || !snap.isEncounterActor()) {
            return true;
        }
        if (snap.actorClass() == ActorClass.PROTECTED_OBJECTIVE
                || snap.actorClass() == ActorClass.MCA_SUBSTITUTE) {
            return false;
        }
        if (!crewCharactersEnabled || snap.excludedEncounter()) {
            return false;
        }
        // Captives remain un-adopted until genuine rescue/release; active crew can have recognizable
        // identity if crewCharactersEnabled is true (restrictions remain enforced regardless).
        return snap.actorClass() != ActorClass.CAPTIVE;
    }

    /** Whether an active AMBUSH actor allows brief social interaction right now for a player. */
    public static boolean allowsSocialInteraction(ActorSnapshot snap, AmbushSocialMode mode,
                                                  boolean busyOrInCombat, boolean hostileToPlayer) {
        if (snap == null || !snap.isEncounterControlled()) {
            return !hostileToPlayer;
        }
        if (snap.actorClass() == ActorClass.CAPTIVE
                || snap.actorClass() == ActorClass.PROTECTED_OBJECTIVE
                || snap.actorClass() == ActorClass.HOSTILE_CREW
                || hostileToPlayer) {
            return false;
        }
        if (mode == AmbushSocialMode.NATIVE_ONLY) {
            return false;
        }
        return !busyOrInCombat;
    }

    /** Returns the refusal reason key when social access is denied for an AMBUSH actor, or empty if allowed. */
    public static String socialRefusalKey(ActorSnapshot snap, AmbushSocialMode mode,
                                          boolean busyOrInCombat, boolean hostileToPlayer) {
        if (allowsSocialInteraction(snap, mode, busyOrInCombat, hostileToPlayer)) {
            return "";
        }
        if (snap.actorClass() == ActorClass.CAPTIVE) {
            return "message.mcamobcompat.ambush.captive_locked";
        }
        if (snap.actorClass() == ActorClass.PROTECTED_OBJECTIVE) {
            return "message.mcamobcompat.ambush.objective_protected";
        }
        if (hostileToPlayer || snap.actorClass() == ActorClass.HOSTILE_CREW) {
            return "message.mcamobcompat.ambush.hostile_crew";
        }
        if (mode == AmbushSocialMode.NATIVE_ONLY) {
            return "message.mcamobcompat.ambush.native_only";
        }
        return "message.mcamobcompat.ambush.on_duty";
    }

    /** Native rendering stays active while on duty unless server configured ADAPTER visuals. */
    public static boolean keepsNativeAppearance(ActorSnapshot snap, AmbushDutyAppearance appearance) {
        if (snap == null || !snap.isEncounterControlled()) {
            return false;
        }
        if (snap.actorClass() == ActorClass.PROTECTED_OBJECTIVE || snap.actorClass() == ActorClass.CAPTIVE) {
            return true;
        }
        return appearance != AmbushDutyAppearance.ADAPTER;
    }

    /** Whether a confirmed released survivor may use existing settlement rules. */
    public static boolean allowsReleasedSettlement(ActorSnapshot snap, AmbushReleasedSettlement policy) {
        if (snap == null || !snap.isEncounterActor()) {
            return true;
        }
        return snap.dutyState() == DutyState.RELEASED
                && !snap.captive()
                && !snap.invasionObjective()
                && policy == AmbushReleasedSettlement.EXISTING_RULES;
    }

    /**
     * Opposing AMBUSH encounters or skirmish factions targeting each other intentionally must NOT be
     * vetoed by Mob Compat's generic neutral-civilian crossfire protection (§5.3).
     */
    public static boolean allowEncounterHostileCombat(ActorSnapshot attacker, ActorSnapshot victim,
                                                      String factionRelation) {
        if (attacker == null || victim == null) {
            return false;
        }
        if (!attacker.isEncounterControlled() && !victim.isEncounterControlled()) {
            return false;
        }
        if ("HOSTILE".equalsIgnoreCase(nonEmpty(factionRelation))
                || "ENEMY".equalsIgnoreCase(nonEmpty(factionRelation))) {
            return true;
        }
        return !attacker.factionId().isEmpty() && !victim.factionId().isEmpty()
                && !attacker.factionId().equals(victim.factionId());
    }

    private static boolean matchesExcluded(String encounterId, String vesselActionId,
                                           Collection<String> excluded) {
        if (excluded == null || excluded.isEmpty()) {
            return false;
        }
        for (String id : excluded) {
            if (id == null || id.isBlank()) continue;
            if (id.equals(encounterId) || id.equals(vesselActionId)) {
                return true;
            }
        }
        return false;
    }

    private static String firstSuffix(Set<String> tags, String prefix) {
        for (String tag : tags) {
            if (tag != null && tag.startsWith(prefix) && tag.length() > prefix.length()) {
                return tag.substring(prefix.length());
            }
        }
        return "";
    }

    private static String nonEmpty(String s) {
        return s == null ? "" : s.trim();
    }
}
