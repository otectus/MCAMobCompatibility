# Compatibility & multi-loader ports

MCA: Mob Compatibility is architected to avoid static class links against MCA Reborn and optional mods. Every optional integration is genuinely optional, gracefully degrades if a third-party build changes internal methods, and enforces matching client/server sync.

---

## Mandatory dependency & network protocol

- **MCA Reborn (`mca`):** Mandatory on both sides.
  - **Forge 1.20.1:** Supports `[7.6,8)` (tested `7.6.20+1.20.1` through `7.7.2+1.20.1`). MCA `7.6.x` requires **Architectury API** (`9.2.14` tested); MCA `7.7+` drops Architectury, so Architectury is not declared mandatory by this mod.
  - **NeoForge 1.21.1:** Supports `[7.7,8)` (tested `7.7.0+1.21.1` through `7.8.0-beta.1+1.21.1`).
- **Multiplayer & protocol `4`:** Install the exact same version on both client and server. Server policy and live actor↔identity pairs sync over `mcamobcompat:proxy_pair` (and `mcamobcompat:proxy_policy` on NeoForge) using protocol version `4` (`0.4.0+`, carrying surrender stages, calm dialogue permission, and configured redemption item). Mismatched or unmodded clients are cleanly refused at login.

---

## MCA addon suite integration

MCA: Mob Compatibility connects seamlessly with the rest of the MCA addon ecosystem through the real hidden `VillagerEntityMCA` identity, the `MobCompatibilityAPI`, and cross-mod contracts:

- **MCA: Conversations:** Opens directly on bridged actors' persons with full MCA portrait rendering and zero hard dependency. Active hostile characters carry the `mcamobcompat_hostile` scoreboard tag so raiders never initiate friendly greetings or random chat; in `0.4.1+`, calmly surrendered hostiles (`[surrender] allowDialogue = true`) unlock guarded parley dialogue, contextual surrender/betrayal/redemption speech (keeping strangers wary rather than instantly affectionate or inventing shared history), lasting social memories, village gossip, and atomic in-dialogue redemption (`MobCompatibilityAPI.redeemFromDialogue`). **Recommended companion version:** **MCA: Conversations `2.0.1+`** (both mods continue to work independently with localized fallback lines if Conversations is absent).
- **MCA: Quests:** Bridged characters appear as real MCA villagers with full portrait support. Addons querying `MobCompatibilityAPI.characterInfo` see `Standing` (`SERVICE`, `VISITOR`, `RESIDENT`, `HOSTILE`), `Lifecycle` (`ACTIVE`, `WAITING`, `SUSPENDED`, `DEPARTED`, `DECEASED`, `RELEASED`, `QUARANTINED`), and `questGiver()` so quests aren't issued by hostile mobs and visitor quests anticipate natural `DEPARTED` lifecycles.
- **MCA: Reputation:** Bridged Guard Villagers guards (and Villager Recruits when `[recruits] lawEnforcement = true`) hold MCA's `mca:guard` profession and join the guard's home village so town reputation ledgers stay unified. Heart changes sync via live MCA balances and `GuardHeartsChangedEvent`. Since **MCA: Reputation `0.6.5+`**, core deed checks also honor the `mcamobcompat_hostile` scoreboard tag (excluding raiders from villager assault/kill/witness/rescue checks) and follow `mcamobcompat:proxy` links for rescue deeds.
- **MCA: Crime:**
  - Effects `mcacrime:restrained` and `mcacrime:sand_blinded` mirror from the hidden person onto the visible actor once per second (and restraint stops actor navigation every tick, putting guards off follow/patrol and putting recruits/workers into Recruits' hold until released, then restoring their prior order).
  - With `followAddonTargets = true` (guards always when enabled; recruits when `lawEnforcement = true`), Crime pursuit targets assigned to a person push up to the live actor (while honoring ally/owner/treaty/friendly-fire rules).
  - **Witness & identity boundary:** **MCA: Crime `0.9.6+`** resolves this via `MobCompatibilityBridge` / `EntitySelectors` (ignoring `mcamobcompat_proxy` stand-ins in witness scans, recognizing active non-hostile bridged residents/guards, and linking canonical character UUIDs in case records). Only older MCA: Crime builds (`<= 0.9.5`) could count an awake hostile hidden person in line-of-sight witness scans.

---

## Character adapter priority & optional mods

When multiple mods touch the same entity hierarchy (for instance, Villager Workers subclasses Villager Recruits entities, and Guard Ribbits shares Ribbits ecosystem expectations), adapters claim entity types in a strict deterministic order:

1. **Villager Workers** (`mcamobcompat:workers`, Forge 1.20.1 only)
2. **Villager Recruits** (`mcamobcompat:recruits`, Forge 1.20.1 & NeoForge 1.21.1)
3. **Realm RPG: Sea Dwellers** (`mcamobcompat:sea_dwellers`, Forge 1.20.1 `2.9.9` & NeoForge 1.21.1 `1.0.2_25.09.2026` Remastered)
4. **Guard Ribbits** (`mcamobcompat:guard_ribbits`, Forge 1.20.1 `1.0.7` & NeoForge 1.21.1 `2.0.0` — claimed before Ribbits so `guardribbits:guard_ribbit` always receives its combat/defense integration once)
5. **Ribbits** (`mcamobcompat:ribbits`, Forge 1.20.1 `3.0.5` & NeoForge 1.21.1 `4.1.6`)
6. **Kobolds!** (`mcamobcompat:kobolds`, Forge 1.20.1 `2.12.0` & NeoForge 1.21.1 `4.0.3`)
7. **Dwarf's Tyranny** (`mcamobcompat:dwarfs_tyranny`, Forge 1.20.1 `1.0.9` & NeoForge 1.21.1 `1.0.9`)
8. **Goblin's Tyranny** (`mcamobcompat:goblins_tyranny`, Forge 1.20.1 `1.2.5b` & NeoForge 1.21.1 `1.2.5`)
9. **Magic Realms** (`mcamobcompat:magic_realms` friendly Tavernkeep/mercenaries and `mcamobcompat:magic_realms_hostiles` Bandits — NeoForge 1.21.1 `1.5_HF`; dormant on Forge 1.20.1)
10. **Hunter's Return** (`mcamobcompat:hunters_return`, Forge 1.20.1 `11.8.0` & NeoForge 1.21.1 `21.0.0`)
11. **Valarian Conquest** (`mcamobcompat:valarian_conquest`, Forge 1.20.1 & NeoForge 1.21.1 `4.2.2`)
12. **Visiting Villagers** (`mcamobcompat:visitingvillagers` by `redstone3game`, Forge 1.20.1 & NeoForge 1.21.1 `1.0.4`)
13. **Fantasy Knights & Factions** (`mcamobcompat:fantasy_knights` civilized/traveler NPCs and `mcamobcompat:fantasy_knights_hostiles` hostile faction patrols — Forge 1.20.1 `1.0.3` & NeoForge 1.21.1 `1.0.3b`)
14. **Millager: Village Defenders** (`mcamobcompat:millager` — Forge 1.20.1 `0.7.7` & NeoForge 1.21.1 `0.7.7`)
15. **Pillagers** (`mcamobcompat:pillagers`, built in)
16. **Witches** (`mcamobcompat:witches`, built in — includes Special Mobs Witches)
17. **Wandering Traders** (`mcamobcompat:wandering_traders`, built in — includes `[Let's Do] Vinery` Winemakers)
18. **Iron's Spells Merchant Wizards** (`mcamobcompat:irons_wizards`, `irons_spellbooks`: `priest`, `apothecarist`, `pyromancer`, `cryomancer`)
19. **Vanilla & Modded Illagers** (`mcamobcompat:vindicators`, `evokers`, `illusioners`, 6 classic Illager mod adapters, `irons_spellbooks`, `irons_artifice`, `goety`, and `other_illagers`, built in)
20. **Guard Villagers** (`mcamobcompat:guardvillagers`, `#mcamobcompat:guard`)

*(**Bountiful Villager** `bountiful_npc:receptionist` operates directly on real `VillagerEntityMCA` villagers without creating a second proxy entity via `BountifulVillagerHandler` + `BountifulVillagerBridge`.)*

Because built-in vanilla and Illager adapters claim their types ahead of `#mcamobcompat:guard`, tagging a Pillager or Wandering Trader as a guard in a datapack never turns it into a Guard Villagers guard, and disabling a built-in module reverts those mobs cleanly to vanilla behavior.

### Townstead visual mirroring & physiological needs (`0.4.2`)

When **Townstead** (`townstead`, version range `[0.7.5,0.9)`) is installed alongside `[modules] townstead = true`:
- Reflectively mirrors `RootClientStore` (both `0.8+` `copy`/`standIn` and `0.7.x` `set`/`mirrorExpressed`/`carriedVariants`), `LifeStageScale`, `LifeClientStore`/`SeniorHairDesat`, `RigModels` alternate species rigs, `LiveryClientStore`, and `StateFormClient` onto detached MCA render views.
- Alternate species rigs suppress human role outfits (`recruit`, `noble`, `worker`, `cook`) so non-human species rigs keep their fitted appearance.
- **Physiological needs simulation (`0.4.2`, `[townstead]` server config):** Via purely reflective `TownsteadServerBridge` + `TownsteadNeedsController` + `TownsteadNeedsGoal`, participating bridged characters participate in Townstead's hunger, thirst, fatigue/bed rest (`needsRest`), thermal relief/shelter (`needsThermalRelief`), speed/health bridging, and optional non-lethal harm (`needsHarm`), respecting role exclusions (`EXCLUDED_HOSTILE`, `EXCLUDED_SUSPENDED`, aquatic `AQUATIC_MERFOLK` hydration for Sea Dwellers, guest-safe `VISITOR_GUEST`) and yielding to combat, active trades, open conversations, restraints, and non-emergency player orders.
- On Minecraft 1.21.1, also copies `Attributes.SCALE` base value when `[rendering] townsteadScale = true`.

### Carry On transport

When **Carry On** (`carryon`) is installed alongside `[modules] carryOn = true` and `[carry_on] carryCharacters = true`:
- Picking up a bridged actor starts a durable transport link (`CharacterTransport`) with bounded chunk tickets so the hidden MCA person follows the carrier across chunks, dimensions, and restarts, then reunites at placement.
- Hidden persons themselves cannot be picked up directly, and carried characters park their hidden hitbox cleanly so floor placement never strikes the hidden person instead of the block below.
- **Sneak-overlap fallback (`0.3.8`) & NeoForge `2.2` attachment:** When Carry On's carry key overlaps sneak, a pickup declined by Carry On (out of reach, too large, or `[carry_on] carryCharacters = false`) falls through cleanly as an ordinary click opening MCA's screen without picking up anything. On **NeoForge 1.21.1**, `CarryOnState` reads Carry On `2.2`'s `carryon:carry_on_data` data attachment natively.

### Better Mob Combat & Better Mob Combat - Reimagined

Bridges combat weapon stances, multi-hit combos, dual-wielding, and bow/crossbow aim onto MCA villagers and MCA-rendered characters via `AnimationBridge`, `McaModelAnimationHook`, and `McaCombatTaskHook`:
- **Forge 1.20.1:** Supports **Better Mob Combat** `1.3.0` (with **Mob Player Animator** `1.3.3`) and **Better Mob Combat - Reimagined** `1.1.17`–`1.1.19`. On MCA `7.7+`, `McaCombatTaskHook` forwards Better Mob Combat weapon range and delayed wind-up timing to MCA's melee task.
- **NeoForge 1.21.1:** Supports **Better Mob Combat - Reimagined** `1.1.19`–`1.1.22`.
- **Unsupported builds:** Audited version mismatches warn at startup; if required fields cannot be bound, the bridge disables itself cleanly and falls back to native/MCA poses. You can also exclude specific entities per client via `rendering.nativeRenderTypes`.

### Timeless & Classics Guns: Zero (`tacz`) & Recruits gun add-ons (`0.4.2`)

- **Forge 1.20.1:** Verified against **Timeless & Classics Guns: Zero** (`tacz-forge-1.20.1-1.2.0-hotfix2`; also audited `1.20.1-1.1.8-hotfix2`), **LogicalMaximus's TACZ Recruits** (`recruitstacz` `1.0221` with `mobplayeranimator` `1.3.3` and `player-animation-lib-forge` `1.0.2-rc1+1.20`), and **Tacz:Recruits** (`hos_recruits_compat` `1.1.6`) alongside **Villager Recruits** `1.15.2`. Both Raid proactive acquisition (`ProxyLookGuard` filtering `AbstractRecruitEntity#targetingConditions`) and `pierce <= 1` / explosive / multi-pierce TaCZ bullet damage (`LivingEntityPickableHook` / `minecraft.living_proxy_pickable`) match unbridged native recruits while preserving ally/civilian crossfire rules (`[combat]`), hidden-proxy safety, and native gun mechanics.
- **NeoForge 1.21.1:** Verified directly against **Timeless & Classics Guns: Zero** (`tacz-neoforge-1.21.1-1.2.0-hotfix2`) and **Villager Recruits** `1.15.2`. **Upstream availability gap:** neither `recruitstacz` nor `hos_recruits_compat` has an upstream NeoForge `1.21.1` release, so full add-on AI gun-firing verification is available only on Forge `1.20.1`, while `LivingEntityPickableHook` and real `EntityKineticBullet` damage/pass-through are directly verified on NeoForge `1.21.1`.

### Animal, mount & threat mods

| Mod (`modId`) | Status & Scope | Notes & Known Limits |
|---|---|---|
| **SWEM (`swem`)** | Supported on 1.20.1 & 1.21.1 | `swem:swem_horse` is classified as `horse` + `mount`, protected by ownership, and listed in `#mcamobcompat:player_only_mounts` because SWEM only lets `Player` riders steer (`getControllingPassenger` / `isVehicle`). |
| **Genetic Animals (`eanimod`)** | Supported on 1.20.1 (`0.11.9` tested); tags valid on 1.21.1 | Mod ID is `eanimod`, not `geneticanimals`. Genetics, gender, pregnancy, and breeding remain untouched. |
| **DragN's Livestock Overhaul (`dragnlivestock`)** | Supported via explicit IDs & conventional tags | O-Animals and equines classified; DLO's own genders/genetics/breeding untouched. Note `freight_wagon` and `o_undead_horse` are not registered entity types in 1.20.1 DLO. |
| **Icy's Better Horses (`icys_better_horses`)** | Supported (`1.1.6` & `2.0.0`) | Ownership/commands read reflectively (`bh_*` methods). In `1.1.6`, hitched horses also refuse villager riders. In `2.0.0` (NeoForge 1.21.1), 15 breed horses register under hyphenated `icys-better-horses` namespace, hitching posts do not exist, and Icy's 2.0 itself restricts riding to players. |
| **Alex's Mobs (`alexsmobs`)** | Supported on 1.20.1 (`1.22.9`) & 1.21.1 (Raguto port `1.22.17` & Continued `2.2.2`) | 4 ground mounts in `mount`; 6 player-steered mounts in `player_only_mounts`; 20 `TamableAnimal` species protected as `pet` when tamed; `#alexsmobs:villagers` is left untouched by default. |
| **Golems Kill Creepers (`golemskillcreepers`)** | Safe coexistence | Gamerules are never modified and can be viewed with `/mcamobcompat threats inspect`. |
| **Realm RPG: Sea Dwellers (`seadwellers`)** | Supported on 1.20.1 (`2.9.9`) & 1.21.1 (`1.0.2_25.09.2026` Remastered) | Bridges eligible Mermorph villagers/traders (`11` types on 1.20.1; variants `1..12` on `seadwellers:mermorph` on 1.21.1), preserves 1-for-1 barter via MCA **Trade** / **Other** / `character trade`, underwater Follow/Stay, Seashell continuity, Heart of the Sea MCA villager protection, and optional `[sea_dwellers] useAquaticMcaAppearance` (default `false`). Excludes `random_mermorph`, `ocean_dragon` (quests untouched), wildlife, and enemies. |
| **[Let's Do] Vinery (`vinery`)** | Supported on 1.20.1 (`1.4.41`) & 1.21.1 (`1.5.6`) | Optional runtime dependency (requires Architectury API `[9.0.8,)` on 1.20.1 or `[13.0.8,)` on 1.21.1). Bridges `vinery:wandering_winemaker` via `WanderingTraderAdapter` (`[modules] vinery`, `[wandering_traders] includeVinery`), preserves live Vinery offers, departure timer, and leashed `vinery:mule` companions (unleashed cleanly on settlement without dropping leads), and keeps `vinery:mule` unbridged. |
| **Iron's Spells 'n Spellbooks (`irons_spellbooks`)** | Supported on 1.20.1 & 1.21.1 | Hostile humanoids (`archevoker`, `cultist`, `magehunter_vindicator`) bridged via `IllagerAdapter`; neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`) bridged via `IronsWizardAdapter` (`[irons_spellbooks]`). GeckoLib casters render as MCA via client-only `EntityRenderHook` (`minecraft.entity_render`). In `0.3.7+`, MCA-rendered Apothecarist Piglin/Piglin Brute voice cues and merchant cues route once per cue through MCA villager voices (`mcaVoices`) while preserving native Piglin sounds when native-rendered or disabled. |
| **Iron's Arms 'n Artifice (`irons_artifice`)** | Supported on 1.20.1 & 1.21.1 | Bridges `illificer` and `gunslinger` (`[illagers] ironsArtifice`), preserving native musket/flintlock reloading, poses, and raid/patrol/In Control! replacement spawns. In `0.3.7+`, Illificers/Gunslingers mirror Artifice aim/reload states, handedness, two-handed support arms, crouch height, and CEM pack re-assertion (`Fresh Animations`); in `0.3.8+`, recruits/guards carrying Artifice guns hold them **lowered** (melee only unless actively using/reloading). |
| **Goety - The Dark Arts (`goety`)** | Supported on 1.20.1 (`2.5.61.1`) & 1.21.1 (`3.2.3`) | Bridges 9 curated humanoid Illagers via `IllagerAdapter.GOETY` (`[illagers] goety`) while preserving native AI/smash/spell timing, projecting cosmetic weapons & combat poses (`GoetyActorState`), protecting proxies from lightning witch-conversion and post-refusal `goety:direct_shock` chain hits, and excluding bosses, beasts, cultists, and owned servants. |

### Friendly species & RPG village integrations (`0.3.8`)

All five integrations below activate on both **Forge 1.20.1** and **NeoForge 1.21.1** whenever their upstream mod is installed, require zero static class links, keep **MCA villager behavior ON (`mcaCharacters = true`)** and **themed MCA appearance OFF (`use*McaAppearance = false`)** by default, and support all four config combinations (including visual-only mode when `mcaCharacters = false` and `use*McaAppearance = true`):

| Integration (`modId`) | Audited Upstream Versions & Deps | Covered Entities & Native Roles | Explicit Exclusions & Coexistence Notes |
|---|---|---|---|
| **Ribbits (`ribbits`)** | **1.20.1:** `3.0.5` *(YUNG's API `4.0.6`, GeckoLib `4.8.4`)*<br>**1.21.1:** `4.1.6` *(YUNG's API `5.1.9`, GeckoLib `4.9.6`)* | `ribbits:ribbit` (`RESIDENT` civilian; all 5 professions: `nitwit`, `gardener`, `sorcerer`, `fisherman`, `merchant`) | Merchant & Fisherman expose MCA **Trade** / **Other** trading; crouch + Amethyst Shard sets home natively; instrument music never intercepted. |
| **Guard Ribbits (`guardribbits`)** | **1.20.1:** `1.0.7` *(requires Ribbits)*<br>**1.21.1:** `2.0.0` *(requires Ribbits)* | `guardribbits:guard_ribbit` (`RESIDENT` combatant, `SERVICE` standing, village defender `range=24`, `maxAlerted=4`) | Claimed before `RibbitsAdapter` so guards receive guard-specific integration once when both mods are installed; excludes Polar Bears, Ravagers, and `ribbits:*`/`guardribbits:*` from village-defense alerts. |
| **Kobolds! (`kobolds`)** | **1.20.1:** `2.12.0` *(distinct entity types)*<br>**1.21.1:** `4.0.3` *(unified `kobolds:kobold` + dynamic trait getters)* | **Residents:** `kobold`, `kobold_warrior`, `kobold_enchanter`, `kobold_engineer`, `kobold_pirate`, `kobold_captain` *(1.20.1 distinct types or 1.21.1 dynamic getters `enchanter > engineer > warrior > base`)*<br>**Visitor:** `kobold_rascal` | Excludes `kobold_child`, 1.21.1 baby `kobold` (`!actor.isBaby()`), `kobold_zombie`, and `kobold_skeleton`. Unfound `kobold_rascal` clicks pass through for native loot bundles; `KoboldsEventHandler` bridges 1.20.1 Kobold→Warrior axe+shield promotions onto the existing identity. |
| **Dwarf's Tyranny (`dwarfs_tyranny`)** | **1.20.1:** `1.0.9` *(Forge `>=47.4.28`)*<br>**1.21.1:** `1.0.9` *(NeoForge `>=21.1.232`)* | **6 living colony Dwarves (`RESIDENT`):** `dwarf_villager`, `dwarf_blacksmith` (shop), `dwarf_innkeeper` (shop), `dwarf_jeweler` (shop), `dwarf_guard` (`SERVICE` defender `range=28`, `maxAlerted=4`), `dwarf_king` (**Quests** button, refuses follow/stay/move orders) | Excludes all 6 `skeleton_dwarf_*` undead (`villager`, `guard`, `miner`, `scout`, `flamethrower`, `bomber`), `golem_mole`, `dwarf_spit`, `dwarf_rock`, `hammer`, `nail_projectile`, `rc_drill`, and `training_mannequin`. Respects Dwarf Reputation (`<= -5.0` hostile for Guard/King, `<= -2.0` distrusted), Gem Request item pass-through on `dwarf_villager`, and excludes `goblins_tyranny:*` cross-faction attacks from village assault penalties. |
| **Goblin's Tyranny (`goblins_tyranny`)** | **1.20.1:** `1.2.5b` *(GeckoLib, Forge `>=47.4.28`)*<br>**1.21.1:** `1.2.5` *(GeckoLib `[4.9.3,5)`, NeoForge `>=21.1.232`)* | **5 residents:** `bartender_goblin` (menu), `merchant` (menu + brown-mushroom click; stationary merchant refuses non-stay orders when `movement_speed <= 0.01`), `blacksmith_goblin` (menu + combatant), `bard` (civilian), `drunk_gobs` (`mini_gobelin*` variants, combatant)<br>**1 visitor:** `wanderer_goblin` (Goblin Coin barter, stationary check) | Excludes all hostile camp fighters (`gobs`, `knight_goblin`, `leader_goblin`, `champion_goblin`, `shaman_goblin`, `engineer_goblin`, `engineeress_goblin`, `goblin_hunter`, `goblin_huntsman`), skittish `cave_goblin`, pets/drones/decoys (`glitteron`, `chubby_glitteron`, `droblin`, `grobot`, `decoy_entity`), and all 6 projectile entities. Preserves Blacksmith's native `goblins_disguise` check; excludes `dwarfs_tyranny:*` cross-faction damage from village assault penalties. |

### `0.4.1` Integrations (`Magic Realms`, `Hunter's Return`, `Valarian Conquest`, `Visiting Villagers`, `Bountiful Villager`)

| Integration (`modId`) | Audited Versions & Deps | Covered Roles & Native Interactions | Explicit Exclusions & Important Behavior |
|---|---|---|---|
| **Magic Realms (`magic_realms`)** | **1.21.1 NeoForge:** `1.5_HF` *(requires Iron's Spells 'n Spellbooks + Curios + GeckoLib + PlayerAnimator + RPG Dialogue)*<br>**1.20.1 Forge:** Dormant *(no verified build)* | **`magic_realms:tavernkeep` (`SERVICE`):** Plain click = MCA; Trade/**Other**/`character trade` opens Tavernkeep trade/dialogue.<br>**9 Mercenaries (`SERVICE`):** `mercenary`, `alshanex_mercenary`, `aliana_mercenary`, `catas_mercenary`, `amadeus_mercenary`, `eden_mercenary`, `lilac_mercenary`, `jara_mercenary`, `gojo_mojo_mercenary` (including conditional variants). Passes through contracts, `hell_pass`, `skin_customizer`, `mercenary_horn`, Catas Pumpkin Pie, and Jara Carrot; **Other** opens contract hire or contractor attributes; contractor-only `Follow`/`Move` (patrol).<br>**Hostile:** `magic_realms:bandit` (`HOSTILE`, surrenderable/redeemable; `[magic_realms] bandits = true`). | Excludes undead mage `magic_realms:tim` (`#mcamobcompat:surrender_elites`), creatures (`chuchu`, `summoned_chuchu`, `fizzle`, `endermage`, `chimera`), and helper/spell entities (`seat`, `floating_arrow`, `homing_ice_spike_runner`). Keeps contract ownership strict (no order theft) and retains MCA person across contract signing and reloads. |
| **Hunter's Return (`hunters_return`)** | **1.20.1 Forge:** `11.8.0` *(requires Bagus Lib)*<br>**1.21.1 NeoForge:** `21.0.0` *(requires Bagus Lib)* | **`hunters_return:hunter` (`HOSTILE`):** Surrenderable/redeemable Hunter Illager keeping native hunting AI, ranged bow/boomerang attacks, food healing, equipment, and animations. | Accounts for secondary weapons, items in use, internal Hunter inventory, and in-flight returning boomerangs so temporary empty hands never count as disarmament. Transfers internal inventory cleanly onto the redeemed villager without duplicate drops or lost gear. |
| **Valarian Conquest (`valarian_conquest`)** | **1.20.1 Forge:** `4.2.2`<br>**1.21.1 NeoForge:** `4.2.2` | **Citizens (`RESIDENT`):** `male_citizen`, `female_citizen` (supports claiming & rescue).<br>**Fighters (`SERVICE`):** `soldier`, `archer` (supports promotions via `ValarianPromotionHandler` and Scoreboard Team allegiance).<br>Passes through native wands (`command_wand`, `patrol_wand`, `npc_wand`, `mount_wand`); **Other** enforces Lord coronet (`lord_coronet_helmet`) faction checks and owner/faction inventory rules; owner-only Follow/Stay/Move orders. | Excludes `troll`, siege weapons (`cannon`, `ballista`, `catapult`, `battering_ram`), vehicles/gates, and projectiles. Enemy-faction fighters block hostile outsider social access with `"valarian.enemy_faction"` and are never flattened into globally redeemable outlaws. |
| **Visiting Villagers (`visitingvillagers`, by `redstone3game`)** | **1.20.1 Forge:** `1.0.4`<br>**1.21.1 NeoForge:** `1.0.4` | **Temporary Guests (`VISITOR`):** `visitor`, `baby_visitor`, `wandering_visitor` *(defaults `[visiting_villagers] appearance = "NATIVE"` with `mcaCharacters = true`)*. Preserves live offers, schedules, and sunset/day departure; MCA **Trade**/**Other** opens merchant offers on adult visitors (`baby_visitor` denies romance/marriage/trade). | Non-settleable (`allowsSettlement = false`; `/mcamobcompat character settle` refused with `cannot_settle`—cannot bypass through `WanderingTraderAdapter`). Distinguishes natural departure (remembered guests archived `DEPARTED`; unmet strangers forgotten cleanly) from chunk unload (`ACTIVE`) and death (`DECEASED`). |
| **Bountiful Villager (`bountiful_npc`)** | **1.20.1 Forge:** `1.1.0` *(requires Bountiful + Kambrik + Kotlin for Forge; optional `p1nero_dl` `2.3.0`)*<br>**1.21.1 NeoForge:** `1.1.0` *(requires Bountiful + Kambrik + Kotlin for Forge; built-in dialogue toggle `enable_dialogue`)* | **Direct on MCA Villagers (`bountiful_npc:receptionist`):** Reuses existing MCA villager identity (never spawns a duplicate proxy), carries `bountiful_npc:board=` across MCA SpawnQueue conversion, refreshes villager brain on join so `ValidateNearbyPoi` doesn't strip the job, routes **sneak right-click** to MCA social access, leaves **plain click** for Bounty Board / atomic single bounty turn-in / dialogue (`P1nero` extension aliases on Forge when `p1nero_dl` is present), and drops receptionist actions when profession leaves `bountiful_npc:receptionist`. | Non-MCA vanilla villagers queueing through MCA's `SpawnQueue` preserve their receptionist profession and bound/unloaded board tags cleanly onto the converted MCA villager. |

### `0.4.3` Integrations & Compatibility Hardening (`Fantasy Knights & Factions`, `Millager`, `Born in Chaos`, `Small Ships`, `Simple Blood`)

| Integration / Mod (`modId`) | Audited Versions & Platforms | Covered Scope & Entity Matrix | Explicit Exclusions & Key Behavior |
|---|---|---|---|
| **Fantasy Knights & Factions (`villagerpatrols`)** | **1.20.1 Forge:** `1.0.3`<br>**1.21.1 NeoForge:** `1.0.3b`<br>*(zero extra dependencies)* | **All 34 registered types classified:**<br>• **7 friendly combatants (`SERVICE`/`RESIDENT`, or `VISITOR` for world events):** `knight`, `knight_shield`, `knight_leader`, `village_guard`, `village_guard_leader`, `elf`, `dwarf`<br>• **8 friendly travelers/specialists:** `male_villager`, `female_villager`, `male_healer`, `female_healer`, `male_wizard`, `female_wizard`, `male_vampire_villager`, `female_vampire_villager`<br>• **16 hostile faction NPCs (`HOSTILE`, `allowSurrender = false` by default):** `evil_knight`, `evil_knight_shield`, `evil_knight_leader`, `bandit`, `orc`, `evil_wizard`, `vampire`, `shadow`, `human_pillager`, `human_vindicator`, `human_evoker`, `human_witch`, `human_swordsman`, `human_archer`, `human_horseman`, `human_ravager_rider` | Explicitly excludes 3 non-NPC helpers (`camping_seat`, `wizard_magic_projectile`, `shadow_rider_spawn`). World-event entities (`villagerpatrols_event_entity`) stay `VISITOR` so temporary patrols never enroll as permanent village residents; restrained prisoners refuse social interaction until rescued; bard lute music (`item.lute.*`) stays native. Configurable via `[fantasy_knights]` (`includeTypes`, `excludeTypes`, `useMcaAppearance = false`, `allowSurrender = false`). |
| **Millager: Village Defenders (`millager`)** | **1.20.1 Forge:** `0.7.7`<br>**1.21.1 NeoForge:** `0.7.7`<br>*(zero extra dependencies)* | **All 13 registered types classified:**<br>• **8 eligible village-defending soldiers (`SERVICE`/`RESIDENT`):** `archer`, `breacher`, `lancer`, `doctor`, `mauler`, `rioter`, `swordmaster`, `scouter`<br>• **`millager:commander`** is a villager profession on real MCA/vanilla villagers (works directly without proxying). | Explicitly excludes 1 construct (`bee_golem`) and 4 projectiles (`explosive_arrow`, `molotov_cocktail`, `molotov_cocktail_plus`, `tnt_projectile`). Excludes Goety-raid-owned Millagers (`getGoetyRaidOwner() != null`). Preserves Lancer mounts (kept separate), Doctor golem summoning, Sand Table / Muster / Profession Order tools, raid defender counts, provoked defender retaliation (never misclassified as hostile outlaws), and Millager horn/combat SFX. Ruined Command Posts spawn vanilla `minecraft:pillager` handled by `PillagerAdapter`. |
| **Born in Chaos (`born_in_chaos_v1`)** | **1.20.1 Forge:** `1.7.5`<br>**1.21.1 NeoForge:** `1.7.6` | `[summoned_zombie_villagers]` (`AUTO`, `VISUAL_ONLY`, `OFF`) handles Missionary and other `MobSpawnType.MOB_SUMMONED` vanilla `minecraft:zombie_villager` summons that MCA's `SpawnQueue` skips by default. | Respects MCA's `overwriteOriginalZombieVillagers`, dimension/tag blacklists, and `fractionOfVanillaZombies`; converts exact vanilla `ZombieVillager` summons safely at tick end with visual-bridge fallback, and uses deterministic client-only MCA undead visuals for custom subclasses or `VISUAL_ONLY` mode. |
| **Small Ships (`smallships`)** | **1.20.1 Forge:** `2.0.2`<br>**1.21.1 NeoForge:** `2.0.2` | Dedicated-server entity-join crash protection (`OwnerResolvers`, `SurrenderEvents`). | Vehicles/boats (`smallships:drakkar`, etc.) are excluded before any reflective owner inspection so client-only interface signatures (`ModelPart`) never trigger `NoClassDefFoundError` on dedicated servers. |
| **Simple Blood (`simpleblood`)** | **1.20.1 Forge & 1.21.1 NeoForge:** Iron's Simple Blood `1.0.5`; **1.21.1 NeoForge:** Simple Blood (Lythroo) `1.4.1` | Render-time health stability (`CharacterRenderHandler`, `EntityVitalsMirror.mirrorNonHealthVitals`). | Eliminated render-time `setHealth(0.0F)` and health-mirror writes on detached views so client `DATA_HEALTH_ID` blood-effect listeners never spray false blood on healthy characters. |

---

## Optional Mixin hooks & graceful degradation

To protect MCA villagers where upstream mods lack forge/neoforge events, MCA: Mob Compatibility uses **15 optional hook contracts across 12 Mixin classes** (`9` server/shared `@Pseudo` hooks plus `3` client hooks: `EntityRenderHook` on `EntityRenderDispatcher`, `McaModelAnimationHook`, and `McaScreenButtonHook` for `mca.other_button`, all `require = 0`, no refmap). Run `/mcamobcompat characters adapters` to inspect live armed status:

| Hook ID | Target | What fails gracefully if unarmed |
|---|---|---|
| `mca.editor_save` | MCA `VillagerEditorSyncRequest` | MCA Villager Editor refuses to open on bridged NPCs (ordinary MCA villagers unaffected). |
| `mca.villager_command` | MCA `VillagerCommandHandler` | Orders fall back to 1-second heartbeat; MCA screen stays closed for Pillagers, Witches, Illagers, and Wandering Traders rather than running unchecked. |
| `mca.dialogue` | MCA dialogue network messages | Vanilla character conversations fall back to screen-level access checks. |
| `mca.dialogue_answers` | MCA `Question` / `Dialogues` / `Answer` | Visiting traders lose the `"Ask to stay"` button inside MCA dialogue (still settleable via `/mcamobcompat character settle` or chat offer). |
| `mca.model_animation` | MCA villager client models | Combat poses lose MCA panic-arm preservation, seated legs, breast alignment, and `*wear` overlay syncing. |
| `mca.combat_task` | MCA `7.7+` `ExtendedMeleeAttackTask` | MCA `7.7+` villagers use MCA melee timing instead of Better Mob Combat weapon range/wind-up. |
| `mca.proxy_hurt` | MCA `VillagerEntityMCA#hurt` | Damage event still cancels stray hits on hidden persons, but MCA's hurt line/hearts/bounty react beforehand. |
| `mca.trader_constraint` (0.3.5) | MCA `Constraint#allMatching` | MCA's screen shows no Trade button for a Wandering Trader's, Workers merchant's or Recruits noble's person; its **Other** button and `/mcamobcompat character trade` still open the shop. |
| `mca.other_button` (0.3.8) | MCA `MCAScreens#getScreen` *(client only)* | MCA's screen shows no **Other** button for a bridged person whose NPC has native controls; `/mcamobcompat character controls` still opens them. |
| `recruits.create_recruit` | Recruits `VillagerEvents` | MCA villagers lose protection from Recruits profession conversion (warned in log). |
| `recruits.create_noble` | Recruits `VillagerEvents` | MCA villagers lose protection from becoming Recruits nobles (warned in log). |
| `recruits.hire_from_villager` | Recruits `VillagerEvents` | Noble-hire enlistment of MCA villagers is disabled and unprotected (error in log). |
| `minecraft.entity_render` (0.3.6) | Vanilla `EntityRenderDispatcher#render` *(client only)* | Bridged mobs rendered outside `LivingEntityRenderer` (e.g., GeckoLib Iron's Spells casters) keep their native model instead of swapping in their MCA view. |
| `minecraft.entity_sound` (0.4.1) | Vanilla `Entity#playSound` *(server/shared)* | Hurt vocals from nonlethal falls on MCA-rendered actors fall back to position-only vanilla sounds instead of routing with exact actor identity to MCA voices. |
| `minecraft.living_proxy_pickable` (0.4.2) | Vanilla `LivingEntity#isPickable` *(server/shared)* | Vanilla projectiles still skip via `ProjectileImpactEvent`, but custom raycast projectiles (such as TaCZ `pierce <= 1` bullets) can be intercepted and discarded by hidden proxies. |

---

## 1.20.1 Forge vs. 1.21.1 NeoForge port differences

Both editions share the same version (`0.4.2`), feature set, config schema, commands, save schema (`5`), network protocol (`4`), and public API, differing only where Minecraft `1.21.1` or NeoForge requires it:

| Area | Forge 1.20.1 | NeoForge 1.21.1 |
|---|---|---|
| **Java / Loader** | Java 17, Forge `47.4.29+` (`[47,)`) | Java 21, NeoForge `21.1.248+` |
| **MCA Reborn** | `[7.6,8)` (`forge.net.mca` or `forge.net.conczin.mca`) | `[7.7,8)` (`net.conczin.mca`, tested through `7.8.0-beta.1`) |
| **Villager Workers** | **Supported** (audited `2.0.3` & `2.1.0`) | **Unavailable** (no NeoForge 1.21.1 upstream release; adapter reports unavailable, config keys remain) |
| **Magic Realms** | **Dormant / Unavailable** (no verified Forge 1.20.1 release; hooks inactive, config keys remain) | **Supported** (`1.5_HF`, `tavernkeep`, 9 mercenaries, `bandit`) |
| **Bountiful Villager dialogue** | Optional **P1nero's Dialog Lib** (`p1nero_dl` `2.3.0`) bridged via MCA entity-type extension aliases | Built-in `BountifulNpcConfig.ENABLE_DIALOGUE` (`enable_dialogue`) routing with sneak-click MCA social override |
| **Hunter's Return** | Supported (`11.8.0` + Bagus Lib) | Supported (`21.0.0` + Bagus Lib) |
| **Valarian Conquest** | Supported (`4.2.2`) | Supported (`4.2.2`) |
| **Visiting Villagers (`redstone3game`)** | Supported (`1.0.4`) | Supported (`1.0.4`) |
| **Alex's Caves Neo** | N/A | Restores MCA-substituted view rotations around external `RenderLivingEvent.Post` hooks (`Alex's Caves Neo 2.0.4` + `Citadel 2.7.1`) via `NativePoseAdapter.preservingRotations` |
| **Villager Recruits** | Supported (`1.15.2`) | Supported (`1.15.2`, since `0.3.1`) |
| **TaCZ & Recruits gun add-ons** | **Full stack verified (`0.4.2`):** `tacz 1.2.0-hotfix2` + `recruitstacz 1.0221` and `hos_recruits_compat 1.1.6` | **TaCZ raycast verified (`tacz 1.2.0-hotfix2`):** upstream `recruitstacz` / `hos_recruits_compat` unavailable on NeoForge `1.21.1` |
| **Guard Villagers reflection** | Reads `getGuardVariant()` | Checks `getGuardVariant()` then `2.4.12`'s `getVariant()` |
| **Icy's Better Horses** | `1.1.6` (no new entities, has `bh_isHitched`) | `1.1.6` and `2.0.0` (`icys-better-horses:*` 15 breeds, no hitching posts, player-only riding enforced by Icy's 2.0) |
| **Alex's Mobs** | Official `1.22.9` | Raguto's unofficial port (`1.22.17`) and Alex's Mobs Continued (`2.2.2`) |
| **Better Mob Combat** | Better Mob Combat (`1.3.0` + Mob Player Animator `1.3.3`) and Reimagined (`1.1.17`–`1.1.19`) | Better Mob Combat - Reimagined (`1.1.19`–`1.1.22`) |
| **Realm RPG: Sea Dwellers** | `2.9.9` (`11` Mermorph entity types + `seashell_of_*` replacement continuity) | `1.0.2_25.09.2026` Remastered (`seadwellers:mermorph` variants `1..12` via `DATA_variant`, `DATA_barter`, `seashell_of_random`, `ocean_dragon` untouched) |
| **Goety - The Dark Arts** | `2.5.61.1` (`2.5.x` reflective state handles) | `3.2.3` (`3.x` reflective state handles, zero static Goety links) |
| **Ribbits & Guard Ribbits** | Ribbits `3.0.5`, Guard Ribbits `1.0.7` (`net.minecraft.world.item.DyeColor` / GeckoLib `4.8.4`) | Ribbits `4.1.6`, Guard Ribbits `2.0.0` (GeckoLib `4.9.6`) |
| **Kobolds!** | `2.12.0` (7 distinct eligible entity types + `Kobold->Warrior` promotion event listener) | `4.0.3` (unified `kobolds:kobold` with reflective dynamic getters `isEnchanter`/`isEngineer`/`isWarrior` + `!isBaby()`) |
| **Dwarf's & Goblin's Tyranny** | Dwarf's `1.0.9`, Goblin's `1.2.5b` (6 eligible dwarves, 6 eligible goblins) | Dwarf's `1.0.9`, Goblin's `1.2.5` (identical reflection bindings over entity data/effects) |
| **Townstead scaling** | Life-stage scale + mirrored expressed genes | Life-stage scale + `Attributes.SCALE` base value copy |
| **Datapack tag path** | `data/mcamobcompat/tags/entity_types/` (`pack_format` `15`) | `data/mcamobcompat/tags/entity_type/` (`pack_format` `48`) |
| **Networking channel** | Forge `SimpleChannel` (`mcamobcompat:proxy_pair`, protocol `4`) | NeoForge `CustomPacketPayload` (`mcamobcompat:proxy_pair` + `mcamobcompat:proxy_policy`, registrar `"4"`) |
| **Cross-version world moves** | Keep Forge worlds on 1.20.1 | Worlds cannot transfer directly between 1.20.1 and 1.21.1 due to MC/MCA/entity mod format changes |
