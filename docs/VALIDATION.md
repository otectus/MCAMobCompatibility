# MCA: Mob Compatibility 0.3.1 and 0.3.0 (NeoForge 1.21.1): validation record

## 0.3.1: Villager Recruits and Villager Workers at Guard Villagers' parity

What was run to check the parity work on NeoForge 1.21.1, what it showed, and what was not run: Villager
Recruits' recruits brought to everything this mod gives a Guard Villagers guard (the
[parity matrix](NATIVE_CHARACTER_COMPATIBILITY.md#parity-with-guard-villagers-031)), and, new here, the
Recruits adapter enabled: Villager Recruits 1.15.2 published a NeoForge 1.21.1 build on 2026-11-04, audited for
this work. Villager Workers still has no NeoForge 1.21.1 build, so its rows are the Forge build's record. The
Pillager and Wandering Trader record below still holds; every GameTest suite and production scenario was run
again on the final code. The logs and screenshots are in [validation/0.3.1-parity/](validation/0.3.1-parity/).

Recorded 2026-11-27 on Linux, Java 21, NeoForge 21.1.248 (21.1.249 for the `companions` scenario), with MCA
Reborn 7.7.36-beta.3, Villager Recruits 1.21.1-1.15.2 and Guard Villagers 2.4.12.

The machine restarted at 16:38 that day and cleared `/tmp`, which held the logs of the GameTest runs made
before then; their failures, and what came of each, are under [Failures seen](#failures-seen-and-what-they-were-031-parity)
from the notes taken at the time. Every result in the summary is from a run after the restart, on the final
code, and its log is in the repository.

### Summary (0.3.1 parity)

| Check | Result | Evidence |
|---|---|---|
| Unit tests (`test --rerun`) | 142 tests in 29 classes, 0 failures, 1 skipped: the Workers jar probe, with no Workers build to probe | [unit-tests.txt](validation/0.3.1-parity/unit-tests.txt) |
| Jar gates (`checkJarContents`, `verifyProductionJar`, rerun on the final jar) | `checkJarContents` clean against the 7-class dotted-name allowlist; `verifyProductionJar` passed; the jar unchanged since the production runs (SHA-256 below) | [build-checks.log](validation/0.3.1-parity/build-checks.log) |
| Binding probes (unit tests above) | Every MCA member bound in all 5 MCA builds of the fleet; every Recruits member, the 0.3.1 ones included (stance, ranged fire, the one it protects, the despawn timer), and every hook target in Villager Recruits 1.21.1-1.15.2; the Workers probe skipped, with no build to probe | unit tests above |
| GameTests, MCA 7.7.36-beta.3 alone (`-PmcaOnly`) | All 33 required tests passed | [gametest-neo-mcaonly.log](validation/0.3.1-parity/gametest-neo-mcaonly.log) |
| GameTests, MCA 7.7.36-beta.3 + Guard Villagers | All 74 required tests passed | [gametest-neo-default.log](validation/0.3.1-parity/gametest-neo-default.log) |
| GameTests, MCA 7.7.36-beta.3 + Guard Villagers + Recruits 1.21.1-1.15.2 (`-PwithRecruits`) | All 103 required tests passed | [gametest-neo-recruits.log](validation/0.3.1-parity/gametest-neo-recruits.log) |
| GameTests, the same + MCA: Crime 0.8.0 (`-PwithCrime -PwithRecruits`) | All 109 required tests passed, and the optional witness test failed as expected (Crime counts a raider's hidden person as a witness; see the 0.3.1 record) | [gametest-neo-crime-recruits.log](validation/0.3.1-parity/gametest-neo-crime-recruits.log) |
| GameTests, + SWEM, Icy's 2.0, Alex's (Raguto port), Golems Kill Creepers, Recruits | All 109 required tests passed | [gametest-neo-all-mods.log](validation/0.3.1-parity/gametest-neo-all-mods.log) |
| Production, `two` and `companions` | Every check passed on both clients and the server, 21 PASS lines each, 0 FAIL: the 0.3.0 and 0.3.1 checks and the new parity stage (nameplates, a mounted recruit, two clients editing one character; the merchant's stall needs Workers) | [runtime/two/](validation/0.3.1-parity/runtime/two/), [runtime/companions/](validation/0.3.1-parity/runtime/companions/) |
| Production, `solo`, `guards`, `minimal` and `missing` | Every check passed in `solo`, `guards` and `minimal`; `missing` was refused at login, as it must be | [runtime/](validation/0.3.1-parity/runtime/) |
| Parity with the Forge build | In step: 231 files, 158 loader-neutral, 73 recorded pairs | [parity.txt](validation/0.3.1-parity/parity.txt) |
| Upstream, checked on Modrinth and CurseForge on 2026-11-27 | Villager Recruits 1.15.2 published its NeoForge 1.21.1 build on 2026-11-04: audited and enabled here. Villager Workers has none | [NATIVE_CHARACTER_COMPATIBILITY.md](NATIVE_CHARACTER_COMPATIBILITY.md#tested-artifacts) |

**The artifact:** `build/libs/mcamobcompat-neoforge-0.3.0+1.21.1.jar`, 565,842 bytes, SHA-256
`726a31105891cef985446c4c8a3270613aae2b21a98f67b9810f31629ec59f4d`, the jar every production run here loaded, beside the validation driver
`mcamobcompat-neoforge-0.3.0+1.21.1-runtime-probe.jar` (SHA-256 `ef4583f02a5f8f71c23decc861e0946deb90baf47ccca42bcbb93e8fd96c22dc`), which is never shipped. Its name
still says 0.3.0: `mod_version` is raised at release, not by this work.

### Commands (0.3.1 parity)

As for 0.3.1 and 0.3.0 (below), plus:

```
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithRecruits
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithCrime -PcrimeJar=<MCACrime_1.21.1>/build/libs/mcacrime-0.8.0.jar -PwithRecruits
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem -PwithIcy -PwithAlex -PwithGolems -PwithRecruits
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> checkJarContents --rerun verifyProductionJar --rerun test --rerun
python3 scripts/validation/run_scenario.py <runtime-dir> two|guards|solo|minimal|missing
python3 scripts/validation/run_scenario.py <runtime-dir, NeoForge 21.1.249> companions
python3 scripts/parity.py --write && python3 scripts/parity.py
```

Each GameTest run started from a fresh `run-gametest/world`, as on Forge, where a long-lived one kept a test chunk
from ever ticking (see that repository's record).

### The new GameTests

The same tests as on Forge, ported: fourteen and nine in two new Recruits suites (`RecruitsParityGameTests`,
`RecruitsWorldGameTests`, which run with `-PwithRecruits`), one with MCA: Crime beside Recruits
(`CrimeRecruitsGameTests`) and one in the core suite, and new checks in existing tests. The four new Workers tests
exist here too and are never enabled. Each checks a row of the matrix:

- **Village defence** (`aRecruitDefendsAnMcaVillagerOnItsOwnTerms`): a mob targeting an MCA villager sends an idle
  recruit on the neutral or aggressive stance, and not one on the passive or raid stance, one holding fire, or a
  noble, and never at its own owner.
- **Friendly fire** (`theFriendlyFireVetoIsTheServersChoice`): off by default, a recruit may take an MCA villager as
  its target as Recruits ships it; on, that is vetoed, except on raid stance or in defence of the recruit, its
  owner or the one it protects.
- **MCA: Crime** (`aRestrainedRecruitIsHeldThroughItsOwnHold`, `aLawEnforcementRecruitPursuesAWantedPlayer`, and
  with MCA: Crime 0.8.0 loaded, `aRestrainedRecruitIsHeldAndGetsItsOrderBack`): a restrained person's recruit is put
  on Recruits' own hold and given its order back; with `lawEnforcement` on, a target an add-on set on a recruit's person reaches the
  recruit, and not with it off, nor for a passive or hold-fire recruit, nor at a player of its faction.
- **Nameplates** (`aRecruitsNameplateFollowsItsOwnOption`, `aRecruitsNameplateStaysHiddenByDefault`).
- **Patrols** (`aPatrolMemberIsAVisitorUntilHired`, `aDespawnedPatrolMemberLeavesNoTraceUnlessSomebodyKnewThem`,
  `aDiscardedEnlistedRecruitSendsThePersonHome`): an unowned recruit with Recruits' despawn timer running is a
  visitor with MCA's temporary mark and no home, until Recruits' own hire disarms the timer; Recruits' own despawn
  check, run as Recruits runs it, is a departure, never a death: a person nobody met leaves no record, one
  somebody knew is archived as `despawn`; an enlisted person whose recruit is discarded comes home.
- **Classification and API** (`aRecruitIsAHumanoidNpcAndNeverAGuard`, `aRecruitsClickIsOfferedToTheAddonSuite`,
  `aRecruitsNewPersonIsAnnounced`): every entity type Villager Recruits
  registers, read from the game's registry (Recruits 1.21.1-1.15.2: the same twelve types as on Forge, every one a recruit), is claimed by its adapter, is a humanoid NPC and
  never a guard, and nothing else of Recruits' is claimed; a recruit's plain click is offered as
  `CharacterInteractEvent` naming its adapter and never as `GuardInteractEvent`; its new person is announced once
  as `CharacterIdentityCreatedEvent`.
- **Workers**: run on Forge only; see that repository's record.
- **Crossfire and factions** (`aStrayArrowSparesAVillagerAndFactionsAtWarStillFight`): a recruit's stray arrow
  passes through an MCA villager; between two Recruits factions at war a hit lands and is not relayed to MCA as an
  assault on the person, and between allied factions it is cancelled.
- **Travel** (`anEnlistedRecruitTravelsWithItsPerson`): an enlisted person's recruit crosses into the Nether, its
  person follows, still the same, still hidden, the record unchanged, and comes home there. The test first
  generates the Nether arrival and waits for it to tick: this GameTest server ticks unthrottled, and the first
  version of the test, which teleported at once, failed here with the recruit never seen to arrive (below).
- **The world** (`RecruitsWorldGameTests`): the combat and timing comparisons and the journey below.
- **Clothes** (`nativeRecruitmentKeepsThePerson` and `civilianReturnKeepsThePersonAndTheirPossessions`, which now
  check clothes, and `aReassertedProfessionKeepsThePersonsClothes`): see [Defects](#defects-these-runs-found-031-parity).

### The validations the parity plan asked for

**Native combat against unbridged controls.** Four recruits with their own AI against four zombies on Normal, in
a walled arena, once with their persons and once as the control with recruits switched off
(`recruits_combat`, `recruits_combat_control`, each in a batch of its own). Every run with Recruits:

| Run | Bridged | Control |
|---|---|---|
| `neo-recruits` | won in 148 ticks, 4 of 4 standing | won in 152 ticks, 4 of 4 standing |
| `neo-crime-recruits` | won in 166 ticks, 4 of 4 standing | won in 166 ticks, 4 of 4 standing |
| `neo-all-mods` | won in 160 ticks, 4 of 4 standing | won in 152 ticks, 4 of 4 standing |

The bridged recruits win as the unbridged ones do, every recruit with its person throughout. GameTests check the
outcome, not the formation: Recruits' formations, ranged and mounted combat in a real battle, and Workers' job
output (on Forge) were not compared ([Not run](#not-run-031-parity)).

**Performance at 20, 100 and 250 recruits.** Recruits with their own AI in a walled arena, bridged and as the
control in a batch of its own; the mean, median, 95th percentile and maximum server tick over 300 ticks after a
120-tick warm-up, in the `-PwithRecruits` run:

| Recruits | Bridged mean / median / p95 / max (ms) | Control mean / median / p95 / max (ms) |
|---|---|---|
| 20 | 0.424 / 0.352 / 0.886 / 4.696 | 0.228 / 0.209 / 0.421 / 0.583 |
| 100 | 2.993 / 2.746 / 5.278 / 8.682 | 0.934 / 0.905 / 1.339 / 3.119 |
| 250 | 9.638 / 9.609 / 13.117 / 24.337 | 2.908 / 2.974 / 3.598 / 13.833 |

A bridged recruit costs more than an unbridged one, and the gap grows faster than the number of recruits. The
profiler run was on the Forge build (see that repository's record): Java Flight Recorder put 2.8% of the server
thread's samples in this mod's own code, and 10.5% in Recruits' own
`RecruitDefendVillageFromPlayerGoal.canUse`, which looks through every villager near each recruit, and each person
is a villager, so its cost grows with recruits times persons. Narrowing that search would need a hook into
Recruits' goal, which this mod does not add; it is recorded in the matrix as the cost of the parity.

**One continuous journey** (`onePersonsWholeJourneyThroughARecruitsLife`): a named adult MCA villager with a gene
set, clothes from MCA's own wardrobe, a personality, bread of their own and hearts with a player is hired through
a noble's hire as a recruit, edited in MCA's own editor while serving (the gene), promoted to a captain by
Recruits' own promotion, unloaded and loaded again (the person first), and sent home; at the end the same UUID,
name, edited gene, clothes, hearts and bread. A server restart and a family link are not inside one GameTest.

**Faction conflict:** above, under Crossfire and factions.

**Two clients editing one character:** in production, below.

**Dimension travel of an enlisted person:** above, under Travel.

### Defects these runs found (0.3.1 parity)

- **A person was re-dressed by MCA when the bridge changed their profession.** MCA re-dresses a villager whose
  profession changes on the server (`VillagerEntityMCA.setVillagerData` calls `randomizeClothes`, outlaws
  excepted, on 7.6 and 7.7 alike), and this mod changes a person's profession for what they serve as: an MCA
  villager enlisted as a guard became `mca:guard`, and MCA put them in a random guard's outfit; a guard's
  profession put back on the slow tick did it again. The person's own clothes were documented as never depending on
  the role. Every such change now goes through `McaBinding.keepingClothes`. The code is the same on both loaders
  (`McaBinding`, `CharacterTransitions`, `GuardProxy` are loader-neutral); the negative control ran on the Forge
  build, where the same suite with that method stubbed out failed exactly the two checks of the change: `nativeRecruitmentKeepsThePerson`
  ("Becoming an MCA guard re-dressed the person: mca:skins/clothing/normal/male/guard/1.png") and
  `aReassertedProfessionKeepsThePersonsClothes` (".../guard/4.png"). The way home's check passed there: MCA draws
  the new outfit from a shared random source, and that draw landed on the one the person already wore (MCA 7.6.20
  has 10 men's outfits for no profession, and 13 neutral ones). The journey test now dresses its villager through
  MCA's own `randomizeClothes`. Guards were affected as well as recruits and workers.
- **The documentation promised MCA's Trade button.** MCA shows Trade only where its `trader` constraint holds: a
  profession that trades, or offers of the person's own (`canTradeWithProfession`, the same on 7.6.20 and
  7.7.36). No merchant's, noble's or visiting trader's person has either, so MCA shows no Trade button for them, as
  the Forge production run confirms for the merchant (`tradeButton=false`). The documents now say so; the shops open
  from the crouching click and from `/mcamobcompat character trade`.
- **Nameplates under the MCA appearance are MCA's.** MCA's renderer shows a villager's name by its own
  `showNameTags` setting and name-tag distance, whatever vanilla's always-shown flag says, so `showNameTag` changes
  what a character drawn natively shows, not one drawn as its MCA person. The documents say so.

### Failures seen, and what they were (0.3.1 parity)

In the final runs:

- None: every required test passed in every final run.

Before the restart, from the notes taken then:

- **`anEnlistedRecruitTravelsWithItsPerson`, once** ("The recruit has not arrived"): the test teleported the recruit
  into a Nether chunk it had only just forced, whose neighbours were still generating while this unthrottled server
  ran the test's ticks out, so the recruit added there was never seen. The test now generates the arrival and waits
  for it to tick before the crossing; it passed on Forge throughout.

### Production runtime (0.3.1 parity)

The 0.3.0 and 0.3.1 checks, unchanged, and a parity stage after the native-controls stage, through each client's
own input, as a player would:

- **Nameplates:** each client sees every adopted bowman named for its person, with the nameplate not always shown
  (`showNameTag` off).
- **A mounted recruit:** the horseman brings its own horse; the client draws it as its person, the body taking the
  rider's yaw from the horse's body as vanilla draws a rider (the view's body against `riderBody(horse, head)`).
- **The merchant's stall:** skipped here, with no Villager Workers build; see the Forge record.
- **Two clients editing one character:** both open MCA's editor on the same unowned recruit's person; ProbeOne saves
  first, ProbeTwo saves only after it has seen ProbeOne's save land (the character's appearance revision moves),
  and the server refuses ProbeTwo's save and reopens its editor on ProbeOne's version.
- Each player is then sent back to its own corner, where the next stage looks for its own characters.

| Scenario | Mods | Result |
|---|---|---|
| `two` | dedicated server, two clients: Guard Villagers, Villager Recruits 1.21.1-1.15.2 | 21 PASS, 0 FAIL on the clients and the server: the 0.3.0 and 0.3.1 checks, the nameplates, the mounted view and the shared edit, the shared character at ProbeOne's 0.25; the Recruits adapter active and its three conversion hooks armed; Workers reported unavailable ([runtime/two/](validation/0.3.1-parity/runtime/two/)) |
| `companions` | `two` on NeoForge 21.1.249 with MCA: Crime 0.8.0, Reputation 0.6.2, Quests 1.9.0 and Conversations 1.8.3 | 21 PASS, 0 FAIL; MCA: Quests' quest menu opened from MCA's screen as before; the shared edit as in `two`; each mounted view's body on its horse's (0 degrees), not the actor's own (4.2 and 1.4) ([runtime/companions/](validation/0.3.1-parity/runtime/companions/)) |
| `solo` | single player, the mods of `two` | 9 PASS, 0 FAIL; the parity stage without the shared edit, which needs two players ([runtime/solo/](validation/0.3.1-parity/runtime/solo/)) |
| `guards` | Guard Villagers as the only native mod | 7 PASS, 0 FAIL; the parity stage skips itself without Recruits ([runtime/guards/](validation/0.3.1-parity/runtime/guards/)) |
| `minimal` | MCA and this mod alone | 1 PASS, 0 FAIL ([runtime/minimal/](validation/0.3.1-parity/runtime/minimal/)) |
| `missing` | a client without this mod | refused at login, as it must be: `mcamobcompat:proxy_pair` and `mcamobcompat:proxy_policy` are missing on the client and required by the server ([runtime/missing/](validation/0.3.1-parity/runtime/missing/)) |

### Not run (0.3.1 parity)

- **Villager Workers**: it has no NeoForge 1.21.1 build (Modrinth and CurseForge, checked 2026-11-27), so its adapter
  is unavailable here and its suite and production checks are the Forge build's.
- **Recruits in a real battle**: formations, the siege engineer's siege weapons, ships and a nomad on its camel; the
  horseman is the mounted case checked. Messengers' and scouts' errands.
- **A resident person leaving the world for good**: `leaveHome` before such a person goes is read from the code;
  no test gives that person a home first.
- **The clothes negative control**: run on the Forge build only, on the same loader-neutral code.
- **Hunger, upkeep and morale**: read from the jar, not exercised.
- **A server restart and a family link inside the journey.** Restarts are covered by the 0.3.0 and 0.3.1 records.

## 0.3.1: Pillagers and Wandering Traders

What was run to check 0.3.1 on NeoForge 1.21.1, what it showed, and what was not run. 0.3.1 adds the
vanilla Pillager and Wandering Trader characters; everything else in this build is covered by the
[0.3.0 record](#030-native-characters) below. Every GameTest suite and production scenario of 0.3.0 was
run again on the final 0.3.1 jar, with the new vanilla checks. The Forge 1.20.1 build keeps its own
record in its repository. The logs and screenshots are in [validation/0.3.1/](validation/0.3.1/).

Recorded 2026-11-23 on Linux, Java 21, NeoForge 21.1.248 (21.1.249 for the `companions` scenario, whose
MCA: Reputation needs it), with MCA Reborn 7.7.36-beta.3 and Guard Villagers 2.4.12 (Modrinth
`JyXugpy2`). Villager Recruits and Villager Workers have no NeoForge 1.21.1 build, so their suites and
the Forge build's `guards` mod set do not exist here.

### Summary

| Check | Result | Evidence |
|---|---|---|
| Unit tests (`build` runs `test`) | 130 tests in 27 classes, 0 failures, 2 skipped (the Recruits and Workers jar probes: neither mod has a NeoForge 1.21.1 build to probe) | [unit-tests.txt](validation/0.3.1/unit-tests.txt) |
| Jar gates in `build` | `checkJarContents` clean against the 7-class dotted-name allowlist; `verifyProductionJar` passed | [build.log](validation/0.3.1/build.log) |
| Binding probes | Every MCA member bound, the 0.3.1 ones included (despawn delay, command handler, special-case gift, village space, dialogue requests, question and answer names), in all 5 MCA builds of the fleet (7.7.0 to 7.7.36-beta.3); in each build's own `main.json`, MCA's "stay" is still its adventurers' alone, which `mca.dialogue_answers` relies on | unit tests above |
| GameTests, MCA 7.7.36-beta.3 alone (`-PmcaOnly`) | All 33 tests passed; Guard Villagers not on the classpath | [gametest-mcaonly.log](validation/0.3.1/gametest-mcaonly.log) |
| GameTests, MCA 7.7.36-beta.3 + Guard Villagers + MCA: Crime 0.8.0 (`-PwithCrime`) | All 77 required tests passed (core 40, vanilla 33, Crime 4), and the optional witness test failed as expected | [gametest-default-crime.log](validation/0.3.1/gametest-default-crime.log) |
| GameTests, + SWEM, Icy's 2.0, Alex's (Raguto port), Golems Kill Creepers | All 79 tests passed | [gametest-all-mods.log](validation/0.3.1/gametest-all-mods.log) |
| GameTests, + SWEM 1.6.12 alone | All 76 tests passed | [gametest-swem-only.log](validation/0.3.1/gametest-swem-only.log) |
| GameTests, + Alex's Mobs Continued | All 74 tests passed | [gametest-alex-continued.log](validation/0.3.1/gametest-alex-continued.log) |
| GameTests, + Icy's Better Horses 1.1.6 + MCA: Crime 0.8.0 | All 78 required tests passed, and the optional witness test failed as expected | [gametest-icy116-crime.log](validation/0.3.1/gametest-icy116-crime.log) |
| Production, `two`: dedicated server, two clients, Guard Villagers | Every check passed on both clients and the server, the 0.3.0 checks and the new vanilla ones | [runtime/two/](validation/0.3.1/runtime/two/) |
| Production, `companions`: `two` with MCA: Crime, Reputation, Quests and Conversations | Every check passed on both clients and the server (20 PASS lines, 0 FAIL); MCA: Quests' quest menu and MCA: Conversations' answer opened from MCA's screen; MCA: Crime's menu opened nowhere | [runtime/companions/](validation/0.3.1/runtime/companions/) |
| Production, `solo`, `minimal` and `missing` | Every check passed in `solo` and `minimal`; `missing` was refused at login, as it must be | [runtime/](validation/0.3.1/runtime/) |
| Parity with the Forge build | In step: 220 files, 153 loader-neutral, 67 reviewed pairs | [parity.txt](validation/0.3.1/parity.txt) |

All four MCA hooks, `mca.editor_save`, `mca.villager_command`, `mca.dialogue` (two call sites) and the
new `mca.dialogue_answers` (one), were armed on MCA 7.7.36-beta.3 in every GameTest run; the three
Recruits hooks are reported absent, as there is no Recruits build to hook.

**The artifact:** `build/libs/mcamobcompat-neoforge-0.3.0+1.21.1.jar`, 547,533 bytes, 206 classes. Its
name still says 0.3.0: `mod_version` is raised at release, not by this work.

```
SHA-256 9568af0b05ad8aa2fe46a857353446defd7e51d6d14d36b94c36056d4c501d65
```

Every production run loaded exactly that jar, beside the validation driver
`mcamobcompat-neoforge-0.3.0+1.21.1-runtime-probe.jar` (SHA-256
`cd0c13bcc77f856a78e74a92318a85f6a578568fbf9654749a782036fba3c403`), which is never shipped. Both are
listed in [artifacts.sha256](validation/0.3.1/artifacts.sha256). The GameTests ran the same sources in the
development runtime.

### Commands

As for 0.3.0 (below), plus:

```
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> build runtimeProbeJar
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PmcaOnly
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithCrime -PcrimeJar=<MCACrime_1.21.1>/build/libs/mcacrime-0.8.0.jar
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem -PwithIcy -PwithAlex -PwithGolems
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithAlexContinued
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithIcy116 -PwithCrime -PcrimeJar=<MCACrime_1.21.1>/build/libs/mcacrime-0.8.0.jar
python3 scripts/validation/run_scenario.py <runtime-dir> two|solo|minimal|missing
python3 scripts/validation/run_scenario.py <runtime-dir, NeoForge 21.1.249> companions
python3 scripts/parity.py
```

### The vanilla GameTests

`mcamobcompat_vanilla`, 33 tests in 13 batches on a real server: 17 with placed characters and 16 in the
world. They are the Forge build's tests, with 1.21's own raid rewards.

**Placed characters** (`VanillaCharacterGameTests`):

- **A Pillager's person.** It is isolated, invulnerable, has no home village and wears a raider's
  outfit; the outfits are MCA clothing that MCA's own load-time validation keeps. A Pillager still
  hunts villagers past its own person; a zombie never picks a Pillager through its person; a hostile
  Pillager's click stays its own; its person's dialogue is refused while it is hostile.
- **No potion shows a person.** An effect given to a Pillager's person, renewed, removed and run out
  leaves it invisible at the end of every tick (see [the defects below](#defects-these-runs-found)).
- **A Pillager's end.** Killing one is no assault, and its person dies once, as an outlaw; its despawn
  is a departure, never a death.
- **Switched off.** A switched-off Pillager stays vanilla, gets no person or record, and is still
  claimed by its own adapter, so no other one can take it; a switched-off trader trades on a plain
  click, makes no new person, reports itself suspended through the API, and switching back on resumes
  the same person.
- **A trader's person.** It leaves the trader's offers exactly as they were; a plain click talks and a
  crouching click trades; a visitor's person refuses a home, an order and a ring, and MCA's Trade opens
  the trader's own shop.
- **A trader's end.** Its departure takes its person without a death: a person nobody met leaves no
  record, a person somebody met is archived with their own data; a stale copy of a departed trader is
  removed again and never given a new person.
- **Settlement.** A stranger is refused with nothing changed; an operator's settlement makes the same
  person a visible, vulnerable resident, ends the trader as a role change, frees its llama without
  dropping a lead, journals `SETTLE` to `CLEANED`, reports `RESIDENT` through the API, and a store saved
  before it can never hide the resident again.

**In the world** (`VanillaWorldGameTests`), each in a batch of its own where it changes what is around it:

- **A real raid, and its control.** A bell on a platform above the test makes a village, a player
  carrying Raid Omen (1.21's step after Bad Omen) starts vanilla's own raid (`createOrExtendRaid`), and
  all five Normal waves are fought to the victory. Each wave's Pillagers have their persons 80 ticks after
  the wave spawned, hidden, isolated and homeless; no raider chooses a person as its target and no person
  holds one; the captain, killed first, drops one banner and no Ominous Bottle (1.21's captain loot drops
  one only outside a raid), and the raid names no captain after it; the raid's counts and health are its
  raiders'; the last wave's ravager carries a Pillager; every person dies once, with its Pillager; nobody
  met leaves a record and the store does not grow; the victory gives Hero of the Village. The same raid
  with Pillagers switched off is the control.
- **A real patrol, and its control.** Members spawned through vanilla's own patrol spawner: every member
  patrols, the captain marches and leads, and the captain killed by a player outside any raid drops its
  banner and an Ominous Bottle, 1.21's reward.
- **An outpost captain, and its control.** A captain made as an outpost makes one (a natural spawn's
  captain roll), killed by a player: the banner and an Ominous Bottle, with or without a person.
- **Unload and reload, in either order.** A trader that loads before its person waits a whole grace
  period and more without a second person being made; a person that loads before its Pillager waits,
  never deleted on a timer. Both pairs are the same people, in the same clothes, the shop untouched.
- **A change of dimension.** The trader and the Pillager arrive in the Nether with the same UUIDs, and
  each person follows its own actor, the same person, still hidden.
- **A departure while the person is unloaded.** The departure is recorded at once from the trader's own
  timer and owed to the person; when that person loads it is archived once and taken out of the world,
  never dies, and the trader never gets another person.
- **MCA's own "stay".** Offered on MCA's main menu to a player the visitor's person likes, and to nobody
  else: not a stranger, not for an ordinary villager or a Pillager's person, not while the trader trades
  or is in danger, not with settlement switched off. Chosen with no village around, it gives MCA's own
  "no room" reply. With a house MCA's own building scan accepts, MCA's agreeing answer runs
  `stay_in_village`, which settles the visitor, and MCA gives the new resident its home in that village.
- **A resident's life.** A settled visitor follows a player on MCA's order, takes a lectern and becomes
  a librarian, sleeps in its bed at night, and is married by MCA's wedding ring (this run: followed in 34 ticks,
  took the lectern in 108, slept after 22).
- **Timing, and its controls.** 48 Pillagers or 48 traders with their own AI, bridged and not; see
  [Controls and timing](#controls-and-timing).

### Beside MCA: Crime

`mcamobcompat_crime` runs with `-PwithCrime` and a built NeoForge MCA: Crime 0.8.0. Beside the two 0.3.0
tests (Crime's restraint and sand blindness on a guard's person reach the guard):

- Killing a bridged Pillager is no crime to Crime.
- Striking a visiting trader is an assault on its person to Crime, charged once, to the player.
- *Optional, and failing:* `aRaidersHiddenPersonIsNoWitnessToMcaCrime`. Crime 0.8.0 counts a Pillager's
  hidden person as a witness to a crime it can see: its witnesses are the awake MCA villagers in sight,
  and the person stands where its Pillager stands. Hiding the person from that scan here would mean
  faking blindness or sleep; the fix belongs in Crime's witness filter, and the test turns green when
  Crime has it.

### Controls and timing

Each world test with a control ran in the same run as its control, which had Pillagers or traders
switched off and so plain vanilla. From the final default run (MCA 7.7.36-beta.3 + Guard Villagers + MCA:
Crime, [log](validation/0.3.1/gametest-default-crime.log)):

- **Raid.** Both ran all five waves to the victory, which gave Hero of the Village: each wave's captain
  killed first, dropping one banner and no Ominous Bottle, and the last wave's ravager carrying a
  Pillager. The bridged raid made 22 persons and saw 22 person deaths, one with each Pillager; the control
  made none. Neither changed the store (2,312 records before and after; 2,310 in the control's). The
  waves' compositions differ only by vanilla's own rolls.
- **Patrol.** Both: four members, each led by the captain within about 200 ticks; the captain had
  marched at least its three blocks when the player killed it, which dropped one banner and one Ominous
  Bottle.
- **Outpost captain.** Both: one banner and one Ominous Bottle; only the bridged captain had a person.
- **Timing.** 48 actors of one kind with their own AI; the server's own tick times over 300 ticks, once
  every person existed. One run each, on a shared machine, so read the size, not the digits:

| 48 actors | Persons | Records | Mean tick (ms) | Median | 95th percentile | Max |
|---|---|---|---|---|---|---|
| Pillagers, bridged | 48 | 48 | 0.626 | 0.552 | 1.561 | 2.224 |
| Pillagers, control | 0 | 0 | 0.516 | 0.431 | 1.438 | 2.102 |
| Wandering Traders, bridged | 48 | 48 | 0.815 | 0.687 | 1.537 | 5.878 |
| Wandering Traders, control | 0 | 0 | 0.419 | 0.413 | 0.458 | 0.653 |

  Bridging added 0.11 ms to the mean server tick for 48 Pillagers and 0.40 ms for 48 traders: about 2
  and 8 microseconds per actor per tick. Each bridged run held exactly one person and one record per
  actor.

### Defects these runs found

**The enlistment click and MCA: Crime.** In the `companions` scenario, the crouching click with a sword
that enlists an MCA villager also opened MCA: Crime's armed menu, on both clients
([logs and the screenshot taken then](validation/0.3.1/runtime-companions-crime-menu/)). Crime's 1.21.1
build reads that click's first packet (`EntityInteractSpecific`, which MCA's 1.21.1 line opens its
screen from), and this mod claimed only the second, so both happened. The enlisted guard was still drawn as
its person (its native render replaced, on 52 and 3 frames on the two clients), but the driver counts the
person only with no screen open, so `RECRUIT_DRAWN` failed. The enlistment is now claimed at the first packet on both
loaders (`ConversionGuardHandler.onEntityInteractSpecific`), and
`theEnlistmentGestureIsClaimedAtTheClicksFirstPacket` checks that no listener after this mod's sees a
click that enlists. A plain armed click, Crime's own default gesture, still opens Crime's menu.

**A person shown by a potion.** Found on the Forge build: its bridged raid failed with a Pillager's
person not invisible, beside its ravager-riding Pillager. Vanilla works out a living entity's
invisibility again from its effects in that entity's own tick, after the start of tick where the pair
hides it, and 1.21.1 does the same (`LivingEntity.updateInvisibilityStatus`): every effect arriving on a
person, renewed, removed or running out left its invisible flag cleared until the next tick, here as
there. A person whose effects change is now hidden again at the end of its level's tick
(`GuardProxySync.endOfLevelTick`, from `MobEffectEvent.Added`, `Remove` and `Expired` and
`LevelTickEvent.Post`), and `noPotionShowsAPerson` checks it.

### Failures seen, and what they were

Every run in the summary is on the final jar. Runs of this work before it failed in these ways:

- The `companions` failure above, the enlistment defect.
- The first `missing` run of this round did not start its server: a Forge run on the same machine held
  the port both runtimes use ("FAILED TO BIND TO PORT"). The first `companions` run, during the same Forge
  run, failed too; its logs were overwritten. Both were run again alone.
- The test fixtures changed for the Forge build's failures (the raid keeps the land around its village
  ticking, the settle test first removes MCA villages an earlier run left around its house, the resident
  batch runs at Peaceful) are the same here; on this server none of those failures was seen.
- While porting the first 0.3.1 record: `McaBindingProbeTest` failed on every NeoForge MCA build, since
  the in-flight binding of MCA's `getRawScaleFactor` (a person's vertical scale, for seat height) does
  not exist on MCA's 1.21.1 line, which names the same factor `getRawVerticalScaleFactor`, its bytecode
  unchanged; the binding takes whichever name the build has. And in an earlier production run the
  invisible trader was drawn as its person for one frame: the driver gives the trader its invisibility
  effect just before spawning it, and vanilla sets the invisible flag on the mob's next tick, so every
  client, unmodded included, sees that frame.

On the final jar, before the last changes to the tests:

- **The raid's land, once.** In one `-PmcaOnly` run the bridged raid gave up with "The village's land
  never started ticking" ([log](validation/0.3.1/gametest-raid-land-not-ticking.log)). This server ticks in
  about a millisecond, and NeoForge places each run's tests far from the last run's, where the 169 chunks
  of the raid's land are generated first: the 1,200 ticks the test gave them were about a second. It now
  gives them 20,000 ticks and logs how long the land took (28 to 174 ticks in the runs since).
- The timing test, walled for the Forge build's runs (where one of its Pillagers died in two runs), is
  walled here too; here none had died.

### Production runtime

Five scenarios ran on the final jar and driver: `two`, `solo` (single player), `minimal` (MCA alone) and
`missing` (a client without this mod) on the installer-made NeoForge 21.1.248 server and clients of the
0.3.0 runtime below, and `companions` (`two` with MCA: Crime, Reputation, Quests and Conversations) on a
NeoForge 21.1.249 server and clients made the same way, since MCA: Reputation needs 21.1.249. The 0.3.0
checks ran again wherever they run: enlistment and its client view, the enlisted guard drawn as its
person, a second enlistment refused, the civilian return. In each scenario with a client, for each
player, the driver also spawned a Pillager holding a crossbow charged through its
`CHARGED_PROJECTILES` component, a trader with its caravan and an invisible trader, and checked:

- **Pairs** (`VANILLA_PAIR`): each actor had exactly one MCA person, isolated, temporary to MCA and
  without a home village, in its role's outfit, with an MCA name, and the actor itself unnamed.
- **Drawing** (`WORLD_DRAW`, `VANILLA_NAME`): the Pillager and the visible trader in view were drawn as
  their persons on every frame counted, the native model cancelled; the nameplate was the person's name.
- **The caravan** (`CARAVAN_*`): the trader's two trader llamas, leashed to it as vanilla's own spawner
  leashes them; each client drew the llamas, both led by the trader, and the trader as its person, never
  natively.
- **A crossbow's charge** (`CHARGE_*`): the Pillager charging its crossbow (28 ticks on the server); the
  person view held the same crossbow stack as its hand, and its use ticks stayed within one tick of the
  actor's at every sample.
- **Drinking and invisibility** (`DRINK_*`, `INVISIBLE_CLIENT`): the trader's potion was drawn in its
  person view's hand while it drank; the trader made invisible was drawn natively, so nothing of it
  showed, on every frame.
- **MCA's editor on these characters** (`EDITOR_*`): a Pillager's and a trader's person, each edited in
  MCA's own editor and saved; the server stored the change and its revision, and the clients drew it.
- **MCA's own "stay"** (`STAY_*`): with the trader's person liking the player (20 hearts), MCA's main menu
  offered "stay", first, in MCA's own order; chosen, MCA gave its "no room" answer in the person's own
  voice (there is no village where the driver stands; `probe-stay-reply.png`), the trader stayed a
  visitor with its person hidden, and the answers hook had run. Where MCA opened on its first-meeting
  question, the driver answered it first, as a player would. With MCA: Conversations, where the driver's
  click at the screen's corner did not reach the answer, the driver sends MCA's own answer message, which
  is what MCA's screen sends for a click.

| Scenario | Result |
|---|---|
| `two` | Every check passed on both clients and the server: the 0.3.0 checks (20 PASS lines, 0 FAIL) and every vanilla check above |
| `companions` | Every check passed on both clients and the server (20 PASS lines, 0 FAIL), with every vanilla check above; MCA: Quests' quest menu (`QuestMenuScreen`) and MCA: Conversations' answer opened from MCA's screen, MCA offered its own "stay" with Conversations' answer beside it, and no click opened MCA: Crime's menu |
| `solo` | Every check passed (10 PASS lines, 0 FAIL), and every vanilla check above |
| `minimal` | MCA alone: every vanilla check above except the Guard Villagers world view (`WORLD_DRAW`), which this scenario has no guards for; the trader and the Pillager were drawn as their persons in the caravan and charge checks |
| `missing` | Refused at login, as in 0.3.0: "Channel [mcamobcompat:proxy_pair] failed to connect", and the same for `mcamobcompat:proxy_policy` |

### Not run (0.3.1)

- A generated pillager outpost's own structure spawns; a captain made as an outpost makes one was run,
  beside its control.
- Player reconnects with vanilla characters; chunk unload and reload, and the change of dimension, ran
  as GameTests only.
- A drawn bow and a raised shield in production. They follow from the same mirrored item use as the
  crossbow's charge and the potion drunk, which production observed.
- A long-lived server with many raids and traders over time: each raid and each departure leaves the
  store as it found it, but nothing ran for longer than a run.

## 0.3.0: native characters

What was run to check 0.3.0 on NeoForge 1.21.1, what it showed, and what was not run. The Forge 1.20.1
build of the same release keeps its own record in its repository's `docs/VALIDATION.md`; the two builds
share their unit tests, GameTests, runtime probe and scenario runner. Every third-party jar involved,
with its SHA-256, is in [DEPENDENCIES.json](DEPENDENCIES.json); the per-capability status is in
[NATIVE_CHARACTER_COMPATIBILITY.md](NATIVE_CHARACTER_COMPATIBILITY.md). The logs and screenshots are
in [validation/0.3.0/](validation/0.3.0/). The 0.2.1 record is archived at
[validation/VALIDATION-0.2.1.md](validation/VALIDATION-0.2.1.md).

Recorded 2026-10-20 on Linux, Java 21, NeoForge 21.1.248.

### Summary

| Check | Result | Evidence |
|---|---|---|
| Unit tests (`build` runs `test`) | 106 tests in 24 classes, 0 failures; 2 skipped: the Villager Recruits and Villager Workers binding probes, which have no NeoForge jar to probe | [unit-tests.txt](validation/0.3.0/unit-tests.txt) |
| Jar gates in `build` | `checkJarContents` clean against the 5-class dotted-name allowlist; `verifyProductionJar` passed (Java 21 bytecode, the `[[mixins]]` declaration, hook config optional with no refmap) | [build.log](validation/0.3.0/build.log) |
| Lang keys | `en_us.json` byte-identical to the Forge build's; all 67 keys the code uses are defined, and every defined key is used | the Forge build's `check_mod.txt` |
| Binding probes | MCA binding and editor-hook target (`handleServer`) in all 5 NeoForge MCA builds of the fleet, 7.7.0 to 7.7.36-beta.3 | unit tests above |
| GameTests, MCA 7.7.36-beta.3 + Guard Villagers 2.4.12 | All 39 required tests passed | [gametest-core.log](validation/0.3.0/gametest-core.log) |
| GameTests, core + SWEM, Icy's 2.0, Alex's (Raguto port), Golems Kill Creepers | All 45 required tests passed | [gametest-all-mods.log](validation/0.3.0/gametest-all-mods.log) |
| GameTests, core + SWEM 1.6.12 alone | All 42 required tests passed | [gametest-swem-only.log](validation/0.3.0/gametest-swem-only.log) |
| GameTests, core + Alex's Mobs Continued | All 40 required tests passed | [gametest-alex-continued.log](validation/0.3.0/gametest-alex-continued.log) |
| GameTests, core + Icy's Better Horses 1.1.6 + MCA: Crime 0.8.0 | All 42 required tests passed | [gametest-icy116-crime.log](validation/0.3.0/gametest-icy116-crime.log) |
| Production: dedicated server, two clients | Every check passed on both clients and the server | [runtime/two/](validation/0.3.0/runtime/two/) |
| Production: single player | Every check passed on the integrated server | [runtime/solo/](validation/0.3.0/runtime/solo/) |
| Production: MCA and this mod only | Server and client load and play | [runtime/minimal/](validation/0.3.0/runtime/minimal/) |
| Production: client without this mod | Refused at login: "Channel [mcamobcompat:proxy_pair] failed to connect" | [runtime/missing/](validation/0.3.0/runtime/missing/) |
| Villager Recruits and Villager Workers | **Unavailable**: no NeoForge 1.21.1 build exists (Modrinth, checked 2026-10-20). Both adapters report it at startup and in `characters adapters`; `theNativeAdaptersReportThisPlatformsAvailability` pins it; `-PwithRecruits`/`-PwithWorkers` are refused by the build | [gametest-core.log](validation/0.3.0/gametest-core.log) |
| Parity with the Forge build | In step: 176 files, 114 loader-neutral, 62 reviewed pairs | `python3 scripts/parity.py` |

**The artifact:** `build/libs/mcamobcompat-neoforge-0.3.0+1.21.1.jar`, 382,868 bytes, 150 classes.

```
SHA-256 4ecad2bd9d79b0b090e941025edc2042351f0a269b4b03795d52ed59d441ec36
```

The production runs loaded exactly that jar, and the validation driver beside it,
`mcamobcompat-neoforge-0.3.0+1.21.1-runtime-probe.jar` (SHA-256
`c68c9ecbc633cb9eec0719980a21f4017e755c63a912e095e69f8d11b7929562`), which is built only by
`runtimeProbeJar` and is never shipped.

### Commands

Gradle ran through the workspace's quiet wrapper, which writes the full log to disk.

```
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> build
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem -PwithIcy -PwithAlex -PwithGolems
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithAlexContinued
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithIcy116 -PwithCrime -PcrimeJar=<MCACrime_1.21.1>/build/libs/mcacrime-0.8.0.jar
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runtimeProbeJar
python3 scripts/validation/run_scenario.py <runtime-dir> two|minimal|missing|solo
python3 scripts/parity.py
```

`runGameTestServer` passes only if `run-gametest/logs/latest.log` contains "All N required tests
passed". The server exits cleanly even when mods fail to load, so its exit code proves nothing.

MCA: Crime's NeoForge builds require GeckoLib `[4.8.3,5)`, so the dev pin moved from 4.7.5.1 to 4.8.3,
and `-PwithCrime` now brings GeckoLib along. SWEM and Icy's 1.1.6 passed with it.

### GameTests

The suites are the Forge build's; see its record for what each pins. Here the core namespace runs
39 tests: the 29 of 0.2.1 plus the 10 character tests, among them
`theNativeAdaptersReportThisPlatformsAvailability`, which expects Guard Villagers available and
Villager Recruits and Villager Workers reported unavailable and inactive. The editor test calls MCA's
own NeoForge payload handler, `handleServer`. The `mcamobcompat_recruits` and `mcamobcompat_workers`
suites exist here for parity and are never enabled.

Every run in the summary is on the final code. An earlier run of this work, superseded, failed five
character tests on a bug in the enlistment's statistic credit, fixed before the runs above (see the
Forge record).

### Production runtime

A NeoForge 21.1.248 server and client, each installed by NeoForge's own installer (`--install-server`,
`--install-client`; SHA-1 as published), in disposable directories, with a new flat world. The vanilla
1.21.1 version file came from Mojang's manifest and matched its SHA-1, as did the installed client jar.
Mods on both sides: MCA 7.7.36-beta.3, Guard Villagers 2.4.12, the release jar above and the
runtime-probe jar. Clients ran headless under `gamescope --backend headless` through
`scripts/validation/launch_client.py`, as offline players against a server bound to 127.0.0.1. The
probe is the Forge build's, with NeoForge's events; it skips the Recruits and Workers steps, which have
nothing to act on here.

**Two clients on a dedicated server** (`ProbeOne`, `ProbeTwo`):

- **Pairing and orders.** Each player got a guard and its identity, with 7 hearts added through the API
  and read back from MCA's own villager (`PAIR ... hearts=7`), and Guard Villagers followed, patrolled
  and stopped on MCA's Follow, Stay and Move after the pair's first heartbeat (`MOVEMENT_VERIFIED`).
- **Drawn as MCA people, by MCA 7.7.36's own renderer.** Each client learned its association over
  protocol 2 (`CLIENT_PAIR ... routed=true mcaAppearance=true generation=1`), and its guard was drawn
  as its MCA person in place of Guard Villagers' model (`WORLD_DRAW ... asPerson=60 nativeCancelled=60
  native=0`).
- **MCA's screen and the portrait.** A plain click opened MCA's own interaction screen; in the probe's
  portrait every cancelled render of the hidden identity drew the person (`RENDER_COUNTS
  hiddenPortrait=90 personPortrait=90 guardPortrait=0`).
- **MCA's editor across two clients.** MCA's own editor opened on each guard's person, and the save went
  through MCA's NeoForge payload (`handleServer`), bracketed by the hook. The server applied the gene
  with the person still hidden (`EDITOR_SERVER ... size=0.65000004 revision=1 invisible=true
  noAi=true`), and **each client saw both characters change** (`APPEARANCE ... character=830eb677…
  ... to=1/0.65000004` on both clients).
- **Native controls, enlistment and the way home.** A crouching click opened Guard Villagers'
  `GuardInventoryScreen`. The recruit gesture enlisted a plain MCA adult as a real guard holding the
  sword, hidden and drawn as the person (`RECRUIT_SERVER`, `RECRUIT_CLIENT`, `RECRUIT_DRAWN` PASS).
  A second crouching click, after walking up to the guard, opened its own inventory and enlisted nobody
  (`ALREADY_ENLISTED PASS`). `/mcamobcompat character release`, looking at the guard standing beside
  the player, brought the same person back visible with the guard's sword in their inventory
  (`RELEASE_SERVER`, `RELEASE_CLIENT` PASS). The Recruits steps found nothing to act on, as expected.

**Single player.** A copy of the server's world opened on the client's integrated server, and every
check above passed for `ProbeSolo`.

**MCA and this mod only.** Server and client loaded MCA, this mod and the probe; the client joined and
played (`MINIMAL_CLIENT_READY`, `MINIMAL_PLAYER_JOIN`).

**Client without this mod.** A client with MCA and Guard Villagers but not this mod was refused at
login: "Channel [mcamobcompat:proxy_pair] failed to connect", then disconnected as an incompatible
client.

The probe's own fixes in these runs (an approach before the second click and a clear look for the
release, because an enlisted guard wanders and 1.21.1's entity-interaction reach is short) are
described in the Forge record; none was a fault in this mod. Earlier, superseded runs here showed both
problems before those fixes.

### Not run

- The items in the Forge record's "Not run" list that apply here: performance profiling; native combat
  against unbridged controls; one continuous acceptance journey; two clients editing one character at
  once; MCA breeding between two characters' persons; resource and renderer reloads; dimension travel
  by an enlisted person; the sibling addons with a client; Genetic Animals, DragN's Livestock Overhaul
  and internet authentication.

### Unavailable

- **Villager Recruits and Villager Workers.** No NeoForge 1.21.1 build of either exists, so their
  adapters, hooks, transitions and GameTest suites are unavailable on this platform. Their code and
  configuration keys exist here unchanged, in parity with the Forge build, and report the
  unavailability instead of claiming support.
