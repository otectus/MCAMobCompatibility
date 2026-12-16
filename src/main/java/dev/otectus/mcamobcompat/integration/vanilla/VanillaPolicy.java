package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.SocialAccess;

import java.util.Locale;
import java.util.Set;

/**
 * The decisions behind the vanilla Pillager and Wandering Trader characters, free of every Minecraft and
 * MCA type so they are pinned exactly by {@code VanillaPolicyTest}: who may talk to whom, which of MCA's
 * actions each role supports, and why an actor left the world.
 *
 * <p><b>MCA's commands, as MCA 7.6 and 7.7 name them.</b> Its villager command handler matches a movement
 * state ({@code follow}, {@code stay}, {@code move}) or a chore ({@code none}, {@code prospecting},
 * {@code harvesting}, {@code chopping}, {@code hunting}, {@code fishing}) first, then a fixed set of
 * actions, some with a {@code .argument} ({@code profession.guard}, {@code location.<structure>}). A
 * command no one here names -- one another mod added -- is left to MCA and that mod for a visitor who may
 * talk at all, and never reaches the person of one who may not.
 */
public final class VanillaPolicy {

    /** Translation keys for the refusals this policy gives. */
    public static final String HOSTILE = "message.mcamobcompat.pillager.hostile";
    public static final String PILLAGER_UNSUPPORTED = "message.mcamobcompat.pillager.unsupported";
    public static final String WITCH_HOSTILE = "message.mcamobcompat.witch.hostile";
    public static final String WITCH_UNSUPPORTED = "message.mcamobcompat.witch.unsupported";
    public static final String ILLAGER_HOSTILE = "message.mcamobcompat.illager.hostile";
    public static final String ILLAGER_UNSUPPORTED = "message.mcamobcompat.illager.unsupported";
    public static final String ACTOR_UNAVAILABLE = "message.mcamobcompat.command.actor_unavailable";
    public static final String TRADER_TRADING = "message.mcamobcompat.trader.trading";
    public static final String TRADER_DANGER = "message.mcamobcompat.trader.danger";
    public static final String WIZARD_HOSTILE = "message.mcamobcompat.wizard.hostile";
    public static final String WIZARD_TRADING = "message.mcamobcompat.wizard.trading";
    public static final String VISITOR_RESIDENT_ONLY = "message.mcamobcompat.trader.resident_only";
    public static final String VISITOR_COMMITMENT = "message.mcamobcompat.trader.commitment";
    public static final String VISITOR_NOT_FOR_HIRE = "message.mcamobcompat.trader.not_for_hire";
    public static final String VISITOR_UNSUPPORTED = "message.mcamobcompat.trader.unsupported";
    public static final String SETTLEMENT_OFF = "message.mcamobcompat.settle.disabled";

    /** MCA's movement-state commands. */
    static final Set<String> MOVEMENT = Set.of("follow", "stay", "move");

    /** MCA's chore commands, and the one that stops a chore. */
    static final Set<String> CHORES = Set.of("none", "prospecting", "harvesting", "chopping", "hunting", "fishing",
            "stopworking");

    /** Talk, gifts and harmless dialogue outcomes: real MCA data, needing no body that moves. */
    static final Set<String> SOCIAL = Set.of("gift", "location", "apologize", "slap");

    /**
     * What only a resident can do: a home, a workplace, a bed, a ride, being carried, an MCA inventory and
     * every permanent family commitment. On a hidden, pinned person none of it could be real.
     */
    static final Set<String> RESIDENT_ONLY = Set.of("sethome", "gohome", "setworkplace", "ridehorse", "pick_up",
            "inventory", "armor", "procreate", "adopt", "divorcepapers", "divorceconfirm");

    /** MCA's mercenary hire: a visiting merchant is not for hire, and never pays or is paid for it. */
    static final Set<String> HIRE = Set.of("hire_short", "hire_long");

    /** Administrative or job-changing actions no visiting role supports. */
    static final Set<String> UNSUPPORTED = Set.of("execute", "pardon", "profession", "infected");

    /** MCA's main dialogue menu, the question its "stay" answer belongs to. */
    public static final String MAIN_QUESTION = "main";

    /**
     * MCA's own answer for asking a passing adventurer to settle: its results are MCA's chances, its
     * {@code asked_to_stay} memory, its village-room refusal, and on success the {@code stay_in_village}
     * command, which for a trader's person is the settlement transition.
     */
    public static final String STAY_ANSWER = "stay";

    private VanillaPolicy() {
    }

    // ------------------------------------------------------------------------- pillagers & witches

    /**
     * Whether a player may talk to a Pillager's person. A Pillager is hostile by nature: it is presumed
     * hostile with no target, between targets and just after losing one. The only states in which
     * its hostility provably cannot act are a Pillager whose AI is off ({@code NoAI}) or a Pillager in
     * calm surrender under Mob Compat's Surrender system. Even then a target, aggression or a raid
     * keeps it closed.
     */
    public static SocialAccess pillagerAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                              boolean raiding) {
        return pillagerAccess(alive, noAi, hasTarget, aggressive, raiding, false);
    }

    public static SocialAccess pillagerAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                              boolean raiding, boolean calmlySurrendered) {
        return hostileAccess(alive, noAi, hasTarget, aggressive, raiding, calmlySurrendered, HOSTILE);
    }

    /** Whether a player may talk to a Witch's person; same hostile-role rule as Pillagers. */
    public static SocialAccess witchAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                           boolean raiding) {
        return witchAccess(alive, noAi, hasTarget, aggressive, raiding, false);
    }

    public static SocialAccess witchAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                           boolean raiding, boolean calmlySurrendered) {
        return hostileAccess(alive, noAi, hasTarget, aggressive, raiding, calmlySurrendered, WITCH_HOSTILE);
    }

    /** Whether a player may talk to an Illager's person; same hostile-role rule as Pillagers. */
    public static SocialAccess illagerAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                             boolean raiding) {
        return illagerAccess(alive, noAi, hasTarget, aggressive, raiding, false);
    }

    public static SocialAccess illagerAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                             boolean raiding, boolean calmlySurrendered) {
        return hostileAccess(alive, noAi, hasTarget, aggressive, raiding, calmlySurrendered, ILLAGER_HOSTILE);
    }

    private static SocialAccess hostileAccess(boolean alive, boolean noAi, boolean hasTarget, boolean aggressive,
                                              boolean raiding, boolean calmlySurrendered, String hostileKey) {
        if (!alive) {
            return SocialAccess.refused(ACTOR_UNAVAILABLE);
        }
        if ((!noAi && !calmlySurrendered) || hasTarget || aggressive || raiding) {
            return SocialAccess.refused(hostileKey);
        }
        return SocialAccess.ALLOWED;
    }

    /**
     * What a Pillager's person does with one MCA command. A Pillager that may not talk refuses everything;
     * one that may (its AI off) takes talk and gifts, but no order, job, home, ride or commitment: its native
     * role has no body MCA could move, and no reform is offered.
     */
    public static McaAction pillagerAction(SocialAccess access, String command, boolean commitmentGift) {
        return hostileAction(access, command, commitmentGift, PILLAGER_UNSUPPORTED);
    }

    /** What a Witch's person does with one MCA command; same rule as Pillagers. */
    public static McaAction witchAction(SocialAccess access, String command, boolean commitmentGift) {
        return hostileAction(access, command, commitmentGift, WITCH_UNSUPPORTED);
    }

    /** What an Illager's person does with one MCA command; same rule as Pillagers. */
    public static McaAction illagerAction(SocialAccess access, String command, boolean commitmentGift) {
        return hostileAction(access, command, commitmentGift, ILLAGER_UNSUPPORTED);
    }

    private static McaAction hostileAction(SocialAccess access, String command, boolean commitmentGift,
                                           String unsupportedKey) {
        if (!access.allowed()) {
            return McaAction.refuse(access.reasonKey());
        }
        String verb = verb(command);
        if (verb.equals("gift") && commitmentGift) {
            return McaAction.refuse(unsupportedKey);
        }
        if (SOCIAL.contains(verb)) {
            return McaAction.PASS;
        }
        if (known(verb)) {
            return McaAction.refuse(unsupportedKey);
        }
        // Another mod's command: its own rules apply to a person who may talk at all.
        return McaAction.PASS;
    }

    // --------------------------------------------------------------------------- wandering traders

    /**
     * Whether a player may talk to a trader's person: it must be alive, not fleeing danger, and not in the
     * middle of trading -- the merchant's own business comes first, and two sessions never share it.
     */
    public static SocialAccess traderAccess(boolean alive, boolean inDanger, boolean trading) {
        if (!alive) {
            return SocialAccess.refused(ACTOR_UNAVAILABLE);
        }
        if (inDanger) {
            return SocialAccess.refused(TRADER_DANGER);
        }
        if (trading) {
            return SocialAccess.refused(TRADER_TRADING);
        }
        return SocialAccess.ALLOWED;
    }

    /**
     * What a visiting trader's person does with one MCA command. Talk and ordinary gifts are MCA's; MCA's
     * own Trade opens the trader's real merchant screen; asking it to stay is the settlement transition;
     * anything only a resident can do -- orders, chores, home, work, riding, family commitments, a ring --
     * is refused with the way to settle offered; a hire or an administrative change is refused outright.
     */
    public static McaAction traderAction(SocialAccess access, String command, boolean commitmentGift,
                                         boolean settlementAllowed) {
        if (!access.allowed()) {
            return McaAction.refuse(access.reasonKey());
        }
        String verb = verb(command);
        if (verb.equals("trade")) {
            return McaAction.of(McaAction.Kind.NATIVE_TRADE);
        }
        if (verb.equals("stay_in_village")) {
            return settlementAllowed ? McaAction.of(McaAction.Kind.SETTLE) : McaAction.refuse(SETTLEMENT_OFF);
        }
        if (verb.equals("gift")) {
            return commitmentGift ? McaAction.residentOnly(VISITOR_COMMITMENT) : McaAction.PASS;
        }
        if (SOCIAL.contains(verb)) {
            return McaAction.PASS;
        }
        if (MOVEMENT.contains(verb) || CHORES.contains(verb) || RESIDENT_ONLY.contains(verb)) {
            return McaAction.residentOnly(VISITOR_RESIDENT_ONLY);
        }
        if (HIRE.contains(verb)) {
            return McaAction.refuse(VISITOR_NOT_FOR_HIRE);
        }
        if (UNSUPPORTED.contains(verb)) {
            return McaAction.refuse(VISITOR_UNSUPPORTED);
        }
        return McaAction.PASS;
    }

    /**
     * Which of MCA's own dialogue answers a visiting trader's person is offered beyond those MCA's constraints
     * admit: MCA's "stay", on MCA's main menu, while asking would be honoured -- the visitor may be settled by
     * this player, or would be refused only for want of room, which MCA's own answer reports in its own words.
     * Nothing else: MCA's mercenary hire, which shares the adventurer constraint, is not for a merchant.
     */
    public static Set<String> traderAnswers(String question, boolean mayAskToStay) {
        return mayAskToStay && MAIN_QUESTION.equals(question) ? Set.of(STAY_ANSWER) : Set.of();
    }

    // --------------------------------------------------------------------------- iron's wizards

    /**
     * Whether a player may talk socially to a neutral merchant wizard (Iron's Spells 'n Spellbooks):
     * it must be alive, neither provoked nor fighting, and not currently serving another customer.
     */
    public static SocialAccess wizardAccess(boolean alive, boolean hostileOrAngry, boolean trading) {
        if (!alive) {
            return SocialAccess.refused(ACTOR_UNAVAILABLE);
        }
        if (hostileOrAngry) {
            return SocialAccess.refused(WIZARD_HOSTILE);
        }
        if (trading) {
            return SocialAccess.refused(WIZARD_TRADING);
        }
        return SocialAccess.ALLOWED;
    }

    /**
     * What a neutral merchant wizard's person does with an MCA command: same visitor/merchant rules as a
     * Wandering Trader, without settlement (wizards keep their native towers/churches).
     */
    public static McaAction wizardAction(SocialAccess access, String command, boolean commitmentGift) {
        return traderAction(access, command, commitmentGift, false);
    }

    // ------------------------------------------------------------------------------------ removal

    /**
     * Why a Pillager left the world as discarded: Peaceful removes it before anything else is asked; the
     * despawn check that runs just before a mob ticks marks an ordinary despawn; anything else -- a command,
     * another mod -- is unexplained, and never called natural.
     */
    public static DepartureCause pillagerDeparture(boolean peaceful, boolean despawnCheckThisTick) {
        if (peaceful) {
            return DepartureCause.PEACEFUL;
        }
        return despawnCheckThisTick ? DepartureCause.DESPAWN : DepartureCause.UNEXPLAINED;
    }

    /** Why a Witch left the world as discarded; same hostile-mob despawn rule as Pillagers. */
    public static DepartureCause witchDeparture(boolean peaceful, boolean despawnCheckThisTick) {
        return pillagerDeparture(peaceful, despawnCheckThisTick);
    }

    /** Why an Illager left the world as discarded; same hostile-mob despawn rule as Pillagers. */
    public static DepartureCause illagerDeparture(boolean peaceful, boolean despawnCheckThisTick) {
        return pillagerDeparture(peaceful, despawnCheckThisTick);
    }

    /**
     * Why a Wandering Trader left the world as discarded: its own timer ran to zero after it had one (a
     * trader from a spawn egg has none and never leaves by itself), or something unexplained.
     */
    public static DepartureCause traderDeparture(int despawnDelay, boolean hadTimer) {
        return hadTimer && despawnDelay <= 0 ? DepartureCause.DEPARTURE : DepartureCause.UNEXPLAINED;
    }

    // ------------------------------------------------------------------------------------- shared

    /** The command's action word, lower case, without MCA's {@code .argument}. */
    static String verb(String command) {
        if (command == null) {
            return "";
        }
        String trimmed = command.trim().toLowerCase(Locale.ROOT);
        int dot = trimmed.indexOf('.');
        return dot < 0 ? trimmed : trimmed.substring(0, dot);
    }

    /** Whether this entity namespace is Special Mobs (themed Witch variants). */
    public static boolean isSpecialMobsNamespace(String namespace) {
        return "specialmobs".equals(namespace);
    }

    /** Whether {@code namespace:path} is [Let's Do] Vinery's Wandering Winemaker. */
    public static boolean isVineryWinemaker(String namespace, String path) {
        return "vinery".equals(namespace) && "wandering_winemaker".equals(path);
    }

    /** Whether {@code namespace:path} is [Let's Do] Vinery's caravan Trader Mule. */
    public static boolean isVineryMule(String namespace, String path) {
        return "vinery".equals(namespace) && "mule".equals(path);
    }

    /** Humanoid illagers have biped proportions; oversized beasts/creatures/constructs do not. */
    public static boolean isHumanoidDimensions(float width, float height) {
        return width > 0.0F && width <= 1.2F && height >= 1.5F && height <= 2.6F;
    }

    static final Set<String> KNOWN_ILLAGER_INVASION = Set.of(
            "provoker", "basher", "marauder", "alchemist", "firecaller",
            "archivist", "inquisitor", "necromancer", "sorcerer", "invoker");
    static final Set<String> KNOWN_SAVAGE_AND_RAVAGE = Set.of(
            "griefer", "executioner", "iceologer", "trickster");
    static final Set<String> KNOWN_IT_TAKES_A_PILLAGE = Set.of(
            "archer", "skirmisher", "legioner");
    static final Set<String> KNOWN_FRIENDS_AND_FOES = Set.of(
            "iceologer", "illusioner");
    static final Set<String> KNOWN_ENCHANT_WITH_MOB = Set.of("enchanter");
    static final Set<String> KNOWN_ILLAGE_AND_SPILLAGE = Set.of(
            "igniter", "engineer", "preserver", "twittollager", "freakager", "magispeller", "spiritcaller");
    static final Set<String> KNOWN_ILLAGER_REVOLUTION = Set.of(
            "blade_knight", "soul_sage", "scavenger");
    static final Set<String> KNOWN_DUNGEONS_MOBS = Set.of(
            "geomancer", "iceologer", "mountaineer", "royal_guard", "windcaller", "mage");
    static final Set<String> KNOWN_ILLAGER_ADDITIONS = Set.of("spearman");
    static final Set<String> KNOWN_IRONS_SPELLBOOKS_HOSTILES = Set.of(
            "archevoker", "magehunter_vindicator", "cultist");
    static final Set<String> KNOWN_IRONS_SPELLBOOKS_MERCHANTS = Set.of(
            "priest", "apothecarist", "pyromancer", "cryomancer");
    static final Set<String> KNOWN_IRONS_SPELLBOOKS_EXCLUDED = Set.of(
            "necromancer", "dead_king", "dead_king_corpse", "dead_king_soul",
            "catacombs_zombie", "citadel_keeper", "fire_boss",
            "cursed_armor_stand", "frozen_humanoid", "ice_spider",
            "debug_wizard", "scapegoat", "spectral_steed",
            "summoned_vex", "summoned_zombie", "summoned_skeleton",
            "summoned_polar_bear", "summoned_sword", "summoned_claymore",
            "summoned_rapier", "wisp", "root", "shield", "wall_of_fire", "portal");
    static final Set<String> KNOWN_IRONS_ARTIFICE_ILLAGERS = Set.of(
            "illificer", "gunslinger");
    static final Set<String> KNOWN_IRONS_ARTIFICE_EXCLUDED = Set.of(
            "bullet", "chain", "soul");
    static final Set<String> KNOWN_GOETY_ILLAGERS = Set.of(
            "crusher", "storm_caster", "cryologer", "preacher",
            "piker", "sorcerer", "envioker", "inquillager", "conquillager");
    static final Set<String> KNOWN_GOETY_EXCLUDED = Set.of(
            "minister", "vizier", "vizier_clone", "tormentor", "apostle",
            "crone", "heresiarch", "warlock", "heretic", "maverick", "reprobate",
            "ripper", "trampler", "armored_ravager", "ravaged", "ravager",
            "zombie_ravager", "zombie_vindicator", "skeleton_pillager",
            "neollager", "prisoner", "hostile_redstone_golem",
            "hostile_redstone_monstrosity", "raid_boss_summon",
            "ender_keeper", "endersent", "wight", "skull_lord",
            "bone_lord", "brood_mother", "wither_necromancer", "hurricane");

    static final Set<String> DEDICATED_ILLAGER_NAMESPACES = Set.of(
            "illagerinvasion", "savage_and_ravage", "takesapillage",
            "friendsandfoes", "enchantwithmob", "illageandspillage",
            "irons_spellbooks", "irons_artifice", "goety",
            "hunters_return", "magic_realms", "valarian_conquest",
            "visitingvillagers", "bountiful_npc");

    /** Whether {@code namespace:path} is a neutral merchant wizard from Iron's Spells 'n Spellbooks. */
    public static boolean isIronsMerchantWizard(String namespace, String path) {
        return "irons_spellbooks".equals(namespace) && path != null && KNOWN_IRONS_SPELLBOOKS_MERCHANTS.contains(path);
    }

    /** Whether {@code namespace:path} is an excluded Goety boss, flying summon, beast, construct or servant. */
    public static boolean isExcludedGoetyEntity(String namespace, String path) {
        if (!"goety".equals(namespace) || path == null) {
            return false;
        }
        return KNOWN_GOETY_EXCLUDED.contains(path)
                || path.endsWith("_servant")
                || path.startsWith("bound_");
    }

    /** Whether {@code namespace:path} is an excluded or merchant Iron's entity that must never enter hostile Illager matching. */
    public static boolean isExcludedIronsEntity(String namespace, String path) {
        if (namespace == null || path == null) {
            return false;
        }
        if ("irons_spellbooks".equals(namespace)) {
            return KNOWN_IRONS_SPELLBOOKS_MERCHANTS.contains(path) || KNOWN_IRONS_SPELLBOOKS_EXCLUDED.contains(path);
        }
        if ("irons_artifice".equals(namespace)) {
            return KNOWN_IRONS_ARTIFICE_EXCLUDED.contains(path);
        }
        return false;
    }

    /** Whether {@code namespace:path} is a curated humanoid Illager from a known Illager mod. */
    public static boolean isKnownModdedIllager(String namespace, String path) {
        if (namespace == null || path == null) {
            return false;
        }
        return switch (namespace) {
            case "illagerinvasion" -> KNOWN_ILLAGER_INVASION.contains(path);
            case "savage_and_ravage" -> KNOWN_SAVAGE_AND_RAVAGE.contains(path);
            case "takesapillage" -> KNOWN_IT_TAKES_A_PILLAGE.contains(path);
            case "friendsandfoes" -> KNOWN_FRIENDS_AND_FOES.contains(path);
            case "enchantwithmob" -> KNOWN_ENCHANT_WITH_MOB.contains(path);
            case "illageandspillage" -> KNOWN_ILLAGE_AND_SPILLAGE.contains(path);
            case "illagerrevolutionmod" -> KNOWN_ILLAGER_REVOLUTION.contains(path);
            case "dungeons_mobs" -> KNOWN_DUNGEONS_MOBS.contains(path);
            case "illager_additions" -> KNOWN_ILLAGER_ADDITIONS.contains(path);
            case "irons_spellbooks" -> KNOWN_IRONS_SPELLBOOKS_HOSTILES.contains(path);
            case "irons_artifice" -> KNOWN_IRONS_ARTIFICE_ILLAGERS.contains(path);
            case "goety" -> KNOWN_GOETY_ILLAGERS.contains(path);
            default -> false;
        };
    }

    /** Structural claim rule for a dedicated Illager mod adapter. */
    public static boolean matchesModdedIllagerGroup(String targetNamespace, String entityNamespace, String path,
                                                  Set<String> knownPaths, boolean inIllagerTag,
                                                  boolean inExcludedTag, boolean isAbstractIllager,
                                                  boolean humanoidDimensions, boolean allowAutoDetect) {
        if (targetNamespace == null || !targetNamespace.equals(entityNamespace) || path == null
                || inExcludedTag || isExcludedIronsEntity(entityNamespace, path)
                || isExcludedGoetyEntity(entityNamespace, path)) {
            return false;
        }
        if (knownPaths.contains(path) || inIllagerTag) {
            return true;
        }
        return allowAutoDetect && isAbstractIllager && humanoidDimensions;
    }

    /** Structural claim rule for the catch-all modded Illagers adapter. */
    public static boolean matchesOtherIllager(String entityNamespace, String path,
                                             boolean inIllagerTag, boolean inExcludedTag,
                                             boolean isAbstractIllager, boolean humanoidDimensions) {
        if (entityNamespace == null || path == null || inExcludedTag
                || isExcludedIronsEntity(entityNamespace, path)
                || isExcludedGoetyEntity(entityNamespace, path)
                || "minecraft".equals(entityNamespace) || DEDICATED_ILLAGER_NAMESPACES.contains(entityNamespace)) {
            return false;
        }
        if (inIllagerTag || isKnownModdedIllager(entityNamespace, path)) {
            return true;
        }
        return isAbstractIllager && humanoidDimensions;
    }

    /** Whether MCA itself names this command, as opposed to another mod. */
    static boolean known(String verb) {
        return SOCIAL.contains(verb) || MOVEMENT.contains(verb) || CHORES.contains(verb)
                || RESIDENT_ONLY.contains(verb) || HIRE.contains(verb) || UNSUPPORTED.contains(verb)
                || verb.equals("trade") || verb.equals("stay_in_village");
    }
}
