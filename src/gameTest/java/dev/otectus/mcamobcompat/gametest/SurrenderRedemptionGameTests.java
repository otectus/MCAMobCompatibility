package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterDepartures;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.RecoveryOperations;
import dev.otectus.mcamobcompat.character.TransitionKind;
import dev.otectus.mcamobcompat.character.TransitionStage;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * End-to-end verification of Surrender and Redemption (0.4.0) with MCA Reborn alone on Forge 1.20.1.
 */
@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class SurrenderRedemptionGameTests {

    private static final int RAID_TIMEOUT = 23600;
    private static final int RAID_TICKING_CHUNKS = 6;
    private static final int RAID_LAND_CHUNKS = (2 * RAID_TICKING_CHUNKS + 1) * (2 * RAID_TICKING_CHUNKS + 1);
    private static final int RAID_LOAD_WAIT = 20000;
    private static final int BRIDGE_WAIT = GuardProxy.CREATE_GRACE_TICKS + 40;

    private static final List<Runnable> CLEANUP = new ArrayList<>();
    private static Difficulty savedDifficulty;
    private static Boolean savedMobSpawning;
    private static Boolean savedTraderSpawning;
    private static Boolean savedPatrolSpawning;

    private SurrenderRedemptionGameTests() {
    }

    private static final class SimulatedCrashError extends Error {
    }

    private static void beforeDefault(ServerLevel level) {
        saveWorldRules(level);
        TestPlayers.clearLeftovers(level);
    }

    private static void afterDefault(ServerLevel level) {
        unpinAllSurrender();
        CharacterRedemption.beforeCommitHook = null;
        CharacterRedemption.afterCommitHook = null;
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
        restoreWorldRules(level);
    }

    @BeforeBatch(batch = "surrender_evoker")
    public static void beforeEvoker(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_evoker")
    public static void afterEvoker(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_witch")
    public static void beforeWitch(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_witch")
    public static void afterWitch(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_disarm")
    public static void beforeDisarm(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_disarm")
    public static void afterDisarm(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_fresh")
    public static void beforeFresh(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_fresh")
    public static void afterFresh(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_exclusions")
    public static void beforeExclusions(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_exclusions")
    public static void afterExclusions(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_redeem")
    public static void beforeRedeem(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_redeem")
    public static void afterRedeem(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_recovery")
    public static void beforeRecovery(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_recovery")
    public static void afterRecovery(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_disable_sync")
    public static void beforeDisableSync(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_disable_sync")
    public static void afterDisableSync(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_sound_routing")
    public static void beforeSoundRouting(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_sound_routing")
    public static void afterSoundRouting(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_dialogue_sep")
    public static void beforeDialogueSep(ServerLevel level) {
        beforeDefault(level);
    }

    @AfterBatch(batch = "surrender_dialogue_sep")
    public static void afterDialogueSep(ServerLevel level) {
        afterDefault(level);
    }

    @BeforeBatch(batch = "surrender_raid")
    public static void beforeRaid(ServerLevel level) {
        saveWorldRules(level);
        level.getServer().setDifficulty(Difficulty.EASY, true);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "surrender_raid")
    public static void afterRaid(ServerLevel level) {
        unpinAllSurrender();
        for (Runnable r : List.copyOf(CLEANUP)) {
            try {
                r.run();
            } catch (RuntimeException ignored) {
            }
        }
        CLEANUP.clear();
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
        restoreWorldRules(level);
    }

    private static void saveWorldRules(ServerLevel level) {
        MinecraftServer server = level.getServer();
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        server.setDifficulty(Difficulty.NORMAL, true);
        GameRules rules = level.getGameRules();
        if (savedMobSpawning == null) {
            savedMobSpawning = rules.getRule(GameRules.RULE_DOMOBSPAWNING).get();
        }
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        if (savedTraderSpawning == null) {
            savedTraderSpawning = rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).get();
        }
        rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(false, server);
        if (savedPatrolSpawning == null) {
            savedPatrolSpawning = rules.getRule(GameRules.RULE_DO_PATROL_SPAWNING).get();
        }
        rules.getRule(GameRules.RULE_DO_PATROL_SPAWNING).set(false, server);
    }

    private static void restoreWorldRules(ServerLevel level) {
        MinecraftServer server = level.getServer();
        GameRules rules = level.getGameRules();
        if (savedMobSpawning != null) {
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(savedMobSpawning, server);
            savedMobSpawning = null;
        }
        if (savedTraderSpawning != null) {
            rules.getRule(GameRules.RULE_DO_TRADER_SPAWNING).set(savedTraderSpawning, server);
            savedTraderSpawning = null;
        }
        if (savedPatrolSpawning != null) {
            rules.getRule(GameRules.RULE_DO_PATROL_SPAWNING).set(savedPatrolSpawning, server);
            savedPatrolSpawning = null;
        }
        if (savedDifficulty != null) {
            server.setDifficulty(savedDifficulty, true);
            savedDifficulty = null;
        }
    }

    private static void unpinAllSurrender() {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEliteLowHealthFraction);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderRetaliationTicks);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderRedemptionItem);
    }

    private static void walledFloor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                boolean wall = x == 0 || z == 0 || x == 13 || z == 13;
                if (wall) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                }
            }
        }
    }

    private static <T extends Mob> T spawnNatural(GameTestHelper h, EntityType<T> type, BlockPos rel, boolean noAi) {
        ServerLevel level = h.getLevel();
        T mob = type.create(level);
        h.assertTrue(mob != null, "Could not create " + EntityType.getKey(type));
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(rel)));
        mob.setNoAi(noAi);
        ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.SPAWN_EGG, null, null);
        level.addFreshEntity(mob);
        return mob;
    }

    private static void setMaxHp(Mob mob, double hp) {
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        mob.setHealth((float) hp);
    }

    private static Villager requireProxy(GameTestHelper h, Mob actor) {
        Villager proxy = GuardProxy.proxyOf(actor);
        if (proxy == null) {
            proxy = GuardProxy.create(h.getLevel(), actor);
        }
        h.assertTrue(proxy != null, "Expected hidden MCA identity for " + EntityType.getKey(actor.getType()));
        return proxy;
    }

    private static void clearSpawnInvulnerability(ServerPlayer player) {
        for (String name : new String[]{"spawnInvulnerableTime", "f_8921_"}) {
            try {
                Field f = ServerPlayer.class.getDeclaredField(name);
                f.setAccessible(true);
                f.setInt(player, 0);
                return;
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static boolean click(ServerPlayer player, Entity target, InteractionHand hand) {
        PlayerInteractEvent.EntityInteract event = new PlayerInteractEvent.EntityInteract(player, hand, target);
        MinecraftForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    private static void castFangs(Evoker evoker) {
        try {
            Method setSpell = SpellcasterIllager.class.getDeclaredMethod("setIsCastingSpell",
                    Class.forName("net.minecraft.world.entity.monster.SpellcasterIllager$IllagerSpell"));
            Class<?> enumCls = Class.forName("net.minecraft.world.entity.monster.SpellcasterIllager$IllagerSpell");
            @SuppressWarnings("unchecked")
            Object fangs = Enum.valueOf((Class<? extends Enum>) enumCls, "FANGS");
            setSpell.invoke(evoker, fangs);
            for (var f : SpellcasterIllager.class.getDeclaredFields()) {
                if (f.getType() == int.class) {
                    f.setAccessible(true);
                    f.setInt(evoker, 20);
                    break;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void pinZeroChancesDefaultThresholds() {
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage, 4.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderRetaliationTicks, 600);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderRedemptionItem, "minecraft:emerald");
    }

    // ------------------------------------------------------------------------- 1. Evoker 20 -> 6 -> 5

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_evoker", timeoutTicks = 80)
    public static void evokerLowHealthBoundaryAndRedemption(GameTestHelper h) {
        walledFloor(h);
        pinZeroChancesDefaultThresholds();
        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "EvokerTamer", h.absoluteVec(new Vec3(5.5D, 1.0D, 5.5D)), false);
        Evoker evoker = spawnNatural(h, EntityType.EVOKER, new BlockPos(7, 1, 5), false);
        setMaxHp(evoker, 20.0D);

        h.runAtTickTime(3, () -> {
            try {
                Villager person = requireProxy(h, evoker);
                UUID personUuid = person.getUUID();
                evoker.setTarget(player);
                castFangs(evoker);
                h.assertTrue(evoker.isCastingSpell(), "Evoker should be casting prior to threshold hit");

                // 20 - 14 = 6 HP (> 25% of 20 = 5 HP), 0% disarm chance => keeps fighting.
                evoker.hurt(level.damageSources().playerAttack(player), 14.0F);
                h.assertTrue(evoker.isAlive() && Math.abs(evoker.getHealth() - 6.0F) < 0.01F,
                        "Expected 6 HP after 14 damage: " + evoker.getHealth());
                h.assertTrue(SurrenderState.stage(evoker) == SurrenderStage.NONE,
                        "6/20 HP Evoker must keep fighting when random chances are 0");
                h.assertTrue(evoker.isCastingSpell(), "Evoker at 6 HP should not have spell stopped yet");

                // Further 1 HP melee hit => 5 HP (<= 25%) => stops spell & surrenders.
                evoker.invulnerableTime = 0;
                evoker.hurt(level.damageSources().playerAttack(player), 1.0F);
                h.assertTrue(evoker.isAlive() && Math.abs(evoker.getHealth() - 5.0F) < 0.01F,
                        "Expected 5 HP after 1 damage: " + evoker.getHealth());
                h.assertTrue(SurrenderState.stage(evoker) == SurrenderStage.SURRENDERED,
                        "5/20 HP Evoker must surrender");
                h.assertFalse(evoker.isCastingSpell(), "Surrendered Evoker must stop casting spells");
                h.assertTrue(evoker.getTarget() == null, "Surrendered Evoker must drop its target");

                // Summons / fangs owned by a calm Evoker are blocked.
                EvokerFangs fangs = new EvokerFangs(level, evoker.getX(), evoker.getY(), evoker.getZ(), 0.0F, 0, evoker);
                h.assertFalse(level.addFreshEntity(fangs), "EvokerFangs from calm Evoker were not cancelled");
                Vex vex = EntityType.VEX.create(level);
                vex.moveTo(evoker.position());
                vex.setOwner(evoker);
                h.assertFalse(level.addFreshEntity(vex), "Vex summon from calm Evoker was not cancelled");

                // Redeem into the exact same MCA Villager.
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 3));
                h.assertTrue(click(player, evoker, InteractionHand.MAIN_HAND), "Redemption click was not intercepted");
                h.assertTrue(evoker.isRemoved(), "Redeemed Evoker actor should be removed");
                h.assertTrue(!person.isRemoved() && personUuid.equals(person.getUUID()),
                        "Same MCA person was not preserved across redemption");
                h.assertTrue(player.getMainHandItem().getCount() == 2, "Expected exactly 1 emerald consumed");
                CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
                h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.RESIDENT,
                        "API did not report RESIDENT after Evoker redemption: " + info);
                person.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    // ------------------------------------------------------------------------- 2. Witch 20 -> 6 -> 5

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_witch", timeoutTicks = 80)
    public static void witchLowHealthBoundaryAndRedemption(GameTestHelper h) {
        walledFloor(h);
        pinZeroChancesDefaultThresholds();
        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "WitchTamer", h.absoluteVec(new Vec3(5.5D, 1.0D, 5.5D)), false);
        Witch witch = spawnNatural(h, EntityType.WITCH, new BlockPos(7, 1, 5), false);
        setMaxHp(witch, 20.0D);
        if (witch.getAttribute(Attributes.ARMOR) != null) {
            witch.getAttribute(Attributes.ARMOR).setBaseValue(0.0D);
        }

        h.runAtTickTime(3, () -> {
            try {
                Villager person = requireProxy(h, witch);
                String originalClothes = McaBinding.clothes(person).orElse("");
                h.assertTrue(originalClothes.startsWith("mcamobcompat:skins/clothing/witch/"),
                        "Expected witch outfit: " + originalClothes);

                witch.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.POTION));
                witch.setUsingItem(true);

                witch.hurt(level.damageSources().playerAttack(player), 14.0F);
                h.assertTrue(Math.abs(witch.getHealth() - 6.0F) < 0.01F,
                        "Expected 6 HP after 14 damage: " + witch.getHealth());
                h.assertTrue(SurrenderState.stage(witch) == SurrenderStage.NONE,
                        "6/20 HP Witch must keep fighting");

                witch.invulnerableTime = 0;
                witch.hurt(level.damageSources().playerAttack(player), 1.0F);
                h.assertTrue(Math.abs(witch.getHealth() - 5.0F) < 0.01F,
                        "Expected 5 HP after 1 damage: " + witch.getHealth());
                h.assertTrue(SurrenderState.stage(witch) == SurrenderStage.SURRENDERED,
                        "5/20 HP Witch must surrender");
                h.assertFalse(witch.isDrinkingPotion(), "Surrendered Witch must stop potion drinking");
                h.assertFalse(witch.isUsingItem(), "Surrendered Witch must stop using items");

                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(player, witch, InteractionHand.MAIN_HAND);
                h.assertTrue(outcome.done(), "Witch redemption failed: " + outcome.messageKey());
                h.assertTrue(originalClothes.equals(McaBinding.clothes(person).orElse("")),
                        "Witch outfit was overwritten during redemption");
                h.assertTrue(player.getMainHandItem().isEmpty(), "Expected emerald consumed");
                person.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    // ------------------------------------------------------------------------- 3. Pillager disarm, defenders, retaliation, timeout

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_disarm", timeoutTicks = 120)
    public static void pillagerForcedDisarmDefendersRetaliationAndTimeout(GameTestHelper h) {
        walledFloor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage, 4.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderRetaliationTicks, 45);

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "Disarmer", h.absoluteVec(new Vec3(5.5D, 1.0D, 5.5D)), false);
        clearSpawnInvulnerability(player);
        Pillager pillager = spawnNatural(h, EntityType.PILLAGER, new BlockPos(6, 1, 5), false);
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.setHoverName(Component.literal("Raider Bow"));
        crossbow.enchant(Enchantments.QUICK_CHARGE, 1);
        pillager.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
        ItemStack banner = Raid.getLeaderBannerInstance();
        pillager.setItemSlot(EquipmentSlot.HEAD, banner);

        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        golem.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 1, 5))));
        golem.setPlayerCreated(true);
        level.addFreshEntity(golem);

        final boolean[] disarmedDone = {false};
        final boolean[] retaliated = {false};
        final boolean[] golemDamageTested = {false};
        final float[] playerStartHealth = {player.getHealth()};

        h.onEachTick(() -> {
            if (!disarmedDone[0] && h.getTick() >= 3) {
                requireProxy(h, pillager);
                golem.setTarget(pillager);
                h.assertTrue(golem.getTarget() == pillager, "IronGolem failed to target fighting Pillager");

                pillager.invulnerableTime = 0;
                pillager.hurt(level.damageSources().playerAttack(player), 4.0F);
                h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.SURRENDERED,
                        "Forced disarm failed on >=4 HP melee hit");
                h.assertTrue(SurrenderState.isDisarmed(pillager), "Pillager disarmed flag missing");
                h.assertTrue(pillager.getMainHandItem().isEmpty(), "Disarmed Pillager still holds crossbow");
                h.assertTrue(!pillager.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "Armor/banner slot must remain intact");
                h.assertFalse(pillager.canPickUpLoot(), "Disarmed Pillager must not immediately pick crossbow back up");

                List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                        new AABB(pillager.blockPosition()).inflate(4.0D),
                        e -> e.getItem().is(Items.CROSSBOW));
                h.assertTrue(drops.size() == 1, "Expected exactly 1 dropped crossbow, found " + drops.size());
                ItemStack dropped = drops.get(0).getItem();
                h.assertTrue("Raider Bow".equals(dropped.getHoverName().getString()), "Dropped crossbow lost custom name");
                h.assertTrue(dropped.isEnchanted(), "Dropped crossbow lost enchantment");

                h.assertTrue(golem.getTarget() == null, "IronGolem kept targeting calm Pillager");
                golem.setTarget(pillager);
                h.assertTrue(golem.getTarget() == null, "IronGolem was allowed to re-target calm Pillager");

                float hpBeforeGolemHit = pillager.getHealth();
                pillager.invulnerableTime = 0;
                pillager.hurt(level.damageSources().mobAttack(golem), 6.0F);
                h.assertTrue(Math.abs(hpBeforeGolemHit - pillager.getHealth()) < 1.0E-4F, "IronGolem damaged calm Pillager");
                golemDamageTested[0] = true;
                golem.discard();

                // Next tick / next hit provokes retaliation (same trigger hit never provoked retaliation).
                disarmedDone[0] = true;
                return;
            }
            if (disarmedDone[0] && !retaliated[0] && h.getTick() >= 5) {
                playerStartHealth[0] = player.getHealth();
                pillager.invulnerableTime = 0;
                player.invulnerableTime = 0;
                pillager.hurt(level.damageSources().playerAttack(player), 2.0F);
                h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.RETALIATING,
                        "Subsequent hit must break truce into RETALIATING");
                h.assertTrue(pillager.getMainHandItem().isEmpty(), "Retaliating disarmed Pillager must not invent a weapon");
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD));
                CharacterRedemption.Outcome refused = CharacterRedemption.redeem(player, pillager, InteractionHand.MAIN_HAND);
                h.assertTrue(!refused.done() && "message.mcamobcompat.redeem.retaliating".equals(refused.messageKey()),
                        "Redemption during retaliation must refuse: " + refused.messageKey());
                retaliated[0] = true;
                return;
            }
            if (retaliated[0] && h.getTick() >= 60) {
                h.assertTrue(golemDamageTested[0], "Golem calm check missing");
                h.assertTrue(player.getHealth() < playerStartHealth[0],
                        "Disarmed retaliating Pillager never hurt aggressor unarmed");
                h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.SURRENDERED,
                        "Pillager failed to calm back to SURRENDERED after timeout even at low HP");
                List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                        new AABB(pillager.blockPosition()).inflate(6.0D),
                        e -> e.getItem().is(Items.CROSSBOW));
                h.assertTrue(drops.size() == 1, "Crossbow drop duplicated across retaliation/calm cycle");
                pillager.discard();
                golem.discard();
                TestPlayers.leave(player);
                h.succeed();
            }
        });
    }

    // ------------------------------------------------------------------------- 4. Last Raid Captain Surrenders

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_raid", timeoutTicks = RAID_TIMEOUT)
    public static void raidCaptainSurrenderEndsRaidWithoutFakeDeath(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmMinDamage, 4.0D);

        BlockPos corner = h.absolutePos(BlockPos.ZERO);
        int top = level.getMinBuildHeight();
        for (int x = -4; x < 20; x++) {
            for (int z = -4; z < 20; z++) {
                top = Math.max(top, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,
                        corner.getX() + x, corner.getZ() + z));
            }
        }
        int platform = Math.min(top, level.getMaxBuildHeight() - 8);
        for (int x = -4; x < 20; x++) {
            for (int z = -4; z < 20; z++) {
                level.setBlock(new BlockPos(corner.getX() + x, platform, corner.getZ() + z), Blocks.STONE.defaultBlockState(), 3);
                for (int y = 1; y <= 4; y++) {
                    level.setBlock(new BlockPos(corner.getX() + x, platform + y, corner.getZ() + z), Blocks.AIR.defaultBlockState(), 3);
                }
            }
        }
        BlockPos bell = new BlockPos(corner.getX() + 8, platform + 1, corner.getZ() + 8);
        level.getPoiManager().getInRange(holder -> true, bell, 96,
                net.minecraft.world.entity.ai.village.poi.PoiManager.Occupancy.ANY)
                .map(r -> r.getPos().immutable()).toList().forEach(pos -> level.getPoiManager().remove(pos));
        level.setBlock(bell, Blocks.BELL.defaultBlockState(), 3);

        List<ChunkPos> forced = new ArrayList<>();
        ChunkPos centerChunk = new ChunkPos(bell);
        for (int dx = -RAID_TICKING_CHUNKS; dx <= RAID_TICKING_CHUNKS; dx++) {
            for (int dz = -RAID_TICKING_CHUNKS; dz <= RAID_TICKING_CHUNKS; dz++) {
                ChunkPos cp = new ChunkPos(centerChunk.x + dx, centerChunk.z + dz);
                if (level.setChunkForced(cp.x, cp.z, true)) {
                    forced.add(cp);
                }
            }
        }
        CLEANUP.add(() -> {
            if (level.getPoiManager().existsAtPosition(PoiTypes.MEETING, bell)) {
                level.getPoiManager().release(bell);
            }
            level.getPoiManager().remove(bell);
            for (int x = -4; x < 20; x++) {
                for (int z = -4; z < 20; z++) {
                    for (int y = 0; y <= 4; y++) {
                        level.setBlock(new BlockPos(corner.getX() + x, platform + y, corner.getZ() + z), Blocks.AIR.defaultBlockState(), 3);
                    }
                }
            }
            forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        });

        ServerPlayer hero = TestPlayers.join(level, "RaidRedeemer",
                new Vec3(corner.getX() + 8.5D, platform + 1.0D, corner.getZ() + 3.5D), true);
        CLEANUP.add(() -> TestPlayers.leave(hero));

        final long start = h.getTick();
        final long[] ready = {start};
        final long[] waveSeen = {0L};
        final Raid[] raidRef = {null};
        final int[] handledWave = {0};
        final AtomicInteger captainDeaths = new AtomicInteger();
        final Raider[] finalCaptain = {null};
        final int[] killStatBefore = {-1};
        final int[] stage = {0};

        Consumer<LivingDeathEvent> deathListener = event -> {
            if (finalCaptain[0] != null && event.getEntity() == finalCaptain[0]) {
                captainDeaths.incrementAndGet();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingDeathEvent.class, deathListener);
        CLEANUP.add(() -> MinecraftForge.EVENT_BUS.unregister(deathListener));

        h.onEachTick(() -> {
            long now = h.getTick();
            if (stage[0] == 0) {
                int ticking = 0;
                for (int dx = -RAID_TICKING_CHUNKS; dx <= RAID_TICKING_CHUNKS; dx++) {
                    for (int dz = -RAID_TICKING_CHUNKS; dz <= RAID_TICKING_CHUNKS; dz++) {
                        ChunkPos cp = new ChunkPos(centerChunk.x + dx, centerChunk.z + dz);
                        if (level.isPositionEntityTicking(cp.getMiddleBlockPosition(bell.getY()))) {
                            ticking++;
                        }
                    }
                }
                if (now < start + 2 || ticking != RAID_LAND_CHUNKS) {
                    h.assertTrue(now < start + RAID_LOAD_WAIT,
                            "Village land never started ticking: " + ticking + " of " + RAID_LAND_CHUNKS);
                    return;
                }
                ready[0] = now;
                boolean claimed = level.getPoiManager().take(holder -> holder.is(PoiTypes.MEETING),
                        (holder, pos) -> pos.equals(bell), bell, 2).isPresent();
                h.assertTrue(claimed, "Bell did not register as meeting POI");
                stage[0] = 1;
                return;
            }
            if (stage[0] == 1) {
                if (!level.isVillage(bell)) {
                    h.assertTrue(now < ready[0] + 100, "Bell never formed a village");
                    return;
                }
                hero.addEffect(new MobEffectInstance(MobEffects.BAD_OMEN, 120000, 0));
                raidRef[0] = level.getRaids().createOrExtendRaid(hero);
                h.assertTrue(raidRef[0] != null && level.isVillage(raidRef[0].getCenter())
                        && raidRef[0].getCenter().closerThan(bell, 64.0D), "Could not start test raid");
                Raid started = raidRef[0];
                CLEANUP.add(started::stop);
                h.assertTrue(started.getNumGroups(Difficulty.EASY) == 3, "Easy raid must have 3 waves");
                stage[0] = 2;
                return;
            }
            Raid raid = raidRef[0];
            if (stage[0] == 2) {
                int wave = raid.getGroupsSpawned();
                if (wave <= handledWave[0]) {
                    h.assertTrue(!raid.isStopped(), "Raid stopped before wave " + (handledWave[0] + 1));
                    return;
                }
                waveSeen[0] = now;
                handledWave[0] = wave;
                stage[0] = 3;
                return;
            }
            if (stage[0] == 3) {
                if (now < waveSeen[0] + BRIDGE_WAIT) {
                    return;
                }
                int wave = handledWave[0];
                Raider leader = raid.getLeader(wave);
                h.assertTrue(leader != null, "Missing captain in wave " + wave);
                if (wave < 3) {
                    for (Raider r : new ArrayList<>(raid.getAllRaiders())) {
                        r.hurt(r.damageSources().playerAttack(hero), 1000.0F);
                    }
                    stage[0] = 4;
                    return;
                }
                for (Raider r : new ArrayList<>(raid.getAllRaiders())) {
                    if (r != leader) {
                        r.hurt(r.damageSources().playerAttack(hero), 1000.0F);
                    }
                }
                finalCaptain[0] = leader;
                stage[0] = 5;
                return;
            }
            if (stage[0] == 4) {
                if (raid.getTotalRaidersAlive() == 0) {
                    stage[0] = 2;
                }
                return;
            }
            if (stage[0] == 5) {
                Raider cap = finalCaptain[0];
                if (GuardProxy.proxyOf(cap) == null && cap.tickCount < GuardProxy.CREATE_GRACE_TICKS + 25) {
                    return;
                }
                h.assertTrue(SurrenderSystem.isEligible(cap), "Wave 3 captain must be surrender-eligible: " + cap.getType());
                killStatBefore[0] = hero.getStats().getValue(Stats.ENTITY_KILLED.get(cap.getType()));
                AABB around = new AABB(cap.blockPosition()).inflate(6.0D);
                int bannersBefore = level.getEntitiesOfClass(ItemEntity.class, around,
                        e -> e.getItem().is(Items.WHITE_BANNER)).size();

                cap.invulnerableTime = 0;
                cap.hurt(level.damageSources().playerAttack(hero), 6.0F);

                h.assertTrue(cap.isAlive(), "Surrendering captain died instead of yielding");
                h.assertTrue(captainDeaths.get() == 0, "Captain surrender fired a fake death event");
                h.assertTrue(SurrenderState.stage(cap) == SurrenderStage.SURRENDERED,
                        "Final captain did not enter SURRENDERED");
                h.assertFalse(cap.hasActiveRaid(), "Surrendered captain stayed in raid");
                h.assertFalse(cap.isPatrolLeader(), "Surrendered captain remained patrol leader");
                h.assertTrue(raid.getTotalRaidersAlive() == 0, "Raid alive count did not hit 0");
                h.assertTrue(raid.getLeader(3) == null, "Raid still tracked surrendered captain");
                h.assertTrue(raid.getHealthOfLivingRaiders() <= 0.01F,
                        "Raid boss bar health did not clear: " + raid.getHealthOfLivingRaiders());
                h.assertTrue(killStatBefore[0] == hero.getStats().getValue(Stats.ENTITY_KILLED.get(cap.getType())),
                        "Captain surrender granted kill credit");
                int bannersAfter = level.getEntitiesOfClass(ItemEntity.class, around,
                        e -> e.getItem().is(Items.WHITE_BANNER)).size();
                h.assertTrue(bannersBefore == bannersAfter, "Captain surrender dropped duplicate ominous banner");
                stage[0] = 6;
                return;
            }
            if (stage[0] == 6) {
                if (raid.isVictory()) {
                    h.assertTrue(finalCaptain[0].getCurrentRaid() == null, "Captain rejoined finished raid");
                    finalCaptain[0].discard();
                    h.succeed();
                } else {
                    h.assertTrue(!raid.isLoss() && !raid.isStopped(), "Raid ended without victory after final captain surrendered");
                }
            }
        });
    }

    // ------------------------------------------------------------------------- 5. Fresh Spawn Boundaries & No Reroll

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_fresh", timeoutTicks = 60)
    public static void freshSpawnBoundariesAndReloadNoReroll(GameTestHelper h) {
        walledFloor(h);
        ServerLevel level = h.getLevel();
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);

        Pillager armed = spawnNatural(h, EntityType.PILLAGER, new BlockPos(4, 1, 5), false);
        final Pillager[] autoYieldRef = {null};
        final Witch[] witchRef = {null};
        final Pillager[] reloadedRef = {null};

        h.runAtTickTime(3, () -> {
            h.assertTrue(SurrenderState.isSpawnRolled(armed), "Armed pillager missing spawn-rolled stamp");
            h.assertTrue(SurrenderState.stage(armed) == SurrenderStage.NONE && !armed.getMainHandItem().isEmpty(),
                    "unarmedSpawnChance=0.0 disarmed fresh pillager");

            ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);
            autoYieldRef[0] = spawnNatural(h, EntityType.PILLAGER, new BlockPos(7, 1, 5), false);
            witchRef[0] = spawnNatural(h, EntityType.WITCH, new BlockPos(10, 1, 5), false);

            // Save & reload the already-armed Pillager while unarmedSpawnChance is 1.0 => never rerolls.
            CompoundTag tag = new CompoundTag();
            h.assertTrue(armed.save(tag), "Could not save armed pillager NBT");
            armed.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            Entity reloaded = EntityType.loadEntityRecursive(tag, level, e -> e);
            h.assertTrue(reloaded instanceof Pillager, "Reload failed");
            level.addWorldGenChunkEntities(Stream.of(reloaded));
            reloadedRef[0] = (Pillager) reloaded;
        });

        h.runAtTickTime(6, () -> {
            Pillager autoYield = autoYieldRef[0];
            Witch witch = witchRef[0];
            Pillager reloadedPillager = reloadedRef[0];
            h.assertTrue(SurrenderState.isSpawnRolled(autoYield), "Auto-yielded pillager missing spawn-rolled stamp");
            h.assertTrue(SurrenderState.stage(autoYield) == SurrenderStage.SURRENDERED && autoYield.getMainHandItem().isEmpty(),
                    "unarmedSpawnChance=1.0 did not start fresh pillager surrendered unarmed");
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class,
                    new AABB(autoYield.blockPosition()).inflate(4.0D), e -> e.getItem().is(Items.CROSSBOW));
            h.assertTrue(drops.isEmpty(), "Fresh-spawn unarmed surrender generated a free crossbow drop");

            h.assertTrue(SurrenderState.stage(witch) == SurrenderStage.NONE,
                    "Naturally unarmed witch must not start surrendered on fresh spawn even at 1.0 chance");

            h.assertTrue(SurrenderState.stage(reloadedPillager) == SurrenderStage.NONE
                            && !reloadedPillager.getMainHandItem().isEmpty(),
                    "Reloading an already-rolled actor rerolled unarmed spawn surrender");

            reloadedPillager.discard();
            autoYield.discard();
            witch.discard();
            h.succeed();
        });
    }

    // ------------------------------------------------------------------------- 6. Weapon Loss, Exclusions & Ineligible

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_exclusions", timeoutTicks = 80)
    public static void weaponLossExclusionsLethalAndIneligible(GameTestHelper h) {
        walledFloor(h);
        pinZeroChancesDefaultThresholds();
        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "Tester", h.absoluteVec(new Vec3(4.5D, 1.0D, 5.5D)), false);

        Pillager fighter = spawnNatural(h, EntityType.PILLAGER, new BlockPos(6, 1, 5), false);
        Pillager nonTriggerTarget = spawnNatural(h, EntityType.PILLAGER, new BlockPos(8, 1, 5), true);
        setMaxHp(nonTriggerTarget, 20.0D);
        Pillager lethalTarget = spawnNatural(h, EntityType.PILLAGER, new BlockPos(10, 1, 5), true);
        WanderingTrader trader = spawnNatural(h, EntityType.WANDERING_TRADER, new BlockPos(4, 1, 9), false);

        EntityType<?> mcaType = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("mca", "male_villager")).orElse(null);
        Villager plainVillager = (Villager) mcaType.create(level);
        plainVillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 9))));
        level.addFreshEntity(plainVillager);

        final Villager[] lethalProxyRef = {null};

        h.runAtTickTime(4, () -> {
            // Projectiles, zero damage, indirect magic, incidental sweep must NOT trigger melee surrender.
            AbstractArrow arrow = EntityType.ARROW.create(level);
            arrow.setOwner(player);
            nonTriggerTarget.hurt(level.damageSources().arrow(arrow, player), 16.0F);
            h.assertTrue(SurrenderState.stage(nonTriggerTarget) == SurrenderStage.NONE,
                    "Projectile hit must not trigger melee surrender");
            arrow.discard();

            nonTriggerTarget.invulnerableTime = 0;
            nonTriggerTarget.hurt(level.damageSources().playerAttack(player), 0.0F);
            h.assertTrue(SurrenderState.stage(nonTriggerTarget) == SurrenderStage.NONE,
                    "Zero damage hit must not trigger surrender");

            // Simulate sweep hit where player's primary swing targets fighter, not nonTriggerTarget.
            nonTriggerTarget.invulnerableTime = 0;
            MinecraftForge.EVENT_BUS.post(new AttackEntityEvent(player, fighter));
            nonTriggerTarget.hurt(level.damageSources().playerAttack(player), 2.0F);
            h.assertTrue(SurrenderState.stage(nonTriggerTarget) == SurrenderStage.NONE,
                    "Incidental sweep hit must not trigger surrender");

            // Lethal hit still kills normally (proxy settles at end of tick via GuardDamageRelayHandler).
            lethalProxyRef[0] = requireProxy(h, lethalTarget);
            lethalTarget.hurt(level.damageSources().playerAttack(player), 1000.0F);
            h.assertFalse(lethalTarget.isAlive(), "Lethal hit failed to kill");

            // Provoked Wandering Trader & ordinary MCA Villager stay ineligible even at low health.
            trader.setTarget(player);
            trader.hurt(level.damageSources().playerAttack(player), 16.0F);
            h.assertFalse(SurrenderSystem.isEligible(trader), "Provoked WanderingTrader must remain ineligible");
            h.assertTrue(SurrenderState.stage(trader) == SurrenderStage.NONE, "WanderingTrader surrendered");

            plainVillager.hurt(level.damageSources().playerAttack(player), 16.0F);
            h.assertFalse(SurrenderSystem.isEligible(plainVillager), "MCA villager must stay ineligible");
            h.assertTrue(SurrenderState.stage(plainVillager) == SurrenderStage.NONE, "MCA villager surrendered");

            // Remove Pillager's last weapon -> wait confirmation ticks -> surrenders once.
            fighter.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            fighter.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        });

        h.runAtTickTime(12, () -> {
            try {
                h.assertTrue(lethalProxyRef[0] != null && !lethalProxyRef[0].isAlive(),
                        "Outlaw proxy failed to die on lethal hit");
                h.assertTrue(SurrenderState.stage(fighter) == SurrenderStage.SURRENDERED,
                        "Weapon-dependent Pillager did not surrender after confirmed weapon loss");
                fighter.discard();
                nonTriggerTarget.discard();
                trader.discard();
                plainVillager.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    // ------------------------------------------------------------------------- 7. Redemption & Identity Preservation

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_redeem", timeoutTicks = 80)
    public static void redemptionValidationIdentityPreservationAndReload(GameTestHelper h) {
        walledFloor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);

        ServerLevel level = h.getLevel();
        ServerPlayer playerA = TestPlayers.join(level, "RedeemerA", h.absoluteVec(new Vec3(5.5D, 1.0D, 5.5D)), false);
        ServerPlayer playerB = TestPlayers.join(level, "RedeemerB", h.absoluteVec(new Vec3(5.5D, 1.0D, 6.5D)), false);
        ServerPlayer creativePlayer = TestPlayers.join(level, "CreativeRedeemer", h.absoluteVec(new Vec3(9.5D, 1.0D, 5.5D)), true);

        Pillager mainActor = spawnNatural(h, EntityType.PILLAGER, new BlockPos(6, 1, 5), false);
        Pillager creativeActor = spawnNatural(h, EntityType.PILLAGER, new BlockPos(10, 1, 5), false);

        h.runAtTickTime(3, () -> {
            try {
                h.assertTrue(SurrenderState.stage(mainActor) == SurrenderStage.SURRENDERED, "Actor not surrendered");
                Villager person = requireProxy(h, mainActor);
                UUID canonicalUuid = person.getUUID();
                String expectedName = person.getName().getString();
                String expectedClothes = McaBinding.clothes(person).orElse("");
                h.assertTrue(expectedClothes.startsWith("mcamobcompat:skins/clothing/pillager/"),
                        "Expected pillager outfit before redemption: " + expectedClothes);
                h.assertTrue(person.getTags().contains(GuardProxy.TAG_HOSTILE), "Hostile tag missing before redemption");
                McaBinding.modHearts(person, playerA, 15);
                int heartsBefore = McaBinding.hearts(person, playerA.getUUID()).orElse(0);
                CompoundTag beforeMca = new CompoundTag();
                person.saveWithoutId(beforeMca);

                // Give real armor/possessions and fill villager inventory so overflow drop is exercised too.
                ItemStack helmet = new ItemStack(Items.IRON_HELMET);
                helmet.setHoverName(Component.literal("Guard Helmet"));
                mainActor.setItemSlot(EquipmentSlot.HEAD, helmet);
                for (int i = 0; i < person.getInventory().getContainerSize(); i++) {
                    person.getInventory().setItem(i, new ItemStack(Items.STICK, 1));
                }

                // Wrong item refused without changing anything.
                playerA.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.APPLE, 4));
                CharacterRedemption.Outcome wrong = CharacterRedemption.redeem(playerA, mainActor, InteractionHand.MAIN_HAND);
                h.assertTrue(!wrong.done() && "message.mcamobcompat.redeem.wrong_item".equals(wrong.messageKey()),
                        "Wrong item was not refused cleanly: " + wrong.messageKey());

                // Offhand emerald accepted in Survival + simultaneous second player loses cleanly.
                playerA.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                playerA.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.EMERALD, 3));
                playerB.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 3));

                CharacterRedemption.Outcome first = CharacterRedemption.redeem(playerA, mainActor, InteractionHand.OFF_HAND);
                CharacterRedemption.Outcome second = CharacterRedemption.redeem(playerB, mainActor, InteractionHand.MAIN_HAND);
                h.assertTrue(first.done(), "Offhand redemption failed: " + first.messageKey());
                h.assertFalse(second.done(), "Second simultaneous redemption unexpectedly succeeded");
                h.assertTrue(playerA.getOffhandItem().getCount() == 2, "Expected strictly 1 emerald charged to first player");
                h.assertTrue(playerB.getMainHandItem().getCount() == 3, "Second player must not be charged");

                // Identity, appearance, hearts, outfit, tags, possessions, API checks.
                h.assertTrue(mainActor.isRemoved() && mainActor.getRemovalReason() == Entity.RemovalReason.DISCARDED,
                        "Actor not retired cleanly");
                h.assertFalse(person.isRemoved(), "Redeemed villager missing");
                h.assertTrue(canonicalUuid.equals(person.getUUID()), "Villager UUID changed on redemption");
                h.assertTrue(expectedName.equals(person.getName().getString()), "Villager name changed on redemption");
                h.assertTrue(heartsBefore == McaBinding.hearts(person, playerA.getUUID()).orElse(0),
                        "Hearts changed across redemption");
                h.assertTrue(expectedClothes.equals(McaBinding.clothes(person).orElse("")),
                        "Raider uniform lost across redemption (keepingClothes broken)");
                if (beforeMca.contains("genetics")) {
                    CompoundTag afterMca = new CompoundTag();
                    person.saveWithoutId(afterMca);
                    h.assertTrue(beforeMca.getCompound("genetics").equals(afterMca.getCompound("genetics")),
                            "Genetics changed across redemption");
                }
                h.assertFalse(person.getTags().contains(GuardProxy.TAG_HOSTILE), "mcamobcompat_hostile not cleared");
                h.assertFalse(person.getTags().contains(GuardProxy.TAG_PROXY), "mcamobcompat_proxy not cleared");
                h.assertFalse(GuardProxy.isProxy(person), "Person still treated as proxy");
                h.assertFalse(person.isInvisible() || person.isNoAi(), "Villager visibility/AI not restored");
                h.assertTrue(GuardProxy.guardOf(person) == null, "Redeemed villager still linked to an actor");
                CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
                h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.RESIDENT && info.residentActions(),
                        "API did not report RESIDENT: " + info);

                List<ItemEntity> overflowHelmets = level.getEntitiesOfClass(ItemEntity.class,
                        new AABB(person.blockPosition()).inflate(4.0D), e -> e.getItem().is(Items.IRON_HELMET));
                h.assertTrue(overflowHelmets.size() == 1, "Overflow helmet must be dropped safely once");
                h.assertTrue("Guard Helmet".equals(overflowHelmets.get(0).getItem().getHoverName().getString()),
                        "Dropped helmet lost item metadata");

                // Creative redemption charges zero emeralds.
                Villager creativeVillager = requireProxy(h, creativeActor);
                creativePlayer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome creativeOutcome = CharacterRedemption.redeem(
                        creativePlayer, creativeActor, InteractionHand.MAIN_HAND);
                h.assertTrue(creativeOutcome.done(), "Creative redemption failed");
                h.assertTrue(creativePlayer.getMainHandItem().getCount() == 1, "Creative redemption must be free");
                h.assertFalse(GuardProxy.isProxy(creativeVillager), "Creative redeemed person remained proxy");

                // Reload villager from NBT and confirm it stays an ordinary resident.
                CompoundTag savedPerson = new CompoundTag();
                h.assertTrue(person.save(savedPerson), "Could not save redeemed villager");
                person.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                Entity reloaded = EntityType.loadEntityRecursive(savedPerson, level, e -> e);
                h.assertTrue(reloaded instanceof Villager && canonicalUuid.equals(reloaded.getUUID()),
                        "Reloaded villager changed identity");
                Villager loadedV = (Villager) reloaded;
                level.addWorldGenChunkEntities(Stream.of(loadedV));
                h.assertFalse(GuardProxy.isProxy(loadedV) || loadedV.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Reloaded villager regained proxy/hostile state");
                CharacterInfo reloadInfo = MobCompatibilityAPI.characterInfo(loadedV).orElse(null);
                h.assertTrue(reloadInfo != null && reloadInfo.standing() == CharacterInfo.Standing.RESIDENT,
                        "Reloaded villager API standing wrong: " + reloadInfo);

                loadedV.discard();
                creativeVillager.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(playerA);
                TestPlayers.leave(playerB);
                TestPlayers.leave(creativePlayer);
            }
        });
    }

    // ------------------------------------------------------------------------- 8. Crash Recovery Pre & Post Commit

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_recovery", timeoutTicks = 80)
    public static void redemptionPreAndPostCommitRecovery(GameTestHelper h) {
        walledFloor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "CrashTester", h.absoluteVec(new Vec3(5.5D, 1.0D, 5.5D)), false);
        Pillager pillager = spawnNatural(h, EntityType.PILLAGER, new BlockPos(7, 1, 5), false);

        h.runAtTickTime(3, () -> {
            try {
                h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.SURRENDERED, "Actor not surrendered");
                Villager person = requireProxy(h, pillager);
                UUID actorId = pillager.getUUID();
                UUID personId = person.getUUID();
                pillager.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 3));

                // 1) Pre-commit failure: pair and emerald left intact.
                AtomicBoolean preRan = new AtomicBoolean(false);
                CharacterRedemption.beforeCommitHook = () -> {
                    preRan.set(true);
                    throw new IllegalStateException("Injected pre-commit failure");
                };
                CharacterRedemption.Outcome preFail = CharacterRedemption.redeem(player, pillager, InteractionHand.MAIN_HAND);
                CharacterRedemption.beforeCommitHook = null;
                h.assertTrue(preRan.get(), "Pre-commit hook did not run");
                h.assertFalse(preFail.done(), "Pre-commit failure unexpectedly succeeded");
                h.assertTrue(player.getMainHandItem().getCount() == 3, "Emerald charged despite pre-commit failure");
                h.assertTrue(GuardProxy.proxyOf(pillager) == person && person.isInvisible(),
                        "Pre-commit failure broke original pair");
                GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                GuardIdentityData.Entry preEntry = data.find(actorId);
                h.assertTrue(preEntry != null && preEntry.openTransition() == null
                                && preEntry.state() == CharacterState.ACTIVE,
                        "Pre-commit failure left open/corrupt transition state");

                // 2) Simulated crash after ASSOCIATION_COMMITTED and single emerald shrink, before complete().
                CharacterRedemption.afterCommitHook = () -> {
                    throw new SimulatedCrashError();
                };
                boolean crashed = false;
                try {
                    CharacterRedemption.redeem(player, pillager, InteractionHand.MAIN_HAND);
                } catch (SimulatedCrashError expected) {
                    crashed = true;
                } finally {
                    CharacterRedemption.afterCommitHook = null;
                }
                h.assertTrue(crashed, "Simulated post-commit crash did not fire");
                h.assertTrue(player.getMainHandItem().getCount() == 2, "Expected single payment upon commit");
                GuardIdentityData.Entry midEntry = data.find(actorId);
                h.assertTrue(midEntry != null && midEntry.openTransition() != null
                                && midEntry.openTransition().stage() == TransitionStage.ASSOCIATION_COMMITTED
                                && midEntry.openTransition().kind() == TransitionKind.REDEEM,
                        "Mid-commit crash journal stage mismatch");

                // Server restart recovery rolls forward journal, then stale actor reload finishes cleanly with 0 second charge.
                RecoveryOperations.atStart(level.getServer());
                GuardIdentityData.Entry settledEntry = data.find(actorId);
                h.assertTrue(settledEntry != null && settledEntry.openTransition() == null
                                && settledEntry.state() == CharacterState.RELEASED
                                && settledEntry.proxyUuid() == null,
                        "Server start did not roll committed redemption forward to RELEASED");

                h.assertTrue(CharacterDepartures.onStaleActor(pillager),
                        "Stale actor of rolled-forward redemption was not resolved on load");
                h.assertTrue(pillager.isRemoved(), "Stale actor still alive after recovery");
                h.assertFalse(person.isInvisible() || person.isNoAi() || GuardProxy.isProxy(person),
                        "Person not revealed after post-commit recovery");
                h.assertFalse(person.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Hostile tag remained after post-commit recovery");
                h.assertTrue(personId.equals(person.getUUID()), "Identity UUID changed during recovery");
                h.assertTrue(player.getMainHandItem().getCount() == 2, "Recovery charged player a second time");

                int helmets = 0;
                for (int i = 0; i < person.getInventory().getContainerSize(); i++) {
                    ItemStack st = person.getInventory().getItem(i);
                    if (st.is(Items.GOLDEN_HELMET)) {
                        helmets += st.getCount();
                    }
                }
                h.assertTrue(helmets == 1, "Expected golden helmet transferred exactly once: " + helmets);
                person.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    // ------------------------------------------------------------------------- 9. Config Validation, Disable & Sync

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_disable_sync", timeoutTicks = 60)
    public static void configValidationFeatureDisableAndLateJoinerSync(GameTestHelper h) {
        walledFloor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderRedemptionItem, "not_a_mod:no_such_item");

        ServerLevel level = h.getLevel();
        h.assertTrue(SurrenderConfig.redemptionItem() == Items.EMERALD,
                "Invalid redemption item did not fall back safely to emerald");

        Pillager pillager = spawnNatural(h, EntityType.PILLAGER, new BlockPos(6, 1, 5), false);
        h.runAtTickTime(3, () -> {
            Villager person = requireProxy(h, pillager);
            h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.SURRENDERED, "Actor not surrendered");

            // Late-joining player sync carries current surrender state & monotonic sequence.
            ServerPlayer lateJoiner = TestPlayers.join(level, "LateJoiner", h.absoluteVec(new Vec3(5.5D, 1.0D, 5.5D)), false);
            try {
                ProxyPairs.Pair snapshot = ProxyPairs.snapshot(pillager, person);
                h.assertTrue(snapshot.surrenderState() == SurrenderStage.SURRENDERED.code(),
                        "Late-joiner pair snapshot missed calm surrender state");
                h.assertTrue(snapshot.surrenderSeq() > 0, "Surrender sequence did not advance");
            } finally {
                TestPlayers.leave(lateJoiner);
            }

            // Feature disable cleans owned surrender state & goals cleanly.
            ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, false);
            SurrenderSystem.onFeatureDisabled(level.getServer());
            h.assertFalse(SurrenderState.hasRecord(pillager), "Surrender NBT record survived feature disable");
            h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.NONE, "Surrender stage survived disable");

            pillager.discard();
            h.succeed();
        });
    }

    // ------------------------------------------------------------------------- 10. Sound Attribution & Dialogue Separation (0.4.1)

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_sound_routing", timeoutTicks = 80)
    public static void fallDamageRoutesHurtCryOnceAndPreservesImpactThuds(GameTestHelper h) {
        walledFloor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);

        ServerLevel level = h.getLevel();
        Pillager pillagerA = spawnNatural(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        Pillager pillagerB = spawnNatural(h, EntityType.PILLAGER, new BlockPos(7, 1, 5), true);
        net.minecraft.world.entity.monster.Zombie zombie =
                spawnNatural(h, EntityType.ZOMBIE, new BlockPos(9, 1, 5), true);
        setMaxHp(pillagerA, 60.0D);
        setMaxHp(pillagerB, 60.0D);

        h.runAtTickTime(3, () -> {
            Villager proxyA = requireProxy(h, pillagerA);
            Villager proxyB = requireProxy(h, pillagerB);
            h.assertFalse(proxyA.getUUID().equals(proxyB.getUUID()),
                    "Two bridged Pillagers must keep separate MCA identities");
            h.assertTrue(GuardProxy.proxyOf(zombie) == null,
                    "Unrelated Zombie must not receive an MCA proxy");

            AtomicInteger hurtA = new AtomicInteger();
            AtomicInteger hurtB = new AtomicInteger();
            AtomicInteger thudA = new AtomicInteger();
            AtomicBoolean listening = new AtomicBoolean(true);
            Consumer<net.minecraftforge.event.PlayLevelSoundEvent.AtEntity> listener = event -> {
                if (!listening.get() || event.getLevel() != level || event.getSound() == null) {
                    return;
                }
                var sound = event.getSound().value();
                if (event.getEntity() == pillagerA) {
                    if (sound == net.minecraft.sounds.SoundEvents.PILLAGER_HURT) {
                        hurtA.incrementAndGet();
                    } else if (sound == net.minecraft.sounds.SoundEvents.GENERIC_BIG_FALL
                            || sound == net.minecraft.sounds.SoundEvents.GENERIC_SMALL_FALL) {
                        thudA.incrementAndGet();
                    }
                } else if (event.getEntity() == pillagerB
                        && sound == net.minecraft.sounds.SoundEvents.PILLAGER_HURT) {
                    hurtB.incrementAndGet();
                }
            };
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(listener);
            try {
                h.assertFalse(dev.otectus.mcamobcompat.bridge.ActorSoundRouting.routeEntitySound(
                                pillagerA, net.minecraft.sounds.SoundEvents.GENERIC_BIG_FALL, 1.0F, 1.0F),
                        "Impact thud must remain unrouted rather than treated as vocal hurt");
                h.assertFalse(dev.otectus.mcamobcompat.bridge.ActorSoundRouting.routeEntitySound(
                                zombie, net.minecraft.sounds.SoundEvents.ZOMBIE_HURT, 1.0F, 1.0F),
                        "Unrelated Zombie hurt sound must remain untouched");
                h.assertTrue(dev.otectus.mcamobcompat.bridge.ActorSoundRouting.routeEntitySound(
                                pillagerA, net.minecraft.sounds.SoundEvents.PILLAGER_HURT, 1.0F, 1.0F),
                        "Vocal Pillager hurt sound on paired actor must route via exact actor identity");
                h.assertTrue(hurtA.get() == 1,
                        "Expected exactly 1 routed hurt event for pillagerA, saw " + hurtA.get());
                h.assertTrue(hurtB.get() == 0,
                        "Nearby pillagerB must never receive pillagerA hurt sounds, saw " + hurtB.get());

                // Inflict a real nonlethal fall so both Entity#playSound hurt routing and fall thuds are exercised.
                pillagerA.fallDistance = 10.0F;
                pillagerA.hurt(level.damageSources().fall(), 6.0F);
                h.assertTrue(pillagerA.isAlive(), "Nonlethal fall must leave pillagerA alive");
                h.assertTrue(hurtA.get() >= 2,
                        "Real fall must emit entity-bound hurt event attributed to pillagerA");
                h.assertTrue(hurtB.get() == 0,
                        "Real fall on pillagerA caused cross-talk on pillagerB");
            } finally {
                listening.set(false);
            }

            pillagerA.discard();
            pillagerB.discard();
            zombie.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_dialogue_sep", timeoutTicks = 80)
    public static void surrenderAndRedemptionDialogueSeparatesStrangerRedeemerSecondPlayerAndReload(GameTestHelper h) {
        walledFloor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);

        h.assertFalse(dev.otectus.mcamobcompat.integration.ModIntegrations.magicRealms().isEnabled(),
                "Magic Realms must remain dormant on Forge 1.20.1");

        ServerLevel level = h.getLevel();
        ServerPlayer redeemer = TestPlayers.join(level, "DlgRedeemer",
                h.absoluteVec(new Vec3(4.0D, 1.0D, 5.0D)), false);
        ServerPlayer bystander = TestPlayers.join(level, "DlgBystander",
                h.absoluteVec(new Vec3(8.0D, 1.0D, 5.0D)), false);
        Pillager pillager = spawnNatural(h, EntityType.PILLAGER, new BlockPos(6, 1, 5), false);
        pillager.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CROSSBOW));
        setMaxHp(pillager, 20.0D);

        h.runAtTickTime(3, () -> {
            try {
                clearSpawnInvulnerability(redeemer);
                pillager.hurt(level.damageSources().playerAttack(redeemer), 16.0F);
                h.assertTrue(SurrenderState.stage(pillager) == SurrenderStage.SURRENDERED,
                        "4/20 HP Pillager should enter calm surrender");
                Villager person = requireProxy(h, pillager);

                var preCtx = dev.otectus.mcamobcompat.character.SurrenderDialogue.classify(person, redeemer);
                h.assertTrue(preCtx == dev.otectus.mcamobcompat.character.SurrenderDialogue.SurrenderContext.SURRENDERED_STRANGER,
                        "Expected SURRENDERED_STRANGER immediately after surrender, got " + preCtx);
                h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.gatesIntimateTopics(person, redeemer),
                        "Calmed stranger must gate intimate dialogue answers");

                List<String> answers = new ArrayList<>(List.of("chat", "joke", "flirt", "kiss", "hug", "adopt"));
                boolean modified = dev.otectus.mcamobcompat.character.CharacterActions.dialogueAnswers(
                        null, redeemer, person, answers);
                h.assertTrue(modified && answers.equals(List.of("chat", "joke")),
                        "Intimate answers leaked for calmed stranger: " + answers);
                if (!net.minecraftforge.fml.ModList.get().isLoaded("mcaconversations")) {
                    h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.interceptRootIfNeeded(
                                    person, redeemer, "root"),
                            "Standalone root greeting should deterministically intercept for surrendered stranger");
                }

                // Simulate 8 pre-redemption hearts and verify redemption preserves them without inventing 15+.
                McaBinding.modHearts(person, redeemer, 8);
                h.assertTrue(McaBinding.hearts(person, redeemer.getUUID()).orElse(0) == 8,
                        "Expected 8 hearts recorded for redeemer");

                redeemer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(
                        redeemer, pillager, InteractionHand.MAIN_HAND);
                h.assertTrue(outcome.done(), "Redemption failed: " + outcome.messageKey());

                h.assertTrue(McaBinding.hearts(person, redeemer.getUUID()).orElse(0) == 8,
                        "Redemption must preserve earned hearts without penalty or manufactured affection");
                h.assertTrue(McaBinding.hearts(person, bystander.getUUID()).orElse(0) == 0,
                        "Bystander must remain a stranger with 0 hearts");

                h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.classify(person, redeemer)
                                == dev.otectus.mcamobcompat.character.SurrenderDialogue.SurrenderContext.REDEEMED_REDEEMER_STRANGER,
                        "Redeemer at 8 hearts should get REDEEMED_REDEEMER_STRANGER context");
                h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.classify(person, bystander)
                                == dev.otectus.mcamobcompat.character.SurrenderDialogue.SurrenderContext.REDEEMED_OTHER_STRANGER,
                        "Bystander at 0 hearts should get REDEEMED_OTHER_STRANGER context");

                // Save and reload NBT on the proxy to verify redemption attribution survives reload.
                CompoundTag saved = new CompoundTag();
                person.saveWithoutId(saved);
                person.load(saved);
                h.assertTrue(CharacterRedemption.redeemedStamp(person) != null,
                        "Redeemed stamp lost after NBT reload");
                h.assertTrue(redeemer.getUUID().equals(CharacterRedemption.redeemedBy(person)),
                        "Redeemer UUID lost after NBT reload");
                h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.classify(person, bystander)
                                == dev.otectus.mcamobcompat.character.SurrenderDialogue.SurrenderContext.REDEEMED_OTHER_STRANGER,
                        "Bystander classification shifted after reload");

                // Genuine friendship growth (+10 => 18 hearts >= 15) unlocks ordinary friendly dialogue for redeemer only.
                McaBinding.modHearts(person, redeemer, 10);
                h.assertTrue(McaBinding.hearts(person, redeemer.getUUID()).orElse(0) == 18,
                        "Expected 18 hearts after genuine growth");
                h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.classify(person, redeemer)
                                == dev.otectus.mcamobcompat.character.SurrenderDialogue.SurrenderContext.NONE,
                        "Redeemer with >= 15 hearts should transition out of stranger greeting context");
                h.assertTrue(dev.otectus.mcamobcompat.character.SurrenderDialogue.classify(person, bystander)
                                == dev.otectus.mcamobcompat.character.SurrenderDialogue.SurrenderContext.REDEEMED_OTHER_STRANGER,
                        "Second player must stay REDEEMED_OTHER_STRANGER when redeemer gains friendship");

                person.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(redeemer);
                TestPlayers.leave(bystander);
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "surrender_fresh", timeoutTicks = 80)
    public static void surrenderClearsPatrollingFlagAndSkipsRaidOrStructureFreshAutoYield(GameTestHelper h) {
        walledFloor(h);
        ServerLevel level = h.getLevel();
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);

        // 1) F-04: leaveRaidAndPatrol must clear patrolling=false even after setPatrolTarget(null).
        Pillager patroller = spawnNatural(h, EntityType.PILLAGER, new BlockPos(3, 1, 5), false);
        patroller.setPatrolLeader(true);
        patroller.setPatrolTarget(h.absolutePos(new BlockPos(20, 1, 20)));
        dev.otectus.mcamobcompat.surrender.SurrenderCombat.leaveRaidAndPatrol(patroller);
        h.assertFalse(patroller.isPatrolLeader(), "leaveRaidAndPatrol left patrolLeader=true");
        h.assertFalse(patroller.hasPatrolTarget(), "leaveRaidAndPatrol left patrolTarget non-null");
        h.assertFalse(dev.otectus.mcamobcompat.surrender.SurrenderCombat.isPatrollingFlag(patroller),
                "leaveRaidAndPatrol left vanilla patrolling=true via setPatrolTarget(null) ordering bug (F-04)");

        // 2) F-05: Active raid (MobSpawnType.EVENT) and Mansion structure spawns never auto-surrender on tick 0.
        Vindicator raidVind = EntityType.VINDICATOR.create(level);
        raidVind.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 1, 5))));
        ForgeEventFactory.onFinalizeSpawn(raidVind, level, level.getCurrentDifficultyAt(raidVind.blockPosition()),
                MobSpawnType.EVENT, null, null);
        raidVind.setCanJoinRaid(true);
        level.addFreshEntity(raidVind);

        Vindicator mansionVind = EntityType.VINDICATOR.create(level);
        mansionVind.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 5))));
        ForgeEventFactory.onFinalizeSpawn(mansionVind, level, level.getCurrentDifficultyAt(mansionVind.blockPosition()),
                MobSpawnType.STRUCTURE, null, null);
        mansionVind.setPersistenceRequired();
        level.addFreshEntity(mansionVind);

        // 3) F-10: Concurrent despawn checks track multiple mobs simultaneously without clobbering.
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.noteDespawnCheck(raidVind);
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.noteDespawnCheck(mansionVind);
        h.assertTrue(dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.inDespawnCheck(raidVind)
                        && dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.inDespawnCheck(mansionVind),
                "VanillaDepartures clobbered concurrent despawn check markers");
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.onTickStart(raidVind);
        h.assertFalse(dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.inDespawnCheck(raidVind),
                "onTickStart did not clear mobA despawn marker");
        h.assertTrue(dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.inDespawnCheck(mansionVind),
                "onTickStart cleared unrelated mobB despawn marker");
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.onServerTickEnd();

        // 4) Player-caused calm surrender receives bounded despawn grace inside 128 blocks; spawn_unarmed does not.
        ServerPlayer player = TestPlayers.join(level, "DespawnGraceTester",
                h.absoluteVec(new Vec3(4.0D, 1.0D, 5.0D)), false);
        Pillager playerSurrendered = spawnNatural(h, EntityType.PILLAGER, new BlockPos(4, 1, 7), false);
        Pillager autoSurrendered = spawnNatural(h, EntityType.PILLAGER, new BlockPos(7, 1, 7), false);
        SurrenderSystem.enterSurrendered(level, playerSurrendered, player, false, player, "low_health");
        SurrenderSystem.enterSurrendered(level, autoSurrendered, null, false, null, "spawn_unarmed");

        h.runAtTickTime(4, () -> {
            try {
                h.assertTrue(SurrenderState.stage(raidVind) == SurrenderStage.NONE
                                && raidVind.canJoinRaid() && !raidVind.getMainHandItem().isEmpty(),
                        "Raid EVENT vindicator auto-surrendered on tick 0 (F-05)");
                h.assertTrue(SurrenderState.stage(mansionVind) == SurrenderStage.NONE
                                && !mansionVind.getMainHandItem().isEmpty(),
                        "Persistent STRUCTURE vindicator auto-surrendered on tick 0 (F-05)");
                h.assertTrue(ForgeEventFactory.canEntityDespawn(playerSurrendered, level)
                                == net.minecraftforge.eventbus.api.Event.Result.DENY,
                        "Player-caused calm surrender was not granted redemption despawn grace");
                h.assertTrue(ForgeEventFactory.canEntityDespawn(autoSurrendered, level)
                                == net.minecraftforge.eventbus.api.Event.Result.DEFAULT,
                        "Unattended spawn_unarmed surrender must keep vanilla despawn eligibility");
                h.succeed();
            } finally {
                TestPlayers.leave(player);
                if (!patroller.isRemoved()) patroller.discard();
                if (!raidVind.isRemoved()) raidVind.discard();
                if (!mansionVind.isRemoved()) mansionVind.discard();
                if (!playerSurrendered.isRemoved()) playerSurrendered.discard();
                if (!autoSurrendered.isRemoved()) autoSurrendered.discard();
            }
        });
    }
}
