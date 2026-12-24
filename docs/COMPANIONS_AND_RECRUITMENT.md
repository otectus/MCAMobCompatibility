# Companions and recruitment

MCA: Mob Compatibility pairs native NPCs from **Guard Villagers**, **Villager Recruits**, and **Villager Workers** with real, persistent MCA villager persons.

Every bridged NPC has two halves working together:

- **The body (actor):** The real entity from Guard Villagers, Recruits, or Workers. It keeps its own AI, combat strength, hitboxes, equipment, patrols, work areas, hiring costs, and native screens.
- **The person (identity):** A real, hidden `VillagerEntityMCA` kept pinned to the actor. It carries the NPC's name, gender, genetics, traits, personality, clothes, memories, per-player hearts, family tree, and village home.

On the client, bridged actors are drawn with MCA's own villager renderer in their native pose, armor, and weapons (unless disabled server-side or via your client config). On **`0.4.1+`**, setting `rendering.keepOriginalGuardRecruitWorkerModels = true` in `config/mcamobcompat-client.toml` lets individual players keep the original mod models, renderers, textures, animations, and armor for **Guard Villagers**, **Villager Recruits**, and **Villager Workers** (including promoted roles) on their own client while keeping MCA identities, AI, inventories, permissions, commands, and family intact without affecting Guard Ribbits or unrelated characters—and switching it back to `false` restores the exact same MCA appearance live without respawning anyone.

---

## Guard Villagers *(Forge 1.20.1 & NeoForge 1.21.1)*

### Preventing destructive conversions

In an unpatched setup, crouch-right-clicking a villager with a sword or crossbow triggers Guard Villagers' `instanceof Villager` conversion check—which matches MCA villagers and **deletes** their family tree, marriage, children, genetics, personality, and inventory.

MCA: Mob Compatibility cancels that destructive conversion on **both the server and the client** (`[guard_villagers] blockGuardConversion = true`). By default (`recruitMcaVillagersAsGuards = true`), the exact same gesture safely enlists the MCA adult instead.

### Enlistment modes (`guardRecruitmentMode`)

- **`NATIVE_GUARD` (default):** Turns the MCA adult into a real Guard Villagers guard holding the weapon, while hiding their exact MCA person behind the guard (same UUID, face, family, hearts, and possessions). Also initializes your Guard Villagers reputation with that guard at Guard Villagers' configured inventory threshold so you can open its gear screen right away. Can return to civilian life later via `/mcamobcompat character release`. Requires `treatGuardsAsMcaGuards` and `guardMcaInteraction` to be on (falls back to `MCA_PROFESSION` otherwise).
- **`MCA_PROFESSION` (legacy 0.2 mode):** Switches the villager in place to MCA's own `mca:guard` profession holding the weapon and using MCA guard AI.

Children and villagers already holding something in their main hand (or already serving) are refused with a chat explanation.

### Controls, orders & Go Home

- **Plain right-click:** Opens MCA's screen (chat, gifts, family tree, quests, reputation, dialogue).
- **Other** button on MCA's screen *(or `/mcamobcompat character controls`)*: Opens Guard Villagers' gear/inventory GUI.
- **Follow / Stay / Move:** Two-way synchronized once per second and whenever you open MCA's screen. Changing an order in Guard Villagers' own GUI updates MCA's screen, and clicking **Follow**, **Stay**, or **Move** in MCA updates Guard Villagers' flags.
- **Following without Hero of the Village (`guardFollowWithoutHero = true`):** Guard Villagers normally follows only players with Hero of the Village and only beyond 10 blocks. With this enabled (default), any player who orders a bridged guard to **Follow** is followed within 4 blocks (and teleported to past 16 blocks if Guard Villagers' `guardTeleport` option allows it). Guards prioritize nearby enemies first.
- **Go Home:** Clicking **Go Home** in MCA releases an enlisted guard or walks a guard back via MCA's walk-home behavior.

### Village defense & friendly fire

Guard Villagers' own protection and ignore lists match only `minecraft:villager`, missing `mca:male_villager` and `mca:female_villager`. With `[guard_villagers]` defaults:

- **`protectMcaVillagers = true`:** Nearby guards (within `guardHelpRange = 32`, capped at `maxGuardsAlerted = 8` per incident) are alerted when hostile mobs attack or target MCA villagers, Villager Workers, or when a creeper threatens a villager.
- **`preventGuardFriendlyFire = true`:** Guards cannot target MCA villagers, and accidental guard hits or stray arrows against MCA villagers are cancelled.
- **`retaliateAgainstPlayers = false`:** Optional harsher setting to also alert guards when a player hits an MCA villager (off by default so MCA's own reputation/bounty rules handle player misbehavior).
- **`guardShowNameTag = true`:** Displays the guard's rolled/MCA name permanently above its head.

---

## Villager Recruits *(Forge 1.20.1 & NeoForge 1.21.1)*

All **12** Villager Recruits entity types receive persistent MCA persons across promotions, portal travel, and restarts:

| Entity Type | Role | Notes |
|---|---|---|
| `recruits:recruit`, `recruit_shieldman`, `bowman`, `crossbowman` | Soldiers | Native orders, stances, hold-fire, upkeep, and promotions stay Recruits' own |
| `recruits:horseman`, `recruits:nomad` | Mounted soldiers | Horseman rides a horse; Nomad rides a camel. Rendered seated facing with their mount |
| `recruits:messenger`, `recruits:scout` | Companions | Native errands stay Recruits' own |
| `recruits:patrol_leader`, `recruits:captain` | Leaders | Unowned patrol/caravan leaders start as **visitors** until hired; captains are also created via promotion |
| `recruits:siege_engineer` | Specialist | Siege add-on specialist bridged with an MCA person |
| `recruits:villager_noble` | Noble | Plain right-click opens MCA's screen; MCA's **Trade** or **Other** button (or `/mcamobcompat character trade` / `controls`) opens Recruits' hiring screen; takes no orders, has no owner, never defends |

### Recruits interactions, conversions & promotions

- **Controls:** Plain right-click opens MCA's screen; its **Other** button opens Recruits' own screen (inventory & orders for the owner; hire screen for an unhired recruit; hiring screen on a noble; delivery answer screen when a `messenger` is actively delivering to you). For a delivering `messenger` (or hired `governor` on Recruits 1.16+), MCA's screen also shows a **Message** (or **Govern**) button (also reachable via `/mcamobcompat character orders` or `trade`).
- **Orders (`Move`, `Stay`, `Follow`):** Strictly **owner-only**, matching Recruits' own rules. Two-way synced between Recruits and MCA.
- **Safe villager conversions:** Recruits never discards an MCA villager. A noble conversion is always refused. An MCA villager that takes a recruit profession at a Recruits work block (recruit, shieldman, bowman, crossbowman, horseman or nomad table) becomes, under `[recruits] villagerConversion = ENLIST`, the hidden MCA identity of one unowned recruit of that table's type, hired later through Recruits as usual; under `BLOCK` the profession is put back and the villager stays jobless. When a noble's hire screen selects an MCA villager, `[recruits] villagerConversion` decides:
  - `ENLIST` *(default)*: Hires that exact MCA person through Recruits' normal emerald cost and group ownership.
  - `BLOCK`: Refuses the hire without charging the player.
- **Promotions keep the person:** Promoting a recruit through Recruits' promotion screen runs a `HOST_REPLACEMENT` transition—the exact same MCA person (name, face, family, hearts, memories) moves seamlessly onto the promoted captain, messenger, or scout.
- **Patrols & caravans:** Unowned patrol/caravan recruits running Recruits' despawn timer are treated as **visitors** (no village home) until hired. When they despawn naturally, anyone players met is archived while strangers leave no trace. When MCA's `SpawnQueue` converts a newly spawned Recruits caravan villager (if `"patrol"` is in MCA's `allowedSpawnReasons`), `CaravanLeashes` transfers incoming llama/mule/horse leads and reflectively preserves Recruits' `FollowCaravanOwner` goal onto the MCA villager so caravan animals are not left behind.

### Recruits village defense & law enforcement

- **Village defense (`protectMcaVillagers = true`):** Idle recruits on **Neutral** or **Aggressive** stance (not Passive, not Raid, not Hold Fire, never nobles) defend MCA villagers and Villager Workers against threats Recruits' own `canAttack` allows—respecting owners, teams, allies, and faction treaties.
- **Friendly fire (`preventFriendlyFire = false`):** Off by default to match stock Recruits behavior ("attack what owner attacks"). Turn on to block recruits from targeting MCA villagers unless on Raid stance or defending themselves/their owner.
- **Raid targeting & TaCZ gun add-ons (`0.4.2`):** In **Raid stance**, bridged recruits exclude hidden MCA identity proxies from `AbstractRecruitEntity#targetingConditions` via `ProxyLookGuard`, so crossbowmen and soldiers engage visible hostile mobs and valid non-allied Raid targets proactively without waiting to be hit first, and `LivingEntityPickableHook` (`minecraft.living_proxy_pickable`) keeps hidden proxies unpickable so **Timeless & Classics Guns: Zero (`tacz`)** bullets (including `pierce <= 1` and explosive rounds used with **TACZ Recruits** / **Tacz:Recruits** on Forge `1.20.1`) land natively on live targets without hitting the shooter's or target's hidden identity.
- **Law enforcement (`lawEnforcement = false`):** Off by default. Turn on to give recruits MCA's `mca:guard` profession so MCA: Reputation and MCA: Crime treat them as constables and push pursued targets onto them (`followAddonTargets = true`, respecting faction allies/owners/stances).

---

## Villager Workers *(Forge 1.20.1 only)*

> [!NOTE]
> Villager Workers has no NeoForge 1.21.1 release, so its adapter reports itself unavailable on 1.21.1 while leaving its config keys intact.

All **11** Villager Workers jobs are supported (`farmer`, `lumberjack`, `miner`, `builder`, `merchant`, `fisherman`, `animal_farmer`, `cook`, `courier`, plus Workers 2.1.0's `craftsman` and `storekeeper`). Workers' area markers and fishing bobbers are never bridged.

- **Civilians, not soldiers:** Workers are never alerted to defend anyone and never serve as law enforcement. Both Guard Villagers guards and Villager Recruits defend workers just like MCA villagers.
- **Orders:** Owner-only `Follow`, `Stay`, and `Move`. Sending **Move** returns a worker **back to work**, preserving its work area, storage chest, and home routes.
- **Merchants & shops:** Plain right-click opens MCA's social screen (with the **Trade** button). For the merchant's **owner** (or anyone hiring an **unhired** merchant), the **Other** button opens Workers' management/hire screen; for **customers** (any other player on a hired merchant), the **Other** button or `/mcamobcompat character trade` opens the merchant's shop stall.
- **Craftsmen (`workers:craftsman`) & Couriers (`workers:courier`):** Plain right-click opens MCA's (or Townstead's) social screen, where MCA's main menu automatically offers **Craft Orders** (when a hired Craftsman has an active Workshop that you have permission to view) or **Routes** (for a hired Courier's owner). You can also run `/mcamobcompat character orders` (or `trade`). The **Other** button (or `/mcamobcompat character controls`) opens Workers' hiring screen (when unhired) or Recruits/Workers management screen (for the owner), while teammates with Workshop permission can use the **Other** button on a working Craftsman for Crafting Orders without bypassing Workers' ownership rules.

---

## Enlisting & returning to civilian life

### Enlisting an adult MCA villager

1. Look directly at an adult MCA villager and run:
   ```
   /mcamobcompat character enlist <role>
   ```
   Tab completion lists available roles (for example `guardvillagers:guard`, `recruits:bowman`, `workers:farmer`).
2. Or use the in-world gesture: crouch-right-click an MCA adult with a sword or crossbow (for Guard Villagers) or hire them at a Recruits noble.
3. The native mod checks its own requirements (held weapon, emerald payment, Recruits group). On any failure or cancelled spawn, nothing is charged and the villager stays unchanged.

### Returning home (`/mcamobcompat character release`)

Look at an enlisted guard, recruit, or worker and run `/mcamobcompat character release`:

- **Who may release:** Whoever enlisted them, the recruit/worker's owner, or an operator (permission level 2).
- **Inventory check:** The NPC's carried gear and cargo must fit in the villager's own inventory. If it does not fit, nothing happens and chat reports how many stacks the NPC is holding so you can unload them first.
- **Clean restoration:** The native body is dismissed cleanly (no death, no drops, no XP, no family grief; Recruits/Workers slots and work areas are freed), and the original MCA person steps back into the world with their old profession and previous MCA order (`Stay` or `Move`; `Follow` restores as `Move`).
- **Adopted NPCs:** A guard, recruit, or worker that spawned natively (never enlisted from an MCA villager) has no civilian life to return to, and `release` tells you so.

---

## Appearance, traits, dialogue, quests, crime & reputation

### Traits, genetics, MCA's Villager Editor, Comb & Needle (`0.3.8`)

Because the hidden identity is a real `VillagerEntityMCA`, every MCA trait, genetic proportion, personality, mood, memory, and family link is preserved and active.

Right-click a bridged character with MCA's **Villager Editor**, **Comb** (`mca:comb`), or **Needle and Thread** (`mca:needle_and_thread`):
- **Who can open them (`[characters] editorPermission`):** Defaults to `OWNER_OR_UNOWNED` (the NPC's native owner, anyone if unowned, or any operator). Can also be set to `ANYONE` or `OPERATORS`.
- **Comb & Needle and Thread (`0.3.8+`):** Hair and clothing changes edit only that specific character's hidden MCA person (no cross-NPC contamination). On characters drawn with their native model (`NATIVE` appearance), Comb and Needle are refused with a clear message and spend zero durability.
- **Cosmetic vs administrative edits:** Name, skin, clothes, hair, colors, dyes, and genetics can be edited by anyone allowed to open the editor. Age, traits, personality, mood, memories, infection, and family links require `[characters] editorAdminPermissionLevel` (default `2` = operators); unauthorized changes to those fields are safely ignored. Changing a serving character's age to child is refused until they return to civilian life.
- **Conflict & timeout protection:** Sessions expire after `editorSessionMinutes` (default `10` minutes). If another player saves first, your save is refused and your editor reopens showing the latest state.

### Role outfits, weapon poses, head-turning & voices

- **Role outfits (`[characters] roleOutfits`, client `[rendering] roleOutfits`):** Serving `recruit`, `noble`, `worker`, and `cook` characters wear role-themed MCA clothing overlays (4 variants each) drawn over their saved clothes without altering their actual saved wardrobe.
- **Crossbow leveling & Artifice gun holds (`0.3.8+`):** Aggressive Guard Villagers guards level held crossbows during combat like native guards, while Villager Recruits and Guard Villagers guards holding an **Iron's Arms 'n Artifice** firearm draw it **lowered** (since they only fight in melee with Artifice guns unless actively using or reloading).
- **Idle head-turning (`0.3.8+`):** Vanilla look-at-mob AI goals skip hidden proxy persons so guards, recruits, Pillagers, and other bridged characters turn their heads toward players and surroundings normally instead of staring fixed in one direction.
- **Role greetings (`[characters] roleDialogue`):** Guards, recruits, workers, and cooks greet the player they serve with role-aware MCA dialogue lines while continuing smoothly into MCA's normal dialogue menu.
- **MCA Villager Voices (`[voices]` client config):** Actors rendered as MCA persons speak with MCA's gendered and pitched villager voices (`hurt`, `scream`, `yes`, `no`, `celebrate`, sleeping `snore`, and silent idle ticks), honoring MCA's `useMCAVoices` and `useVanillaVoices` settings.
- **Interaction attention (`[characters] holdDuringInteraction`, default `true`):** Keeps supported non-hostile bridged characters stationary and smoothly facing the interacting player for the entire duration of an MCA screen or MCA: Conversations session (including chat mode), while leaving threat detection, floating, and combat emergencies active so mobs release immediately on hostility, damage, fire/drowning/creeper threats, range exit, disconnect, or session close.

### MCA addon ecosystem & crossfire

- **MCA: Conversations:** Works natively on every guard, recruit, and worker's person, including MCA portraits.
- **MCA: Quests:** Bridged companions can offer and track quests through their MCA person (`MobCompatibilityAPI.characterInfo` exposes standing, lifecycle, and `questGiver()`).
- **MCA: Reputation & MCA: Crime:** Bridged guards (and recruits with `lawEnforcement = true`) hold `mca:guard` and share their guard/village community. Crime's `mcacrime:restrained` and `mcacrime:sand_blinded` effects mirror onto the visible NPC—holding restrained guards, recruits, and workers in place and restoring their previous native order when released. When `followAddonTargets` is on, wanted-player pursuit targets assigned by Crime propagate to the guard (or law-enforcement recruit).
- **Crossfire protection (`[combat]`):** With `protectAlliedFire` and `protectNeutralCivilians` enabled (both `true` by default), accidental hits and stray arrows between same-owner/same-team/allied NPCs or onto neutral MCA villagers/workers are cancelled cleanly. Factions at war (`ENEMY`), deliberate targets, and self-defense still land normally.

### Townstead, Better Mob Combat & Carry On

- **Townstead:** Mirrors Townstead Roots appearance layers, species rigs, life-stage scaling, senior hair, and armor livery onto MCA-drawn characters (see [Compatibility & Ports](COMPATIBILITY.md#townstead-visual-mirroring)).
- **Better Mob Combat / Reimagined:** Bridged characters drawn as MCA persons play weapon stances, multi-hit combos, and bow/crossbow animations on the MCA model.
- **Carry On:** Picking up a bridged character carries both actor and hidden person cleanly across chunks, dimensions, and restarts. Hidden persons can never be picked up directly. Where Carry On's pickup key overlaps sneak (`0.3.8+`), declined pickups (out of reach, too large, or `[carry_on] carryCharacters = false`) fall back to an ordinary MCA right-click cleanly.
