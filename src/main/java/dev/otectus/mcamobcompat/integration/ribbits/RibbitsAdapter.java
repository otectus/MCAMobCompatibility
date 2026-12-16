package dev.otectus.mcamobcompat.integration.ribbits;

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
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.Merchant;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Ribbits ({@code ribbits:ribbit}) adapter supporting independent MCA villager behavior and
 * opt-in themed frog-villager appearance while preserving native trades, home-binding with Amethyst
 * Shards, music, and profession visuals.
 */
public final class RibbitsAdapter extends NativeCharacterAdapter {

    public static final RibbitsAdapter INSTANCE = new RibbitsAdapter();

    private RibbitsAdapter() {
        super("ribbits", ModIntegrations.ribbits());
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
        RibbitsModule mod = ModIntegrations.ribbits();
        return mod.mcaCharacters() || mod.usesRibbitMcaAppearance();
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.ribbits().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.ribbits().mcaCharacters();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.ribbits().usesRibbitMcaAppearance() ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && RibbitRole.isEligibleEntity(id.getNamespace(), id.getPath());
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
        return CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return mcaSocialBehavior();
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.ribbits().showsNameTag();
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
        RibbitRole role = resolveRole(actor);
        McaBinding.setClothes(identity, role.outfit(identity.getUUID()));
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof SpawnEggItem || super.isNativeTool(stack));
    }

    /**
     * Ribbits' own sneaking click with an Amethyst Shard, which sets a Ribbit's home: an item gesture of the native
     * mod's, left to it untouched like a lead, on both sides by the click's own sneak flag.
     */
    @Override
    public boolean passesThroughNativeInteract(Mob actor, Player player, InteractionHand hand) {
        return player != null && hand != null && player.isSecondaryUseActive()
                && player.getItemInHand(hand).is(Items.AMETHYST_SHARD);
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        if (actor instanceof Merchant merchant && !merchant.getOffers().isEmpty()) {
            return true;
        }
        return resolveRole(actor).tradesNatively();
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, InteractionHand.MAIN_HAND));
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.AMETHYST_SHARD)) {
            return GuardInteractions.withCrouch(player, true,
                    () -> GuardInteractions.interactAfterHook(player, actor, hand));
        }
        if (tradesNatively(actor)) {
            return openNativeTrade(player, actor);
        }
        player.displayClientMessage(Component.translatable("message.mcamobcompat.ribbits.no_trade"), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        RibbitRole role = resolveRole(actor);
        return new NativeRoleState(role.professionPath(), null, LandOrderHelper.activityKey(actor), false);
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
        LandOrderHelper.tickOrders(actor, 1.1D);
    }

    public static RibbitRole resolveRole(Mob actor) {
        return RibbitRole.ofProfession(RibbitsReflection.professionId(actor).orElse("ribbits:nitwit"));
    }
}
