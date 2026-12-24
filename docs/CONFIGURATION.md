# Configuration

MCA: Mob Compatibility uses three TOML configuration files. Every integration toggle, server rule, and client visual/voice preference has its own section and safe defaults.

| File | Location | Scope | When changes apply |
|---|---|---|---|
| **Common** | `config/mcamobcompat-common.toml` | Module toggles & debug logging | Immediately on reload (modules enabled mid-world activate on the server thread; caches drop automatically) |
| **Server** | `<world>/serverconfig/mcamobcompat-server.toml` | Gameplay rules, NPC bridging, chores, threats, mounts | Immediately on reload (server-authoritative; server syncs updated policy to connected clients automatically) |
| **Client** | `config/mcamobcompat-client.toml` | Client rendering fallbacks & MCA villager voices | Immediately on reload (visual/audio only; never alters server behavior or identities) |

> [!TIP]
> To apply the same `mcamobcompat-server.toml` settings to every newly created single-player or server world automatically, place a configured copy inside your instance's `defaultconfigs/` folder.

---

## Common config (`mcamobcompat-common.toml`)

### `[general]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `debugLogging` | boolean | `false` | Logs detailed classification decisions and integration diagnostics at INFO level. Prefer `/mcamobcompat` commands when diagnosing individual entities. |

### `[modules]`

Disabling a module makes MCA: Mob Compatibility completely ignore that mod's entities. Turning a character module off stops bridging, routing, and rendering new actors while preserving existing records safely.

| Key | Type | Default | Effect |
|---|---|---|---|
| `guardVillagers` | boolean | `true` | Enables Guard Villagers integration. **Warning:** Turning this off also disables the conversion guard that prevents Guard Villagers from destroying MCA villagers. |
| `swem` | boolean | `true` | Enables SWEM (`swem`) mount classification and ownership reading. |
| `geneticAnimals` | boolean | `true` | Enables Genetic Animals (`eanimod`) livestock classification. |
| `dragnLivestock` | boolean | `true` | Enables DragN's Livestock Overhaul (`dragnlivestock`) livestock and mount classification. |
| `icysBetterHorses` | boolean | `true` | Enables Icy's Better Horses (`icys_better_horses`) ownership and hitching integration. |
| `alexsMobs` | boolean | `true` | Enables Alex's Mobs (`alexsmobs`) mount and pet classification. |
| `recruits` | boolean | `true` | Enables Villager Recruits (`recruits`) character bridging. **Warning:** Turning this off also disables protection against Recruits' villager conversions. |
| `workers` | boolean | `true` | Enables Villager Workers (`workers`) character bridging (Forge 1.20.1 only; requires Recruits). |
| `seaDwellers` | boolean | `true` | Enables Realm RPG: Sea Dwellers (`seadwellers`) Mermorph integration. **Warning:** Turning this off also disables Heart of the Sea villager conversion protection. |
| `vinery` | boolean | `true` | Enables [Let's Do] Vinery (`vinery`) Wandering Winemaker (`vinery:wandering_winemaker`) integration alongside `[wandering_traders] includeVinery`. |
| `ribbits` | boolean | `true` | Enables Ribbits (`ribbits`) Swamp Ribbit villager integration (`0.3.8`). |
| `guardRibbits` | boolean | `true` | Enables Guard Ribbits (`guardribbits`) marsh Guard Ribbit combatant and village defense integration (`0.3.8`). |
| `kobolds` | boolean | `true` | Enables Kobolds! (`kobolds`) adult Kobold integration (`0.3.8`), excluding juveniles and undead Kobolds. |
| `dwarfsTyranny` | boolean | `true` | Enables Dwarf's Tyranny (`dwarfs_tyranny`) living colony Dwarf integration (`0.3.8`). |
| `goblinsTyranny` | boolean | `true` | Enables Goblin's Tyranny (`goblins_tyranny`) peaceful/neutral tavern and trader Goblin integration (`0.3.8`). |
| `magicRealms` | boolean | `true` | Enables Magic Realms (`magic_realms`, NeoForge 1.21.1 only) Tavernkeep, mercenaries, and Bandits (`0.4.1`). Dormant on Forge 1.20.1. |
| `huntersReturn` | boolean | `true` | Enables Hunter's Return (`hunters_return`) Hunter Illager integration (`0.4.1`). |
| `valarianConquest` | boolean | `true` | Enables Valarian Conquest (`valarian_conquest`) Citizens, Soldiers, and Archers integration (`0.4.1`). |
| `visitingVillagers` | boolean | `true` | Enables Visiting Villagers (`visitingvillagers` by `redstone3game`) temporary guest integration (`0.4.1`). |
| `bountifulVillager` | boolean | `true` | Enables Bountiful Villager (`bountiful_npc`) receptionist and Bounty Board integration directly on real MCA villagers (`0.4.1`). |
| `carryOn` | boolean | `true` | Enables Carry On (`carryon`) transport tracking for bridged characters. Off: characters cannot be carried. |
| `townstead` | boolean | `true` | Enables Townstead (`townstead`) Roots, species rig, scale, and livery visual mirroring onto MCA render views. |
| `betterMobCombat` | boolean | `true` | Enables combat animation bridging and MCA model alignment for Better Mob Combat (via Mob Player Animator) and Better Mob Combat - Reimagined. |

---

## Client config (`mcamobcompat-client.toml`)

Client options can only fall back to native rendering or native sounds; they never alter server-side identities, permissions, or controls.

### `[rendering]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaAppearance` | boolean | `true` | Master client toggle to draw bridged characters as their MCA persons where allowed by the server. `false` draws every NPC using its own mod's model. |
| `keepOriginalGuardRecruitWorkerModels` | boolean | `false` | *(Added in `0.4.1`.)* Keeps original models, renderers, textures, animations, and armor for **Guard Villagers**, **Villager Recruits**, and **Villager Workers** (including promoted roles) on this client while preserving MCA identities, voice-follows-native rules, AI, inventories, and permissions. Other guards (such as **Guard Ribbits**) and unrelated characters stay unchanged. |
| `nativeRenderTypes` | list of strings | `[]` | List of entity type IDs (e.g., `["recruits:nomad"]`) this client always draws with their native model. |
| `animationBridge` | boolean | `true` | Animates MCA-drawn characters and villagers with Better Mob Combat / Better Mob Combat - Reimagined weapon stances, combos, and ranged recoil. |
| `roleOutfits` | boolean | `true` | Draws role overlays (`recruit`, `noble`, `worker`, `cook`) over serving characters' own clothes where enabled on the server. |
| `townsteadLayers` | boolean | `true` | Mirrors Townstead Roots skin tints, overlays, attachments, custom eyes, species rigs, build proportions, senior hair, and state forms onto MCA render views. |
| `townsteadScale` | boolean | `true` | Mirrors Townstead life-stage scale (and `Attributes.SCALE` on 1.21.1) onto MCA render views. |
| `townsteadLivery` | boolean | `true` | Mirrors Townstead armor livery onto MCA render views. |

### `[voices]`

Applies only to bridged actors currently drawn as their MCA persons, honoring MCA's own `useMCAVoices` and `useVanillaVoices` configuration.

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaVoices` | boolean | `true` | Master client toggle for replacing native mob/villager sounds with gendered, pitched MCA villager voices. |
| `guardVillagers` | boolean | `true` | Use MCA voices for Guard Villagers guards. |
| `recruits` | boolean | `true` | Use MCA voices for Villager Recruits soldiers and nobles. |
| `workers` | boolean | `true` | Use MCA voices for Villager Workers villagers. |
| `wanderingTraders` | boolean | `true` | Use MCA voices for Wandering Traders. |
| `pillagers` | boolean | `true` | Use MCA voices for Pillagers. |
| `witches` | boolean | `true` | Use MCA voices for Witches (including Special Mobs Witches). |
| `illagers` | boolean | `true` | Use MCA voices for Vindicators, Evokers, Illusioners, Goety outlaws, and modded Illagers. |
| `ironsWizards` | boolean | `true` | Use MCA voices for Iron's Spells 'n Spellbooks neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`). |
| `seaDwellers` | boolean | `true` | Use MCA voices for Sea Dwellers Mermorphs while `[sea_dwellers] useAquaticMcaAppearance = true` (native sounds remain active with default appearance). |
| `ribbits` | boolean | `true` | Use MCA voices for Ribbits while `[ribbits] useRibbitMcaAppearance = true` (native Ribbit voices and instrument music stay untouched in default native appearance). |
| `guardRibbits` | boolean | `true` | Use MCA voices for Guard Ribbits while `[guard_ribbits] useGuardRibbitMcaAppearance = true` (native sounds stay active with default appearance). |
| `kobolds` | boolean | `true` | Use MCA voices for adult Kobolds while `[kobolds] useKoboldMcaAppearance = true` (music items like `music_kobblestone` stay untouched). |
| `dwarfsTyranny` | boolean | `true` | Use MCA voices for living Dwarves while `[dwarfs_tyranny] useDwarfMcaAppearance = true`. |
| `goblinsTyranny` | boolean | `true` | Use MCA voices for eligible Goblins while `[goblins_tyranny] useGoblinMcaAppearance = true` (Bard music and anvil/ambient cues stay native). |
| `magicRealms` | boolean | `true` | Use MCA voices for Magic Realms Tavernkeep, mercenaries, and humans while rendered as MCA *(NeoForge 1.21.1)*. |
| `huntersReturn` | boolean | `true` | Use MCA voices for Hunter's Return Hunter Illagers while rendered as MCA. |
| `valarianConquest` | boolean | `true` | Use MCA voices for Valarian Conquest Citizens, Soldiers, and Archers while rendered as MCA. |
| `visitingVillagers` | boolean | `true` | Use MCA voices for Visiting Villagers while rendered as MCA. |

### `[surrender]` *(Client)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `showSurrenderText` | boolean | `true` | *(Added in `0.4.1`.)* Shows automatic unsolicited action-bar surrender notices when an eligible enemy yields nearby or after combat. `false` hides those unsolicited notices on this client only while keeping raised hands, native white flags, state sync, intentional right-click interaction help, and redemption feedback intact. |

---

## Server config (`mcamobcompat-server.toml`)

### `[guard_villagers]`

| Key | Type / Values | Default | Range | Effect |
|---|---|---|---|---|
| `blockGuardConversion` | boolean | `true` | — | **Safety critical:** Blocks Guard Villagers' destructive crouch-right-click villager conversion on both client and server. |
| `recruitMcaVillagersAsGuards` | boolean | `true` | — | Turns the blocked crouch-right-click weapon gesture into safe enlistment (`guardRecruitmentMode`). Requires `blockGuardConversion = true`. |
| `guardRecruitmentMode` | `NATIVE_GUARD`, `MCA_PROFESSION` | `NATIVE_GUARD` | — | `NATIVE_GUARD`: creates a Guard Villagers guard keeping the exact MCA villager hidden behind it (needs `treatGuardsAsMcaGuards` & `guardMcaInteraction`). `MCA_PROFESSION`: assigns MCA's `mca:guard` profession in place. |
| `treatGuardsAsMcaGuards` | boolean | `true` | — | Gives `#mcamobcompat:guard` entities persistent MCA identities (name, gender, personality, hearts) while Guard Villagers is active. |
| `guardMcaInteraction` | boolean | `true` | — | Pairs each bridged guard with a hidden MCA villager so plain right-click opens MCA's screen and its **Other** button opens Guard Villagers' inventory. Requires `treatGuardsAsMcaGuards`. |
| `guardAppearance` | `MCA`, `NATIVE` | `MCA` | — | Server policy for drawing bridged guards as their MCA person (`MCA`) or Guard Villagers' model (`NATIVE`). |
| `guardShowNameTag` | boolean | `true` | — | Permanently shows the guard's rolled/MCA name above its head. Turning off stops new guards from receiving one without stripping existing nameplates. |
| `protectMcaVillagers` | boolean | `true` | — | Alerts nearby guards when a hostile mob attacks or targets an MCA villager or Villager Workers worker. |
| `preventGuardFriendlyFire` | boolean | `true` | — | Prevents guards from targeting MCA villagers and cancels accidental guard/arrow damage to MCA villagers. |
| `retaliateAgainstPlayers` | boolean | `false` | — | Also alerts guards when a player attacks an MCA villager. |
| `guardHelpRange` | integer | `32` | `1`–`128` | Search radius (in blocks) for alerting nearby guards. |
| `maxGuardsAlerted` | integer | `8` | `1`–`64` | Maximum guards alerted by a single attack incident. |
| `followAddonTargets` | boolean | `true` | — | Pushes player pursuit targets set by MCA addons (e.g., MCA: Crime) on the hidden proxy up to the visible guard. |
| `guardFollowWithoutHero` | boolean | `true` | — | Lets bridged guards ordered to Follow walk to their player (and teleport past 16 blocks if Guard Villagers' `guardTeleport` allows) even without Hero of the Village. |

### `[recruits]`

| Key | Type / Values | Default | Range | Effect |
|---|---|---|---|---|
| `mcaCharacters` | boolean | `true` | — | Gives all Villager Recruits soldiers, companions, and nobles persistent MCA persons. |
| `mcaInteraction` | boolean | `true` | — | Plain right-click opens MCA's screen; its **Other** button opens Recruits' inventory/orders or hire screen. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | — | Server policy for drawing recruits as MCA persons or Recruits models. |
| `villagerConversion` | `ENLIST`, `BLOCK` | `ENLIST` | — | `ENLIST`: noble hires targeting an MCA villager enlist that same person through Recruits' emerald payment/ownership. `BLOCK`: refuses the hire unpaid. At a Recruits work block, `ENLIST` makes the same person one unowned recruit of that block's type and `BLOCK` leaves them jobless. Noble conversions are always blocked. |
| `lawEnforcement` | boolean | `false` | — | Assigns MCA's `mca:guard` profession to recruits' hidden persons so MCA: Crime and MCA: Reputation treat them as law enforcement. |
| `followAddonTargets` | boolean | `true` | — | When `lawEnforcement` is `true`, forwards MCA addon pursuit targets onto eligible recruits (respecting owner, allies, treaties, stances, and hold-fire). |
| `protectMcaVillagers` | boolean | `true` | — | Alerts nearby idle recruits (Neutral/Aggressive stance, not holding fire, non-noble) when mobs attack MCA villagers or workers. |
| `retaliateAgainstPlayers` | boolean | `false` | — | Also alerts eligible recruits when a player attacks an MCA villager. |
| `helpRange` | integer | `32` | `1`–`128` | Search radius (in blocks) for alerting recruits. |
| `maxAlerted` | integer | `8` | `1`–`64` | Maximum recruits alerted per incident. |
| `preventFriendlyFire` | boolean | `false` | — | Stops recruits from targeting MCA villagers due to "attack what owner attacks", except on Raid stance or in self/owner/protectee defense. |
| `showNameTag` | boolean | `false` | — | Permanently shows the recruit's MCA name above its head (only adds to new/un-named recruits when enabled). |

### `[workers]`

*(Applicable on Forge 1.20.1; keys exist identically on NeoForge 1.21.1 where Villager Workers is unavailable.)*

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Gives Villager Workers villagers persistent MCA persons. |
| `mcaInteraction` | boolean | `true` | Plain right-click opens MCA's screen; its **Other** button opens Workers' management screen (for owners) or merchant stall (for customers). |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Server policy for drawing workers as MCA persons or Workers models. |
| `preventFriendlyFire` | boolean | `false` | Stops workers from targeting MCA villagers under inherited Recruits owner-attack rules. |
| `showNameTag` | boolean | `false` | Permanently shows the worker's MCA name above its head. |

### `[pillagers]`

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `enabled` | boolean | `true` | Gives vanilla Pillagers (`minecraft:pillager`) persistent, hostile MCA persons. Off suspends without deleting records. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Draws bridged Pillagers as MCA persons in raider coats or vanilla models. |

### `[illagers]`

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `enabled` | boolean | `true` | Master toggle for vanilla and modded Illagers (excluding Pillagers). |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Draws bridged Illagers as MCA persons or native models. |
| `archetypeOutfits` | boolean | `true` | Dresses each Illager according to its combat/magic archetype across 11 pools (re-dresses existing old Pillager coats once). Off uses Pillager coats. |
| `vindicators` | boolean | `true` | Bridges `minecraft:vindicator`. |
| `evokers` | boolean | `true` | Bridges `minecraft:evoker`. |
| `illusioners` | boolean | `true` | Bridges `minecraft:illusioner`. |
| `illagerInvasion` | boolean | `true` | Bridges humanoid Illagers from Illager Invasion (`illagerinvasion`). |
| `savageAndRavage` | boolean | `true` | Bridges humanoid Illagers from Savage & Ravage (`savage_and_ravage`). |
| `itTakesAPillage` | boolean | `true` | Bridges humanoid Illagers from It Takes a Pillage (`takesapillage`). |
| `friendsAndFoes` | boolean | `true` | Bridges Illagers from Friends & Foes (`friendsandfoes`). |
| `enchantWithMob` | boolean | `true` | Bridges Enchanters from Enchant with Mob (`enchantwithmob`). |
| `illageAndSpillage` | boolean | `true` | Bridges curated humanoid Illagers from Illage and Spillage (`illageandspillage`). |
| `ironsSpellbooks` | boolean | `true` | Bridges hostile humanoids from Iron's Spells 'n Spellbooks (`archevoker`, `cultist`, `magehunter_vindicator`). |
| `ironsArtifice` | boolean | `true` | Bridges hostile Illagers from Iron's Arms 'n Artifice (`illificer`, `gunslinger`). |
| `goety` | boolean | `true` | Bridges curated humanoid Illagers from Goety - The Dark Arts (`crusher`, `piker`, `storm_caster`, `cryologer`, `preacher`, `sorcerer`, `envioker`, `inquillager`, `conquillager`). |
| `otherModdedIllagers` | boolean | `true` | Bridges Illager Revolution, Dungeons Mobs, Illager Additions, `#mcamobcompat:illager`, and auto-detected humanoid Illagers. |
| `autoDetectModdedIllagers` | boolean | `true` | Under `otherModdedIllagers`, auto-bridges unknown humanoid `AbstractIllager` subclasses (`width <= 1.2`, `1.5 <= height <= 2.6`) not in `#mcamobcompat:excluded_illagers`. |

### `[witches]`

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `enabled` | boolean | `true` | Gives vanilla Witches persistent, hostile MCA persons in witch outfits. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Draws bridged Witches as MCA persons or vanilla models. |
| `includeSpecialMobs` | boolean | `true` | Also bridges Special Mobs (`specialmobs`) themed Witch subclasses while `[witches] enabled` is `true`. |

### `[surrender]`

*(Added in `0.4.0`. Server-authoritative rules synced automatically to connected clients over protocol `4`. Out-of-range numbers clamp safely; invalid `redemptionItem` IDs log one warning and fall back to `minecraft:emerald`.)*

| Key | Type / Values | Default | Range | Effect |
|---|---|---|---|---|
| `enabled` | boolean | `true` | — | Enables hostile surrender, disarming, retaliation truces, and item-offer redemption. Switching off cleans active surrender goals/state safely. |
| `unarmedSpawnChance` | double | `0.10` | `0.0`–`1.0` | Probability (`10%`) that a freshly spawned normally armed eligible hostile starts calmly surrendered without generating a free weapon drop. Never rerolled on load. |
| `disarmChance` | double | `0.10` | `0.0`–`1.0` | Probability (`10%`) per surviving direct primary player melee hit dealing at least `disarmMinDamage` to disarm/surrender the target (also applies to casters and naturally unarmed actors). |
| `disarmMinDamage` | double | `4.0` | `0.0`–`1024.0` | Minimum actual post-mitigation health damage (`4.0` = `2` hearts) required to roll `disarmChance`. |
| `lowHealthFraction` | double | `0.25` | `0.0`–`1.0` | Surviving direct primary player melee hits leaving health at or below this fraction of max health (`25%`) guarantee surrender even without a weapon or successful disarm roll. `0.0` disables health-threshold surrender. |
| `eliteLowHealthFraction` | double | `0.10` | `0.0`–`1.0` | *(Added in `0.4.1`.)* Maximum fraction of effective max health at or below which an eligible elite/miniboss in `#mcamobcompat:surrender_elites` guarantees surrender from a surviving direct primary player melee hit (effective gate is `min(lowHealthFraction, eliteLowHealthFraction)`). Elites never spawn surrendered, never disarm on heavy hits, and never yield from missing equipment; mobs in `#mcamobcompat:surrender_excluded` never surrender. |
| `retaliationTicks` | integer | `600` | `0`–`72000` | Duration (`600` ticks = `30` seconds) that a subsequent damaging hit from a living aggressor breaks calm surrender and permits retaliation before calming down again. `0` disables retaliation. |
| `redemptionItem` | string | `"minecraft:emerald"` | Valid item ID | Registry ID (`namespace:path`) of the item consumed (1 per redemption in Survival; free in Creative) when right-clicking a calmly surrendered hostile to redeem them into a resident MCA villager. |
| `allowDialogue` | boolean | `true` | — | *(Added in `0.4.1`.)* Allows players to open MCA dialogue on calmly surrendered hostiles when interacting empty-handed (supporting parley and in-dialogue redemption when paired with MCA: Conversations; synced via `ProxyPairs.Policy.SURRENDER_DIALOGUE`). |

### `[wandering_traders]`

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `enabled` | boolean | `true` | Gives Wandering Traders (and Vinery Wandering Winemakers when enabled) persistent visiting MCA persons. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Draws Wandering Traders as MCA persons (`NATIVE` keeps native vanilla/Vinery models and clothing; invisibility potions always yield to native rendering). |
| `allowSettlement` | boolean | `true` | Allows players liked by the trader to invite it to settle into a village via dialogue `"Ask to stay"` or `/mcamobcompat character settle`, releasing llamas or `vinery:mule` companions cleanly. |
| `includeVinery` | boolean | `true` | Also bridges [Let's Do] Vinery's `vinery:wandering_winemaker` as a visiting MCA character while `[modules] vinery` and `[wandering_traders] enabled` are `true`. |

### `[sea_dwellers]`

*(Added in `0.3.5`. Enabled automatically when Realm RPG: Sea Dwellers `seadwellers` is installed and `[modules] seaDwellers = true`.)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Bridges eligible Mermorph traders (`11` types on 1.20.1; variants `1..12` on `seadwellers:mermorph` on 1.21.1) into persistent `RESIDENT` MCA identities automatically, including existing worlds. `random_mermorph`, `ocean_dragon`, wildlife, and enemies remain unbridged. |
| `mcaInteraction` | boolean | `true` | Plain right-click opens MCA's screen; MCA's **Trade** or **Other** button, and `/mcamobcompat character trade` execute a 1-for-1 native barter. Holding a Seashell in main hand continues to perform native role/variant switching directly. |
| `useAquaticMcaAppearance` | boolean | `false` | Default `false` keeps Sea Dwellers' own model, textures, and animations. Setting `true` renders eligible Mermorphs as custom water-themed MCA villagers (original gill/scale/fin/glow art and role outfits). Server-authoritative world setting synced to clients within ~1s on reload without respawning traders or altering identities, hearts, or trade behavior. |
| `blockVillagerConversion` | boolean | `true` | Blocks `#seadwellers:mermorph_turn_items` (Heart of the Sea) from discarding adult MCA villagers and bridged Wandering Traders underwater. |
| `showNameTag` | boolean | `false` | Shows a persistent nameplate above bridged Mermorphs. |

### `[magic_realms]`

*(Added in `0.4.1`. Applicable on NeoForge `1.21.1` when Magic Realms `magic_realms` is installed and `[modules] magicRealms = true`; dormant on Forge `1.20.1`.)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Bridges `magic_realms:tavernkeep` and all 9 mercenary types (`SERVICE`) into persistent MCA villager identities while preserving contracts, ownership, and native items. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Client display policy for bridged Magic Realms humanoids. |
| `bandits` | boolean | `true` | Bridges hostile `magic_realms:bandit` actors as surrender-eligible hostiles *(undead `magic_realms:tim`, creatures/summons, and spell helpers stay excluded)*. |
| `showNameTag` | boolean | `false` | Shows a persistent nameplate above bridged Magic Realms NPCs drawn as MCA. |

### `[hunters_return]`

*(Added in `0.4.1`. Enabled when Hunter's Return `hunters_return` is installed and `[modules] huntersReturn = true`.)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Gives Hunter Illagers (`hunters_return:hunter`) persistent hostile MCA identities eligible for surrender & redemption while preserving hunting, bow/boomerang combat, food healing, and secondary gear. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Client display policy for bridged Hunter Illagers. |
| `showNameTag` | boolean | `false` | Shows a persistent nameplate above bridged Hunter Illagers drawn as MCA. |

### `[valarian_conquest]`

*(Added in `0.4.1`. Enabled when Valarian Conquest `valarian_conquest` is installed and `[modules] valarianConquest = true`.)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Bridges Citizens (`male_citizen`, `female_citizen`), Soldiers (`soldier`), and Archers (`archer`) with Scoreboard Team faction allegiance, owner-only controls, and citizen-to-fighter promotion continuity. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Client display policy for bridged Valarian Conquest citizens and fighters. |
| `showNameTag` | boolean | `false` | Shows a persistent nameplate above bridged Valarian Conquest NPCs drawn as MCA. |

### `[visiting_villagers]`

*(Added in `0.4.1`. Enabled when redstone3game's Visiting Villagers `visitingvillagers` is installed and `[modules] visitingVillagers = true`.)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Treats temporary `visitor`, `baby_visitor`, and `wandering_visitor` guests as `VISITOR` MCA identities with live offers and schedules while refusing permanent population settlement. |
| `appearance` | `MCA`, `NATIVE` | `NATIVE` | Client display policy (`NATIVE` default preserves native guest models and upstream spawn checks). |
| `showNameTag` | boolean | `false` | Shows a persistent nameplate above bridged Visiting Villagers drawn as MCA. |

### `[bountiful_villager]`

*(Added in `0.4.1`. Enabled when Bountiful Villager `bountiful_npc` is installed and `[modules] bountifulVillager = true`.)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `enabled` | boolean | `true` | Connects `bountiful_npc:receptionist` directly on real MCA villagers (`VillagerEntityMCA`), preserving board links across MCA conversion, sneak-click MCA access alongside plain-click Bounty Board / atomic turn-in / dialogue access, and role cleanup when changing professions. |

### `[irons_spellbooks]`

*(Added in `0.3.6`. Controls neutral/merchant wizards from Iron's Spells 'n Spellbooks `irons_spellbooks`.)*

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `wizardMerchants` | boolean | `true` | Gives Iron's Spells 'n Spellbooks neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`) persistent friendly MCA identities while keeping native trades and provocation behavior. |
| `appearance` | `MCA`, `NATIVE` | `MCA` | Client display policy for bridged Iron's merchant wizards (`MCA` via `EntityRenderHook` or native GeckoLib model). |

### Species integrations (`[ribbits]`, `[guard_ribbits]`, `[kobolds]`, `[dwarfs_tyranny]`, `[goblins_tyranny]`, added `0.3.8`)

Each `0.3.8` species section lives in `<world>/serverconfig/mcamobcompat-server.toml` (server-authoritative; synced automatically to connected clients). Changes apply live within **~1 second** (`20` ticks) without respawning NPCs, deleting native offers/quests/inventories, or discarding previously earned MCA relationship data. Existing NPCs in previously saved chunks are adopted automatically on chunk load.

| Section | Social Behavior Key (`default = true`) | Themed Appearance Key (`default = false`) | Nameplate Key (`default = false`) | Special Preservation & Role Notes |
|---|---|---|---|---|
| `[ribbits]` | `mcaCharacters` | `useRibbitMcaAppearance` | `showNameTag` | All 5 Ribbit professions; Merchant & Fisherman trades via **Trade** / **Other**; crouch + Amethyst Shard sets home; instrument music untouched. |
| `[guard_ribbits]` | `mcaCharacters` | `useGuardRibbitMcaAppearance` | `showNameTag` | Marsh Guard Ribbit (`SERVICE` defender); preserves native shield blocking, spears, targeting, and Ribbits coexistence. |
| `[kobolds]` | `mcaCharacters` | `useKoboldMcaAppearance` | `showNameTag` | Adult Kobolds (`kobold_child`/babies, `kobold_zombie`, `kobold_skeleton` excluded); preserves Emerald/Captain barter, Amethyst Shard breeding/healing, unfound Rascal loot, and 1.20.1 promotion continuity. |
| `[dwarfs_tyranny]` | `mcaCharacters` | `useDwarfMcaAppearance` | `showNameTag` | 6 living colony Dwarves (`skeleton_dwarf_*` & `golem_mole` excluded); preserves shops, King **Quests** (no move/follow), Gem Requests, Dwarf Reputation rules, and 4-color braided beards. |
| `[goblins_tyranny]` | `mcaCharacters` | `useGoblinMcaAppearance` | `showNameTag` | 6 peaceful/neutral Goblins (camp fighters, `cave_goblin`, pets, drones, projectiles excluded); preserves menus, Wanderer Coin barter, Merchant brown-mushroom feeding, stationary check, and Blacksmith Disguise rule. |

*(On all five sections above, `namesActor` is `false` to preserve native/Easter-egg actor names; `showNameTag` only makes an existing custom name visible continuously if turned `true`.)*

#### Four-combination setting matrix

All four combinations of `mcaCharacters` and `use*McaAppearance` are supported at runtime (and clients can also opt out locally via `[rendering] mcaAppearance = false` or `nativeRenderTypes`):

| `mcaCharacters` | `use*McaAppearance` | Resulting Gameplay & Visual Behavior |
|---|---|---|
| `true` *(default)* | `false` *(default)* | **Native visuals + MCA social life:** Original upstream model, textures, animations, and sounds stay active while eligible NPCs participate in MCA interactions, persistent relationships, and applicable villager systems. Existing NPCs gain support on load without respawning. |
| `true` | `true` | **Themed MCA appearance + MCA social life:** Eligible NPCs render as custom themed MCA villagers (species skin overlays, 3D traits, role outfits, matching silhouette scales, and MCA villager voices where enabled) alongside full MCA social behavior. |
| `false` | `false` | **Suspended / Vanilla upstream only:** MCA social interactions are disabled (`CharacterInfo.Lifecycle.SUSPENDED` for existing records), existing hidden proxies sit idle and hidden without deleting earned relationship history, and native models/clicks run directly. |
| `false` | `true` | **Visual-only conversion:** Eligible NPCs render with the custom themed MCA appearance while **all MCA gameplay is off**—clicks go straight to the upstream mod, no MCA interactions open, proxies stay marked temporary/non-resident without seeking homes, actor custom names are left untouched, and village assault/mourning relays stay disabled. Any disposable visual-only proxy with zero earned hearts/family is retired automatically if removed. |

### `[characters]`

| Key | Type / Values | Default | Range | Effect |
|---|---|---|---|---|
| `editorPermission` | `ANYONE`, `OWNER_OR_UNOWNED`, `OPERATORS` | `OWNER_OR_UNOWNED` | — | Who may open MCA's Villager Editor on bridged characters. |
| `editorAdminPermissionLevel` | integer | `2` | `0`–`4` | Permission level needed to alter age, traits, personality, mood, memories, or family links in the editor. |
| `editorSessionMinutes` | integer | `10` | `1`–`120` | Duration before an open editor session expires. |

### `[ambush]` *(0.4.5, NeoForge 1.21.1; `[modules] ambush = true`)*

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `crewCharacters` | boolean | `true` | Allows compatible newly encountered AMBUSH crew to receive recognizable MCA identities while keeping encounter safety active. |
| `friendlySocial` | `IDLE_ONLY`, `NATIVE_ONLY` | `IDLE_ONLY` | `IDLE_ONLY` permits brief safe social access on idle friendly crew/convoy traders; `NATIVE_ONLY` disables optional crew social actions while keeping encounter safety active. |
| `dutyAppearance` | `NATIVE`, `ADAPTER` | `NATIVE` | Keeps native rendering on duty by default to preserve seats, deck transforms, and cannon poses. |
| `releasedSettlement` | `EXISTING_RULES`, `NEVER` | `EXISTING_RULES` | Governs whether confirmed released eligible survivors may use existing visitor settlement rules (never forces settlement). |
| `excludedEncounterIds` | list of strings | `[]` | Exact resolved encounter or action IDs excluded from new social adoption while keeping objective/surrender safety active. |

### `[tensura]` *(0.4.5, NeoForge 1.21.1; `[modules] tensura = true`)*

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Enables persistent MCA identities for eligible adult Tensura settlement residents, merchants, defenders, and visitors. |
| `mcaInteraction` | boolean | `true` | Routes plain right-clicks on peaceful eligible Tensura NPCs to MCA while preserving native items/naming/commands. |
| `useTensuraMcaAppearance` | boolean | `false` | Keeps original Tensura models/animations by default; `true` applies themed MCA clothing/traits to eligible forms (hard-excluded bosses/clones stay native). |
| `civilianCharacters`, `merchantCharacters`, `defenderCharacters`, `visitorCharacters` | boolean | `true` | Per-role social adoption switches (native standing/reputation always wins). |
| `ownedCharacters` | boolean | `false` | Opt-in social adoption for permanently owned named subordinates (never transfers ownership via MCA hearts). |
| `animalRecognition` | boolean | `true` | Protects verified Tensura mounts, livestock, and tamed/owned pets from MCA chores and villager mount commandeering. |
| `romance` | boolean | `true` | Permits MCA romance/marriage for eligible permanent adult residents. |
| `parenting` | boolean | `false` | Opt-in parenting gate (requires `romance = true` and permanent resident status). |
| `excludedEntityTypes` | list of strings | `[]` | Exact `tensura:<path>` entity IDs excluded from Tensura social adoption. |

### `[settlement_starts]` & `[settlement_starts.valarian]` *(0.4.5; `[modules] settlementStarts = true`)*

| Key | Type / Values | Default | Range | Effect |
|---|---|---|---|---|
| `mode` | `CURATED`, `ALLOWLIST`, `PROTECT_EXISTING` | `CURATED` | — | `CURATED` ships tested built-ins + datapack rules; `ALLOWLIST` limits additions to explicit includes; `PROTECT_EXISTING` guards native/manual entries without adding new ones. |
| `includeProviders`, `excludeProviders` | list of strings | `[]` | — | Exact mod IDs (`valarian_conquest`, `ribbits`, etc.). Exclusions override inclusions. |
| `includeStructures`, `excludeStructures` | list of strings | `[]` | — | Exact `namespace:structure` IDs. Exclusions override inclusions. |
| `showUnavailable` | boolean | `false` | — | Shows unavailable/restricted destinations grayed out with localized reasons. |
| `allowUnderwater` | boolean | `false` | — | Explicit opt-in for underwater arrivals (still checks player survivability). |
| `randomFactionStarts` | boolean | `false` | — | Excludes citizenship-granting castles from random/tag picks by default; even when enabled, requires confirmation first. |
| `searchRadiusChunks` | integer | `96` | `1`–`512` | Maximum cooperative search radius around MCA's search origin. |
| `maxCandidates` | integer | `8` | `1`–`32` | Maximum candidate structure chunks evaluated per search. |
| `maxConcurrentSearches` | integer | `2` | `1`–`4` | Server-wide cap on concurrent settlement searches (2 ms/tick cooperative budget). |
| `searchTimeoutTicks` | integer | `400` | `40`–`2400` | Timeout before returning the player cleanly to the picker. |
| `sessionTimeoutTicks` | integer | `6000` | `600`–`24000` | Expiry of one Destiny selection session token. |
| `allowNewChunks` | boolean | `true` | — | When `false`, searches already-generated chunks only. |
| `onFailure` | `CHOOSE_AGAIN`, `SAFE_DEFAULT` | `CHOOSE_AGAIN` | — | Action when no safe landing is found (never grants citizenship or teleports to origin on failure). |
| `valarian.mode` | `OFFER_CITIZENSHIP`, `MEMBERS_ONLY`, `DISABLED` | `OFFER_CITIZENSHIP` | — | Controls Valarian starter citizenship in Destiny without affecting later faction gameplay. |
| `valarian.cost` | `FREE_START`, `NATIVE_COST` | `FREE_START` | — | `FREE_START` waives entry scroll payment once on initial start; `NATIVE_COST` checks and consumes exact native scroll currency (25 Gold Ingots / 5 Emeralds for Nomads). |
| `valarian.allowedFactions`, `valarian.deniedFactions` | list of strings | `[]` | — | Provider-approved Valarian faction names (`Burgundians`, `Valarians`, etc.); denied overrides allowed. |
| `valarian.arrivalGuardTicks` | integer | `0` | `0`–`100` | Optional tightly-bounded same-faction arrival guard (`0` = off by default because citizenship is verified before teleport). |

Client display preferences in `mcamobcompat-client.toml`: `[settlement_starts] showSourceMod = true`, `[ambush] showDutyHints = true`, and `[voices] tensura = true`.
| `playerEnlistment` | boolean | `true` | — | Allows players to run `/mcamobcompat character enlist <role>`. |
| `playerCivilianReturn` | boolean | `true` | — | Allows enlisters/owners (operators always may) to run `/mcamobcompat character release`. |
| `forwardMcaCommands` | boolean | `true` | — | Forwards MCA's Follow, Stay, and Move orders to the native NPC's controller. |
| `holdDuringInteraction` | boolean | `true` | — | Keeps supported non-hostile mobs stationary and facing the player for the full duration of an MCA interaction or MCA: Conversations session, releasing immediately on close, disconnect, range exit, hostility, or emergencies. |
| `roleOutfits` | boolean | `true` | — | Draws `recruit`, `noble`, `worker`, and `cook` outfits over serving characters' own clothes. |
| `roleDialogue` | boolean | `true` | — | Enables role-aware MCA opening greetings for serving guards, recruits, workers, and cooks talking to their own player. |

### `[combat]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `protectAlliedFire` | boolean | `true` | Cancels accidental NPC hits between allies (same owner, same team, Recruits allied factions, or non-hostile native NPCs vs MCA villages). |
| `protectNeutralCivilians` | boolean | `true` | Cancels incidental hits and stray arrows from combatant NPCs onto neutral MCA villagers or Villager Workers workers. |

### `[carry_on]`

| Key | Type | Default | Effect |
|---|---|---|---|
| `carryCharacters` | boolean | `true` | Lets Carry On pick up bridged character actors while keeping their hidden MCA persons attached across moves, dimensions, and restarts. |

### `[chores]`

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `protectOwnedAnimals` | boolean | `true` | Protects animals reporting a vanilla or Icy's Better Horses owner from MCA hunting chores. |
| `protectedRoles` | list of strings | `["mount", "pet"]` | `MobRole` tag names protected from MCA hunting chores (matched case-insensitively). `livestock` is intentionally omitted by default. |
| `protectNamedAnimals` | boolean | `true` | Protects any animal with a custom name tag from MCA hunting chores. |
| `protectLeashedAnimals` | boolean | `true` | Protects any animal attached to a lead from MCA hunting chores. |
| `abandonHuntOnProtectedTarget` | boolean | `true` | Clears the hunting villager's target via `McaBinding` when an attack is blocked so it does not swing forever. |

### `[threats]`

| Key | Type | Default | Range | Effect |
|---|---|---|---|---|
| `creeperAwareness` | boolean | `true` | — | Lets MCA villagers notice and react to entities in `#mcamobcompat:npc_threats`. |
| `creeperAlertRange` | integer | `8` | `2`–`32` | Maximum sight distance (blocks) at which villagers assess threats. |
| `swellingFleeRange` | integer | `4` | `1`–`16` | Range within which everyone (guards included) flees a burning fuse (doubled for charged creepers). |
| `guardsEngageCreepers` | boolean | `true` | — | Lets healthy adult MCA guards and archers attack non-deadly creepers instead of fleeing. |
| `dismountToFlee` | boolean | `true` | — | Makes mounted MCA villagers dismount before fleeing a threat. |

### `[mounts]`

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `npcRidingPolicy` | `REFUSE`, `ALLOW_INERT` | `REFUSE` | `REFUSE`: cancels MCA villager riding on `#mcamobcompat:player_only_mounts` or owned/hitched Icy's horses and notifies the player. `ALLOW_INERT`: seats the villager anyway as an unsteerable passenger. |

### Per-mod recognition switches

| Section | Key | Type | Default | Effect |
|---|---|---|---|---|
| `[swem]` | `recognizeAsMounts` | boolean | `true` | Recognizes SWEM horses as mounts (read-only). |
| `[genetic_animals]` | `recognizeLivestock` | boolean | `true` | Recognizes Genetic Animals (`eanimod`) entities as livestock. |
| `[dragn_livestock]` | `recognizeLivestock` | boolean | `true` | Recognizes DragN's Livestock Overhaul O-Animals as livestock/mounts. |
| `[icys_better_horses]` | `recognizeOwnership` | boolean | `true` | Reads Icy's Better Horses ownership for hunting and riding protection. |
| `[alexs_mobs]` | `recognizeAnimals` | boolean | `true` | Classifies Alex's Mobs' 4 ground mounts and 20 tamable pets (when off, tamed animals are still protected by vanilla ownership). |

### `[townstead]` *(Added in `0.4.2`)*

Configures Townstead physiological needs simulation for eligible bridged MCA characters when **Townstead** (`townstead`) is installed alongside `[modules] townstead = true`:

| Key | Type | Default | Effect |
|---|---|---|---|
| `needs` | boolean | `true` | Enables Townstead physiological needs AI (`TownsteadNeedsGoal` / `TownsteadNeedsController`), speed/health bridging, and natural recovery for participating bridged characters. |
| `needsHarm` | boolean | `true` | Mirrors Townstead starvation, dehydration, and thermal crisis harm onto participating bridged actors (capped non-lethally unless Townstead's own `needsCanKill` setting allows fatality). |
| `needsRest` | boolean | `true` | Allows fatigued land-based bridged characters (`RESIDENT_STANDARD` and `VISITOR_GUEST`) to seek nearby unoccupied beds and recover energy when off-duty or exhausted. |
| `needsThermalRelief` | boolean | `true` | Allows thermally stressed bridged characters (Townstead `0.8+`) to seek nearby warmth, cooling, or shelter when safe. |

### `[traits]` *(Added in `0.4.3`, `mcamobcompat-server.toml`)*

Server-authoritative MCA trait generation controls applied **strictly once** when creating a new Mob Compat character identity (existing identities, enlisted villagers, explicit edits, and ordinary MCA villagers outside Mob Compat are never modified):

| Key | Type | Default | Effect |
|---|---|---|---|
| `disableAllTraits` | boolean | `false` | Clears all automatically generated MCA traits (including registered add-on traits) on newly created Mob Compat identities while preserving `traitBlacklist` for later use. |
| `traitBlacklist` | list of strings | `[]` | Trait registry IDs excluded from automatic generation on new identities. Rejected traits are never rerolled to fill a quota; namespaces are preserved (bare IDs default to `mca:`). |
| `disableTraitsForRoles` | list of strings | `[]` | Optional adapter role IDs (e.g. `"recruits"`, `"ribbits"`) whose newly created identities receive zero automatic traits. |
| `disableTraitsForTypes` | list of strings | `[]` | Optional entity type IDs (e.g. `"recruits:recruit"`) whose newly created identities receive zero automatic traits. |
| `roleTraitBlacklist` | list of strings | `[]` | Optional per-role blacklist entries in `"<role>=<trait1>,<trait2>"` format. |
| `typeTraitBlacklist` | list of strings | `[]` | Optional per-entity-type blacklist entries in `"<namespace:entity>=<trait1>,<trait2>"` format. |

```toml
# Example (<world>/serverconfig/mcamobcompat-server.toml):
# Disable dwarfism, infertility, and coeliac disease on newly generated Mob Compat identities
[traits]
    disableAllTraits = false
    traitBlacklist = ["mca:dwarfism", "mca:infertile", "mca:coeliac_disease"]
```

### `[summoned_zombie_villagers]` *(Added in `0.4.3`, `mcamobcompat-server.toml`)*

Handles mod-summoned zombie villagers (`MobSpawnType.MOB_SUMMONED`, such as Born in Chaos Missionary summons) that MCA's `SpawnQueue` skips by default. Explicit deny lists always win over allowlists; malformed non-empty allowlists fail closed:

| Key | Type / Values | Default | Effect |
|---|---|---|---|
| `mode` | `AUTO`, `VISUAL_ONLY`, `OFF` | `AUTO` | `AUTO`: follows MCA's zombie-villager config and converts exact vanilla `minecraft:zombie_villager` summons to MCA undead zombie villagers at tick end, using a deterministic client-side visual bridge for custom subclasses. `VISUAL_ONLY`: never replaces entities; renders eligible summons as MCA undead on clients. `OFF`: delegates fully to upstream MCA/mod handling. |
| `includeTypes` | list of strings | `[]` | Optional entity type allowlist (empty = verified default `minecraft:zombie_villager`). |
| `excludeTypes` | list of strings | `[]` | Entity type IDs always skipped. |
| `includeSummoners` | list of strings | `[]` | Optional explicit summoner entity type allowlist (when non-empty, spawns with unknown summoner provenance are skipped without proximity guessing). |
| `excludeSummoners` | list of strings | `[]` | Explicit summoner entity type IDs whose summoned zombie villagers are skipped. |

### `[fantasy_knights]` *(Added in `0.4.3`, `mcamobcompat-server.toml`)*

Configures the optional **Fantasy Knights & Factions (`villagerpatrols`)** integration (gated by `[modules] fantasyKnightsAndFactions = true` in common config and `[voices] fantasyKnights = true` in client config):

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Bridges eligible Fantasy Knights & Factions NPCs as MCA characters. |
| `useMcaAppearance` | boolean | `false` | Renders bridged NPCs with MCA appearance instead of native models/armor. |
| `showNameTag` | boolean | `false` | Keeps vanilla custom nameplate on the actor itself; leave `false` to use client `[rendering] nativeNameplates = "FOLLOW_MCA"`. |
| `includeTypes` | list of strings | `[]` | Optional allowlist of `villagerpatrols` paths/IDs (excluded helpers remain ineligible). |
| `excludeTypes` | list of strings | `[]` | Explicit denylist of `villagerpatrols` paths/IDs (always beats `includeTypes`). |
| `allowSurrender` | boolean | `false` | Opt-in surrender/redemption for bridged hostile faction NPCs (`evil_knight*`, `bandit`, `orc`, `evil_wizard`, `vampire`, `shadow`, `human_*` raiders). |

### `[millager]` *(Added in `0.4.3`, `mcamobcompat-server.toml`)*

Configures the optional **Millager: Village Defenders (`millager`)** integration (gated by `[modules] millager = true` in common config and `[voices] millager = true` in client config):

| Key | Type | Default | Effect |
|---|---|---|---|
| `mcaCharacters` | boolean | `true` | Bridges all 8 eligible Millager soldier types (`archer`, `breacher`, `lancer`, `doctor`, `mauler`, `rioter`, `swordmaster`, `scouter`) as `SERVICE` MCA characters while keeping constructs (`bee_golem`) and projectiles excluded. |
| `useMcaAppearance` | boolean | `false` | Renders bridged Millager defenders with MCA appearance instead of native models. |
| `showNameTag` | boolean | `false` | Keeps vanilla custom nameplate on the actor itself; leave `false` to use client `[rendering] nativeNameplates = "FOLLOW_MCA"`. |
| `includeTypes` | list of strings | `[]` | Optional allowlist of `millager` soldier paths/IDs (constructs/projectiles remain ineligible). |
| `excludeTypes` | list of strings | `[]` | Explicit denylist of `millager` paths/IDs (always beats `includeTypes`). |

### Additional `0.4.3` Client (`mcamobcompat-client.toml`) & Common (`mcamobcompat-common.toml`) Options

| File / Section | Key | Type / Values | Default | Effect |
|---|---|---|---|---|
| Common `[general]` | `debugCompatibility` | boolean | `false` | Logs bounded compatibility reason codes for module selection, exclusions, trait filtering, summon routing, and surrender owner resolution. |
| Common `[modules]` | `fantasyKnightsAndFactions` | boolean | `true` | Master module toggle for Fantasy Knights & Factions (`villagerpatrols`). |
| Common `[modules]` | `millager` | boolean | `true` | Master module toggle for Millager: Village Defenders (`millager`). |
| Client `[rendering]` | `illusionAppearance` | `FOLLOW_ACTOR`, `NATIVE` | `FOLLOW_ACTOR` | Renders invisible Illusioner mirror decoys with the Illusioner's chosen MCA appearance (`FOLLOW_ACTOR`) or vanilla's decoy model (`NATIVE`). |
| Client `[rendering]` | `nativeNameplates` | `FOLLOW_MCA`, `NATIVE_ONLY`, `OFF` | `FOLLOW_MCA` | Renders canonical MCA nameplates above native-model bridged characters (Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins, Sea Dwellers, original-model recruits, etc.) honoring MCA's `showNameTags` and distance limits without altering despawn. |
| Client `[rendering]` | `portraitFraming` | `AUTO`, `VANILLA` | `AUTO` | Aligns speaker portraits onto the character's head/face across species, scales, and poses. |
| Client `[rendering]` | `portraitSpeciesAdjustments` | list of strings | `[]` | Optional per-entity portrait overrides in `"<namespace:entity>=<scale>,<yOffsetBlocks>"` format (`scale` in `[0.25, 4.0]`, `yOffsetBlocks` in `[-2.0, 2.0]`). |
| Client `[voices]` | `fantasyKnights` | boolean | `true` | Uses MCA voices for MCA-rendered Fantasy Knights & Factions NPCs (bard lute music stays native). |
| Client `[voices]` | `millager` | boolean | `true` | Uses MCA voices for MCA-rendered Millager defenders (horns/combat SFX stay native). |
