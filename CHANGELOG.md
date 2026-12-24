# Changelog

## 0.4.5

- **Added: Safe Settlement Starts through MCA Destiny & Valarian Conquest Citizenship (`destiny/`, `ValarianMembershipProvider`, `McaDestinyServerHook`, `McaDestinyClientHook`, `DestinyOfferClient`, `DestinyMenuLayout`, `SettlementStartCoordinator`, `SettlementDestinyScreen`, `[modules] settlementStarts`, `[settlement_starts]`, `[settlement_starts.valarian]`, protocol `5`).**
  - Integrates a curated, server-authoritative settlement catalog directly into MCA Reborn's native `DestinyScreen` across both classic (`7.6.20`–`7.7.33`) and auto-discovery (`7.7.29+` / `7.8.x`) MCA builds without modifying MCA's config files or worldgen tags—preserving MCA's default background, header, 3-column × 3-row auto-width paginated destination grid, optional multi-dimension tabs, global **Somewhere** bottom row, and native `"story"` flow.
  - Lists stock MCA Destiny destinations first in their original order (preserving global `"somewhere"` and `#tag` locations while deduplicating managed structures and filtering hard-blocked unsafe sites), followed directly by curated and datapack settlements with hover tooltips showing the providing mod, faction citizenship requirement, cost summary, and arrival hint.
  - Ships verified built-in destinations, English localization labels, and hard safety blocks across **Valarian Conquest `4.2.2`** (7 faction castles, 8 faction outposts, 3 neutral sites; 3 bandit sites blocked), **Ribbits** (deduplicating Guard Ribbits), **Kobolds!**, **Dwarf's Tyranny** (living village; undead ruin blocked), **Goblin's Tyranny** (peaceful caravan; hostile camps blocked), **Realm RPG: Sea Dwellers** (NeoForge 1.0.2; dragon lava site blocked), **Millager** (command post; trapped/ruined sites blocked), and **Tensura: Reincarnated** (NeoForge 2.0.1.5; dwarf/goblin/lizardman villages; boss caves/labyrinth/underground blocked).
  - Establishes and verifies ordinary **Valarian Conquest** faction citizenship **before** a single atomic teleport into a faction castle or outpost, rendering faction citizenship confirmation (`mcamobcompat_confirm`, `Start as a citizen of {faction}` detailing allegiance, cost `FREE_START` or `NATIVE_COST`, and the absence of military rank, Lord's coronet, or soldier ownership) and cooperative search status (`mcamobcompat_searching`) in place within MCA's Destiny screen (temporarily disabling single-player screen pause only while a cooperative structure search is in flight so integrated-server searches never stall, while retaining `SettlementDestinyScreen` as a fallback if confirmation is triggered outside MCA's screen). Preserves rival factions and unrelated external scoreboard teams, uses a cooperative bounded structure locator (`2 ms/tick` budget, temporary chunk tickets released on all exits) and safe landing evaluator, defers native Destiny consumption until completion so a failed native lookup never prematurely burns first-start eligibility, persists world-scoped consumption/recovery records (`mcamobcompat_settlement_starts`), and supports schema-1 datapack rules (`data/<namespace>/mcamobcompat/starts/<path>.json`) with fail-closed security invariants.
- **Added: Server-authoritative interaction attention for all supported bridged mobs (`InteractionAttention`, `InteractionAttentionPolicy`, `InteractionAttentionGoal`, `ConversationsAttentionBridge`, `MobAttentionHook` / `minecraft.mob_attention`, `McaCommandHook` / `mca.interaction_close`, `[characters] holdDuringInteraction`).**
  - Supported non-hostile bridged characters now stop self-directed movement, smoothly turn toward, and continuously track the interacting player for the entire duration of an active MCA interaction or **MCA: Conversations** session (including GUI holds, chat-mode conversations, and look-only typing glances via reflection, plus a short rolling proxy `LOOK_TARGET` fallback for other companion addons), while also holding controlled mounts stationary for mounted riders (such as Villager Recruits Horsemen/Nomads and Millager Lancers).
  - Uses a temporary `MOVE + LOOK` AI goal combined with an O(1)-fast-pathed `Mob#serverAiStep` hook so both properly flagged goals and unflagged third-party AI goals, Brain behaviors, and custom `MoveControl` subclasses pause cleanly without `NoAI`, attribute edits, or permanent AI mutation—keeping water floating (`FloatGoal` / `Goal.Flag.JUMP`), gravity, knockback, threat sensing (`targetSelector`), and calm-surrender `TARGET` suppression intact.
  - Excludes currently hostile mobs and immediately releases the attention lock (with a short post-damage danger lockout) on combat targeting, damage, fire/lava/freezing/suffocation/drowning, swelling creepers, approaching mobs targeting the actor, native trading, panic/avoid/fight states, or adapter-specific combat/restrained/busy states.
  - Restores normal AI cleanly on every termination path (menu close, conversation end, player disconnect, death, dimension change, out-of-range exit, actor unload/discard, live config toggle, or server stop), and cancels stale tokenless `InteractionCloseRequest` packets from prior players after a multiplayer takeover so the new player's session and attention lock are preserved.
  - **Config change:** Replaced the legacy default-off `[characters] socialPause` option (30-second recruit/worker pause) with `[characters] holdDuringInteraction = true` in `mcamobcompat-server.toml`, taking effect immediately on reload.
- **Added: Create Aeronautics: AMBUSH `1.2.0` encounter compatibility *(NeoForge 1.21.1; cleanly marked unavailable on Forge 1.20.1)* (`integration/ambush/`, `AmbushInvasionHook`, `[modules] ambush`, `[ambush]`).**
  - Resolves authoritative AMBUSH encounter, vessel, faction, real crew, seat, captive (`ambush_non_crew`/`ambush_captive`), merchant, and `ambush_mca_villager_substitute` provenance without inferring from generic tags, altitude, or seats.
  - Protects active encounter crew, captives, and objectives from premature tick-0/disarm/low-health/weapon-loss surrender, redemption, conversion, follow/stay/move orders, editor opening, Carry On pickup, social pauses, and Townstead needs while keeping native appearance by default (`dutyAppearance = "NATIVE"`), preserving opposing-fleet combat, excluding hidden MCA proxies from `AmbushInvasionState.resident` village population/supply scans, and lifting restrictions cleanly on confirmed release.
- **Added: Tensura: Reincarnated `2.0.1.5` compatibility *(NeoForge 1.21.1; cleanly marked unavailable on Forge 1.20.1)* (`integration/tensura/`, `[modules] tensura`, `[tensura]`, `[voices] tensura`).**
  - Classifies all verified base-jar humanoid and monster types dynamically at runtime (`dwarf`, `goblin`, `lizardman`, `orc`, `falmuth_knight`, `otherworlder` with dwarf settlement residents/merchants/royal guards first-class), hard-excluding bosses (`IArenaBoss`, `gazel_dwargo`, `hinata_sakaguchi`, `orc_lord`, `orc_disaster`, `charybdis`, `ifrit`, `elemental_colossus`, `akash`, etc.), named story actors, clones, summons, temporary/spiritual forms, and juveniles even in visual-only mode.
  - Preserves native shops, trade locks, `ITensuraPlayer` reputation gates (high MCA hearts never unlock hostile/restricted trades), `npcWorking` gamerule schedules, non-intrusive naming (`namesActor = false`, reading bestowed `IExistence` names without mutating Tensura progression), evolution/profession continuity, opt-in MCA visuals (`useTensuraMcaAppearance = false` default), romance/parenting gates (`parenting = false` default), semantic animal chore/mount protection (`TensuraAnimalProvider` + optional tags), and first-join coordination deferring MCA Destiny until Tensura's initial race selection finishes.
- **Added: Unified action policy & operator diagnostics (`EffectiveActionPolicy`, `CompatAndStartsCommands`).**
  - Added permission-level-2 diagnostics `/mcamobcompat compat status`, `/mcamobcompat ambush inspect [target]`, `/mcamobcompat tensura inspect [target]`, `/mcamobcompat starts list`, `/mcamobcompat starts explain <id>`, `/mcamobcompat starts probe <id>` (zero-generation dry run), `/mcamobcompat starts status <player>`, and two-step `/mcamobcompat starts reconcile <player> [confirm]`.
- **Improved: MCA Reborn `7.7.6+1.20.1` and `7.8.5+1.21.1` compatibility across villager models, editor patches, personalities, and hook ordering (`McaModelAnimationHook`, `HookPlugin`, `AnimationBridge`, `EditorPatchPolicy`, `McaEditorBridge`, `CharacterSync`, `GuardNames`, `McaBinding`, `McaDialogueHook`, `McaCommandHook`).**
  - Added MCA `7.8.1+` `VillagerPlayerModel` and `VillagerOverlayModel` animation and wear/sleeve-layer support (gating legacy `VillagerEntityBaseModelMCA`/`VillagerEntityModelMCA` hooks when `VillagerPlayerModel` is present) and post-`prepareMobModel` arm-pose re-application on the active model instance so wide/slim model swaps preserve bridged combat and surrender arm poses.
  - Extended `EditorPatchPolicy` and `CharacterSync` to allow and track MCA 7.7/7.8 `Slim`, `EyeTexture`, `EyeHeight`, and `EyeExpression` cosmetic keys, and avoided unnecessary appearance-revision bumps on no-op editor saves.
  - Switched personality rolling (`GuardNames` + `McaBinding.rollablePersonalities`) to read MCA's live `Personality` registry/enum (falling back to MCA 7.8.5's 14 active built-in personalities), eliminating retired personality IDs on newer MCA releases.
  - Raised `McaDialogueHook` and `McaCommandHook` to `@Mixin(priority = 1200)` so access and policy gates execute ahead of lower-priority companion add-on handlers at `@At("HEAD")`.
- **Fixed: Cross-mod stability, non-disposable orphan protection, rendering/vitals parity, and server memory/disk hygiene (`CharacterDepartures`, `GuardProxyHandler`, `GuardDamageRelayHandler`, `UndeadVisualBridge`, `SummonedZombieVillagerHandler`, `ProxySpawnHandler`, `CharacterRenderHandler`, `EntityVitalsMirror`, `GuardIdentityData`, `GuardProxySync`).**
  - Hardened automatic orphan retirement (`CharacterDepartures.canRetireConfirmedOrphan` / `isPersonDisposable`) so disowned or enlisted helper villagers carrying player hearts, inventory, family history, or a civilian snapshot are preserved instead of discarded, with one-shot session logging.
  - Scoped refused-proxy melee follow-up suppression (`GuardDamageRelayHandler.RefusedMelee`) to the refused proxy and its paired actor so secondary AoE effects (such as Goety chain lightning) never cancel damage to unrelated nearby mobs, and cleaned up pending death relays when an actor is removed without being killed.
  - Seeded deterministic gender/profession-matched clothes, hair, and genes on detached `VISUAL_ONLY` summoned zombie villager views (`UndeadVisualBridge`), warned once when MCA's `allowedSpawnReasons` includes `"mob_summoned"`, skipped dead/removed pending conversions, and skipped cancelled spawns in `ProxySpawnHandler.capture`.
  - Aligned Forge and NeoForge rendering and vitals parity: NeoForge `CharacterRenderHandler` now restores Illusioner decoy and portrait visibility, dismounts mounted views in portraits, suppresses native portrait custom nameplates, and formats team-colored nameplates consistently with Forge; Forge `EntityVitalsMirror.mirrorNonHealthVitals` mirrors max health and absorption alongside armor/toughness without mutating `DATA_HEALTH_ID`.
  - Reduced idle disk saves and long-session memory growth by dirtying `GuardIdentityData.noteLocation` only on dimension or chunk-boundary changes, bounding `GuardProxyHandler.UNLOADED_ACTORS` (`8192` LRU), and evicting transient sync caches on `UNLOADED_TO_CHUNK`.

## 0.4.4

- **Fixed: live Pillagers, Vindicators, and other bridged characters suddenly disappearing in front of players after chunk reloads or server restarts (`GuardProxyHandler`, `CharacterDepartures`, `GuardIdentityData`, `VanillaDepartures`).**
  - Background orphan cleanup (`tryRepairConfirmedOrphan`) previously retired stranded MCA helpers even when `lastDimension` was empty or the helper held non-disposable player history (such as earned hearts or items), stamping `DEPARTED` with cause `UNEXPLAINED`. When the real mob later reloaded near a player, `CharacterDepartures.onStaleActor` treated that record as terminal and discarded the living mob on its next 20-tick check.
  - Orphan repair now waits for a 200-tick startup grace and 3 consecutive confirmation probes, requires matching loaded `lastDimension` and `<= 1`-chunk co-location with `lastPos`, refuses non-disposable helpers, and deletes confirmed disposable phantoms directly instead of leaving `DEPARTED` tombstones.
  - `CharacterDepartures.onStaleActor` now only discards living actors on actor-proven departures (`DESPAWN`, `PEACEFUL`, `DEPARTURE`) and automatically rehabilitates `UNEXPLAINED` departure records via `GuardIdentityData.rehabilitateUnexplainedDeparture` (preserving stored archives), self-healing existing worlds saved under `0.4.3`.
  - Replaced `VanillaDepartures`'s single volatile despawn-check slot with a concurrent UUID set so nested or overlapping despawn checks cannot clobber one another.
- **Fixed: proxy location tracking and chunk-border pinning stalling under entity activation-range mods such as ServerCore (`GuardProxySync`, `CharacterSync`, `GuardProxyHandler`, `TownsteadNeedsController`).**
  - Moved periodic sync intervals (`lastPos` observation, target mirroring, link checks, and Townstead needs updates) from `proxy.tickCount` to the live actor's `tickCount` so mods that throttle villager activation ranges below raider/hostile ranges no longer stall location sync.
  - Added end-of-level-tick chunk-border re-pinning and immediate `lastPos` updates whenever a ticked actor crosses a chunk boundary, preventing proxies from stranding across chunk edges.
- **Fixed: active raid waves and persistent structure garrisons (such as Woodland Mansion Vindicators) auto-surrendering unarmed on spawn, patrolling flag leaks on surrender, and premature despawning of player-surrendered mobs (`SurrenderSystem`, `SurrenderCombat`, `GuardProxyHandler`).**
  - Fresh-spawn `unarmedSpawnChance` now skips `MobSpawnType.EVENT` / active-raid spawns, `MobSpawnType.STRUCTURE` spawns, and persistent mobs so raid waves and mansion vindicators never spawn disarmed and surrendered on tick 0.
  - Reordered `SurrenderCombat.leaveRaidAndPatrol` to clear `patrolTarget`, `patrolLeader`, and then the vanilla `patrolling` flag last (preventing `setPatrolTarget(null)` from flipping `patrolling` back to `true`), and added automatic tick-time self-healing for legacy surrendered mobs with a stuck `patrolling` flag.
  - Player-caused calm surrenders (`triggerPlayer != null`) now receive a 5-minute (`6000`-tick) despawn grace window inside 128 blocks (`AllowDespawn` on Forge / `MobDespawnEvent` on NeoForge) so a player fetching a redemption item does not lose the mob, while preserving Peaceful removal, `>128`-block instant despawn, and normal vanilla despawning for unattended `spawn_unarmed` mobs.
- **Fixed: brief spawn/tracking invisibility and silent third-party render cancellations making bridged characters invisible client-side (`CharacterRenderHandler`).**
  - Removed the 15-tick native-render holdback while waiting for an initial `ProxyPairs.Pair` sync so newly encountered bridged mobs render natively immediately; capped post-pair view-creation holdback to 2 ticks within 64 blocks of the camera.
  - Added post-render verification (`EventPriority.LOWEST`) on substituted MCA views so if a third-party `RenderLivingEvent.Pre` listener silently cancels the detached view render, the real mob falls back to drawing natively instead of disappearing.

## 0.4.3

- **S1 — Fixed: dedicated-server crash on entity join (`NoClassDefFoundError: ModelPart` with Small Ships `smallships:drakkar` and other mods implementing interfaces referencing client-only types) (`OwnerResolvers`, `SurrenderSystem`, `SurrenderEvents`, `GoetyActorState`, `RibbitsReflection`, `SeaDwellersReflection`, `IcyReflection`).**
  - Replaced general reflective owner-getter scanning (`OwnerGetters`) with `OwnerResolvers`: strictly excludes non-summon entity categories (vehicles/boats, items, experience orbs, players, decorations, mounts, pets) before any reflection, resolves mapped vanilla interfaces (`TraceableEntity`, `Vex`, combat `OwnableEntity`) directly, limits reflective fallback to explicit namespace-scoped side-safe adapters (`goety`, `irons_spellbooks`, `irons_artifice`, `ars_nouveau`, `illageandspillage`, `cataclysm`) with bounded caching (`1024`), cycle detection (depth cap `4`), and `LinkageError | RuntimeException` isolation (preserving fatal `VirtualMachineError`/`ThreadDeath`), and adds an early `SurrenderSystem.hasActiveActors()` exit in `SurrenderEvents.onEntityJoinLevel`.
- **T1 — Added: server-authoritative MCA trait generation controls for newly created Mob Compat identities (`TraitPolicy`, `McaBinding`, `GuardProxy`, `[traits]` in `mcamobcompat-server.toml`).**
  - Added `[traits] disableAllTraits = false`, `traitBlacklist = []` (e.g. `["mca:dwarfism", "mca:infertile", "mca:coeliac_disease"]`), plus optional per-role/per-type overrides (`disableTraitsForRoles`, `disableTraitsForTypes`, `roleTraitBlacklist`, `typeTraitBlacklist`).
  - Applies strictly once when creating a new Mob Compat identity (stamped with `mcamobcompat:traits_policy_applied`), without rerolling rejected traits to fill a quota, without altering allowed traits' probabilities, and without modifying existing identities, enlisted villagers, explicit edits, or ordinary MCA villagers outside Mob Compat. Verified across MCA `7.6.20`–`7.7.2` (Forge 1.20.1) and `7.7.0`–`7.8.0-beta.1` (NeoForge 1.21.1).
- **P1 — Fixed: off-screen/clipped speaker portraits in MCA: Conversations (`PortraitFraming`, `CharacterRenderHandler`, `[rendering] portraitFraming` & `portraitSpeciesAdjustments`, paired with `MCA: Conversations 2.0.4` `SpeakerPortraitRenderer`).**
  - Fixed unreachable pair-only MCA fallback in `CharacterRenderHandler.portrait` by resolving `ProxyPairs.clientPairOfIdentity(identity)` first.
  - Added head-centered portrait framing (`PortraitFraming`) for both native-model bridged actors (short Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins, tall mobs) and species-scaled MCA views, neutralizing sleep/crouch/swim/nameplate states with full `finally` restoration and optional validated `portraitSpeciesAdjustments` (`"<namespace:entity>=<scale>,<yOffsetBlocks>"`).
- **N1 — Fixed: Ribbit, Guard Ribbit, and other native-model bridged character nameplates (`NativeNameplates`, `CharacterRenderHandler`, `EntityRenderHook`, `[rendering] nativeNameplates`).**
  - Restored canonical MCA nameplates above natively-rendered bridged characters (including GeckoLib `GeoEntityRenderer` mobs such as Ribbits and Guard Ribbits) following MCA's `Config.showNameTags` and `Config.nameTagDistance` rules, HUD visibility, invisibility, team visibility, and duplicate-label prevention—without forcing permanent vanilla `CustomName` NBT or altering despawn behavior.
- **B1 — Fixed: false Simple Blood particles/bleeding on healthy characters (`CharacterRenderHandler`, `EntityVitalsMirror.mirrorNonHealthVitals`, `NativePoseAdapter`).**
  - Eliminated per-frame render-time `suppressedView.setHealth(0.0F)` and `EntityVitalsMirror.mirror` health writes that triggered client `DATA_HEALTH_ID` blood-effect listeners (such as Lythroo's Simple Blood `LivingEntityMixin.onTrackedDataSet`). Detached view nameplate suppression now uses clean event denial (`Event.Result.DENY` on Forge / `TriState.FALSE` on NeoForge) with zero health mutation during rendering.
- **I1 — Fixed: Illusioner mirror decoys rendering as vanilla Illusioners (`CharacterRenderHandler`, `[rendering] illusionAppearance`).**
  - Under `[rendering] illusionAppearance = FOLLOW_ACTOR` (default), active invisible `Illusioner` mirror decoys drawn by vanilla `IllusionerRenderer` now render with the Illusioner's chosen MCA character appearance at vanilla's exact decoy offsets and pose while keeping the real invisible body hidden and suppressing duplicate decoy nameplates/surrender cues.
- **Z1 — Added: mod-summoned zombie villager support for Born in Chaos Missionary and other `MobSpawnType.MOB_SUMMONED` spawners (`SpawnProvenance`, `SummonedZombieVillagerPolicy`, `SummonedZombieVillagerHandler`, `UndeadVisualBridge`, `[summoned_zombie_villagers]`).**
  - Captures real spawn provenance from `FinalizeSpawnEvent`; after surrender cancellation runs, `AUTO` mode follows MCA's zombie-villager config (`overwriteOriginalZombieVillagers`, dimension/tag blacklists, `fractionOfVanillaZombies`) to convert exact vanilla `minecraft:zombie_villager` summons safely at tick end to `mca:male_zombie_villager` / `mca:female_zombie_villager` (preserving baby state, villager data, name, equipment, health ratio, effects, team, and riders with rollback to visual bridge on failure), while custom subclasses or `VISUAL_ONLY` mode render deterministically on clients without replacing server entities.
- **F1 — Added: optional Fantasy Knights & Factions (`villagerpatrols`) integration on BOTH Forge 1.20.1 (`1.0.3`) and NeoForge 1.21.1 (`1.0.3b`) (`integration/fantasyknights/`, `[modules] fantasyKnightsAndFactions`, `[fantasy_knights]`, `[voices] fantasyKnights`).**
  - Covers all 34 registered `villagerpatrols` entity types: 7 friendly/civilized combatants (`knight`, `knight_shield`, `knight_leader`, `village_guard`, `village_guard_leader`, `elf`, `dwarf`), 8 friendly travelers/specialists (`male_villager`, `female_villager`, `male_healer`, `female_healer`, `male_wizard`, `female_wizard`, `male_vampire_villager`, `female_vampire_villager`), 16 hostile faction NPCs (`evil_knight*`, `bandit`, `orc`, `evil_wizard`, `vampire`, `shadow`, `human_*` raiders with opt-in `allowSurrender = false`), and explicitly excludes 3 non-NPC helpers (`camping_seat`, `wizard_magic_projectile`, `shadow_rider_spawn`).
  - Temporary world-event entities (`villagerpatrols_event_entity`) use `Residency.VISITOR` so roadside patrols never distort permanent MCA village population; restrained prisoners refuse social interaction until rescued; bard lute music (`item.lute.*`) stays native.
- **M1 — Added: optional Millager: Village Defenders (`millager`) integration on BOTH Forge 1.20.1 (`0.7.7`) and NeoForge 1.21.1 (`0.7.7`) (`integration/millager/`, `[modules] millager`, `[millager]`, `[voices] millager`).**
  - Covers all 13 registered `millager` entity types: bridges all 8 village-defending soldier classes (`archer`, `breacher`, `lancer`, `doctor`, `mauler`, `rioter`, `swordmaster`, `scouter`) as `SERVICE` MCA characters while explicitly excluding constructs (`bee_golem`) and projectiles (`explosive_arrow`, `molotov_cocktail`, `molotov_cocktail_plus`, `tnt_projectile`), excluding Goety-raid-owned Millagers from village defender citizenship, preserving Lancer mounts, Sand Table / Muster / Profession Order tools, raid defender counts, provoked defender retaliation, and Millager horn/combat SFX.
- **Diagnostics & Configuration:** Added `[general] debugCompatibility`, extended `/mcamobcompat characters inspect` to show adapter rejection reasons, spawn provenance, summoned zombie villager routing, and applied MCA trait policy, and updated static-link gates (`NoOptionalModStaticLinkTest`, `checkJarContents`) to forbid foreign references for all newly supported mods.
- **Companion Social & Render Interop (`MobCompatibilityAPI`, `GuardIdentityStore`, `CharacterRenderViews`):** Added general character social helpers on `MobCompatibilityAPI` (`characterHearts`, `modCharacterHearts`, `synchronizeCharacter`, `characterPersonality`) covering all bridged character adapters (not only Guard Villagers) for immediate post-gift store synchronization and garrison/workstation inspection, and promoted `CharacterRenderViews.viewOf` to `public` so client minimap/portrait companions can resolve detached MCA views without reflection.

## 0.4.2

- **Fixed: Villager Recruits (including crossbowmen) in Raid stance failing to attack visible targets proactively until hit first (`ProxyLookGuard`, `GuardProxy`).**
  - In Villager Recruits `1.15.2`, `AbstractRecruitEntity#targetingConditions` ignores visibility and scoreboard-team exclusions on teamless entities (`RecruitEvents.canHarmTeam` allows `target.getTeam() == null`). Because hidden MCA identity proxies are teamless and sit at distance `0.0` inside the recruit's hitbox, Raid target searches selected the recruit's own proxy (or a nearby allied proxy)—deterministically at index `0` in **TACZ Recruits (`recruitstacz`)** and randomly in stock Recruits—only for `GuardProxyHandler.onChangeTarget` to cancel it before any real enemy was acquired.
  - `ProxyLookGuard` now narrows `TargetingConditions` fields declared on the bridged actor itself and in `targetSelector` alongside `goalSelector` (skipping shared `TargetingConditions.DEFAULT` and filtering via side-effect-free `GuardProxy.isHiddenProxy`), invoked on tick and immediately upon proxy creation/relinking in `GuardProxy.spawn` and `GuardProxy.link`. Restores native Raid acquisition speed and reacquisition across line-of-sight changes, reloads, Passive/Neutral/Aggressive/hold-fire orders, and ordinary MCA villager Raid targets while preserving crossfire and `preventFriendlyFire` protections.
- **Fixed: TaCZ gun bullets dealing no damage when fired by or at bridged characters/recruits (`LivingEntityPickableHook` / `minecraft.living_proxy_pickable`).**
  - **Timeless & Classics Guns: Zero (`tacz`)** resolves bullet collisions via custom raycast queries (`EntityUtil.PROJECTILE_TARGETS = e -> e != null && e.isPickable() && !e.isSpectator()`) rather than `ProjectileImpactEvent`. Hidden MCA proxies (`VillagerEntityMCA` extending `LivingEntity`) still reported `isPickable() == true`, intercepting bullets during crouching/prone/downward shots or moving-target swept hitboxes, consuming `pierce`, and discarding `pierce <= 1` or explosive rounds even after proxy damage was vetoed.
  - Added optional hook contract `minecraft.living_proxy_pickable` (`LivingEntityPickableHook` at the head of `LivingEntity#isPickable` / `m_6087_`), returning `false` solely for currently hidden MCA proxies (`GuardProxy.isHiddenProxy`) on both client and server while keeping ordinary and revealed MCA villagers pickable. Bullets from `pierce <= 1`, explosive, and multi-pierce firearms (verified on Forge `1.20.1` with `tacz 1.2.0-hotfix2` + `recruitstacz 1.0221` and `hos_recruits_compat 1.1.6` across `tacz:glock_17`, `tacz:m4a1`, `tacz:ak47`, `tacz:m870`, `tacz:rpg7`, and `tacz:ai_awp`, and on NeoForge `1.21.1` against `tacz-neoforge 1.2.0-hotfix2`) pass through cleanly to live actors while preserving ally/civilian crossfire protection, reload cycles, and social/kill attribution rules.
- **Fixed: Wandering Traders, Visiting Villagers, and Iron's Spells Merchant Wizards reporting "busy trading" when selecting "Other" (`CharacterActions`, `CharacterCommandRouter`, `CharacterCommands`, `McaBinding`, `WanderingTraderAdapter`, `VisitingVillagersAdapter`, `IronsWizardsAdapter`):**
  - Opening MCA's interaction screen left the hidden MCA proxy's `interactingPlayer` / self-trading check colliding with clicking **Other**, falsely reporting that the merchant was busy trading with another player while normal **Trade** worked.
  - Updated `socialAccess` on Wandering Traders, Visiting Villagers, and Iron's Spells Merchant Wizards to allow the active interacting/self-trading player (`getTradingPlayer() != player` still blocks third-party interference), added `McaBinding.clearInteractingPlayer` and safe self-trade handoff (`CharacterActions.closeOvertakenSession`), hardened `CharacterCommandRouter.openOther` and `CharacterCommands` with liveness, `socialAccess`, and session-cleanup checks so interrupted or closed sessions never leave stale locks, and refined Kobolds / Goblin Wanderer barter currency hints. Pairs with MCA: Conversations `2.0.2` (`mcamobcompat_other` screen-exit handling).
- **Added: Comprehensive Townstead physiological needs integration (`[townstead]` server config, `TownsteadModule`, `TownsteadNeedsProfile`, `TownsteadServerBridge`, `TownsteadNeedsGoal`, `TownsteadNeedsController`, `ProxyEffects.isHeld`, `CharacterCommandRouter.isPaused`, `GuardProxySync`):**
  - Bridges eligible MCA-compatible characters into Townstead's physiological simulation (`0.7.7+1.21.1` reflective and `0.8.1` `api.v1` + legacy surfaces via allowlisted reflective `TownsteadServerBridge`, keeping Townstead strictly optional) covering hunger/eating, thirst/drinking, fatigue/bed rest, thermal exposure/shelter-seeking (`needsThermalRelief`), aquatic hydration for Sea Dwellers Mermorphs, speed/health bridging, and optional need-driven harm (`needsHarm`).
  - Added `[townstead]` server configuration (`needs = true`, `needsHarm = true`, `needsRest = true`, `needsThermalRelief = true`) and role-aware `TownsteadNeedsProfile` classifications (`RESIDENT_STANDARD`, `VISITOR_GUEST`, `AQUATIC_MERFOLK`, `EXCLUDED_HOSTILE`, `EXCLUDED_SUSPENDED`) that preserve hostiles/suspended actors and yield cleanly to combat, active trades, open conversations, held/paused states (`ProxyEffects.isHeld`, `CharacterCommandRouter.isPaused`), and non-emergency player orders across reloads, restarts, dimension changes, and multiplayer.

## 0.4.1

- **Added five optional integrations (with `MCA Reborn` remaining the only hard dependency):**
  - **Magic Realms (`magic_realms`, NeoForge `1.21.1` `1.5_HF`, dormant on Forge `1.20.1`):** Bridges `magic_realms:tavernkeep` and all 9 mercenary types (`mercenary`, `alshanex_mercenary`, `aliana_mercenary`, `catas_mercenary`, `amadeus_mercenary`, `eden_mercenary`, `lilac_mercenary`, `jara_mercenary`, `gojo_mojo_mercenary`, including conditional variants) as persistent `SERVICE` MCA characters while keeping contract hiring, contractor-only Follow/Patrol orders, `hell_pass`/`skin_customizer`/`mercenary_horn`/Catas Pumpkin Pie/Jara Carrot item actions, spellcasting, and hire continuity across reloads, plus hostile `magic_realms:bandit` surrender/redemption (`[magic_realms] bandits = true`). Excludes undead `tim`, `chuchu`, `summoned_chuchu`, `fizzle`, `endermage`, `chimera`, and helper entities.
  - **Hunter's Return (`hunters_return`, Forge `11.8.0` / NeoForge `21.0.0`):** Bridges `hunters_return:hunter` as a surrender-eligible `HOSTILE` Illager while preserving native hunting, ranged bow/boomerang combat, food healing, secondary weapons, internal inventory, and in-flight boomerang tracking (preventing temporary empty hands from counting as disarmament and transferring inventory without duplicate drops on redemption).
  - **Valarian Conquest (`valarian_conquest`, Forge & NeoForge `4.2.2`):** Bridges Citizens (`male_citizen`, `female_citizen` with claim/rescue support) and Fighters (`soldier`, `archer` with Scoreboard Team faction allegiance and citizen-to-fighter promotion continuity via `ValarianPromotionHandler`). Preserves command/patrol/npc/mount wands, owner-only inventory/commands, and Lord coronet faction rules while blocking enemy-faction outsider chat (`"valarian.enemy_faction"`), keeping faction soldiers distinct from redeemable outlaws, and excluding `troll`, siege engines, gates, and projectiles.
  - **Visiting Villagers (`visitingvillagers` by `redstone3game`, Forge & NeoForge `1.0.4`):** Treats `visitor`, `baby_visitor`, and `wandering_visitor` as temporary `VISITOR` MCA guests (defaulting to `[visiting_villagers] appearance = "NATIVE"` with `mcaCharacters = true`), preserving live offers, schedules, age restrictions, and natural sunset departure archiving while distinguishing departure from chunk unload and death and explicitly blocking settlement (`"cannot_settle"`, no Wandering Trader settle bypass).
  - **Bountiful Villager (`bountiful_npc`, Forge & NeoForge `1.1.0`):** Connects `bountiful_npc:receptionist` directly on real MCA villagers (`VillagerEntityMCA`, reusing existing identities with no duplicate proxy), carrying `bountiful_npc:board=` across MCA `SpawnQueue` conversion, refreshing brains on join, routing **sneak + right-click** to MCA social access, leaving **plain right-click** for Bounty Board access, atomic single bounty/decree turn-in, and P1nero's Dialog Lib (`p1nero_dl` `2.3.0` on Forge) / built-in `enable_dialogue` access, and removing receptionist behavior when leaving the profession.
- **Added per-client model preference: `[rendering] keepOriginalGuardRecruitWorkerModels = false`.**
  - When enabled on a client, keeps original models, renderers, textures, animations, and armor for **Guard Villagers**, **Villager Recruits**, and **Villager Workers** (including promoted roles) on that client alone while keeping MCA identities, voice-follows-native rules, AI, inventories, permissions, and family intact—without affecting **Guard Ribbits** or unrelated NPCs, and restoring the exact same MCA appearance live when toggled back off.
- **Hardened elite enemy surrender (`[surrender] eliteLowHealthFraction = 0.10`, `#mcamobcompat:surrender_elites`, `#mcamobcompat:surrender_excluded`).**
  - Tuned tagged minibosses (`illagerinvasion:invoker`, `irons_spellbooks:archevoker`, `illagerinvasion:inquisitor`, `goety:minister`, `goety:crusher`, `magic_realms:tim`) so they never spawn surrendered, never disarm on heavy hits, never yield from missing equipment, and require a surviving direct player melee hit at or below `min(lowHealthFraction, eliteLowHealthFraction)` (`10%` default), while hard-excluding scripted bosses in `#mcamobcompat:surrender_excluded` and evaluating surrender once per qualifying hit without misreading unarmed casters or in-flight boomerangs.
- **Separated surrender, redemption, and friendship (`[surrender] allowDialogue = true` & companion `MCA: Conversations 2.0.1+`).**
  - Synced `ProxyPairs.Policy.SURRENDER_DIALOGUE`, expanded `MobCompatibilityAPI` (`SurrenderCause`, `SurrenderInfo`, `redeemFromDialogue`, `RedemptionResult`, `CharacterSurrenderBrokenEvent`, provenance-aware `CharacterRedeemedEvent`), and added localized stranger/known/redeemer fallback lines (`dialogue.mcamobcompat.surrender.*`, `dialogue.mcamobcompat.redeemed.*`) so calm surrender sounds wary rather than instantly affectionate, redemption preserves per-player history and hearts without instant love or trust inflation, and dialogue redemption runs the same atomic `CharacterRedemption` transaction.
- **Added client HUD toggle: `[surrender] showSurrenderText = true`.**
  - Lets individual players silence unsolicited automatic surrender action-bar notices while preserving raised hands, native white surrender flags, state sync, intentional click help, failed-redemption feedback, and unrelated HUD messages.
- **Fixed vanilla hurt sounds on falls (`EntitySoundHook` / `minecraft.entity_sound`, `ActorSoundRouting`).**
  - Routes fall-damage hurt vocals on MCA-rendered actors by exact actor identity to their gendered, pitched MCA villager voices while keeping impact thuds native and preventing nearest-mob cross-talk on single-player and dedicated servers.

## 0.4.0

- **Added: Surrender and Redemption (`[surrender]`), working with MCA Reborn alone and across supported modded hostiles and casters.**
  - **Eligibility via character roles:** Applies automatically to any bridged mob whose enabled character adapter declares an inherent hostile role (`hostileRole() == true`)—covering Pillagers, Witches (and Special Mobs Witches), Vindicators, Evokers, Illusioners, Iron's Spells hostiles (`archevoker`, `cultist`, `magehunter_vindicator`), Iron's Artifice outlaws (`illificer`, `gunslinger`), Goety outlaws, `#mcamobcompat:illager`, auto-detected humanoid Illagers, and raid/patrol captains—while keeping excluded mobs, player-owned mobs, `NoAI` actors, and provoked friendly visitors/residents/guards/recruits ineligible.
  - **Four configurable triggers (`mcamobcompat-server.toml` `[surrender]`):**
    - `unarmedSpawnChance = 0.10`: once-only roll on fresh spawns right after native equipment initialization so normally armed hostiles can start calmly surrendered without creating free weapon drops (never rerolled on load, chunk reload, dimension change, or restart).
    - `disarmChance = 0.10` / `disarmMinDamage = 4.0`: surviving direct primary player melee hits dealing at least `4.0` HP (`2` hearts) of post-mitigation health damage roll once to disarm (across both hands, preserving legitimate item data and honoring drop rules while leaving armor/banners intact) and surrender—extended cleanly to casters and naturally unarmed actors.
    - `lowHealthFraction = 0.25`: any surviving damaging direct primary player melee hit leaving health at or below `25%` of max HP guarantees surrender—even unarmed or after failed random rolls (lethal hits still kill normally).
    - **Confirmed weapon loss:** weapon-dependent fighters (such as Pillagers whose crossbow breaks) surrender once after confirming no usable weapon remains, ignoring potion drinking, reloading, temporary item swaps, cosmetic props, and innate attackers.
    - Zero/blocked damage, projectiles, indirect hits, incidental sweeps, pets, and environmental damage are excluded, and triggering hits never immediately provoke retaliation on the same hit.
  - **Effective truce, raid exit & visuals (`SURRENDERED` / `RETALIATING`):**
    - Interrupts active AI attacks, navigation, vanilla/Iron's Spells/Goety spellcasting, Witch potion drinking, and calm-owner summons/projectiles; clears targets and Brain combat memories; cleanly removes the actor from raid waves, boss bars (ending the raid when the last raider surrenders without fake deaths, duplicate banners, Bad Omen, loot, or XP), and patrol captaincy without rejoining.
    - Disengages nearby golems, MCA villagers/guards/defenders, Guard Villagers guards, and Recruits so only players can still hurt a calmly surrendered actor; keeps the hidden villager isolated and preserves the existing outlaw death path until redemption commits.
    - Adds synchronized **hands-up** pose (`SurrenderPose`) on MCA villager models (overriding combat/Goety/Artifice/casting/BMC animations while keeping portraits strictly neutral), an overhead **white surrender flag** emblem (`surrender_flag.png`) on natively rendered models, and a rate-limited localized action-bar hint naming `redemptionItem`.
    - Subsequent damaging hits from a living aggressor break calm surrender for `retaliationTicks = 600` (`30s`, refreshed by further hits), letting even disarmed actors retaliate unarmed without creating new items or rejoining raids before calming down again on expiry.
  - **Same-person journaled Redemption (`CharacterRedemption`, `redemptionItem = "minecraft:emerald"`):**
    - Right-clicking a calmly surrendered hostile with the configured item in either hand (before gifts, dialogue, or native actions) runs an atomic journaled transition (`TransitionKind.REDEEM` / `OperationKind.RESOLVE_REDEEM`) that releases the **exact same hidden MCA villager** with its canonical UUID, name, genetics, appearance, traits, outfit (`McaBinding.keepingClothes`), personality, memories, family tree, and hearts intact.
    - Transfers real possessions once with safe overflow, clears `mcamobcompat_hostile` and proxy isolation, retires the native actor as a role change, charges `1` item strictly once on commit (free in Creative), reports `RESIDENT` standing via `MobCompatibilityAPI`, and recovers cleanly across pre/post-commit crashes and stale actor reloads.
  - **Synchronization, diagnostics & tests:** Updated character networking to protocol `4` (`surrenderState`, monotonic `surrenderSeq`, `surrenderEnabled`, `redemptionItem`) for live updates and late joiners, added surrender/redemption diagnostics to adapter `inspect()` and `/mcamobcompat characters status|inspect`, and added deterministic unit tests and GameTests across Forge 1.20.1 (`MCAMobCompatibility`) and NeoForge 1.21.1 (`MCAMobCompatibility_1.21.1`).

## 0.3.8

- **Changed: crouch-right-click no longer opens a character's own mod screen; MCA's screen has an "Other" button instead.** A plain right-click on a guard, recruit, worker, Wandering Trader, Iron's Spells wizard, Sea Dwellers Mermorph, Ribbit, Kobold, Dwarf or Goblin opens MCA's screen for its person, and that screen's main page now ends with an **Other** button for every character whose mod has controls of its own. **Other** opens them: Guard Villagers' inventory, Recruits' inventory and orders (or the hire screen of an unhired recruit), Workers' management screen or a merchant's stall, a trader's or wizard's shop, a Mermorph's barter, and the species' shops and quests. It runs the same checks as `/mcamobcompat character controls` (bridged, same dimension, within 8 blocks) and closes MCA's screen as MCA's own **Trade** does. Pillagers, Witches, Illagers and Guard Ribbits have no native controls and show no **Other** button. A crouching right-click is now an ordinary click, which MCA treats as it does on any villager. Two native item gestures still reach their own mod: Ribbits' sneak with an Amethyst Shard (set home) and Guard Villagers' sneak with a sword or crossbow on an MCA villager (enlist). The button needs the new optional client hook `mca.other_button`, on MCA's `MCAScreens#getScreen`, which `/mcamobcompat characters adapters` reports. Without it the button is absent and `/mcamobcompat character controls` still works.
- **Fixed: Recruits' own screen opened only some of the time, and a missed attempt toggled the recruit's follow order.** Recruits reads the crouch from the player's pose, which the server updates a tick after the click's sneak flag. **Other** and `character controls` replay Recruits' own click with the crouch set, flag and pose, for that one call, so the owner's screen opens every time and the follow order is left alone.
- **Removed: the one-time chat hint about right-clicking a character.** MCA's screen now shows the **Other** button itself.
- **Fixed: Carry On beside MCA characters.** Where Carry On's carry key overlaps sneak (its default), a pick-up that Carry On declines (out of reach, too large) or that this mod refuses (`[carry_on] carryCharacters` off) is an ordinary click again: it opens MCA's screen. It never reaches vanilla or the hidden person, and it never carries anything.
- **Fixed: recruits, guards, Pillagers and other MCA characters stopped turning their heads and stood frozen facing one way (often south).** Every bridged character carries a hidden MCA person inside its own body. Vanilla's "look at nearby mob" goals chose that person as the nearest thing to look at, at zero distance, so the head never turned and an idle body kept the yaw it spawned or loaded with. Look goals now skip hidden persons; characters look at players and mobs around them again. Plain MCA villagers were never affected (they have no hidden person).
- **Fixed: a villager sent to a Villager Recruits work table (recruit, shieldman, bowman, crossbowman, horseman or nomad table) became jobless instead of a recruit.** Recruits converts by discarding the villager, which MCA: Mob Compatibility refuses for MCA villagers. Under `[recruits] villagerConversion = ENLIST` (the default) the same person now becomes the hidden MCA identity of exactly one unowned recruit of that table's type, keeping their name, family, memories and possessions, to hire through Recruits as usual. `BLOCK` keeps the old behaviour (jobless). Babies stay villagers.
- **Fixed: MCA's comb and needle and thread did nothing on recruits, guards and other characters**, and their changes were refused ("open MCA's editor again"). Both now open on the character's MCA person, like the villager editor, with the same permission checks; hair and clothing changes apply to that one character only. On a character drawn with its own native model, the comb and needle are refused with a message (that model shows no MCA hair or clothes) and no durability is spent.
- **Fixed (Forge 1.20.1): every recruit was named "Recruit" (or "Bowman", ...) instead of its MCA name.** MCA keeps a villager's name in its own synced value, which this mod's name copy ignored, so Recruits' default label stayed on the actor. New and existing recruits now show their MCA person's name; a name you gave a recruit with a name tag or the editor is kept. Names were never shared between recruits; they only all read "Recruit".
- **Changed: recruits and guards holding an Iron's Arms 'n Artifice gun are drawn holding it lowered, as their own models draw it.** Villager Recruits and Guard Villagers fire bows, crossbows and Musket Mod guns, but not Artifice guns: a recruit or guard given one only fights in melee with it (unchanged from earlier versions and from playing without this mod). Since 0.3.7 they were drawn aiming it anyway, which looked like a gun that refused to fire. Artifice's own Illificers and Gunslingers still raise, aim and reload their guns, and any character actually using or reloading a gun still shows it.
- **Fixed: Guard Villagers guards drawn as MCA no longer raised a crossbow while fighting.** An aggressive guard now holds its crossbow levelled, as Guard Villagers' own model does.

- **Added dedicated integrations for Ribbits (`ribbits`), Guard Ribbits (`guardribbits`), Kobolds! (`kobolds`), Dwarf's Tyranny (`dwarfs_tyranny`), and Goblin's Tyranny (`goblins_tyranny`) on Forge 1.20.1 (verified against Ribbits `3.0.5` + YUNG's API `4.0.6` + GeckoLib `4.8.4`, Guard Ribbits `1.0.7`, Kobolds! `2.12.0`, Dwarf's Tyranny `1.0.9`, and Goblin's Tyranny `1.2.5b`).**
  - **Default experience vs. opt-in themed MCA appearance:** All five integrations default to **MCA villager behavior ON (`mcaCharacters = true`)** and **themed MCA appearance OFF (`use*McaAppearance = false`)** under `<world>/serverconfig/mcamobcompat-server.toml`. By default, eligible NPCs keep their original models, textures, animations, sounds, and native interactions while joining MCA's social systems and persistent relationships (including pre-existing world entities on chunk load without respawning). Enabling `use*McaAppearance` switches clients live within ~1 second without respawning entities or altering hearts/offers/native data.
  - **All four config combinations supported (including visual-only mode):** When `mcaCharacters = false` and `use*McaAppearance = true`, `GuardProxy`, `GuardProxySync`, `GuardBridgeHandler`, `GuardDamageRelayHandler`, `GuardDefenseHandler`, `GuardAlerts`, `CharacterInfos`, `CharacterCommands`, `NativePoseAdapter`, and `CharacterSoundHandler` enforce a strict visual-only mode—rendering the themed MCA appearance while routing clicks directly to the upstream mod, keeping proxies temporary/non-resident without home-seeking, preserving actor custom names, suppressing village assault/mourning relays, and retiring disposable visual-only proxies cleanly.
  - **Role coverage, exclusions & coexistence:**
    - **Ribbits (`ribbits:ribbit`) & Guard Ribbits (`guardribbits:guard_ribbit`):** `GuardRibbitsAdapter` is registered ahead of `RibbitsAdapter` with exclusive ownership so Guard Ribbits always receives its guard-specific combat/defense integration once when both mods are installed. All 5 Ribbit professions keep native music/trades (`Merchant`/`Fisherman`) and crouch + Amethyst Shard home-binding; Guard Ribbits retains native shield blocking, spears, target selection, and acts as a `SERVICE` village defender (`range=24`, `maxAlerted=4`).
    - **Kobolds! (`kobolds`):** Covers `kobold`, `kobold_warrior`, `kobold_enchanter`, `kobold_engineer`, `kobold_pirate`, `kobold_captain` (`RESIDENT`), and `kobold_rascal` (`VISITOR`) while excluding `kobold_child`, `kobold_zombie`, and `kobold_skeleton`. Preserves Emerald/Captain-gem bartering, Amethyst Shard breeding/healing, unfound Rascal hide-and-seek drops, and `1.20.1` Kobold→Warrior axe+shield promotion identity continuity (`KoboldsEventHandler`).
    - **Dwarf's Tyranny (`dwarfs_tyranny`):** Covers strictly the 6 living colony Dwarves (`dwarf_villager`, `dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`, `dwarf_guard`, `dwarf_king`), excluding all 6 undead `skeleton_dwarf_*` types, `golem_mole`, mannequins, and projectiles. Preserves shops, `dwarf_king` quest GUI (with relabeled **Quests** button and refusal of follow/stay/move orders), daily Gem Requests item pass-through on `dwarf_villager`, Dwarf Reputation hostility/distrust rules (`<= -5.0` / `<= -2.0`), colony guard defense (`range=28`), and Dwarf↔Goblin cross-faction assault exemptions.
    - **Goblin's Tyranny (`goblins_tyranny`):** Covers strictly the 6 peaceful/neutral tavern and trader Goblins (`bartender_goblin`, `merchant`, `wanderer_goblin`, `blacksmith_goblin`, `bard`, `drunk_gobs`), excluding all hostile camp fighters, skittish `cave_goblin`, pets/drones/decoys, and projectiles. Preserves native menus, Goblin Coin barter (`wanderer_goblin`), stationary merchant order refusal (`movement_speed <= 0.01`), Blacksmith's native `goblins_disguise` check, Drunk Goblin skin variants, and Goblin↔Dwarf cross-faction assault exemptions.
  - **Finished themed MCA visual assets & 3D species rendering (`SpeciesRenderState`, `SpeciesRenderLayer`):** Added **26** 64×64 RGBA entity skin overlays (transparent mid-torso for clothing), feature atlases, 4-color braided Dwarf beard sheets, headwear sheets, and emissive eye/wanderer glow textures, plus **25** new clothing pools (**100** variants; **55** pools / **220** variants total). `CharacterRenderHandler` applies translate-before-scale species silhouette scaling with unscaled overhead nameplates (`-0.025F` on 1.20.1), deterministic variant selection, and cosmetic Guard Ribbit sword+shield display when hands are empty.

## 0.3.7

- **Fixed: Client render-view churn, Townstead livery/synthetic ID growth, and retained spawn/world references driving rising memory pressure and crashes.**
  - Appearance mirroring onto detached client render views now compares only MCA/appearance synced data IDs with allocation-free fingerprinting, bounds recycled synthetic render view IDs, throttles failed Townstead sync retries, and clears Townstead livery state on view disposal and cleanup.
  - Spawn-replacement and caravan leash trackers now hold weak entity references, clean up cancelled or rejected spawns, and purge state on level unload and server stop.
- **Fixed: Iron's Arms 'n Artifice firearms staying lowered on MCA-rendered Illificers, Gunslingers, and compatible humanoids.**
  - MCA models now read native Artifice aim/reload states and handedness (`LEFT_HANDED` trait), keep barrels aligned toward targets with two-handed support arms meeting rifles and one-handed off-hands free, preserve crouch height and weapon-swap pose restoration without pose bleed, and re-assert the active gun pose when CEM packs (`Fresh Animations` + `Fresh Animations Player Extensions` + `Fresh Animations: Player Compats`) animate during render.
- **Fixed: Iron's Spells 'n Spellbooks Apothecarists playing Piglin voices when rendered as MCA villagers.**
  - Apothecarist Piglin/Piglin Brute cues and Iron's merchant cues now route once per cue through MCA villager voice selection and pitch settings (with awake adult ambient chatter silenced like normal MCA villagers), while preserving native Piglin sounds for native appearance or disabled `mcaVoices`, splash potions, trades, and ordinary Piglins.

## 0.3.6

- **Fixed: Wandering Traders and caravan villagers dropping or losing animal leashes across spawn-time replacements, villager conversions, settlement, and NeoForge 1.21.1 client rendering.**
  - **Post-spawn animal replacement leash rescue (`CaravanLeashes`):** Vanilla `WanderingTraderSpawner` attaches leads *after* `EntityType.TRADER_LLAMA` fires `EntityJoinLevelEvent`, so overhaul mods such as DragN's Livestock Overhaul that replace `TraderLlama` during join left the live replacement unleashed while vanilla called `setLeashedTo` on the discarded llama. `GuardProxyHandler` + `CaravanLeashes` now track nested spawn-time replacements and transfer any post-join leash onto the live replacement at end-of-tick without static links to optional mods.
  - **Caravan villager conversion continuity:** When MCA's `SpawnQueue` converts a newly spawned vanilla caravan villager (such as Villager Recruits' caravan leaders when `"patrol"` is in MCA's `allowedSpawnReasons`) into an MCA villager at the same position, `CaravanLeashes` transfers incoming animal leashes (`Llama`, `Mule`, `Horse`, etc.) and reflectively preserves Recruits' `FollowCaravanOwner` goal (`RecruitsBinding#caravanLeaderUuid` / `attachCaravanFollowGoal`, verified in `RecruitsBindingProbeTest`) before `tickLeash` drops leads.
  - **Generalized caravan companion settlement release:** `CharacterSettlement.releaseLlamas` now unleashes any `Mob` within range leashed to the settling trader without dropping duplicate Lead items—covering `TraderLlama`, `vinery:mule`, Genetic Animals (`eanimod:enhanced_llama`), and DragN's Livestock Overhaul (`dragnlivestock:o_llama`) companions alike.
  - **Restored bridged-actor leash rendering:** `CharacterRenderHandler` now replays `RenderType.leash()` when a bridged character itself is leashed on NeoForge 1.21.1 (`EntityRenderer#render` `Leashable` pass bypassed by cancelling `RenderLivingEvent.Pre`) or when rendered through `EntityRenderHook` (`EntityRenderDispatcher#render` non-`LivingEntityRenderer` actors on either loader).
- **Fixed: Villager Workers' Craftsman Crafting Orders GUI (alongside Courier Routes, unhired Merchants, and delivering Recruits Messengers) is now reachable alongside MCA Reborn and Townstead.** Plain right-click continues opening MCA's (or Townstead's) social menu, which now exposes a server-validated **Craft Orders** button (`gui.button.trade` relabeled dynamically on `InteractScreen`) for owners, permitted teammates, and creative operators once a hired Craftsman has an active `WorkshopArea` (`AbstractWorkAreaEntity#canPlayerSee` verified reflectively without static links). Owner sneak-right-click and `/mcamobcompat character controls` still open the Workers/Recruits hire or management screen, permitted teammates/operators can also sneak-right-click a working Craftsman directly for Crafting Orders, and `/mcamobcompat character orders` (alias alongside `trade`) opens role-specific screens on the server. Extended the same per-player pattern to `workers:courier` (**Routes**), fixed crouch-right-clicking an unhired `workers:merchant` opening an empty trade stall instead of Recruits' hire screen, added per-recipient **Message** support for `recruits:messenger` (and **Govern** on Recruits 1.16+ `governor`), and added `"Craftsman"`, `"Storekeeper"`, and `"Governor"` to generic default name filters so adopted workers roll proper MCA names.
- **Fixed: Canceled or replaced spawns (such as In Control! `deny_with_actions` rules replacing `illagerinvasion:invoker` with `irons_artifice:illificer`) no longer leave behind an invisible targetable MCA villager or open an empty dialogue window.** Rejected `EntityJoinLevelEvent` spawns are now evicted immediately (`receiveCanceled = true`), and every deferred proxy task, `GuardProxy` creation/commit step, and `GuardIdentityStore` write verifies that the source mob is actually registered in `ServerLevel` (`level.getEntity(uuid) == entity`). Client crosshair picking normalizes hidden helper hits onto their visible actor, Townstead's Talk key (`R`) and dialogue screens refuse hostile or actorless targets instead of opening a blank `RpgDialogueScreen`, and pre-existing orphaned helpers in older saves are safely retired when positive Mob Compat ownership evidence confirms no live or unloaded owner exists (never touching legitimate invisible MCA villagers, residents, carried partners, or unloaded chunks).
- **Added optional Iron's Spells 'n Spellbooks character integration (`[illagers] ironsSpellbooks` and `[irons_spellbooks] wizardMerchants` / `appearance`).** Hostile humanoids (`irons_spellbooks:archevoker` in Evoker Forts and direct spawns, `irons_spellbooks:cultist`, and `irons_spellbooks:magehunter_vindicator`) receive persistent hostile MCA character identities and Conjurer, Necromancer, and Brute outfits while preserving native targeting, spellcasting, summons, equipment and loot. Neutral merchant wizards (`irons_spellbooks:priest`, `irons_spellbooks:apothecarist`, `irons_spellbooks:pyromancer`, `irons_spellbooks:cryomancer`) receive persistent friendly MCA character identities via `IronsWizardAdapter`, supporting MCA social interaction (with MCA's `Trade` button), crouch-right-click or `/mcamobcompat character trade` direct shop access, and automatic combat/customer session suspension. Added a client-only vanilla `EntityRenderDispatcher` hook (`EntityRenderHook`) so GeckoLib-rendered casters display their MCA appearance and spellcasting arm animations without static links to GeckoLib or Iron's mods. Undead, bosses, summons, constructs and spell entities remain excluded.
- **Added optional Iron's Arms 'n Artifice character integration (`[illagers] ironsArtifice`).** `irons_artifice:illificer` and `irons_artifice:gunslinger` receive persistent hostile MCA character identities with Engineer and Raider outfits across direct, patrol, raid and In Control! replacement spawns. Custom firearm `IClientItemExtensions` two-handed/one-handed aiming poses and 6-pivot arm state restoration keep muskets, flintlocks and reloading aligned on the MCA model while preserving native `ReloadState`, firing, patrol/raid behavior and modifier drops. Projectiles and soul/chain entities remain excluded.
- **Added optional Goety - The Dark Arts outlaw character integration (`[illagers] goety`) with preserved abilities, weapons and combat animations.** Curated Goety illagers (`goety:crusher`, `goety:piker`, `goety:storm_caster`, `goety:cryologer`, `goety:preacher`, `goety:sorcerer`, `goety:envioker`, `goety:inquillager`, `goety:conquillager` in `#mcamobcompat:illager`) receive persistent hostile MCA outlaw identities and role outfits via `IllagerAdapter.GOETY` while preserving Goety AI, empty server mainhand requirements, damage, knockback, cooldowns and ally filtering. On the client, `GoetyActorState`, `NativePoseAdapter`, `CharacterRenderHandler` and `AnimationBridge` project view-only cosmetic weapons (`goety:great_hammer`, `goety:stormlander`, trident, `goety:storm_staff`, `goety:frost_staff`, book and `goety:ominous_staff`), scale Storm Crushers (`1.3333334x`), and mirror synced windup/smash, thrust, casting, channeling and healing poses onto the MCA model. Proxy protection prevents lightning strikes from converting hidden MCA proxies into witches and cancels follow-up `goety:direct_shock` chain-lightning hits after refused melee hits without altering real target damage, `GuardIdentityStore` seamlessly upgrades existing 0.3.5 Goety saves (`mcamobcompat:other_illagers` to `mcamobcompat:goety`), and bosses, cultists, beasts and player-owned servants (`#mcamobcompat:excluded_illagers`, `_servant`/`bound_`, and runtime owner checks) remain excluded.

- **Hardened & audited internals for `0.3.6` across Forge 1.20.1 and NeoForge 1.21.1:**
  - **Per-instance ownership & adapter cache safety:** Moved `OwnableEntity`, `!isBaby()`, and reflective `GoetyActorState.isOwned(actor)` (`getTrueOwner` / `getMasterOwner`) filtering into `NativeCharacterAdapter.acceptsInstance(Mob)` and `NativeCharacterAdapters.claimant(Entity)` so an owned or baby mob never poisons the per-`EntityType<?>` `CLAIMS` cache for subsequent wild instances of the same type; switched `IllagerAdapter` dimension checks to `EntityType` dimensions; added `goety` to `VoiceCategory.ILLAGERS`; and guarded `IronsWizardAdapter` and `SeaDwellersAdapter` `relaysSocialConsequences` so provoked/angry casters and Mermorphs in combat never propagate false friendly-village assault penalties.
  - **Proxy underwater breathing, potion filtering & read-only / module-toggle safety:** Proxies gain `LivingBreatheEvent` immunity and `GuardProxy` / `GuardProxySync` `< maxAir - 20` air hysteresis (eliminating 1,000+ Hz entity-data dirties underwater), `ProxyEffects` + `MobEffectEvent.Applicable` reject non-mirrored harmful effects on proxies before they tick, `McaMobCompatCommand` reports conversion-protection warnings honestly in `status`/`classify` and restricts `rebuild`/`purge` against read-only stores and `ENLISTED_PERSON` identities, and `GuardProxySync` / `GuardProxy` preserve existing professions and data when optional modules are switched off.
  - **Enlisted inventory salvage, Carry On recovery & editor hardening:** External `Entity#discard()` on an enlisted character salvages actor possessions onto the restored civilian person before dissolution (`CharacterTransitions.onActorDiscarded`); `ServerLifecycleHandler.onServerStopping` clears Carry On transport tickets before shutdown and `CharacterTransport` recovers stuck non-carried `OperationKind.TRANSPORT` states (exposed via `/mcamobcompat characters repair <target> settle-transport`); `McaEditorBridge.Session` tracks `appearanceRevision` alongside editor saves to detect external appearance edits; and `EditorPatchPolicy.makesChild` permits adult `ageState` (`5` / `"adult"`) promotion.
  - **Client render IDs, `McaBinding` resilience, synchronization & `MobCompatibilityAPI`:** `CharacterRenderViews` assigns negative synthetic entity IDs (`<= -100_001`) so client render views never collide with server entity IDs; `McaBinding` nulls failed volatile handles before calling `retire(...)` and deduplicates failure warnings; `ProxyPairs` synchronizes client association/actor maps across threads and `ClientProxyPairs` validates proxy UUIDs while preserving client render bridges across dimension changes; `AnimationBridge`, `BetterMobCombatBridge` and `TownsteadRenderBridge` use lock-free `volatile` fast-paths; `Hooks` registers `minecraft.entity_render` (`EntityRenderHook`) and reports skipped client/absent-mod hooks accurately; and `MobCompatibilityAPI` exposes `PROXY_TAG`, `HOSTILE_TAG`, `isProxy(Entity)`, and `isIsolatedProxy(Entity)`.

## 0.3.5

- **Fixed: Wandering Traders no longer traded.** A plain right-click on a trader opens MCA's screen for its person,
  and MCA shows its Trade button only for a villager meeting its `trader` constraint: a trading profession, or
  offers of the villager's own. The trader's person has neither (no profession; the offers stay on the trader), so
  the screen had no Trade button and a trader traded only for a player who knew to crouch-click, which a single chat
  hint said once per session. A new optional hook on MCA's constraint matching (`McaTraderConstraintHook`, contract
  `mca.trader_constraint`) gives the person of an actor that keeps a shop of its own MCA's trader standing, in MCA's
  own set, so MCA's screen shows Trade, and Trade opens the actor's real shop: a Wandering Trader's offers, a
  Villager Workers merchant's stall, a Recruits noble's hire screen (their persons lacked the button for the same
  reason). Every other villager's standing is MCA's own. The crouching click still trades straight away; the trader
  and merchant hints now mention both. Without the hook, `/mcamobcompat characters adapters` says so and the
  crouching click and the command remain.
- **Fixed: `/mcamobcompat character trade` refused a Wandering Trader** as having no shop: the trader's adapter never
  said it kept one. It now opens the trader's offers, as documented.
- Wandering Traders, Pillagers, Witches and Illagers stay MCA characters drawn as MCA by default (the 0.3.1 and 0.3.2
  features). A server that wants their vanilla look sets `appearance = "NATIVE"` in `[wandering_traders]`,
  `[pillagers]`, `[witches]` or `[illagers]`, or `enabled = false` to leave them entirely vanilla.
- **Fixed: Guard Villagers guards stopped short of melee reach under Better Mob Combat / Better Mob Combat - Reimagined.**
  `Guard$GuardMeleeGoal` steps backward inside 3.0 blocks and stops pathing while Better Mob Combat / BMC-R delays melee
  damage into a windup animation, leaving both native and converted guards swinging out of reach. A supplementary zero-flag
  approach goal (`GuardMeleeCombatGoal`, attached via `GuardProxyHandler`) closes and holds converted melee guards inside
  `BetterMobCombatBridge.effectiveGuardMeleeReach` while leaving ranged and vanilla guards untouched. Also hardened
  `GuardReflection.isGuardVillagersGuard` to require the `guardvillagers` entity-type namespace before reflecting on a mob.
- **Fixed: Nameplate and health-bar overlays froze at `20/20` HP and `0` armor or failed to track characters drawn as MCA.**
  When world rendering substituted a detached MCA villager view and cancelled the real actor's `RenderLivingEvent.Pre`,
  `NativePoseAdapter` omitted health/armor/absorption mirroring, and `RenderNameTagEvent` / `RenderLivingEvent.Post` overlays
  either missed the actor or read the unmirrored view. Extracted `EntityVitalsMirror` to sync live HP, max HP, armor,
  toughness, absorption, air, and freeze ticks onto the render view, and updated `CharacterRenderHandler` to suppress overlay
  rendering on detached views while preserving MCA nameplates and forwarding `RenderNameTagEvent` / `RenderLivingEvent.Post`
  for the real actor.
- **Fixed: Enlisted characters carried stale MCA movement/combat state, hidden proxy push events could turn friendly NPCs hostile, and MCA 7.7+ guards could stall inside a burning creeper fuse.**
  `CharacterTransitions.enlist` now clears `WALK_TARGET`, `ATTACK_TARGET`, and `mca:nearest_guard_enemy` and resets
  MCA move state to `MOVE`, `GuardProxyHandler.onChangeTarget` suppresses proxy-push target redirection between
  non-hostile NPCs when not acting in self-defense, and `ThreatHandler` now scans on a villager's initial tick, adds a
  short-range cramped-ground fallback and stale-target clear in `runFrom`, and drives `PathNavigation.moveTo` directly
  during deadly burning-fuse emergencies so `MCA 7.7+`'s `WanderOrTeleportToTargetTask` pathfinding cooldown cannot stall
  an `mca:guard` inside blast range.
- **Added dedicated Realm RPG: Sea Dwellers (`seadwellers`) integration on Forge 1.20.1 and NeoForge 1.21.1.**
  - Bridges all eligible underwater Mermorph villager/trader NPCs automatically on discovery and chunk load (the 11
    distinct Mermorph entity types on 1.20.1 `2.9.9`, and variants `1..12` on `seadwellers:mermorph` read via
    unobfuscated `DATA_variant` reflection on 1.21.1 `1.0.2_25.09.2026` Remastered) with persistent `RESIDENT` MCA
    identities, underwater air maintenance, nested bounding boxes, and aquatic MCA villager voices, while keeping
    `seadwellers:random_mermorph`, `seadwellers:ocean_dragon` (and its quests), wildlife, and hostiles untouched.
  - Preserves 1-for-1 native bartering (wrapping crouch state so Sea Dwellers never consumes entire stacks), accessible
    via MCA's **Trade** button, crouch + right-click, or `/mcamobcompat character trade`, along with underwater MCA
    `Follow` / `Stay` / `Move` swimming navigation, Seashell role/variant continuity (`seashell_of_*` /
    `seashell_of_random`), and Heart of the Sea conversion protection for MCA villagers and bridged Wandering Traders.
  - Adds optional server config `[sea_dwellers] useAquaticMcaAppearance` (`false` by default — keeps Sea Dwellers' own
    models, textures, and animations). Enabling it live-switches eligible Mermorphs to original aquatic MCA villager
    artwork (48 role outfits across 12 roles, 24 translucent gill/scale/fin overlays across 6 lineages, 6
    bioluminescent glow maps, and subtle swimming lean) via `AquaticRenderLayer` without respawning or altering
    identities, hearts, or offers.
- **Added dedicated [Let's Do] Vinery (`vinery`) Wandering Winemaker support on Forge 1.20.1 (`1.4.41`) and NeoForge 1.21.1 (`1.5.6`).**
  - Recognizes `vinery:wandering_winemaker` in `WanderingTraderAdapter` (gated by `[modules] vinery = true` and
    `[wandering_traders] includeVinery = true`) and keeps Vinery's caravan mule (`vinery:mule`) unbridged and free of
    character identities. Pre-existing world Winemakers gain bridging automatically on chunk load while preserving
    existing offers and remaining visit timers; any Winemaker previously linked through a generic trader entry reuses
    its existing MCA person and hearts and upgrades its `wandering_trader/*` outfit once to one of 4 shipped vintner
    outfits (`wandering_winemaker/0`–`3`).
  - Plain right-click opens MCA's social screen (showing MCA's **Trade** button once eligible), while crouch +
    right-click and `/mcamobcompat character trade` open the live Vinery merchant menu directly. Offers, custom item
    data, prices, remaining uses, busy-customer locks, movement, and departure timers stay native to Vinery; when
    bridging or MCA interaction is disabled or Vinery is absent, dedicated servers start normally and native Vinery
    trading continues untouched.
  - Preserves caravan `vinery:mule` leashes across the visit, archives known Winemakers on natural departure
    (`DepartureCause.DEPARTURE`), honors `[wandering_traders] allowSettlement` (and MCA **"Ask to stay"** /
    `/mcamobcompat character settle`), and unleashes accompanying `vinery:mule`s cleanly without dropping Lead items
    (`message.mcamobcompat.settle.mules`).
  - Also syncs the Vinery policy bit (`Policy.VINERY_WINEMAKERS`) in `mcamobcompat:proxy_policy` and adds optional tags
    `vinery:wandering_winemaker` to `#mcamobcompat:humanoid_npc` and `vinery:mule` to `#mcamobcompat:horse`.
- **Tests:** the MCA binding probe checks the hook's target and MCA's Trade button's `trader` constraint in every
  probed MCA build (Forge 7.6.20 to 7.7.2, NeoForge 7.7.13 to 7.8.0-beta.1); `HookPluginTest` covers the hook's
  arming and now resets before each test as well as after, since on NeoForge a real MCA class can record its real
  injections first. Added unit tests `SeaDwellerRoleTest` (plus 120-outfit and overlay/glow checks in
  `ClothingResourcesTest`, `VanillaPolicyTest` Vinery ID checks, and `ProxyPairCodecTest` policy flag checks), GameTests
  `aTradersPersonShowsMcasTradeButton`, `GuardMeleeGameTests`
  (`unbridgedNativeGuardCardinalAndDiagonalMelee`, `adoptedBridgedGuardDiagonalMelee`,
  `enlistedNativeGuardCardinalMelee`, `enlistedNativeGuardDiagonalAndSizedMelee`, `enlistedFromStayCivilianMelee`,
  `mcaProfessionGuardClosesAndDamagesZombie`, `friendlyGuardsDoNotTargetEachOtherThroughProxyPush`,
  `enlistedCrossbowGuardStillShootsAndDamagesZombie`, `entityVitalsMirrorSyncsMaxHealthDamageHealAndArmor`),
  `SeaDwellersGameTests` (`defaultIntegrationIdentityAirAndExclusions`,
  `routingSingleItemBarterConversionGuardAndSeashellContinuity`,
  `liveAquaticAppearanceTogglePreservesIdentityHeartsAndRole`,
  `underwaterFollowStayMultiplayerHeartsAndDeathCleanup`), and `VineryGameTests` / `VineryRestartGameTests`
  (`-PwithVinery`, plus multi-JVM restart & legacy-upgrade phases `-PvineryRestartPhase=save|verify|stageLegacy|verifyLegacy`),
  verified with and without Vinery and Sea Dwellers on both 1.20.1 Forge and 1.21.1 NeoForge.

## 0.3.4

- **Fixed: Pillagers, Witches and Illagers greeted players and complained when hit.** Two causes:
  - A character's hidden MCA person stands inside its body, so a sword's sweep, a splash potion or a blast aimed at
    the body reached the person too, and MCA's own `hurt` reacted before this mod's attack-event veto: the person
    said MCA's hurt lines ("Ouch! Why did you hit me?"), lost hearts, and raised the bounty that makes MCA's guards
    nearby warn and then attack the player. Every character's person was exposed to this, a guard's or a recruit's
    included. A new optional hook on MCA's villager `hurt` (`McaProxyHurtHook`, contract `mca.proxy_hurt`) refuses
    every hit on a hidden person but this mod's own relay (and an operator's `/kill`) before MCA reacts; a hit on
    the guard or the recruit itself still reaches MCA as an assault, as before. Without the hook the attack event
    still refuses the damage, and `/mcamobcompat characters adapters` reports it.
  - The greetings came from MCA: Conversations, which picked a raider's person like any MCA villager. A hostile
    character's person now carries the scoreboard tag `mcamobcompat_hostile`, and MCA: Conversations 1.8.5 never
    picks such a person to greet a player, reply in chat or show interest. The tag is a family contract
    (`FAMILY_COMPATIBILITY.md` rule 8), pinned by `HostileTagContractTest`.
- **Each kind of Illager is dressed for its kind** (`IllagerOutfit`). Every Illager's person used to wear one of the
  four Pillager coats. Ten outfit kinds are added, four variants each, beside the Pillager's coat: brute
  (Vindicator), heavy (shield-bearers and knights), conjurer (Evoker), illusionist (Illusioner), necromancer,
  alchemist, pyromancer, cryomancer, scholar and engineer. The vanilla Illagers and the curated types of Illager
  Invasion, Savage & Ravage, It Takes a Pillage, Friends & Foes, Enchant with Mob, Illage and Spillage, Illager
  Revolution, Dungeons Mobs and Illager Additions each have a kind; any other Illager is judged by its type name,
  its spells, its armour and what it holds, and a datapack names a kind outright with the entity type tag
  `mcamobcompat:illager_outfits/<kind>`. A person still in a Pillager coat this mod gave it is re-dressed once. New
  server option `[illagers] archetypeOutfits`, on by default.
- **Fixed: guards made from villagers lost MCA's Follow.**
  - Guard Villagers follows only a player with Hero of the Village (its own `followHero` default) and only once that
    player is ten blocks away, so MCA's Follow was accepted and the guard stayed where it was; and MCA's screen,
    which offers Follow, Stay and Move by MCA's own order, then showed no Follow. A following guard is now walked to
    within four blocks of its player, and teleported beside them past sixteen where Guard Villagers' own
    `guardTeleport` allows it; a guard with an enemy fights first. New server option
    `[guard_villagers] guardFollowWithoutHero`, on by default, which overrides Guard Villagers' Hero of the Village
    rule for bridged guards; off, that rule decides, and MCA's Follow is refused with the reason for a player it
    would not follow.
  - MCA's order on the person and the native order on the actor are kept as one order, both ways, once a second and
    whenever MCA's screen is opened on the actor: an order given in Guard Villagers', Villager Recruits' or Villager
    Workers' own screen now shows on MCA's screen, so its buttons match what the actor is doing. Before, MCA's state
    only ever went down to the actor.
  - MCA's Go Home walks a guard home: the guard is released, and MCA's walk home is replayed onto it. Before, MCA
    said the villager was on its way and nothing moved; a recruit or a worker refuses it with the reason, since it
    goes where its own mod sends it.
- **Hardened: an actor's own fight is never ended from its person's side.** The target mirror between an actor and
  its person pushed an empty target on the person up to the actor, which could clear a guard's or a recruit's target
  mid-fight, again and again wherever that target was refused on the person. The person's side now clears the
  actor's target only to withdraw an add-on's own order it had pushed up (MCA: Crime's pursuit). Reports of Villager
  Recruits wandering in combat on NeoForge 1.21.1 were investigated there: in skeleton arenas, owned and following
  recruits with their persons fought and won as unbridged ones did, and nothing else in this mod was found to take a
  recruit's target away. On this build the recruit combat GameTests show the same.
- **Tests:** unit tests for the Illager outfit kinds (every curated Illager has one), the target mirror's decision,
  the order reconcile and the hurt hook's contract; the clothing resource check covers the forty new textures;
  `HostileTagContractTest` pins the tag; the MCA binding probe now checks the hurt hook's target in every probed MCA
  build (7.6.20 to 7.7.2, where it is `m_6469_`). New GameTests: `aStrayHitOnARaidersPersonDrawsNothingFromMca`,
  `eachVanillaIllagerIsDressedForItsKind`, `anIllagerInAnOldRaidersCoatIsRedressedOnce`,
  `aGuardFollowsItsPlayerWithoutHeroOfTheVillage`, `anOrderOnGuardVillagersOwnFlagsShowsOnMcasScreen`,
  `anEmptyPersonNeverEndsTheGuardsFight` and `aHitThatWasNeverTheGuardsIsRefusedBeforeMca`.
  `aPersistedMcaOrderIsNotAppliedAgainAfterARestart` now expects MCA's screen to show the guard's own release, and
  `vanillaIllagersGetIsolatedOutlawPersonsAndTrackDespawns` each vanilla Illager's own outfit.

## 0.3.3

- **Fixed: talking to a Wandering Trader's MCA person disconnected the player on MCA 7.7.2.** When MCA's own
  "stay" answer was admitted for a visiting trader, the dialogue-answers hook (`McaDialogueHook`,
  `CharacterActions.dialogueAnswers`) replaced MCA's answer list with an `ArrayList`. MCA 7.7.2 checks the
  classes inside its Java-serialized packets and admits only the `LinkedList` it builds itself for
  `InteractionDialogueResponse`, so the client refused the packet ("Invalid MCA packet
  InteractionDialogueResponse … Class is not allowed in this MCA packet") and dropped the connection without a
  crash report. The hook now rewrites MCA's own list in place, so the list keeps whatever class MCA uses, and
  admits nothing if that list cannot be changed. Earlier MCA builds had no class check, so 0.3.2 broke only on
  7.7.2. Workaround for 0.3.2: `[wandering_traders] allowSettlement = false` in the world's server config.
- **Tests:** `-PmcaDev77` GameTests now run on MCA 7.7.2 (was 7.7.1-alpha.2). The trader dialogue GameTest
  checks that the answer list keeps MCA's own class and round-trips MCA's real dialogue packet through
  7.7.2's decoder; against 0.3.2's code it fails with the original error.

## 0.3.2

- **Full Better Mob Combat & Better Mob Combat - Reimagined animation compatibility:**
  - **Multi-backend animation bridging (`AnimationBridge`, `BetterMobCombatModule`, `BetterMobCombatReimaginedModule`):**
    Bridged NPCs rendered as MCA villagers now play full one-handed, two-handed, dual-wield, multi-hit combo,
    and modded Better Combat weapon animations from both **Better Mob Combat** (`bettermobcombat`, via
    **Mob Player Animator** `mobplayeranimator`) and **Better Mob Combat - Reimagined**
    (`better_mob_combat_reimagined`, including ranged bow/crossbow aim and release recoil states), with
    all optional-mod bindings kept strictly reflective and safe when neither mod is installed.
  - **MCA villager model & layer alignment (`McaModelAnimationHook`, `CharacterRenderHandler`):** Added a
    client-only `@Pseudo` model mixin across all MCA package roots (`forge.net.mca`, `forge.net.conczin.mca`,
    `net.conczin.mca`) that coordinates PlayerAnimator/Reimagined poses with MCA's villager model —
    preserving sleeping/dying priority, MCA panic-arm animation, seated mounted legs, child head anchoring,
    1.20.1 torso-to-breast alignment, `*wear` clothing overlay syncing, PlayerAnimator body/limb bends, and
    neutral poses in dialogue/quest UI portraits.
  - **MCA 7.7+ melee attack bridge (`McaCombatTaskHook`, `BetterMobCombatBridge`):** Added an optional
    server-safe `@Pseudo` mixin on MCA's `ExtendedMeleeAttackTask` so MCA 7.7+ villagers using Better Mob
    Combat share delayed upswing and weapon-range compatibility without loading any client classes on
    dedicated servers.
  - **Configuration:** Added COMMON `[modules] betterMobCombat` (default `true`) alongside client
    `[rendering] animationBridge` (default `true`).
- **MCA villager voices for all NPCs (incorporating & extending PR #1 by James-bb-ALT):**
  - Bridged characters currently rendered as their MCA persons now use MCA's gendered and pitched villager
    voices (`hurt`, `scream`, `yes`, `no`, `celebrate`, sleeping `snore`, and ambient silence), honouring
    MCA's own `useMCAVoices` / `useVanillaVoices` configuration (`McaBinding`, `CharacterVoices`, `CharacterSoundHandler`).
  - Extended beyond Guard Villagers to Villager Recruits, Villager Workers (including both villager and
    `entity.generic.hurt/death` fallback sounds), Wandering Traders, Pillagers, Witches, and Vanilla/Modded Illagers,
    with sound-family matching and closer-unpaired-entity anti-hijack guards.
  - Fully configurable under client `[voices]` (`mcaVoices` master switch plus per-category toggles
    `guardVillagers`, `recruits`, `workers`, `wanderingTraders`, `pillagers`, `witches`, `illagers`, all `true` by default).
- **Complete Illager support (Vanilla, Illager Invasion, and popular Illager mods):**
  - Added full character bridging (`IllagerAdapter`, `VanillaPolicy`) for vanilla `Vindicator`, `Evoker`, and
    `Illusioner`, plus humanoid Illagers from **Illager Invasion** (`illagerinvasion`), **Savage & Ravage**
    (`savage_and_ravage`), **It Takes a Pillage** (`takesapillage`), **Friends & Foes** (`friendsandfoes`),
    **Enchant with Mob** (`enchantwithmob`), **Illage and Spillage** (`illageandspillage`), **Illager Revolution**,
    **Dungeons Mobs**, **Illager Additions**, `#mcamobcompat:illager` datapack tags, and auto-detected humanoid
    `AbstractIllager` subclasses (excluding `#mcamobcompat:excluded_illagers` minions/beasts/machines).
  - Individually configurable under server `[illagers]` (`enabled`, `appearance`, `vindicators`, `evokers`,
    `illusioners`, `illagerInvasion`, `savageAndRavage`, `itTakesAPillage`, `friendsAndFoes`, `enchantWithMob`,
    `illageAndSpillage`, `otherModdedIllagers`, `autoDetectModdedIllagers`, all enabled by default).
- **Carry On placement and Pillager pickup fixes & hot-path optimizations:**
  - **Despawn tracking & zero-allocation fast paths:** Extended `VanillaDepartures` despawn tracking to all hostile
    Illagers (`GuardProxyHandler`), and guarded `getPersistentData()` checks behind `GuardIdentityStore.hasRecord`
    and adapter lookups (`GuardProxyHandler`, `GuardDamageRelayHandler`) so non-character mobs allocate no NBT tags.
  - **Floor placement while carrying:** A carried character's hidden MCA identity now parks 12 blocks above
    its carrier and shrinks to `0.01 x 0.01` (`CharacterTransport`, `ProxyShapeHandler`, `ProxyPairs`), so the
    carrier's crosshair or eye ray can never strike the invisible identity hitbox instead of the floor block
    when putting a Pillager (or any carried character, including captains with banners) back down.
  - **No more picking up the hidden MCA identity:** `GuardBridgeHandler` now cancels `OFF_HAND` interaction
    packets on hidden proxies (closing Vanilla/Carry On off-hand fallback after a `MAIN_HAND` refusal),
    cancels main-hand clicks hitting a hostile adapter's hidden proxy instead of letting them fall through,
    and forwards valid Carry On pickup gestures hitting a proxy directly to its live actor cleanly instead
    of ever letting Carry On grab the MCA proxy and leave the native Pillager walking around loose.
  - **Steady render views while carrying:** `ClientProxyPairs` only invalidates `CharacterRenderViews` when a
    received `Pair` actually changed, eliminating repeated re-builds every 5 ticks while a character is carried.
    An identity that arrives after its unchanged pair is still hidden and narrowed, so its box never stays
    full-size on the client.

- **MCA 7.7.2:** `McaBindingProbeTest` also replays MCA 7.7.1-beta.6 and 7.7.2 (latest, 2026-12-01); the binding
  resolves unchanged.

## 0.3.1

Vanilla Pillagers, Witches and Wandering Traders are MCA people, on both loaders, with nothing but MCA needed.
The native mob stays the body and a real, hidden MCA villager is the person behind it, as for guards,
recruits and workers. The design and capability table are in
[docs/COMPATIBILITY.md](docs/COMPATIBILITY.md); how to play with them is in
[docs/VANILLA_NPCS_AND_ILLAGERS.md](docs/VANILLA_NPCS_AND_ILLAGERS.md).

- **Witches stay hostile, dressed as witches.** Every vanilla Witch (`[witches] enabled, appearance`)
  -- plus Special Mobs' (`specialmobs`) themed Witch subclasses when `[witches] includeSpecialMobs` is on --
  gets a persistent MCA person, drawn as that person in one of four witch-style MCA outfits (brimmed dark hat/hood
  with transparent face window, laced robes and potion vials). Its AI, potions, raids, hut spawning, loot
  and despawning stay vanilla's. Its person is isolated, homeless, talks only while the Witch provably
  cannot fight (`NoAI`, no target, not aggressive, no raid), takes talk and gifts but no ring, order, job
  or home, and dies once as an outlaw with no grief or assault.
- **Instant fresh-spawn conversion.** Freshly spawned characters (spawn eggs, commands, natural/raid spawns)
  now create and sync their MCA person on the same server tick (`GuardProxy.createImmediate`, flushed at
  level/server tick end), while the client holds off rendering the native body briefly for brand-new actors
  that are about to receive MCA appearance (`CharacterRenderHandler`), avoiding any visible model pop-in.
- **Role outfits and greetings.** Serving recruits, workers, nobles and cooks can be drawn in role-specific
  MCA outfits (`[characters] roleOutfits`, client `[rendering] roleOutfits`, four variants each) over their
  own clothes without modifying the saved person (`CharacterRole`, `CharacterRenderViews`). Serving guards,
  recruits, workers and cooks also greet the player they serve with role-aware MCA lines (`[characters]
  roleDialogue`, `RoleDialogue`).
- **Carry On transport.** With Carry On installed (`[modules] carryOn`, `[carry_on] carryCharacters`),
  picking up a character's actor opens a durable `TRANSPORT` operation (`CharacterTransport`), keeps the
  hidden person with the carrier (across dimensions and restarts, using bounded temporary chunk tickets when
  needed), renders carried actors as their MCA persons, and reunites the exact pair on placement. Hidden
  persons themselves can never be picked up.
- **Animation bridge.** On Forge 1.20.1 with an audited Mob Player Animator build (`1.3.3`, used by Better
  Mob Combat), `[rendering] animationBridge` lends the actor's animation state to its render view for each
  draw (`AnimationBridge`) so attack animations play on the MCA model.
- **MCA Reborn `7.8.0-beta.1` compatibility.** Adapted `McaBinding`, `McaEditorBridge`, and `McaDialogueHook`
  for MCA `7.8.0-beta.1+1.21.1`: visual scale fallback (`getVisualVerticalScaleFactor`), residency renames
  (`reconcileVillageMembership` / `leaveVillage`), editor payload narrowing via
  `VillagerEditorSyncRequest#createEditorPatch`, and one-shot dialogue selection admission across
  `Dialogues#selectAnswer` / `Answer#isValidForConstraint` for visiting Wandering Traders.
- **Townstead visual layer mirroring.** With Townstead (`townstead`) installed, `[modules] townstead` and
  client options `[rendering] townsteadLayers`, `townsteadScale`, and `townsteadLivery` (all `true` by
  default) reflectively mirror Townstead Roots appearance layers (skin tints, skin overlays, attachments,
  custom eyes, alternate species rigs, build proportions, senior hair, and state forms), life-stage scaling
  (plus 1.21.1 body-scale attribute), and armor livery onto living MCA render views (`TownsteadRenderBridge`),
  preserve alternate species outfits against human role outfits, and release view IDs on eviction or unload.

- **Pillagers stay hostile.** Every Pillager gets a persistent person, drawn as that person in a
  raider's outfit (MCA clothing, four of them), in its own crossbow and bow poses, a crossbow's charge
  drawn as it runs. Its AI, raids, patrols, captaincy, loot and despawning are vanilla's. Its person
  talks only while the Pillager
  provably cannot fight (AI off, no target, not aggressive, no raid), and then takes talk and gifts but
  no ring, order, job or home. Killing one is no assault on a villager: its person dies once, as an
  outlaw, without grief or lost hearts.
- **Wandering Traders are visitors.** A plain click opens MCA's screen for its person, a crouching
  click (and MCA's Trade button) its own shop with its real offers. It keeps its llamas, potions,
  timer and departure, takes no home, job or village, and refuses resident-only MCA actions with an
  offer to settle. A player it likes can ask it to settle: the same person becomes an ordinary
  resident where it stood, with its belongings, through a journaled `SETTLE` transition. MCA's own
  "Ask to stay", the answer MCA keeps for its adventurers, is offered in its conversation and decided by
  MCA's own rules (chances, memory, village room); `/mcamobcompat character settle` and the chat offer
  do the same (operators: `characters settle-visitor`).
- **Isolated persons.** Neither person is ever a target, or targets anything: a mob that picks one has
  the choice cancelled rather than redirected to the actor, and no guard is sent after it.
- **Hidden through potions.** Vanilla works out an entity's invisibility again from its effects in that
  entity's own tick, so an effect arriving on a person, renewed, removed or running out cleared its
  invisible flag until the next tick: a raid witch's splash reaches the person beside its
  Pillager, and an add-on's effect lands on a guard's person by design. A person whose effects changed
  is now hidden again at the end of its level's tick, for every bridged actor.
- **Enlisting beside MCA: Crime.** The crouching click that enlists an MCA villager as a guard is now
  claimed at the click's first packet, as well as its second. MCA: Crime's NeoForge 1.21.1 build reads
  that first packet for its armed menu, so there the click that enlisted a villager also opened Crime's
  menu; it now only enlists, as on Forge. A plain armed click still opens Crime's menu.
- **Checked at MCA's own boundaries.** Every MCA command and dialogue request for these persons is
  checked on the server, for the player who sent it, before MCA acts: actor present and in reach,
  association current, integration on, social access now. A new optional hook, `mca.dialogue`, guards
  MCA's dialogue requests, and a second, `mca.dialogue_answers`, admits MCA's own "stay" to a visiting
  trader's main menu. Without MCA's command hook, MCA's screen stays closed for them.
- **Departures.** A trader whose timer ran out, or a Pillager that despawns, takes its person along:
  the record becomes `DEPARTED` with its cause, a person anybody knew is archived (everything MCA saves
  for them), and a person nobody met leaves nothing behind. A person not loaded then is finished when
  it loads.
- **Options.** `[pillagers] enabled, appearance` and `[wandering_traders] enabled, appearance,
  allowSettlement` in the server config, all on by default. Off suspends: nobody is deleted, and the
  same person resumes.
- **API.** `MobCompatibilityAPI.characterInfo`, `maySocialize`, `isHostileCharacter` and
  `isVisitorCharacter`: a character's standing (service, hostile, visitor, resident) and lifecycle,
  for MCA add-ons.
- **Save and network.** Character records are schema 5 (additive: departure cause, time and archive);
  a 0.3.0 build opens a schema 5 world read-only. The network protocol is 3: a policy message tells
  clients the server's routing and appearance choices per adapter, and 0.3.0 clients are refused.
- **Item use drawn.** A person view now takes its actor's item use, so MCA's model draws what vanilla
  draws for any entity: a crossbow's charge (the arms and the string), a drawn bow, a raised shield, a
  potion drunk.
- **Tests.** A GameTest suite for both characters (`mcamobcompat_vanilla`, 33 tests) runs with every
  GameTest run, and alone with MCA only (`-PmcaOnly`): a real five-wave raid to its victory, a real
  patrol and an outpost captain, each beside an unbridged control run; unloading and reloading in either
  order; a change of dimension; a departure while the person is unloaded; MCA's own "stay"; a settled
  resident following, working, sleeping and marrying; a person kept hidden through its effects; and
  timing runs. Three more run with MCA: Crime (`-PwithCrime`).

### Villager Recruits and Villager Workers at Guard Villagers' parity

A recruit or a worker is now as complete an MCA citizen as a Guard Villagers guard. Every guard behaviour,
set against both, is in [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) and
[docs/COMPANIONS_AND_RECRUITMENT.md](docs/COMPANIONS_AND_RECRUITMENT.md),
with the reason for every difference. Every new option defaults to what an existing world already does, except
village defence, which is what parity asks for: `[recruits] protectMcaVillagers` is on, as `protectMcaVillagers` is
for guards, so idle recruits now answer an attack on an MCA villager or a worker, and guards now answer an attack
on a worker. Turning either option off restores the earlier behaviour.

- **Recruits defend the village's people, on their own terms.** A mob that attacks or targets an MCA
  villager or a worker, or a creeper an MCA villager runs from, now alerts nearby idle recruits as it
  alerts guards (`[recruits] protectMcaVillagers`, `helpRange`, `maxAlerted`, `retaliateAgainstPlayers`).
  Only a recruit on the neutral or aggressive stance, not holding fire and not a noble, is sent, and only
  where Recruits' own `canAttack` lets it attack: never its owner, the one it protects, its team, an ally
  or a treaty. Each mod's defenders follow their own adapter and options; a recruit reads no
  `[guard_villagers]` option. A worker is a civilian: guards and recruits defend it, and it is never sent.
- **MCA: Crime.** A restrained person's recruit or worker is held through Recruits' own hold, and given
  its order back when the restraint ends, as a guard stops following and patrolling. With
  `[recruits] lawEnforcement` on (still off by default), Crime's pursuit of a wanted player reaches the
  recruit, within its owner's orders and its faction's diplomacy (`[recruits] followAddonTargets`).
  Workers are never law enforcement.
- **Friendly fire and nameplates, as options.** `[recruits] preventFriendlyFire` and
  `[workers] preventFriendlyFire` (off) stop one choosing an MCA villager as its target, except on raid
  stance or in defence of itself, its owner or the one it protects. `[recruits] showNameTag` and
  `[workers] showNameTag` (off) set the person's nameplate always shown, as `guardShowNameTag` does.
- **Patrols and caravans are visitors.** An unowned recruit with Recruits' despawn timer running takes no
  home or village until a player hires it. Recruits' own despawn of one is a departure: the person is
  archived if anybody knew them, and otherwise forgotten with the family-tree entries MCA made for them. A
  person who leaves the world for good is first taken off their village's residents, as MCA lets a
  resident go; an enlisted person whose recruit is removed comes home instead.
- **Shops.** `/mcamobcompat character trade` opens the shop of the character you look at: a Workers
  merchant's stall for its customers (as their crouching click does) or a Recruits noble's hire screen.
  MCA's own Trade does the same where MCA shows it, which is only for a person whose profession trades.
- **Drawn mounted.** A mounted recruit (a horseman on its horse, a nomad on its camel) drawn as its
  person sits facing with its mount, as vanilla draws any rider.
- **Clothes kept.** MCA re-dresses a villager whose profession changes. The profession this mod gives a
  serving person, or gives back when they come home, is no change of job, so the person now keeps their
  clothes through enlistment, the way home and the reassertion of a guard's profession. Guards were
  affected too.
- **Classification and API.** Every recruit type and worker job is in `mcamobcompat:humanoid_npc`, and
  none is in `guard`. Two new events: `CharacterInteractEvent`, a plain click on any character's actor,
  which `GuardInteractEvent` now extends, and `CharacterIdentityCreatedEvent`, posted when any character's
  actor gets a new person. `CharacterInfo` names each adapter (`GUARD_VILLAGERS`, `RECRUITS`, `WORKERS`,
  `PILLAGERS`, `WANDERING_TRADERS`).
- **Crossfire** (`[combat]`, both on): an NPC's accidental hit on an ally, or its stray hit on a neutral
  MCA villager or worker, is cancelled; a war, a deliberate target, self-defence and anything a player or
  a monster does still land.
- **Guards' diagnostics.** `/mcamobcompat guards status` and `guards proxies` count guards only; every
  other character is in `characters status`.
- **Client.** `[rendering] nativeRenderTypes` lists entity types this client always draws with their own
  mod's renderer.
- **Upstream.** Villager Workers 2.1.0 (adding the craftsman and the storekeeper) is the dev runtime, and
  the binding is probed against 2.0.3 and 2.1.0. Villager Recruits 1.15.2 now has a NeoForge 1.21.1 build,
  so the Recruits adapter is available on NeoForge 1.21.1 as well; Villager Workers still has none there.
- **Cost.** A bridged recruit costs more server time than an unbridged one, and the gap grows with the
  number of persons in range: in the GameTests' timing runs the mean server tick with 20, 100 and 250 recruits was
  1.14, 4.20 and 18.12 ms bridged against 1.01, 2.89 and 5.22 ms unbridged on Forge (0.42, 2.99 and 9.64 against
  0.23, 0.93 and 2.91 ms on NeoForge). Most of it is Recruits' own village-defence goal looking through every
  villager near each recruit, every person included; this mod's own code was about 3% of the server thread's
  samples. Narrowing that search would need a hook into Recruits, which this mod does not add.
- **Tests.** New GameTests for each behaviour above, the combat, the timing, one person's whole journey
  through a recruit's life, a faction war and a dimension change; a registry-driven audit of every Recruits
  and Workers entity type; unit tests for Recruits' rules and the crossfire policy; and a production stage
  in which two real clients check the nameplates, the mounted view, the merchant's stall and one character
  edited by both of them at once.

## 0.3.0 (unreleased)

Native characters. Guard Villagers' guards, Villager Recruits' recruits and Villager Workers' workers
are now MCA people: the native NPC is the body, and a real, hidden MCA villager is the person behind
it. This release also contains everything listed under 0.2.2, which was never released on its own.
The design, capability table and tested builds are in
[docs/COMPATIBILITY.md](docs/COMPATIBILITY.md); how to play with it is in
[docs/COMPANIONS_AND_RECRUITMENT.md](docs/COMPANIONS_AND_RECRUITMENT.md).

- **Villager Recruits and Villager Workers** (audited at 1.15.2 and 2.0.3 for Forge 1.20.1). Every
  recruit, companion, noble and worker gets a persistent MCA person, adopted in place: its UUID, owner,
  equipment, progression and assignments are untouched. Adapters are chosen Workers, then Recruits,
  then Guard Villagers, so a worker has one person. A plain click opens MCA's screen, a crouching click
  opens Recruits' or Workers' own screen, and MCA's Follow, Stay and Move become Recruits' own orders,
  for the owner only. For a worker, Move means back to work. A promotion moves the person to the
  promoted body; if the new body never arrives, the old one is restored.
- **Recruits never takes an MCA villager.** Its profession conversion and its noble conversion are
  refused for MCA villagers (the profession is put back), and a noble's hire of an MCA villager enlists
  the same person through Recruits' own payment and ownership, or is refused unpaid
  (`[recruits] villagerConversion`). Vanilla villagers convert exactly as before.
- **Drawn as their MCA persons.** Clients draw guards, recruits and workers with MCA's own renderer:
  face, skin, hair, clothes, dyes, custom skin and genetic proportions, in the NPC's own walk, swing,
  arm poses, items, armour and mount. A portrait of the hidden person (MCA: Conversations, MCA: Quests)
  shows the person. The NPC keeps its own hitbox, reach and stats. Each mod's look is a server option
  (`guardAppearance`, `[recruits] appearance`, `[workers] appearance`), and `rendering.mcaAppearance`
  in the new `mcamobcompat-client.toml` lets a player keep each mod's own models.
- **MCA's editor on native NPCs.** MCA's villager editor on a guard, recruit or worker opens MCA's own
  editor for its person. Saves go through MCA's own request, checked and rebuilt first: session, range,
  generation and conflicts; cosmetic fields for whoever `[characters] editorPermission` admits,
  administrative fields for `editorAdminPermissionLevel`; bounds, size and no change to a child. A
  conflicting save is refused and the editor reopens on the latest version.
- **Enlistment and the way home.** The recruit gesture now makes an MCA villager a real Guard
  Villagers guard, holding the weapon, with the same person behind it (`guardRecruitmentMode`,
  `NATIVE_GUARD` by default; `MCA_PROFESSION` is the 0.2 behaviour), initialised as Guard Villagers'
  own conversion initialises one, the player's reputation with it included. `/mcamobcompat character enlist
  <role>` gives any native role through the native mod's own hiring and costs, and `/mcamobcompat
  character release` brings the person home: visible again where the NPC stood, with everything it
  carried in their own inventory, their old job and their old MCA order. No death, loot or grief.
  Every change of body is a journaled transition, stamped on both entities and recovered at start
  without guessing; a payment is refunded exactly when an enlistment fails.
- **Commands.** `/mcamobcompat character info|controls|enlist|release` for players, and `/mcamobcompat
  characters status|inspect|adapters|transitions|repair` for operators. The other subcommands still
  need permission level 2.
- **Save format 4.** Records gain an adapter, an origin, a lifecycle state, an association
  generation, an appearance revision, a civilian life and a 16-entry transition journal. Schemas 1 to
  3 migrate in place, keeping every UUID, name, hearts ledger and proxy link.
- **Protocol 2** for `mcamobcompat:proxy_pair`: one association per character, with both runtime ids,
  the dimension, the generation (an older message never replaces a newer one), the appearance
  revision and the adapter's capabilities. A 0.2 client is refused at login.
- **Fixed:** an MCA order that merely persisted on a person was applied again at every restart, over an
  order given through the native mod's own screen. The order last applied is now remembered on the
  person, and an order is carried out once per change.
- **Optional hooks.** Four string-targeted, optional Mixin injections: MCA's editor save, and three
  Recruits conversions. Their landing is counted at start; a feature whose hook did not land refuses
  safely and says so. This is the first Mixin use in this mod; why is recorded in the compatibility
  document. The build's foreign-name scan allows the dotted names in exactly five classes.
- **NeoForge 1.21.1.** Villager Recruits and Villager Workers publish no NeoForge 1.21.1 build, so
  there both adapters report themselves unavailable, at start and in `characters adapters`. Every
  configuration key exists on both loaders.
- **API:** `MobCompatibilityAPI.isCharacterActor`, `characterIdentity`, `characterActor` and
  `characterUuid`.
- **Tests:** unit tests for schema 4 migration, transition recovery, the editor patch policy, the hook
  plugin and the Recruits and Workers bindings against their audited jars. New GameTests: the character
  suite in the core namespace, plus `mcamobcompat_recruits` and `mcamobcompat_workers` (`-PwithRecruits`,
  `-PwithWorkers`). The production probe now covers drawing, the editor across two clients, native
  screens, enlistment and the way home.

## 0.2.2 (unreleased, included in 0.3.0)

Bridged guards under the sibling add-ons' law. Every MCA add-on acts on the villager it can see, and
for a bridged Guard Villagers guard that is the hidden MCA proxy; three gaps in the pairing meant the
guard itself never noticed.

- **Targets travel both ways.** `GuardProxySync` mirrored the guard's target onto the proxy and
  nothing back, so an order another add-on gave the proxy (MCA: Crime's `setTarget` on the responder
  it picked to pursue a wanted player) lasted one tick and the guard never moved. Whichever side
  changed since the last agreed target now wins, the guard winning a tie; a player target is pushed up
  only under the new `[guard_villagers] followAddonTargets` (default on), and an MCA villager never
  while `preventGuardFriendlyFire` is on, so the friendly-fire handler and this cannot churn.
- **A proxy has a home village.** MCA's own `Residency.seekHome()` is asked at creation and retried
  every ten seconds while the guard is outside every village, so MCA: Crime (which charges a deed to
  the victim's home village) and MCA: Reputation name one community for an assault on a bridged guard.
  Three new binding lines (`getResidency`, `seekHome`, `getHomeVillage`) appear in the diagnostics.
- **Crime's effects reach the guard.** `mcacrime:restrained` and `mcacrime:sand_blinded`, the two
  effects MCA: Crime registers, are copied from the proxy onto the guard once a second and removed with
  it, and a restrained proxy holds its guard in place and clears its follow and patrol orders. Reached
  by registry id only; an install without MCA: Crime does nothing. Custody itself stays on the proxy.
  The server log says once at start which of the two the installed MCA: Crime registers, and warns if
  it registers only one. (An earlier draft of this release also listed a `wounded` effect, which no
  MCA: Crime build registers; it was never mirrored and is gone from the list.)
- **The MCA binding is probed against every supported MCA build.** `McaBindingProbeTest` replays
  `McaBinding` against each build in `mca_probe_versions`, each in its own class loader: on Forge the
  six-build fleet every family add-on probes, on NeoForge five 1.21.1 builds from 7.7.0 to
  7.7.36-beta.3. A member MCA renames in another supported release now fails `check` instead of
  quietly disabling a feature on a server. The family-tree members that spawn rollback reflects at call
  time (`father`, `mother`, `children`) are checked too.
- `GuardProxySyncTargetTest` pins the target-agreement rules, `ProxyEffectsContractTest` pins the
  mirrored effect ids to the ones MCA: Crime registers, a `mcamobcompat_crime` GameTest suite
  (`-PwithCrime -PcrimeJar=<path>`) checks against a real MCA: Crime jar that both effects on a proxy
  reach its guard and that `restrained` leaves with the proxy's, and the Forge/NeoForge parity
  manifest is re-recorded with the new files (`python3 scripts/parity.py --write`).

## 0.2.1

Guards that are real MCA villagers, villagers that see a creeper coming, mounts that refuse riders
they cannot carry, and support for Icy's Better Horses, Alex's Mobs and MCA 7.7.

Released for Forge 1.20.1 and NeoForge 1.21.1 together, with the same features, configuration,
commands and datapack tags on both, and one version number: the Forge build goes from 0.2.0 to
0.2.1, and the NeoForge build, released as 2.0, is renumbered 0.2.1 to join it. `scripts/parity.py`
now holds the two repositories to that.

### Upgrade notes

- **Install it on the server and on every client, at the same version.** The client learns which
  villager is a guard's hidden proxy from a new network channel, `mcamobcompat:proxy_pair`, and Forge
  refuses a connection whose two sides disagree about it.
- **The guard identity store moves to schema version 3**, migrated automatically from version 1 or 2
  on first load. The version-2 record of each guard is kept verbatim under `LegacyV2`. A world saved
  by a *newer* version of this mod loads read-only and is never overwritten.
- **The jar is now `mcamobcompat-forge-0.2.1+1.20.1.jar`.** Remove the old `mcamobcompat-0.2.0.jar`
  from the mods folder; `gradlew installMod` warns if it finds one, since Forge refuses two copies.
- **Worlds from a pre-release build of this version (then numbered 0.3.0) counted some hearts
  twice.** A change made while a guard's MCA villager was unreachable was added to the stored hearts
  *and* queued for MCA. Migration subtracts the duplicate once; nothing else needs doing.
- **MCA's "Ride Horse" order no longer seats a villager on a SWEM horse**, nor on an Icy's Better
  Horses horse that belongs to a player or is hitched. On a SWEM horse the villager could not steer,
  so the horse ignored MCA's orders; on an owned Icy's horse a villager could ride off with somebody else's horse. Set
  `[mounts] npcRidingPolicy = "ALLOW_INERT"` to put villagers back on SWEM horses anyway.
- **New config keys arrive with their defaults**: `[threats]`, `[mounts]`, `[icys_better_horses]` and
  `[alexs_mobs]` in `mcamobcompat-server.toml`, and `icysBetterHorses` and `alexsMobs` under
  `[modules]` in `mcamobcompat-common.toml`.
- **Five SERVER options are gone**: `guardInteractionCooldownSeconds`, `guardSocialHearts`,
  `guardGiftHearts`, `guardGiftHeartsLoved` and `guardHeartsLostPerHit` — MCA's own memories on the
  proxy replace the heart economy they implemented. `guardInteractionScreen` is renamed to
  `guardMcaInteraction`, with the same meaning. `ForgeConfigSpec` has no migration path, so an
  existing `mcamobcompat-server.toml` has these keys rewritten to their new defaults the first time it
  loads.
- **A click routed to a guard now uses the player's own entity reach**, plus one block of slack, in
  place of a fixed eight blocks, as the NeoForge build always has.
- **MCA's Follow order is handed to Guard Villagers exactly, and Guard Villagers decides.** Its own
  `followHero` option, on by default, lets a guard follow only a player with Hero of the Village.

### Added: Guard Villagers guards as real MCA villagers

- **A hidden MCA villager for every bridged guard.** Each guard is paired with a real, invisible
  `mca:*_villager` with profession `mca:guard`. A plain right-click opens **MCA's own interaction
  screen** through it, with every MCA option — chat, gifts, hire, marriage, adoption, procreation,
  home and so on — working exactly as for any MCA villager. The exceptions are a profession change,
  which is put back to `mca:guard` within a second, and the mount and pick-up options, which the proxy
  cannot act on because it is kept dismounted. A crouch right-click still opens Guard Villagers' own
  inventory. The guard keeps its own model and combat AI; the proxy is invisible, silent, weightless
  and brainless, pinned to the guard every tick, and carries its name, personality, memories, hearts,
  family tree and village residency.
- **Damage and death reach MCA.** The guard's final damage, after armour and every other mod's
  changes, is relayed onto the proxy, so MCA, MCA: Crime and MCA: Reputation react as they would to
  any villager. A death is relayed only once it is final at the end of the tick, so a totem of
  undying, or a mod that cancels the death late, leaves both halves alive and linked. The proxy drops
  no loot and no experience.
- **MCA's orders reach the guard.** Follow, Stay and Move, including an addon's escort, are mirrored
  onto the guard through Guard Villagers' own methods, looked up by name. Follow reads MCA's own
  following memory, so the villager follows whoever MCA says it follows, across restarts too. Names
  travel both ways: a rename in MCA reaches the guard, and a name tag on the guard reaches MCA.
- **Full compatibility with MCA: Quests, Crime, Reputation and Conversations.** All four resolve a
  bridged guard's proxy the same way they resolve any MCA villager — by its real MCA villager class,
  or by UUID — so none of them needs a change.
- **The guard shows its own face in MCA: Conversations' dialogue frame and MCA: Quests' quest
  menu**, instead of an empty box, drawn with the proxy's pose.
- **Crouch-and-weapon on an MCA villager recruits it as a guard in place**, through the new
  `recruitMcaVillagersAsGuards` option, on by default. Its profession becomes `mca:guard` and one item
  moves from the player's hand to its own; its name, family, genetics, personality and inventory are
  untouched. A child, a villager already holding something, and an existing guard are refused with a
  message.
- **`/mcamobcompat guards proxies`** lists every loaded proxy with its guard, and every guard still
  waiting for one. **`/mcamobcompat guards rebuild`** replaces every loaded guard's proxy with a new
  one: a destructive repair for a link that is actually broken.
- **`GuardIdentity.proxyUuid()`** gives an addon the hidden villager's UUID, so it can use its own
  MCA code path on the real entity.

### Added: everything else

- **Creeper awareness.** MCA on its own only notices a creeper lit with flint and steel. MCA villagers
  now see the mobs in the new `mcamobcompat:npc_threats` tag, which ships with `minecraft:creeper`:
  civilians run from one that is hunting them or whose fuse is burning, and MCA guards and archers
  fight one that is not about to explode. A burning fuse close by makes everyone run, guards included,
  and a charged creeper counts from twice as far. All of it goes through MCA's own panic and guard
  behaviour, by writing the brain memories MCA itself reads; no creeper, golem or gamerule is changed,
  so Golems Kill Creepers works exactly as before. New `[threats]` options: `creeperAwareness`,
  `creeperAlertRange`, `swellingFleeRange`, `guardsEngageCreepers` and `dismountToFlee`.
- **A mount policy.** A mount in the new `mcamobcompat:player_only_mounts` tag, or one an integration
  says is not a villager's to take, refuses an MCA villager, and the player who gave the order is told
  why. `[mounts] npcRidingPolicy` chooses between `REFUSE`, the default, and `ALLOW_INERT`.
- **Icy's Better Horses.** Its horse owners count as owners, through `MobCompatibilityAPI.getOwner`
  and the hunting chore's protection. A horse that belongs to a player, or that is hitched, refuses a
  villager rider. Icy's keeps other players off an owned horse but does not check villagers, so this
  mod applies the same rule to them. Nothing of Icy's is written. New option `[icys_better_horses] recognizeOwnership`.
- **Alex's Mobs.** Its elephant, grizzly bear, komodo dragon and tusklin are mounts, and every tamed
  animal of any mod with an owner, horses aside, is now a `pet`, so the hunting chore spares it. Its six player-steered
  mounts refuse a villager that anything tries to seat on them; MCA's own order never picks them. Every registered entity type was audited from the
  jar; the result is in `docs/ALEXS_MOBS_AUDIT.md`. New option `[alexs_mobs] recognizeAnimals`.
- **MCA 7.7.** MCA's 7.7 line, whose personalities are registry objects rather than an enum, is
  supported alongside 7.6. `/mcamobcompat mca` reports which shape it found.
- **Chore safety.** MCA villagers' hunting chore leaves alone animals you care about. Five SERVER
  options under `[chores]`: `protectOwnedAnimals`, `protectedRoles`, `protectNamedAnimals`,
  `protectLeashedAnimals` and `abandonHuntOnProtectedTarget`. **`livestock` is deliberately NOT
  protected by default** — the hunting chore exists to produce meat, and protecting livestock would
  neuter it for every Genetic Animals / DragN's Livestock Overhaul pack. A pack that wants protection
  adds one entry to `protectedRoles`.
- **Diagnostics.** `/mcamobcompat mounts inspect` shows a mount's roles, owner, saddle, who steers
  it, whether a villager could, and the policy's decision. `/mcamobcompat threats inspect` shows every
  threat an MCA villager can see, its response to each, and — with Golems Kill Creepers installed —
  that mod's two gamerules. `/mcamobcompat mca` reports MCA's package root, version, personality shape
  and the state of each reflective binding. `/mcamobcompat classify` reports a mount's saddle, owner
  and rider.
- **A reflective MCA binding layer**, `mca/McaBinding`, which resolves MCA's package root at runtime
  and reaches MCA's villager brain, hearts, personality and family tree by MCA's own member names.
  Both build-time guards scan for dot-form `Class.forName` literals as well as slash-form bytecode,
  with an exact-match allowlist of one file, `dev/otectus/mcamobcompat/mca/McaBinding.class`. MCA's
  brain memories are looked up by registry id instead, which needs no reflection at all.

### Fixed

- **Guard Villagers' conversion is blocked on the client as well as the server.** Guard Villagers
  runs its conversion, including discarding the villager, on both sides, so a block on the server
  alone left the recruiting player looking at an invisible villager. The block cancels before any
  client-side early return. Two real clients on a dedicated server now confirm it: the recruited
  villager stays present and rendered for the player who recruited it and for another player
  watching (`docs/VALIDATION.md`).
- **Guards no longer hurt MCA villagers with stray arrows or blows.** With
  `preventGuardFriendlyFire` on, any damage a guard deals to an MCA villager is cancelled, whatever
  Guard Villagers' own `guardArrowsHurtVillagers` option says.

### Changed: brought in from the NeoForge build

The NeoForge port of this mod refined a few things on its own; they now apply to both builds.

- **Queued hearts reach MCA before its screen opens.** A click forwarded to a guard's MCA villager
  first applies any queued hearts change, rather than leaving it for the next heartbeat.
- **The hearts snapshot follows every relayed hit, and a confirmed death.** A penalty MCA applies for
  a hit is on record at once, and the last balance is kept before a dead guard's link is released.
- **Guard Villagers' members are bound by their whole signature** -- name, parameter types and return
  type -- so a same-named method that means something else is refused. The variant getter is found
  under either of its two names, `getGuardVariant` (1.20.1) or `getVariant` (1.21.1).
- **A throwing classification provider is reported once**, not once for every entity it is asked
  about.
- **Classification and chore settings are re-read when a config loads or unloads**, not only when it
  reloads.
- **Both invariant guards also refuse an optional mod's dotted package name** anywhere in the jar,
  McaBinding included: such a name is how a `Class.forName` target is stored, and nothing here may
  hold one.
- **An MCA personality is read only from a `getId()` that returns an id.**

### How the proxy stays correct

These describe behaviour, and were each made to hold under a GameTest:

- A proxy is created only from its guard's own tick, after a two-second grace period, and never
  while the guard's saved proxy might only be unloaded. A proxy found alone near its guard is adopted
  rather than duplicated. Creation goes through Forge's spawn event: if another mod cancels it, the
  proxy and MCA's family-tree entry for it are rolled back and nothing is linked.
- A proxy whose guard is not loaded is kept, never deleted on a timer. Conflicting saved links are
  quarantined and reported by `guards status`, never relinked.
- The proxy's collision box is narrower than its guard's and nested inside it, so arrows, tridents,
  snowballs and melee hit the guard with vanilla's own hit code, potion effects and piercing
  included.
- The proxy follows its guard through portals, keeping both UUIDs.
- The client is told exactly which villager is which guard's proxy, rather than guessing from its
  flags, so a real villager made invisible by a potion is never hidden, and two guards standing
  together never swap portraits.
- A hearts change made while MCA's villager is unreachable is queued once and applied once, and
  `GuardHeartsChangedEvent` fires once for it.
- All state held between ticks is cleared when the server stops.

### Removed

- **The emulated interaction screen shipped earlier is gone**, replaced by MCA's own screen through
  the proxy: `client/GuardInteractionScreen`, `client/ClientGuardInteractions`, its three network
  packets, `bridge/GuardAction`, `bridge/GuardResponses`, `bridge/McaNameSource`, and the
  `mcamobcompat:guard_gift_liked`/`guard_gift_loved` item tags. The `network` package now holds only
  the proxy-pairing message.

### Build and verification

- **GameTests** run on a real server against the real MCA and Guard Villagers:
  `runGameTestServer`, or `runGameTestServer -PmcaDev77` for MCA 7.7. `-PwithSwem`, `-PwithIcy`,
  `-PwithAlex` and `-PwithGolems` add those mods and their own suites. The task fails unless the server
  reports every required test passed, because a server that fails to load mods still exits cleanly.
- **`remapDevMods`** writes development copies of third-party mods with their SRG member names
  rewritten to official names, mixin annotations and refmaps included. Without it MCA, which ships
  its mixins without a refmap, cannot start in a dev run.
- Optional mods for dev runs are pinned by Modrinth version id in `gradle.properties`.
- **`verifyProductionJar`** checks the finished jar the way an instance will see it: metadata expanded,
  every shipped tag and resource present, Java 17 classes, nothing from the test or probe source sets.
  The NeoForge build runs the same checks against its own layout.
- **`runtimeProbeJar`** packages an opt-in validation driver for disposable test worlds, reobfuscated
  like the release jar. On a real server and real clients it checks pairing, MCA's screen, portraits,
  movement, hearts and the crouch-and-weapon recruit, and takes screenshots.
  `scripts/validation/launch_client.py` launches an installer-created client profile for it; the same
  script serves both loaders.
- **`scripts/parity.py`** checks this repository against the NeoForge one: the same files on both
  sides, the loader-neutral ones byte-identical, and no loader-specific file changed on one side only.
- `docs/VALIDATION.md` records what was run and what it showed; `docs/DEPENDENCIES.json` records every
  jar tested, with its SHA-256.

### Corrections to the design research

- **MCA's chores already reach modded animals.** `HuntingTask` types its target as vanilla `Animal` and excludes only `TamableAnimal`. Genetic Animals entities extend `Animal`, and SWEM and DragN's equines extend `AbstractHorse`, which in 1.20.1 extends `Animal` without being `TamableAnimal`. So a tamed, player-owned modded horse and a genetically-bred Genetic Animals animal were already legal hunting targets. Release 0.2.1 restrains the chore rather than enabling it, inverting what 0.2.0's roadmap expected.
- **Both invariant guards had a blind spot.** `NoOptionalModStaticLinkTest` previously scanned only for slash-form package roots (`forge/net/mca/…`) and `checkJarContents` matched only zip entry names, so a dot-form `Class.forName("forge.net.mca…")` literal would have passed both silently. Both now scan for dot-form names, with an exact-match allowlist of exactly one class file, matched precisely so renaming the class cannot orphan the exemption.
- **Why a villager on a SWEM horse goes nowhere it is sent.** An earlier version of this entry blamed MCA's `MixinHorseBaseEntity` never engaging; that was wrong, and so was the next one, which said the horse could never move. MCA mounts villagers only on the player-issued `ridehorse` command, every one of whose filters a tacked SWEM horse passes, so the villager does mount. A mount is steered by its controlling passenger, which on a vanilla horse is the villager and on which MCA's riding support keys. `SWEMHorseEntityBase.getControllingPassenger()` names only a player, and its `isVehicle()` counts only a player as a rider, so the horse ignores the villager and goes on under its own AI as if unridden. A GameTest confirms it: a villager-ridden vanilla horse names the villager its controlling passenger and walks where it is sent, and a villager-ridden SWEM horse has no controlling passenger. No mixin-free route exists from here, so 0.2.1 refuses the ride instead. The change SWEM would need is in `docs/UPSTREAM.md`.
- **Guard Villagers' villager-behaviour mixin cannot reach MCA villagers.** MCA builds its villagers' brains from its own task lists, never from vanilla's `VillagerGoalPackages`, which is what Guard Villagers patches.
- **Icy's Better Horses steers its horses itself.** Its follow, stay, return-home and wander commands run only while a horse is owned and unridden, and a horse's default command is follow. They pause while the horse carries a rider, so a villager's ride never competes with a command, and no rule about commands was needed.
- **Guard Villagers runs its conversion on the client too**, as described under Fixed.

## 0.2.0

Guard Villagers bridge: treating guards as MCA guards for the addon suite.

### Added

- **Bridged guard identities.** Guards tagged `mcamobcompat:guard` (including Guard Villagers' `guardvillagers:guard`) are given MCA-style identities: a name, a gender, a personality and per-player hearts. All of it is persisted with the world in `SavedData` and regenerated from the guard's UUID so the same guard always gets the same identity across restarts. Names are generated from a bundled list (not read from MCA's resources, keeping this mod class-reference-free) and seeded by the guard UUID; when a guard already has a custom name it is adopted instead.
- **Two new SERVER config options** under `guard_villagers` in `mcamobcompat-server.toml`: `treatGuardsAsMcaGuards` (default `true`, toggles the bridge) and `guardHeartsLostPerHit` (default `-5`, the hearts penalty when a player hits a bridged guard).
- **Two new API methods** in `MobCompatibilityAPI`: `isBridgedGuard(Entity)` returns true for a guard that is getting an identity, and `getGuardIdentity(Entity)` returns an `Optional<GuardIdentity>` — a view of name, gender, personality, hearts per player, and deceased flag.
- **Three new Forge-bus events** in `dev.otectus.mcamobcompat.api.event`: `GuardInteractEvent` (fired on both logical sides when a player right-clicks a bridged guard, once per hand, never when sneaking; cancellable, suppresses the underlying entity interaction with the configured cancellation result); `GuardIdentityCreatedEvent` (fired server-side once per guard for the life of the world when it first gets an identity); `GuardHeartsChangedEvent` (fired server-side when a player's hearts with a guard change, carrying a nullable guard entity because hearts are persisted by UUID and can change while the entity is not loaded).
- **`/mcamobcompat guards` subcommands** for diagnosing and managing bridged guard identities: `status` counts living and deceased identities in the world; `inspect` shows a specific guard's identity (UUID, name, gender, personality, hearts per online player); `purge <days>` removes deceased entries older than N in-game days.
- **`/mcamobcompat classify` extension:** when looking at a bridged guard, the output now includes "bridged MCA guard" and the guard's stored identity summary.

### Notes

- Bridge names and gender are generated deterministically from the guard's UUID, not read from MCA's resources, so the mod remains class-reference-free for optional mods: every bridged guard always gets the same name and gender across restarts, even if the generation lists change later, because the rolled values are persisted alongside the UUID.
- The personality vocabulary is taken from MCA's canonical roster: `confident`, `peppy`, `friendly`, `flirty`, `playful`, `gloomy`, `sensitive`, `greedy`, `odd`, `crabby`, `extroverted`, `introverted`, `relaxed`, `anxious`, `peaceful`, `upbeat`. These are the same strings MCAConversations uses.
- `GuardHeartsChangedEvent` carries a nullable guard entity because hearts are keyed on UUID and can move to a different dimension or be changed while the entity is not loaded. Listeners cannot assume a mob is present; they must handle null.
- Deceased entries are kept, never auto-deleted, so a guard a player killed last week still has a name when asked about. Operators can purge old entries with the `/mcamobcompat guards purge` command.

## 0.1.0

First release. Framework, classification, and the Guard Villagers safety fix.

### Added

- **Semantic entity classification.** Ten roles — `livestock`, `cattle`, `sheep`, `pig`, `poultry`,
  `horse`, `mount`, `pet`, `guard`, `humanoid_npc` — driven entirely by datapack entity-type tags,
  cached per entity type and invalidated on `/reload`. Shipped defaults cover vanilla animals, SWEM,
  Genetic Animals and DragN's Livestock Overhaul, and reference the Forge conventional entity tags so
  that mods following those conventions are classified without anyone writing anything.
- **A block on the Guard Villagers villager-to-guard conversion for MCA villagers.** The conversion
  is reachable on a stock install and permanently destroys the villager's family tree, marriage,
  children, genetics, personality and inventory. See below.
- **Guard defence of MCA villagers.** Nearby guards are alerted when a hostile attacks or targets an
  MCA villager, and are stopped from targeting MCA villagers themselves. Guard Villagers matches both
  of those by entity id against its own config lists, and neither list names MCA's villagers.
- **A read-only public API**, `dev.otectus.mcamobcompat.api.MobCompatibilityAPI`: `isLivestock`,
  `isMount`, `isGuard`, `isPet`, `getRoles(Entity)`, `getRoles(EntityType)`, `getOwner(Entity)`, and
  `registerProvider` for contributing per-entity roles that no tag can express.
- **`/mcamobcompat`** with `status`, `classify` and `dump <namespace>`, for finding out what a mod
  actually registered and how this mod is classifying it.
- **Per-mod integration modules** for Guard Villagers, SWEM, Genetic Animals and DragN's Livestock
  Overhaul, each gated on the mod being installed and each switchable off.

### Notes

- **This mod references no type from MCA or from any optional mod.** MCA villagers are identified by
  entity registry id, guards are found through a tag and commanded through vanilla `Mob.setTarget`,
  and SWEM ownership is read through vanilla `AbstractHorse`. There is no reflective binding layer,
  no mixin and no access transformer, and a build-time test fails if a foreign type ever appears in
  the jar. MCA has renamed its Java package twice; this mod is unaffected by that and by whatever it
  does next.
- **Breeding, genetics, gender and needs stay with the mod that added the animal.** There is no call
  to `Animal.breed` or `spawnChildFromBreeding` anywhere in this jar.
- While `blockGuardConversion` is on, crouch-right-clicking an MCA villager *while holding a sword or
  crossbow* does nothing — MCA's interaction screen will not open for that one gesture either. The
  final gate on the Guard Villagers side is a check against its own config, which cannot be read
  without naming one of its classes, so the block is deliberately wider than the conversion.
- `guardArrowsHurtVillagers` lives inside the Guard Villagers config and is out of reach here.

### Corrections to the design research

Several claims in the original specification turned out to be wrong when checked against the actual
mod jars, and the implementation follows the corrected findings:

- **MCA villagers *are* vanilla `Villager` instances.** `VillagerEntityMCA extends
  net.minecraft.world.entity.npc.Villager`. The spec had this inverted, and it is the whole reason
  the Guard Villagers conversion can reach them.
- **Guard targeting cannot be steered with entity-type tags.** Guard Villagers declares exactly one
  tag and it is an item tag; it reads no entity-type tags at all. The planned tag-based approach was
  impossible and was replaced with event handlers.
- **Genetic Animals' mod id is `eanimod`, not `geneticanimals`,** and its entities are
  `eanimod:enhanced_cow` and friends. The guessed id would have produced tags that silently never
  matched.
- **SWEM ownership is the vanilla owner API.** `SWEMHorseEntityBase extends AbstractHorse` and
  overrides the vanilla owner accessors, so no NBT sniffing or reflection is needed.
- **`dragnlivestock:freight_wagon` and `dragnlivestock:o_undead_horse` are not registered entity
  types**, despite having language keys and loot tables. A test now forbids them in shipped tags.
