# Files changed for the NeoForge 1.21.1 port

Compared with Forge baseline `7062152e3f1a370a9173be89a0bc11f7ed5b2f08`. Paths in the Java table are relative to `src/main/java/dev/otectus/mcamobcompat/`. Public signatures and feature defaults are retained unless a target-loader type must change. See [PORTING.md](PORTING.md) for behavior and migration details and [VALIDATION.md](VALIDATION.md) for observed evidence and limitations.

## Build and resources

| File | Meaningful change |
|---|---|
| `build.gradle` | ModDevGradle, Java 21, explicit runtime-only dependencies, real GameTest source set, isolated production probe, target artifact checks and verified install task. |
| `settings.gradle` | NeoForge plugin repositories and Java toolchain resolver. |
| `gradle.properties` | Pinned Minecraft/NeoForge/MCA versions, tested metadata ranges and port version. |
| `gradle/wrapper/gradle-wrapper.properties` | Gradle 8.12 wrapper distribution. |
| `gradlew` | Restored executable permission. |
| `.gitignore` | Excludes local runtime/build output while retaining validation evidence. |
| `src/main/resources/META-INF/neoforge.mods.toml` | Replaces Forge metadata with required/optional NeoForge dependencies. |
| `src/main/resources/pack.mcmeta` | Target data/resource pack formats. |
| `src/main/resources/assets/mcamobcompat/lang/en_us.json` | Correct interaction/config wording. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/cattle.json` | Moves the cattle role to the 1.21.1 tag directory. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/guard.json` | Moves guard recognition to the target directory. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/horse.json` | Moves horse recognition; retains optional aliases. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/humanoid_npc.json` | Moves humanoid recognition. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/livestock.json` | Moves livestock composition without implicitly adding horses. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/mca_villagers.json` | Moves the additional MCA recognition tag. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/mount.json` | Moves mount recognition and horse composition. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/pet.json` | Moves pet recognition. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/pig.json` | Moves pig recognition. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/poultry.json` | Moves poultry recognition. |
| `src/main/resources/data/mcamobcompat/tags/entity_type/sheep.json` | Moves sheep recognition. |

The old eleven `entity_types` files and `META-INF/mods.toml` are removed.

## Production Java

| File | Meaningful change |
|---|---|
| `McaMobCompat.java` | Injected NeoForge container/event bus, configuration registration and lifecycle setup. |
| `McaMobCompatConfig.java` | NeoForge config types with existing sections/defaults. |
| `api/MobRole.java` | 1.21.1 resource identifier factory methods. |
| `api/event/GuardHeartsChangedEvent.java` | NeoForge event base class. |
| `api/event/GuardIdentityCreatedEvent.java` | NeoForge event base class. |
| `api/event/GuardInteractEvent.java` | NeoForge event and cancellable interface. |
| `bridge/GuardIdentityData.java` | Registry-aware SavedData, schema 3 heart accounting, legacy preservation, future-schema read-only mode and duplicate-owner quarantine. |
| `bridge/GuardIdentityStore.java` | Target SavedData factory and conflict-aware lookup/creation. |
| `bridge/GuardIdentityView.java` | Live MCA balances, bounded long pending deltas, exact-once flush/migration, snapshot synchronization and API event semantics. |
| `bridge/GuardInteractions.java` | Target player/item/creative fallback without duplicate interaction hooks. |
| `bridge/GuardProxy.java` | Central grace/adoption/creation path, transactional initialization, durable UUID resolution and normal bounds outside projectile handling. |
| `bridge/GuardProxySync.java` | Bidirectional names, correct MCA following-player memory, persisted follow owner, movement gating and heartbeat heart synchronization. |
| `classification/TagClassifier.java` | Target identifier parsing and event integration. |
| `client/ProxyRenderHandler.java` | Physical client isolation, exact pair resolution, complete world render cancellation and guarded portrait substitution with pose restoration. |
| `command/McaMobCompatCommand.java` | Target command registration/registries, unresolved/conflicting identity diagnostics and read-only migration guards. |
| `event/ChoreSafetyHandler.java` | Target concrete events, incoming protected-animal damage veto and chore integration. |
| `event/ClassificationReloadHandler.java` | NeoForge config/tag lifecycle invalidation. |
| `event/ConversionGuardHandler.java` | Target interaction events and recruitment item-component/creative handling. |
| `event/GuardBridgeHandler.java` | Unified server interaction routing, reach checks, once-only forwarding, selected-proxy handling and native guard routing when disabled. |
| `event/GuardDamageRelayHandler.java` | Scoped final-damage notifications, confirmed death/totem/cancellation handling, no proxy-only injury and standard drop/XP suppression. |
| `event/GuardDefenseHandler.java` | Target selection API and actual incoming friendly-fire protection. |
| `event/GuardProxyHandler.java` | Concrete entity ticks, unloaded-owner retention, dimension reacquisition, removal/death separation and target/attack redirection. |
| `event/ProxyProjectileHandler.java` | New scoped proxy collision exclusion that preserves native projectile impact/effects, with restoration and cleanup. |
| `event/ProxySpawnHandler.java` | New finalization transaction observes completed cancellation state and prevents committing rejected proxy spawns. |
| `integration/IntegrationModule.java` | NeoForge mod/config access; module policy retained. |
| `integration/guardvillagers/GuardReflection.java` | Verified runtime-object member signatures and bounded failure behavior. |
| `integration/guardvillagers/GuardVariants.java` | Target registry access. |
| `integration/guardvillagers/GuardVillagersModule.java` | Target resource identifier construction. |
| `mca/McaBinding.java` | Exact selected MCA reflection surface, namespaced personalities, heart snapshots/setters, following memory and rejected-spawn family-tree rollback. |
| `mca/McaEntities.java` | Target identifier factories while preserving MCA recognition semantics. |
| `network/ProxyPairs.java` | New required versioned payload, exact UUID/entity-ID associations, server policy synchronization and bounded per-level caches. |
| `util/ConfigAccess.java` | NeoForge config value types. |

`api/MobCompatibilityAPI.java` and `util/ModIds.java` have line-ending normalization only. Other existing production files remain unchanged; SWEM, Genetic Animals and DLO retain their optional classification/module behavior.

## Tests and reproducibility

| File | Change |
|---|---|
| `src/test/.../McaEntityIdTest.java` | Target identifier APIs; original recognition assertions retained. |
| `src/test/.../NoOptionalModStaticLinkTest.java` | Current package roots, both dotted/slash forbidden optional names and the same exact one-class MCA reflection allowlist. |
| `src/test/.../TagFileValidityTest.java` | Singular target entity-tag directory. |
| `src/test/.../bridge/GuardIdentityDataMigrationTest.java` | Target SavedData save signatures. |
| `src/test/.../bridge/GuardHeartsAccountingTest.java` | Added arithmetic, migration, future/malformed/conflicting data and bounds coverage. |
| `src/test/.../integration/guardvillagers/GuardVariantsTest.java` | Target API calls and actual variant shape. |
| `src/test/.../mca/McaBindingTest.java` | Target MCA reflection surface. |
| `src/test/.../mca/PersonalityBindingTest.java` | Added enum/namespaced personality and unknown-value handling. |
| `src/gameTest/.../PortGameTests.java` | Registered lifecycle, identity, recruitment, interaction, movement, damage and native projectile tests. |
| `src/gameTest/.../SwemGameTests.java` | Real SWEM classification, ownership and module suppression. |
| `src/gameTest/resources/META-INF/neoforge.mods.toml` | Separate development test mod. |
| `src/gameTest/resources/data/mcamobcompat/structure/empty.nbt` | Target GameTest structure fixture. |
| `src/runtimeProbe/.../RuntimeProbe.java` | Separate production-server assertions, persisted pair/heart fixtures and interaction counters. |
| `src/runtimeProbe/.../ClientProbe.java` | Real client inputs/screenshots, integrated-server and portrait checks. |
| `src/runtimeProbe/resources/META-INF/neoforge.mods.toml` | Separate opt-in validation mod; excluded from the production JAR. |
| `scripts/validation/launch_client.py` | Installer-profile production launch helper with library checksum verification. |

## Documentation

`README.md` describes installation, supported behavior, API and build commands. `DATAPACK.md` fixes extension namespaces/paths. `CLAUDE.md` and `MODMAP.md` describe the current architecture. `CHANGELOG.md` records the port without rewriting historical releases. `MCA_MOB_COMPATIBILITY.md` retains the historical record with a superseding notice. `docs/PORTING.md` explains design corrections, migration and upstream boundaries; `docs/DEPENDENCIES.json` records actual artifact metadata/hashes; `docs/VALIDATION.md` and `docs/validation/` contain the acceptance table, logs, screenshots, reports and artifact checksum. The supplied porting handoff is preserved separately.

## 0.3.0: loader-specific files

The 0.3.0 native-character layer is loader-neutral; these are the files that differ from the Forge
build for it, and why. [PORTING.md](PORTING.md#030-native-characters-on-neoforge) has the reasoning.

| File | Meaningful change |
|---|---|
| `integration/PlatformArtifacts.java` | Lists Guard Villagers only: Villager Recruits and Villager Workers have no NeoForge 1.21.1 build, so their adapters report themselves unavailable. |
| `hook/HookPlugin.java` | NeoForge's `LoadingModList` and `ModFileInfo`. |
| `integration/recruits/RecruitsEvents.java` | NeoForge bus, `ICancellableEvent`; never registered here, since its module never activates. |
| `integration/workers/WorkersChunkTickets.java` | Releases nothing: NeoForge tickets belong to the owning mod's `TicketController`. |
| `client/CharacterRenderHandler.java` | NeoForge render events; `RenderFrameEvent.Pre`/`Post` reset the in-world flag. |
| `client/ClientProxyPairs.java` | `ClientTickEvent.Post`, `EntityTickEvent.Pre`, NeoForge level and logout events. |
| `network/ProxyPairs.java` | Protocol 2 as a `CustomPacketPayload`, registrar version `"2"`. |
| `McaMobCompat.java` | CLIENT config registration; loads MCA's editor request class before reporting hooks. |
| `bridge/GuardIdentityData.java` | Schema 4, with the registry-aware `save`. |
| `src/main/resources/mcamobcompat.mixins.json` | `JAVA_21`. |
| `src/main/resources/META-INF/neoforge.mods.toml` | `[[mixins]]` declaration; no Recruits or Workers dependency entries. |
| `src/gameTest/.../CharacterGameTests.java` | Data-component item names, registry-provider item saves, MCA's `handleServer`, and the platform-availability check that expects Recruits and Workers unavailable. |
| `src/gameTest/.../RecruitsGameTests.java`, `WorkersGameTests.java` | NeoForge imports; never enabled here. |
| `build.gradle` | Five-class dotted-name allowlist, hook-config checks in `verifyProductionJar`, `-PwithRecruits`/`-PwithWorkers` refused, GeckoLib for `-PwithCrime`. |

## 0.3.1: loader-specific files

The Pillager and Wandering Trader characters, and the rest of 0.3.1, are loader-neutral; these are the
files whose NeoForge version differs from the Forge build for them, and why. Every other pair file
(`ClientProxyPairs`, `GuardBridgeHandler`, `GuardDamageRelayHandler`, `ChoreSafetyHandler`,
`GuardIdentityStore`, `HookPlugin`, `RecruitsEvents`, `mcamobcompat.mixins.json`, the probe's
`ClientProbe` and the core, character and Workers GameTests) carries the same 0.3.1 changes as Forge
on top of its existing loader delta.

| File | Meaningful change |
|---|---|
| `network/ProxyPairs.java` | Protocol 3: the server's per-adapter policy is a second `CustomPacketPayload`, `mcamobcompat:proxy_policy`, registered beside `proxy_pair` under registrar version `"3"` and sent with `PacketDistributor.sendToAllPlayers`/`sendToPlayer`. |
| `event/GuardProxyHandler.java` | A Pillager's despawn check is read from `MobDespawnEvent` (result not `DENY`), which NeoForge fires at the very start of `checkDespawn`, before the Peaceful check and for every mob; Forge fires `MobSpawnEvent.AllowDespawn` only on the non-persistent path. The departure policy ranks Peaceful first, so the cause read is the same. A cancelled target choice and the actor redirect use `setNewAboutToBeSetTarget`. |
| `event/ServerLifecycleHandler.java` | `ServerTickEvent.Post` also runs the pending-operation recovery and clears the despawn mark. |
| `event/CombatPolicyHandler.java` | `LivingIncomingDamageEvent` for a protected hit; a projectile's impact on a protected body is cancelled, NeoForge's pass-through, where Forge uses `SKIP_ENTITY`. |
| `util/ItemStacks.java` | Stacks saved and loaded through `saveOptional`/`parseOptional` with the server's registries (the running server's when the caller has none, the built-in registries with no server at all), and compared with `isSameItemSameComponents`. |
| `McaMobCompatConfig.java`, `integration/IntegrationModule.java` | `ModConfigSpec` and NeoForge's `ModList`; the `[pillagers]` and `[wandering_traders]` sections are the same keys and defaults as Forge. |
| `McaMobCompat.java` | NeoForge's `ServerLifecycleHooks` for activating a module switched on while a world runs; loads MCA's dialogue request classes before reporting hooks. |
| `bridge/GuardIdentityData.java` | Schema 5, with the registry-aware `save`. |
| `src/runtimeProbe/.../RuntimeProbe.java` | The probe Pillager's crossbow is charged through the `CHARGED_PROJECTILES` data component. |
| `src/gameTest/.../VanillaCharacterGameTests.java` | NeoForge's bus, fake players and GameTest annotations; its template lives under `data/mcamobcompat_vanilla/structure/`. |
| `build.gradle` | Seven-class dotted-name allowlist (`McaCommandHook`, `McaDialogueHook`), both checked in `verifyProductionJar`; the `mcamobcompat_vanilla` GameTest namespace, and `-PmcaOnly`, which runs it with Guard Villagers left off. |
