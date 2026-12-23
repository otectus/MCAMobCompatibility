package dev.otectus.mcamobcompat.util;

/**
 * Mod ids of every mod this addon knows about.
 *
 * <p>These are used only with {@code ModList.get().isLoaded(...)} and to compare an entity id's
 * namespace. No class in this jar references a type from any of these mods, so nothing here can
 * cause a {@code NoClassDefFoundError} -- see {@code NoOptionalModStaticLinkTest}.
 */
public final class ModIds {

    /** MCA Reborn. The one mandatory dependency. */
    public static final String MCA = "mca";

    /** Guard Villagers, by TallestEgg. Entity: {@code guardvillagers:guard}. */
    public static final String GUARD_VILLAGERS = "guardvillagers";

    /** SWEM, the Star Worm Equestrian Mod. Entity: {@code swem:swem_horse}. */
    public static final String SWEM = "swem";

    /**
     * Genetic Animals, by mokiyoki.
     *
     * <p>The mod id really is {@code eanimod}, not {@code geneticanimals}: the jar declares
     * {@code modId="eanimod"} and its package root is {@code mokiyoki.enhancedanimals} (the mod was
     * originally called Enhanced Animals). Its entities are {@code eanimod:enhanced_cow},
     * {@code eanimod:enhanced_pig}, and so on. Guessing {@code geneticanimals} produces tag entries
     * that silently never match, which is the worst kind of wrong.
     */
    public static final String GENETIC_ANIMALS = "eanimod";

    /** DragN's Livestock Overhaul. Entities: {@code dragnlivestock:o_cow}, {@code o_horse}, ... */
    public static final String DRAGN_LIVESTOCK = "dragnlivestock";

    /**
     * Icy's Better Horses. It mixes into vanilla {@code AbstractHorse}, so its ownership and command
     * state are reached on vanilla horses. Release 1.1.6 registers no entity of its own; release 2.0
     * (NeoForge 1.21.1) adds fifteen breeds and a cart under {@link #ICYS_BETTER_HORSES_ENTITIES}.
     */
    public static final String ICYS_BETTER_HORSES = "icys_better_horses";

    /**
     * The namespace Icy's Better Horses 2.0 registers its entities under -- with hyphens, unlike its
     * mod id: {@code icys-better-horses:arabian_horse}, {@code icys-better-horses:horse_cart}, ...
     */
    public static final String ICYS_BETTER_HORSES_ENTITIES = "icys-better-horses";

    /** Alex's Mobs. Entities: {@code alexsmobs:elephant}, {@code alexsmobs:raccoon}, ... */
    public static final String ALEXS_MOBS = "alexsmobs";

    /**
     * Villager Recruits, by talhanation. Entities: {@code recruits:recruit}, {@code recruits:bowman},
     * {@code recruits:captain}, ... Audited at release 1.15.2, for Forge 1.20.1 and (since 0.3.1) NeoForge
     * 1.21.1.
     */
    public static final String RECRUITS = "recruits";

    /**
     * Villager Workers, by talhanation, which requires Villager Recruits. Entities:
     * {@code workers:farmer}, {@code workers:courier}, ... Audited at releases 2.0.3 and 2.1.0 for Forge 1.20.1; it
     * publishes no NeoForge 1.21.1 build.
     */
    public static final String WORKERS = "workers";

    /** Carry On: picks up blocks and entities; a character's actor may be carried, its person following. */
    public static final String CARRY_ON = "carryon";

    /** Mob Player Animator, Better Mob Combat's animation library for mobs. */
    public static final String MOB_PLAYER_ANIMATOR = "mobplayeranimator";

    /** Better Mob Combat, by Thelnfamous1 (uses Mob Player Animator + Better Combat). */
    public static final String BETTER_MOB_COMBAT = "bettermobcombat";

    /** Better Mob Combat - Reimagined, by Bandit_Bytes (embeds Mob Player Animator + Better Combat hooks). */
    public static final String BETTER_MOB_COMBAT_REIMAGINED = "better_mob_combat_reimagined";

    /**
     * Special Mobs, by FatherToast. Replaces vanilla Witch spawns with themed {@code Witch}
     * subclasses registered under this namespace ({@code specialmobs:*_witch}).
     */
    public static final String SPECIAL_MOBS = "specialmobs";

    /** Illager Invasion, by Fuzs: adds new Illagers and overhauls raids. */
    public static final String ILLAGER_INVASION = "illagerinvasion";

    /** Savage & Ravage, by Team Abnormals. */
    public static final String SAVAGE_AND_RAVAGE = "savage_and_ravage";

    /** It Takes a Pillage (and Continuation), by izofar / Faboslav. */
    public static final String IT_TAKES_A_PILLAGE = "takesapillage";

    /** Friends & Foes, by Faboslav: adds Iceologer and Illusioner. */
    public static final String FRIENDS_AND_FOES = "friendsandfoes";

    /** Enchant with Mob, by baguchi: adds Enchanter. */
    public static final String ENCHANT_WITH_MOB = "enchantwithmob";

    /** Illage and Spillage (and Respillaged), by Yellowbross. */
    public static final String ILLAGE_AND_SPILLAGE = "illageandspillage";

    /** Illager Revolution. */
    public static final String ILLAGER_REVOLUTION = "illagerrevolutionmod";

    /** Dungeons Mobs. */
    public static final String DUNGEONS_MOBS = "dungeons_mobs";

    /** Illager Additions. */
    public static final String ILLAGER_ADDITIONS = "illager_additions";

    /**
     * Realm RPG: Sea Dwellers, by NoCube.
     *
     * <p>Forge 1.20.1 (2.9.9) registers eleven distinct Mermorph villager/wild trader entity types
     * plus the transient {@code seadwellers:random_mermorph} placeholder. NeoForge 1.21.1
     * (1.0.2 / 25.09.2026) consolidates those twelve trader/biome roles into variants 1..12 on
     * {@code seadwellers:mermorph}, alongside the quest-giving {@code seadwellers:ocean_dragon}.
     */
    public static final String SEA_DWELLERS = "seadwellers";

    /**
     * [Let's Do] Vinery.
     *
     * <p>Registers {@code vinery:wandering_winemaker} (a {@code WanderingTrader} subclass with wine
     * and grape trades) and {@code vinery:mule} (its caravan companion {@code AbstractChestedHorse}).
     * Audited at {@code 1.4.41} on Forge 1.20.1 and {@code 1.5.6} on NeoForge 1.21.1.
     */
    public static final String VINERY = "vinery";

    /**
     * Townstead, by AetherianArtificer. Adds Roots origins, alternate species rigs, attachments,
     * skin overlays, custom eyes, build proportions, life-stage scaling, senior hair, armor livery,
     * and state forms synced per villager runtime id.
     */
    public static final String TOWNSTEAD = "townstead";

    /**
     * Golems Kill Creepers. Never integrated with -- only reported on, so a pack can see that its
     * two gamerules are left exactly as the operator set them.
     */
    public static final String GOLEMS_KILL_CREEPERS = "golemskillcreepers";

    /** Iron's Spells 'n Spellbooks. Hostile casters and neutral/merchant wizards. */
    public static final String IRONS_SPELLBOOKS = "irons_spellbooks";

    /** Iron's Arms 'n Artifice. Illificer and Gunslinger raiders/illagers. */
    public static final String IRONS_ARTIFICE = "irons_artifice";

    /** Goety - The Dark Arts. Hostile Illagers, bosses, summons and player-owned servants. */
    public static final String GOETY = "goety";

    /** Ribbits, by YUNG Nick Young. Swamp villagers ({@code ribbits:ribbit}). */
    public static final String RIBBITS = "ribbits";

    /** Guard Ribbits, by Sunbathe Productions. Marsh guards ({@code guardribbits:guard_ribbit}). */
    public static final String GUARD_RIBBITS = "guardribbits";

    /** Kobolds!, by Salju. Cavern dwellers and barterers ({@code kobolds:kobold*}). */
    public static final String KOBOLDS = "kobolds";

    /** Dwarf's Tyranny, by Nyra. Living colony dwarves, shopkeepers, guards, and King. */
    public static final String DWARFS_TYRANNY = "dwarfs_tyranny";

    /** Goblin's Tyranny. Peaceful/neutral tavern and trader goblins alongside hostile camps. */
    public static final String GOBLINS_TYRANNY = "goblins_tyranny";

    /** MCA: Conversations companion dialogue mod. */
    public static final String MCA_CONVERSATIONS = "mcaconversations";

    /** Magic Realms (NeoForge 1.21.1). Tavernkeep, mercenaries, and Iron's Spells companions. */
    public static final String MAGIC_REALMS = "magic_realms";

    /** Hunter's Return, by baguchan. Hunter illager and boomerang. */
    public static final String HUNTERS_RETURN = "hunters_return";

    /** Valarian Conquest. Faction citizens, soldiers, and archers (package prefix {@code net.mcreator.valarian_conquest}). */
    public static final String VALARIAN_CONQUEST = "valarian_conquest";

    /** Visiting Villagers, by redstone3game ({@code visitingvillagers}, no underscore). */
    public static final String VISITING_VILLAGERS = "visitingvillagers";

    /** Bountiful Villager ({@code bountiful_npc}). Links guild receptionists to Bounty Boards. */
    public static final String BOUNTIFUL_NPC = "bountiful_npc";

    /** Bountiful bounty board mod. */
    public static final String BOUNTIFUL = "bountiful";

    /** P1nero's Dialog Lib (optional Forge 1.20.1 receptionist dialogue UI). */
    public static final String P1NERO_DL = "p1nero_dl";

    /**
     * Fantasy Knights &amp; Factions ({@code villagerpatrols}).
     * Audited at 1.0.3 on Forge 1.20.1 and 1.0.3b on NeoForge 1.21.1.
     */
    public static final String FANTASY_KNIGHTS = "villagerpatrols";

    /**
     * Millager: Village Defenders ({@code millager}).
     * Audited at 0.7.7 on both Forge 1.20.1 and NeoForge 1.21.1.
     */
    public static final String MILLAGER = "millager";

    /**
     * Create Aeronautics: AMBUSH ({@code ambush}).
     * Audited at 1.2.0 on NeoForge 1.21.1; no published Forge 1.20.1 build exists.
     */
    public static final String AMBUSH = "ambush";

    /**
     * Tensura: Reincarnated ({@code tensura}, by ManasMods).
     * Audited at 2.0.1.5 on NeoForge 1.21.1; Forge line targets 1.19.2 only.
     */
    public static final String TENSURA = "tensura";

    private ModIds() {
    }
}
