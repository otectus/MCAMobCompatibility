package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * End-to-end verification under {@code -PwithGoety} for Goety outlaw bridging, Crusher hammer parity,
 * lightning empowerment / chain-lightning proxy protection, spellcasters, Pikers, servants, and Wind Shrine spawns.
 */
@GameTestHolder(McaMobCompatTests.GOETY)
@PrefixGameTestTemplate(false)
public final class GoetyGameTests {

    private GoetyGameTests() {
    }

    @AfterBatch(batch = "goety_crusher")
    public static void afterCrusher(ServerLevel level) {
        cleanupConfigAndEntities(level);
    }

    @AfterBatch(batch = "goety_storm")
    public static void afterStorm(ServerLevel level) {
        cleanupConfigAndEntities(level);
    }

    @AfterBatch(batch = "goety_roster")
    public static void afterRoster(ServerLevel level) {
        cleanupConfigAndEntities(level);
    }

    @AfterBatch(batch = "goety_surrender")
    public static void afterSurrender(ServerLevel level) {
        cleanupConfigAndEntities(level);
    }

    private static ChunkPos activeShrineChunk;

    @AfterBatch(batch = "goety_world")
    public static void afterWorld(ServerLevel level) {
        unforceShrineHalo(level);
        cleanupConfigAndEntities(level);
    }

    private static void unforceShrineHalo(ServerLevel level) {
        if (activeShrineChunk != null) {
            for (int dx = -5; dx <= 5; dx++) {
                for (int dz = -5; dz <= 5; dz++) {
                    level.setChunkForced(activeShrineChunk.x + dx, activeShrineChunk.z + dz, false);
                }
            }
            activeShrineChunk = null;
        }
    }

    private static void cleanupConfigAndEntities(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersGoety);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersAppearance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction);
        ClassificationCache.invalidate();
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    private static boolean goetyLoaded(GameTestHelper h) {
        if (!ModList.get().isLoaded("goety")) {
            h.succeed();
            return false;
        }
        h.assertTrue(h.getLevel().getDifficulty() != Difficulty.PEACEFUL,
                "Goety GameTests require non-peaceful difficulty");
        return true;
    }

    private static void floor(GameTestHelper h, int size) {
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                for (int y = 1; y <= 4; y++) {
                    h.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
    }

    private static EntityType<?> requireType(GameTestHelper h, String namespace, String path) {
        ResourceLocation id = McaMobCompat.location(namespace, path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing required entity type " + id);
        return type;
    }

    private static Mob spawnGoety(GameTestHelper h, String path, BlockPos rel, float yaw, boolean noAi) {
        ServerLevel level = h.getLevel();
        Mob mob = (Mob) requireType(h, "goety", path).create(level);
        h.assertTrue(mob != null, "Could not create goety:" + path);
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(rel));
        mob.moveTo(pos.x, pos.y, pos.z, yaw, 0.0F);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(h.absolutePos(rel)),
                MobSpawnType.MOB_SUMMONED, null, null);
        if (noAi) {
            mob.setNoAi(true);
        }
        mob.setPersistenceRequired();
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(mob);
        return mob;
    }

    private static IronGolem spawnDummyGolem(GameTestHelper h, BlockPos rel, double hp) {
        ServerLevel level = h.getLevel();
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        h.assertTrue(golem != null, "Could not create IronGolem");
        Vec3 pos = Vec3.atBottomCenterOf(h.absolutePos(rel));
        golem.moveTo(pos.x, pos.y, pos.z, 180.0F, 0.0F);
        golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        golem.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0D);
        golem.setHealth((float) hp);
        golem.setNoAi(true);
        golem.setPersistenceRequired();
        level.addFreshEntity(golem);
        return golem;
    }

    private static void strikeWithLightning(ServerLevel level, Entity target) {
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) {
            throw new IllegalStateException("Could not create lightning bolt");
        }
        bolt.moveTo(target.getX(), target.getY(), target.getZ());
        bolt.setVisualOnly(false);
        level.addFreshEntity(bolt);
    }

    private static Object invoke(Object target, String name, Class<?>[] paramTypes, Object... args) {
        try {
            Method m = target.getClass().getMethod(name, paramTypes);
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed invoking " + name + " on " + target.getClass().getName(), e);
        }
    }

    private static Object invokeNoArg(Object target, String name) {
        return invoke(target, name, new Class<?>[0]);
    }

    private static void clearRunEntities(Entity... entities) {
        for (Entity entity : entities) {
            if (entity != null && !entity.isRemoved()) {
                if (entity instanceof Mob mob) {
                    Villager proxy = GuardProxy.proxyOf(mob);
                    if (proxy != null && !proxy.isRemoved()) {
                        proxy.discard();
                    }
                }
                entity.discard();
            }
        }
    }

    private static final class CrusherRunState {
        int phase;
        int phaseStartTick;
        Mob crusher;
        Mob allyPiker;
        Villager crusherProxy;
        Villager allyProxy;
        IronGolem primary;
        IronGolem secondary;
        boolean released;
        boolean wasMeleeing;
        boolean hitThisCycle;
        int prevAttackTick;
        int smashesCompleted;
        double maxKnockbackPrimary;
        float baselinePrimaryLoss = -1.0F;
        float baselineSecondaryLoss = -1.0F;
        float mcaPrimaryLoss = -1.0F;
        float mcaSecondaryLoss = -1.0F;
        float nativePrimaryLoss = -1.0F;
        float nativeSecondaryLoss = -1.0F;
    }

    /**
     * Executes the 3-run Crusher parity matrix sequentially in identical arena geometry:
     * (0) Mob Compat Goety disabled (baseline),
     * (1) Mob Compat Goety enabled + MCA outlaw appearance,
     * (2) Mob Compat Goety enabled + AppearanceMode.NATIVE.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goety_crusher", timeoutTicks = 460)
    public static void crusherThreeRunEncounterParity(GameTestHelper h) {
        if (!goetyLoaded(h)) {
            return;
        }
        floor(h, 13);
        ServerLevel level = h.getLevel();
        CrusherRunState state = new CrusherRunState();
        final int[] tick = {0};

        startCrusherRun(h, state, 0, 0);

        h.onEachTick(() -> {
            int now = tick[0]++;
            int elapsed = now - state.phaseStartTick;
            if (!state.released) {
                if (state.phase == 0) {
                    if (elapsed < 5) {
                        return;
                    }
                    h.assertTrue(GuardProxy.proxyOf(state.crusher) == null,
                            "Baseline Crusher should have no proxy when illagersGoety=false");
                } else {
                    state.crusherProxy = GuardProxy.proxyOf(state.crusher);
                    state.allyProxy = GuardProxy.proxyOf(state.allyPiker);
                    if (state.crusherProxy == null || state.allyProxy == null) {
                        return;
                    }
                    h.assertTrue(state.crusherProxy.isAlive() && state.allyProxy.isAlive(),
                            "Phase " + state.phase + " Crusher or ally Piker proxy not alive");
                    h.assertTrue(NativeCharacterAdapters.claimant(state.crusher) == IllagerAdapter.GOETY,
                            "Crusher not claimed by IllagerAdapter.GOETY");
                    boolean expectMcaAppearance = state.phase == 1;
                    h.assertTrue(IllagerAdapter.GOETY.capabilities(state.crusher)
                                    .contains(Capability.MCA_APPEARANCE) == expectMcaAppearance,
                            "Phase " + state.phase + " MCA_APPEARANCE mismatch");
                }
                state.released = true;
                state.crusher.setNoAi(false);
                state.crusher.setTarget(state.primary);
                return;
            }
            if (state.phase > 2) {
                return;
            }
            h.assertTrue(state.crusher.getMainHandItem().isEmpty(),
                    "Server Crusher mainhand must remain empty (never mutated with HammerItem)");
            h.assertTrue(state.allyPiker.isAlive() && state.allyPiker.getHealth() == state.allyPiker.getMaxHealth(),
                    "Nearby Goety ally Piker was hurt by allied Crusher smash");
            if (state.crusherProxy != null) {
                h.assertTrue(state.crusherProxy.isAlive()
                                && state.crusherProxy.getHealth() == state.crusherProxy.getMaxHealth(),
                        "Crusher MCA proxy took direct damage during smash");
            }
            if (state.allyProxy != null) {
                h.assertTrue(state.allyProxy.isAlive()
                                && state.allyProxy.getHealth() == state.allyProxy.getMaxHealth(),
                        "Ally Piker MCA proxy took direct damage during smash");
            }

            if (state.crusher.getTarget() != state.primary && state.primary.isAlive()) {
                state.crusher.setTarget(state.primary);
            }

            boolean meleeing = GoetyActorState.isMeleeAttacking(state.crusher);
            int attackTick = GoetyActorState.attackTick(state.crusher);
            if (attackTick < state.prevAttackTick) {
                state.hitThisCycle = false;
            }
            state.prevAttackTick = attackTick;
            if (meleeing && attackTick >= 13 && !state.hitThisCycle) {
                state.hitThisCycle = true;
                state.smashesCompleted++;
                double kb = state.primary.getDeltaMovement().horizontalDistance();
                if (kb > state.maxKnockbackPrimary) {
                    state.maxKnockbackPrimary = kb;
                }
                // Keep primary inside smash box across back-to-back smashes without drifting out.
                Vec3 anchor = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 1, 8)));
                state.primary.setDeltaMovement(Vec3.ZERO);
                state.primary.setPos(anchor.x, anchor.y, anchor.z);
                Vec3 secAnchor = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 8)));
                state.secondary.setDeltaMovement(Vec3.ZERO);
                state.secondary.setPos(secAnchor.x, secAnchor.y, secAnchor.z);
            }

            if (state.smashesCompleted >= 2 && attackTick >= 24) {
                float pLoss = state.primary.getMaxHealth() - state.primary.getHealth();
                float sLoss = state.secondary.getMaxHealth() - state.secondary.getHealth();
                h.assertTrue(pLoss > 10.0F && sLoss > 10.0F,
                        "Phase " + state.phase + " failed to damage primary & secondary targets: p=" + pLoss + ", s=" + sLoss);
                h.assertTrue(state.maxKnockbackPrimary > 0.05D,
                        "Phase " + state.phase + " produced no knockback on primary target: " + state.maxKnockbackPrimary);
                if (state.phase == 0) {
                    state.baselinePrimaryLoss = pLoss;
                    state.baselineSecondaryLoss = sLoss;
                    clearRunEntities(state.crusher, state.allyPiker, state.primary, state.secondary);
                    startCrusherRun(h, state, 1, now + 1);
                } else if (state.phase == 1) {
                    state.mcaPrimaryLoss = pLoss;
                    state.mcaSecondaryLoss = sLoss;
                    h.assertTrue(Math.abs(state.mcaPrimaryLoss - state.baselinePrimaryLoss) < 0.01F,
                            "MCA Crusher primary damage diverged from baseline: baseline="
                                    + state.baselinePrimaryLoss + ", mca=" + state.mcaPrimaryLoss);
                    h.assertTrue(Math.abs(state.mcaSecondaryLoss - state.baselineSecondaryLoss) < 0.01F,
                            "MCA Crusher secondary damage diverged from baseline: baseline="
                                    + state.baselineSecondaryLoss + ", mca=" + state.mcaSecondaryLoss);
                    clearRunEntities(state.crusher, state.allyPiker, state.primary, state.secondary);
                    startCrusherRun(h, state, 2, now + 1);
                } else {
                    state.nativePrimaryLoss = pLoss;
                    state.nativeSecondaryLoss = sLoss;
                    h.assertTrue(Math.abs(state.nativePrimaryLoss - state.baselinePrimaryLoss) < 0.01F,
                            "NATIVE-appearance Crusher primary damage diverged from baseline: baseline="
                                    + state.baselinePrimaryLoss + ", native=" + state.nativePrimaryLoss);
                    h.assertTrue(Math.abs(state.nativeSecondaryLoss - state.baselineSecondaryLoss) < 0.01F,
                            "NATIVE-appearance Crusher secondary damage diverged from baseline: baseline="
                                    + state.baselineSecondaryLoss + ", native=" + state.nativeSecondaryLoss);
                    clearRunEntities(state.crusher, state.allyPiker, state.primary, state.secondary);
                    cleanupConfigAndEntities(level);
                    h.succeed();
                }
            }
        });
    }

    private static void startCrusherRun(GameTestHelper h, CrusherRunState state, int phase, int startTick) {
        state.phase = phase;
        state.phaseStartTick = startTick;
        state.released = false;
        state.wasMeleeing = false;
        state.hitThisCycle = false;
        state.prevAttackTick = 0;
        state.smashesCompleted = 0;
        state.maxKnockbackPrimary = 0.0D;
        state.crusherProxy = null;
        state.allyProxy = null;

        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersGoety);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersAppearance);
        if (phase == 0) {
            ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, false);
        } else if (phase == 1) {
            ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
            ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
        } else {
            ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
            ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.NATIVE);
        }
        ClassificationCache.invalidate();

        state.crusher = spawnGoety(h, "crusher", new BlockPos(6, 1, 6), 0.0F, true);
        state.allyPiker = spawnGoety(h, "piker", new BlockPos(5, 1, 8), 0.0F, true);
        state.primary = spawnDummyGolem(h, new BlockPos(6, 1, 8), 200.0D);
        state.secondary = spawnDummyGolem(h, new BlockPos(7, 1, 8), 200.0D);
    }

    /**
     * Verifies lightning strikes empower a bridged Crusher into Storm form without converting its
     * MCA proxy into a witch, and that chain-lightning damage matches the unbridged baseline.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goety_storm", timeoutTicks = 260)
    public static void stormCrusherLightningEmpowermentAndChainParity(GameTestHelper h) {
        if (!goetyLoaded(h)) {
            return;
        }
        floor(h, 15);
        ServerLevel level = h.getLevel();
        AABB arenaBox = new AABB(Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(0, 0, 0))),
                Vec3.atLowerCornerOf(h.absolutePos(new BlockPos(15, 6, 15))));

        // Phase 0 spawns unbridged Storm Crusher baseline; Phase 1 tests bridged Storm Crusher.
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, false);
        ClassificationCache.invalidate();
        Mob baseline = spawnGoety(h, "crusher", new BlockPos(3, 1, 3), 0.0F, true);

        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersGoety);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
        ClassificationCache.invalidate();
        Mob bridged = spawnGoety(h, "crusher", new BlockPos(11, 1, 3), 0.0F, true);

        final IronGolem[] targets = new IronGolem[4];
        final boolean[] struck = {false};
        final boolean[] baseStruck = {false};
        final boolean[] bridgedStruck = {false};
        final boolean[] released = {false};
        final boolean[] baseComplete = {false};
        final boolean[] bridgedComplete = {false};

        h.onEachTick(() -> {
            if (!struck[0] && baseline.tickCount > GuardProxy.CREATE_GRACE_TICKS + 24) {
                Villager proxy = GuardProxy.proxyOf(bridged);
                h.assertTrue(proxy != null && proxy.isAlive(), "Bridged Crusher missing proxy before lightning");
                h.assertTrue(GuardProxy.proxyOf(baseline) == null, "Baseline Crusher unexpectedly received proxy");
                strikeWithLightning(level, baseline);
                strikeWithLightning(level, bridged);
                struck[0] = true;
                return;
            }
            if (struck[0] && !released[0]
                    && GoetyActorState.isStormCrusher(baseline)
                    && GoetyActorState.isStormCrusher(bridged)
                    && level.getEntitiesOfClass(LightningBolt.class, arenaBox).isEmpty()) {
                Villager proxy = GuardProxy.proxyOf(bridged);
                h.assertTrue(proxy != null && proxy.isAlive(),
                        "Bridged Storm Crusher lost its MCA proxy after lightning strike");
                List<Witch> witches = level.getEntitiesOfClass(Witch.class, arenaBox);
                h.assertTrue(witches.isEmpty(),
                        "Lightning strike converted a hidden MCA proxy into a Witch");

                floor(h, 15);
                baseline.clearFire();
                bridged.clearFire();
                baseline.removeAllEffects();
                bridged.removeAllEffects();
                baseline.setHealth(baseline.getMaxHealth());
                bridged.setHealth(bridged.getMaxHealth());

                // Spawn targets only after lightning bolts and fire clear so lightning fire/flashes never alter HP or buffs.
                targets[0] = spawnDummyGolem(h, new BlockPos(3, 1, 5), 200.0D);
                targets[1] = spawnDummyGolem(h, new BlockPos(3, 1, 9), 200.0D);
                targets[2] = spawnDummyGolem(h, new BlockPos(11, 1, 5), 200.0D);
                targets[3] = spawnDummyGolem(h, new BlockPos(11, 1, 9), 200.0D);

                baseline.setNoAi(false);
                bridged.setNoAi(false);
                baseline.setTarget(targets[0]);
                bridged.setTarget(targets[2]);
                released[0] = true;
                return;
            }
            if (!released[0]) {
                return;
            }
            if (!baseStruck[0] && GoetyActorState.isMeleeAttacking(baseline)
                    && GoetyActorState.attackTick(baseline) >= 13) {
                baseStruck[0] = true;
            }
            if (!baseComplete[0] && baseStruck[0] && (GoetyActorState.attackTick(baseline) >= 24
                    || !GoetyActorState.isMeleeAttacking(baseline))) {
                baseComplete[0] = true;
                baseline.setNoAi(true);
            }
            if (!bridgedStruck[0] && GoetyActorState.isMeleeAttacking(bridged)
                    && GoetyActorState.attackTick(bridged) >= 13) {
                bridgedStruck[0] = true;
            }
            if (!bridgedComplete[0] && bridgedStruck[0] && (GoetyActorState.attackTick(bridged) >= 24
                    || !GoetyActorState.isMeleeAttacking(bridged))) {
                bridgedComplete[0] = true;
                bridged.setNoAi(true);
            }

            if (baseComplete[0] && bridgedComplete[0]) {
                float basePLoss = targets[0].getMaxHealth() - targets[0].getHealth();
                float baseCLoss = targets[1].getMaxHealth() - targets[1].getHealth();
                float bridgedPLoss = targets[2].getMaxHealth() - targets[2].getHealth();
                float bridgedCLoss = targets[3].getMaxHealth() - targets[3].getHealth();
                h.assertTrue(baseCLoss > 1.0F,
                        "Baseline Storm Crusher failed to trigger chain lightning on secondary target");
                h.assertTrue(Math.abs(bridgedPLoss - basePLoss) < 0.01F,
                        "Bridged Storm Crusher primary damage diverged (extra direct_shock from proxy?): base="
                                + basePLoss + ", bridged=" + bridgedPLoss);
                h.assertTrue(Math.abs(bridgedCLoss - baseCLoss) < 0.01F,
                        "Bridged Storm Crusher chain damage diverged (extra bounce from proxy?): base="
                                + baseCLoss + ", bridged=" + bridgedCLoss);

                Villager proxy = GuardProxy.proxyOf(bridged);
                h.assertTrue(proxy != null && proxy.isAlive() && proxy.getHealth() == proxy.getMaxHealth(),
                        "Storm Crusher proxy suffered damage after chain-lightning smash");
                clearRunEntities(baseline, bridged, targets[0], targets[1], targets[2], targets[3]);
                cleanupConfigAndEntities(level);
                h.succeed();
            }
        });
    }

    /**
     * Verifies all 9 curated Goety outlaws, exclusions, Storm Caster full spellcast, Piker thrust,
     * and player-owned Crusher Servant retention of owner, orders, allegiance, and native smash.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goety_roster", timeoutTicks = 260)
    public static void curatedGoetyOutlawsSpellcasterPikerServantAndExclusions(GameTestHelper h) {
        if (!goetyLoaded(h)) {
            return;
        }
        floor(h, 16);
        ServerLevel level = h.getLevel();
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
        ClassificationCache.invalidate();

        String[] curated = {
                "crusher", "piker", "storm_caster", "cryologer", "preacher",
                "sorcerer", "envioker", "inquillager", "conquillager"
        };
        Mob[] spawnedCurated = new Mob[curated.length];
        for (int i = 0; i < curated.length; i++) {
            int row = i / 3;
            int col = i % 3;
            Mob mob = spawnGoety(h, curated[i], new BlockPos(2 + col * 2, 1, 2 + row * 2), 0.0F, true);
            h.assertTrue(NativeCharacterAdapters.claimant(mob) == IllagerAdapter.GOETY,
                    "goety:" + curated[i] + " claimed by wrong adapter: " + NativeCharacterAdapters.claimant(mob));
            spawnedCurated[i] = mob;
        }

        String[] excluded = {
                "minister", "vizier", "vizier_clone", "tormentor", "apostle", "crone",
                "warlock", "heretic", "maverick", "reprobate", "ripper", "trampler",
                "armored_ravager", "piker_servant", "storm_caster_servant", "cryologer_servant",
                "pillager_servant", "vindicator_servant", "evoker_servant", "bound_storm_caster"
        };
        GuardIdentityData data = GuardIdentityStore.get(level.getServer());
        for (String path : excluded) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                    .getOptional(McaMobCompat.location("goety", path)).orElse(null);
            if (type == null) {
                continue;
            }
            Entity e = type.create(level);
            h.assertTrue(e != null, "Could not instantiate excluded type goety:" + path);
            e.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 2))));
            if (e instanceof Mob m) {
                m.setNoAi(true);
                m.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            }
            level.addFreshEntity(e);
            if (e instanceof Mob m) {
                h.assertTrue(NativeCharacterAdapters.claimant(m) == null,
                        "Excluded goety:" + path + " was claimed by an adapter");
                h.assertTrue(GuardProxy.create(level, m) == null,
                        "Excluded goety:" + path + " created a proxy");
            }
            h.assertTrue(data.find(e.getUUID()) == null,
                    "Excluded goety:" + path + " wrote an identity store record");
            e.discard();
        }

        ServerPlayer owner = TestPlayers.join(level, "ServantOwner",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 13))), false);
        Mob crusherServant = spawnGoety(h, "crusher_servant", new BlockPos(10, 1, 13), 180.0F, false);
        invoke(crusherServant, "setTrueOwner", new Class<?>[]{LivingEntity.class}, owner);
        invoke(crusherServant, "setHostile", new Class<?>[]{boolean.class}, false);
        h.assertTrue(NativeCharacterAdapters.claimant(crusherServant) == null,
                "Player-owned crusher_servant must never be claimed as an outlaw");
        h.assertTrue(GuardProxy.create(level, crusherServant) == null,
                "Player-owned crusher_servant must never get a proxy");
        h.assertTrue(invokeNoArg(crusherServant, "getTrueOwner") == owner,
                "CrusherServant lost owner reference");
        h.assertTrue(!(Boolean) invokeNoArg(crusherServant, "isHostile"),
                "CrusherServant unexpectedly marked hostile");
        invoke(crusherServant, "setStaying", new Class<?>[]{boolean.class}, true);
        h.assertTrue((Boolean) invokeNoArg(crusherServant, "isStaying"),
                "CrusherServant did not honor staying order");
        invoke(crusherServant, "setStaying", new Class<?>[]{boolean.class}, false);
        h.assertTrue(!(Boolean) invokeNoArg(crusherServant, "isStaying"),
                "CrusherServant did not clear staying order");

        Zombie servantTarget = EntityType.ZOMBIE.create(level);
        h.assertTrue(servantTarget != null, "Could not create Zombie target");
        servantTarget.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 1, 11))));
        servantTarget.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0D);
        servantTarget.setHealth(100.0F);
        servantTarget.setNoAi(true);
        level.addFreshEntity(servantTarget);
        crusherServant.setTarget(servantTarget);

        Mob combatPiker = spawnGoety(h, "piker", new BlockPos(2, 1, 11), 0.0F, false);
        IronGolem pikerTarget = spawnDummyGolem(h, new BlockPos(2, 1, 13), 200.0D);

        Mob stormCaster = spawnGoety(h, "storm_caster", new BlockPos(6, 1, 11), 0.0F, false);
        IronGolem casterTarget = spawnDummyGolem(h, new BlockPos(6, 1, 13), 200.0D);

        final boolean[] rosterChecked = {false};
        final boolean[] pikerStruck = {false};
        final boolean[] casterSawCast = {false};
        final boolean[] casterCooldownDone = {false};
        final boolean[] servantStruck = {false};

        h.onEachTick(() -> {
            if (!rosterChecked[0] && spawnedCurated[0].tickCount > GuardProxy.CREATE_GRACE_TICKS + 24) {
                rosterChecked[0] = true;
                for (int i = 0; i < curated.length; i++) {
                    String path = curated[i];
                    Mob mob = spawnedCurated[i];
                    Villager proxy = GuardProxy.proxyOf(mob);
                    h.assertTrue(proxy != null && proxy.isAlive() && proxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                            "goety:" + path + " missing hostile MCA proxy");
                    String clothes = McaBinding.clothes(proxy).orElse("");
                    IllagerOutfit expected = IllagerOutfit.of(mob);
                    h.assertTrue(!clothes.isEmpty() && expected.wears(clothes),
                            "goety:" + path + " dressed in wrong outfit '" + clothes + "' expected " + expected);
                    if ("envioker".equals(path) || "inquillager".equals(path) || "conquillager".equals(path)) {
                        h.assertFalse(mob.getMainHandItem().isEmpty(),
                                "goety:" + path + " should keep its native weapon on server");
                    } else {
                        h.assertTrue(mob.getMainHandItem().isEmpty(),
                                "goety:" + path + " server mainhand should remain native-empty");
                    }
                    clearRunEntities(mob);
                }
                combatPiker.setTarget(pikerTarget);
                stormCaster.setTarget(casterTarget);
            }

            if (combatPiker.getTarget() != pikerTarget && pikerTarget.isAlive()) {
                combatPiker.setTarget(pikerTarget);
            }
            if (stormCaster.getTarget() != casterTarget && casterTarget.isAlive()) {
                stormCaster.setTarget(casterTarget);
            }
            h.assertTrue(crusherServant.getTarget() != owner,
                    "CrusherServant targeted its own player owner");
            if (crusherServant.getTarget() != servantTarget && servantTarget.isAlive()) {
                crusherServant.setTarget(servantTarget);
            }

            if (!pikerStruck[0] && pikerTarget.getHealth() < pikerTarget.getMaxHealth()) {
                pikerStruck[0] = true;
                h.assertTrue(combatPiker.getMainHandItem().isEmpty(),
                        "Bridged Piker must keep native empty mainhand on server");
            }

            boolean casting = GoetyActorState.isCastingOrChanneling(stormCaster);
            if (casting) {
                casterSawCast[0] = true;
                h.assertTrue(IllagerAdapter.isExternalSpellCasting(stormCaster),
                        "IllagerAdapter.isExternalSpellCasting returned false during Storm Caster cast");
            } else if (casterSawCast[0] && casterTarget.getHealth() < casterTarget.getMaxHealth()) {
                casterCooldownDone[0] = true;
            }

            if (!servantStruck[0] && servantTarget.getHealth() < servantTarget.getMaxHealth()) {
                servantStruck[0] = true;
            }

            if (rosterChecked[0] && pikerStruck[0] && casterSawCast[0] && casterCooldownDone[0] && servantStruck[0]) {
                h.assertTrue(GuardProxy.proxyOf(combatPiker) != null && GuardProxy.proxyOf(stormCaster) != null,
                        "Combat Piker or Storm Caster lost proxy");
                h.assertTrue(GuardProxy.proxyOf(crusherServant) == null,
                        "CrusherServant acquired a proxy after combat");
                clearRunEntities(combatPiker, pikerTarget, stormCaster, casterTarget, crusherServant, servantTarget);
                cleanupConfigAndEntities(level);
                h.succeed();
            }
        });
    }

    /**
     * Spawns Goety mobs via a real Wind Shrine structure / template piece and verifies bridging,
     * chunk unload/reload persistence, and post-reload hammer smash combat.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goety_world", timeoutTicks = 320)
    public static void windShrineStructureGameplayAndChunkReloadPersistence(GameTestHelper h) {
        if (!goetyLoaded(h)) {
            return;
        }
        floor(h, 12);
        ServerLevel level = h.getLevel();
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
        ClassificationCache.invalidate();

        // Generate a real Wind Shrine structure nearby on forced chunks so natural structure worldgen spawns Goety raiders.
        BlockPos shrinePos = h.absolutePos(new BlockPos(256, 1, 256));
        ChunkPos shrineChunk = new ChunkPos(shrinePos);
        activeShrineChunk = shrineChunk;
        for (int dx = -5; dx <= 5; dx++) {
            for (int dz = -5; dz <= 5; dz++) {
                level.setChunkForced(shrineChunk.x + dx, shrineChunk.z + dz, true);
                level.getChunk(shrineChunk.x + dx, shrineChunk.z + dz);
            }
        }
        CommandSourceStack source = level.getServer().createCommandSourceStack()
                .withLevel(level).withSuppressedOutput().withPermission(4);
        level.getServer().getCommands().performPrefixedCommand(source,
                "place structure goety:wind_shrine "
                        + shrinePos.getX() + " " + shrinePos.getY() + " " + shrinePos.getZ());

        // Also place Goety's exact Wind Shrine mob template (goety:mobs/crusher) deterministically in arena.
        StructureTemplate crusherTemplate = level.getStructureManager()
                .get(McaMobCompat.location("goety", "mobs/crusher")).orElse(null);
        h.assertTrue(crusherTemplate != null, "Missing goety:mobs/crusher Wind Shrine pool template");
        BlockPos arenaOrigin = h.absolutePos(new BlockPos(4, 1, 4));
        crusherTemplate.placeInWorld(level, arenaOrigin, arenaOrigin,
                new StructurePlaceSettings(), level.random, 2);

        AABB arenaBox = new AABB(arenaOrigin).inflate(4.0D);
        AABB shrineBox = new AABB(shrinePos.getX() - 96.0D, -64.0D, shrinePos.getZ() - 96.0D,
                shrinePos.getX() + 96.0D, 320.0D, shrinePos.getZ() + 96.0D);
        List<Mob> foundShrineOutlaws = level.getEntitiesOfClass(Mob.class, shrineBox,
                m -> NativeCharacterAdapters.claimant(m) == IllagerAdapter.GOETY && !arenaBox.contains(m.position()));
        if (foundShrineOutlaws.isEmpty()) {
            level.getServer().getCommands().performPrefixedCommand(source,
                    "place jigsaw goety:wind_shrine/start_pool minecraft:empty 4 "
                            + shrinePos.getX() + " " + shrinePos.getY() + " " + shrinePos.getZ());
            foundShrineOutlaws = level.getEntitiesOfClass(Mob.class, shrineBox,
                    m -> NativeCharacterAdapters.claimant(m) == IllagerAdapter.GOETY && !arenaBox.contains(m.position()));
        }
        final List<Mob> shrineOutlaws = foundShrineOutlaws;
        h.assertFalse(shrineOutlaws.isEmpty(),
                "Real Wind Shrine / start_pool placement spawned no bridged Goety outlaws");

        List<Mob> templateCrushers = level.getEntitiesOfClass(Mob.class, arenaBox,
                m -> "goety:crusher".equals(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()));
        h.assertTrue(templateCrushers.size() == 1,
                "Expected 1 Crusher from Wind Shrine goety:mobs/crusher template, found "
                        + templateCrushers.size());
        Mob templateCrusher = templateCrushers.get(0);
        templateCrusher.setNoAi(true);

        final Mob[] reloadedCrusher = {null};
        final IronGolem[] reloadTarget = {null};
        final UUID[] savedCharUuid = {null};
        final UUID[] savedProxyUuid = {null};
        final boolean[] shrineVerified = {false};
        final boolean[] didChunkReload = {false};

        h.onEachTick(() -> {
            if (!shrineVerified[0] && templateCrusher.tickCount >= GuardProxy.CREATE_GRACE_TICKS + 20) {
                Villager checkProxy = GuardProxy.proxyOf(templateCrusher);
                if (checkProxy == null && templateCrusher.tickCount < GuardProxy.CREATE_GRACE_TICKS + 45) {
                    return;
                }
                if (checkProxy == null) {
                    checkProxy = GuardProxy.create(level, templateCrusher);
                }
                h.assertTrue(checkProxy != null && checkProxy.isAlive(), "Template Crusher missing proxy");
                shrineVerified[0] = true;
                for (Mob m : shrineOutlaws) {
                    if (m.isAlive()) {
                        Villager p = GuardProxy.proxyOf(m);
                        if (p == null) {
                            m.tickCount = Math.max(m.tickCount, GuardProxy.CREATE_GRACE_TICKS);
                            p = GuardProxy.create(level, m);
                        }
                        h.assertTrue(p != null && p.isAlive(),
                                "Wind Shrine outlaw missing proxy: " + m.getType());
                        clearRunEntities(m);
                    }
                }
                unforceShrineHalo(level);

                Villager proxy = checkProxy;
                GuardIdentityData.Entry entry = GuardIdentityStore.get(level.getServer())
                        .find(templateCrusher.getUUID());
                h.assertTrue(entry != null, "Missing identity store entry before chunk unload");
                savedCharUuid[0] = entry.characterUuid();
                savedProxyUuid[0] = proxy.getUUID();

                CompoundTag savedActor = new CompoundTag();
                h.assertTrue(templateCrusher.save(savedActor), "Could not save Crusher NBT");
                CompoundTag savedProxy = new CompoundTag();
                h.assertTrue(proxy.save(savedProxy), "Could not save proxy NBT");
                templateCrusher.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                proxy.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);

                Entity loadedActor = EntityType.loadEntityRecursive(savedActor, level, e -> e);
                Entity loadedProxy = EntityType.loadEntityRecursive(savedProxy, level, e -> e);
                h.assertTrue(loadedActor instanceof Mob && loadedProxy instanceof Villager,
                        "Chunk reload returned wrong entity types");
                level.addWorldGenChunkEntities(Stream.of(loadedProxy, loadedActor));

                reloadedCrusher[0] = (Mob) loadedActor;
                reloadedCrusher[0].setNoAi(false);
                reloadTarget[0] = spawnDummyGolem(h, new BlockPos(4, 1, 6), 200.0D);
                reloadedCrusher[0].setTarget(reloadTarget[0]);
                didChunkReload[0] = true;
                return;
            }

            if (didChunkReload[0] && reloadedCrusher[0] != null && reloadTarget[0] != null) {
                Villager proxy = GuardProxy.proxyOf(reloadedCrusher[0]);
                if (proxy != null && reloadTarget[0].getHealth() < reloadTarget[0].getMaxHealth()) {
                    GuardIdentityData.Entry after = GuardIdentityStore.get(level.getServer())
                            .find(reloadedCrusher[0].getUUID());
                    h.assertTrue(after != null && savedCharUuid[0].equals(after.characterUuid()),
                            "Reloaded Crusher changed characterUuid");
                    h.assertTrue(savedProxyUuid[0].equals(proxy.getUUID()),
                            "Reloaded Crusher changed proxyUuid");
                    h.assertTrue(reloadedCrusher[0].getMainHandItem().isEmpty(),
                            "Reloaded Crusher gained server mainhand item");
                    clearRunEntities(reloadedCrusher[0], reloadTarget[0]);
                    cleanupConfigAndEntities(level);
                    h.succeed();
                }
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goety_surrender", timeoutTicks = 100)
    public static void goetyCasterLowHealthSurrendersStopsCastingAndRedeems(GameTestHelper h) {
        if (!goetyLoaded(h)) {
            return;
        }
        floor(h, 14);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
        ClassificationCache.invalidate();

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "GoetyRedeemer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 6))), false);
        Mob caster = spawnGoety(h, "storm_caster", new BlockPos(8, 1, 6), 0.0F, false);
        caster.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        if (caster.getAttribute(Attributes.ARMOR) != null) {
            caster.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
        }
        caster.setHealth(20.0F);
        caster.setTarget(player);

        h.runAtTickTime(5, () -> {
            try {
                Villager person = GuardProxy.proxyOf(caster);
                if (person == null) {
                    person = GuardProxy.create(level, caster);
                }
                h.assertTrue(person != null, "Goety storm_caster missing MCA proxy");
                UUID personId = person.getUUID();

                caster.hurt(level.damageSources().playerAttack(player), 14.0F);
                h.assertTrue(Math.abs(caster.getHealth() - 6.0F) < 0.01F,
                        "Expected 6 HP after 14 damage: " + caster.getHealth());
                h.assertTrue(SurrenderState.stage(caster) == SurrenderStage.NONE,
                        "6/20 HP Goety caster must keep fighting");

                caster.invulnerableTime = 0;
                caster.hurt(level.damageSources().playerAttack(player), 1.0F);
                h.assertTrue(Math.abs(caster.getHealth() - 5.0F) < 0.01F,
                        "Expected 5 HP after 1 damage: " + caster.getHealth());
                h.assertTrue(SurrenderState.stage(caster) == SurrenderStage.SURRENDERED,
                        "5/20 HP Goety caster did not surrender");
                h.assertFalse(IllagerAdapter.isExternalSpellCasting(caster),
                        "Surrendered Goety caster stayed casting");
                h.assertTrue(caster.getTarget() == null, "Surrendered Goety caster kept target");

                List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                        new AABB(caster.blockPosition()).inflate(4.0D));
                h.assertTrue(drops.isEmpty(), "Goety caster dropped fake cosmetic items on surrender");

                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(
                        player, caster, InteractionHand.MAIN_HAND);
                h.assertTrue(outcome.done(), "Goety caster redemption failed: " + outcome.messageKey());
                h.assertTrue(personId.equals(person.getUUID()), "Villager UUID changed");
                h.assertFalse(person.getTags().contains(GuardProxy.TAG_HOSTILE), "Hostile tag not cleared");
                CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
                h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.RESIDENT,
                        "API did not report RESIDENT after Goety caster redemption: " + info);
                person.discard();
                cleanupConfigAndEntities(level);
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }
}
