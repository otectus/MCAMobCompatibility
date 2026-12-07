package dev.otectus.mcamobcompat.integration.guardvillagers;

import dev.otectus.mcamobcompat.util.ModIds;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;

import java.util.List;

/**
 * Guard Villagers' own configuration, for the values its native behaviour depends on here: the
 * reputation a player needs before a guard opens its inventory to them, which Guard Villagers' own
 * conversion grants the player who made a guard; whether a guard follows only a Hero of the Village; and
 * whether a following guard may teleport to the player it follows.
 *
 * <p>Read by its key through the loader's config registry -- never through Guard Villagers' classes,
 * which this jar may not name -- and its shipped default when the config cannot be read. The key is
 * the same in Guard Villagers 1.20.1-1.6.19 and the NeoForge 1.21.1 build 2.4.12.
 */
final class GuardVillagersConfig {

    /** Guard Villagers' default for its inventory's reputation requirement. */
    static final int DEFAULT_REPUTATION_REQUIREMENT = 15;

    private static final List<String> REPUTATION_REQUIREMENT = List.of("guard stuff",
            "Minimum reputation requirement for guards to give you access to their inventories");

    private static final List<String> FOLLOW_HERO = List.of("guard stuff",
            "Have guards only follow the player if they have hero of the village?");

    private static final List<String> GUARD_TELEPORT = List.of("guard stuff",
            "Allow guards to teleport if following the player");

    private GuardVillagersConfig() {
    }

    /** Whether Guard Villagers has its guards follow only a player with Hero of the Village: as configured, or its default (yes). */
    static boolean followHero() {
        return value(FOLLOW_HERO) instanceof Boolean value ? value : true;
    }

    /** Whether Guard Villagers lets a following guard teleport to the player it follows: as configured, or its default (yes). */
    static boolean guardTeleport() {
        return value(GUARD_TELEPORT) instanceof Boolean value ? value : true;
    }

    /** The reputation Guard Villagers requires to open a guard's inventory: as configured, or its default. */
    static int reputationRequirement() {
        return value(REPUTATION_REQUIREMENT) instanceof Number value ? value.intValue() : DEFAULT_REPUTATION_REQUIREMENT;
    }

    /** One of Guard Villagers' common values by its key, or null when its config cannot be read. */
    private static Object value(List<String> key) {
        try {
            for (ModConfig config : ModConfigs.getModConfigs(ModIds.GUARD_VILLAGERS)) {
                IConfigSpec.ILoadedConfig loaded = config.getType() == ModConfig.Type.COMMON ? config.getLoadedConfig() : null;
                if (loaded != null) {
                    Object value = loaded.config().get(key);
                    if (value != null) {
                        return value;
                    }
                }
            }
        } catch (RuntimeException | LinkageError unreadable) {
            // Unreadable: the caller's default is what an unconfigured Guard Villagers asks for.
        }
        return null;
    }
}
