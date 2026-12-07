# Playing with MCA characters behind native NPCs

With MCA: Mob Compatibility 0.3.0, Guard Villagers' guards, Villager Recruits' recruits and Villager
Workers' workers are MCA people. Each one is still its own mod's NPC: it fights, works, follows and
obeys exactly as that mod made it. Behind it stands a real MCA person with a name, a face, a family,
memories and your hearts with them. From 0.3.1, vanilla Pillagers, Witches and Wandering Traders are MCA people
too, with no other mod needed; they have [their own section](#pillagers-witches-and-wandering-traders). This
guide is for players; server owners will find the options in the [README](../README.md#configuration).

(On the NeoForge 1.21.1 build, Guard Villagers' guards, Villager Recruits' recruits (from 0.3.1),
Pillagers, Witches and Wandering Traders are characters; Villager Workers has no NeoForge 1.21.1 build.)

## What you will see

- **They look like MCA people.** A guard, recruit or worker is drawn as its MCA person: MCA's skin,
  face, hair, clothes and body shape. It keeps its own armour, weapons, pose and mount, and its own
  size: a tall person looks tall but walks and fights like the guard it is. A mounted recruit sits
  facing with its mount, as any rider does. Their names show above them the way MCA shows any
  villager's, under MCA's own name-tag settings. Drawn with its own mod's model instead, a guard shows its
  name always, and a recruit or worker when you look at it, or always where the server turns on
  `showNameTag` for them. If you prefer each mod's
  own models, turn off `mcaAppearance` in your client config (`mcamobcompat-client.toml`); a server can
  also turn the look off per mod. When Townstead is installed, its Roots appearance layers (species rigs,
  attachments, skin tints and overlays, custom eyes, proportions, senior hair, and state forms), life-stage
  scale, and armor livery are also drawn on living MCA characters and can be toggled individually in
  `mcamobcompat-client.toml` (`[rendering] townsteadLayers`, `townsteadScale`, `townsteadLivery`) or disabled
  together under `[modules] townstead` (`mcamobcompat-common.toml`).
- **Click to talk.** A plain right-click opens MCA's own screen for that person: chat, gifts,
  greetings, their family tree, and MCA: Quests, MCA: Conversations and the other MCA addons. Hearts
  you earn are kept with the person.
- **Crouch-click for the native controls.** A crouching right-click opens the NPC's own mod's screen:
  a guard's inventory, a recruit's commands and inventory, or the hire screen for a recruit nobody has
  hired yet. If crouching is awkward, look at the NPC and run `/mcamobcompat character controls`.
- **Shopping.** A Villager Workers merchant is a shop. If you are its customer, not its owner, a
  crouching right-click opens its stall, and so does `/mcamobcompat character trade` while you look at
  it; its owner's crouching click opens its controls. A Recruits noble's shop is its hire screen, which
  every click on a noble opens. From 0.3.5 MCA's own Trade button appears on a merchant's or a noble's
  person too, and opens the same shop.
  Whether the screen opens for you is that mod's own rule: Guard Villagers, for example, opens a
  guard's inventory to a player with enough reputation with it, Hero of the Village, or the guard's
  owner, and a guard you enlisted gives you that reputation, as Guard Villagers' own conversion does.

## Giving orders

MCA's **Follow**, **Stay** and **Move** buttons are carried out by the NPC's own mod, under that mod's
rules:

- A **guard** follows you (Guard Villagers lets a guard follow a Hero of the Village), patrols where
  it stands, or goes back to its own business.
- A **recruit** follows you, holds its position, or wanders. Only the recruit's owner can give it
  orders, exactly as with Recruits' own command screen.
- A **worker** follows you, holds still, or, on Move, **goes back to work**, keeping its work area,
  home and routes.

If the mod refuses an order (for example, you do not own that recruit), MCA's screen goes back to Move
and you are told why. An order you later give through the mod's own screen is never overwritten by an
old MCA order.

## Recruits and workers in the village

- **Recruits defend the village's people.** When a monster attacks or goes for an MCA villager or a
  worker, nearby recruits with nothing else to fight come to their defence, as guards do. They do it
  on their own mod's terms: a recruit on its passive or raid stance, or one told to hold fire, stays
  out of it, and a recruit never turns on its owner, the one it protects, its own team or an ally.
  Against a player it comes only if the server allows it (`retaliateAgainstPlayers`).
- **Workers are villagers to protect.** A worker is a civilian. Guards and recruits defend it as they
  defend an MCA villager, and it is never sent to fight for anybody.
- **Patrols and caravans are visitors.** A recruit of a patrol or a caravan nobody has hired is
  passing through: it has no home in the village until a player hires it. When Recruits sends one
  away, its person goes with it. Someone you knew is remembered; a stranger leaves no trace.
- **The law.** If MCA: Crime restrains someone who serves as a recruit or a worker, they stand still,
  and pick up their old order when the restraint ends. Recruits police a village only if the server
  makes them law enforcement (`lawEnforcement`); workers never do.

## Editing someone's appearance

Hold MCA's **Villager Editor** and right-click the guard, recruit or worker. MCA's own editor opens on
their person. Change their name, skin, clothes, hair, colours or genes, then save: everyone around sees
the change, on the NPC itself.

- Who may edit is the server's choice. By default the owner of an owned NPC may, anyone may edit an
  unowned one, and operators always may.
- Age, traits, personality, mood, memories and family links can only be changed by an operator.
  Changes to them by anyone else are simply not applied.
- If two players edit the same person, the first save wins. The second is refused and their editor
  reopens showing what was saved.
- The editor stays valid for ten minutes by default. Save before walking away.

## Hiring an MCA villager into a native role (enlisting)

An adult MCA villager can take a native job and stay exactly the same person: same name, face, family,
memories and hearts. Nobody is replaced. While serving, the person is hidden behind their new body, and
they come back when their service ends.

- **As a guard:** crouch and right-click the villager while holding a sword or crossbow, the Guard
  Villagers gesture. The villager becomes a real Guard Villagers guard holding that weapon. (A server
  can choose the 0.2 behaviour instead, where the villager just takes MCA's guard job; see
  `guardRecruitmentMode`.)
- **As a recruit or worker:** use Recruits' own hiring at a noble. When the noble's hire picks an MCA
  villager, that same person is hired through Recruits' own payment and becomes your recruit or worker.
  (A server can block that instead; then the hire is refused and nothing is paid.)
- **By command:** look at the villager and run `/mcamobcompat character enlist <role>`, for example
  `guardvillagers:guard`, `recruits:bowman` or `workers:farmer`. Tab completion lists the roles. The
  native mod's own costs and rules apply.

Children cannot enlist, and neither can someone already serving.

Recruits' own conversions never take an MCA villager: a villager who takes a recruit profession at a
Recruits block keeps being themselves (the profession is put back), and jobless MCA villagers never
turn into nobles.

## Promotions

Promote a recruit with Recruits' own promotion screen as usual. Recruits replaces the old recruit with
a new captain, messenger or scout, and the MCA person moves to the new body: same name, face, family,
memories and hearts.

## Coming home: returning to civilian life

Look at an enlisted guard, recruit or worker and run `/mcamobcompat character release`. The person
comes back where the NPC stood: visible again, with their old job, the MCA order they had before (Stay
or Move; a Follow comes back as Move), and everything the NPC carried, moved into their own inventory. Recruits and Workers are told the service
ended through their own dismissal, so your unit counts and work areas are freed.

- The player who enlisted them can send them home, and so can an operator; for a recruit or worker,
  so can its owner. (A guard has no owner in Guard Villagers, only a player it follows.)
- If their inventory cannot hold what the NPC carries, nothing happens, and you are told how many
  stacks the NPC is carrying. Take some out through the NPC's own screen first.
- Going home is not a death: there is no loot, no experience and no grief in their family.

An NPC that was always a guard or recruit (one you did not enlist) has no civilian life to return to.
`release` says so.

## Checking on someone

`/mcamobcompat character info`, while looking at a guard, recruit or worker, shows their name, their
native role, who owns them and what their own mod says they are doing.

## Pillagers, Witches and Wandering Traders

Every vanilla Pillager, Witch (plus Special Mobs' themed Witch variants when `[witches] includeSpecialMobs`
is enabled) and Wandering Trader has an MCA person behind it, drawn as that person in a
raider's, a witch's or a travelling merchant's outfit (MCA's own clothing), with its own weapons, potions,
pose and size. The server can switch any of them off individually; a switched-off Pillager, Witch or trader
is its plain vanilla self again, and the same person comes back when it is switched on.

**Pillagers and Witches stay hostile.** A face is not a truce: a Pillager or Witch fights, patrols, raids,
brews/drinks potions and despawns as in vanilla, and clicking it does nothing new. Witches wear a witch-style
MCA outfit (a brimmed dark hat/hood over their MCA face, laced robes and potion vials). A Pillager's or Witch's
person talks only while it cannot fight at all (an operator switched its AI off, and it has no target and no
raid), and then only talk and gifts, never a ring: a raider or witch takes no orders, jobs, homes or vows.
Killing one is not killing a villager: villagers do not grieve and nobody loses hearts. Its person dies with
it, once, as the outlaw it was.

**Illagers too (0.3.2).** Vindicators, Evokers and Illusioners, and the humanoid Illagers of Illager mods
such as Illager Invasion, Savage & Ravage, It Takes a Pillage, Friends & Foes, Enchant with Mob and Illage
and Spillage, get a person on exactly the Pillager's terms, in a raider's outfit. Their minions, beasts and
machines (vexes, ravagers, golems and the like) stay as they are. The server can switch each vanilla type and
each mod off on its own, under `[illagers]`.

**Voices (0.3.2).** A character drawn as its MCA person speaks with its person's MCA voice, pitched for that
person, wherever MCA's own voice settings use MCA voices. Each player can switch this off on their own client,
for everyone or one kind of character at a time, under `[voices]`.

**Wandering Traders & Vinery Winemakers are visitors.** Vanilla Wandering Traders and (when **[Let's Do] Vinery** is installed) Wandering Winemakers (`vinery:wandering_winemaker`) become visiting MCA characters: a plain right-click opens MCA's screen for the trader's person; a crouching right-click opens the trader's or Winemaker's own shop directly, with its live offers and remaining uses, and MCA's Trade button opens that same shop. Each keeps its llamas or caravan mules (`vinery:mule`), its potions, and its departure timer. While it is trading or running from danger it will not talk, and says so. A visitor has no home or job here, so what only a resident can do (follow, stay, chores, a home or workplace, a ring, adoption) is refused, with an offer in chat to ask them to settle. A trader is not for hire.

**Settling a trader.** Talk to a trader or Winemaker whose person likes you, and MCA's own "Ask to stay" is among the answers: the question MCA otherwise keeps for its adventurers, decided by MCA's own rules. The person may agree, may say no and remember that you asked, or may say there is no room. You can also look at the trader and run `/mcamobcompat character settle`, or click the offer in chat. If the person likes you (your hearts with them are above zero), the village you were last in has room for them, and the trader's belongings fit in their own inventory, the same MCA person steps out where the trader stood as an ordinary resident: visible, with their name, face and memories, and the trader's armour and inventory in their pocket. The travelling shop ends for good, and any caravan's llamas or mules are let go cleanly. From then on they are an ordinary villager, who can be given a home, a job or a ring. An operator can settle a trader with `/mcamobcompat characters settle-visitor`, without the hearts and room checks.

**When they leave.** A trader whose time is up, or a Pillager that despawns, takes its person along.
Nobody dies: a person somebody knew is kept in the world save, and a person nobody met leaves nothing
behind.

## Sea Dwellers Mermorphs (0.3.5)

When **Realm RPG: Sea Dwellers** (`seadwellers`) is installed, underwater Mermorph villagers and traders
join MCA automatically (including in existing worlds) while keeping their original aquatic survival,
movement, and bartering:

- **Default look vs. optional aquatic MCA look:** By default (`[sea_dwellers] useAquaticMcaAppearance = false`),
  Mermorphs keep Sea Dwellers' own 3D model, textures, and animations. Setting `useAquaticMcaAppearance = true`
  in your world's `mcamobcompat-server.toml` switches them cleanly to custom aquatic MCA villagers (with gills,
  scales, fins, role outfits, and subtle bioluminescent accents) without respawning them or losing hearts or
  trade offers; toggling back restores Sea Dwellers' native look just as cleanly.
- **Plain click vs. trading:** A plain right-click opens MCA's villager screen (talk, gifts, hearts, marriage,
  children, Follow/Stay underwater). Click **Trade** inside MCA's screen, crouch + right-click, or run
  `/mcamobcompat character trade` while looking at the trader to barter **1 item at a time** for its normal
  loot crate / goods.
- **Seashells & protection:** Right-clicking with a Seashell (`seashell_of_random` on 1.21.1; `seashell_of_*`
  on 1.20.1) runs Sea Dwellers' own role/variant switch while preserving the Mermorph's MCA identity, name,
  and hearts. Regular MCA villagers are protected from accidental Heart of the Sea conversion underwater, and
  Ocean Dragon quests (`seadwellers:ocean_dragon`), `random_mermorph`, and ocean creatures keep their native
  behavior untouched.

## Messages you may see

| Message | Meaning |
|---|---|
| "… takes orders only from its owner." | You do not own that recruit or worker, so MCA's buttons cannot order it. |
| "… is owned by another player." | Only the player who enlisted them, the NPC's owner, or an operator can send them home. |
| "Waiting for this character's MCA identity to load." | The person behind the NPC is not loaded yet; try again in a moment. |
| "Return … to civilian life before changing their age." | Age changes are refused while serving. |
| "Someone else saved … since you opened the editor. …" | Another player saved first; your editor has reopened on what they saved. |
| "… keeps no shop of its own." | `character trade` works on a Workers merchant or a Recruits noble only. |
| "Native recruitment is unavailable for this mod version." | The installed build of that mod could not be checked; the server log says why. |
| "That is not a native NPC with an MCA character." | You are not looking at a guard, recruit or worker with an MCA person. |
| "… is hostile and will not talk." | A Pillager or Witch that can still fight; its person talks only when it cannot. |
| "… is busy trading." / "… is running from danger." | The trader will talk once that is over. |
| "… is only passing through, so they cannot do that." | Only a resident can do that; settle the trader first. |
| "… does not know you well enough to settle down here. Talk to them first." | Your hearts with the trader's person are not above zero. |
| "There is no room for … in the village you were last in." | MCA's own move-in rule found no room. |
| "…'s MCA character is switched off on this server for now." | The server switched that integration off; the person is kept. |

These are the English texts. Every refusal changes nothing.
