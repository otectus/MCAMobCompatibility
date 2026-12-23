package dev.otectus.mcamobcompat.integration.fantasyknights;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Complete registry classification and server filter policy for Fantasy Knights &amp; Factions
 * ({@code villagerpatrols}, 34 registered entity types audited on Forge 1.20.1 and NeoForge 1.21.1).
 *
 * <p>Categories:
 * <ul>
 *   <li>{@link Kind#FRIENDLY_COMBATANT} (7): {@code knight}, {@code knight_shield},
 *       {@code knight_leader}, {@code village_guard}, {@code village_guard_leader}, {@code elf},
 *       {@code dwarf}.</li>
 *   <li>{@link Kind#FRIENDLY_CIVILIAN} (8): {@code male_villager}, {@code female_villager},
 *       {@code male_healer}, {@code female_healer}, {@code male_wizard}, {@code female_wizard},
 *       {@code male_vampire_villager}, {@code female_vampire_villager}.</li>
 *   <li>{@link Kind#HOSTILE_FACTION} (16): {@code evil_knight}, {@code evil_knight_shield},
 *       {@code evil_knight_leader}, {@code bandit}, {@code orc}, {@code evil_wizard},
 *       {@code vampire}, {@code shadow}, {@code human_pillager}, {@code human_vindicator},
 *       {@code human_evoker}, {@code human_witch}, {@code human_swordsman}, {@code human_archer},
 *       {@code human_horseman}, {@code human_ravager_rider}.</li>
 *   <li>{@link Kind#EXCLUDED} (3): {@code camping_seat}, {@code wizard_magic_projectile},
 *       {@code shadow_rider_spawn}.</li>
 * </ul>
 */
public final class FantasyKnightsRole {

    public enum Kind {
        FRIENDLY_COMBATANT,
        FRIENDLY_CIVILIAN,
        HOSTILE_FACTION,
        EXCLUDED
    }

    public static final Set<String> FRIENDLY_COMBATANT_PATHS = Set.of(
            "knight",
            "knight_shield",
            "knight_leader",
            "village_guard",
            "village_guard_leader",
            "elf",
            "dwarf");

    public static final Set<String> FRIENDLY_CIVILIAN_PATHS = Set.of(
            "male_villager",
            "female_villager",
            "male_healer",
            "female_healer",
            "male_wizard",
            "female_wizard",
            "male_vampire_villager",
            "female_vampire_villager");

    public static final Set<String> HOSTILE_FACTION_PATHS = Set.of(
            "evil_knight",
            "evil_knight_shield",
            "evil_knight_leader",
            "bandit",
            "orc",
            "evil_wizard",
            "vampire",
            "shadow",
            "human_pillager",
            "human_vindicator",
            "human_evoker",
            "human_witch",
            "human_swordsman",
            "human_archer",
            "human_horseman",
            "human_ravager_rider");

    public static final Set<String> EXCLUDED_PATHS = Set.of(
            "camping_seat",
            "wizard_magic_projectile",
            "shadow_rider_spawn");

    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9/._-]+");
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile FilterSnapshot cached;

    private FantasyKnightsRole() {
    }

    /** Classifies any {@code villagerpatrols} registry path into its verified semantic role. */
    public static Kind classify(String namespace, String path) {
        if (!ModIds.FANTASY_KNIGHTS.equals(namespace) || path == null || path.isEmpty()) {
            return Kind.EXCLUDED;
        }
        String norm = path.toLowerCase(Locale.ROOT);
        if (EXCLUDED_PATHS.contains(norm)) {
            return Kind.EXCLUDED;
        }
        if (FRIENDLY_COMBATANT_PATHS.contains(norm)) {
            return Kind.FRIENDLY_COMBATANT;
        }
        if (FRIENDLY_CIVILIAN_PATHS.contains(norm)) {
            return Kind.FRIENDLY_CIVILIAN;
        }
        if (HOSTILE_FACTION_PATHS.contains(norm)) {
            return Kind.HOSTILE_FACTION;
        }
        return Kind.EXCLUDED;
    }

    public static boolean isFriendly(String namespace, String path) {
        Kind k = classify(namespace, path);
        return k == Kind.FRIENDLY_COMBATANT || k == Kind.FRIENDLY_CIVILIAN;
    }

    public static boolean isHostile(String namespace, String path) {
        return classify(namespace, path) == Kind.HOSTILE_FACTION;
    }

    public record FilterSnapshot(
            boolean includeSpecified,
            Set<String> includePaths,
            Set<String> excludePaths,
            List<String> warnings) {

        /**
         * Returns true when {@code (namespace, path)} passes the configured include/exclude filter.
         * Excluded helper entities are never eligible even if listed in {@code includeTypes};
         * explicit {@code excludeTypes} always beat {@code includeTypes}; malformed non-empty
         * {@code includeTypes} fail closed.
         */
        public boolean permits(String namespace, String path) {
            Kind kind = classify(namespace, path);
            if (kind == Kind.EXCLUDED) {
                return false;
            }
            String norm = path.toLowerCase(Locale.ROOT);
            if (excludePaths.contains(norm)) {
                return false;
            }
            if (includeSpecified) {
                return includePaths.contains(norm);
            }
            return true;
        }
    }

    public static FilterSnapshot currentFilter() {
        FilterSnapshot snap = cached;
        if (snap != null) {
            return snap;
        }
        FilterSnapshot compiled = compileFilter(
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.fantasyKnightsIncludeTypes, List.of())),
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.fantasyKnightsExcludeTypes, List.of())));
        for (String w : compiled.warnings()) {
            if (WARNED.add(w)) {
                McaMobCompat.LOGGER.warn("[fantasy_knights] {}", w);
            }
        }
        cached = compiled;
        return compiled;
    }

    public static void invalidate() {
        cached = null;
        WARNED.clear();
    }

    public static FilterSnapshot compileFilter(List<String> rawInclude, List<String> rawExclude) {
        List<String> warnings = new ArrayList<>();
        boolean includeSpecified = hasNonBlank(rawInclude);
        Set<String> inc = parsePaths("includeTypes", rawInclude, warnings);
        Set<String> exc = parsePaths("excludeTypes", rawExclude, warnings);
        return new FilterSnapshot(
                includeSpecified,
                Collections.unmodifiableSet(inc),
                Collections.unmodifiableSet(exc),
                List.copyOf(warnings));
    }

    private static boolean hasNonBlank(List<String> raw) {
        if (raw == null) {
            return false;
        }
        for (String s : raw) {
            if (s != null && !s.isBlank()) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> parsePaths(String field, List<String> raw, List<String> warnings) {
        Set<String> out = new LinkedHashSet<>();
        if (raw == null) {
            return out;
        }
        for (String entry : raw) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            String norm = normalizePath(entry);
            if (norm == null) {
                warnings.add("Ignored malformed villagerpatrols type '" + entry.trim() + "' in " + field);
                continue;
            }
            out.add(norm);
        }
        return out;
    }

    /** Accepts either {@code knight} or {@code villagerpatrols:knight}; rejects other namespaces. */
    public static String normalizePath(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        int colon = trimmed.indexOf(':');
        String path;
        if (colon >= 0) {
            if (trimmed.indexOf(':', colon + 1) >= 0) {
                return null;
            }
            String ns = trimmed.substring(0, colon);
            if (!ModIds.FANTASY_KNIGHTS.equals(ns)) {
                return null;
            }
            path = trimmed.substring(colon + 1);
        } else {
            path = trimmed;
        }
        if (path.isEmpty() || !PATH_PATTERN.matcher(path).matches()) {
            return null;
        }
        return path;
    }

    private static List<String> copyStrings(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof String s) {
                out.add(s);
            }
        }
        return out;
    }
}
