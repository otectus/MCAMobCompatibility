package dev.otectus.mcamobcompat.destiny;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.valarian.ValarianMembershipProvider;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * Curated and datapack-merged catalog of managed and protected settlement starts for MCA Destiny.
 *
 * <p>Security invariants:
 * <ul>
 *   <li>A datapack rule can disable or constrain a built-in destination, or add a new neutral
 *       destination, or opt into an approved faction provider.</li>
 *   <li>A datapack rule can NEVER strip protection from a known faction castle or blocked hostile site,
 *       nor remap a known protected structure to {@code provider: "none"}.</li>
 *   <li>Parse failures on datapack rules never weaken built-in safety guards.</li>
 * </ul>
 */
public final class SettlementCatalog {

    private static final ResourceLocation OVERWORLD = McaMobCompat.location("minecraft", "overworld");

    private static final List<SettlementRule> BUILTINS = buildBuiltins();
    private static final Map<String, SettlementRule> PROTECTED_BLOCKED_BY_KEY = buildProtectedBlockedIndex();
    private static final Map<String, SettlementRule> FACTION_OWNED_BY_KEY = buildFactionOwnedIndex();

    private static final AtomicInteger REVISION = new AtomicInteger(1);
    private static volatile Map<ResourceLocation, SettlementRule> datapackRules = Map.of();
    private static volatile List<String> datapackErrors = List.of();
    private static volatile List<SettlementRule> mergedSnapshot = BUILTINS;

    private SettlementCatalog() {
    }

    private static List<SettlementRule> buildBuiltins() {
        List<SettlementRule> list = new ArrayList<>();

        // --- Valarian Conquest 4.2.2 (Forge 1.20.1 & NeoForge 1.21.1): 7 castles, 8 outposts, 3 neutral sites ---
        for (Map.Entry<String, String> entry : ValarianMembershipProvider.STRUCTURE_FACTIONS.entrySet()) {
            String path = entry.getKey();
            String faction = entry.getValue();
            boolean isCastle = path.endsWith("_castle");
            ResourceLocation struct = McaMobCompat.location(ModIds.VALARIAN_CONQUEST, path);
            list.add(new SettlementRule(
                    McaMobCompat.id("builtin/valarian/" + path),
                    true, List.of(ModIds.VALARIAN_CONQUEST), OVERWORLD, struct, null,
                    "destiny.mcamobcompat.valarian." + path,
                    SettlementRule.humanize(struct),
                    ModIds.VALARIAN_CONQUEST,
                    ArrivalStrategy.ENTRANCE, true, isCastle ? 28 : 20, BlockPos.ZERO,
                    ModIds.VALARIAN_CONQUEST, faction, false, false, "",
                    SettlementRule.Source.BUILTIN, ModIds.VALARIAN_CONQUEST));
        }
        for (String neutralPath : ValarianMembershipProvider.NEUTRAL_STRUCTURES) {
            ResourceLocation struct = McaMobCompat.location(ModIds.VALARIAN_CONQUEST, neutralPath);
            list.add(neutralBuiltin("valarian/" + neutralPath, ModIds.VALARIAN_CONQUEST, struct,
                    ArrivalStrategy.PUBLIC_PATH, true, 20, true));
        }
        for (String banditPath : ValarianMembershipProvider.HOSTILE_STRUCTURES) {
            list.add(blockedBuiltin("valarian/" + banditPath, ModIds.VALARIAN_CONQUEST,
                    McaMobCompat.location(ModIds.VALARIAN_CONQUEST, banditPath),
                    "message.mcamobcompat.starts.blocked.hostile_bandits"));
        }

        // --- Ribbits (Forge 1.20.1 & NeoForge 1.21.1; Guard Ribbits populates same structure -> deduplicated) ---
        list.add(neutralBuiltin("ribbits/ribbit_village", ModIds.RIBBITS,
                McaMobCompat.location(ModIds.RIBBITS, "ribbit_village"),
                ArrivalStrategy.PUBLIC_PATH, true, 24, true));

        // --- Kobolds! (Forge: kobold_den + kobold_den_pirate; NeoForge: kobold_den) ---
        list.add(neutralBuiltin("kobolds/kobold_den", ModIds.KOBOLDS,
                McaMobCompat.location(ModIds.KOBOLDS, "kobold_den"),
                ArrivalStrategy.ENTRANCE, true, 24, true));
        list.add(neutralBuiltin("kobolds/kobold_den_pirate", ModIds.KOBOLDS,
                McaMobCompat.location(ModIds.KOBOLDS, "kobold_den_pirate"),
                ArrivalStrategy.ENTRANCE, true, 24, false));

        // --- Dwarf's Tyranny (living colony included; undead abandoned_village blocked) ---
        list.add(neutralBuiltin("dwarfs_tyranny/village", ModIds.DWARFS_TYRANNY,
                McaMobCompat.location(ModIds.DWARFS_TYRANNY, "village"),
                ArrivalStrategy.PUBLIC_PATH, true, 24, true));
        list.add(blockedBuiltin("dwarfs_tyranny/abandoned_village", ModIds.DWARFS_TYRANNY,
                McaMobCompat.location(ModIds.DWARFS_TYRANNY, "abandoned_village"),
                "message.mcamobcompat.starts.blocked.undead_site"));

        // --- Goblin's Tyranny (peaceful trader caravan included; hostile camps with spawners/traps blocked) ---
        list.add(neutralBuiltin("goblins_tyranny/goblins_caravan", ModIds.GOBLINS_TYRANNY,
                McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "goblins_caravan"),
                ArrivalStrategy.PUBLIC_PATH, true, 20, true));
        list.add(blockedBuiltin("goblins_tyranny/goblinscamp", ModIds.GOBLINS_TYRANNY,
                McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "goblinscamp"),
                "message.mcamobcompat.starts.blocked.hostile_camp"));
        list.add(blockedBuiltin("goblins_tyranny/goblins_spot", ModIds.GOBLINS_TYRANNY,
                McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "goblins_spot"),
                "message.mcamobcompat.starts.blocked.hostile_camp"));

        // --- Realm RPG: Sea Dwellers (NeoForge 1.0.2 has 5 structures; Forge 2.9.9 has 0 -> filtered by registry) ---
        for (String sd : List.of("seadwellers", "collector_seadwellers", "axolotl_seadwellers", "ice_seadwellers")) {
            list.add(neutralBuiltin("seadwellers/" + sd, ModIds.SEA_DWELLERS,
                    McaMobCompat.location(ModIds.SEA_DWELLERS, sd),
                    ArrivalStrategy.ENTRANCE, false, 28, false));
        }
        list.add(blockedBuiltin("seadwellers/dragon_seadwellers", ModIds.SEA_DWELLERS,
                McaMobCompat.location(ModIds.SEA_DWELLERS, "dragon_seadwellers"),
                "message.mcamobcompat.starts.blocked.hazard_site"));

        // --- Millager: Village Defenders (inhabited command post included; ruined/lava/TNT/floating sites blocked) ---
        list.add(neutralBuiltin("millager/command_post", ModIds.MILLAGER,
                McaMobCompat.location(ModIds.MILLAGER, "command_post"),
                ArrivalStrategy.ENTRANCE, true, 20, true));
        list.add(blockedBuiltin("millager/ruined_command_post", ModIds.MILLAGER,
                McaMobCompat.location(ModIds.MILLAGER, "ruined_command_post"),
                "message.mcamobcompat.starts.blocked.ruin"));
        list.add(blockedBuiltin("millager/strong_room", ModIds.MILLAGER,
                McaMobCompat.location(ModIds.MILLAGER, "strong_room"),
                "message.mcamobcompat.starts.blocked.hazard_site"));
        list.add(blockedBuiltin("millager/trading_hall", ModIds.MILLAGER,
                McaMobCompat.location(ModIds.MILLAGER, "trading_hall"),
                "message.mcamobcompat.starts.blocked.hazard_site"));
        list.add(blockedBuiltin("millager/floating_island", ModIds.MILLAGER,
                McaMobCompat.location(ModIds.MILLAGER, "floating_island"),
                "message.mcamobcompat.starts.blocked.hazard_site"));

        // --- Tensura: Reincarnated 2.0.1.5 (NeoForge 1.21.1) ---
        list.add(neutralBuiltin("tensura/dwarf_village", ModIds.TENSURA,
                McaMobCompat.location(ModIds.TENSURA, "villages/dwarf_village"),
                ArrivalStrategy.PUBLIC_PATH, true, 28, true));
        for (String wood : List.of("oak", "birch", "spruce", "acacia", "jungle", "palm")) {
            list.add(neutralBuiltin("tensura/goblin_village_" + wood, ModIds.TENSURA,
                    McaMobCompat.location(ModIds.TENSURA, "villages/goblin_village/" + wood),
                    ArrivalStrategy.PUBLIC_PATH, true, 24, true));
        }
        list.add(neutralBuiltin("tensura/lizardmen_tower_short", ModIds.TENSURA,
                McaMobCompat.location(ModIds.TENSURA, "villages/lizardmen_village/tower_short"),
                ArrivalStrategy.ENTRANCE, true, 24, false));
        list.add(neutralBuiltin("tensura/lizardmen_tower_tall", ModIds.TENSURA,
                McaMobCompat.location(ModIds.TENSURA, "villages/lizardmen_village/tower_tall"),
                ArrivalStrategy.ENTRANCE, true, 24, false));
        list.add(blockedBuiltin("tensura/lizardmen_underground", ModIds.TENSURA,
                McaMobCompat.location(ModIds.TENSURA, "villages/lizardmen_village/underground"),
                "message.mcamobcompat.starts.blocked.hazard_site"));
        for (String bossOrRuin : List.of(
                "labyrinth/labyrinth_tree", "hell/hell_gate",
                "charybdis_cave/desert", "charybdis_cave/ice", "charybdis_cave/mesa", "charybdis_cave/plains",
                "nests/black_spider", "nests/giant_ant")) {
            list.add(blockedBuiltin("tensura/" + bossOrRuin.replace('/', '_'), ModIds.TENSURA,
                    McaMobCompat.location(ModIds.TENSURA, bossOrRuin),
                    "message.mcamobcompat.starts.blocked.boss_arena"));
        }

        return List.copyOf(list);
    }

    private static SettlementRule neutralBuiltin(String idPath, String modId, ResourceLocation struct,
                                                 ArrivalStrategy strategy, boolean dryFloor,
                                                 int maxOffset, boolean allowRandom) {
        return new SettlementRule(
                McaMobCompat.id("builtin/" + idPath),
                true, List.of(modId), OVERWORLD, struct, null,
                "destiny.mcamobcompat." + idPath.replace('/', '.'),
                SettlementRule.humanize(struct),
                modId, strategy, dryFloor, maxOffset, BlockPos.ZERO,
                "none", "", allowRandom, false, "",
                SettlementRule.Source.BUILTIN, modId);
    }

    private static SettlementRule blockedBuiltin(String idPath, String modId, ResourceLocation struct,
                                                 String reasonKey) {
        return new SettlementRule(
                McaMobCompat.id("builtin/blocked/" + idPath),
                false, List.of(modId), OVERWORLD, struct, null,
                "destiny.mcamobcompat." + idPath.replace('/', '.'),
                SettlementRule.humanize(struct),
                modId, ArrivalStrategy.ENTRANCE, true, 16, BlockPos.ZERO,
                "none", "", false, true, reasonKey,
                SettlementRule.Source.BUILTIN, modId);
    }

    private static Map<String, SettlementRule> buildProtectedBlockedIndex() {
        Map<String, SettlementRule> map = new LinkedHashMap<>();
        for (SettlementRule r : BUILTINS) {
            if (r.protectedBlocked() && r.structure() != null) {
                map.put(key(r.dimension(), r.structure()), r);
            }
        }
        return Map.copyOf(map);
    }

    private static Map<String, SettlementRule> buildFactionOwnedIndex() {
        Map<String, SettlementRule> map = new LinkedHashMap<>();
        for (SettlementRule r : BUILTINS) {
            if (r.requiresMembership() && r.structure() != null) {
                map.put(key(r.dimension(), r.structure()), r);
            }
        }
        return Map.copyOf(map);
    }

    public static String key(ResourceLocation dimension, ResourceLocation structure) {
        return (dimension == null ? OVERWORLD : dimension) + "|" + structure;
    }

    /** Publishes validated datapack rules atomically and advances catalog revision. */
    public static synchronized void publishDatapackRules(Map<ResourceLocation, SettlementRule> loaded,
                                                         List<String> errors) {
        List<String> allErrors = new ArrayList<>(errors == null ? List.of() : errors);
        Map<ResourceLocation, SettlementRule> accepted = new LinkedHashMap<>();
        if (loaded != null) {
            for (Map.Entry<ResourceLocation, SettlementRule> e : loaded.entrySet()) {
                SettlementRule rule = e.getValue();
                String violation = validateSecurityInvariants(rule);
                if (violation != null) {
                    allErrors.add(rule.id() + ": " + violation);
                    continue;
                }
                accepted.put(e.getKey(), rule);
            }
        }
        datapackRules = Collections.unmodifiableMap(accepted);
        datapackErrors = List.copyOf(allErrors);
        mergedSnapshot = rebuildMerged(accepted);
        REVISION.incrementAndGet();
    }

    /** Bumps catalog revision on config reload (invalidating uncommitted offers). */
    public static int bumpRevision() {
        return REVISION.incrementAndGet();
    }

    public static int revision() {
        return REVISION.get();
    }

    public static List<String> datapackErrors() {
        return datapackErrors;
    }

    public static List<SettlementRule> builtins() {
        return BUILTINS;
    }

    public static List<SettlementRule> allMergedRules() {
        return mergedSnapshot;
    }

    /**
     * Enforces §9.3 fail-closed security invariants: a datapack rule cannot unprotect a blocked hostile site,
     * strip faction membership from a known Valarian castle/outpost, or attach a faction provider to a non-owned structure.
     */
    public static String validateSecurityInvariants(SettlementRule rule) {
        if (rule == null) {
            return "Null rule";
        }
        if (rule.structure() != null) {
            String k = key(rule.dimension(), rule.structure());
            if (PROTECTED_BLOCKED_BY_KEY.containsKey(k) && rule.enabled()) {
                return "Cannot enable known unsafe/protected structure '" + rule.structure() + "'";
            }
            SettlementRule factionRule = FACTION_OWNED_BY_KEY.get(k);
            if (factionRule != null && rule.enabled()) {
                if (!factionRule.membershipProviderId().equals(rule.membershipProviderId())) {
                    return "Cannot remap protected faction structure '" + rule.structure()
                            + "' away from provider '" + factionRule.membershipProviderId() + "'";
                }
                if (!rule.expectedFaction().isEmpty()
                        && !factionRule.expectedFaction().equalsIgnoreCase(rule.expectedFaction())) {
                    return "Cannot remap protected faction structure '" + rule.structure()
                            + "' from faction '" + factionRule.expectedFaction()
                            + "' to '" + rule.expectedFaction() + "'";
                }
            }
            if (rule.requiresMembership() && ModIds.VALARIAN_CONQUEST.equals(rule.membershipProviderId())
                    && !ValarianMembershipProvider.INSTANCE.ownsStructure(rule.structure())) {
                return "Cannot attach Valarian citizenship provider to non-Valarian structure '"
                        + rule.structure() + "'";
            }
        }
        return null;
    }

    private static List<SettlementRule> rebuildMerged(Map<ResourceLocation, SettlementRule> packRules) {
        // Datapack rules may override a built-in by exact ID or by (dimension, structure) key
        // (preserving protected invariants).
        Map<ResourceLocation, SettlementRule> byId = new LinkedHashMap<>();
        for (SettlementRule b : BUILTINS) {
            byId.put(b.id(), b);
        }
        Map<String, SettlementRule> byKey = new LinkedHashMap<>();
        for (SettlementRule b : BUILTINS) {
            if (b.structure() != null) {
                byKey.put(key(b.dimension(), b.structure()), b);
            }
        }
        for (SettlementRule p : packRules.values()) {
            byId.put(p.id(), p);
            if (p.structure() != null) {
                String k = key(p.dimension(), p.structure());
                SettlementRule prev = byKey.get(k);
                if (prev != null && !prev.id().equals(p.id())) {
                    // Replace built-in entry with datapack override for that exact structure.
                    byId.remove(prev.id());
                }
                byKey.put(k, p);
            }
        }
        return List.copyOf(byId.values());
    }

    /** Finds a matching managed or protected rule for a concrete (dimension, structureId). */
    public static Optional<SettlementRule> findRule(ResourceLocation dimension, ResourceLocation structureId) {
        if (structureId == null) {
            return Optional.empty();
        }
        ResourceLocation dim = dimension == null ? OVERWORLD : dimension;
        String targetKey = key(dim, structureId);
        // Always check hard-blocked protected structures first (fail-closed).
        SettlementRule blocked = PROTECTED_BLOCKED_BY_KEY.get(targetKey);
        if (blocked != null) {
            return Optional.of(blocked);
        }
        for (SettlementRule rule : mergedSnapshot) {
            if (rule.structure() != null && rule.structure().equals(structureId)
                    && rule.dimension().equals(dim)) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    /** Whether a structure is managed or safety-protected (even if referenced directly via MCA config/auto-discovery). */
    public static boolean isManagedOrProtected(ResourceLocation dimension, ResourceLocation structureId) {
        return findRule(dimension, structureId).isPresent();
    }

    /** Pure config filter check (unit-testable). */
    public static boolean passesConfigFilters(SettlementRule rule,
                                              SettlementStartMode mode,
                                              Collection<String> includeProviders,
                                              Collection<String> excludeProviders,
                                              Collection<String> includeStructures,
                                              Collection<String> excludeStructures) {
        if (rule == null || !rule.enabled() || rule.protectedBlocked()) {
            return false;
        }
        if (mode == SettlementStartMode.PROTECT_EXISTING) {
            return false;
        }
        String provider = rule.sourceModId() == null ? "" : rule.sourceModId().toLowerCase(Locale.ROOT);
        String structStr = rule.structure() != null ? rule.structure().toString().toLowerCase(Locale.ROOT)
                : (rule.structureTag() != null ? "#" + rule.structureTag().toString().toLowerCase(Locale.ROOT) : "");

        // Exclusions always win.
        if (containsIgnoreCase(excludeProviders, provider) || containsIgnoreCase(excludeStructures, structStr)) {
            return false;
        }
        boolean hasIncProv = includeProviders != null && !includeProviders.isEmpty();
        boolean hasIncStruct = includeStructures != null && !includeStructures.isEmpty();
        if (mode == SettlementStartMode.ALLOWLIST && !hasIncProv && !hasIncStruct) {
            return false;
        }
        if (hasIncProv && !containsIgnoreCase(includeProviders, provider)) {
            return false;
        }
        if (hasIncStruct && !containsIgnoreCase(includeStructures, structStr)) {
            return false;
        }
        return true;
    }

    /** Resolves active managed rules for the current server configuration, loaded mods, and registry presence. */
    public static List<SettlementRule> activeRules(Predicate<String> modLoaded,
                                                   Predicate<ResourceLocation> structureExists,
                                                   Predicate<ResourceLocation> dimensionExists) {
        if (!isModuleEnabled()) {
            return List.of();
        }
        SettlementStartMode mode = ConfigAccess.enumValue(McaMobCompatConfig.SERVER.settlementStartsMode,
                SettlementStartMode.CURATED);
        List<String> incProv = cleanStrings(ConfigAccess.strings(
                McaMobCompatConfig.SERVER.settlementStartsIncludeProviders, List.of()));
        List<String> excProv = cleanStrings(ConfigAccess.strings(
                McaMobCompatConfig.SERVER.settlementStartsExcludeProviders, List.of()));
        List<String> incStruct = cleanStrings(ConfigAccess.strings(
                McaMobCompatConfig.SERVER.settlementStartsIncludeStructures, List.of()));
        List<String> excStruct = cleanStrings(ConfigAccess.strings(
                McaMobCompatConfig.SERVER.settlementStartsExcludeStructures, List.of()));

        List<SettlementRule> result = new ArrayList<>();
        Set<String> seenKeys = new LinkedHashSet<>();
        for (SettlementRule rule : mergedSnapshot) {
            if (!passesConfigFilters(rule, mode, incProv, excProv, incStruct, excStruct)) {
                continue;
            }
            if (!allModsLoaded(rule.requires(), modLoaded)) {
                continue;
            }
            if (dimensionExists != null && !dimensionExists.test(rule.dimension())) {
                continue;
            }
            if (rule.structure() != null) {
                if (structureExists != null && !structureExists.test(rule.structure())) {
                    continue;
                }
                String dedupKey = key(rule.dimension(), rule.structure());
                if (!seenKeys.add(dedupKey)) {
                    continue;
                }
            }
            result.add(rule);
        }
        return result;
    }

    public static boolean isModuleEnabled() {
        return ConfigAccess.bool(McaMobCompatConfig.COMMON.settlementStartsModule, true);
    }

    public static Optional<FactionMembershipProvider> provider(String providerId) {
        if (ModIds.VALARIAN_CONQUEST.equals(providerId)) {
            return Optional.of(ValarianMembershipProvider.INSTANCE);
        }
        return Optional.empty();
    }

    /** Readable mod name for Destiny UI source badges. */
    public static String readableModName(String modId) {
        if (modId == null || modId.isBlank() || "minecraft".equals(modId)) {
            return "Minecraft";
        }
        return switch (modId) {
            case ModIds.VALARIAN_CONQUEST -> "Valarian Conquest";
            case ModIds.RIBBITS -> "Ribbits";
            case ModIds.GUARD_RIBBITS -> "Guard Ribbits";
            case ModIds.KOBOLDS -> "Kobolds!";
            case ModIds.DWARFS_TYRANNY -> "Dwarf's Tyranny";
            case ModIds.GOBLINS_TYRANNY -> "Goblin's Tyranny";
            case ModIds.SEA_DWELLERS -> "Realm RPG: Sea Dwellers";
            case ModIds.MILLAGER -> "Millager";
            case ModIds.TENSURA -> "Tensura: Reincarnated";
            case ModIds.FANTASY_KNIGHTS -> "Fantasy Knights & Factions";
            case "mca" -> "MCA Reborn";
            default -> {
                for (var module : ModIntegrations.modules()) {
                    if (modId.equals(module.modId()) || modId.equals(module.namespace())) {
                        yield module.displayName();
                    }
                }
                yield SettlementRule.humanize(McaMobCompat.location("mod", modId));
            }
        };
    }

    private static boolean allModsLoaded(List<String> reqs, Predicate<String> modLoaded) {
        if (reqs == null || reqs.isEmpty() || modLoaded == null) {
            return true;
        }
        for (String r : reqs) {
            if ("minecraft".equals(r)) continue;
            if (!modLoaded.test(r)) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsIgnoreCase(Collection<String> values, String needle) {
        if (values == null || values.isEmpty() || needle == null || needle.isEmpty()) {
            return false;
        }
        for (String v : values) {
            if (v != null && v.trim().equalsIgnoreCase(needle)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> cleanStrings(List<? extends String> list) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        List<String> clean = new ArrayList<>(list.size());
        for (String s : list) {
            if (s != null && !s.isBlank()) {
                clean.add(s.trim());
            }
        }
        return clean;
    }
}
