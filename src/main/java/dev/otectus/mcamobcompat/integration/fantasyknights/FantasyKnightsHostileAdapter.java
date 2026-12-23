package dev.otectus.mcamobcompat.integration.fantasyknights;

import dev.otectus.mcamobcompat.api.CharacterInfo;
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
import dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaPolicy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Fantasy Knights &amp; Factions ({@code villagerpatrols}) adapter for hostile faction combatants
 * (evil knights, bandits, orcs, evil wizards, vampires, shadows, and human raiders).
 *
 * <p>Surrender is strictly opt-in via {@code [fantasy_knights] allowSurrender} (default {@code false})
 * so hostile patrols and faction skirmishes keep native behavior unless configured otherwise.
 */
public final class FantasyKnightsHostileAdapter extends NativeCharacterAdapter {

    public static final FantasyKnightsHostileAdapter INSTANCE = new FantasyKnightsHostileAdapter();

    private FantasyKnightsHostileAdapter() {
        super("fantasy_knights_hostiles", ModIntegrations.fantasyKnights());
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
    public boolean hostileRole() {
        return true;
    }

    @Override
    public boolean allowsSurrender(Mob actor) {
        return ModIntegrations.fantasyKnights().allowsSurrender();
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public boolean decidesMcaActions() {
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
    public boolean opensMcaInteraction() {
        return bridgesActors() && Hooks.armed(Hooks.MCA_COMMAND);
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
        return id != null && FantasyKnightsRole.isHostile(id.getNamespace(), id.getPath());
    }

    @Override
    public boolean acceptsInstance(Mob actor) {
        return actor != null && !actor.isBaby();
    }

    @Override
    public CharacterInfo.Standing standing(Mob actor) {
        return CharacterInfo.Standing.HOSTILE;
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.NONE;
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.fantasyKnights().showsNameTag();
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return CombatPolicy.Kind.OTHER;
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        return false;
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        boolean calmSurrender = allowsSurrender(actor) && SurrenderConfig.allowDialogue() && SurrenderState.isCalm(actor);
        return VanillaPolicy.illagerAccess(actor.isAlive() && !actor.isRemoved(), actor.isNoAi(),
                actor.getTarget() != null, actor.isAggressive(), false, calmSurrender);
    }

    @Override
    public boolean clientMayTalk(Mob actor) {
        if (actor.isNoAi() && !actor.isAggressive()) {
            return true;
        }
        return actor.level().isClientSide
                ? ProxyPairs.clientAllowsSurrenderDialogue(actor) && ProxyPairs.isClientSurrendered(actor)
                : allowsSurrender(actor) && SurrenderConfig.allowDialogue() && SurrenderState.isCalm(actor);
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return !(player instanceof ServerPlayer server) || !socialAccess(actor, server).allowed();
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return VanillaPolicy.illagerAction(socialAccess(actor, player), command,
                McaBinding.isCommitmentGift(player.getMainHandItem()));
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return VanillaPolicy.illagerDeparture(actor.level().getDifficulty() == Difficulty.PEACEFUL,
                VanillaDepartures.inDespawnCheck(actor));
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
        return set;
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return stack != null && stack.getItem() instanceof SpawnEggItem;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        int index = Math.floorMod(identity.getUUID().hashCode(), 4);
        McaBinding.setClothes(identity, "mcamobcompat:skins/clothing/pillager/" + index + ".png");
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        ResourceLocation id = EntityType.getKey(actor.getType());
        String role = id == null ? "hostile_knight" : id.getPath();
        String activity;
        if (SurrenderState.isCalm(actor)) {
            activity = "activity.mcamobcompat.surrendered";
        } else if (SurrenderState.isRetaliating(actor)) {
            activity = "activity.mcamobcompat.retaliating";
        } else if (actor.getTarget() != null || actor.isAggressive()) {
            activity = "activity.mcamobcompat.fighting";
        } else {
            activity = "activity.mcamobcompat.idle";
        }
        return new NativeRoleState(role, null, activity, false);
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }
}
