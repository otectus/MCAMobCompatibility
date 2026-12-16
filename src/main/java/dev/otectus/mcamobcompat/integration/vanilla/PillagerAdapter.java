package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;

/**
 * Vanilla Pillagers as MCA characters ({@code [pillagers]}).
 *
 * <p><b>Hostile, whatever it looks like.</b> A Pillager keeps every native mechanic -- its AI, crossbow,
 * patrol, captaincy, banner, raid membership, ravager, loot, experience and despawning -- and an MCA face is
 * not a truce. Its person has a name, a face and a personality and is drawn as such, but it talks only
 * while the Pillager provably cannot fight (its AI is off: see {@link VanillaPolicy#pillagerAccess}); it
 * never becomes a resident, a guard, a civilian victim or anybody's recruit, and fighting it is never an
 * assault on a villager. Its death is still that person's death to MCA, once, with no killer named.
 *
 * <p>No taming, bribery, reform or recruitment is offered: those are separate gameplay systems, and a
 * future integration that can prove a Pillager peaceful can provide that through its own adapter.
 */
public final class PillagerAdapter extends VanillaCharacterAdapter {

    public static final PillagerAdapter INSTANCE = new PillagerAdapter();

    /** How many raider outfits this mod ships (assets/mcamobcompat/skins/clothing/pillager). */
    public static final int OUTFITS = 4;

    private PillagerAdapter() {
        super("pillagers", EntityType.PILLAGER, "pillager", OUTFITS);
    }

    @Override
    public boolean bridgesActors() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.pillagersEnabled, true);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.pillagersAppearance, AppearanceMode.MCA);
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        boolean calmSurrender = SurrenderConfig.allowDialogue() && SurrenderState.isCalm(actor);
        return VanillaPolicy.pillagerAccess(actor.isAlive() && !actor.isRemoved(), actor.isNoAi(),
                actor.getTarget() != null, actor.isAggressive(), raiding(actor), calmSurrender);
    }

    /** A Pillager whose AI is off or that is calmly surrendered can open MCA dialogue; other clicks stay native. */
    @Override
    public boolean clientMayTalk(Mob actor) {
        if (actor.isNoAi() && !actor.isAggressive()) {
            return true;
        }
        return actor.level().isClientSide
                ? ProxyPairs.clientAllowsSurrenderDialogue(actor) && ProxyPairs.isClientSurrendered(actor)
                : SurrenderConfig.allowDialogue() && SurrenderState.isCalm(actor);
    }

    @Override
    public boolean hasNativeInterface() {
        return false;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return !(player instanceof ServerPlayer server) || !socialAccess(actor, server).allowed();
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.NONE;
    }

    @Override
    public boolean hostileRole() {
        return true;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        // A monster: none of its hits is crossfire, and none on it is protected.
        return CombatPolicy.Kind.OTHER;
    }

    @Override
    public int socialPauseTicks(Mob actor) {
        return 0;
    }

    /** Battle against a raider is never an assault on a villager, whoever lands the blow. */
    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        return false;
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return VanillaPolicy.pillagerAction(socialAccess(actor, player), command,
                McaBinding.isCommitmentGift(player.getMainHandItem()));
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return VanillaPolicy.pillagerDeparture(actor.level().getDifficulty() == Difficulty.PEACEFUL,
                VanillaDepartures.inDespawnCheck(actor));
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String activity;
        if (SurrenderState.isCalm(actor)) {
            activity = "activity.mcamobcompat.surrendered";
        } else if (SurrenderState.isRetaliating(actor)) {
            activity = "activity.mcamobcompat.retaliating";
        } else if (raiding(actor)) {
            activity = "activity.mcamobcompat.raiding";
        } else if (actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
        } else if (actor instanceof Raider raider && raider.isPatrolLeader()) {
            activity = "activity.mcamobcompat.captain";
        } else {
            activity = "activity.mcamobcompat.hostile";
        }
        return new NativeRoleState(EntityType.getKey(actor.getType()).getPath(), null, activity, false);
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        return false;
    }

    private static boolean raiding(Mob actor) {
        return actor instanceof Raider raider && raider.hasActiveRaid();
    }
}
