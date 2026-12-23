package dev.otectus.mcamobcompat.destiny;

/** Fallback behavior when a managed settlement start cannot locate a safe landing. */
public enum SettlementFailureAction {
    /** Keep the player in the Destiny picker so they can retry or choose another settlement. */
    CHOOSE_AGAIN,
    /** Offer a verified safe, non-granting native fallback with explanation, or retry if unavailable. */
    SAFE_DEFAULT
}
