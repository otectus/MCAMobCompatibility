# Compatibility & multi-loader ports

MCA: Mob Compatibility is architected to avoid static class links against MCA Reborn and optional mods. Every optional integration is genuinely optional, gracefully degrades if a third-party build changes internal methods, and enforces matching client/server sync.

---

## Mandatory dependency & network protocol

- **MCA Reborn (`mca`):** Mandatory on both sides.
  - **Forge 1.20.1:** Supports `[7.6,8)` (tested `7.6.20+1.20.1` through `7.7.2+1.20.1`). MCA `7.6.x` requires **Architectury API** (`9.2.14` tested); MCA `7.7+` drops Architectury, so Architectury is not declared mandatory by this mod.
  - **NeoForge 1.21.1:** Supports `[7.7,8)` (tested `7.7.0+1.21.1` through `7.8.0-beta.1+1.21.1`).
- **Multiplayer & protocol `3`:** Install the exact same version on both client and server. Server policy and live actor↔identity pairs sync over `mcamobcompat:proxy_pair` (and `mcamobcompat:proxy_policy` on NeoForge) using protocol version `3`. Mismatched or unmodded clients are cleanly refused at login.

---

## MCA addon suite integration

MCA: Mob Compatibility connects seamlessly with the rest of the MCA addon ecosystem through the real hidden `VillagerEntityMCA` identity, the `MobCompatibilityAPI`, and cross-mod contracts:

- **MCA: Conversations:** Opens directly on bridged actors' persons with full MCA portrait rendering. Hostile characters (Pillagers, Witches, Illagers) carry the `mcamobcompat_hostile` scoreboard tag on their hidden person, which MCA: Conversations (`1.8.5+`) checks so raiders never initiate friendly greetings or random chat.
- **MCA: Quests:** Bridged characters appear as real MCA villagers with full portrait support. Addons querying `MobCompatibilityAPI.characterInfo` see `Standing` (`SERVICE`, `VISITOR`, `RESIDENT`, `HOSTILE`), `Lifecycle` (`ACTIVE`, `WAITING`, `SUSPENDED`, `DEPARTED`, `DECEASED`, `RELEASED`, `QUARANTINED`), and `questGiver()` so quests aren't issued by hostile mobs and visitor quests anticipate natural `DEPARTED` lifecycles.
- **MCA: Reputation:** Bridged Guard Villagers guards (and Villager Recruits when `[recruits] lawEnforcement = true`) hold MCA's `mca:guard` profession and join the guard's home village so town reputation ledgers stay unified. Heart changes sync via live MCA balances and `GuardHeartsChangedEvent`.
- **MCA: Crime:**
  - Effects `mcacrime:restrained` and `mcacrime:sand_blinded` mirror from the hidden person onto the visible actor once per second (and restraint stops actor navigation every tick, putting guards off follow/patrol and putting recruits/workers into Recruits' hold until released, then restoring their prior order).
  - With `followAddonTargets = true` (guards always when enabled; recruits when `lawEnforcement = true`), Crime pursuit targets assigned to a person push up to the live actor (while honoring ally/owner/treaty/friendly-fire rules).
  - **Known boundary:** Because a hostile character's hidden person stands at the actor's coordinates, MCA: Crime `0.8.0` witness scans (which look for awake MCA villagers in line of sight) can still count an awake Pillager/Illager's hidden person as a witness unless filtered upstream.

---

## Character adapter priority & optional mods

When multiple mods touch the same entity hierarchy (for instance, Villager Workers subclasses Villager Recruits entities), adapters claim entity types in a strict deterministic order:

1. **Villager Workers** (`mcamobcompat:workers`, Forge 1.20.1 only)
2. **Villager Recruits** (`mcamobcompat:recruits`, Forge 1.20.1 & NeoForge 1.21.1)
3. **Realm RPG: Sea Dwellers** (`mcamobcompat:sea_dwellers`, Forge 1.20.1 `2.9.9` & NeoForge 1.21.1 `1.0.2_25.09.2026` Remastered)
4. **Pillagers** (`mcamobcompat:pillagers`, built in)
5. **Witches** (`mcamobcompat:witches`, built in — includes Special Mobs Witches)
6. **Wandering Traders** (`mcamobcompat:wandering_traders`, built in — includes `[Let's Do] Vinery` Winemakers)
7. **Iron's Spells Merchant Wizards** (`mcamobcompat:irons_wizards`, `irons_spellbooks`: `priest`, `apothecarist`, `pyromancer`, `cryomancer`)
8. **Vanilla & Modded Illagers** (`mcamobcompat:vindicators`, `evokers`, `illusioners`, 6 classic Illager mod adapters, `irons_spellbooks`, `irons_artifice`, `goety`, and `other_illagers`, built in)
9. **Guard Villagers** (`mcamobcompat:guardvillagers`, `#mcamobcompat:guard`)

Because built-in vanilla and Illager adapters claim their types ahead of `#mcamobcompat:guard`, tagging a Pillager or Wandering Trader as a guard in a datapack never turns it into a Guard Villagers guard, and disabling a built-in module reverts those mobs cleanly to vanilla behavior.

### Townstead visual mirroring

When **Townstead** (`townstead`, version range `[0.7.5,0.9)`) is installed alongside `[modules] townstead = true`:
- Reflectively mirrors `RootClientStore` (both `0.8+` `copy`/`standIn` and `0.7.x` `set`/`mirrorExpressed`/`carriedVariants`), `LifeStageScale`, `LifeClientStore`/`SeniorHairDesat`, `RigModels` alternate species rigs, `LiveryClientStore`, and `StateFormClient` onto detached MCA render views.
- Alternate species rigs suppress human role outfits (`recruit`, `noble`, `worker`, `cook`) so non-human species rigs keep their fitted appearance.
- On Minecraft 1.21.1, also copies `Attributes.SCALE` base value when `[rendering] townsteadScale = true`.

### Carry On transport

When **Carry On** (`carryon`) is installed alongside `[modules] carryOn = true` and `[carry_on] carryCharacters = true`:
- Picking up a bridged actor starts a durable transport link (`CharacterTransport`) with bounded chunk tickets so the hidden MCA person follows the carrier across chunks, dimensions, and restarts, then reunites at placement.
- Hidden persons themselves cannot be picked up directly, and carried characters park their hidden hitbox cleanly so floor placement never strikes the hidden person instead of the block below.

### Better Mob Combat & Better Mob Combat - Reimagined

Bridges combat weapon stances, multi-hit combos, dual-wielding, and bow/crossbow aim onto MCA villagers and MCA-rendered characters via `AnimationBridge`, `McaModelAnimationHook`, and `McaCombatTaskHook`:
- **Forge 1.20.1:** Supports **Better Mob Combat** `1.3.0` (with **Mob Player Animator** `1.3.3`) and **Better Mob Combat - Reimagined** `1.1.17`–`1.1.19`. On MCA `7.7+`, `McaCombatTaskHook` forwards Better Mob Combat weapon range and delayed wind-up timing to MCA's melee task.
- **NeoForge 1.21.1:** Supports **Better Mob Combat - Reimagined** `1.1.19`–`1.1.22`.
- **Unsupported builds:** Audited version mismatches warn at startup; if required fields cannot be bound, the bridge disables itself cleanly and falls back to native/MCA poses. You can also exclude specific entities per client via `rendering.nativeRenderTypes`.

### Animal, mount & threat mods

| Mod (`modId`) | Status & Scope | Notes & Known Limits |
|---|---|---|
| **SWEM (`swem`)** | Supported on 1.20.1 & 1.21.1 | `swem:swem_horse` is classified as `horse` + `mount`, protected by ownership, and listed in `#mcamobcompat:player_only_mounts` because SWEM only lets `Player` riders steer (`getControllingPassenger` / `isVehicle`). |
| **Genetic Animals (`eanimod`)** | Supported on 1.20.1 (`0.11.9` tested); tags valid on 1.21.1 | Mod ID is `eanimod`, not `geneticanimals`. Genetics, gender, pregnancy, and breeding remain untouched. |
| **DragN's Livestock Overhaul (`dragnlivestock`)** | Supported via explicit IDs & conventional tags | O-Animals and equines classified; DLO's own genders/genetics/breeding untouched. Note `freight_wagon` and `o_undead_horse` are not registered entity types in 1.20.1 DLO. |
| **Icy's Better Horses (`icys_better_horses`)** | Supported (`1.1.6` & `2.0.0`) | Ownership/commands read reflectively (`bh_*` methods). In `1.1.6`, hitched horses also refuse villager riders. In `2.0.0` (NeoForge 1.21.1), 15 breed horses register under hyphenated `icys-better-horses` namespace, hitching posts do not exist, and Icy's 2.0 itself restricts riding to players. |
| **Alex's Mobs (`alexsmobs`)** | Supported on 1.20.1 (`1.22.9`) & 1.21.1 (Raguto port `1.22.17` & Continued `2.2.2`) | 4 ground mounts in `mount`; 6 player-steered mounts in `player_only_mounts`; 20 `TamableAnimal` species protected as `pet` when tamed; `#alexsmobs:villagers` is left untouched by default. |
| **Golems Kill Creepers (`golemskillcreepers`)** | Safe coexistence | Gamerules are never modified and can be viewed with `/mcamobcompat threats inspect`. |
| **Realm RPG: Sea Dwellers (`seadwellers`)** | Supported on 1.20.1 (`2.9.9`) & 1.21.1 (`1.0.2_25.09.2026` Remastered) | Bridges eligible Mermorph villagers/traders (`11` types on 1.20.1; variants `1..12` on `seadwellers:mermorph` on 1.21.1), preserves 1-for-1 barter via MCA **Trade** / crouch-click / `character trade`, underwater Follow/Stay, Seashell continuity, Heart of the Sea MCA villager protection, and optional `[sea_dwellers] useAquaticMcaAppearance` (default `false`). Excludes `random_mermorph`, `ocean_dragon` (quests untouched), wildlife, and enemies. |
| **[Let's Do] Vinery (`vinery`)** | Supported on 1.20.1 (`1.4.41`) & 1.21.1 (`1.5.6`) | Optional runtime dependency (requires Architectury API `[9.0.8,)` on 1.20.1 or `[13.0.8,)` on 1.21.1). Bridges `vinery:wandering_winemaker` via `WanderingTraderAdapter` (`[modules] vinery`, `[wandering_traders] includeVinery`), preserves live Vinery offers, departure timer, and leashed `vinery:mule` companions (unleashed cleanly on settlement without dropping leads), and keeps `vinery:mule` unbridged. |
| **Iron's Spells 'n Spellbooks (`irons_spellbooks`)** | Supported on 1.20.1 & 1.21.1 | Hostile humanoids (`archevoker`, `cultist`, `magehunter_vindicator`) bridged via `IllagerAdapter`; neutral merchant wizards (`priest`, `apothecarist`, `pyromancer`, `cryomancer`) bridged via `IronsWizardAdapter` (`[irons_spellbooks]`). GeckoLib casters render as MCA via client-only `EntityRenderHook` (`minecraft.entity_render`). |
| **Iron's Arms 'n Artifice (`irons_artifice`)** | Supported on 1.20.1 & 1.21.1 | Bridges `illificer` and `gunslinger` (`[illagers] ironsArtifice`), preserving native musket/flintlock reloading, poses, and raid/patrol/In Control! replacement spawns. |
| **Goety - The Dark Arts (`goety`)** | Supported on 1.20.1 (`2.5.61.1`) & 1.21.1 (`3.2.3`) | Bridges 9 curated humanoid Illagers via `IllagerAdapter.GOETY` (`[illagers] goety`) while preserving native AI/smash/spell timing, projecting cosmetic weapons & combat poses (`GoetyActorState`), protecting proxies from lightning witch-conversion and post-refusal `goety:direct_shock` chain hits, and excluding bosses, beasts, cultists, and owned servants. |

---

## Optional Mixin hooks & graceful degradation

To protect MCA villagers where upstream mods lack forge/neoforge events, MCA: Mob Compatibility uses **12 optional hook contracts across 9 Mixin classes** (8 MCA/Recruits/animation `@Pseudo` Mixin hooks plus client-only `EntityRenderHook` on `EntityRenderDispatcher`, all `require = 0`, no refmap). Run `/mcamobcompat characters adapters` to inspect live armed status:

| Hook ID | Target | What fails gracefully if unarmed |
|---|---|---|
| `mca.editor_save` | MCA `VillagerEditorSyncRequest` | MCA Villager Editor refuses to open on bridged NPCs (ordinary MCA villagers unaffected). |
| `mca.villager_command` | MCA `VillagerCommandHandler` | Orders fall back to 1-second heartbeat; MCA screen stays closed for Pillagers, Witches, Illagers, and Wandering Traders rather than running unchecked. |
| `mca.dialogue` | MCA dialogue network messages | Vanilla character conversations fall back to screen-level access checks. |
| `mca.dialogue_answers` | MCA `Question` / `Dialogues` / `Answer` | Visiting traders lose the `"Ask to stay"` button inside MCA dialogue (still settleable via `/mcamobcompat character settle` or chat offer). |
| `mca.model_animation` | MCA villager client models | Combat poses lose MCA panic-arm preservation, seated legs, breast alignment, and `*wear` overlay syncing. |
| `mca.combat_task` | MCA `7.7+` `ExtendedMeleeAttackTask` | MCA `7.7+` villagers use MCA melee timing instead of Better Mob Combat weapon range/wind-up. |
| `mca.proxy_hurt` | MCA `VillagerEntityMCA#hurt` | Damage event still cancels stray hits on hidden persons, but MCA's hurt line/hearts/bounty react beforehand. |
| `mca.trader_constraint` (0.3.5) | MCA `Constraint#allMatching` | MCA's screen shows no Trade button for a Wandering Trader's, Workers merchant's or Recruits noble's person; crouch + right-click and `/mcamobcompat character trade` still open the shop. |
| `recruits.create_recruit` | Recruits `VillagerEvents` | MCA villagers lose protection from Recruits profession conversion (warned in log). |
| `recruits.create_noble` | Recruits `VillagerEvents` | MCA villagers lose protection from becoming Recruits nobles (warned in log). |
| `recruits.hire_from_villager` | Recruits `VillagerEvents` | Noble-hire enlistment of MCA villagers is disabled and unprotected (error in log). |
| `minecraft.entity_render` (0.3.6) | Vanilla `EntityRenderDispatcher#render` *(client only)* | Bridged mobs rendered outside `LivingEntityRenderer` (e.g., GeckoLib Iron's Spells casters) keep their native model instead of swapping in their MCA view. |

---

## 1.20.1 Forge vs. 1.21.1 NeoForge port differences

Both editions share the same version (`0.3.7`), feature set, config schema, commands, save schema (`5`), network protocol (`3`), and public API, differing only where Minecraft `1.21.1` or NeoForge requires it:

| Area | Forge 1.20.1 | NeoForge 1.21.1 |
|---|---|---|
| **Java / Loader** | Java 17, Forge `47.4.10+` | Java 21, NeoForge `21.1.248+` |
| **MCA Reborn** | `[7.6,8)` (`forge.net.mca` or `forge.net.conczin.mca`) | `[7.7,8)` (`net.conczin.mca`, up to `7.8.0-beta.1`) |
| **Villager Workers** | **Supported** (audited `2.0.3` & `2.1.0`) | **Unavailable** (no NeoForge 1.21.1 upstream release; adapter reports unavailable, config keys remain) |
| **Villager Recruits** | Supported (`1.15.2`) | Supported (`1.15.2`, since `0.3.1`) |
| **Guard Villagers reflection** | Reads `getGuardVariant()` | Checks `getGuardVariant()` then `2.4.12`'s `getVariant()` |
| **Icy's Better Horses** | `1.1.6` (no new entities, has `bh_isHitched`) | `1.1.6` and `2.0.0` (`icys-better-horses:*` 15 breeds, no hitching posts, player-only riding enforced by Icy's 2.0) |
| **Alex's Mobs** | Official `1.22.9` | Raguto's unofficial port (`1.22.17`) and Alex's Mobs Continued (`2.2.2`) |
| **Better Mob Combat** | Better Mob Combat (`1.3.0` + Mob Player Animator `1.3.3`) and Reimagined (`1.1.17`–`1.1.19`) | Better Mob Combat - Reimagined (`1.1.19`–`1.1.22`) |
| **Realm RPG: Sea Dwellers** | `2.9.9` (`11` Mermorph entity types + `seashell_of_*` replacement continuity) | `1.0.2_25.09.2026` Remastered (`seadwellers:mermorph` variants `1..12` via `DATA_variant`, `DATA_barter`, `seashell_of_random`, `ocean_dragon` untouched) |
| **Goety - The Dark Arts** | `2.5.61.1` (`2.5.x` reflective state handles) | `3.2.3` (`3.x` reflective state handles, zero static Goety links) |
| **Townstead scaling** | Life-stage scale + mirrored expressed genes | Life-stage scale + `Attributes.SCALE` base value copy |
| **Datapack tag path** | `data/mcamobcompat/tags/entity_types/` (`pack_format` `15`) | `data/mcamobcompat/tags/entity_type/` (`pack_format` `48`) |
| **Networking channel** | Forge `SimpleChannel` (`mcamobcompat:proxy_pair`, protocol `3`) | NeoForge `CustomPacketPayload` (`mcamobcompat:proxy_pair` + `mcamobcompat:proxy_policy`, registrar `"3"`) |
| **Cross-version world moves** | Keep Forge worlds on 1.20.1 | Worlds cannot transfer directly between 1.20.1 and 1.21.1 due to MC/MCA/entity mod format changes |
