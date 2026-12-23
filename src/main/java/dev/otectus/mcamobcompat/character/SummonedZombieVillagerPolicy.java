package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Server-authoritative policy for mod-summoned zombie villagers (Z1), such as Born in Chaos
 * Missionary summons ({@code MobSpawnType.MOB_SUMMONED}).
 *
 * <p>Compiled into an immutable snapshot outside tick loops. Malformed non-empty allowlists fail
 * closed (never widening eligibility), explicit deny lists always beat allowlists, and unknown
 * summoner provenance is skipped whenever {@code includeSummoners} is non-empty.
 */
public final class SummonedZombieVillagerPolicy {

    /** Scoreboard tag synced to clients for visual-only MCA undead rendering (zero server proxy). */
    public static final String TAG_UNDEAD_VISUAL = McaMobCompat.MOD_ID + "_undead_visual";

    /** Persistent-data stamp recording the one authoritative decision per spawn. */
    public static final String KEY_DECISION = McaMobCompat.MOD_ID + ":summoned_zv_decision";

    /** Persistent-data stamp recording the summoner type id when explicitly known. */
    public static final String KEY_SUMMONER = McaMobCompat.MOD_ID + ":summoned_zv_summoner";

    public static final String VANILLA_ZOMBIE_VILLAGER = "minecraft:zombie_villager";

    private static final Pattern NS_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9/._-]+");

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile Snapshot cached;

    private SummonedZombieVillagerPolicy() {
    }

    /** Authoritative route chosen once at spawn. */
    public enum Route {
        /** Skip: leave completely to upstream vanilla/mod/MCA handling. */
        SKIP,
        /** Safely replace an exact vanilla {@code ZombieVillager} with an MCA undead zombie villager. */
        CONVERT_TO_MCA,
        /** Keep the original entity intact and render it as a deterministic MCA undead on clients. */
        VISUAL_BRIDGE
    }

    public record Decision(Route route, String reason) {
        public static Decision skip(String reason) {
            return new Decision(Route.SKIP, reason);
        }
    }

    public record Snapshot(
            SummonedZombieVillagerMode mode,
            boolean includeTypesSpecified,
            Set<String> includeTypes,
            Set<String> excludeTypes,
            boolean includeSummonersSpecified,
            Set<String> includeSummoners,
            Set<String> excludeSummoners,
            List<String> warnings) {

        /**
         * Evaluates the single authoritative route for a freshly summoned zombie villager.
         *
         * @param entityTypeId registry id of the summoned entity
         * @param exactVanillaZombieVillagerClass true ONLY when {@code entity.getClass() == ZombieVillager.class}
         * @param isAlreadyMca true if the entity is already an MCA villager or MCA zombie villager
         * @param isMobSummoned true when real spawn provenance is {@code MobSpawnType.MOB_SUMMONED}
         * @param summonerTypeId explicit summoner registry id if known, or null/blank if unknown
         * @param mcaOverwriteEnabled MCA's {@code overwriteOriginalZombieVillagers} flag
         * @param mcaDimensionBlacklisted whether MCA's dimension blacklist excludes this level
         * @param mcaTagBlacklisted whether MCA's tag blacklist excludes this entity
         * @param mcaFractionOfVanillaZombies MCA's configured vanilla zombie fraction in [0, 1]
         * @param randomRoll uniform random value in [0, 1) used only when {@code mcaFractionOfVanillaZombies > 0}
         */
        public Decision evaluate(String entityTypeId,
                                 boolean exactVanillaZombieVillagerClass,
                                 boolean isAlreadyMca,
                                 boolean isMobSummoned,
                                 String summonerTypeId,
                                 boolean mcaOverwriteEnabled,
                                 boolean mcaDimensionBlacklisted,
                                 boolean mcaTagBlacklisted,
                                 float mcaFractionOfVanillaZombies,
                                 float randomRoll) {
            if (mode == SummonedZombieVillagerMode.OFF) {
                return Decision.skip("policy_off");
            }
            if (isAlreadyMca) {
                return Decision.skip("already_mca");
            }
            if (!isMobSummoned) {
                return Decision.skip("not_mob_summoned");
            }
            if (!mcaOverwriteEnabled) {
                return Decision.skip("mca_overwrite_disabled");
            }
            if (mcaDimensionBlacklisted) {
                return Decision.skip("mca_dimension_blacklisted");
            }
            if (mcaTagBlacklisted) {
                return Decision.skip("mca_tag_blacklisted");
            }
            String normType = normalizeId(entityTypeId);
            if (normType == null) {
                return Decision.skip("unknown_type");
            }
            if (excludeTypes.contains(normType)) {
                return Decision.skip("excluded_type");
            }
            if (includeTypesSpecified) {
                // Malformed non-empty allowlist leaves includeTypes empty -> fails closed.
                if (!includeTypes.contains(normType)) {
                    return Decision.skip("not_in_include_types");
                }
            } else if (!VANILLA_ZOMBIE_VILLAGER.equals(normType)) {
                return Decision.skip("unverified_type");
            }

            String normSummoner = normalizeId(summonerTypeId);
            if (normSummoner != null && excludeSummoners.contains(normSummoner)) {
                return Decision.skip("excluded_summoner");
            }
            if (includeSummonersSpecified) {
                if (normSummoner == null) {
                    return Decision.skip("unknown_summoner_with_allowlist");
                }
                if (!includeSummoners.contains(normSummoner)) {
                    return Decision.skip("summoner_not_in_allowlist");
                }
            }
            if (mcaFractionOfVanillaZombies > 0.0F && randomRoll < mcaFractionOfVanillaZombies) {
                return Decision.skip("mca_vanilla_fraction_roll");
            }

            if (mode == SummonedZombieVillagerMode.VISUAL_ONLY) {
                return new Decision(Route.VISUAL_BRIDGE, "visual_only_mode");
            }
            if (exactVanillaZombieVillagerClass && VANILLA_ZOMBIE_VILLAGER.equals(normType)) {
                return new Decision(Route.CONVERT_TO_MCA, "auto_vanilla_conversion");
            }
            // Custom subclass or non-vanilla type: keep original actor/AI/UUID intact and bridge visually.
            return new Decision(Route.VISUAL_BRIDGE, "auto_subclass_visual_bridge");
        }
    }

    public static Snapshot current() {
        Snapshot snap = cached;
        if (snap != null) {
            return snap;
        }
        SummonedZombieVillagerMode mode = ConfigAccess.enumValue(
                McaMobCompatConfig.SERVER.summonedZombieVillagersMode, SummonedZombieVillagerMode.AUTO);
        Snapshot compiled = compile(
                mode,
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.summonedZombieVillagersIncludeTypes, List.of())),
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.summonedZombieVillagersExcludeTypes, List.of())),
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.summonedZombieVillagersIncludeSummoners, List.of())),
                copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.summonedZombieVillagersExcludeSummoners, List.of())));
        for (String w : compiled.warnings()) {
            if (WARNED.add(w)) {
                McaMobCompat.LOGGER.warn("[summoned_zombie_villagers] {}", w);
            }
        }
        cached = compiled;
        return compiled;
    }

    public static void invalidate() {
        cached = null;
        WARNED.clear();
    }

    public static Snapshot compile(SummonedZombieVillagerMode mode,
                                   List<String> rawIncludeTypes,
                                   List<String> rawExcludeTypes,
                                   List<String> rawIncludeSummoners,
                                   List<String> rawExcludeSummoners) {
        List<String> warnings = new ArrayList<>();
        boolean hasIncTypes = hasNonBlankEntry(rawIncludeTypes);
        boolean hasIncSummoners = hasNonBlankEntry(rawIncludeSummoners);
        Set<String> incTypes = parseIds("includeTypes", rawIncludeTypes, warnings);
        Set<String> excTypes = parseIds("excludeTypes", rawExcludeTypes, warnings);
        Set<String> incSummoners = parseIds("includeSummoners", rawIncludeSummoners, warnings);
        Set<String> excSummoners = parseIds("excludeSummoners", rawExcludeSummoners, warnings);
        return new Snapshot(
                mode == null ? SummonedZombieVillagerMode.AUTO : mode,
                hasIncTypes,
                Collections.unmodifiableSet(incTypes),
                Collections.unmodifiableSet(excTypes),
                hasIncSummoners,
                Collections.unmodifiableSet(incSummoners),
                Collections.unmodifiableSet(excSummoners),
                List.copyOf(warnings));
    }

    private static boolean hasNonBlankEntry(List<String> raw) {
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

    private static Set<String> parseIds(String field, List<String> raw, List<String> warnings) {
        Set<String> out = new LinkedHashSet<>();
        if (raw == null) {
            return out;
        }
        for (String entry : raw) {
            if (entry == null || entry.isBlank()) {
                continue;
            }
            String norm = normalizeId(entry);
            if (norm == null) {
                warnings.add("Ignored malformed entity id '" + entry.trim() + "' in " + field);
                continue;
            }
            out.add(norm);
        }
        return out;
    }

    public static String normalizeId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        int colon = trimmed.indexOf(':');
        if (colon <= 0 || colon == trimmed.length() - 1 || trimmed.indexOf(':', colon + 1) >= 0) {
            return null;
        }
        String ns = trimmed.substring(0, colon);
        String path = trimmed.substring(colon + 1);
        if (!NS_PATTERN.matcher(ns).matches() || !PATH_PATTERN.matcher(path).matches()) {
            return null;
        }
        return ns + ":" + path;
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
