package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.api.GuardGender;
import dev.otectus.mcamobcompat.mca.McaBinding;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Rolls a guard's name, gender and personality from its UUID.
 *
 * <p><b>Why a bundled list at all.</b> A bridged guard's real name now comes from the hidden MCA
 * proxy villager, rolled by MCA itself. These lists are the seed and the fallback: they name a
 * guard before its proxy exists and whenever MCA is unreachable, so an identity is never nameless
 * and never depends on MCA's own resources being where we last saw them.
 *
 * <p>Everything here is derived from the UUID alone, so a guard whose identity was never stored --
 * one created before this feature existed, or after a data file was lost -- regenerates exactly the
 * same name, gender and personality. The rolled values are still persisted, so a later edit to
 * these lists cannot rename a guard somebody already knows.
 *
 * <p>No Minecraft types are touched, deliberately: this class and {@link GuardIdentityData} are
 * unit-testable without bootstrapping the game.
 */
final class GuardNames {

    /** Salts, so the three rolls are independent draws rather than the same stream three times. */
    private static final long GENDER_SALT = 0x9E3779B97F4A7C15L;
    private static final long NAME_SALT = 0xC2B2AE3D27D4EB4FL;
    private static final long PERSONALITY_SALT = 0x165667B19E3779F9L;

    private static final List<String> MALE_NAMES = List.of(
            "Alden", "Bertram", "Cedric", "Dorian", "Edmund", "Fenwick", "Godfrey", "Hollis",
            "Ivor", "Jarrod", "Kellan", "Lowell", "Merrick", "Norwood", "Osric", "Percival",
            "Quillon", "Roderick", "Selwyn", "Tobias", "Ulric", "Verner", "Wystan", "Yorick");

    private static final List<String> FEMALE_NAMES = List.of(
            "Adelie", "Beatrix", "Clarimond", "Dervla", "Elspeth", "Fenella", "Gisela", "Hesper",
            "Isolde", "Jocelyn", "Katriona", "Linnet", "Maribel", "Nerissa", "Ottoline", "Perrine",
            "Quenilda", "Rowena", "Sabine", "Thomasin", "Ursel", "Verity", "Winnifred", "Ysolda");

    /**
     * Fallback rollable personality roster matching MCA 7.8.5's 14 active built-in personalities
     * (excluding {@code unassigned}) when MCA's own {@code Personality.REGISTRY} / enum cannot be
     * queried dynamically (e.g. unit tests or unbound runtimes).
     *
     * <p>When MCA is bound, {@link #personalities()} reads MCA's live registry/enum via
     * {@link McaBinding#rollablePersonalities()} so Forge 7.6 (13), Forge 7.7.6 (16), NeoForge
     * 7.8.5 (14), and addon-registered personalities are all rolled natively without dead IDs.
     */
    static final List<String> FALLBACK_PERSONALITIES = List.of(
            "friendly", "flirty", "playful", "gloomy", "sensitive", "greedy", "odd",
            "crabby", "extroverted", "introverted", "relaxed", "anxious", "peaceful", "upbeat");

    private GuardNames() {
    }

    /** A 50/50 gender roll for this UUID. */
    static GuardGender gender(UUID uuid) {
        return rollFor(uuid, GENDER_SALT).nextBoolean() ? GuardGender.MALE : GuardGender.FEMALE;
    }

    /** A name from the list for this gender. */
    static String name(UUID uuid, GuardGender gender) {
        List<String> pool = gender == GuardGender.FEMALE ? FEMALE_NAMES : MALE_NAMES;
        return pool.get(rollFor(uuid, NAME_SALT).nextInt(pool.size()));
    }

    /** A personality id for this UUID, drawn from MCA's live registry or the 7.8.5 fallback baseline. */
    static String personality(UUID uuid) {
        List<String> pool = personalities();
        return pool.get(rollFor(uuid, PERSONALITY_SALT).nextInt(pool.size()));
    }

    /**
     * A name drawn from a weighted pool, deterministically for this UUID.
     *
     * <p>Exists for a caller holding a weighted name pool read from data. The walk is over
     * cumulative weights, so a name weighted 3600 really is thirty-six times as likely as one
     * weighted 100, and it is driven by the same UUID-seeded stream the bundled
     * roll uses, so a guard's name is still a pure function of its UUID and the pool it was drawn
     * from. Empty pool, mismatched lists or a total weight of zero all return empty rather than
     * guessing; the caller falls back to the bundled list.
     */
    static Optional<String> weightedName(UUID uuid, List<String> names, List<Integer> weights) {
        if (names == null || weights == null || names.isEmpty() || names.size() != weights.size()) {
            return Optional.empty();
        }
        long total = 0L;
        for (Integer weight : weights) {
            if (weight != null && weight > 0) {
                total += weight;
            }
        }
        if (total <= 0L) {
            return Optional.empty();
        }

        long roll = Math.floorMod(rollFor(uuid, NAME_SALT).nextLong(), total);
        for (int i = 0; i < names.size(); i++) {
            Integer weight = weights.get(i);
            if (weight == null || weight <= 0) {
                continue;
            }
            roll -= weight;
            if (roll < 0L) {
                return Optional.ofNullable(names.get(i));
            }
        }
        return Optional.ofNullable(names.get(names.size() - 1));
    }

    /** The active personality roster (MCA's live registry/enum when bound, else the 7.8.5 baseline). */
    static List<String> personalities() {
        List<String> live = McaBinding.rollablePersonalities();
        return live.isEmpty() ? FALLBACK_PERSONALITIES : live;
    }

    private static Random rollFor(UUID uuid, long salt) {
        return new Random(uuid.getMostSignificantBits() * 31L + uuid.getLeastSignificantBits() + salt);
    }
}
