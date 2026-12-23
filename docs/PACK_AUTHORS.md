# Pack author & developer guide

Everything MCA: Mob Compatibility knows about entity classification, threat awareness, player-only mounts, and custom Illager outfits is driven by **datapack entity-type tags**, while outfits and role dialogue lines are customizable via **resource packs**.

---

## Datapack structure & `pack_format`

| Edition | `pack_format` | Entity-type tag directory |
|---|---|---|
| **Minecraft 1.20.1 (Forge)** | `15` | `data/mcamobcompat/tags/entity_types/<tag>.json` *(plural)* |
| **Minecraft 1.21.1 (NeoForge)** | `48` | `data/mcamobcompat/tags/entity_type/<tag>.json` *(singular)* |

Always use the `mcamobcompat` namespace so your datapack merges with the shipped defaults.

### Three rules for tag overrides

1. **Always set `"replace": false`** — setting `true` wipes out all vanilla and built-in modded entries.
2. **Always mark modded entries `{ "id": "...", "required": false }`** — prevents world-load datapack errors when that optional mod is absent.
3. **Verify real registry IDs with `/mcamobcompat dump <namespace>`** — misspelled IDs silently fail to match. Always run `/reload` and check entities with `/mcamobcompat classify` afterwards.

---

## Shipped tags reference

### Role tags

| Tag | Meaning |
|---|---|
| `mcamobcompat:cattle` | Cows, mooshrooms, mooblooms |
| `mcamobcompat:sheep` | Sheep |
| `mcamobcompat:pig` | Pigs |
| `mcamobcompat:poultry` | Chickens and farmed birds |
| `mcamobcompat:livestock` | Umbrella tag (includes `#mcamobcompat:cattle`, `#mcamobcompat:sheep`, `#mcamobcompat:pig`, `#mcamobcompat:poultry`, llamas, rabbits, goats, caribou) |
| `mcamobcompat:horse` | Horses, donkeys, mules, skeleton/zombie horses, SWEM horses, DLO equines, Genetic Animals horses, `#icys-better-horses:breed_horses` |
| `mcamobcompat:mount` | Includes `#mcamobcompat:horse`, camels, striders, `#dragnlivestock:draught_animals`, and 4 Alex's Mobs ground mounts |
| `mcamobcompat:pet` | Companion pets (`minecraft:cat`, `wolf`, `parrot`, `#forge:cats/dogs/wolves`, plus dynamic `OwnableEntity` detection) |
| `mcamobcompat:guard` | Entities eligible for the Guard Villagers adapter (`guardvillagers:guard`) |
| `mcamobcompat:humanoid_npc` | Vanilla/MCA villagers, wandering traders, `vinery:wandering_winemaker`, guards, all 12 Recruits types, all 11 Workers jobs, the 4 Iron's Spells neutral wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`), and 11 Sea Dwellers Mermorph types (44 entries total) |
| `mcamobcompat:mca_villagers` | Canonical MCA villager entity IDs (`mca:male_villager`, `mca:female_villager`) |

*(Tags classify mobs—only a character adapter creates MCA persons. Adding an arbitrary NPC to `humanoid_npc` classifies it without creating a hidden MCA person.)*

### Behavior & Illager tags

| Tag | Ships with | Effect |
|---|---|---|
| `mcamobcompat:npc_threats` | `minecraft:creeper` | Mobs MCA villagers spot and avoid/engage before taking damage |
| `mcamobcompat:player_only_mounts` | `swem:swem_horse`, `alexsmobs:elephant`, `grizzly_bear`, `komodo_dragon`, `tusklin`, `endergrade`, `laviathan` | Mounts that refuse MCA villager riders under `npcRidingPolicy = REFUSE` |
| `mcamobcompat:illager` | Vanilla Vindicator/Evoker/Illusioner + 51 curated modded humanoid Illager IDs across modded Illager packs, Goety, and Iron's mods (54 entries total) | Forces entity types to be bridged as Illager characters under `[illagers]` |
| `mcamobcompat:excluded_illagers` | 83 non-humanoid/minion/boss/servant IDs (`surrendered`, `creepie`, `clay_golem`, `crocofang`, `ragno`, `wild_ravager`, `redstone_golem`, Goety bosses/cultists/beasts/servants, Iron's `dead_king`/`necromancer`, etc.) | Prevents bridging even if auto-detected or tagged in `illager` |
| `mcamobcompat:surrender_elites` | `illagerinvasion:invoker`, `irons_spellbooks:archevoker`, `illagerinvasion:inquisitor`, `goety:minister`, `goety:crusher`, `magic_realms:tim` *(0.4.1)* | Marks eligible minibosses/elites that never spawn surrendered, never disarm on heavy hits, never yield from missing equipment, and require a surviving direct player melee hit leaving them at or below `min(lowHealthFraction, eliteLowHealthFraction)` (`10%` default) |
| `mcamobcompat:surrender_excluded` | `goety:apostle`, `goety:vizier`, `irons_spellbooks:dead_king`, `irons_spellbooks:fire_boss`, `magic_realms:endermage`, `magic_realms:chimera` *(0.4.1)* | Hard-excludes scripted bosses and progression encounters from ever surrendering |
| `mcamobcompat:illager_outfits/<kind>` | *(not shipped; checked first)* | Overrides the Illager archetype outfit for any entity (`raider`, `brute`, `heavy`, `conjurer`, `illusionist`, `necromancer`, `alchemist`, `pyromancer`, `cryomancer`, `scholar`, `engineer`) |

---

## Copy-pasteable datapack examples

*(For 1.21.1 NeoForge, change `entity_types` in the file paths below to `entity_type`.)*

### 1. Add a modded cow and horse

`data/mcamobcompat/tags/entity_types/cattle.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:highland_cow", "required": false }
  ]
}
```

`data/mcamobcompat/tags/entity_types/horse.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:draft_horse", "required": false }
  ]
}
```
*(Adding a cow to `cattle` automatically includes it in `livestock`; adding a horse to `horse` automatically includes it in `mount`.)*

### 2. Mark a modded mount as player-only

`data/mcamobcompat/tags/entity_types/player_only_mounts.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:player_only_gryphon", "required": false }
  ]
}
```

### 3. Add a custom creeper-like threat

`data/mcamobcompat/tags/entity_types/npc_threats.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:volatile_stalker", "required": false }
  ]
}
```

### 4. Bridge or exclude modded Illagers & assign an outfit kind

`data/mcamobcompat/tags/entity_types/illager.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:siege_warden", "required": false }
  ]
}
```

`data/mcamobcompat/tags/entity_types/excluded_illagers.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:clockwork_hound", "required": false }
  ]
}
```

`data/mcamobcompat/tags/entity_types/illager_outfits/heavy.json`:
```json
{
  "replace": false,
  "values": [
    { "id": "some_mod:siege_warden", "required": false }
  ]
}
```

### 5. Opt-in: Alex's Mobs predator targeting

By default, Alex's Mobs predators only hunt vanilla `minecraft:villager` and `minecraft:wandering_trader`. If your modpack wants crocodiles, caimans, and anacondas to hunt MCA villagers too, add `data/alexsmobs/tags/entity_types/villagers.json`:

```json
{
  "replace": false,
  "values": [
    { "id": "mca:male_villager", "required": false },
    { "id": "mca:female_villager", "required": false }
  ]
}
```

---

## Resource pack customization (clothing & dialogue)

### Custom clothing & species entity textures

Each character pool ships 4 PNG variants (`0.png` through `3.png`) under `assets/mcamobcompat/skins/clothing/<pool>/` (**55 pools**, **220 variants** total):

- **Vanilla, Witch & Trader pools:** `pillager`, `witch`, `wandering_trader`, `wandering_winemaker`
- **Serving role overlays:** `recruit`, `noble`, `worker`, `cook`
- **Illager archetype pools:** `illager_brute`, `illager_heavy`, `illager_conjurer`, `illager_illusionist`, `illager_necromancer`, `illager_alchemist`, `illager_pyromancer`, `illager_cryomancer`, `illager_scholar`, `illager_engineer`
- **Sea Dwellers aquatic role pools (12 pools, 48 variants):** `sea_architect`, `sea_axolotl_farmer`, `sea_blacksmith`, `sea_cavern`, `sea_collector`, `sea_coral_orange`, `sea_coral_yellow`, `sea_farmer`, `sea_hunter`, `sea_polar`, `sea_river`, `sea_worker`
- **Ribbits & Guard Ribbits (6 pools, 24 variants):** `ribbit_nitwit`, `ribbit_gardener`, `ribbit_sorcerer`, `ribbit_fisherman`, `ribbit_merchant`, `guard_ribbit`
- **Kobolds! (7 pools, 28 variants):** `kobold_base`, `kobold_warrior`, `kobold_enchanter`, `kobold_engineer`, `kobold_pirate`, `kobold_captain`, `kobold_rascal`
- **Dwarf's Tyranny (6 pools, 24 variants):** `dwarf_villager`, `dwarf_blacksmith`, `dwarf_innkeeper`, `dwarf_jeweler`, `dwarf_guard`, `dwarf_king`
- **Goblin's Tyranny (6 pools, 24 variants):** `goblin_bartender`, `goblin_merchant`, `goblin_wanderer`, `goblin_blacksmith`, `goblin_bard`, `goblin_drunk`

Themed species appearances (`0.3.8`) also load **26** 64×64 RGBA skin overlays, feature atlases, 4-color Dwarf beard sheets, headwear sheets, and emissive eye/lantern textures under `assets/mcamobcompat/textures/entity/{ribbits,guardribbits,kobolds,dwarfs,goblins}/` (plus `assets/mcamobcompat/textures/entity/sea_dwellers/` for Sea Dwellers). Every texture can be replaced via standard resource packs; mid-torso pixels on species skin overlays remain transparent so MCA clothing renders cleanly over them.

You can replace any texture in a standard resource pack. **Do not** edit `data/mcamobcompat/skins/clothing/neutral.json` or `roles.json`—both are intentionally registered with `"exclude": true` across MCA 7.6 and 7.7 formats so regular villagers never spawn wearing raider or worker outfits. *(MCA logs one harmless format warning at startup for the file targeting the other MCA line.)*

### Customizing role greetings & messages

A resource pack can override `assets/mcamobcompat/lang/en_us.json` (or add localized language files) to customize serving greetings and surrender/redemption messages:
- `dialogue.mcamobcompat.serving.guard/1` through `/4`
- `dialogue.mcamobcompat.serving.recruit/1` through `/4`
- `dialogue.mcamobcompat.serving.worker/1` through `/4`
- `dialogue.mcamobcompat.serving.cook/1` through `/4`
- `dialogue.mcamobcompat.surrender.stranger/1` through `/3` and `dialogue.mcamobcompat.surrender.known/1` through `/2` *(0.4.1 guarded parley lines)*
- `dialogue.mcamobcompat.redeemed.redeemer/1` through `/3` and `dialogue.mcamobcompat.redeemed.stranger/1` through `/3` *(0.4.1 post-redemption lines)*
- `message.mcamobcompat.surrender.hint` and `message.mcamobcompat.redeem.*`

### Surrender, elite tags, native cue & HUD (`0.4.0` / `0.4.1`)

- **Eligibility & elite tuning:** Surrender & Redemption applies to active bridged mobs whose adapter declares `hostileRole() == true` (including `#mcamobcompat:illager` and auto-detected Illagers). Entities in `#mcamobcompat:surrender_excluded`, `#mcamobcompat:excluded_illagers`, player-owned servants, `NoAI` actors, faction fighters, and provoked friendly NPCs stay excluded. Entities in `#mcamobcompat:surrender_elites` use `[surrender] eliteLowHealthFraction = 0.10` and disable spawn surrender, heavy-hit disarm, and missing-weapon yield.
- **Custom redemption currency & client HUD:** Set `[surrender] redemptionItem` in server config to any valid `namespace:path` item ID; hints, client interaction gating, and server validation update automatically. Clients can suppress unsolicited automatic surrender action-bar notices locally via `[surrender] showSurrenderText = false`.
- **Native surrender emblem:** When a surrendered hostile is rendered with a native model instead of its MCA villager model (`NATIVE` server/client config or `nativeRenderTypes`), `assets/mcamobcompat/textures/gui/surrender_flag.png` is drawn cleanly above the entity and can be retextured via any resource pack.
- **Modded caster spell cancellation:** Surrendering interrupts vanilla `SpellcasterIllager` spells as well as modded casters exposing standard zero-argument `cancelCast()` or `getMagicData().resetCastingState()` methods cleanly without hard mod dependencies.

---

## Save format, migration & world safety

Character identities and journals are stored world-wide in the overworld's `DimensionDataStorage` under `mcamobcompat_guard_identities` (currently **schema `5`**):

- **Automatic migration:** Legacy schema `1`, `2`, and `3` records migrate automatically on first load (keeping original v2 snapshots under `LegacyV2`). Schema `4` worlds upgrade seamlessly to schema `5` (which adds departure causes, timestamps, and archived MCA villager snapshots).
- **Forward safety:** Worlds saved by a newer schema version load **read-only** so an accidental mod downgrade never overwrites newer character data. Conflicting links are quarantined rather than overwritten.
- **Operator warning on proxies vs enlisted people:**
  - Hidden MCA villagers carry the `mcamobcompat_proxy` scoreboard tag.
  - **Never `/kill` a hidden villager belonging to an enlisted person** (check `origin` via `/mcamobcompat characters inspect`)—that hidden villager *is* the original MCA villager with their family tree and memories. Always use `/mcamobcompat character release` or `/mcamobcompat characters repair <target>` instead.
- **Uninstalling:** Returning enlisted villagers home with `/mcamobcompat character release` before removing the mod restores them cleanly as visible MCA villagers. Any remaining hidden `mcamobcompat_proxy` entities would lose synchronization if the mod is uninstalled.

---

## Developer API & events

Other mods can depend strictly on `dev.otectus.mcamobcompat.api` (compile-time safe; all methods are null-safe and never throw):

### `MobCompatibilityAPI`

- **Classification:** `isLivestock(Entity)`, `isMount(Entity)`, `isGuard(Entity)`, `isPet(Entity)`, `getRoles(Entity)`, `getRoles(EntityType<?>)`, `getOwner(Entity)`, `registerProvider(ClassificationProvider)`
- **Guard Villagers bridge (server):** `isBridgedGuard(Entity)`, `getGuardIdentity(Entity)` (`Optional<GuardIdentity>`)
- **Native characters (server & shared checks):**
  - `PROXY_TAG` (`"mcamobcompat_proxy"`), `HOSTILE_TAG` (`"mcamobcompat_hostile"`)
  - `isProxy(Entity)`, `isIsolatedProxy(Entity)` *(side-agnostic, null-safe — recommended for external mods such as witness/crime filters)*
  - `isCharacterActor(Entity)` *(side-agnostic)*
  - `characterIdentity(Entity actor)` — hidden `VillagerEntityMCA` behind the actor
  - `characterActor(Entity identity)` — native `Mob` body for a hidden person
  - `characterUuid(Entity actorOrIdentity)` — canonical UUID across promotions, redemption, and portals
  - `characterInfo(Entity actorOrIdentity)` — returns `Optional<CharacterInfo>` with `standing()` (`SERVICE`, `HOSTILE`, `VISITOR`, `RESIDENT`), `lifecycle()`, `lawEnforcement()`, `nativeTrading()`, `civilian()`, `questGiver()`, `residentActions()`
  - `maySocialize(Entity, Player)`, `isHostileCharacter(Entity)`, `isVisitorCharacter(Entity)`
- **Surrender & Redemption (`0.4.0` / `0.4.1`):**
  - `SurrenderCause` *(0.4.1+)* enum (`UNKNOWN`, `UNARMED_SPAWN`, `DISARM`, `LOW_HEALTH`, `WEAPON_LOSS`, `RETALIATION_COOLED`)
  - `SurrenderInfo` *(0.4.1+)* record (`characterUuid`, `stage`, `cause`, `initialCause`, `triggerPlayer`, `betrayalCount`, `lastBetrayer`, `redeemed`, `redeemedBy`, `formerAdapter`, `formerActorType`, `redemptionItemId`, plus `calmSurrendered()` / `retaliating()`)
  - `MobCompatibilityAPI.RedemptionResult` *(0.4.1+)* record (`succeeded`, `messageKey`, `residentUuid`)
  - `isSurrenderEnabled()` — server config state for `[surrender] enabled`
  - `surrenderStage(Entity actorOrIdentity)` — `"none"`, `"surrendered"`, or `"retaliating"` (side-agnostic, null-safe)
  - `isSurrendered(Entity actorOrIdentity)`, `isRetaliating(Entity actorOrIdentity)` — side-agnostic checks on native actors or their hidden identities
  - `isCalmlySurrendered(Entity actorOrIdentity)` *(0.4.1+)* — side-agnostic check including `[surrender] enabled`
  - `isRedeemed(Entity)`, `isRedeemedCharacter(Entity)` *(0.4.1+)* — server-side checks whether an MCA villager is a redeemed former hostile
  - `surrenderInfo(Entity actorOrIdentity)` *(0.4.1+)* — rich `Optional<SurrenderInfo>` snapshot covering active surrendered/retaliating actors, their proxies, and redeemed resident villagers
  - `redemptionItemId()`, `redemptionItemDisplayName()` *(0.4.1+)* — configured redemption currency registry ID and display `Component`
  - `redeemFromDialogue(ServerPlayer, Entity)` *(0.4.1+)* — atomic server-side dialogue redemption using the same validation and item-consuming transaction as item right-click
  - `redemptionInfo(Entity)` — server-side `Optional<RedemptionInfo>` (`character`, `formerActor`, `formerAdapter`, `formerActorType`, `redeemedBy`, `redeemedAt`, `transactionId`)

### Event bus events (`dev.otectus.mcamobcompat.api.event`)

- `CharacterInteractEvent` *(cancellable, fired on both logical sides)* — plain main-hand right-click on any bridged character actor ahead of forwarding to MCA
- `GuardInteractEvent` *(extends `CharacterInteractEvent`, cancellable)* — plain main-hand right-click on a Guard Villagers guard
- `CharacterIdentityCreatedEvent` *(server, not cancellable)* — fired once when an actor receives a brand-new MCA person
- `GuardIdentityCreatedEvent` *(server, not cancellable)* — fired once when a guard identity is first stored
- `GuardHeartsChangedEvent` *(server, not cancellable)* — fired after `GuardIdentity.modHearts` alters a player's heart balance
- `CharacterSurrenderedEvent` *(server, not cancellable)* — fired when an eligible hostile enters `SURRENDERED`; `isInitialSurrender()` is `true` once per actor (`getTriggerReason()` distinguishes `"melee_disarm"`, `"low_health"`, `"weapon_loss"`, `"spawn_unarmed"`, `"retaliation_ended"`)
- `CharacterSurrenderBrokenEvent` *(0.4.1+, server, not cancellable)* — fired on the game bus (server side) when a surrendered character breaks truce or refreshes retaliation under subsequent attack (`getIdentity()`, `getCharacterUuid()`, `getAdapter()`, `getActorType()`, `getAggressor()`, `getAggressorPlayer()`, `getBetrayalCount()`, `getRetaliationTicks()`, `isAlreadyRetaliating()`)
- `CharacterRedeemedEvent` *(server, not cancellable)* — fired once upon atomic redemption completion (`TransitionStage.CLEANED`), preserving `getCharacterUuid()` from actor to `getRedeemedPerson()` and exposing *(0.4.1+)* `getInitialSurrenderCause()`, `getPriorBetrayalCount()`, and `isFromDialogue()`

---

## Settlement starts datapack schema (`0.4.5`)

Pack authors can add, restrict, or disable MCA Destiny starting settlements via schema-1 JSON files at `data/<namespace>/mcamobcompat/starts/<path>.json` (rule ID = `<namespace>:<path>`). See the working example pack under `docs/examples/settlement_starts_datapack/`.

```json
{
  "schema": 1,
  "enabled": true,
  "requires": ["ribbits"],
  "dimension": "minecraft:overworld",
  "structure": "ribbits:ribbit_village",
  "label": "destiny.mcamobcompat.ribbits.ribbit_village",
  "group": "ribbits",
  "arrival": {
    "strategy": "PUBLIC_PATH",
    "require_dry_floor": true,
    "max_offset_blocks": 24
  },
  "membership": {
    "provider": "none"
  },
  "allow_random": true
}
```

### Schema rules & security invariants

- Set `"schema": 1`, `"dimension"`, `"label"`, and **exactly one** of `"structure"` or `"structure_tag"`.
- `"arrival.strategy"` accepts `"PUBLIC_PATH"`, `"ENTRANCE"`, or `"ANCHOR"` (with bounded `max_offset_blocks` in `1..64` and optional `"anchor_offset": [x, y, z]`). Anchors express a preference, never an unconditional unsafe teleport.
- `"membership.provider"` accepts `"none"` or reviewed code providers (`"valarian_conquest"` with optional `"expected_faction"`).
- **Fail-closed safety:** A datapack may disable or restrict a destination, add a neutral destination, or constrain an expected faction, but can **never** strip citizenship protection from a known Valarian castle/outpost, re-enable a hard-blocked bandit/undead/trapped/boss site, or inject commands/scripts/arbitrary team mutations. Parse errors are reported in `/mcamobcompat compat status` without weakening built-in safety guards.
