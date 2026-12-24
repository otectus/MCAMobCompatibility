package dev.otectus.mcamobcompat.integration.millager;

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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Millager: Village Defenders ({@code millager}) adapter for all eight village-defending soldier
 * classes ({@code archer}, {@code breacher}, {@code lancer}, {@code doctor}, {@code mauler},
 * {@code rioter}, {@code swordmaster}, {@code scouter}).
 *
 * <p>Preserves native Millager squad leadership, Lancer mounts (kept separate from the rider),
 * Doctor Bee Golem / Iron Golem summoning (constructs excluded), Sand Table / Muster / Profession
 * Order items, and raid defender counts. Provoked defenders stay defenders (never misclassified as
 * hostile outlaws) while refusing social dialogue until calm.
 */
public final class MillagerAdapter extends NativeCharacterAdapter {

    public static final MillagerAdapter INSTANCE = new MillagerAdapter();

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
            if (mob == null || threat == null || threat instanceof Player
                    || McaEntities.isMcaVillager(threat) || GuardProxy.isProxy(threat)) {
                return false;
            }
            if (mob.isAlliedTo(threat)) {
                return false;
            }
            ResourceLocation threatId = EntityType.getKey(threat.getType());
            return threatId == null || !ModIds.MILLAGER.equals(threatId.getNamespace());
        }
    };

    private MillagerAdapter() {
        super("millager", ModIntegrations.millager());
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
        return ModIntegrations.millager().mcaCharacters();
    }

    @Override
    public boolean bridgesActor(Mob actor) {
        if (!bridgesActors() || actor == null) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && MillagerRole.currentFilter().permits(id.getNamespace(), id.getPath());
    }

    @Override
    public boolean mcaSocialBehavior() {
        return ModIntegrations.millager().mcaCharacters();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.millager().mcaCharacters() && Hooks.armed(Hooks.MCA_COMMAND);
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.millager().appearanceMode();
    }

    @Override
    public boolean supports(Mob actor) {
        if (actor == null || McaEntities.isMcaVillager(actor)) {
            return false;
        }
        ResourceLocation id = EntityType.getKey(actor.getType());
        return id != null && MillagerRole.isEligibleSoldier(id.getNamespace(), id.getPath());
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        // Goety-raid-owned Millagers belong to a hostile Goety raid, not standard village defense.
        return actor != null && !actor.isBaby() && !MillagerReflection.isGoetyRaidOwned(actor);
    }

    @Override
    public CharacterInfo.Standing standing(Mob actor) {
        return CharacterInfo.Standing.SERVICE;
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
    public boolean showsNameTag() {
        return ModIntegrations.millager().showsNameTag();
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
        return actor != null && (actor.getTarget() instanceof Player
                || (actor instanceof NeutralMob neutral && neutral.isAngry()));
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        if (actor == null || player == null) {
            return false;
        }
        return actor.getTarget() == player
                || (actor instanceof NeutralMob neutral && neutral.isAngryAt(player))
                || MillagerReflection.shouldRetaliateAgainst(actor, player);
    }

    @Override
    public boolean socialPauseInterrupted(Mob actor) {
        return actor != null && (isCurrentlyHostile(actor) || actor.getTarget() != null);
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        if (actor == null || !actor.isAlive() || actor.isRemoved()) {
            return SocialAccess.refused("message.mcamobcompat.actor.unavailable");
        }
        if (isHostileTo(actor, player)) {
            return SocialAccess.refused("message.mcamobcompat.millager.hostile");
        }
        if (actor.getTarget() != null) {
            return SocialAccess.refused("message.mcamobcompat.millager.in_combat");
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
        if (actor instanceof NeutralMob neutral && attacker instanceof LivingEntity living
                && neutral.isAngryAt(living)) {
            return false;
        }
        if (attacker instanceof Player player && MillagerReflection.shouldRetaliateAgainst(actor, player)) {
            return false;
        }
        return true;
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
        int index = Math.floorMod(identity.getUUID().hashCode(), 4);
        McaBinding.setClothes(identity, "mcamobcompat:skins/clothing/recruit/" + index + ".png");
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof SpawnEggItem) {
            return true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        // Pass Muster Orders, Profession Orders, and other Millager tools directly to native handling.
        return itemId != null && ModIds.MILLAGER.equals(itemId.getNamespace());
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String path = actorPath(actor);
        String activity;
        if (actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
        } else {
            String order = LandOrderHelper.activityKey(actor);
            if (!order.isEmpty()) {
                activity = order;
            } else if (MillagerReflection.hasPatrolTarget(actor)) {
                activity = "activity.mcamobcompat.patrolling";
            } else {
                activity = "activity.mcamobcompat.guarding";
            }
        }
        String role = path.isEmpty() ? "millager" : path;
        if (MillagerReflection.isSquadLeader(actor)) {
            role = role + "_leader";
        }
        return new NativeRoleState(role, null, activity, false);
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
        LandOrderHelper.tickOrders(actor, 1.05D);
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }
}
