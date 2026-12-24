package dev.otectus.mcamobcompat.integration.fantasyknights;

import dev.otectus.mcamobcompat.api.CharacterInfo;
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
import dev.otectus.mcamobcompat.hook.Hooks;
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
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Fantasy Knights &amp; Factions ({@code villagerpatrols}) adapter for civilized/friendly knights,
 * village guards, elves, dwarves, and traveling villagers/healers/wizards.
 *
 * <p>Registered ahead of generic illager/guard adapters with exclusive structural ownership.
 * Temporary world-event entities ({@code villagerpatrols_event_entity}) use {@link Residency#VISITOR}
 * so transient roadside patrols and camps never enroll as permanent MCA village residents.
 */
public final class FantasyKnightsAdapter extends NativeCharacterAdapter {

    public static final FantasyKnightsAdapter INSTANCE = new FantasyKnightsAdapter();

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
            if (mob == null || threat == null || threat instanceof Player
                    || McaEntities.isMcaVillager(threat) || GuardProxy.isProxy(threat)) {
                return false;
            }
            if (classifyActor(mob) != FantasyKnightsRole.Kind.FRIENDLY_COMBATANT) {
                return false;
            }
            if (mob.isAlliedTo(threat)) {
                return false;
            }
            ResourceLocation threatId = EntityType.getKey(threat.getType());
            return threatId == null || !FantasyKnightsRole.isFriendly(threatId.getNamespace(), threatId.getPath());
        }
    };

    private FantasyKnightsAdapter() {
        super("fantasy_knights", ModIntegrations.fantasyKnights());
    }

    private static FantasyKnightsRole.Kind classifyActor(Mob actor) {
        if (actor == null) {
            return FantasyKnightsRole.Kind.EXCLUDED;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id == null ? FantasyKnightsRole.Kind.EXCLUDED
                : FantasyKnightsRole.classify(id.getNamespace(), id.getPath());
    }

    private static String actorPath(Mob actor) {
        ResourceLocation id = actor == null ? null : EntityType.getKey(actor.getType());
        return id == null ? "" : id.getPath();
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
        return ModIntegrations.fantasyKnights().mcaCharacters();
    }

    @Override
    public boolean bridgesActor(Mob actor) {
        if (!bridgesActors() || actor == null) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && FantasyKnightsRole.currentFilter().permits(id.getNamespace(), id.getPath());
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.fantasyKnights().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.fantasyKnights().mcaCharacters() && Hooks.armed(Hooks.MCA_COMMAND);
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.fantasyKnights().appearanceMode();
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && FantasyKnightsRole.isFriendly(id.getNamespace(), id.getPath());
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        return actor != null && !actor.isBaby();
    }

    @Override
    public CharacterInfo.Standing standing(Mob actor) {
        if (FantasyKnightsReflection.isWorldEventEntity(actor)) {
            return CharacterInfo.Standing.VISITOR;
        }
        return classifyActor(actor) == FantasyKnightsRole.Kind.FRIENDLY_COMBATANT
                ? CharacterInfo.Standing.SERVICE : CharacterInfo.Standing.RESIDENT;
    }

    @Override
    public Residency residency(Mob actor) {
        return FantasyKnightsReflection.isWorldEventEntity(actor) ? Residency.VISITOR : Residency.RESIDENT;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.fantasyKnights().showsNameTag();
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return classifyActor(actor) == FantasyKnightsRole.Kind.FRIENDLY_COMBATANT
                ? CombatPolicy.Kind.NATIVE_COMBATANT : CombatPolicy.Kind.NATIVE_CIVILIAN;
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
        return actor != null && actor.getTarget() instanceof Player;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return actor != null && player != null && actor.getTarget() == player;
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        return actor != null && (FantasyKnightsReflection.isPrisonerRestrained(actor) || actor.getTarget() != null);
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return SocialAccess.refused("message.mcamobcompat.actor.unavailable");
        }
        if (FantasyKnightsReflection.isPrisonerRestrained(actor)) {
            return SocialAccess.refused("message.mcamobcompat.fantasy_knights.restrained");
        }
        if (isHostileTo(actor, player) || actor.getTarget() != null) {
            return SocialAccess.refused("message.mcamobcompat.fantasy_knights.in_combat");
        }
        return SocialAccess.ALLOWED;
    }

    @Override
    public boolean closesOvertakenSessions() {
        return true;
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        if (!mcaSocialBehavior() || FantasyKnightsReflection.isWorldEventEntity(actor)) {
            return false;
        }
        return attacker == null || actor == null || actor.getTarget() != attacker;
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
            if (!FantasyKnightsReflection.isWorldEventEntity(actor)) {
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
        String pool = classifyActor(actor) == FantasyKnightsRole.Kind.FRIENDLY_COMBATANT ? "recruit" : "worker";
        int index = Math.floorMod(identity.getUUID().hashCode(), 4);
        McaBinding.setClothes(identity, "mcamobcompat:skins/clothing/" + pool + "/" + index + ".png");
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem) {
            return true;
        }
        ResourceLocation itemId = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
        return itemId != null && ModIds.FANTASY_KNIGHTS.equals(itemId.getNamespace());
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String path = actorPath(actor);
        String activity;
        if (FantasyKnightsReflection.isPrisonerRestrained(actor)) {
            activity = "activity.mcamobcompat.restrained";
        } else if (actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
        } else {
            String order = LandOrderHelper.activityKey(actor);
            if (!order.isEmpty()) {
                activity = order;
            } else {
                activity = classifyActor(actor) == FantasyKnightsRole.Kind.FRIENDLY_COMBATANT
                        ? "activity.mcamobcompat.guarding" : "activity.mcamobcompat.idle";
            }
        }
        return new NativeRoleState(path.isEmpty() ? "knight" : path, null, activity, false);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        if (FantasyKnightsReflection.isWorldEventEntity(actor)) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
        }
        return LandOrderHelper.applyCommand(context, actor, command);
    }

    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        return FantasyKnightsReflection.isWorldEventEntity(actor)
                ? Optional.empty() : LandOrderHelper.nativeMovement(actor);
    }

    @Override
    public void tickOrders(Mob actor) {
        if (!FantasyKnightsReflection.isWorldEventEntity(actor)) {
            LandOrderHelper.tickOrders(actor, 1.05D);
        }
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }
}
