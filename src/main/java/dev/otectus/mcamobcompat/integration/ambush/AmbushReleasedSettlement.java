package dev.otectus.mcamobcompat.integration.ambush;

/** Whether eligible surviving AMBUSH visitors may settle after confirmed release from an encounter. */
public enum AmbushReleasedSettlement {
    /** Defer to existing Mob Compat and server settlement rules once upstream ownership ends. */
    EXISTING_RULES,
    /** Never permit released AMBUSH encounter actors to settle permanently. */
    NEVER
}
