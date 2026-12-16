package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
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
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.Merchant;

import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Neutral/merchant wizards from Iron's Spells 'n Spellbooks ({@code priest}, {@code apothecarist},
 * {@code pyromancer}, {@code cryomancer}) as persistent visiting MCA characters.
 *
 * <p>Kept separate from {@link IllagerAdapter}: these wizards extend {@code NeutralWizard} and
 * implement {@code IMerchantWizard} (a vanilla {@link Merchant} and {@link NeutralMob}). They
 * trade natively, speak socially through MCA when calm and not serving a customer, and immediately
 * refuse both social interaction and trading when provoked or fighting.
 */
public final class IronsWizardAdapter extends NativeCharacterAdapter {

    public static final IronsWizardAdapter INSTANCE = new IronsWizardAdapter();

    private static final int PAUSE_TICKS = 200;

    private static final Map<Class<?>, Optional<Method>> IS_HOSTILE_TOWARDS = new ConcurrentHashMap<>();

    private IronsWizardAdapter() {
        super("irons_wizards", ModIntegrations.vanilla());
    }

    @Override
    public String displayName() {
        return "Iron's Spells 'n Spellbooks Wizards";
    }

    @Override
    public Optional<String> targetModId() {
        return Optional.of(dev.otectus.mcamobcompat.util.ModIds.IRONS_SPELLBOOKS);
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null) {
            return false;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        return key != null && VanillaPolicy.isIronsMerchantWizard(key.getNamespace(), key.getPath());
    }

    @Override
    public boolean claimsExclusively() {
        return true;
    }

    @Override
    public boolean bridgesActors() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.ironsWizardMerchants, true);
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
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.ironsWizardsAppearance, AppearanceMode.MCA);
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
        if (actor instanceof Merchant) {
            set.add(Capability.NATIVE_INTERFACE);
        }
        return set;
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        return VanillaPolicy.wizardAccess(actor.isAlive() && !actor.isRemoved(),
                isAngryOrHostile(actor, player), isTradingWithOther(actor, player));
    }

    @Override
    public boolean clientMayTalk(Mob actor) {
        return actor != null && actor.isAlive() && !actor.isRemoved()
                && !actor.isAggressive() && !(actor instanceof NeutralMob neutral && neutral.isAngry());
    }

    @Override
    public boolean hasNativeInterface() {
        return true;
    }

    @Override
    public boolean tradesNatively(Mob actor) {
        return actor instanceof Merchant;
    }

    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        if (isAngryOrHostile(actor, player)) {
            return InteractionResult.PASS;
        }
        InteractionHand useHand = hand != null ? hand : InteractionHand.MAIN_HAND;
        return GuardInteractions.withCrouch(player, false,
                () -> GuardInteractions.interactAfterHook(player, actor, useHand));
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return player != null && isAngryOrHostile(actor, player);
    }

    @Override
    public boolean isCurrentlyHostile(Mob actor) {
        return isAngryOrHostile(actor, null);
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        Entity source = attacker instanceof Projectile projectile && projectile.getOwner() != null
                ? projectile.getOwner() : attacker;
        if (!(source instanceof LivingEntity living)) {
            return true;
        }
        return !isHostileTowardCombatant(actor, living);
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.VISITOR;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public boolean isolatesIdentity() {
        return true;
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
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return isAngryOrHostile(actor, null) ? CombatPolicy.Kind.OTHER : CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

    @Override
    public int socialPauseTicks(Mob actor) {
        return PAUSE_TICKS;
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        return isAngryOrHostile(actor, null) || isTrading(actor) || IllagerAdapter.isExternalSpellCasting(actor);
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return VanillaPolicy.wizardAction(socialAccess(actor, player), command,
                McaBinding.isCommitmentGift(player.getMainHandItem()));
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return null;
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return stack.getItem() instanceof SpawnEggItem;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        String path = key == null ? "" : key.getPath();
        IllagerOutfit outfit = switch (path) {
            case "priest" -> IllagerOutfit.SCHOLAR;
            case "apothecarist" -> IllagerOutfit.ALCHEMIST;
            case "pyromancer" -> IllagerOutfit.PYROMANCER;
            case "cryomancer" -> IllagerOutfit.CRYOMANCER;
            default -> IllagerOutfit.CONJURER;
        };
        McaBinding.setClothes(identity, outfit.outfit(identity.getUUID()));
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String activity;
        if (SurrenderState.isCalm(actor)) {
            activity = "activity.mcamobcompat.surrendered";
        } else if (SurrenderState.isRetaliating(actor)) {
            activity = "activity.mcamobcompat.retaliating";
        } else if (isTrading(actor)) {
            activity = "activity.mcamobcompat.trading";
        } else if (isAngryOrHostile(actor, null)) {
            activity = "activity.mcamobcompat.fighting";
        } else if (IllagerAdapter.isExternalSpellCasting(actor)) {
            activity = "activity.mcamobcompat.casting";
        } else {
            activity = "activity.mcamobcompat.travelling";
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        String role = key == null ? "wizard" : key.getPath();
        return new NativeRoleState(role, null, activity, false);
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }

    private static boolean isTrading(Mob actor) {
        return actor instanceof Merchant merchant && merchant.getTradingPlayer() != null;
    }

    private static boolean isTradingWithOther(Mob actor, Player player) {
        return actor instanceof Merchant merchant
                && merchant.getTradingPlayer() != null
                && merchant.getTradingPlayer() != player;
    }

    private static boolean isAngryOrHostile(Mob actor, Player player) {
        if (actor == null) {
            return false;
        }
        if (actor.isAggressive()) {
            return true;
        }
        if (actor.getTarget() != null && (player == null || actor.getTarget() == player)) {
            return true;
        }
        if (actor instanceof NeutralMob neutral) {
            if (player != null ? neutral.isAngryAt(player) : neutral.isAngry()) {
                return true;
            }
        }
        return player != null && isReflectivelyHostileTowards(actor, player);
    }

    private static boolean isHostileTowardCombatant(Mob actor, LivingEntity combatant) {
        if (actor == null || combatant == null) {
            return false;
        }
        if (actor.getTarget() == combatant) {
            return true;
        }
        if (actor instanceof NeutralMob neutral && neutral.isAngryAt(combatant)) {
            return true;
        }
        return isReflectivelyHostileTowards(actor, combatant);
    }

    private static boolean isReflectivelyHostileTowards(Mob actor, LivingEntity target) {
        Optional<Method> handle = IS_HOSTILE_TOWARDS.computeIfAbsent(actor.getClass(), cls -> {
            try {
                Method m = cls.getMethod("isHostileTowards", LivingEntity.class);
                Class<?> ret = m.getReturnType();
                if (ret == boolean.class || ret == Boolean.class) {
                    return Optional.of(m);
                }
            } catch (NoSuchMethodException | SecurityException ignored) {
            }
            return Optional.empty();
        });
        if (handle.isEmpty()) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(handle.get().invoke(actor, target));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }
}
