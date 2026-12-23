package dev.otectus.mcamobcompat.integration.valarian;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.destiny.FactionMembershipProvider;
import dev.otectus.mcamobcompat.destiny.SettlementStartRecord;
import dev.otectus.mcamobcompat.destiny.ValarianStartCost;
import dev.otectus.mcamobcompat.destiny.ValarianStartMode;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Authoritative faction membership provider for Valarian Conquest 4.2.2 (Forge 1.20.1 &amp; NeoForge 1.21.1).
 *
 * <p>Verified directly from {@code SetTeamsAtStartProcedureProcedure}, {@code PlayerStartTeamProcedure},
 * all thirteen {@code *CitizenshipProcedureProcedure} classes, {@code ValarianConquestModTrades}, and
 * {@code SoldierEntity} / {@code ArcherEntity} / siege targeting predicates:
 * <ul>
 *   <li>Newly logged-in players are placed onto scoreboard team {@code "Neutral"} by Valarian Conquest;
 *       both teamless ({@code ""}) and {@code "Neutral"} represent an unaligned newcomer.</li>
 *   <li>Native citizenship transitions call {@code Scoreboard#addPlayerToTeam(playerName, factionTeam)}
 *       and write no extra player NBT, rank, coronet, or NPC ownership.</li>
 *   <li>Native citizenship scroll cost is 25 {@code minecraft:gold_ingot} for kingdom factions and
 *       5 {@code minecraft:emerald} for {@code Nomads}.</li>
 *   <li>Any non-Valarian scoreboard team belongs to another mod and is strictly preserved, never overwritten.</li>
 * </ul>
 */
public final class ValarianMembershipProvider implements FactionMembershipProvider {

    public static final ValarianMembershipProvider INSTANCE = new ValarianMembershipProvider();

    public static final String TEAM_NEUTRAL = "Neutral";
    public static final String TEAM_BANDITS = "Bandits";
    public static final String TEAM_UNDEAD = "Undead";

    /** All 13 verified joinable Valarian Conquest 4.2.2 faction scoreboard team names. */
    public static final Set<String> JOINABLE_FACTIONS = Set.of(
            "Valarians", "Bohemians", "Caladrians", "Numerians", "Burgundians",
            "Galicians", "Visgothians", "Lancastians", "Orleanians", "Templars",
            "Hospitallers", "Barathians", "Nomads");

    /** All Valarian Conquest scoreboard teams created by {@code SetTeamsAtStartProcedureProcedure}. */
    public static final Set<String> ALL_VALARIAN_TEAMS = Set.of(
            "Valarians", "Bohemians", "Caladrians", "Numerians", "Burgundians",
            "Galicians", "Visgothians", "Lancastians", "Orleanians", "Templars",
            "Hospitallers", "Barathians", "Nomads", TEAM_NEUTRAL, TEAM_BANDITS, TEAM_UNDEAD);

    /** Verified static structure path -> controlling Valarian faction team name. */
    public static final Map<String, String> STRUCTURE_FACTIONS = buildStructureFactions();

    /** Verified neutral Valarian structures requiring no faction change. */
    public static final Set<String> NEUTRAL_STRUCTURES = Set.of(
            "neutral_outpost", "neutral_tent_camp", "neutral_tent_camp_2");

    /** Verified hostile unjoinable Valarian bandit sites (always excluded / blocked). */
    public static final Set<String> HOSTILE_STRUCTURES = Set.of(
            "bandit_camp", "bandit_ruins", "bandit_ruins_2");

    private static final int KINGDOM_GOLD_COST = 25;
    private static final int NOMAD_EMERALD_COST = 5;
    private static final double VERIFY_DEFENDER_RADIUS = 48.0D;

    private ValarianMembershipProvider() {
    }

    private static Map<String, String> buildStructureFactions() {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("barathian_castle", "Barathians");
        map.put("barathian_outpost", "Barathians");
        map.put("bohemian_outpost", "Bohemians");
        map.put("burgundian_castle", "Burgundians");
        map.put("burgundian_outpost", "Burgundians");
        map.put("hospitaller_castle", "Hospitallers");
        map.put("hospitaller_outpost", "Hospitallers");
        map.put("orleanian_castle", "Orleanians");
        map.put("orleanian_outpost", "Orleanians");
        map.put("templar_castle", "Templars");
        map.put("templar_outpost", "Templars");
        map.put("valarian_castle", "Valarians");
        map.put("valarian_outpost", "Valarians");
        map.put("visgothian_castle", "Visgothians");
        map.put("visgothian_outpost", "Visgothians");
        return Map.copyOf(map);
    }

    @Override
    public String providerId() {
        return ModIds.VALARIAN_CONQUEST;
    }

    @Override
    public String displayName() {
        return "Valarian Conquest";
    }

    @Override
    public boolean isAvailable() {
        return ModIntegrations.valarianConquest().isActive()
                && ValarianConquestReflection.bindingProblem().isEmpty();
    }

    @Override
    public Optional<String> unavailableReason() {
        if (!ModIntegrations.valarianConquest().isPresent()) {
            return Optional.of("Valarian Conquest is not installed");
        }
        if (!ModIntegrations.valarianConquest().isEnabled()) {
            return Optional.of("Valarian Conquest module is disabled in common config");
        }
        return ValarianConquestReflection.bindingProblem();
    }

    @Override
    public boolean ownsStructure(ResourceLocation structureId) {
        if (structureId == null || !ModIds.VALARIAN_CONQUEST.equals(structureId.getNamespace())) {
            return false;
        }
        String path = structureId.getPath();
        return STRUCTURE_FACTIONS.containsKey(path) || HOSTILE_STRUCTURES.contains(path);
    }

    @Override
    public Optional<String> staticFaction(ResourceLocation structureId) {
        if (structureId == null || !ModIds.VALARIAN_CONQUEST.equals(structureId.getNamespace())) {
            return Optional.empty();
        }
        return Optional.ofNullable(STRUCTURE_FACTIONS.get(structureId.getPath()));
    }

    /** Pure classification of a player's scoreboard team name. */
    public static PlayerMembership classifyTeam(String teamName) {
        String clean = teamName == null ? "" : teamName.trim();
        if (clean.isEmpty() || TEAM_NEUTRAL.equals(clean)) {
            return new PlayerMembership(MembershipKind.UNALIGNED, clean, "team:" + clean);
        }
        if (JOINABLE_FACTIONS.contains(clean)) {
            return new PlayerMembership(MembershipKind.MEMBER, clean, "team:" + clean);
        }
        if (TEAM_BANDITS.equals(clean) || TEAM_UNDEAD.equals(clean)) {
            return new PlayerMembership(MembershipKind.HOSTILE_FACTION, clean, "team:" + clean);
        }
        return new PlayerMembership(MembershipKind.EXTERNAL_TEAM, clean, "external:" + clean);
    }

    /** Pure policy evaluation for unit testing and server previews alike. */
    public static MembershipPreview evaluatePreview(boolean providerAvailable,
                                                    ValarianStartMode mode,
                                                    ValarianStartCost costMode,
                                                    List<String> allowedFactions,
                                                    List<String> deniedFactions,
                                                    PlayerMembership membership,
                                                    String targetFaction,
                                                    boolean firstStartEligible,
                                                    boolean canAffordNativeCost) {
        if (!providerAvailable) {
            return new MembershipPreview(PreviewOutcome.UNAVAILABLE, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.unavailable",
                    "Valarian Conquest membership provider is disabled or unavailable");
        }
        if (targetFaction == null || !JOINABLE_FACTIONS.contains(targetFaction)) {
            return new MembershipPreview(PreviewOutcome.UNCERTAIN, "", "",
                    false, "", "message.mcamobcompat.starts.valarian.unknown_faction",
                    "Unverified or hostile faction: " + targetFaction);
        }
        if (mode == ValarianStartMode.DISABLED) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_POLICY, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.disabled",
                    "Valarian faction starts are disabled by server config");
        }
        if (!isFactionAllowedByLists(targetFaction, allowedFactions, deniedFactions)) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_POLICY, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.faction_disallowed",
                    "Faction is excluded by server allow/deny list");
        }
        if (membership.kind() == MembershipKind.MEMBER && targetFaction.equals(membership.teamName())) {
            return new MembershipPreview(PreviewOutcome.ALREADY_CITIZEN, targetFaction, targetFaction,
                    false, "", "", "Already a verified citizen of " + targetFaction);
        }
        if (membership.kind() == MembershipKind.MEMBER) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_CONFLICT, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.rival_faction",
                    "Player already belongs to faction " + membership.teamName());
        }
        if (membership.kind() == MembershipKind.HOSTILE_FACTION) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_CONFLICT, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.hostile_standing",
                    "Player belongs to hostile team " + membership.teamName());
        }
        if (membership.kind() == MembershipKind.EXTERNAL_TEAM) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_CONFLICT, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.external_team",
                    "Player belongs to non-Valarian scoreboard team " + membership.teamName());
        }
        // Player is UNALIGNED ("" or "Neutral").
        if (mode == ValarianStartMode.MEMBERS_ONLY) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_POLICY, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.members_only",
                    "Server requires existing citizenship for Valarian starts");
        }
        if (!firstStartEligible) {
            return new MembershipPreview(PreviewOutcome.BLOCKED_NOT_FIRST_START, targetFaction, targetFaction,
                    false, "", "message.mcamobcompat.starts.valarian.already_used",
                    "Starter citizenship is only granted on an initial first-time Destiny start");
        }
        String costLabel = nativeCostSummary(targetFaction);
        if (costMode == ValarianStartCost.NATIVE_COST) {
            if (!canAffordNativeCost) {
                return new MembershipPreview(PreviewOutcome.BLOCKED_FUNDS, targetFaction, targetFaction,
                        false, costLabel, "message.mcamobcompat.starts.valarian.insufficient_funds",
                        "Requires " + costLabel);
            }
            return new MembershipPreview(PreviewOutcome.MAY_JOIN_PAID, targetFaction, targetFaction,
                    true, costLabel, "", "Join " + targetFaction + " for " + costLabel);
        }
        return new MembershipPreview(PreviewOutcome.MAY_JOIN_FREE, targetFaction, targetFaction,
                true, "Free starter citizenship (waives " + costLabel + ")", "",
                "Ordinary starter citizenship in " + targetFaction);
    }

    public static boolean isFactionAllowedByLists(String faction, List<String> allowed, List<String> denied) {
        if (faction == null || faction.isBlank()) {
            return false;
        }
        if (denied != null) {
            for (String d : denied) {
                if (d != null && d.trim().equalsIgnoreCase(faction)) {
                    return false;
                }
            }
        }
        if (allowed == null || allowed.isEmpty()) {
            return true;
        }
        for (String a : allowed) {
            if (a != null && a.trim().equalsIgnoreCase(faction)) {
                return true;
            }
        }
        return false;
    }

    public static String nativeCostSummary(String factionId) {
        return "Nomads".equals(factionId)
                ? NOMAD_EMERALD_COST + " Emeralds"
                : KINGDOM_GOLD_COST + " Gold Ingots";
    }

    public static Item nativeCostItem(String factionId) {
        return "Nomads".equals(factionId) ? Items.EMERALD : Items.GOLD_INGOT;
    }

    public static int nativeCostAmount(String factionId) {
        return "Nomads".equals(factionId) ? NOMAD_EMERALD_COST : KINGDOM_GOLD_COST;
    }

    @Override
    public OwnerResolution resolveOwner(ServerLevel level, StructureStart start, ResourceLocation structureId,
                                        BlockPos center) {
        if (structureId == null || !ModIds.VALARIAN_CONQUEST.equals(structureId.getNamespace())) {
            return OwnerResolution.unavailable("Not a Valarian Conquest structure");
        }
        String path = structureId.getPath();
        if (HOSTILE_STRUCTURES.contains(path)) {
            return OwnerResolution.hostile(TEAM_BANDITS, "Hostile bandit site (" + structureId + ")");
        }
        if (NEUTRAL_STRUCTURES.contains(path)) {
            return OwnerResolution.neutral("Neutral Valarian settlement (" + structureId + ")");
        }
        String staticTeam = STRUCTURE_FACTIONS.get(path);
        if (staticTeam == null) {
            return OwnerResolution.ambiguous("Unmapped Valarian structure: " + structureId);
        }
        if (!isAvailable()) {
            return OwnerResolution.unavailable(unavailableReason().orElse("Valarian provider unavailable"));
        }

        // Dynamic live ownership check inside the loaded structure bounding box (handles conquered castles).
        if (level != null && start != null && start.isValid()) {
            BoundingBox bb = start.getBoundingBox();
            AABB box = new AABB(bb.minX() - 4, bb.minY() - 2, bb.minZ() - 4,
                    bb.maxX() + 5, bb.maxY() + 8, bb.maxZ() + 5);
            if (level.isLoaded(center)) {
                Map<String, Integer> factionCounts = new HashMap<>();
                int banditCount = 0;
                for (Mob mob : level.getEntitiesOfClass(Mob.class, box, Mob::isAlive)) {
                    ResourceLocation eid = EntityType.getKey(mob.getType());
                    if (eid == null || !ModIds.VALARIAN_CONQUEST.equals(eid.getNamespace())) {
                        continue;
                    }
                    if (!ValarianConquestAdapter.SOLDIER.equals(eid.getPath())
                            && !ValarianConquestAdapter.ARCHER.equals(eid.getPath())) {
                        continue;
                    }
                    String team = ValarianConquestReflection.teamName(mob);
                    if (TEAM_BANDITS.equals(team) || TEAM_UNDEAD.equals(team)) {
                        banditCount++;
                    } else if (JOINABLE_FACTIONS.contains(team)) {
                        factionCounts.merge(team, 1, Integer::sum);
                    }
                }
                if (banditCount > 0 && factionCounts.isEmpty()) {
                    return OwnerResolution.hostile(TEAM_BANDITS, "Occupied by hostile bandits");
                }
                if (factionCounts.size() > 1) {
                    return OwnerResolution.ambiguous("Contested between multiple factions: " + factionCounts.keySet());
                }
                if (factionCounts.size() == 1) {
                    String liveOwner = factionCounts.keySet().iterator().next();
                    String evidence = liveOwner.equals(staticTeam)
                            ? "Static mapping confirmed by " + factionCounts.get(liveOwner) + " live defender(s)"
                            : "Dynamically captured by " + liveOwner + " (" + factionCounts.get(liveOwner) + " defender(s))";
                    return OwnerResolution.controlled(liveOwner, liveOwner, evidence);
                }
            }
        }
        return OwnerResolution.controlled(staticTeam, staticTeam, "Verified static Valarian structure mapping");
    }

    @Override
    public PlayerMembership inspect(ServerPlayer player) {
        if (player == null) {
            return new PlayerMembership(MembershipKind.UNALIGNED, "", "team:");
        }
        return classifyTeam(ValarianConquestReflection.teamName(player));
    }

    @Override
    public MembershipPreview preview(ServerPlayer player, String factionId, boolean firstStartEligible) {
        ValarianStartMode mode = ConfigAccess.enumValue(McaMobCompatConfig.SERVER.valarianStartMode,
                ValarianStartMode.OFFER_CITIZENSHIP);
        ValarianStartCost cost = ConfigAccess.enumValue(McaMobCompatConfig.SERVER.valarianStartCost,
                ValarianStartCost.FREE_START);
        List<String> allowed = normalizeStrings(ConfigAccess.strings(
                McaMobCompatConfig.SERVER.valarianStartAllowedFactions, List.of()));
        List<String> denied = normalizeStrings(ConfigAccess.strings(
                McaMobCompatConfig.SERVER.valarianStartDeniedFactions, List.of()));
        PlayerMembership membership = inspect(player);
        boolean canAfford = player != null && countItem(player.getInventory(), nativeCostItem(factionId))
                >= nativeCostAmount(factionId);
        return evaluatePreview(isAvailable(), mode, cost, allowed, denied,
                membership, factionId, firstStartEligible, canAfford);
    }

    @Override
    public JoinReceipt joinStarter(ServerPlayer player, String factionId, ValarianStartCost costMode) {
        if (player == null || !isAvailable()) {
            return JoinReceipt.fail("message.mcamobcompat.starts.valarian.unavailable",
                    unavailableReason().orElse("Provider unavailable"));
        }
        if (factionId == null || !JOINABLE_FACTIONS.contains(factionId)) {
            return JoinReceipt.fail("message.mcamobcompat.starts.valarian.unknown_faction",
                    "Unverified faction: " + factionId);
        }
        PlayerMembership current = inspect(player);
        if (current.kind() == MembershipKind.MEMBER && factionId.equals(current.teamName())) {
            return JoinReceipt.ok(false, current.teamName(), factionId, "", 0);
        }
        if (current.kind() != MembershipKind.UNALIGNED) {
            return JoinReceipt.fail("message.mcamobcompat.starts.valarian.rival_faction",
                    "Cannot overwrite existing team: " + current.teamName());
        }

        Scoreboard scoreboard = player.level().getScoreboard();
        PlayerTeam targetTeam = scoreboard.getPlayerTeam(factionId);
        if (targetTeam == null) {
            return JoinReceipt.fail("message.mcamobcompat.starts.valarian.team_missing",
                    "Valarian scoreboard team '" + factionId + "' is not initialized in this world");
        }

        int deducted = 0;
        String costSummary = "";
        if (costMode == ValarianStartCost.NATIVE_COST) {
            Item costItem = nativeCostItem(factionId);
            int needed = nativeCostAmount(factionId);
            if (countItem(player.getInventory(), costItem) < needed) {
                return JoinReceipt.fail("message.mcamobcompat.starts.valarian.insufficient_funds",
                        "Requires " + nativeCostSummary(factionId));
            }
            if (!deductItem(player.getInventory(), costItem, needed)) {
                return JoinReceipt.fail("message.mcamobcompat.starts.valarian.insufficient_funds",
                        "Failed to deduct " + nativeCostSummary(factionId));
            }
            deducted = needed;
            costSummary = nativeCostSummary(factionId);
        }

        String scoreboardName = player.getScoreboardName();
        boolean added = scoreboard.addPlayerToTeam(scoreboardName, targetTeam);
        PlayerTeam verifyTeam = scoreboard.getPlayersTeam(scoreboardName);
        if (!added || verifyTeam == null || !factionId.equals(verifyTeam.getName())) {
            // Refund native cost if team assignment failed.
            if (deducted > 0) {
                player.getInventory().add(new ItemStack(nativeCostItem(factionId), deducted));
            }
            return JoinReceipt.fail("message.mcamobcompat.starts.valarian.join_failed",
                    "Scoreboard readback did not match faction " + factionId);
        }
        return JoinReceipt.ok(true, current.teamName(), factionId, costSummary, deducted);
    }

    @Override
    public VerifyResult verify(ServerPlayer player, String factionId, ServerLevel level, BlockPos landing) {
        if (player == null || level == null || landing == null) {
            return VerifyResult.fail(false, 0, 0, "message.mcamobcompat.starts.valarian.unavailable", "Null context");
        }
        String liveTeam = ValarianConquestReflection.teamName(player);
        if (!factionId.equals(liveTeam)) {
            return VerifyResult.fail(false, 0, 0, "message.mcamobcompat.starts.valarian.verify_failed",
                    "Expected team '" + factionId + "', observed '" + liveTeam + "'");
        }
        AABB box = new AABB(landing).inflate(VERIFY_DEFENDER_RADIUS);
        int friendly = 0;
        int hostile = 0;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, box, Mob::isAlive)) {
            ResourceLocation eid = EntityType.getKey(mob.getType());
            if (eid == null || !ModIds.VALARIAN_CONQUEST.equals(eid.getNamespace())) {
                continue;
            }
            String path = eid.getPath();
            boolean combatUnit = ValarianConquestAdapter.SOLDIER.equals(path)
                    || ValarianConquestAdapter.ARCHER.equals(path)
                    || "cannon".equals(path) || "ballista".equals(path) || "catapult".equals(path)
                    || "troll".equals(path);
            if (!combatUnit) {
                continue;
            }
            String mobTeam = ValarianConquestReflection.teamName(mob);
            if (factionId.equals(mobTeam)) {
                if (!mob.isAlliedTo(player) || mob.getTarget() == player) {
                    hostile++;
                } else {
                    friendly++;
                }
            } else if (!mobTeam.isEmpty() && !TEAM_NEUTRAL.equals(mobTeam)) {
                // Rival faction or Bandit actively inside the landing area!
                hostile++;
            } else if ("troll".equals(path)) {
                hostile++;
            }
        }
        if (hostile > 0) {
            return VerifyResult.fail(true, friendly, hostile,
                    "message.mcamobcompat.starts.unsafe_defenders",
                    hostile + " hostile or misaligned Valarian unit(s) near landing");
        }
        return VerifyResult.ok(friendly);
    }

    @Override
    public ReconcileResult reconcile(SettlementStartRecord record, ServerPlayer player, boolean allowUndo) {
        if (record == null || player == null) {
            return new ReconcileResult(false, false, false, "Missing record or player");
        }
        String liveTeam = ValarianConquestReflection.teamName(player);
        String granted = record.confirmedFaction();
        if (!record.membershipGranted() || granted.isEmpty()) {
            return new ReconcileResult(true, false, false, "No membership mutation was recorded.");
        }
        if (!granted.equals(liveTeam)) {
            // Player's team changed legitimately later — never overwrite!
            return new ReconcileResult(true, false, false,
                    "Live team ('" + liveTeam + "') differs from recorded starter faction ('" + granted
                            + "'); preserving live state.");
        }
        if (allowUndo && (record.priorTeamFingerprint().equals("team:")
                || record.priorTeamFingerprint().equals("team:" + TEAM_NEUTRAL))) {
            Scoreboard sb = player.level().getScoreboard();
            String name = player.getScoreboardName();
            PlayerTeam currentTeam = sb.getPlayersTeam(name);
            if (currentTeam != null && granted.equals(currentTeam.getName())) {
                if (record.priorTeamFingerprint().equals("team:" + TEAM_NEUTRAL)) {
                    PlayerTeam neutral = sb.getPlayerTeam(TEAM_NEUTRAL);
                    if (neutral != null) {
                        sb.addPlayerToTeam(name, neutral);
                    } else {
                        sb.removePlayerFromTeam(name, currentTeam);
                    }
                } else {
                    sb.removePlayerFromTeam(name, currentTeam);
                }
                if (record.costDeducted() > 0) {
                    player.getInventory().add(new ItemStack(nativeCostItem(granted), record.costDeducted()));
                }
                return new ReconcileResult(true, true, false,
                        "Reverted isolated starter membership in " + granted + " to prior unaligned state.");
            }
        }
        return new ReconcileResult(true, false, true,
                "Retained verified membership in " + granted + " without re-running grant or charge.");
    }

    private static int countItem(Inventory inventory, Item item) {
        int total = 0;
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static boolean deductItem(Inventory inventory, Item item, int amount) {
        int remaining = amount;
        for (int i = 0; i < inventory.getContainerSize() && remaining > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && stack.is(item)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        if (remaining == 0) {
            inventory.setChanged();
            return true;
        }
        return false;
    }

    private static List<String> normalizeStrings(List<? extends String> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<String> out = new java.util.ArrayList<>(raw.size());
        for (String s : raw) {
            if (s != null && !s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }
}
