package dev.otectus.mcamobcompat.character;

/** Client portrait framing policy when rendering bridged characters inside dialogue/quest screens. */
public enum PortraitFramingMode {
    /** Automatically center and scale the speaker's head/face across species, scales, and poses. */
    AUTO,
    /** Use raw unadjusted portrait transforms without species/height alignment. */
    VANILLA
}
