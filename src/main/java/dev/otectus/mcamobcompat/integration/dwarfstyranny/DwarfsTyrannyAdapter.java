package dev.otectus.mcamobcompat.integration.dwarfstyranny;

import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.LandOrderHelper;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.combat.VillageDefender;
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
import java.util.Optional;
import java.util.Set;

/**
 * Dwarf's Tyranny ({@code dwarfs_tyranny}) adapter for the 6 living colony dwarves.
 *
 * <p>Preserves native shops ({@code dwarf_blacksmith}, {@code dwarf_innkeeper},
 * {@code dwarf_jeweler}), {@code dwarf_king} Quests GUI, daily Gem Requests on {@code dwarf_villager},
 * Dwarf Reputation hostility/refusal thresholds, colony guard defense, Easter-egg custom names,
 * and cross-mod Dwarf vs. Goblin hostility.
 */
public final class DwarfsTyrannyAdapter extends NativeCharacterAdapter {

    public static final DwarfsTyrannyAdapter INSTANCE = new DwarfsTyrannyAdapter();

    private final VillageDefender defender = new VillageDefender() {
        @Override
        public boolean enabled() {
            return isActive() && mcaSocialBehavior();
        }

        @Override
        public boolean againstPlayers() {
            return false;
        }

        @Override
        public int range() {
            return 28;
        }

        @Override
        public int maxAlerted() {
            return 4;
        }

        @Override
        public boolean answers(Mob mob, LivingEntity threat) {
            if (resolveRole(mob) != DwarfRole.GUARD || threat == null || threat instanceof Player
                    || McaEntities.isMcaVillager(threat) || GuardProxy.isProxy(threat)) {
                return false;
            }
            ResourceLocation id = EntityType.getKey(threat.getType());
            return id == null || !DwarfRole.isEligibleEntity(id.getNamespace(), id.getPath());
        }
    };

    private DwarfsTyrannyAdapter() {
        super("dwarfs_tyranny", ModIntegrations.dwarfsTyranny());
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
        DwarfsTyrannyModule mod = ModIntegrations.dwarfsTyranny();
        return mod.mcaCharacters() || mod.usesDwarfMcaAppearance();
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.dwarfsTyranny().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.dwarfsTyranny().mcaCharacters();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.dwarfsTyranny().usesDwarfMcaAppearance()
                ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public boolean supports(Mob actor) {
        return resolveRole(actor) != null;
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.RESIDENT;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        DwarfRole role = resolveRole(actor);
        return role != null && role.isCombatant()
                ? CombatPolicy.Kind.NATIVE_COMBATANT : CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return mcaSocialBehavior() && combatKind(actor) == CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public VillageDefender villageDefender() {
        return defender;
    }

    @Override
    public boolean vetoesVillagerTarget(Mob actor, LivingEntity villager) {
        return true;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        if (actor.getTarget() == player) {
            return true;
        }
        DwarfRole role = resolveRole(actor);
        if ((role == DwarfRole.GUARD || role == DwarfRole.KING)
                && !player.isCreative() && !player.isSpectator()) {
            return DwarfsTyrannyReflection.reputation(actor, player) <= -5.0D;
        }
        return false;
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (isHostileTo(actor, player)) {
            return SocialAccess.refused("message.mcamobcompat.dwarfstyranny.hostile");
        }
        DwarfRole role = resolveRole(actor);
        double rep = DwarfsTyrannyReflection.reputation(actor, player);
        if ((role == DwarfRole.KING && rep <= -5.0D) || (role != DwarfRole.KING && rep <= -2.0D)) {
            return SocialAccess.refused("message.mcamobcompat.dwarfstyranny.distrusted");
        }
        return SocialAccess.ALLOWED;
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
        if (attacker instanceof Player player && isHostileTo(actor, player)) {
            return false;
        }
        ResourceLocation attackerId = EntityType.getKey(attacker.getType());
        return attackerId == null || !ModIds.GOBLINS_TYRANNY.equals(attackerId.getNamespace());
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.dwarfsTyranny().showsNameTag();
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        DwarfRole role = resolveRole(actor);
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR, Capability.NATIVE_INTERFACE);
        if (opensMcaInteraction()) {
            set.add(Capability.MCA_INTERACTION);
            if (role != DwarfRole.KING) {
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
        DwarfRole role = resolveRole(actor);
        if (role != null) {
            int variant = DwarfsTyrannyReflection.textureVariant(actor);
            McaBinding.setClothes(identity, role.outfit(variant, identity.getUUID()));
        }
    }

    @Override
    public boolean passesThroughNativeInteract(Mob actor, Player player, InteractionHand hand) {
        if (resolveRole(actor) != DwarfRole.VILLAGER || player == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.isEmpty()) {
            return false;
        }
        String requested = DwarfsTyrannyReflection.requestedGem(actor);
        if (requested.isEmpty()) {
            return false;
        }
        ResourceLocation heldId = BuiltInRegistries.ITEM.getKey(held.getItem());
        return heldId != null && heldId.toString().equals(requested);
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof SpawnEggItem || super.isNativeTool(stack));
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        DwarfRole role = resolveRole(actor);
        return role != null && (role.hasNativeShop() || role.hasNativeQuests());
    }

    @Override
    public boolean hasNativeInterface(Mob actor) {
        return tradesNatively(actor);
    }

    @Override
    public String primaryScreenButtonKey(Mob actor) {
        return resolveRole(actor) == DwarfRole.KING ? "gui.mcamobcompat.button.quests" : null;
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return openNativeInterface(player, actor, InteractionHand.MAIN_HAND);
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        DwarfRole role = resolveRole(actor);
        if (role != null && (role.hasNativeShop() || role.hasNativeQuests())) {
            return GuardInteractions.withCrouch(player, false,
                    () -> GuardInteractions.interactAfterHook(player, actor, hand));
        }
        player.displayClientMessage(Component.translatable("message.mcamobcompat.dwarfstyranny.no_shop"), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        DwarfRole role = resolveRole(actor);
        String roleId = role == null ? EntityType.getKey(actor.getType()).getPath() : role.entityPath();
        String activity = actor.getTarget() != null ? "activity.mcamobcompat.fighting"
                : LandOrderHelper.activityKey(actor);
        return new NativeRoleState(roleId, null, activity, false);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        if (resolveRole(actor) == DwarfRole.KING) {
            return CharacterCommand.Result.refused("message.mcamobcompat.dwarfstyranny.king_orders");
        }
        return LandOrderHelper.applyCommand(context, actor, command);
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        return LandOrderHelper.nativeMovement(actor);
    }

    @Override
    public void tickOrders(Mob actor) {
        if (resolveRole(actor) == DwarfRole.KING) {
            return;
        }
        LandOrderHelper.tickOrders(actor, 1.05D);
    }

    public static DwarfRole resolveRole(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return null;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id == null ? null : DwarfRole.of(id.getNamespace(), id.getPath());
    }
}
