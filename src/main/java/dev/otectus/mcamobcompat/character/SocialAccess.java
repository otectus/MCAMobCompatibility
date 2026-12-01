package dev.otectus.mcamobcompat.character;

/**
 * Whether one player may reach one actor's person through MCA's social screen right now, and if not, the
 * translatable reason to tell them. Decided on the server for that player at that moment, and checked again
 * at every MCA request -- never cached per type or broadcast as if every player stood in the same relation.
 *
 * @param allowed   whether MCA's social screen and actions may be used
 * @param reasonKey the translation key explaining a refusal; empty when allowed
 */
public record SocialAccess(boolean allowed, String reasonKey) {

    public static final SocialAccess ALLOWED = new SocialAccess(true, "");

    public SocialAccess {
        reasonKey = reasonKey == null ? "" : reasonKey;
    }

    public static SocialAccess refused(String reasonKey) {
        return new SocialAccess(false, reasonKey);
    }
}
