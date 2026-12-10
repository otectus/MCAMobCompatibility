package dev.otectus.mcamobcompat.integration.guardribbits;

import dev.otectus.mcamobcompat.util.ModIds;

import java.util.UUID;

/**
 * Pure entity eligibility and visual asset helper for Guard Ribbits
 * ({@code guardribbits:guard_ribbit}), kept free of Minecraft registries so unit tests can inspect
 * every rule without bootstrapping registries.
 */
public final class GuardRibbitRole {

    public static final int OUTFITS = 4;
    public static final int SKIN_VARIATIONS = 3;

    private GuardRibbitRole() {
    }

    public static boolean isEligibleEntity(String namespace, String path) {
        return ModIds.GUARD_RIBBITS.equals(namespace) && "guard_ribbit".equals(path);
    }

    public static String outfit(UUID characterUuid) {
        int index = characterUuid == null ? 0 : Math.floorMod(characterUuid.hashCode(), OUTFITS);
        return "mcamobcompat:skins/clothing/guard_ribbit/" + index + ".png";
    }

    public static int skinVariation(UUID characterUuid) {
        return characterUuid == null ? 0 : Math.floorMod(characterUuid.getLeastSignificantBits(), SKIN_VARIATIONS);
    }

    public static String skinOverlayTexture(int variation) {
        return "mcamobcompat:textures/entity/guardribbits/guard_ribbit_skin_"
                + Math.floorMod(variation, SKIN_VARIATIONS) + ".png";
    }

    public static String featureAtlasTexture() {
        return "mcamobcompat:textures/entity/guardribbits/guard_ribbit_features.png";
    }
}
