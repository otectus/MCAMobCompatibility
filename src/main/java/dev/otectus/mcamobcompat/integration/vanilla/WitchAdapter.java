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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;

/**
 * Vanilla Witches as MCA characters ({@code [witches]}).
 *
 * <p><b>Hostile, whatever it looks like.</b> A Witch keeps every native mechanic -- its AI, potions, raid
 * membership, hut spawning, loot, experience and despawning -- and is drawn as its MCA person wearing a
 * witch-style outfit ({@code assets/mcamobcompat/skins/clothing/witch}). Its person has a name, a face and
 * a personality, talks only while the Witch provably cannot fight (its AI is off: see
 * {@link VanillaPolicy#witchAccess}), never becomes a resident, guard, civilian victim or recruit, and
 * fighting it is never an assault on a villager. Its death is still that person's death to MCA, once, as
 * an outlaw with no killer named.
 */
public final class WitchAdapter extends VanillaCharacterAdapter {

    public static final WitchAdapter INSTANCE = new WitchAdapter();

    /** How many witch-style outfits this mod ships (assets/mcamobcompat/skins/clothing/witch). */
    public static final int OUTFITS = 4;

    private WitchAdapter() {
        super("witches", EntityType.WITCH, "witch", OUTFITS);
    }

    /** Whether Special Mobs' Witch subclasses are also converted when `[witches] enabled` is true. */
    public static boolean includeSpecialMobs() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.witchesIncludeSpecialMobs, true);
    }

    /** Whether this entity is a Witch subclass registered by Special Mobs ({@code specialmobs:*}). */
    public static boolean isSpecialMobsWitch(Entity entity) {
        if (!(entity instanceof Witch)) {
            return false;
        }
        ResourceLocation key = EntityType.getKey(entity.getType());
        return key != null && VanillaPolicy.isSpecialMobsNamespace(key.getNamespace());
    }

    @Override
    public boolean supports(Mob actor) {
        return actor.getType() == EntityType.WITCH || isSpecialMobsWitch(actor);
    }

    @Override
    public boolean bridgesActors() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.witchesEnabled, true);
    }

    @Override
    public boolean bridgesActor(Mob actor) {
        return bridgesActors() && (actor.getType() == EntityType.WITCH || includeSpecialMobs());
    }

    @Override
    public boolean bridgesActorType(String actorType) {
        return bridgesActors() && (actorType == null || actorType.isEmpty()
                || "minecraft:witch".equals(actorType) || includeSpecialMobs());
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.witchesAppearance, AppearanceMode.MCA);
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        boolean calmSurrender = SurrenderConfig.allowDialogue() && SurrenderState.isCalm(actor);
        return VanillaPolicy.witchAccess(actor.isAlive() && !actor.isRemoved(), actor.isNoAi(),
                actor.getTarget() != null, actor.isAggressive(), raiding(actor), calmSurrender);
    }

    /** A Witch whose AI is off or that is calmly surrendered can open MCA dialogue; other clicks stay native. */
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

    /** Battle against a witch is never an assault on a villager, whoever lands the blow. */
    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        return false;
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return VanillaPolicy.witchAction(socialAccess(actor, player), command,
                McaBinding.isCommitmentGift(player.getMainHandItem()));
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return VanillaPolicy.witchDeparture(actor.level().getDifficulty() == Difficulty.PEACEFUL,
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
        } else if (actor instanceof Witch witch && witch.isDrinkingPotion()) {
            activity = "activity.mcamobcompat.drinking";
        } else if (actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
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
