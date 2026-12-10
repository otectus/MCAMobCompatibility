package dev.otectus.mcamobcompat.integration.goblins;

import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure entity allowlist, exclusions, trade roles, and visual variants for Goblin's Tyranny
 * ({@code goblins_tyranny}).
 *
 * <p>Covers strictly the 6 peaceful/neutral villager-like tavern and trader goblins and excludes
 * all hostile camp fighters, skittish {@code cave_goblin}, pets, drones, decoys, and projectiles.
 */
public enum GoblinRole {

    BARTENDER("bartender_goblin", "goblin_bartender", true, false),
    MERCHANT("merchant", "goblin_merchant", true, false),
    WANDERER("wanderer_goblin", "goblin_wanderer", true, false),
    BLACKSMITH("blacksmith_goblin", "goblin_blacksmith", true, true),
    BARD("bard", "goblin_bard", false, false),
    DRUNK("drunk_gobs", "goblin_drunk", false, true);

    public static final int OUTFITS = 4;
    public static final int SKIN_VARIATIONS = 3;

    public static final Set<String> ELIGIBLE_ENTITY_PATHS = Set.of(
            "bartender_goblin",
            "merchant",
            "wanderer_goblin",
            "blacksmith_goblin",
            "bard",
            "drunk_gobs"
    );

    public static final Set<String> EXCLUDED_ENTITY_PATHS = Set.of(
            "gobs",
            "knight_goblin",
            "leader_goblin",
            "champion_goblin",
            "shaman_goblin",
            "engineer_goblin",
            "engineeress_goblin",
            "goblin_hunter",
            "goblin_huntsman",
            "cave_goblin",
            "glitteron",
            "chubby_glitteron",
            "droblin",
            "grobot",
            "decoy_entity",
            "bomb_projectile",
            "fire_bomb_projectile",
            "gaz_bomb_projectile",
            "healing_ball_projectile",
            "decoy_projectile",
            "barrel_fireball"
    );

    private static final Map<String, GoblinRole> BY_ENTITY_PATH = Map.of(
            "bartender_goblin", BARTENDER,
            "merchant", MERCHANT,
            "wanderer_goblin", WANDERER,
            "blacksmith_goblin", BLACKSMITH,
            "bard", BARD,
            "drunk_gobs", DRUNK
    );

    private final String entityPath;
    private final String clothingPool;
    private final boolean tradesNatively;
    private final boolean combatant;

    GoblinRole(String entityPath, String clothingPool, boolean tradesNatively, boolean combatant) {
        this.entityPath = entityPath;
        this.clothingPool = clothingPool;
        this.tradesNatively = tradesNatively;
        this.combatant = combatant;
    }

    public static boolean isEligibleEntity(String namespace, String path) {
        return ModIds.GOBLINS_TYRANNY.equals(namespace) && ELIGIBLE_ENTITY_PATHS.contains(path);
    }

    public static GoblinRole of(String namespace, String path) {
        return ModIds.GOBLINS_TYRANNY.equals(namespace) ? BY_ENTITY_PATH.get(path) : null;
    }

    public String entityPath() {
        return entityPath;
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

    public static int skinVariation(String drunkTextureName, UUID characterUuid) {
        if ("mini_gobelin_2".equals(drunkTextureName)) {
            return 1;
        }
        if ("mini_gobelin_3".equals(drunkTextureName)) {
            return 2;
        }
        if ("mini_gobelin".equals(drunkTextureName)) {
            return 0;
        }
        return characterUuid == null ? 0 : Math.floorMod(characterUuid.getLeastSignificantBits(), SKIN_VARIATIONS);
    }

    public static String skinOverlayTexture(int variation) {
        return "mcamobcompat:textures/entity/goblins/goblin_skin_" + Math.floorMod(variation, SKIN_VARIATIONS) + ".png";
    }

    public static String featureAtlasTexture() {
        return "mcamobcompat:textures/entity/goblins/goblin_features.png";
    }

    public static String wandererGlowTexture() {
        return "mcamobcompat:textures/entity/goblins/goblin_wanderer_glow.png";
    }
}
