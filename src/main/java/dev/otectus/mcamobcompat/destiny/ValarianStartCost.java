package dev.otectus.mcamobcompat.destiny;

/** Cost mode for Valarian Conquest starter citizenship granted during Destiny. */
public enum ValarianStartCost {
    /** Waive the audited native scroll entry price (25 Gold Ingots / 5 Emeralds) on first start. */
    FREE_START,
    /** Require and atomically deduct the verified native item cost before granting membership. */
    NATIVE_COST
}
