package dev.otectus.mcamobcompat.character;

/** Client rendering policy for invisible Illusioner mirror decoys. */
public enum IllusionAppearanceMode {
    /** Render each active Illusioner decoy using the same MCA appearance as the real actor. */
    FOLLOW_ACTOR,
    /** Keep vanilla's native Illusioner decoy renderer even when the real actor uses MCA appearance. */
    NATIVE
}
