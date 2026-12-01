# MCA: Mob Compatibility — review and implementation plan

Reviewed 2026-11-09 against Forge repository commit `cef6cdf539137af31d972f7a3b9656d2cfda72ec` (`0.3.0`). This is an implementation brief, not a claim that the fixes below have been made.

## 1. Read this first

The mod already implements the central design needed for the requested features: the native guard, recruit, or worker remains the physical **actor**, and a real hidden MCA villager remains the persistent **person**. Workers have their own adapter and MCA villagers can already enlist as workers without losing their MCA identity. Preserve that work. The main problems are incomplete interoperability, several lifecycle and authorization defects, and validation that proves happy paths without proving job output, mounted animation, transport, or interrupted transactions.

Implement the safety and functional corrections before adding clothing and dialogue. Do not replace this architecture with a new NPC entity, clone MCA brains into recruits, or erase the person's original UUID to obtain another mod's functionality.

### Scope and confidence

- **Confirmed / static** means the behavior follows from the reviewed source or inspected dependency bytecode. It does not mean this review reproduced it in a production client.
- **Reported / unverified** means the user's symptom needs a controlled reproduction; the report alone does not establish which installed version or component caused it.
- **Feature gap** means requested behavior is absent, rather than a regression in an implemented feature.
- **Validation gap** means the existing evidence does not establish a compatibility claim.
- P1 is a correctness, authorization, data-preservation, or major compatibility blocker; P2 is a functional inconsistency or robustness problem; P3 is a requested enhancement or documentation improvement. These priorities do not imply exploitability or data loss was observed in a running user world.

The detailed audit covers the Forge source, persistence, adapters, interactions, rendering/networking, classification, threats/mount policy, existing tests, and validation records. Native behavior was checked against the pinned Recruits and Workers jars. Carry On and animation dependency bytecode were also inspected. This is not an exhaustive runtime test of every mod/version combination. The NeoForge repository's parity was checked; its runtime and loader-specific implementation were not separately audited here.

All Java paths below are relative to `src/main/java/dev/otectus/mcamobcompat/` unless they start with `src/`, `docs/`, or another repository-root path. Line references describe the reviewed commit and will move during implementation.

### The six feedback topics

| Feedback | Current assessment | Required outcome |
|---|---|---|
| Carry On cannot pick up guards | Confirmed interaction conflict; transport would also expose a split-identity lifecycle gap | Carry the native actor through Carry On's own rules, preserving the exact MCA person across pickup, placement, unload and restart. See F01 and F07. |
| Workers opens a recruit screen / does not work | Adapter ordering is already correct. Workers uses Recruits infrastructure upstream. Generic screen appearance alone is not proof of misrouting. A merchant trade gesture is definitely displaced, and actual job output is untested. | Preserve native controls, expose job actions clearly, and prove useful output for each worker job. See F02. |
| MCA villagers should take worker jobs without becoming vanilla-looking villagers | Already implemented through enlistment and MCA rendering; incomplete operational evidence | Keep the original person, appearance, family and inventory through a working job and civilian return. See F02/F07/F08. |
| Better Mob Combat animations break when a recruit uses MCA rendering | Strong architectural cause: animation state belongs to the real actor while rendering uses a detached MCA entity | Bridge animation state for the audited stack, or report and offer an explicit native-render fallback for unsupported stacks. See F03. |
| Nomad floats above its horse / body faces incorrectly | Mounted-render path needs correction and visual reproduction | Preserve native mount control and derive correct passenger pose, yaw and seat placement for the MCA model. See F04. |
| Does it solve MCA/Recruits crossfire? | **Not comprehensively.** Current friendly-fire cancellation is Guard Villagers-oriented and does not establish Recruits protection. | Add relationship-aware damage/retaliation handling without making enemy factions invulnerable. See F05. |

Role-specific clothes and soldier dialogue are separate feature gaps, covered by F11/F12. They must not be described as already supported simply because the NPC has an MCA face.

### Architecture constraints

1. MCA owns the canonical character UUID, family, genes, memories, hearts and social state. Native mods own combat, work, ownership, hiring, payment, equipment, formations and menus.
2. One actor has at most one person; one person has at most one actor. An unresolved entity may be unloaded. Never delete or replace it merely because a timer expires.
3. Render views are client-only projections, never live world entities or extra passengers. The native actor keeps its collision dimensions, reach and navigation.
4. Keep dependencies runtime-only. Foreign classes may be reached only through the project's narrow reflective/string-targeted boundaries. New optional bindings/hooks require corresponding exact entries in both `build.gradle` and `NoOptionalModStaticLinkTest`, probe tests, and documented hook contracts. Do not broadly exempt packages from the checks.
5. Prefer upstream APIs/events. Add an optional hook only where the required upstream operation has no adequate event seam; check the exact installed method and descriptor first. Do not fabricate API names or rely on a development-only mapping.
6. Gameplay policy belongs in the SERVER spec. Clients may request actions or choose supported render fallbacks; they cannot authorize ownership, transport, damage immunity or identity changes.
7. Preserve other mods' config files and gamerules. Respect their pickup restrictions, costs, ownership and supported-version limits.
8. Port applicable behavior and tests to `../1.21.1 Ports/MCAMobCompatibility_1.21.1`. Keep unsupported adapters unavailable where no audited platform artifact exists. Recheck upstream availability when implementing; the repository's October availability statement is historical evidence, not a permanent fact.
9. Use additive schema migration and explicit network protocol migration when the persisted or wire format changes. Preserve unknown/newer-schema data read-only. Do not change the mod version or publish/install a release as an incidental part of these fixes.

## 2. Prioritized implementation backlog

| ID | Priority / evidence | Work |
|---|---|---|
| F07 | P1, confirmed | Real transition recovery, persistent quarantine and deferred death settlement |
| F08 | P1, confirmed | Checked native cleanup before civilian return |
| F09 | P1, confirmed | Reauthorize editor saves against current ownership/policy |
| F06 | P1/P2, confirmed | Attribute MCA commands to their sender; handle repeated, rejected and unsupported orders |
| F01 | P1, confirmed conflict; transport untested | Carry On gesture and complete character transport lifecycle |
| F05 | P1, confirmed coverage gap | Recruits crossfire and social-consequence policy |
| F02 | P1/P2, confirmed merchant conflict; job report unverified | Worker controls, merchant trade and operational job validation |
| F03 | P1/P2, architectural gap | Actor animation state in the MCA render path |
| F04 | P2, mounted-render defect | Riding pose, body yaw and seat placement |
| F10 | P2, confirmed | Correlate promotions and settle failures after rekeying |
| F13 | P2, confirmed | Service profession and law-enforcement consistency |
| F14 | P2, confirmed | Restrict animal protection to animals/explicit animal classifications |
| F15 | P2, confirmed | Config activation, capability accuracy and degradation diagnostics |
| F16 | P2, confirmed | Treat store-link success as proxy-spawn commit |
| F17 | P2, confirmed | Preserve exact item stacks in payment refunds |
| F18 | P2, confirmed cache leak/fallback defect | Bound render caches and recover immediately from substitution failure |
| F11 | P3, feature gap | Distinguishable, reversible role clothing |
| F12 | P3, feature gap | Contextual recruit/worker dialogue |
| F19 | P2/P3, validation/documentation gap | Expand evidence and correct compatibility claims |

## 3. Preserve identities and native state first

### F07 — make recovery perform the promised transition, not merely rename its stage

**Evidence.** `bridge/GuardIdentityData.java:289–300` inserts an enlisted person's `proxyUuid` into the canonical index before commitment. `character/CharacterTransitions.java:742–754` settles an interrupted pre-commit journal as `ROLLED_BACK`, without undoing that provisional association or scheduling entity cleanup. `stateBeforeTransition` is not persisted, and terminal settlement falls back to ACTIVE (`GuardIdentityData.java:558–562`). `bridge/GuardProxy.java:166–190` can subsequently reconstruct the association from that index. Thus a transaction labelled rolled back can still hide/relink its person, or leave an actor waiting indefinitely for the recorded person.

Two related defects require the same recovery foundation:

- `CharacterTransitions.repairLink`, at `:778–802`, only logs the `QUARANTINE` decision. It does not create the quarantine reported by diagnostics or persist it across restarts. Current quarantine construction is load-time logic in `GuardIdentityData.java:148–197`.
- `event/GuardDamageRelayHandler.java:195–219` marks a record deceased and returns if its person cannot be resolved. No durable pending operation completes MCA's death when that person later loads. This matters whenever a pair is separated, including transport.

**Implementation.**

1. Separate a pending identity reference from the committed `proxyUuid` and canonical reverse index. A pending association must not authorize `GuardProxy.isProxy`, relinking, hiding or interaction routing.
2. Persist sufficient before-state and explicit recovery work for each transition. Resolve from journal stage **and** entity transaction/generation stamps; do not infer commitment from a provisional index alone. Pre-commit cleanup must remain pending until its entities load or an operator resolves an actual conflict.
3. Make recovery idempotent. It must converge after any repeated load order: actor first, person first, both loaded, neither loaded. Never invent refunds or restore guessed inventories after an unclean stop.
4. Add a durable quarantine operation carrying the conflicting actor/person UUIDs, generations, transaction and reason. Remove ambiguous canonical claims from active lookup and make creation, editing, rendering association and transitions refuse the conflict. Report it once and expose it in `characters inspect/status/repair`.
5. Persist pending confirmed-death finalization when the person is unavailable. On its next load, apply MCA's death/social consequences once, clear association/index state and settle the operation. Preserve the existing rule that cancelled deaths/totems are not final deaths.
6. Migrate schema 4 records conservatively. A terminal pre-commit record with contradictory evidence is repairable/quarantined, not automatically promoted into a committed live pair.

**Acceptance.** Add tests that actually serialize/reload SavedData and entities at PREPARED, ACTOR_READY, ASSOCIATION_COMMITTED and CLEANED, including mixed old/new entity, store and player saves. Assert actor/person counts, UUIDs, visibility, journal status, possessions and indexes. A pure `TransitionRecovery` enum test is insufficient. Kill an actor while its person is unloaded; reload the person and prove exactly one MCA death and no living orphan. Save/reload a runtime conflict and prove it remains quarantined with both conflicting identities visible to diagnostics.

### F08 — stop civilian return when native cleanup fails

**Evidence.** `CharacterTransitions.java:398–419` proceeds through native release, item transfer and actor removal without a structured release outcome. `integration/recruits/RecruitsAdapter.java:336–342` ignores the boolean from `RecruitsBinding.disband`. `integration/workers/WorkersBinding.java:117–141` swallows and retires failed work/home-release calls; `WorkersAdapter.java:122–128` continues. Workers' inherited transition capability checks Recruits dismissal, not the required worker cleanup bindings.

**Implementation.**

1. Introduce a structured adapter cleanup result: success, refusal before mutation, or partial/uncertain mutation with evidence. Make return eligibility require all operations needed by that actor type, including complete inventory access and worker assignment cleanup.
2. Validate inventory capacity and bindings before native mutation. Preserve exact stacks. Never silently fall back to equipment-only inventory transfer if the native inventory read failed: that would lose carried contents when the actor is discarded.
3. Stop before transfer, unlink, reveal or discard on an unmutated failure. If an upstream operation partially mutated state, keep the transaction open in an explicit repair state; retain the actor and exact evidence instead of reporting success or attempting a speculative inverse.
4. Release worker home/work reservations, native group/unit accounting and chunk tickets once. Treat ticket release as part of a successful role departure, not as a substitute for successful dismissal.

**Acceptance.** Inject missing/throwing dismissal, inventory, work-area and home-area bindings. Verify failure messages, actor/person survival, no item loss/duplication, and truthful native reservations. Verify normal release frees the job/home for another worker and restores the same civilian. Include full inventories and an upstream cancellation/partial-operation case.

### F09 — recheck editor permission at save time

**Evidence.** `character/McaEditorBridge.java:78–119` checks policy and owner when opening; `:125–188` checks session, distance, generation and revision at save without recomputing that authorization. An editor opened on an unowned actor can remain usable after somebody else hires it, or after policy changes to OPERATORS.

**Implementation.** Re-resolve the live adapter/actor, current owner, current server policy and permission level immediately before rebuilding/applying a save. An old session is not continuing authority. Invalidate denied sessions and do not reopen them unless the player is still authorized. Preserve the current payload whitelist, numeric validation, canonical identity, age restrictions and concurrent-revision checks. Ensure the return hook cannot finalize a rejected save.

**Acceptance.** Two clients: A opens an unowned actor's editor; B hires it; A saves. Assert no mutation/revision increase. Repeat for policy reload, operator permission loss, release/promotion, out-of-range movement and two simultaneous saves. Test legitimate cosmetic editing and admin editing as controls.

### F10 — correlate promotions and survive failures after actor rekeying

**Evidence.** `character/CharacterTransitions.java:631–645` matches a replacement by exact position and owner, without checking the captured group. `:649–687` rekeys the record inside a larger operation. If a later operation throws, tick-end cleanup at `:695–733` searches only the old actor UUID, can miss the rekeyed record, and clears the bracket.

**Implementation.**

- Associate a replacement with its actual synchronous promotion context/token, source UUID, owner, expected group and permitted replacement role. Use position only as corroborating evidence, not the identity key. If the upstream event lacks adequate destination information, audit a narrow hook around the replacement operation and document its descriptor/contract.
- Keep a direct transaction/current-record reference in the replacement bracket. After rekey, all cleanup must use the current key. Every exception must roll forward a proven commit or restore the verified source; otherwise persist a repair state.
- Avoid naming a nearby unrelated recruit as the replacement, even when owned by the same player. Do not depend on exact floating-point position equality.

**Acceptance.** Promote two colocated same-owner units in different groups; add an unrelated nested entity join; test a small spawn offset. Inject failure immediately after rekey and before association commit. Require exactly one intended actor/person association and a settled or explicitly repairable journal, with no duplicate equipment or unit count.

### F16 — commit proxy creation only after the store accepts the association

**Evidence.** `bridge/GuardProxy.java:304–348` adds the new person to the world and then seeds/marks the actor while ignoring `GuardIdentityStore.link`'s result. A rejected link can leave a hidden person/family node and an actor key without a valid store association.

**Implementation.** Make verified store-link success the commit gate. Check reentrant changes after entity-add callbacks. On rejection, remove only the newly created proxy/family node and this attempt's actor keys, and restore uncommitted seed state. Do not remove another transaction's valid association. Publish the pair only after commitment.

**Acceptance.** Inject store-link rejection after a successful entity join, and a listener that changes the record during join. Assert no orphan, no extra MCA family node, no misleading seeded state, and no broadcast of a rejected pair.

### F17 — refund exact stacks

**Evidence.** `character/PlayerReceipts.java:27–72` aggregates by `Item`, stores ID/count and reconstructs default stacks. Custom names, NBT, enchantments or modded currency state are lost on rollback despite the exact-refund claim.

**Implementation.** Record exact removed stack deltas, including serialized item data, rather than counts by registry ID. Keep distinct variants separate. Bound and validate receipt data, migrate old receipts without inventing missing tags, and mark refunds idempotently. Preserve native payment rules; a before/after diff must not accidentally compensate unrelated inventory mutations from a listener.

**Acceptance.** Consume part of one of two same-item stacks with different data, force a rejected hire, and compare all stack data/counts after refund. Test a full inventory/drop fallback, repeated rollback, and the documented no-automatic-refund policy after ambiguous crash recovery.

## 4. Repair interaction and command compatibility

### F01 — Carry On needs gesture arbitration and transport support

**Evidence.** `event/GuardBridgeHandler.java:103–110` subscribes to both interaction events at HIGHEST. `:183–219` consumes the client/server crouch gesture and opens a native menu. Carry On 2.1.2.7's `CommonEvents.onEntityRightClick` handles `EntityInteract` and returns for an already cancelled event. The earlier consumed `EntityInteractSpecific` also prevents the ordinary fallback interaction from being reached. Carry On's pickup stores actor NBT, then removes it with `UNLOADED_WITH_PLAYER`; placement constructs an entity from that saved NBT. This is not a `DISCARDED` death or civilian return. [Carry On Forge interaction source](https://github.com/Tschipp/CarryOn/blob/1.20/Forge/src/main/java/tschipp/carryon/events/CommonEvents.java), [pickup source](https://github.com/Tschipp/CarryOn/blob/1.20/Common/src/main/java/tschipp/carryon/common/carry/PickupHandler.java).

`event/GuardProxyHandler.java:89–109,190–223` and `bridge/GuardProxy.java:157–191,252–265` can reconnect loaded partners but have no transport rendezvous when the old person chunk is unloaded. The guard remains linked to an unresolved person and no replacement is correctly allowed. Fixing only event priority would expose this gap.

**Implementation.**

1. Add an optional Carry On integration with an audited binding/probe and explicit availability diagnostics. Use its real configured pickup-key state, including remapping, empty-hand conditions and carrying state. Do not equate all crouching with a pickup request.
2. Define interaction precedence: explicit editor/tool actions; a valid Carry On pickup/place request; native controls; MCA social interaction. Route Carry On to the visible actor only. Never allow independent pickup of a hidden person.
3. Coordinate both interaction-event variants and both logical sides. Do not globally lower the router priority or uncancel somebody else's cancellation. If invoking upstream pickup directly, use the audited upstream operation and its cancellation callback, verify the result, and preserve all restrictions, ownership checks, custom pickup conditions and blacklist/size rules. Refused pickup must not consume an unrelated successful native/MCA action or duplicate a click.
4. Add a durable transported/suspended association with carrier, actor/person UUIDs, generation, source dimension and source person location. Keep the same person. Protect the suspended person from independent interaction, social damage/death, autonomous conversion and accidental new pairing while its actor is serialized.
5. At placement, reconcile the actor's saved association with the store. Resolve the original person at the recorded source location, using a bounded temporary chunk ticket only for a known operation if needed; move that same person to the destination. Never indefinitely force-load the old area or recreate the person because lookup was initially empty.
6. Handle pickup rejection, placement rejection, carrier logout/death, restart while carrying, cross-dimension placement and stale/duplicate actor NBT. Transport is neither dismissal nor actor death. Reject a conflicting duplicate and expose repair evidence.
7. Integrate deferred death from F07. Ensure an actor legitimately killed after placement cannot leave a surviving hidden person. Add a deliberate render path for carried actors; they may be drawn outside ordinary world rendering and without their person tracked nearby.

**Acceptance.** With Carry On absent, current interaction behavior remains functional. With the audited version present, test adopted and enlisted guards, recruits and workers; normal and remapped pickup keys; permitted and blacklisted actors; occupied hands; cancelled pickups; protected ownership; repeated pickup/place. Move far enough to unload the source chunk and cross a dimension, restart while carrying, then place. Compare canonical UUID, name, genes, clothing, hearts, family, native owner/group/job assignments, health and every inventory stack. Require one actor, one person, no menu on successful pickup, no duplicate drops and no leaked chunk tickets. Include carrier and observer clients and carried-model appearance.

### F02 — preserve the Workers interface and prove jobs actually run

**What already works.** `character/NativeCharacterAdapters.java` asks Workers before Recruits. `WorkersAdapter.supports` requires the `workers` namespace and actual worker base class; the Recruits adapter requires its own namespace. Do not “fix” the report by reversing the order, classifying every recruit as a worker, or replacing the native GUI with a generic inventory.

The inspected Workers 2.0.3 bytecode delegates ordinary worker interaction to its Recruits superclass. `WorkersMain.clientSetup` registers `WorkerCommandScreen` with Recruits' `CommandCategoryManager`. A Recruits-shaped inventory is therefore expected for this version. The report may concern an older Workers version, the missing work category, instructions, or actual lost functionality; reproduce before assigning that cause.

**Confirmed conflict.** Workers' `MerchantEntity.mobInteract` opens trading only when the player is not crouching. This mod sends that ordinary click to MCA, and the documented crouch/`character controls` paths invoke crouching management. Native trading is displaced from the documented gestures; holding an item that happens to bypass the router is not a usable trade design. Relevant code: `GuardBridgeHandler.java:166–250`, `RecruitsAdapter.java:175–181`, `NativeCharacterAdapter.java:134–149`, `command/CharacterCommands.java:147–161`.

**Implementation.**

1. Reproduce hired/unhired worker interactions with bridge on/off, the pinned 2.0.3 stack, and the user's actual version if available. Record screen/menu class, actor type, selected adapter, ownership and presence of the upstream work category. Clearly diagnose unsupported older worker designs instead of silently claiming full support.
2. Add explicit native action capabilities rather than assuming every role has one “native screen”: hire, inventory/orders, work management, merchant trading and courier route management as actually supported upstream. Retain a discoverable command/action to open each relevant native function with normal permission and distance checks.
3. Keep MCA social interaction accessible. For merchant trading, supply a dedicated action/command or clearly documented gesture that replays the actual non-crouching actor interaction without accidentally opening it twice. Do not require a random held item to reach it.
4. Let Workers own assignments, tool requirements, home/storage/route configuration and production. Audit native tools inherited from Recruits as well as `workers:` items; a namespace-only bypass can omit shared controls or capture items that are not controls. Add only demonstrated, version-aware routing rules.
5. Keep `MOVE -> working state 6`, Follow and Stay, but fix command delivery through F06. Actual native movement/work must resume, not just its state integer.
6. Exercise enlistment of an existing MCA adult into each supported worker job and return through F08. The person keeps its civilian inventory and family; native cargo is transferred once on return, with a clear no-room refusal.

**Acceptance.** Build small deterministic work fixtures for farmer, lumberjack, miner, builder, fisherman, animal farmer, cook, courier and merchant. Provide the upstream-required tools, areas, permissions, inputs and storage. Compare bridged actors with equivalent native-render/unbridged controls. Verify real harvested/mined/built/cooked/delivered/traded outputs and resource consumption, not merely `isWorking()` or a follow-state number. Test inventory-full, unavailable storage, follow/stay interruption, work resume, chunk unload, restart and civilian return. Prove both merchant customer trade and owner management are reachable. Capture native UI/screenshots from production clients.

### F06 — orders need authenticated events, not inferred intent

**Evidence.** `character/CharacterCommandRouter.java:115–177` polls MCA movement state, remembers an intent before applying it, and treats `LAST_INTERACTION` as the sender for Stay/Move. Two players can open the same person's screen: a command sent by the first is attributed to the most recent viewer. An unauthorized player's command can therefore be evaluated under the owner's UUID, or the owner's command rejected under someone else's UUID. This follows from the routing logic; a production two-client reproduction remains required.

Other confirmed delivery problems:

- Repeating the same MCA order after a native order is ignored when `intent.equals(applied)` (`:149–160`). State equality cannot distinguish an old order from a new click with the same value.
- Only REFUSED non-MOVE results are repaired/reported (`:172–177`). Unsupported noble commands, failed bindings and refused MOVE can leave misleading MCA state and no feedback.
- The offline branch sends FOLLOW with a null initiator (`:134–142`); Recruits rejects it (`RecruitsAdapter.java:154–155`). It does not implement the router's claimed stop-following behavior.

**Implementation.**

1. Capture the actual authenticated server-side command request, actor/person association, sender and sequence at the MCA movement-command boundary. Audit the pinned MCA versions for an event/API first; if none exists, add a narrow optional command hook with an exact contract and fail-safe capability gate. An arbitrary UUID inside a client payload is not the authenticated sender.
2. Check current owner/native command permission, actor alive/loaded state, dimension/reach and active association on every command. Do not authorize from “last viewer,” cached follow target or a previous editor session.
3. Apply each accepted command once. Record its sequence/result only after evaluation. A new same-value order must work; a duplicate packet must not repeat payment, work-state side effects or feedback. Native orders issued later must remain effective until a new MCA request arrives.
4. Handle APPLIED, REFUSED and UNSUPPORTED distinctly for all movement commands. Restore a truthful MCA UI state on failure and send a localized reason. Do not loop or replay a rejected command on each heartbeat.
5. Decide and document offline-follow semantics using the native mod's actual behavior. Either preserve its native offline follow policy or suspend safely with an explicit server-owned operation; do not forge a player command with a null sender. Reconnection must not overwrite a newer native command.
6. Initialize command tracking at association creation, so an initial order before the first slow heartbeat is not swallowed as a baseline. Clear/rebind command epochs on promotion, release and transport.

**Acceptance.** Two clients open the same actor in both orders, then each sends Follow/Stay/Move. Only the authorized sender controls it. Test owner command -> native override -> same owner MCA command, rapid orders between heartbeats, replayed packets, missing binding, noble, unauthorized MOVE, offline/rejoin, promotion and restart. Verify both actual native behavior and displayed MCA state.

## 5. Define combat and role behavior consistently

### F05 — implement Recruits crossfire protection without disabling faction combat

**Evidence.** `event/GuardDefenseHandler.java:57–94` requires a guard classification and `GuardVillagersModule.preventsFriendlyFire()`. The shipped `src/main/resources/data/mcamobcompat/tags/entity_types/guard.json` contains only `guardvillagers:guard`, and the module requires Guard Villagers to be present. Recruits-only installations therefore receive no general crossfire protection from this handler. It also excludes proxy victims and does not implement the reverse MCA-to-recruit relationship rule. `RecruitsAdapter.relaysSocialConsequences` is a separate hurt/social filter; it does not cancel projectile damage.

**Implementation.**

1. Add one server-side combat relationship policy shared by target choice, early damage cancellation, retaliation/alerts and social relay. Resolve an identity to its actor and a projectile to its responsible shooter before evaluating relationships. Deduplicate actor/person consequences.
2. Read native owner/group/team/faction hostility through audited bindings. Distinguish ally, neutral civilian and explicit enemy. A different scoreboard team is not by itself a declaration of war; `RecruitsAdapter.java:227` currently treats non-allied teams as sufficient to suppress social consequences.
3. Specify defaults explicitly: protect allied accidental fire and neutral MCA civilians from incidental Recruits crossfire; allow explicitly hostile faction combat and supported deliberate attack orders. Keep the policy independently configurable from Guard Villagers. If hostility cannot be determined, report the limitation and apply a documented conservative rule, not blanket “every recruit is friendly.”
4. Cancel protected hits early enough to avoid health loss, knockback, anger, MCA hurt memories, gossip/hearts loss, crime reports and guard-alert escalation. Test exact Forge event ordering against damage relay, target redirection and the loaded siblings. Include indirect/projectile shooters and multi-target combat-mod hits.
5. Handle both directions: recruit -> ordinary MCA villager; MCA guard/archer -> friendly recruit/worker; native actor -> another MCA-faced actor; damage selected on a hidden identity. Preserve attacks on enemies rendered as MCA.
6. Do not put every recruit into the global guard tag to obtain immunity. That would entangle conversion/defense/law enforcement and break enemy factions. Keep combat relationship, civilian protection and policing as separate decisions.

**Acceptance.** Fire an allied archer through an MCA civilian at a hostile mob and verify no injury, knockback or retaliation chain. Repeat with an MCA archer and a friendly recruit/worker. Test neutral and enemy factions, same/different owners, unowned actors, native-render and MCA-render modes, direct and splash/melee-area damage, hidden-person intersections, and Guard Villagers absent/present. Confirm enemy recruits still fight and die normally. With MCA: Crime/Reputation present, accidental protected hits must not generate sanctions; genuine assaults must still do so.

### F13 — make profession and law-enforcement state reflect the current service policy

**Evidence.** `WorkersAdapter.java:103–104` returns no profession override for an enlisted person. A former MCA guard can remain `mca:guard` while employed as a worker, despite the documented “never law enforcement” rule. `RecruitsAdapter.java:194–198` similarly leaves an enlisted identity unchanged when `lawEnforcement` becomes false after previously setting it true. `GuardProxySync.java:255–258` treats null as “leave unchanged.” Eligibility does not exclude such adult professions.

Separately, `RecruitsAdapter.java:202–203` rejects every player addon target even with law enforcement enabled. The compatibility document suggests addon pursuit works with that option, but an MCA: Crime player suspect cannot be handed to the recruit through this path.

**Implementation.** Separate saved civilian profession from effective serving profession. Compute a deterministic serving projection from adapter, origin and current policy. Remove stale policing state when the option turns off; ensure workers are non-policing while serving and restore their exact prior profession on release. Explicitly decide how former MCA combat professions are projected. Clothing must never depend on assigning a fake policing profession.

For recruit law enforcement, either implement verified lawful player pursuit with faction/ownership safeguards and native target permissions, or narrow the advertised capability to what works. Do not blindly accept every player target. Keep the default off.

**Acceptance.** Enlist an MCA guard/archer as a worker and a recruit; toggle law enforcement on/off; reload/restart; release. Check the profession, advertised capability and actual Crime/Reputation treatment at each step. Test valid suspect pursuit and an unrelated/enemy-faction policing request separately.

### F14 — animal safety currently also protects named non-animals

**Evidence.** `event/ChoreSafetyHandler.java:63–80,123–134` sends any living victim into `ChoreProtectionPolicy`, where custom name/ownership/lead can grant protection without an animal check. Thus a named hostile mob attacking a different villager can be immune to an MCA guard's intervention until it targets that guard. This conflicts with `protectNamedAnimals` and the hunter-safety description. `classification/OwnedAnimalProvider.java:30–33` likewise treats any non-horse `OwnableEntity` as a pet.

**Implementation.** Define an explicit animal domain using supported vanilla animal types and intentional animal tags/providers, with exclusions for players and humanoid characters. Apply animal-specific name/ownership/lead protection only in that domain. Preserve an explicit datapack opt-in for unusual modded animals; do not silently make every owned humanoid a pet. Keep hostile/self-defense decisions separate from the crossfire policy.

**Acceptance.** A named zombie threatening a civilian remains attackable by an MCA guard. Owned/named horses, pets and livestock remain protected from inappropriate hunting. A named or owned enemy recruit must not gain animal immunity. Include a supported modded animal outside a vanilla inheritance assumption.

### F15 — make live configuration and reported capabilities truthful

**Evidence.** `integration/IntegrationModule.java:91–98` calls `onActivated()` only during initial detection. `McaMobCompat.java:116–121` invalidates caches on config reload but does not activate newly enabled bindings/listeners. Recruits disabled at startup with Workers also disabled, then enabled at runtime, can have no resolved binding or promotion listener. Failure inside activation also does not make `isActive()` false. `NativeCharacterAdapter.java:105–114` advertises EDITOR unconditionally, independently of whether its required hook is armed. F08 exposes a similar problem in Workers release capability.

**Implementation.** Choose a truthful lifecycle: support idempotent server-thread activation on enable and define safe disable behavior for existing pairs, or explicitly mark options as restart-required. Do not claim immediate activation while only clearing caches. Separate installed/enabled/bound/operational state; derive each capability from its actual prerequisites and current binding health. Retired bindings must invalidate dependent capabilities/cache decisions. Disabling presentation must not discard an enlisted person or replace it on re-enable.

Also resolve the client routing ambiguity in `GuardBridgeHandler.java:132–134`: it ORs the server pair decision with locally computed bridge policy. `ProxyPairs.clientRoutesGuard` (`network/ProxyPairs.java:247–251`) collapses both “no decision yet” and “server disabled routing” into false. A known server-disabled decision must not be overridden by a client COMMON module setting. Represent pending/enabled/disabled policy distinctly and synchronize any required server module policy, including for actors without a pair. Test actual packet flow before selecting the pending-policy behavior; consuming the positional click can suppress the native fallback click.

**Acceptance.** Start with both integrations disabled, enable each, then use its interactions/transitions. Disable while actors exist, restart, re-enable and compare identities. Simulate a missing editor hook and worker cleanup method; diagnostics and client capabilities must match the actual allowed operations. Test opposite server/client COMMON settings, a known disabled pair, and first interaction before the pairing packet arrives; native controls must remain reachable and the server must remain authoritative.

## 6. Render the person's appearance using the actor's real animation

### F03 — connect the detached render view to the actor's animation state

**Evidence.** `client/CharacterRenderHandler.java:143–160` passes the detached MCA view to MCA's renderer. `client/NativePoseAdapter.java:51–100` copies vanilla pose/equipment fields only. In inspected Better Mob Combat 1.3.0 bytecode, `BMCClientNetworkHandler.handleAttackAnimation` resolves the real mob runtime ID and starts its attack animation. Mob Player Animator 1.3.3's renderer/model mixins obtain animation state through `PlayerAnimatorHelper.getAnimation(renderedEntity)`. That rendered entity is now the view, which has no actor animation stack. Copying `attackAnim` does not transfer a Player Animator animation.

Better Mob Combat's published dependency requirement includes Mob Player Animator; this is the animation stack to reproduce, rather than Better Combat alone. [Better Mob Combat project description](https://modrinth.com/mod/better-mob-combat).

**Implementation.**

1. Add a client render context containing the current actor, person and exact detached view. Scope it to one render invocation and restore the previous context in `finally`; support nested portrait/world renders. Never use a global “last actor” or spatial match.
2. For the audited MPA version, the narrow implementation candidate is an optional string-targeted hook at `me.Thelnfamous1.mobplayeranimator.api.PlayerAnimatorHelper.getAnimation(LivingEntity)`, whose inspected return type is `dev.kosmx.playerAnim.impl.animation.AnimationApplier`. A `@ModifyVariable` at HEAD with `argsOnly = true` can map **only the exact current view** to its actor. Pin the complete method descriptor in the probe test and verify it again against the chosen production artifact. The handler's argument/return types remain vanilla `LivingEntity`; foreign types stay behind the allowed string boundary.
3. Register this as a client-only optional mixin, owned by `mobplayeranimator` in `HookPlugin`, with a counted `Hooks` contract and startup/runtime diagnostics. Extend hook counting/tests for this injector shape. No BMC-specific damage or attack packet rewrite is necessary for this route.
4. Preserve MPA's existing MCA model handling. Use the actor's stack, progress and tick clock without ticking or triggering another attack on the view. Ensure torso/model-part queries and weapon/arm layers see consistent state. Never move hit detection, damage, cooldowns or AI onto the view.
5. Keep no-animation-mod behavior intact. For an incompatible animation helper/model version, expose a precise unsupported capability and a configurable per-integration or per-type native-render fallback. Existing global `mcaAppearance=false` remains a diagnostic/control, but it is not a completed animation fix.
6. Audit other reported animation mods independently. Do not promise arbitrary GeckoLib rigs or unrelated animation systems work through the same bridge. Publish exact tested tuples and separate upstream version incompatibilities from substitution defects.

**Acceptance.** Pin all jars on both server and client: BMC 1.3.0, MPA 1.3.3 and a mutually compatible Better Combat/Player Animator/other required dependency tuple. Record hashes. Place a native recruit control, an ordinary MCA villager and an MCA-faced recruit with identical supported weapons. Test idle/walk, multiple melee combos, two-handed attacks, offhand, shield, bow/crossbow, hurt/death and mounted attacks where supported upstream. Capture frames/video plus targeted diagnostics proving animation lookup maps the view to the intended actor. Use two clients, promotion, retracking and a resource reload. Test the mods absent and an unrecognized helper descriptor without dedicated-server client-class loading or a crash.

### F04 — use correct vehicle semantics and measure the reported floating

**Evidence.** `client/NativePoseAdapter.java:118–129` seats every view on a detached minecart. Vanilla's living renderer applies living-mount body-yaw correction only when the vehicle is a `LivingEntity`; the Nomad's real horse meets that condition, the view's minecart does not. This explains a real facing discrepancy.

The vertical report is not fully explained by the reviewed source. Actor position is already copied (`:52–58`) and the replacement renderer uses the actor's render-event matrix. A blanket additional horse/Y offset could apply the mount offset twice. Treat floating as a separate visual reproduction requirement.

**Implementation.**

1. Keep the view detached from the actual mount. For a real living vehicle, use a detached living seat, such as an inert ArmorStand or a minimal suitable living projection, and copy the real mount's current/previous body rotations every frame. For boats/minecarts, preserve nonliving-vehicle semantics. Mirror whether the real vehicle wants the rider seated.
2. Correctly handle mounting, dismounting and switching vehicle categories while reusing the view. Copy interpolation values consistently and retain the actor's actual head/body distinction. Apply only transforms the original render pipeline has not already applied.
3. Reproduce the vertical issue with a normal-size MCA person first. Capture actor/view interpolated positions, actual mount attachment height, applied model scale, sitting pose, genetics and saddle-relative visual position. Compare against the same Nomad rendered natively and an ordinary MCA horse rider.
4. If an MCA model anchor differs from the native actor anchor, implement a documented visual offset derived from those anchors/scales, bounded to the relevant render path. Do not change the server hitbox, move the real actor, mount the hidden person, or apply a universal unexplained Y constant.
5. Keep world pose separate from portrait preview pose: a screen-controlled rotation must not be replaced by the horse's rotation in the world.

**Acceptance.** Record a horse turning through 180 degrees, walking, standing, rearing if supported, and crossing yaw wraparound. Observe rider body/head at multiple partial ticks from two clients. Test Nomad and Horseman, both model genders, short/tall genetics, armor, alternate supported horses, boats/minecarts and vehicles with `shouldRiderSit=false`. Test dismount/remount and resource reload. Require normal seat contact and no backward body snap; document any native control's own limitations separately.

### F18 — remove mounted-view retention and make failure fallback immediate

**Evidence.** `NativePoseAdapter.java:41–42` stores seats in a `WeakHashMap<Villager, Entity>`. Each strongly held seat retains its passenger view after `view.startRiding(seat, true)` (`:123–126`). The value therefore keeps the weak key alive. `CharacterRenderViews` eviction does not break that relationship, so ever-mounted views can survive until logout/level clear despite the advertised cache bounds.

`CharacterRenderHandler.java:120–121` cancels the native render before substitution. A caught exception at `:161–165` marks the type failed but leaves that frame cancelled. Only later frames fall back, contrary to the “never invisible” claim.

**Implementation.**

- Prefer removing the global seat map: let the view reference its own detached vehicle, with no externally rooted map keeping the seat/view cycle alive. Otherwise explicitly unseat/remove on every idle/LRU eviction, association invalidation, appearance rebuild, resource reload and level exit.
- Return a render outcome. On world substitution failure, restore the pose/model/context and allow the native actor to render in the same invocation. If partial geometry was emitted, avoid compounding it and document the failure path; do not expose a hidden person's independent render. Portraits need their existing actor fallback with the identity remaining cancelled.
- Add a resource-reload lifecycle that clears stale views/model-derived state and gives previously failed types a controlled retry. This is needed to validate successful recovery after resource fixes; no current production evidence establishes it.
- Preserve exact UUID/runtime-ID/dimension/generation matching in `ClientProxyPairs`. Add role-packet changes without weakening stale-generation rejection or hidden-person identification. No new client-pair ordering defect was established by this audit; these are regression constraints.

**Acceptance.** Cycle more than the view-cache limit of distinct mounted characters through render/retracking/eviction and inspect retained view/seat counts; they must return to the intended bound after collection. Force one MCA renderer failure and prove native fallback without a missing actor or leaked pose/context. Reload resources and verify views, outfits and animations recover. Test two clients, dimension switches, logout/rejoin and delayed/stale pairing messages.

## 7. Add role presentation without rewriting the person

### F11 — distinguish recruits, workers, nobles and cooks through reversible clothing

**Evidence.** Role/activity is inspected server-side (`character/NativeRoleState.java`, `RecruitsAdapter.java:130–143`, `WorkersAdapter.java:88–94`), but `network/ProxyPairs.java:90–106` does not carry a presentation role. `CharacterRenderViews.java:150–174` copies the person's appearance without role styling. There are no role outfit resources or selection policy.

**Implementation.**

1. Introduce a small loader-neutral presentation model with stable IDs, initially ordinary/default, recruit, worker, noble and chef. Derive it from the actual adapter/entity role: `recruits:villager_noble` is noble and `workers:cook` is chef. Leave room for per-job distinctions through data, rather than adding hard-coded branches throughout rendering.
2. Carry the server-authoritative presentation ID and relevant revision/capability with the pair. Bump protocol 2 to a new protocol for the changed wire format, including all client/server acceptance predicates and tests. Handle unknown role IDs with a safe default; do not send family/hearts/native inventory merely to select clothing.
3. Apply the effective role clothing only to the detached render view. Keep the person's original clothing and profession untouched. Add audited clothing get/set binding support in `McaBinding`, and verify the correct MCA resource identifier/layout for each supported version rather than assuming a vanilla villager texture can be used.
4. Reconcile the view in this order: restore/copy authoritative person appearance; apply authorized cosmetic preferences; apply the role presentation overlay if enabled; then pose/render. A view-only nondefault clothes value must not trigger `CharacterRenderViews.java:162–168` into recreating the view every frame.
5. Provide original or appropriately licensed MCA-compatible textures: a recognizable soldier outfit, practical worker clothing, noble robes and chef clothing. Respect supported model/gender variants, genetics scaling, armor layers, dyed clothing and resource-pack overrides. A custom full skin should remain intact unless the user explicitly opts into an overlay compatible with it.
6. Define precedence and persistence: explicit per-character appearance choice > enabled role default > original MCA clothing. Global/server role-outfit settings and a client visual fallback must be understandable. Existing characters' customized clothes must not be silently overwritten during migration; offer an explicit opt-in/reset where provenance is unknown.
7. Preserve the original outfit through promotion, worker job changes, editor save, transport and release. MCA's editor should edit the person's base appearance; label that behavior if the active role overlay obscures the edited outfit. Provide a way to preview/disable the role overlay without relinquishing the job.

**Acceptance.** Show a recruit, worker, noble and cook simultaneously and distinguish them at normal gameplay distance with name tags off. Test both supported body variants, genetics extremes, armor, custom skins, dyes and a resource pack. Verify two-client convergence, promotion/job change, editor save, reload/restart and civilian return. Compare the identity's original clothing data before/after every operation. Confirm toggling outfits does not alter policing, AI, faction or family state.

### F12 — contextual dialogue must know role, ownership and current service

**Evidence.** Ordinary MCA dialogue runs on the hidden person. No native-role dialogue context or resource layer is provided. A default adopted soldier/worker has no MCA profession, while an enlisted one keeps its previous profession. Neither represents “this player commands my legion.” A role label in `character info` is not role-aware conversation.

**Implementation.**

1. Add a server-side read-only dialogue context resolving person -> actor -> adapter, with native role, active service, current activity, whether the player is the owner/authorized commander, and proven hostility. Return no service context for ordinary civilians, unresolved/quarantined actors or released persons.
2. For the audited MCA versions, investigate its existing dialogue predicate extension mechanism before adding another mixin. The inspected MCA 7.6.20 jar exposes `GiftPredicate.CONDITION_TYPES`, `register(...)`, and the Condition/Factory interfaces also used by `InteractionPredicate`. A reflective/proxy registration in `McaBinding` is a concrete route for a namespaced condition such as `mcamobcompat_role`; probe its signatures and behavior across the complete MCA fleet, including reload timing.
3. Add role-conditioned dialogue resources and localized lines through MCA's actual dialogue pipeline. Ensure the resource merge semantics preserve other dialogue packs. Role branches must have no unconditional chance when the predicate binding is missing or the role does not match; verify the real chance-combination logic rather than assuming an unknown JSON field is ignored safely.
4. Give commanders appropriate lines, for example “Awaiting orders,” “Holding this position,” and “Ready to return to work,” only when the native state supports them. Nobles and cooks get appropriate context. A stranger or enemy must not be addressed as the NPC's commander. Preserve ordinary personality, relationships, family dialogue and mood where they remain meaningful.
5. Treat operational speech as contextual dialogue, not an order side effect. Do not emit a chat message every heartbeat, claim a blocked order succeeded, or change profession/personality to force a line. Provide cooldowns and fallbacks.
6. Expose the read-only context through an additive API if MCA: Conversations or other family addons need it. Optional integration may supply the same context to their dialogue providers; do not add a mandatory sibling dependency or claim sibling-specific dialogue works before testing it.

**Acceptance.** Test employed/released recruit, worker, noble and cook with owner, delegated commander if supported, stranger and hostile player. Verify Stay/Follow/work lines match actual state, never just stale MCA state. Include unowned actors, concurrent conversations, missing binding, alternate language, dialogue resource reload and Conversations present/absent. Verify family/relationship dialogue remains available where supported and that no new role branch appears for ordinary civilians.

## 8. Validation, documentation and completion

### F19 — make evidence cover the promised player experience

The existing checks are useful. They must not be replaced with tests that only mirror setters, nor described as proof of unsupported scenarios. `WorkersGameTests.mcasMoveSendsAWorkerBackToWork` uses a NoAI actor and checks state 6; it does not demonstrate harvesting or storage. `TransitionRecoveryTest` checks pure decisions; it does not exercise real save boundaries. Existing mounted tests do not establish client seat placement or animation state.

#### Checks run during this review

From `/home/otectus/Projects/MCAMobCompatibility`:

```bash
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility check
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility runGameTestServer -PwithRecruits -PwithWorkers
python3 scripts/parity.py
```

| Check | Observed result | Evidence |
|---|---|---|
| `check` | PASS; Gradle reused the UP-TO-DATE test result. Existing XML records 106 tests, 24 classes, 0 failures/errors/skips; those unit tests were not re-executed in this review. | `/tmp/gradle-MCAMobCompatibility-check-20261109-134024.log`; `build/test-results/test/TEST-*.xml` |
| Recruits/Workers GameTests with default MCA 7.6.20 | PASS; “All 48 required tests passed” | `/tmp/gradle-MCAMobCompatibility-runGameTestServer-20261109-134230.log`; `run-gametest/logs/latest.log` |
| Forge/NeoForge parity | PASS; 176 files, 114 neutral and 62 loader-specific pairs | `python3 scripts/parity.py` output |

The GameTest run reused the repository's existing test-world directory and logged missing-registry mappings from optional mods absent in this tuple. The required tests passed, but this was not a clean-world compatibility run. Use isolated disposable worlds per mod tuple for new acceptance evidence. Preserve the complete log and distinguish known startup noise from new failures. Temporary `/tmp` logs are session artifacts; archive relevant evidence under the next validation record during implementation.

No production client was launched for this review. Carry On pickup/placement, animation, the Nomad's vertical position, actual worker output, multi-client authorization and interrupted-save cases were not newly executed. No production jar was built/installed or released. Existing October production evidence is historical and remains separately documented in [VALIDATION.md](VALIDATION.md).

#### Dependency baselines and evidence to record

Use authoritative pins in `gradle.properties` and hashes in [DEPENDENCIES.json](DEPENDENCIES.json). The reviewed functional tuple is Minecraft 1.20.1, Forge 47.4.10, Java 17, MCA 7.6.20, Guard Villagers 1.6.19, Recruits 1.15.2 and Workers 2.0.3. The MCA binding fleet and the alternate 7.7 runtime remain mandatory regression inputs for affected bindings.

Additional evidence inspected during review:

- Carry On 2.1.2.7, locally cached mapped Forge jar, and upstream `1.20` source branch. Do not publish the mapped-cache hash as the production jar hash. Pin and record the actual production artifact used in acceptance. Bytecode inspection outputs: `/tmp/mcamobcompat-carryon-review.javap`.
- Workers/Recruits pinned production jars from Gradle's cache; worker interaction, command-category registration and merchant trade paths inspected with `javap`. Supporting files: `/tmp/mcamobcompat-workers-review.javap`, `/tmp/mcamobcompat-workers-main-review.javap`, `/tmp/mcamobcompat-worker-merchant-review.javap`, `/tmp/mcamobcompat-recruits-review.javap`.
- Better Mob Combat `bettermobcombat-forge-1.20.1-1.3.0-all.jar` and Mob Player Animator `mobplayeranimator-forge-1.20.1-1.3.3-all.jar` in the local `MC Eternal 2/mods` directory. These were read for bytecode only; the instance was not modified or launched.

The users' complete original mod versions/configurations were not supplied. Record them when available and reproduce their tuple in addition to the pinned baseline. Never substitute “latest” versions without checking that the complete dependency set works together.

#### Ordered implementation sequence

1. **Establish fixtures and invariants.** Preserve current passing tests. Add targeted reproductions for F07–F10/F16/F17, two-player command authorization, merchant routing, Carry On and the detached animation source. Add optional dev/runtime dependencies only behind opt-in flags. Do not ship test/probe classes.
2. **Fix durable state and permissions.** Implement F07, F08, F09, F10, F16 and F17 with schema migration, failure diagnostics and actual reload tests. Review every destructive transition together with its cleanup/result handling.
3. **Fix command and combat authority.** Implement F06, F05, F13, F14 and F15. Reuse one relationship/presentation model where appropriate but keep cosmetics out of combat decisions. Test hostile factions and ownership changes before assuming defaults are safe.
4. **Fix native interactions and transport.** Implement F02 and F01 on top of the reliable lifecycle. Demonstrate worker output and full Carry On round trips, including unloaded source chunks.
5. **Fix rendering.** Implement F03, F04 and F18; preserve native authoritative behavior. Add production visual evidence, resource reload and mounted-view retention checks.
6. **Add requested presentation.** Implement F11/F12 with original assets, localization, safe resource composition and the protocol/API changes they require. Re-run affected rendering and editor tests after these changes.
7. **Complete both-loader regression and docs.** Port supported behavior/test contracts, review loader-specific differences, and then update parity records. Update dependency/capability matrices, player controls, failure messages and validation evidence. Do not use `parity.py --write` to conceal an unreviewed difference.

Keep patches independently reviewable, especially schema/recovery changes, command authorization, transport, animation and resources. Do not combine them into an unexplained broad rewrite.

#### Required regression matrix

| Area | Minimum proving scenario |
|---|---|
| Identity continuity | Named adult with edited genes/clothes, family link, hearts and civilian possessions -> hire -> useful work/combat -> editor -> promotion where supported -> unload/restart -> release. Compare canonical UUID and inventories at every boundary. |
| Crash/partial state | Mixed store/entity/player saves at each transition stage; repeated recovery and both entity load orders; persistent quarantine and pending death. |
| Interaction | Editor, gifts/rings, native tools, name tags/leads, main/offhand, ordinary/crouch, both interaction packets, owner/nonowner, MCA routing off and server/client config mismatch. |
| Carry On | Adopted/enlisted actors, pickup refusals, same/cross-dimension transport, source unload, logout/death/restart while carried, blocked placement and stale duplicate NBT. |
| Workers | All nine supported jobs with inputs/areas/storage and real output; native controls and merchant trade; follow/stay/resume, full inventory and civilian cleanup. |
| Combat | Allied stray arrows both directions, neutral civilians, explicit enemies, social/Crime effects, direct/proxy hit and combat-mod area hits. |
| Rendering | Native/MCA controls, BMC animation progression, living/nonliving mount seats, height variants, portrait/carry/menu render, two clients and resource reload. |
| Authorization | Concurrent viewers, actual command sender, ownership change during editor session, revoked permission, repeated and replayed requests. |
| Optional dependencies | MCA + this mod only; Guard Villagers only; Recruits only; Recruits + Workers; Carry On absent/present; animation stack absent/present; MCA 7.6 and 7.7; sibling addons where claims depend on them. |
| Lifecycle/config | Module enable/disable policy, hook/binding retirement, pair tracking order, dimension travel, clean server stop and a new integrated world in the same JVM. |
| Performance | 20/100/250 actors; server tick time, frame time, packet volume, transient caches/seat retention and chunk tickets before/after load, transport and repeated resource reload. |

Use the native-render and bridge-disabled runs as controls with equivalent NPC setup. A worker failing identically in an unbridged control is not evidence of a bridge regression; document its upstream prerequisites or limitation before changing native behavior.

#### Commands for implementation validation

The following are future checks, not additional results of this review. Run serially per checkout, through the quiet wrapper. Do not disable certificate checks by default; use a documented environment-specific workaround only if needed.

```bash
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility build
python3 /home/otectus/Projects/.mcmod-tools/check_mod.py /home/otectus/Projects/MCAMobCompatibility
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility runGameTestServer
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility runGameTestServer -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility runGameTestServer -PmcaDev77 -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility runGameTestServer -PwithSwem -PwithIcy -PwithAlex -PwithGolems -PwithRecruits -PwithWorkers
/home/otectus/Projects/.mcmod-tools/gradlew-quiet.sh /home/otectus/Projects/MCAMobCompatibility runtimeProbeJar
python3 scripts/parity.py
```

Add opt-in Carry On and animation-stack run profiles and focused namespaces/probes when implementing those features; such flags do not exist in the reviewed build. Use `-PwithCrime -PcrimeJar=<verified-jar>` for sibling-sensitive GameTests with a recorded compatible jar. Extend `src/runtimeProbe` and `scripts/validation/run_scenario.py` for the missing production scenarios, retaining the separate reobfuscated probe artifact. Use disposable test installations/worlds; do not overwrite a player's modpack or save as a test step.

Judge GameTests by the required-test summary, not just the process exit status. Judge UI/animation/work by production behavior, not compilation or binding presence. Run the NeoForge equivalents from that checkout for supported native dependencies; do not try to run Forge-only mod jars there.

#### Documentation corrections and intentionally bounded scope

- Update `docs/PLAYER_GUIDE.md` with the real Workers command-category path, merchant trade action, Carry On precedence/refusals, MCA/native controls, role-outfit behavior and ownership restrictions. Explain a menu backed by Recruits where that is upstream design.
- Update `docs/NATIVE_CHARACTER_COMPATIBILITY.md` and README claims with exact supported capabilities. Current statements such as “every refusal changes nothing,” exact refunds, safe recovery, workers never policing and enabled recruit addon pursuit need the corrections above before being repeated without qualification.
- The hook table already admits that a missing automatic-conversion hook leaves MCA villagers unprotected. Preserve that explicit limitation and make it visible in operational diagnostics. Checking `Hooks.armed` in this mod's own enlist path cannot stop an unhooked upstream conversion. Audit new descriptors/versions or clearly report unsupported protection; do not promise that arbitrary versions fail safely.
- Update stale source/metadata comments saying there are no mixins or all optional interactions are only tags; the current mod has reflective bindings and optional hooks. Do not hand-edit the generated MODMAP block or regenerate unrelated files as cleanup.
- Keep the distinction between **classification**, **hunting restraint**, and **new worker/animal functionality**. Generic MCA livestock feeding/breeding chores remain a documented roadmap item, not part of solving Workers job compatibility. SWEM player-only steering remains an upstream limitation with a documented refusal policy.
- MCA actions requiring the hidden person's own AI cannot work merely by displaying their buttons. Enumerate which commands/actions are forwarded, refused with a reason, or intentionally unavailable while serving. Do not claim full family/breeding/escort support without the relevant native execution path and tests. Preserve existing social/family data regardless.
- Destructive proxy rebuild or direct operator deletion is already documented as losing the old person's relationships. Do not use it as routine repair. Protect enlisted identities from accidental destructive rebuild and direct users to civilian restoration/relinking; if an explicit destructive override is retained, describe its consequences precisely.
- Record new validation separately; do not rewrite historical October logs or label proposed tests as passed. Include jar hashes, exact commands, client/server logs, screenshots/video, observed versus expected results, and any remaining unsupported case.

### Definition of complete

Every confirmed defect has a regression that fails on the reviewed behavior and passes on the correction. Each of the six user reports has either a demonstrated working path in the supported tuple or a narrowly documented upstream/version limitation backed by a controlled comparison. Clothing/dialogue operate through real role context without changing the person or native job/combat state. Interrupted transitions, multiplayer authority, transport and actual worker output have runtime evidence. Applicable Forge/NeoForge changes and parity are reviewed, resources and production jars pass their gates, and the player/capability documentation describes what was actually demonstrated.
