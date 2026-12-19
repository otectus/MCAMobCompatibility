# FAQ and troubleshooting

## Installation & multiplayer

**Do both clients and the server need MCA: Mob Compatibility?**
Yes, at the matching version. Clients and servers synchronize character pairs and policy over protocol `4` *(updated in `0.4.0`)*; unmodded or mismatched clients are disconnected at login.

**Which optional mods do I actually need?**
None besides **MCA Reborn** (and Architectury API if you run MCA `7.6.x` on 1.20.1 Forge). Wandering Traders, Pillagers, Witches, and Vanilla/Modded Illagers work with only MCA installed, and every other mod integration activates automatically when that mod is present.

**Does Villager Workers or Magic Realms work on both loaders?**
No. **Villager Workers** (`workers`) has no NeoForge 1.21.1 upstream release, so its adapter reports unavailable on 1.21.1 (**Villager Recruits** `1.15.2` and **Guard Villagers** `2.4.12` both work on 1.21.1). **Magic Realms** (`magic_realms`, `1.5_HF`) targets NeoForge 1.21.1 only and stays dormant on Forge 1.20.1 where no verified build exists. **Hunter's Return**, **Valarian Conquest**, **Visiting Villagers**, and **Bountiful Villager** work on both loaders.

**Why does MCA log a warning about `Invalid skin list mcamobcompat:neutral` (or `roles`) at startup?**
It is completely harmless. The mod ships clothing definitions in both MCA `7.6` (`neutral.json`) and MCA `7.7` (`roles.json`) formats so both lines accept the textures properly; each MCA version skips the file written for the other version with one log line.

---

## Guards, recruits & workers

**Why didn't crouch-right-clicking with a sword convert my MCA villager (or why did it enlist them)?**
Stock Guard Villagers would permanently delete your MCA villager's family, genetics, and inventory when converting. With default settings, MCA: Mob Compatibility safely blocks that deletion and instead enlists the exact same MCA villager (`NATIVE_GUARD`) behind a real guard. You can return them to civilian life anytime with `/mcamobcompat character release`.

**Why won't a recruit follow my MCA orders or let me release them?**
Villager Recruits strictly restricts orders and dismissal to the recruit's **owner** (or an operator for release). Unhired recruits and nobles have no owner and refuse orders.

**How do I open a guard, recruit, worker, or modded NPC's native screen now that crouch-click doesn't?**
Since **`0.3.8`**, **crouch-right-clicking is an ordinary MCA click** (the old one-time chat hint was removed). Instead, plain-click the NPC to open MCA's screen and click the **Other** button (or run `/mcamobcompat character controls`), or click MCA's **Trade** / **Quests** button where applicable. There are three intentional exceptions: **Bountiful Villager** (`bountiful_npc:receptionist`) keeps **plain right-click** for its Bounty Board/dialogue/turn-in and uses **crouch + right-click** for MCA's social screen; **Ribbits** crouch + Amethyst Shard sets home; and **Guard Villagers** crouch + sword/crossbow on an adult MCA villager enlists them. Pillagers, Witches, Hunter Illagers, and Guard Ribbits have no native controls screen and show no **Other** button.

**Why won't MCA's Comb or Needle and Thread work on a Ribbit, Kobold, Dwarf, Goblin, or Sea Dweller?**
In `0.3.8+`, **Comb** (`mca:comb`) and **Needle and Thread** (`mca:needle_and_thread`) edit only the targeted character's own hair/clothing when rendered as an MCA villager. If the NPC is drawn with its native mod's model (`NATIVE` appearance), it shows no MCA hair or clothes—so the tool is refused (`"%s is drawn with its own model, which shows no MCA hair or clothes. Switch its appearance to MCA to style it."`) and spends **zero durability**.

**Why do my Recruits or Guard Villagers hold an Iron's Arms 'n Artifice gun lowered?**
Villager Recruits and Guard Villagers only fire bows, crossbows, and Musket Mod guns—not Iron's Arms 'n Artifice guns (which they swing in melee). Since `0.3.8`, MCA-rendered recruits and guards draw Artifice firearms lowered unless actively using or reloading one, whereas Artifice's own Illificers and Gunslingers raise, aim, and reload them normally. *(For **TaCZ** bullets on `tacz-neoforge 1.2.0-hotfix2`, `0.4.2` fixes Raid proactive targeting and keeps hidden MCA proxies unpickable via `minecraft.living_proxy_pickable`; note that upstream **TACZ Recruits** / **Tacz:Recruits** add-ons have no NeoForge `1.21.1` release.)*

**How do I trade with a Wandering Trader, Vinery Winemaker, Workers merchant, Recruits noble, or species shopkeeper?**
A plain right-click opens MCA's screen for its person, showing MCA's **Trade** button (or **Quests** on a Dwarf King) plus the **Other** button (`0.3.8+`, via `mca.other_button`) and `/mcamobcompat character trade` / `controls`. That opens the native shop/barter/hiring screen for Wandering Traders, Vinery Winemakers, Workers merchants, Recruits nobles, Iron's Spells merchant wizards, Sea Dwellers Mermorphs, Ribbits Merchants/Fishermen, Kobolds, Dwarf's Tyranny shops & King, and Goblin's Tyranny Bartender/Merchant/Blacksmith/Wanderer. *(Trade requires `mca.trader_constraint`; Other requires `mca.other_button`; `/mcamobcompat characters adapters` checks both.)*

**I gave an order inside Guard Villagers / Recruits / Workers and MCA's screen didn't match—or my guard wouldn't follow me without Hero of the Village.**
Make sure you are on version `0.3.4`+. From `0.3.4`, orders synchronize two ways every second and whenever you open MCA's screen, and `[guard_villagers] guardFollowWithoutHero = true` (default) lets bridged guards follow you without Hero of the Village.

**Can I change a serving guard or recruit's age to child in MCA's Villager Editor?**
No—serving NPCs cannot be turned into children (`"Return ... to civilian life before changing their age."`). Run `/mcamobcompat character release` first.

**Why do my Pillagers, Witches, or Illagers not talk when I click them (and how does surrender dialogue work)?**
Active hostile characters only speak when they **provably cannot fight** (`NoAI` set, no target, not aggressive, and not in an active raid) or after **surrendering** (`0.4.0+`) while calm with `[surrender] allowDialogue = true` (`0.4.1+`). Empty-handed right-click on a calmly surrendered enemy lets strangers parley warily and redeem them through dialogue (especially with **MCA: Conversations `2.0.1+`**), while right-clicking with `[surrender] redemptionItem` (`minecraft:emerald`) redeems directly.

**How do I hide the automatic action-bar surrender messages?**
Set `surrender.showSurrenderText = false` in `config/mcamobcompat-client.toml` (`0.4.1+`). That hides only unsolicited automatic action-bar surrender notices for your client while preserving hands-up poses, native white flags, sync, intentional right-click help, and failed redemption messages.

---

## Wandering Traders

**Why can't I set a Wandering Trader's home, marry them, or assign them a chore?**
Wandering Traders are **visitors**, not residents. You must invite them to stay first by earning positive hearts (`> 0`) and choosing **"Ask to stay"** in MCA's dialogue menu or running `/mcamobcompat character settle`.

**I ran `/mcamobcompat character settle` and it said there is no room.**
MCA's own village move-in rule checks for available beds/space in the village you were last in. Add beds/housing in your village or have an operator use `/mcamobcompat characters settle-visitor <target>`.

**Why can't a Visiting Villagers guest settle down like a Wandering Trader?**
Temporary guests from `visitingvillagers` (by `redstone3game`) keep their own visit schedule and sunset/day departure lifecycle, so settlement is intentionally disabled (`"Visiting villagers are temporary guests and cannot settle permanently."`) to prevent permanent population growth or accidental settlement via Wandering Trader paths.

**Why did my Wandering Trader suddenly look like a vanilla trader while invisible?**
When a trader drinks an invisibility potion at dusk, MCA appearance automatically yields to vanilla invisibility so the potion actually hides them instead of rendering an MCA villager model over an invisible trader.

---

## Animals, mounts & rendering

**Why did my MCA villager refuse to mount my SWEM horse (or Alex's Mobs elephant / Icy's horse)?**
Mounts in `#mcamobcompat:player_only_mounts` only let a `Player` steer—putting a villager on them would leave the villager stuck as helpless cargo while the animal wanders under its own AI. Under `[mounts] npcRidingPolicy = REFUSE` (default), mounting is refused with an explanation. Owned or hitched Icy's horses also refuse non-owner villagers.

**My Better Mob Combat animations look wrong on one modded NPC type, or I prefer native models for a specific mob (or all Guards/Recruits/Workers).**
Add that entity ID (e.g., `["recruits:nomad"]`) to `rendering.nativeRenderTypes` in `config/mcamobcompat-client.toml`, toggle `rendering.animationBridge` / `rendering.mcaAppearance`, or set `rendering.keepOriginalGuardRecruitWorkerModels = true` (`0.4.1+`) to keep original models, textures, animations, and armor for **Guard Villagers**, **Villager Recruits**, and **Villager Workers** on your client alone without affecting Guard Ribbits or other NPCs.

---

## Common in-game messages

| Message | Meaning |
|---|---|
| `"Converting an MCA villager into a guard would destroy their family and genetics. Blocked."` | Safe block active with `recruitMcaVillagersAsGuards = false`. |
| `"… is already holding something. Their hand must be empty to take a weapon."` | Empty the MCA villager's main hand before enlisting as a guard. |
| `"… takes orders only from its owner."` | Only the recruit/worker's owner can give Follow/Stay/Move orders. |
| `"… is owned by another player."` | Only the enlister, owner, or an operator can release them. |
| `"Waiting for this character's MCA identity to load."` | The hidden villager is in an unloaded chunk or still loading; try again briefly. |
| `"Return … to civilian life before changing their age."` | Release the enlisted NPC before making them a child in the editor. |
| `"Someone else saved … since you opened the editor. …"` | Another player edited first; the editor reopened with the latest state. |
| `"… keeps no shop of its own."` | `/mcamobcompat character trade` only applies to roles with a shop, barter, quest, or role screen (Wandering Traders, Vinery Winemakers, Workers merchants/Craftsmen/Couriers, Recruits nobles/delivering Messengers/Governors, Iron's Spells wizards, Sea Dwellers Mermorphs, Ribbits Merchants/Fishermen, Kobolds, Dwarf's Tyranny shops/King, and Goblin's Tyranny shops/Wanderer). |
| `"… is hostile and will not talk."` | Pillager, Witch, or Illager can still fight. |
| `"… is busy trading."` / `"… is running from danger."` | Wait until the Wandering Trader finishes trading or fleeing. |
| `"… is only passing through, so they cannot do that."` | Visitor-only refusal; settle the Wandering Trader first. |
| `"… does not know you well enough to settle down here. Talk to them first."` | Raise your hearts with the Wandering Trader above `0` before settling. |
| `"There is no room for … in the village you were last in."` | Village needs more beds/space for the settling trader. |
| `"…'s equipment and cargo (N stacks) do not fit in their own inventory. …"` | Remove extra items from the NPC's native inventory before running `release`. |

---

## Reporting a problem

Before opening a bug report, please gather:
1. Your **Minecraft version**, **loader (Forge or NeoForge)**, **MCA Reborn version**, and **MCA: Mob Compatibility version**.
2. Output of these operator commands in game:
   - `/mcamobcompat status`
   - `/mcamobcompat characters adapters`
   - `/mcamobcompat mca`
   - `/mcamobcompat characters inspect` (aimed at an affected NPC, if applicable)
3. Your full `logs/latest.log` and mod list.
