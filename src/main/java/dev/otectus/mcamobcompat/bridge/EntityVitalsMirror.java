package dev.otectus.mcamobcompat.bridge;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * Copies live combat vitals from an actor onto a detached render view so nameplates and health/armor
 * overlays inspecting either entity see identical current/maximum health, absorption, armor, air,
 * and freeze state instead of spawn defaults.
 */
public final class EntityVitalsMirror {

    private EntityVitalsMirror() {
    }

    /** Copies live health, max health, absorption, armor, toughness, air, and freeze ticks onto {@code view}. */
    public static void mirror(LivingEntity actor, LivingEntity view) {
        if (actor == null || view == null || actor == view) {
            return;
        }
        mirrorNonHealthVitals(actor, view);
        float targetHealth = Mth.clamp(actor.getHealth(), 0.0F, view.getMaxHealth());
        if (Math.abs(view.getHealth() - targetHealth) > 1.0E-4F) {
            view.setHealth(targetHealth);
        }
    }

    /**
     * Copies non-health combat vitals (max health, armor, toughness, absorption, air, freeze) onto a
     * detached render view without mutating {@code DATA_HEALTH_ID}, so client-side health-delta
     * listeners (e.g. blood/hit-particle mods) never fire false damage effects on healthy characters.
     */
    public static void mirrorNonHealthVitals(LivingEntity actor, LivingEntity view) {
        if (actor == null || view == null || actor == view) {
            return;
        }
        double actorMax = Math.max(1.0D, actor.getMaxHealth());
        var maxHealth = view.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null && Math.abs(maxHealth.getBaseValue() - actorMax) > 1.0E-4D) {
            maxHealth.setBaseValue(actorMax);
        }
        var armor = view.getAttribute(Attributes.ARMOR);
        double actorArmor = actor.getArmorValue();
        if (armor != null && Math.abs(armor.getBaseValue() - actorArmor) > 1.0E-4D) {
            armor.setBaseValue(actorArmor);
        }
        var toughness = view.getAttribute(Attributes.ARMOR_TOUGHNESS);
        double actorToughness = actor.getAttribute(Attributes.ARMOR_TOUGHNESS) != null
                ? actor.getAttributeValue(Attributes.ARMOR_TOUGHNESS) : 0.0D;
        if (toughness != null && Math.abs(toughness.getBaseValue() - actorToughness) > 1.0E-4D) {
            toughness.setBaseValue(actorToughness);
        }
        float absorption = Math.max(0.0F, actor.getAbsorptionAmount());
        var maxAbsorption = view.getAttribute(Attributes.MAX_ABSORPTION);
        double actorMaxAbsorption = Math.max(actor.getMaxAbsorption(), absorption);
        if (maxAbsorption != null && Math.abs(maxAbsorption.getBaseValue() - actorMaxAbsorption) > 1.0E-4D) {
            maxAbsorption.setBaseValue(actorMaxAbsorption);
        }
        if (Math.abs(view.getAbsorptionAmount() - absorption) > 1.0E-4F) {
            view.setAbsorptionAmount(absorption);
        }
        int air = actor.getAirSupply();
        if (view.getAirSupply() != air) {
            view.setAirSupply(air);
        }
        int frozen = actor.getTicksFrozen();
        if (view.getTicksFrozen() != frozen) {
            view.setTicksFrozen(frozen);
        }
    }
}
