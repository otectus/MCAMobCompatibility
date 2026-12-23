package dev.otectus.mcamobcompat.integration.townstead;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates Townstead physiological needs simulation on bridged characters whose proxies have
 * {@code NoAI = true}: attaches {@link TownsteadNeedsGoal}, keeps excluded/hostile characters
 * neutral, mirrors speed/health/harm onto the real actor, and handles aquatic hydration.
 */
public final class TownsteadNeedsController {

    private static final int CHECK_INTERVAL = 20;
    private static final ResourceLocation NEEDS_SPEED_MODIFIER_ID =
            McaMobCompat.location(McaMobCompat.MOD_ID, "townstead_needs_speed");

    private static final Map<UUID, TownsteadNeedsGoal> INSTALLED_GOALS = new ConcurrentHashMap<>();

    private TownsteadNeedsController() {
    }

    /** Per-pair heartbeat invoked from {@code GuardProxySync#tick}. */
    public static void tick(
            ServerLevel level,
            Mob actor,
            Villager proxy,
            NativeCharacterAdapter adapter,
            boolean socialActive,
            boolean suspended) {
        if (level == null || actor == null || proxy == null) {
            return;
        }
        int actorTick = actor.tickCount;
        if (actorTick % CHECK_INTERVAL != 0) {
            return;
        }
        if (!TownsteadModule.needsEnabled() || !TownsteadServerBridge.isAvailable()
                || dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksTownsteadNeeds(actor)) {
            clearSpeedModifier(actor);
            if (TownsteadServerBridge.isAvailable()) {
                TownsteadServerBridge.keepNeutral(proxy);
            }
            return;
        }
        TownsteadNeedsProfile profile = TownsteadNeedsProfile.forActor(actor, adapter, socialActive, suspended);
        if (!profile.participates()) {
            TownsteadServerBridge.keepNeutral(proxy);
            clearSpeedModifier(actor);
            TownsteadNeedsGoal goal = INSTALLED_GOALS.get(actor.getUUID());
            if (goal != null) {
                goal.updateProfile(profile);
            }
            return;
        }

        ensureGoalInstalled(actor, profile);

        TownsteadServerBridge.NeedsSnapshot snap = TownsteadServerBridge.readNeeds(proxy);
        boolean hungerActive = profile.hunger() && TownsteadServerBridge.isHungerActive() && !snap.suppressesHunger();
        boolean thirstActive = profile.thirst() && TownsteadServerBridge.isThirstActive() && !snap.suppressesThirst();
        boolean fatigueActive = profile.fatigue() && TownsteadServerBridge.isFatigueActive();
        boolean tempActive = profile.temperature() && TownsteadServerBridge.isTemperatureActive()
                && !snap.suppressesTemperature();

        // Passive aquatic hydration for merfolk living or working in water.
        if (profile.aquaticHydration() && thirstActive && actor.isInWaterOrRain() && snap.thirst() < 18) {
            TownsteadServerBridge.hydrateFromNaturalWater(proxy, level.getGameTime());
            snap = TownsteadServerBridge.readNeeds(proxy);
        }

        double penalty = computeSpeedPenalty(snap, hungerActive, thirstActive, fatigueActive, tempActive);
        applySpeedModifier(actor, penalty);

        // Well-fed, hydrated, rested characters gently recover health outside combat.
        if (actorTick % 80 == 0
                && actor.getHealth() < actor.getMaxHealth()
                && actor.getTarget() == null
                && (!hungerActive || snap.hunger() >= 80)
                && (!thirstActive || snap.thirst() >= 14)
                && (!fatigueActive || !snap.collapsed())
                && (!tempActive || !snap.thermalCrisis())) {
            actor.heal(1.0F);
        }

        // Physiological deprivation/thermal harm on a slow cadence.
        if (TownsteadModule.needsHarmEnabled() && actorTick % 160 == 0) {
            boolean canKill = TownsteadServerBridge.needsCanKill();
            if (canKill || actor.getHealth() > 2.0F) {
                if (thirstActive && snap.thirst() <= 0) {
                    actor.hurt(actor.damageSources().dryOut(), 1.0F);
                } else if (hungerActive && snap.hunger() <= 0) {
                    actor.hurt(actor.damageSources().starve(), 1.0F);
                } else if (tempActive && snap.thermalCrisis()) {
                    actor.hurt(snap.bodyTempTenths() > 370
                            ? actor.damageSources().onFire()
                            : actor.damageSources().freeze(), 1.0F);
                }
            }
        }
    }

    static double computeSpeedPenalty(
            TownsteadServerBridge.NeedsSnapshot snap,
            boolean hungerActive,
            boolean thirstActive,
            boolean fatigueActive,
            boolean tempActive) {
        double penalty = 0.0D;
        if (hungerActive) {
            if (snap.hunger() <= 15) {
                penalty -= 0.15D;
            } else if (snap.hunger() <= 25) {
                penalty -= 0.08D;
            }
        }
        if (thirstActive) {
            if (snap.thirst() <= 3) {
                penalty -= 0.15D;
            } else if (snap.thirst() <= 6) {
                penalty -= 0.08D;
            }
        }
        if (fatigueActive) {
            if (snap.collapsed() || snap.fatigue() >= 18) {
                penalty -= 0.25D;
            } else if (snap.fatigue() >= 15) {
                penalty -= 0.10D;
            }
        }
        if (tempActive && snap.thermalCrisis()) {
            penalty -= 0.15D;
        }
        return Math.max(-0.45D, penalty);
    }

    public static void ensureGoalInstalled(Mob actor, TownsteadNeedsProfile profile) {
        UUID id = actor.getUUID();
        TownsteadNeedsGoal existing = INSTALLED_GOALS.get(id);
        if (existing != null && existing.belongsTo(actor)) {
            existing.updateProfile(profile);
            return;
        }
        if (existing != null) existing.detach();
        TownsteadNeedsGoal goal = new TownsteadNeedsGoal(actor, profile);
        INSTALLED_GOALS.put(id, goal);
        actor.goalSelector.addGoal(4, goal);
    }

    private static void applySpeedModifier(Mob actor, double penalty) {
        AttributeInstance attr = actor.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr == null) {
            return;
        }
        if (penalty >= -0.001D) {
            attr.removeModifier(NEEDS_SPEED_MODIFIER_ID);
            return;
        }
        AttributeModifier existing = attr.getModifier(NEEDS_SPEED_MODIFIER_ID);
        if (existing != null && Math.abs(existing.amount() - penalty) < 0.001D) {
            return;
        }
        attr.addOrUpdateTransientModifier(new AttributeModifier(
                NEEDS_SPEED_MODIFIER_ID, penalty, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void clearSpeedModifier(Mob actor) {
        AttributeInstance attr = actor.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null) {
            attr.removeModifier(NEEDS_SPEED_MODIFIER_ID);
        }
    }

    public static void onLeave(Mob actor) {
        INSTALLED_GOALS.computeIfPresent(actor.getUUID(), (id, goal) -> {
            if (!goal.belongsTo(actor)) return goal;
            actor.goalSelector.removeGoal(goal);
            return null;
        });
    }

    public static void forget(UUID actorId) {
        if (actorId != null) {
            INSTALLED_GOALS.remove(actorId);
        }
    }

    public static void clear() {
        INSTALLED_GOALS.clear();
    }
}
