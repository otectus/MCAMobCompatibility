[![Join the Mythic Mods Discord](https://i.imgur.com/5ABkhUa.png)](https://discord.gg/Hz3dy6sYfB)

# MCA: Mob Compatibility

**MCA: Mob Compatibility** is an addon for **Minecraft Comes Alive: Reborn (MCA)** that connects modded animals, mounts, livestock, guards, soldiers, workers, traders, witches, and illagers cleanly into an MCA world without taking control away from the mods that added them.

Available for **Minecraft 1.20.1 (Forge)** and **Minecraft 1.21.1 (NeoForge)** — currently at **0.3.8**. Install on both server and client. **MCA Reborn** is required (7.6 and 7.7 on Forge 1.20.1; 7.7 up to 7.8.0-beta.1 on NeoForge 1.21.1); every other supported mod is completely optional.

---

## Guards, Recruits & Workers as MCA Characters

Bridged NPCs keep their own AI, combat, formations, work jobs, equipment, hitboxes, and native screens while gaining a persistent, hidden MCA person behind them—complete with name, gender, genetics, personality, clothes, hearts, memories, and family relationships.

### Guard Villagers *(Forge 1.20.1 & NeoForge 1.21.1)*

* **Prevents Destructive Conversions:** Guard Villagers normally checks `instanceof Villager` when crouch-right-clicking a villager with a weapon, which destroys an MCA villager along with its family tree, marriage, children, genetics, personality, and inventory. This mod blocks that destructive conversion on both client and server.
* **Safe Enlistment & Return (`NATIVE_GUARD` / `MCA_PROFESSION`):** By default (`NATIVE_GUARD`), crouch-right-clicking an MCA adult with a weapon promotes that exact person into a real Guard Villagers guard while keeping their MCA identity behind them—ready to return to civilian life anytime via `/mcamobcompat character release` with their possessions intact. (Classic in-place `MCA_PROFESSION` mode remains configurable.)
* **MCA Appearance & Controls:** Guards are drawn as their MCA persons by default (configurable to native appearance server-wide or per-client). Plain right-click opens MCA's interaction screen; crouch-right-click opens Guard Villagers' inventory GUI. MCA's **Follow**, **Stay**, and **Move** orders forward directly to Guard Villagers.
* **Village Defense Without Friendly Fire:** Guards are alerted when hostile mobs attack MCA villagers or workers and never target MCA villagers themselves (player retaliation is optionally configurable).

### Villager Recruits *(Forge 1.20.1 & NeoForge 1.21.1)*

* All recruit classes and nobles receive persistent MCA identities that survive promotions, restarts, and dimension changes, along with MCA appearance, role outfits (`recruit`, `noble`), and role-aware MCA greetings.
* **Controls:** Plain right-click opens MCA's interaction screen; crouch-right-click opens Recruits' own hire, inventory, and command screens. MCA Follow/Stay/Move commands forward using Recruits' ownership rules.
* **Conversion Protection:** Safely stops MCA villagers from being discarded by Recruits' noble hiring (`ENLIST` keeps the same person, or `BLOCK` refuses unpaid) and blocks automatic profession/noble conversions.
* **Village Defense & Crossfire:** Recruits can optionally carry MCA's guard profession (`lawEnforcement`), defend MCA villagers and workers from threats allowed by Recruits' diplomacy, and avoid accidental friendly fire against allies and neutral civilians.

### Villager Workers *(Forge 1.20.1)*

* Farmers, lumberjacks, miners, builders, merchants, fishermen, animal farmers, couriers, cooks, craftsmen, and storekeepers gain persistent MCA persons, role outfits (`worker`, `cook`), role greetings, and civilian protection from guards and recruits.
* **Merchants & Controls:** Plain right-click talks through MCA; crouch-right-click opens Workers' controls for the owner or opens a merchant's shop for customers (also reachable via MCA's **Trade** button or `/mcamobcompat character trade`).

### MCA Ecosystem & Editor Support

* Bridged characters work directly with **MCA: Conversations**, **MCA: Quests**, **MCA: Crime**, and **MCA: Reputation**.
* **MCA's Villager Editor** works safely on bridged characters with configurable ownership/operator permissions (`OWNER_OR_UNOWNED`, `ANYONE`, or `OPERATORS`) and admin-level protection for age, traits, memories, and family links.

---

## Friendly Species, Traders & Villager-Like NPCs

MCA: Mob Compatibility also connects third-party villager-like species mods into your MCA world while preserving their native models, sounds, animations, and gameplay by default:

* **Ribbits (`ribbits`, 0.3.8) & Guard Ribbits (`guardribbits`, 0.3.8):** All 5 Swamp Ribbit professions (`nitwit`, `gardener`, `sorcerer`, `fisherman`, `merchant`) and Marsh Guard Ribbits (`guardribbits:guard_ribbit`) gain persistent `RESIDENT` MCA villager identities, relationships, and village participation automatically—including in existing worlds. Plain right-click opens MCA's menu; MCA's **Trade** button or crouch-right-click opens Merchant/Fisherman trading; crouch-clicking with an Amethyst Shard still sets home cleanly. Guard Ribbits keeps its specialized combat/shield/spear AI and village defense, and receives its dedicated adapter ahead of Ribbits when both mods are installed. Set `[ribbits] useRibbitMcaAppearance = true` or `[guard_ribbits] useGuardRibbitMcaAppearance = true` for opt-in frog/guard MCA skins, 3D frog eyes, role hats, bronze guard armor, and cosmetic weapons.
* **Kobolds! (`kobolds`, 0.3.8):** Adult living Kobolds (all 7 roles on Forge `2.12.0` and dynamic adult traits on NeoForge `4.0.3`: Base, Warrior, Enchanter, Engineer, Pirate, Captain, and visiting Rascal) participate in MCA social interactions while preserving Emerald / Captain-gem bartering, Amethyst Shard breeding/healing, unfound Rascal hide-and-seek drops, and `1.20.1` Kobold→Warrior promotions. Undead Zombolds/Skelebolds and juvenile `kobold_child`/baby Kobolds remain untouched. Optional themed appearance (`useKoboldMcaAppearance = true`) adds scaled skin overlays, 3D snouts, horns, swaying tails, glowing amber/diamond eyes, and role outfits.
* **Dwarf's Tyranny (`dwarfs_tyranny`, 0.3.8):** The 6 living colony Dwarves (`dwarf_villager`, `dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`, `dwarf_guard`, `dwarf_king`) join MCA with native Blacksmith/Innkeeper/Jeweler shops (**Trade** / crouch-click), Dwarf King **Quests** button/GUI (refusing follow/move orders in his hall), daily **Gem Requests** pass-through on Dwarf Villagers, Dwarf Reputation hostility/distrust rules, and colony guard defense. Undead `skeleton_dwarf_*`, `golem_mole`, and projectiles remain untouched. Optional themed appearance (`useDwarfMcaAppearance = true`) adds stocky scale, upstream-matched 4-color 3D braided beards, crowns/helms/visors/loupes, and matched outfits.
* **Goblin's Tyranny (`goblins_tyranny`, 0.3.8):** The 6 peaceful/neutral tavern and trader Goblins (`bartender_goblin`, `merchant`, stationed/wandering `wanderer_goblin`, `blacksmith_goblin`, `bard`, `drunk_gobs`) gain MCA social behavior alongside native GUIs, Goblin Coin barter, Merchant brown-mushroom feeding, and the Blacksmith's native Goblin Disguise requirement—while all hostile camp fighters (`gobs`, knights, leaders, champions, shamans, engineers, hunters), skittish `cave_goblin`, pets, drones, and projectiles stay excluded. Optional themed appearance (`useGoblinMcaAppearance = true`) adds 3D goblin ears/noses, hats, glowing wanderer packs, and Drunk Goblin skin matching.
* **Independent Settings (0.3.8):** Every species integration above defaults to **`mcaCharacters = true`** (MCA social behavior enabled) and **`use*McaAppearance = false`** (original model, textures, and sounds preserved), and supports all four combinations—including **visual-only mode** (`mcaCharacters = false` + `use*McaAppearance = true`).

---

## Vanilla & Modded Illagers, Witches & Wandering Traders

All built-in vanilla character integrations work out of the box with nothing but MCA installed, and every integration is individually toggleable.

### Wandering Traders & Vinery Winemakers

* Treated as **visiting** MCA characters (covers vanilla Wandering Traders and **[Let's Do] Vinery**'s Wandering Winemaker `vinery:wandering_winemaker`): plain right-click opens MCA's social screen; crouch-right-click (or MCA's **Trade** button) opens the trader's real merchant screen with its actual offers.
* Traders keep their llamas or caravan mules (`vinery:mule`), invisibility potions, panic behavior, and normal departure timer, and never take a home or job while travelling.
* **Settling Down:** Players liked by the trader can ask it to settle permanently into a nearby village with room—either via MCA's **"Ask to stay"** dialogue option or `/mcamobcompat character settle`—turning the exact same person into a regular village resident and cleanly unleashing any caravan llamas or mules.

### Pillagers, Vindicators, Evokers, Illusioners & Witches

* Vanilla **Pillagers**, **Vindicators**, **Evokers**, **Illusioners**, and **Witches** (plus **Special Mobs** themed Witch subclasses) receive persistent, isolated MCA identities dressed in custom raider or witch outfits while keeping all vanilla AI, raids, patrols, spells, potions, loot, and despawning.
* They remain hostile (talking only while they provably cannot fight—AI off, no target, no raid—and never taking rings, orders, or homes). Their hidden persons are never chosen as anyone's target, and they die as outlaws without triggering village grief or villager assault penalties.

### Complete Modded Illager Support

Dedicated support (all individually configurable under `[illagers]`, enabled by default) for humanoid Illagers from:

* **Iron's Spells 'n Spellbooks (`irons_spellbooks`), Iron's Arms 'n Artifice (`irons_artifice`) & Goety - The Dark Arts (`goety`):** Hostile casters, Illificers, Gunslingers, and 9 curated Goety outlaws keep their native spells, smashes, weapons, poses, and allies while receiving persistent hostile MCA identities, archetype outfits, and MCA voices (`goety` mapped to Illager voices; `irons_spellbooks` neutral merchant wizards gain friendly visiting identities, **Trade** access, and GeckoLib MCA model bridging). Bosses, undead, beasts, constructs, and player-owned Goety servants remain excluded, and In Control! spawn replacements never orphan invisible MCA helpers.
* **Illager Invasion** (`illagerinvasion`: Provoker, Basher, Marauder, Alchemist, Firecaller, Archivist, Inquisitor, Necromancer, Sorcerer, Invoker; excludes undead/vex minions like Surrendered)
* **Savage & Ravage** (`savage_and_ravage`: Griefer, Executioner, Iceologer, Trickster)
* **It Takes a Pillage** (`takesapillage`: Archer, Skirmisher, Legioner)
* **Friends & Foes** (`friendsandfoes`: Iceologer, Illusioner)
* **Enchant with Mob** (`enchantwithmob`: Enchanter)
* **Illage and Spillage** / Respillaged (`illageandspillage`: humanoid Illagers; excludes beasts and machines)
* **Illager Revolution**, **Dungeons Mobs**, **Illager Additions**, datapack entries in `#mcamobcompat:illager`, and automatic detection of other modded humanoid Illagers (excluding `#mcamobcompat:excluded_illagers`).

---

## MCA Villager Voices for Paired NPCs

* Bridged NPCs currently displayed as their MCA persons use **MCA's gendered and pitched villager voices** (hurt, death/scream, yes, no, raid celebrations, sleeping snores, and quiet ambient ticks), respecting MCA's own `useMCAVoices` and `useVanillaVoices` configuration.
* Covers **Guard Villagers**, **Villager Recruits**, **Villager Workers**, **Wandering Traders**, **Pillagers**, **Witches**, and **Vanilla/Modded Illagers**, with sound-family matching so nearby mobs never hijack another entity's voice.
* Controlled on the client under `[voices]` with a master `mcaVoices` switch and per-category toggles (`guardVillagers`, `recruits`, `workers`, `wanderingTraders`, `pillagers`, `witches`, `illagers`), all enabled by default.

---

## Combat Animations: Better Mob Combat

* **Better Mob Combat - Reimagined** *(Forge 1.20.1 & NeoForge 1.21.1)* and **Better Mob Combat** with Mob Player Animator *(Forge 1.20.1)*: characters drawn as their MCA persons play their mob's own weapon animations on the MCA model—one-handed, two-handed and dual-wield stances, multi-hit combos, modded Better Combat weapons and, with Reimagined, bow and crossbow aim and release.
* MCA's clothing, armor, hair and held items follow the animation; mounted riders stay seated, children keep their proportions, sleeping and dying poses win, and MCA dialogue and quest portraits stay neutral. MCA's own villagers get the same model alignment.
* On MCA 7.7.1 and later (Forge), MCA's melee guards use Better Mob Combat's weapon reach and wind-up, as Better Mob Combat itself arranges for older MCA builds.
* Audited builds: Better Mob Combat 1.3.0 with Mob Player Animator 1.3.3, and Reimagined 1.1.17–1.1.19 (Forge) or 1.1.19–1.1.22 (NeoForge). Any other build is noted at startup and the bridge switches itself off cleanly if it does not match.
* Common `[modules] betterMobCombat` and client `[rendering] animationBridge`, both on by default.

---

## Visual & Gameplay Addon Compatibility

* **Townstead Visual Mirroring:** When Townstead is installed, mirrors Townstead Roots appearance layers (skin tints, overlays, attachments, custom eyes, alternate species rigs, build proportions, senior hair, state forms), life-stage scaling, and armor livery onto characters rendered as MCA persons (`[modules] townstead`, client `[rendering] townsteadLayers` / `townsteadScale` / `townsteadLivery`).
* **Carry On Transport:** Picking up a bridged character's actor keeps its MCA person safely attached across placement, dimensions, and restarts, renders carried characters as their MCA persons, and prevents hidden identities from being grabbed or blocking placement (`[modules] carryOn`, `[carry_on] carryCharacters`).
* **Creeper Awareness:** MCA villagers notice and flee swelling creepers, and MCA guards/archers engage non-swelling creepers through MCA's own panic and guard AI (`[threats]`, `#mcamobcompat:npc_threats`).
* **Allied Fire Protection:** Cancels accidental crossfire between allied soldiers, guards, and neutral civilians (`[combat] protectAlliedFire`, `protectNeutralCivilians`).

---

## Modded Animals, Mounts & Safer Hunting Chores

MCA: Mob Compatibility classifies creatures into semantic datapack roles (`livestock`, `cattle`, `sheep`, `pig`, `poultry`, `horse`, `mount`, `pet`, `guard`, `humanoid_npc`) alongside standard Forge/NeoForge entity tags.

* **Built-in Animal & Mount Integrations:**
  * **SWEM (Star Worm Equestrian Mod):** Recognizes SWEM horses as mounts and reads ownership safely without interfering with SWEM needs, skills, training, tack, or breeding.
  * **Genetic Animals (`eanimod`):** Classifies animals into the appropriate livestock roles while leaving genetics, gender, pregnancy, and breeding untouched.
  * **DragN's Livestock Overhaul (`dragnlivestock`):** Classifies O-Animals as livestock and equines as horses/mounts without modifying DLO's own systems.
  * **Icy's Better Horses (`icys_better_horses`):** Reads horse ownership and hitching/player-mount state on both vanilla horses and 1.21.1 breed entities.
  * **Alex's Mobs (`alexsmobs`):** Classifies ground-rideable mounts and tamed pets cleanly.
* **Safer Hunting Chores:** Prevents MCA hunters from attacking owned animals, pets, mounts, named animals, or leashed animals—and makes them abandon protected hunt targets instead of swinging endlessly. Wild/unprotected livestock remains huntable by default.
* **Player-Only Mount Protection:** Refuses to seat MCA villagers on mounts only players can steer (such as SWEM horses or owned Icy's horses), telling the player why (`npcRidingPolicy`).

---

## Commands, Configuration & Datapacks

* **Player Commands:** `/mcamobcompat character info`, `controls`, `trade`, `enlist <role>`, `release`, `settle`.
* **Operator & Modpack Diagnostics:** `/mcamobcompat status`, `classify`, `mounts inspect`, `threats inspect`, `guards status/inspect/proxies/rebuild/purge`, `characters status/inspect/adapters/transitions/settle-visitor/repair`, `mca`, and `dump <modid>` to inspect registered entity IDs and build datapacks cleanly.
* **Configurable & Tag-Driven:** Every integration module (`[modules]`), gameplay option (Server config), rendering layer, and voice category (Client config) is individually configurable. Modpack authors can extend behavior without Java code using tags such as `#mcamobcompat:livestock`, `#mcamobcompat:mount`, `#mcamobcompat:pet`, `#mcamobcompat:guard`, `#mcamobcompat:illager`, `#mcamobcompat:excluded_illagers`, `#mcamobcompat:npc_threats`, and `#mcamobcompat:player_only_mounts`.

---

## What This Mod Does Not Do

* Does **not** replace any animal mod's breeding, genetics, pregnancy, gender, needs, or training systems.
* Does **not** rewrite other mods' config files or gamerules.
* Does **not** add custom mobs or replace native guard/recruit/worker/illager combat AI, stats, or hitboxes.
* Does **not** allow villagers to hijack or steer player-only modded mounts.

---

## Requirements & Optional Mods

**Required:**
* **Minecraft 1.20.1 (Forge)** or **Minecraft 1.21.1 (NeoForge)**
* **Minecraft Comes Alive: Reborn (MCA)**

**Optional Integrations (all supported out of the box when present):**
* **MCA Suite:** MCA: Conversations, MCA: Quests, MCA: Crime, MCA: Reputation
* **Villager & Trader Mods:** Pillagers, Witches, Illagers, Wandering Traders, **[Let's Do] Vinery** (`vinery:wandering_winemaker`), **Realm RPG: Sea Dwellers** (`seadwellers`), **Ribbits** (`ribbits`), **Guard Ribbits** (`guardribbits`), **Kobolds!** (`kobolds`), **Dwarf's Tyranny** (`dwarfs_tyranny`), **Goblin's Tyranny** (`goblins_tyranny`)
* **NPC & Combat Mods:** Guard Villagers, Villager Recruits, Villager Workers *(1.20.1)*, Townstead, Carry On, Better Mob Combat - Reimagined, Better Mob Combat with Mob Player Animator *(1.20.1)*
* **Illager & Mob Mods:** Goety - The Dark Arts, Iron's Spells 'n Spellbooks, Iron's Arms 'n Artifice, Illager Invasion, Savage & Ravage, It Takes a Pillage, Friends & Foes, Enchant with Mob, Illage and Spillage, Illager Revolution, Dungeons Mobs, Illager Additions, Special Mobs
* **Animal & Mount Mods:** SWEM, Genetic Animals, DragN's Livestock Overhaul, Icy's Better Horses, Alex's Mobs
