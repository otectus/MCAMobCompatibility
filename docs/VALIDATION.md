# MCA: Mob Compatibility 0.3.1 and 0.3.0 (Forge 1.20.1): validation record

## 0.3.1: Villager Recruits and Villager Workers at Guard Villagers' parity

What was run to check the parity work on Forge 1.20.1, what it showed, and what was not run: Villager
Recruits' recruits and Villager Workers' workers brought to everything this mod gives a Guard Villagers guard
(the [parity matrix](NATIVE_CHARACTER_COMPATIBILITY.md#parity-with-guard-villagers-031)). The Pillager and
Wandering Trader record below still holds; every GameTest suite and production scenario was run again on the
final code. The logs and screenshots are in [validation/0.3.1-parity/](validation/0.3.1-parity/).

Recorded 2026-11-27 on Linux, Java 17, Forge 1.20.1-47.4.10, with MCA Reborn 7.6.20 (production and GameTests)
and 7.7.1-alpha.2 (GameTests), Villager Recruits 1.15.2, Villager Workers 2.1.0 (2.0.3 probed as well) and
Guard Villagers 1.20.1-1.6.19.

The machine restarted at 16:38 that day and cleared `/tmp`, which held the logs of the GameTest runs made
before then; their failures, and what came of each, are under [Failures seen](#failures-seen-and-what-they-were-031-parity)
from the notes taken at the time. Every result in the summary is from a run after the restart, on the final
code, and its log is in the repository.

### Summary (0.3.1 parity)

| Check | Result | Evidence |
|---|---|---|
| Unit tests (`test --rerun`) | 142 tests in 29 classes, 0 failures, 0 skipped | [unit-tests.txt](validation/0.3.1-parity/unit-tests.txt) |
| Jar gates (`checkJarContents`, `verifyReobfJar`, `verifyProductionJar`, rerun on the final jar) | `checkJarContents` clean against the 7-class dotted-name allowlist; `verifyReobfJar` (79 classes carry SRG names); `verifyProductionJar` passed; the jar byte-identical to the one the production runs loaded (SHA-256 below) | [build-checks.log](validation/0.3.1-parity/build-checks.log) |
| Resource check (`check_mod.py`) | 0 errors, 0 warnings, 0 notes; every one of the 104 message keys the code uses is translated | [check_mod.txt](validation/0.3.1-parity/check_mod.txt) |
| Binding probes (unit tests above) | Every MCA member bound in all 6 MCA builds of the fleet; every Recruits member, the 0.3.1 ones included (stance, ranged fire, the one it protects, the despawn timer), and every hook target in Recruits 1.15.2; every Workers member in both 2.0.3 and 2.1.0, each in a class loader of its own | unit tests above |
| GameTests, MCA 7.6.20 alone (`-PmcaOnly`), fresh world | 1 required test(s) failed: `manybridgedpillagerscostlittleticktime` ([below](#failures-seen-and-what-they-were-031-parity)) | [gametest-forge-mcaonly.log](validation/0.3.1-parity/gametest-forge-mcaonly.log) |
| GameTests, the same, rerun on the world the last run left | 1 required test(s) failed: `thesametraderswithoutthebridgearethecontrol` ([below](#failures-seen-and-what-they-were-031-parity)) | [gametest-forge-mcaonly-rerun.log](validation/0.3.1-parity/gametest-forge-mcaonly-rerun.log) |
| GameTests, MCA 7.6.20 + Guard Villagers | All 74 required tests passed | [gametest-forge-default.log](validation/0.3.1-parity/gametest-forge-default.log) |
| GameTests, MCA 7.6.20 + Guard Villagers + Recruits + Workers (`-PwithRecruits -PwithWorkers`), fresh world | 1 required test(s) failed: `thesametraderswithoutthebridgearethecontrol` ([below](#failures-seen-and-what-they-were-031-parity)) | [gametest-forge-recruits-workers-mca76.log](validation/0.3.1-parity/gametest-forge-recruits-workers-mca76.log) |
| GameTests, the same, rerun, with the two test fixes below | All 110 required tests passed | [gametest-forge-recruits-workers-mca76-rerun.log](validation/0.3.1-parity/gametest-forge-recruits-workers-mca76-rerun.log) |
| GameTests, MCA 7.7.1-alpha.2, the same (`-PmcaDev77 -PwithRecruits -PwithWorkers`), fresh world | 4 required test(s) failed: `arecruitdefendsanmcavillageronitsownterms`, `onepersonswholejourneythrougharecruitslife`, `thesametraderswithoutthebridgearethecontrol`, `twohundredfiftyunbridgedrecruitsarethecontrol` ([below](#failures-seen-and-what-they-were-031-parity)) | [gametest-forge-recruits-workers-mca77.log](validation/0.3.1-parity/gametest-forge-recruits-workers-mca77.log) |
| GameTests, the same, rerun, with the two test fixes below | All 110 required tests passed | [gametest-forge-recruits-workers-mca77-rerun.log](validation/0.3.1-parity/gametest-forge-recruits-workers-mca77-rerun.log) |
| GameTests, MCA 7.6.20 + Guard Villagers + Recruits + MCA: Crime 0.8.0 (`-PwithCrime -PwithRecruits`), fresh world (the optional witness test failed, as expected, in both Crime runs) | 3 required test(s) failed: `ahundredbridgedrecruitscostlittleticktime`, `asettledresidentlivesanordinarymcalife`, `twohundredfiftybridgedrecruitscostlittleticktime` ([below](#failures-seen-and-what-they-were-031-parity)) | [gametest-forge-crime-recruits.log](validation/0.3.1-parity/gametest-forge-crime-recruits.log) |
| GameTests, the same, rerun | All 109 required tests passed | [gametest-forge-crime-recruits-rerun.log](validation/0.3.1-parity/gametest-forge-crime-recruits-rerun.log) |
| GameTests, + SWEM, Alex's, Golems Kill Creepers, Recruits, Workers, fresh world | 1 required test(s) failed: `ahundredunbridgedrecruitsarethecontrol` ([below](#failures-seen-and-what-they-were-031-parity)) | [gametest-forge-all-mods-but-icy.log](validation/0.3.1-parity/gametest-forge-all-mods-but-icy.log) |
| The clothes negative control: the default suite with `keepingClothes` stubbed out | Exactly the two checks of the change failed ([Defects](#defects-these-runs-found-031-parity)) | [gametest-negative-control-clothes.log](validation/0.3.1-parity/gametest-negative-control-clothes.log), [the stub](validation/0.3.1-parity/negative-control-clothes.diff) |
| Production, `two` and `companions` | Every check passed on both clients and the server, 25 PASS lines each, 0 FAIL: the 0.3.0 and 0.3.1 checks and the new parity stage (nameplates, a mounted recruit, a merchant's stall, two clients editing one character) | [runtime/two/](validation/0.3.1-parity/runtime/two/), [runtime/companions/](validation/0.3.1-parity/runtime/companions/) |
| Production, `solo`, `guards`, `minimal` and `missing` | Every check passed in `solo`, `guards` and `minimal`; `missing` was refused at login, as it must be | [runtime/](validation/0.3.1-parity/runtime/) |
| Parity with the NeoForge build | In step: 231 files, 158 loader-neutral, 73 recorded pairs | [parity.txt](validation/0.3.1-parity/parity.txt) |
| Upstream, checked on Modrinth and CurseForge on 2026-11-27 | Villager Recruits 1.15.2 is the newest build on both loaders (its NeoForge 1.21.1 build, 2026-11-04, is new); Villager Workers 2.1.0 (2026-11-04) is the newest, for Forge 1.20.1 only. The dev runtime moved to Workers 2.1.0, and the binding is probed against 2.0.3 and 2.1.0 | [NATIVE_CHARACTER_COMPATIBILITY.md](NATIVE_CHARACTER_COMPATIBILITY.md#tested-artifacts) |

**The artifact:** `build/libs/mcamobcompat-forge-0.3.0+1.20.1.jar`, 568,677 bytes, SHA-256
`1e69acdf3cee273f9174adeda2bd6be3faf37714b1c10d44ea9106e7ba8e7e34`, the jar every production run here loaded, beside the validation driver
`mcamobcompat-forge-0.3.0+1.20.1-runtime-probe.jar` (SHA-256 `f7bc07cb5c73d75542c8503a7899bebb0bcef31acd1bbca932f95828a9b2ce48`), which is never shipped. Its name
still says 0.3.0: `mod_version` is raised at release, not by this work.

### Commands (0.3.1 parity)

As for 0.3.1 and 0.3.0 (below), plus:

```
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PmcaDev77 -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithCrime -PcrimeJar=<MCACrime>/build/libs/mcacrime-0.8.0.jar -PwithRecruits
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem -PwithAlex -PwithGolems -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> checkJarContents --rerun verifyReobfJar --rerun verifyProductionJar --rerun test --rerun
python3 scripts/validation/run_scenario.py <runtime-dir> two|guards|solo|minimal|missing|companions
python3 scripts/parity.py --write && python3 scripts/parity.py
```

Each first run started from a fresh `run-gametest/world`, because a long-lived one, reused by runs with other mod
sets, kept a test chunk from ever ticking ([Failures seen](#failures-seen-and-what-they-were-031-parity)); each rerun
reused the world the run before it had left.

### The new GameTests

Twenty-nine: fourteen and nine in two new Recruits suites (`RecruitsParityGameTests`, `RecruitsWorldGameTests`,
which run with `-PwithRecruits` or with `-PwithWorkers`, which brings Recruits along), four in the Workers suite, one
with MCA: Crime beside Recruits (`CrimeRecruitsGameTests`) and one in the core suite; and new checks in four
existing tests. Each checks a row of the matrix:

- **Village defence** (`aRecruitDefendsAnMcaVillagerOnItsOwnTerms`): a mob targeting an MCA villager sends an idle
  recruit on the neutral or aggressive stance, and not one on the passive or raid stance, one holding fire, or a
  noble, and never at its own owner.
- **Friendly fire** (`theFriendlyFireVetoIsTheServersChoice`): off by default, a recruit may take an MCA villager as
  its target as Recruits ships it; on, that is vetoed, except on raid stance or in defence of the recruit, its
  owner or the one it protects.
- **MCA: Crime** (`aRestrainedRecruitIsHeldThroughItsOwnHold`, `aRestrainedWorkerGoesBackToWork`,
  `aLawEnforcementRecruitPursuesAWantedPlayer`, and with MCA: Crime 0.8.0 loaded,
  `aRestrainedRecruitIsHeldAndGetsItsOrderBack`): a restrained person's recruit or worker is put on Recruits' own
  hold and given its order back; with `lawEnforcement` on, a target an add-on set on a recruit's person reaches the
  recruit, and not with it off, nor for a passive or hold-fire recruit, nor at a player of its faction.
- **Nameplates** (`aRecruitsNameplateFollowsItsOwnOption`, `aRecruitsNameplateStaysHiddenByDefault`,
  `aWorkersNameplateStaysHiddenByDefault`).
- **Patrols** (`aPatrolMemberIsAVisitorUntilHired`, `aDespawnedPatrolMemberLeavesNoTraceUnlessSomebodyKnewThem`,
  `aDiscardedEnlistedRecruitSendsThePersonHome`): an unowned recruit with Recruits' despawn timer running is a
  visitor with MCA's temporary mark and no home, until Recruits' own hire disarms the timer; Recruits' own despawn
  check, run as Recruits runs it, is a departure, never a death: a person nobody met leaves no record, one
  somebody knew is archived as `despawn`; an enlisted person whose recruit is discarded comes home.
- **Classification and API** (`aRecruitIsAHumanoidNpcAndNeverAGuard`, `everyWorkerIsClaimedOnceAndNothingElseIs`,
  `aRecruitsClickIsOfferedToTheAddonSuite`, `aRecruitsNewPersonIsAnnounced`): every entity type each mod
  registers, read from the game's registry (Recruits 1.15.2: twelve types, every one a recruit; Workers 2.1.0: eleven jobs, and eleven work-area markers and the fishing bobber, none of them a character), is claimed by its own adapter, is a humanoid NPC and
  never a guard, and nothing else of theirs is claimed; a recruit's plain click is offered as
  `CharacterInteractEvent` naming its adapter and never as `GuardInteractEvent`; its new person is announced once
  as `CharacterIdentityCreatedEvent`.
- **Workers** (`aWorkerIsDefendedAsAVillagerAndNeverDefends`, `aMerchantsCustomersReachItsStall`): a mob targeting a
  worker sends a recruit to its defence, and no worker is ever sent; a merchant's customer reaches its stall with a
  crouching click, MCA's Trade command and `character trade`, and its owner's crouching click is still Recruits'
  management.
- **Crossfire and factions** (`aStrayArrowSparesAVillagerAndFactionsAtWarStillFight`): a recruit's stray arrow
  passes through an MCA villager; between two Recruits factions at war a hit lands and is not relayed to MCA as an
  assault on the person, and between allied factions it is cancelled.
- **Travel** (`anEnlistedRecruitTravelsWithItsPerson`): an enlisted person's recruit crosses into the Nether, its
  person follows, still the same, still hidden, the record unchanged, and comes home there.
- **The world** (`RecruitsWorldGameTests`): the combat and timing comparisons and the journey below.
- **Clothes** (`nativeRecruitmentKeepsThePerson` and `civilianReturnKeepsThePersonAndTheirPossessions`, which now
  check clothes, and `aReassertedProfessionKeepsThePersonsClothes`): see [Defects](#defects-these-runs-found-031-parity).

### The validations the parity plan asked for

**Native combat against unbridged controls.** Four recruits with their own AI against four zombies on Normal, in
a walled arena, once with their persons and once as the control with recruits and workers switched off
(`recruits_combat`, `recruits_combat_control`, each in a batch of its own). Every run with Recruits:

| Run | Bridged | Control |
|---|---|---|
| `forge-recruits-workers-mca76` | won in 409 ticks, 2 of 4 standing | won in 176 ticks, 4 of 4 standing |
| `forge-recruits-workers-mca76-rerun` | won in 167 ticks, 4 of 4 standing | won in 162 ticks, 4 of 4 standing |
| `forge-recruits-workers-mca77` | won in 171 ticks, 4 of 4 standing | won in 136 ticks, 4 of 4 standing |
| `forge-recruits-workers-mca77-rerun` | won in 153 ticks, 4 of 4 standing | won in 159 ticks, 4 of 4 standing |
| `forge-crime-recruits` | won in 155 ticks, 4 of 4 standing | won in 161 ticks, 4 of 4 standing |
| `forge-crime-recruits-rerun` | won in 157 ticks, 4 of 4 standing | won in 181 ticks, 4 of 4 standing |
| `forge-all-mods-but-icy` | won in 153 ticks, 4 of 4 standing | won in 159 ticks, 4 of 4 standing |

The bridged recruits win as the unbridged ones do, every recruit with its person throughout. GameTests check the
outcome, not the formation: Recruits' formations, ranged and mounted combat in a real battle, and Workers' job
output were not compared ([Not run](#not-run-031-parity)).

**Performance at 20, 100 and 250 recruits.** Recruits with their own AI in a walled arena, bridged and as the
control in a batch of its own; the mean, median, 95th percentile and maximum server tick over 300 ticks after a
120-tick warm-up, in the rerun of the `-PwithRecruits -PwithWorkers` run on MCA 7.6.20, in which every timing test
kept all its actors:

| Recruits | Bridged mean / median / p95 / max (ms) | Control mean / median / p95 / max (ms) |
|---|---|---|
| 20 | 1.144 / 1.094 / 1.591 / 9.994 | 1.005 / 0.945 / 1.071 / 11.186 |
| 100 | 4.198 / 4.003 / 6.618 / 14.879 | 2.887 / 2.721 / 3.847 / 6.374 |
| 250 | 18.120 / 18.088 / 20.668 / 41.218 | 5.219 / 5.206 / 6.395 / 15.978 |

A bridged recruit costs more than an unbridged one, and the gap grows faster than the number of recruits. Java
Flight Recorder on an earlier run of the same suite, before the final changes
([summary](validation/0.3.1-parity/profile-jfr-summary.txt), [that run's log](validation/0.3.1-parity/gametest-profile-first-run.log)),
put 2.8% of the server thread's samples in this mod's own code, and 10.5% in Recruits' own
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
  the role. Every such change now goes through `McaBinding.keepingClothes`. A negative control, the same suite
  with that method stubbed out, failed exactly the two checks of the change
  ([log](validation/0.3.1-parity/gametest-negative-control-clothes.log)): `nativeRecruitmentKeepsThePerson`
  ("Becoming an MCA guard re-dressed the person: mca:skins/clothing/normal/male/guard/1.png") and
  `aReassertedProfessionKeepsThePersonsClothes` (".../guard/4.png"). The way home's check passed there: MCA draws
  the new outfit from a shared random source, and that draw landed on the one the person already wore (MCA 7.6.20
  has 10 men's outfits for no profession, and 13 neutral ones). The journey test first showed it on MCA 7.7, where
  its invented clothing id was also unknown to MCA's editor; it now dresses its villager through MCA's own
  `randomizeClothes`. Guards were affected as well as recruits and workers.
- **The documentation promised MCA's Trade button.** MCA shows Trade only where its `trader` constraint holds: a
  profession that trades, or offers of the person's own (`canTradeWithProfession`, the same on 7.6.20 and
  7.7.36). No merchant's, noble's or visiting trader's person has either, so MCA shows no Trade button for them, as
  the production run confirms for the merchant (`tradeButton=false`). The documents now say so; the shops open
  from the crouching click and from `/mcamobcompat character trade`.
- **Nameplates under the MCA appearance are MCA's.** MCA's renderer shows a villager's name by its own
  `showNameTags` setting and name-tag distance, whatever vanilla's always-shown flag says, so `showNameTag` changes
  what a character drawn natively shows, not one drawn as its MCA person. The documents say so.

### Failures seen, and what they were (0.3.1 parity)

In the final runs:

- **The timing arenas lose actors on this GameTest server, bridged and control alike (open).** Eight failures in six
  runs, all in timing tests: `manyBridgedPillagersCostLittleTickTime`, `theSameTradersWithoutTheBridgeAreTheControl`
  (three times), `twoHundredFiftyUnbridgedRecruitsAreTheControl`, `aHundredUnbridgedRecruitsAreTheControl`,
  `twoHundredFiftyBridgedRecruitsCostLittleTickTime` and `aHundredBridgedRecruitsCostLittleTickTime`. Five are in an
  unbridged control, with no person anywhere, so the bridge is not what loses them. NeoForge ran the same tests five
  times without losing one actor. The vanilla tests' messages say how: a mob dead of suffocation (`inWall`) at tick
  234 (traders, 20 health) or 274 (Pillagers, 24), which is how long suffocating from the first tick takes, once a
  trader dead of a fall from the height of the arena's wall top; and the relative positions they print, (-1, -3),
  (-1, -5), (-3, -11), (-3, -13), are the arena's spawn grid of odd coordinates mirrored, as a test placed rotated
  by 180 degrees prints a position it does not rotate back. So these mobs most likely died where they were spawned,
  inside the arena; why their spawn spot was solid, or how one got onto the wall, was not found. The same Pillager
  death, at the same tick 274, came in the negative-control run, and the 0.3.1 record saw it twice. The timing
  figures above come from the MCA 7.6.20 rerun, in which every timing test kept all its actors.
- **`aSettledResidentLivesAnOrdinaryMcaLife`, once** ("The resident took no workplace"), in the first Crime run, as
  once under the profiler before the restart; it passed in its rerun and in every other run.
- **Two of this work's own tests, on MCA 7.7, fixed.** `aRecruitDefendsAnMcaVillagerOnItsOwnTerms` checked that no
  recruit held any target after a player's hit, and one held a target of its own: natural spawning is on, and a recruit
  has its own AI. This mod's alert did not fire: it runs inside the hit and skips players while
  `retaliateAgainstPlayers` is off. The test now starts from idle recruits and asks whether anyone was sent at that
  player. In `onePersonsWholeJourneyThroughARecruitsLife` the captain, which has its own AI, had walked out of reach
  after the reload, and the way home was refused as too far; the player now walks up to it first, as a player would.
  Both passed in the reruns on MCA 7.6.20 and 7.7.1-alpha.2.
- **The combat comparison's outlier.** In the first MCA 7.6.20 run the bridged recruits took 409 ticks and lost two;
  in the six other Forge runs and the three NeoForge runs bridged and control both won, all four standing, within 35
  ticks of each other. One fight a run is a coarse comparison.

Before the restart, from the notes taken then:

- **`killingTheProxyReleasesTheLink`, twice, on the long-lived world.** The killed proxy was dead but never
  removed: it never ticked, and its position was never entity-ticking, in 60 ticks and then in 300. On a fresh
  world it passed; the old world is kept, unused, as `run-gametest/world.persisted-20261127`. The test now waits
  for the removal rather than a fixed tick, as `aRecruitProfessionNeverConvertsAnMcaVillager` and
  `tippedArrowsKeepNativePotionEffects`, which failed the same way in the first runs of the day, now do.
- **`aBurningFuseSendsEvenAGuardRunning`, once, in a Crime run.** Its recorded intermittent (see the 0.3.1 and
  0.3.0 records); its rerun passed.
- **`theSameRaidWithoutTheBridgeIsItsControl`, once.** In the control raid, with Pillagers switched off, a
  vindicator of wave 5 died 74 blocks from the village, 55 blocks below it, outside its raid. Vindicators are never
  characters; it is the control's own intermittent, recorded in the 0.3.1 record, now with its cause of exit.
- **`aSettledResidentLivesAnOrdinaryMcaLife`, once, under the profiler** ("The resident took no workplace"). Not
  seen again.
- **`aWorkerIsDefendedAsAVillagerAndNeverDefends`, once, on MCA 7.7**, before the test cleared the workers' own
  targets: a worker held a target, which the test did not name. A worker is never sent by this mod (its adapter has
  no defender); the test now asks only whether anyone was sent at its wolf, and names what each worker targets.
- **The Crime + Recruits run crashed at start**: the new namespace had no template structure. Added.
- **This work's own early mistakes**, caught by its tests: the shieldman is `recruits:recruit_shieldman` (the tag had
  been changed to Recruits' builder name, `recruit_shield`); a fake player's owner is matched by UUID; an allied
  faction's retaliation after the enemy's hit was correctly self-defence.

### Production runtime (0.3.1 parity)

The 0.3.0 and 0.3.1 checks, unchanged, and a parity stage after the native-controls stage, through each client's
own input, as a player would:

- **Nameplates:** each client sees every adopted bowman and farmer named for its person, with the nameplate not
  always shown (`showNameTag` off).
- **A mounted recruit:** the horseman brings its own horse; the client draws it as its person, the body taking the
  rider's yaw from the horse's body as vanilla draws a rider (the view's body against `riderBody(horse, head)`).
- **The merchant's stall:** a customer's crouching click and `/mcamobcompat character trade` each open Workers'
  `MerchantTradeScreen`, with the server's `MerchantTradeContainer` and the merchant trading; a plain click opens
  MCA's screen, with no Trade button.
- **Two clients editing one character:** both open MCA's editor on the same unowned recruit's person; ProbeOne saves
  first, ProbeTwo saves only after it has seen ProbeOne's save land (the character's appearance revision moves),
  and the server refuses ProbeTwo's save and reopens its editor on ProbeOne's version.
- Each player is then sent back to its own corner, where the next stage looks for its own characters.

| Scenario | Mods | Result |
|---|---|---|
| `two` | dedicated server, two clients: Guard Villagers, Villager Recruits 1.15.2, Villager Workers 2.1.0 | 25 PASS, 0 FAIL on the clients and the server: the 0.3.0 and 0.3.1 checks, eight nameplates, the mounted view and the shared edit; both clients' stalls opened by crouch and by command, MCA's screen with no Trade button; the shared character at ProbeOne's 0.25, revision 1 ([runtime/two/](validation/0.3.1-parity/runtime/two/)) |
| `companions` | `two` with MCA: Crime 0.8.0, Reputation 0.6.2, Quests 1.9.0 and Conversations 1.8.3 | 25 PASS, 0 FAIL; MCA: Quests' quest menu opened from MCA's screen as before; the shared edit and the stall as in `two`; each mounted view's body on its horse's (1.4 and 2.8 degrees), not the actor's own (0 and 4.2) ([runtime/companions/](validation/0.3.1-parity/runtime/companions/)) |
| `solo` | single player, the mods of `two` | 10 PASS, 0 FAIL; the parity stage without the shared edit, which needs two players ([runtime/solo/](validation/0.3.1-parity/runtime/solo/)) |
| `guards` | Guard Villagers as the only native mod | 7 PASS, 0 FAIL; the parity stage skips itself without Recruits and Workers ([runtime/guards/](validation/0.3.1-parity/runtime/guards/)) |
| `minimal` | MCA and this mod alone | 1 PASS, 0 FAIL ([runtime/minimal/](validation/0.3.1-parity/runtime/minimal/)) |
| `missing` | a client without this mod | refused at login, as it must be: `mcamobcompat:proxy_pair` rejected, mismatched mod list ([runtime/missing/](validation/0.3.1-parity/runtime/missing/)) |

Two earlier `two` runs on the same jar failed, both from the probe, not the jar: the first left each player beside
its merchant, so the next stage edited the nearest Pillager and trader, which could be the other player's; the
second closed its own shared editors, as the probe's guard against MCA's first-join screens closes any editor
outside its own stages. Each player is now sent home, and the guard spares the parity stage. Of the second run only
the summary survives ([two-earlier-run-summary.txt](validation/0.3.1-parity/runtime/two-earlier-run-summary.txt)):
its mounted views' bodies followed their horses' (4.2 and 0 degrees) and not the actors' own (1.4 and 2.8).

### Not run (0.3.1 parity)

- **Workers' work against unbridged workers**: collection, deposits, couriers, building, a merchant's sales. The
  GameTests check orders, states and screens, not output.
- **Recruits in a real battle**: formations, the siege engineer's siege weapons, ships (Recruits' small-ships
  compatibility) and a nomad on its camel; the horseman is the mounted case checked. Messengers' and scouts'
  errands.
- **A resident person leaving the world for good**: `leaveHome` before such a person goes is read from the code;
  no test gives that person a home first.
- **MCA's Trade button for a visiting trader's person**: read from MCA's constraint (the same as the merchant's,
  confirmed in production), not drawn.
- **Hunger, upkeep and morale**: read from the jar (they stay Recruits' own, on the actor), not exercised.
- **A server restart and a family link inside the journey.** Restarts are covered by the 0.3.0 and 0.3.1 records.
- **Icy's Better Horses on this build**, as in the 0.3.1 record: its pinned build no longer resolves.
- **The open item**: the Pillager timing test ([above](#failures-seen-and-what-they-were-031-parity)).

## 0.3.1: Pillagers and Wandering Traders

What was run to check 0.3.1 on Forge 1.20.1, what it showed, and what was not run. 0.3.1 adds the
vanilla Pillager and Wandering Trader characters; everything else in this build is covered by the
[0.3.0 record](#030-native-characters) below. Every GameTest suite and production scenario of 0.3.0 was
run again on the final 0.3.1 jar, with the new vanilla checks, except Icy's Better Horses' suite, whose
pinned build no longer resolves ([Not run](#not-run-031)). The NeoForge 1.21.1 build keeps its own
record in its repository. The logs and screenshots are in [validation/0.3.1/](validation/0.3.1/).

Recorded 2026-11-23 on Linux, Java 17, Forge 1.20.1-47.4.10, with MCA Reborn 7.6.20 (production and
GameTests) and 7.7.1-alpha.2 (GameTests).

### Summary

| Check | Result | Evidence |
|---|---|---|
| Unit tests (`build` runs `test`) | 130 tests in 27 classes, 0 failures, 0 skipped | [unit-tests.txt](validation/0.3.1/unit-tests.txt) |
| Jar gates in `build` | `checkJarContents` clean against the 7-class dotted-name allowlist; `verifyReobfJar` (76 classes carry SRG names); `verifyProductionJar` passed | [build.log](validation/0.3.1/build.log) |
| Resource check (`check_mod.py`) | 0 errors, 0 warnings, 0 notes | [check_mod.txt](validation/0.3.1/check_mod.txt) |
| Binding probes | Every MCA member bound, the 0.3.1 ones included (despawn delay, command handler, special-case gift, village space, dialogue requests, question and answer names), in all 6 MCA builds of the fleet; in each build's own `main.json`, MCA's "stay" is still its adventurers' alone, which `mca.dialogue_answers` relies on | unit tests above |
| GameTests, MCA 7.6.20 alone (`-PmcaOnly`) | All 33 tests passed; Guard Villagers not on the classpath | [gametest-mcaonly-mca76.log](validation/0.3.1/gametest-mcaonly-mca76.log) |
| GameTests, MCA 7.6.20 + Guard Villagers | All 73 tests passed (core 40, vanilla 33) | [gametest-default-mca76.log](validation/0.3.1/gametest-default-mca76.log) |
| GameTests, MCA 7.7.1-alpha.2 + Guard Villagers (`-PmcaDev77`) | All 73 tests passed | [gametest-default-mca77.log](validation/0.3.1/gametest-default-mca77.log) |
| GameTests, + Recruits + Workers (`-PwithWorkers`) | 81 of 82 passed; the failure is `aRecruitProfessionNeverConvertsAnMcaVillager`, a 0.3.0 test whose chunk had not started ticking ([below](#failures-seen-and-what-they-were)) | [gametest-recruits-workers-mca76.log](validation/0.3.1/gametest-recruits-workers-mca76.log) |
| GameTests, + MCA: Crime 0.8.0 (`-PwithCrime`) | 76 of 77 required passed, and the optional witness test failed as expected; the required failure is `tippedArrowsKeepNativePotionEffects`, a 0.3.0 test whose chunk had not started ticking ([below](#failures-seen-and-what-they-were)) | [gametest-crime-mca76.log](validation/0.3.1/gametest-crime-mca76.log) |
| GameTests, MCA 7.7.1-alpha.2 + Recruits + Workers (`-PmcaDev77`) | 81 of 82 passed; the failure is `aRecruitProfessionNeverConvertsAnMcaVillager` again | [gametest-recruits-workers-mca77.log](validation/0.3.1/gametest-recruits-workers-mca77.log) |
| GameTests, + SWEM, Alex's, Golems Kill Creepers, Recruits, Workers | 85 of 87 passed; the failures are the same two 0.3.0 tests whose chunk had not started ticking ([below](#failures-seen-and-what-they-were)) | [gametest-all-mods-but-icy.log](validation/0.3.1/gametest-all-mods-but-icy.log) |
| Production, `two`: dedicated server, two clients, Guard Villagers + Recruits + Workers | Every check passed on both clients and the server, the 0.3.0 checks and the new vanilla ones | [runtime/two/](validation/0.3.1/runtime/two/) |
| Production, `companions`: `two` with MCA: Crime 0.8.0, Reputation 0.6.2, Quests 1.9.0 and Conversations 1.8.3 | In its second run, every check passed on both clients and the server (20 PASS lines, 0 FAIL); MCA: Quests' quest menu and MCA: Conversations' answer opened from MCA's screen; MCA: Crime's menu opened nowhere. Its first run missed one check on both clients ([below](#failures-seen-and-what-they-were)) | [runtime/companions/](validation/0.3.1/runtime/companions/) |
| Production, `solo`, `guards`, `minimal` and `missing` | Every check passed in `solo`, `guards` and `minimal`; `missing` was refused at login, as it must be | [runtime/](validation/0.3.1/runtime/) |
| Parity with the NeoForge build | In step: 220 files, 153 loader-neutral, 67 reviewed pairs | [parity.txt](validation/0.3.1/parity.txt) |

All four MCA hooks, `mca.editor_save`, `mca.villager_command`, `mca.dialogue` (two call sites) and the
new `mca.dialogue_answers` (one), were armed on MCA 7.6.20 and 7.7.1-alpha.2 in every GameTest run; the
three Recruits hooks were armed in the runs with Recruits and reported absent in the others.

**The artifact:** `build/libs/mcamobcompat-forge-0.3.0+1.20.1.jar`, 550,444 bytes, 206 classes. Its
name still says 0.3.0: `mod_version` is raised at release, not by this work.

```
SHA-256 851da5f6c04b5df68a2ac195fcfc285c255f8cfa4a0b7c00238b0be5f2c00fc4
```

Every production run loaded exactly that jar, beside the validation driver
`mcamobcompat-forge-0.3.0+1.20.1-runtime-probe.jar` (SHA-256
`6ce5b73994e1486b6127afeca31df23b6993b9ef2cddf3e219870ac70cc44b47`), which is never shipped. Both are
listed in [artifacts.sha256](validation/0.3.1/artifacts.sha256). The GameTests ran the same sources in the
development runtime.

### Commands

As for 0.3.0 (below), plus:

```
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> build runtimeProbeJar
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PmcaOnly
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PmcaDev77
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithCrime -PcrimeJar=<MCACrime>/build/libs/mcacrime-0.8.0.jar
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PmcaDev77 -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem -PwithAlex -PwithGolems -PwithRecruits -PwithWorkers
python3 scripts/validation/run_scenario.py <runtime-dir> two|companions|solo|guards|minimal|missing
python3 scripts/parity.py
```

### The vanilla GameTests

`mcamobcompat_vanilla`, 33 tests in 13 batches on a real server: 17 with placed characters and 16 in the
world.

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
  carrying Bad Omen starts vanilla's own raid (`createOrExtendRaid`), and all five Normal waves are
  fought to the victory. Each wave's Pillagers have their persons 80 ticks after the wave spawned,
  hidden, isolated and homeless; no raider chooses a person as its target and no person holds one; the
  captain, killed first, drops one banner and the raid names no captain after it; the raid's counts and
  health are its raiders'; the last wave's ravager carries a Pillager; every person dies once, with its
  Pillager; nobody met leaves a record and the store does not grow; the victory gives Hero of the
  Village. The same raid with Pillagers switched off is the control.
- **A real patrol, and its control.** Members spawned through vanilla's own patrol spawner: every member
  patrols, the captain marches and leads, and the captain killed by a player outside any raid gives Bad
  Omen and drops its banner.
- **An outpost captain, and its control.** A captain made as an outpost makes one (a natural spawn's
  captain roll), killed by a player: Bad Omen and the banner, with or without a person.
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
  a librarian, sleeps in its bed at night, and is married by MCA's wedding ring (this run: followed in 36 ticks,
  took the lectern in 124, slept after 261).
- **Timing, and its controls.** 48 Pillagers or 48 traders with their own AI, bridged and not; see
  [Controls and timing](#controls-and-timing).

### Beside MCA: Crime

`mcamobcompat_crime` runs with `-PwithCrime` and a built MCA: Crime 0.8.0. Beside the two 0.3.0 tests
(Crime's restraint and sand blindness on a guard's person reach the guard):

- Killing a bridged Pillager is no crime to Crime.
- Striking a visiting trader is an assault on its person to Crime, charged once, to the player.
- *Optional, and failing:* `aRaidersHiddenPersonIsNoWitnessToMcaCrime`. Crime 0.8.0 counts a Pillager's
  hidden person as a witness to a crime it can see: its witnesses are the awake MCA villagers in sight,
  and the person stands where its Pillager stands. Hiding the person from that scan here would mean
  faking blindness or sleep; the fix belongs in Crime's witness filter, and the test turns green when
  Crime has it.

### Controls and timing

Each world test with a control ran in the same run as its control, which had Pillagers or traders
switched off and so plain vanilla. From the final default run (MCA 7.6.20 + Guard Villagers,
[log](validation/0.3.1/gametest-default-mca76.log)):

- **Raid.** Both ran all five waves to the victory, which gave Hero of the Village: each wave's captain
  killed first, dropping one banner, and the last wave's ravager carrying a Pillager. The bridged raid
  made 22 persons and saw 22 person deaths, one with each Pillager; the control made none. Neither changed
  the store (1,428 records before and after; 1,426 in the control's). The waves' compositions differ only
  by vanilla's own rolls.
- **Patrol.** Both: four members, each led by the captain within about 200 ticks; the captain had
  marched at least its three blocks when the player killed it, which gave Bad Omen and dropped one banner.
- **Outpost captain.** Both: Bad Omen and one banner; only the bridged captain had a person.
- **Timing.** 48 actors of one kind with their own AI; the server's own tick times over 300 ticks, once
  every person existed. One run each, on a shared machine, so read the size, not the digits:

| 48 actors | Persons | Records | Mean tick (ms) | Median | 95th percentile | Max |
|---|---|---|---|---|---|---|
| Pillagers, bridged | 48 | 48 | 1.921 | 1.840 | 2.643 | 3.993 |
| Pillagers, control | 0 | 0 | 1.705 | 1.652 | 1.971 | 9.213 |
| Wandering Traders, bridged | 48 | 48 | 2.331 | 2.164 | 2.740 | 12.155 |
| Wandering Traders, control | 0 | 0 | 1.812 | 1.668 | 2.282 | 11.310 |

  Bridging added 0.22 ms to the mean server tick for 48 Pillagers and 0.52 ms for 48 traders: about 5
  and 11 microseconds per actor per tick. Each bridged run held exactly one person and one record per
  actor.

### Defects these runs found

**A person shown by a potion.** The bridged raid failed twice with a Pillager's person not invisible,
beside its ravager-riding Pillager ([log](validation/0.3.1/gametest-raid-person-shown.log)). Vanilla
works out a living entity's invisibility again from its effects in that entity's own tick, after the
start of tick where the pair hides it: a raid witch's splash reaches the person beside its Pillager,
and every effect arriving, renewed, removed or running out left the person's invisible flag cleared
until the next tick. It held for every bridged actor (an add-on's effect lands on a guard's person by
design); clients drew nothing of it only because they never draw a paired person.
`noPotionShowsAPerson` reproduced it on the old jar ("The person showed 3 ticks in, with
[effect.minecraft.regeneration, Duration: 39]", [log](validation/0.3.1/gametest-potion-before-fix.log)).
A person whose effects change is now hidden again at the end of its level's tick
(`GuardProxySync.endOfLevelTick`, from the loader's effect events).

**The enlistment click and MCA: Crime.** In the NeoForge build's `companions` scenario, the crouching
click with a sword that enlists an MCA villager also opened MCA: Crime's armed menu: Crime's 1.21.1
build reads that click's first packet, which this mod did not claim, while this mod enlisted on its
second. On Forge, Crime's armed menu reads only the second packet, which this mod already claimed, so
nothing showed here. The enlistment is now claimed at the first packet on both loaders
(`ConversionGuardHandler.onEntityInteractSpecific`), and `theEnlistmentGestureIsClaimedAtTheClicksFirstPacket`
checks that no listener after this mod's sees a click that enlists. A plain armed click, Crime's own
default gesture, still opens Crime's menu.

### Failures seen, and what they were

Every run in the summary is on the final jar. Runs of this work before it failed in these ways:

- **The raid, frozen raiders.** "A Pillager of wave 4 has no MCA person 11 ticks after it spawned", and
  the same of waves 3 and 4 in two more runs ([log](validation/0.3.1/gametest-raid-frozen-raider.log)). This GameTest server ticks only
  each test's own 5 × 5 forced chunks: its player list keeps a simulation distance of 0. A wave spawned
  at their edge could walk or be pushed out of them and stand frozen, never living the ticks that give a
  Pillager its person. The raid now keeps the land around its village ticking, out past where any wave spawns
  (within 70 blocks), as a player standing there would.
- **MCA's "stay" settling, no room.** "MCA found no village with room around the house", in two runs
  ([log](validation/0.3.1/gametest-settle-stale-village.log)). MCA adds a house to any village within 64
  blocks of it, and this test world keeps MCA's villages from run to run: the house joined one an earlier
  run had left there, which had no room. The test now first removes any MCA village around its house.
- **The resident did not sleep**, in 1 of 32 runs that reached that step
  ([log](validation/0.3.1/gametest-resident-no-sleep.log)): it had its home and bed and no sleep came in
  900 ticks. The cause was not shown; this world spawns monsters, and its tests stand underground in the
  dark, where one near a villager would keep it from its bed. Its batch now runs at Peaceful, and the
  failure now names the bed, activity, time and any monster near.
- **Two 0.3.0 tests whose chunk had not started ticking.** `aRecruitProfessionNeverConvertsAnMcaVillager`
  and `tippedArrowsKeepNativePotionEffects` check at a fixed tick (20 and 8). The first failed in every
  run of this round with Recruits and Workers, the second in every run with Crime and in the run with
  every other optional mod. Given diagnostics in this work, they showed why: the test's own
  entity had never ticked, its chunk not yet entity-ticking ("villager ticks 0, ticking false",
  [log](validation/0.3.1/gametest-recruit-profession-not-ticking.log); "guard ticks 60, ticking false",
  the 60 being the tick count the test gives it, [log](validation/0.3.1/gametest-tipped-arrow-not-ticking.log)).
  The test world keeps every chunk a test has forced (410 of them by now), and all of them load again
  when the server starts, while the first batches already run; which start ticking first is not ordered.
  Their checks are unchanged.
- **One aim missed in `companions`.** One client's civilian return was refused ("That is not a native
  NPC with an MCA character."): the driver aims at the enlisted guard as it walks, and the command found
  nothing under the crosshair. The next run passed; that run's logs were not kept.
- From the first 0.3.1 record: `aBurningFuseSendsEvenAGuardRunning` failed once
  ([log](validation/0.3.1/gametest-intermittent-creeper-fuse.log)), and three trader tests failed on a
  long-lived `run-gametest/world` whose test chunk never became entity-ticking
  ([log](validation/0.3.1/gametest-mcaonly-long-lived-world.log),
  [instrumented](validation/0.3.1/gametest-mcaonly-long-lived-world-instrumented.log),
  [fresh world](validation/0.3.1/gametest-mcaonly-fresh-world-instrumented.log)); that world is kept,
  unused, as `run-gametest/world.persisted-20261122`.

On the final jar, before the last changes to the tests:

- **The timing run lost a Pillager.** In two of four `-PmcaOnly` runs, one of the 48 bridged Pillagers
  of the timing test died during the run, of a cause the test did not yet record
  ([log](validation/0.3.1/gametest-timing-actor-died.log)); in the other two, and in every larger suite,
  none did. Nothing of this mod's kills an actor. The arena, an open floor underground, open to the world
  past the test's cleared margin, is now walled, the same for the bridged run and its control, and the
  test records how any actor died.
- **The control raid, once.** "A raider of wave 5 left its raid", in the unbridged raid
  ([log](validation/0.3.1/gametest-raid-control-raider-left.log)). The message did not yet say what became
  of the raider; it now does. It did not recur in the 42 raids run since.
- **`companions`, once.** On both clients the check that the enlisted guard is drawn as its person
  counted nothing: in the 40 ticks it counts, neither guard's drawing was replaced by its person's even
  once, and the screenshots taken then show no guard where the click had made it
  ([logs and screenshots](validation/0.3.1/runtime-companions-not-drawn/)). The guards have their own AI
  from their first tick. The rerun passed, each drawn as its person on all 60 frames counted.

### Production runtime

All six scenarios ran on the final jar and driver, on the installer-made Forge 1.20.1-47.4.10 server and
clients of the 0.3.0 runtime below, with MCA 7.6.20: `two`, `companions`, `solo` (single player),
`guards` (Guard Villagers only), `minimal` (MCA alone) and `missing` (a client without this mod). The
0.3.0 checks ran again wherever they run: enlistment and its client view, the enlisted guard drawn as
its person, a second enlistment refused, the civilian return. In each scenario with a client, for each
player, the driver also spawned a Pillager holding a crossbow, a trader with its caravan and an
invisible trader, and checked:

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
| `companions` | Second run: every check passed on both clients and the server (20 PASS lines, 0 FAIL), with every vanilla check above; MCA: Quests' quest menu (`QuestMenuScreen`) and MCA: Conversations' answer opened from MCA's screen, MCA offered its own "stay" with Conversations' answer beside it, and no click opened MCA: Crime's menu. The first run is under [Failures seen](#failures-seen-and-what-they-were) |
| `solo` | Every check passed (10 PASS lines, 0 FAIL), and every vanilla check above |
| `guards` | Every check passed (10 PASS lines, 0 FAIL), and every vanilla check above |
| `minimal` | MCA alone: every vanilla check above except the Guard Villagers world view (`WORLD_DRAW`), which this scenario has no guards for; the trader and the Pillager were drawn as their persons in the caravan and charge checks |
| `missing` | Refused at login, as in 0.3.0: `Channels [mcamobcompat:proxy_pair] rejected their client side version number` |

### Not run (0.3.1)

- Icy's Better Horses' GameTests (`-PwithIcy`). The pinned build, Modrinth version `M2ySgx5C` (1.1.6),
  no longer resolves: Modrinth's API and Maven both answer 404 for it (checked 2026-11-23). The other
  optional mods ran without it.
- A generated pillager outpost's own structure spawns; a captain made as an outpost makes one was run,
  beside its control.
- MCA 7.7 in production: it ran in the GameTests only.
- Player reconnects with vanilla characters; chunk unload and reload, and the change of dimension, ran
  as GameTests only.
- A drawn bow and a raised shield in production. They follow from the same mirrored item use as the
  crossbow's charge and the potion drunk, which production observed.
- A long-lived server with many raids and traders over time: each raid and each departure leaves the
  store as it found it, but nothing ran for longer than a run.

## 0.3.0: native characters

What was run to check 0.3.0 on Forge 1.20.1, what it showed, and what was not run. The NeoForge
1.21.1 build of the same release keeps its own record in its repository's `docs/VALIDATION.md`; the
two builds share their unit tests, GameTests, runtime probe and scenario runner. Every third-party jar
involved, with its SHA-256, is in [DEPENDENCIES.json](DEPENDENCIES.json); the per-capability status
is in [NATIVE_CHARACTER_COMPATIBILITY.md](NATIVE_CHARACTER_COMPATIBILITY.md). The logs and
screenshots are in [validation/0.3.0/](validation/0.3.0/). The 0.2.1 record is archived at
[validation/VALIDATION-0.2.1.md](validation/VALIDATION-0.2.1.md).

Recorded 2026-10-20 on Linux, Java 17, Forge 1.20.1-47.4.10.

### Summary

| Check | Result | Evidence |
|---|---|---|
| Unit tests (`build` runs `test`) | 106 tests in 24 classes, 0 failures, 0 skipped | [unit-tests.txt](validation/0.3.0/unit-tests.txt) |
| Jar gates in `build` | `checkJarContents` clean against the 5-class dotted-name allowlist; `verifyProductionJar` passed (hook config, manifest `MixinConfigs`, no refmap); 59 classes carry SRG names | [build.log](validation/0.3.0/build.log) |
| Resource check (`check_mod.py`) | 0 errors, 0 warnings, 0 notes; all 67 lang keys used and defined | [check_mod.txt](validation/0.3.0/check_mod.txt) |
| Binding probes | MCA binding and editor-hook target in all 6 MCA builds of the fleet; every Recruits and Workers member and hook target in the audited jars | unit tests above |
| GameTests, MCA 7.6.20 + Guard Villagers | All 39 required tests passed | [gametest-core-mca76.log](validation/0.3.0/gametest-core-mca76.log) |
| GameTests, MCA 7.6.20 + Recruits + Workers | All 48 required tests passed | [gametest-recruits-workers-mca76.log](validation/0.3.0/gametest-recruits-workers-mca76.log) |
| GameTests, MCA 7.7.1-alpha.2 + Recruits + Workers | All 48 required tests passed | [gametest-recruits-workers-mca77.log](validation/0.3.0/gametest-recruits-workers-mca77.log) |
| GameTests, core + SWEM, Icy's, Alex's, Golems Kill Creepers, Recruits, Workers | All 54 required tests passed | [gametest-all-mods.log](validation/0.3.0/gametest-all-mods.log) |
| GameTests, core + MCA: Crime 0.8.0 | All 41 required tests passed | [gametest-crime.log](validation/0.3.0/gametest-crime.log) |
| Production: dedicated server, two clients, Guard Villagers + Recruits + Workers | Every check passed on both clients and the server | [runtime/two/](validation/0.3.0/runtime/two/) |
| Production: Guard Villagers only | Every check passed | [runtime/guards/](validation/0.3.0/runtime/guards/) |
| Production: single player | Every check passed on the integrated server | [runtime/solo/](validation/0.3.0/runtime/solo/) |
| Production: MCA and this mod only | Server and client load and play | [runtime/minimal/](validation/0.3.0/runtime/minimal/) |
| Production: client without this mod | Refused at login: `mcamobcompat:proxy_pair` rejected the client's version | [runtime/missing/](validation/0.3.0/runtime/missing/) |
| Parity with the NeoForge build | In step: 176 files, 114 loader-neutral, 62 reviewed pairs | `python3 scripts/parity.py` |

**The artifact:** `build/libs/mcamobcompat-forge-0.3.0+1.20.1.jar`, 386,363 bytes, 150 classes.

```
SHA-256 81fb147703f536d96abaa0cae6e154a682c32c13a6ef745c67b2eed64b69a905
```

The production runs loaded exactly that jar, and the validation driver beside it,
`mcamobcompat-forge-0.3.0+1.20.1-runtime-probe.jar` (SHA-256
`ea43286e2aaaad7263b56d40049870e22c28acc03b23b018496684db5408716b`), which is built only by
`runtimeProbeJar`, is reobfuscated like the release jar, and is never shipped.

### Commands

Gradle ran through the workspace's quiet wrapper, which writes the full log to disk.

```
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> build -Dnet.minecraftforge.gradle.check.certs=false
python3 /home/otectus/Projects/.mcmod-tools/check_mod.py <project>
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -Dnet.minecraftforge.gradle.check.certs=false
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithRecruits -PwithWorkers -Dnet.minecraftforge.gradle.check.certs=false
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PmcaDev77 -PwithRecruits -PwithWorkers -Dnet.minecraftforge.gradle.check.certs=false
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithSwem -PwithIcy -PwithAlex -PwithGolems -PwithRecruits -PwithWorkers -Dnet.minecraftforge.gradle.check.certs=false
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runGameTestServer -PwithCrime -PcrimeJar=<MCACrime>/build/libs/mcacrime-0.8.0.jar -Dnet.minecraftforge.gradle.check.certs=false
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh <project> runtimeProbeJar -Dnet.minecraftforge.gradle.check.certs=false
python3 scripts/validation/run_scenario.py <runtime-dir> two|guards|minimal|missing|solo
python3 scripts/parity.py
```

`-Dnet.minecraftforge.gradle.check.certs=false` skips only ForgeGradle's start-up probe of
`maven.minecraftforge.net` and `libraries.minecraft.net`. It does not change what is built or tested.

`runGameTestServer` passes only if `run-gametest/logs/latest.log` contains "All N required tests
passed". The server exits cleanly even when mods fail to load, so its exit code proves nothing.

### GameTests

Each run starts a real dedicated server in `run-gametest/` with the real mods, remapped for the dev
runtime by `remapDevMods`. `-P` flags choose which suites run.

| Suite (namespace) | Runs in | Tests |
|---|---|---|
| Proxy bridge, threats, mounts (`mcamobcompat`) | every run | the 29 of 0.2.1, with `recruitmentPreservesIdentityAndItemData` now under `guardRecruitmentMode = MCA_PROFESSION` |
| Characters (`mcamobcompat`) | every run | 10: nativeRecruitmentKeepsThePerson, civilianReturnKeepsThePersonAndTheirPossessions, aFullInventoryRefusesTheReturnAndChangesNothing, aRefusedGuardRollsTheEnlistmentBack, aDiscardedGuardSendsThePersonHome, aLostRecordIsRolledForwardFromTheStamps, anInvisibleVillagerIsNeverTakenForAnIdentity, editorSavesAreSessionBoundAndRebuilt, theNativeAdaptersReportThisPlatformsAvailability, aPersistedMcaOrderIsNotAppliedAgainAfterARestart |
| Villager Recruits (`mcamobcompat_recruits`) | `-PwithRecruits` or `-PwithWorkers` | 6: aRecruitIsAdoptedInPlace, aRecruitProfessionNeverConvertsAnMcaVillager, aVanillaVillagerStillConverts, aJoblessMcaVillagerNeverBecomesANoble, aNobleHireEnlistsTheSamePersonAndPromotionKeepsThem, aBlockedHireTakesNothing |
| Villager Workers (`mcamobcompat_workers`) | `-PwithWorkers` | 3: everyWorkerIsClaimedOnceAndNothingElseIs, mcasMoveSendsAWorkerBackToWork, aNobleHireMakesTheSamePersonAWorker |
| SWEM, Icy's, Alex's, Golems, MCA: Crime | their flags | as in 0.2.1 and 0.2.2: 3, 1, 1, 1 and 2 |

What the character suites pin, in short. An enlisted MCA villager keeps their UUID, name and record,
is hidden behind a real guard holding the gesture's weapon exactly once, gives the enlisting player
the reputation Guard Villagers' own conversion grants, and comes home with that guard's possessions. A full inventory refuses the return and changes nothing. A refused spawn rolls the
enlistment back. A discarded guard sends its person home. A record lost to an unclean stop is rolled
forward from the entities' stamps. An operator-invisible villager is never taken for an identity. An
editor save outside a session, or by a second player after a newer save, is refused, and an accepted
one is rebuilt (a gene changed, the identity's own `NoAI` and an attempted inventory kept
as they were). Recruits' profession and noble conversions never take an MCA villager, while a vanilla
villager still converts. A noble's hire enlists the same person through Recruits' own payment and
ownership, a promotion moves the person to the captain with the generation bumped and the replacement
journaled, a stranger's order is refused and the owner's obeyed. Every worker type is claimed once by
the Workers adapter and no work-area marker or bobber is, and MCA's Move sends a worker back to work
(Workers' follow state 6). A persisted MCA order is not applied again after a restart over a native
order given since.

#### Intermittent and fixed failures

Every run in the summary is on the final code and passed. Earlier runs of this work, all superseded by
those, failed in three ways:

- `aBurningFuseSendsEvenAGuardRunning` (a 0.2.1 threat test) failed twice, with "The guard has not moved
  away from a burning fuse". Once was in a Crime run whose two immediate re-runs passed; the other was
  in a run already failing on the bug below. It was recorded as intermittent on NeoForge in 0.2.1
  (2 failures in 49 runs); these are its first recorded failures on Forge. Its cause is not found.
  Nothing in 0.3.0 touches creeper awareness or MCA's own guard movement.
- `mcasMoveSendsAWorkerBackToWork` failed in three runs, because a new test reset the command router's
  state for every actor while GameTests in the same batch ran beside it. The test now resets only its
  own guard.
- Five character tests failed in every run after the enlisting player's Guard Villagers statistic was
  first awarded with an equal copy of its id: a statistic is found by identity, so it had no name and
  threw. It now awards the registered instance.

### Production runtime

A Forge 1.20.1-47.4.10 server and client, each installed by Forge's own installer (`--installServer`,
`--installClient`; SHA-1 as published), in disposable directories, with a new flat world. The vanilla
1.20.1 version file came from Mojang's manifest and matched its SHA-1, as did the installed client jar.
Mods on both sides: MCA 7.6.20, Architectury 9.2.14, Guard Villagers 1.20.1-1.6.19, Villager Recruits
1.15.2, Villager Workers 2.0.3, the release jar above and the runtime-probe jar. Clients ran headless
under `gamescope --backend headless` through `scripts/validation/launch_client.py`, as offline players
against a server bound to 127.0.0.1. `scripts/validation/run_scenario.py` ran each scenario. The probe
drives a real client: it clicks, crouches, opens and saves screens and takes screenshots with
Minecraft's own screenshot code, and it logs each check as a `RUNTIME_PROBE` line. The worlds render
dark in the screenshots, as in 0.2.1: the headless clients do not light the freshly placed platform.

**Two clients on a dedicated server** (`ProbeOne`, `ProbeTwo`):

- **Pairing and orders.** The server gave each player a guard and its identity, added 7 hearts through
  the API and read them back from MCA's own villager (`PAIR ... hearts=7`). After the pair's first
  heartbeat, it set MCA's Follow, Stay and Move and saw Guard Villagers follow MCA's authorised player,
  patrol and stop (`MOVEMENT_VERIFIED`). It also placed an unowned Recruits bowman and a Workers farmer
  beside each guard, adopted in place.
- **Drawn as MCA people.** Each client learned every association over protocol 2 (`CLIENT_PAIR ...
  routed=true mcaAppearance=true generation=1`). Every guard, bowman and farmer in its view was drawn by
  MCA's renderer in place of its own model (`WORLD_DRAW ... asPerson=113 nativeCancelled=117 native=0`
  for the player's own guard). An actor whose person had not reached the client yet was drawn by its
  own mod until it did, which is the designed fallback (`native=28` for the other player's farmer,
  whose person arrived later; `asPerson=81` after that). The screenshots `*-probe-world.png` show MCA people where
  0.2.1's showed Guard Villagers' own model.
- **MCA's screen and the portrait.** A plain click opened MCA's own interaction screen. In the probe's
  portrait screen, every cancelled render of the hidden identity drew the person instead
  (`RENDER_COUNTS hiddenPortrait=90 personPortrait=90 guardPortrait=0`).
- **MCA's editor across two clients.** Each player held MCA's villager editor and right-clicked their
  guard. MCA's own `VillagerEditorScreen` opened on the guard's person (`EDITOR_SAVED ...
  isGuardsPerson=true`). The probe changed the SIZE gene on MCA's own preview villager and saved
  through MCA's own `syncVillagerData()`. The server applied it, with the person still hidden
  (`EDITOR_SERVER ... size=0.65000004 revision=1 invisible=true noAi=true`). **Each client saw both
  characters change**: its own and the other player's, gene and appearance revision together
  (`APPEARANCE ... character=fd30e135… from=0/0.33657703 to=1/0.65000004` on both clients).
- **Native controls.** A crouching click opened Guard Villagers' own `GuardInventoryScreen` on the
  guard, and Recruits' own `RecruitHireScreen` on the unhired bowman (`NATIVE_SCREEN`).
- **Enlistment.** Each player, crouching with a named iron sword, clicked a plain adult MCA villager.
  Server: the same person, alive, hidden behind exactly one new Guard Villagers guard holding that
  sword, professed `mca:guard` while serving, with the player's hand empty (`RECRUIT_SERVER PASS`).
  Client: the same entity, now a hidden identity paired with that guard (`RECRUIT_CLIENT PASS`), which
  is drawn as the person (`RECRUIT_DRAWN PASS`). A second crouching click, on the guard with a second
  sword after walking up to it, opened the guard's own inventory and enlisted nobody
  (`ALREADY_ENLISTED PASS`, one actor).
- **The way home.** With their guard standing beside them, each player looked at it and ran
  `/mcamobcompat character release`. Server:
  the same UUID, visible, no longer an identity, profession `minecraft:none` again, with the guard's
  sword in their own inventory, and the guard gone (`RELEASE_SERVER PASS`). Client: the person present,
  visible and rendered again (`RELEASE_CLIENT PASS`).

**Guard Villagers only.** The same checks with Recruits and Workers absent all passed (`ProbeGuards`);
no bowman or farmer was placed, and the Recruits screen check found nothing to click, as expected.

**Single player.** A copy of the server's world opened on the client's integrated server. Every check
above passed for `ProbeSolo`.

**MCA and this mod only.** Server and client loaded MCA, Architectury, this mod and the probe; the
client joined and played (`MINIMAL_CLIENT_READY`, `MINIMAL_PLAYER_JOIN`).

**Client without this mod.** A client with MCA, Architectury, Guard Villagers, Recruits and Workers but
not this mod was refused at login: "Channels [mcamobcompat:proxy_pair] rejected their client side
version number", then "Terminating connection with server, mismatched mod list".

Problems in the probe itself were found and fixed during these runs; none was a fault in this mod.
Guard Villagers opens a guard's inventory only for a guard with AI, so the probe enables AI on its
standing guard for the native click. An enlisted guard has its own AI and wanders, so the probe walks
the player up to it just before the second click (`approach`), and for the look-targeted release has it
stand still beside the player, clear of the other NPCs (`present`); without that, a look could land on a
neighbouring NPC or on nothing. NeoForge 1.21.1's shorter entity-interaction reach made this show
there first.

### Not run

- **Performance.** No profiling of 20, 100 or 250 actors; no measured tick, frame, packet or cache
  budget beyond the bounded caches in code.
- **Native combat and work against unbridged controls.** Recruits' formations and ranged and mounted
  combat, and Workers' jobs (collection, deposit, couriers, merchants), were not exercised in
  production. GameTests check orders and states, not job output.
- **One continuous acceptance journey.** A named adult with edited genes, clothing, inventory, hearts
  and a family link, enlisted, edited while employed, promoted, unloaded and reloaded, restarted and
  sent home in one world was not run as a single scenario. Its steps are covered separately: GameTests
  for enlistment, return, promotion and recovery; production for enlistment, the editor across clients
  and the return.
- **Two clients editing the same character at once.** The conflict rule is pinned by GameTests only.
- **MCA breeding between two characters' persons**, and family actions that need MCA's own movement.
- **Resource or renderer reloads** with characters drawn as MCA, and dimension travel by an enlisted
  person (0.2.1's dimension GameTest covers a bridged guard).
- **The sibling addons with a client.** MCA: Crime's effect mirror ran in GameTests; MCA: Quests,
  Conversations and Reputation were not loaded in production for 0.3.0.
- **Faction conflict** between Recruits teams with MCA-faced recruits.
- Genetic Animals and DragN's Livestock Overhaul, and internet authentication, as in 0.2.1.

### Unavailable

- Nothing on this platform. On NeoForge 1.21.1, Villager Recruits and Villager Workers have no build;
  see that repository's record.
