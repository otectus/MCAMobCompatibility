package dev.otectus.mcamobcompat.integration.millager;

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
 * Complete registry classification and server filter policy for Millager: Village Defenders
 * ({@code millager}, 13 registered entity types audited at 0.7.7 on Forge 1.20.1 and NeoForge 1.21.1).
 *
 * <p>Categories:
 * <ul>
 *   <li>{@link Kind#DEFENDER_SOLDIER} (8): {@code archer}, {@code breacher}, {@code lancer},
 *       {@code doctor}, {@code mauler}, {@code rioter}, {@code swordmaster}, {@code scouter}.</li>
 *   <li>{@link Kind#EXCLUDED_CONSTRUCT} (1): {@code bee_golem}.</li>
 *   <li>{@link Kind#EXCLUDED_PROJECTILE} (4): {@code explosive_arrow}, {@code molotov_cocktail},
 *       {@code molotov_cocktail_plus}, {@code tnt_projectile}.</li>
 * </ul>
 *
 * <p>Note: {@code millager:commander} is a villager profession applied to normal villagers (including
 * MCA villagers), not a custom entity type; ruined Command Post patrols spawn vanilla
 * {@code minecraft:pillager} handled by {@code PillagerAdapter}, never Millager defenders.
 */
public final class MillagerRole {

    public enum Kind {
        DEFENDER_SOLDIER,
        EXCLUDED_CONSTRUCT,
        EXCLUDED_PROJECTILE,
        UNKNOWN
    }

    public static final Set<String> SOLDIER_PATHS = Set.of(
            "archer",
            "breacher",
            "lancer",
            "doctor",
            "mauler",
            "rioter",
            "swordmaster",
            "scouter");

    public static final Set<String> CONSTRUCT_PATHS = Set.of("bee_golem");

    public static final Set<String> PROJECTILE_PATHS = Set.of(
            "explosive_arrow",
            "molotov_cocktail",
            "molotov_cocktail_plus",
            "tnt_projectile");

    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9/._-]+");
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile FilterSnapshot cached;

    private MillagerRole() {
    }

    /** Classifies any {@code millager} registry path into its verified semantic role. */
    public static Kind classify(String namespace, String path) {
        if (!ModIds.MILLAGER.equals(namespace) || path == null || path.isEmpty()) {
            return Kind.UNKNOWN;
        }
        String norm = path.toLowerCase(Locale.ROOT);
        if (SOLDIER_PATHS.contains(norm)) {
            return Kind.DEFENDER_SOLDIER;
        }
        if (CONSTRUCT_PATHS.contains(norm)) {
            return Kind.EXCLUDED_CONSTRUCT;
        }
        if (PROJECTILE_PATHS.contains(norm)) {
            return Kind.EXCLUDED_PROJECTILE;
        }
        return Kind.UNKNOWN;
    }

    public static boolean isEligibleSoldier(String namespace, String path) {
        return classify(namespace, path) == Kind.DEFENDER_SOLDIER;
    }

    public record FilterSnapshot(
            boolean includeSpecified,
            Set<String> includePaths,
            Set<String> excludePaths,
            List<String> warnings) {

        /**
         * Returns true when {@code (namespace, path)} is an eligible Millager soldier passing the
         * configured include/exclude lists. Constructs and projectiles are never eligible even if
         * listed in {@code includeTypes}; explicit {@code excludeTypes} always beat {@code includeTypes};
         * malformed non-empty {@code includeTypes} fail closed.
         */
        public boolean permits(String namespace, String path) {
            if (!isEligibleSoldier(namespace, path)) {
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
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.millagerIncludeTypes, List.of())),
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.millagerExcludeTypes, List.of())));
        for (String w : compiled.warnings()) {
            if (WARNED.add(w)) {
                McaMobCompat.LOGGER.warn("[millager] {}", w);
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
                warnings.add("Ignored malformed millager type '" + entry.trim() + "' in " + field);
                continue;
            }
            out.add(norm);
        }
        return out;
    }

    /** Accepts either {@code archer} or {@code millager:archer}; rejects other namespaces. */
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
            if (!ModIds.MILLAGER.equals(ns)) {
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
