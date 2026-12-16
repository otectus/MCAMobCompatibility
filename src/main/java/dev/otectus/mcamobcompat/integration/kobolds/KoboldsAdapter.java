package dev.otectus.mcamobcompat.integration.kobolds;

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
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Kobolds! ({@code kobolds}) adapter for adult friendly/neutral Kobolds.
 *
 * <p>Excludes {@code kobold_child} (and 1.21.1 babies), {@code kobold_zombie}, and
 * {@code kobold_skeleton}; never renames actors so Easter-egg skins and juvenile growth remain intact;
 * passes through unfound {@code kobold_rascal} clicks for native hide-and-seek reward bundles.
 */
public final class KoboldsAdapter extends NativeCharacterAdapter {

    public static final KoboldsAdapter INSTANCE = new KoboldsAdapter();

    private KoboldsAdapter() {
        super("kobolds", ModIntegrations.kobolds());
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
        KoboldsModule mod = ModIntegrations.kobolds();
        return mod.mcaCharacters() || mod.usesKoboldMcaAppearance();
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.kobolds().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.kobolds().mcaCharacters();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.kobolds().usesKoboldMcaAppearance() ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && KoboldRole.isEligibleEntity(id.getNamespace(), id.getPath());
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        return actor != null && !actor.isBaby();
    }

    @Override
    public Residency residency(Mob actor) {
        return resolveRole(actor) == KoboldRole.RASCAL ? Residency.VISITOR : Residency.RESIDENT;
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return resolveRole(actor) == KoboldRole.RASCAL ? DepartureCause.DESPAWN : null;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        KoboldRole role = resolveRole(actor);
        return role != null && role.isCombatant()
                ? CombatPolicy.Kind.NATIVE_COMBATANT : CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return mcaSocialBehavior() && combatKind(actor) == CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        if (!mcaSocialBehavior()) {
            return false;
        }
        return actor == null || attacker == null || actor.getTarget() != attacker;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.kobolds().showsNameTag();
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
            set.add(Capability.FOLLOW);
            set.add(Capability.STAY);
            set.add(Capability.MOVE);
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
        KoboldRole role = resolveRole(actor);
        if (role != null) {
            McaBinding.setClothes(identity, role.outfit(identity.getUUID()));
        }
    }

    @Override
    public boolean passesThroughNativeInteract(Mob actor, Player player, InteractionHand hand) {
        if (resolveRole(actor) != KoboldRole.RASCAL) {
            return false;
        }
        return actor.level().isClientSide ? actor.isInvisible() : !KoboldsReflection.isFound(actor);
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof SpawnEggItem || super.isNativeTool(stack));
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        KoboldRole role = resolveRole(actor);
        return role != null && role.tradesNatively();
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        KoboldRole role = resolveRole(actor);
        ItemStack held = player.getItemInHand(hand);
        if (role != null && role.tradesNatively()
                && !acceptsBarterCurrency(role, held)
                && !isNativeTool(actor, held)) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.kobolds.trade_currency"), true);
            return InteractionResult.CONSUME;
        }
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, hand));
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        KoboldRole role = resolveRole(actor);
        ItemStack main = player.getMainHandItem();
        if (!acceptsBarterCurrency(role, main)) {
            player.displayClientMessage(Component.translatable("message.mcamobcompat.kobolds.trade_currency"), true);
            return InteractionResult.CONSUME;
        }
        return openNativeInterface(player, actor, InteractionHand.MAIN_HAND);
    }

    public static boolean acceptsBarterCurrency(KoboldRole role, ItemStack stack) {
        if (role == null || !role.tradesNatively() || stack.isEmpty()) {
            return false;
        }
        if (role == KoboldRole.CAPTAIN) {
            return stack.is(KoboldsModule.CAPTAIN_TIER_ONE)
                    || stack.is(KoboldsModule.CAPTAIN_TIER_TWO)
                    || stack.is(KoboldsModule.CAPTAIN_TIER_THREE);
        }
        return stack.is(Items.EMERALD);
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        KoboldRole role = resolveRole(actor);
        String roleId = role == null ? EntityType.getKey(actor.getType()).getPath() : role.roleId();
        return new NativeRoleState(roleId, null, LandOrderHelper.activityKey(actor), false);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        return LandOrderHelper.applyCommand(context, actor, command);
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        return LandOrderHelper.nativeMovement(actor);
    }

    @Override
    public void tickOrders(Mob actor) {
        if (!actor.getOffhandItem().isEmpty() && actor.getTarget() == null) {
            // Let active barter / warrior training finish cleanly without overriding movement.
            return;
        }
        LandOrderHelper.tickOrders(actor, 1.15D);
    }

    public static KoboldRole resolveRole(Mob actor) {
        if (actor == null) {
            return null;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        if (id == null) {
            return null;
        }
        return KoboldRole.of(id.getPath(),
                KoboldsReflection.isEnchanter(actor),
                KoboldsReflection.isEngineer(actor),
                KoboldsReflection.isWarrior(actor));
    }
}
