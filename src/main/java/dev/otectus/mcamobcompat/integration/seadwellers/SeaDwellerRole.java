package dev.otectus.mcamobcompat.integration.seadwellers;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure role, variant, currency, and visual lineage table for Realm RPG: Sea Dwellers
 * ({@code seadwellers}).
 *
 * <p>Maps both Forge 1.20.1 (eleven distinct Mermorph entity types) and NeoForge 1.21.1 (variants
 * {@code 1..12} on {@code seadwellers:mermorph}) into one loader-neutral model while keeping
 * {@code seadwellers:random_mermorph}, {@code seadwellers:ocean_dragon}, wildlife, and hostile
 * creatures outside the integration.
 *
 * <p>Plain Java on purpose so unit tests can pin every rule without Minecraft running.
 */
public enum SeaDwellerRole {

    WORKER("worker", "mermorph", 1, "sea_worker", Lineage.PELAGIC, CurrencyKind.FISH, CurrencyKind.FISH),
    CAVERN("cavern", "mermorph_cavern", 2, "sea_cavern", Lineage.AXOLOTL, CurrencyKind.FISH, CurrencyKind.FISH),
    BLACKSMITH("blacksmith", "mermorph_blacksmith", 3, "sea_blacksmith", Lineage.PELAGIC, CurrencyKind.AQUAMARINE, CurrencyKind.AQUAMARINE),
    COLLECTOR("collector", "mermorph_collector", 4, "sea_collector", Lineage.PELAGIC, CurrencyKind.NAUTILUS, CurrencyKind.NAUTILUS),
    CORAL_ORANGE("coral_orange", "mermorph_coral_orange", 5, "sea_coral_orange", Lineage.CORAL_WARM, CurrencyKind.FISH, CurrencyKind.FISH),
    CORAL_YELLOW("coral_yellow", "mermorph_coral_yellow", 6, "sea_coral_yellow", Lineage.CORAL_GOLD, CurrencyKind.FISH, CurrencyKind.FISH),
    HUNTER("hunter", "mermorph_hunter", 7, "sea_hunter", Lineage.PELAGIC, CurrencyKind.AQUAMARINE, CurrencyKind.AQUAMARINE),
    POLAR("polar", "mermorph_polar", 8, "sea_polar", Lineage.POLAR, CurrencyKind.FISH, CurrencyKind.NAUTILUS),
    RIVER("river", "mermorph_river", 9, "sea_river", Lineage.RIVER, CurrencyKind.FISH, CurrencyKind.FISH),
    ARCHITECT("architect", "mermorph_architect", 10, "sea_architect", Lineage.PELAGIC, CurrencyKind.AQUAMARINE, CurrencyKind.AQUAMARINE),
    FARMER("farmer", "mermorph_farmer", 11, "sea_farmer", Lineage.PELAGIC, CurrencyKind.AQUAMARINE, CurrencyKind.AQUAMARINE),
    AXOLOTL_FARMER("axolotl_farmer", "mermorph_cavern", 12, "sea_axolotl_farmer", Lineage.AXOLOTL, CurrencyKind.FISH, CurrencyKind.FISH);

    /** How many outfit variants each Sea Dwellers role pool ships under {@code skins/clothing/}. */
    public static final int OUTFITS = 4;

    /** How many individual skin/gill/scale variations each visual lineage ships. */
    public static final int SKIN_VARIATIONS = 4;

    /** All eleven eligible Mermorph entity paths (excluding {@code random_mermorph} and {@code ocean_dragon}). */
    public static final Set<String> ELIGIBLE_ENTITY_PATHS = Set.of(
            "mermorph",
            "mermorph_farmer",
            "mermorph_blacksmith",
            "mermorph_architect",
            "mermorph_hunter",
            "mermorph_collector",
            "mermorph_coral_orange",
            "mermorph_coral_yellow",
            "mermorph_polar",
            "mermorph_river",
            "mermorph_cavern"
    );

    private static final Map<String, SeaDwellerRole> BY_ENTITY_PATH = Map.ofEntries(
            Map.entry("mermorph", WORKER),
            Map.entry("mermorph_cavern", CAVERN),
            Map.entry("mermorph_blacksmith", BLACKSMITH),
            Map.entry("mermorph_collector", COLLECTOR),
            Map.entry("mermorph_coral_orange", CORAL_ORANGE),
            Map.entry("mermorph_coral_yellow", CORAL_YELLOW),
            Map.entry("mermorph_hunter", HUNTER),
            Map.entry("mermorph_polar", POLAR),
            Map.entry("mermorph_river", RIVER),
            Map.entry("mermorph_architect", ARCHITECT),
            Map.entry("mermorph_farmer", FARMER)
    );

    private static final SeaDwellerRole[] BY_VARIANT = buildVariantTable();

    /** 1.20.1 profession Seashell item paths to their target Mermorph entity paths. */
    private static final Map<String, String> SEASHELL_TARGETS = Map.of(
            "seashell_of_worker", "mermorph",
            "seashell_of_farmer", "mermorph_farmer",
            "seashell_of_blacksmith", "mermorph_blacksmith",
            "seashell_of_architect", "mermorph_architect",
            "seashell_of_hunter", "mermorph_hunter"
    );

    /** Barter currency family accepted by a Mermorph role. */
    public enum CurrencyKind {
        AQUAMARINE("aquamarine"),
        NAUTILUS("nautilus"),
        FISH("fish");

        private final String tipSuffix;

        CurrencyKind(String tipSuffix) {
            this.tipSuffix = tipSuffix;
        }

        /** Suffix matching Sea Dwellers' {@code info.mermorph_trade_<suffix>} translation key. */
        public String tipSuffix() {
            return tipSuffix;
        }
    }

    /** Visual aquatic lineage controlling gill, scale, fin, and glow textures when aquatic MCA appearance is enabled. */
    public enum Lineage {
        PELAGIC("pelagic"),
        CORAL_WARM("coral_warm"),
        CORAL_GOLD("coral_gold"),
        POLAR("polar"),
        RIVER("river"),
        AXOLOTL("axolotl");

        private final String id;

        Lineage(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public String overlayTexture(int variation) {
            return "mcamobcompat:textures/entity/sea_dwellers/" + id + "_" + Math.floorMod(variation, SKIN_VARIATIONS) + ".png";
        }

        public String glowTexture() {
            return "mcamobcompat:textures/entity/sea_dwellers/glow_" + id + ".png";
        }
    }

    private final String id;
    private final String entityPath120;
    private final int variant121;
    private final String outfitPool;
    private final Lineage lineage;
    private final CurrencyKind currency120;
    private final CurrencyKind currency121;

    SeaDwellerRole(String id, String entityPath120, int variant121, String outfitPool, Lineage lineage,
                   CurrencyKind currency120, CurrencyKind currency121) {
        this.id = id;
        this.entityPath120 = entityPath120;
        this.variant121 = variant121;
        this.outfitPool = outfitPool;
        this.lineage = lineage;
        this.currency120 = currency120;
        this.currency121 = currency121;
    }

    public String id() {
        return id;
    }

    public String entityPath120() {
        return entityPath120;
    }

    public int variant121() {
        return variant121;
    }

    public String outfitPool() {
        return outfitPool;
    }

    public Lineage lineage() {
        return lineage;
    }

    public CurrencyKind currency120() {
        return currency120;
    }

    public CurrencyKind currency121() {
        return currency121;
    }

    public String translationKey() {
        return "role.mcamobcompat.seadwellers." + id;
    }

    /** Deterministic MCA clothing resource string for {@code characterUuid} in this role. */
    public String outfit(UUID characterUuid) {
        if (characterUuid == null) {
            return "mcamobcompat:skins/clothing/" + outfitPool + "/0.png";
        }
        return "mcamobcompat:skins/clothing/" + outfitPool + "/" + Math.floorMod(characterUuid.hashCode(), OUTFITS) + ".png";
    }

    /** Deterministic individual aquatic skin/scale/fin variation index {@code 0..SKIN_VARIATIONS-1}. */
    public static int skinVariation(UUID characterUuid) {
        if (characterUuid == null) {
            return 0;
        }
        long bits = characterUuid.getMostSignificantBits() ^ characterUuid.getLeastSignificantBits();
        return Math.floorMod((int) (bits ^ (bits >>> 32)), SKIN_VARIATIONS);
    }

    /** Whether {@code namespace:path} is an eligible Mermorph NPC (never {@code random_mermorph} or {@code ocean_dragon}). */
    public static boolean isEligibleEntity(String namespace, String path) {
        return "seadwellers".equals(namespace) && path != null && ELIGIBLE_ENTITY_PATHS.contains(path);
    }

    /**
     * Resolves an eligible Mermorph role from its registry id and optional 1.21.1 {@code DATA_variant} value
     * (pass {@code <= 0} when unavailable, such as on 1.20.1). Returns null for ineligible entities.
     */
    public static SeaDwellerRole of(String namespace, String path, int variant) {
        if (!isEligibleEntity(namespace, path)) {
            return null;
        }
        if ("mermorph".equals(path) && variant >= 1 && variant < BY_VARIANT.length && BY_VARIANT[variant] != null) {
            return BY_VARIANT[variant];
        }
        return BY_ENTITY_PATH.get(path.toLowerCase(Locale.ROOT));
    }

    /** Whether {@code namespace:path} is one of Sea Dwellers' native profession/variant Seashell items. */
    public static boolean isSeashellItem(String namespace, String path) {
        if (!"seadwellers".equals(namespace) || path == null) {
            return false;
        }
        return SEASHELL_TARGETS.containsKey(path) || "seashell_of_random".equals(path);
    }

    /**
     * Entity path spawned by a 1.20.1 Seashell item ({@code seashell_of_*}), or null for non-seashells and
     * 1.21.1's {@code seashell_of_random} (which mutates {@code DATA_variant} in place).
     */
    public static String seashellTargetEntityPath(String namespace, String path) {
        if (!"seadwellers".equals(namespace) || path == null) {
            return null;
        }
        return SEASHELL_TARGETS.get(path);
    }

    private static SeaDwellerRole[] buildVariantTable() {
        SeaDwellerRole[] table = new SeaDwellerRole[13];
        for (SeaDwellerRole role : values()) {
            table[role.variant121] = role;
        }
        return table;
    }
}
