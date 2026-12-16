package dev.otectus.mcamobcompat.integration.goblins;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.LandOrderHelper;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Goblin's Tyranny ({@code goblins_tyranny}) adapter for the 6 peaceful/neutral villager-like Goblins.
 *
 * <p>Preserves Bartender/Merchant/Blacksmith GUIs, Wanderer coin bartering, the Blacksmith's
 * native {@code goblins_disguise} requirement, Bard music, Drunk Goblin skin variants, and
 * cross-mod Dwarf vs. Goblin faction combat.
 */
public final class GoblinsTyrannyAdapter extends NativeCharacterAdapter {

    public static final GoblinsTyrannyAdapter INSTANCE = new GoblinsTyrannyAdapter();
    private static final ResourceLocation COIN_ID = McaMobCompat.location(ModIds.GOBLINS_TYRANNY, "coin");

    private GoblinsTyrannyAdapter() {
        super("goblins_tyranny", ModIntegrations.goblinsTyranny());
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
        GoblinsTyrannyModule mod = ModIntegrations.goblinsTyranny();
        return mod.mcaCharacters() || mod.usesGoblinMcaAppearance();
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.goblinsTyranny().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.goblinsTyranny().mcaCharacters();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.goblinsTyranny().usesGoblinMcaAppearance()
                ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public boolean supports(Mob actor) {
        return resolveRole(actor) != null;
    }

    @Override
    public Residency residency(Mob actor) {
        return resolveRole(actor) == GoblinRole.WANDERER ? Residency.VISITOR : Residency.RESIDENT;
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return resolveRole(actor) == GoblinRole.WANDERER && !actor.isPersistenceRequired()
                ? DepartureCause.DESPAWN : null;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        GoblinRole role = resolveRole(actor);
        return role != null && role.isCombatant()
                ? CombatPolicy.Kind.NATIVE_COMBATANT : CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return mcaSocialBehavior() && combatKind(actor) == CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        return isHostileTo(actor, player)
                ? SocialAccess.refused("message.mcamobcompat.goblins.hostile")
                : SocialAccess.ALLOWED;
    }

    @Override
    public boolean closesOvertakenSessions() {
        return true;
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        if (!mcaSocialBehavior()) {
            return false;
        }
        if (attacker == null) {
            return true;
        }
        if (actor != null && actor.getTarget() == attacker) {
            return false;
        }
        ResourceLocation attackerId = EntityType.getKey(attacker.getType());
        return attackerId == null || !ModIds.DWARFS_TYRANNY.equals(attackerId.getNamespace());
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.goblinsTyranny().showsNameTag();
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR, Capability.NATIVE_INTERFACE);
        if (opensMcaInteraction()) {
            set.add(Capability.MCA_INTERACTION);
            if (!isStationary(actor)) {
                set.add(Capability.FOLLOW);
                set.add(Capability.STAY);
                set.add(Capability.MOVE);
            }
        }
        if (appearanceMode() == AppearanceMode.MCA) {
            set.add(Capability.MCA_APPEARANCE);
        }
        return set;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        GoblinRole role = resolveRole(actor);
        if (role != null) {
            McaBinding.setClothes(identity, role.outfit(identity.getUUID()));
        }
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof SpawnEggItem || super.isNativeTool(stack));
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        GoblinRole role = resolveRole(actor);
        return role != null && role.tradesNatively();
    }

    @Override
    public boolean hasNativeInterface(Mob actor) {
        return tradesNatively(actor);
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        GoblinRole role = resolveRole(actor);
        if (role == GoblinRole.WANDERER) {
            ItemStack main = player.getMainHandItem();
            ResourceLocation heldId = main.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(main.getItem());
            if (!COIN_ID.equals(heldId)) {
                player.displayClientMessage(
                        Component.translatable("message.mcamobcompat.goblins.wanderer_coin"), true);
                return InteractionResult.CONSUME;
            }
        }
        return openNativeInterface(player, actor, InteractionHand.MAIN_HAND);
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        GoblinRole role = resolveRole(actor);
        if (role == null || !role.tradesNatively()) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.goblins.no_shop"), true);
            return InteractionResult.SUCCESS;
        }
        if (role == GoblinRole.WANDERER) {
            ItemStack main = player.getItemInHand(hand);
            ResourceLocation heldId = main.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(main.getItem());
            if (!COIN_ID.equals(heldId) && !isNativeTool(actor, main)) {
                player.displayClientMessage(
                        Component.translatable("message.mcamobcompat.goblins.wanderer_coin"), true);
                return InteractionResult.CONSUME;
            }
        }
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, hand));
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        GoblinRole role = resolveRole(actor);
        String roleId = role == null ? EntityType.getKey(actor.getType()).getPath() : role.entityPath();
        String activity = actor.getTarget() != null ? "activity.mcamobcompat.fighting"
                : LandOrderHelper.activityKey(actor);
        return new NativeRoleState(roleId, null, activity, false);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        if (isStationary(actor) && command != CharacterCommand.STAY) {
            return CharacterCommand.Result.refused("message.mcamobcompat.command.stationary_merchant");
        }
        return LandOrderHelper.applyCommand(context, actor, command);
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        return LandOrderHelper.nativeMovement(actor);
    }

    @Override
    public void tickOrders(Mob actor) {
        if (isStationary(actor)) {
            return;
        }
        LandOrderHelper.tickOrders(actor, 1.05D);
    }

    private static boolean isStationary(Mob actor) {
        return actor.getAttributeBaseValue(Attributes.MOVEMENT_SPEED) <= 0.01D;
    }

    public static GoblinRole resolveRole(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return null;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id == null ? null : GoblinRole.of(id.getNamespace(), id.getPath());
    }
}
