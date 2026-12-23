package dev.otectus.mcamobcompat.integration.ambush;

/** Social interaction mode for friendly or neutral AMBUSH encounter actors while on duty. */
public enum AmbushSocialMode {
    /** Allow brief, safe social interaction only when idle and permitted by the native role. */
    IDLE_ONLY,
    /** Keep all clicks native while on duty; encounter safety rules remain active. */
    NATIVE_ONLY
}
