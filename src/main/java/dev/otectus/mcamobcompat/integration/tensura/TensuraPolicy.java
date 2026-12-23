package dev.otectus.mcamobcompat.integration.tensura;

import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.util.ModIds;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Pure classification, exclusion, role, animal, romance/parenting, and outfit policy for
 * Tensura: Reincarnated 2.0.1.5 (ManasMods).
 *
 * <p>Covers all verified entity types from the base jar:
 * <ul>
 *   <li>Eligible social base humanoid types: {@code dwarf}, {@code goblin}, {@code lizardman},
 *       {@code orc}, {@code falmuth_knight}, {@code otherworlder} — each still evaluated at runtime
 *       for juvenile, summon, clone, boss, temporary control, and subordinate state.</li>
 *   <li>Hard-excluded bosses, story actors, clones, constructs, undead, spirits, and monsters —
 *       excluded even in visual-only mode and never upgradeable by a datapack tag.</li>
 *   <li>Semantic animals ({@link AnimalCategory}) for mounts, livestock, and pets.</li>
 * </ul>
 */
public final class TensuraPolicy {

    /** Base humanoid entity paths eligible for runtime state evaluation. */
    public static final Set<String> ELIGIBLE_HUMANOID_PATHS = Set.of(
            "dwarf",
            "goblin",
            "lizardman",
            "orc",
            "falmuth_knight",
            "otherworlder"
    );

    /** Hard-excluded bosses, named story actors, clones, constructs, and undead humanoids. */
    public static final Set<String> HARD_EXCLUDED_PATHS = Set.of(
            "gazel_dwargo", "hinata_sakaguchi", "shizu", "folgen",
            "kirara_mizutani", "kyoya_tachibana", "mai_furuki", "mark_lauren",
            "shin_ryusei", "shinji_tanimura", "shogo_taguchi",
            "clone", "ifrit_clone", "bone_golem", "training_dummy",
            "skeleton_humanoid", "zombie_humanoid",
            "orc_lord", "orc_disaster", "charybdis", "ifrit", "elemental_colossus", "akash",
            "elemental_golem", "lesser_daemon", "greater_daemon", "arch_daemon", "daemon_lord",
            "sylphide", "undine", "salamander", "gnome", "war_gnome",
            "wind_spirit", "water_spirit", "fire_spirit", "earth_spirit",
            "space_spirit", "light_spirit", "dark_spirit",
            "slime", "metal_slime", "supermassive_slime",
            "tempest_serpent", "black_spider", "king_spider", "knight_spider",
            "giant_ant", "evil_centipede", "megalodon", "hell_moth", "hell_caterpillar",
            "crawler", "sissnake", "moth"
    );

    public static final Set<String> MOUNT_PATHS = Set.of(
            "pegasus", "pegacorn", "unicorn", "direwolf", "hover_lizard", "leech_lizard",
            "spear_toro", "blade_tiger", "armorsaurus", "feathered_serpent", "barghest", "beast_gnome"
    );

    public static final Set<String> LIVESTOCK_PATHS = Set.of(
            "cattledeer", "horned_rabbit", "landfish", "giant_cod", "giant_salmon", "aqua_frog"
    );

    public static final Set<String> PET_PATHS = Set.of(
            "winged_cat", "hound_dog", "one_eyed_owl", "dragon_peacock",
            "horned_bear", "giant_bear", "giant_bat"
    );

    private TensuraPolicy() {
    }

    public enum SocialCategory {
        CIVILIAN,
        MERCHANT,
        DEFENDER,
        VISITOR,
        OWNED_SUBORDINATE,
        EXCLUDED_BOSS_OR_STORY,
        EXCLUDED_SUMMON_OR_CLONE,
        EXCLUDED_JUVENILE,
        EXCLUDED_NON_PERSON
    }

    public enum AnimalCategory {
        NONE,
        MOUNT,
        LIVESTOCK,
        PET
    }

    public record Config(
            boolean mcaCharacters,
            boolean useMcaAppearance,
            boolean civilians,
            boolean merchants,
            boolean defenders,
            boolean visitors,
            boolean ownedSubordinates,
            boolean romance,
            boolean parenting,
            Collection<String> excludedEntityTypes) {

        public static Config defaults() {
            return new Config(true, false, true, true, true, true, false, true, false, Set.of());
        }
    }

    public record RuntimeState(
            String namespace,
            String path,
            boolean baby,
            boolean arenaBoss,
            boolean summoned,
            boolean temporaryControlled,
            boolean spiritualForm,
            boolean hasPermanentOwner,
            boolean tamedByNonPlayer,
            boolean isMerchantEntity,
            String professionId,
            boolean wantsToTrade,
            boolean working,
            boolean hasOffers) {
    }

    public record Classification(
            SocialCategory category,
            boolean structurallyClaimed,
            boolean socialEligible,
            boolean visualEligible,
            Residency residency,
            boolean combatant,
            String exclusionReason) {

        public boolean isHardExcluded() {
            return category == SocialCategory.EXCLUDED_BOSS_OR_STORY
                    || category == SocialCategory.EXCLUDED_SUMMON_OR_CLONE
                    || category == SocialCategory.EXCLUDED_JUVENILE
                    || category == SocialCategory.EXCLUDED_NON_PERSON;
        }
    }

    /** Classifies any Tensura entity strictly from type + live runtime state + config (§6.1). */
    public static Classification classify(RuntimeState s, Config cfg) {
        if (s == null || !ModIds.TENSURA.equals(s.namespace()) || s.path() == null) {
            return new Classification(SocialCategory.EXCLUDED_NON_PERSON, false, false, false,
                    Residency.VISITOR, false, "not_tensura");
        }
        String path = s.path().toLowerCase(Locale.ROOT);
        String fullId = ModIds.TENSURA + ":" + path;

        if (HARD_EXCLUDED_PATHS.contains(path) || s.arenaBoss()) {
            return new Classification(SocialCategory.EXCLUDED_BOSS_OR_STORY, false, false, false,
                    Residency.VISITOR, true, "boss_or_story_actor");
        }
        if (!ELIGIBLE_HUMANOID_PATHS.contains(path)) {
            return new Classification(SocialCategory.EXCLUDED_NON_PERSON, false, false, false,
                    Residency.VISITOR, false, "non_person_entity");
        }
        // Runtime disqualifiers on shared humanoid types (never cached at type level!).
        if (s.summoned() || s.temporaryControlled() || s.spiritualForm()) {
            return new Classification(SocialCategory.EXCLUDED_SUMMON_OR_CLONE, true, false, false,
                    Residency.VISITOR, false, "summon_or_temporary_form");
        }
        if (s.baby()) {
            return new Classification(SocialCategory.EXCLUDED_JUVENILE, true, false, false,
                    Residency.RESIDENT, false, "juvenile");
        }
        if (isExcludedByConfig(fullId, path, cfg.excludedEntityTypes())) {
            return new Classification(SocialCategory.EXCLUDED_NON_PERSON, true, false, false,
                    Residency.VISITOR, false, "excluded_by_config");
        }

        // Owned permanent subordinate check (opt-in via ownedCharacters = false default).
        if (s.hasPermanentOwner() && !s.tamedByNonPlayer()) {
            boolean enabled = cfg.ownedSubordinates();
            boolean social = cfg.mcaCharacters() && enabled;
            boolean visual = cfg.useMcaAppearance() && enabled;
            return new Classification(SocialCategory.OWNED_SUBORDINATE, true, social, visual,
                    Residency.VISITOR, isCombatantPath(path, s.professionId()),
                    enabled ? "" : "owned_subordinates_disabled");
        }

        String prof = s.professionId() == null ? "" : s.professionId().toLowerCase(Locale.ROOT);
        boolean isRoyalGuard = prof.contains("royal_guard") || prof.contains("guard");

        SocialCategory category;
        Residency residency;
        boolean combatant;
        boolean roleEnabled;

        if (isRoyalGuard || "falmuth_knight".equals(path)) {
            category = SocialCategory.DEFENDER;
            residency = "falmuth_knight".equals(path) ? Residency.VISITOR : Residency.RESIDENT;
            combatant = true;
            roleEnabled = cfg.defenders();
        } else if ("otherworlder".equals(path)) {
            category = SocialCategory.VISITOR;
            residency = Residency.VISITOR;
            combatant = true;
            roleEnabled = cfg.visitors();
        } else if (s.isMerchantEntity() && (s.wantsToTrade() || s.hasOffers() || isMerchantProfession(prof))) {
            category = SocialCategory.MERCHANT;
            residency = Residency.RESIDENT;
            combatant = false;
            roleEnabled = cfg.merchants();
        } else if ("orc".equals(path)) {
            category = SocialCategory.DEFENDER;
            residency = Residency.RESIDENT;
            combatant = true;
            roleEnabled = cfg.defenders();
        } else {
            category = SocialCategory.CIVILIAN;
            residency = Residency.RESIDENT;
            combatant = false;
            roleEnabled = cfg.civilians();
        }

        boolean social = cfg.mcaCharacters() && roleEnabled;
        boolean visual = cfg.useMcaAppearance() && roleEnabled;
        String reason = roleEnabled ? "" : ("role_disabled:" + category.name().toLowerCase(Locale.ROOT));
        return new Classification(category, true, social, visual, residency, combatant, reason);
    }

    /** Semantic animal classification for {@link TensuraAnimalProvider}. */
    public static AnimalCategory classifyAnimal(String namespace, String path, boolean isTensuraMount, boolean isOwned) {
        if (!ModIds.TENSURA.equals(namespace) || path == null) {
            return AnimalCategory.NONE;
        }
        String p = path.toLowerCase(Locale.ROOT);
        if (isTensuraMount || MOUNT_PATHS.contains(p)) {
            return AnimalCategory.MOUNT;
        }
        if (LIVESTOCK_PATHS.contains(p)) {
            return isOwned ? AnimalCategory.PET : AnimalCategory.LIVESTOCK;
        }
        if (PET_PATHS.contains(p) || isOwned) {
            return AnimalCategory.PET;
        }
        return AnimalCategory.NONE;
    }

    /** Romance/marriage eligibility gate (§6.3). */
    public static boolean allowsRomance(Classification cls, Config cfg) {
        if (cls == null || cfg == null || !cfg.romance() || !cls.socialEligible()) {
            return false;
        }
        return cls.residency() == Residency.RESIDENT
                && cls.category() != SocialCategory.OWNED_SUBORDINATE
                && cls.category() != SocialCategory.VISITOR;
    }

    /** Parenting gate: requires romance + explicit parenting opt-in + permanent resident (§6.3, off by default). */
    public static boolean allowsParenting(Classification cls, Config cfg) {
        return allowsRomance(cls, cfg) && cfg.parenting();
    }

    /** Maps verified Tensura form + profession to shipped MCA clothing pools when {@code useTensuraMcaAppearance} is on. */
    public static String outfitFor(String path, String professionId, UUID seed) {
        String p = path == null ? "" : path.toLowerCase(Locale.ROOT);
        String prof = professionId == null ? "" : professionId.toLowerCase(Locale.ROOT);
        String pool;
        if ("dwarf".equals(p)) {
            if (prof.contains("royal_guard") || prof.contains("guard")) {
                pool = "dwarf_guard";
            } else if (prof.contains("smith") || prof.contains("armorer") || prof.contains("weapon") || prof.contains("tool")) {
                pool = "dwarf_blacksmith";
            } else if (prof.contains("inn") || prof.contains("bar") || prof.contains("cook") || prof.contains("butcher")) {
                pool = "dwarf_innkeeper";
            } else if (prof.contains("jewel") || prof.contains("cleric") || prof.contains("librarian") || prof.contains("mage")) {
                pool = "dwarf_jeweler";
            } else {
                pool = "dwarf_villager";
            }
        } else if ("goblin".equals(p)) {
            if (prof.contains("smith") || prof.contains("weapon")) {
                pool = "goblin_blacksmith";
            } else if (prof.contains("merchant") || prof.contains("trader")) {
                pool = "goblin_merchant";
            } else {
                pool = "goblin_wanderer";
            }
        } else if ("lizardman".equals(p) || "orc".equals(p)) {
            pool = "kobold_warrior";
        } else if ("falmuth_knight".equals(p)) {
            pool = "recruit";
        } else {
            pool = "wandering_trader";
        }
        int variant = Math.floorMod(seed == null ? 0 : seed.hashCode(), 4);
        return "mcamobcompat:skins/clothing/" + pool + "/" + variant + ".png";
    }

    private static boolean isMerchantProfession(String prof) {
        if (prof.isEmpty() || prof.endsWith(":none") || "none".equals(prof) || prof.contains("nitwit")) {
            return false;
        }
        return !prof.contains("guard");
    }

    private static boolean isCombatantPath(String path, String prof) {
        return "falmuth_knight".equals(path) || "orc".equals(path) || "otherworlder".equals(path)
                || (prof != null && prof.toLowerCase(Locale.ROOT).contains("guard"));
    }

    private static boolean isExcludedByConfig(String fullId, String path, Collection<String> excluded) {
        if (excluded == null || excluded.isEmpty()) {
            return false;
        }
        for (String entry : excluded) {
            if (entry == null || entry.isBlank()) continue;
            String norm = entry.trim().toLowerCase(Locale.ROOT);
            if (norm.equals(fullId) || norm.equals(path)) {
                return true;
            }
        }
        return false;
    }
}
