package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.SharedConstants;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Which native-character mods this platform has a verified upstream build of.
 *
 * <p>An adapter whose mod is not listed here is reported unavailable on this platform, with
 * {@link #unavailable} as the reason, and stays off even when a mod with its id is installed:
 * compatibility with a build nobody audited is not claimed. The audited builds themselves are pinned in
 * {@code gradle.properties} and listed with their checksums in
 * {@code docs/NATIVE_CHARACTER_COMPATIBILITY.md}.
 *
 * <p>Forge 1.20.1: Guard Villagers, Villager Recruits, Villager Workers, Realm RPG: Sea Dwellers
 * (2.9.9), [Let's Do] Vinery (1.4.41), Ribbits (3.0.5), Guard Ribbits (1.0.7), Kobolds! (2.12.0),
 * Dwarf's Tyranny (1.0.9), and Goblin's Tyranny (1.2.5b), all audited.
 */
public final class PlatformArtifacts {

    /** The loader this jar is built for, for messages. */
    public static final String LOADER = "Forge";

    private static final Set<String> VERIFIED = Set.of(
            ModIds.GUARD_VILLAGERS, ModIds.RECRUITS, ModIds.WORKERS, ModIds.SEA_DWELLERS, ModIds.VINERY,
            ModIds.RIBBITS, ModIds.GUARD_RIBBITS, ModIds.KOBOLDS, ModIds.DWARFS_TYRANNY, ModIds.GOBLINS_TYRANNY,
            ModIds.HUNTERS_RETURN, ModIds.VALARIAN_CONQUEST, ModIds.VISITING_VILLAGERS, ModIds.BOUNTIFUL_NPC,
            ModIds.FANTASY_KNIGHTS, ModIds.MILLAGER);

    /**
     * The audited builds of the mods an accessory integration reaches inside of, by mod id: Mob Player Animator,
     * Better Mob Combat, and Better Mob Combat - Reimagined.
     */
    private static final Map<String, Set<String>> AUDITED_VERSIONS = Map.of(
            ModIds.MOB_PLAYER_ANIMATOR, Set.of("1.3.3"),
            ModIds.BETTER_MOB_COMBAT, Set.of("1.3.0"),
            ModIds.BETTER_MOB_COMBAT_REIMAGINED, Set.of("1.1.17", "1.1.18", "1.1.19"));

    private PlatformArtifacts() {
    }

    /** Whether this exact build of an accessory mod was audited on this platform. */
    public static boolean auditedVersion(String modId, String version) {
        return version != null && AUDITED_VERSIONS.getOrDefault(modId, Set.of()).contains(version);
    }

    /** The audited builds of an accessory mod on this platform, for messages; empty when there is none. */
    public static Set<String> auditedVersions(String modId) {
        return AUDITED_VERSIONS.getOrDefault(modId, Set.of());
    }

    /** Whether this platform has an audited build of this mod for a character adapter. */
    public static boolean verified(String modId) {
        return VERIFIED.contains(modId);
    }

    /** Why the adapter for this mod is unavailable on this platform, or empty when it is available. */
    public static Optional<String> unavailable(String modId, String displayName) {
        return verified(modId) ? Optional.empty()
                : Optional.of("unavailable on " + LOADER + " " + minecraft() + ": no verified " + displayName
                        + " build exists for this platform");
    }

    private static String minecraft() {
        try {
            return SharedConstants.getCurrentVersion().getName();
        } catch (Throwable t) {
            return "this Minecraft version";
        }
    }
}
