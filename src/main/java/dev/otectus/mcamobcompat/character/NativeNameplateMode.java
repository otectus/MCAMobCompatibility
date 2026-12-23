package dev.otectus.mcamobcompat.character;

/** Client rendering policy for nameplates above natively-rendered bridged characters. */
public enum NativeNameplateMode {
    /** Display the canonical character name above native-model characters following MCA's visibility rules. */
    FOLLOW_MCA,
    /** Delegate nameplates solely to the native mob's own vanilla/modded renderer. */
    NATIVE_ONLY,
    /** Suppress Mob Compat native-model nameplates on this client. */
    OFF
}
