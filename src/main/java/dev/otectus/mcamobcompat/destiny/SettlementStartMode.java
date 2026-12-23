package dev.otectus.mcamobcompat.destiny;

/** How Mob Compat populates and protects MCA Destiny settlement starting locations. */
public enum SettlementStartMode {
    /** Add verified built-in destinations and valid server datapack rules, and guard unsafe starts. */
    CURATED,
    /** Restrict managed additions strictly to explicitly included providers or structures. */
    ALLOWLIST,
    /** Add no managed choices, but still guard recognized native/manual/auto-discovered starts. */
    PROTECT_EXISTING
}
