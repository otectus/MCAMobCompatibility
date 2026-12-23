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

    /**
     * Copies non-health visual vitals (armor, toughness, air, freeze ticks) onto a detached render
     * view without mutating {@code DATA_HEALTH_ID} or absorption, preventing client-side health-delta
     * observers (such as blood/hit particle mods) from firing false or duplicate effects on render.
     */
    public static void mirrorNonHealthVitals(LivingEntity actor, LivingEntity view) {
        if (actor == null || view == null || actor == view) {
            return;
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
        int air = actor.getAirSupply();
        if (view.getAirSupply() != air) {
            view.setAirSupply(air);
        }
        int frozen = actor.getTicksFrozen();
        if (view.getTicksFrozen() != frozen) {
            view.setTicksFrozen(frozen);
        }
    }

    /** Copies live health, max health, absorption, armor, toughness, air, and freeze ticks onto {@code view}. */
    public static void mirror(LivingEntity actor, LivingEntity view) {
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
        if (Math.abs(view.getAbsorptionAmount() - absorption) > 1.0E-4F) {
            view.setAbsorptionAmount(absorption);
        }
        float targetHealth = Mth.clamp(actor.getHealth(), 0.0F, view.getMaxHealth());
        if (Math.abs(view.getHealth() - targetHealth) > 1.0E-4F) {
            view.setHealth(targetHealth);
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
