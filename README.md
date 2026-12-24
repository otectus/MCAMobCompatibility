# MCA: Mob Compatibility

A Minecraft NeoForge 1.21.1 addon that teaches **MCA Reborn** to recognise the animals, mounts,
livestock and guards that other mods add, gives Guard Villagers' guards, Villager Recruits' recruits and vanilla Pillagers, Witches and
Wandering Traders a persistent MCA person, and stops Guard Villagers destroying your villagers. (On Forge 1.20.1 the same mod does the same for
Villager Recruits' recruits and Villager Workers' workers; neither mod has a NeoForge 1.21.1 build.)

This is the NeoForge 1.21.1 build. The Forge 1.20.1 build is the same mod with the same version
number, features, configuration, commands and datapack tags; the two are kept in step by a check
that runs against both repositories (see [Building](#building)). Worlds do not move between them:
Minecraft, MCA and every animal mod have their own formats on each version.

Part of the MCA addon suite, alongside MCA: Quests, MCA: Crime, MCA: Reputation and
MCA: Conversations.

## What it does

**Guards and recruits are MCA people.** On this platform that means Guard Villagers' guards and, from
0.3.1, Villager Recruits' recruits; on Forge 1.20.1 the same mod also does it for Villager Workers'
workers, which have no NeoForge 1.21.1 build. These are the real guards and recruits from their own mods,
with a persistent MCA person behind each of them. The native NPC is the body: it
moves, fights, works and answers its own mod's screens and orders exactly as that mod ships it. A real,
hidden MCA villager is the person: name, face, genes, clothes, personality, memories, hearts, family
tree and home. Clients draw the NPC as its person, in its own pose, armour and weapons. A plain click
opens MCA's screen, whose **Other** button opens the mod's own. MCA's editor edits the person, and MCA's
Follow, Stay and Move become the mod's own orders, under its own ownership rules. An adult MCA villager
can take a native role (enlist) and come home again as the same person, possessions and all. How to
play with it: [docs/PLAYER_GUIDE.md](docs/PLAYER_GUIDE.md).
The design, the capability table and the tested builds:
[docs/NATIVE_CHARACTER_COMPATIBILITY.md](docs/NATIVE_CHARACTER_COMPATIBILITY.md).

**Pillagers, Witches and Wandering Traders are MCA people too** (0.3.1), with no other mod needed. Each keeps
its vanilla body, AI and rules, and a hidden MCA person behind it gives it a name, a face and a raider's
or travelling merchant's outfit. A Pillager stays hostile: it raids, patrols, fights and despawns as
in vanilla, its person talks only while it provably cannot fight, and its death is no villager's
tragedy. Its person is never a target either, so no mob picks a fight, or a side, because of it. A
Wandering Trader is a visitor: a plain click talks to its person, MCA's Trade or Other button opens its own shop
with its real offers, and it keeps its llamas, potions and timer and leaves as usual. A visitor takes
no home or job; a player it likes can ask it to settle (`character settle`), and the same person then
becomes an ordinary resident. Each is a server option (`[pillagers]`, `[witches]`, `[wandering_traders]`), and
switching one off suspends it without deleting anybody.

**Surrender & Redemption lets defeated raiders lay down their arms and join village life (`0.4.0` / `0.4.1`).** Eligible
bridged hostiles (vanilla Pillagers, Witches, Vindicators, Evokers, Illusioners, and supported modded Illagers,
casters, **Hunter's Return** Hunter Illagers, and **Magic Realms** Bandits) can spawn disarmed, drop a weapon and surrender on strong direct player melee hits or low health, or yield
after losing their last weapon—ending raid/patrol duties, stopping spells and potions, raising hands on MCA models (or
showing an overhead white flag when drawn natively), and keeping nearby defenders from attacking while calm. Tagged elites/minibosses (`#mcamobcompat:surrender_elites`, such as Invoker and Archevoker) never spawn surrendered, never disarm on heavy hits, never yield from missing gear, and require `<= 10%` effective HP (`[surrender] eliteLowHealthFraction = 0.10`), while scripted bosses (`#mcamobcompat:surrender_excluded`) remain excluded. Right-clicking
a surrendered foe with `[surrender] redemptionItem` (default `minecraft:emerald`) redeems that exact same MCA person
into a village resident wearing their raider outfit. Under `0.4.1`, `[surrender] allowDialogue = true` also lets calmly surrendered foes parley or be redeemed through MCA dialogue while separating surrender wariness from post-redemption friendship alongside **MCA: Conversations `2.0.1+`**, and client `[surrender] showSurrenderText` lets individual players hide unsolicited action-bar surrender notices.

**Magic Realms, Hunter's Return, Valarian Conquest, Visiting Villagers (`redstone3game`), and Bountiful Villager join `0.4.1`.** Each keeps **MCA Reborn** as the only hard dependency, honors `[modules]` toggles, preserves native quests/trades/wands/contracts/boomerangs/Bounty Boards, enforces ownership and faction boundaries, treats Visiting Villagers strictly as non-settleable temporary guests, and lets individual clients keep original **Guard Villagers** and **Villager Recruits** (plus **Villager Workers** on Forge) models (`[rendering] keepOriginalGuardRecruitWorkerModels = true`) while preserving MCA identities and AI. Nonlethal fall-damage hurt vocals on MCA-rendered Illagers and companions also route accurately by actor identity (`minecraft.entity_sound`), and `NativePoseAdapter.preservingRotations` fixes view-rotation head jitter when **Alex's Caves Neo** (`2.0.4`) is installed.

**Villager Recruits Raid targeting, TaCZ compatibility, Merchant "Other" handoff & Townstead Needs (`0.4.2`).** Bridged recruits in **Raid stance** proactively acquire visible enemies and non-allied Raid targets identically to native recruits without needing to take a hit first (`ProxyLookGuard`), and custom raycast projectiles such as **Timeless & Classics Guns: Zero (`tacz`)** bullets pass cleanly past hidden MCA proxies (`LivingEntityPickableHook` / `minecraft.living_proxy_pickable`) so `pierce <= 1` and explosive rounds deal full native damage while crossfire protections stay intact. (Real `tacz-neoforge 1.2.0-hotfix2` bullets are verified directly on NeoForge `1.21.1`; neither `recruitstacz` nor `hos_recruits_compat` has an upstream NeoForge `1.21.1` release.) Selecting **Other** on Wandering Traders, Visiting Villagers, or Iron's Spells Merchant Wizards also hands off cleanly without false self-trading busy locks while preserving third-party trade locks, and when **Townstead** is installed, participating bridged characters simulate hunger, thirst, fatigue/bed rest, thermal exposure/shelter, and optional harm under `[townstead]` server config without hard dependencies.

**Safe Settlement Starts, Valarian Citizenship, Create Aeronautics: AMBUSH & Tensura: Reincarnated (`0.4.5`).** Extends MCA Reborn's Destiny flow with a curated, datapack-extensible catalog of safe modded settlements (Valarian Conquest, Ribbits, Kobolds!, Dwarf's Tyranny, Goblin's Tyranny, Sea Dwellers, Millager, and Tensura) backed by bounded cooperative structure search, safe courtyard/entrance landing validation, and **Valarian Conquest `4.2.2`** starter citizenship established and verified *before* a single atomic arrival so soldiers and archers welcome ordinary newcomers (preserving rival factions and external teams, with no extra rank or coronet). On **NeoForge 1.21.1**, adds optional runtime integrations for **Create Aeronautics: AMBUSH `1.2.0`** (encounter/captive surrender & movement safety, native on-duty appearance, and invasion proxy exclusion) and **Tensura: Reincarnated `2.0.1.5`** (resident dwarves, merchants, defenders, native reputation & `npcWorking` enforcement, non-intrusive naming, boss/summon/juvenile exclusions, mount/livestock/pet chore protection, and first-join race-selection coordination with MCA Destiny); both report clean platform unavailability on Forge 1.20.1 where no matching upstream builds exist.

**Dedicated-Server Hardening, Trait Policy, Portrait/Nameplate/Blood/Illusioner Rendering, Summoned Zombie Villagers & New Optional Integrations (`0.4.3`).** Hardens server entity-join surrender checks against modded client-only interface signatures (`OwnerResolvers`, verified against **Small Ships** `smallships:drakkar`); adds server-authoritative `[traits]` generation controls (`disableAllTraits`, `traitBlacklist`, plus per-role/per-type overrides) for newly created identities; restores canonical MCA nameplates above native-model characters like **Ribbits** and **Guard Ribbits** (`[rendering] nativeNameplates`) without forcing vanilla `CustomName`; aligns speaker portraits across species/scales/poses (`PortraitFraming`, paired with **MCA: Conversations `2.0.4`** `SpeakerPortraitRenderer`); eliminates render-time health writes that caused false **Simple Blood** sprays on healthy characters; renders active **Illusioner** decoys with the Illusioner's chosen MCA appearance (`[rendering] illusionAppearance`); covers **Born in Chaos** and other `MobSpawnType.MOB_SUMMONED` zombie villagers (`[summoned_zombie_villagers]`); and adds optional integrations for **Fantasy Knights & Factions (`villagerpatrols`)** and **Millager: Village Defenders (`millager`)** across both Forge 1.20.1 and NeoForge 1.21.1.

**Realm RPG: Sea Dwellers Mermorphs are MCA people too (0.3.5).** When Sea Dwellers (`seadwellers`) is installed, eligible underwater Mermorph traders get persistent `RESIDENT` MCA identities automatically (including existing worlds): plain right-click opens MCA's screen, MCA's **Trade** or **Other** button, or `/mcamobcompat character trade` runs a 1-for-1 native barter, Follow/Stay swims underwater, `seashell_of_random` preserves the MCA person, and Heart of the Sea cannot overwrite MCA villagers. By default they keep Sea Dwellers' own model and animations (`[sea_dwellers] useAquaticMcaAppearance = false`); turning that server option on gives them original aquatic MCA villager outfits, gills, scales, fins, and glow accents live without losing identity, hearts, or offers. (`seadwellers:random_mermorph`, `seadwellers:ocean_dragon` and its quests, wildlife, and hostiles stay untouched.)

**Ribbits, Guard Ribbits, Kobolds!, Dwarf's Tyranny, and Goblin's Tyranny join your MCA world cleanly too (0.3.8).** Each defaults to **MCA social behavior ON (`mcaCharacters = true`)** and **original upstream appearance preserved (`use*McaAppearance = false`)** so players still recognize original models, sounds, animations, trades, shops, quests, home-binding shards, and faction combat—including Guard Ribbits keeping their specialized guard integration when installed alongside Ribbits, and excluding enemies, undead (`kobold_zombie`, `kobold_skeleton`, `skeleton_dwarf_*`), juveniles (`kobold_child`/babies), hostile goblin camps, pets, drones, and projectiles. Server owners can toggle `use*McaAppearance = true` (even in visual-only mode with `mcaCharacters = false`) for custom themed MCA skins, 3D species geometry, and role outfits. See [Wandering Traders & Illagers](docs/VANILLA_NPCS_AND_ILLAGERS.md) and [Configuration](docs/CONFIGURATION.md).

**It stops Guard Villagers destroying MCA villagers.** This is the headline, and it is not a
hypothetical. Guard Villagers converts a villager into a guard when you crouch and right-click it
holding a sword or crossbow, and the only check it makes is `instanceof Villager` — which MCA
villagers pass, because `VillagerEntityMCA` extends the vanilla villager class. Its default list of
convertible professions includes `none`, so **any unemployed MCA villager is convertible in a stock
install**. The conversion carries over the position, custom name and held item, then deletes the
villager. Family tree, marriage, children, genetics, personality and inventory all go with it, and
none of it can be recovered, because a guard has nowhere to keep any of it. This mod blocks that
interaction on both the server and the client — the client half matters, because Guard Villagers
runs its conversion on the client too — and by default turns the same gesture into a safe
enlistment: the villager becomes a real Guard Villagers guard holding that weapon and stays the same
MCA person behind it, ready to come home with `/mcamobcompat character release`. (The 0.2 behaviour,
where the villager takes MCA's own guard profession in place, is the `guardRecruitmentMode` option.)

**On Forge 1.20.1, it stops Villager Recruits destroying MCA villagers.** Recruits turns a villager into a recruit when
it takes a recruit profession, turns jobless villagers into nobles, and turns a villager a player hires
at a noble into a recruit or worker. Each of those discards the villager. None of them ever runs on an
MCA villager. A villager that takes a recruit profession at one of Recruits' work blocks is enlisted
instead: the same person becomes the hidden MCA identity of one unowned recruit of that block's type, to
hire through Recruits as usual. A noble is never made of an MCA villager. A hire enlists the same person
through Recruits' own payment and ownership, or is refused unpaid. `villagerConversion = BLOCK` refuses
both the work block (the villager stays jobless) and the hire.

**It makes Guard Villagers' guards real MCA guards.** Each guard is paired with a hidden, real MCA
villager that carries its MCA identity: name, personality, memories, hearts, family tree and home. A
plain right-click opens MCA's own screen for it, with MCA's own options, and MCA: Quests, Crime,
Reputation and Conversations all treat it as an MCA villager, because it is one. The Other button on
MCA's screen opens Guard Villagers' own inventory. The guard keeps its own combat AI, hitbox and inventory and
is drawn as its MCA person (`guardAppearance`); damage and death reach MCA, and MCA's Follow, Stay and
Move orders reach the guard. (Guard Villagers itself lets
a guard follow only a player with Hero of the Village while its own `followHero` option is on, which
is its default; MCA's Follow order is handed to Guard Villagers exactly, and that rule then applies.)

**It makes guards actually defend MCA villagers, and never hurt them.** Guard Villagers decides who
to protect, and who never to attack, by matching entity ids against lists in its own config — and
both lists ship naming `minecraft:villager`. An MCA villager is `mca:male_villager`, so out of the
box it is on neither list: guards ignore it when a zombie attacks it, and nothing stops a guard
attacking it. Both gaps are closed here, including a guard's stray arrows.

**It lets MCA villagers see a creeper coming.** MCA on its own only notices a creeper lit with flint
and steel. Villagers now run from a creeper that is hunting them or whose fuse is burning, and MCA's
own guards and archers fight one that is not about to go off — all through MCA's own panic and guard
behaviour. No creeper, golem or gamerule is changed.

**It stops chores and orders that go wrong on modded animals.** MCA's hunting chore leaves owned,
named, leashed, pet and mount animals alone. A villager is no longer seated on a mount that only a
player can steer: the mount refuses it, and the player who gave the order is told why.

**It sorts every mob into semantic roles** — `livestock`, `cattle`, `sheep`, `pig`, `poultry`,
`horse`, `mount`, `pet`, `guard`, `humanoid_npc` — using datapack tags, so MCA and other mods can
ask "is this thing a cow?" without anyone hardcoding a list of cows. Vanilla animals, SWEM horses,
Genetic Animals, DragN's Livestock Overhaul O-Animals, Icy's Better Horses' breeds and Alex's Mobs'
mounts are all classified out of the box, a tamed animal of any mod is a pet (a tamed horse is a
mount), and the conventional entity tags the shipped role tags reference are picked up without
anyone doing anything.

## What it deliberately does not do

- **It never breeds, feeds or modifies another mod's animals.** Genetics, gender, pregnancy, needs,
  training and breeding belong to the mod that added the animal. There is no call to `Animal.breed`
  or `spawnChildFromBreeding` anywhere in this jar, so there is no path by which it could override
  any of that.
- **It never writes to another mod's config or gamerules.** Appending the MCA villager ids to the
  Guard Villagers protection lists at runtime would have been the smaller change; editing somebody
  else's config file is not this mod's business.
- **It adds no mobs, no breeding system and no genetics.**
- **It never imitates MCA.** A guard, recruit or worker gets MCA behaviour through a real MCA villager,
  never through a lookalike screen, and looks like its person through MCA's own renderer. Enlisting
  replaces nobody: the same MCA villager stands behind the native body and comes back.
- **It never imitates the native mods either.** Combat, formations, work, hiring, payment, upkeep,
  promotion and every screen belong to Guard Villagers, Recruits and Workers. An NPC keeps its own
  hitbox, reach and stats whatever its MCA genes say.
- **It does not make villagers steer mounts that only a player can steer.** SWEM's horses, and a few
  of Alex's Mobs' mounts, hand control to a player rider only; a villager aboard is carried along
  with no say in where the animal goes, and that cannot be changed from outside those mods without a
  mixin. Such mounts refuse villagers instead. The change SWEM would need is written up in
  [docs/UPSTREAM.md](docs/UPSTREAM.md).

The original design research, written for the Forge build, is archived in
[MCA_MOB_COMPATIBILITY.md](MCA_MOB_COMPATIBILITY.md); how the NeoForge port differs is in
[docs/PORTING.md](docs/PORTING.md).

## Installing

Requires **MCA Reborn** 7.7 for 1.21.1, and NeoForge 21.1.248 or newer within 21.1 (Java 21).
Install it on the server and on
every client, at the same version: the client learns which villager is an NPC's hidden person, and the
server's policy for each kind of character, over the `mcamobcompat:proxy_pair` and
`mcamobcompat:proxy_policy` payloads (protocol 4 since 0.4.1), and a client with an older protocol, or
without the mod, is refused at login. Everything else is optional — the mod loads and works with any
combination of the mods below installed or absent, including none of them. Pillagers, Witches and Wandering
Traders need only MCA.

| Mod | Mod id | What it gets |
|---|---|---|
| Guard Villagers | `guardvillagers` | Conversion block and enlistment, village defence, friendly-fire prevention, guards as MCA people |
| Villager Recruits | `recruits` | Recruits, companions and nobles as MCA people; enlistment through a noble's hire; promotions keep the person; village defence on the recruit's own stance and orders, and a noble's hire screen as its shop (0.3.1); its conversions never take an MCA villager; on this platform from 0.3.1, with its NeoForge 1.21.1 build (1.15.2) |
| Villager Workers | `workers` | **Unavailable on NeoForge 1.21.1**: Villager Workers publishes no NeoForge 1.21.1 build, so its adapter reports itself unavailable. Its options exist, unchanged, and do nothing here |
| Realm RPG: Sea Dwellers | `seadwellers` | Eligible Mermorph traders as persistent `RESIDENT` MCA people across variants `1..12` (0.3.5), 1-for-1 barter preserved on Trade/Other, underwater Follow/Stay, `seashell_of_random` continuity, Heart of the Sea MCA villager protection, and optional aquatic MCA appearance (`useAquaticMcaAppearance`) |
| Ribbits | `ribbits` | Swamp Ribbits (`ribbits:ribbit` `4.1.6`, all 5 professions, 0.3.8) as persistent `RESIDENT` MCA people keeping native trades, instrument music, and Amethyst Shard home-binding (`useRibbitMcaAppearance` opt-in) |
| Guard Ribbits | `guardribbits` | Marsh Guard Ribbits (`guardribbits:guard_ribbit` `2.0.0`, 0.3.8) as `SERVICE` village defenders claimed before Ribbits, keeping native shield/spear combat (`useGuardRibbitMcaAppearance` opt-in) |
| Kobolds! | `kobolds` | Adult living Kobolds (`4.0.3`, dynamic adult roles `enchanter`/`engineer`/`warrior`/`base`, `pirate`, `captain`, `rascal`, 0.3.8) keeping Emerald/Captain barter, Amethyst Shard healing/breeding, and unfound Rascal loot (babies/undead excluded; `useKoboldMcaAppearance` opt-in) |
| Dwarf's Tyranny | `dwarfs_tyranny` | 6 living colony Dwarves (`1.0.9`, 0.3.8) keeping shops, Dwarf King Quests GUI, Gem Requests, Dwarf Reputation rules, and guard defense (`skeleton_dwarf_*`/`golem_mole` excluded; `useDwarfMcaAppearance` opt-in) |
| Goblin's Tyranny | `goblins_tyranny` | 6 peaceful/neutral tavern and trader Goblins (`1.2.5`, 0.3.8) keeping native menus, Wanderer Coin barter, Merchant mushroom interactions, stationary checks, and Blacksmith Disguise rules (hostile camps/pets/drones excluded; `useGoblinMcaAppearance` opt-in) |
| [Let's Do] Vinery | `vinery` | Wandering Winemaker (`vinery:wandering_winemaker`) as a visiting MCA character (`VISITOR`, 0.3.5) with vintner outfits, MCA social screen + **Trade** / **Other** for live Vinery wine offers, native departure archiving, and **Ask to stay** settlement that unleashes caravan mules (`vinery:mule`) cleanly (`[wandering_traders] includeVinery`, `[modules] vinery`) |
| Iron's Spells 'n Spellbooks | `irons_spellbooks` | Hostile humanoids (`archevoker`, `cultist`, `magehunter_vindicator`, `[illagers] ironsSpellbooks`) and neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`, `[irons_spellbooks] wizardMerchants` / `appearance`) as persistent MCA characters, with client-only `EntityRenderHook` (`minecraft.entity_render`) swapping GeckoLib casters onto MCA views |
| Iron's Arms 'n Artifice | `irons_artifice` | `illificer` and `gunslinger` (`[illagers] ironsArtifice`) as hostile MCA outlaws across direct, raid, patrol, and In Control! replacement spawns while keeping firearm poses and reload state |
| Goety - The Dark Arts | `goety` | 9 curated Goety outlaws (`crusher`, `piker`, `storm_caster`, `cryologer`, `preacher`, `sorcerer`, `envioker`, `inquillager`, `conquillager`, `[illagers] goety`) preserving native abilities/smashes/ally filtering alongside client cosmetic weapon/pose projection, Storm Crusher scaling, lightning/shock proxy guards, and illager voice mapping |
| Magic Realms | `magic_realms` | Tavernkeep (`magic_realms:tavernkeep`), all 9 contract mercenaries (`1.5_HF`, `0.4.1`), and hostile `magic_realms:bandit` (`[magic_realms] bandits = true`), preserving contract ownership, Follow/Patrol orders, spellcasting, and item actions (`tim`/summons/helpers excluded) |
| Hunter's Return | `hunters_return` | Hunter Illagers (`hunters_return:hunter` `21.0.0` + Bagus Lib, `0.4.1`) as surrenderable/redeemable `HOSTILE` characters preserving hunting, bow/boomerang combat, food healing, secondary weapons, internal inventory, and in-flight boomerang tracking |
| Valarian Conquest | `valarian_conquest` | Citizens (`male_citizen`, `female_citizen`, `4.2.2`, `0.4.1`), Soldiers, and Archers with Scoreboard Team faction allegiance, promotion continuity, command/patrol/npc/mount wands, owner/coronet checks, and enemy-faction protection (`troll`/siege engines/gates/projectiles excluded) |
| Visiting Villagers | `visitingvillagers` | Temporary `VISITOR` guests (`visitor`, `baby_visitor`, `wandering_visitor` `1.0.4` by `redstone3game`, `0.4.1`, default `NATIVE` appearance) keeping live offers, schedules, age protections, natural sunset departure archiving, and strict non-settlement (`cannot_settle`) |
| Bountiful Villager | `bountiful_npc` | Receptionists (`bountiful_npc:receptionist` `1.1.0`, `0.4.1`) running directly on real MCA villagers (`VillagerEntityMCA`): preserves Bounty Board links across MCA conversion, routes **sneak + right-click** to MCA social access, leaves plain click for Bounty Board / atomic turn-in / `enable_dialogue`, and cleans up actions when changing professions |
| Alex's Caves Neo | `alexscaves` | Fixes view-rotation head jitter on MCA-rendered bridged characters when `alexscaves` (`2.0.4` + Citadel `2.7.1`) runs `RenderLivingEvent.Post` hooks after `EntityRenderHook` / `CharacterRenderHandler` (`NativePoseAdapter.preservingRotations`) |
| SWEM | `swem` | `swem:swem_horse` as horse + mount, ownership recognised, refuses villager riders |
| Genetic Animals | `eanimod` | `enhanced_cow`, `enhanced_pig`, … classified as livestock (no NeoForge 1.21.1 build has been tested) |
| DragN's Livestock Overhaul | `dragnlivestock` | O-Animals classified as livestock, equines as mounts (no NeoForge 1.21.1 build has been tested) |
| Icy's Better Horses | `icys_better_horses` | Release 2.0's fifteen breeds as horses + mounts; its horse owners recognised; owned horses refuse villager riders. Release 1.1.6 works too, with its hitched horses refused as well |
| Alex's Mobs | `alexsmobs` | Four ground mounts recognised; tamed animals protected as pets. Both 1.21.1 builds — Raguto's unofficial port and Alex's Mobs Continued — were audited; see [Animals, Mounts & Threats](docs/ANIMALS_MOUNTS_AND_THREATS.md) |
| Golems Kill Creepers | `golemskillcreepers` | Nothing needs integrating: its gamerules are left alone and shown by `threats inspect` |

Icy's Better Horses 2.0 lets only players ride its horses (a mob rides along only as cart cargo
behind one), so while it is installed MCA's Ride Horse order seats no villager on any horse; this
mod's own refusal of owned horses is what applies with release 1.1.6.

Supported versions and platform differences are documented in [Getting Started](docs/GETTING_STARTED.md) and
[Compatibility & Ports](docs/COMPATIBILITY.md) (see the full guide index at [Documentation Hub](docs/README.md)).

## Commands

`/mcamobcompat character` is for every player; everything else needs permission level 2.

- **`character info`** — the name, native role, owner and current activity of the guard, recruit or
  worker you are looking at.
- **`character controls`** — opens its own mod's screen, as MCA's **Other** button does.
- **`character trade`** (0.3.1) — opens the shop of the character you are looking at, as its customer: a
  Workers merchant's stall or a Villager Recruits noble's hire screen. Within eight blocks.
- **`character enlist <role>`** — gives the MCA adult you are looking at a native role, for example
  `guardvillagers:guard`, `recruits:bowman` or `workers:farmer`, through that mod's own hiring and
  costs (`playerEnlistment`).
- **`character release`** — sends the enlisted person you are looking at home: the same MCA villager
  comes back with everything the NPC carried (`playerCivilianReturn`). Whoever enlisted the person, a
  recruit's or worker's owner, or an operator.
- **`character settle [target]`** — asks the Wandering Trader you are looking at (or `target`) to
  settle down: its person becomes an ordinary resident where it stood, with the trader's belongings,
  and the shop ends. Needs `wandering_traders.allowSettlement`, the person's hearts with you above zero,
  room in the village you were last in, and you within eight blocks.

Operators:

- **`characters status`** — records by adapter, state and origin, open transitions, quarantined and
  unreadable records, a census of the loaded actors and their persons, and every hook's state.
- **`characters inspect`** — everything about the character you are looking at: its record, its
  identity, its native role and which capabilities it has and lacks. `characters inspect <target>`
  takes a target selector instead.
- **`characters adapters`** — each adapter, its mod's version or platform availability, its options,
  its bindings and whether enlistment, the way home and promotions are available; and each hook.
- **`characters transitions`** — every open transition and every character's last one.
- **`characters settle-visitor <target>`** — settles a Wandering Trader as `character settle` does,
  without the hearts and village-room checks. Run it as a player within eight blocks of the trader.
- **`characters repair <target> [relink|clear-stale-link|restore-civilian|settle|settle-transport]`** — the
  non-destructive repairs recovery deliberately leaves to an operator. Without an action it shows
  what it would do.

- **`status`** — which optional mods are installed, which integrations are active, and how many
  entity types hold each role.
- **`classify`** — the roles of the entity you are looking at. `classify <targets>` takes a target
  selector instead. Bridged guards show their identity; mounts show their saddle, owner and rider.
- **`mounts inspect`** — for the mount you are looking at: its roles, owner and saddle, who is
  steering it, whether a villager could, and what the mount policy decides and why.
  `mounts inspect <target>` takes a target selector instead.
- **`threats inspect`** — for the MCA villager you are looking at: every threat it can see, what it
  makes of each, and which of MCA's memories hold its reaction. With Golems Kill Creepers installed,
  its two gamerules are shown too. `threats inspect <target>` takes a target selector instead.
- **`guards status`** — the bridge's state, stored guard identities alive and deceased, and a census of
  the guards' hidden proxies. Identity records that could not be read, or that conflict, are counted here.
  From 0.3.1 it counts guards only; every other character is in `characters status`.
- **`guards inspect`** — the identity of the guard you are looking at: UUID, name, gender,
  personality, its proxy, the live MCA name and profession, and your hearts with it.
  `guards inspect <target>` takes a target selector instead.
- **`guards proxies`** — every loaded guard proxy with its guard, and every guard still waiting for one.
- **`guards rebuild`** — a destructive repair: replaces the proxy of every loaded guard with a new MCA
  villager. The old proxies' memories and family-tree nodes are lost. Use it only when a link is
  actually broken.
- **`guards purge <days>`** — remove deceased guard identities older than N in-game days. Does not
  touch living guards.
- **`mca`** — MCA binding diagnostics: MCA's version, its package root, which personality shape it
  uses, and the state of each reflective binding (ok or missing).
- **`dump <namespace>`** — every entity type a mod registered, with its roles. This is how you find
  out what a mod *actually* registered rather than what its wiki says, and it is how you would
  onboard a mod this addon has never heard of. Long dumps go to the server log in full.

## Save migration

Character records live in the world save (`mcamobcompat_guard_identities`, schema 5). Schema 1, 2
and 3 records migrate automatically on first load, as guard records of origin `MIGRATED_GUARD_BRIDGE`:
UUIDs, proxy UUIDs, names, seed flags, personalities, hearts and migration markers are kept, and no
identity is re-rolled. Schema 4 adds each record's adapter, origin, lifecycle state, association
generation, appearance revision, civilian life and a journal of its last 16 transitions. Schema 5
(0.3.1) only adds fields: a departed visitor's or raider's cause and time, and, for a person somebody
knew, an archive of what MCA saved for them. A schema 4 world loads unchanged; a 0.3.0 build opens a
schema 5 world read-only. A schema 2 world written while a guard's MCA villager was unreachable counted that
change twice, in both ledgers; migration subtracts it once and keeps the original record under
`LegacyV2`. Hand-edited or already-damaged schema 2 balances can be ambiguous, so back a world up first.

Queued hearts changes are kept apart from MCA's own balances and applied once, when both the player
and the MCA villager are available; they are stored as a long, so a balance can cross the whole
signed-int range without wrapping. A world saved by a newer version of this mod loads read-only and is
never overwritten, conflicting links are quarantined and reported, and an unloaded guard or MCA
villager is never deleted on a timer. This mod migrates only its own records; MCA and every other mod
remain responsible for their own world and entity formats.

## Configuration

`mcamobcompat-common.toml` chooses which integrations exist at all (`[modules]`, including `recruits`,
`workers`, `carryOn`, `townstead`, `betterMobCombat`, `magicRealms`, `huntersReturn`, `valarianConquest`, `visitingVillagers`, and `bountifulVillager`) and turns on debug logging.
`mcamobcompat-server.toml` holds the gameplay settings, per world, because all of them are server-authoritative.
`mcamobcompat-client.toml` holds this client's rendering, HUD, and voice preferences: `rendering.mcaAppearance` (default: on),
whether this client draws guards, recruits, workers, Pillagers, Witches, Illagers and Wandering Traders as their
MCA persons where the server allows it, `rendering.keepOriginalGuardRecruitWorkerModels` (`0.4.1`, default: off), keeping original models/textures/animations/armor for **Guard Villagers** and **Villager Recruits** (plus **Villager Workers** on Forge) on this client alone while keeping MCA identities and AI intact, `rendering.nativeRenderTypes` (0.3.1, default: empty), entity types this
client always draws with their own mod's renderer, by id (for example `recruits:nomad`),
`rendering.animationBridge` (0.3.1, default: on), whether Better Mob Combat - Reimagined animates MCA-drawn actors with its weapon stances, combos and
ranged aim, `rendering.roleOutfits` (0.3.1,
default: on), whether serving recruits, workers, nobles and cooks wear role-specific outfits over their own
clothes, and `rendering.townsteadLayers`, `townsteadScale` and `townsteadLivery` (0.3.1, default: on), which
mirror Townstead's appearance layers, life-stage scale and armour livery onto MCA-drawn actors, plus `surrender.showSurrenderText` (`0.4.1`, default: on) to toggle automatic unsolicited action-bar surrender notices for this client. None ever hides
anything; each only falls back to the mod's own renderer or HUD. Its `[voices]` section (0.3.2) lets actors drawn as
their MCA persons speak with MCA's gendered, pitched villager voices, honouring MCA's own voice settings:
`mcaVoices` (default: on) switches them all, and `guardVillagers`, `recruits`, `workers`, `wanderingTraders`, `pillagers`, `witches`, `illagers`, `ironsWizards`, `seaDwellers`, `ribbits`, `guardRibbits`, `kobolds`, `dwarfsTyranny`, `goblinsTyranny`, `magicRealms`, `huntersReturn`, `valarianConquest`, and `visitingVillagers` (each default: on) one kind at a time.

**Guard Villagers options:**
- **`guard_villagers.blockGuardConversion`** (boolean, default: on) — While on, crouch-right-clicking an MCA villager *while holding a sword or crossbow* blocks Guard Villagers' own conversion; with `recruitMcaVillagersAsGuards` also on (the default) that gesture recruits the villager instead, as `guardRecruitmentMode` says, rather than doing nothing. Either way it stops the irreversible conversion that would otherwise destroy a villager's family tree, marriage, children, genetics, personality and inventory.
- **`guard_villagers.recruitMcaVillagersAsGuards`** (boolean, default: on) — Let crouch-and-right-click with a weapon recruit an MCA villager instead of only blocking the gesture. A child and someone already serving are refused with a message. Requires `blockGuardConversion`.
- **`guard_villagers.guardRecruitmentMode`** (`NATIVE_GUARD` or `MCA_PROFESSION`, default: `NATIVE_GUARD`) — What the recruit gesture does. `NATIVE_GUARD`: the villager becomes a real Guard Villagers guard holding the weapon (Guard Villagers' own combat, patrol, food and inventory) and stays the same MCA person behind it, who can come home with `/mcamobcompat character release`; it needs `treatGuardsAsMcaGuards` and `guardMcaInteraction`, and falls back to `MCA_PROFESSION` without them. `MCA_PROFESSION`: the villager takes MCA's own `mca:guard` profession in place, keeps MCA's guard AI and holds the weapon, as in 0.2. Existing guards are never converted by changing this.
- **`guard_villagers.guardAppearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw a bridged guard: as its MCA person in Guard Villagers' own pose and equipment, or with Guard Villagers' own model. Collision, reach and combat are always Guard Villagers'.
- **`guard_villagers.treatGuardsAsMcaGuards`** (boolean, default: on) — When on, entities tagged `mcamobcompat:guard` (including Guard Villagers' `guardvillagers:guard`) are given MCA identities: a name, gender, personality and per-player hearts, persisted with the world. When off, no identities are created, but existing ones in the world save file are kept and resume when this is turned back on.
- **`guard_villagers.guardMcaInteraction`** (boolean, default: on) — When on, each bridged guard is paired with a hidden MCA villager, and a plain right-click opens MCA's own interaction screen through it; its **Other** button opens Guard Villagers' inventory GUI. When off, both gestures behave exactly as Guard Villagers ships them and no new proxy is created; a proxy that already exists stays hidden and keeps its MCA state. Requires `treatGuardsAsMcaGuards`.
- **`guard_villagers.protectMcaVillagers`** (boolean, default: on) — When a hostile mob attacks or targets an MCA villager or a Villager Workers worker, alert nearby guards. Guard Villagers matches the mobs it protects by entity id, and its default list names `minecraft:villager` — which MCA villagers are not — so without this they simply do not defend them.
- **`guard_villagers.preventGuardFriendlyFire`** (boolean, default: on) — Stop guards from targeting MCA villagers, and cancel any damage a guard deals to one, arrows included. The do-not-attack list in Guard Villagers is also matched by entity id and also names only `minecraft:villager`, so an MCA villager is not on it.
- **`guard_villagers.retaliateAgainstPlayers`** (boolean, default: off) — Also alert guards when a player attacks an MCA villager. Off by default: MCA has its own reputation and guard response for player misbehaviour, and turning a village hostile is a large consequence to add silently.
- **`guard_villagers.guardHelpRange`** (integer, default: 32, range: 1 to 128) — How far, in blocks, to look for guards to alert.
- **`guard_villagers.maxGuardsAlerted`** (integer, default: 8, range: 1 to 64) — Cap on how many guards a single attack alerts, so a large village does not turn one zombie into a full-village pathfinding storm.
- **`guard_villagers.followAddonTargets`** (boolean, default: on) — Push an attack target that another MCA addon set on a guard's hidden stand-in up to the guard itself, so MCA: Crime's lawful pursuit of a wanted player actually engages the guard. Off, such a target is reverted to the guard's own on the next tick and bridged guards never enforce Crime's law. Player targets only; other targets are always pushed up, except an MCA villager while `preventGuardFriendlyFire` is on.
- **`guard_villagers.guardFollowWithoutHero`** (boolean, default: on, 0.3.4) — MCA's Follow (or Guard Villagers' own) makes a bridged guard follow the player who gave it, within a few blocks, by its own navigation, teleporting to that player when far where Guard Villagers' own teleport option allows, even where Guard Villagers would follow only a Hero of the Village. A guard with an enemy fights first. Off: Guard Villagers' own follow rule decides, and MCA's Follow is refused, with the reason, for a player that rule would not follow.
- **`guard_villagers.guardShowNameTag`** (boolean, default: on) — Show a bridged guard's rolled name permanently above its head. Turning it off only stops new guards gaining one; an existing nameplate is never taken away.

The `[recruits]` and `[workers]` options below exist on both loaders, with the same keys and defaults.
On NeoForge 1.21.1 they do nothing, because neither mod has a build here.

**Villager Recruits options** (`[recruits]`):
- **`recruits.mcaCharacters`** (boolean, default: on) — Give recruits a persistent MCA person, created once and kept through promotions, restarts and portals. Off: recruits stay as Recruits ships them; persons already made are kept, hidden, and resume when it is turned back on.
- **`recruits.mcaInteraction`** (boolean, default: on) — A plain right-click on a recruit opens MCA's screen for its person; its **Other** button opens Recruits' own screen (inventory and orders for the owner, the hire screen for an unhired recruit). Off: Recruits' own gestures only.
- **`recruits.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw a recruit: as its MCA person, in Recruits' pose and equipment, or with Recruits' own model.
- **`recruits.villagerConversion`** (`ENLIST` or `BLOCK`, default: `ENLIST`) — What happens when a noble's hire picks an MCA villager. `ENLIST`: the same person is hired through Recruits' own payment and ownership and becomes the recruit's (or worker's) MCA person. `BLOCK`: the hire is refused, unpaid. At a Recruits work block, `ENLIST` makes the same person one unowned recruit of that block's type and `BLOCK` leaves them jobless. A jobless MCA villager is never made a noble.
- **`recruits.lawEnforcement`** (boolean, default: off) — Give recruits' persons MCA's `mca:guard` profession, which MCA: Crime and MCA: Reputation treat as law enforcement, and let an addon's target on the person reach the recruit. Off by default: a soldier is not a constable, and an enemy faction's recruits must not police your village.
- **`recruits.followAddonTargets`** (boolean, default: on, 0.3.1) — With `lawEnforcement` on, an attack target another MCA addon set on a recruit's hidden person reaches the recruit: how MCA: Crime's pursuit of a wanted player engages it, as `guard_villagers.followAddonTargets` does for guards. It governs player targets; any other target reaches a law-enforcement recruit anyway. Never an MCA villager, the recruit's owner, a player of its faction or an allied one, never for a passive or hold-fire recruit or a noble, and only where Recruits itself lets the recruit attack.
- **`recruits.protectMcaVillagers`** (boolean, default: on, 0.3.1) — When a mob attacks or targets an MCA villager or a worker, alert nearby recruits, as `guard_villagers.protectMcaVillagers` does for guards. Only a recruit with no target of its own, on the neutral or aggressive stance, not holding fire and not a noble, and only against a threat Recruits itself would let it attack: never its owner, the one it protects, its team, an ally or a faction with a treaty. Recruits already fight monsters near them; this is what sends them to a villager's defence.
- **`recruits.retaliateAgainstPlayers`** (boolean, default: off, 0.3.1) — Also alert recruits when a player attacks an MCA villager. Off by default, as for guards.
- **`recruits.helpRange`** (integer, default: 32, range: 1 to 128, 0.3.1) — How far, in blocks, to look for recruits to alert.
- **`recruits.maxAlerted`** (integer, default: 8, range: 1 to 64, 0.3.1) — Cap on how many recruits a single attack alerts.
- **`recruits.preventFriendlyFire`** (boolean, default: off, 0.3.1) — Stop a recruit choosing an MCA villager as its target when it would only be joining a fight its owner, or it, started with that villager (Recruits' "attack what the owner attacks"), as guards are always stopped. The owner's raid stance, and a recruit defending itself, its owner or the one it protects, are never stopped. Off by default: Recruits ships that behaviour, and a server opts in.
- **`recruits.showNameTag`** (boolean, default: off, 0.3.1) — Show a recruit's MCA name permanently above its head, as `guard_villagers.guardShowNameTag` does for guards. This is vanilla's always-shown nameplate, which a recruit drawn with Recruits' own model shows; one drawn as its MCA person shows its name as MCA shows any villager's, under MCA's own name-tag settings. It only ever turns a nameplate on: one set stays when this is turned off again.

**Villager Workers options** (`[workers]`, Forge 1.20.1 only: Villager Workers has no NeoForge 1.21.1 build):
- **`workers.mcaCharacters`** (boolean, default: on) — Give workers a persistent MCA person, as for recruits.
- **`workers.mcaInteraction`** (boolean, default: on) — A plain right-click opens MCA's screen for the worker's person; its **Other** button opens Workers' own screen. A merchant's customers, anyone but its owner, reach its stall with the Other button or `/mcamobcompat character trade` (0.3.1).
- **`workers.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw a worker.
- **`workers.preventFriendlyFire`** (boolean, default: off, 0.3.1) — As `recruits.preventFriendlyFire`, for workers, which inherit Recruits' "attack what the owner attacks".
- **`workers.showNameTag`** (boolean, default: off, 0.3.1) — As `recruits.showNameTag`, for workers.

A worker is a civilian: it is never alerted to defend anybody, and guards and recruits defend it as they
defend an MCA villager.

**Pillager options** (`[pillagers]`, built in):
- **`pillagers.enabled`** (boolean, default: on) — Give Pillagers a persistent MCA person, drawn and clicked as such. A Pillager keeps its own AI, raids, patrols, captaincy, loot and despawning, and stays hostile; its person talks only while the Pillager provably cannot fight. Off: suspended, not deleted. A Pillager with no person stays entirely vanilla; one with a person is drawn and clicked natively, gets no MCA action or name, and keeps its person hidden and inert. Its death and despawn are still recorded, and switching back on resumes the same person.
- **`pillagers.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw a Pillager with a person: as its person, in the Pillager's own pose and equipment, or with the vanilla model.

**Witch options** (`[witches]`, built in):
- **`witches.enabled`** (boolean, default: on) — Give Witches a persistent MCA person, drawn and clicked as such. A Witch keeps its own AI, potions, raids, hut spawning, loot and despawning, and stays hostile; its person talks only while the Witch provably cannot fight. Off: suspended without deleting anyone, and resuming turns the same person back on.
- **`witches.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw a Witch with a person: as its person in a witch-style MCA outfit (brimmed dark hat/hood, robes and potion vials), or with the vanilla model.
- **`witches.includeSpecialMobs`** (boolean, default: on) — Also give a person to the themed Witches Special Mobs (`specialmobs`) spawns in place of vanilla ones. Applies only while `witches.enabled` is on; off suspends those Witches alone.

**Illager options** (`[illagers]`, built in, 0.3.2):
- **`illagers.enabled`** (boolean, default: on) — Give Vindicators, Evokers, Illusioners and modded humanoid Illagers a persistent MCA person on the Pillager's terms: hostile, isolated, homeless, talking only while it provably cannot fight, and dying once as an outlaw. Pillagers keep their own `[pillagers]` section. Off: suspended, not deleted.
- **`illagers.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw an Illager with a person: as its person in the outfit of its kind, in the Illager's own pose, or with its own model.
- **`illagers.archetypeOutfits`** (boolean, default: on, 0.3.4) — Dress each Illager's person for its kind, so a raid reads at a glance: the Pillager's coat for crossbowmen and archers, a black jerkin for axe and blade brutes (Vindicator), helm and plate for shield-bearers and knights, a gold-trimmed robe for summoners (Evoker), a blue hood for illusionists, and robes or work clothes for necromancers, alchemists, fire and ice casters, archivists and sappers. Known modded Illagers are listed; any other is judged by its name, its spells, its armour and what it holds, and a datapack can name the kind (see [DATAPACK.md](DATAPACK.md#behaviour-tags)). Chosen once per person; a person still in a Pillager coat this mod gave it is re-dressed once. Off: a new Illager's person wears a Pillager coat, as before 0.3.4, and one already dressed for its kind keeps its outfit.
- **`illagers.vindicators`**, **`evokers`**, **`illusioners`** (boolean, default: on) — Each vanilla type on its own.
- **`illagers.illagerInvasion`**, **`savageAndRavage`**, **`itTakesAPillage`**, **`friendsAndFoes`**, **`enchantWithMob`**, **`illageAndSpillage`**, **`ironsSpellbooks`**, **`ironsArtifice`**, **`goety`** (boolean, default: on) — Each dedicated Illager/caster mod on its own: its curated humanoid Illagers, its entries in `mcamobcompat:illager`, and (where not curated-only) any other humanoid Illager of that mod.
- **`illagers.otherModdedIllagers`** (boolean, default: on) — Illager Revolution, Dungeons Mobs, Illager Additions, the datapack tag `mcamobcompat:illager` and automatically detected Illagers from any other mod.
- **`illagers.autoDetectModdedIllagers`** (boolean, default: on) — Under `otherModdedIllagers`, treat any other humanoid `AbstractIllager` (not in `mcamobcompat:excluded_illagers`) as an Illager. Off: only tagged and curated ones. See [DATAPACK.md](DATAPACK.md#behaviour-tags).

**Iron's Spells 'n Spellbooks wizard options** (`[irons_spellbooks]`, 0.3.6):
- **`irons_spellbooks.wizardMerchants`** (boolean, default: on) — Give neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`) persistent friendly visiting MCA identities with native trades and provocation suspension.
- **`irons_spellbooks.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw bridged Iron's merchant wizards.

**Wandering Trader options** (`[wandering_traders]`, built in):
- **`wandering_traders.enabled`** (boolean, default: on) — Give Wandering Traders (and [Let's Do] Vinery's Wandering Winemaker when enabled) a persistent MCA person. A plain right-click opens MCA's screen for it, whose Trade button opens its own trades, as its Other button does; it keeps its offers, travel, llamas/caravan mules, drinking, panic and departure. It is a visitor: no home, job or village, and resident-only MCA actions are refused with an offer to settle. Off: suspended exactly as for Pillagers; the trader trades natively on any click.
- **`wandering_traders.appearance`** (`MCA` or `NATIVE`, default: `MCA`) — How clients draw a trader with a person (`NATIVE` keeps Vinery's native model and clothing for Winemakers). An invisible trader (one that drank its potion) is always drawn natively, so nothing of it shows.
- **`wandering_traders.allowSettlement`** (boolean, default: on) — Let a visiting trader settle down as an ordinary MCA resident (`character settle` or MCA's **"Ask to stay"**): the same person becomes a normal villager where the trader stood, accompanying llamas or caravan mules are unleashed cleanly, and the travelling shop ends. Off: visitors stay visitors, and resident-only actions are refused with that explanation.
- **`wandering_traders.includeVinery`** (boolean, default: on, 0.3.5) — Also bridge [Let's Do] Vinery's Wandering Winemaker (`vinery:wandering_winemaker`) as a visiting character while `[modules] vinery` and `wandering_traders.enabled` are on. Off: Winemakers keep plain Vinery behavior without affecting vanilla Wandering Traders.

**Realm RPG: Sea Dwellers options** (`[sea_dwellers]`, 0.3.5):
- **`sea_dwellers.mcaCharacters`** (boolean, default: on) — Give eligible Mermorph villagers/traders persistent `RESIDENT` MCA identities automatically on discovery and existing chunk load. Excludes `ocean_dragon`, wildlife, and enemies.
- **`sea_dwellers.mcaInteraction`** (boolean, default: on) — Plain right-click opens MCA's screen; MCA's **Trade** or **Other** button, or `/mcamobcompat character trade` runs 1-for-1 native barter; holding `seashell_of_random` keeps Sea Dwellers' variant switch.
- **`sea_dwellers.useAquaticMcaAppearance`** (boolean, default: off) — Off (`false`) keeps Sea Dwellers' original model, textures, and animations. On (`true`) draws eligible Mermorphs with original aquatic MCA outfits, gills, scales, fins, and glow accents. Synced from server config on reload within ~1s without respawning or altering identity, hearts, or offers.
- **`sea_dwellers.blockVillagerConversion`** (boolean, default: on) — Prevents Heart of the Sea (`#seadwellers:mermorph_turn_items`) from discarding MCA villagers or bridged Wandering Traders underwater.
- **`sea_dwellers.showNameTag`** (boolean, default: off) — Shows a persistent MCA nameplate above bridged Mermorphs.

**Surrender & `0.4.1` Integration options (`[surrender]`, `[magic_realms]`, `[hunters_return]`, `[valarian_conquest]`, `[visiting_villagers]`, `[bountiful_villager]`):**
- **`[surrender]`** (`enabled`, `unarmedSpawnChance = 0.10`, `disarmChance = 0.10`, `disarmMinDamage = 4.0`, `lowHealthFraction = 0.25`, `eliteLowHealthFraction = 0.10`, `retaliationTicks = 600`, `redemptionItem = "minecraft:emerald"`, `allowDialogue = true`) — Configures ordinary vs `#mcamobcompat:surrender_elites` surrender gates, truce duration, redemption currency, and empty-handed parley dialogue.
- **`[magic_realms]`**, **`[hunters_return]`**, **`[valarian_conquest]`**, **`[visiting_villagers]`**, & **`[bountiful_villager]`** — Per-integration server switches (`mcaCharacters`/`enabled`, `appearance`, `bandits`, `showNameTag`); see [Configuration](docs/CONFIGURATION.md) for every default and option.

**Character options** (`[characters]`, every adapter):
- **`characters.editorPermission`** (`ANYONE`, `OWNER_OR_UNOWNED` or `OPERATORS`, default: `OWNER_OR_UNOWNED`) — Who may open MCA's villager editor on a guard, recruit or worker: anyone holding the item (MCA's own rule); the native owner of an owned NPC, anyone for an unowned one, and operators; or operators only.
- **`characters.editorAdminPermissionLevel`** (integer, default: 2, range: 0 to 4) — The permission level that may change a character's age, traits, personality, mood, memories and family links in MCA's editor. Such changes by anyone else are not applied.
- **`characters.editorSessionMinutes`** (integer, default: 10, range: 1 to 120) — How long an editor opened on a native NPC may keep saving. A later save, or one after somebody else saved the same character, is refused and the editor reopens on the latest version.
- **`characters.playerEnlistment`** (boolean, default: on) — Let players give an MCA adult a native role with `/mcamobcompat character enlist`, through the native mod's own hiring, payment and ownership.
- **`characters.playerCivilianReturn`** (boolean, default: on) — Let an NPC's owner, or whoever enlisted it, send an enlisted MCA person home with `/mcamobcompat character release`. Operators always may.
- **`characters.forwardMcaCommands`** (boolean, default: on) — Carry out MCA's Follow, Stay and Move buttons through the native mod's own orders and ownership rules. Off: those buttons do nothing to the NPC.
- **`characters.holdDuringInteraction`** (boolean, default: on) — Keep supported non-hostile characters stationary and facing the interacting player for the full duration of an MCA interaction or MCA: Conversations session, releasing immediately on close, disconnect, range exit, hostility, or emergencies so normal AI and native orders resume untouched.
- **`characters.roleOutfits`** (boolean, default: on, 0.3.1) — Show a serving recruit, worker, noble or cook in a role outfit drawn over their own clothes (the saved person's clothes stay untouched).
- **`characters.roleDialogue`** (boolean, default: on, 0.3.1) — Give serving guards, recruits, workers and cooks role-aware MCA greetings when talking to the player they serve.

**Carry On options** (`[carry_on]`, 0.3.1):
- **`carry_on.carryCharacters`** (boolean, default: on) — Let Carry On pick up a character's actor under Carry On's own rules while keeping its hidden person following the carrier across chunks, dimensions and restarts. Off: Carry On refuses characters. Hidden persons can never be picked up on their own either way.

**Crossfire options** (`[combat]`, 0.3.1):
- **`combat.protectAlliedFire`** (boolean, default: on) — Cancel an NPC's accidental hit on an ally: the same owner, the same team, a faction Villager Recruits says is allied, or, between an MCA village and a native NPC, a native NPC that is not fighting the village. A party at war, an attacker's own target, self-defence, and anything a player or a monster does always land.
- **`combat.protectNeutralCivilians`** (boolean, default: on) — Cancel a combatant NPC's incidental hit on a neutral civilian, an MCA villager or a worker it was not aiming at: a stray arrow passes through them.

**Chore safety options:**
- **`chores.protectOwnedAnimals`** (boolean, default: on) — Protect any animal that reports an owner through vanilla (tamed horses, cats, wolves, Alex's Mobs' tamed animals, and so on), or through Icy's Better Horses. Ownership is read, never written.
- **`chores.protectedRoles`** (list of role names, default: `["mount", "pet"]`) — Roles that are never a valid hunting target. Names are the same as tag files under `data/mcamobcompat/tags/entity_type/`, matched case-insensitively. `livestock` is deliberately NOT included by default, because the hunting chore exists to produce meat; protecting livestock would break packs that replace vanilla farm animals. A pack can add one entry here.
- **`chores.protectNamedAnimals`** (boolean, default: on) — Protect any animal with a custom name. A name tag is the vanilla signal that a player cares about this particular animal.
- **`chores.protectLeashedAnimals`** (boolean, default: on) — Protect any animal on a lead. A leashed animal is being taken somewhere by somebody.
- **`chores.abandonHuntOnProtectedTarget`** (boolean, default: on) — When a hunting villager is stopped from hitting a protected animal, also abandon the chore. Without this, the hunting task keeps trying to hit an animal it can never kill, and the villager stands there swinging forever. Requires the reflective MCA binding; where that is unavailable the attack is still blocked, but the chore is not abandoned.

**Threat options:**
- **`threats.creeperAwareness`** (boolean, default: on) — Let MCA villagers notice and react to the mobs in the `mcamobcompat:npc_threats` tag, which ships with `minecraft:creeper`, before they are hurt. Civilians run through MCA's own panic behaviour; guards fight through MCA's own guard combat.
- **`threats.creeperAlertRange`** (integer, default: 8, range: 2 to 32) — How far, in blocks, a villager notices a threat it can see.
- **`threats.swellingFleeRange`** (integer, default: 4, range: 1 to 16) — Within this many blocks of a creeper whose fuse is burning, everyone runs, guards included. Doubled for a charged creeper, as its explosion is.
- **`threats.guardsEngageCreepers`** (boolean, default: on) — Let MCA guards and archers fight a creeper that is not about to explode, instead of running from it. Guard Villagers' own guards are alerted when a villager runs from a creeper, but by default their own config forbids them to attack creepers, and this mod does not change that.
- **`threats.dismountToFlee`** (boolean, default: on) — A mounted villager dismounts to run from a threat. Nothing here can steer a villager's mount, so staying seated means staying put.

**Mount options:**
- **`mounts.npcRidingPolicy`** (`REFUSE` or `ALLOW_INERT`, default: `REFUSE`) — What happens when an MCA villager is put on a mount it cannot steer, or that an integration says is not its to take. `REFUSE`: the mount refuses the villager, and the player who gave the order is told why. `ALLOW_INERT`: the villager mounts anyway, as a passenger that cannot steer, which is the behaviour before 0.2.1. Mounts that only a player can steer are listed in the `mcamobcompat:player_only_mounts` tag.

**SWEM options:**
- **`swem.recognizeAsMounts`** (boolean, default: on) — Treat SWEM horses as mounts. Breeding, needs, skills and tack stay entirely with SWEM — this mod only recognises them, and never writes to them.

**Genetic Animals options:**
- **`genetic_animals.recognizeLivestock`** (boolean, default: on) — Treat the animals from Genetic Animals as livestock. Genetics, gender, pregnancy and breeding all remain owned by Genetic Animals itself.

**DragN's Livestock Overhaul options:**
- **`dragn_livestock.recognizeLivestock`** (boolean, default: on) — Treat the O-Animals as livestock. Genders, breeding and genetics all remain owned by DragN's Livestock Overhaul itself.

**Icy's Better Horses options:**
- **`icys_better_horses.recognizeOwnership`** (boolean, default: on) — Treat a horse that Icy's Better Horses says belongs to a player as owned, so the hunting chore leaves it alone and no villager rides off on it. Icy's keeps other players off an owned horse, but does not check villagers. A hitched horse refuses a villager whatever this says. Read only.

**Alex's Mobs options:**
- **`alexs_mobs.recognizeAnimals`** (boolean, default: on) — Classify Alex's Mobs' animals: ground-rideable ones as mounts, tamed ones as pets. When off, they get no roles at all, though a tamed one is still spared by the hunting chore because it has an owner. Taming, riding and every creature's abilities stay entirely with Alex's Mobs.

**Townstead needs options (`[townstead]`, `0.4.2`):**
- **`townstead.needs`** (boolean, default: on) — Enable Townstead physiological needs AI, speed/health bridging, and recovery for participating bridged MCA characters when Townstead is installed.
- **`townstead.needsHarm`** (boolean, default: on) — Mirror Townstead starvation, dehydration, and thermal crisis harm onto participating bridged actors (non-lethal unless Townstead's own `needsCanKill` allows fatality).
- **`townstead.needsRest`** (boolean, default: on) — Allow fatigued land-based bridged characters to seek nearby unoccupied beds and recover energy when off-duty or exhausted.
- **`townstead.needsThermalRelief`** (boolean, default: on) — Allow thermally stressed bridged characters (Townstead `0.8+`) to seek nearby warmth, cooling, or shelter when safe.

There are no per-entity toggles and there never will be: classification is extended with datapack
tags, not config lists.

## For pack authors

Everything this mod knows is a datapack tag. See **[DATAPACK.md](DATAPACK.md)** for how to classify
a mod it has never heard of, add a threat, or mark a mount as player-only — each takes one JSON file
and no code.

## For mod authors

`dev.otectus.mcamobcompat.api.MobCompatibilityAPI` is a small, read-only, static API:
`isLivestock`, `isMount`, `isGuard`, `isPet`, `getRoles(Entity)`, `getRoles(EntityType)`,
`getOwner(Entity)`, and `registerProvider(...)` for contributing per-entity roles that no tag could
express. Depend on that class and nothing else in this jar. `getOwner` reads vanilla ownership, and
falls back to Icy's Better Horses' owner when that mod is present.

### Native characters

Server-side methods, for a sibling addon that wants to reach the right body or the right person:

- **`PROXY_TAG`**, **`HOSTILE_TAG`**, **`isProxy(Entity)`**, **`isIsolatedProxy(Entity)`** (0.3.6) — null-safe, side-agnostic checks identifying hidden MCA identity proxies (and isolated proxies whose native actors are hostile or provoked).
- **`isCharacterActor(Entity)`** — true for a guard, recruit, worker, Pillager or Wandering Trader this
  mod gives an MCA person. Wider than `isBridgedGuard`, which stays true for guards only. Works on both
  sides. Being a character says nothing about standing: ask `characterInfo`.
- **`characterIdentity(Entity actor)`** — the hidden MCA villager that is the actor's person, when
  loaded: the real villager to talk to, instead of assuming the visible body is one.
- **`characterActor(Entity identity)`** — the native actor whose person this hidden villager is: the
  body to aim speech, escorts or restraints at.
- **`characterUuid(Entity actorOrIdentity)`** — the character's canonical UUID: its MCA identity's
  own UUID, which never changes across promotions, restarts or portals.
- **`characterInfo(Entity actorOrIdentity)`** (0.3.1) — an `Optional<CharacterInfo>`: the character,
  actor and identity UUIDs, adapter, actor type and association generation, its **standing**
  (`SERVICE`, `HOSTILE`, `VISITOR` or `RESIDENT`), its **lifecycle** (`ACTIVE`, `WAITING`, `SUSPENDED`,
  `DEPARTED`, `DECEASED`, `RELEASED` or `QUARANTINED`), and whether it is law enforcement and whether
  trading means the body's own merchant screen. Also answers for a settled person by their own UUID.
  A hostile character is never reported as a guard or a peaceful villager.
- **`maySocialize(Entity, Player)`** (0.3.1) — whether this player may talk to the character's person
  right now, as the server decides it (a hostile Pillager: no; a trader busy trading: no). True for an
  ordinary MCA villager.
- **`isHostileCharacter(Entity)`**, **`isVisitorCharacter(Entity)`** (0.3.1) — shorthands for a
  `HOSTILE` or `VISITOR` standing.

### Guard Villagers bridge

When Guard Villagers is installed, guards tagged `mcamobcompat:guard` are eligible for a bridged identity unless disabled in config. Two API methods:

- **`isBridgedGuard(Entity)`** — returns true if the entity is a guard being given an MCA identity.
- **`getGuardIdentity(Entity)`** — returns `Optional<GuardIdentity>` with the guard's name, gender, personality, hearts per player, the UUID of its hidden MCA villager, creation time, and deceased flag. Hearts prefer the live MCA villager. Always empty on the client and for entities that `isBridgedGuard` rejects.

Five NeoForge-bus events, all in package `dev.otectus.mcamobcompat.api.event`:

- **`GuardInteractEvent(Player, Mob, InteractionHand)`** — fired for a plain, main-hand right-click on a bridged guard: ahead of forwarding the click to its hidden MCA villager when `guardMcaInteraction` is on, or ahead of leaving the click alone when it is off. With `guardMcaInteraction` off, a crouching click is Guard Villagers' own gesture and never posts this event. Cancelable: if cancelled, the click is never forwarded and the underlying interaction event is cancelled with the event's `getCancellationResult()` (defaults to `SUCCESS`). Set a different `setCancellationResult()` to control what the client sees.
- **`CharacterInteractEvent`** (0.3.1) — the same, for a plain right-click on any character's actor: a guard, a recruit, a worker, a Pillager or a Wandering Trader. `getActor()`, `getPlayer()`, `getHand()` and `getAdapter()`, the adapter's id (`CharacterInfo.RECRUITS`, `CharacterInfo.WORKERS` and so on). A guard's click is posted as `GuardInteractEvent`, which extends it, so a listener for `CharacterInteractEvent` hears every character once. Cancelable, with the same cancellation result.
- **`CharacterIdentityCreatedEvent`** (0.3.1) — fired server-side when any character's actor is given a brand-new MCA person, once per person: `getActor()`, `getIdentity()` (the hidden MCA villager, whose UUID is the character's) and `getAdapter()`. An MCA adult who takes a native role keeps the person they were, so enlisting fires nothing, and neither does a person loading again or moving to a promoted body. Not cancellable. A guard also gets its `GuardIdentityCreatedEvent`, earlier, when its record is rolled.
- **`GuardIdentityCreatedEvent(Mob, GuardIdentity)`** — fired server-side once per guard for the life of the world when it first receives an identity. Not cancellable; the identity already exists. Use this to seed your own per-NPC record.
- **`GuardHeartsChangedEvent(GuardIdentity, Mob, UUID player, int oldHearts, int newHearts)`** — fired server-side after `GuardIdentity.modHearts` changes a player's hearts. Carries a nullable guard entity: hearts are persisted by UUID and can be changed while the guard is not loaded in any level, in which case no entity is handed over. Each change is counted exactly once, even when it is made while MCA's villager is unreachable and is applied later. Never fired for a zero delta; not cancellable (the change is already stored).

## Building

```
gradlew build
```

Requires a JDK 21 (Gradle will fetch one if you do not have it); the build uses ModDevGradle and
official 1.21.1 names, so there is no reobfuscation step. The jar is
`build/libs/mcamobcompat-neoforge-<version>+1.21.1.jar`. `build` runs the unit tests and two checks on
the finished jar: that it neither contains nor names a class from MCA or any optional mod, and that it
carries every shipped tag and resource, Java 21 bytecode and nothing from the test or probe source
sets. `gradlew installMod -PmodsDir=<your instance's mods folder>` builds, checks and installs in one
step.

The GameTests run on a real server against the real mods:

```
gradlew runGameTestServer                                          # MCA 7.7 and Guard Villagers
gradlew runGameTestServer -PmcaOnly                                # Pillagers and traders, MCA alone
gradlew runGameTestServer -PwithSwem -PwithIcy -PwithAlex -PwithGolems
gradlew runGameTestServer -PwithAlexContinued                      # Alex's Mobs Continued instead
gradlew runGameTestServer -PwithIcy116                             # Icy's Better Horses 1.1.6 instead
gradlew runGameTestServer -PwithRecruits                           # Villager Recruits (0.3.1)
gradlew runGameTestServer -PwithSeaDwellers                        # Realm RPG: Sea Dwellers (0.3.5)
gradlew runGameTestServer -PwithVinery                             # [Let's Do] Vinery (0.3.5)
gradlew runGameTestServer -PwithIrons                              # Iron's Spells & Artifice (0.3.6)
gradlew runGameTestServer -PwithGoety                              # Goety - The Dark Arts (0.3.6)
gradlew runGameTestServer -PwithAll038                             # Ribbits, Guard Ribbits, Kobolds!, Dwarf's & Goblin's Tyranny (0.3.8)
gradlew runGameTestServer -PwithMagicRealms                        # Magic Realms (0.4.1)
gradlew runGameTestServer -PwithHuntersReturn                      # Hunter's Return (0.4.1)
gradlew runGameTestServer -PwithValarianConquest                   # Valarian Conquest (0.4.1)
gradlew runGameTestServer -PwithVisitingVillagers                  # Visiting Villagers (0.4.1)
gradlew runGameTestServer -PwithBountiful                          # Bountiful Villager (0.4.1)
gradlew runGameTestServer -PwithAll041                             # Combined 0.4.1 suite
gradlew runClient -PwithAlexCavesNeo -PwithAlexCavesProbe          # Head-rotation probe alongside Alex's Caves Neo
```

The task fails unless the server reports that every required test passed. The core suite and the
Pillager and Wandering Trader suite (`mcamobcompat_vanilla`) always run; `-PmcaOnly` runs the latter
alone, with Guard Villagers left off the classpath. Each `-Pwith*` flag adds that mod to the run, with
its libraries, and enables its own test suite. MCA, Guard Villagers and the
optional mods are fetched at versions pinned in `gradle.properties` (a Modrinth version id, a
CurseForge file id for SWEM and Player Animator, or a maven version for MCA and GeckoLib); none is a
compile dependency, and no local `libs/` folder is needed. `-PwithRecruits` (0.3.1) runs the Recruits
suite against Villager Recruits' NeoForge 1.21.1 build, and with `-PwithCrime` Crime's suite for recruits
too; the unit tests probe that jar (`RecruitsBindingProbeTest`). `-PwithWorkers` is refused here: that
suite runs on the Forge build only, because Villager Workers has no NeoForge 1.21.1 build, and its binding
probe in the unit tests is skipped for the same reason.

The native-character hooks are this mod's only Mixin use: one optional config,
`mcamobcompat.mixins.json`, declared in `neoforge.mods.toml`, with string-targeted, `require = 0`
injections whose landing is counted at start. Why, and their contracts, are in
[docs/NATIVE_CHARACTER_COMPATIBILITY.md](docs/NATIVE_CHARACTER_COMPATIBILITY.md#hook-contracts).

`gradlew runtimeProbeJar` packages an opt-in validation driver, `src/runtimeProbe`, for disposable
test worlds only: on a real server and real clients it checks pairing, MCA's screen, portraits,
movement, hearts, guards, recruits, workers, Pillagers and Wandering Traders drawn as their MCA
persons, MCA's editor saved on one
client and seen on the other, the native screens, enlistment and the way home, and takes screenshots. It is never part of the
release jar. `scripts/validation/launch_client.py` launches an installer-created client profile for
it, and `scripts/validation/run_scenario.py` runs one production scenario with it. What was run, and
what it showed, is in [docs/VALIDATION.md](docs/VALIDATION.md).

`python3 scripts/parity.py` checks this repository against the Forge one: the same files on both
sides, the loader-neutral ones byte-identical, and no loader-specific file changed on one side only.
After porting a change to both, `python3 scripts/parity.py --write` records it.

## Licence

GPL-3.0-only, matching the rest of the MCA addon suite. See [LICENSE.md](LICENSE.md).

This mod ships no assets from any other mod and references them only by registry id. SWEM, Genetic
Animals, DragN's Livestock Overhaul, Icy's Better Horses and Alex's Mobs assets are not redistributed
here.
