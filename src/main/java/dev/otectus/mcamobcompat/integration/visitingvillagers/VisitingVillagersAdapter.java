package dev.otectus.mcamobcompat.integration.visitingvillagers;

import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Visiting Villagers ({@code visitingvillagers} by redstone3game) adapter for temporary
 * {@code visitor}, {@code baby_visitor}, and {@code wandering_visitor} guests.
 *
 * <p>Treats every visitor as a strict temporary guest ({@link Residency#VISITOR},
 * {@link #allowsSettlement()} = {@code false}), preserving live native offers, schedules, sunset
 * / day / sleep departure goals, and child age restrictions on {@code baby_visitor}.
 */
public final class VisitingVillagersAdapter extends NativeCharacterAdapter {

    public static final VisitingVillagersAdapter INSTANCE = new VisitingVillagersAdapter();

    public static final String VISITOR = "visitor";
    public static final String BABY_VISITOR = "baby_visitor";
    public static final String WANDERING_VISITOR = "wandering_visitor";

    public static final Set<String> ELIGIBLE_PATHS = Set.of(VISITOR, BABY_VISITOR, WANDERING_VISITOR);
    private static final Set<String> CHILD_BLOCKED_COMMANDS = Set.of(
            "flirt", "kiss", "hug", "propose", "marry", "procreate", "divorce", "engage", "ask_to_marry");

    private static final int PAUSE_TICKS = 200;
    private static final double SLEEP_CHECK_RADIUS_SQR = 625.0D;

    private VisitingVillagersAdapter() {
        super(ModIds.VISITING_VILLAGERS, ModIntegrations.visitingVillagers());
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
        return false;
    }

    @Override
    public boolean hostileRole() {
        return false;
    }

    @Override
    public boolean decidesMcaActions() {
        return true;
    }

    @Override
    public boolean allowsSettlement() {
        return false;
    }

    @Override
    public boolean bridgesActors() {
        return ModIntegrations.visitingVillagers().mcaCharacters();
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
        return ModIntegrations.visitingVillagers().appearanceMode();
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
                .isVisitingVillagersPath(namespace, path);
    }

    private static String entityPath(Mob actor) {
        if (actor == null) {
            return "";
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id == null ? "" : id.getPath();
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        return actor != null;
    }

    @Override
    public CharacterInfo.Standing standing(Mob actor) {
        return CharacterInfo.Standing.VISITOR;
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.VISITOR;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.visitingVillagers().showsNameTag();
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public int socialPauseTicks(Mob actor) {
        return PAUSE_TICKS;
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        if (actor == null) {
            return true;
        }
        if (actor instanceof AbstractVillager villager && villager.getTradingPlayer() != null) {
            return true;
        }
        return actor.hurtTime > 0 || actor.isOnFire() || actor.isFreezing();
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return SocialAccess.refused(VanillaPolicy.ACTOR_UNAVAILABLE);
        }
        if (actor instanceof AbstractVillager villager
                && villager.getTradingPlayer() != null
                && villager.getTradingPlayer() != player) {
            return SocialAccess.refused(VanillaPolicy.TRADER_TRADING);
        }
        return SocialAccess.ALLOWED;
    }

    @Override
    public boolean clientMayTalk(Mob actor) {
        return actor != null && actor.isAlive();
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        return actor != null && !actor.isBaby() && actor instanceof AbstractVillager;
    }

    @Override
    public boolean hasNativeInterface(Mob actor) {
        return tradesNatively(actor);
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem) {
            return true;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id != null && ModIds.VISITING_VILLAGERS.equals(id.getNamespace());
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR);
        if (opensMcaInteraction()) {
            set.add(Capability.MCA_INTERACTION);
        }
        if (appearanceMode() == AppearanceMode.MCA) {
            set.add(Capability.MCA_APPEARANCE);
        }
        if (tradesNatively(actor)) {
            set.add(Capability.NATIVE_INTERFACE);
        }
        return set;
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        SocialAccess access = socialAccess(actor, player);
        if (!access.allowed()) {
            return McaAction.refuse(access.reasonKey());
        }
        String verb = command == null ? "" : command.trim().toLowerCase(Locale.ROOT);
        if (actor != null && actor.isBaby()) {
            if ("trade".equals(verb)) {
                return McaAction.refuse("message.mcamobcompat.visitingvillagers.child_no_trade");
            }
            if (CHILD_BLOCKED_COMMANDS.contains(verb)
                    || ("gift".equals(verb) && McaBinding.isCommitmentGift(player.getMainHandItem()))) {
                return McaAction.refuse("message.mcamobcompat.visitingvillagers.child_restricted");
            }
        }
        if ("stay_in_village".equals(verb)) {
            return McaAction.refuse("message.mcamobcompat.visitingvillagers.cannot_settle");
        }
        return VanillaPolicy.traderAction(access, command,
                McaBinding.isCommitmentGift(player.getMainHandItem()), false);
    }

    @Override
    public Set<String> admittedDialogueAnswers(Mob actor, ServerPlayer player, String question) {
        return Set.of();
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return openNativeInterface(player, actor, InteractionHand.MAIN_HAND);
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        if (player == null || actor == null || !actor.isAlive() || actor.isRemoved()
                || player.level() != actor.level() || player.distanceToSqr(actor) > 64.0D) {
            return InteractionResult.FAIL;
        }
        if (!tradesNatively(actor)) {
            player.displayClientMessage(
                    Component.translatable("message.mcamobcompat.visitingvillagers.child_no_trade", actor.getName()),
                    true);
            return InteractionResult.FAIL;
        }
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, InteractionHand.MAIN_HAND));
    }

    /**
     * Distinguishes Visiting Villagers' natural day/night/sleep despawn goals from chunk unloads
     * or deaths without falsely converting guests into dead villagers.
     */
    @Override
    public DepartureCause departureCause(Mob actor) {
        if (actor == null || actor.getRemovalReason() != Entity.RemovalReason.DISCARDED) {
            return null;
        }
        if (VanillaDepartures.inDespawnCheck(actor)) {
            return DepartureCause.DESPAWN;
        }
        if (actor.isPersistenceRequired() || actor.level() == null) {
            return null;
        }
        if (actor instanceof AbstractVillager villager && villager.getTradingPlayer() != null) {
            return null;
        }
        String path = entityPath(actor);
        boolean sleepingPlayerNear = actor.level().players().stream()
                .anyMatch(p -> p.isSleeping() && p.distanceToSqr(actor) < SLEEP_CHECK_RADIUS_SQR);
        if (sleepingPlayerNear) {
            return DepartureCause.DESPAWN;
        }
        if (WANDERING_VISITOR.equals(path)) {
            return (actor.level().isDay() || actor.level().isNight()) ? DepartureCause.DESPAWN : null;
        }
        return actor.level().isNight() ? DepartureCause.DESPAWN : null;
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        return false;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        identity.setBaby(actor != null && actor.isBaby());
        int index = Math.floorMod(identity.getUUID().hashCode(), 4);
        String pool = WANDERING_VISITOR.equals(entityPath(actor)) ? "wandering_trader" : "worker";
        McaBinding.setClothes(identity, "mcamobcompat:skins/clothing/" + pool + "/" + index + ".png");
    }

    @Override
    public void maintainIdentity(Mob actor, Villager identity) {
        if (actor != null && identity.isBaby() != actor.isBaby()) {
            identity.setBaby(actor.isBaby());
        }
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String activity;
        if (actor instanceof AbstractVillager av && av.getTradingPlayer() != null) {
            activity = "activity.mcamobcompat.trading";
        } else if (actor != null && (actor.hurtTime > 0 || actor.isOnFire() || actor.isFreezing())) {
            activity = "activity.mcamobcompat.fleeing";
        } else {
            activity = "activity.mcamobcompat.travelling";
        }
        return new NativeRoleState(entityPath(actor), null, activity, false);
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }
}
