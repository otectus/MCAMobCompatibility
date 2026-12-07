# Native characters: compatibility, capabilities and design (0.3.1)

> These are the real guards, recruits and workers from their own mods, with a persistent MCA person
> behind each of them.

From 0.3.0, a Guard Villagers guard is an MCA character on NeoForge 1.21.1, and from 0.3.1 so is a
Villager Recruits recruit. A Villager Workers worker is one on Forge 1.20.1 only: Workers has no NeoForge
1.21.1 build. The native entity, the **actor**, is the body: it moves, fights, works, takes damage
and answers its own mod's screens and orders, exactly as that mod ships it. A real, hidden MCA
villager, the **identity**, is the person: name, face, genes, clothes, personality, memories, hearts,
family tree and home. Clients draw the actor as its person, MCA's editor edits the person, and an MCA
adult can take a native role and come home again as the same person.

This document is the compatibility matrix, the capability table, the hook contracts and the design
decisions behind them. The player-facing guide is [PLAYER_GUIDE.md](PLAYER_GUIDE.md); what was run, and
what it showed, is in [VALIDATION.md](VALIDATION.md).

## Tested artifacts

NeoForge 21.1.248, Java 21. Every third-party jar, with its source and size, is also listed in
[DEPENDENCIES.json](DEPENDENCIES.json).

| Mod | Build | SHA-256 | Tested by |
|---|---|---|---|
| MCA Reborn | 7.8.0-beta.1+1.21.1 | `46f20e7acf92445f5a18a29dca364725a5860944e23103ef2d649dc4e1f160c3` | unit probes, GameTests, production |
| MCA Reborn | 7.7.36-beta.3+1.21.1 | `de4763d34a41cb84ffa392b87cdb23191beddda2323b56552a1a2fcd7c436fc3` | unit probes, GameTests, production |
| MCA Reborn | 7.7.33+1.21.1 | `8838b1ffd0265429373db584fd4f3f482ef73316a3f4092ef33e87fee5f686d7` | unit probes: binding and editor-hook target |
| MCA Reborn | 7.7.22+1.21.1 | `c5c76d7994a206dace8a3e5b52228af377f31ede33eb1e1b7d2915ffa6db2544` | unit probes |
| MCA Reborn | 7.7.13+1.21.1 | `1db57d75cf6df7407a2eaa80c72ef4b8a53ce933bf4d863b47e841fb7fa74c5f` | unit probes |
| MCA Reborn | 7.7.0+1.21.1 (Modrinth `EGdYukBI`) | `f2951627a4c678f7cd09e95ada4f6d709c3fd144f919dd3ab36a9ee17887fbff` | unit probes |
| Guard Villagers | 2.4.12 (Modrinth `JyXugpy2`) | `aab03d59216bd931a05434b2527e0d5b7641793bd0178a9958100579c4f11407` | GameTests, production |
| Villager Recruits | 1.21.1-1.15.2 (Modrinth `IYZdzeH9`, published 2026-11-04) | `4d36a1832043b3992e6323a7bb6dc0fce7852eed7ddc0bcd22451856a4115b9d` | unit probe, GameTests (`-PwithRecruits`), production (0.3.1) |
| Villager Workers | **no NeoForge 1.21.1 build** (Modrinth and CurseForge, checked 2026-11-27) | — | adapter reports itself unavailable |
| Realm RPG: Sea Dwellers | `1.0.2_25.09.2026` Remastered (CurseForge `8971925`) | — | GameTests (`-PwithSeaDwellers`, 0.3.5); Forge `2.9.9` (`5343785`) tested on Forge |
| [Let's Do] Vinery | `1.5.6` (Modrinth `1DWmBJVA` `NmoLFrhq`, plus Architectury `13.0.12` `xGfBrBzj`) | `7e5e4e901a599a499bd510490ec12e72e8547e53b61790778fa7848852c451ec` | GameTests + multi-JVM restart (`-PwithVinery`, 0.3.5); Forge `1.4.41` (`2I4cH49O`, `5d7e11f6e2218562ce75d60788fdcfc9ccf59e4532757c18bf37759d5fc739ee`) tested on Forge |

The Forge 1.20.1 build is the same mod, with the same configuration keys; its tested builds, Villager
Recruits 1.15.2 and Villager Workers 2.0.3 and 2.1.0 among them, are listed in that repository's copy of
this document. Villager Recruits 1.15.2, its newest build on both loaders, is audited here from 0.3.1: its
binding resolves every member, its three conversion hooks land on the same methods as on Forge, and its
`Promoted` event is NeoForge's own cancellable event, so `PlatformArtifacts` lists it beside Guard Villagers.
The Workers adapter, its transitions and its options are **unavailable** here: even a mod installed under
its id is not claimed, and it says so at startup and in `/mcamobcompat characters adapters`.

## Adapters

One adapter per native mod, chosen per entity type and cached, in this order: **Villager Workers,
then Villager Recruits, then Sea Dwellers (0.3.5), then the Pillager, then the Witch, then the Wandering Trader, then the Illager adapters (0.3.2), then Guard Villagers**. A worker
is a Recruits recruit by inheritance, so the Workers adapter is asked first, and a worker has one
adapter and one identity. The three vanilla adapters (0.3.1, built in, needing only MCA) and the Illager
adapters (0.3.2, built in) claim their entity types ahead of the `mcamobcompat:guard` tag, and keep the claim while switched off: a datapack
that tags a Pillager or Witch as a guard never makes it one, and a switched-off Pillager or Witch is plain vanilla rather
than somebody else's character.

| Adapter | Claims | Never claims |
|---|---|---|
| `mcamobcompat:workers` | `workers:` farmer, lumberjack, miner, builder, merchant, fisherman, animal_farmer, courier, cook, and from 2.1.0 craftsman and storekeeper (Forge 1.20.1 only) | its work-area markers and fishing bobber |
| `mcamobcompat:recruits` | every `recruits:` recruit: recruit, recruit_shieldman, bowman, crossbowman, nomad, horseman, messenger, scout, patrol_leader, captain, siege_engineer, villager_noble | anything that is not a Recruits recruit |
| `mcamobcompat:sea_dwellers` (0.3.5) | all `11` eligible Mermorph entity types on 1.20.1 (`mermorph`, `mermorph_farmer`, `mermorph_blacksmith`, `mermorph_architect`, `mermorph_hunter`, `mermorph_collector`, `mermorph_coral_orange`, `mermorph_coral_yellow`, `mermorph_polar`, `mermorph_river`, `mermorph_cavern`); all `12` `DATA_variant` values on `seadwellers:mermorph` on 1.21.1 | `seadwellers:random_mermorph`, `seadwellers:ocean_dragon` (quests untouched), wildlife, enemies |
| `mcamobcompat:pillagers` | exactly `minecraft:pillager` | every other illager, ravagers, MCA villagers |
| `mcamobcompat:witches` | exactly `minecraft:witch` | illagers, MCA villagers |
| `mcamobcompat:wandering_traders` | `minecraft:wandering_trader`, plus `vinery:wandering_winemaker` when `[modules] vinery` + `[wandering_traders] includeVinery` are on (`0.3.5`) | its trader llamas, `vinery:mule`, MCA villagers |
| `mcamobcompat:vindicators`, `evokers`, `illusioners` (0.3.2) | exactly `minecraft:vindicator`, `minecraft:evoker`, `minecraft:illusioner` | Pillagers, ravagers, vexes |
| `mcamobcompat:illager_invasion`, `savage_and_ravage`, `it_takes_a_pillage`, `friends_and_foes`, `enchant_with_mob`, `illage_and_spillage` (0.3.2) | that mod's curated humanoid Illagers, its types in `mcamobcompat:illager`, and (except Illage and Spillage) any other humanoid `AbstractIllager` in its namespace | `mcamobcompat:excluded_illagers`: minions, beasts, machines |
| `mcamobcompat:other_illagers` (0.3.2) | the curated Illagers of Illager Revolution, Dungeons Mobs and Illager Additions, `mcamobcompat:illager`, and, with `autoDetectModdedIllagers`, any other humanoid `AbstractIllager` | vanilla types, the six dedicated mods' namespaces, `mcamobcompat:excluded_illagers` |
| `mcamobcompat:guardvillagers` | entities in the `mcamobcompat:guard` tag, `guardvillagers:guard` among them | MCA villagers, Pillagers, Witches, Wandering Traders and Illagers |

Tags classify entities. A tag alone never makes an entity a character, since only an adapter knows
its mod's orders, screens and lifecycle.

### Capabilities

What each adapter does, with every option at its default. The Villager Workers column describes the
Forge 1.20.1 build; on NeoForge 1.21.1 it is unavailable. "Native" means through the
mod's own code: its own screen, its own orders, its own hiring, its own payment.

| Capability | Guard Villagers | Villager Recruits | Villager Workers |
|---|---|---|---|
| Persistent MCA identity (adopted actors) | yes | yes | yes |
| Plain click opens MCA's screen; crouch-click opens the mod's own screen | yes | yes | yes |
| Drawn as the MCA person, in the actor's own pose and equipment | yes | yes | yes |
| MCA's editor on the actor (appearance, genes, name) | yes | yes | yes |
| MCA's Follow / Stay / Move carried out as native orders | follow (0.3.4: walked to its player under `guardFollowWithoutHero`, Hero of the Village or not), patrol, stop; Go Home walks it home | follow (1), hold (2), wander (0), owner only | follow, hold, back to work (6), owner only |
| Enlist an MCA adult | recruit gesture, or `/mcamobcompat character enlist guardvillagers:guard` | a noble's hire, or `character enlist recruits:<role>` | a noble's hire, or `character enlist workers:<job>` |
| Return an enlisted person to civilian life | yes | yes, through Recruits' own dismissal | yes, work and home areas released |
| Promotion keeps the character (host replacement) | not applicable | yes | not applicable |
| An addon's target on the identity reaches the actor (MCA: Crime) | yes (`followAddonTargets`) | only with `[recruits] lawEnforcement`; a player only with `[recruits] followAddonTargets` | no |
| Law enforcement to MCA: Crime / Reputation (`mca:guard` profession) | yes | only with `[recruits] lawEnforcement` (off) | never |
| Recruits' conversions of MCA villagers refused | — | profession conversion and nobles: always; noble hire: enlists the same person or is refused (`villagerConversion`) | through Recruits' hire |
| Defends MCA villagers: alerted to an attacker or a creeper (0.3.1) | yes (`protectMcaVillagers`) | yes (`[recruits] protectMcaVillagers`), on its owner's stance and fire orders | never; defended as a villager |
| Its own target on an MCA villager vetoed (0.3.1) | `preventGuardFriendlyFire` | `[recruits] preventFriendlyFire` (off), except on raid stance or in defence | `[workers] preventFriendlyFire` (off) |
| Its person's name shown above its head for good (0.3.1) | `guardShowNameTag` | `[recruits] showNameTag` (off) | `[workers] showNameTag` (off) |
| Held while MCA: Crime restrains its person, its order given back after (0.3.1) | stops following and patrolling | Recruits' own hold | Recruits' own hold, then back to work |
| A shop (0.3.1) | — | a noble's hire screen: crouching click, `character trade`, MCA's Trade where shown | a merchant's stall: a customer's crouching click, `character trade`, MCA's Trade where shown |
| A patrol or caravan member (0.3.1) | — | a visitor until hired; Recruits' own despawn is a departure | — |

On NeoForge 1.21.1 the Guard Villagers and, since 0.3.1, Villager Recruits columns apply as written; the
Villager Workers column is **unavailable**.

### Sea Dwellers Mermorphs (0.3.5)

- **Automatic integration & safety:** When `seadwellers` is installed, eligible Mermorph villagers/traders receive persistent `RESIDENT` MCA identities (full names, personalities, dialogue, gifts, per-player hearts, marriage, children, family trees) with hidden proxies isolated (`isolatesIdentity() = true`), kept at full air underwater, and sized strictly inside the Mermorph hitbox. Heart of the Sea conversion (`#seadwellers:mermorph_turn_items`) of MCA villagers and bridged Wandering Traders is blocked on both client and server (`[sea_dwellers] blockVillagerConversion = true`).
- **Trading, orders & Seashells:** Plain right-click opens MCA's screen; MCA's **Trade** button (`TRADER` constraint), crouch + right-click, and `/mcamobcompat character trade` invoke Sea Dwellers' 1-for-1 barter safely (`GuardInteractions.withCrouch(player, false, ...)` so Sea Dwellers' full-stack crouch shortcut is never triggered). MCA **Follow** / **Stay** / **Move** map to underwater swimming movement, and Seashell items (`seashell_of_*` on 1.20.1, `seashell_of_random` on 1.21.1) stay native while preserving MCA identity and hearts.
- **Optional aquatic MCA look (`useAquaticMcaAppearance`):** Defaults to `false` (Sea Dwellers' original model, textures, and animations). Enabling `[sea_dwellers] useAquaticMcaAppearance = true` live-switches rendering to MCA villager views layered with `AquaticRenderLayer` (48 aquatic role outfits, 24 gill/scale/fin overlays, 6 bioluminescent glow maps, and subtle swim lean) and aquatic MCA voices without respawning or changing identity, hearts, or offers.

### Pillagers, Witches and Wandering Traders

The vanilla adapters' capabilities, on both loaders, with every option at its default. None of them needs
Guard Villagers or any other mod.

| Capability | Pillager (`[pillagers]`) | Witch (`[witches]`) | Wandering Trader (`[wandering_traders]`) |
|---|---|---|---|
| Persistent MCA identity | yes, for every Pillager | yes, for every Witch | yes, for every trader |
| Standing (`MobCompatibilityAPI.characterInfo`) | `HOSTILE` | `HOSTILE` | `VISITOR`, then `RESIDENT` once settled |
| Plain click | native (nothing): MCA's screen only while the Pillager provably cannot fight (AI off, no target, not aggressive, no raid) | native (nothing): MCA's screen only while the Witch provably cannot fight (AI off, no target, not aggressive, no raid) | MCA's screen, unless the trader is trading or in danger |
| Crouch-click | native (nothing) | native (nothing) | the trader's own merchant screen, with its real offers |
| MCA's Trade | refused | refused | not shown: MCA offers Trade only for a person whose own profession trades. A `trade` that reaches MCA, from an add-on, opens the same merchant screen, never the person's |
| Drawn as the MCA person | yes: a raider's outfit, in its crossbow and bow arm poses, a crossbow's charge drawn as it runs | yes: a witch-style outfit (dark brimmed hat/hood, robes, potion vials), holding potions while drinking | yes: a merchant's outfit, drinking what it drinks; an invisible trader is drawn natively |
| MCA's editor | yes | yes | yes |
| MCA talk, gifts and dialogue | while it may talk; never a ring | while it may talk; never a ring | yes; a ring is resident-only |
| MCA's Follow, Stay, Move, chores, home, workplace, adoption, family | refused | refused | resident-only: refused with an offer to settle |
| Hire | refused | refused | refused (not for hire) |
| Settle as an ordinary resident | never | never | MCA's own "Ask to stay" in its conversation, `/mcamobcompat character settle` or the chat offer (the `SETTLE` capability) |
| Residency | none: MCA's temporary mark, never a home village | none: MCA's temporary mark, never a home village | visitor: the same mark |
| Chosen as a target, or choosing one, through its person | never (isolated) | never (isolated) | never (isolated) |
| Death | the Pillager's own, once; its person dies as an outlaw: no grief, no hearts lost, no assault | the Witch's own, once; its person dies as an outlaw: no grief, no hearts lost, no assault | the trader's own; its person's death is an ordinary MCA death |
| Leaving the world | despawn or Peaceful: `DEPARTED` | despawn or Peaceful: `DEPARTED` | its timer: `DEPARTED` |
| Law enforcement | never | never | never |

**Illagers (0.3.2).** Vindicators, Evokers, Illusioners and modded humanoid Illagers follow the Pillager
column throughout: hostile, isolated and homeless, drawn in the outfit of their kind (0.3.4, `archetypeOutfits`), talking only while they
provably cannot fight, dying once as outlaws and departing on despawn or Peaceful. `[illagers] enabled` and
`appearance` cover them all; each vanilla type and each dedicated mod has its own switch, and
`otherModdedIllagers` and `autoDetectModdedIllagers` govern the rest. "Humanoid" means a box at most 1.2
wide and 1.5 to 2.6 tall; the datapack tags `mcamobcompat:illager` and `mcamobcompat:excluded_illagers`
override that guess (see [DATAPACK.md](../DATAPACK.md)).

## Parity with Guard Villagers (0.3.1)

Every behaviour this mod gives a Guard Villagers guard, set against Villager Recruits and Villager Workers.
On NeoForge 1.21.1 the Guard Villagers and Villager Recruits columns apply as written. Villager Workers has
no build there, so its column describes the Forge 1.20.1 build, and the GameTests it cites run on Forge.
The Recruits and Workers cells come from the audited jars (Recruits 1.15.2 on both loaders; Workers 2.0.3
and 2.1.0), not from notes. *done* means it works: shown by the test or run named in the cell, by the 0.3.0 or
0.3.1 records for a behaviour this work left as it was, or, where the cell says so, by code shared with a tested
case. *n/a* gives the reason it does not apply. Every option is listed under its own section in the [README](../README.md#configuration).
A recruit or a worker never reads a `[guard_villagers]` option.

| Guard behaviour | Guard Villagers | Villager Recruits | Villager Workers |
|---|---|---|---|
| **Person and pairing** | | | |
| A persistent MCA person, adopted in place | done | done | done |
| Plain click: MCA's screen; crouching click: the native screen | done | done; a noble's crouching click is its hire screen, which is every click Recruits gives a noble | done; a merchant's crouching click opens its stall for a customer and Recruits' management for its owner (`aMerchantsCustomersReachItsStall`) |
| A shop: `/mcamobcompat character trade`, and MCA's Trade where MCA shows it | n/a: a guard sells nothing | done: a noble's hire screen | done: a merchant's stall. MCA shows Trade only for a person whose own profession trades, so it shows none for an adopted merchant's person |
| Drawn as the person in the actor's pose | done | done; a mounted recruit (a horseman on its own horse, a nomad on its camel) has the body turned with its mount, as vanilla draws a rider | done |
| MCA's editor | done | done | done |
| The person's name on the actor; its nameplate shown for good | done (`guardShowNameTag`) | done: `[recruits] showNameTag`, off (`aRecruitsNameplateFollowsItsOwnOption`, `aRecruitsNameplateStaysHiddenByDefault`) | done: `[workers] showNameTag`, off (`aWorkersNameplateStaysHiddenByDefault`) |
| Record and name made when the actor joins the world | done | n/a: a promotion adds the new actor inside the call that moves the person, so the record waits for the first heartbeat (0.3.0) | n/a: as for recruits |
| A home village for the person | done | done; a patrol or caravan member (no owner, Recruits' despawn timer running) is a visitor: MCA's temporary mark and no home until a player hires it (`aPatrolMemberIsAVisitorUntilHired`) | done |
| The person keeps their clothes through enlistment and the way home | done (0.3.1: MCA re-dresses a villager whose profession changes, and the guard's profession used to) (`nativeRecruitmentKeepsThePerson`, `civilianReturnKeepsThePersonAndTheirPossessions`, `aReassertedProfessionKeepsThePersonsClothes`) | done (`onePersonsWholeJourneyThroughARecruitsLife`) | done: the same code path; no test of its own |
| **Orders** | | | |
| MCA's Follow, Stay and Move as native orders | done: follow, patrol, stop; since 0.3.4 a guard follows a player without Hero of the Village (`guardFollowWithoutHero`, `aGuardFollowsItsPlayerWithoutHeroOfTheVillage`) | done: owner only | done: owner only; Move is back to work |
| A noble's orders | n/a | n/a: a Recruits noble takes none natively; every click opens its hire screen and it can never be hired, so it has no owner | n/a |
| Paths MCA lays for the person replayed (an add-on's escort) | done | n/a: a path would fight the formation the owner set | n/a: a path would fight the job |
| Held still while a player talks to it | n/a: a guard may be needed at once | done (`socialPause`) | done (`socialPause`) |
| **MCA: Crime and the law** | | | |
| Crime's effects on the person mirrored onto the actor | done | done | done |
| A restrained person's actor held in place | done: stops following and patrolling | done: Recruits' own hold, with the order before it given back when the restraint ends (`aRestrainedRecruitIsHeldThroughItsOwnHold`; with MCA: Crime 0.8.0, `aRestrainedRecruitIsHeldAndGetsItsOrderBack`) | done: the same, back to work afterwards (`aRestrainedWorkerGoesBackToWork`) |
| An add-on's target on the person carried out (Crime's pursuit) | done (`followAddonTargets`) | done, only while `[recruits] lawEnforcement` is on (off by default); a player only with `[recruits] followAddonTargets` (on); never for a passive or hold-fire recruit or a noble, never an MCA villager or another character's actor, never a player of its own faction or an ally, and only where Recruits' own `canAttack` allows it (`aLawEnforcementRecruitPursuesAWantedPlayer`) | n/a: never law enforcement |
| Law enforcement to MCA: Crime and Reputation (`mca:guard`) | done | done (`lawEnforcement`, off) | n/a: never |
| A hit on the actor is an assault on the person | done | done; battle is not assault | done |
| Crime's custody that teleports the person to a cell | not supported: the pin returns the person to its actor | not supported, as for guards | not supported, as for guards |
| **Village defence** | | | |
| Alerted when an MCA villager is attacked or targeted | done | done: `[recruits] protectMcaVillagers` (on), `helpRange` (32), `maxAlerted` (8), against players only with `retaliateAgainstPlayers` (off). Only an idle recruit on neutral or aggressive stance with its fire not held, never a noble, never against its own owner, and only where Recruits' own `canAttack` allows it, so team, ally and treaty hold (`aRecruitDefendsAnMcaVillagerOnItsOwnTerms`) | n/a: a worker is a civilian, defended rather than defending (`aWorkerIsDefendedAsAVillagerAndNeverDefends`) |
| Alerted to a creeper threatening an MCA villager | done | done: the same path and options | n/a: a civilian |
| Never chooses an MCA villager as its target | done (`preventGuardFriendlyFire`) | done: `[recruits] preventFriendlyFire`, off. With it on, a target on an MCA villager is vetoed except on raid stance or in defence of itself, its owner or the one it protects (`theFriendlyFireVetoIsTheServersChoice`) | done: `[workers] preventFriendlyFire`, off, the same rule |
| Its stray hit on an MCA villager cancelled | done | done (`[combat]`) (`aStrayArrowSparesAVillagerAndFactionsAtWarStillFight`) | done (`[combat]`) |
| Defended when hurt | done: the relayed hurt calls MCA's guards and Guard Villagers' | done, outside battle | done |
| Defended when a hostile chooses it as a target | n/a: a combatant fights for itself | n/a: a combatant | done: guards and recruits come to a worker as to an MCA villager (`aWorkerIsDefendedAsAVillagerAndNeverDefends`) |
| Fights as it does without the bridge | not compared in this work | done: four recruits against four zombies, bridged and not, in GameTests (`recruits_combat`, see [VALIDATION.md](VALIDATION.md)) | not compared: a job's output against an unbridged worker was not measured |
| **Lifecycle** | | | |
| Death relayed once, to MCA's own death | done | done | done |
| A change of dimension takes the person along | done | done, an enlisted recruit's included (`anEnlistedRecruitTravelsWithItsPerson`) | done |
| Leaving the world without dying | n/a: a guard never despawns | done: Recruits' own despawn of a patrol member is a departure (`despawn`) and any other removal of an adopted recruit an `unexplained` one, such as an unpaid recruit Recruits' upkeep sends away (read from the jar; the patrol's despawn is the case tested). The person is archived if anybody knew them, and otherwise forgotten with the family-tree entries MCA made for them (`aDespawnedPatrolMemberLeavesNoTraceUnlessSomebodyKnewThem`). A person who leaves the world for good with their actor is first taken off their village's residents by MCA's own `leaveHome`; no test gives such a person a home first. An enlisted person whose actor is removed goes home instead, keeping their village (`aDiscardedEnlistedRecruitSendsThePersonHome`) | done: as for recruits; a worker never despawns natively |
| World-spawned actors adopted lazily | n/a | decided against: patrols are drawn as people from the start, and departures keep the store bounded | n/a: workers never spawn in the world |
| **Enlistment and roles** | | | |
| An in-world enlistment gesture | done: Guard Villagers' own gesture, made safe | n/a: Recruits' own way to make a villager a recruit is a noble's hire, which names one villager and already enlists that same person through Recruits' own payment and groups. A gesture Recruits does not have could choose no role or group, and would collide with Guard Villagers' gesture or MCA's own | n/a: as for recruits |
| Enlistment by command | done | done | done |
| Return to civilian life | done | done | done |
| Promotion keeps the character | n/a: guards are not promoted | done | n/a: workers are not promoted |
| The native mod's conversions never take an MCA villager | done | done (hooks) | n/a: Workers converts only allays; its hires are Recruits' noble hire |
| **Classification and API** | | | |
| In `mcamobcompat:guard`, so `MobCompatibilityAPI.isGuard` | done | n/a: the tag would hand a recruit to the Guard Villagers adapter and options whenever Recruits' binding fails, and pull passive recruits into fights | n/a |
| In `mcamobcompat:humanoid_npc` | done | done: every recruit type (`aRecruitIsAHumanoidNpcAndNeverAGuard`) | done: every job (`everyWorkerIsClaimedOnceAndNothingElseIs`) |
| A plain-click event for sibling add-ons | done (`GuardInteractEvent`) | done: `CharacterInteractEvent`, naming the adapter; a guard's click is still `GuardInteractEvent`, which now extends it (`aRecruitsClickIsOfferedToTheAddonSuite`) | done: as for recruits |
| An event when its person is created | done (`GuardIdentityCreatedEvent`, at the record) | done: `CharacterIdentityCreatedEvent`, for every adapter's new person (`aRecruitsNewPersonIsAnnounced`) | done: as for recruits |
| Telling the three apart | `CharacterInfo.GUARD_VILLAGERS`, standing `SERVICE` | `CharacterInfo.RECRUITS`, standing `SERVICE` | `CharacterInfo.WORKERS`, standing `SERVICE` |
| The `GuardIdentity` view (name, hearts, `modHearts`) | done | n/a: the person is MCA's own villager (`characterIdentity`), whose hearts siblings read from MCA | n/a |
| `/mcamobcompat guards` diagnostics | done; from 0.3.1 `guards status` and `guards proxies` count guards only | n/a: `characters status`, `inspect` and `adapters` cover every adapter | n/a |
| Its own mod's items reach the actor natively | done | done | done, and Recruits' items too, since a worker is a recruit |
| **Elsewhere in this mod** | | | |
| MCA villagers' hunting spares owned, named and leashed animals | n/a: about MCA villagers' chores | n/a: as for guards | n/a: Workers' animal farmer is Workers' |
| Mounts an MCA villager may ride | n/a: guards do not ride | n/a: a recruit mounts by Recruits' own order and goal; MCA's ride order reaches only the person, which is always dismounted | n/a |
| Hunger, upkeep and morale | n/a | n/a: they stay Recruits' own, on the actor. Starvation reaches MCA as a hurt with no attacker, for which MCA gives no heart, mood or memory | n/a: as for recruits |

**Cost.** A bridged recruit costs more server time than an unbridged one, and the gap grows with the number
of persons in range. In the GameTests' timing runs the mean server tick was 1.14 against 1.01 ms for 20 recruits,
4.20 against 2.89 ms for 100, and 18.12 against 5.22 ms for 250 on Forge, and 0.42 against 0.23, 2.99 against 0.93
and 9.64 against 2.91 ms on NeoForge. Under a profiler, this mod's own code was about 3% of the server's samples.
Recruits' own `RecruitDefendVillageFromPlayerGoal` was 10.5%: it scans every villager near each recruit, and each
person is a villager. Reducing that would need a hook into Recruits' goal, which this mod does not add. See
[VALIDATION.md](VALIDATION.md).

### Entity types, one by one (0.3.1)

Every type each mod registers, read from the game's registry by `aRecruitIsAHumanoidNpcAndNeverAGuard` and
`everyWorkerIsClaimedOnceAndNothingElseIs`, which log them as `RECRUITS_TYPES` and `WORKERS_TYPES`. Recruits
1.15.2 registers these twelve and nothing else, on both loaders. Workers 2.1.0 adds the craftsman, the storekeeper
and the workshop area to 2.0.3.

| Type | Claimed by | What is particular to it |
|---|---|---|
| `recruits:recruit`, `recruit_shieldman`, `bowman`, `crossbowman` | Recruits | soldiers: orders, stance, hold fire, village defence, upkeep and promotion are Recruits' own |
| `recruits:horseman`, `recruits:nomad` | Recruits | mounted: each brings and mounts its own mount, a horseman a horse and a nomad a camel. Drawn with the body turned with the mount (a horseman checked in production; a nomad on its camel not run, under the same rule); the person is never mounted |
| `recruits:messenger`, `recruits:scout` | Recruits | Recruits' companions: their errands are Recruits' own, and nothing of them is bridged beyond the person |
| `recruits:patrol_leader`, `recruits:captain` | Recruits | lead Recruits' patrols and caravans: unowned with a despawn timer, so a visitor until hired, and a departure when Recruits despawns one. A captain is also what a promotion makes |
| `recruits:siege_engineer` | Recruits | works the siege weapons of Recruits' siege add-on, which was not run |
| `recruits:villager_noble` | Recruits | every click is its hire screen; it takes no orders, has no owner and never defends. Its shop is the hire screen |
| `workers:farmer`, `lumberjack`, `miner`, `builder`, `fisherman`, `animal_farmer`, `cook`, `courier`, `craftsman` (2.1.0), `storekeeper` (2.1.0) | Workers | civilians: Move sends one back to work; defended as villagers, never defenders |
| `workers:merchant` | Workers | its stall: a customer's crouching click, `character trade`, or MCA's Trade where MCA shows it. Its owner's crouching click is Recruits' management |
| Workers' areas (`croparea`, `lumberarea`, `buildarea`, `miningarea`, `storagearea`, `marketarea`, `kitchenarea`, `fishingarea`, `animalpenarea`, `homearea`, `workshoparea` (2.1.0)) and `fishing_bobber` | nobody | markers and a bobber, never characters |

## How a character works

- **One actor, one person.** The identity is a real `mca:*_villager`, invisible, without AI, silent,
  weightless and unable to pick anything up. It is pinned to its actor every tick, its hitbox is
  nested inside the actor's, and it is drawn by nobody. Fresh non-loaded spawns (spawn eggs, summons,
  natural/raid spawns) receive their identity on the same server tick (`GuardProxy.createImmediate`), while
  disk-loaded actors keep the loading grace window so unloaded halves are never replaced; on the client,
  brand-new actors expecting MCA appearance briefly hold off native drawing until the initial pair
  arrives (`CharacterRenderHandler`). `[witches] includeSpecialMobs` extends `WitchAdapter` to Special
  Mobs' (`specialmobs`) `Witch` subclasses. The association is persistent data on both entities plus a store
  record. There is never a second physical AI.
- **The client knows exactly.** The `mcamobcompat:proxy_pair` payload sends each association with the
  character UUID, both entities' UUIDs and runtime ids, the dimension, the association generation, the
  appearance revision and the adapter's capabilities. A message from an older generation never replaces
  a newer one. Protocol 3 (0.3.1) adds the `mcamobcompat:proxy_policy` payload: the server's policy per
  adapter, sent at login and on every configuration change, saying whether it bridges, whether a plain
  click routes to MCA and whether its actors are drawn as MCA persons. It is authoritative over a
  client's own module settings, and covers actors the client has no pair for yet. No family tree,
  hearts or native data is ever sent.
- **Drawing.** For an actor whose character is drawn as MCA, the client draws a detached MCA villager,
  the *render view*, with MCA's own renderer: MCA's model, skin, face, hair, clothes, dyes, custom skin
  and genetic proportions. It is posed in the actor's walk, swing, arm poses, held items, armour and
  mount, and takes the actor's item in use (0.3.1), so a crossbow's charge, a drawn bow or a potion drunk
  is drawn as vanilla draws it for any entity. The view copies the identity's synced data, is cached per character (512 at most) and is
  rebuilt when the appearance revision changes. Shadow, fire and leash stay the native renderer's, so
  each appears once. If MCA's renderer fails for an actor type, that type is drawn natively from then
  on, and the failure is logged once. A portrait of the hidden identity (MCA: Conversations, MCA:
  Quests) draws the person.
- **Townstead layer mirroring (0.3.1).** When Townstead (`townstead`) is present and `[modules] townstead`
  is enabled, `CharacterRenderViews` coordinates with `TownsteadRenderBridge` to reflectively mirror
  Townstead's client stores keyed by `identity.getId()` onto the detached render view's runtime id (and
  copies `Attributes.SCALE` base value on 1.21.1), controlled by client `[rendering] townsteadLayers`,
  `townsteadScale`, and `townsteadLivery` (`true` by default): `RootClientStore` (`copy` followed by
  `standIn` on 0.8+, or `set` + `mirrorExpressed` + `carriedVariants` on 0.7.x), `LifeStageScale`,
  `LifeClientStore` / `SeniorHairDesat`, `RigModels` stage preview, `LiveryClientStore`, and
  `StateFormClient`. Role outfits are suppressed while a view wears an alternate species rig so species-fitted
  clothes stay intact, and every eviction, replacement, invalidation, or clear releases the view's dummy id
  from Townstead's client maps. No Townstead type is statically linked (`NoOptionalModStaticLinkTest` and
  `checkJarContents` restrict the dotted package string to `TownsteadRenderBridge.class`).
- **Editing.** MCA's villager editor used on an actor opens MCA's own editor for its identity, gated
  by `[characters] editorPermission`. A save goes through MCA's own request, bracketed by the
  editor-save hook. The session is checked: same player, still in range, same association generation,
  no newer save by someone else, store writable. The payload is then rebuilt as the identity's current
  state plus the fields this player may change. Cosmetic fields are name, skin, clothes, hair, colours,
  dyes and genes. Age, traits, personality, mood, memories, infection and family links need
  `editorAdminPermissionLevel`. A non-finite or out-of-range value, an oversized payload, and a change
  that would make a child are refused before MCA applies anything. A conflicting save is refused, and
  the editor reopens on the latest state.
- **Orders.** MCA's movement state on the identity is consumed once per change and handed to the
  adapter as a native order. A refused order is reverted to MCA's Move, and the player is told why.
  The order last applied is remembered on the identity, so a restart does not apply it again over an
  order given through the native mod's own screen. Since 0.3.4 the order is one order on two screens:
  whichever side changed since it last agreed wins, once a second and whenever MCA's screen is opened on
  the actor, so an order given through the native mod's own screen (or a person enlisted while following
  someone) shows on MCA's screen, which offers Follow, Stay and Move by that state
  (`anOrderOnGuardVillagersOwnFlagsShowsOnMcasScreen`). Under `guardFollowWithoutHero` a Guard Villagers guard
  told to follow is walked to within four blocks of its player by this mod, and teleported to them past sixteen
  where Guard Villagers' `guardTeleport` allows, since Guard Villagers' own goal acts only for a Hero of the
  Village and only past ten blocks; a guard with an enemy fights first. MCA's Go Home releases a guard and replays MCA's walk home onto it; any other actor
  refuses it with the reason, since it goes where its own mod sends it.

- **A person takes only its actor's hits (0.3.4).** A hidden person stands inside its actor, so a sword's sweep,
  a splash potion or a blast aimed at the actor reached the person too, and MCA's own `hurt` reacts before the
  loader's attack event: a raider's person said MCA's hurt lines ("Ouch! Why did you hit me?"), lost hearts and
  raised the bounty that sends MCA's guards after the player. The person's hurt hook (`mca.proxy_hurt`) refuses
  every hit but this mod's relay, or damage that bypasses invulnerability (an operator's `/kill`), before MCA reacts (`aStrayHitOnARaidersPersonDrawsNothingFromMca`,
  `aHitThatWasNeverTheGuardsIsRefusedBeforeMca`); a hostile character's person also carries the scoreboard tag
  `mcamobcompat_hostile`, which a sibling can read without naming this mod: MCA: Conversations (from 1.8.5)
  leaves such a person out of its greetings, chat replies and attention.
- **A target the actor chose is its own (0.3.4).** The person's side of the target mirror clears the actor's
  target only to withdraw an add-on's order it had pushed up; a person whose target was cleared, or refused by
  another mod's veto on villagers, never ends the actor's own fight (`anEmptyPersonNeverEndsTheGuardsFight`).
- **Isolated persons (0.3.1).** A Pillager's or a trader's person is invulnerable and never a target:
  a mob that picks it has the choice cancelled, never redirected to the actor, so a villager hunter
  that saw a villager-shaped person does not invent a raider as its target. It holds no target itself,
  and no guard is alerted on its behalf. The actor is chosen, or not, on its own merits.
- **Residency (0.3.1).** A Pillager's or a trader's person carries MCA's own temporary mark (the
  despawn delay MCA gives its adventurers, without the countdown), so MCA never gives it a home, a
  village or a workplace; the mark and the absence of a home are reasserted every second. A settled
  person loses the mark.
- **Every MCA action checked (0.3.1).** For a Pillager's or a trader's person, each command MCA's
  handler receives (from its screen, its dialogue, another mod or a packet a client made up) is checked
  on the server before MCA spends anything: the actor alive, in the same level and within 12 blocks,
  the person still its linked identity at the record's generation, no transition open, the
  integration switched on, and this player's social access at this moment. The adapter then decides:
  MCA handles it, it is refused with a reason, it is resident-only (with the offer to settle), Trade
  opens the actor's own merchant screen, or a request to stay starts the settlement. MCA's dialogue
  requests are checked the same way. A session the world overtakes (the Pillager takes a target, the
  trader starts trading or runs) is closed as MCA closes its own. Where MCA's command hook did not
  land, MCA's screen stays closed for these persons.
- **MCA's own "stay" (0.3.1).** MCA offers an answer only where all its constraints hold, and its own
  "stay" carries `adventurer`, a profession no visiting trader's person has. For a player whom the
  visitor would settle with, or would refuse only for want of room, MCA's "stay" is added to MCA's main
  menu for that person (the `mca.dialogue_answers` hook), in MCA's own order and nothing else with it:
  MCA's chances, its memory of being asked and its village-room answer decide, and MCA's agreeing
  answer sends `stay_in_village`, which is the settlement.
- **Departure (0.3.1).** When a Pillager or a trader leaves the world as discarded, its adapter reads
  the evidence at that moment: a Pillager in its despawn check, or on Peaceful; a trader whose timer
  ran out. The record becomes `DEPARTED`, with its cause (`despawn`, `peaceful`, `departure` or
  `unexplained`) and time. A person anybody could miss (hearts with a player, family, possessions,
  queued hearts, a journal, someone MCA remembers) is archived first: everything MCA saves for the
  villager, with the cause, time and generation. A person nobody met leaves no trace: the record is
  forgotten and the family-tree entries MCA made for it are taken back. If the person is not loaded
  then, a `FINISH_DEPARTURE` operation finishes it once it loads. A stale copy of a departed actor,
  saved by an unclean stop, is removed again rather than adopted as somebody new.
- **Suspension (0.3.1).** Switching `[pillagers]` or `[wandering_traders]` off deletes nobody. The
  actor is drawn and clicked natively; its person stays hidden, pinned and inert, with no MCA action,
  name, effect or social consequence, and resumes when the integration is switched on again.

## Transitions, and what recovery guarantees

A character changes body only through a journaled transition: `ENLIST`, `RETURN_TO_CIVILIAN`,
`HOST_REPLACEMENT` or `SETTLE`. Its stages are `PREPARED`, then `ACTOR_READY`, then `ASSOCIATION_COMMITTED`, then
`CLEANED`, or `ROLLED_BACK` from any point before the commit. Each record keeps its last 16
transitions.

- **Enlist.** The native mod creates the actor through its own initialisation and, for Recruits and
  Workers, its own `handleRecruiting`, which checks and takes the payment, sets the owner and group and
  posts its own `Hired` event. What was taken is measured into the transition's receipt. A guard is
  initialised the way Guard Villagers' own conversion does it: the weapon, a variant, persistence,
  full drop chances, and the enlisting player's reputation with it (minor positive gossip at Guard
  Villagers' configured inventory requirement, read by key, default 15), so they can open its
  inventory; the summon trigger and Guard Villagers' `guards_made` statistic follow the commit. The person is
  then linked and hidden, their job site is released and their civilian profession and flags are
  recorded, and the commit is stamped on both entities. A failure before the commit removes the actor,
  refunds exactly the receipt, and reveals the person unchanged.
- **Return to civilian life.** The fit of the actor's possessions into the person's inventory is
  simulated first; if anything would not fit, nothing happens. Otherwise the native state is released
  through the native mod (Recruits' dismissal; Workers' work and home areas), the possessions move
  once, the person is revealed where the actor stood with the same health fraction, civilian
  profession, flags and MCA order, and goes home. The actor leaves as a role change: no death, no
  loot, no experience.
- **Promotion.** Recruits' `Promoted` event opens a bracket. Recruits' discard of the old recruit is
  snapshotted, and the first recruit to join at the same spot with the same owner receives the record,
  with the generation bumped. If no replacement joins by the end of the tick, the old actor is
  restored from its snapshot and Recruits' group is pointed back at it.
- **Settle (0.3.1).** A visiting trader's person becomes an ordinary resident. It is refused, with
  nothing changed, unless the trader is a bridged visitor with settlement allowed, its record is active
  with no open transition, the player is within 8 blocks, the person is a loaded adult, the trader is
  not trading and may talk to this player, and the trader's belongings fit in the person's inventory;
  and, for a player rather than an operator, unless the person's hearts with them are above zero and
  MCA's own move-in rule finds room in the village they were last in. Then the generation is bumped and
  the person stamped (`mcamobcompat:settled`, with the transaction and generation), and the association
  commits. After the commit the belongings move once, the caravan's llamas are let go, the pair is
  unlinked, the person is revealed where the trader stood, visible and vulnerable, with the trader's
  health fraction and effects, loses MCA's temporary mark and looks for a home, and the trader leaves
  as a role change. The record ends `RELEASED`. A failure before the commit changes nothing; one after
  it marks the record for repair. Recovery finishes a committed settlement from the stamped person.
- **Discard.** An enlisted person whose actor is discarded outside a transition goes home, keeping
  their own inventory; what the actor carried leaves with it. If the person is not loaded at that
  moment, they stay hidden and linked, the record waits for its actor, and an operator repairs it.

**The guarantee.** A transition runs within one server tick, and Minecraft never saves in the middle of
a tick. But the store, each entity's chunk and each player's inventory are written at different times,
so after an unclean stop they may each come from either side of a transition. So the transaction id and
generation are stamped on both entities as well as the store. At startup, every open transition settles
forward if it was committed and back if it was not. When entities load, an actor whose identity names
it is relinked, rolled forward and never re-rolled. A stale actor (an older generation) is left
unbridged, and a conflict is quarantined for an operator.

**Its limits.** Recovery never restores inventories, and never refunds or charges by itself: after an
unclean stop, a payment's fate cannot be known from the world, and a guess would duplicate or delete
items. Nothing is ever deleted on a timer, because an unloaded partner is not a dead one.
`/mcamobcompat characters repair <target> <relink|clear-stale-link|restore-civilian|settle>` is the
operator's tool for what recovery deliberately leaves alone.

## Physical size policy

The actor keeps its own collision box, navigation dimensions, reach, armour, speed and damage. MCA
genetics decide how the person looks and what children inherit: a tall person is drawn tall, but walks
and fights in the native actor's box. There is no matching-hitbox mode. One would need per-adapter
bounds, server-authoritative resizing and navigation tests, and it is not needed to deliver inherited
appearance. A client never resizes an actor by scaling its model.

## Hook contracts

**Architecture decision: optional, string-targeted Mixin hooks, as a narrow exception to "no
mixins".**

- *Context.* Three of Recruits' conversions create their NPC and `discard()` the villager in one
  method, with no event between. For an MCA villager that destroys a family member. MCA applies an
  editor save to whatever entity the client names, with no check and no event first, and handles a
  villager command or a dialogue request for whatever villager a client names, with no distance or
  session check. MCA offers each dialogue answer whose fixed constraints hold, so its own "stay" is
  offered to its adventurers alone.
- *Decision.* Hook exactly those methods, at their head, and the list of answers MCA offers on its
  way out, and nothing else. Every hook is `@Pseudo`,
  string-targeted, `remap = false` and `require = 0`, in an optional config (`"required": false`, no
  refmap). Only the exact classes on the build's dotted-name allowlist name the targets.
  `hook.HookPlugin` skips a target the owning jar does not contain, and counts the injected call sites
  in the transformed class. A hook is **armed** only when every handler it needs landed, and every
  feature that depends on a hook asks whether it is armed.
- *Consequences.* A reshaped upstream build gets no injection, a warning, and a safe refusal instead
  of an unchecked path. The jar still names no foreign type: `checkJarContents` and
  `NoOptionalModStaticLinkTest` enforce an exact per-class allowlist for the dotted names.

| Hook | Target | Method | Audited against | Original runs | When missing |
|---|---|---|---|---|---|
| `mca.editor_save` | `<mca root>.network.c2s.VillagerEditorSyncRequest` | `receive(ServerPlayer)` on Forge, `handleServer(ServerPlayer)` on NeoForge; head and every return | MCA 7.6.20 to 7.7.1-beta.2 (Forge), 7.7.0 to 7.8.0-beta.1 (NeoForge) | yes, with the payload rebuilt (and narrowed on 7.7.36+); skipped when refused | bridged characters cannot be opened in MCA's editor |
| `mca.villager_command` | `<mca root>.entity.interaction.VillagerCommandHandler` | `handle(ServerPlayer, String)`, head | MCA 7.6.20 to 7.7.1-beta.2 (Forge), 7.7.0 to 7.8.0-beta.1 (NeoForge) | for every command; for a vanilla character's person only once checked, and for a bridged character's Follow, Stay and Move only after the native order was accepted | orders fall back to the heartbeat; MCA's screen stays closed for Pillagers and traders |
| `mca.dialogue` | `<mca root>.network.c2s.InteractionDialogueMessage` and `InteractionDialogueInitMessage` | `receive(ServerPlayer)` on Forge, `handleServer(ServerPlayer)` on NeoForge; head (2 call sites) | MCA 7.6.20 to 7.7.1-beta.2 (Forge), 7.7.0 to 7.8.0-beta.1 (NeoForge) | for every villager; for a vanilla character's person only while the sender may talk to it | only the screen's own gate applies to a vanilla character's conversation |
| `mca.dialogue_answers` | `<mca root>.resources.data.dialogue.Question`, `Dialogues`, and `Answer` | `getValidAnswers(ServerPlayer, VillagerEntityMCA)` (head/return, `@Coerce Villager`), `selectAnswer` (head/return), `isValidForConstraint` (head) | MCA 7.6.20 to 7.7.1-beta.2 (Forge), 7.7.0 to 7.8.0-beta.1 (NeoForge) | always; for a visiting trader's person MCA's own "stay" is added to its main menu and admitted on selection while asking would be honoured | MCA's "stay" stays its adventurers'; a trader settles by the command or the chat offer |
| `mca.model_animation` (0.3.2, client only) | `<mca root>.client.model.VillagerEntityBaseModelMCA` and `VillagerEntityModelMCA` | constructor return; `setupAnim` after `HumanoidModel.setupAnim` and at its tail; `copyPropertiesTo` head and tail; `renderToBuffer` head | MCA 7.6.20 to 7.7.1-beta.5 (Forge), 7.7.13 to 7.8.0-beta.1 (NeoForge): targets present | always, except a draw that needs PlayerAnimator's body bend, which renders the same parts split at the waist | combat poses lose MCA's panic-arm, seat, child-head, breast and `*wear` alignment |
| `mca.combat_task` (0.3.2) | `<mca root>.entity.ai.brain.tasks.ExtendedMeleeAttackTask` on the `net.conczin.mca` root (Better Mob Combat 1.3.0 targets the older roots itself) | `withinRange(LivingEntity, LivingEntity)` and `start(ServerLevel, Mob, long)`, head | MCA 7.7.1-alpha.2 to 7.7.1-beta.5 (Forge), 7.7.13 to 7.8.0-beta.1 (NeoForge): targets present | unless Better Mob Combat (without Reimagined) owns the attack of a mob holding a Better Combat weapon | MCA's own melee range and timing |
| `mca.proxy_hurt` (0.3.4) | `<mca root>.entity.VillagerEntityMCA` | `hurt(DamageSource, float)` (`m_6469_` on Forge), head | MCA 7.6.20 to 7.7.2 (Forge, `m_6469_`), 7.7.13 to 7.8.0-beta.1 (NeoForge, `hurt`): target present | for every villager and every relayed hit; a hidden person refuses any other hit before MCA reacts | the attack event still refuses the damage, but MCA's hurt line, hearts, bounty and guards react first, as before 0.3.4 |
| `mca.trader_constraint` (0.3.5) | `<mca root>.entity.interaction.Constraint` | static `allMatching(VillagerLike, ServerPlayer)`, return | MCA 7.6.20 to 7.7.2 (Forge), 7.7.13 to 7.8.0-beta.1 (NeoForge): target present, Trade button still asks for `trader` | for every villager; the person of an actor that keeps a shop (a Wandering Trader, a Workers merchant, a Recruits noble) gains MCA's `TRADER` and loses `NOT_TRADER`, in MCA's own set | MCA's screen shows no Trade button for such a person; a crouching click and `character trade` still open the shop |
| `recruits.create_recruit` | Recruits' `VillagerEvents` | `createRecruit(Villager, EntityType)`, head | Recruits 1.15.2 | for vanilla villagers; never for MCA villagers | MCA villagers unprotected from profession conversion; warned at start |
| `recruits.create_noble` | Recruits' `VillagerEvents` | `createNobleVillager(Villager)`, head | Recruits 1.15.2 | for vanilla villagers; never for MCA villagers | MCA villagers unprotected from becoming nobles; warned at start |
| `recruits.hire_from_villager` | Recruits' `VillagerEvents` | `createHiredRecruitFromVillager(ServerLevel, Villager, EntityType, Player, RecruitsGroup)`, head | Recruits 1.15.2 | for vanilla villagers; replaced by the enlistment for MCA villagers | noble-hire enlistment unavailable and unprotected; logged as an error at start |

`/mcamobcompat characters adapters` prints each hook's state: armed or not, its call sites and how
often it ran.

## Unknown builds

- An MCA build whose editor request has another shape: the editor hook is not armed, and MCA's editor
  is refused on bridged characters. Ordinary villagers are unaffected.
- A Recruits or Workers build whose members do not resolve: the adapter reports which binding failed.
  Without `handleRecruiting` and an armed hire hook, enlistment is unavailable. Without the disband
  method, the return to civilian life is unavailable.
- A native NPC from a mod with no adapter is classified by its tags and nothing more.

## Not supported

- Guard Villagers' own guards cannot be promoted, so no host replacement applies to them. A Workers
  worker cannot be promoted either.
- A person with a family action that needs MCA's own movement or brain tasks (courting, for example)
  does not run it while employed, because the identity has no AI. Inheritance through MCA's own
  breeding of two characters' persons was not exercised.
- Villager Workers' NeoForge 1.21.1 build does not exist; its adapter is unavailable there.
- MCA's Trade button for an adopted merchant's, noble's or visiting trader's person (0.3.1 to 0.3.4): MCA
  shows the button only where its `trader` constraint holds, a profession that trades or offers of the
  person's own, and none of these persons has either, so a plain click on a Wandering Trader opened a screen
  with no way to trade. Resolved in 0.3.5 by the `mca.trader_constraint` hook, which gives such a person
  MCA's trader standing; without the hook the shops still open from the crouching click and from
  `/mcamobcompat character trade`, which before 0.3.5 also refused a Wandering Trader as having no shop.
- Pillagers and MCA: Crime (0.3.1): MCA: Crime 0.8.0 counts a Pillager's hidden person as a witness to a
  crime it can see, since Crime's witnesses are the awake MCA villagers in sight of a crime and the person
  stands where its Pillager stands. This mod cannot hide its person from that scan without faking
  blindness or sleep; the fix belongs in Crime's witness filter (see [VALIDATION.md](VALIDATION.md)).
  MCA: Quests and MCA: Conversations likewise see an ordinary MCA villager in every person, except that MCA:
  Conversations (from 1.8.5) never picks a hostile character's person, tagged `mcamobcompat_hostile`, to greet a
  player or reply in chat; none of the four siblings reads `MobCompatibilityAPI.characterInfo`.
- Pillagers in a generated outpost (its structure's natural spawns) were not run: a captain finalized as
  a natural spawn, as an outpost spawns one, was, beside its control.
- Native combat and work are the native mod's own; this mod adds nothing to them and changes nothing in
  them. Recruits' combat was compared against unbridged recruits in GameTests (0.3.1, on both loaders);
  Guard Villagers' combat was not compared, and no comparison ran in production (see
  [VALIDATION.md](VALIDATION.md)).
