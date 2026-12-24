# MCA: Mob Compatibility - NeoForge 1.21.1 Mod

## Orientation
Registration inventory and package layout live in `MODMAP.md` (hand-maintained here:
`.mcmod-tools/modmap.py` understands only Forge build files and reports this project's loader and
mappings as unknown). Read that instead of crawling `src/`.
`docs/PORTING.md` records how the NeoForge build differs from the Forge one, and why.

This mod registers **no** blocks, items, or entities. It is a classification/compat layer that
teaches MCA Reborn to recognise modded animals, mounts, livestock and guards, and makes Guard
Villagers' guards, Villager Recruits' recruits (0.3.1), vanilla Pillagers, Witches and Wandering Traders
(0.3.1, built in) and Illagers (0.3.2, built in) MCA characters: the native NPC is the body (the *actor*), a real hidden MCA
villager is the person (the *identity*). The Villager Workers adapter exists here in parity with the
Forge build but reports itself unavailable: Workers has no NeoForge 1.21.1 build. Design and contracts:
`docs/NATIVE_CHARACTER_COMPATIBILITY.md`.

## Quick Reference
- **Mod ID**: `mcamobcompat`
- **Package**: `dev.otectus.mcamobcompat`
- **MC / Loader / Java**: see `gradle.properties`; Java 21 toolchain and ModDevGradle, set in `build.gradle`
- **Mappings**: official

Version numbers live only in `gradle.properties`; `processResources` expands them into
`neoforge.mods.toml`. Never hard-code one elsewhere, this file included.

## Build
- `./gradlew compileJava` - compile only, the normal iteration loop
- `./gradlew build` - full build; runs `checkJarContents` and `verifyProductionJar` (no reobfuscation on
  NeoForge), output `build/libs/mcamobcompat-neoforge-<version>+1.21.1.jar`
- `./gradlew check` - JUnit tests, including `NoOptionalModStaticLinkTest`
- `./gradlew installMod -PmodsDir=<dir>` - copy the verified jar into a mods folder
  (falls back to `$MCAMOBCOMPAT_MODS_DIR`)
- `./gradlew runGameTestServer` - GameTests on a real server with MCA 7.7 and Guard Villagers;
  `-PwithSwem`, `-PwithIcy`, `-PwithAlex`, `-PwithGolems` add those mods and their suites, and
  `-PwithAlexContinued` / `-PwithIcy116` swap in Alex's Mobs Continued / Icy's Better Horses 1.1.6.
  `-PwithCrime -PcrimeJar=<path>` loads a built NeoForge MCA: Crime jar and runs the
  `mcamobcompat_crime` suite (MCA: Crime needs GeckoLib, which `-PwithCrime` adds). `-PwithRecruits`
  (0.3.1) runs `mcamobcompat_recruits` with Villager Recruits' NeoForge 1.21.1 build, and with `-PwithCrime`
  also `mcamobcompat_crime_recruits`; `-PwithWorkers` is refused: that suite runs on the Forge build
  only. `-PwithSeaDwellers` (0.3.5) runs `mcamobcompat_seadwellers` against Realm RPG: Sea Dwellers Remastered (`seadwellers`, plus GeckoLib). `-PwithVinery` (0.3.5) runs `mcamobcompat_vinery` against [Let's Do] Vinery (`vinery`, plus Architectury), and `-PvineryRestartPhase=save|verify|stageLegacy|verifyLegacy` runs `mcamobcompat_vinery_restart` across JVM restarts. `-PwithIrons` and `-PwithGoety` test Iron's Spells/Artifice and Goety; `-PwithRibbits`, `-PwithGuardRibbits`, `-PwithKobolds`, `-PwithDwarfs`, `-PwithGoblins`, and `-PwithAll038` (0.3.8) run the 5 species integration suites. The Pillager and trader
  suite, `mcamobcompat_vanilla`, runs every time; `-PmcaOnly` runs it alone, without Guard Villagers.
  Fails unless
  `run-gametest/logs/latest.log` reports every required test passed, because the server exits
  cleanly even when mod loading fails.
- `./gradlew runtimeProbeJar` - the opt-in production validation driver, never shipped
- `python3 scripts/parity.py` - checks this repository against the Forge one (see below)

## Structure
```
.api            public extension surface: MobCompatibilityAPI, ClassificationProvider, MobRole, GuardIdentity
.api.event      NeoForge-bus events: CharacterInteractEvent (a plain click on any character's actor; GuardInteractEvent
                extends it), CharacterIdentityCreatedEvent (any new person), GuardIdentityCreatedEvent, GuardHeartsChangedEvent
.bridge         character store and identity lifecycle: GuardIdentityData (schema 5 records, journal), GuardIdentityStore,
                GuardIdentityView, GuardNames, GuardInteractions (native-click replays with the crouch set), GuardProxy (hidden MCA villager
                lifecycle, hide/reveal), GuardProxySync (per-tick mirroring), ProxyEffects
.character      the adapter layer, loader-neutral: NativeCharacterAdapter(s) (selection order Workers, Recruits,
                Pillager, Witch, Wandering Trader, the Illager adapters, Guard Villagers), CharacterTransitions (enlist, civilian return, promotion bracket, recovery),
                TransitionRecovery (pure), CharacterCommandRouter (MCA orders to native orders), CharacterSync,
                McaEditorBridge + EditorPatchPolicy (editor sessions and payload rebuild), RecruitsConversions,
                the state/origin/stage/capability enums and the config enums
.classification caches, provider registry, tag-driven classifier, TamedMountProvider, OwnedAnimalProvider
.client         Dist.CLIENT only: ClientProxyPairs (the client's exact associations), CharacterRenderHandler
                (draws an actor as its MCA person; cancels a hidden identity's render; portraits),
                CharacterRenderViews (detached MCA render views, bounded cache), NativePoseAdapter (actor pose onto a view,
                a rider facing with its mount), AnimationBridge (Better Mob Combat - Reimagined: state lease and
                MCA model alignment), CharacterSoundHandler and CharacterVoices (MCA voices, `[voices]`),
                TownsteadRenderBridge, NativeRenderTypes (the client's `nativeRenderTypes`),
                AquaticRenderLayer and AquaticRenderSetup (0.3.5: original aquatic gill/scale/fin/glow layers),
                SpeciesRenderState and SpeciesRenderLayer (0.3.8: themed 3D species geometry, scales, deterministic variants)
.combat         loader-neutral NPC-versus-NPC rules: CombatPolicy (pure crossfire decision, `[combat]`), CombatRelations
                (who is whose ally or enemy), VillageDefender (an adapter's village-defence contract)
.command        /mcamobcompat command; CharacterCommands (`characters` for operators, `character` for players)

.hook           Hooks (13 contracts, armed & skipped state), HookPlugin (skips absent targets, counts injected call sites)
.hook.mixin     10 optional Mixin classes: McaEditorSaveHook, McaCommandHook, McaDialogueHook (dialogue requests, and MCA's
                answer list: mca.dialogue_answers), RecruitsConversionHook, McaModelAnimationHook (client only:
                MCA's villager models under combat animations), McaCombatTaskHook (MCA's melee task to
                Better Mob Combat, in parity: the unaudited NeoForge fork, Better Mob Combat Neo 1.3.4, lacks
                `setDelayedUpswing`, so the bridge switches itself off there with one warning), McaProxyHurtHook
                (0.3.4: MCA's villager hurt, so a hidden person takes only this mod's relay before MCA reacts),
                McaTraderConstraintHook (0.3.5: MCA's constraint matching, so the person of an actor with a shop
                shows MCA's Trade button: mca.trader_constraint), EntityRenderHook (0.3.6, client only:
                EntityRenderDispatcher#render for non-LivingEntityRenderer bridged characters such as GeckoLib
                casters: minecraft.entity_render), McaScreenButtonHook (0.3.8, client only: MCA's MCAScreens#getScreen,
                so a bridged person's main page gains the Other button that opens the actor's native controls through
                MCA's own command: mca.other_button; client/OtherButton)
.event          NeoForge-bus handlers: reload, conversion guard and recruit, village defence (GuardDefenseHandler) and
                GuardAlerts (each adapter's defenders, by its own VillageDefender), chore safety,
                GuardBridgeHandler (the interaction router), GuardProxyHandler (proxy lifecycle and redirects),
                GuardDamageRelayHandler (hurt/death relay), ProxySpawnHandler, ProxyShapeHandler, MountPolicyHandler,
                ServerLifecycleHandler (clears static state on server stop)
.integration    one IntegrationModule subclass per optional mod, in a per-mod subpackage; guardvillagers also holds
                GuardReflection, GuardVariants and GuardVillagersAdapter, icysbetterhorses holds IcyReflection,
                recruits holds RecruitsBinding, RecruitsAdapter, RecruitsPolicy (pure: stance, defence, add-on targets,
                departures) and RecruitsEvents, workers holds WorkersBinding,
                WorkersAdapter and WorkersChunkTickets (a no-op here); seadwellers holds SeaDwellerRole, SeaDwellersReflection
                (`DATA_variant`/`DATA_barter`), SeaDwellersModule, SeaDwellersAdapter and SeaDwellersEventHandler (0.3.5); vinery holds VineryModule; vanilla holds the built-in Pillager,
                Witch, Wandering Trader and Illager adapters (VanillaCharacterAdapter, PillagerAdapter, WitchAdapter,
                WanderingTraderAdapter, IllagerAdapter, IronsWizardAdapter, GoetyActorState, VanillaPolicy, VanillaDepartures);
                ribbits, guardribbits, kobolds, dwarfstyranny, and goblins hold the five 0.3.8 species integrations
                (RibbitsAdapter, GuardRibbitsAdapter, KoboldsAdapter + KoboldsEventHandler, DwarfsTyrannyAdapter,
                GoblinsTyrannyAdapter + GoblinsEffectHelper); PlatformArtifacts says which native mods this loader verifies
                (here: Guard Villagers, Villager Recruits, Sea Dwellers, Vinery, Ribbits, Guard Ribbits, Kobolds!, Dwarf's Tyranny, and Goblin's Tyranny)
.mca            McaEntities (knows MCA entity ids), McaBinding (reflective layer), McaMemories (MCA memories by registry id)
.mount          MountPolicy and its decision, refusal and policy types
.network        ProxyPairs: the mcamobcompat:proxy_pair and proxy_policy payloads (registrar version "3")
.threat         ThreatPolicy (pure decision), ThreatAssessor, ThreatHandler (creeper awareness)
.util           ConfigAccess, ModIds
```
The `client` package controls rendering only: hidden identities, and actors drawn as their MCA
persons. Its one option is the CLIENT spec's `[rendering] mcaAppearance`. GameTests live in a separate
`gameTest` source set and test mod, `mcamobcompat_tests`, one `@GameTestHolder` namespace per optional
mod (`CharacterGameTests` is in the core namespace; the `mcamobcompat_workers` suite exists here for
parity and is never enabled).

## Key Dependencies
- MCA Reborn and every optional mod - **runtime only**, for dev runs and GameTests. Never compile
  deps. Pinned in `gradle.properties` (Modrinth version ids; CurseForge file ids for SWEM and Player
  Animator) and fetched on demand; no local `libs/` is needed and nothing is remapped, since NeoForge
  1.21.1 runs on official names. Villager Recruits' audited jar also reaches the unit tests as a raw file
  (`nativeModProbe`) for `RecruitsBindingProbeTest`; `WorkersBindingProbeTest` skips here, having no build to probe.

## Conventions
- No `DeferredRegister`. Mod bus is used only for `FMLCommonSetupEvent`, the three `ModConfigEvent`s
  and `RegisterPayloadHandlersEvent`, via manual `addListener` calls in `McaMobCompat`'s injected
  constructor `(IEventBus, ModContainer)`.
- NeoForge-bus handlers are `@EventBusSubscriber` classes with static `@SubscribeEvent` methods.
- Config is `ModConfigSpec` with three specs in `McaMobCompatConfig`: COMMON (module toggles, now
  including `recruits` and `workers`), SERVER (all gameplay tuning, so it is world-owned) and CLIENT
  (`[rendering] mcaAppearance` and `nativeRenderTypes`; it may only ever fall back to a native renderer). Add gameplay
  options to SERVER. Current `[guard_villagers]` options: `blockGuardConversion`, `protectMcaVillagers`,
  `preventGuardFriendlyFire`, `retaliateAgainstPlayers`, `guardHelpRange`, `maxGuardsAlerted`,
  `treatGuardsAsMcaGuards` (bridges a guard to an MCA identity at all), `guardMcaInteraction`
  (plain click, standing or crouching, opens MCA's own screen through the hidden proxy, whose
  Other button opens Guard Villagers' inventory; off means stock gestures and no proxy), `recruitMcaVillagersAsGuards` (crouch-click
  with a weapon recruits an MCA villager instead of blocking the conversion), `guardRecruitmentMode`
  (`NATIVE_GUARD`: enlist as a real guard, the default; `MCA_PROFESSION`: the 0.2 profession in place),
  `guardAppearance`, `guardShowNameTag`, `followAddonTargets` (an attack target an addon set on the
  hidden proxy is pushed up to the guard; how MCA: Crime's pursuit reaches a bridged guard), and from 0.3.4
  `guardFollowWithoutHero` (a following guard is walked to its player even without Hero of the Village).
  `[recruits]`: `mcaCharacters`, `mcaInteraction`, `appearance`, `villagerConversion`,
  `lawEnforcement`, and from 0.3.1 `followAddonTargets`, `protectMcaVillagers`, `retaliateAgainstPlayers`,
  `[workers]`: `mcaCharacters`, `mcaInteraction`, `appearance`, `preventFriendlyFire`, `showNameTag` (the section exists for parity and
  does nothing here). `[pillagers]`: `enabled`, `appearance`. `[witches]`: `enabled`, `appearance`, `includeSpecialMobs`.
  `[illagers]` (0.3.2): `enabled`, `appearance`, `vindicators`, `evokers`, `illusioners`, `illagerInvasion`,
  `savageAndRavage`, `itTakesAPillage`, `friendsAndFoes`, `enchantWithMob`, `illageAndSpillage`, `ironsSpellbooks`, `ironsArtifice`, `goety`,
  `otherModdedIllagers`, `autoDetectModdedIllagers`, and from 0.3.4 `archetypeOutfits` (each kind of Illager
  dressed for its kind: `integration/vanilla/IllagerOutfit`). `[wandering_traders]`:
  `enabled`, `appearance`, `allowSettlement`, `includeVinery`. `[sea_dwellers]` (0.3.5): `mcaCharacters`, `mcaInteraction`,
  `useAquaticMcaAppearance` (default `false`), `blockVillagerConversion`, `showNameTag`. `[irons_spellbooks]` (0.3.6): `wizardMerchants`, `appearance`. `[ribbits]`, `[guard_ribbits]`, `[kobolds]`, `[dwarfs_tyranny]`, `[goblins_tyranny]` (0.3.8): `mcaCharacters` (default `true`), `use*McaAppearance` (default `false`), `showNameTag` (default `false`), supporting all four behavior×appearance combinations including visual-only mode. `[characters]`: `editorPermission`, `editorAdminPermissionLevel`,
  `editorSessionMinutes`, `playerEnlistment`, `playerCivilianReturn`, `forwardMcaCommands`,
  `holdDuringInteraction`, `roleOutfits`, `roleDialogue`. `[carry_on]`: `carryCharacters`. Other sections: `[chores]` (hunting restraint, five options), `[threats]` (creeper
  awareness, five options), `[mounts] npcRidingPolicy`, `[combat]` (`protectAlliedFire`,
  `protectNeutralCivilians`), and the per-mod recognitions `[swem]`, `[genetic_animals]`,
  `[dragn_livestock]`, `[icys_better_horses]`, `[alexs_mobs]`. COMMON `[modules]` also includes `seaDwellers`, `vinery`, `ribbits`, `guardRibbits`, `kobolds`, `dwarfsTyranny`, `goblinsTyranny`, `carryOn`,
  `townstead` and `betterMobCombat`; CLIENT `[rendering]` also includes `animationBridge`, `roleOutfits`,
  `townsteadLayers`, `townsteadScale` and `townsteadLivery`, and CLIENT `[voices]` holds `mcaVoices` and one
  switch per kind of character (including `ironsWizards`, `seaDwellers`, `ribbits`, `guardRibbits`, `kobolds`, `dwarfsTyranny`, and `goblinsTyranny`). Also `MobCompatibilityAPI` exposes `isProxy`, `isIsolatedProxy`, `PROXY_TAG`, and `HOSTILE_TAG`.
- **A guard's behaviours go through the actor's adapter**, so each mod's characters follow their own rules
  and options: village defence (`villageDefender()`, which `GuardAlerts` asks), being defended as a civilian
  (`defendedAsCivilian`), the friendly-fire veto (`vetoesVillagerTarget`), MCA: Crime's restraint
  (`holdForRestraint`), add-on targets (`acceptsAddonTarget`), the nameplate (`showsNameTag`) and a shop
  (`tradesNatively`, `openNativeTrade`). A recruit or worker never reads a `[guard_villagers]` option. A
  worker is a civilian: it has no defender and is defended.
- GameTests never call `ModConfigSpec.ConfigValue.set()`: it writes the file, and the file
  watcher's reload races later reads. They use `ConfigAccess.override(value, replacement, body)`,
  a thread-local override every `ConfigAccess` read honours. A control batch that needs an option
  changed across many ticks (an unbridged raid) pins it with `ConfigAccess.pin` in its `@BeforeBatch`
  and `unpin`s it in its `@AfterBatch`; such a batch runs alone.
- Classification data is datapack tags under `data/mcamobcompat/tags/entity_type/` (singular on
  1.21.1); see `DATAPACK.md`. The tag files are byte-identical to the Forge build's.
  Reload is vanilla `TagsUpdatedEvent`, consumed by `ClassificationReloadHandler` to invalidate caches.
  There is no custom reload listener.
- This mod is required on both sides: the `mcamobcompat:proxy_pair` payload is registered as
  required, so a client without it is refused at login.
- Character records are stored in `SavedData` in the overworld's `DimensionDataStorage` under
  the key `mcamobcompat_guard_identities` (schema version 5, migrated automatically from 1, 2 and 3 as
  `MIGRATED_GUARD_BRIDGE` records, with each version-2 record kept under `LegacyV2`; 5 only adds a
  departed character's cause, time and archive, so a schema 4 file loads unchanged). Records are keyed
  by actor UUID and indexed by identity UUID; the identity's UUID is the canonical character UUID.
  Every change of body is a journaled transition (`PREPARED` → `ACTOR_READY` →
  `ASSOCIATION_COMMITTED` → `CLEANED`, or `ROLLED_BACK`), stamped on both entities
  (`mcamobcompat:tx`, `mcamobcompat:generation`); recovery rolls forward, never re-rolls, and never
  refunds or restores inventories on its own. Hearts are two ledgers: `Hearts`, the last MCA
  snapshot, and `PendingHearts`, deltas not yet applied to MCA; never add a delta to both. A newer
  schema loads read-only; conflicting links are quarantined, never relinked.
  The store is world-scoped (one per world, not per dimension) because a guard UUID is global and
  must survive portal travel.
- **Hidden-proxy architecture.** Every bridged actor whose adapter opens MCA's screen is paired
  with a real, hidden `mca:*_villager` (profession `mca:guard` for a guard, adopted or enlisted):
  invisible, `NoAI`, silent, weightless, unable to pick up loot, and pinned to the actor's position
  every tick by `GuardProxySync`. The actor keeps its own combat AI, hitbox and inventory; the proxy carries MCA's name, personality,
  memories/hearts, family tree and residency, and receives every MCA interaction. MCA re-dresses a villager
  whose profession changes, so a profession this mod sets on a person who already exists (a role's
  projection, its reassertion, the way home) goes through `McaBinding.keepingClothes`; only a new person
  is dressed by MCA for its role. The link is
  persistent-data on both sides — `mcamobcompat:proxy` on the guard, `mcamobcompat:guard` on the
  proxy — plus a scoreboard tag `mcamobcompat_proxy` on every proxy for operator selectors, and
  `mcamobcompat_hostile` on a hostile character's person (0.3.4), which MCA: Conversations reads (from 1.8.5)
  to keep a raider's person out of its greetings and chat. Proxies
  are created only through `GuardProxy.create`, from the guard's own tick (with a grace period),
  never on `EntityJoinLevelEvent`, to avoid spawning a duplicate on chunk load. Creation goes
  through `EventHooks.finalizeMobSpawn` and is rolled back, family-tree node included, if
  anything rejects it. **Nothing deletes a proxy on a timer**: an unresolved partner may only be
  unloaded. The proxy's hitbox is nested inside the guard's (`ProxyShapeHandler`, which carries the eye height over
  explicitly, since on 1.21.1 it is part of `EntityDimensions`), so hits land on the guard natively; guard death is relayed only once confirmed at the end of the server tick.
- MCA's brain memories are reached by registry id through vanilla `Brain` (`McaMemories`:
  `mca:player_following_memory`, `mca:nearest_guard_enemy`), never by reflection. Check
  `McaMemories.registers` before any access: `Brain.getMemory` throws for an unregistered memory.
- Creeper awareness writes only memories MCA already reads (`NEAREST_HOSTILE`, `WALK_TARGET`,
  `mca:nearest_guard_enemy`); it adds no goal or task, and never touches golems, creepers or gamerules.
- Mount refusals go through `MountPolicy`: the `player_only_mounts` tag plus `MountRefusal`s that
  integrations register. `MountPolicyHandler` cancels `EntityMountEvent` under `REFUSE`.
- Guard Villagers has no API. Its guard is driven only by reflection **by method name** on the
  guard's runtime class, in `GuardReflection` (`setFollowing`, `setPatrolling`, `setPatrolPos`,
  `setOwnerId`, and `getGuardVariant` on 1.20.1 or `getVariant` on 1.21.1, each bound by its whole
  signature) — never by naming its class, so both `checkJarContents` and
  `NoOptionalModStaticLinkTest` stay green. This is safe only because those are Guard Villagers' own
  member names, not ones inherited from Minecraft (which are SRG-mangled on Forge).
- The client knows exactly which entity is a proxy: the server sends each pair over the
  `mcamobcompat:proxy_pair` channel (`network/ProxyPairs`) on start tracking, on link and removal,
  and when runtime ids change. `ClientProxyPairs` keeps a bounded per-level map keyed by UUID and
  runtime id. On the client `GuardProxy.isProxy` and `nearbyGuardOf` answer from that map; there is
  no flag heuristic. The pair also carries the character UUID, dimension, association generation
  (an older message never replaces a newer one), appearance revision and capabilities. Protocol 3
  (0.3.1) adds a policy message: the server's per-adapter bridging, routing and appearance choices,
  sent at login and on config change, authoritative over a client's own module settings.
  `CharacterRenderHandler` cancels a paired proxy's render always; between the level stages
  `AFTER_SKY` and `AFTER_ENTITIES` an actor drawn as MCA is drawn through MCA's own renderer on a
  detached render view in the actor's pose, and outside the world, with a screen open, a portrait of
  the identity draws the person (MCAConversations' dialogue frame, MCAQuests' quest menu). A failing
  MCA renderer falls back to the native one per actor type, logged once. `RenderFrameEvent.Pre/Post`
  reset the in-world flag each frame.
- Guard Villagers' conversion runs on **both** logical sides, so `ConversionGuardHandler` must cancel
  before any client-side early return. Moving the client return above the cancel makes the
  recruiting player's villager invisible -- which is exactly what 2.0 shipped, and what the runtime
  probe's recruit scenario reproduces.
- Forge-to-NeoForge event mapping used throughout: `LivingTickEvent` -> `EntityTickEvent.Pre`;
  `LivingAttackEvent` -> `LivingIncomingDamageEvent`; Forge's `LivingDamageEvent` -> `LivingDamageEvent.Post`
  to observe the final amount, `.Pre` to set it; `LivingHurtEvent` -> `LivingDamageEvent.Pre`;
  `ServerTickEvent` END -> `ServerTickEvent.Post`; `ProjectileImpactEvent` `SKIP_ENTITY` -> `setCanceled(true)`.
- **No access transformers, and Mixin only for the optional hooks** in `hook.mixin`: `@Pseudo`,
  string-targeted, `remap = false`, `require = 0`, in `mcamobcompat.mixins.json` (`"required": false`,
  no refmap, `JAVA_21`), declared in `neoforge.mods.toml` under `[[mixins]]`. `HookPlugin` skips a
  target the owning jar lacks (through NeoForge's `LoadingModList`) and counts injected call sites;
  every feature that depends on a hook checks `Hooks.armed` and refuses safely when it is not. MCA's
  NeoForge editor request is a record handled by `handleServer(ServerPlayer)`; the same hook class
  names that and Forge's `receive`, so it stays byte-identical. NeoForge loads MCA's payload classes
  late, so setup loads that one class (`McaBinding.loadEditorRequestClass`) before reporting hooks.
- **Never import a class from MCA or an optional mod.** Detect with `ModList.get().isLoaded(...)`
  during `FMLCommonSetupEvent.enqueueWork`; refer to their content by registry-id string or `TagKey`.
  `checkJarContents` and `NoOptionalModStaticLinkTest` fail the build if this rule is broken.
  **Exception:** fifteen exact classes in `NoOptionalModStaticLinkTest.DOTTED_ALLOWLIST` / `checkJarContents` may name a foreign root as dot-form string literals, for reflection or as
  a Mixin target, each for its own roots only: `mca/McaBinding` and `hook/mixin/` `McaEditorSaveHook`,
  `McaCommandHook`, `McaDialogueHook`, `McaModelAnimationHook`, `McaCombatTaskHook`, `McaProxyHurtHook`,
  `McaScreenButtonHook` and `McaTraderConstraintHook` (MCA's three roots);
  `integration/recruits/RecruitsBinding` and `hook/mixin/RecruitsConversionHook` (`com.talhanation.recruits`);
  `integration/workers/WorkersBinding` (`com.talhanation.workers`); `client/TownsteadRenderBridge`
  (`com.aetherianartificer.townstead`); `client/AnimationBridge` (`bmc_re.better_mob_combat`, `dev.kosmx.playerAnim`);
  and `integration/bettermobcombat/BetterMobCombatBridge` (`me.Thelnfamous1.bettermobcombat`, `net.bettercombat`).
  (`EntityRenderHook` targets vanilla `EntityRenderDispatcher`, so it needs no foreign root.)
  Both build-time guards hold the same allowlist, matched exactly by class file name so it cannot
  widen silently, and fail on an allowlisted class that disappears. The no-static-import rule itself
  is unchanged.
  The bridge never references a Guard Villagers class; it detects the module and config option via
  `ModIntegrations` and reaches guard-only state through `GuardReflection` by method name. Icy's
  Better Horses is reached the same way, through `IcyReflection` and its own `bh_*` member names. The five
  0.3.8 species integrations (`ribbits`, `guardribbits`, `kobolds`, `dwarfstyranny`, `goblins`, tested under
  `-PwithRibbits`, `-PwithGuardRibbits`, `-PwithKobolds`, `-PwithDwarfs`, `-PwithGoblins`, `-PwithAll038`)
  use zero upstream imports, use dynamic trait getters for unified NeoForge `4.0.3` `kobolds:kobold`, keep
  `goblins_tyranny` internals in package `goblins` with `"message.mcamobcompat.goblins.*"` keys for strict
  string-scan isolation, and ship 26 64×64 entity textures plus 25 clothing pools (`100` variants).
  Alex's Mobs needs no reflection at all.

## Parity with the Forge build
This mod ships from two repositories: this NeoForge 1.21.1 one and the Forge 1.20.1 original at
`../../MCAMobCompatibility` (branch `main`). They are one mod: same
version, features, config keys and defaults, commands, tags, lang keys, API and tests, differing only
where the loader or Minecraft version forces it.
- Make every behaviour change on **both** sides, then run `python3 scripts/parity.py` (identical in
  both repositories). It fails when a file exists on one side only, when a loader-neutral file is no
  longer byte-identical, or when a loader-specific file changed on one side only. After porting a
  change to both, `python3 scripts/parity.py --write` records it in `parity-manifest.txt` (identical
  in both).
- Keep files loader-neutral wherever possible: vanilla `BuiltInRegistries`/`Registries` rather than
  loader registries, `McaMobCompat.location(ns, path)` and `McaMobCompat.id(path)` rather than a
  `ResourceLocation` constructor, and `McaMobCompat.post(event)` to post this mod's events.
- `src/runtimeProbe` is an opt-in production validation driver (`runtimeProbeJar`), never in the
  release jar; `scripts/validation/launch_client.py` launches an installer-created client for it and
  `scripts/validation/run_scenario.py` runs one production scenario (two clients, Guard Villagers
  only, single player, minimal, missing mod, the MCA family); both are the same scripts on both loaders.
- `integration/PlatformArtifacts` is deliberately a pair: it lists the native mods each loader has an
  audited build of. Villager Recruits has one on both (since 0.3.1 on NeoForge 1.21.1, its 1.15.2).
  Villager Workers has no NeoForge 1.21.1 build, so there its adapter reports itself unavailable; its
  code, config keys and tests still exist on both sides, and `-PwithWorkers` is refused on NeoForge.

## Terminology
- `MobRole` is the semantic role enum; named to avoid colliding with vanilla `MobCategory`
  (the spawn-group enum). Its constants double as the datapack tag names.
