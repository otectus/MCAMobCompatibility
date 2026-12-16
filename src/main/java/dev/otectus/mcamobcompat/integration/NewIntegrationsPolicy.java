package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Set;
import java.util.UUID;

/**
 * Pure, bootstrap-free allowlists, exclusions, and faction allegiance helpers shared across the
 * 0.4.1 optional integrations and their unit tests.
 */
public final class NewIntegrationsPolicy {

    public static final String MAGIC_REALMS_TAVERNKEEP = "tavernkeep";
    public static final Set<String> MAGIC_REALMS_MERCENARIES = Set.of(
            "mercenary",
            "alshanex_mercenary",
            "aliana_mercenary",
            "catas_mercenary",
            "amadeus_mercenary",
            "eden_mercenary",
            "lilac_mercenary",
            "jara_mercenary",
            "gojo_mojo_mercenary");
    public static final Set<String> MAGIC_REALMS_FRIENDLY = Set.of(
            MAGIC_REALMS_TAVERNKEEP,
            "mercenary",
            "alshanex_mercenary",
            "aliana_mercenary",
            "catas_mercenary",
            "amadeus_mercenary",
            "eden_mercenary",
            "lilac_mercenary",
            "jara_mercenary",
            "gojo_mojo_mercenary");
    public static final String MAGIC_REALMS_BANDIT = "bandit";

    public static final String HUNTERS_RETURN_HUNTER = "hunter";

    public static final String VALARIAN_MALE_CITIZEN = "male_citizen";
    public static final String VALARIAN_FEMALE_CITIZEN = "female_citizen";
    public static final String VALARIAN_SOLDIER = "soldier";
    public static final String VALARIAN_ARCHER = "archer";
    public static final Set<String> VALARIAN_ELIGIBLE = Set.of(
            VALARIAN_MALE_CITIZEN, VALARIAN_FEMALE_CITIZEN, VALARIAN_SOLDIER, VALARIAN_ARCHER);

    public static final String VISITOR = "visitor";
    public static final String BABY_VISITOR = "baby_visitor";
    public static final String WANDERING_VISITOR = "wandering_visitor";
    public static final Set<String> VISITING_VILLAGERS_ELIGIBLE = Set.of(
            VISITOR, BABY_VISITOR, WANDERING_VISITOR);

    public static final String BOUNTIFUL_RECEPTIONIST_ID = ModIds.BOUNTIFUL_NPC + ":receptionist";
    public static final String BOUNTIFUL_BOARD_TAG_PREFIX = "bountiful_npc:board=";

    private NewIntegrationsPolicy() {
    }

    public static boolean isMagicRealmsFriendlyPath(String namespace, String path) {
        return ModIds.MAGIC_REALMS.equals(namespace) && MAGIC_REALMS_FRIENDLY.contains(path);
    }

    public static boolean isMagicRealmsHostilePath(String namespace, String path) {
        return ModIds.MAGIC_REALMS.equals(namespace) && MAGIC_REALMS_BANDIT.equals(path);
    }

    public static boolean isHuntersReturnPath(String namespace, String path) {
        return ModIds.HUNTERS_RETURN.equals(namespace) && HUNTERS_RETURN_HUNTER.equals(path);
    }

    public static boolean isValarianEligiblePath(String namespace, String path) {
        return ModIds.VALARIAN_CONQUEST.equals(namespace) && VALARIAN_ELIGIBLE.contains(path);
    }

    public static boolean isVisitingVillagersPath(String namespace, String path) {
        return ModIds.VISITING_VILLAGERS.equals(namespace) && VISITING_VILLAGERS_ELIGIBLE.contains(path);
    }

    public static boolean isBountifulBoardTag(String tag) {
        return tag != null && tag.startsWith(BOUNTIFUL_BOARD_TAG_PREFIX);
    }

    /**
     * Evaluates Valarian Conquest faction hostility against a specific player without conflating
     * rival faction fighters with globally redeemable outlaws.
     */
    public static boolean isValarianHostileToPlayer(boolean fighter, boolean activelyTargetingPlayer,
                                                    UUID ownerUuid, String actorTeam,
                                                    UUID playerUuid, String playerTeam) {
        if (activelyTargetingPlayer) {
            return true;
        }
        if (ownerUuid != null && ownerUuid.equals(playerUuid)) {
            return false;
        }
        String cleanActorTeam = actorTeam == null ? "" : actorTeam.trim();
        String cleanPlayerTeam = playerTeam == null ? "" : playerTeam.trim();
        if (!cleanActorTeam.isEmpty() && !"Neutral".equalsIgnoreCase(cleanActorTeam)) {
            if (!cleanPlayerTeam.isEmpty() && cleanActorTeam.equals(cleanPlayerTeam)) {
                return false;
            }
            return fighter || ownerUuid != null;
        }
        return false;
    }
}
