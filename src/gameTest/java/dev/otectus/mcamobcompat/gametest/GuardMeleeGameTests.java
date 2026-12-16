package dev.otectus.mcamobcompat.gametest;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.EntityVitalsMirror;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.GuardRecruitmentMode;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Controlled melee-approach and hit-execution tests on open level ground for native and converted guards.
 */
@GameTestHolder(McaMobCompatTests.CORE)
@PrefixGameTestTemplate(false)
public final class GuardMeleeGameTests {

    private static Difficulty savedDifficulty;
    private static Boolean savedMobSpawning;

    private GuardMeleeGameTests() {
    }

    private static void normal(ServerLevel level) {
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        GameRules.BooleanValue mobSpawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        if (savedMobSpawning == null) {
            savedMobSpawning = mobSpawning.get();
        }
        mobSpawning.set(false, level.getServer());
    }

    private static void restore(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
        if (savedDifficulty != null) {
            level.getServer().setDifficulty(savedDifficulty, true);
            savedDifficulty = null;
        }
        if (savedMobSpawning != null) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(savedMobSpawning, level.getServer());
            savedMobSpawning = null;
        }
    }

    @BeforeBatch(batch = "guard_melee_unbridged")
    public static void beforeUnbridged(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.treatGuardsAsMcaGuards, false);
    }

    @AfterBatch(batch = "guard_melee_unbridged")
    public static void afterUnbridged(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.treatGuardsAsMcaGuards);
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_adopted")
    public static void beforeAdopted(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_melee_adopted")
    public static void afterAdopted(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_enlisted_cardinal")
    public static void beforeEnlistedCardinal(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_melee_enlisted_cardinal")
    public static void afterEnlistedCardinal(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_enlisted_diagonal")
    public static void beforeEnlistedDiagonal(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_melee_enlisted_diagonal")
    public static void afterEnlistedDiagonal(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_enlisted_stay")
    public static void beforeEnlistedStay(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_melee_enlisted_stay")
    public static void afterEnlistedStay(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_mca_prof")
    public static void beforeMcaProf(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.guardRecruitmentMode, GuardRecruitmentMode.MCA_PROFESSION);
    }

    @AfterBatch(batch = "guard_melee_mca_prof")
    public static void afterMcaProf(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.guardRecruitmentMode);
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_push")
    public static void beforePush(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_melee_push")
    public static void afterPush(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_melee_ranged")
    public static void beforeRanged(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_melee_ranged")
    public static void afterRanged(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_vitals_mirror")
    public static void beforeVitals(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "guard_vitals_mirror")
    public static void afterVitals(ServerLevel level) {
        restore(level);
    }

    @BeforeBatch(batch = "guard_surrender")
    public static void beforeGuardSurrender(ServerLevel level) {
        normal(level);
        TestPlayers.clearLeftovers(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage, 4.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
    }

    @AfterBatch(batch = "guard_surrender")
    public static void afterGuardSurrender(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction);
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        restore(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static Zombie stationaryZombie(GameTestHelper h, BlockPos pos) {
        Zombie zombie = EntityType.ZOMBIE.create(h.getLevel());
        zombie.moveTo(Vec3.atBottomCenterOf(h.absolutePos(pos)));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        if (zombie.getAttribute(Attributes.MAX_HEALTH) != null) {
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100.0D);
        }
        zombie.setHealth(100.0F);
        h.getLevel().addFreshEntity(zombie);
        return zombie;
    }

    private static Mob nativeGuard(GameTestHelper h, BlockPos pos, ItemStack weapon) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE
                .getOptional(McaMobCompat.location("guardvillagers", "guard")).orElse(null);
        h.assertTrue(type != null, "Guard Villagers is not installed");
        Mob guard = (Mob) type.create(h.getLevel());
        guard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(pos)));
        guard.setItemSlot(EquipmentSlot.MAINHAND, weapon.copy());
        guard.setPersistenceRequired();
        guard.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(guard);
        return guard;
    }

    private static Mob enlistSwordGuard(GameTestHelper h, Villager villager, String playerName) {
        UUID id = UUID.nameUUIDFromBytes(("mcamobcompat-melee-" + playerName).getBytes());
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(id, playerName));
        player.moveTo(Vec3.atBottomCenterOf(villager.blockPosition().offset(0, 0, 2)));
        player.getAbilities().instabuild = false;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        player.setShiftKeyDown(true);
        try {
            var click = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, villager);
            NeoForge.EVENT_BUS.post(click);
            h.assertTrue(click.isCanceled(), "Guard Villagers conversion was not intercepted");
        } finally {
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        Mob actor = GuardProxy.guardOf(villager);
        if (actor == null) {
            // MCA_PROFESSION keeps the MCA villager itself as the combatant.
            return villager;
        }
        return actor;
    }

    private static double boxGap(AABB a, AABB b) {
        double dx = Math.max(0.0D, Math.max(a.minX - b.maxX, b.minX - a.maxX));
        double dy = Math.max(0.0D, Math.max(a.minY - b.maxY, b.minY - a.maxY));
        double dz = Math.max(0.0D, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static void measureMeleeFight(GameTestHelper h, String label, Mob attacker, Zombie target,
                                          Runnable cleanup) {
        attacker.setTarget(target);
        float startHp = target.getHealth();
        double[] minCenterDist = {Double.MAX_VALUE};
        double[] minBoxGap = {Double.MAX_VALUE};
        double[] lastCenterDist = {0.0D};
        int[] swingStarts = {0};
        boolean[] wasSwinging = {false};
        int[] serverIncomingHits = {0};
        int[] serverAppliedHits = {0};
        float[] damageDealt = {0.0F};

        Consumer<LivingIncomingDamageEvent> onIncoming = event -> {
            if (event.getEntity() == target && event.getSource().getEntity() == attacker) {
                serverIncomingHits[0]++;
            }
        };
        Consumer<LivingDamageEvent.Post> onDamaged = event -> {
            if (event.getEntity() == target && event.getSource().getEntity() == attacker) {
                serverAppliedHits[0]++;
                damageDealt[0] += event.getNewDamage();
            }
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingIncomingDamageEvent.class, onIncoming);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDamageEvent.Post.class, onDamaged);

        h.onEachTick(() -> {
            double center = attacker.distanceTo(target);
            double gap = boxGap(attacker.getBoundingBox(), target.getBoundingBox());
            if (center < minCenterDist[0]) {
                minCenterDist[0] = center;
            }
            if (gap < minBoxGap[0]) {
                minBoxGap[0] = gap;
            }
            lastCenterDist[0] = center;
            boolean swinging = attacker.swinging && attacker.swingTime <= 0;
            if (swinging && !wasSwinging[0]) {
                swingStarts[0]++;
            }
            wasSwinging[0] = attacker.swinging;
        });

        h.runAtTickTime(130, () -> {
            NeoForge.EVENT_BUS.unregister(onIncoming);
            NeoForge.EVENT_BUS.unregister(onDamaged);
            float lostHp = startHp - target.getHealth();
            McaMobCompat.LOGGER.info(
                    "MELEE_METRIC [{}] minCenter={} lastCenter={} minBoxGap={} swings={} incomingHits={} appliedHits={} lostHp={} target={}",
                    label, String.format("%.3f", minCenterDist[0]), String.format("%.3f", lastCenterDist[0]),
                    String.format("%.3f", minBoxGap[0]), swingStarts[0], serverIncomingHits[0], serverAppliedHits[0],
                    String.format("%.2f", lostHp), attacker.getTarget() == target);
            cleanup.run();
            h.assertTrue(lostHp >= 4.0F && serverAppliedHits[0] >= 1,
                    "[" + label + "] Guard failed to damage target: minCenter=" + String.format("%.3f", minCenterDist[0])
                            + " lastCenter=" + String.format("%.3f", lastCenterDist[0])
                            + " swings=" + swingStarts[0]
                            + " incomingHits=" + serverIncomingHits[0]
                            + " appliedHits=" + serverAppliedHits[0]
                            + " lostHp=" + lostHp);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_unbridged", timeoutTicks = 160)
    public static void unbridgedNativeGuardCardinalAndDiagonalMelee(GameTestHelper h) {
        floor(h);
        Mob guard = nativeGuard(h, new BlockPos(2, 1, 8), new ItemStack(Items.IRON_SWORD));
        h.assertTrue(GuardProxy.proxyOf(guard) == null, "Control guard was bridged unexpectedly");
        Zombie zombie = stationaryZombie(h, new BlockPos(9, 1, 8));
        measureMeleeFight(h, "native_unbridged_cardinal", guard, zombie, () -> {
            guard.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_adopted", timeoutTicks = 160)
    public static void adoptedBridgedGuardDiagonalMelee(GameTestHelper h) {
        floor(h);
        Mob guard = nativeGuard(h, new BlockPos(2, 1, 2), new ItemStack(Items.IRON_SWORD));
        Villager proxy = GuardProxy.create(h.getLevel(), guard);
        h.assertTrue(proxy != null, "No proxy was created for adopted guard");
        Zombie zombie = stationaryZombie(h, new BlockPos(8, 1, 8));
        measureMeleeFight(h, "adopted_bridged_diagonal", guard, zombie, () -> {
            guard.discard();
            proxy.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_enlisted_cardinal", timeoutTicks = 160)
    public static void enlistedNativeGuardCardinalMelee(GameTestHelper h) {
        floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(2, 1, 8));
        Mob guard = enlistSwordGuard(h, villager, "CardinalEnlister");
        h.assertTrue(guard != villager && GuardProxy.isProxy(villager), "Villager did not enlist to native guard");
        Zombie zombie = stationaryZombie(h, new BlockPos(9, 1, 8));
        measureMeleeFight(h, "enlisted_native_cardinal", guard, zombie, () -> {
            guard.discard();
            villager.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_enlisted_diagonal", timeoutTicks = 160)
    public static void enlistedNativeGuardDiagonalAndSizedMelee(GameTestHelper h) {
        floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(2, 1, 2));
        CompoundTag saved = villager.saveWithoutId(new CompoundTag());
        saved.putFloat(saved.contains("gene_size") ? "gene_size" : "GeneSize", 0.55F);
        villager.load(saved);
        Mob guard = enlistSwordGuard(h, villager, "DiagonalEnlister");
        h.assertTrue(guard != villager, "Villager did not enlist to native guard");
        Zombie zombie = stationaryZombie(h, new BlockPos(8, 1, 8));
        measureMeleeFight(h, "enlisted_native_diagonal_small_gene", guard, zombie, () -> {
            guard.discard();
            villager.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_enlisted_stay", timeoutTicks = 160)
    public static void enlistedFromStayCivilianMelee(GameTestHelper h) {
        floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(2, 1, 8));
        McaBinding.setMoveState(villager, "STAY");
        Mob guard = enlistSwordGuard(h, villager, "StayEnlister");
        h.assertTrue(guard != villager, "Villager did not enlist to native guard");
        Zombie zombie = stationaryZombie(h, new BlockPos(9, 1, 8));
        measureMeleeFight(h, "enlisted_from_stay_cardinal", guard, zombie, () -> {
            guard.discard();
            villager.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_mca_prof", timeoutTicks = 160)
    public static void mcaProfessionGuardClosesAndDamagesZombie(GameTestHelper h) {
        floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(2, 1, 8));
        Mob guard = enlistSwordGuard(h, villager, "ProfEnlister");
        h.assertTrue(guard == villager, "MCA_PROFESSION did not keep the villager itself");
        Zombie zombie = stationaryZombie(h, new BlockPos(9, 1, 8));
        measureMeleeFight(h, "mca_profession_cardinal", guard, zombie, () -> {
            villager.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_push", timeoutTicks = 80)
    public static void friendlyGuardsDoNotTargetEachOtherThroughProxyPush(GameTestHelper h) {
        floor(h);
        Mob guardA = nativeGuard(h, new BlockPos(5, 1, 5), new ItemStack(Items.IRON_SWORD));
        Villager proxyA = GuardProxy.create(h.getLevel(), guardA);
        Mob guardB = nativeGuard(h, new BlockPos(5, 1, 5), new ItemStack(Items.IRON_SWORD));
        Villager proxyB = GuardProxy.create(h.getLevel(), guardB);
        IronGolem golem = EntityType.IRON_GOLEM.create(h.getLevel());
        golem.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 1, 11))));
        golem.setNoAi(true);
        h.getLevel().addFreshEntity(golem);
        h.assertTrue(proxyA != null && proxyB != null, "Missing proxies for push test");
        guardA.setTarget(golem);

        int[] tick = {0};
        h.onEachTick(() -> {
            tick[0]++;
            if (tick[0] <= 35 && guardA.isAlive() && guardB.isAlive()) {
                Vec3 overlap = Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5)));
                guardA.setPos(overlap.x, overlap.y, overlap.z);
                guardB.setPos(overlap.x + 0.05D, overlap.y, overlap.z);
                proxyA.setTarget(golem);
            }
        });
        h.runAtTickTime(30, () -> {
            proxyA.setTarget(golem);
            guardB.push(proxyA);
        });
        h.runAtTickTime(45, () -> {
            Entity bTarget = guardB.getTarget();
            guardA.discard();
            proxyA.discard();
            guardB.discard();
            proxyB.discard();
            golem.discard();
            h.assertTrue(bTarget != guardA && bTarget != proxyA,
                    "Friendly guard targeted allied guard through proxy push: target=" + bTarget);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_melee_ranged", timeoutTicks = 160)
    public static void enlistedCrossbowGuardStillShootsAndDamagesZombie(GameTestHelper h) {
        floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(2, 1, 8));
        UUID id = UUID.nameUUIDFromBytes("mcamobcompat-crossbow".getBytes());
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(id, "CrossbowEnlister"));
        player.moveTo(Vec3.atBottomCenterOf(villager.blockPosition().offset(0, 0, 2)));
        player.getAbilities().instabuild = false;
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
        player.setShiftKeyDown(true);
        try {
            NeoForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, villager));
        } finally {
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        Mob guard = GuardProxy.guardOf(villager);
        h.assertTrue(guard != null && guard.getMainHandItem().is(Items.CROSSBOW), "Crossbow enlistment failed");
        Zombie zombie = stationaryZombie(h, new BlockPos(11, 1, 8));
        guard.setTarget(zombie);
        float startHp = zombie.getHealth();
        h.succeedWhen(() -> {
            h.assertTrue(zombie.getHealth() < startHp, "Crossbow guard did not damage zombie");
            h.assertTrue(guard.distanceTo(zombie) > 2.5F,
                    "Crossbow guard collapsed into melee distance: " + guard.distanceTo(zombie));
            guard.discard();
            villager.discard();
            zombie.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_vitals_mirror")
    public static void entityVitalsMirrorSyncsMaxHealthDamageHealAndArmor(GameTestHelper h) {
        floor(h);
        Mob actor = nativeGuard(h, new BlockPos(4, 1, 4), new ItemStack(Items.IRON_SWORD));
        Villager view = ProxyGameTests.mcaVillager(h, new BlockPos(6, 1, 4));
        try {
            actor.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40.0D);
            actor.getAttribute(Attributes.ARMOR).setBaseValue(14.0D);
            actor.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(2.0D);
            actor.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 0));
            actor.setHealth(40.0F);
            h.assertTrue(Math.abs(actor.getAbsorptionAmount() - 4.0F) < 1.0E-3F,
                    "Actor did not receive absorption effect");

            EntityVitalsMirror.mirror(actor, view);
            h.assertTrue(Math.abs(view.getMaxHealth() - 40.0F) < 1.0E-3F, "Max health did not mirror");
            h.assertTrue(Math.abs(view.getHealth() - 40.0F) < 1.0E-3F, "Full health did not mirror");
            h.assertTrue(Math.abs(view.getAbsorptionAmount() - 4.0F) < 1.0E-3F, "Absorption did not mirror");
            h.assertTrue(view.getArmorValue() == 14, "Armor value did not mirror: " + view.getArmorValue());
            h.assertTrue(Math.abs(view.getAttributeValue(Attributes.ARMOR_TOUGHNESS) - 2.0D) < 1.0E-3D,
                    "Armor toughness did not mirror");

            actor.setHealth(13.5F);
            actor.setAbsorptionAmount(1.5F);
            EntityVitalsMirror.mirror(actor, view);
            h.assertTrue(Math.abs(view.getHealth() - 13.5F) < 1.0E-3F, "Damaged health did not mirror");
            h.assertTrue(Math.abs(view.getAbsorptionAmount() - 1.5F) < 1.0E-3F, "Damaged absorption did not mirror");

            actor.setHealth(36.0F);
            EntityVitalsMirror.mirror(actor, view);
            h.assertTrue(Math.abs(view.getHealth() - 36.0F) < 1.0E-3F, "Healed health did not mirror");
            h.succeed();
        } finally {
            actor.discard();
            view.discard();
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guard_surrender", timeoutTicks = 80)
    public static void surrenderedPillagerDisengagesGuardVillagerAndProvokedGuardStaysIneligible(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "GuardTester",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 1, 8))), false);
        Mob guard = nativeGuard(h, new BlockPos(4, 1, 5), new ItemStack(Items.IRON_SWORD));
        Mob pillager = EntityType.PILLAGER.create(level);
        h.assertTrue(pillager != null, "Could not create Pillager");
        pillager.setPersistenceRequired();
        pillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 5))));
        pillager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        level.addFreshEntity(pillager);

        h.runAtTickTime(4, () -> {
            try {
                if (GuardProxy.proxyOf(guard) == null) {
                    GuardProxy.create(level, guard);
                }
                if (GuardProxy.proxyOf(pillager) == null) {
                    GuardProxy.create(level, pillager);
                }
                guard.setTarget(pillager);
                h.assertTrue(guard.getTarget() == pillager, "Guard failed to target fighting Pillager");

                pillager.hurt(level.damageSources().playerAttack(player), 4.0F);
                h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.SURRENDERED,
                        "Pillager did not surrender");
                h.assertTrue(guard.getTarget() == null, "Guard kept targeting calmly surrendered Pillager");
                guard.setTarget(pillager);
                h.assertTrue(guard.getTarget() == null, "Guard re-targeted calmly surrendered Pillager");

                float calmHp = pillager.getHealth();
                pillager.invulnerableTime = 0;
                pillager.hurt(level.damageSources().mobAttack(guard), 5.0F);
                h.assertTrue(Math.abs(calmHp - pillager.getHealth()) < 1.0E-4F,
                        "Guard damaged calmly surrendered Pillager");

                guard.setTarget(player);
                guard.hurt(level.damageSources().playerAttack(player), Math.max(4.0F, guard.getHealth() - 2.0F));
                h.assertFalse(SurrenderSystem.isEligible(guard), "Guard Villagers guard must stay ineligible");
                h.assertTrue(SurrenderState.stage(guard) == SurrenderStage.NONE,
                        "Provoked/low-health Guard Villagers guard surrendered");

                guard.discard();
                pillager.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }
}
