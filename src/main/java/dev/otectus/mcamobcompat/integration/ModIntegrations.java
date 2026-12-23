package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.alexsmobs.AlexsMobsModule;
import dev.otectus.mcamobcompat.integration.ambush.AmbushModule;
import dev.otectus.mcamobcompat.integration.bountiful.BountifulVillagerModule;
import dev.otectus.mcamobcompat.integration.dragnlivestock.DragnLivestockModule;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyModule;
import dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsModule;
import dev.otectus.mcamobcompat.integration.geneticanimals.GeneticAnimalsModule;
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyModule;
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitsModule;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersModule;
import dev.otectus.mcamobcompat.integration.huntersreturn.HuntersReturnModule;
import dev.otectus.mcamobcompat.integration.icysbetterhorses.IcysBetterHorsesModule;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldsModule;
import dev.otectus.mcamobcompat.integration.magicrealms.MagicRealmsModule;
import dev.otectus.mcamobcompat.integration.millager.MillagerModule;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsModule;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitsModule;
import dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersModule;
import dev.otectus.mcamobcompat.integration.swem.SwemModule;
import dev.otectus.mcamobcompat.integration.tensura.TensuraModule;
import dev.otectus.mcamobcompat.integration.valarian.ValarianConquestModule;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaCharactersModule;
import dev.otectus.mcamobcompat.integration.vinery.VineryModule;
import dev.otectus.mcamobcompat.integration.visitingvillagers.VisitingVillagersModule;
import dev.otectus.mcamobcompat.integration.workers.WorkersModule;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Detects which optional mods are installed and reports it, once, at startup.
 *
 * <p>Must be initialised from {@code FMLCommonSetupEvent.enqueueWork}: only there has every mod
 * finished loading, so only there is {@code ModList} authoritative.
 */
public final class ModIntegrations {

    private static final GuardVillagersModule GUARD_VILLAGERS = new GuardVillagersModule();
    private static final SwemModule SWEM = new SwemModule();
    private static final GeneticAnimalsModule GENETIC_ANIMALS = new GeneticAnimalsModule();
    private static final DragnLivestockModule DRAGN_LIVESTOCK = new DragnLivestockModule();
    private static final IcysBetterHorsesModule ICYS_BETTER_HORSES = new IcysBetterHorsesModule();
    private static final AlexsMobsModule ALEXS_MOBS = new AlexsMobsModule();
    private static final RecruitsModule RECRUITS = new RecruitsModule();
    private static final WorkersModule WORKERS = new WorkersModule();
    private static final SeaDwellersModule SEA_DWELLERS = new SeaDwellersModule();
    private static final VineryModule VINERY = new VineryModule();
    private static final RibbitsModule RIBBITS = new RibbitsModule();
    private static final GuardRibbitsModule GUARD_RIBBITS = new GuardRibbitsModule();
    private static final KoboldsModule KOBOLDS = new KoboldsModule();
    private static final DwarfsTyrannyModule DWARFS_TYRANNY = new DwarfsTyrannyModule();
    private static final GoblinsTyrannyModule GOBLINS_TYRANNY = new GoblinsTyrannyModule();
    private static final MagicRealmsModule MAGIC_REALMS = new MagicRealmsModule();
    private static final HuntersReturnModule HUNTERS_RETURN = new HuntersReturnModule();
    private static final ValarianConquestModule VALARIAN_CONQUEST = new ValarianConquestModule();
    private static final VisitingVillagersModule VISITING_VILLAGERS = new VisitingVillagersModule();
    private static final BountifulVillagerModule BOUNTIFUL_VILLAGER = new BountifulVillagerModule();
    private static final FantasyKnightsModule FANTASY_KNIGHTS = new FantasyKnightsModule();
    private static final MillagerModule MILLAGER = new MillagerModule();
    private static final VanillaCharactersModule VANILLA = new VanillaCharactersModule();
    private static final dev.otectus.mcamobcompat.integration.carryon.CarryOnModule CARRY_ON =
            new dev.otectus.mcamobcompat.integration.carryon.CarryOnModule();
    private static final dev.otectus.mcamobcompat.integration.mobplayeranimator.MobPlayerAnimatorModule MOB_PLAYER_ANIMATOR =
            new dev.otectus.mcamobcompat.integration.mobplayeranimator.MobPlayerAnimatorModule();
    private static final dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatModule BETTER_MOB_COMBAT =
            new dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatModule();
    private static final dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule BETTER_MOB_COMBAT_REIMAGINED =
            new dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule();
    private static final dev.otectus.mcamobcompat.integration.townstead.TownsteadModule TOWNSTEAD =
            new dev.otectus.mcamobcompat.integration.townstead.TownsteadModule();
    private static final AmbushModule AMBUSH = new AmbushModule();
    private static final TensuraModule TENSURA = new TensuraModule();

    private static final List<IntegrationModule> MODULES = List.of(GUARD_VILLAGERS, SWEM, GENETIC_ANIMALS,
            DRAGN_LIVESTOCK, ICYS_BETTER_HORSES, ALEXS_MOBS, RECRUITS, WORKERS, SEA_DWELLERS, VINERY,
            RIBBITS, GUARD_RIBBITS, KOBOLDS, DWARFS_TYRANNY, GOBLINS_TYRANNY, MAGIC_REALMS, HUNTERS_RETURN,
            VALARIAN_CONQUEST, VISITING_VILLAGERS, BOUNTIFUL_VILLAGER, FANTASY_KNIGHTS, MILLAGER, VANILLA, CARRY_ON,
            MOB_PLAYER_ANIMATOR, BETTER_MOB_COMBAT, BETTER_MOB_COMBAT_REIMAGINED, TOWNSTEAD, AMBUSH, TENSURA);

    private static final Map<String, IntegrationModule> BY_NAMESPACE = new HashMap<>();

    static {
        for (IntegrationModule module : MODULES) {
            // A built-in module speaks for Minecraft's own namespace, which must never be suppressed as a
            // whole: switching off one vanilla integration is that adapter's own option, nothing more.
            if (!module.isBuiltIn()) {
                BY_NAMESPACE.put(module.namespace(), module);
            }
        }
    }

    private ModIntegrations() {
    }

    /** Detects every optional mod and logs one line each. Call once, during common setup. */
    public static void init() {
        for (IntegrationModule module : MODULES) {
            module.detect();
            if (module.isBuiltIn()) {
                McaMobCompat.LOGGER.info("{} is built in; each of its integrations has its own server option.",
                        module.displayName());
            } else if (!module.isPresent()) {
                McaMobCompat.LOGGER.info("{} not installed; integration skipped.", module.displayName());
            } else if (!module.isEnabled()) {
                McaMobCompat.LOGGER.info("Detected {} {}, but the integration is disabled in the config.",
                        module.displayName(), module.installedVersion().orElse("(unknown version)"));
            } else {
                McaMobCompat.LOGGER.info("Detected {} {}; integration enabled.",
                        module.displayName(), module.installedVersion().orElse("(unknown version)"));
                java.util.Set<String> audited = PlatformArtifacts.auditedVersions(module.modId());
                if (!audited.isEmpty()
                        && !PlatformArtifacts.auditedVersion(module.modId(), module.installedVersion().orElse(null))) {
                    McaMobCompat.LOGGER.warn("{} {} is not an audited build (audited: {}); it is reached by member "
                                    + "name and its bridge switches itself off if those differ.",
                            module.displayName(), module.installedVersion().orElse("(unknown version)"),
                            String.join(", ", new java.util.TreeSet<>(audited)));
                }
            }
        }
    }

    /**
     * Activates every module that was switched on since start-up and has not run its activation yet.
     * Must run on the server thread (or during setup); a config reload schedules it there. Returns how
     * many modules activated now.
     */
    public static int activatePending() {
        int activated = 0;
        for (IntegrationModule module : MODULES) {
            if (module.needsActivation()) {
                boolean ok = module.activate();
                activated++;
                McaMobCompat.LOGGER.info("{} integration switched on while running: {}", module.displayName(),
                        ok ? "activated" : "failed to activate (" + module.activationProblem().orElse("?") + ")");
            }
        }
        return activated;
    }

    /**
     * Whether this entity type belongs to a mod whose integration is switched off, in which case it
     * gets no roles at all.
     *
     * <p>"The module is off" has to mean the mod becomes invisible to this addon, not "off except
     * that classification still happens" -- otherwise turning a module off to stop two mods fighting
     * would not actually stop it. The result is cached with the rest of the classification and
     * dropped on config reload, so it cannot go stale.
     */
    public static boolean isSuppressed(EntityType<?> type) {
        if (BY_NAMESPACE.isEmpty()) {
            return false;
        }
        ResourceLocation id;
        try {
            id = EntityType.getKey(type);
        } catch (Throwable t) {
            return false;
        }
        if (id == null) {
            return false;
        }
        IntegrationModule module = BY_NAMESPACE.get(id.getNamespace());
        // An unknown namespace is never suppressed: third-party mobs are classified by whatever tags
        // name them, which is the entire point of a data-driven classifier.
        return module != null && !module.isActive();
    }

    /** Every module, installed or not, in a stable order. */
    public static List<IntegrationModule> modules() {
        return MODULES;
    }

    public static dev.otectus.mcamobcompat.integration.carryon.CarryOnModule carryOn() {
        return CARRY_ON;
    }

    public static dev.otectus.mcamobcompat.integration.mobplayeranimator.MobPlayerAnimatorModule mobPlayerAnimator() {
        return MOB_PLAYER_ANIMATOR;
    }

    public static dev.otectus.mcamobcompat.integration.bettermobcombat.BetterMobCombatModule betterMobCombat() {
        return BETTER_MOB_COMBAT;
    }

    public static dev.otectus.mcamobcompat.integration.bettermobcombatreimagined.BetterMobCombatReimaginedModule betterMobCombatReimagined() {
        return BETTER_MOB_COMBAT_REIMAGINED;
    }

    public static dev.otectus.mcamobcompat.integration.townstead.TownsteadModule townstead() {
        return TOWNSTEAD;
    }

    public static GuardVillagersModule guardVillagers() {
        return GUARD_VILLAGERS;
    }

    public static SwemModule swem() {
        return SWEM;
    }

    public static GeneticAnimalsModule geneticAnimals() {
        return GENETIC_ANIMALS;
    }

    public static DragnLivestockModule dragnLivestock() {
        return DRAGN_LIVESTOCK;
    }

    public static IcysBetterHorsesModule icysBetterHorses() {
        return ICYS_BETTER_HORSES;
    }

    public static AlexsMobsModule alexsMobs() {
        return ALEXS_MOBS;
    }

    public static RecruitsModule recruits() {
        return RECRUITS;
    }

    public static WorkersModule workers() {
        return WORKERS;
    }

    public static SeaDwellersModule seaDwellers() {
        return SEA_DWELLERS;
    }

    public static VineryModule vinery() {
        return VINERY;
    }

    public static RibbitsModule ribbits() {
        return RIBBITS;
    }

    public static GuardRibbitsModule guardRibbits() {
        return GUARD_RIBBITS;
    }

    public static KoboldsModule kobolds() {
        return KOBOLDS;
    }

    public static DwarfsTyrannyModule dwarfsTyranny() {
        return DWARFS_TYRANNY;
    }

    public static GoblinsTyrannyModule goblinsTyranny() {
        return GOBLINS_TYRANNY;
    }

    public static MagicRealmsModule magicRealms() {
        return MAGIC_REALMS;
    }

    public static HuntersReturnModule huntersReturn() {
        return HUNTERS_RETURN;
    }

    public static ValarianConquestModule valarianConquest() {
        return VALARIAN_CONQUEST;
    }

    public static VisitingVillagersModule visitingVillagers() {
        return VISITING_VILLAGERS;
    }

    public static BountifulVillagerModule bountifulVillager() {
        return BOUNTIFUL_VILLAGER;
    }

    public static FantasyKnightsModule fantasyKnights() {
        return FANTASY_KNIGHTS;
    }

    public static MillagerModule millager() {
        return MILLAGER;
    }

    public static AmbushModule ambush() {
        return AMBUSH;
    }

    public static TensuraModule tensura() {
        return TENSURA;
    }

    /** Pillagers and Wandering Traders as MCA characters: built in, needing no optional mod. */
    public static VanillaCharactersModule vanilla() {
        return VANILLA;
    }
}
