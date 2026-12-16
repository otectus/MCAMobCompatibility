package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.huntersreturn.HuntersReturnAdapter;
import dev.otectus.mcamobcompat.integration.huntersreturn.HuntersReturnBridge;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.surrender.SurrenderWeapons;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.util.List;
import java.util.UUID;

/**
 * End-to-end verification under {@code -PwithHuntersReturn} for Hunter's Return on Forge 1.20.1.
 */
@GameTestHolder(McaMobCompatTests.HUNTERS_RETURN)
@PrefixGameTestTemplate(false)
public final class HuntersReturnGameTests {

    private HuntersReturnGameTests() {
    }

    @AfterBatch(batch = "hunters_return")
    public static void afterBatch(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderRetaliationTicks);
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "hunters_return_disabled")
    public static void afterBatchDisabled(ServerLevel level) {
        afterBatch(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                if (x == 0 || z == 0 || x == 13 || z == 13) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                }
            }
        }
    }

    private static EntityType<?> requireType(GameTestHelper h, String path) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("hunters_return", path))
                .orElse(null);
        h.assertTrue(type != null, "Missing entity hunters_return:" + path);
        return type;
    }

    private static Mob spawnHunter(GameTestHelper h, BlockPos rel, boolean noAi) {
        ServerLevel level = h.getLevel();
        Mob hunter = (Mob) requireType(h, "hunter").create(level);
        h.assertTrue(hunter != null, "Could not instantiate hunters_return:hunter");
        hunter.moveTo(Vec3.atBottomCenterOf(h.absolutePos(rel)));
        hunter.setNoAi(noAi);
        ForgeEventFactory.onFinalizeSpawn(hunter, level, level.getCurrentDifficultyAt(hunter.blockPosition()),
                MobSpawnType.SPAWN_EGG, null, null);
        level.addFreshEntity(hunter);
        return hunter;
    }

    private static SimpleContainer internalInventory(GameTestHelper h, Mob hunter) {
        Class<?> cur = hunter.getClass();
        while (cur != null && Mob.class.isAssignableFrom(cur)) {
            try {
                Field f = cur.getDeclaredField("inventory");
                if (SimpleContainer.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    return (SimpleContainer) f.get(hunter);
                }
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            cur = cur.getSuperclass();
        }
        h.fail("Could not reflect Hunter internal inventory");
        return null;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "hunters_return", timeoutTicks = 100)
    public static void hunterClaimInternalInventoryRetaliationAndRedemption(GameTestHelper h) {
        floor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 1.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderRetaliationTicks, 40);

        h.assertTrue(ModIntegrations.huntersReturn().isActive(), "Hunter's Return module should be active");
        Item boomerangItem = BuiltInRegistries.ITEM.getOptional(McaMobCompat.location("hunters_return", "boomerang"))
                .orElse(null);
        h.assertTrue(boomerangItem != null, "Missing hunters_return:boomerang item");
        h.assertTrue(SurrenderWeapons.isUsableWeapon(new ItemStack(boomerangItem)),
                "hunters_return:boomerang must register as a usable weapon");

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "HunterRedeemer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 6))), false);
        Mob hunter = spawnHunter(h, new BlockPos(7, 1, 6), false);
        hunter.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        hunter.setHealth(20.0F);

        // Temporary empty hands must NOT count as unarmed when internal 5-slot inventory still holds a boomerang.
        hunter.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hunter.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        SimpleContainer inv = internalInventory(h, hunter);
        inv.clearContent();
        inv.setItem(0, new ItemStack(boomerangItem));
        inv.setItem(1, new ItemStack(Items.PORKCHOP, 3));
        SurrenderSystem.onActorJoinLevel(level, hunter, false);

        h.runAtTickTime(4, () -> {
            try {
                h.assertTrue(NativeCharacterAdapters.claimant(hunter) == HuntersReturnAdapter.INSTANCE,
                        "Hunter must claim HuntersReturnAdapter");
                Villager person = GuardProxy.proxyOf(hunter);
                if (person == null) {
                    person = GuardProxy.create(level, hunter);
                }
                h.assertTrue(person != null, "Hunter missing MCA proxy");
                UUID personId = person.getUUID();
                h.assertTrue(HuntersReturnBridge.hasSecondaryOrInFlightWeapon(hunter),
                        "Internal boomerang must be detected as secondary weapon");
                h.assertTrue(SurrenderState.stage(hunter) == SurrenderStage.NONE,
                        "Empty hands + internal boomerang must NOT yield as disarmed");

                // Equip bow and drop internal boomerang so only food + bow remain, then drop HP to 20%.
                inv.setItem(0, ItemStack.EMPTY);
                hunter.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
                hunter.hurt(level.damageSources().playerAttack(player), 16.0F);
                h.assertTrue(SurrenderState.stage(hunter) == SurrenderStage.SURRENDERED,
                        "4/20 HP Hunter should enter calm surrender");
                h.assertFalse(hunter.canPickUpLoot(),
                        "Disarmed surrendered Hunter must disable canPickUpLoot");

                // Verify Hunter.readAdditionalSaveData(load) still respects surrendered no-pickup lock.
                CompoundTag saved = hunter.saveWithoutId(new CompoundTag());
                hunter.load(saved);
                SurrenderSystem.onActorJoinLevel(level, hunter, true);
                h.assertFalse(hunter.canPickUpLoot(),
                        "Reloaded calm surrendered Hunter must stay unable to auto-pickup weapons");

                // Striking calm Hunter triggers RETALIATING, then calming again lets player redeem with food preserved.
                hunter.invulnerableTime = 0;
                hunter.hurt(level.damageSources().playerAttack(player), 1.0F);
                h.assertTrue(SurrenderState.stage(hunter) == SurrenderStage.RETALIATING,
                        "Hitting calm Hunter should enter RETALIATING");
            } finally {
                TestPlayers.leave(player);
            }
        });

        h.runAtTickTime(55, () -> {
            ServerPlayer redeemer = TestPlayers.join(level, "HunterRedeemer2",
                    Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 6))), false);
            try {
                if (SurrenderState.stage(hunter) == SurrenderStage.RETALIATING) {
                    SurrenderSystem.onEligibleActorTick(level, hunter);
                }
                h.assertTrue(SurrenderState.stage(hunter) == SurrenderStage.SURRENDERED,
                        "Hunter should calm back down after retaliation expires, got " + SurrenderState.stage(hunter));
                h.assertFalse(HuntersReturnBridge.inventoryStacks(hunter).isEmpty(),
                        "Non-weapon internal food should remain preserved for redemption");

                Villager preRedeemPerson = GuardProxy.proxyOf(hunter);
                h.assertTrue(preRedeemPerson != null, "Hunter missing MCA proxy before redemption");
                UUID preRedeemId = preRedeemPerson.getUUID();
                redeemer.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome outcome = CharacterRedemption.redeem(
                        redeemer, hunter, InteractionHand.MAIN_HAND);
                h.assertTrue(outcome.done(), "Hunter redemption failed: " + outcome.messageKey());
                h.assertTrue(preRedeemId.equals(outcome.residentUuid()), "Resident UUID changed on redemption");
                Villager person = level.getEntity(outcome.residentUuid()) instanceof Villager v ? v : null;
                h.assertTrue(GuardProxy.proxyOf(hunter) == null, "Hunter link must clear after redemption");
                h.assertTrue(person != null && CharacterRedemption.redeemedStamp(person) != null,
                        "Redeemed stamp missing");
                h.assertFalse(person.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Hostile tag not cleared after Hunter redemption");
                CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
                h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.RESIDENT,
                        "Expected RESIDENT standing after Hunter redemption, got " + info);

                person.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(redeemer);
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "hunters_return_disabled", timeoutTicks = 60)
    public static void inFlightBoomerangSuppressesUnarmedYieldAndDropsOnCalmSurrender(GameTestHelper h) {
        floor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "BoomerangTester",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 6))), false);
        Mob hunter = spawnHunter(h, new BlockPos(7, 1, 6), false);
        hunter.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
        hunter.setHealth(20.0F);
        hunter.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        hunter.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        internalInventory(h, hunter).clearContent();

        EntityType<?> boomType = requireType(h, "boomerang");
        Projectile boom = (Projectile) boomType.create(level);
        h.assertTrue(boom != null, "Could not instantiate hunters_return:boomerang projectile");
        boom.setOwner(hunter);
        boom.moveTo(hunter.getX(), hunter.getEyeY(), hunter.getZ() + 2.0D);
        level.addFreshEntity(boom);

        h.runAtTickTime(4, () -> {
            try {
                h.assertTrue(HuntersReturnBridge.hasSecondaryOrInFlightWeapon(hunter),
                        "In-flight boomerang owned by Hunter must count as active weapon");
                hunter.hurt(level.damageSources().playerAttack(player), 16.0F);
                h.assertTrue(SurrenderState.stage(hunter) == SurrenderStage.SURRENDERED,
                        "Hunter at 4/20 HP must surrender cleanly");
                h.assertFalse(boom.isAlive(),
                        "In-flight boomerang must be dropped/cleared upon calm surrender");
                hunter.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }
}
