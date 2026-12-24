package dev.otectus.mcamobcompat.integration.magicrealms;

import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaPolicy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Magic Realms ({@code magic_realms}) adapter for the Tavernkeeper and living mercenaries.
 *
 * <p>Covers {@code tavernkeep}, generic {@code mercenary} (including conditional combat classes such
 * as the {@code irons_artifice} gunslinger via {@code getCombatClassId()}), and the 8 exclusive
 * mercenaries ({@code alshanex_mercenary}, {@code aliana_mercenary}, {@code catas_mercenary},
 * {@code amadeus_mercenary}, {@code eden_mercenary}, {@code lilac_mercenary},
 * {@code jara_mercenary}, {@code gojo_mojo_mercenary}).
 *
 * <p>Excludes {@code tim} (undead zombie mage tagged in {@code #minecraft:undead}), creatures
 * ({@code chuchu}, {@code summoned_chuchu}, {@code fizzle}, {@code endermage}, {@code chimera}),
 * and helpers/projectiles ({@code seat}, {@code floating_arrow}, {@code homing_ice_spike_runner}).
 */
public final class MagicRealmsAdapter extends NativeCharacterAdapter {

    public static final MagicRealmsAdapter INSTANCE = new MagicRealmsAdapter();

    public static final String TAVERNKEEP = "tavernkeep";

    public static final Set<String> MERCENARY_PATHS = Set.of(
            "mercenary",
            "alshanex_mercenary",
            "aliana_mercenary",
            "catas_mercenary",
            "amadeus_mercenary",
            "eden_mercenary",
            "lilac_mercenary",
            "jara_mercenary",
            "gojo_mojo_mercenary");

    public static final Set<String> FRIENDLY_PATHS;

    static {
        Set<String> all = new java.util.HashSet<>(MERCENARY_PATHS);
        all.add(TAVERNKEEP);
        FRIENDLY_PATHS = Set.copyOf(all);
    }

    private static final double INTERACT_RANGE_SQR = 64.0D;

    private MagicRealmsAdapter() {
        super("magic_realms", ModIntegrations.magicRealms());
    }

    @Override
    public Optional<String> bindingProblem() {
        return MagicRealmsReflection.bindingProblem();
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
    public boolean bridgesActors() {
        return ModIntegrations.magicRealms().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return bridgesActors() && Hooks.armed(Hooks.MCA_COMMAND);
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.magicRealms().appearanceMode();
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && isEligiblePath(id.getNamespace(), id.getPath());
    }

    public static boolean isEligiblePath(String namespace, String path) {
        return dev.otectus.mcamobcompat.integration.NewIntegrationsPolicy
                .isMagicRealmsFriendlyPath(namespace, path);
    }

    public static boolean isTavernkeepPath(String path) {
        return TAVERNKEEP.equals(path);
    }

    private static String entityPath(Mob actor) {
        if (actor == null) {
            return "";
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id == null ? "" : id.getPath();
    }

    private static boolean isTavernkeep(Mob actor) {
        return TAVERNKEEP.equals(entityPath(actor));
    }

    private static boolean isMercenary(Mob actor) {
        return MERCENARY_PATHS.contains(entityPath(actor));
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        return actor != null && !actor.isBaby();
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.magicRealms().showsNameTag();
    }

    @Override
    public CharacterInfo.Standing standing(Mob actor) {
        return CharacterInfo.Standing.SERVICE;
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.RESIDENT;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return isTavernkeep(actor) ? CombatPolicy.Kind.NATIVE_CIVILIAN : CombatPolicy.Kind.NATIVE_COMBATANT;
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        if (actor == null) {
            return false;
        }
        if (actor.getTarget() != null && (player == null || actor.getTarget() == player)) {
            return true;
        }
        if (actor instanceof NeutralMob neutral) {
            return player != null ? neutral.isAngryAt(player) : neutral.isAngry();
        }
        return false;
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        if (actor == null) {
            return false;
        }
        if (isHostileTo(actor, null)) {
            return true;
        }
        return isMercenary(actor)
                && (MagicRealmsReflection.isStunned(actor) || MagicRealmsReflection.isInCombat(actor));
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return SocialAccess.refused(VanillaPolicy.ACTOR_UNAVAILABLE);
        }
        if (isHostileTo(actor, player)) {
            return SocialAccess.refused("message.mcamobcompat.magic_realms.hostile");
        }
        if (isMercenary(actor)) {
            if (MagicRealmsReflection.isStunned(actor)) {
                return SocialAccess.refused("message.mcamobcompat.magic_realms.stunned");
            }
            if (MagicRealmsReflection.isInCombat(actor)) {
                return SocialAccess.refused("message.mcamobcompat.magic_realms.in_combat");
            }
        }
        return SocialAccess.ALLOWED;
    }

    @Override
    public boolean clientMayTalk(Mob actor) {
        if (actor == null || !actor.isAlive()) {
            return false;
        }
        return !isHostileTo(actor, null);
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        return isTavernkeep(actor);
    }

    @Override
    public boolean hasNativeInterface(Mob actor) {
        return isTavernkeep(actor) || isMercenary(actor);
    }

    @Override
    public boolean decidesMcaActions() {
        return true;
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        SocialAccess access = socialAccess(actor, player);
        if (!access.allowed()) {
            return McaAction.refuse(access.reasonKey());
        }
        String verb = command == null ? "" : command.trim().toLowerCase(java.util.Locale.ROOT);
        if (isTavernkeep(actor) && "trade".equals(verb)) {
            return McaAction.of(McaAction.Kind.NATIVE_TRADE);
        }
        return McaAction.PASS;
    }

    @Override
    public boolean passesThroughNativeInteract(Mob actor, Player player, InteractionHand hand) {
        return isMercenary(actor) && MagicRealmsReflection.isSittingInChair(actor);
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return isNativeTool(null, stack);
    }

    @Override
    public boolean isNativeTool(Mob actor, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem) {
            return true;
        }
        String path = entityPath(actor);
        if ("catas_mercenary".equals(path) && stack.is(Items.PUMPKIN_PIE)) {
            return true;
        }
        if ("jara_mercenary".equals(path) && stack.is(Items.CARROT)) {
            return true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId != null && ModIds.MAGIC_REALMS.equals(itemId.getNamespace())) {
            String itemPath = itemId.getPath();
            return itemPath.contains("contract")
                    || "hell_pass".equals(itemPath)
                    || "skin_customizer".equals(itemPath)
                    || "mercenary_horn".equals(itemPath);
        }
        return false;
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR, Capability.NATIVE_INTERFACE);
        if (opensMcaInteraction()) {
            set.add(Capability.MCA_INTERACTION);
        }
        if (appearanceMode() == AppearanceMode.MCA) {
            set.add(Capability.MCA_APPEARANCE);
        }
        if (isMercenary(actor)) {
            set.add(Capability.FOLLOW);
            set.add(Capability.MOVE);
            set.add(Capability.ADDON_TARGETS);
        }
        return set;
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        if (!canDispatchNativeAction(player, actor) || !isTavernkeep(actor)) {
            return InteractionResult.FAIL;
        }
        return MagicRealmsReflection.tryTavernkeepTrade(player, actor)
                ? InteractionResult.SUCCESS
                : InteractionResult.FAIL;
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        if (!canDispatchNativeAction(player, actor)) {
            return InteractionResult.FAIL;
        }
        if (isTavernkeep(actor)) {
            if (MagicRealmsReflection.openTavernkeepDialogue(player, actor)) {
                return InteractionResult.SUCCESS;
            }
            return InteractionResult.FAIL;
        }
        if (MagicRealmsReflection.isSittingInChair(actor)) {
            player.displayClientMessage(
                    Component.translatable("message.mcamobcompat.magic_realms.sitting"), true);
            return InteractionResult.FAIL;
        }
        if (MagicRealmsReflection.isStunned(actor)) {
            player.displayClientMessage(
                    Component.translatable("message.mcamobcompat.magic_realms.stunned"), true);
            return InteractionResult.FAIL;
        }
        if (MagicRealmsReflection.isInCombat(actor)) {
            player.displayClientMessage(
                    Component.translatable("message.mcamobcompat.magic_realms.in_combat"), true);
            return InteractionResult.FAIL;
        }
        if (MagicRealmsReflection.isContractor(actor, player.getUUID())) {
            return MagicRealmsReflection.openMercenaryAttributes(player, actor)
                    ? InteractionResult.SUCCESS
                    : InteractionResult.FAIL;
        }
        return MagicRealmsReflection.handleMercenaryContractInteract(player, actor)
                ? InteractionResult.SUCCESS
                : InteractionResult.FAIL;
    }

    private boolean canDispatchNativeAction(ServerPlayer player, Mob actor) {
        if (player == null || actor == null || !actor.isAlive() || actor.isRemoved()
                || player.level() != actor.level()
                || player.distanceToSqr(actor) > INTERACT_RANGE_SQR) {
            return false;
        }
        SocialAccess access = socialAccess(actor, player);
        if (!access.allowed()) {
            player.displayClientMessage(Component.translatable(access.reasonKey(), actor.getName()), true);
            return false;
        }
        return true;
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        if (isTavernkeep(actor)) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.magic_realms.tavernkeep_orders");
        }
        if (!isMercenary(actor) || actor == null || !actor.isAlive() || actor.isRemoved()) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
        }
        if (context == null || context.initiator() == null
                || !MagicRealmsReflection.isContractor(actor, context.initiator())) {
            return CharacterCommand.Result.refused("message.mcamobcompat.magic_realms.not_contractor");
        }
        return switch (command) {
            case FOLLOW -> MagicRealmsReflection.setPatrolMode(actor, false)
                    ? CharacterCommand.Result.APPLIED
                    : CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
            case MOVE -> MagicRealmsReflection.setPatrolMode(actor, true)
                    ? CharacterCommand.Result.APPLIED
                    : CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
            case STAY -> CharacterCommand.Result.unsupported("message.mcamobcompat.magic_realms.no_stay");
        };
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        if (!isMercenary(actor) || !MagicRealmsReflection.hasActiveContract(actor)) {
            return Optional.of(CharacterCommand.Movement.of(CharacterCommand.MOVE));
        }
        if (MagicRealmsReflection.isPatrolMode(actor)) {
            return Optional.of(CharacterCommand.Movement.of(CharacterCommand.MOVE));
        }
        return Optional.of(new CharacterCommand.Movement(
                CharacterCommand.FOLLOW, MagicRealmsReflection.contractorUuid(actor)));
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        if (!isMercenary(actor) || target == null) {
            return false;
        }
        UUID owner = MagicRealmsReflection.contractorUuid(actor);
        return owner == null || !owner.equals(target.getUUID());
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        String outfit = chooseOutfit(actor, identity.getUUID());
        McaBinding.setClothes(identity, outfit);
    }

    private static String chooseOutfit(Mob actor, UUID identityId) {
        int index = Math.floorMod(identityId.hashCode(), 4);
        if (isTavernkeep(actor)) {
            return "mcamobcompat:skins/clothing/wandering_trader/" + index + ".png";
        }
        ResourceLocation classId = MagicRealmsReflection.combatClassId(actor);
        String cls = classId == null ? "" : classId.getPath();
        String pool = switch (cls) {
            case "mage", "support_mage" -> "illager_scholar";
            case "rogue" -> "pillager";
            default -> "recruit";
        };
        return "mcamobcompat:skins/clothing/" + pool + "/" + index + ".png";
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String path = entityPath(actor);
        if (isTavernkeep(actor)) {
            String activity = isHostileTo(actor, null) ? "activity.mcamobcompat.fighting"
                    : "activity.mcamobcompat.idle";
            return new NativeRoleState(TAVERNKEEP, null, activity, false);
        }
        ResourceLocation classId = MagicRealmsReflection.combatClassId(actor);
        String role = classId == null ? path : path + ":" + classId.getPath();
        UUID owner = MagicRealmsReflection.contractorUuid(actor);
        String activity;
        if (MagicRealmsReflection.isSittingInChair(actor)) {
            activity = "activity.mcamobcompat.sitting";
        } else if (MagicRealmsReflection.isStunned(actor)) {
            activity = "activity.mcamobcompat.stunned";
        } else if (MagicRealmsReflection.isInCombat(actor) || actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
        } else if (owner != null) {
            activity = MagicRealmsReflection.isPatrolMode(actor)
                    ? "activity.mcamobcompat.patrolling"
                    : "activity.mcamobcompat.following";
        } else {
            activity = "activity.mcamobcompat.idle";
        }
        return new NativeRoleState(role, owner, activity, false);
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }
}
