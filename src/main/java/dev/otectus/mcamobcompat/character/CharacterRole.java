package dev.otectus.mcamobcompat.character;

import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.UUID;

/**
 * The role a character's actor serves in, as its native mod gives it: what the role outfits draw and what the
 * role greetings say. Read from the actor's entity type alone, so the server and every client agree on it
 * without a message: a Guard Villagers guard, a Recruits recruit, a Recruits noble, a Workers worker, a Workers
 * cook. A Pillager and a Wandering Trader serve nobody and have no role here.
 *
 * <p>Plain Java on purpose, so it is unit-testable without Minecraft running.
 */
public enum CharacterRole {

    /** A Guard Villagers guard. Dressed by MCA as its own guard profession; greets the player it serves. */
    GUARD(null),
    /** Any Villager Recruits recruit but a noble: the soldier's outfit. */
    RECRUIT("recruit"),
    /** A Villager Recruits noble: the noble's outfit. Hired by nobody, so it never greets as a servant. */
    NOBLE("noble"),
    /** Any Villager Workers worker but a cook: the worker's outfit. */
    WORKER("worker"),
    /** A Villager Workers cook: the cook's outfit. */
    COOK("cook");

    /** How many outfits this mod ships for each role that has one (assets/mcamobcompat/skins/clothing/role). */
    public static final int OUTFITS = 4;

    private final String outfitPool;

    CharacterRole(String outfitPool) {
        this.outfitPool = outfitPool;
    }

    /** The lower-case id: the role's name in dialogue conditions, phrase keys and messages. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The role with this id, or null. */
    public static CharacterRole parse(String id) {
        if (id == null) {
            return null;
        }
        for (CharacterRole role : values()) {
            if (role.id().equals(id.trim().toLowerCase(Locale.ROOT))) {
                return role;
            }
        }
        return null;
    }

    /** Whether this role is drawn with an outfit of its own when the server and the client allow it. */
    public boolean hasOutfit() {
        return outfitPool != null;
    }

    /**
     * The role's outfit for this character, as MCA's clothing value: one of {@link #OUTFITS}, chosen by the
     * character's own UUID, so a character wears the same outfit on every client and after every restart.
     * Null for a role without one.
     */
    public String outfit(UUID character) {
        if (outfitPool == null || character == null) {
            return null;
        }
        return "mcamobcompat:skins/clothing/" + outfitPool + "/" + Math.floorMod(character.hashCode(), OUTFITS) + ".png";
    }

    /** The role of an actor of this entity type, or null for a type that serves in no role. */
    public static CharacterRole of(ResourceLocation actorType) {
        if (actorType == null) {
            return null;
        }
        return of(actorType.getNamespace(), actorType.getPath());
    }

    /** {@link #of(ResourceLocation)} for a namespace and a path. */
    public static CharacterRole of(String namespace, String path) {
        if (namespace == null || path == null) {
            return null;
        }
        return switch (namespace) {
            case "guardvillagers" -> path.equals("guard") ? GUARD : null;
            case "recruits" -> path.equals("villager_noble") ? NOBLE : RECRUIT;
            case "workers" -> path.equals("cook") ? COOK : WORKER;
            default -> null;
        };
    }
}
