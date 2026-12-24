package dev.otectus.mcamobcompat.integration.tensura;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterActions;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;

/**
 * Native character adapter for Tensura: Reincarnated 2.0.1.5 (ManasMods).
 *
 * <p>Implements §6.1–§6.3 invariants:
 * <ul>
 *   <li>Classifies dynamically by entity type AND runtime state (juvenile, summon, boss, subordinate,
 *       profession, work state) — never elevates bosses/clones/summons even in visual-only mode.</li>
 *   <li>Preserves native shops, currencies, reputation gates, {@code npcWorking} gamerule, equipment,
 *       skills, and non-intrusive naming ({@code namesActor() == false}).</li>
 *   <li>Keeps native rendering by default ({@code useTensuraMcaAppearance = false}) and gates romance
 *       and parenting strictly ({@code parenting = false} default).</li>
 * </ul>
 */
public final class TensuraAdapter extends NativeCharacterAdapter {

    public static final TensuraAdapter INSTANCE = new TensuraAdapter();

    private static final Set<String> ROMANCE_COMMANDS = Set.of(
            "flirt", "kiss", "hug", "propose", "engage", "ask_to_marry", "move_in", "divorceInitiate", "divorcePapers");
    private static final Set<String> PARENTING_COMMANDS = Set.of(
            "procreate", "procreate_engaged", "adopt");

    private TensuraAdapter() {
        super("tensura", ModIntegrations.tensura());
    }

    @Override
    public boolean claimsExclusively() {
        return true;
    }

    @Override
    public boolean isolatesIdentity() {
        return true;
    }

    @Override
    public boolean namesActor() {
        // NEVER overwrite a Tensura actor's custom name or trigger Tensura's naming progression mechanic!
        return false;
    }

    @Override
    public boolean decidesMcaActions() {
        return true;
    }

    @Override
    public boolean closesOvertakenSessions() {
        return true;
    }

    @Override
    public Optional<String> bindingProblem() {
        if (!module().isPresent()) {
            return Optional.empty();
        }
        return TensuraBinding.isAvailable() ? Optional.empty() : Optional.of(TensuraBinding.problem());
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        if (id == null || !ModIds.TENSURA.equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath().toLowerCase(Locale.ROOT);
        return TensuraPolicy.ELIGIBLE_HUMANOID_PATHS.contains(path) && !TensuraPolicy.HARD_EXCLUDED_PATHS.contains(path);
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        TensuraPolicy.Classification cls = classify(actor);
        return cls.structurallyClaimed() && !cls.isHardExcluded() && (cls.socialEligible() || cls.visualEligible());
    }

    @Override
    public boolean bridgesActors() {
        TensuraModule mod = ModIntegrations.tensura();
        return mod.mcaCharacters() || mod.useMcaAppearance();
    }

    @Override
    public boolean bridgesActor(Mob actor) {
        if (!bridgesActors() || actor == null) {
            return false;
        }
        TensuraPolicy.Classification cls = classify(actor);
        return cls.socialEligible() || cls.visualEligible();
    }

    @Override
    public boolean bridgesActorType(String actorType) {
        if (!bridgesActors() || actorType == null) {
            return false;
        }
        ResourceLocation id = ResourceLocation.tryParse(actorType);
        if (id == null || !ModIds.TENSURA.equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath().toLowerCase(Locale.ROOT);
        return TensuraPolicy.ELIGIBLE_HUMANOID_PATHS.contains(path) && !TensuraPolicy.HARD_EXCLUDED_PATHS.contains(path);
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.tensura().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        TensuraModule mod = ModIntegrations.tensura();
        return mod.mcaCharacters() && mod.mcaInteraction();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        // Visual-only mode must avoid creating persistent social state unless explicitly bridging (§9.2).
        TensuraPolicy.Classification cls = classify(actor);
        return cls.socialEligible();
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.tensura().useMcaAppearance() ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public Residency residency(Mob actor) {
        return classify(actor).residency();
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return classify(actor).combatant()
                ? CombatPolicy.Kind.NATIVE_COMBATANT : CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return mcaSocialBehavior() && combatKind(actor) == CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        if (actor == null || player == null) {
            return false;
        }
        if (actor.getTarget() == player) {
            return true;
        }
        if (!player.isCreative() && !player.isSpectator()) {
            if (TensuraBinding.shouldCancelTrading(actor, player)) {
                OptionalDouble rep = TensuraBinding.reputation(player, actor.getType());
                if (rep.isPresent() && rep.getAsDouble() <= TensuraBinding.dwarfHostileThreshold()) {
                    return true;
                }
            }
            OptionalDouble rep = TensuraBinding.reputation(player, actor.getType());
            if (rep.isPresent() && rep.getAsDouble() <= TensuraBinding.dwarfHostileThreshold()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isCurrentlyHostile(Mob actor) {
        return actor != null && actor.getTarget() instanceof Player;
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        return actor != null && (isCurrentlyHostile(actor) || TensuraBinding.readMerchant(actor).busyTrading());
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor == null || player == null) {
            return SocialAccess.refused("message.mcamobcompat.character.unavailable");
        }
        TensuraPolicy.Classification cls = classify(actor);
        if (!cls.socialEligible()) {
            return SocialAccess.refused("message.mcamobcompat.tensura.ineligible");
        }
        if (isHostileTo(actor, player)) {
            return SocialAccess.refused("message.mcamobcompat.tensura.hostile");
        }
        TensuraBinding.ExistenceSnapshot ex = TensuraBinding.readExistence(actor);
        if (ex.permanentOwner() != null && !ex.permanentOwner().equals(player.getUUID())) {
            return SocialAccess.refused("message.mcamobcompat.tensura.owned_by_other");
        }
        TensuraBinding.MerchantSnapshot merchant = TensuraBinding.readMerchant(actor);
        if (merchant.busyTrading()) {
            return SocialAccess.refused("message.mcamobcompat.tensura.busy_trading");
        }
        return SocialAccess.ALLOWED;
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        if (actor == null || player == null || command == null) {
            return McaAction.refuse("message.mcamobcompat.character.unavailable");
        }
        String cmd = command.trim().toLowerCase(Locale.ROOT);
        TensuraPolicy.Classification cls = classify(actor);
        TensuraPolicy.Config cfg = ModIntegrations.tensura().snapshotConfig();

        if (!cls.socialEligible()) {
            return McaAction.refuse("message.mcamobcompat.tensura.ineligible");
        }
        if (isHostileTo(actor, player)) {
            return McaAction.refuse("message.mcamobcompat.tensura.hostile");
        }

        if ("trade".equals(cmd)) {
            if (!tradesNatively(actor, player)) {
                return McaAction.refuse("message.mcamobcompat.tensura.trade_unavailable");
            }
            return McaAction.of(McaAction.Kind.NATIVE_TRADE);
        }

        if (PARENTING_COMMANDS.contains(cmd)) {
            if (!TensuraPolicy.allowsParenting(cls, cfg)) {
                return McaAction.refuse("message.mcamobcompat.tensura.parenting_disabled");
            }
            return McaAction.of(McaAction.Kind.MCA);
        }

        if (ROMANCE_COMMANDS.contains(cmd)) {
            if (!TensuraPolicy.allowsRomance(cls, cfg)) {
                return McaAction.refuse("message.mcamobcompat.tensura.romance_unavailable");
            }
            return McaAction.of(McaAction.Kind.MCA);
        }

        // Follow/stay/move/home/chores stay native when npcWorking is active, for visitors, or owned subordinates.
        if ("follow".equals(cmd) || "stay".equals(cmd) || "move".equals(cmd) || "go_home".equals(cmd)
                || "set_home".equals(cmd) || "work".equals(cmd) || "chores".equals(cmd)) {
            return McaAction.refuse("message.mcamobcompat.tensura.native_schedule");
        }

        return McaAction.of(McaAction.Kind.MCA);
    }

    @Override
    public boolean passesThroughNativeInteract(Mob actor, Player player, InteractionHand hand) {
        if (actor == null || player == null) {
            return false;
        }
        // Preserve Tensura naming, hipokute healing, owner commanding, and modded tools natively (§6.3).
        ItemStack held = player.getItemInHand(hand);
        if (!held.isEmpty()) {
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(held.getItem());
            if (itemId != null && ModIds.TENSURA.equals(itemId.getNamespace())) {
                return true;
            }
        }
        // Crouching empty-hand click on an owned subordinate preserves Tensura's native command gesture.
        if (player.isShiftKeyDown()) {
            TensuraBinding.ExistenceSnapshot ex = TensuraBinding.readExistence(actor);
            if (ex.permanentOwner() != null && ex.permanentOwner().equals(player.getUUID())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem || super.isNativeTool(stack)) {
            return true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return itemId != null && ModIds.TENSURA.equals(itemId.getNamespace());
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        TensuraBinding.MerchantSnapshot snap = TensuraBinding.readMerchant(actor);
        return snap.isMerchant() && snap.wantsToTrade() && snap.hasOffers();
    }

    @Override
    public boolean tradesNatively(Mob actor, ServerPlayer player) {
        if (actor == null || player == null) {
            return false;
        }
        TensuraBinding.MerchantSnapshot snap = TensuraBinding.readMerchant(actor);
        if (!snap.isMerchant() || !snap.wantsToTrade() || !snap.hasOffers() || snap.busyTrading()) {
            return false;
        }
        // Native Tensura reputation/standing gate always wins regardless of MCA hearts!
        return !TensuraBinding.shouldCancelTrading(actor, player) && !isHostileTo(actor, player);
    }

    @Override
    public boolean hasNativeInterface(Mob actor) {
        return tradesNatively(actor);
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        if (actor == null || player == null) {
            return InteractionResult.FAIL;
        }
        if (!tradesNatively(actor, player)) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.tensura.trade_unavailable",
                    actor.getName()), true);
            return InteractionResult.SUCCESS;
        }
        if (TensuraBinding.startNativeTrade(actor, player)) {
            return InteractionResult.SUCCESS;
        }
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, InteractionHand.MAIN_HAND));
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        return openNativeTrade(player, actor);
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        TensuraPolicy.Classification cls = classify(actor);
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY);
        if (cls.socialEligible()) {
            set.add(Capability.EDITOR);
            if (opensMcaInteraction()) {
                set.add(Capability.MCA_INTERACTION);
            }
            if (hasNativeInterface(actor)) {
                set.add(Capability.NATIVE_INTERFACE);
            }
        }
        if (cls.visualEligible() && appearanceMode() == AppearanceMode.MCA) {
            set.add(Capability.MCA_APPEARANCE);
        }
        return set;
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        String path = id == null ? "" : id.getPath();
        TensuraBinding.MerchantSnapshot merchant = TensuraBinding.readMerchant(actor);
        McaBinding.setClothes(identity, TensuraPolicy.outfitFor(path, merchant.professionId(), identity.getUUID()));
        // Prefer legitimately bestowed Tensura progression name without writing back to actor!
        TensuraBinding.ExistenceSnapshot ex = TensuraBinding.readExistence(actor);
        if (!ex.bestowedName().isEmpty()) {
            identity.setCustomName(Component.literal(ex.bestowedName()));
        }
    }

    @Override
    public void maintainIdentity(Mob actor, Villager identity) {
        // Same-body evolution/naming continuity: if Tensura legitimately bestowed a progression name later,
        // reflect it on the MCA person without resetting hearts, genetics, or triggering Tensura naming.
        TensuraBinding.ExistenceSnapshot ex = TensuraBinding.readExistence(actor);
        if (!ex.bestowedName().isEmpty()) {
            String current = identity.hasCustomName() && identity.getCustomName() != null
                    ? identity.getCustomName().getString() : "";
            if (!ex.bestowedName().equals(current)) {
                identity.setCustomName(Component.literal(ex.bestowedName()));
            }
        }
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        TensuraPolicy.Classification cls = classify(actor);
        TensuraBinding.MerchantSnapshot m = TensuraBinding.readMerchant(actor);
        String roleId = cls.category().name().toLowerCase(Locale.ROOT)
                + (m.professionId().isEmpty() ? "" : "(" + m.professionId() + ")");
        String activity = actor.getTarget() != null ? "activity.mcamobcompat.fighting"
                : (m.working() && TensuraBinding.isNpcWorkingEnabled(actor.level())
                ? "activity.mcamobcompat.working" : "activity.mcamobcompat.idle");
        return new NativeRoleState(roleId, null, activity, false);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        return CharacterCommand.Result.refused("message.mcamobcompat.tensura.native_schedule");
    }

    /** Evaluates live runtime classification for {@code actor}. */
    public static TensuraPolicy.Classification classify(Mob actor) {
        if (actor == null) {
            return new TensuraPolicy.Classification(TensuraPolicy.SocialCategory.EXCLUDED_NON_PERSON,
                    false, false, false, Residency.VISITOR, false, "null_actor");
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        if (id == null || !ModIds.TENSURA.equals(id.getNamespace())) {
            return new TensuraPolicy.Classification(TensuraPolicy.SocialCategory.EXCLUDED_NON_PERSON,
                    false, false, false, Residency.VISITOR, false, "not_tensura");
        }
        TensuraBinding.ExistenceSnapshot ex = TensuraBinding.readExistence(actor);
        TensuraBinding.MerchantSnapshot m = TensuraBinding.readMerchant(actor);
        boolean boss = TensuraBinding.isArenaBoss(actor);
        boolean tamedNonPlayer = TensuraBinding.isTamedByNonPlayer(actor);

        TensuraPolicy.RuntimeState state = new TensuraPolicy.RuntimeState(
                id.getNamespace(),
                id.getPath(),
                actor.isBaby(),
                boss,
                ex.isSummoned(),
                ex.temporaryOwner() != null,
                ex.spiritualForm(),
                ex.permanentOwner() != null,
                tamedNonPlayer,
                m.isMerchant(),
                m.professionId(),
                m.wantsToTrade(),
                m.working(),
                m.hasOffers());
        return TensuraPolicy.classify(state, ModIntegrations.tensura().snapshotConfig());
    }
}
