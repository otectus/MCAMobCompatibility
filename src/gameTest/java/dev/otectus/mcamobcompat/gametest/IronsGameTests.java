package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.CharacterActions;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.IronsWizardAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * End-to-end verification under {@code -PwithIrons} for Iron's Spells 'n Spellbooks,
 * Iron's Arms 'n Artifice, Illager Invasion, and In Control! (Forge 1.20.1).
 */
@GameTestHolder(McaMobCompatTests.IRONS)
@PrefixGameTestTemplate(false)
public final class IronsGameTests {

    private IronsGameTests() {
    }

    @AfterBatch(batch = "irons_incontrol")
    public static void afterInControl(ServerLevel level) {
        clearInControlRules();
        ClassificationCache.invalidate();
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "irons_fort")
    public static void afterFort(ServerLevel level) {
        ClassificationCache.invalidate();
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "irons_wizards")
    public static void afterWizards(ServerLevel level) {
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "irons_artifice")
    public static void afterArtifice(ServerLevel level) {
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "irons_surrender")
    public static void afterSurrender(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEliteLowHealthFraction);
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "irons_surrender_archevoker_controls")
    public static void afterSurrenderArchevokerControls(ServerLevel level) {
        afterSurrender(level);
    }

    @AfterBatch(batch = "irons_surrender_invoker_controls")
    public static void afterSurrenderInvokerControls(ServerLevel level) {
        afterSurrender(level);
    }

    private static void floor(GameTestHelper h, int radius) {
        for (int x = 0; x < radius; x++) {
            for (int z = 0; z < radius; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static EntityType<?> requireType(GameTestHelper h, String namespace, String path) {
        ResourceLocation id = McaMobCompat.location(namespace, path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing required entity type " + id);
        return type;
    }

    private static Mob spawn(GameTestHelper h, String namespace, String path, BlockPos rel, boolean noAi) {
        Mob mob = (Mob) requireType(h, namespace, path).create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + namespace + ":" + path);
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(rel)));
        if (noAi) {
            mob.setNoAi(true);
        }
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    static void applyInControlRules(String spawnJson, String eventsJson) {
        Path configDir = FMLPaths.CONFIGDIR.get();
        Path incontrolDir = configDir.resolve("incontrol");
        try {
            Files.createDirectories(incontrolDir);
            Files.writeString(incontrolDir.resolve("spawn.json"), spawnJson, StandardCharsets.UTF_8);
            Files.writeString(incontrolDir.resolve("events.json"), eventsJson, StandardCharsets.UTF_8);
            Class<?> rulesManager = Class.forName("mcjty.incontrol.rules.RulesManager");
            rulesManager.getMethod("setRulePath", Path.class).invoke(null, configDir);
            rulesManager.getMethod("reloadRules").invoke(null);
            Class<?> eventsParser = Class.forName("mcjty.incontrol.events.EventsParser");
            eventsParser.getMethod("setRulePath", Path.class).invoke(null, configDir);
            Class<?> eventsSystem = Class.forName("mcjty.incontrol.events.EventsSystem");
            eventsSystem.getMethod("reloadRules").invoke(null);
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException("Could not configure In Control! rules", e);
        }
    }

    static void clearInControlRules() {
        applyInControlRules("[]\n", "[]\n");
    }

    private static final String REPLACE_SPAWN_JSON = """
            [
              {
                "mob": "illagerinvasion:invoker",
                "when": "onjoin",
                "result": "deny_with_actions",
                "customevent": "mcamobcompat_replace_invoker"
              },
              {
                "mob": "irons_artifice:illificer",
                "when": "onjoin",
                "customname": "InvokerReplacement",
                "helditem": "irons_artifice:musket",
                "nbt": {"PersistenceRequired": 1},
                "result": "default"
              }
            ]
            """;

    private static final String DENY_ONLY_SPAWN_JSON = """
            [
              {
                "mob": "illagerinvasion:invoker",
                "when": "onjoin",
                "result": "deny"
              }
            ]
            """;

    private static final String REPLACE_EVENTS_JSON = """
            [
              {
                "on": "custom",
                "parameters": {"name": "mcamobcompat_replace_invoker"},
                "spawn": {
                  "mob": "irons_artifice:illificer",
                  "mindistance": 0,
                  "maxdistance": 1,
                  "mincount": 1,
                  "maxcount": 1,
                  "norestrictions": true
                }
              }
            ]
            """;

    /**
     * Four-case matrix reproducing the exact Illager Invasion / In Control! Invoker -> Illificer
     * replacement interaction and verifying zero orphan proxies or leaked store entries.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_incontrol", timeoutTicks = 120)
    public static void inControlInvokerReplacementMatrix(GameTestHelper h) {
        floor(h, 14);
        ServerLevel level = h.getLevel();
        MinecraftServer server = level.getServer();
        GuardIdentityData data = GuardIdentityStore.get(server);
        BlockPos absCenter = h.absolutePos(new BlockPos(7, 1, 7));
        AABB arenaBox = new AABB(absCenter).inflate(10);
        var player = FakePlayerFactory.getMinecraft(level);
        Mob[] sourceRefA = {null};
        UUID[] sourceIdRefA = {null};

        try {
            clearInControlRules();

            // Case 1: Invoker accepted (rule disabled, adapter enabled).
            Mob acceptedInvoker = (Mob) requireType(h, "illagerinvasion", "invoker").create(level);
            acceptedInvoker.moveTo(Vec3.atBottomCenterOf(absCenter));
            acceptedInvoker.setNoAi(true);
            acceptedInvoker.setAggressive(true);
            acceptedInvoker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            UUID acceptedId = acceptedInvoker.getUUID();
            level.addFreshEntity(acceptedInvoker);

            // Case 2: Invoker denied with no replacement.
            applyInControlRules(DENY_ONLY_SPAWN_JSON, "[]\n");
            Mob deniedInvoker = (Mob) requireType(h, "illagerinvasion", "invoker").create(level);
            deniedInvoker.moveTo(Vec3.atBottomCenterOf(absCenter));
            deniedInvoker.setNoAi(true);
            deniedInvoker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            UUID deniedId = deniedInvoker.getUUID();
            boolean addedDenied = level.addFreshEntity(deniedInvoker);
            h.assertFalse(addedDenied, "Case 2: In Control! deny rule did not cancel Invoker join");

            // Case 3: Illificer spawned directly.
            clearInControlRules();
            Mob directIllificer = spawn(h, "irons_artifice", "illificer", new BlockPos(9, 1, 7), true);

            h.runAtTickTime(5, () -> {
                Villager acceptedProxy = GuardProxy.proxyOf(acceptedInvoker);
                h.assertTrue(acceptedInvoker.isAlive(), "Case 1: accepted Invoker should be live");
                h.assertTrue(acceptedProxy != null && acceptedProxy.isAlive()
                                && acceptedProxy.getBbWidth() <= GuardProxy.PROXY_WIDTH + 0.05F,
                        "Case 1: accepted Invoker needs shrunk live proxy");
                h.assertTrue(data.find(acceptedId) != null, "Case 1: accepted Invoker store entry missing");
                h.assertFalse(IllagerAdapter.ILLAGER_INVASION.socialAccess(acceptedInvoker, player).allowed(),
                        "Case 1: hostile Invoker must refuse MCA dialogue");
                acceptedInvoker.discard();
                if (acceptedProxy.isAlive()) {
                    acceptedProxy.discard();
                }

                h.assertTrue(GuardProxy.proxyOf(deniedInvoker) == null, "Case 2: denied Invoker spawned a proxy");
                h.assertTrue(data.find(deniedId) == null, "Case 2: denied Invoker left a store record");

                Villager directProxy = GuardProxy.proxyOf(directIllificer);
                h.assertTrue(directProxy != null && directProxy.isAlive(), "Case 3: direct Illificer needs proxy");
                h.assertTrue(GuardProxy.guardOf(directProxy) == directIllificer, "Case 3: reverse link broken");
                h.assertTrue(data.find(directIllificer.getUUID()) != null, "Case 3: store entry missing");
                directIllificer.discard();
                if (directProxy.isAlive()) {
                    directProxy.discard();
                }

                // Case 4A: Invoker denied and replaced via In Control!, adapter ENABLED.
                applyInControlRules(REPLACE_SPAWN_JSON, REPLACE_EVENTS_JSON);
                Mob sourceInvokerA = (Mob) requireType(h, "illagerinvasion", "invoker").create(level);
                sourceInvokerA.moveTo(Vec3.atBottomCenterOf(absCenter));
                sourceInvokerA.setNoAi(true);
                UUID sourceIdA = sourceInvokerA.getUUID();
                boolean addedA = level.addFreshEntity(sourceInvokerA);
                h.assertFalse(addedA, "Case 4A: In Control! did not cancel Invoker");
                sourceRefA[0] = sourceInvokerA;
                sourceIdRefA[0] = sourceIdA;
            });

            h.runAtTickTime(25, () -> {
                Mob sourceInvokerA = sourceRefA[0];
                UUID sourceIdA = sourceIdRefA[0];
                try {
                    h.assertTrue(data.find(sourceIdA) == null, "Case 4A: denied Invoker left GuardIdentityData entry");
                    h.assertTrue(GuardProxy.proxyOf(sourceInvokerA) == null, "Case 4A: denied Invoker left live proxy");

                    List<Mob> illificers = level.getEntitiesOfClass(Mob.class, arenaBox,
                            m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()
                                    .equals("irons_artifice:illificer") && m.isAlive());
                    h.assertTrue(illificers.size() == 1,
                            "Case 4A: expected 1 replacement Illificer, found " + illificers.size());
                    Mob repA = illificers.get(0);
                    h.assertTrue(repA.isPersistenceRequired() && repA.getTags().contains("incontrol:joined"),
                            "Case 4A: replacement Illificer missing In Control! NBT/join marker: persistent="
                                    + repA.isPersistenceRequired() + " tags=" + repA.getTags());
                    h.assertTrue("InvokerReplacement".equals(repA.getCustomName() != null
                                    ? repA.getCustomName().getString() : null),
                            "Case 4A: replacement Illificer lost customname");
                    h.assertTrue(BuiltInRegistries.ITEM.getKey(repA.getMainHandItem().getItem()).toString()
                                    .equals("irons_artifice:musket"),
                            "Case 4A: replacement Illificer lost helditem: " + repA.getMainHandItem());

                    Villager proxyA = GuardProxy.proxyOf(repA);
                    h.assertTrue(proxyA != null && proxyA.isAlive()
                                    && GuardProxy.guardOf(proxyA) == repA,
                            "Case 4A: replacement Illificer bidirectional proxy broken");
                    h.assertTrue(proxyA.getTags().contains(GuardProxy.TAG_HOSTILE),
                            "Case 4A: replacement Illificer proxy missing hostile tag");
                    h.assertTrue(proxyA.getBbWidth() <= GuardProxy.PROXY_WIDTH + 0.05F,
                            "Case 4A: proxy width not shrunk: " + proxyA.getBbWidth());
                    h.assertFalse(IllagerAdapter.IRONS_ARTIFICE.socialAccess(repA, player).allowed(),
                            "Case 4A: hostile replacement must refuse MCA dialogue");
                    h.assertFalse(IllagerAdapter.IRONS_ARTIFICE.clientMayTalk(repA),
                            "Case 4A: hostile replacement clientMayTalk must stay false");

                    List<Villager> villagersA = level.getEntitiesOfClass(Villager.class, arenaBox, Villager::isAlive);
                    h.assertTrue(villagersA.size() == 1 && villagersA.get(0) == proxyA,
                            "Case 4A: extra orphan villager found! count=" + villagersA.size());
                    repA.discard();
                    if (proxyA.isAlive()) {
                        proxyA.discard();
                    }

                    // Case 4B: Same In Control! replacement with illagerInvasion = false, otherModded & autoDetect = true.
                    ConfigAccess.override(McaMobCompatConfig.SERVER.illagersIllagerInvasion, false, () -> {
                        ClassificationCache.invalidate();
                        Mob sourceInvokerB = (Mob) requireType(h, "illagerinvasion", "invoker").create(level);
                        sourceInvokerB.moveTo(Vec3.atBottomCenterOf(absCenter));
                        sourceInvokerB.setNoAi(true);
                        UUID sourceIdB = sourceInvokerB.getUUID();
                        level.addFreshEntity(sourceInvokerB);
                        h.assertTrue(data.find(sourceIdB) == null, "Case 4B: denied Invoker left store entry");
                    });
                } finally {
                    ClassificationCache.invalidate();
                }
            });

            h.runAtTickTime(40, () -> {
                try {
                    List<Mob> illificersB = level.getEntitiesOfClass(Mob.class, arenaBox,
                            m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()
                                    .equals("irons_artifice:illificer") && m.isAlive());
                    h.assertTrue(illificersB.size() == 1,
                            "Case 4B: expected 1 replacement Illificer, found " + illificersB.size());
                    Villager proxyB = GuardProxy.proxyOf(illificersB.get(0));
                    h.assertTrue(proxyB != null && proxyB.isAlive(), "Case 4B: missing replacement proxy");
                    List<Villager> villagersB = level.getEntitiesOfClass(Villager.class, arenaBox, Villager::isAlive);
                    h.assertTrue(villagersB.size() == 1 && villagersB.get(0) == proxyB,
                            "Case 4B: expected 1 villager in arena, found " + villagersB.size());
                    illificersB.get(0).discard();
                    h.succeed();
                } finally {
                    clearInControlRules();
                }
            });
        } catch (RuntimeException e) {
            clearInControlRules();
            throw e;
        }
    }

    /** Verifies Iron's Spells hostile casters (direct + Evoker Fort structure), precedence, casting, loot, and toggles. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_fort", timeoutTicks = 120)
    public static void ironsSpellsCastersStructureAndConfigPrecedence(GameTestHelper h) {
        floor(h, 14);
        ServerLevel level = h.getLevel();
        ServerPlayer survivalTarget = TestPlayers.join(level, "ArchevokerTarget",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 8))), false);

        try {
            // Place real Evoker Fort tower piece safely away from neighbouring arenas and confirm structure Archevoker.
            StructureTemplate tower = level.getStructureManager()
                    .get(McaMobCompat.location("irons_spellbooks", "evoker_fort/tower")).orElse(null);
            h.assertTrue(tower != null, "Missing irons_spellbooks:evoker_fort/tower template");
            BlockPos fortOrigin = h.absolutePos(new BlockPos(24, 1, 24));
            tower.placeInWorld(level, fortOrigin, fortOrigin, new StructurePlaceSettings(), level.random, 2);
            AABB fortBox = new AABB(fortOrigin, fortOrigin.offset(tower.getSize())).inflate(2);
            List<Mob> fortArchevokers = level.getEntitiesOfClass(Mob.class, fortBox,
                    m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()
                            .equals("irons_spellbooks:archevoker") && m.isAlive());
            h.assertFalse(fortArchevokers.isEmpty(), "Evoker Fort tower did not spawn an archevoker");
            Mob fortArchevoker = fortArchevokers.get(0);
            fortArchevoker.setNoAi(true);
            fortArchevoker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 5))));
            for (Mob m : level.getEntitiesOfClass(Mob.class, fortBox)) {
                if (m != fortArchevoker) {
                    m.discard();
                }
            }

            // Direct spawns + autoDetectModdedIllagers=false explicit matching check + disabled toggle check.
            Mob cultist = spawn(h, "irons_spellbooks", "cultist", new BlockPos(4, 1, 5), true);
            Mob archevoker = spawn(h, "irons_spellbooks", "archevoker", new BlockPos(7, 1, 5), false);
            h.assertTrue(NativeCharacterAdapters.claimant(archevoker) == IllagerAdapter.IRONS_SPELLBOOKS,
                    "Archevoker claimed by wrong adapter");

            ConfigAccess.override(McaMobCompatConfig.SERVER.illagersAutoDetect, false, () -> {
                ClassificationCache.invalidate();
                h.assertTrue(NativeCharacterAdapters.bridging(archevoker) == IllagerAdapter.IRONS_SPELLBOOKS,
                        "Explicit irons_spellbooks match should still bridge when autoDetect is off");
            });
            ConfigAccess.override(McaMobCompatConfig.SERVER.illagersIronsSpellbooks, false, () -> {
                ClassificationCache.invalidate();
                Mob suspended = spawn(h, "irons_spellbooks", "archevoker", new BlockPos(9, 1, 5), true);
                h.assertTrue(GuardProxy.create(level, suspended) == null,
                        "Disabled ironsSpellbooks toggle should not create new Archevoker identities");
                suspended.discard();
            });
            ClassificationCache.invalidate();

            h.runAtTickTime(5, () -> {
                Villager fortProxy = GuardProxy.proxyOf(fortArchevoker);
                h.assertTrue(fortProxy != null && fortProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Evoker Fort Archevoker missing hostile MCA identity");
                fortArchevoker.discard();
                if (fortProxy.isAlive()) {
                    fortProxy.discard();
                }
                Villager cultistProxy = GuardProxy.proxyOf(cultist);
                h.assertTrue(cultistProxy != null && cultistProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Cultist missing hostile MCA proxy");
                Villager archProxy = GuardProxy.proxyOf(archevoker);
                h.assertTrue(archProxy != null && archProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Direct Archevoker missing hostile MCA proxy");
                ConfigAccess.override(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.NATIVE, () -> {
                    CharacterInfo info = MobCompatibilityAPI.characterInfo(archevoker).orElse(null);
                    h.assertTrue(info != null && !IllagerAdapter.IRONS_SPELLBOOKS.capabilities(archevoker).contains(
                            dev.otectus.mcamobcompat.character.Capability.MCA_APPEARANCE),
                            "AppearanceMode.NATIVE did not suppress MCA_APPEARANCE capability");
                });
                archevoker.setTarget(survivalTarget);
            });

            h.runAtTickTime(30, () -> {
                Villager archProxy = GuardProxy.proxyOf(archevoker);
                h.assertTrue(archevoker.getTarget() == survivalTarget,
                        "Archevoker lost combat target when bridged");
                archevoker.hurt(level.damageSources().playerAttack(survivalTarget), 10000.0F);
                h.runAtTickTime(40, () -> {
                    h.assertFalse(archevoker.isAlive(), "Archevoker did not die");
                    h.assertFalse(archProxy != null && archProxy.isAlive(),
                            "Archevoker proxy remained alive after death");
                    List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                            new AABB(archevoker.blockPosition()).inflate(4));
                    h.assertFalse(drops.isEmpty(), "Bridged Archevoker dropped no loot on death");
                    cultist.discard();
                    TestPlayers.leave(survivalTarget);
                    h.succeed();
                });
            });
        } catch (RuntimeException e) {
            ClassificationCache.invalidate();
            TestPlayers.leave(survivalTarget);
            throw e;
        }
    }

    /** Verifies all 4 neutral merchant wizards, trading vs provocation, and strict exclusions for Iron's Spells. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_wizards", timeoutTicks = 100)
    public static void ironsSpellsMerchantWizardsAndExclusions(GameTestHelper h) {
        floor(h, 14);
        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "WizardCustomer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 8))), false);

        try {
            String[] wizards = {"priest", "apothecarist", "pyromancer", "cryomancer"};
            Mob[] spawnedWizards = new Mob[wizards.length];
            for (int i = 0; i < wizards.length; i++) {
                Mob wizard = spawn(h, "irons_spellbooks", wizards[i], new BlockPos(3 + i * 2, 1, 5), true);
                h.assertTrue(NativeCharacterAdapters.claimant(wizard) == IronsWizardAdapter.INSTANCE,
                        wizards[i] + " claimed by wrong adapter: " + NativeCharacterAdapters.claimant(wizard));
                spawnedWizards[i] = wizard;
            }

            h.runAtTickTime(5, () -> {
                try {
                    for (int i = 0; i < wizards.length; i++) {
                        Mob wizard = spawnedWizards[i];
                        Villager proxy = GuardProxy.proxyOf(wizard);
                        h.assertTrue(proxy != null && !proxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                                wizards[i] + " missing non-hostile MCA proxy");
                        h.assertTrue(CharacterBridge.routesToMca(wizard), wizards[i] + " should route plain click to MCA");
                        h.assertTrue(IronsWizardAdapter.INSTANCE.tradesNatively(wizard),
                                wizards[i] + " should expose native trades");
                        h.assertTrue(IronsWizardAdapter.INSTANCE.socialAccess(wizard, player).allowed(),
                                wizards[i] + " should allow MCA talk when calm");

                        InteractionResult tradeResult = IronsWizardAdapter.INSTANCE.openNativeTrade(player, wizard);
                        h.assertTrue(tradeResult.consumesAction(),
                                wizards[i] + " failed to open native trade: " + tradeResult);
                        h.assertTrue(wizard instanceof Merchant m && m.getTradingPlayer() == player,
                                wizards[i] + " did not open Merchant session for customer");
                        player.closeContainer();

                        wizard.setTarget(player);
                        if (wizard instanceof NeutralMob neutral) {
                            neutral.setPersistentAngerTarget(player.getUUID());
                            neutral.startPersistentAngerTimer();
                        }
                        h.assertFalse(IronsWizardAdapter.INSTANCE.socialAccess(wizard, player).allowed(),
                                wizards[i] + " still allowed social dialogue while provoked");
                        h.assertFalse(IronsWizardAdapter.INSTANCE.clientMayTalk(wizard),
                                wizards[i] + " clientMayTalk remained true while provoked");
                        h.assertFalse(IronsWizardAdapter.INSTANCE.openNativeInterface(player, wizard, InteractionHand.MAIN_HAND)
                                .consumesAction(), wizards[i] + " still opened trade while provoked");
                        wizard.discard();
                    }

                    String[] excluded = {
                            "necromancer", "dead_king", "dead_king_corpse", "catacombs_zombie",
                            "citadel_keeper", "fire_boss", "cursed_armor_stand", "debug_wizard",
                            "scapegoat", "spectral_steed", "summoned_vex", "summoned_zombie",
                            "summoned_skeleton", "summoned_polar_bear", "wisp", "root"
                    };
                    GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                    for (String path : excluded) {
                        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                                .getOptional(McaMobCompat.location("irons_spellbooks", path)).orElse(null);
                        if (type == null) {
                            continue;
                        }
                        Entity e = type.create(level);
                        e.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 7))));
                        if (e instanceof Mob m) {
                            m.setNoAi(true);
                            m.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
                        }
                        level.addFreshEntity(e);
                        if (e instanceof Mob m) {
                            h.assertTrue(NativeCharacterAdapters.claimant(m) == null,
                                    "Excluded irons_spellbooks:" + path + " was claimed by an adapter");
                            h.assertTrue(GuardProxy.create(level, m) == null,
                                    "Excluded irons_spellbooks:" + path + " created a proxy");
                        }
                        h.assertTrue(data.find(e.getUUID()) == null,
                                "Excluded irons_spellbooks:" + path + " created a store record");
                        e.discard();
                    }
                    h.succeed();
                } finally {
                    TestPlayers.leave(player);
                }
            });
        } catch (RuntimeException e) {
            TestPlayers.leave(player);
            throw e;
        }
    }

    /** Verifies Iron's Arms 'n Artifice Illificer (patrol/raid/gun combat/reload/loot) & Gunslinger & exclusions. */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_artifice", timeoutTicks = 100)
    public static void ironsArtificeCombatPatrolRaidAndExclusions(GameTestHelper h) {
        floor(h, 14);
        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "ArtificeTester",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 9))), false);

        try {
            Raider illificer = (Raider) requireType(h, "irons_artifice", "illificer").create(level);
            illificer.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5))));
            illificer.finalizeSpawn(level, level.getCurrentDifficultyAt(illificer.blockPosition()),
                    MobSpawnType.PATROL, null, null);
            illificer.setPatrolLeader(true);
            illificer.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            level.addFreshEntity(illificer);

            Item musket = BuiltInRegistries.ITEM.getOptional(McaMobCompat.location("irons_artifice", "musket"))
                    .orElse(null);
            h.assertTrue(musket != null, "Missing irons_artifice:musket");
            ItemStack gunStack = new ItemStack(musket);
            illificer.setItemInHand(InteractionHand.MAIN_HAND, gunStack);
            Class<?> reloadCls = Class.forName("io.redspace.irons_artifice.item.ReloadState");
            Object state = reloadCls.getMethod("start", ItemStack.class, int.class, double.class, int.class,
                    Class.forName("io.redspace.irons_artifice.item.TopLoadConfig"))
                    .invoke(null, gunStack, 1, 20.0D, 1, null);
            reloadCls.getMethod("set", ItemStack.class, reloadCls).invoke(null, gunStack, state);
            boolean reloading = (boolean) Class.forName("io.redspace.irons_artifice.item.GunItem")
                    .getMethod("isReloading", ItemStack.class).invoke(null, illificer.getMainHandItem());
            h.assertTrue(reloading, "Custom gun reload state did not persist on Illificer ItemStack");

            Mob gunslinger = spawn(h, "irons_artifice", "gunslinger", new BlockPos(8, 1, 5), true);

            h.runAtTickTime(5, () -> {
                Villager illificerProxy = GuardProxy.proxyOf(illificer);
                h.assertTrue(illificerProxy != null && illificerProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Patrol Illificer missing hostile MCA identity");
                h.assertTrue(NativeCharacterAdapters.claimant(illificer) == IllagerAdapter.IRONS_ARTIFICE,
                        "Illificer claimed by wrong adapter");
                h.assertTrue(illificer.isPatrolLeader(), "Bridging stripped Illificer patrol leader state");

                Villager gsProxy = GuardProxy.proxyOf(gunslinger);
                h.assertTrue(gsProxy != null && gsProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Gunslinger missing hostile MCA identity");
                h.assertTrue(NativeCharacterAdapters.claimant(gunslinger) == IllagerAdapter.IRONS_ARTIFICE,
                        "Gunslinger claimed by wrong adapter");
                gunslinger.discard();

                GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                for (String ex : new String[]{"soul", "chain", "bullet"}) {
                    EntityType<?> exType = BuiltInRegistries.ENTITY_TYPE
                            .getOptional(McaMobCompat.location("irons_artifice", ex)).orElse(null);
                    if (exType != null) {
                        Entity ent = exType.create(level);
                        ent.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 7))));
                        level.addFreshEntity(ent);
                        h.assertTrue(data.find(ent.getUUID()) == null,
                                "Excluded irons_artifice:" + ex + " got store record");
                        ent.discard();
                    }
                }

                illificer.hurt(level.damageSources().playerAttack(player), 10000.0F);
                h.runAtTickTime(15, () -> {
                    try {
                        h.assertFalse(illificer.isAlive(), "Illificer failed to die");
                        h.assertFalse(illificerProxy.isAlive(), "Illificer proxy failed to die");
                        List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                                new AABB(illificer.blockPosition()).inflate(4));
                        h.assertFalse(drops.isEmpty(), "Illificer dropped no loot on death");
                        h.succeed();
                    } finally {
                        TestPlayers.leave(player);
                    }
                });
            });
        } catch (ReflectiveOperationException e) {
            TestPlayers.leave(player);
            throw new IllegalStateException(e);
        } catch (RuntimeException e) {
            TestPlayers.leave(player);
            throw e;
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_surrender", timeoutTicks = 100)
    public static void archevokerLowHealthSurrendersStopsCastingAndRedeems(GameTestHelper h) {
        floor(h, 14);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEliteLowHealthFraction, 0.10D);

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "IronsRedeemer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 6))), false);
        Mob archevoker = spawn(h, "irons_spellbooks", "archevoker", new BlockPos(8, 1, 6), false);
        archevoker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        if (archevoker.getAttribute(Attributes.ARMOR) != null) {
            archevoker.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
        }
        archevoker.setHealth(20.0F);
        archevoker.setTarget(player);

        h.runAtTickTime(5, () -> {
            try {
                h.assertTrue(dev.otectus.mcamobcompat.surrender.SurrenderSystem.isElite(archevoker),
                        "Archevoker must be classified as elite/miniboss");
                Villager person = GuardProxy.proxyOf(archevoker);
                if (person == null) {
                    person = GuardProxy.create(level, archevoker);
                }
                h.assertTrue(person != null, "Archevoker missing MCA proxy");
                UUID personId = person.getUUID();

                // 20 - 15 = 5 HP (25% > 10% elite cap) => keeps fighting.
                archevoker.hurt(level.damageSources().playerAttack(player), 15.0F);
                h.assertTrue(Math.abs(archevoker.getHealth() - 5.0F) < 0.01F,
                        "Expected 5 HP after 15 damage: " + archevoker.getHealth());
                h.assertTrue(SurrenderState.stage(archevoker) == SurrenderStage.NONE,
                        "5/20 HP (25%) elite Archevoker must keep fighting under 10% elite cap");

                // Further 3 HP hit => 2 HP (10% elite cap) => surrenders & stops casting/targeting, then redeems cleanly.
                archevoker.invulnerableTime = 0;
                archevoker.hurt(level.damageSources().playerAttack(player), 3.0F);
                h.assertTrue(Math.abs(archevoker.getHealth() - 2.0F) < 0.01F,
                        "Expected 2 HP after 3 damage: " + archevoker.getHealth());
                h.assertTrue(SurrenderState.stage(archevoker) == SurrenderStage.SURRENDERED,
                        "2/20 HP Archevoker did not surrender");
                h.assertFalse(IllagerAdapter.isExternalSpellCasting(archevoker),
                        "Surrendered Archevoker remained casting");
                h.assertTrue(archevoker.getTarget() == null, "Surrendered Archevoker kept target");

                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(
                        player, archevoker, InteractionHand.MAIN_HAND);
                h.assertTrue(outcome.done(), "Archevoker redemption failed: " + outcome.messageKey());
                h.assertTrue(personId.equals(person.getUUID()), "Villager UUID changed");
                h.assertFalse(person.getTags().contains(GuardProxy.TAG_HOSTILE), "Hostile tag not cleared");
                CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
                h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.RESIDENT,
                        "API did not report RESIDENT after Archevoker redemption: " + info);
                person.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_surrender_archevoker_controls", timeoutTicks = 100)
    public static void archevokerUnarmedDisarmAndLethalControlsAgainstPillager(GameTestHelper h) {
        floor(h, 14);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEliteLowHealthFraction, 0.10D);

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "IronsEliteControl",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 6))), false);

        Mob unarmedElite = (Mob) requireType(h, "irons_spellbooks", "archevoker").create(level);
        h.assertTrue(unarmedElite != null, "Could not create irons_spellbooks:archevoker");
        unarmedElite.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 6))));
        unarmedElite.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        unarmedElite.tickCount = 0;
        level.addFreshEntity(unarmedElite);
        dev.otectus.mcamobcompat.surrender.SurrenderSystem.onFreshSpawn(level, unarmedElite);
        unarmedElite.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        if (unarmedElite.getAttribute(Attributes.ARMOR) != null) {
            unarmedElite.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
        }
        unarmedElite.setHealth(20.0F);

        Mob pillagerControl = EntityType.PILLAGER.create(level);
        h.assertTrue(pillagerControl != null, "Could not create Pillager control");
        pillagerControl.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 1, 6))));
        pillagerControl.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
        pillagerControl.tickCount = 0;
        level.addFreshEntity(pillagerControl);
        dev.otectus.mcamobcompat.surrender.SurrenderSystem.onFreshSpawn(level, pillagerControl);

        h.runAtTickTime(5, () -> {
            try {
                h.assertTrue(SurrenderState.stage(unarmedElite) == SurrenderStage.NONE,
                        "Unarmed elite Archevoker must never spawn already surrendered");
                h.assertTrue(SurrenderState.stage(pillagerControl) == SurrenderStage.SURRENDERED
                                && pillagerControl.getMainHandItem().isEmpty(),
                        "Armed Pillager control at 1.0 unarmed spawn chance must spawn disarmed & surrendered");

                // Opening 12-damage hit (20 -> 8 HP = 40%): must ignore 100% disarm and missing-weapon yield.
                unarmedElite.hurt(level.damageSources().playerAttack(player), 12.0F);
                h.assertTrue(SurrenderState.stage(unarmedElite) == SurrenderStage.NONE,
                        "Elite Archevoker yielded on opening 12-damage disarm/unarmed check");

                // Lethal hit must kill cleanly instead of clamping to surrendered 1 HP.
                unarmedElite.invulnerableTime = 0;
                unarmedElite.hurt(level.damageSources().playerAttack(player), 50.0F);
                h.assertTrue(!unarmedElite.isAlive() || unarmedElite.isDeadOrDying(),
                        "Lethal hit failed to kill elite Archevoker");

                pillagerControl.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_surrender_invoker_controls", timeoutTicks = 100)
    public static void invokerEliteThresholdAndControlsAgainstPillager(GameTestHelper h) {
        floor(h, 14);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEliteLowHealthFraction, 0.10D);

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "InvokerEliteControl",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 6))), false);

        Mob invoker = (Mob) requireType(h, "illagerinvasion", "invoker").create(level);
        h.assertTrue(invoker != null, "Could not create illagerinvasion:invoker");
        invoker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 6))));
        invoker.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        invoker.tickCount = 0;
        level.addFreshEntity(invoker);
        dev.otectus.mcamobcompat.surrender.SurrenderSystem.onFreshSpawn(level, invoker);
        invoker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        if (invoker.getAttribute(Attributes.ARMOR) != null) {
            invoker.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
        }
        invoker.setHealth(20.0F);

        Mob lethalInvoker = spawn(h, "illagerinvasion", "invoker", new BlockPos(6, 1, 8), false);
        lethalInvoker.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        if (lethalInvoker.getAttribute(Attributes.ARMOR) != null) {
            lethalInvoker.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
        }
        lethalInvoker.setHealth(20.0F);

        h.runAtTickTime(5, () -> {
            try {
                h.assertTrue(dev.otectus.mcamobcompat.surrender.SurrenderSystem.isElite(invoker),
                        "Illager Invasion Invoker must be classified as elite/miniboss");
                h.assertTrue(SurrenderState.stage(invoker) == SurrenderStage.NONE,
                        "Unarmed elite Invoker must never spawn already surrendered");

                // 20 -> 5 HP (25% > 10% elite cap) even with 1.0 disarm chance: must NOT yield early.
                invoker.hurt(level.damageSources().playerAttack(player), 15.0F);
                h.assertTrue(Math.abs(invoker.getHealth() - 5.0F) < 0.01F,
                        "Expected 5 HP after 15 melee damage on unshielded Invoker, got " + invoker.getHealth());
                h.assertTrue(SurrenderState.stage(invoker) == SurrenderStage.NONE,
                        "5/20 HP (25%) elite Invoker must keep fighting under 10% elite cap");

                // 5 -> 2 HP (10% elite cap): enters calm surrender safely and redeems cleanly.
                invoker.invulnerableTime = 0;
                invoker.hurt(level.damageSources().playerAttack(player), 3.0F);
                h.assertTrue(Math.abs(invoker.getHealth() - 2.0F) < 0.01F,
                        "Expected 2 HP after 3 melee damage on Invoker, got " + invoker.getHealth());
                h.assertTrue(SurrenderState.stage(invoker) == SurrenderStage.SURRENDERED,
                        "2/20 HP Invoker should surrender at <= 10% elite threshold");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(
                        player, invoker, InteractionHand.MAIN_HAND);
                h.assertTrue(outcome.done(), "Surrendered Invoker redemption failed: " + outcome.messageKey());

                // Lethal 50F player melee hit must kill a second Invoker cleanly rather than clamping to surrender.
                lethalInvoker.invulnerableTime = 0;
                lethalInvoker.hurt(level.damageSources().playerAttack(player), 50.0F);
                h.assertTrue(!lethalInvoker.isAlive() || lethalInvoker.isDeadOrDying(),
                        "Lethal hit must kill elite Invoker rather than force surrender");

                invoker.discard();
                if (lethalInvoker.isAlive()) {
                    lethalInvoker.discard();
                }
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }
}
