package dev.otectus.mcamobcompat.integration.townstead;

import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.Residency;
import net.minecraft.world.entity.Mob;

/**
 * Classifies whether a bridged character participates in Townstead physiological needs simulation
 * and which behaviors (hunger, thirst, fatigue/rest, temperature/shelter, aquatic hydration) apply
 * to its role and biology.
 */
public record TownsteadNeedsProfile(
        boolean participates,
        boolean hunger,
        boolean thirst,
        boolean fatigue,
        boolean temperature,
        boolean autonomousRest,
        boolean autonomousThermalRelief,
        boolean aquaticHydration,
        boolean visitorGuest,
        String exclusionReason) {

    public static final TownsteadNeedsProfile EXCLUDED_SUSPENDED =
            new TownsteadNeedsProfile(false, false, false, false, false, false, false, false, false, "suspended");
    public static final TownsteadNeedsProfile EXCLUDED_HOSTILE =
            new TownsteadNeedsProfile(false, false, false, false, false, false, false, false, false, "hostile");
    public static final TownsteadNeedsProfile RESIDENT_STANDARD =
            new TownsteadNeedsProfile(true, true, true, true, true, true, true, false, false, "");
    public static final TownsteadNeedsProfile VISITOR_GUEST =
            new TownsteadNeedsProfile(true, true, true, true, true, true, true, false, true, "");
    public static final TownsteadNeedsProfile AQUATIC_MERFOLK =
            new TownsteadNeedsProfile(true, true, true, true, true, false, false, true, false, "");

    /** Resolves the participation profile for a live bridged actor. */
    public static TownsteadNeedsProfile forActor(
            Mob actor, NativeCharacterAdapter adapter, boolean socialActive, boolean suspended) {
        if (actor == null || adapter == null || !socialActive || suspended) {
            return EXCLUDED_SUSPENDED;
        }
        String adapterPath = adapter.id().getPath();
        boolean hostileRole = adapter.hostileRole();
        boolean currentlyHostile = adapter.isCurrentlyHostile(actor);
        boolean visitor = adapter.residency(actor) == Residency.VISITOR
                || "wandering_traders".equals(adapterPath)
                || "visiting_villagers".equals(adapterPath);
        return classify(adapterPath, socialActive, suspended, hostileRole, currentlyHostile, visitor);
    }

    /** Pure policy classifier pinned by unit tests without requiring Minecraft runtime state. */
    public static TownsteadNeedsProfile classify(
            String adapterPath,
            boolean socialActive,
            boolean suspended,
            boolean hostileRole,
            boolean currentlyHostile,
            boolean visitor) {
        if (!socialActive || suspended || adapterPath == null || adapterPath.isBlank()) {
            return EXCLUDED_SUSPENDED;
        }
        if (hostileRole || currentlyHostile) {
            return EXCLUDED_HOSTILE;
        }
        if ("sea_dwellers".equals(adapterPath)) {
            return AQUATIC_MERFOLK;
        }
        if (visitor || "wandering_traders".equals(adapterPath) || "visiting_villagers".equals(adapterPath)) {
            return VISITOR_GUEST;
        }
        return RESIDENT_STANDARD;
    }

    /** True when physiological state is critical enough to override non-urgent player orders. */
    public boolean isEmergency(int hunger, int thirst, boolean thirstActive, boolean collapsed, boolean thermalCrisis) {
        if (!participates) {
            return false;
        }
        if (this.hunger && hunger <= 20) {
            return true;
        }
        if (this.thirst && thirstActive && thirst <= 4) {
            return true;
        }
        if (this.fatigue && collapsed) {
            return true;
        }
        return this.temperature && thermalCrisis;
    }
}
