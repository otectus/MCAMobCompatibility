# Animals, mounts, chores & threats

Beyond humanoid NPCs, MCA: Mob Compatibility classifies creatures into datapack-backed **semantic roles**, protects player-cared-for animals during MCA villager hunting chores, keeps villagers off unsteerable player-only mounts, and teaches MCA villagers to recognize creepers before they explode.

---

## Semantic mob roles

Every mob role corresponds to an entity-type tag under `mcamobcompat`:

| Role (`MobRole`) | Tag | Purpose |
|---|---|---|
| `livestock` | `#mcamobcompat:livestock` | Umbrella farmed-animal role (automatically includes `cattle`, `sheep`, `pig`, `poultry`, plus llamas, rabbits, goats, caribou) |
| `cattle` | `#mcamobcompat:cattle` | Cows, mooshrooms, mooblooms, and modded cattle |
| `sheep` | `#mcamobcompat:sheep` | Sheep and modded sheep |
| `pig` | `#mcamobcompat:pig` | Pigs and modded pigs |
| `poultry` | `#mcamobcompat:poultry` | Chickens and farmed birds |
| `horse` | `#mcamobcompat:horse` | Horses, donkeys, mules, skeleton/zombie horses, modded equines |
| `mount` | `#mcamobcompat:mount` | Anything an MCA villager could plausibly ride (includes `#mcamobcompat:horse`, camels, striders, draught animals, and 4 Alex's Mobs mounts) |
| `pet` | `#mcamobcompat:pet` | Owned companion animals (cats, dogs/wolves, parrots, plus any animal reporting a vanilla owner via `OwnableEntity`) |
| `guard` | `#mcamobcompat:guard` | Guard NPCs eligible for Guard Villagers bridging (`guardvillagers:guard`) |
| `humanoid_npc` | `#mcamobcompat:humanoid_npc` | Humanoid village inhabitants (vanilla/MCA villagers, wandering traders, `vinery:wandering_winemaker`, guards, all 12 Recruits types, all 11 Workers jobs, the 4 `irons_spellbooks` neutral wizards `priest`/`apothecarist`/`pyromancer`/`cryomancer`, and 11 Sea Dwellers Mermorph types — 44 entries total) |

**Horses are deliberately excluded from `livestock`** so hunting villagers never confuse riding mounts with meat animals. On 1.20.1 Forge (and optionally on 1.21.1), conventional `#forge:*` animal tags are also imported automatically.

---

## Supported animal & mount mods

### SWEM (Star Worm Equestrian Mod) (`[swem]`)

- Recognizes `swem:swem_horse` as `horse` and `mount` (and reads ownership through vanilla `AbstractHorse.getOwnerUUID()` without touching SWEM's needs, skills, tack, or breeding).
- Lists `swem:swem_horse` in `#mcamobcompat:player_only_mounts`: SWEM horses only accept `Player` riders as their controlling passenger, so MCA villagers cannot steer them and are refused cleanly when ordered to ride one.

### Genetic Animals (`eanimod`) (`[genetic_animals]`)

- Classifies `eanimod:enhanced_cow`, `enhanced_mooshroom`, `enhanced_moobloom`, `enhanced_pig`, `enhanced_sheep`, `enhanced_chicken`, `enhanced_llama`, `enhanced_rabbit`, and `enhanced_horse` into their matching livestock/horse roles.
- Note that Genetic Animals' real mod ID is **`eanimod`**, not `geneticanimals`. All genetics, gender, pregnancy, and breeding stay 100% controlled by Genetic Animals.

### DragN's Livestock Overhaul (`dragnlivestock`) (`[dragn_livestock]`)

- Classifies DLO's O-Animals (`o_cow`, `o_mooshroom`, mooblooms, `o_sheep`, `o_pig`, `o_chicken`, `o_llama`, `o_rabbit`, `o_goat`, `farm_goat`, `caribou`, `o_horse`, `o_donkey`, `o_mule`, `unicorn`, `o_camel`, `#dragnlivestock:draught_animals`, and Forge conventional tags) without modifying DLO's genders, genetics, or breeding.
- **Caravan leash preservation:** When DLO (or another overhaul mod) replaces a freshly spawned `minecraft:trader_llama` inside `EntityJoinLevelEvent` before vanilla `WanderingTraderSpawner` attaches the lead, `CaravanLeashes` transfers the post-join lead onto the replacement animal at tick end, and settlement unleashes any replacement companion cleanly without dropping duplicate leads.

### Icy's Better Horses (`icys_better_horses`) (`[icys_better_horses]`)

- Reflectively reads Icy's own `bh_getOwner`, `bh_isOwned`, `bh_getCommand`, and (in `1.1.6`) `bh_isHitched` state—strictly read-only.
- **Chore & riding protection:** Player-owned horses and hitched horses are spared from hunting chores and refuse MCA villager riders (`"… belongs to a player and only carries its owner"` / `"… is hitched. Untie it first."`).
- **Release 2.0 (NeoForge 1.21.1):** Recognizes all 15 breeds via `#icys-better-horses:breed_horses` (note the hyphenated entity namespace `icys-better-horses`). Because Icy's 2.0 itself restricts riding to players, MCA's Ride Horse order leaves horses alone there while chore ownership protection still applies.

### Alex's Mobs (`alexsmobs`) (`[alexs_mobs]`)

Audited across both `alexsmobs-1.22.9` (1.20.1 Forge) and the two NeoForge 1.21.1 ports (Raguto's unofficial port `1.22.17` and Alex's Mobs Continued `2.2.2`):

- **Ground mounts (`#mcamobcompat:mount`):** `alexsmobs:elephant`, `alexsmobs:grizzly_bear`, `alexsmobs:komodo_dragon`, `alexsmobs:tusklin`.
- **Player-only mounts (`#mcamobcompat:player_only_mounts`):** All four ground mounts above plus `alexsmobs:endergrade` and `alexsmobs:laviathan`. If anything tries to seat an MCA villager on one, the mount policy refuses it so the villager isn't carried off uncontrollably.
- **Pets (`pet` when tamed):** All 20 `TamableAnimal` species (`bald_eagle`, `caiman`, `capuchin_monkey`, `cosmaw`, `crocodile`, `crow`, `flutter`, `gorilla`, `grizzly_bear`, `kangaroo`, `komodo_dragon`, `mantis_shrimp`, `mimic_octopus`, `mudskipper`, `orca`, `raccoon`, `sugar_glider`, `tarantula_hawk`, `warped_toad`, `elephant`) automatically receive the `pet` role once owned by a player.
- **Predators & `#alexsmobs:villagers`:** By default, MCA: Mob Compatibility does **not** add MCA villagers to `alexsmobs:villagers` (so Alex's Mobs crocodiles, anacondas, and caimans won't unexpectedly hunt villagers). Pack makers can opt into that via a 1-file datapack override shown in [Pack Authors](PACK_AUTHORS.md#5-opt-in-alexs-mobs-predator-targeting).

### Golems Kill Creepers (`golemskillcreepers`)

No changes are made to Golems Kill Creepers or its gamerules (`doIronGolemsAttackCreepers`, `doIronGolemsInstakillCreepers`). Operators can inspect their live values alongside villager threat reactions via `/mcamobcompat threats inspect`.

---

## Safer hunting chores (`[chores]`)

Vanilla MCA's hunting chore targets `Animal` entities and only skips `TamableAnimal`—leaving vanilla/modded horses, Genetic Animals, and named or leashed farm animals vulnerable. With `[chores]` defaults enabled:

- **Protected targets:**
  1. Animals reporting a vanilla owner or an Icy's Better Horses owner (`protectOwnedAnimals = true`).
  2. Animals holding any role listed in `protectedRoles` (default `["mount", "pet"]`).
  3. Any animal carrying a custom name (`protectNamedAnimals = true`).
  4. Any animal currently on a lead (`protectLeashedAnimals = true`).
- **Wild livestock stays huntable:** `livestock` is intentionally omitted from `protectedRoles` so untamed, unnamed, unleashed cows, pigs, sheep, and chickens remain valid targets for MCA hunters.
- **Anti-loop fix (`abandonHuntOnProtectedTarget = true`):** When a hunter's strike on a protected animal is cancelled, the mod also clears the hunter's chore target via `McaBinding` so the villager abandons the hunt instead of swinging forever.
- **Self-defense exemption:** If an animal is already attacking the villager, the villager can still defend itself regardless of role tags.

---

## Player-only mount refusal (`[mounts]`)

When an MCA villager attempts to mount an entity listed in `#mcamobcompat:player_only_mounts`, or an owned/hitched Icy's Better Horses mount:

- **`REFUSE` (default):** Cancels mounting and informs the commanding player in chat why the mount cannot carry/be steered by a villager (`"... only lets a player steer it, so ... would just sit there. Not mounting."`).
- **`ALLOW_INERT`:** Allows villagers to ride as passive passengers without steering (legacy 0.2.0 behavior).

---

## Creeper awareness (`[threats]`)

Stock MCA only reacts to creepers lit with flint and steel. MCA: Mob Compatibility lets villagers spot mobs in `#mcamobcompat:npc_threats` (default `minecraft:creeper`) before an explosion happens, writing directly to MCA's existing brain memories without replacing creeper AI or gamerules:

| Situation | Villager / Guard Reaction | Config Keys |
|---|---|---|
| Threat out of sight (beyond burning fuse hearing reach) or further than `creeperAlertRange` (default `8` blocks) | `IGNORE` | `creeperAlertRange` |
| Lit/swelling fuse within `swellingFleeRange` (default `4` blocks; **doubled to 8 blocks** for charged creepers, plus 1 block buffer—even through walls) | Everyone `FLEE`s (guards included); mounted villagers dismount (`dismountToFlee = true`) | `swellingFleeRange`, `dismountToFlee` |
| Healthy adult MCA guard or archer (`health >= 35%`), visible non-deadly threat | `ENGAGE`s via MCA guard combat | `guardsEngageCreepers = true` |
| Civilian, child, wounded guard (`< 35%`), or `guardsEngageCreepers = false`: threat is lit, hunting someone nearby, or within half `creeperAlertRange` | `FLEE`s (dismounting first if mounted) | `creeperAwareness`, `dismountToFlee` |
| Visible passive threat beyond half `creeperAlertRange` | `WATCH`es cautiously | `creeperAlertRange` |
