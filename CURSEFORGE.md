[![Join the Mythic Mods Discord](https://i.imgur.com/5ABkhUa.png)](https://discord.gg/Hz3dy6sYfB)

# MCA: Mob Compatibility

**MCA: Mob Compatibility** is an addon for **Minecraft Comes Alive: Reborn (MCA)** that connects modded animals, mounts, livestock, guards, soldiers, workers, traders, witches, and illagers cleanly into an MCA world without taking control away from the mods that added them.

Available for **Minecraft 1.20.1 (Forge)** and **Minecraft 1.21.1 (NeoForge)** — currently at **0.4.2**. Install on both server and client. **MCA Reborn** is required (7.6 and 7.7 on Forge 1.20.1; 7.7 up to 7.8.2 on NeoForge 1.21.1); every other supported mod is completely optional.

> **New in `0.4.2`:** Restores proactive Raid targeting for Villager Recruits and full **TaCZ** gun bullet pass-through on bridged actors, fixes false "busy trading" locks when clicking **Other** on Wandering Traders / Visiting Villagers / Iron's Spells Merchant Wizards, and adds comprehensive **Townstead** physiological needs integration (hunger, thirst, fatigue/bed rest, temperature/shelter, and aquatic Mermorph hydration under `[townstead]` config).

---

## Surrender & Redemption *(0.4.0 / 0.4.1 — Works With MCA Alone)*

Fight a pillager, witch, evoker, or supported modded caster, make them yield, and redeem that exact MCA villager into village life—no optional mods, prior hearts, or empty beds required:

* **Broad Hostile Eligibility (`[surrender]`):** Works automatically for every enabled adapter with an inherent hostile role—vanilla **Pillagers**, **Vindicators**, **Evokers**, **Illusioners**, **Witches** (plus **Special Mobs** Witch variants), **Iron's Spells** hostiles (`archevoker`, `cultist`, `magehunter_vindicator`), **Iron's Artifice** outlaws (`illificer`, `gunslinger`), curated **Goety** outlaws, **Hunter's Return** Hunter Illagers (`0.4.1`), **Magic Realms** Bandits (`1.21.1`, `0.4.1`), `#mcamobcompat:illager`, auto-detected humanoid Illagers, and raid or patrol captains. Provoked friendly visitors, residents, guards, recruits, faction fighters, `#mcamobcompat:surrender_excluded`, `NoAI` actors, and player-owned servants remain ineligible.
* **Four Configurable Ways to Yield (`[surrender]` server config, enabled by default):**
  * **Unarmed Spawn (`unarmedSpawnChance = 0.10` / `10%`):** Freshly spawned normally armed foes roll once right after equipment setup to start calmly surrendered without dropping a free weapon *(disabled for `#mcamobcompat:surrender_elites`)*.
  * **Strong Melee Disarm (`disarmChance = 0.10` / `10%`, `disarmMinDamage = 4.0` HP):** Surviving direct player melee hits dealing at least `4.0` HP (2 hearts) of post-mitigation health damage roll once to knock away held weapons (preserving enchantments and custom data, across both hands and secondary inventories, while leaving armor and banners intact) and force surrender—extending to casters and naturally unarmed foes on the same roll *(disabled for `#mcamobcompat:surrender_elites`)*.
  * **Low Health Yield (`lowHealthFraction = 0.25` / `25%`; Elites `eliteLowHealthFraction = 0.10` / `10%`):** Any surviving direct player melee hit leaving an eligible foe at or below `25%` max HP (or `<= 10%` effective max HP for `#mcamobcompat:surrender_elites` minibosses such as Illager Invasion's Invoker/Inquisitor or Iron's Spells' Archevoker) guarantees surrender—even unarmed or after failed random rolls (lethal hits still kill normally).
  * **Weapon Loss:** Weapon-dependent fighters (such as a Pillager whose crossbow breaks) surrender once no usable weapon remains, ignoring potion drinking, reloading, temporary item swaps, returning boomerangs, cosmetic props, and innate casters *(disabled for `#mcamobcompat:surrender_elites`)*.
  * Excludes blocked or zero damage, projectiles, indirect hits, incidental sweeps, pets, and environmental damage; the triggering hit never provokes immediate retaliation.
* **Visible Truce, Raid Exit & Retaliation:**
  * Stops pursuit, attacks, vanilla/Iron's Spells/Goety spellcasting, Witch potion drinking, and calm-owner summons/projectiles. Cleanly clears raid waves and boss bars (letting the last surrender win a raid without fake deaths, kill credit, duplicate ominous banners, or Bad Omen) and removes patrol captaincy without rejoining.
  * Nearby golems, MCA defenders, Guard Villagers guards, and Recruits drop target locks and ignore calmly surrendered actors while players can still attack them.
  * Shows a synchronized **hands-up pose** on MCA villager models (overriding combat/casting animations while keeping portraits neutral) or an overhead **white surrender flag** on natively rendered actors, along with a localized action-bar hint naming the redemption item (players who prefer a clean HUD can turn off `[surrender] showSurrenderText` in client config).
  * Attacking a calmly surrendered foe again breaks the truce for **`retaliationTicks = 600`** (`30` seconds, refreshed by further hits), letting disarmed Pillagers fight back unarmed without creating new items or rejoining raids before calming down again on expiry.
* **Redeem the Exact Same MCA Person (`redemptionItem = "minecraft:emerald"`):**
  * Right-clicking a calmly surrendered foe with the configured item in either hand (free in Creative; no prior hearts or village room needed) commits a safe, journaled transition that releases the **exact same hidden MCA villager**—preserving their canonical UUID, name, gender, genetics, traits, personality, raider/witch/caster coat, memories, family tree, hearts, and real possessions.
  * Clears `mcamobcompat_hostile` isolation and proxy links so MCA dialogue, **MCA: Conversations** (`2.0.1+` separates calm surrender wariness from post-redemption friendship and preserves stranger vs known history per player), village participation, and resident life work normally (and recovers cleanly across crashes or chunk reloads without double-charging). *(In `0.4.1`, `[surrender] allowDialogue = true` also lets empty-handed players parley with calmly surrendered hostiles and redeem them directly through MCA dialogue.)*

---

## Guards, Recruits & Workers as MCA Characters

Bridged NPCs keep their own AI, combat, formations, work jobs, equipment, hitboxes, and native screens while gaining a persistent, hidden MCA person behind them—complete with name, gender, genetics, personality, clothes, hearts, memories, and family relationships.

### Guard Villagers *(Forge 1.20.1 & NeoForge 1.21.1)*

* **Prevents Destructive Conversions:** Guard Villagers normally checks `instanceof Villager` when crouch-right-clicking a villager with a weapon, which destroys an MCA villager along with its family tree, marriage, children, genetics, personality, and inventory. This mod blocks that destructive conversion on both client and server.
* **Safe Enlistment & Return (`NATIVE_GUARD` / `MCA_PROFESSION`):** By default (`NATIVE_GUARD`), crouch-right-clicking an MCA adult with a weapon promotes that exact person into a real Guard Villagers guard while keeping their MCA identity behind them—ready to return to civilian life anytime via `/mcamobcompat character release` with their possessions intact. (Classic in-place `MCA_PROFESSION` mode remains configurable.)
* **MCA Appearance & Controls:** Guards are drawn as their MCA persons by default (configurable to native appearance server-wide or per-client). Right-click opens MCA's interaction screen, whose **Other** button opens Guard Villagers' inventory GUI. MCA's **Follow**, **Stay**, and **Move** orders forward directly to Guard Villagers.
* **Village Defense Without Friendly Fire:** Guards are alerted when hostile mobs attack MCA villagers or workers and never target MCA villagers themselves (player retaliation is optionally configurable).

### Villager Recruits *(Forge 1.20.1 & NeoForge 1.21.1)*

* All recruit classes and nobles receive persistent MCA identities that survive promotions, restarts, and dimension changes, along with MCA appearance, role outfits (`recruit`, `noble`), and role-aware MCA greetings.
* **Controls:** Right-click opens MCA's interaction screen, whose **Other** button opens Recruits' own hire, inventory, and command screens (and Courier/Messenger/Governor action buttons map to `/mcamobcompat character orders`). MCA Follow/Stay/Move commands forward using Recruits' ownership rules.
* **Conversion Protection:** Safely stops MCA villagers from being discarded by Recruits' noble hiring (`ENLIST` keeps the same person, or `BLOCK` refuses unpaid) and blocks automatic profession/noble conversions.
* **Village Defense & Crossfire:** Recruits can optionally carry MCA's guard profession (`lawEnforcement`), defend MCA villagers and workers from threats allowed by Recruits' diplomacy, and avoid accidental friendly fire against allies and neutral civilians.

### Villager Workers *(Forge 1.20.1)*

* Farmers, lumberjacks, miners, builders, merchants, fishermen, animal farmers, couriers, cooks, craftsmen, and storekeepers gain persistent MCA persons, role outfits (`worker`, `cook`), role greetings, and civilian protection from guards and recruits.
* **Merchants, Orders & Controls:** Right-click talks through MCA; MCA's **Other** (or **Craft Orders** / **Routes**) button opens Workers' controls for the owner, Crafting Orders/Courier Routes for permitted teammates/operators, or a merchant's shop for customers (also reachable via `/mcamobcompat character trade` or `orders`).

### MCA Ecosystem, Client Models & Editor Support

* Bridged characters work directly with **MCA: Conversations** *(recommended `2.0.2+`)*, **MCA: Quests**, **MCA: Crime**, **MCA: Reputation**, and **Townstead** *(visual mirroring + `0.4.2` physiological needs simulation)*.
* **Keep Original Guard / Recruit / Worker Models (`0.4.1`, client `[rendering] keepOriginalGuardRecruitWorkerModels = false`):** Individual players can keep original mod models, renderers, textures, animations, and armor for **Guard Villagers**, **Villager Recruits**, and **Villager Workers** (including promoted roles) on their own client while preserving full MCA identities, AI, inventories, permissions, commands, voice-follows-native rules, and family links (without affecting Guard Ribbits or unrelated characters).
* **MCA's Villager Editor, Comb & Needle and Thread** work safely on bridged characters drawn with MCA appearance, with configurable ownership/operator permissions (`OWNER_OR_UNOWNED`, `ANYONE`, or `OPERATORS`) and admin-level protection for age, traits, memories, and family links.

---

## Friendly Species, Traders & Villager-Like NPCs

MCA: Mob Compatibility also connects third-party villager-like species mods into your MCA world while preserving their native models, sounds, animations, and gameplay by default:

* **Realm RPG: Sea Dwellers (`seadwellers`, 0.3.5):** Eligible underwater Mermorph traders/villagers gain persistent `RESIDENT` MCA villager identities automatically—preserving 1-for-1 native barter on MCA's **Trade** or **Other** buttons (`/mcamobcompat character trade`), underwater Follow/Stay commands, Seashell role continuity, and Heart of the Sea MCA villager protection (`random_mermorph`, `ocean_dragon`, wildlife, and hostiles stay untouched). Set `[sea_dwellers] useAquaticMcaAppearance = true` for opt-in aquatic MCA outfits, gills, fins, and glow accents live.
* **Ribbits (`ribbits`, 0.3.8) & Guard Ribbits (`guardribbits`, 0.3.8):** All 5 Swamp Ribbit professions (`nitwit`, `gardener`, `sorcerer`, `fisherman`, `merchant`) and Marsh Guard Ribbits (`guardribbits:guard_ribbit`) gain persistent `RESIDENT` MCA villager identities, relationships, and village participation automatically—including in existing worlds. Plain right-click opens MCA's menu; MCA's **Trade** or **Other** button opens Merchant/Fisherman trading; crouch-clicking with an Amethyst Shard still sets home cleanly. Guard Ribbits keeps its specialized combat/shield/spear AI and village defense, and receives its dedicated adapter ahead of Ribbits when both mods are installed. Set `[ribbits] useRibbitMcaAppearance = true` or `[guard_ribbits] useGuardRibbitMcaAppearance = true` for opt-in frog/guard MCA skins, 3D frog eyes, role hats, bronze guard armor, and cosmetic weapons.
* **Kobolds! (`kobolds`, 0.3.8):** Adult living Kobolds (all 7 roles on Forge `2.12.0` and dynamic adult traits on NeoForge `4.0.3`: Base, Warrior, Enchanter, Engineer, Pirate, Captain, and visiting Rascal) participate in MCA social interactions while preserving Emerald / Captain-gem bartering, Amethyst Shard breeding/healing, unfound Rascal hide-and-seek drops, and `1.20.1` Kobold→Warrior promotions. Undead Zombolds/Skelebolds and juvenile `kobold_child`/baby Kobolds remain untouched. Optional themed appearance (`useKoboldMcaAppearance = true`) adds scaled skin overlays, 3D snouts, horns, swaying tails, glowing amber/diamond eyes, and role outfits.
* **Dwarf's Tyranny (`dwarfs_tyranny`, 0.3.8):** The 6 living colony Dwarves (`dwarf_villager`, `dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`, `dwarf_guard`, `dwarf_king`) join MCA with native Blacksmith/Innkeeper/Jeweler shops (MCA's **Trade** / **Other** buttons), Dwarf King **Quests** button/GUI (refusing follow/move orders in his hall), daily **Gem Requests** pass-through on Dwarf Villagers, Dwarf Reputation hostility/distrust rules, and colony guard defense. Undead `skeleton_dwarf_*`, `golem_mole`, and projectiles remain untouched. Optional themed appearance (`useDwarfMcaAppearance = true`) adds stocky scale, upstream-matched 4-color 3D braided beards, crowns/helms/visors/loupes, and matched outfits.
* **Goblin's Tyranny (`goblins_tyranny`, 0.3.8):** The 6 peaceful/neutral tavern and trader Goblins (`bartender_goblin`, `merchant`, stationed/wandering `wanderer_goblin`, `blacksmith_goblin`, `bard`, `drunk_gobs`) gain MCA social behavior alongside native GUIs, Goblin Coin barter, Merchant brown-mushroom feeding, and the Blacksmith's native Goblin Disguise requirement—while all hostile camp fighters (`gobs`, knights, leaders, champions, shamans, engineers, hunters), skittish `cave_goblin`, pets, drones, and projectiles stay excluded. Optional themed appearance (`useGoblinMcaAppearance = true`) adds 3D goblin ears/noses, hats, glowing wanderer packs, and Drunk Goblin skin matching.
* **Magic Realms (`magic_realms`, NeoForge 1.21.1, 0.4.1):** Bridges the Tavernkeep (`tavernkeep`), all 9 contract mercenary classes (`mercenary`, `alshanex_mercenary`, `aliana_mercenary`, `catas_mercenary`, `amadeus_mercenary`, `eden_mercenary`, `lilac_mercenary`, `jara_mercenary`, `gojo_mojo_mercenary` including conditional variants), and hostile Bandits (`bandit`, `[magic_realms] bandits = true`), keeping contract hiring, contractor ownership/follow/patrol orders, gift/contract/horn items, and spellcasting intact while excluding `tim`, summons/creatures, and helper entities. Dormant on Forge 1.20.1.
* **Valarian Conquest (`valarian_conquest`, 0.4.1):** Bridges Citizens (`male_citizen`, `female_citizen`, preserving rescue/claiming) and Soldiers/Archers (`soldier`, `archer`, preserving Scoreboard Team faction allegiance, citizen-to-fighter promotions, command/patrol/npc/mount wands, and Lord coronet ownership checks without flattening enemy-faction soldiers into redeemable outlaws). Trolls, siege weapons, vehicles/gates, and projectiles remain excluded.
* **Visiting Villagers (`visitingvillagers` by `redstone3game`, 0.4.1):** Bridges temporary `visitor`, `baby_visitor`, and `wandering_visitor` guests (`[visiting_villagers] appearance = "NATIVE"` by default with `mcaCharacters = true`) while preserving live offers, schedules, age protections, natural sunset/day departure tracking, and zero permanent population settlement (explicitly refused even via `/mcamobcompat character settle`).
* **Bountiful Villager (`bountiful_npc`, 0.4.1):** Connects `bountiful_npc:receptionist` directly on real MCA villagers (without creating duplicate proxies), preserves Bounty Board links across MCA worldgen/conversion, keeps plain-click Bounty Board access, atomic single bounty/decree submission, and P1nero Dialog Lib / built-in dialogue intact alongside sneak-click MCA social access, and cleans up receptionist actions if their profession changes.
* **Independent Settings (0.3.8):** Every species integration above defaults to **`mcaCharacters = true`** (MCA social behavior enabled) and **`use*McaAppearance = false`** (original model, textures, and sounds preserved), and supports all four combinations—including **visual-only mode** (`mcaCharacters = false` + `use*McaAppearance = true`).

---

## Vanilla & Modded Illagers, Witches & Wandering Traders

All built-in vanilla character integrations work out of the box with nothing but MCA installed, and every integration is individually toggleable.

### Wandering Traders & Vinery Winemakers

* Treated as **visiting** MCA characters (covers vanilla Wandering Traders and **[Let's Do] Vinery**'s Wandering Winemaker `vinery:wandering_winemaker`): right-click opens MCA's social screen, whose **Trade** and **Other** buttons open the trader's real merchant screen with its actual offers.
* Traders keep their llamas or caravan mules (`vinery:mule`), invisibility potions, panic behavior, and normal departure timer, and never take a home or job while travelling.
* **Settling Down:** Players liked by the trader can ask it to settle permanently into a nearby village with room—either via MCA's **"Ask to stay"** dialogue option or `/mcamobcompat character settle`—turning the exact same person into a regular village resident and cleanly unleashing any caravan llamas or mules.

### Pillagers, Vindicators, Evokers, Illusioners & Witches

* Vanilla **Pillagers**, **Vindicators**, **Evokers**, **Illusioners**, and **Witches** (plus **Special Mobs** themed Witch subclasses) receive persistent, isolated MCA identities dressed in custom raider or witch outfits while keeping all vanilla AI, raids, patrols, spells, potions, loot, and despawning.
* They remain hostile (talking only while they provably cannot fight—AI off, no target, no raid—and never taking rings, orders, or homes). Their hidden persons are never chosen as anyone's target, and they die as outlaws without triggering village grief or villager assault penalties.
* **Surrender & Redemption (`0.4.0` / `0.4.1`, `[surrender]`):** Eligible Pillagers, Witches, Illagers, and modded casters can spawn disarmed, yield after strong direct melee hits (`disarmChance = 10%`), yield reliably at low health (`<= 25%` HP), or surrender upon losing their last usable weapon—dropping real weapons cleanly, leaving raids and patrols, stopping spells and potions, raising hands on MCA models (or displaying a white flag cue natively), and keeping nearby defenders calm. Right-clicking a surrendered hostile with an Emerald (`redemptionItem`)—or parleying empty-handed via **MCA: Conversations** dialogue (`0.4.1`)—redeems that exact same MCA villager into village life, keeping their outfit, memories, hearts, and appearance!

### Complete Modded Illager Support

Dedicated support (all individually configurable under `[illagers]`, enabled by default) for humanoid Illagers from:

* **Iron's Spells 'n Spellbooks (`irons_spellbooks`), Iron's Arms 'n Artifice (`irons_artifice`) & Goety - The Dark Arts (`goety`):** Hostile casters, Illificers, Gunslingers, and 9 curated Goety outlaws keep their native spells, smashes, weapons, poses, and allies while receiving persistent hostile MCA identities, archetype outfits, and MCA voices (`goety` mapped to Illager voices; `irons_spellbooks` neutral merchant wizards gain friendly visiting identities, **Trade** access, and GeckoLib MCA model bridging). Bosses, undead, beasts, constructs, and player-owned Goety servants remain excluded, and In Control! spawn replacements never orphan invisible MCA helpers.
* **Hunter's Return (`hunters_return`, 0.4.1):** Integrates `hunters_return:hunter` as a surrenderable/redeemable hostile MCA character preserving hunting AI, bow/boomerang combat, food healing, secondary weapons, and returning boomerangs without mistaking empty mid-throw hands for disarmament.
* **Illager Invasion** (`illagerinvasion`: Provoker, Basher, Marauder, Alchemist, Firecaller, Archivist, Inquisitor, Necromancer, Sorcerer, Invoker; excludes undead/vex minions like Surrendered)
* **Savage & Ravage** (`savage_and_ravage`: Griefer, Executioner, Iceologer, Trickster)
* **It Takes a Pillage** (`takesapillage`: Archer, Skirmisher, Legioner)
* **Friends & Foes** (`friendsandfoes`: Iceologer, Illusioner)
* **Enchant with Mob** (`enchantwithmob`: Enchanter)
* **Illage and Spillage** / Respillaged (`illageandspillage`: humanoid Illagers; excludes beasts and machines)
* **Illager Revolution**, **Dungeons Mobs**, **Illager Additions**, datapack entries in `#mcamobcompat:illager`, and automatic detection of other modded humanoid Illagers (excluding `#mcamobcompat:excluded_illagers`).

---

## MCA Villager Voices for Paired NPCs

* Bridged NPCs currently displayed as their MCA persons use **MCA's gendered and pitched villager voices** (hurt, fall-hurt vocals routed accurately by actor identity in `0.4.1`, death/scream, yes, no, raid celebrations, sleeping snores, and quiet ambient ticks), respecting MCA's own `useMCAVoices` and `useVanillaVoices` configuration.
* Covers **Guard Villagers**, **Villager Recruits**, **Villager Workers**, **Wandering Traders**, **Pillagers**, **Witches**, **Vanilla/Modded Illagers**, **Hunter's Return**, **Magic Realms** *(1.21.1)*, **Valarian Conquest**, and **Visiting Villagers**, with sound-family matching so nearby mobs never hijack another entity's voice.
* Controlled on the client under `[voices]` with a master `mcaVoices` switch and per-category toggles (`guardVillagers`, `recruits`, `workers`, `wanderingTraders`, `pillagers`, `witches`, `illagers`, `huntersReturn`, `magicRealms`, `valarianConquest`, `visitingVillagers`, plus opt-in species voice toggles), all enabled by default.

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

* **Player Commands:** `/mcamobcompat character info`, `controls`, `trade`, `orders`, `enlist <role>`, `release`, `settle`.
* **Operator & Modpack Diagnostics:** `/mcamobcompat status`, `classify`, `mounts inspect`, `threats inspect`, `guards status/inspect/proxies/rebuild/purge`, `characters status/inspect/adapters/transitions/settle-visitor/repair` (with surrender stage, disarm state, and redemption config diagnostics in `0.4.0`), `mca`, and `dump <modid>` to inspect registered entity IDs and build datapacks cleanly.
* **Configurable & Tag-Driven:** Every integration module (`[modules]`), gameplay section (including `[surrender]` in server config), rendering layer, and voice category (Client config) is individually configurable. Modpack authors can extend behavior without Java code using tags such as `#mcamobcompat:livestock`, `#mcamobcompat:mount`, `#mcamobcompat:pet`, `#mcamobcompat:guard`, `#mcamobcompat:illager`, `#mcamobcompat:excluded_illagers`, `#mcamobcompat:npc_threats`, and `#mcamobcompat:player_only_mounts`.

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
* **Villager & Trader Mods:** Pillagers, Witches, Illagers, Wandering Traders, **[Let's Do] Vinery** (`vinery:wandering_winemaker`), **Visiting Villagers** (`visitingvillagers` by `redstone3game`), **Bountiful Villager** (`bountiful_npc`, optional **P1nero's Dialog Lib** on 1.20.1), **Realm RPG: Sea Dwellers** (`seadwellers`), **Ribbits** (`ribbits`), **Guard Ribbits** (`guardribbits`), **Kobolds!** (`kobolds`), **Dwarf's Tyranny** (`dwarfs_tyranny`), **Goblin's Tyranny** (`goblins_tyranny`)
* **NPC & Combat Mods:** Guard Villagers, Villager Recruits, Villager Workers *(1.20.1)*, Magic Realms *(1.21.1)*, Valarian Conquest, Townstead, Carry On, Better Mob Combat - Reimagined, Better Mob Combat with Mob Player Animator *(1.20.1)*, Alex's Caves Neo view-rotation compatibility *(1.21.1)*
* **Illager & Mob Mods:** Goety - The Dark Arts, Iron's Spells 'n Spellbooks, Iron's Arms 'n Artifice, Hunter's Return, Illager Invasion, Savage & Ravage, It Takes a Pillage, Friends & Foes, Enchant with Mob, Illage and Spillage, Illager Revolution, Dungeons Mobs, Illager Additions, Special Mobs
* **Animal & Mount Mods:** SWEM, Genetic Animals, DragN's Livestock Overhaul, Icy's Better Horses, Alex's Mobs
