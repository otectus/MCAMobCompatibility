package dev.otectus.mcamobcompat.integration.seadwellers;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterDepartures;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Realm RPG: Sea Dwellers Mermorphs as persistent MCA characters.
 *
 * <p><b>Full MCA social life alongside native barter.</b> Eligible Mermorphs (all 11 villager/wild
 * types on 1.20.1 and all 12 variants of {@code seadwellers:mermorph} on 1.21.1) are residents with
 * full MCA names, personalities, dialogue, gifts, hearts, marriage, children, family trees, and
 * underwater Follow/Stay/Move orders, while keeping Sea Dwellers' native bartering, currency
 * checks, cooldowns, Seashell role switching, and aquatic swimming movement.
 *
 * <p><b>Non-characters stay untouched.</b> {@code seadwellers:random_mermorph},
 * {@code seadwellers:ocean_dragon}, wildlife, and hostiles are never claimed.
 */
public final class SeaDwellersAdapter extends NativeCharacterAdapter {

    public static final SeaDwellersAdapter INSTANCE = new SeaDwellersAdapter();

    private static final String KEY_ORDER = McaMobCompat.MOD_ID + ":sea_order";
    private static final String KEY_LEADER = McaMobCompat.MOD_ID + ":sea_leader";
    private static final String KEY_STAY_X = McaMobCompat.MOD_ID + ":sea_stay_x";
    private static final String KEY_STAY_Y = McaMobCompat.MOD_ID + ":sea_stay_y";
    private static final String KEY_STAY_Z = McaMobCompat.MOD_ID + ":sea_stay_z";

    private static final String ORDER_MOVE = "MOVE";
    private static final String ORDER_FOLLOW = "FOLLOW";
    private static final String ORDER_STAY = "STAY";

    private SeaDwellersAdapter() {
        super("sea_dwellers", ModIntegrations.seaDwellers());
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
        return ModIntegrations.seaDwellers().bridgesCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return bridgesActors() && ModIntegrations.seaDwellers().opensMcaInteraction();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.seaDwellers().usesAquaticMcaAppearance() ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && SeaDwellerRole.isEligibleEntity(id.getNamespace(), id.getPath());
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.RESIDENT;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return true;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.seaDwellers().showsNameTag();
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        // Keeps MCA from overwriting aquatic clothes or assigning land villager trades while McaTraderConstraintHook
        // still exposes MCA's Trade button via tradesNatively(actor).
        return GuardProxy.NO_PROFESSION;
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
        return set;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        SeaDwellerRole role = resolveRole(actor);
        if (role != null) {
            McaBinding.setClothes(identity, role.outfit(identity.getUUID()));
        }
    }

    @Override
    public void maintainIdentity(Mob actor, Villager identity) {
        if (actor.isPersistenceRequired() || actor.getServer() == null) {
            return;
        }
        GuardIdentityData.Entry entry = GuardIdentityStore.get(actor.getServer()).find(actor.getUUID());
        if (entry != null && !CharacterDepartures.disposable(entry, identity)) {
            actor.setPersistenceRequired();
        }
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        // Wild 1.20.1 biome Mermorphs are not persistent until interacted with; if one despawns unmet,
        // archive/rollback cleanly instead of treating it as a live chunk unload.
        return actor != null && !actor.isPersistenceRequired() ? DepartureCause.DESPAWN : null;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return super.isHostileTo(actor, player) || hasMermorphRage(player);
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        Entity source = attacker instanceof Projectile projectile && projectile.getOwner() != null
                ? projectile.getOwner() : attacker;
        if (source == null) {
            return true;
        }
        if (actor != null && actor.getTarget() == source) {
            return false;
        }
        return !(source instanceof Player player && hasMermorphRage(player));
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor.getTarget() == player) {
            return SocialAccess.refused("message.mcamobcompat.character.hostile");
        }
        if (hasMermorphRage(player)) {
            return SocialAccess.refused("message.mcamobcompat.seadwellers.hostile_rage");
        }
        return SocialAccess.ALLOWED;
    }

    @Override
    public boolean closesOvertakenSessions() {
        return true;
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem || stack.is(SeaDwellersModule.SEASHELL_RANDOM)) {
            return true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return itemId != null && SeaDwellerRole.isSeashellItem(itemId.getNamespace(), itemId.getPath());
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        return supports(actor);
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return performBarter(player, actor);
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        return performBarter(player, actor);
    }

    private InteractionResult performBarter(ServerPlayer player, Mob actor) {
        boolean v120 = SeaDwellersReflection.variant(actor).isEmpty();
        SeaDwellerRole role = resolveRole(actor);
        boolean hadCurrency = false;
        if (v120 && role != null) {
            TagKey<Item> tag = currencyTag(role.currency120());
            hadCurrency = tag != null && (player.getMainHandItem().is(tag) || player.getOffhandItem().is(tag));
        }
        InteractionResult result = GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, InteractionHand.MAIN_HAND));
        if (v120 && role != null && !hadCurrency && !hasMermorphRage(player)) {
            player.displayClientMessage(
                    Component.translatable("info.mermorph_trade_" + role.currency120().tipSuffix()), true);
        }
        return result;
    }

    @Override
    public String hintKey() {
        return "message.mcamobcompat.seadwellers.hint";
    }

    @Override
    public Component roleLabel(Mob actor) {
        SeaDwellerRole role = resolveRole(actor);
        if (role != null) {
            return Component.translatable(role.translationKey());
        }
        return super.roleLabel(actor);
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        SeaDwellerRole role = resolveRole(actor);
        String roleId = role == null ? EntityType.getKey(actor.getType()).getPath() : role.id();
        String activity = switch (readOrder(actor)) {
            case ORDER_FOLLOW -> "activity.mcamobcompat.following";
            case ORDER_STAY -> "activity.mcamobcompat.holding";
            default -> actor.isInWaterOrBubble() ? "activity.mcamobcompat.wandering" : "";
        };
        return new NativeRoleState(roleId, null, activity, false);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        CompoundTag data = actor.getPersistentData();
        switch (command) {
            case FOLLOW -> {
                if (context.initiator() == null) {
                    return CharacterCommand.Result.refused("message.mcamobcompat.command.no_player");
                }
                data.putString(KEY_ORDER, ORDER_FOLLOW);
                data.putUUID(KEY_LEADER, context.initiator());
                clearStayAnchor(data);
                actor.setPersistenceRequired();
                actor.getNavigation().stop();
                return CharacterCommand.Result.APPLIED;
            }
            case STAY -> {
                data.putString(KEY_ORDER, ORDER_STAY);
                data.remove(KEY_LEADER);
                data.putDouble(KEY_STAY_X, actor.getX());
                data.putDouble(KEY_STAY_Y, actor.getY());
                data.putDouble(KEY_STAY_Z, actor.getZ());
                actor.setPersistenceRequired();
                actor.getNavigation().stop();
                actor.setZza(0.0F);
                actor.setYya(0.0F);
                return CharacterCommand.Result.APPLIED;
            }
            case MOVE -> {
                data.putString(KEY_ORDER, ORDER_MOVE);
                data.remove(KEY_LEADER);
                clearStayAnchor(data);
                actor.getNavigation().stop();
                return CharacterCommand.Result.APPLIED;
            }
        }
        return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        CompoundTag data = actor.getPersistentData();
        return switch (readOrder(actor)) {
            case ORDER_FOLLOW -> {
                UUID leader = data.hasUUID(KEY_LEADER) ? data.getUUID(KEY_LEADER) : null;
                yield Optional.of(new CharacterCommand.Movement(CharacterCommand.FOLLOW, leader));
            }
            case ORDER_STAY -> Optional.of(CharacterCommand.Movement.of(CharacterCommand.STAY));
            default -> Optional.of(CharacterCommand.Movement.of(CharacterCommand.MOVE));
        };
    }

    @Override
    public void tickOrders(Mob actor) {
        if (actor.getTarget() != null) {
            return;
        }
        String order = readOrder(actor);
        if (ORDER_STAY.equals(order)) {
            tickStay(actor);
        } else if (ORDER_FOLLOW.equals(order)) {
            tickFollow(actor);
        }
    }

    private static void tickStay(Mob actor) {
        CompoundTag data = actor.getPersistentData();
        double stayX = data.contains(KEY_STAY_X) ? data.getDouble(KEY_STAY_X) : actor.getX();
        double stayY = data.contains(KEY_STAY_Y) ? data.getDouble(KEY_STAY_Y) : actor.getY();
        double stayZ = data.contains(KEY_STAY_Z) ? data.getDouble(KEY_STAY_Z) : actor.getZ();
        double distSq = actor.distanceToSqr(stayX, stayY, stayZ);
        if (distSq > 2.25D) {
            if (actor.isInWaterRainOrBubble() && actor.tickCount % 10 == 0) {
                actor.getNavigation().moveTo(stayX, stayY, stayZ, 1.0D);
            }
        } else if (!actor.getNavigation().isDone()) {
            actor.getNavigation().stop();
        }
    }

    private static void tickFollow(Mob actor) {
        CompoundTag data = actor.getPersistentData();
        if (!data.hasUUID(KEY_LEADER)) {
            return;
        }
        UUID leaderId = data.getUUID(KEY_LEADER);
        Player leader = actor.level().getPlayerByUUID(leaderId);
        if (leader == null || !leader.isAlive() || leader.isSpectator()) {
            return;
        }
        double distSq = actor.distanceToSqr(leader);
        if (distSq <= 16.0D * 16.0D) {
            actor.getLookControl().setLookAt(leader, 10.0F, actor.getMaxHeadXRot());
        }
        // Respect Mermorphs' native aquatic navigation and land sluggishness: swim in water, never teleport on land.
        if (!actor.isInWaterRainOrBubble()) {
            return;
        }
        if (distSq > 3.5D * 3.5D) {
            if (actor.tickCount % 10 == 0 || actor.getNavigation().isDone()) {
                boolean pathed = actor.getNavigation().moveTo(leader, 1.25D);
                if (!pathed && !leader.isInWaterRainOrBubble()) {
                    actor.getNavigation().moveTo(leader.getX(), Math.min(leader.getY(), actor.getY()), leader.getZ(), 1.25D);
                }
            }
        } else if (distSq <= 2.5D * 2.5D && !actor.getNavigation().isDone()) {
            actor.getNavigation().stop();
        }
    }

    /** Resolves the Mermorph's unified role from its entity type id and optional 1.21.1 synced variant. */
    public static SeaDwellerRole resolveRole(Mob actor) {
        if (actor == null) {
            return null;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        if (id == null) {
            return null;
        }
        OptionalInt variant = SeaDwellersReflection.variant(actor);
        return SeaDwellerRole.of(id.getNamespace(), id.getPath(), variant.orElse(0));
    }

    /** Whether {@code player} currently carries Sea Dwellers' {@code seadwellers:mermorph_rage} effect. */
    public static boolean hasMermorphRage(Player player) {
        return SeaDwellersEventHandler.hasMermorphRage(player);
    }

    private static TagKey<Item> currencyTag(SeaDwellerRole.CurrencyKind kind) {
        return switch (kind) {
            case AQUAMARINE -> SeaDwellersModule.CURRENCY_AQUAMARINE;
            case NAUTILUS -> SeaDwellersModule.CURRENCY_NAUTILUS;
            case FISH -> SeaDwellersModule.CURRENCY_FISH;
        };
    }

    private static String readOrder(Mob actor) {
        String order = actor.getPersistentData().getString(KEY_ORDER);
        return order.isEmpty() ? ORDER_MOVE : order;
    }

    private static void clearStayAnchor(CompoundTag data) {
        data.remove(KEY_STAY_X);
        data.remove(KEY_STAY_Y);
        data.remove(KEY_STAY_Z);
    }
}
