# Commands

All commands live under the `/mcamobcompat` root. The `/mcamobcompat character ...` subcommands are open to **all players** (permission level `0`); every diagnostic and administrative subcommand requires **operator permission level `2`**.

Target-less "look at" subcommands raycast up to **16 blocks** in the direction you are aiming.

---

## Player commands (`/mcamobcompat character ...`)

Available to any player without operator permissions. Every action enforces server-side reach and native mod ownership/cost rules.

| Command | Arguments | Reach | What it does |
|---|---|---|---|
| `/mcamobcompat character info` | — | 16 blocks | Displays the looked-at bridged character's name, native role label, native owner (if any), and current native activity. |
| `/mcamobcompat character controls` | — | 8 blocks | Opens the looked-at NPC's native mod screen, matching MCA's **Other** button: Guard Villagers inventory, Recruits orders/hire, Workers management/stall, Wandering Trader & Vinery Winemaker offers, Iron's Spells merchant wizards, Sea Dwellers Mermorph barters, Ribbit Merchant/Fisherman trades, Kobold & Goblin Wanderer barters, Dwarf shops & King quests, or Goblin Bartender/Merchant/Blacksmith menus *(unavailable on Pillagers, Witches, Illagers, and Guard Ribbits)*. |
| `/mcamobcompat character trade` | — | 8 blocks | Opens the primary shop, barter, or role screen of a character that keeps one: **Wandering Traders**, **Vinery Winemakers**, **Villager Workers** merchants (stall) / Craftsmen (**Crafting Orders** once assigned a Workshop) / Couriers (**Routes** for owner), **Villager Recruits** nobles (hire) / delivering Messengers / Governors, **Iron's Spells** merchant wizards, **Sea Dwellers** Mermorphs, **Ribbits** Merchants/Fishermen, **Kobolds**, **Dwarf's Tyranny** shops & King (quests), and **Goblin's Tyranny** Bartender/Merchant/Blacksmith/Wanderer. |
| `/mcamobcompat character orders` | — | 8 blocks | Alias for `/mcamobcompat character trade` suited to non-merchant role screens (Craftsman Crafting Orders, Courier Routes, delivering Messenger). |
| `/mcamobcompat character enlist <role>` | `<role>` (tab-completed entity type ID, e.g., `guardvillagers:guard`, `recruits:bowman`, `workers:farmer`) | 8 blocks *(16-block raycast)* | Enlists the adult MCA villager you are looking at into a native role using that mod's own hiring rules, payment, and ownership (`[characters] playerEnlistment`). |
| `/mcamobcompat character release` | — | 8 blocks *(16-block raycast)* | Returns an enlisted guard, recruit, or worker back to civilian life as the same MCA villager, moving its possessions into its villager inventory (`[characters] playerCivilianReturn`). Allowed for the enlister, the recruit/worker's owner, or an operator. |
| `/mcamobcompat character settle [target]` | `[target]` (optional single entity selector; defaults to entity aimed at) | 8 blocks | Asks a visiting Wandering Trader to settle down permanently as a village resident (`[wandering_traders] allowSettlement`). Requires positive hearts (`> 0`), room in your last-visited village, and inventory fit. |

---

## Operator commands (permission level 2)

### Character diagnostics & repairs (`/mcamobcompat characters ...`)

![In-game /characters adapters and /mcamobcompat status chat output listing active adapters and roles](/screenshots/docs/mca-mob-compatibility/character-adapters-status-chat.webp "Verify loaded compatibility adapters and cached entity classifications via /characters adapters.")

| Command | Arguments | What it does |
|---|---|---|
| `/mcamobcompat characters status` | — | Prints total saved records (`schema 5`), breakdowns by adapter/state/origin, open transitions, quarantined or unreadable records, loaded actor/identity census, `[surrender]` feature status & item with active surrendered/retaliating counts, every Mixin hook's armed state, and Carry On chunk ticket count. |
| `/mcamobcompat characters inspect [target]` | `[target]` (optional entity selector) | Shows full details for a character or hidden identity: adapter, rejection reason (when claimed but unbridged), capabilities, standing/residency, social access check, surrender diagnostics (`eligible`, `stage`, `disarmed`, `spawnRolled`, `leftRaid`, `retaliateTicks`, `aggressor`, redemption readiness/refusal), spawn provenance, summoned zombie villager routing (`route`, `summoner`, `visualBridgeTag`), loaded identity MCA traits & trait-policy status (`policyApplied`), Wandering Trader offers/despawn timer/settlement eligibility, UUIDs, generation, appearance revision, civilian profession, departure archive state, and recent transition journal entries. |
| `/mcamobcompat characters adapters` | — | Lists all character adapters in selection order, installed mod versions or platform availability, active config states, residency/hook checks, village defense tuning, transition support, Recruits/Workers reflective binding status, and Mixin hook status. |
| `/mcamobcompat characters transitions` | — | Lists all transition journal entries across saved character records (highlighting any non-terminal open transitions). |
| `/mcamobcompat characters settle-visitor <target>` | `<target>` (required single entity selector) | Administrative settlement of a Wandering Trader: bypasses the player-hearts and village-room checks (still requires a player within 8 blocks, adult loaded identity, and inventory fit). |
| `repair` & `[action]` | `/mcamobcompat characters repair <target> [relink\|clear-stale-link\|restore-civilian\|settle\|settle-transport]` | Without `[action]`, previews which non-destructive repairs apply to the target. With `[action]`, runs the selected repair without ever re-rolling a character's identity (`settle-transport` clears stuck non-carried Carry On transport operations; `purge` lives under `/mcamobcompat guards purge <days>`). |

#### Repair actions explained

- **`relink`:** Updates the saved store entry to match the actor and hidden identity that already point to each other on disk.
- **`clear-stale-link`:** Removes a stale `mcamobcompat:proxy` tag from an actor pointing to a hidden person who now belongs to a different body.
- **`restore-civilian`:** Safely brings back a hidden person whose actor died or disappeared without finishing release.
- **`settle`:** Advances and closes a stuck open transition according to recovery rules.
- **`settle-transport`:** Settles a stuck `TRANSPORT` recovery operation when no live carrier holds the actor.

---

### Guard bridge diagnostics (`/mcamobcompat guards ...`)

| Command | Arguments | What it does |
|---|---|---|
| `/mcamobcompat guards status` | — | Shows Guard Villagers bridge status, MCA interaction mode, stored guard identity counts (alive and deceased), quarantined/unreadable counts, and a census of loaded guard proxies vs guards waiting for one. |
| `/mcamobcompat guards inspect [target]` | `[target]` (optional entity selector) | Shows a bridged guard's UUID, name, gender, personality, profession ID, proxy UUID/load state, live MCA name/profession, and your hearts with it. |
| `/mcamobcompat guards proxies` | — | Lists every loaded guard proxy paired to its guard (or marked `"guard not loaded (kept)"`) plus any loaded bridged guards currently lacking a proxy. |
| `/mcamobcompat guards rebuild` | — | **Destructive repair:** Discards and recreates the hidden MCA villager proxy for every loaded bridged guard (`ENLISTED_PERSON`, open-transition, and civilian guards are skipped; refused on read-only stores). Old proxies' memories, hearts, and family-tree links are lost. Use `/mcamobcompat characters repair` for enlisted villagers instead. |
| `/mcamobcompat guards purge <days>` | `<days>` (integer `>= 0`) | Removes deceased guard identity records older than `<days>` in-game days (`24,000` ticks/day). Does not affect living guards. |

---

### Classification, mounts, threats & binding diagnostics

| Command | Arguments | What it does |
|---|---|---|
| `/mcamobcompat status` | — | Reports recognized MCA villager IDs, every integration module's status (`not installed`, `disabled in config`, or `active` with version), installed optional character mods with conversion-protection warnings, entity type counts per `MobRole` tag, cache size, and registered provider count. |
| `/mcamobcompat classify [targets]` | `[targets]` (optional entity selector; supports multiple entities) | Prints each target's registry ID, resolved `MobRole`s, MCA villager status/conversion-protection warnings/current chore, bridged guard or character actor info, owner UUID, and mount policy details (if `mount`). |
| `/mcamobcompat mounts inspect [target]` | `[target]` (optional single entity selector) | Reports roles, owner, saddle status, `controllingPassenger`, villager steering capability, `MountPolicy` decision, and active `mounts.npcRidingPolicy`. |
| `/mcamobcompat threats inspect [target]` | `[target]` (optional single entity selector on an MCA villager) | Shows `threats.creeperAwareness`, every nearby `#mcamobcompat:npc_threats` entity with distance/line-of-sight/fuse/powered/hunting assessment, MCA brain memories (`NEAREST_HOSTILE`, `WALK_TARGET`, `mca:nearest_guard_enemy`), and Golems Kill Creepers gamerules if installed. |
| `/mcamobcompat mca` | — | Reports the installed MCA version, detected package root (`forge.net.mca`, `forge.net.conczin.mca`, `net.conczin.mca`), personality representation, and status of every reflective `McaBinding` member. |
| `/mcamobcompat dump <namespace>` | `<namespace>` (tab-completed registered mod namespace, e.g., `swem`, `eanimod`, `alexsmobs`) | Lists every entity type registered under `<namespace>` and its resolved `MobRole`s. Prints up to 50 lines in chat and writes the complete list to the server log. |
