package dev.otectus.mcamobcompat.command;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.destiny.DestinyPlatform;
import dev.otectus.mcamobcompat.destiny.FactionMembershipProvider;
import dev.otectus.mcamobcompat.destiny.SafeLandingEvaluator;
import dev.otectus.mcamobcompat.destiny.SettlementCatalog;
import dev.otectus.mcamobcompat.destiny.SettlementRule;
import dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator;
import dev.otectus.mcamobcompat.destiny.SettlementStartData;
import dev.otectus.mcamobcompat.destiny.SettlementStartRecord;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.ambush.AmbushBinding;
import dev.otectus.mcamobcompat.integration.ambush.AmbushContext;
import dev.otectus.mcamobcompat.integration.ambush.AmbushPolicy;
import dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter;
import dev.otectus.mcamobcompat.integration.tensura.TensuraBinding;
import dev.otectus.mcamobcompat.integration.tensura.TensuraPolicy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Operator diagnostics (§9.4) for compatibility status, AMBUSH encounter inspection,
 * Tensura actor inspection, and MCA Destiny settlement starts.
 *
 * <p>All branches require permission level 2. Never prints private player NBT, reusable session
 * tokens, or inventories.
 */
public final class CompatAndStartsCommands {

    private CompatAndStartsCommands() {
    }

    private static boolean op(CommandSourceStack s) {
        return s.hasPermission(2);
    }

    public static LiteralArgumentBuilder<CommandSourceStack> compatBranch() {
        return Commands.literal("compat").requires(CompatAndStartsCommands::op)
                .then(Commands.literal("status").executes(ctx -> compatStatus(ctx.getSource())));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> ambushBranch() {
        return Commands.literal("ambush").requires(CompatAndStartsCommands::op)
                .then(Commands.literal("inspect")
                        .executes(ctx -> ambushInspect(ctx.getSource(), lookedAt(ctx.getSource())))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(ctx -> ambushInspect(ctx.getSource(),
                                        EntityArgument.getEntity(ctx, "target")))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> tensuraBranch() {
        return Commands.literal("tensura").requires(CompatAndStartsCommands::op)
                .then(Commands.literal("inspect")
                        .executes(ctx -> tensuraInspect(ctx.getSource(), lookedAt(ctx.getSource())))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(ctx -> tensuraInspect(ctx.getSource(),
                                        EntityArgument.getEntity(ctx, "target")))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> startsBranch() {
        return Commands.literal("starts").requires(CompatAndStartsCommands::op)
                .then(Commands.literal("list").executes(ctx -> startsList(ctx.getSource())))
                .then(Commands.literal("explain")
                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        SettlementCatalog.allMergedRules().stream()
                                                .map(r -> r.id().toString()).toList(), b))
                                .executes(ctx -> startsExplain(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("probe")
                        .then(Commands.argument("id", StringArgumentType.greedyString())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        SettlementCatalog.allMergedRules().stream()
                                                .map(r -> r.id().toString()).toList(), b))
                                .executes(ctx -> startsProbe(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("status")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> startsStatus(ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("reconcile")
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(ctx -> startsReconcile(ctx.getSource(),
                                        EntityArgument.getPlayer(ctx, "player"), false))
                                .then(Commands.literal("confirm")
                                        .executes(ctx -> startsReconcile(ctx.getSource(),
                                                EntityArgument.getPlayer(ctx, "player"), true)))));
    }

    // ---------------------------------------------------------------- /mcamobcompat compat status

    private static int compatStatus(CommandSourceStack src) {
        line(src, ChatFormatting.GOLD, "MCA: Mob Compat — Compatibility Status");
        line(src, ChatFormatting.WHITE, "  MCA binding root: " + McaBinding.packageRoot().orElse("unresolved"));
        line(src, ChatFormatting.WHITE, "  Settlement catalog revision: " + SettlementCatalog.revision()
                + " (module=" + (SettlementCatalog.isModuleEnabled() ? "enabled" : "disabled")
                + ", rules=" + SettlementCatalog.allMergedRules().size() + ")");
        line(src, ChatFormatting.AQUA, "  Hooks (0.4.4):");
        line(src, ChatFormatting.GRAY, "    " + Hooks.MCA_DESTINY_SERVER + ": armed=" + Hooks.armed(Hooks.MCA_DESTINY_SERVER)
                + ", calls=" + Hooks.calls(Hooks.MCA_DESTINY_SERVER));
        line(src, ChatFormatting.GRAY, "    " + Hooks.MCA_DESTINY_CLIENT + ": armed=" + Hooks.armed(Hooks.MCA_DESTINY_CLIENT));
        line(src, ChatFormatting.GRAY, "    " + Hooks.AMBUSH_INVASION_FILTER + ": armed=" + Hooks.armed(Hooks.AMBUSH_INVASION_FILTER)
                + ", calls=" + Hooks.calls(Hooks.AMBUSH_INVASION_FILTER));

        // Valarian Conquest
        var valMod = ModIntegrations.valarianConquest();
        var valProv = SettlementCatalog.provider(
                dev.otectus.mcamobcompat.integration.valarian.ValarianMembershipProvider.INSTANCE.providerId());
        line(src, valMod.isActive() ? ChatFormatting.GREEN : ChatFormatting.YELLOW,
                "  Valarian Conquest: present=" + valMod.isPresent()
                        + ", version=" + valMod.installedVersion().orElse("-")
                        + ", active=" + valMod.isActive()
                        + ", citizenshipProvider=" + valProv.map(p -> p.isAvailable() ? "ready" : p.unavailableReason()).orElse("missing"));

        // AMBUSH
        var ambMod = ModIntegrations.ambush();
        line(src, ambMod.isActive() ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY,
                "  AMBUSH: present=" + ambMod.isPresent()
                        + ", version=" + ambMod.installedVersion().orElse("-")
                        + ", active=" + ambMod.isActive()
                        + ", binding=" + (AmbushBinding.isAvailable() ? "ready" : AmbushBinding.problem())
                        + ambMod.platformProblem().map(p -> ", platform=" + p).orElse(""));

        // Tensura
        var tenMod = ModIntegrations.tensura();
        line(src, tenMod.isActive() ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY,
                "  Tensura: present=" + tenMod.isPresent()
                        + ", version=" + tenMod.installedVersion().orElse("-")
                        + ", active=" + tenMod.isActive()
                        + ", binding=" + (TensuraBinding.isAvailable() ? "ready" : TensuraBinding.problem())
                        + tenMod.platformProblem().map(p -> ", platform=" + p).orElse(""));

        if (!SettlementCatalog.datapackErrors().isEmpty()) {
            line(src, ChatFormatting.RED, "  Datapack rule parse errors (" + SettlementCatalog.datapackErrors().size() + "):");
            for (String err : SettlementCatalog.datapackErrors()) {
                line(src, ChatFormatting.RED, "    - " + err);
            }
        }
        return 1;
    }

    // ---------------------------------------------------------------- /mcamobcompat ambush inspect

    private static int ambushInspect(CommandSourceStack src, Entity target) {
        if (target == null) {
            line(src, ChatFormatting.RED, "Look at an entity or specify a target selector.");
            return 0;
        }
        if (GuardProxy.isProxy(target)) {
            Mob real = GuardProxy.guardOf(target);
            if (real != null) target = real;
        }
        AmbushPolicy.ActorSnapshot snap = AmbushContext.snapshot(target);
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(target);
        line(src, ChatFormatting.GOLD, "AMBUSH Inspect: " + target.getName().getString()
                + " (" + EntityType.getKey(target.getType()) + ")");
        line(src, ChatFormatting.WHITE, "  Duty state: " + snap.dutyState() + " | Class: " + snap.actorClass()
                + " | Source: " + snap.classificationSource());
        line(src, ChatFormatting.GRAY, "  Encounter ID: " + emptyDash(snap.encounterId())
                + " | Vessel Action ID: " + emptyDash(snap.vesselActionId())
                + " | Faction: " + emptyDash(snap.factionId()));
        line(src, ChatFormatting.GRAY, "  Flags: realCrew=" + snap.realCrew()
                + ", seated=" + snap.seated() + ", captive=" + snap.captive()
                + ", nonCrew=" + snap.nonCrew() + ", mcaSubstitute=" + snap.mcaSubstitute()
                + ", invasionObjective=" + snap.invasionObjective()
                + ", excludedEncounter=" + snap.excludedEncounter());
        line(src, ChatFormatting.AQUA, "  Restrictions: blocksSurrender=" + AmbushContext.blocksSurrender(target)
                + ", blocksOrders/Carry/Needs=" + AmbushContext.blocksOrdersAndMovement(target)
                + ", keepsNativeAppearance=" + AmbushContext.keepsNativeAppearance(target)
                + ", adapter=" + (adapter == null ? "none" : adapter.id()));
        return 1;
    }

    // ---------------------------------------------------------------- /mcamobcompat tensura inspect

    private static int tensuraInspect(CommandSourceStack src, Entity target) {
        if (target == null) {
            line(src, ChatFormatting.RED, "Look at an entity or specify a target selector.");
            return 0;
        }
        if (GuardProxy.isProxy(target)) {
            Mob real = GuardProxy.guardOf(target);
            if (real != null) target = real;
        }
        ResourceLocation typeId = EntityType.getKey(target.getType());
        line(src, ChatFormatting.GOLD, "Tensura Inspect: " + target.getName().getString() + " (" + typeId + ")");
        if (!(target instanceof Mob mob)) {
            line(src, ChatFormatting.GRAY, "  Not a Mob.");
            return 1;
        }
        TensuraPolicy.Classification cls = TensuraAdapter.classify(mob);
        TensuraBinding.ExistenceSnapshot ex = TensuraBinding.readExistence(mob);
        TensuraBinding.MerchantSnapshot merch = TensuraBinding.readMerchant(mob);
        Villager proxy = GuardProxy.proxyOf(mob);
        line(src, ChatFormatting.WHITE, "  Category: " + cls.category() + " | Residency: " + cls.residency()
                + " | Social: " + cls.socialEligible() + " | Visual: " + cls.visualEligible()
                + (cls.exclusionReason().isEmpty() ? "" : " | Reason: " + cls.exclusionReason()));
        line(src, ChatFormatting.GRAY, "  Merchant: isMerchant=" + merch.isMerchant()
                + ", prof=" + emptyDash(merch.professionId()) + ", working=" + merch.working()
                + ", wantsTrade=" + merch.wantsToTrade() + ", busy=" + merch.busyTrading()
                + ", offers=" + merch.hasOffers());
        line(src, ChatFormatting.GRAY, "  Existence: summoned=" + ex.isSummoned()
                + ", permOwner=" + (ex.permanentOwner() == null ? "-" : ex.permanentOwner())
                + ", tempOwner=" + (ex.temporaryOwner() == null ? "-" : ex.temporaryOwner())
                + ", bestowedName=" + emptyDash(ex.bestowedName())
                + ", arenaBoss=" + TensuraBinding.isArenaBoss(mob));
        line(src, ChatFormatting.GRAY, "  MCA Proxy: " + (proxy == null ? "none" : proxy.getUUID()));
        if (src.getEntity() instanceof ServerPlayer caller) {
            var access = TensuraAdapter.INSTANCE.socialAccess(mob, caller);
            var rep = TensuraBinding.reputation(caller, mob.getType());
            line(src, ChatFormatting.AQUA, "  For caller: socialAccess="
                    + (access.allowed() ? "ALLOWED" : "REFUSED(" + access.reasonKey() + ")")
                    + ", tradesNatively=" + TensuraAdapter.INSTANCE.tradesNatively(mob, caller)
                    + ", reputation=" + (rep.isPresent() ? String.format("%.1f", rep.getAsDouble()) : "n/a"));
        }
        return 1;
    }

    // ---------------------------------------------------------------- /mcamobcompat starts ...

    private static int startsList(CommandSourceStack src) {
        MinecraftServer server = src.getServer();
        Registry<Structure> reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<SettlementRule> all = SettlementCatalog.allMergedRules();
        line(src, ChatFormatting.GOLD, "Settlement Starts Catalog (rev " + SettlementCatalog.revision()
                + ", " + all.size() + " rules):");
        for (SettlementRule r : all) {
            String target = r.structure() != null ? r.structure().toString() : "#" + r.structureTag();
            boolean regPresent = r.structure() == null || reg.containsKey(r.structure());
            boolean modsOk = r.requires().stream().allMatch(DestinyPlatform::isModLoaded);
            String state = r.protectedBlocked() ? "BLOCKED"
                    : (!r.enabled() ? "DISABLED"
                    : (!modsOk ? "MOD_ABSENT"
                    : (!regPresent ? "NOT_IN_REGISTRY" : "ELIGIBLE")));
            ChatFormatting c = "ELIGIBLE".equals(state) ? ChatFormatting.GREEN
                    : ("BLOCKED".equals(state) ? ChatFormatting.RED : ChatFormatting.DARK_GRAY);
            line(src, c, "  " + r.id() + " -> " + target + " [" + r.sourceModId() + "] "
                    + (r.expectedFaction().isEmpty() ? "" : "(" + r.expectedFaction() + ") ") + state);
        }
        return 1;
    }

    private static int startsExplain(CommandSourceStack src, String rawId) {
        SettlementRule match = findRuleByIdOrStructure(rawId);
        if (match == null) {
            line(src, ChatFormatting.RED, "No settlement start rule found matching '" + rawId + "'.");
            return 0;
        }
        line(src, ChatFormatting.GOLD, "Start Rule: " + match.id());
        line(src, ChatFormatting.WHITE, "  Source: " + match.source() + " | Mod: " + match.sourceModId()
                + " | Enabled: " + match.enabled() + " | Blocked: " + match.protectedBlocked());
        line(src, ChatFormatting.GRAY, "  Target: " + (match.structure() != null ? match.structure() : "#" + match.structureTag())
                + " | Dimension: " + match.dimension() + " | Group: " + match.group());
        line(src, ChatFormatting.GRAY, "  Arrival: strategy=" + match.arrivalStrategy()
                + ", dryFloor=" + match.requireDryFloor() + ", maxOffset=" + match.maxOffsetBlocks());
        line(src, ChatFormatting.GRAY, "  Membership: provider=" + match.membershipProviderId()
                + ", expectedFaction=" + emptyDash(match.expectedFaction())
                + ", allowRandom=" + match.allowRandom());
        if (match.requiresMembership() && src.getEntity() instanceof ServerPlayer sp) {
            Optional<FactionMembershipProvider> prov = SettlementCatalog.provider(match.membershipProviderId());
            if (prov.isPresent()) {
                boolean first = !SettlementStartData.get(src.getServer()).isConsumed(sp.getUUID());
                var prev = prov.get().preview(sp, match.expectedFaction(), first);
                line(src, ChatFormatting.AQUA, "  Caller preview: outcome=" + prev.outcome()
                        + ", grantsCitizenship=" + prev.grantsCitizenship()
                        + ", reason=" + emptyDash(prev.reasonKey()));
            }
        }
        return 1;
    }

    /** Bounded dry run using existing generated chunks only — zero generation, teleport, or citizenship mutation! */
    private static int startsProbe(CommandSourceStack src, String rawId) {
        SettlementRule rule = findRuleByIdOrStructure(rawId);
        if (rule == null || rule.structure() == null) {
            line(src, ChatFormatting.RED, "Specify a concrete structure rule id for probe.");
            return 0;
        }
        MinecraftServer server = src.getServer();
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, rule.dimension()));
        if (level == null) {
            line(src, ChatFormatting.RED, "Target dimension " + rule.dimension() + " is not loaded.");
            return 0;
        }
        Registry<Structure> reg = server.registryAccess().registryOrThrow(Registries.STRUCTURE);
        Structure structure = reg.get(rule.structure());
        if (structure == null) {
            line(src, ChatFormatting.RED, "Structure " + rule.structure() + " is not registered in this world.");
            return 0;
        }
        BlockPos origin = BlockPos.containing(src.getPosition());
        int originCx = origin.getX() >> 4;
        int originCz = origin.getZ() >> 4;
        int checked = 0;
        int foundStarts = 0;
        line(src, ChatFormatting.GOLD, "Dry-run probe for " + rule.id() + " (existing generated chunks within 16 chunks of caller):");
        for (int r = 0; r <= 16 && checked < 256; r++) {
            for (int dx = -r; dx <= r && checked < 256; dx++) {
                for (int dz = -r; dz <= r && checked < 256; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int cx = originCx + dx;
                    int cz = originCz + dz;
                    if (!level.hasChunk(cx, cz)) continue;
                    checked++;
                    ChunkAccess chunk = level.getChunk(cx, cz);
                    StructureStart start = chunk.getStartForStructure(structure);
                    if (start != null && start.isValid()) {
                        foundStarts++;
                        ServerPlayer callerPlayer = src.getEntity() instanceof ServerPlayer sp ? sp : null;
                        var eval = SafeLandingEvaluator.evaluateStructure(level, start, rule, callerPlayer, false);
                        if (eval.safe()) {
                            line(src, ChatFormatting.GREEN, "  SAFE landing at " + eval.landing().toShortString()
                                    + " (chunk " + cx + "," + cz + ")");
                        } else {
                            line(src, ChatFormatting.YELLOW, "  REJECTED start at chunk " + cx + "," + cz
                                    + ": " + eval.reason() + " (" + String.join("; ", eval.rejectedReasons()) + ")");
                        }
                    }
                }
            }
        }
        line(src, ChatFormatting.GRAY, "  Probed " + checked + " loaded chunks, found " + foundStarts
                + " valid structure start(s). No chunks generated, no player state mutated.");
        return 1;
    }

    private static int startsStatus(CommandSourceStack src, ServerPlayer target) {
        SettlementStartData data = SettlementStartData.get(src.getServer());
        Optional<SettlementStartRecord> recOpt = data.find(target.getUUID());
        line(src, ChatFormatting.GOLD, "Settlement Start Status for " + target.getGameProfile().getName() + ":");
        if (recOpt.isEmpty()) {
            line(src, ChatFormatting.GRAY, "  No managed start record stored (consumed=false).");
        } else {
            SettlementStartRecord r = recOpt.get();
            line(src, ChatFormatting.WHITE, "  Stage: " + r.stage() + " | Consumed: " + r.consumed()
                    + " | Catalog rev: " + r.catalogRevision());
            line(src, ChatFormatting.GRAY, "  Destination: " + emptyDash(r.destinationId())
                    + " | Faction: " + emptyDash(r.confirmedFaction())
                    + " | Granted: " + r.membershipGranted()
                    + (r.failureReason().isEmpty() ? "" : " | Failure: " + r.failureReason()));
        }
        Optional<FactionMembershipProvider> val = SettlementCatalog.provider("valarian");
        if (val.isPresent() && val.get().isAvailable()) {
            var insp = val.get().inspect(target);
            line(src, ChatFormatting.AQUA, "  Valarian live membership: " + insp.kind()
                    + (insp.teamName().isEmpty() ? "" : " (team=" + insp.teamName() + ")"));
        }
        return 1;
    }

    private static int startsReconcile(CommandSourceStack src, ServerPlayer target, boolean confirm) {
        UUID opId = src.getEntity() != null ? src.getEntity().getUUID() : new UUID(0L, 0L);
        String msg = confirm
                ? SettlementStartCoordinator.confirmReconcile(opId, src.getServer(), target)
                : SettlementStartCoordinator.previewReconcile(opId, src.getServer(), target);
        line(src, confirm ? ChatFormatting.GREEN : ChatFormatting.YELLOW, msg);
        return 1;
    }

    private static SettlementRule findRuleByIdOrStructure(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String needle = raw.trim();
        for (SettlementRule r : SettlementCatalog.allMergedRules()) {
            if (r.id().toString().equals(needle)
                    || (r.structure() != null && r.structure().toString().equals(needle))
                    || r.id().getPath().equals(needle)) {
                return r;
            }
        }
        return null;
    }

    private static Entity lookedAt(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            return null;
        }
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(16.0D));
        AABB box = player.getBoundingBox().expandTowards(look.scale(16.0D)).inflate(1.0D);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
                e -> !e.isSpectator() && e != player, 256.0D);
        return hit == null ? null : hit.getEntity();
    }

    private static String emptyDash(String s) {
        return s == null || s.isEmpty() ? "-" : s;
    }

    private static void line(CommandSourceStack src, ChatFormatting fmt, String text) {
        src.sendSuccess(() -> Component.literal(text).withStyle(fmt), false);
    }
}
