# Wandering Traders, Witches & Illagers

With nothing installed except **MCA Reborn**, MCA: Mob Compatibility gives persistent MCA identities to vanilla **Wandering Traders**, **Pillagers**, **Witches**, **Vindicators**, **Evokers**, **Illusioners**, and humanoid Illagers from supported mods. Every category can be toggled independently in server config; switching one off suspends it without deleting anyone.

---

## Wandering Traders (`[wandering_traders]`)

Vanilla **Wandering Traders** (`minecraft:wandering_trader`) and—when **[Let's Do] Vinery** (`vinery`) is installed with `[modules] vinery = true` and `[wandering_traders] includeVinery = true`—**Wandering Winemakers** (`vinery:wandering_winemaker`) become **visiting** MCA characters (`VISITOR` standing) dressed in travelling-merchant or vintner outfits (`wandering_trader/0`–`3` or `wandering_winemaker/0`–`3`, upgrading any prior `wandering_trader/*` outfit on a Winemaker once) while keeping every native trader mechanic intact:

![MCA interaction HUD opened on Wandering Trader Soledad showing Talk, Interact, Trade, Family Tree, and Other](/screenshots/docs/mca-mob-compatibility/wandering-trader-mca-dialogue.webp "Full MCA social UI, stats, and relationship actions extend cleanly to Wandering Traders.")

- **Plain right-click:** Opens MCA's social screen (talk, gifts, hearts, memories, quests). Its **Trade** button (from 0.3.5) opens the trader's real native merchant screen. Refused with a chat explanation while genuinely trading with **another** player (`trading`) or fleeing danger (`danger`).
- **Other** button on MCA's screen *(or `/mcamobcompat character trade`)*: Cleanly exits MCA's social session (and hands off safely from your own open screen without false "busy trading" locks) to open the trader's or Winemaker's real merchant screen with its live offers and remaining uses directly, while still blocking interference with another player's active trade.
- **Llamas, caravan mules, potions & visibility:** Keeps its trader llamas (`minecraft:trader_llama`), Vinery caravan mules (`vinery:mule`, which never acquire an MCA character identity), or modded overhaul replacements (such as Genetic Animals `eanimod:enhanced_llama` and DragN's Livestock Overhaul `dragnlivestock:o_llama` via end-of-tick post-join leash transfer), panic behavior, despawn timer, and invisibility potions. When a trader or Winemaker drinks an invisibility potion, its MCA appearance yields to vanilla/Vinery so invisibility actually hides it; setting `[wandering_traders] appearance = "NATIVE"` always keeps the native model (including Vinery's winemaker clothing and hat). Note that Wandering Traders spawned directly inside an MCA Village Inn (`innSpawnsWanderingTraders`) or via spawn egg / `/summon` spawn with no llamas by MCA/vanilla design.
- **Pre-existing worlds & toggling off:** Winemakers already present in an existing world gain MCA character bridging automatically on load while keeping their live offers and remaining visit timer. Turning off `[modules] vinery` or `[wandering_traders] includeVinery` leaves Vinery's native wine trading working normally without affecting vanilla Wandering Traders.
- **Visitor limits:** A visiting trader or Winemaker never claims a home, bed, workplace, or village, and is never for hire. Attempting resident-only MCA actions (Follow, Stay, Move, chores, setting home/workplace, riding, marriage rings, adoption, procreation) is refused with a clickable chat prompt offering to settle them.

### Settling down (`allowSettlement = true`)

If you want a Wandering Trader or Wandering Winemaker to stay permanently in your village:

1. Build positive friendship with them (`hearts > 0`) by talking or giving ordinary gifts.
2. Either select MCA's **"Ask to stay"** option in their main dialogue menu, click the chat offer shown on resident-only refusals, or look at them within 8 blocks and run:
   ```
   /mcamobcompat character settle
   ```
   *(Operators can settle a trader without hearts or village-room checks using `/mcamobcompat characters settle-visitor <target>`.)*
3. **Requirements:** Settlement enabled on the server (`[wandering_traders] allowSettlement = true`), adult identity loaded, trader not currently trading or fleeing, trader inventory fits inside the villager's own inventory, positive hearts with you, and room in the village you were last in.
4. **Result:** The exact same MCA person steps out as an ordinary village **resident** (`RESIDENT`) carrying the trader's armor and belongings. The travelling shop closes permanently and any accompanying companions leashed to the trader (vanilla llamas, Vinery caravan mules, or modded animal replacements) are unleashed cleanly without dropping Lead items to wander on their timer.

### Departures

When a wandering trader's timer runs out naturally (`DEPARTURE`), its person leaves with it:
- **Known visitors** (anyone with non-zero hearts, family links, possessions, queued hearts, or memories) have their full MCA villager data archived in the world save (`DEPARTED`).
- **Strangers** nobody met leave no trace behind.

---

## Pillagers, Witches & Illagers (`[pillagers]`, `[witches]`, `[illagers]`)

Every vanilla Pillager, Witch (including **Special Mobs** themed Witch variants when `includeSpecialMobs = true`), Vindicator, Evoker, Illusioner, and supported modded humanoid Illager receives a persistent, **hostile** (`HOSTILE`) MCA person:

### Hostile character behavior

- **Vanilla AI untouched:** Raids, patrols, outpost spawns, captain banners, spells, potion drinking, loot tables, XP drops, and natural or Peaceful despawning all work exactly as in vanilla or the adding mod.
- **Hostility comes first:** An MCA face is not a truce. Clicking a Pillager, Witch, or Illager does nothing new while it can fight. Its MCA person talks **only** when the actor provably cannot fight (an operator set `NoAI`, it has no target, is not aggressive, and is not in an active raid)—and even then, it accepts only talk and ordinary gifts, refusing rings, orders, homes, jobs, and vows.
- **Outlaw deaths & stray hits:** Killing a Pillager, Witch, or Illager kills its MCA person once as an outlaw—villagers never grieve and players never lose hearts or trigger villager assault penalties. An optional hook (`mca.proxy_hurt`) also blocks sweep attacks, splash potions, and explosions from hitting the hidden person before MCA reacts, preventing false "Ouch!" messages or guard bounties.
- **Isolated from targeting:** Hostile persons are invulnerable on their own and isolated so mobs and MCA guards never target the hidden person (instead engaging the real Pillager/Witch/Illager on its own merits).
- **MCA: Conversations silence & surrender parley:** Active hostile persons carry the `mcamobcompat_hostile` scoreboard tag, which MCA: Conversations (`1.8.5+`) checks so fighting or retaliating raiders never greet players or initiate friendly chat. In `0.4.1+`, calmly surrendered characters with `[surrender] allowDialogue = true` may parley via MCA dialogue without clearing `mcamobcompat_hostile` until redemption commits.

### Surrender & Redemption (`0.4.0` / `0.4.1`)

Every bridged character whose enabled adapter declares an **inherent hostile role** (`hostileRole() == true`—vanilla Pillagers, Witches, Vindicators, Evokers, Illusioners, Special Mobs Witches, **Hunter's Return** Hunter Illagers `0.4.1+`, **Magic Realms** Bandits on NeoForge 1.21.1 `0.4.1+`, Iron's Spells hostiles, Iron's Artifice outlaws, Goety outlaws, `#mcamobcompat:illager`, auto-detected modded Illagers, captains included) can surrender and be redeemed into village life—even with **MCA Reborn** alone. Mobs in `#mcamobcompat:surrender_excluded` or `#mcamobcompat:excluded_illagers`, player-owned mobs, `NoAI` actors, Valarian Conquest faction fighters, and provoked visitors/residents/guards/recruits stay ineligible.

- **Four surrender triggers (`[surrender]` server config, evaluated once per qualifying hit):**
  1. **Unarmed spawn (`unarmedSpawnChance = 0.10`):** Normally armed hostiles roll once immediately after native equipment initialization and may spawn calmly surrendered without creating a free weapon drop (never rerolled on load, teleport, or restart; **disabled** for `#mcamobcompat:surrender_elites`).
  2. **Disarming melee hit (`disarmChance = 0.10`, `disarmMinDamage = 4.0`):** A direct primary player melee hit dealing at least `4.0` HP (`2` hearts) of post-mitigation health damage rolls once to disarm and surrender a surviving hostile (applies to ordinary armed and unarmed enemies, but is **disabled** for `#mcamobcompat:surrender_elites` minibosses so elites never disarm or yield early).
  3. **Low health (`lowHealthFraction = 0.25`; elites `eliteLowHealthFraction = 0.10`):** Any damaging direct primary player melee hit that leaves an ordinary hostile alive at or below `25%` of max health—or an eligible `#mcamobcompat:surrender_elites` miniboss (such as Illager Invasion's Invoker/Inquisitor or Iron's Spells' Archevoker) at or below `10%` effective max health (`min(lowHealthFraction, eliteLowHealthFraction)`)—guarantees surrender, even bare-handed or on a failed random roll (lethal hits still kill normally).
  4. **Confirmed loss of last usable weapon:** Ordinary weapon-dependent fighters (such as a Pillager whose crossbow breaks) surrender once after confirming no usable weapon remains in hands, secondary slots, active item-use states, internal inventories, or returning boomerangs (`hunters_return:hunter`). Innate casters, potion drinking, reloading, cosmetic props, and `#mcamobcompat:surrender_elites` never yield from missing equipment.
  - *Exclusions:* Zero/blocked damage, projectiles, indirect damage, incidental sweeps, pets, and environmental damage never trigger player-melee surrender. Disarming preserves real item data across both hands, honors drop chances, leaves armor and banners intact, prevents instant pickup, and never regenerates or repeats drops.
- **Surrender state & truce:**
  - Stops combat, navigation, active spells (vanilla, Iron's Spells, Goety), witch potion drinking, and calm-owner summons/projectiles; clears targets and Brain aggression memories; removes the actor cleanly from raids, wave counts, and boss bars (ending the raid when the last raider yields without fake deaths, duplicate banners, Bad Omen, loot, or XP) and clears patrol captaincy without rejoining.
  - Nearby golems, MCA defenders/guards, Guard Villagers guards, and Recruits drop the actor as a target and ignore it while calm (players can still attack).
  - MCA villager renders show a synchronized **hands-up** pose (overriding combat/casting animations while keeping GUI portraits neutral); native renders show an overhead **white surrender flag** emblem (`surrender_flag.png`). Nearby players receive a localized action-bar hint naming `[surrender] redemptionItem` unless disabled per-client via `[surrender] showSurrenderText = false` (which hides only unsolicited automatic surrender notices without clearing unrelated HUD text or intentional click feedback). On `0.4.1+`, nonlethal fall-damage hurt vocals on MCA-rendered Illagers and companions also route with exact actor identity (`minecraft.entity_sound`) to MCA's gendered voice rather than falling back to vanilla sounds.
- **Breaking the truce (`retaliationTicks = 600`):** Any subsequent damaging hit from a living aggressor breaks calm surrender for `600` ticks (`30` seconds; refreshed on further hits), lowers hands, refuses redemption, and lets the actor fight that aggressor back—even unarmed without spawning free gear. When the timer expires, it returns cleanly to calm surrender without rejoining its raid or re-dropping weapons.
- **Redemption (`redemptionItem = "minecraft:emerald"`):**
  - Right-click a calmly surrendered hostile with the configured item in either hand (consuming `1` item strictly upon commitment in Survival; free in Creative), or *(0.4.1+)* interact empty-handed with `[surrender] allowDialogue = true` to parley and redeem through **MCA: Conversations** dialogue (running the same server-authoritative `CharacterRedemption` transaction). Orders, marriage, and ordinary villager chatter remain blocked until redemption commits.
  - With **MCA: Conversations `2.0.1+`** *(or built-in `0.4.1` localized fallbacks)*, calm surrender greets strangers warily (`dialogue.mcamobcompat.surrender.stranger/*`) or acknowledges prior history cautiously (`surrender.known/*`), while post-redemption dialogue separates your redeemer bond (`redeemed.redeemer/*`) from strangers (`redeemed.stranger/*`) and lets real per-player hearts grow naturally without instant intimacy, invented history, or blank-screen heart inflation.
  - Through the journaled transition in `CharacterRedemption`, the **existing hidden MCA villager** is released with its **canonical UUID**, name, genetics, appearance, traits, personality, outfit (`McaBinding.keepingClothes`), hearts, memories, and family tree intact; real remaining possessions transfer once with safe overflow; `mcamobcompat_hostile` and proxy isolation are cleared; the native body is retired cleanly without death/loot/XP; and `MobCompatibilityAPI` reports `RESIDENT` standing immediately.

---

## Supported modded Illagers (`[illagers]`)

Each group below is enabled by default and can be toggled individually under `[illagers]` in `mcamobcompat-server.toml`:

| Config Option | Mod ID | Curated / Covered Entities | Exclusions |
|---|---|---|---|
| `vindicators`, `evokers`, `illusioners` | `minecraft` | `vindicator`, `evoker`, `illusioner` | Ravagers, Vexes |
| `illagerInvasion` | `illagerinvasion` | `provoker`, `basher`, `marauder`, `alchemist`, `firecaller`, `archivist`, `inquisitor`, `necromancer`, `sorcerer`, `invoker` (+ humanoid `AbstractIllager`s) | `surrendered` |
| `savageAndRavage` | `savage_and_ravage` | `griefer`, `executioner`, `iceologer`, `trickster` (+ humanoid `AbstractIllager`s) | `skeleton_villager`, `creepie` |
| `itTakesAPillage` | `takesapillage` | `archer`, `skirmisher`, `legioner` (+ humanoid `AbstractIllager`s) | `clay_golem` |
| `friendsAndFoes` | `friendsandfoes` | `iceologer`, `illusioner` (+ humanoid `AbstractIllager`s) | — |
| `enchantWithMob` | `enchantwithmob` | `enchanter` (+ humanoid `AbstractIllager`s) | — |
| `illageAndSpillage` | `illageandspillage` | `igniter`, `engineer`, `preserver`, `twittollager`, `freakager`, `magispeller`, `spiritcaller` | `crocofang`, `ragno`, `absorber`, `chagrin_sentry`, `factory`, `hinder` |
| `ironsSpellbooks` | `irons_spellbooks` | `archevoker`, `cultist`, `magehunter_vindicator` (+ `[irons_spellbooks] wizardMerchants`: `priest`, `apothecarist`, `pyromancer`, `cryomancer`) | `dead_king`, `necromancer`, `citadel_keeper`, `apothecarist_pet`, summons/constructs/spells |
| `ironsArtifice` | `irons_artifice` | `illificer`, `gunslinger` | Projectiles, soul/chain entities |
| `goety` | `goety` | `crusher`, `piker`, `storm_caster`, `cryologer`, `preacher`, `sorcerer`, `envioker`, `inquillager`, `conquillager` (in `#mcamobcompat:illager`) | Bosses, cultists, beasts, `_servant`/`bound_*`, owned entities, `#mcamobcompat:excluded_illagers` |
| `otherModdedIllagers` | `illagerrevolutionmod`, `dungeons_mobs`, `illager_additions`, `#mcamobcompat:illager` | `blade_knight`, `soul_sage`, `scavenger`, `geomancer`, `iceologer`, `mountaineer`, `royal_guard`, `windcaller`, `mage`, `spearman`, plus any tagged `#mcamobcompat:illager` | `wild_ravager`, `redstone_golem`, and anything in `#mcamobcompat:excluded_illagers` |
| `autoDetectModdedIllagers` | *(any other mod)* | Any `AbstractIllager` subclass with humanoid bounding box (`width <= 1.2`, `1.5 <= height <= 2.6`) when `otherModdedIllagers` is enabled | Anything in `#mcamobcompat:excluded_illagers` or player-owned mobs |

### Iron's Spells 'n Spellbooks, Iron's Arms 'n Artifice & Goety (`0.3.6`)

- **Iron's Spells 'n Spellbooks (`[illagers] ironsSpellbooks` & `[irons_spellbooks]`):** Hostile humanoids (`archevoker`, `cultist`, `magehunter_vindicator`) become hostile outlaw MCA characters; neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`) receive friendly visiting MCA identities via `IronsWizardAdapter` with MCA's **Trade** / **Other** button shop access and automatic suspension when provoked. A client-only `EntityRenderDispatcher` hook (`EntityRenderHook` / `minecraft.entity_render`) swaps GeckoLib-rendered casters onto their MCA villager view and mirrors spellcasting arms.
- **Iron's Arms 'n Artifice (`[illagers] ironsArtifice`):** `illificer` and `gunslinger` become hostile outlaw MCA characters across direct, raid, patrol, and In Control! `deny_with_actions` replacement spawns, while preserving firearm aiming poses, `ReloadState`, and firing behavior.
- **Goety - The Dark Arts (`[illagers] goety`):** Curated humanoid Illagers (`crusher`, `piker`, `storm_caster`, `cryologer`, `preacher`, `sorcerer`, `envioker`, `inquillager`, `conquillager`) keep Goety's complete combat AI, empty server mainhand requirements, smash timing, damage, knockback, and ally filtering while client rendering projects view-only cosmetic weapons (`goety:great_hammer`, `goety:stormlander`, trident, `goety:storm_staff`, `goety:frost_staff`, book, `goety:ominous_staff`), Storm Crusher `1.3333334x` scaling, and attack/spell animations onto the MCA model. Proxy protection prevents lightning strikes from converting hidden MCA proxies into witches and cancels follow-up `goety:direct_shock` chain hits after refused melee hits, while Goety voices map to `[voices] illagers`.
- **In Control! spawn-replacement hardening:** Canceled/replaced `EntityJoinLevelEvent` spawns are evicted immediately (`receiveCanceled = true`), preventing orphaned invisible MCA villagers or blank dialogue windows when another mod replaces a spawning Illager.

---

## Illager archetype outfits (`archetypeOutfits = true`)

Instead of dressing every Illager in the same Pillager coat, `[illagers] archetypeOutfits` dresses each Illager's MCA person according to its combat archetype (4 visual variants per kind):

| Archetype Kind | Clothing Pool | Visual Style | Examples |
|---|---|---|---|
| `raider` | `pillager` | Crossbow/bow raider coat | Pillager, Provoker, It Takes a Pillage Archer |
| `brute` | `illager_brute` | Sleeveless black jerkin, pauldron, sash | Vindicator, Marauder, Executioner, Skirmisher, Mountaineer, Spearman |
| `heavy` | `illager_heavy` | Kettle helm, plate & mail, tabard | Basher, Inquisitor, Legioner, Blade Knight, Royal Guard |
| `conjurer` | `illager_conjurer` | Long black robe with gold trim | Evoker, Sorcerer, Invoker, Enchanter, Preserver, Magispeller, Geomancer, Windcaller |
| `illusionist` | `illager_illusionist` | Blue hooded cloak | Vanilla & Friends & Foes Illusioner, Trickster, Dungeons Mage |
| `necromancer` | `illager_necromancer` | Near-black robe, bone skull motif, eerie glow | Illager Invasion Necromancer, Spiritcaller, Soul Sage |
| `alchemist` | `illager_alchemist` | Leather apron, bandolier of vials, goggles | Illager Invasion Alchemist, Freakager |
| `pyromancer` | `illager_pyromancer` | Crimson flame-trimmed robe | Firecaller, Igniter |
| `cryomancer` | `illager_cryomancer` | Pale fur-collared ice robe | Iceologer (Savage & Ravage, Friends & Foes, Dungeons Mobs) |
| `scholar` | `illager_scholar` | Long scholar coat, parchment collar, cap | Archivist |
| `engineer` | `illager_engineer` | Work clothes, bandolier of charges, goggles | Griefer, Illage & Spillage Engineer, Twittollager, Scavenger |

For uncurated modded Illagers, the archetype is automatically inferred from:
1. Datapack tag override (`#mcamobcompat:illager_outfits/<kind>`)
2. Curated mod table above
3. Registry path keywords (e.g., `frost_*`, `necro_*`, `knight_*`)
4. Spellcaster status, potion/weapon held, chest armor, or shield

Any Illager person previously generated in an older Pillager coat is automatically updated once on load while keeping any manual MCA Villager Editor outfit choices untouched.

---

## Friendly Species & RPG Village NPCs (`0.3.5`–`0.3.8`)

With default settings, **Sea Dwellers**, **Ribbits**, **Guard Ribbits**, **Kobolds!**, **Dwarf's Tyranny**, and **Goblin's Tyranny** keep their original models, animations, textures, and sounds (`use*McaAppearance = false`) while eligible friendly/neutral NPCs participate in MCA interactions and persistent relationships (`mcaCharacters = true`). Enabling themed appearance switches clients to custom 64×64 themed skins, 3D species geometry, deterministic role outfits, and silhouette scaling.

### Ribbits (`[ribbits]`) & Guard Ribbits (`[guard_ribbits]`)
- **Ribbits (`ribbits:ribbit`):** Covers all 5 professions (`nitwit`, `gardener`, `sorcerer`, `fisherman`, `merchant`) as `RESIDENT` MCA characters. Plain right-click opens MCA's social screen; MCA's **Trade** or **Other** button, or `/mcamobcompat character trade` opens native trading for Merchants and Fishermen. Holding an **Amethyst Shard** and crouch + right-clicking still executes Ribbits' native home-binding directly.
- **Guard Ribbits (`guardribbits:guard_ribbit`):** Always claimed by `GuardRibbitsAdapter` ahead of `RibbitsAdapter` when both mods are installed (`guard_ribbits` exclusive ownership). Participates as a `SERVICE` village defender (`range=24`, `maxAlerted=4`, ignoring Polar Bears, Ravagers, and `ribbits:*`/`guardribbits:*`) while keeping native shield blocking, spear attacks, and combat targeting under both native and themed MCA appearances (the latter adds a marsh frog skin, 3D frog eyes, bronze helmet & pauldrons, armor clothes, and cosmetic iron sword & shield when hands are empty). Refuses MCA interaction while angry/targeting the player.

### Kobolds! (`[kobolds]`)
- **Coverage:** Eligible adult living Kobolds (`kobold`, `kobold_warrior`, `kobold_enchanter`, `kobold_engineer`, `kobold_pirate`, `kobold_captain`, and `VISITOR` `kobold_rascal` on Forge `2.12.0`; unified adult `kobolds:kobold` resolving `enchanter > engineer > warrior > base` via dynamic traits on NeoForge `4.0.3`). **Excludes** `kobold_child`, NeoForge baby `kobold`s, `kobold_zombie`, and `kobold_skeleton`.
- **Controls & native preservation:** Plain right-click opens MCA's social menu; MCA's **Trade** or **Other** button, or `/mcamobcompat character trade` executes native bartering while holding the native currency (`minecraft:emerald`, or `#kobolds:captain_tier_one`/`two`/`three` gems for Captains). Unfound `kobold_rascal` clicks pass straight through so native hide-and-seek reward bundles still drop, Amethyst Shard breeding/healing keeps native item consumption untouched, and `1.20.1` Kobold → Warrior axe+shield conversions preserve the same MCA character identity (`KoboldsEventHandler`).

### Dwarf's Tyranny (`[dwarfs_tyranny]`)
- **Coverage:** Strictly the 6 living colony Dwarves (`dwarf_villager`, `dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`, `dwarf_guard`, `dwarf_king`). **Excludes** all 6 undead `skeleton_dwarf_*` types, `golem_mole`, `training_mannequin`, and projectiles.
- **Controls & role rules:** Plain right-click opens MCA's social screen (when Dwarf Reputation permits). Native shops (`dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`) and the `dwarf_king` quest menu (relabeled **Quests** in MCA's GUI) open via the primary action button, the **Other** button, or `/mcamobcompat character trade`. Holding a requested gem while right-clicking `dwarf_villager` passes directly through for daily **Gem Requests** without double consumption. **Role-aware checks:** `dwarf_guard` acts as a `SERVICE` village defender (`range=28`, `maxAlerted=4`), `dwarf_king` refuses Follow/Stay/Move orders (`king_orders`), reputation `<= -5.0` (Guard/King hostile) or `<= -2.0` (distrusted) blocks MCA chat, and Dwarf ↔ Goblin faction damage never triggers MCA village assault penalties.

### Goblin's Tyranny (`[goblins_tyranny]`)
- **Coverage:** Strictly the 6 peaceful/neutral tavern and trader Goblins: `bartender_goblin`, `merchant`, `wanderer_goblin` (`VISITOR`), `blacksmith_goblin`, `bard`, and `drunk_gobs`. **Excludes** all hostile camp fighters (`gobs`, `knight_goblin`, `leader_goblin`, `champion_goblin`, `shaman_goblin`, `engineer_goblin`, `engineeress_goblin`, `goblin_hunter`, `goblin_huntsman`), skittish `cave_goblin`, pets/drones/decoys (`glitteron`, `chubby_glitteron`, `droblin`, `grobot`, `decoy_entity`), and projectiles.
- **Controls & role rules:** Plain right-click opens MCA's social menu; native menus open via **Trade**, **Other**, or `/mcamobcompat character trade` (holding `goblins_tyranny:coin` when bartering with `wanderer_goblin`, or brown mushroom feeding on `merchant`). Stationary booth merchants (`Attributes.MOVEMENT_SPEED <= 0.01`) refuse non-Stay MCA movement orders (`stationary_merchant`), `blacksmith_goblin` retains its native Goblin Disguise requirement when opening its forge menu, and Goblin ↔ Dwarf faction damage never triggers MCA village assault penalties.

---

## `0.4.1` World, Guest & Mercenary Integrations

- **Magic Realms (`magic_realms`, NeoForge `1.21.1` only; `[magic_realms]`):** Bridges `magic_realms:tavernkeep` and all `9` contract mercenaries (`mercenary`, `alshanex_mercenary`, `aliana_mercenary`, `catas_mercenary`, `amadeus_mercenary`, `eden_mercenary`, `lilac_mercenary`, `jara_mercenary`, `gojo_mojo_mercenary`, including conditional variants) as `SERVICE` characters while preserving contracts, contractor-only Follow/Patrol orders, `hell_pass`/`skin_customizer`/`mercenary_horn`/Catas Pumpkin Pie/Jara Carrot item actions, spellcasting, and hire persistence across reloads. Hostile `magic_realms:bandit` actors (`[magic_realms] bandits = true`) can surrender and redeem; undead `tim`, creatures (`chuchu`, `summoned_chuchu`, `fizzle`, `endermage`, `chimera`), and helper entities stay excluded. Dormant on Forge `1.20.1`.
- **Hunter's Return (`hunters_return`, `[hunters_return]`):** Integrates `hunters_return:hunter` as a surrenderable/redeemable `HOSTILE` Illager while keeping native hunting AI, bow/boomerang combat, food healing, secondary weapons, internal inventory, and in-flight boomerang returns intact across surrender and redemption.
- **Valarian Conquest (`valarian_conquest`, `[valarian_conquest]`):** Bridges Citizens (`male_citizen`, `female_citizen` with claiming/rescue), Soldiers (`soldier`), and Archers (`archer`) using Scoreboard Team faction allegiance, citizen-to-fighter promotion continuity (`ValarianPromotionHandler`), owner-only gear/command enforcement, command/patrol/npc/mount wand pass-through, and Lord coronet faction checks—refusing hostile enemy-faction talk (`"valarian.enemy_faction"`) without treating opposing soldiers as redeemable outlaws. Excludes `troll`, siege weapons, vehicles/gates, and projectiles.
- **Visiting Villagers (`visitingvillagers` by `redstone3game`, `[visiting_villagers]`):** Treats `visitor`, `baby_visitor`, and `wandering_visitor` as temporary `VISITOR` guests (defaulting to `[visiting_villagers] appearance = "NATIVE"` with `mcaCharacters = true`), keeping live offers, schedules, age restrictions, and sunset/day departure tracking while explicitly blocking permanent settlement (`"cannot_settle"`).
- **Bountiful Villager (`bountiful_npc`, `[bountiful_villager]`):** Connects `bountiful_npc:receptionist` directly on real MCA villagers (`VillagerEntityMCA`), preserving board links across MCA conversion, keeping plain click for Bounty Board access, atomic single bounty/decree turn-in, and P1nero Dialog Lib / built-in dialogue while **crouch + right-click** opens MCA's social screen. Changing away from `bountiful_npc:receptionist` cleanly removes receptionist actions.
