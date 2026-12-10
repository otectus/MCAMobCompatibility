package dev.otectus.mcamobcompat.integration.goblins;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.player.Player;

/**
 * Loader-specific helper reading Goblin's Tyranny's {@code goblins_disguise} effect cleanly.
 */
public final class GoblinsEffectHelper {

    private static final ResourceLocation DISGUISE_ID =
            McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "goblins_disguise");

    private GoblinsEffectHelper() {
    }

    public static boolean hasGoblinDisguise(Player player) {
        if (player == null) {
            return false;
        }
        Holder<MobEffect> effect = BuiltInRegistries.MOB_EFFECT.getHolder(DISGUISE_ID).orElse(null);
        return effect != null && player.hasEffect(effect);
    }
}
