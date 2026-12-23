package dev.otectus.mcamobcompat.destiny;

/** Policy governing Valarian Conquest faction settlements in MCA Destiny. */
public enum ValarianStartMode {
    /** Offer ordinary starter citizenship once on a confirmed, eligible newcomer start. */
    OFFER_CITIZENSHIP,
    /** Allow starting at a Valarian faction settlement only for verified existing members. */
    MEMBERS_ONLY,
    /** Exclude managed Valarian faction starts; protect against unsafe unaligned arrival. */
    DISABLED
}
