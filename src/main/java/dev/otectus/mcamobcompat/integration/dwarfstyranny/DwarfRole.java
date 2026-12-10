package dev.otectus.mcamobcompat.integration.dwarfstyranny;

import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure entity allowlist, exclusions, role capabilities, beard/style decoding, and asset mapping for
 * Dwarf's Tyranny ({@code dwarfs_tyranny}).
 *
 * <p>Covers strictly the 6 living colony dwarves and excludes all 6 {@code skeleton_dwarf_*}
 * undead enemies, {@code golem_mole} companions, projectiles, mannequins, and vehicles.
 */
public enum DwarfRole {

    VILLAGER("dwarf_villager", "dwarf_villager", false, false, false),
    BLACKSMITH("dwarf_blacksmith", "dwarf_blacksmith", true, false, false),
    INNKEEPER("dwarf_innkeeper", "dwarf_innkeeper", true, false, false),
    JEWELER("dwarf_jeweler", "dwarf_jeweler", true, false, false),
    GUARD("dwarf_guard", "dwarf_guard", false, false, true),
    KING("dwarf_king", "dwarf_king", false, true, false);

    public static final int OUTFITS = 4;
    public static final int SKIN_VARIATIONS = 2;

    private static final String[] BEARD_COLORS = {"black", "blond", "red", "white"};

    public static final Set<String> ELIGIBLE_ENTITY_PATHS = Set.of(
            "dwarf_villager",
            "dwarf_blacksmith",
            "dwarf_innkeeper",
            "dwarf_jeweler",
            "dwarf_guard",
            "dwarf_king"
    );

    public static final Set<String> EXCLUDED_ENTITY_PATHS = Set.of(
            "skeleton_dwarf_villager",
            "skeleton_dwarf_guard",
            "skeleton_dwarf_miner",
            "skeleton_dwarf_scout",
            "skeleton_dwarf_flamethrower",
            "skeleton_dwarf_bomber",
            "golem_mole",
            "dwarf_spit",
            "dwarf_rock",
            "hammer",
            "nail_projectile",
            "rc_drill",
            "training_mannequin"
    );

    private static final Map<String, DwarfRole> BY_ENTITY_PATH = Map.of(
            "dwarf_villager", VILLAGER,
            "dwarf_blacksmith", BLACKSMITH,
            "dwarf_innkeeper", INNKEEPER,
            "dwarf_jeweler", JEWELER,
            "dwarf_guard", GUARD,
            "dwarf_king", KING
    );

    private final String entityPath;
    private final String clothingPool;
    private final boolean nativeShop;
    private final boolean nativeQuests;
    private final boolean guard;

    DwarfRole(String entityPath, String clothingPool, boolean nativeShop, boolean nativeQuests, boolean guard) {
        this.entityPath = entityPath;
        this.clothingPool = clothingPool;
        this.nativeShop = nativeShop;
        this.nativeQuests = nativeQuests;
        this.guard = guard;
    }

    public static boolean isEligibleEntity(String namespace, String path) {
        return ModIds.DWARFS_TYRANNY.equals(namespace) && ELIGIBLE_ENTITY_PATHS.contains(path);
    }

    public static DwarfRole of(String namespace, String path) {
        return ModIds.DWARFS_TYRANNY.equals(namespace) ? BY_ENTITY_PATH.get(path) : null;
    }

    public String entityPath() {
        return entityPath;
    }

    public String clothingPool() {
        return clothingPool;
    }

    public boolean hasNativeShop() {
        return nativeShop;
    }

    public boolean hasNativeQuests() {
        return nativeQuests;
    }

    public boolean isGuard() {
        return guard;
    }

    public boolean isCombatant() {
        return guard || this == KING;
    }

    /** Matches upstream 1-based King (1..4) and 0-based non-King (0..15) beard color decoding. */
    public int beardColorIndex(int textureVariant) {
        if (this == KING) {
            return Math.max(0, Math.min(3, textureVariant - 1));
        }
        return Math.floorMod(textureVariant, BEARD_COLORS.length);
    }

    /** Matches upstream non-King style index (0..3) and deterministic UUID style for King. */
    public int outfitStyleIndex(int textureVariant, UUID characterUuid) {
        if (this == KING) {
            return characterUuid == null ? 0 : Math.floorMod(characterUuid.hashCode(), OUTFITS);
        }
        return Math.floorMod(textureVariant, 16) / 4;
    }

    public String outfit(int textureVariant, UUID characterUuid) {
        int style = outfitStyleIndex(textureVariant, characterUuid);
        return "mcamobcompat:skins/clothing/" + clothingPool + "/" + style + ".png";
    }

    public static String beardTexture(int beardColorIndex) {
        String color = BEARD_COLORS[Math.floorMod(beardColorIndex, BEARD_COLORS.length)];
        return "mcamobcompat:textures/entity/dwarfs/dwarf_beard_" + color + ".png";
    }

    public static int skinVariation(UUID characterUuid) {
        return characterUuid == null ? 0 : Math.floorMod(characterUuid.getLeastSignificantBits(), SKIN_VARIATIONS);
    }

    public static String skinOverlayTexture(int variation) {
        return "mcamobcompat:textures/entity/dwarfs/dwarf_skin_" + Math.floorMod(variation, SKIN_VARIATIONS) + ".png";
    }

    public static String headwearTexture() {
        return "mcamobcompat:textures/entity/dwarfs/dwarf_headwear.png";
    }
}
