package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterSettlement;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.horse.AbstractChestedHorse;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Vanilla Wandering Traders as MCA characters ({@code [wandering_traders]}).
 *
 * <p><b>Still the merchant.</b> The trader keeps its real offers -- on the trader, never copied onto the
 * person -- its merchant screen and customer, its travel, llamas, drinking, invisibility, panic and its
 * normal departure; nothing here restarts its timer or rerolls a trade. A plain right-click opens MCA's
 * screen for its person; a crouching right-click, MCA's own Trade button and {@code /mcamobcompat character
 * controls} open the trader's own merchant screen, through the trader's own interaction, which keeps one
 * customer at a time.
 *
 * <p><b>A visitor.</b> Its person never takes a home, a workplace or a village's population: MCA is told it
 * is temporary. Talk, gifts and MCA's own memories and hearts work as on any villager; anything only a
 * resident can do -- orders, chores, home, riding, marriage and other family commitments -- is refused with
 * the way to settle offered instead ({@code character.CharacterSettlement}), which makes the same person an
 * ordinary, visible MCA resident and ends the travelling shop.
 */
public final class WanderingTraderAdapter extends VanillaCharacterAdapter {

    public static final WanderingTraderAdapter INSTANCE = new WanderingTraderAdapter();

    public static final String TRADER_POOL = "wandering_trader";
    public static final String WINEMAKER_POOL = "wandering_winemaker";
    public static final ResourceLocation VINERY_WINEMAKER_ID = McaMobCompat.location(ModIds.VINERY, "wandering_winemaker");
    public static final ResourceLocation VINERY_MULE_ID = McaMobCompat.location(ModIds.VINERY, "mule");

    /** How many merchant outfits this mod ships per pool (assets/mcamobcompat/skins/clothing/wandering_trader and wandering_winemaker). */
    public static final int OUTFITS = 4;

    /** Persons already checked once this session for upgrading generic trader outfits on Winemakers. */
    private static final Set<Villager> DRESSED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    /** Drops per-session outfit-migration tracking on server stop. */
    public static void clear() {
        DRESSED.clear();
    }

    /** How long a social pause may hold a trader: ten seconds, and never while it is in danger or trading. */
    private static final int PAUSE_TICKS = 200;

    /**
     * The mobs a vanilla Wandering Trader runs from and how near each must be, exactly as its own avoidance
     * goals list them (1.20.1 and 1.21.1 alike): MCA's screen and any pause give way wherever the trader's own
     * AI would flee, and nowhere else.
     */
    private static final Map<EntityType<?>, Double> AVOIDS = Map.of(
            EntityType.ZOMBIE, 8.0D, EntityType.EVOKER, 12.0D, EntityType.VINDICATOR, 8.0D, EntityType.VEX, 8.0D,
            EntityType.PILLAGER, 15.0D, EntityType.ILLUSIONER, 12.0D, EntityType.ZOGLIN, 10.0D);

    /** The widest of those ranges: how far around the trader is ever looked at. */
    private static final double DANGER_RANGE = 15.0D;

    /** How recently the trader must have been hurt to count as fleeing. */
    private static final int HURT_MEMORY_TICKS = 100;

    /** The worn slots whose contents are the trader's own: its armour, named alike on every version. */
    private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};

    private WanderingTraderAdapter() {
        super("wandering_traders", EntityType.WANDERING_TRADER, TRADER_POOL, OUTFITS);
    }

    /** Whether [Let's Do] Vinery's Wandering Winemaker is enabled under {@code [modules] vinery} and {@code [wandering_traders] includeVinery}. */
    public static boolean includeVinery() {
        return ModIntegrations.vinery().isActive()
                && ConfigAccess.bool(McaMobCompatConfig.SERVER.wanderingTradersIncludeVinery, true);
    }

    /** Whether {@code entity} is Vinery's {@code vinery:wandering_winemaker}. */
    public static boolean isVineryWinemaker(Entity entity) {
        if (!(entity instanceof WanderingTrader)) {
            return false;
        }
        ResourceLocation key = EntityType.getKey(entity.getType());
        return key != null && VanillaPolicy.isVineryWinemaker(key.getNamespace(), key.getPath());
    }

    /** Whether {@code entity} is Vinery's caravan {@code vinery:mule}. */
    public static boolean isVineryMule(Entity entity) {
        if (!(entity instanceof AbstractChestedHorse)) {
            return false;
        }
        ResourceLocation key = EntityType.getKey(entity.getType());
        return key != null && VanillaPolicy.isVineryMule(key.getNamespace(), key.getPath());
    }

    @Override
    public boolean supports(Mob actor) {
        return actor != null && (actor.getType() == EntityType.WANDERING_TRADER || isVineryWinemaker(actor));
    }

    @Override
    public boolean bridgesActors() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.wanderingTradersEnabled, true);
    }

    @Override
    public boolean bridgesActor(Mob actor) {
        return bridgesActors() && actor != null
                && (actor.getType() == EntityType.WANDERING_TRADER || (isVineryWinemaker(actor) && includeVinery()));
    }

    @Override
    public boolean bridgesActorType(String actorType) {
        return bridgesActors() && (!VINERY_WINEMAKER_ID.toString().equals(actorType) || includeVinery());
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (isVineryWinemaker(actor)) {
            if (identity.isBaby()) {
                identity.setBaby(false);
            }
            int index = Math.floorMod(identity.getUUID().hashCode(), OUTFITS);
            McaBinding.setClothes(identity, outfit(WINEMAKER_POOL, index));
            return;
        }
        super.seedIdentity(actor, identity);
    }

    @Override
    public void maintainIdentity(Mob actor, Villager identity) {
        if (!isVineryWinemaker(actor) || !DRESSED.add(identity)) {
            return;
        }
        String current = McaBinding.clothes(identity).orElse("");
        if (current.startsWith("mcamobcompat:skins/clothing/" + TRADER_POOL + "/")) {
            int index = Math.floorMod(identity.getUUID().hashCode(), OUTFITS);
            McaBinding.setClothes(identity, outfit(WINEMAKER_POOL, index));
        }
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.wanderingTradersAppearance, AppearanceMode.MCA);
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        Set<Capability> set = super.capabilities(actor);
        set.add(Capability.NATIVE_INTERFACE);
        if (allowsSettlement()) {
            set.add(Capability.SETTLE);
        }
        return set;
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        boolean trading = actor instanceof WanderingTrader trader && trader.isTrading();
        return VanillaPolicy.traderAccess(actor.isAlive() && !actor.isRemoved(), inDanger(actor), trading);
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return false;
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.VISITOR;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public int socialPauseTicks(Mob actor) {
        return PAUSE_TICKS;
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        return inDanger(actor) || (actor instanceof WanderingTrader trader && trader.isTrading());
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return VanillaPolicy.traderAction(socialAccess(actor, player), command,
                McaBinding.isCommitmentGift(player.getMainHandItem()), allowsSettlement());
    }

    /** MCA's own "stay" on its main menu, while asking this player would be honoured (see {@code CharacterSettlement}). */
    @Override
    public Set<String> admittedDialogueAnswers(Mob actor, ServerPlayer player, String question) {
        if (!VanillaPolicy.MAIN_QUESTION.equals(question)) {
            return Set.of();
        }
        return VanillaPolicy.traderAnswers(question, CharacterSettlement.mayAskToStay(player, actor));
    }

    @Override
    public boolean allowsSettlement() {
        return bridgesActors() && ConfigAccess.bool(McaMobCompatConfig.SERVER.wanderingTradersAllowSettlement, true)
                && McaBinding.canMarkVisitors();
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        int delay = actor instanceof WanderingTrader trader ? trader.getDespawnDelay() : 0;
        return VanillaPolicy.traderDeparture(delay, VanillaDepartures.hadTimer(actor));
    }

    /**
     * A trader keeps a shop: its offers, reached through MCA's own Trade button on its person's screen, a
     * crouching click and {@code /mcamobcompat character trade}. Before 0.3.5 this was left false, so the command
     * refused a trader as having no shop.
     */
    @Override
    public boolean tradesNatively(Mob actor) {
        return actor instanceof WanderingTrader;
    }

    /**
     * The trader's own merchant screen, through its own interaction: vanilla opens it whether or not the
     * player crouches, keeps one customer at a time and refuses while another is trading. Replayed with the
     * crouch released, as an ordinary click, so other mods' click rules see the gesture vanilla expects.
     */
    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, InteractionHand.MAIN_HAND));
    }

    /**
     * What a settling trader hands to its person: the stacks in its own inventory and anything worn. Its held
     * items are not possessions -- a trader holds only the potion or milk it is drinking, which vanilla takes
     * back when it finishes -- and its offers are a shop, never stock to hand over.
     */
    @Override
    public List<ItemStack> possessions(Mob actor) {
        List<ItemStack> stacks = new ArrayList<>();
        if (actor instanceof AbstractVillager villager) {
            SimpleContainer inventory = villager.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                if (!inventory.getItem(i).isEmpty()) {
                    stacks.add(inventory.getItem(i).copy());
                }
            }
        }
        for (EquipmentSlot slot : WORN) {
            if (!actor.getItemBySlot(slot).isEmpty()) {
                stacks.add(actor.getItemBySlot(slot).copy());
            }
        }
        return stacks;
    }

    @Override
    public void clearPossessions(Mob actor) {
        if (actor instanceof AbstractVillager villager) {
            villager.getInventory().clearContent();
        }
        for (EquipmentSlot slot : WORN) {
            actor.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    @Override
    public String hintKey() {
        return "message.mcamobcompat.trader.hint";
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String activity = "activity.mcamobcompat.travelling";
        if (actor instanceof WanderingTrader trader) {
            if (trader.isTrading()) {
                activity = "activity.mcamobcompat.trading";
            } else if (inDanger(trader)) {
                activity = "activity.mcamobcompat.fleeing";
            } else if (trader.isUsingItem()) {
                activity = "activity.mcamobcompat.drinking";
            }
        }
        return new NativeRoleState(EntityType.getKey(actor.getType()).getPath(), null, activity, false);
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        return false;
    }

    /**
     * Whether the trader is running from something, by its own rules: hurt a moment ago or burning (its panic
     * goal), or one of the mobs its avoidance goals name within that goal's range (zombies, illagers, vexes,
     * zoglins -- {@link #AVOIDS}, including a subclass of those types, as the goals match by class). Its own
     * AI decides where it runs; this only keeps MCA's screen and any social pause out of the way.
     */
    static boolean inDanger(Mob actor) {
        if (actor.hurtTime > 0 || actor.isOnFire() || actor.isFreezing()) {
            return true;
        }
        if (actor.getLastHurtByMob() != null && actor.tickCount - actor.getLastHurtByMobTimestamp() < HURT_MEMORY_TICKS) {
            return true;
        }
        return !actor.level().getEntitiesOfClass(Mob.class, actor.getBoundingBox().inflate(DANGER_RANGE), mob -> {
            if (!mob.isAlive() || GuardProxy.isProxy(mob)) {
                return false;
            }
            Double range = avoidRange(mob);
            return range != null && mob.distanceToSqr(actor) <= range * range;
        }).isEmpty();
    }

    /** The trader's avoidance range for this mob, by the vanilla class its own goal names, or null. */
    private static Double avoidRange(Mob mob) {
        Double exact = AVOIDS.get(mob.getType());
        if (exact != null) {
            return exact;
        }
        if (mob instanceof net.minecraft.world.entity.monster.Zombie) {
            return 8.0D;
        }
        if (mob instanceof net.minecraft.world.entity.monster.Pillager) {
            return 15.0D;
        }
        if (mob instanceof net.minecraft.world.entity.monster.Vindicator || mob instanceof net.minecraft.world.entity.monster.Vex) {
            return 8.0D;
        }
        if (mob instanceof net.minecraft.world.entity.monster.Evoker || mob instanceof net.minecraft.world.entity.monster.Illusioner) {
            return 12.0D;
        }
        return mob instanceof net.minecraft.world.entity.monster.Zoglin ? 10.0D : null;
    }
}
