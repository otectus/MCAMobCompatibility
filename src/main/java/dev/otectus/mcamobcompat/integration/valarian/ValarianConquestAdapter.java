package dev.otectus.mcamobcompat.integration.valarian;

import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Valarian Conquest ({@code valarian_conquest}) adapter for citizens, fighters, and faction lords.
 *
 * <p>Covers {@code male_citizen}, {@code female_citizen}, {@code soldier}, and {@code archer}.
 * Excludes {@code troll}, siege weapons ({@code cannon}, {@code ballista}, {@code catapult},
 * {@code battering_ram}), vehicles/gates, and projectiles.
 *
 * <p>Enforces per-player faction allegiance cleanly: an enemy faction soldier/archer is hostile
 * toward outsiders or rival factions without ever becoming a globally redeemable outlaw.
 */
public final class ValarianConquestAdapter extends NativeCharacterAdapter {

    public static final ValarianConquestAdapter INSTANCE = new ValarianConquestAdapter();

    public static final String MALE_CITIZEN = "male_citizen";
    public static final String FEMALE_CITIZEN = "female_citizen";
    public static final String SOLDIER = "soldier";
    public static final String ARCHER = "archer";

    public static final Set<String> ELIGIBLE_PATHS = Set.of(MALE_CITIZEN, FEMALE_CITIZEN, SOLDIER, ARCHER);
    private static final Set<String> NATIVE_WAND_PATHS = Set.of(
            "command_wand", "patrol_wand", "npc_wand", "mount_wand");

    private static final double INTERACT_RANGE_SQR = 64.0D;
    private static final int ORDER_DURATION_TICKS = 7_200_000;
    private static final int FOLLOW_DURATION_TICKS = 2_700_000;

    private ValarianConquestAdapter() {
        super("valarian_conquest", ModIntegrations.valarianConquest());
    }

    @Override
    public Optional<String> bindingProblem() {
        return ValarianConquestReflection.bindingProblem();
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
        return ModIntegrations.valarianConquest().mcaCharacters();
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
        return ModIntegrations.valarianConquest().appearanceMode();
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
                .isValarianEligiblePath(namespace, path);
    }

    private static String entityPath(Mob actor) {
        if (actor == null) {
            return "";
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id == null ? "" : id.getPath();
    }

    public static boolean isFighter(Mob actor) {
        String path = entityPath(actor);
        return SOLDIER.equals(path) || ARCHER.equals(path);
    }

    public static boolean isCitizen(Mob actor) {
        String path = entityPath(actor);
        return MALE_CITIZEN.equals(path) || FEMALE_CITIZEN.equals(path);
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
        return ModIntegrations.valarianConquest().showsNameTag();
    }

    @Override
    public boolean hostileRole() {
        return false;
    }

    @Override
    public CharacterInfo.Standing standing(Mob actor) {
        return isFighter(actor) ? CharacterInfo.Standing.SERVICE : CharacterInfo.Standing.RESIDENT;
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.RESIDENT;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return isFighter(actor) ? CombatPolicy.Kind.NATIVE_COMBATANT : CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    /**
     * Evaluates allegiance against a specific player without conflating faction enemies with
     * redeemable outlaws.
     */
    public static boolean isHostileToPlayer(boolean fighter, boolean activelyTargetingPlayer,
                                            UUID ownerUuid, String actorTeam,
                                            UUID playerUuid, String playerTeam) {
        return dev.otectus.mcamobcompat.integration.NewIntegrationsPolicy.isValarianHostileToPlayer(
                fighter, activelyTargetingPlayer, ownerUuid, actorTeam, playerUuid, playerTeam);
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        if (actor == null) {
            return false;
        }
        boolean targeting = player != null && actor.getTarget() == player;
        if (player == null) {
            String team = ValarianConquestReflection.teamName(actor);
            return isFighter(actor) && !team.isEmpty() && !"Neutral".equalsIgnoreCase(team);
        }
        return isHostileToPlayer(
                isFighter(actor),
                targeting,
                ValarianConquestReflection.ownerUuid(actor),
                ValarianConquestReflection.teamName(actor),
                player.getUUID(),
                ValarianConquestReflection.teamName(player));
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        return actor != null && actor.getTarget() != null;
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return SocialAccess.refused(VanillaPolicy.ACTOR_UNAVAILABLE);
        }
        if (isHostileTo(actor, player)) {
            return SocialAccess.refused("message.mcamobcompat.valarian.enemy_faction");
        }
        if (actor.getTarget() != null) {
            return SocialAccess.refused("message.mcamobcompat.valarian.in_combat");
        }
        return SocialAccess.ALLOWED;
    }

    @Override
    public boolean clientMayTalk(Mob actor) {
        return actor != null && actor.isAlive();
    }

    @Override
    public boolean hasNativeInterface(Mob actor) {
        return supports(actor);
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
        return McaAction.PASS;
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem) {
            return true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return itemId != null && ModIds.VALARIAN_CONQUEST.equals(itemId.getNamespace())
                && NATIVE_WAND_PATHS.contains(itemId.getPath());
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
        if (MALE_CITIZEN.equals(entityPath(actor))) {
            set.add(Capability.HOST_REPLACEMENT);
        }
        if (ValarianConquestReflection.isClaimed(actor) || isFighter(actor)) {
            set.add(Capability.FOLLOW);
            set.add(Capability.STAY);
            set.add(Capability.MOVE);
            set.add(Capability.ADDON_TARGETS);
        }
        return set;
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        if (player == null || actor == null || !actor.isAlive() || actor.isRemoved()
                || player.level() != actor.level()
                || player.distanceToSqr(actor) > INTERACT_RANGE_SQR) {
            return InteractionResult.FAIL;
        }
        if (isHostileTo(actor, player)) {
            player.displayClientMessage(
                    Component.translatable("message.mcamobcompat.valarian.enemy_faction", actor.getName()), true);
            return InteractionResult.FAIL;
        }
        if (ValarianConquestReflection.isLord(actor)) {
            String actorTeam = ValarianConquestReflection.teamName(actor);
            String playerTeam = ValarianConquestReflection.teamName(player);
            if (actorTeam.isEmpty() || !actorTeam.equals(playerTeam)) {
                player.displayClientMessage(
                        Component.translatable("message.mcamobcompat.valarian.lord_faction", actor.getName()), true);
                return InteractionResult.FAIL;
            }
            return ValarianConquestReflection.openLordMenu(player, actor)
                    ? InteractionResult.SUCCESS : InteractionResult.FAIL;
        }
        if (!canOpenInventoryMenu(player, actor)) {
            player.displayClientMessage(
                    Component.translatable("message.mcamobcompat.valarian.not_owner", actor.getName()), true);
            return InteractionResult.FAIL;
        }
        return GuardInteractions.withCrouch(player, true,
                () -> ValarianConquestReflection.openNpcInventory(player, actor)
                        ? InteractionResult.SUCCESS : InteractionResult.FAIL);
    }

    private boolean canOpenInventoryMenu(ServerPlayer player, Mob actor) {
        UUID owner = ValarianConquestReflection.ownerUuid(actor);
        if (owner != null) {
            return owner.equals(player.getUUID());
        }
        String actorTeam = ValarianConquestReflection.teamName(actor);
        if (isCitizen(actor) && actorTeam.isEmpty()) {
            return true;
        }
        String playerTeam = ValarianConquestReflection.teamName(player);
        if (!actorTeam.isEmpty() && actorTeam.equals(playerTeam)) {
            return true;
        }
        return player.isCreative();
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
        }
        UUID initiator = context == null ? null : context.initiator();
        UUID owner = ValarianConquestReflection.ownerUuid(actor);
        if (initiator == null || owner == null || !owner.equals(initiator)) {
            return CharacterCommand.Result.refused("message.mcamobcompat.valarian.not_owner");
        }
        CompoundTag data = actor.getPersistentData();
        switch (command) {
            case FOLLOW -> {
                ValarianConquestReflection.applyEffect(actor,
                        ValarianConquestReflection.EFFECT_FOLLOW, FOLLOW_DURATION_TICKS);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_GUARD);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_STAND_GROUND);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_PATROL_POINTS);
                data.putString(ValarianConquestReflection.KEY_FOLLOW_OWNER, initiator.toString());
                data.putBoolean("group1", false);
                return CharacterCommand.Result.APPLIED;
            }
            case STAY -> {
                ValarianConquestReflection.applyEffect(actor,
                        ValarianConquestReflection.EFFECT_STAND_GROUND, ORDER_DURATION_TICKS);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_FOLLOW);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_GUARD);
                return CharacterCommand.Result.APPLIED;
            }
            case MOVE -> {
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_FOLLOW);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_STAND_GROUND);
                ValarianConquestReflection.removeEffect(actor, ValarianConquestReflection.EFFECT_GUARD);
                return CharacterCommand.Result.APPLIED;
            }
        }
        return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        if (actor == null) {
            return Optional.empty();
        }
        if (ValarianConquestReflection.hasEffect(actor, ValarianConquestReflection.EFFECT_FOLLOW)) {
            UUID leader = ValarianConquestReflection.ownerUuid(actor);
            String followRaw = actor.getPersistentData().getString(ValarianConquestReflection.KEY_FOLLOW_OWNER);
            if (followRaw != null && !followRaw.isBlank()) {
                try {
                    leader = UUID.fromString(followRaw);
                } catch (IllegalArgumentException ignored) {
                }
            }
            return Optional.of(new CharacterCommand.Movement(CharacterCommand.FOLLOW, leader));
        }
        if (ValarianConquestReflection.hasEffect(actor, ValarianConquestReflection.EFFECT_STAND_GROUND)) {
            return Optional.of(CharacterCommand.Movement.of(CharacterCommand.STAY));
        }
        return Optional.of(CharacterCommand.Movement.of(CharacterCommand.MOVE));
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        if (actor == null || target == null) {
            return false;
        }
        UUID owner = ValarianConquestReflection.ownerUuid(actor);
        if (owner != null && owner.equals(target.getUUID())) {
            return false;
        }
        String actorTeam = ValarianConquestReflection.teamName(actor);
        String targetTeam = ValarianConquestReflection.teamName(target);
        return actorTeam.isEmpty() || !actorTeam.equals(targetTeam);
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        int variant = Math.max(0, ValarianConquestReflection.textureVariant(actor));
        int index = Math.floorMod(variant + identity.getUUID().hashCode(), 4);
        String pool;
        if (ValarianConquestReflection.isLord(actor)) {
            pool = "noble";
        } else if (isFighter(actor)) {
            pool = "recruit";
        } else {
            pool = "worker";
        }
        McaBinding.setClothes(identity, "mcamobcompat:skins/clothing/" + pool + "/" + index + ".png");
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String role = ValarianConquestReflection.isLord(actor) ? "lord" : entityPath(actor);
        UUID owner = ValarianConquestReflection.ownerUuid(actor);
        String activity;
        if (actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
        } else if (ValarianConquestReflection.hasEffect(actor, ValarianConquestReflection.EFFECT_FOLLOW)) {
            activity = "activity.mcamobcompat.following";
        } else if (ValarianConquestReflection.hasEffect(actor, ValarianConquestReflection.EFFECT_STAND_GROUND)) {
            activity = "activity.mcamobcompat.holding";
        } else if (ValarianConquestReflection.hasEffect(actor, ValarianConquestReflection.EFFECT_GUARD)) {
            activity = "activity.mcamobcompat.guarding";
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
