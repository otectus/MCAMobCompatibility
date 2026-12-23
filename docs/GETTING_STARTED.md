# Getting started

**MCA: Mob Compatibility** (`mcamobcompat`) connects **Minecraft Comes Alive: Reborn (MCA)** with modded animals, mounts, livestock, guards, soldiers, workers, and vanilla or modded NPCs—without taking over the systems of the mods that added them.

On the surface, it solves two big problems in modded MCA worlds:

1. **Protecting your MCA villagers and animals:** It stops Guard Villagers and Villager Recruits from discarding MCA villagers (along with their families, genetics, and inventories), stops MCA hunters from killing owned/named/leashed pets and mounts, refuses to strand villagers on player-only mounts, and helps villagers react to swelling creepers.
2. **Giving native NPCs a real MCA life:** Guard Villagers guards, Villager Recruits soldiers and nobles, Villager Workers (Forge 1.20.1), Realm RPG: Sea Dwellers Mermorphs, [Let's Do] Vinery Wandering Winemakers, Iron's Spells 'n Spellbooks wizards, Goety outlaws, Swamp Ribbits, Guard Ribbits, adult Kobolds, living colony Dwarves, peaceful tavern/trader Goblins, Wandering Traders, Witches, and vanilla or modded Illagers receive a persistent, hidden MCA person behind their native body. They keep their native combat AI, jobs, hitboxes, stats, and screens while gaining MCA social behavior, hearts, quests, and reputation integration (with original models and sounds preserved by default for Sea Dwellers and `0.3.8` species, plus opt-in themed MCA appearances).

---

## What this mod does not do

- Does **not** add new blocks, items, crafting recipes, custom mobs, or custom keybinds.
- Does **not** replace breeding, genetics, pregnancy, gender, needs, or training in animal mods such as SWEM, Genetic Animals, or DragN's Livestock Overhaul.
- Does **not** edit other mods' configuration files or gamerules.
- Does **not** replace native guard, recruit, worker, or illager combat AI, movement stats, or hitboxes.
- Does **not** make villagers steer mounts that only a player can steer.

---

## Requirements & supported platforms

Install **MCA: Mob Compatibility** on **both the server and every connecting client** at the matching version. Clients synchronize paired identities and server routing policy over the `mcamobcompat:proxy_pair` channel (protocol `4`); mismatched or missing clients are rejected at login.

| Requirement / Mod | Minecraft 1.20.1 (Forge) | Minecraft 1.21.1 (NeoForge) | Side | Required? |
|---|---|---|---|---|
| **Mod Loader** | Forge `47.4.29+` (`[47,)`, Java 17) | NeoForge `21.1.248+` (`[21.1.248,21.2)`, Java 21) | Both | Mandatory |
| **MCA Reborn (`mca`)** | `[7.6,8)` (tested on `7.6.20`–`7.7.2`) | `[7.7,8)` (tested on `7.7.0`–`7.8.0-beta.1`) | Both | Mandatory |
| **Architectury API** | Required by MCA `7.6.x` (not needed on `7.7+`) | Not required | Both | MCA 7.6 only |
| **Guard Villagers (`guardvillagers`)** | Any version (tested `1.6.19`) | Any version (tested `2.4.12`) | Both | Optional |
| **Villager Recruits (`recruits`)** | Any version (tested `1.15.2`) | Any version (tested `1.15.2`) | Both | Optional |
| **Villager Workers (`workers`)** | Any version (tested `2.0.3`, `2.1.0`; needs Recruits) | *Unavailable* (no NeoForge 1.21.1 upstream release) | Both | Optional |
| **SWEM (`swem`)** | Any version (tested `1.6.6`) | Any version (tested `1.6.12`) | Both | Optional |
| **Genetic Animals (`eanimod`)** | Any version (tested `0.11.9`) | Any version (untested at runtime) | Both | Optional |
| **DragN's Livestock Overhaul (`dragnlivestock`)** | Any version | Any version (untested at runtime) | Both | Optional |
| **Icy's Better Horses (`icys_better_horses`)** | Any version (tested `1.1.6`) | Any version (tested `1.1.6` & `2.0.0`) | Both | Optional |
| **Alex's Mobs (`alexsmobs`)** | Any version (tested `1.22.9`) | Raguto Port (`1.22.17`) & Alex's Mobs Continued (`2.2.2`) | Both | Optional |
| **Carry On (`carryon`)** | Any version | Any version | Both | Optional |
| **Townstead (`townstead`)** | `[0.7.5,0.9)` | `[0.7.5,0.9)` | Both | Optional |
| **Better Mob Combat / Reimagined** | Better Mob Combat `1.3.0` + Mob Player Animator `1.3.3`, or Reimagined `1.1.17`–`1.1.19` | Better Mob Combat - Reimagined `1.1.19`–`1.1.22` | Both / Client | Optional |
| **Special Mobs (`specialmobs`)** | Any version | Any version | Both | Optional |
| **Realm RPG: Sea Dwellers (`seadwellers`)** | Tested `2.9.9` | Tested `1.0.2_25.09.2026` Remastered | Both | Optional |
| **Ribbits (`ribbits`)** | Tested `3.0.5` *(YUNG's API + GeckoLib)* | Tested `4.1.6` *(YUNG's API + GeckoLib)* | Both | Optional |
| **Guard Ribbits (`guardribbits`)** | Tested `1.0.7` *(needs Ribbits)* | Tested `2.0.0` *(needs Ribbits)* | Both | Optional |
| **Kobolds! (`kobolds`)** | Tested `2.12.0` | Tested `4.0.3` | Both | Optional |
| **Dwarf's Tyranny (`dwarfs_tyranny`)** | Tested `1.0.9` *(Forge `>=47.4.28`)* | Tested `1.0.9` *(NeoForge `>=21.1.232`)* | Both | Optional |
| **Goblin's Tyranny (`goblins_tyranny`)** | Tested `1.2.5b` *(needs GeckoLib, Forge `>=47.4.28`)* | Tested `1.2.5` *(needs GeckoLib `[4.9.3,5)`, NeoForge `>=21.1.232`)* | Both | Optional |
| **[Let's Do] Vinery (`vinery`)** | Tested `1.4.41` | Tested `1.5.6` | Both | Optional |
| **Iron's Spells 'n Spellbooks (`irons_spellbooks`)** | Any version (via GeckoLib) | Any version (via GeckoLib) | Both | Optional |
| **Iron's Arms 'n Artifice (`irons_artifice`)** | Any version | Any version | Both | Optional |
| **Goety - The Dark Arts (`goety`)** | Tested `2.5.61.1` | Tested `3.2.3` | Both | Optional |
| **Fantasy Knights & Factions (`villagerpatrols`)** | Tested `1.0.3` | Tested `1.0.3b` | Both | Optional |
| **Millager: Village Defenders (`millager`)** | Tested `0.7.7` | Tested `0.7.7` | Both | Optional |
| **Born in Chaos (`born_in_chaos_v1`)** | Tested `1.7.5` *(summoned zombie villagers)* | Tested `1.7.6` *(summoned zombie villagers)* | Both | Optional |
| **Small Ships (`smallships`)** | Verified `2.0.2` *(dedicated-server safety)* | Verified `2.0.2` *(dedicated-server safety)* | Both | Optional |
| **Illager Expansions** | Illager Invasion, Savage & Ravage, It Takes a Pillage, Friends & Foes, Enchant with Mob, Illage & Spillage, Illager Revolution, Dungeons Mobs, Illager Additions | Same (when ported) | Both | Optional |
| **MCA Addon Suite** | MCA: Conversations, Quests, Crime, Reputation | Same | Both | Optional |
| **Golems Kill Creepers (`golemskillcreepers`)** | Any version | Any version | Server | Optional |

> [!NOTE]
> Built-in integrations for **Wandering Traders**, **Pillagers**, **Witches**, and **Vanilla/Modded Illagers** work out of the box with **only MCA Reborn** installed—no other mods required.

---

## Controls & gestures

MCA: Mob Compatibility adds **no custom keybinds**. Everything uses standard Minecraft clicks, MCA items, or `/mcamobcompat character` commands. Since **`0.3.8`**, **crouch-right-click is an ordinary click** (the one-time chat hint has been removed, and native controls move onto MCA's **Other** button). Only **two** sneak+item gestures still pass to upstream mods: **Ribbits** crouch + Amethyst Shard (set home) and **Guard Villagers** crouch + sword/crossbow on an adult MCA villager (enlist). Note that **Pillagers**, **Witches**, **Illagers**, and **Guard Ribbits** have no native controls and show no **Other** button.

| Action | Gesture / Command | Result |
|---|---|---|
| **Talk / MCA Menu** | Plain **right-click** *(or ordinary crouch-click)* on a bridged guard, recruit, worker, Wandering Trader, or eligible species NPC | Opens MCA's interaction screen (chat, gifts, hearts, family, quests, orders). *(Unfound Kobold Rascals & Dwarf Gem Requests pass directly to the upstream mod.)* |
| **Native Controls** | **Other** button on MCA's screen *(or `/mcamobcompat character controls`)* | Opens Guard Villagers' inventory, Recruits' hire/command screen, Workers' management screen, or native shop/quest/barter screens for `0.3.8` species NPCs *(absent on Pillagers, Witches, Illagers, and Guard Ribbits)* |
| **Shop / Trade / Quests** | **Trade** *(or **Quests** on Dwarf King)* or **Other** on MCA's screen, or `/mcamobcompat character trade` | Opens a Wandering Trader's or Vinery Winemaker's offers, a Workers merchant's stall, a Recruits noble's hire screen, Iron's Spells wizard trades, Sea Dwellers Mermorph barters, Merchant/Fisherman Ribbit trades, Kobold/Goblin Wanderer barters (with required currency/Coin held), Dwarf Blacksmith/Innkeeper/Jeweler shops, Dwarf King Quest GUI, or Goblin Bartender/Merchant/Blacksmith menus |
| **Enlist Villager as Guard** | **Crouch + right-click** an adult MCA villager holding a sword or crossbow | Enlists that exact MCA villager into a Guard Villagers guard without losing their identity *(one of only two surviving sneak+item gestures)* |
| **Enlist by Command** | Look at an adult MCA villager and run `/mcamobcompat character enlist <role>` | Enlists them as a guard, recruit, or worker using that mod's normal hiring rules and costs |
| **Return to Civilian Life** | Look at an enlisted NPC and run `/mcamobcompat character release` | Returns that exact MCA person to civilian life with their inventory, job, and prior order |
| **Settle Wandering Trader** | Choose **"Ask to stay"** in MCA dialogue or run `/mcamobcompat character settle` | Turns a friendly Wandering Trader into a permanent village resident |
| **Edit Appearance** | Right-click a bridged NPC while holding MCA's **Villager Editor**, **Comb** (`mca:comb`), or **Needle and Thread** (`mca:needle_and_thread`) | Opens MCA's editor or styling tools on that character's hidden person only (governed by `[characters] editorPermission`; Comb and Needle refuse with zero durability spent on native-rendered models) |
| **Carry an NPC** | Carry On pickup key + right-click (when Carry On is installed) | Picks up the actor while keeping its hidden MCA person synced until placed down; declined Carry On clicks fall back cleanly to MCA's screen |

---

## Your first 10 minutes

![Pillager Jeronima with crossbow, Wandering Trader Soledad, and Witch Magno rendered with MCA models](/screenshots/docs/mca-mob-compatibility/bridged-vanilla-mobs-lineup.webp "Bridges vanilla Pillagers, Witches, Wandering Traders, and guards onto articulated MCA character rigs.")

1. **Install and launch:** Put MCA Reborn and MCA: Mob Compatibility (plus any optional mods you want) into both your client and server `mods/` folders.
2. **Visit a village or settlement:** Any Guard Villagers guards, Villager Recruits, Villager Workers, Swamp Ribbits, Guard Ribbits, adult Kobolds, living colony Dwarves, or peaceful tavern/trader Goblins already in the world immediately join MCA's social systems (preserving their original appearance, sounds, and animations by default for `0.3.8` species and Sea Dwellers, or MCA appearance for villagers/guards/recruits/workers). Plain-click to socialize; use MCA's **Trade**/**Quests** or **Other** button (or `/mcamobcompat character controls`) for their native gear, shops, quests, and commands.
3. **Safely enlist a villager:** Hold a sword or crossbow, crouch, and right-click an unemployed adult MCA villager. Instead of deleting your villager, they enlist as a real Guard Villagers guard with their family, memories, and hearts intact behind the scenes.
4. **Command from either screen:** Press **Follow**, **Stay**, or **Move** in MCA's interaction screen—the guard, recruit, or worker executes it through its own mod, and orders made in the native mod's screen sync back to MCA.
5. **Invite a Wandering Trader to stay:** Plain-click a Wandering Trader to chat and build positive hearts, then click **"Ask to stay"** in their MCA dialogue (or run `/mcamobcompat character settle`) when your village has open beds/room.
6. **Watch a raid or outpost:** Pillagers, Witches, and Illagers keep their hostile behavior while wearing role-distinct raider/caster/witch outfits. Defeating them never triggers villager grief or assault penalties.
7. **Keep your animals safe:** Tamed pets, horses, named animals, and leashed animals are automatically spared by MCA villager hunting chores, while villagers politely refuse to mount player-only steeds like SWEM horses.

---

## Next steps

- [Companions & Recruitment](COMPANIONS_AND_RECRUITMENT.md) — Deep dive into Guard Villagers, Villager Recruits, Villager Workers, enlistment, orders, and editing.
- [Wandering Traders & Illagers](VANILLA_NPCS_AND_ILLAGERS.md) — Settling visitors, Sea Dwellers, Iron's Spells wizards, Goety outlaws, hostile outlaw mechanics, and modded Illager archetypes.
- [Animals, Mounts & Threats](ANIMALS_MOUNTS_AND_THREATS.md) — Livestock tags, pet/mount protections, and creeper awareness.
- [Commands](COMMANDS.md) & [Configuration](CONFIGURATION.md) — Full player and operator command reference and config guide.
