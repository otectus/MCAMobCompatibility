package dev.otectus.mcamobcompat.surrender;

import java.util.Locale;

/**
 * Combat surrender stage of an eligible hostile actor.
 *
 * <p>Kept strictly separate from character standing and identity lifecycle: until redemption
 * commits, the character remains an isolated {@code HOSTILE} actor.
 */
public enum SurrenderStage {

    /** Fighting normally. */
    NONE((byte) 0),

    /** Calmly surrendered: arms raised / surrender cue shown, truce active, redeemable. */
    SURRENDERED((byte) 1),

    /** Temporarily angered by a subsequent hit while surrendered: fighting back until timer expires. */
    RETALIATING((byte) 2);

    private final byte code;

    SurrenderStage(byte code) {
        this.code = code;
    }

    public byte code() {
        return code;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static SurrenderStage byCode(byte code) {
        return switch (code) {
            case 1 -> SURRENDERED;
            case 2 -> RETALIATING;
            default -> NONE;
        };
    }
}
