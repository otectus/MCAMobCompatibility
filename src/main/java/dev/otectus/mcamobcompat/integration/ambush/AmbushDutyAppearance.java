package dev.otectus.mcamobcompat.integration.ambush;

/** Visual presentation for AMBUSH encounter actors while assigned to an active encounter or vessel. */
public enum AmbushDutyAppearance {
    /** Keep native models, seats, deck interpolation, and held weapons while on duty. */
    NATIVE,
    /** Allow the underlying adapter's MCA appearance for tested roles and seats. */
    ADAPTER
}
