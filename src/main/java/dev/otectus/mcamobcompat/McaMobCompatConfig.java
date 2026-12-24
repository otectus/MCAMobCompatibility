package dev.otectus.mcamobcompat;

import net.minecraftforge.common.ForgeConfigSpec;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.EditorPermission;
import dev.otectus.mcamobcompat.character.GuardRecruitmentMode;
import dev.otectus.mcamobcompat.character.IllusionAppearanceMode;
import dev.otectus.mcamobcompat.character.NativeNameplateMode;
import dev.otectus.mcamobcompat.character.PortraitFramingMode;
import dev.otectus.mcamobcompat.character.RecruitsConversionPolicy;
import dev.otectus.mcamobcompat.character.SummonedZombieVillagerMode;
import dev.otectus.mcamobcompat.destiny.SettlementFailureAction;
import dev.otectus.mcamobcompat.destiny.SettlementStartMode;
import dev.otectus.mcamobcompat.destiny.ValarianStartCost;
import dev.otectus.mcamobcompat.destiny.ValarianStartMode;
import dev.otectus.mcamobcompat.integration.ambush.AmbushDutyAppearance;
import dev.otectus.mcamobcompat.integration.ambush.AmbushReleasedSettlement;
import dev.otectus.mcamobcompat.integration.ambush.AmbushSocialMode;
import dev.otectus.mcamobcompat.mount.NpcRidingPolicy;
import org.apache.commons.lang3.tuple.Pair;

import java.util.List;

/**
 * Configuration for MCA: Mob Compatibility.
 *
 * <p>Three specs. <b>COMMON</b> holds what has to be known before a world exists -- which integration
 * modules are live at all, and debug logging. <b>SERVER</b> holds gameplay, because all of it is
 * server-authoritative and it belongs to the world rather than to the installation: a server owner
 * decides whether guards defend MCA villagers, not each connecting client. <b>CLIENT</b> holds rendering
 * and voice preferences, which can only ever fall back to native behaviour: they change nothing about
 * identities, collision, permissions or who controls an NPC.
 *
 * <p>The option list is kept deliberately short. Classification itself is extended with datapack
 * tags, not with config lists, so there is no per-entity toggle here and there should never be one.
 */
public final class McaMobCompatConfig {

    public static final Common COMMON;
    public static final ForgeConfigSpec COMMON_SPEC;
    public static final Server SERVER;
    public static final ForgeConfigSpec SERVER_SPEC;
    public static final Client CLIENT;
    public static final ForgeConfigSpec CLIENT_SPEC;

    static {
        final Pair<Common, ForgeConfigSpec> common = new ForgeConfigSpec.Builder().configure(Common::new);
        COMMON = common.getLeft();
        COMMON_SPEC = common.getRight();

        final Pair<Server, ForgeConfigSpec> server = new ForgeConfigSpec.Builder().configure(Server::new);
        SERVER = server.getLeft();
        SERVER_SPEC = server.getRight();

        final Pair<Client, ForgeConfigSpec> client = new ForgeConfigSpec.Builder().configure(Client::new);
        CLIENT = client.getLeft();
        CLIENT_SPEC = client.getRight();
    }

    private McaMobCompatConfig() {
    }

    /** Startup-scoped settings: which modules exist, and how loudly. */
    public static final class Common {

        public final ForgeConfigSpec.BooleanValue debugLogging;
        public final ForgeConfigSpec.BooleanValue debugCompatibility;

        public final ForgeConfigSpec.BooleanValue guardVillagersModule;
        public final ForgeConfigSpec.BooleanValue swemModule;
        public final ForgeConfigSpec.BooleanValue geneticAnimalsModule;
        public final ForgeConfigSpec.BooleanValue dragnLivestockModule;
        public final ForgeConfigSpec.BooleanValue icysBetterHorsesModule;
        public final ForgeConfigSpec.BooleanValue alexsMobsModule;
        public final ForgeConfigSpec.BooleanValue recruitsModule;
        public final ForgeConfigSpec.BooleanValue workersModule;
        public final ForgeConfigSpec.BooleanValue seaDwellersModule;
        public final ForgeConfigSpec.BooleanValue vineryModule;
        public final ForgeConfigSpec.BooleanValue ribbitsModule;
        public final ForgeConfigSpec.BooleanValue guardRibbitsModule;
        public final ForgeConfigSpec.BooleanValue koboldsModule;
        public final ForgeConfigSpec.BooleanValue dwarfsTyrannyModule;
        public final ForgeConfigSpec.BooleanValue goblinsTyrannyModule;
        public final ForgeConfigSpec.BooleanValue magicRealmsModule;
        public final ForgeConfigSpec.BooleanValue huntersReturnModule;
        public final ForgeConfigSpec.BooleanValue valarianConquestModule;
        public final ForgeConfigSpec.BooleanValue visitingVillagersModule;
        public final ForgeConfigSpec.BooleanValue bountifulVillagerModule;
        public final ForgeConfigSpec.BooleanValue fantasyKnightsModule;
        public final ForgeConfigSpec.BooleanValue millagerModule;
        public final ForgeConfigSpec.BooleanValue carryOnModule;
        public final ForgeConfigSpec.BooleanValue townsteadModule;
        public final ForgeConfigSpec.BooleanValue betterMobCombatModule;
        public final ForgeConfigSpec.BooleanValue ambushModule;
        public final ForgeConfigSpec.BooleanValue tensuraModule;
        public final ForgeConfigSpec.BooleanValue settlementStartsModule;

        Common(ForgeConfigSpec.Builder builder) {
            builder.comment("General settings.").push("general");
            debugLogging = builder
                    .comment("Log every classification decision and integration detail.",
                            "Verbose by design -- for diagnosing why a mob is not being recognised.",
                            "The /mcamobcompat command gives the same information without the log spam.")
                    .define("debugLogging", false);
            debugCompatibility = builder
                    .comment("Log bounded reason codes for module selection, exclusions, fallback,",
                            "pairing, trait filtering, summon routing, and surrender owner resolution.")
                    .define("debugCompatibility", false);
            builder.pop();

            builder.comment("Per-mod integration modules.",
                            "Turning one off makes this mod completely blind to that mod's entities:",
                            "they stop being classified, so nothing here treats them as livestock,",
                            "mounts or guards. Use it when another mod already handles the same",
                            "integration and the two are fighting.",
                            "A module for a mod that is not installed is skipped regardless.",
                            "A switch changed while a world is running takes effect at once: a module switched",
                            "on is activated on the server thread, and one switched off stops creating, routing",
                            "and drawing new characters while existing pairs stay hidden and pinned. Nothing is",
                            "discarded or replaced either way.")
                    .push("modules");
            guardVillagersModule = builder
                    .comment("Guard Villagers. NOTE: turning this off also disables the block on the",
                            "villager-to-guard conversion, which permanently destroys an MCA",
                            "villager's family, marriage and genetics data. Leave it on.")
                    .define("guardVillagers", true);
            swemModule = builder.define("swem", true);
            geneticAnimalsModule = builder
                    .comment("Genetic Animals (mod id 'eanimod').")
                    .define("geneticAnimals", true);
            dragnLivestockModule = builder
                    .comment("DragN's Livestock Overhaul.")
                    .define("dragnLivestock", true);
            icysBetterHorsesModule = builder
                    .comment("Icy's Better Horses (mod id 'icys_better_horses'): its horse owners and",
                            "commands, for chore protection and for which horses a villager may ride.")
                    .define("icysBetterHorses", true);
            alexsMobsModule = builder
                    .comment("Alex's Mobs (mod id 'alexsmobs').")
                    .define("alexsMobs", true);
            recruitsModule = builder
                    .comment("Villager Recruits (mod id 'recruits'). NOTE: turning this off also turns off",
                            "the protection of MCA villagers from Recruits' own conversions, which discard",
                            "the villager. Leave it on.")
                    .define("recruits", true);
            workersModule = builder
                    .comment("Villager Workers (mod id 'workers'), which needs Villager Recruits.")
                    .define("workers", true);
            seaDwellersModule = builder
                    .comment("Realm RPG: Sea Dwellers (mod id 'seadwellers'). NOTE: turning this off also",
                            "disables protection against Heart of the Sea villager conversion, which destroys",
                            "an MCA villager's family tree, marriage and memories.")
                    .define("seaDwellers", true);
            vineryModule = builder
                    .comment("[Let's Do] Vinery (mod id 'vinery'): Wandering Winemaker visiting MCA character",
                            "support and Vinery caravan mule mount classification.")
                    .define("vinery", true);
            ribbitsModule = builder
                    .comment("Ribbits (mod id 'ribbits'): swamp Ribbit villagers as persistent MCA characters",
                            "with optional themed MCA appearance.")
                    .define("ribbits", true);
            guardRibbitsModule = builder
                    .comment("Guard Ribbits (mod id 'guardribbits'): marsh Guard Ribbits as persistent MCA",
                            "characters and village defenders with optional themed MCA appearance.")
                    .define("guardRibbits", true);
            koboldsModule = builder
                    .comment("Kobolds! (mod id 'kobolds'): adult cavern Kobolds as persistent MCA characters",
                            "while keeping hostile undead Kobolds and Kobold Children untouched.")
                    .define("kobolds", true);
            dwarfsTyrannyModule = builder
                    .comment("Dwarf's Tyranny (mod id 'dwarfs_tyranny'): living colony Dwarves, shopkeepers,",
                            "guards, and the Dwarf King as persistent MCA characters while leaving skeleton",
                            "dwarves, golems, and projectiles untouched.")
                    .define("dwarfsTyranny", true);
            goblinsTyrannyModule = builder
                    .comment("Goblin's Tyranny (mod id 'goblins_tyranny'): peaceful/neutral tavern and trader",
                            "Goblins as persistent MCA characters while leaving hostile goblin camp fighters,",
                            "pets, and drones untouched.")
                    .define("goblinsTyranny", true);
            magicRealmsModule = builder
                    .comment("Magic Realms (mod id 'magic_realms', NeoForge 1.21.1): Tavernkeep, contract",
                            "mercenaries, exclusives, and hostile Bandits as persistent MCA characters",
                            "(excluding undead Tim and spell/helper entities). Dormant on Forge 1.20.1",
                            "where no verified build exists.")
                    .define("magicRealms", true);
            huntersReturnModule = builder
                    .comment("Hunter's Return (mod id 'hunters_return'): Hunter Illager as an eligible",
                            "surrenderable hostile MCA character preserving ranged/boomerang inventory.")
                    .define("huntersReturn", true);
            valarianConquestModule = builder
                    .comment("Valarian Conquest (mod id 'valarian_conquest'): Citizens, Soldiers, and Archers",
                            "with Scoreboard Team faction allegiance, ownership protection, and promotion",
                            "identity continuity while excluding siege engines, gates, and trolls.")
                    .define("valarianConquest", true);
            visitingVillagersModule = builder
                    .comment("Visiting Villagers (mod id 'visitingvillagers', by redstone3game): temporary",
                            "Visitors, Baby Visitors, and Wandering Visitors as guest MCA characters.")
                    .define("visitingVillagers", true);
            bountifulVillagerModule = builder
                    .comment("Bountiful Villager (mod id 'bountiful_npc'): Bounty Board receptionists directly",
                            "on real MCA villagers with board/dialogue access and atomic bounty turn-in.")
                    .define("bountifulVillager", true);
            fantasyKnightsModule = builder
                    .comment("Fantasy Knights & Factions (mod id 'villagerpatrols'): civilized knights, guards,",
                            "travelers, elves, dwarves, and hostile faction patrols as MCA characters while",
                            "excluding helper seats, projectiles, and spawn markers.")
                    .define("fantasyKnightsAndFactions", true);
            millagerModule = builder
                    .comment("Millager: Village Defenders (mod id 'millager'): all eight village-defending",
                            "Millager soldier types as MCA characters while keeping Bee Golems, constructs,",
                            "projectiles, Sand Table orders, and Commander villagers untouched.")
                    .define("millager", true);
            carryOnModule = builder
                    .comment("Carry On (mod id 'carryon'): carrying a character's actor keeps its MCA person,",
                            "who follows the actor to where it is put down. Off: a character cannot be picked up.")
                    .define("carryOn", true);
            townsteadModule = builder
                    .comment("Townstead (mod id 'townstead'): mirror Townstead Roots appearance layers, species rigs,",
                            "life-stage scale and livery onto characters drawn as MCA persons. Turning this off",
                            "disables all Townstead visual layer mirroring for this mod.")
                    .define("townstead", true);
            betterMobCombatModule = builder
                    .comment("Better Mob Combat (with Mob Player Animator) and Better Mob Combat - Reimagined:",
                            "bridge mob weapon stances, multi-hit combos, ranged recoil, and MCA model/layer",
                            "alignment onto MCA villagers and characters drawn as MCA persons. Turning this off",
                            "disables all combat animation compatibility for both mods.")
                    .define("betterMobCombat", true);
            ambushModule = builder
                    .comment("Create Aeronautics: AMBUSH (mod id 'ambush', NeoForge 1.21.1): encounter safety,",
                            "crew/captive/merchant duty rules, and proxy exclusion from invasion scans.",
                            "Dormant on Forge 1.20.1 where no verified build exists. Requires restart.")
                    .define("ambush", true);
            tensuraModule = builder
                    .comment("Tensura: Reincarnated (mod id 'tensura', NeoForge 1.21.1): resident dwarves,",
                            "merchants, defenders, travelers, semantic animal recognition, and first-join",
                            "coordination with MCA Destiny. Dormant on Forge 1.20.1. Requires restart.")
                    .define("tensura", true);
            settlementStartsModule = builder
                    .comment("Safe settlement starts integrated into MCA's Destiny flow, including curated",
                            "settlement providers, datapack rules, safe landing checks, and Valarian Conquest",
                            "starter citizenship. Switching off restores stock MCA Destiny and removes",
                            "protection for manually configured unsafe starts. Requires restart.")
                    .define("settlementStarts", true);
            builder.pop();
        }
    }

    /** Client-side rendering and voice preferences: may only ever fall back to native behaviour. */
    public static final class Client {

        public final ForgeConfigSpec.BooleanValue mcaAppearance;
        public final ForgeConfigSpec.BooleanValue keepOriginalGuardRecruitWorkerModels;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> nativeRenderTypes;
        public final ForgeConfigSpec.BooleanValue animationBridge;
        public final ForgeConfigSpec.BooleanValue roleOutfits;
        public final ForgeConfigSpec.BooleanValue townsteadLayers;
        public final ForgeConfigSpec.BooleanValue townsteadScale;
        public final ForgeConfigSpec.BooleanValue townsteadLivery;
        public final ForgeConfigSpec.EnumValue<IllusionAppearanceMode> illusionAppearance;
        public final ForgeConfigSpec.EnumValue<NativeNameplateMode> nativeNameplates;
        public final ForgeConfigSpec.EnumValue<PortraitFramingMode> portraitFraming;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> portraitSpeciesAdjustments;

        public final ForgeConfigSpec.BooleanValue mcaVoices;
        public final ForgeConfigSpec.BooleanValue guardVillagersVoices;
        public final ForgeConfigSpec.BooleanValue recruitsVoices;
        public final ForgeConfigSpec.BooleanValue workersVoices;
        public final ForgeConfigSpec.BooleanValue wanderingTradersVoices;
        public final ForgeConfigSpec.BooleanValue pillagersVoices;
        public final ForgeConfigSpec.BooleanValue witchesVoices;
        public final ForgeConfigSpec.BooleanValue illagersVoices;
        public final ForgeConfigSpec.BooleanValue ironsWizardsVoices;
        public final ForgeConfigSpec.BooleanValue seaDwellersVoices;
        public final ForgeConfigSpec.BooleanValue ribbitsVoices;
        public final ForgeConfigSpec.BooleanValue guardRibbitsVoices;
        public final ForgeConfigSpec.BooleanValue koboldsVoices;
        public final ForgeConfigSpec.BooleanValue dwarfsTyrannyVoices;
        public final ForgeConfigSpec.BooleanValue goblinsTyrannyVoices;
        public final ForgeConfigSpec.BooleanValue magicRealmsVoices;
        public final ForgeConfigSpec.BooleanValue huntersReturnVoices;
        public final ForgeConfigSpec.BooleanValue valarianConquestVoices;
        public final ForgeConfigSpec.BooleanValue visitingVillagersVoices;
        public final ForgeConfigSpec.BooleanValue fantasyKnightsVoices;
        public final ForgeConfigSpec.BooleanValue millagerVoices;
        public final ForgeConfigSpec.BooleanValue tensuraVoices;
        public final ForgeConfigSpec.BooleanValue showSurrenderText;
        public final ForgeConfigSpec.BooleanValue settlementStartsShowSourceMod;
        public final ForgeConfigSpec.BooleanValue ambushShowDutyHints;

        Client(ForgeConfigSpec.Builder builder) {
            builder.comment("Rendering.").push("rendering");
            mcaAppearance = builder
                    .comment("Draw guards, recruits and workers as their MCA persons where the server allows it.",
                            "Off: always use each mod's own renderer. Affects only what this client sees.")
                    .define("mcaAppearance", true);
            keepOriginalGuardRecruitWorkerModels = builder
                    .comment("Keep original models, renderers, textures, animations, and armor for Villager",
                            "Recruits, Villager Workers, and Guard Villagers (including promoted roles) on",
                            "this client while preserving MCA social identities, voice-follows-native rules,",
                            "AI, inventories, and permissions. Off: follow 'mcaAppearance' and server settings.",
                            "Other guards (such as Guard Ribbits) and unrelated characters stay unchanged.")
                    .define("keepOriginalGuardRecruitWorkerModels", false);
            nativeRenderTypes = builder
                    .comment("Entity types always drawn with their own mod's renderer on this client, by id",
                            "(for example 'recruits:nomad'), for a type whose animations or model another",
                            "client mod handles in a way the MCA appearance cannot follow.")
                    .defineList("nativeRenderTypes", List.of(), entry -> entry instanceof String);
            animationBridge = builder
                    .comment("Let Better Mob Combat (via Mob Player Animator) and Better Mob Combat - Reimagined",
                            "animate MCA characters drawn as MCA persons with their weapon stances (one-handed,",
                            "two-handed, dual-wield), multi-hit combo swings, and ranged aim/recoil, with",
                            "MCA armor, clothing, and held-item alignment. Off, such actors use MCA's own",
                            "poses; set 'nativeRenderTypes' to draw a type natively instead.")
                    .define("animationBridge", true);
            roleOutfits = builder
                    .comment("Draw role outfits -- recruit, worker, noble, cook -- over a character's own MCA",
                            "clothes where the server enables them. Off: each person's own clothes only.",
                            "A visual preference for this client; nobody's clothes are ever changed.")
                    .define("roleOutfits", true);
            townsteadLayers = builder
                    .comment("Mirror Townstead Roots appearance layers (skin tints, skin overlays, attachments,",
                            "custom eyes, alternate species rigs, build proportions, senior hair, and state forms)",
                            "onto characters drawn as MCA persons on this client.")
                    .define("townsteadLayers", true);
            townsteadScale = builder
                    .comment("Mirror Townstead life-stage scale and (on 1.21.1) body-scale attribute onto",
                            "characters drawn as MCA persons on this client. Note: on 1.20.1, gene-driven",
                            "body scale follows the expressed genes mirrored by 'townsteadLayers'.")
                    .define("townsteadScale", true);
            townsteadLivery = builder
                    .comment("Mirror Townstead armor livery onto characters drawn as MCA persons on this client.")
                    .define("townsteadLivery", true);
            illusionAppearance = builder
                    .comment("How invisible Illusioner mirror decoys are rendered when the real Illusioner uses MCA appearance.",
                            "FOLLOW_ACTOR: each decoy draws the same MCA character appearance with native offsets and pose.",
                            "NATIVE: keep vanilla's original Illusioner decoy renderer.")
                    .defineEnum("illusionAppearance", IllusionAppearanceMode.FOLLOW_ACTOR);
            nativeNameplates = builder
                    .comment("How nameplates are shown above bridged characters rendered with their native model",
                            "(such as Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins, Sea Dwellers, or original-model recruits).",
                            "FOLLOW_MCA: show the canonical character name following MCA's showNameTags and distance rules",
                            "  without forcing permanent vanilla CustomName tags or altering despawn rules.",
                            "NATIVE_ONLY: leave nameplates solely to the native mob's own renderer.",
                            "OFF: disable Mob Compat native-model nameplates on this client.")
                    .defineEnum("nativeNameplates", NativeNameplateMode.FOLLOW_MCA);
            portraitFraming = builder
                    .comment("How speaker portraits are framed when dialogue/quest screens draw bridged characters.",
                            "AUTO: frame the visible speaker's head/face across species, scales, and poses.",
                            "VANILLA: pass through raw portrait transforms without head-alignment.")
                    .defineEnum("portraitFraming", PortraitFramingMode.AUTO);
            portraitSpeciesAdjustments = builder
                    .comment("Optional per-entity portrait framing overrides in '<namespace:entity>=<scale>,<yOffsetBlocks>' format.",
                            "Scale must be finite in [0.25, 4.0]; yOffsetBlocks must be finite in [-2.0, 2.0].",
                            "Invalid entries warn once and are ignored.")
                    .defineList("portraitSpeciesAdjustments", List.of(), entry -> entry instanceof String);
            builder.pop();

            builder.comment("MCA villager voices for paired NPCs presented as MCA characters.",
                            "Honours MCA's own voice configuration (useMCAVoices / useVanillaVoices) and only",
                            "applies to bridged actors currently rendered as their MCA persons.")
                    .push("voices");
            mcaVoices = builder
                    .comment("Use MCA's gendered and pitched villager voices instead of native mob/villager",
                            "sounds for paired NPCs presented as MCA characters.")
                    .define("mcaVoices", true);
            guardVillagersVoices = builder
                    .comment("Use MCA villager voices for Guard Villagers guards.")
                    .define("guardVillagers", true);
            recruitsVoices = builder
                    .comment("Use MCA villager voices for Villager Recruits soldiers and nobles.")
                    .define("recruits", true);
            workersVoices = builder
                    .comment("Use MCA villager voices for Villager Workers villagers.")
                    .define("workers", true);
            wanderingTradersVoices = builder
                    .comment("Use MCA villager voices for Wandering Traders.")
                    .define("wanderingTraders", true);
            pillagersVoices = builder
                    .comment("Use MCA villager voices for Pillagers.")
                    .define("pillagers", true);
            witchesVoices = builder
                    .comment("Use MCA villager voices for Witches.")
                    .define("witches", true);
            illagersVoices = builder
                    .comment("Use MCA villager voices for Vindicators, Evokers, Illusioners and modded Illagers.")
                    .define("illagers", true);
            ironsWizardsVoices = builder
                    .comment("Use MCA villager voices for Iron's Spells 'n Spellbooks neutral wizard merchants",
                            "(Priest, Apothecarist, Pyromancer, Cryomancer).")
                    .define("ironsWizards", true);
            seaDwellersVoices = builder
                    .comment("Use MCA villager voices for Sea Dwellers Mermorphs while rendered with the",
                            "optional aquatic MCA appearance ('[sea_dwellers] useAquaticMcaAppearance = true').",
                            "With the default Sea Dwellers appearance, Mermorphs keep their native sounds.")
                    .define("seaDwellers", true);
            ribbitsVoices = builder
                    .comment("Use MCA villager voices for Ribbits while rendered with the optional themed",
                            "MCA appearance ('[ribbits] useRibbitMcaAppearance = true'). Native ribbit",
                            "voices and all instrument music stay untouched in default native appearance.")
                    .define("ribbits", true);
            guardRibbitsVoices = builder
                    .comment("Use MCA villager voices for Guard Ribbits while rendered with the optional",
                            "themed MCA appearance ('[guard_ribbits] useGuardRibbitMcaAppearance = true').")
                    .define("guardRibbits", true);
            koboldsVoices = builder
                    .comment("Use MCA villager voices for Kobolds while rendered with the optional themed",
                            "MCA appearance ('[kobolds] useKoboldMcaAppearance = true').")
                    .define("kobolds", true);
            dwarfsTyrannyVoices = builder
                    .comment("Use MCA villager voices for Dwarf's Tyranny Dwarves while rendered with the",
                            "optional themed MCA appearance ('[dwarfs_tyranny] useDwarfMcaAppearance = true').")
                    .define("dwarfsTyranny", true);
            goblinsTyrannyVoices = builder
                    .comment("Use MCA villager voices for Goblin's Tyranny Goblins while rendered with the",
                            "optional themed MCA appearance ('[goblins_tyranny] useGoblinMcaAppearance = true').",
                            "Bard tavern music always plays natively.")
                    .define("goblinsTyranny", true);
            magicRealmsVoices = builder
                    .comment("Use MCA villager voices for Magic Realms Tavernkeep, mercenaries, and humans.")
                    .define("magicRealms", true);
            huntersReturnVoices = builder
                    .comment("Use MCA villager voices for Hunter's Return Hunter Illagers when rendered as MCA.")
                    .define("huntersReturn", true);
            valarianConquestVoices = builder
                    .comment("Use MCA villager voices for Valarian Conquest Citizens, Soldiers, and Archers.")
                    .define("valarianConquest", true);
            visitingVillagersVoices = builder
                    .comment("Use MCA villager voices for Visiting Villagers when rendered as MCA.")
                    .define("visitingVillagers", true);
            fantasyKnightsVoices = builder
                    .comment("Use MCA villager voices for Fantasy Knights & Factions NPCs when rendered as MCA.")
                    .define("fantasyKnights", true);
            millagerVoices = builder
                    .comment("Use MCA villager voices for Millager village defenders when rendered as MCA.")
                    .define("millager", true);
            tensuraVoices = builder
                    .comment("Use MCA villager voices for Tensura: Reincarnated characters when rendered as MCA.")
                    .define("tensura", true);
            builder.pop();

            builder.comment("Surrender HUD preferences.").push("surrender");
            showSurrenderText = builder
                    .comment("Show automatic unsolicited action-bar surrender notices when an enemy",
                            "yields nearby or after combat. Off: hides those unsolicited action-bar",
                            "notices on this client while keeping raised hands, white flags, state",
                            "sync, intentional right-click interaction help, and redemption feedback.")
                    .define("showSurrenderText", true);
            builder.pop();

            builder.comment("Settlement starts Destiny UI preferences.").push("settlement_starts");
            settlementStartsShowSourceMod = builder
                    .comment("Display the providing mod name alongside each managed settlement in MCA Destiny.")
                    .define("showSourceMod", true);
            builder.pop();

            builder.comment("Create Aeronautics: AMBUSH display preferences.").push("ambush");
            ambushShowDutyHints = builder
                    .comment("Show localized status hints when interacting with on-duty AMBUSH crew or captives.")
                    .define("showDutyHints", true);
            builder.pop();
        }
    }

    /** World-scoped gameplay settings. */
    public static final class Server {

        public final ForgeConfigSpec.BooleanValue blockGuardConversion;
        public final ForgeConfigSpec.BooleanValue protectMcaVillagers;
        public final ForgeConfigSpec.BooleanValue preventGuardFriendlyFire;
        public final ForgeConfigSpec.BooleanValue retaliateAgainstPlayers;
        public final ForgeConfigSpec.IntValue guardHelpRange;
        public final ForgeConfigSpec.IntValue maxGuardsAlerted;
        public final ForgeConfigSpec.BooleanValue treatGuardsAsMcaGuards;
        public final ForgeConfigSpec.BooleanValue guardMcaInteraction;
        public final ForgeConfigSpec.BooleanValue recruitMcaVillagersAsGuards;
        public final ForgeConfigSpec.BooleanValue guardShowNameTag;
        public final ForgeConfigSpec.BooleanValue followAddonTargets;
        public final ForgeConfigSpec.BooleanValue guardFollowWithoutHero;
        public final ForgeConfigSpec.EnumValue<GuardRecruitmentMode> guardRecruitmentMode;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> guardAppearance;

        public final ForgeConfigSpec.BooleanValue recruitsCharacters;
        public final ForgeConfigSpec.BooleanValue recruitsMcaInteraction;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> recruitsAppearance;
        public final ForgeConfigSpec.EnumValue<RecruitsConversionPolicy> recruitsVillagerConversion;
        public final ForgeConfigSpec.BooleanValue recruitsLawEnforcement;
        public final ForgeConfigSpec.BooleanValue recruitsFollowAddonTargets;
        public final ForgeConfigSpec.BooleanValue recruitsProtectMcaVillagers;
        public final ForgeConfigSpec.BooleanValue recruitsRetaliateAgainstPlayers;
        public final ForgeConfigSpec.IntValue recruitsHelpRange;
        public final ForgeConfigSpec.IntValue recruitsMaxAlerted;
        public final ForgeConfigSpec.BooleanValue recruitsPreventFriendlyFire;
        public final ForgeConfigSpec.BooleanValue recruitsShowNameTag;

        public final ForgeConfigSpec.BooleanValue workersCharacters;
        public final ForgeConfigSpec.BooleanValue workersMcaInteraction;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> workersAppearance;
        public final ForgeConfigSpec.BooleanValue workersPreventFriendlyFire;
        public final ForgeConfigSpec.BooleanValue workersShowNameTag;

        public final ForgeConfigSpec.BooleanValue pillagersEnabled;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> pillagersAppearance;

        public final ForgeConfigSpec.BooleanValue illagersEnabled;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> illagersAppearance;
        public final ForgeConfigSpec.BooleanValue illagersVindicators;
        public final ForgeConfigSpec.BooleanValue illagersEvokers;
        public final ForgeConfigSpec.BooleanValue illagersIllusioners;
        public final ForgeConfigSpec.BooleanValue illagersIllagerInvasion;
        public final ForgeConfigSpec.BooleanValue illagersSavageAndRavage;
        public final ForgeConfigSpec.BooleanValue illagersItTakesAPillage;
        public final ForgeConfigSpec.BooleanValue illagersFriendsAndFoes;
        public final ForgeConfigSpec.BooleanValue illagersEnchantWithMob;
        public final ForgeConfigSpec.BooleanValue illagersIllageAndSpillage;
        public final ForgeConfigSpec.BooleanValue illagersIronsSpellbooks;
        public final ForgeConfigSpec.BooleanValue illagersIronsArtifice;
        public final ForgeConfigSpec.BooleanValue illagersGoety;
        public final ForgeConfigSpec.BooleanValue illagersOtherModded;
        public final ForgeConfigSpec.BooleanValue illagersAutoDetect;
        public final ForgeConfigSpec.BooleanValue illagersArchetypeOutfits;

        public final ForgeConfigSpec.BooleanValue ironsWizardMerchants;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> ironsWizardsAppearance;

        public final ForgeConfigSpec.BooleanValue witchesEnabled;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> witchesAppearance;
        public final ForgeConfigSpec.BooleanValue witchesIncludeSpecialMobs;

        public final ForgeConfigSpec.BooleanValue wanderingTradersEnabled;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> wanderingTradersAppearance;
        public final ForgeConfigSpec.BooleanValue wanderingTradersAllowSettlement;
        public final ForgeConfigSpec.BooleanValue wanderingTradersIncludeVinery;

        public final ForgeConfigSpec.BooleanValue seaDwellersMcaCharacters;
        public final ForgeConfigSpec.BooleanValue seaDwellersMcaInteraction;
        public final ForgeConfigSpec.BooleanValue useAquaticMcaAppearance;
        public final ForgeConfigSpec.BooleanValue seaDwellersBlockVillagerConversion;
        public final ForgeConfigSpec.BooleanValue seaDwellersShowNameTag;

        public final ForgeConfigSpec.BooleanValue ribbitsMcaCharacters;
        public final ForgeConfigSpec.BooleanValue useRibbitMcaAppearance;
        public final ForgeConfigSpec.BooleanValue ribbitsShowNameTag;

        public final ForgeConfigSpec.BooleanValue guardRibbitsMcaCharacters;
        public final ForgeConfigSpec.BooleanValue useGuardRibbitMcaAppearance;
        public final ForgeConfigSpec.BooleanValue guardRibbitsShowNameTag;

        public final ForgeConfigSpec.BooleanValue koboldsMcaCharacters;
        public final ForgeConfigSpec.BooleanValue useKoboldMcaAppearance;
        public final ForgeConfigSpec.BooleanValue koboldsShowNameTag;

        public final ForgeConfigSpec.BooleanValue dwarfsTyrannyMcaCharacters;
        public final ForgeConfigSpec.BooleanValue useDwarfMcaAppearance;
        public final ForgeConfigSpec.BooleanValue dwarfsTyrannyShowNameTag;

        public final ForgeConfigSpec.BooleanValue goblinsTyrannyMcaCharacters;
        public final ForgeConfigSpec.BooleanValue useGoblinMcaAppearance;
        public final ForgeConfigSpec.BooleanValue goblinsTyrannyShowNameTag;

        public final ForgeConfigSpec.BooleanValue magicRealmsMcaCharacters;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> magicRealmsAppearance;
        public final ForgeConfigSpec.BooleanValue magicRealmsBandits;
        public final ForgeConfigSpec.BooleanValue magicRealmsShowNameTag;

        public final ForgeConfigSpec.BooleanValue huntersReturnMcaCharacters;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> huntersReturnAppearance;
        public final ForgeConfigSpec.BooleanValue huntersReturnShowNameTag;

        public final ForgeConfigSpec.BooleanValue valarianConquestMcaCharacters;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> valarianConquestAppearance;
        public final ForgeConfigSpec.BooleanValue valarianConquestShowNameTag;

        public final ForgeConfigSpec.BooleanValue visitingVillagersMcaCharacters;
        public final ForgeConfigSpec.EnumValue<AppearanceMode> visitingVillagersAppearance;
        public final ForgeConfigSpec.BooleanValue visitingVillagersShowNameTag;

        public final ForgeConfigSpec.BooleanValue bountifulVillagerEnabled;

        public final ForgeConfigSpec.EnumValue<EditorPermission> editorPermission;
        public final ForgeConfigSpec.IntValue editorAdminPermissionLevel;
        public final ForgeConfigSpec.IntValue editorSessionMinutes;
        public final ForgeConfigSpec.BooleanValue playerEnlistment;
        public final ForgeConfigSpec.BooleanValue playerCivilianReturn;
        public final ForgeConfigSpec.BooleanValue forwardMcaCommands;
        public final ForgeConfigSpec.BooleanValue holdDuringInteraction;
        public final ForgeConfigSpec.BooleanValue roleOutfits;
        public final ForgeConfigSpec.BooleanValue roleDialogue;

        public final ForgeConfigSpec.BooleanValue protectAlliedFire;
        public final ForgeConfigSpec.BooleanValue protectNeutralCivilians;

        public final ForgeConfigSpec.BooleanValue carryCharacters;

        public final ForgeConfigSpec.BooleanValue protectOwnedAnimals;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> protectedRoles;
        public final ForgeConfigSpec.BooleanValue protectNamedAnimals;
        public final ForgeConfigSpec.BooleanValue protectLeashedAnimals;
        public final ForgeConfigSpec.BooleanValue abandonHuntOnProtectedTarget;

        public final ForgeConfigSpec.BooleanValue creeperAwareness;
        public final ForgeConfigSpec.IntValue creeperAlertRange;
        public final ForgeConfigSpec.IntValue swellingFleeRange;
        public final ForgeConfigSpec.BooleanValue guardsEngageCreepers;
        public final ForgeConfigSpec.BooleanValue dismountToFlee;

        public final ForgeConfigSpec.EnumValue<NpcRidingPolicy> npcRidingPolicy;

        public final ForgeConfigSpec.BooleanValue swemRecognizeAsMounts;
        public final ForgeConfigSpec.BooleanValue geneticAnimalsRecognizeLivestock;
        public final ForgeConfigSpec.BooleanValue dragnLivestockRecognizeLivestock;
        public final ForgeConfigSpec.BooleanValue icyRecognizeOwnership;
        public final ForgeConfigSpec.BooleanValue alexsRecognizeAnimals;

        public final ForgeConfigSpec.BooleanValue townsteadNeeds;
        public final ForgeConfigSpec.BooleanValue townsteadNeedsHarm;
        public final ForgeConfigSpec.BooleanValue townsteadNeedsRest;
        public final ForgeConfigSpec.BooleanValue townsteadNeedsThermalRelief;

        public final ForgeConfigSpec.BooleanValue surrenderEnabled;
        public final ForgeConfigSpec.DoubleValue surrenderUnarmedSpawnChance;
        public final ForgeConfigSpec.DoubleValue surrenderDisarmChance;
        public final ForgeConfigSpec.DoubleValue surrenderDisarmMinDamage;
        public final ForgeConfigSpec.DoubleValue surrenderLowHealthFraction;
        public final ForgeConfigSpec.DoubleValue surrenderEliteLowHealthFraction;
        public final ForgeConfigSpec.IntValue surrenderRetaliationTicks;
        public final ForgeConfigSpec.ConfigValue<String> surrenderRedemptionItem;
        public final ForgeConfigSpec.BooleanValue surrenderAllowDialogue;

        public final ForgeConfigSpec.BooleanValue traitsDisableAll;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> traitsBlacklist;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> traitsDisableForRoles;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> traitsDisableForTypes;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> traitsRoleBlacklist;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> traitsTypeBlacklist;

        public final ForgeConfigSpec.EnumValue<SummonedZombieVillagerMode> summonedZombieVillagersMode;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> summonedZombieVillagersIncludeTypes;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> summonedZombieVillagersExcludeTypes;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> summonedZombieVillagersIncludeSummoners;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> summonedZombieVillagersExcludeSummoners;

        public final ForgeConfigSpec.BooleanValue fantasyKnightsMcaCharacters;
        public final ForgeConfigSpec.BooleanValue fantasyKnightsUseMcaAppearance;
        public final ForgeConfigSpec.BooleanValue fantasyKnightsShowNameTag;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> fantasyKnightsIncludeTypes;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> fantasyKnightsExcludeTypes;
        public final ForgeConfigSpec.BooleanValue fantasyKnightsAllowSurrender;

        public final ForgeConfigSpec.BooleanValue millagerMcaCharacters;
        public final ForgeConfigSpec.BooleanValue millagerUseMcaAppearance;
        public final ForgeConfigSpec.BooleanValue millagerShowNameTag;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> millagerIncludeTypes;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> millagerExcludeTypes;

        public final ForgeConfigSpec.BooleanValue ambushCrewCharacters;
        public final ForgeConfigSpec.EnumValue<AmbushSocialMode> ambushFriendlySocial;
        public final ForgeConfigSpec.EnumValue<AmbushDutyAppearance> ambushDutyAppearance;
        public final ForgeConfigSpec.EnumValue<AmbushReleasedSettlement> ambushReleasedSettlement;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> ambushExcludedEncounterIds;

        public final ForgeConfigSpec.BooleanValue tensuraMcaCharacters;
        public final ForgeConfigSpec.BooleanValue tensuraMcaInteraction;
        public final ForgeConfigSpec.BooleanValue useTensuraMcaAppearance;
        public final ForgeConfigSpec.BooleanValue tensuraCivilianCharacters;
        public final ForgeConfigSpec.BooleanValue tensuraMerchantCharacters;
        public final ForgeConfigSpec.BooleanValue tensuraDefenderCharacters;
        public final ForgeConfigSpec.BooleanValue tensuraVisitorCharacters;
        public final ForgeConfigSpec.BooleanValue tensuraOwnedCharacters;
        public final ForgeConfigSpec.BooleanValue tensuraAnimalRecognition;
        public final ForgeConfigSpec.BooleanValue tensuraRomance;
        public final ForgeConfigSpec.BooleanValue tensuraParenting;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> tensuraExcludedEntityTypes;

        public final ForgeConfigSpec.EnumValue<SettlementStartMode> settlementStartsMode;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> settlementStartsIncludeProviders;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> settlementStartsExcludeProviders;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> settlementStartsIncludeStructures;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> settlementStartsExcludeStructures;
        public final ForgeConfigSpec.BooleanValue settlementStartsShowUnavailable;
        public final ForgeConfigSpec.BooleanValue settlementStartsAllowUnderwater;
        public final ForgeConfigSpec.BooleanValue settlementStartsRandomFactionStarts;
        public final ForgeConfigSpec.IntValue settlementStartsSearchRadiusChunks;
        public final ForgeConfigSpec.IntValue settlementStartsMaxCandidates;
        public final ForgeConfigSpec.IntValue settlementStartsMaxConcurrentSearches;
        public final ForgeConfigSpec.IntValue settlementStartsSearchTimeoutTicks;
        public final ForgeConfigSpec.IntValue settlementStartsSessionTimeoutTicks;
        public final ForgeConfigSpec.BooleanValue settlementStartsAllowNewChunks;
        public final ForgeConfigSpec.EnumValue<SettlementFailureAction> settlementStartsOnFailure;

        public final ForgeConfigSpec.EnumValue<ValarianStartMode> valarianStartMode;
        public final ForgeConfigSpec.EnumValue<ValarianStartCost> valarianStartCost;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> valarianStartAllowedFactions;
        public final ForgeConfigSpec.ConfigValue<List<? extends String>> valarianStartDeniedFactions;
        public final ForgeConfigSpec.IntValue valarianStartArrivalGuardTicks;

        Server(ForgeConfigSpec.Builder builder) {
            builder.comment("Guard Villagers interaction.").push("guard_villagers");
            blockGuardConversion = builder
                    .comment("Block the crouch-and-right-click conversion of an MCA villager into a guard.",
                            "",
                            "SAFETY CRITICAL, and the main reason this mod exists. Guard Villagers gates",
                            "its conversion on 'instanceof Villager', which MCA villagers pass, and its",
                            "default convertible professions include 'none' -- so any jobless MCA villager",
                            "is convertible out of the box. The conversion copies across only position,",
                            "custom name and held item, then discards the villager: family tree, marriage,",
                            "children, genetics, personality and inventory are gone, and cannot be restored",
                            "because none of it is recoverable from the resulting guard.",
                            "",
                            "While this is on, crouch-right-clicking an MCA villager WHILE HOLDING a sword",
                            "or crossbow does nothing at all -- MCA's own interaction screen will not open",
                            "for that one gesture either. Every other way of interacting is untouched.")
                    .define("blockGuardConversion", true);
            protectMcaVillagers = builder
                    .comment("When a hostile mob attacks or targets an MCA villager (or a Villager Workers",
                            "worker, a civilian MCA person too), alert nearby guards.",
                            "Guard Villagers matches the mobs it protects by entity id, and its default",
                            "list names 'minecraft:villager' -- which MCA villagers are not -- so without",
                            "this they simply do not defend them.")
                    .define("protectMcaVillagers", true);
            preventGuardFriendlyFire = builder
                    .comment("Stop guards from targeting MCA villagers.",
                            "The do-not-attack list in Guard Villagers is also matched by entity id and",
                            "also names only 'minecraft:villager', so an MCA villager is not on it.")
                    .define("preventGuardFriendlyFire", true);
            retaliateAgainstPlayers = builder
                    .comment("Also alert guards when a PLAYER attacks an MCA villager.",
                            "Off by default: MCA has its own reputation and guard response for player",
                            "misbehaviour, and turning a village hostile is a large consequence to add",
                            "silently. Turn it on for a harsher server.")
                    .define("retaliateAgainstPlayers", false);
            guardHelpRange = builder
                    .comment("How far, in blocks, to look for guards to alert.")
                    .defineInRange("guardHelpRange", 32, 1, 128);
            maxGuardsAlerted = builder
                    .comment("Cap on how many guards a single attack alerts, so a large village does not",
                            "turn one zombie into a full-village pathfinding storm.")
                    .defineInRange("maxGuardsAlerted", 8, 1, 64);
            treatGuardsAsMcaGuards = builder
                    .comment("Give guards an MCA-style identity: a name, a gender, a personality and",
                            "per-player hearts, all persisted with the world and regenerated from the",
                            "guard's UUID so the same guard always gets the same identity.",
                            "This is what lets the other MCA addons treat a guard as an MCA NPC.",
                            "Applies to every entity tagged 'mcamobcompat:guard', not only Guard",
                            "Villagers' own guard -- but only while Guard Villagers is installed.",
                            "Turning this off leaves existing identities on disk untouched; turning it",
                            "back on resumes them.")
                    .define("treatGuardsAsMcaGuards", true);
            guardMcaInteraction = builder
                    .comment("Give bridged guards MCA's own right-click behaviour.",
                            "On: a plain right-click opens MCA's real interaction screen, with every",
                            "MCA option working, through a hidden MCA villager that stands in for the",
                            "guard and carries its name, personality, hearts and family; the Other button",
                            "on MCA's screen opens Guard Villagers' own inventory GUI.",
                            "Off: both gestures behave exactly as Guard Villagers ships them, and no",
                            "hidden villager is created at all.",
                            "Needs 'treatGuardsAsMcaGuards' on, because the stand-in is seeded from the",
                            "bridged identity.")
                    .define("guardMcaInteraction", true);
            recruitMcaVillagersAsGuards = builder
                    .comment("Let crouch-and-right-click with a weapon RECRUIT an MCA villager as a guard",
                            "instead of blocking the gesture. How it is recruited is 'guardRecruitmentMode'.",
                            "Either way nothing is destroyed, which is the whole objection to the Guard",
                            "Villagers conversion. Turning this off restores the plain block and its",
                            "message, whatever 'guardRecruitmentMode' says.",
                            "Needs 'blockGuardConversion' on: the recruit replaces the block, and with",
                            "the block off the destructive conversion runs instead.")
                    .define("recruitMcaVillagersAsGuards", true);
            guardRecruitmentMode = builder
                    .comment("How the recruit gesture recruits an MCA villager. Two different controllers:",
                            "NATIVE_GUARD: the villager becomes a real Guard Villagers guard -- Guard",
                            "  Villagers' own combat, patrol, food and inventory -- and stays the same MCA",
                            "  person behind it (same UUID, face, family, hearts and possessions). It can",
                            "  return to civilian life with /mcamobcompat character release. Needs",
                            "  'treatGuardsAsMcaGuards' and 'guardMcaInteraction' on; otherwise the",
                            "  gesture falls back to MCA_PROFESSION. The weapon goes to the guard.",
                            "MCA_PROFESSION: the villager takes MCA's own 'mca:guard' profession in place",
                            "  and keeps MCA's guard AI, holding the weapon. The behaviour of 0.2.x.",
                            "Existing MCA guards are never converted by this option; it only decides",
                            "what the next recruit gesture does.")
                    .defineEnum("guardRecruitmentMode", GuardRecruitmentMode.NATIVE_GUARD);
            guardAppearance = builder
                    .comment("How clients draw a bridged guard. MCA: as its MCA person -- face, skin, hair,",
                            "clothes and genetics -- in Guard Villagers' own pose and equipment. NATIVE:",
                            "Guard Villagers' own model, as without this mod. Collision, reach and combat",
                            "always stay Guard Villagers'.")
                    .defineEnum("guardAppearance", AppearanceMode.MCA);
            guardShowNameTag = builder
                    .comment("Show a bridged guard's rolled name permanently above its head, the way",
                            "MCA shows a villager's. A nameplate on every guard in the village is a loud",
                            "change, so it is switchable; turning it off only stops NEW guards gaining",
                            "one, because a nameplate already set is a player-visible fact we do not",
                            "quietly take away.")
                    .define("guardShowNameTag", true);
            followAddonTargets = builder
                    .comment("Push an attack target that another MCA addon set on a guard's hidden",
                            "stand-in up to the guard itself. MCA: Crime makes a guard pursue a wanted",
                            "player by setting a target on the villager it selected as a responder,",
                            "and for a bridged guard that villager is the stand-in, which cannot move.",
                            "On, the real guard takes the order; off, a target set on the stand-in is",
                            "reverted to the guard's own on the next tick and bridged guards never",
                            "enforce Crime's law. Applies to player targets only; any other target is",
                            "always pushed up, except an MCA villager while 'preventGuardFriendlyFire'",
                            "is on.")
                    .define("followAddonTargets", true);
            guardFollowWithoutHero = builder
                    .comment("MCA's Follow on a bridged guard (and Guard Villagers' own Follow) makes the guard",
                            "follow the player who gave it, within a few blocks, walking with its own navigation",
                            "and teleporting to that player when far, as Guard Villagers' own option allows --",
                            "even where Guard Villagers would follow only a player with Hero of the Village. A",
                            "guard with an enemy fights first. Off: Guard Villagers' own follow rule decides, and",
                            "MCA's Follow is refused, with the reason, for a player that rule would not follow.")
                    .define("guardFollowWithoutHero", true);
            builder.pop();

            builder.comment("Villager Recruits (mod id 'recruits'): recruits, shieldmen, bowmen, crossbowmen,",
                            "horsemen, nomads, leaders, specialists and nobles as MCA characters.",
                            "Combat, formations, groups, hiring, upkeep, morale and promotion all stay",
                            "Recruits'. Nothing here makes a recruit friendly to anybody: Recruits'",
                            "own diplomacy and ownership decide that.")
                    .push("recruits");
            recruitsCharacters = builder
                    .comment("Give recruits a persistent MCA person: an MCA identity, created once and kept",
                            "through promotions, restarts and portals. Off, recruits stay as Recruits ships",
                            "them; identities already made are kept, hidden, and resumed when turned back on.")
                    .define("mcaCharacters", true);
            recruitsMcaInteraction = builder
                    .comment("A plain right-click on a recruit opens MCA's own interaction screen for its",
                            "person; its Other button opens Recruits' own screen (its inventory and orders",
                            "for the owner, the hire screen for an unhired recruit). Off: Recruits' own",
                            "gestures only.")
                    .define("mcaInteraction", true);
            recruitsAppearance = builder
                    .comment("How clients draw a recruit: MCA (its MCA person, in Recruits' pose and",
                            "equipment, with its team's colour on the name) or NATIVE (Recruits' own model).")
                    .defineEnum("appearance", AppearanceMode.MCA);
            recruitsVillagerConversion = builder
                    .comment("What happens when Recruits' own hiring -- a noble's hire screen -- picks an MCA",
                            "villager to turn into a recruit or a worker. Recruits would discard the villager,",
                            "family and genes included, so that never happens to an MCA villager.",
                            "ENLIST: the same person is hired through Recruits' own payment and ownership and",
                            "  becomes the new recruit's MCA identity. BLOCK: the hire is refused, unpaid.",
                            "A villager that takes a recruit profession at one of Recruits' work blocks: ENLIST",
                            "  makes the same person one unowned recruit of that table's type, to hire through",
                            "  Recruits as usual; BLOCK leaves them jobless. A jobless villager is never made a",
                            "  noble.")
                    .defineEnum("villagerConversion", RecruitsConversionPolicy.ENLIST);
            recruitsLawEnforcement = builder
                    .comment("Give recruits' MCA persons MCA's 'mca:guard' profession, which MCA: Crime and",
                            "MCA: Reputation treat as law enforcement. Off by default: a soldier is not a",
                            "constable, and an enemy faction's recruits must not police your village.")
                    .define("lawEnforcement", false);
            recruitsFollowAddonTargets = builder
                    .comment("With 'lawEnforcement' on, push an attack target that another MCA addon set on a",
                            "recruit's hidden person up to the recruit: how MCA: Crime's pursuit of a wanted",
                            "player reaches it, as 'followAddonTargets' does for guards. Applies to player",
                            "targets; any other target is pushed up while 'lawEnforcement' is on. Never an MCA",
                            "villager, the recruit's owner, a player of its faction or an allied one, never for a",
                            "passive or hold-fire recruit, and only where Recruits itself lets it attack.")
                    .define("followAddonTargets", true);
            recruitsProtectMcaVillagers = builder
                    .comment("When a mob attacks or targets an MCA villager (or a worker), alert nearby recruits,",
                            "as 'protectMcaVillagers' does for guards. Only a recruit with no target of its own,",
                            "in the neutral or aggressive stance (never passive or raid), not holding fire, and",
                            "only against a threat Recruits itself would let it attack: never its owner, the one",
                            "it protects, its team, an ally or a faction with a treaty. Recruits already fight",
                            "monsters near them on their own; this is what sends them to a villager's defence.")
                    .define("protectMcaVillagers", true);
            recruitsRetaliateAgainstPlayers = builder
                    .comment("Also alert recruits when a PLAYER attacks an MCA villager. Off by default, as for",
                            "guards: MCA has its own reputation and guard response for player misbehaviour.")
                    .define("retaliateAgainstPlayers", false);
            recruitsHelpRange = builder
                    .comment("How far, in blocks, to look for recruits to alert.")
                    .defineInRange("helpRange", 32, 1, 128);
            recruitsMaxAlerted = builder
                    .comment("Cap on how many recruits a single attack alerts.")
                    .defineInRange("maxAlerted", 8, 1, 64);
            recruitsPreventFriendlyFire = builder
                    .comment("Stop a recruit choosing an MCA villager as its target when it would only be joining a",
                            "fight its owner, or it, started with that villager -- Recruits' 'attack what the",
                            "owner attacks' -- as guards are always stopped. The owner's raid stance and a",
                            "recruit defending itself, its owner or the one it protects are never stopped.",
                            "Off by default: Recruits ships that behaviour, and a server opts in.")
                    .define("preventFriendlyFire", false);
            recruitsShowNameTag = builder
                    .comment("Show a recruit's MCA name permanently above its head, as 'guardShowNameTag' does for",
                            "guards. Only ever turns a nameplate on: one set stays when this is turned off again.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Villager Workers (mod id 'workers'): farmers, lumberjacks, miners, builders,",
                            "merchants, fishermen, animal farmers, couriers, cooks, craftsmen and storekeepers as",
                            "MCA characters. Their jobs, work areas, storage, hiring and chunk loading stay",
                            "Workers'. A worker is a civilian: never alerted to defend anyone, and defended by",
                            "guards and recruits as an MCA villager is.")
                    .push("workers");
            workersCharacters = builder
                    .comment("Give workers a persistent MCA person, as for recruits.")
                    .define("mcaCharacters", true);
            workersMcaInteraction = builder
                    .comment("A plain right-click on a worker opens MCA's screen for its person; its Other button",
                            "opens Workers' own management screen (or hiring when unhired). On multi-menu workers,",
                            "MCA's primary action button and /mcamobcompat character orders (or trade) open their",
                            "role menu directly when eligible: Merchant -> Trade stall (any customer; non-owners",
                            "may also use Other), Craftsman -> Craft Orders (owner/permitted teammates once",
                            "assigned a Workshop; permitted non-owners may also use Other), Courier -> Routes",
                            "(owner only).")
                    .define("mcaInteraction", true);
            workersAppearance = builder
                    .comment("How clients draw a worker: MCA or NATIVE, as for recruits.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            workersPreventFriendlyFire = builder
                    .comment("As [recruits] preventFriendlyFire, for workers, which inherit recruits' 'attack what",
                            "the owner attacks'. Off by default.")
                    .define("preventFriendlyFire", false);
            workersShowNameTag = builder
                    .comment("As [recruits] showNameTag, for workers. Off by default.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Vanilla Pillagers as MCA characters. Built in; needs no other mod.",
                            "A Pillager keeps its own AI, raids, patrols, captaincy, loot and despawning, and",
                            "stays hostile: an MCA face is not a truce. Its person has a name, a face and a",
                            "personality, but talks only while the Pillager demonstrably cannot fight (its AI",
                            "is off). It never becomes a resident, a guard or a civilian victim.",
                            "",
                            "Switching this off suspends the integration without deleting anybody: a Pillager",
                            "with no person stays entirely vanilla; one that has a person is drawn and clicked",
                            "natively, gets no MCA action, name or social effect, and keeps its person hidden",
                            "and inert, exactly as it was. Death and despawning are still recorded, so nothing",
                            "is left behind. Switching it back on resumes the same person -- never a new one.")
                    .push("pillagers");
            pillagersEnabled = builder
                    .comment("Give Pillagers a persistent MCA person, drawn and clicked as such.")
                    .define("enabled", true);
            pillagersAppearance = builder
                    .comment("How clients draw a Pillager with a person: MCA (its person's face, skin, hair,",
                            "clothes and genetics, in the Pillager's own pose) or NATIVE (the vanilla model).",
                            "A player's own 'rendering.mcaAppearance' can still choose NATIVE for themselves.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            builder.pop();

            builder.comment("Vanilla and modded Illagers (other than Pillagers) as MCA characters.",
                            "Covers Vindicators, Evokers, Illusioners, Illager Invasion, Savage & Ravage,",
                            "It Takes a Pillage, Friends & Foes, Enchant with Mob, Illage and Spillage,",
                            "Illager Revolution, Dungeons Mobs, Illager Additions and datapack/auto-detected",
                            "humanoid Illagers. Each keeps its native AI, spells, raids, loot and despawning",
                            "and stays hostile, exactly like Pillagers.")
                    .push("illagers");
            illagersEnabled = builder
                    .comment("Master switch for all vanilla and modded Illagers (except Pillagers, which keep",
                            "their own '[pillagers]' section).")
                    .define("enabled", true);
            illagersAppearance = builder
                    .comment("How clients draw bridged Illagers: MCA (their MCA person in the outfit of their",
                            "kind, with native Illager poses) or NATIVE (their original model).")
                    .defineEnum("appearance", AppearanceMode.MCA);
            illagersArchetypeOutfits = builder
                    .comment("Dress each Illager's MCA person for its kind, so a raid reads at a glance: the",
                            "Pillager's coat for crossbowmen and archers, a black jerkin for axe and blade",
                            "brutes (Vindicator), helm and plate for shield-bearers and knights, a gold-trimmed",
                            "robe for summoners (Evoker), a blue hood for illusionists, and robes or work clothes",
                            "for necromancers, alchemists, fire and ice casters, archivists and sappers. Known",
                            "modded Illagers are listed; any other is judged by its name, its spells, its armour",
                            "and what it holds, and a datapack can name the kind with the entity type tags",
                            "'#mcamobcompat:illager_outfits/<kind>'. Chosen once per person; a person still",
                            "in a Pillager coat this mod gave it is re-dressed for its kind. MCA's editor may",
                            "change the clothes freely afterwards. Off: a new Illager's person wears a Pillager",
                            "coat, as before 0.3.4, and one already dressed for its kind keeps its outfit.")
                    .define("archetypeOutfits", true);
            illagersVindicators = builder
                    .comment("Bridge vanilla Vindicators (minecraft:vindicator).")
                    .define("vindicators", true);
            illagersEvokers = builder
                    .comment("Bridge vanilla Evokers (minecraft:evoker).")
                    .define("evokers", true);
            illagersIllusioners = builder
                    .comment("Bridge vanilla Illusioners (minecraft:illusioner).")
                    .define("illusioners", true);
            illagersIllagerInvasion = builder
                    .comment("Bridge humanoid Illagers from Illager Invasion (mod id 'illagerinvasion'; excludes",
                            "undead/vex minions like Surrendered).")
                    .define("illagerInvasion", true);
            illagersSavageAndRavage = builder
                    .comment("Bridge humanoid Illagers from Savage & Ravage (mod id 'savage_and_ravage').")
                    .define("savageAndRavage", true);
            illagersItTakesAPillage = builder
                    .comment("Bridge humanoid Illagers from It Takes a Pillage (mod id 'takesapillage').")
                    .define("itTakesAPillage", true);
            illagersFriendsAndFoes = builder
                    .comment("Bridge Illagers from Friends & Foes (mod id 'friendsandfoes': Iceologer, Illusioner).")
                    .define("friendsAndFoes", true);
            illagersEnchantWithMob = builder
                    .comment("Bridge Enchanters from Enchant with Mob (mod id 'enchantwithmob').")
                    .define("enchantWithMob", true);
            illagersIllageAndSpillage = builder
                    .comment("Bridge humanoid Illagers from Illage and Spillage (mod id 'illageandspillage';",
                            "excludes non-humanoid beasts and machines).")
                    .define("illageAndSpillage", true);
            illagersIronsSpellbooks = builder
                    .comment("Bridge hostile humanoids from Iron's Spells 'n Spellbooks (mod id 'irons_spellbooks':",
                            "Archevoker, Cultist, Magehunter Vindicator).")
                    .define("ironsSpellbooks", true);
            illagersIronsArtifice = builder
                    .comment("Bridge hostile Illagers from Iron's Arms 'n Artifice (mod id 'irons_artifice':",
                            "Illificer, Gunslinger).")
                    .define("ironsArtifice", true);
            illagersGoety = builder
                    .comment("Bridge hostile humanoid Illagers from Goety - The Dark Arts (mod id 'goety':",
                            "Crusher, Storm Caster, Cryologer, Preacher, Piker, Sorcerer, Envioker, Inquillager,",
                            "Conquillager; excludes bosses, flying summons, beasts, constructs and player servants).")
                    .define("goety", true);
            illagersOtherModded = builder
                    .comment("Bridge Illagers from Illager Revolution, Dungeons Mobs, Illager Additions,",
                            "datapack entries in '#mcamobcompat:illager', and auto-detected humanoid Illagers.")
                    .define("otherModdedIllagers", true);
            illagersAutoDetect = builder
                    .comment("Automatically detect humanoid AbstractIllager subclasses from any other mod",
                            "(excluding '#mcamobcompat:excluded_illagers') when 'otherModdedIllagers' is true.")
                    .define("autoDetectModdedIllagers", true);
            builder.pop();

            builder.comment("Vanilla Witches as MCA characters. Built in; needs no other mod.",
                            "A Witch keeps its own AI, potions, raid membership, hut spawning, loot and",
                            "despawning, and stays hostile: an MCA face is not a truce. Clients draw it as",
                            "its MCA person in a witch-style outfit. Switching this off suspends the",
                            "integration without deleting anybody, and switching it back on resumes the same",
                            "person.")
                    .push("witches");
            witchesEnabled = builder
                    .comment("Give Witches a persistent MCA person, drawn and clicked as such.")
                    .define("enabled", true);
            witchesAppearance = builder
                    .comment("How clients draw a Witch with a person: MCA (its person's face, skin, hair,",
                            "witch-style outfit and genetics, in the Witch's own pose) or NATIVE (the",
                            "vanilla model).")
                    .defineEnum("appearance", AppearanceMode.MCA);
            witchesIncludeSpecialMobs = builder
                    .comment("Also convert Witches spawned by Special Mobs (mod id 'specialmobs', which replaces",
                            "vanilla Witch spawns with themed Witch variants). Only applies while '[witches] enabled'",
                            "is true. Switching this off suspends Special Mobs Witches without affecting vanilla Witches.")
                    .define("includeSpecialMobs", true);
            builder.pop();

            builder.comment("Vanilla Wandering Traders (and [Let's Do] Vinery's Wandering Winemaker) as MCA characters.",
                            "A trader keeps its real offers, merchant screen, travel, caravan companions (llamas or",
                            "Vinery mules), drinking, panic and its normal departure. A plain right-click opens MCA's",
                            "screen for its person; MCA's Trade button or its Other button opens its own trades.",
                            "It is a visitor: it never takes a home, a job or a village of its own, and resident-only",
                            "MCA actions (home, work, follow, marriage...) are refused with an offer to settle instead.",
                            "",
                            "Switching this off suspends the integration without deleting anybody, exactly as",
                            "for Pillagers: an existing person stays hidden and inert, the trader trades",
                            "natively on any click, and switching it back on resumes the same person.")
                    .push("wandering_traders");
            wanderingTradersEnabled = builder
                    .comment("Give Wandering Traders a persistent MCA person, drawn and clicked as such.")
                    .define("enabled", true);
            wanderingTradersAppearance = builder
                    .comment("How clients draw a Wandering Trader with a person: MCA or NATIVE, as for Pillagers.",
                            "An invisible trader (one that drank its potion) is always drawn natively, so",
                            "nothing of it shows.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            wanderingTradersAllowSettlement = builder
                    .comment("Let a visiting trader settle down as an ordinary MCA resident: the same person",
                            "becomes a normal villager where the trader stood, and the travelling shop ends.",
                            "Asked for with /mcamobcompat character settle, by a player the person likes, in",
                            "a village with room. Off: visitors stay visitors, and resident-only actions are",
                            "refused with that explanation.")
                    .define("allowSettlement", true);
            wanderingTradersIncludeVinery = builder
                    .comment("Also bridge [Let's Do] Vinery's Wandering Winemaker (vinery:wandering_winemaker) as a",
                            "visiting MCA character while '[modules] vinery' and '[wandering_traders] enabled' are true.",
                            "Switching this off suspends Winemakers cleanly without deleting existing identities, while",
                            "vanilla Wandering Traders remain active.")
                    .define("includeVinery", true);
            builder.pop();

            builder.comment("Realm RPG: Sea Dwellers (mod id 'seadwellers').",
                            "Gives friendly Sea Dwellers Mermorphs (all 11 Mermorph types on 1.20.1 and all",
                            "12 variants of seadwellers:mermorph on 1.21.1) full persistent MCA villager",
                            "identities, relationships, marriage, children, family trees, and underwater Follow",
                            "and Stay commands while preserving native bartering, currency checks, cooldowns,",
                            "Seashell role changes, and aquatic swimming movement.",
                            "Wild creatures, enemies, spawner placeholders ('seadwellers:random_mermorph'), and",
                            "'seadwellers:ocean_dragon' remain completely outside the integration.")
                    .push("sea_dwellers");
            seaDwellersMcaCharacters = builder
                    .comment("Bridge eligible Sea Dwellers Mermorphs to persistent MCA villager identities.",
                            "Existing residents in previously saved chunks are adopted automatically on load.")
                    .define("mcaCharacters", true);
            seaDwellersMcaInteraction = builder
                    .comment("Route plain right-clicks on eligible Sea Dwellers Mermorphs to MCA's villager",
                            "screen while keeping native bartering accessible via MCA's Trade button, its",
                            "Other button, or /mcamobcompat character trade. Holding a Seashell in your",
                            "main hand still triggers Sea Dwellers' native role/variant change directly.")
                    .define("mcaInteraction", true);
            useAquaticMcaAppearance = builder
                    .comment("Render eligible Sea Dwellers Mermorphs with this mod's custom aquatic MCA",
                            "villager appearance (original gills, scales, fins, role outfits, and glow accents)",
                            "instead of Sea Dwellers' own model and animations.",
                            "Default (false): keeps Sea Dwellers' original model, textures and animations.",
                            "Scope: server-authoritative world setting in <world>/serverconfig/mcamobcompat-server.toml,",
                            "synced to connected clients. Changes take effect within ~1 second on config",
                            "reload without respawning traders, rerolling appearance, resetting hearts, or",
                            "altering trade offers. Clients can still opt out locally in [rendering].")
                    .define("useAquaticMcaAppearance", false);
            seaDwellersBlockVillagerConversion = builder
                    .comment("Prevent Heart of the Sea conversion ('#seadwellers:mermorph_turn_items') from",
                            "discarding MCA villagers and bridged Wandering Traders underwater, which would",
                            "permanently destroy their family tree, marriage, hearts and memories.")
                    .define("blockVillagerConversion", true);
            seaDwellersShowNameTag = builder
                    .comment("Show a persistent MCA nameplate above bridged Sea Dwellers Mermorphs.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Ribbits (mod id 'ribbits').",
                            "Gives swamp Ribbit villagers (all five professions) persistent MCA villager social",
                            "behavior by default while preserving native models, sounds, instrument music,",
                            "Merchant/Fisherman trades (Trade or Other button), and crouch+Amethyst",
                            "Shard home binding.")
                    .push("ribbits");
            ribbitsMcaCharacters = builder
                    .comment("Enable MCA villager interactions, dialogue, and relationship tracking for Ribbits.",
                            "Scope: server-authoritative world setting (<world>/serverconfig/mcamobcompat-server.toml).",
                            "Applies to existing Ribbits on chunk load and toggles cleanly within ~1 second without",
                            "respawning entities or losing previously earned relationship data or native offers.")
                    .define("mcaCharacters", true);
            useRibbitMcaAppearance = builder
                    .comment("Render eligible Ribbits with a custom themed MCA frog-villager appearance",
                            "(amphibian skin overlays, 3D frog eyes, role hats, and matching clothing) instead",
                            "of Ribbits' native GeckoLib model. Default (false) uses the original model.",
                            "Can be enabled even when 'mcaCharacters' is false for visual-only conversion.")
                    .define("useRibbitMcaAppearance", false);
            ribbitsShowNameTag = builder
                    .comment("Reserved for nameplate policy compatibility (Ribbits keeps actor custom names intact).")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Guard Ribbits (mod id 'guardribbits').",
                            "Gives marsh Guard Ribbits persistent MCA villager social behavior and village defense",
                            "while preserving native shield blocking, combat targeting, spear attacks, and native",
                            "appearance by default.")
                    .push("guard_ribbits");
            guardRibbitsMcaCharacters = builder
                    .comment("Enable MCA villager interactions, dialogue, and relationship tracking for Guard Ribbits.",
                            "Scope: server-authoritative world setting (<world>/serverconfig/mcamobcompat-server.toml).",
                            "Applies cleanly to existing Guard Ribbits without resetting combat state or relationships.")
                    .define("mcaCharacters", true);
            useGuardRibbitMcaAppearance = builder
                    .comment("Render Guard Ribbits with a custom themed MCA Guard Ribbit appearance",
                            "(marsh frog skin, 3D frog eyes, bronze guard helmet & pauldrons, armor clothing, and",
                            "cosmetic guard sword & shield when hand slots are empty). Default (false) keeps native.")
                    .define("useGuardRibbitMcaAppearance", false);
            guardRibbitsShowNameTag = builder
                    .comment("Reserved for nameplate policy compatibility (Guard Ribbits keeps actor custom names intact).")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Kobolds! (mod id 'kobolds').",
                            "Gives adult living Kobolds persistent MCA villager social behavior while leaving hostile",
                            "Zombolds/Skelebolds and juvenile Kobold Children / baby Kobolds excluded.")
                    .push("kobolds");
            koboldsMcaCharacters = builder
                    .comment("Enable MCA villager interactions, dialogue, and relationship tracking for adult Kobolds.",
                            "Preserves native Emerald/Captain barter, Amethyst Shard breeding/healing, unfound Rascal",
                            "loot discovery, and 1.20.1 Kobold->Warrior promotion continuity.")
                    .define("mcaCharacters", true);
            useKoboldMcaAppearance = builder
                    .comment("Render adult eligible Kobolds with a custom themed MCA Kobold appearance",
                            "(scaled skin, 3D snout, horns, swaying tail, glowing amber/diamond slit eyes, and role",
                            "clothing) instead of Kobolds' native model. Default (false) keeps the native model.")
                    .define("useKoboldMcaAppearance", false);
            koboldsShowNameTag = builder
                    .comment("Reserved for nameplate policy compatibility (Kobolds protects Easter-egg custom names).")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Dwarf's Tyranny (mod id 'dwarfs_tyranny').",
                            "Gives the 6 living colony Dwarves (Villager, Blacksmith, Innkeeper, Jeweler, Guard, King)",
                            "persistent MCA social behavior while excluding undead Skeleton Dwarves and Golem Moles.",
                            "Preserves native shop/quest GUIs, Gem Requests, and Dwarf Reputation hostility rules.")
                    .push("dwarfs_tyranny");
            dwarfsTyrannyMcaCharacters = builder
                    .comment("Enable MCA villager interactions, dialogue, and relationship tracking for living Dwarves.",
                            "Respects Dwarf's Tyranny reputation thresholds and native Gem Request interactions.")
                    .define("mcaCharacters", true);
            useDwarfMcaAppearance = builder
                    .comment("Render living Dwarves with a custom themed MCA Dwarf appearance (stocky scale,",
                            "3D braided beard matching upstream black/blond/red/white colors, role headwear including",
                            "the King's crown, and matched role outfits). Default (false) keeps the native model.")
                    .define("useDwarfMcaAppearance", false);
            dwarfsTyrannyShowNameTag = builder
                    .comment("Reserved for nameplate policy compatibility (Dwarves protects Easter-egg custom names).")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Goblin's Tyranny (mod id 'goblins_tyranny').",
                            "Gives the 6 peaceful/neutral villager-like Goblins (Bartender, Merchant, Wanderer,",
                            "Blacksmith, Bard, Drunk Goblin) persistent MCA social behavior while leaving hostile camp",
                            "combatants, skittish Cave Goblins, pets, drones, and projectiles excluded.")
                    .push("goblins_tyranny");
            goblinsTyrannyMcaCharacters = builder
                    .comment("Enable MCA villager interactions, dialogue, and relationship tracking for peaceful/neutral Goblins.",
                            "Preserves native menus, Wanderer coin barter, Merchant brown-mushroom interaction, and the",
                            "Blacksmith's native Goblin Disguise progression requirement.")
                    .define("mcaCharacters", true);
            useGoblinMcaAppearance = builder
                    .comment("Render eligible Goblins with a custom themed MCA Goblin appearance (goblin skin,",
                            "3D pointed ears & hooked nose, role headwear & packs, emissive wanderer glow, and",
                            "Drunk Goblin skin variants). Default (false) keeps the native GeckoLib model.")
                    .define("useGoblinMcaAppearance", false);
            goblinsTyrannyShowNameTag = builder
                    .comment("Reserved for nameplate policy compatibility (Goblins keeps actor custom names intact).")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Magic Realms (mod id 'magic_realms', NeoForge 1.21.1).",
                            "Bridges the Tavernkeep and mercenary roster plus hostile Bandits while excluding",
                            "undead Tim, slimes, fizzle creepers, endermages, chimeras, and spell effect helpers.")
                    .push("magic_realms");
            magicRealmsMcaCharacters = builder
                    .comment("Give Magic Realms Tavernkeep and mercenaries persistent MCA villager identities.")
                    .define("mcaCharacters", true);
            magicRealmsAppearance = builder
                    .comment("How clients draw Magic Realms humanoids: MCA or NATIVE.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            magicRealmsBandits = builder
                    .comment("Include hostile Magic Realms Bandits as surrender-eligible hostiles.")
                    .define("bandits", true);
            magicRealmsShowNameTag = builder
                    .comment("Show vanilla nameplate above Magic Realms actors drawn as MCA.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Hunter's Return (mod id 'hunters_return').",
                            "Integrates the Hunter Illager as an eligible hostile character while keeping native",
                            "hunting, ranged weapons, secondary inventory, and boomerang tracking intact.")
                    .push("hunters_return");
            huntersReturnMcaCharacters = builder
                    .comment("Give Hunter's Return Hunter Illagers persistent MCA identities.")
                    .define("mcaCharacters", true);
            huntersReturnAppearance = builder
                    .comment("How clients draw Hunter Illagers: MCA or NATIVE.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            huntersReturnShowNameTag = builder
                    .comment("Show vanilla nameplate above Hunter Illagers drawn as MCA.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Valarian Conquest (mod id 'valarian_conquest').",
                            "Bridges Citizens, Soldiers, and Archers with Scoreboard Team faction allegiance,",
                            "owner-only controls, and citizen-to-fighter promotion identity continuity.",
                            "Faction fighters remain loyal combatants (not redeemable outlaws).")
                    .push("valarian_conquest");
            valarianConquestMcaCharacters = builder
                    .comment("Give Valarian Conquest Citizens, Soldiers, and Archers persistent MCA identities.")
                    .define("mcaCharacters", true);
            valarianConquestAppearance = builder
                    .comment("How clients draw Valarian Conquest citizens and fighters: MCA or NATIVE.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            valarianConquestShowNameTag = builder
                    .comment("Show vanilla nameplate above Valarian Conquest NPCs drawn as MCA.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Visiting Villagers (mod id 'visitingvillagers', by redstone3game).",
                            "Treats Visitors, Baby Visitors, and Wandering Visitors as temporary guests",
                            "with native offers/schedules and zero permanent population settlement.")
                    .push("visiting_villagers");
            visitingVillagersMcaCharacters = builder
                    .comment("Give Visiting Villagers guests persistent MCA villager identities during their stay.")
                    .define("mcaCharacters", true);
            visitingVillagersAppearance = builder
                    .comment("How clients draw Visiting Villagers guests: NATIVE (default, preserves guest",
                            "appearances and spawn checks) or MCA.")
                    .defineEnum("appearance", AppearanceMode.NATIVE);
            visitingVillagersShowNameTag = builder
                    .comment("Show vanilla nameplate above Visiting Villagers drawn as MCA.")
                    .define("showNameTag", false);
            builder.pop();

            builder.comment("Bountiful Villager (mod id 'bountiful_npc').",
                            "Connects Bounty Board receptionists directly to MCA villagers with atomic bounty",
                            "turn-in, board access, and optional P1nero's Dialog Lib support.")
                    .push("bountiful_villager");
            bountifulVillagerEnabled = builder
                    .comment("Enable Bounty Board receptionist compatibility on real MCA villagers.")
                    .define("enabled", true);
            builder.pop();

            builder.comment("Iron's Spells 'n Spellbooks neutral/merchant wizards (mod id 'irons_spellbooks':",
                            "Priest, Apothecarist, Pyromancer, Cryomancer). Hostile casters are controlled",
                            "under '[illagers] ironsSpellbooks'.")
                    .push("irons_spellbooks");
            ironsWizardMerchants = builder
                    .comment("Give Iron's Spells 'n Spellbooks neutral merchant wizards (Priest, Apothecarist,",
                            "Pyromancer, Cryomancer) a persistent visiting MCA person while keeping their",
                            "native trades and provocation behavior.")
                    .define("wizardMerchants", true);
            ironsWizardsAppearance = builder
                    .comment("How clients draw a bridged Iron's merchant wizard: MCA or NATIVE.")
                    .defineEnum("appearance", AppearanceMode.MCA);
            builder.pop();

            builder.comment("MCA characters behind native NPCs, whatever mod the NPC comes from.").push("characters");
            editorPermission = builder
                    .comment("Who may open MCA's editor (its 'villager editor' item) on a bridged NPC, for its",
                            "appearance, genes and name. ANYONE: anyone holding the item, MCA's own rule.",
                            "OWNER_OR_UNOWNED: the native owner of an owned NPC, anyone for an unowned one,",
                            "and operators. OPERATORS: operators only. Age, traits, personality, memories",
                            "and family links always need 'editorAdminPermissionLevel'.")
                    .defineEnum("editorPermission", EditorPermission.OWNER_OR_UNOWNED);
            editorAdminPermissionLevel = builder
                    .comment("The permission level that may change a bridged character's age, traits,",
                            "personality, mood, memories and family links in MCA's editor.")
                    .defineInRange("editorAdminPermissionLevel", 2, 0, 4);
            editorSessionMinutes = builder
                    .comment("How long an editor opened on a bridged NPC may keep saving. A save after this, or",
                            "after another player saved the same character, is refused and the editor is",
                            "reopened with the latest version.")
                    .defineInRange("editorSessionMinutes", 10, 1, 120);
            playerEnlistment = builder
                    .comment("Let players give an MCA adult a native role with /mcamobcompat character enlist,",
                            "through the native mod's own hiring, payment and ownership.")
                    .define("playerEnlistment", true);
            playerCivilianReturn = builder
                    .comment("Let a native NPC's owner (or an operator) send an enlisted MCA person back to",
                            "civilian life with /mcamobcompat character release.")
                    .define("playerCivilianReturn", true);
            forwardMcaCommands = builder
                    .comment("Carry out MCA's Follow, Stay and Move buttons through the native mod's own",
                            "orders, with its own ownership rules. Off: those buttons do nothing to the NPC.")
                    .define("forwardMcaCommands", true);
            holdDuringInteraction = builder
                    .comment("Hold non-hostile bridged characters stationary and smoothly facing the interacting",
                            "player for the duration of an MCA interaction or MCA: Conversations exchange.",
                            "Immediately releases on menu close, conversation end, hostility, damage, danger,",
                            "disconnect, death, dimension change, or moving out of range, restoring normal AI.")
                    .define("holdDuringInteraction", true);
            roleOutfits = builder
                    .comment("Show a serving character's role by an outfit drawn over their own clothes:",
                            "recruits, workers, nobles and cooks. Drawn only; the person's own clothes,",
                            "profession and everything else stay exactly as they are, and come back the",
                            "moment the role ends. Clients can still turn outfits off for themselves.")
                    .define("roleOutfits", true);
            roleDialogue = builder
                    .comment("Give serving characters greetings that know their role and whether the player",
                            "is the one they serve, through MCA's own dialogue. Ordinary villagers, and",
                            "characters talking to anybody else, keep MCA's own lines.")
                    .define("roleDialogue", true);
            builder.pop();

            builder.comment("Crossfire between NPCs: soldiers, guards and the villagers around them.",
                            "Independent of Guard Villagers. A party at war (Villager Recruits' diplomacy says",
                            "ENEMY), an attacker's own target, self-defence, and anything a player or a monster",
                            "does always land as normal; protected hits are cancelled before any damage,",
                            "knockback, anger, MCA memory or crime report.")
                    .push("combat");
            protectAlliedFire = builder
                    .comment("Cancel an NPC's accidental hit on an ally: the same owner, the same team, a faction",
                            "Recruits says is allied, or, between an MCA village and a native NPC, a native NPC",
                            "that is not fighting the village.")
                    .define("protectAlliedFire", true);
            protectNeutralCivilians = builder
                    .comment("Cancel a combatant NPC's incidental hit on a neutral civilian -- an MCA villager or",
                            "a worker it was not aiming at. A stray arrow passes through them.")
                    .define("protectNeutralCivilians", true);
            builder.pop();

            builder.comment("Carry On (mod id 'carryon').").push("carry_on");
            carryCharacters = builder
                    .comment("Let Carry On pick up a character's actor -- under Carry On's own rules, keys,",
                            "blacklist and size limits -- keeping its MCA person, who follows it to wherever it is",
                            "put down, even across dimensions or after a restart. Off: Carry On refuses them.",
                            "A hidden MCA person can never be picked up on its own either way.")
                    .define("carryCharacters", true);
            builder.pop();

            builder.comment("Which animals an MCA villager's hunting chore must leave alone.",
                            "",
                            "MCA's hunting task types its target as vanilla 'Animal' and excludes only",
                            "TamableAnimal. Genetic Animals entities extend Animal, and SWEM and DragN's",
                            "equines extend AbstractHorse, which in 1.20.1 extends Animal without being",
                            "TamableAnimal -- so a tamed, player-owned modded horse is already a legal",
                            "hunting target. These options take it back off the menu.")
                    .push("chores");
            protectOwnedAnimals = builder
                    .comment("Protect any animal that reports an owner through vanilla -- tamed equines,",
                            "cats, wolves, parrots, and every modded animal built on those. Ownership is",
                            "read, never written.")
                    .define("protectOwnedAnimals", true);
            protectedRoles = builder
                    .comment("Roles that are never a valid hunting target, by MobRole name; the same names",
                            "as the tag files under data/mcamobcompat/tags/entity_types/. Matched",
                            "case-insensitively; a name that is not a role is logged once at startup and",
                            "ignored.",
                            "",
                            "'livestock' is deliberately NOT here by default. The hunting chore exists to",
                            "produce meat, and an untamed, unnamed cow in the wild -- vanilla or from an",
                            "animal mod -- is exactly what it is meant to hunt. Protecting livestock by",
                            "default would neuter the chore for every pack that replaces vanilla farm",
                            "animals. A pack that keeps its herds elsewhere adds one entry here.")
                    .defineList("protectedRoles", List.of("mount", "pet"), entry -> entry instanceof String);
            protectNamedAnimals = builder
                    .comment("Protect any animal with a custom name. A name tag is the vanilla signal that",
                            "a player cares about this particular animal.")
                    .define("protectNamedAnimals", true);
            protectLeashedAnimals = builder
                    .comment("Protect any animal on a lead. A leashed animal is being taken somewhere by",
                            "somebody.")
                    .define("protectLeashedAnimals", true);
            abandonHuntOnProtectedTarget = builder
                    .comment("When a hunting villager is stopped from hitting a protected animal, also",
                            "abandon the chore.",
                            "Without this the hunting task keeps its own target field pointed at an animal",
                            "it can never hurt, and the villager stands there swinging forever. Needs the",
                            "reflective MCA binding; where that is unavailable the attack is still blocked,",
                            "this part is simply skipped.")
                    .define("abandonHuntOnProtectedTarget", true);
            builder.pop();

            builder.comment("How MCA villagers react to a creeper before it explodes.",
                            "",
                            "MCA on its own only notices a creeper lit with flint and steel; one that walks",
                            "up and swells is unseen until its explosion lands. This gives MCA villagers the",
                            "same warning through MCA's own panic and guard behaviour -- no creeper, golem or",
                            "gamerule is changed. Which mobs count is the 'mcamobcompat:npc_threats' entity",
                            "tag, shipped with minecraft:creeper.")
                    .push("threats");
            creeperAwareness = builder
                    .comment("Let MCA villagers notice and react to threats in 'npc_threats'.")
                    .define("creeperAwareness", true);
            creeperAlertRange = builder
                    .comment("How far, in blocks, a villager notices a threat it can see.")
                    .defineInRange("creeperAlertRange", 8, 2, 32);
            swellingFleeRange = builder
                    .comment("Within this many blocks of a creeper whose fuse is burning, everyone runs --",
                            "guards included. Doubled for a charged creeper, as its explosion is.")
                    .defineInRange("swellingFleeRange", 4, 1, 16);
            guardsEngageCreepers = builder
                    .comment("Let MCA guards and archers fight a creeper that is not about to explode,",
                            "instead of running from it. Uses MCA's own guard combat.")
                    .define("guardsEngageCreepers", true);
            dismountToFlee = builder
                    .comment("A mounted villager dismounts to run from a threat. Nothing here can steer a",
                            "villager's mount, so staying seated means staying put.")
                    .define("dismountToFlee", true);
            builder.pop();

            builder.comment("Which mounts an MCA villager may be put on.",
                            "",
                            "MCA seats a villager on a horse when a player asks it to, and on a vanilla horse",
                            "MCA then steers it. Some mounts accept a villager but only ever let a player",
                            "steer -- SWEM's horses are the known case -- so the villager rides along with no",
                            "say in where it goes. Those are listed in the 'mcamobcompat:player_only_mounts'",
                            "entity tag, and integrations can refuse others (an Icy's Better Horses horse",
                            "that belongs to a player, for example).")
                    .push("mounts");
            npcRidingPolicy = builder
                    .comment("REFUSE: such a mount refuses the villager, and the player who gave the order",
                            "is told why. ALLOW_INERT: the villager mounts anyway, as a passenger that",
                            "cannot steer -- the behaviour before 0.2.1.")
                    .defineEnum("npcRidingPolicy", NpcRidingPolicy.REFUSE);
            builder.pop();

            builder.comment("SWEM (Star Worm Equestrian Mod).").push("swem");
            swemRecognizeAsMounts = builder
                    .comment("Treat SWEM horses as mounts. Breeding, needs, skills and tack stay entirely",
                            "with SWEM -- this mod only recognises them, and never writes to them.")
                    .define("recognizeAsMounts", true);
            builder.pop();

            builder.comment("Genetic Animals (mod id 'eanimod').").push("genetic_animals");
            geneticAnimalsRecognizeLivestock = builder
                    .comment("Treat the animals from Genetic Animals as livestock. Genetics, gender,",
                            "pregnancy and breeding all remain owned by Genetic Animals itself.")
                    .define("recognizeLivestock", true);
            builder.pop();

            builder.comment("DragN's Livestock Overhaul.").push("dragn_livestock");
            dragnLivestockRecognizeLivestock = builder
                    .comment("Treat the O-Animals as livestock. Genders, breeding and genetics all remain",
                            "owned by DragN's Livestock Overhaul itself.")
                    .define("recognizeLivestock", true);
            builder.pop();

            builder.comment("Icy's Better Horses (mod id 'icys_better_horses').").push("icys_better_horses");
            icyRecognizeOwnership = builder
                    .comment("Treat a horse Icy's Better Horses says belongs to a player as owned, so the",
                            "hunting chore leaves it alone and no villager rides off on it. Icy's keeps",
                            "other players off an owned horse but does not check villagers. Read only.")
                    .define("recognizeOwnership", true);
            builder.pop();

            builder.comment("Alex's Mobs (mod id 'alexsmobs').").push("alexs_mobs");
            alexsRecognizeAnimals = builder
                    .comment("Classify Alex's Mobs' animals: ground-rideable ones as mounts, tamed ones as",
                            "pets. Off, they get no roles at all, though a tamed one is still spared by the",
                            "hunting chore because it has an owner. Taming, riding and every creature's",
                            "abilities stay entirely Alex's Mobs'.")
                    .define("recognizeAnimals", true);
            builder.pop();

            builder.comment("Townstead physiological needs simulation for bridged MCA characters.",
                            "",
                            "Allows compatible guards, recruits, workers, traders, visitors and friendly NPCs",
                            "to eat, drink, rest, experience temperature effects and heal when well-nourished.")
                    .push("townstead");
            townsteadNeeds = builder
                    .comment("Enable Townstead physiological needs AI, speed/health bridging and recovery for",
                            "participating bridged MCA characters when Townstead is installed.")
                    .define("needs", true);
            townsteadNeedsHarm = builder
                    .comment("Mirror Townstead starvation, dehydration and thermal crisis harm onto",
                            "participating bridged actors (capped non-lethally unless Townstead's own",
                            "needsCanKill setting allows fatality).")
                    .define("needsHarm", true);
            townsteadNeedsRest = builder
                    .comment("Allow fatigued land-based bridged characters to seek nearby unoccupied beds",
                            "and recover energy when off-duty or exhausted.")
                    .define("needsRest", true);
            townsteadNeedsThermalRelief = builder
                    .comment("Allow thermally stressed bridged characters (Townstead 0.8+) to seek",
                            "nearby warmth, cooling or shelter when safe.")
                    .define("needsThermalRelief", true);
            builder.pop();

            builder.comment("Surrender and Redemption for bridged hostile actors.",
                            "",
                            "Eligible hostile characters (Pillagers, Witches, Illagers, modded casters and other",
                            "adapters declaring a hostile role) can surrender when spawning, disarmed by a strong",
                            "direct melee hit, brought to low health, or upon losing their last usable weapon.",
                            "Right-click a calm surrendered actor with the configured redemption item to release",
                            "their existing hidden MCA villager into civilian life.")
                    .push("surrender");
            surrenderEnabled = builder
                    .comment("Enable surrender and emerald redemption for eligible hostile characters.")
                    .define("enabled", true);
            surrenderUnarmedSpawnChance = builder
                    .comment("Chance (0.0 to 1.0) that a freshly spawned normally armed hostile actor spawns",
                            "already disarmed and surrendered without dropping a free weapon. Default 0.10 (10%).")
                    .defineInRange("unarmedSpawnChance", 0.10D, 0.0D, 1.0D);
            surrenderDisarmChance = builder
                    .comment("Chance (0.0 to 1.0) that a qualifying direct player melee hit disarms and",
                            "surrenders an eligible hostile actor. Default 0.10 (10%).")
                    .defineInRange("disarmChance", 0.10D, 0.0D, 1.0D);
            surrenderDisarmMinDamage = builder
                    .comment("Minimum actual final damage (HP after mitigation) from a direct primary player",
                            "melee hit required to roll the random disarm/surrender chance. Default 4.0.")
                    .defineInRange("disarmMinDamage", 4.0D, 0.0D, 1024.0D);
            surrenderLowHealthFraction = builder
                    .comment("Maximum fraction of max health (0.0 to 1.0) at or below which any surviving",
                            "damaging direct player melee hit guarantees surrender. Default 0.25 (25%).")
                    .defineInRange("lowHealthFraction", 0.25D, 0.0D, 1.0D);
            surrenderEliteLowHealthFraction = builder
                    .comment("Maximum fraction of effective max health (0.0 to 1.0) at or below which an eligible",
                            "elite/miniboss (tags in 'mcamobcompat:surrender_elites') can surrender from a",
                            "surviving direct primary player melee hit. Effective threshold is the stricter",
                            "of this and 'lowHealthFraction'. Elites never spawn surrendered, never disarm on",
                            "heavy hits, and never yield from missing equipment. Default 0.10 (10%).")
                    .defineInRange("eliteLowHealthFraction", 0.10D, 0.0D, 1.0D);
            surrenderRetaliationTicks = builder
                    .comment("Ticks a surrendered actor breaks truce and retaliates after taking a subsequent",
                            "damaging hit from a living aggressor. Default 600 (30 seconds). Subsequent hits refresh.")
                    .defineInRange("retaliationTicks", 600, 0, 72000);
            surrenderRedemptionItem = builder
                    .comment("Registry id of the item offered to redeem a calm surrendered actor into a resident",
                            "MCA villager. Default 'minecraft:emerald'. Invalid ids warn once and fall back to emerald.")
                    .define("redemptionItem", "minecraft:emerald",
                            value -> value instanceof String text && !text.isBlank());
            surrenderAllowDialogue = builder
                    .comment("Allow players to speak with calmly surrendered hostile characters via MCA",
                            "dialogue when interacting without holding the redemption item.")
                    .define("allowDialogue", true);
            builder.pop();

            builder.comment("Automatic MCA trait generation policy for newly created Mob Compat character identities.",
                            "Config location: <world>/serverconfig/mcamobcompat-server.toml (server-authoritative).",
                            "Takes effect on server start or config reload for newly created identities only;",
                            "existing identities, enlisted villagers, explicit edits, and ordinary MCA villagers",
                            "outside Mob Compat are never modified or stripped.",
                            "",
                            "Example -- block dwarfism, infertility, and coeliac disease on new identities:",
                            "  disableAllTraits = false",
                            "  traitBlacklist = [\"mca:dwarfism\", \"mca:infertile\", \"mca:coeliac_disease\"]")
                    .push("traits");
            traitsDisableAll = builder
                    .comment("Disable all automatic MCA trait generation (including registered add-on traits)",
                            "for newly created Mob Compat identities. Keeps traitBlacklist intact for later use.")
                    .define("disableAllTraits", false);
            traitsBlacklist = builder
                    .comment("Trait registry ids excluded from automatic generation on new Mob Compat identities.",
                            "Rejected traits are never rerolled to fill a quota; allowed traits keep their",
                            "normal MCA probabilities. Namespaces are preserved (bare ids default to 'mca:').",
                            "Example: [\"mca:dwarfism\", \"mca:infertile\", \"mca:coeliac_disease\"]")
                    .defineList("traitBlacklist", List.of(), entry -> entry instanceof String);
            traitsDisableForRoles = builder
                    .comment("Optional adapter role ids (for example 'recruits', 'guard_villagers', 'ribbits')",
                            "whose newly created identities receive zero automatic MCA traits.")
                    .defineList("disableTraitsForRoles", List.of(), entry -> entry instanceof String);
            traitsDisableForTypes = builder
                    .comment("Optional entity type ids (for example 'recruits:recruit') whose newly created",
                            "identities receive zero automatic MCA traits.")
                    .defineList("disableTraitsForTypes", List.of(), entry -> entry instanceof String);
            traitsRoleBlacklist = builder
                    .comment("Optional per-role trait blacklist rules in '<role>=<trait1>,<trait2>' format.",
                            "Example (block three traits on recruits only):",
                            "  [\"recruits=mca:dwarfism,mca:infertile,mca:coeliac_disease\"]")
                    .defineList("roleTraitBlacklist", List.of(), entry -> entry instanceof String);
            traitsTypeBlacklist = builder
                    .comment("Optional per-entity-type trait blacklist rules in '<namespace:entity>=<trait1>,<trait2>' format.",
                            "Example: [\"recruits:recruit=mca:dwarfism,mca:infertile,mca:coeliac_disease\"]")
                    .defineList("typeTraitBlacklist", List.of(), entry -> entry instanceof String);
            builder.pop();

            builder.comment("Mod-summoned zombie villager handling (such as Born in Chaos Missionary summons).",
                            "MCA's own SpawnQueue skips MobSpawnType.MOB_SUMMONED spawns by default.",
                            "Explicit deny lists always win over include lists; malformed non-empty allowlists",
                            "fail closed and never widen eligibility.")
                    .push("summoned_zombie_villagers");
            summonedZombieVillagersMode = builder
                    .comment("AUTO: follow MCA's zombie-villager config and convert verified exact vanilla",
                            "  minecraft:zombie_villager summons to MCA zombie villagers while using a safe",
                            "  visual-only MCA undead appearance for custom subclasses.",
                            "VISUAL_ONLY: never replace summoned entities; render eligible summons with a",
                            "  deterministic client-side MCA undead appearance.",
                            "OFF: delegate entirely to upstream MCA/mod handling.")
                    .defineEnum("mode", SummonedZombieVillagerMode.AUTO);
            summonedZombieVillagersIncludeTypes = builder
                    .comment("Optional entity type allowlist (empty = verified default 'minecraft:zombie_villager').",
                            "A non-empty list restricts eligibility strictly to listed types.")
                    .defineList("includeTypes", List.of(), entry -> entry instanceof String);
            summonedZombieVillagersExcludeTypes = builder
                    .comment("Entity type ids excluded from summoned zombie villager handling.")
                    .defineList("excludeTypes", List.of(), entry -> entry instanceof String);
            summonedZombieVillagersIncludeSummoners = builder
                    .comment("Optional summoner entity type allowlist (e.g. [\"born_in_chaos_v1:missionary_raider\"]).",
                            "When non-empty, spawns with unknown summoner provenance are skipped.")
                    .defineList("includeSummoners", List.of(), entry -> entry instanceof String);
            summonedZombieVillagersExcludeSummoners = builder
                    .comment("Summoner entity type ids whose summoned zombie villagers are skipped.")
                    .defineList("excludeSummoners", List.of(), entry -> entry instanceof String);
            builder.pop();

            builder.comment("Fantasy Knights & Factions (mod id 'villagerpatrols').",
                            "Covers civilized knights, village guards, elves, dwarves, travelers/specialists,",
                            "and hostile faction humanoids while excluding non-NPC helpers (camping_seat,",
                            "wizard_magic_projectile, shadow_rider_spawn). Temporary world-event patrols",
                            "stay visitors so they never distort permanent MCA village population.")
                    .push("fantasy_knights");
            fantasyKnightsMcaCharacters = builder
                    .comment("Bridge eligible Fantasy Knights & Factions NPCs as MCA characters.")
                    .define("mcaCharacters", true);
            fantasyKnightsUseMcaAppearance = builder
                    .comment("Render bridged Fantasy Knights & Factions NPCs with MCA appearance instead",
                            "of their native models/skins. Off keeps native armor/skins by default.")
                    .define("useMcaAppearance", false);
            fantasyKnightsShowNameTag = builder
                    .comment("Ask the native renderer to keep a custom nameplate on the actor itself.",
                            "Leave off to rely on client '[rendering] nativeNameplates' (FOLLOW_MCA).")
                    .define("showNameTag", false);
            fantasyKnightsIncludeTypes = builder
                    .comment("Optional allowlist of villagerpatrols entity paths or ids (empty = all verified NPCs).",
                            "Non-empty restricts eligibility strictly to listed types; malformed non-empty lists fail closed.")
                    .defineList("includeTypes", List.of(), entry -> entry instanceof String);
            fantasyKnightsExcludeTypes = builder
                    .comment("Optional denylist of villagerpatrols entity paths or ids. Always wins over includeTypes.")
                    .defineList("excludeTypes", List.of(), entry -> entry instanceof String);
            fantasyKnightsAllowSurrender = builder
                    .comment("Allow bridged hostile Fantasy Knights & Factions NPCs (evil knights, bandits,",
                            "orcs, evil wizards, vampires, shadows, human raiders) to surrender and redeem.",
                            "Off by default to keep faction patrols and skirmishes native.")
                    .define("allowSurrender", false);
            builder.pop();

            builder.comment("Millager: Village Defenders (mod id 'millager').",
                            "Covers all eight village-defending Millager soldier classes (archer, breacher,",
                            "lancer, doctor, mauler, rioter, swordmaster, scouter) while keeping Bee Golems,",
                            "constructs, projectiles, Lancer mounts, Sand Table orders, and Commander villagers native.")
                    .push("millager");
            millagerMcaCharacters = builder
                    .comment("Bridge eligible Millager village defenders as MCA characters.")
                    .define("mcaCharacters", true);
            millagerUseMcaAppearance = builder
                    .comment("Render bridged Millager defenders with MCA appearance instead of their native",
                            "models/equipment layers. Off keeps native Millager models by default.")
                    .define("useMcaAppearance", false);
            millagerShowNameTag = builder
                    .comment("Ask the native renderer to keep a custom nameplate on the actor itself.",
                            "Leave off to rely on client '[rendering] nativeNameplates' (FOLLOW_MCA).")
                    .define("showNameTag", false);
            millagerIncludeTypes = builder
                    .comment("Optional allowlist of millager entity paths or ids (empty = all 8 soldier classes).",
                            "Non-empty restricts eligibility strictly to listed soldier types; malformed lists fail closed.")
                    .defineList("includeTypes", List.of(), entry -> entry instanceof String);
            millagerExcludeTypes = builder
                    .comment("Optional denylist of millager entity paths or ids. Always wins over includeTypes.")
                    .defineList("excludeTypes", List.of(), entry -> entry instanceof String);
            builder.pop();

            builder.comment("Create Aeronautics: AMBUSH (mod id 'ambush', NeoForge 1.21.1).",
                            "Preserves active fleet combat, seats, crew vs captive flags, capture/destruction",
                            "outcomes, and proxy exclusion from village invasion scans. Disabling optional",
                            "social features never relaxes encounter safety while the module is enabled.")
                    .push("ambush");
            ambushCrewCharacters = builder
                    .comment("Allow compatible newly encountered AMBUSH crew actors to gain persistent",
                            "MCA identities through their underlying adapter while keeping encounter safety active.")
                    .define("crewCharacters", true);
            ambushFriendlySocial = builder
                    .comment("Social interaction policy for friendly/neutral AMBUSH crew while on duty.",
                            "IDLE_ONLY: allow safe brief dialogue when idle and permitted by native role.",
                            "NATIVE_ONLY: keep clicks native while on duty (encounter safety stays active).")
                    .defineEnum("friendlySocial", AmbushSocialMode.IDLE_ONLY);
            ambushDutyAppearance = builder
                    .comment("Visual presentation for AMBUSH crew while on active encounter duty.",
                            "NATIVE: keep native models, seats, and deck interpolation while on duty.",
                            "ADAPTER: allow tested adapter MCA appearance.")
                    .defineEnum("dutyAppearance", AmbushDutyAppearance.NATIVE);
            ambushReleasedSettlement = builder
                    .comment("Settlement policy for eligible surviving AMBUSH visitors after confirmed release.",
                            "EXISTING_RULES: allow existing Mob Compat settlement rules after release.",
                            "NEVER: never permit released AMBUSH encounter survivors to settle permanently.")
                    .defineEnum("releasedSettlement", AmbushReleasedSettlement.EXISTING_RULES);
            ambushExcludedEncounterIds = builder
                    .comment("Exact resolved AMBUSH encounter/action IDs excluded from new social adoption",
                            "while preserving encounter safety and objective safeguards.")
                    .defineList("excludedEncounterIds", List.of(), entry -> entry instanceof String);
            builder.pop();

            builder.comment("Tensura: Reincarnated (mod id 'tensura', NeoForge 1.21.1).",
                            "Bridges verified settlement civilians, artisans, merchants, defenders, and travelers",
                            "while respecting native reputation, work controls, naming, evolution, and exclusions.")
                    .push("tensura");
            tensuraMcaCharacters = builder
                    .comment("Create persistent MCA identities for eligible Tensura settlement NPCs.")
                    .define("mcaCharacters", true);
            tensuraMcaInteraction = builder
                    .comment("Route plain empty-hand clicks on eligible peaceful Tensura NPCs to MCA while",
                            "preserving native naming, potions, tools, and trading.")
                    .define("mcaInteraction", true);
            useTensuraMcaAppearance = builder
                    .comment("Render eligible Tensura NPCs with themed MCA appearance instead of native",
                            "models/equipment/animations. Off keeps native Tensura visuals by default.")
                    .define("useTensuraMcaAppearance", false);
            tensuraCivilianCharacters = builder
                    .comment("Allow stable adult Tensura civilians and artisans as MCA characters.")
                    .define("civilianCharacters", true);
            tensuraMerchantCharacters = builder
                    .comment("Allow Tensura shopkeepers and specialists as MCA characters with live trade routing.")
                    .define("merchantCharacters", true);
            tensuraDefenderCharacters = builder
                    .comment("Allow Tensura settlement defenders and guards as MCA characters.")
                    .define("defenderCharacters", true);
            tensuraVisitorCharacters = builder
                    .comment("Allow itinerant Tensura travelers as visitor MCA characters.")
                    .define("visitorCharacters", true);
            tensuraOwnedCharacters = builder
                    .comment("Opt-in: allow permanent named/tamed Tensura subordinates with a verified owner",
                            "under restricted native social rules. Never transfers ownership via hearts.")
                    .define("ownedCharacters", false);
            tensuraAnimalRecognition = builder
                    .comment("Classify verified Tensura mounts, livestock, and pets for MCA chore and mount safety.")
                    .define("animalRecognition", true);
            tensuraRomance = builder
                    .comment("Permit MCA romance and marriage for eligible permanent adult Tensura residents",
                            "when age, reputation, and permanence gates pass.")
                    .define("romance", true);
            tensuraParenting = builder
                    .comment("Permit MCA parenting for married Tensura residents. Off by default.")
                    .define("parenting", false);
            tensuraExcludedEntityTypes = builder
                    .comment("Exact Tensura entity type IDs excluded from MCA character adoption.")
                    .defineList("excludedEntityTypes", List.of(), entry -> entry instanceof String);
            builder.pop();

            builder.comment("Safe settlement starting locations in MCA Destiny.",
                            "Curates verified settlement providers, deduplicates native/auto-discovered starts,",
                            "locates safe landings cooperatively within a 2ms/tick budget, and enforces faction",
                            "citizenship before arrival.")
                    .push("settlement_starts");
            settlementStartsMode = builder
                    .comment("CURATED: add tested built-in settlements and valid datapack rules, and protect known starts.",
                            "ALLOWLIST: restrict managed additions strictly to includeProviders / includeStructures.",
                            "PROTECT_EXISTING: add no new starts, but guard known native/manual/auto-discovered starts.")
                    .defineEnum("mode", SettlementStartMode.CURATED);
            settlementStartsIncludeProviders = builder
                    .comment("Optional provider mod IDs to include. Empty = unrestricted in CURATED mode.")
                    .defineList("includeProviders", List.of(), entry -> entry instanceof String);
            settlementStartsExcludeProviders = builder
                    .comment("Provider mod IDs excluded from managed Destiny starts. Wins over includeProviders.")
                    .defineList("excludeProviders", List.of(), entry -> entry instanceof String);
            settlementStartsIncludeStructures = builder
                    .comment("Optional exact structure IDs to include. Empty = unrestricted in CURATED mode.")
                    .defineList("includeStructures", List.of(), entry -> entry instanceof String);
            settlementStartsExcludeStructures = builder
                    .comment("Exact structure IDs excluded from managed Destiny starts. Wins over includeStructures.")
                    .defineList("excludeStructures", List.of(), entry -> entry instanceof String);
            settlementStartsShowUnavailable = builder
                    .comment("Show disabled or ineligible managed settlements in Destiny with their refusal reason.")
                    .define("showUnavailable", false);
            settlementStartsAllowUnderwater = builder
                    .comment("Opt-in: allow underwater-only settlement arrivals when survivability is verified.")
                    .define("allowUnderwater", false);
            settlementStartsRandomFactionStarts = builder
                    .comment("Opt-in: allow citizenship-granting faction settlements in random selection",
                            "(still requires explicit player confirmation before joining).")
                    .define("randomFactionStarts", false);
            settlementStartsSearchRadiusChunks = builder
                    .comment("Maximum search radius in chunks around origin (1..512). Default 96.")
                    .defineInRange("searchRadiusChunks", 96, 1, 512);
            settlementStartsMaxCandidates = builder
                    .comment("Maximum candidate structure placements inspected per search (1..32). Default 8.")
                    .defineInRange("maxCandidates", 8, 1, 32);
            settlementStartsMaxConcurrentSearches = builder
                    .comment("Maximum concurrent settlement searches across the server (1..4). Default 2.")
                    .defineInRange("maxConcurrentSearches", 2, 1, 4);
            settlementStartsSearchTimeoutTicks = builder
                    .comment("Timeout in server ticks for one cooperative settlement search (40..2400). Default 400.")
                    .defineInRange("searchTimeoutTicks", 400, 40, 2400);
            settlementStartsSessionTimeoutTicks = builder
                    .comment("Lifetime in server ticks of a Destiny start offer session (600..24000). Default 6000.")
                    .defineInRange("sessionTimeoutTicks", 6000, 600, 24000);
            settlementStartsAllowNewChunks = builder
                    .comment("Allow loading/generating new chunks during bounded settlement lookup.",
                            "Off restricts lookups strictly to already-generated terrain.")
                    .define("allowNewChunks", true);
            settlementStartsOnFailure = builder
                    .comment("Behavior if no safe landing can be found within bounds.",
                            "CHOOSE_AGAIN: stay in the Destiny picker to retry or pick another settlement.",
                            "SAFE_DEFAULT: offer a verified safe, non-granting fallback with explanation.")
                    .defineEnum("onFailure", SettlementFailureAction.CHOOSE_AGAIN);

            builder.comment("Valarian Conquest faction settlement start rules.").push("valarian");
            valarianStartMode = builder
                    .comment("OFFER_CITIZENSHIP: offer ordinary starter citizenship once on confirmed first start.",
                            "MEMBERS_ONLY: allow starting only if the player is already a verified citizen.",
                            "DISABLED: exclude managed Valarian faction starts while blocking unsafe entry.")
                    .defineEnum("mode", ValarianStartMode.OFFER_CITIZENSHIP);
            valarianStartCost = builder
                    .comment("FREE_START: waive the audited entry scroll price (25 Gold Ingots) on first start.",
                            "NATIVE_COST: require and deduct the verified native item cost before joining.")
                    .defineEnum("cost", ValarianStartCost.FREE_START);
            valarianStartAllowedFactions = builder
                    .comment("Approved Valarian faction team names allowed for Destiny starts (empty = all verified).")
                    .defineList("allowedFactions", List.of(), entry -> entry instanceof String);
            valarianStartDeniedFactions = builder
                    .comment("Valarian faction team names disallowed for Destiny starts. Wins over allowedFactions.")
                    .defineList("deniedFactions", List.of(), entry -> entry instanceof String);
            valarianStartArrivalGuardTicks = builder
                    .comment("Optional per-player, same-faction arrival targeting safeguard in ticks (0..100).",
                            "Default 0 (disabled): Valarian scoreboard membership is committed and verified",
                            "before teleport so soldiers and archers never target the newcomer on tick 0.")
                    .defineInRange("arrivalGuardTicks", 0, 0, 100);
            builder.pop();
            builder.pop();
        }
    }
}
