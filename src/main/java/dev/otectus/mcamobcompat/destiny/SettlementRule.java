package dev.otectus.mcamobcompat.destiny;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Validated settlement start rule sourced from built-in curated entries or server datapacks
 * ({@code data/<namespace>/mcamobcompat/starts/<path>.json}, schema 1).
 */
public record SettlementRule(
        ResourceLocation id,
        boolean enabled,
        List<String> requires,
        ResourceLocation dimension,
        ResourceLocation structure,
        ResourceLocation structureTag,
        String labelKey,
        String labelFallback,
        String group,
        ArrivalStrategy arrivalStrategy,
        boolean requireDryFloor,
        int maxOffsetBlocks,
        BlockPos anchorOffset,
        String membershipProviderId,
        String expectedFaction,
        boolean allowRandom,
        boolean protectedBlocked,
        String blockedReasonKey,
        Source source,
        String sourceModId) {

    public static final int SUPPORTED_SCHEMA = 1;
    public static final int MAX_OFFSET_CAP = 64;

    public enum Source {
        BUILTIN,
        DATAPACK,
        NATIVE_MCA
    }

    public boolean isTagRule() {
        return structureTag != null;
    }

    public boolean requiresMembership() {
        return membershipProviderId != null && !membershipProviderId.isBlank() && !"none".equals(membershipProviderId);
    }

    /** Validation result for one datapack JSON file with precise field & reason diagnostics. */
    public record ParseResult(SettlementRule rule, String errorField, String errorReason) {
        public boolean ok() {
            return rule != null;
        }

        public static ParseResult success(SettlementRule rule) {
            return new ParseResult(rule, "", "");
        }

        public static ParseResult error(String field, String reason) {
            return new ParseResult(null, field, reason);
        }
    }

    /** Strictly parses and validates one schema-1 datapack settlement start JSON. */
    public static ParseResult parseJson(ResourceLocation ruleId, JsonObject root) {
        if (root == null) {
            return ParseResult.error("$", "Root JSON element must be an object");
        }
        if (!root.has("schema") || !root.get("schema").isJsonPrimitive() || !root.get("schema").getAsJsonPrimitive().isNumber()) {
            return ParseResult.error("schema", "Missing integer 'schema' field (expected " + SUPPORTED_SCHEMA + ")");
        }
        int schema = root.get("schema").getAsInt();
        if (schema != SUPPORTED_SCHEMA) {
            return ParseResult.error("schema", "Unsupported schema version " + schema + " (expected " + SUPPORTED_SCHEMA + ")");
        }

        // Forbid arbitrary script/command/team/class/NBT keys in datapack rules.
        for (String forbidden : List.of("command", "commands", "script", "team", "class", "method", "nbt")) {
            if (root.has(forbidden)) {
                return ParseResult.error(forbidden, "Forbidden field '" + forbidden + "' in settlement start rule");
            }
        }

        boolean enabled = !root.has("enabled") || root.get("enabled").getAsBoolean();

        List<String> requires = new ArrayList<>();
        if (root.has("requires")) {
            if (!root.get("requires").isJsonArray()) {
                return ParseResult.error("requires", "Must be an array of mod ID strings");
            }
            JsonArray arr = root.getAsJsonArray("requires");
            if (arr.size() > 16) {
                return ParseResult.error("requires", "Too many mod requirements (max 16)");
            }
            Set<String> dedup = new LinkedHashSet<>();
            for (JsonElement elem : arr) {
                if (!elem.isJsonPrimitive() || !elem.getAsJsonPrimitive().isString()) {
                    return ParseResult.error("requires", "Every entry must be a mod ID string");
                }
                String mod = elem.getAsString().trim().toLowerCase(Locale.ROOT);
                if (mod.isEmpty() || mod.length() > 64 || !mod.matches("[a-z0-9_\\-]+")) {
                    return ParseResult.error("requires", "Invalid mod ID '" + mod + "'");
                }
                dedup.add(mod);
            }
            requires.addAll(dedup);
        }

        String dimRaw = getString(root, "dimension", "minecraft:overworld");
        ResourceLocation dimension = ResourceLocation.tryParse(dimRaw);
        if (dimension == null) {
            return ParseResult.error("dimension", "Invalid dimension ResourceLocation: '" + dimRaw + "'");
        }

        boolean hasStruct = root.has("structure") && !root.get("structure").isJsonNull();
        boolean hasTag = root.has("structure_tag") && !root.get("structure_tag").isJsonNull();
        if (hasStruct == hasTag) {
            return ParseResult.error("structure", "Must declare exactly one of 'structure' or 'structure_tag'");
        }
        ResourceLocation structure = null;
        ResourceLocation structureTag = null;
        if (hasStruct) {
            String raw = getString(root, "structure", "");
            if (raw.startsWith("#")) {
                return ParseResult.error("structure", "Use 'structure_tag' instead of '#' prefix in 'structure'");
            }
            structure = ResourceLocation.tryParse(raw);
            if (structure == null) {
                return ParseResult.error("structure", "Invalid structure ResourceLocation: '" + raw + "'");
            }
        } else {
            String raw = getString(root, "structure_tag", "");
            if (raw.startsWith("#")) {
                raw = raw.substring(1);
            }
            structureTag = ResourceLocation.tryParse(raw);
            if (structureTag == null) {
                return ParseResult.error("structure_tag", "Invalid structure tag ResourceLocation: '" + raw + "'");
            }
        }

        String labelKey = getString(root, "label", "");
        if (labelKey.isBlank() || labelKey.length() > 160) {
            return ParseResult.error("label", "Missing or oversized translation key 'label'");
        }
        String labelFallback = getString(root, "fallback_label", humanize(structure != null ? structure : structureTag));
        if (labelFallback.length() > 120) {
            labelFallback = labelFallback.substring(0, 120);
        }

        String group = getString(root, "group",
                structure != null ? structure.getNamespace() : structureTag.getNamespace()).trim().toLowerCase(Locale.ROOT);
        if (group.isEmpty() || group.length() > 64) {
            return ParseResult.error("group", "Invalid group identifier");
        }

        ArrivalStrategy strategy = ArrivalStrategy.PUBLIC_PATH;
        boolean requireDryFloor = true;
        int maxOffset = 24;
        BlockPos anchorOffset = BlockPos.ZERO;
        if (root.has("arrival")) {
            if (!root.get("arrival").isJsonObject()) {
                return ParseResult.error("arrival", "Must be a JSON object");
            }
            JsonObject arr = root.getAsJsonObject("arrival");
            String stratRaw = getString(arr, "strategy", "PUBLIC_PATH").toUpperCase(Locale.ROOT);
            try {
                strategy = ArrivalStrategy.valueOf(stratRaw);
            } catch (IllegalArgumentException ex) {
                return ParseResult.error("arrival.strategy", "Unknown arrival strategy '" + stratRaw + "'");
            }
            if (arr.has("require_dry_floor")) {
                requireDryFloor = arr.get("require_dry_floor").getAsBoolean();
            }
            if (arr.has("max_offset_blocks")) {
                maxOffset = arr.get("max_offset_blocks").getAsInt();
                if (maxOffset < 0 || maxOffset > MAX_OFFSET_CAP) {
                    return ParseResult.error("arrival.max_offset_blocks",
                            "Must be in [0, " + MAX_OFFSET_CAP + "], got " + maxOffset);
                }
            }
            if (arr.has("anchor_offset")) {
                if (!arr.get("anchor_offset").isJsonArray() || arr.getAsJsonArray("anchor_offset").size() != 3) {
                    return ParseResult.error("arrival.anchor_offset", "Must be a 3-element integer array [x, y, z]");
                }
                JsonArray off = arr.getAsJsonArray("anchor_offset");
                int ox = off.get(0).getAsInt();
                int oy = off.get(1).getAsInt();
                int oz = off.get(2).getAsInt();
                if (Math.abs(ox) > MAX_OFFSET_CAP || Math.abs(oy) > MAX_OFFSET_CAP || Math.abs(oz) > MAX_OFFSET_CAP) {
                    return ParseResult.error("arrival.anchor_offset",
                            "Anchor offset components must lie within [-" + MAX_OFFSET_CAP + ", " + MAX_OFFSET_CAP + "]");
                }
                anchorOffset = new BlockPos(ox, oy, oz);
            }
        }

        String provider = "none";
        String expectedFaction = "";
        if (root.has("membership")) {
            if (!root.get("membership").isJsonObject()) {
                return ParseResult.error("membership", "Must be a JSON object");
            }
            JsonObject mem = root.getAsJsonObject("membership");
            for (String forbidden : List.of("team", "command", "script", "grant")) {
                if (mem.has(forbidden)) {
                    return ParseResult.error("membership." + forbidden,
                            "Datapacks cannot specify raw '" + forbidden + "'");
                }
            }
            provider = getString(mem, "provider", "none").trim().toLowerCase(Locale.ROOT);
            if (!"none".equals(provider) && !"valarian_conquest".equals(provider)) {
                return ParseResult.error("membership.provider",
                        "Unapproved membership provider '" + provider + "' (allowed: none, valarian_conquest)");
            }
            expectedFaction = getString(mem, "expected_faction", "").trim();
        }

        boolean allowRandom = root.has("allow_random") && root.get("allow_random").getAsBoolean();
        if (!"none".equals(provider)) {
            // Faction starts are never randomly chosen unless server explicitly opts in AND confirms.
            allowRandom = false;
        }

        String sourceMod = !requires.isEmpty() ? requires.get(0)
                : (structure != null ? structure.getNamespace() : structureTag.getNamespace());

        return ParseResult.success(new SettlementRule(
                ruleId, enabled, List.copyOf(requires), dimension, structure, structureTag,
                labelKey, labelFallback, group, strategy, requireDryFloor, maxOffset, anchorOffset,
                provider, expectedFaction, allowRandom, false, "", Source.DATAPACK, sourceMod));
    }

    private static String getString(JsonObject obj, String key, String fallback) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        return obj.get(key).getAsString();
    }

    public static String humanize(ResourceLocation loc) {
        if (loc == null) {
            return "Settlement";
        }
        String path = loc.getPath();
        int slash = path.lastIndexOf('/');
        if (slash >= 0 && slash + 1 < path.length()) {
            path = path.substring(slash + 1);
        }
        String[] parts = path.split("[_\\-]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.length() == 0 ? loc.toString() : sb.toString();
    }
}
