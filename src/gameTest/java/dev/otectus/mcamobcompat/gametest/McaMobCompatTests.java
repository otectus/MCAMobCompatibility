package dev.otectus.mcamobcompat.gametest;

import net.minecraftforge.fml.common.Mod;

/**
 * The development-only GameTest mod. Its tests are found by Forge through their
 * {@code @GameTestHolder} annotations; this class exists because every mod id needs one.
 */
@Mod(McaMobCompatTests.MOD_ID)
public final class McaMobCompatTests {

    public static final String MOD_ID = "mcamobcompat_tests";

    /** The core suite's namespace, which is also the template namespace every suite uses. */
    public static final String CORE = "mcamobcompat";

    /**
     * Vanilla Pillagers and Wandering Traders. Needs MCA alone: enabled in every run, and the only suite
     * {@code -PmcaOnly} runs, without Guard Villagers on the classpath.
     */
    public static final String VANILLA = "mcamobcompat_vanilla";

    /** Suites that need an optional mod, enabled by the matching -Pwith* flag. */
    public static final String SWEM = "mcamobcompat_swem";
    public static final String ICY = "mcamobcompat_icy";
    public static final String ALEX = "mcamobcompat_alex";
    public static final String GOLEMS = "mcamobcompat_golems";
    public static final String CRIME = "mcamobcompat_crime";
    public static final String RECRUITS = "mcamobcompat_recruits";
    public static final String WORKERS = "mcamobcompat_workers";
    public static final String SEA_DWELLERS = "mcamobcompat_seadwellers";
    public static final String VINERY = "mcamobcompat_vinery";
    public static final String VINERY_RESTART = "mcamobcompat_vinery_restart";
    public static final String IRONS = "mcamobcompat_irons";
    public static final String IRONS_RESTART = "mcamobcompat_irons_restart";
    public static final String GOETY = "mcamobcompat_goety";
    public static final String GOETY_RESTART = "mcamobcompat_goety_restart";
    public static final String RIBBITS = "mcamobcompat_ribbits";
    public static final String GUARD_RIBBITS = "mcamobcompat_guardribbits";
    public static final String KOBOLDS = "mcamobcompat_kobolds";
    public static final String DWARFS_TYRANNY = "mcamobcompat_dwarfs";
    public static final String GOBLINS_TYRANNY = "mcamobcompat_goblins";
    /** MCA: Crime's law on a recruit's person: enabled with -PwithCrime and -PwithRecruits (or -PwithWorkers). */
    public static final String CRIME_RECRUITS = "mcamobcompat_crime_recruits";
    /** NeoForge Magic Realms integration tests: enabled with -PwithMagicRealms. */
    public static final String MAGIC_REALMS = "mcamobcompat_magicrealms";
    /** Hunter's Return integration tests: enabled with -PwithHuntersReturn. */
    public static final String HUNTERS_RETURN = "mcamobcompat_huntersreturn";
    /** Valarian Conquest integration tests: enabled with -PwithValarianConquest. */
    public static final String VALARIAN = "mcamobcompat_valarian";
    /** Visiting Villagers integration tests: enabled with -PwithVisitingVillagers. */
    public static final String VISITING_VILLAGERS = "mcamobcompat_visitingvillagers";
    /** Bountiful Villager integration tests: enabled with -PwithBountiful. */
    public static final String BOUNTIFUL = "mcamobcompat_bountiful";
    /** Small Ships S1 dedicated-server join regression tests: enabled with -PwithSmallShips. */
    public static final String SMALL_SHIPS = "mcamobcompat_smallships";
    /** Fantasy Knights & Factions F1 integration tests: enabled with -PwithFantasyKnights. */
    public static final String FANTASY_KNIGHTS = "mcamobcompat_fantasyknights";
    /** Millager M1 integration tests: enabled with -PwithMillager. */
    public static final String MILLAGER = "mcamobcompat_millager";
    /** Create Aeronautics: AMBUSH integration tests (NeoForge 1.21.1): enabled with -PwithAmbush. */
    public static final String AMBUSH = "mcamobcompat_ambush";
    /** Tensura: Reincarnated integration tests (NeoForge 1.21.1): enabled with -PwithTensura. */
    public static final String TENSURA = "mcamobcompat_tensura";

    /** The one template: a 16x8x16 air box; each test lays its own floor. */
    public static final String EMPTY = "empty";

    public McaMobCompatTests() {
    }
}
