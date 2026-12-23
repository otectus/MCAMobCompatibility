package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Server-authoritative policy controlling automatic MCA trait generation for newly created
 * Mob Compat character identities.
 *
 * <p>Evaluated once on the server right after MCA's initial spawn finalization (before traits
 * affect gameplay, stats, syncing, saving, or {@code CharacterIdentityCreatedEvent}). Never
 * rerolls rejected traits to fill a quota, never touches established/enlisted/restored identities,
 * and never touches ordinary MCA villagers outside Mob Compat.
 */
public final class TraitPolicy {

    /**
     * Persistent-data marker stamped on every proxy processed by this policy, distinguishing an
     * intentionally empty trait set from legacy uninitialized data.
     */
    public static final String KEY_TRAITS_POLICY_APPLIED = McaMobCompat.MOD_ID + ":traits_policy_applied";

    /** Persistent-data summary of the policy applied when this identity was first generated. */
    public static final String KEY_TRAITS_POLICY_SUMMARY = McaMobCompat.MOD_ID + ":traits_policy_summary";

    private static final Pattern NAMESPACE_PATTERN = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH_PATTERN = Pattern.compile("[a-z0-9/._-]+");

    /** Unambiguous legacy spellings mapped ONLY inside MCA's own namespace. */
    private static final Map<String, String> LEGACY_MCA_ALIASES = Map.of(
            "celiac_disease", "mca:coeliac_disease",
            "mca:celiac_disease", "mca:coeliac_disease",
            "infertility", "mca:infertile",
            "mca:infertility", "mca:infertile",
            "colorblind", "mca:color_blind",
            "mca:colorblind", "mca:color_blind",
            "lefthanded", "mca:left_handed",
            "mca:lefthanded", "mca:left_handed"
    );

    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();
    private static volatile Snapshot cached;

    private TraitPolicy() {
    }

    /** Immutable compiled policy snapshot rebuilt only on config load/reload. */
    public record Snapshot(
            boolean disableAllTraits,
            Set<String> globalBlacklist,
            Set<String> disabledRoles,
            Set<String> disabledTypes,
            Map<String, Set<String>> roleBlacklists,
            Map<String, Set<String>> typeBlacklists,
            List<String> warnings) {

        /** Resolves the effective decision for a newly created character with the given role/type. */
        public Decision evaluate(String adapterRoleId, String entityTypeId) {
            String normalizedRole = normalizeRoleKey(adapterRoleId);
            String normalizedType = normalizeEntityType(entityTypeId);

            boolean disableAll = disableAllTraits
                    || (!normalizedRole.isEmpty() && disabledRoles.contains(normalizedRole))
                    || (!normalizedType.isEmpty() && disabledTypes.contains(normalizedType));

            if (disableAll) {
                String scope = disableAllTraits ? "global"
                        : (!normalizedRole.isEmpty() && disabledRoles.contains(normalizedRole))
                        ? "role:" + normalizedRole
                        : "type:" + normalizedType;
                return new Decision(true, Set.of(), "disable_all(" + scope + ")");
            }

            Set<String> blocked = new LinkedHashSet<>(globalBlacklist);
            if (!normalizedRole.isEmpty()) {
                Set<String> roleSet = roleBlacklists.get(normalizedRole);
                if (roleSet != null) {
                    blocked.addAll(roleSet);
                }
            }
            if (!normalizedType.isEmpty()) {
                Set<String> typeSet = typeBlacklists.get(normalizedType);
                if (typeSet != null) {
                    blocked.addAll(typeSet);
                }
            }
            if (blocked.isEmpty()) {
                return Decision.ALLOW_ALL;
            }
            return new Decision(false, Collections.unmodifiableSet(blocked),
                    "blacklist(" + blocked.size() + ")");
        }
    }

    /** Effective trait filtering decision for one new character creation. */
    public record Decision(boolean disableAll, Set<String> blockedTraits, String summary) {
        public static final Decision ALLOW_ALL = new Decision(false, Set.of(), "default");

        public boolean isBlocked(String canonicalTraitId) {
            if (disableAll) {
                return true;
            }
            if (canonicalTraitId == null || blockedTraits.isEmpty()) {
                return false;
            }
            return blockedTraits.contains(canonicalTraitId.trim().toLowerCase(Locale.ROOT));
        }

        /** Pure filtering helper used by deterministic tests and simulation harnesses. */
        public List<String> filterGenerated(Collection<String> rolledTraits) {
            if (rolledTraits == null || rolledTraits.isEmpty() || disableAll) {
                return List.of();
            }
            if (blockedTraits.isEmpty()) {
                return List.copyOf(rolledTraits);
            }
            List<String> kept = new ArrayList<>(rolledTraits.size());
            for (String trait : rolledTraits) {
                if (trait != null && !isBlocked(trait)) {
                    kept.add(trait);
                }
            }
            return List.copyOf(kept);
        }
    }

    /** Returns the active compiled snapshot, compiling and validating once per config load. */
    public static Snapshot current() {
        Snapshot snap = cached;
        if (snap != null) {
            return snap;
        }
        boolean disableAll = ConfigAccess.bool(McaMobCompatConfig.SERVER.traitsDisableAll, false);
        List<String> blacklist = copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.traitsBlacklist, List.of()));
        List<String> disabledRoles = copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.traitsDisableForRoles, List.of()));
        List<String> disabledTypes = copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.traitsDisableForTypes, List.of()));
        List<String> roleBlacklists = copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.traitsRoleBlacklist, List.of()));
        List<String> typeBlacklists = copyStrings(ConfigAccess.strings(McaMobCompatConfig.SERVER.traitsTypeBlacklist, List.of()));
        Set<String> registered = McaBinding.allRegisteredTraitIds();

        Snapshot compiled = compile(disableAll, blacklist, disabledRoles, disabledTypes,
                roleBlacklists, typeBlacklists, registered);
        for (String warning : compiled.warnings()) {
            if (WARNED.add(warning)) {
                McaMobCompat.LOGGER.warn("[traits] {}", warning);
            }
        }
        cached = compiled;
        return compiled;
    }

    /** Clears the compiled snapshot and per-load warning deduplication set. */
    public static void invalidate() {
        cached = null;
        WARNED.clear();
    }

    /**
     * Applies the server trait policy ONCE to a freshly initialized Mob Compat proxy identity.
     *
     * <p>Does nothing if this proxy was already processed (preserving intentionally empty trait
     * sets and any traits explicitly assigned later).
     */
    public static String applyToNewIdentity(Mob actor, Villager proxy, NativeCharacterAdapter adapter) {
        if (actor == null || proxy == null || proxy.level().isClientSide) {
            return "skipped";
        }
        if (proxy.getPersistentData().getBoolean(KEY_TRAITS_POLICY_APPLIED)) {
            return proxy.getPersistentData().getString(KEY_TRAITS_POLICY_SUMMARY);
        }
        String roleId = adapter == null ? "" : adapter.id().getPath();
        ResourceLocation typeKey = EntityType.getKey(actor.getType());
        String entityTypeId = typeKey == null ? "" : typeKey.toString();
        Decision decision = current().evaluate(roleId, entityTypeId);

        int removed = 0;
        if (McaBinding.canManageTraits()) {
            if (decision.disableAll()) {
                removed = McaBinding.clearAllTraits(proxy);
            } else if (!decision.blockedTraits().isEmpty()) {
                removed = McaBinding.removeTraits(proxy, decision::isBlocked);
            }
        }
        proxy.getPersistentData().putBoolean(KEY_TRAITS_POLICY_APPLIED, true);
        String summary = decision.summary() + (removed > 0 ? ",removed=" + removed : "");
        proxy.getPersistentData().putString(KEY_TRAITS_POLICY_SUMMARY, summary);
        if (removed > 0 || decision.disableAll()) {
            McaMobCompat.debug("Applied trait policy {} to {} ({}, spawn={}): removed {} generated trait(s).",
                    decision.summary(), entityTypeId, actor.getUUID(), SpawnProvenance.describe(actor), removed);
        }
        return summary;
    }

    /** Returns the recorded trait-policy summary for diagnostics, or {@code "legacy/unrecorded"}. */
    public static String appliedSummary(Villager proxy) {
        if (proxy == null || !proxy.getPersistentData().getBoolean(KEY_TRAITS_POLICY_APPLIED)) {
            return "legacy/unrecorded";
        }
        String s = proxy.getPersistentData().getString(KEY_TRAITS_POLICY_SUMMARY);
        return s.isEmpty() ? "default" : s;
    }

    /**
     * Pure compiler used by runtime config loading and deterministic unit tests.
     *
     * @param registeredTraitIds canonical registered trait ids ({@code namespace:path}) from MCA, or
     *                           empty when called before MCA registration (skips availability warnings)
     */
    public static Snapshot compile(
            boolean disableAllTraits,
            List<String> rawGlobalBlacklist,
            List<String> rawDisabledRoles,
            List<String> rawDisabledTypes,
            List<String> rawRoleBlacklists,
            List<String> rawTypeBlacklists,
            Set<String> registeredTraitIds) {
        List<String> warnings = new ArrayList<>();
        Set<String> known = new LinkedHashSet<>();
        if (registeredTraitIds != null) {
            for (String id : registeredTraitIds) {
                if (id != null && !id.isBlank()) {
                    known.add(id.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        Set<String> globalBlacklist = parseTraitList("traitBlacklist", rawGlobalBlacklist, known, warnings);

        Set<String> disabledRoles = new LinkedHashSet<>();
        if (rawDisabledRoles != null) {
            for (String entry : rawDisabledRoles) {
                String role = normalizeRoleKey(entry);
                if (role.isEmpty()) {
                    if (entry != null && !entry.isBlank()) {
                        warnings.add("Ignored invalid role entry '" + entry + "' in disableTraitsForRoles");
                    }
                    continue;
                }
                disabledRoles.add(role);
            }
        }

        Set<String> disabledTypes = new LinkedHashSet<>();
        if (rawDisabledTypes != null) {
            for (String entry : rawDisabledTypes) {
                String type = normalizeEntityType(entry);
                if (type.isEmpty()) {
                    if (entry != null && !entry.isBlank()) {
                        warnings.add("Ignored malformed entity type '" + entry + "' in disableTraitsForTypes");
                    }
                    continue;
                }
                disabledTypes.add(type);
            }
        }

        Map<String, Set<String>> roleBlacklists = new LinkedHashMap<>();
        if (rawRoleBlacklists != null) {
            for (String rule : rawRoleBlacklists) {
                parseScopedRule("roleTraitBlacklist", rule, true, known, roleBlacklists, warnings);
            }
        }

        Map<String, Set<String>> typeBlacklists = new LinkedHashMap<>();
        if (rawTypeBlacklists != null) {
            for (String rule : rawTypeBlacklists) {
                parseScopedRule("typeTraitBlacklist", rule, false, known, typeBlacklists, warnings);
            }
        }

        return new Snapshot(
                disableAllTraits,
                Collections.unmodifiableSet(globalBlacklist),
                Collections.unmodifiableSet(disabledRoles),
                Collections.unmodifiableSet(disabledTypes),
                freezeNested(roleBlacklists),
                freezeNested(typeBlacklists),
                List.copyOf(warnings));
    }

    private static void parseScopedRule(
            String optionName,
            String rule,
            boolean isRole,
            Set<String> known,
            Map<String, Set<String>> target,
            List<String> warnings) {
        if (rule == null || rule.isBlank()) {
            return;
        }
        int eq = rule.indexOf('=');
        if (eq <= 0 || eq == rule.length() - 1) {
            warnings.add("Ignored malformed rule '" + rule + "' in " + optionName
                    + " (expected '<key>=<trait1>,<trait2>')");
            return;
        }
        String rawKey = rule.substring(0, eq).trim();
        String key = isRole ? normalizeRoleKey(rawKey) : normalizeEntityType(rawKey);
        if (key.isEmpty()) {
            warnings.add("Ignored invalid key '" + rawKey + "' in " + optionName);
            return;
        }
        String[] parts = rule.substring(eq + 1).split(",");
        List<String> rawTraits = new ArrayList<>(parts.length);
        for (String p : parts) {
            if (!p.isBlank()) {
                rawTraits.add(p);
            }
        }
        Set<String> parsed = parseTraitList(optionName + "[" + key + "]", rawTraits, known, warnings);
        if (!parsed.isEmpty()) {
            target.computeIfAbsent(key, ignored -> new LinkedHashSet<>()).addAll(parsed);
        }
    }

    private static Set<String> parseTraitList(
            String context,
            List<String> rawEntries,
            Set<String> known,
            List<String> warnings) {
        Set<String> result = new LinkedHashSet<>();
        if (rawEntries == null) {
            return result;
        }
        for (String raw : rawEntries) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String normalized = normalizeTraitId(raw);
            if (normalized == null) {
                warnings.add("Ignored malformed trait id '" + raw.trim() + "' in " + context);
                continue;
            }
            if (!known.isEmpty() && !known.contains(normalized)) {
                warnings.add("Trait id '" + normalized + "' in " + context
                        + " is not registered in this MCA build and will be ignored");
                continue;
            }
            result.add(normalized);
        }
        return result;
    }

    /**
     * Normalizes a trait id string, preserving namespaces, applying unambiguous MCA legacy
     * spellings, and never silently matching a bare id against another mod's namespace.
     */
    public static String normalizeTraitId(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return null;
        }
        String alias = LEGACY_MCA_ALIASES.get(trimmed);
        if (alias != null) {
            return alias;
        }
        int colon = trimmed.indexOf(':');
        if (colon < 0) {
            if (!PATH_PATTERN.matcher(trimmed).matches()) {
                return null;
            }
            return "mca:" + trimmed;
        }
        if (trimmed.indexOf(':', colon + 1) >= 0) {
            return null;
        }
        String ns = trimmed.substring(0, colon);
        String path = trimmed.substring(colon + 1);
        if (ns.isEmpty() || path.isEmpty()
                || !NAMESPACE_PATTERN.matcher(ns).matches()
                || !PATH_PATTERN.matcher(path).matches()) {
            return null;
        }
        return ns + ":" + path;
    }

    static String normalizeRoleKey(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return "";
        }
        int colon = trimmed.indexOf(':');
        if (colon >= 0) {
            String ns = trimmed.substring(0, colon);
            String path = trimmed.substring(colon + 1);
            if (!McaMobCompat.MOD_ID.equals(ns) || path.isEmpty()) {
                return "";
            }
            trimmed = path;
        }
        return PATH_PATTERN.matcher(trimmed).matches() ? trimmed : "";
    }

    static String normalizeEntityType(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        int colon = trimmed.indexOf(':');
        if (colon <= 0 || colon == trimmed.length() - 1 || trimmed.indexOf(':', colon + 1) >= 0) {
            return "";
        }
        String ns = trimmed.substring(0, colon);
        String path = trimmed.substring(colon + 1);
        if (!NAMESPACE_PATTERN.matcher(ns).matches() || !PATH_PATTERN.matcher(path).matches()) {
            return "";
        }
        return ns + ":" + path;
    }

    private static Map<String, Set<String>> freezeNested(Map<String, Set<String>> input) {
        if (input.isEmpty()) {
            return Map.of();
        }
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (Map.Entry<String, Set<String>> e : input.entrySet()) {
            out.put(e.getKey(), Collections.unmodifiableSet(new LinkedHashSet<>(e.getValue())));
        }
        return Collections.unmodifiableMap(out);
    }

    private static List<String> copyStrings(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>(raw.size());
        for (Object item : raw) {
            if (item instanceof String s) {
                result.add(s);
            }
        }
        return result;
    }
}
