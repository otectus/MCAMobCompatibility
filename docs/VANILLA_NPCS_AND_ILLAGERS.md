# Wandering Traders, Witches & Illagers

With nothing installed except **MCA Reborn**, MCA: Mob Compatibility gives persistent MCA identities to vanilla **Wandering Traders**, **Pillagers**, **Witches**, **Vindicators**, **Evokers**, **Illusioners**, and humanoid Illagers from supported mods. Every category can be toggled independently in server config; switching one off suspends it without deleting anyone.

---

## Wandering Traders (`[wandering_traders]`)

Vanilla **Wandering Traders** (`minecraft:wandering_trader`) and—when **[Let's Do] Vinery** (`vinery`) is installed with `[modules] vinery = true` and `[wandering_traders] includeVinery = true`—**Wandering Winemakers** (`vinery:wandering_winemaker`) become **visiting** MCA characters (`VISITOR` standing) dressed in travelling-merchant or vintner outfits (`wandering_trader/0`–`3` or `wandering_winemaker/0`–`3`, upgrading any prior `wandering_trader/*` outfit on a Winemaker once) while keeping every native trader mechanic intact:

- **Plain right-click:** Opens MCA's social screen (talk, gifts, hearts, memories, quests). Its **Trade** button (from 0.3.5) opens the trader's real native merchant screen. Refused with a chat explanation while actively trading (`trading`) or fleeing danger (`danger`).
- **Crouch + right-click** *(or `/mcamobcompat character trade`)*: Opens the trader's or Winemaker's real merchant screen with its live offers and remaining uses directly.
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
- **MCA: Conversations silence:** Hostile persons carry the `mcamobcompat_hostile` scoreboard tag, which MCA: Conversations (`1.8.5+`) checks so raiders never greet players or initiate friendly chat.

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

- **Iron's Spells 'n Spellbooks (`[illagers] ironsSpellbooks` & `[irons_spellbooks]`):** Hostile humanoids (`archevoker`, `cultist`, `magehunter_vindicator`) become hostile outlaw MCA characters; neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`) receive friendly visiting MCA identities via `IronsWizardAdapter` with MCA's **Trade** button / crouch-click shop access and automatic suspension when provoked. A client-only `EntityRenderDispatcher` hook (`EntityRenderHook` / `minecraft.entity_render`) swaps GeckoLib-rendered casters onto their MCA villager view and mirrors spellcasting arms.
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
- **Ribbits (`ribbits:ribbit`):** Covers all 5 professions (`nitwit`, `gardener`, `sorcerer`, `fisherman`, `merchant`) as `RESIDENT` MCA characters. Plain right-click opens MCA's social screen; MCA's **Trade** button, crouch + right-click, or `/mcamobcompat character trade` opens native trading for Merchants and Fishermen. Holding an **Amethyst Shard** and crouch + right-clicking still executes Ribbits' native home-binding directly.
- **Guard Ribbits (`guardribbits:guard_ribbit`):** Always claimed by `GuardRibbitsAdapter` ahead of `RibbitsAdapter` when both mods are installed (`guard_ribbits` exclusive ownership). Participates as a `SERVICE` village defender (`range=24`, `maxAlerted=4`, ignoring Polar Bears, Ravagers, and `ribbits:*`/`guardribbits:*`) while keeping native shield blocking, spear attacks, and combat targeting under both native and themed MCA appearances (the latter adds a marsh frog skin, 3D frog eyes, bronze helmet & pauldrons, armor clothes, and cosmetic iron sword & shield when hands are empty). Refuses MCA interaction while angry/targeting the player.

### Kobolds! (`[kobolds]`)
- **Coverage:** Eligible adult living Kobolds (`kobold`, `kobold_warrior`, `kobold_enchanter`, `kobold_engineer`, `kobold_pirate`, `kobold_captain`, and `VISITOR` `kobold_rascal` on Forge `2.12.0`; unified adult `kobolds:kobold` resolving `enchanter > engineer > warrior > base` via dynamic traits on NeoForge `4.0.3`). **Excludes** `kobold_child`, NeoForge baby `kobold`s, `kobold_zombie`, and `kobold_skeleton`.
- **Controls & native preservation:** Plain right-click opens MCA's social menu; MCA's **Trade** button, crouch + right-click, or `/mcamobcompat character trade` executes native bartering while holding the native currency (`minecraft:emerald`, or `#kobolds:captain_tier_one`/`two`/`three` gems for Captains). Unfound `kobold_rascal` clicks pass straight through so native hide-and-seek reward bundles still drop, Amethyst Shard breeding/healing keeps native item consumption untouched, and `1.20.1` Kobold → Warrior axe+shield conversions preserve the same MCA character identity (`KoboldsEventHandler`).

### Dwarf's Tyranny (`[dwarfs_tyranny]`)
- **Coverage:** Strictly the 6 living colony Dwarves (`dwarf_villager`, `dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`, `dwarf_guard`, `dwarf_king`). **Excludes** all 6 undead `skeleton_dwarf_*` types, `golem_mole`, `training_mannequin`, and projectiles.
- **Controls & role rules:** Plain right-click opens MCA's social screen (when Dwarf Reputation permits). Native shops (`dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`) and the `dwarf_king` quest menu (relabeled **Quests** in MCA's GUI) open via the primary action button, crouch + right-click, or `/mcamobcompat character trade`. Holding a requested gem while right-clicking `dwarf_villager` passes directly through for daily **Gem Requests** without double consumption. **Role-aware checks:** `dwarf_guard` acts as a `SERVICE` village defender (`range=28`, `maxAlerted=4`), `dwarf_king` refuses Follow/Stay/Move orders (`king_orders`), reputation `<= -5.0` (Guard/King hostile) or `<= -2.0` (distrusted) blocks MCA chat, and Dwarf ↔ Goblin faction damage never triggers MCA village assault penalties.

### Goblin's Tyranny (`[goblins_tyranny]`)
- **Coverage:** Strictly the 6 peaceful/neutral tavern and trader Goblins: `bartender_goblin`, `merchant`, `wanderer_goblin` (`VISITOR`), `blacksmith_goblin`, `bard`, and `drunk_gobs`. **Excludes** all hostile camp fighters (`gobs`, `knight_goblin`, `leader_goblin`, `champion_goblin`, `shaman_goblin`, `engineer_goblin`, `engineeress_goblin`, `goblin_hunter`, `goblin_huntsman`), skittish `cave_goblin`, pets/drones/decoys (`glitteron`, `chubby_glitteron`, `droblin`, `grobot`, `decoy_entity`), and projectiles.
- **Controls & role rules:** Plain right-click opens MCA's social menu; native menus open via **Trade**, crouch + right-click, or `/mcamobcompat character trade` (holding `goblins_tyranny:coin` when bartering with `wanderer_goblin`, or brown mushroom feeding on `merchant`). Stationary booth merchants (`Attributes.MOVEMENT_SPEED <= 0.01`) refuse non-Stay MCA movement orders (`stationary_merchant`), `blacksmith_goblin` retains its native Goblin Disguise requirement when opening its forge menu, and Goblin ↔ Dwarf faction damage never triggers MCA village assault penalties.
