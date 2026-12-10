package dev.otectus.mcamobcompat.integration.ribbits;

import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Pure profession, trade, clothing pool, and visual variation model for Ribbits ({@code ribbits:ribbit}).
 *
 * <p>Plain Java so unit tests pin every rule without running Minecraft.
 */
public enum RibbitRole {

    NITWIT("nitwit", "ribbit_nitwit", false),
    GARDENER("gardener", "ribbit_gardener", false),
    SORCERER("sorcerer", "ribbit_sorcerer", false),
    FISHERMAN("fisherman", "ribbit_fisherman", true),
    MERCHANT("merchant", "ribbit_merchant", true);

    public static final int OUTFITS = 4;
    public static final int SKIN_VARIATIONS = 3;

    private static final Map<String, RibbitRole> BY_PROFESSION_PATH = Map.of(
            "nitwit", NITWIT,
            "gardener", GARDENER,
            "sorcerer", SORCERER,
            "fisherman", FISHERMAN,
            "merchant", MERCHANT
    );

    private final String professionPath;
    private final String clothingPool;
    private final boolean tradesNatively;

    RibbitRole(String professionPath, String clothingPool, boolean tradesNatively) {
        this.professionPath = professionPath;
        this.clothingPool = clothingPool;
        this.tradesNatively = tradesNatively;
    }

    public static boolean isEligibleEntity(String namespace, String path) {
        return ModIds.RIBBITS.equals(namespace) && "ribbit".equals(path);
    }

    public static RibbitRole ofProfession(String professionId) {
        if (professionId == null || professionId.isBlank()) {
            return NITWIT;
        }
        int sep = professionId.indexOf(':');
        String path = (sep >= 0 ? professionId.substring(sep + 1) : professionId).toLowerCase(Locale.ROOT);
        return BY_PROFESSION_PATH.getOrDefault(path, NITWIT);
    }

    public String professionPath() {
        return professionPath;
    }

    public String clothingPool() {
        return clothingPool;
    }

    public boolean tradesNatively() {
        return tradesNatively;
    }

    public String outfit(UUID characterUuid) {
        int index = characterUuid == null ? 0 : Math.floorMod(characterUuid.hashCode(), OUTFITS);
        return "mcamobcompat:skins/clothing/" + clothingPool + "/" + index + ".png";
    }

    public static int skinVariation(UUID characterUuid) {
        return characterUuid == null ? 0 : Math.floorMod(characterUuid.getLeastSignificantBits(), SKIN_VARIATIONS);
    }

    public static String skinOverlayTexture(int variation) {
        return "mcamobcompat:textures/entity/ribbits/ribbit_skin_" + Math.floorMod(variation, SKIN_VARIATIONS) + ".png";
    }

    public static String featureAtlasTexture() {
        return "mcamobcompat:textures/entity/ribbits/ribbit_features.png";
    }
}
