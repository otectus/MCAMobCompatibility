# Changelog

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
recruits and workers. The design and the capability table are in
[docs/NATIVE_CHARACTER_COMPATIBILITY.md](docs/NATIVE_CHARACTER_COMPATIBILITY.md#pillagers-witches-and-wandering-traders);
how to play with them is in [docs/PLAYER_GUIDE.md](docs/PLAYER_GUIDE.md#pillagers-witches-and-wandering-traders).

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
set against both, is in the parity matrix in
[docs/NATIVE_CHARACTER_COMPATIBILITY.md](docs/NATIVE_CHARACTER_COMPATIBILITY.md#parity-with-guard-villagers-031),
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
The design, the capability table and the tested builds are in
[docs/NATIVE_CHARACTER_COMPATIBILITY.md](docs/NATIVE_CHARACTER_COMPATIBILITY.md); how to play with it
is in [docs/PLAYER_GUIDE.md](docs/PLAYER_GUIDE.md).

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
