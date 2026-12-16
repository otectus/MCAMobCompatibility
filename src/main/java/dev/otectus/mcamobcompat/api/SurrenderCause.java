package dev.otectus.mcamobcompat.api;

import java.util.Locale;

/**
 * Why a hostile character entered calm surrender.
 */
public enum SurrenderCause {
    /** Unknown or legacy pre-provenance surrender state. */
    UNKNOWN("unknown"),
    /** Spawned already disarmed and surrendered via the fresh-spawn chance. */
    UNARMED_SPAWN("spawn_unarmed"),
    /** Disarmed mid-fight by a qualifying direct primary player melee blow. */
    DISARM("melee_disarm"),
    /** Forced to yield after a surviving blow dropped them to or below the low-health threshold. */
    LOW_HEALTH("low_health"),
    /** Weapon-dependent fighter surrendered after losing its last usable weapon. */
    WEAPON_LOSS("weapon_loss"),
    /** Returned to calm surrender after a temporary retaliation window expired. */
    RETALIATION_COOLED("retaliation_ended");

    private final String id;

    SurrenderCause(String id) {
        this.id = id;
    }

    /** Stable lowercase identifier matching {@code CharacterSurrenderedEvent.getTriggerReason()}. */
    public String id() {
        return id;
    }

    /** Resolves {@code id} (including common aliases) case-insensitively, defaulting to {@link #UNKNOWN}. */
    public static SurrenderCause byId(String id) {
        if (id == null || id.isBlank()) {
            return UNKNOWN;
        }
        String norm = id.trim().toLowerCase(Locale.ROOT);
        for (SurrenderCause cause : values()) {
            if (cause.id.equals(norm) || cause.name().toLowerCase(Locale.ROOT).equals(norm)) {
                return cause;
            }
        }
        return switch (norm) {
            case "unarmed_spawn" -> UNARMED_SPAWN;
            case "disarm" -> DISARM;
            case "retaliation_cooled" -> RETALIATION_COOLED;
            default -> UNKNOWN;
        };
    }
}
