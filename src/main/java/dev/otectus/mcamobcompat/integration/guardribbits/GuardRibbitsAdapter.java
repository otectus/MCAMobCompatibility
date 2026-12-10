package dev.otectus.mcamobcompat.integration.guardribbits;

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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.PolarBear;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Guard Ribbits ({@code guardribbits:guard_ribbit}) adapter.
 *
 * <p>Registered before {@code RibbitsAdapter} with exclusive structural ownership so Guard Ribbits
 * always receive their specialized combat-aware adapter when both Ribbits and Guard Ribbits are
 * installed.
 */
public final class GuardRibbitsAdapter extends NativeCharacterAdapter {

    public static final GuardRibbitsAdapter INSTANCE = new GuardRibbitsAdapter();
    public static final int OUTFITS = GuardRibbitRole.OUTFITS;
    public static final int SKIN_VARIATIONS = GuardRibbitRole.SKIN_VARIATIONS;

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
            return 24;
        }

        @Override
        public int maxAlerted() {
            return 4;
        }

        @Override
        public boolean answers(Mob mob, LivingEntity threat) {
            if (threat == null || threat instanceof Player || McaEntities.isMcaVillager(threat)
                    || GuardProxy.isProxy(threat) || threat instanceof PolarBear || threat instanceof Ravager) {
                return false;
            }
            ResourceLocation id = EntityType.getKey(threat.getType());
            return id == null || (!ModIds.RIBBITS.equals(id.getNamespace())
                    && !ModIds.GUARD_RIBBITS.equals(id.getNamespace()));
        }
    };

    private GuardRibbitsAdapter() {
        super("guard_ribbits", ModIntegrations.guardRibbits());
    }

    public static boolean isEligibleEntity(String namespace, String path) {
        return GuardRibbitRole.isEligibleEntity(namespace, path);
    }

    public static String outfit(UUID characterUuid) {
        return GuardRibbitRole.outfit(characterUuid);
    }

    public static int skinVariation(UUID characterUuid) {
        return GuardRibbitRole.skinVariation(characterUuid);
    }

    public static String skinOverlayTexture(int variation) {
        return GuardRibbitRole.skinOverlayTexture(variation);
    }

    public static String featureAtlasTexture() {
        return GuardRibbitRole.featureAtlasTexture();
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
        GuardRibbitsModule mod = ModIntegrations.guardRibbits();
        return mod.mcaCharacters() || mod.usesGuardRibbitMcaAppearance();
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.guardRibbits().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.guardRibbits().mcaCharacters();
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.guardRibbits().usesGuardRibbitMcaAppearance()
                ? AppearanceMode.MCA : AppearanceMode.NATIVE;
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && isEligibleEntity(id.getNamespace(), id.getPath());
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.RESIDENT;
    }

    @Override
    public boolean hasNativeInterface() {
        return false;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return CombatPolicy.Kind.NATIVE_COMBATANT;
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
    public boolean isCurrentlyHostile(Mob actor) {
        return actor.getTarget() instanceof Player
                || (actor instanceof NeutralMob neutral && neutral.isAngry());
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return actor.getTarget() == player
                || (actor instanceof NeutralMob neutral && neutral.isAngryAt(player));
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        return isHostileTo(actor, player)
                ? SocialAccess.refused("message.mcamobcompat.guardribbits.hostile")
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
        if (actor instanceof NeutralMob neutral && attacker instanceof LivingEntity living
                && neutral.isAngryAt(living)) {
            return false;
        }
        return true;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.guardRibbits().showsNameTag();
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR);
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
        McaBinding.setClothes(identity, outfit(identity.getUUID()));
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof SpawnEggItem || super.isNativeTool(stack));
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String activity = actor.getTarget() != null ? "activity.mcamobcompat.fighting"
                : LandOrderHelper.activityKey(actor);
        if (activity.isEmpty()) {
            activity = "activity.mcamobcompat.guarding";
        }
        return new NativeRoleState("guard_ribbit", null, activity, false);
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
}
