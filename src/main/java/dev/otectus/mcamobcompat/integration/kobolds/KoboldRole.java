package dev.otectus.mcamobcompat.integration.kobolds;

import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure entity eligibility, exclusion, role mapping, clothing pool, and visual trait table for
 * Kobolds! ({@code kobolds}) across both Forge 1.20.1 (distinct entity types) and NeoForge 1.21.1
 * (unified adult {@code kobolds:kobold} with dynamic trait getters).
 *
 * <p>Hostile undead ({@code kobold_zombie}, {@code kobold_skeleton}) and juveniles
 * ({@code kobold_child} / baby {@code kobold}) are explicitly excluded.
 */
public enum KoboldRole {

    BASE("kobold", "kobold_base", true, false),
    WARRIOR("kobold_warrior", "kobold_warrior", false, true),
    ENCHANTER("kobold_enchanter", "kobold_enchanter", true, false),
    ENGINEER("kobold_engineer", "kobold_engineer", false, false),
    PIRATE("kobold_pirate", "kobold_pirate", true, true),
    CAPTAIN("kobold_captain", "kobold_captain", true, true),
    RASCAL("kobold_rascal", "kobold_rascal", false, false);

    public static final int OUTFITS = 4;
    public static final int SKIN_VARIATIONS = 3;

    public static final Set<String> ELIGIBLE_ENTITY_PATHS = Set.of(
            "kobold",
            "kobold_warrior",
            "kobold_enchanter",
            "kobold_engineer",
            "kobold_pirate",
            "kobold_captain",
            "kobold_rascal"
    );

    public static final Set<String> EXCLUDED_ENTITY_PATHS = Set.of(
            "kobold_child",
            "kobold_zombie",
            "kobold_skeleton"
    );

    private static final Map<String, KoboldRole> BY_ENTITY_PATH = Map.of(
            "kobold", BASE,
            "kobold_warrior", WARRIOR,
            "kobold_enchanter", ENCHANTER,
            "kobold_engineer", ENGINEER,
            "kobold_pirate", PIRATE,
            "kobold_captain", CAPTAIN,
            "kobold_rascal", RASCAL
    );

    private final String roleId;
    private final String clothingPool;
    private final boolean tradesNatively;
    private final boolean combatant;

    KoboldRole(String roleId, String clothingPool, boolean tradesNatively, boolean combatant) {
        this.roleId = roleId;
        this.clothingPool = clothingPool;
        this.tradesNatively = tradesNatively;
        this.combatant = combatant;
    }

    public static boolean isEligibleEntity(String namespace, String path) {
        return ModIds.KOBOLDS.equals(namespace) && ELIGIBLE_ENTITY_PATHS.contains(path);
    }

    public static KoboldRole of(String entityPath, boolean enchanter, boolean engineer, boolean warrior) {
        KoboldRole byPath = BY_ENTITY_PATH.get(entityPath);
        if (byPath == null) {
            return null;
        }
        if (byPath == BASE) {
            if (enchanter) {
                return ENCHANTER;
            }
            if (engineer) {
                return ENGINEER;
            }
            if (warrior) {
                return WARRIOR;
            }
        }
        return byPath;
    }

    public String roleId() {
        return roleId;
    }

    public String clothingPool() {
        return clothingPool;
    }

    public boolean tradesNatively() {
        return tradesNatively;
    }

    public boolean isCombatant() {
        return combatant;
    }

    public String outfit(UUID characterUuid) {
        int index = characterUuid == null ? 0 : Math.floorMod(characterUuid.hashCode(), OUTFITS);
        return "mcamobcompat:skins/clothing/" + clothingPool + "/" + index + ".png";
    }

    public static int skinVariation(UUID characterUuid) {
        return characterUuid == null ? 0 : Math.floorMod(characterUuid.getLeastSignificantBits(), SKIN_VARIATIONS);
    }

    public static String skinOverlayTexture(int variation) {
        return "mcamobcompat:textures/entity/kobolds/kobold_skin_" + Math.floorMod(variation, SKIN_VARIATIONS) + ".png";
    }

    public static String featureAtlasTexture() {
        return "mcamobcompat:textures/entity/kobolds/kobold_features.png";
    }

    public static String eyeTexture(boolean diamond) {
        return diamond
                ? "mcamobcompat:textures/entity/kobolds/kobold_eyes_diamond.png"
                : "mcamobcompat:textures/entity/kobolds/kobold_eyes_amber.png";
    }
}
