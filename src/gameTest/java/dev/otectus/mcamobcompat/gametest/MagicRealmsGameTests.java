package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterRedemption;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.magicrealms.MagicRealmsAdapter;
import dev.otectus.mcamobcompat.integration.magicrealms.MagicRealmsHostileAdapter;
import dev.otectus.mcamobcompat.integration.magicrealms.MagicRealmsReflection;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * End-to-end verification under {@code -PwithMagicRealms} for Magic Realms on NeoForge 1.21.1.
 */
@GameTestHolder(McaMobCompatTests.MAGIC_REALMS)
@PrefixGameTestTemplate(false)
public final class MagicRealmsGameTests {

    private MagicRealmsGameTests() {
    }

    @AfterBatch(batch = "magic_realms")
    public static void afterBatch(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderDisarmChance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction);
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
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
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("magic_realms", path))
                .orElse(null);
        h.assertTrue(type != null, "Missing entity magic_realms:" + path);
        return type;
    }

    private static Mob spawnMagic(GameTestHelper h, String path, BlockPos rel, boolean noAi) {
        ServerLevel level = h.getLevel();
        Mob mob = (Mob) requireType(h, path).create(level);
        h.assertTrue(mob != null, "Could not instantiate magic_realms:" + path);
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(rel)));
        mob.setNoAi(noAi);
        EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.SPAWN_EGG, null);
        level.addFreshEntity(mob);
        return mob;
    }

    @SuppressWarnings("unchecked")
    private static void grantContract(Mob mercenary, ServerPlayer player, ServerLevel level) throws Exception {
        Class<?> attReg = Class.forName("net.alshanex.magic_realms.registry.MRDataAttachments");
        Field contractField = attReg.getField("CONTRACT_DATA");
        AttachmentType<Object> type = ((Supplier<AttachmentType<Object>>) contractField.get(null)).get();
        Object data = mercenary.getData(type);
        Method setContract = data.getClass().getMethod("setContract", UUID.class, Level.class);
        setContract.invoke(data, player.getUUID(), level);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "magic_realms", timeoutTicks = 100)
    public static void tavernkeepMercenariesBanditsAndExclusions(GameTestHelper h) throws Exception {
        floor(h);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderEnabled, true);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderUnarmedSpawnChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderDisarmChance, 0.0D);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.surrenderLowHealthFraction, 0.25D);

        h.assertTrue(ModIntegrations.magicRealms().isActive(), "Magic Realms module must be active on NeoForge");
        h.assertTrue(MagicRealmsReflection.bindingProblem().isEmpty(),
                "Magic Realms reflection binding error: " + MagicRealmsReflection.bindingProblem());

        ServerLevel level = h.getLevel();
        ServerPlayer owner = TestPlayers.join(level, "MagicOwner",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 6))), false);
        ServerPlayer stranger = TestPlayers.join(level, "MagicStranger",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 1, 6))), false);

        Mob tavernkeep = spawnMagic(h, "tavernkeep", new BlockPos(5, 1, 5), true);
        Mob mercenary = spawnMagic(h, "mercenary", new BlockPos(6, 1, 5), true);
        Mob exclusiveMerc = spawnMagic(h, "alshanex_mercenary", new BlockPos(7, 1, 5), true);
        Mob bandit = spawnMagic(h, "bandit", new BlockPos(8, 1, 5), false);
        Mob tim = spawnMagic(h, "tim", new BlockPos(5, 1, 8), true);
        Mob chuchu = spawnMagic(h, "chuchu", new BlockPos(6, 1, 8), true);
        Mob fizzle = spawnMagic(h, "fizzle", new BlockPos(7, 1, 8), true);

        h.runAtTickTime(5, () -> {
            try {
                // Classification & strict exclusions.
                h.assertTrue(NativeCharacterAdapters.claimant(tavernkeep) == MagicRealmsAdapter.INSTANCE,
                        "Tavernkeep must claim MagicRealmsAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(mercenary) == MagicRealmsAdapter.INSTANCE,
                        "Mercenary must claim MagicRealmsAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(exclusiveMerc) == MagicRealmsAdapter.INSTANCE,
                        "Exclusive mercenary must claim MagicRealmsAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(bandit) == MagicRealmsHostileAdapter.INSTANCE,
                        "Bandit must claim MagicRealmsHostileAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(tim) == null, "Tim (undead mage) must be excluded");
                h.assertTrue(NativeCharacterAdapters.claimant(chuchu) == null, "Chuchu must be excluded");
                h.assertTrue(NativeCharacterAdapters.claimant(fizzle) == null, "Fizzle must be excluded");

                Villager tkProxy = GuardProxy.create(level, tavernkeep);
                Villager mercProxy = GuardProxy.create(level, mercenary);
                Villager banditProxy = GuardProxy.create(level, bandit);
                h.assertTrue(tkProxy != null && mercProxy != null && banditProxy != null,
                        "Eligible Magic Realms entities must receive MCA proxies");
                h.assertTrue(GuardProxy.proxyOf(tim) == null, "Excluded Tim must never receive MCA proxy");
                UUID mercPersonId = mercProxy.getUUID();

                // Tavernkeep: SERVICE trader, refuses combat FOLLOW/MOVE.
                CharacterInfo tkInfo = MobCompatibilityAPI.characterInfo(tkProxy).orElse(null);
                h.assertTrue(tkInfo != null && tkInfo.standing() == CharacterInfo.Standing.SERVICE,
                        "Tavernkeep standing mismatch: " + tkInfo);
                h.assertTrue(MagicRealmsAdapter.INSTANCE.tradesNatively(tavernkeep),
                        "Tavernkeep must preserve native trading");
                var tkFollow = MagicRealmsAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, owner.getUUID(), 1L),
                        tavernkeep, CharacterCommand.FOLLOW);
                h.assertFalse(tkFollow.applied(), "Tavernkeep must refuse combat FOLLOW orders");

                // Mercenary contract, contractor ownership, follow/patrol orders & reload persistence.
                var unhiredOrder = MagicRealmsAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, stranger.getUUID(), 2L),
                        mercenary, CharacterCommand.FOLLOW);
                h.assertFalse(unhiredOrder.applied(), "Non-contractor stranger must be refused orders");

                try {
                    grantContract(mercenary, owner, level);
                } catch (Exception e) {
                    h.fail("Failed to bind Magic Realms contract: " + e.getMessage());
                    return;
                }
                h.assertTrue(MagicRealmsReflection.isContractor(mercenary, owner.getUUID()),
                        "Owner should now be mercenary's active contractor");
                h.assertFalse(MagicRealmsReflection.isContractor(mercenary, stranger.getUUID()),
                        "Stranger must NOT be reported as contractor");

                var strangerOrder = MagicRealmsAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, stranger.getUUID(), 3L),
                        mercenary, CharacterCommand.MOVE);
                h.assertFalse(strangerOrder.applied(), "Stranger must not steal contractor's MOVE/patrol order");

                var followApplied = MagicRealmsAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, owner.getUUID(), 4L),
                        mercenary, CharacterCommand.FOLLOW);
                h.assertTrue(followApplied.applied(), "Contractor FOLLOW failed: " + followApplied.reasonKey());
                h.assertFalse(MagicRealmsReflection.isPatrolMode(mercenary),
                        "FOLLOW order must disable mercenary patrol mode");

                var patrolApplied = MagicRealmsAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, owner.getUUID(), 5L),
                        mercenary, CharacterCommand.MOVE);
                h.assertTrue(patrolApplied.applied(), "Contractor MOVE/patrol failed: " + patrolApplied.reasonKey());
                h.assertTrue(MagicRealmsReflection.isPatrolMode(mercenary),
                        "MOVE order must enable mercenary patrol mode");

                CompoundTag mercSaved = mercenary.saveWithoutId(new CompoundTag());
                mercenary.load(mercSaved);
                Villager afterMerc = GuardProxy.proxyOf(mercenary);
                h.assertTrue(afterMerc != null && mercPersonId.equals(afterMerc.getUUID()),
                        "Mercenary must retain identical MCA person UUID after hiring + reload");

                // Hostile Bandit surrenders at <=25% HP melee & redeems cleanly.
                bandit.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0D);
                bandit.setHealth(20.0F);
                bandit.hurt(level.damageSources().playerAttack(owner), 16.0F);
                h.assertTrue(SurrenderState.stage(bandit) == SurrenderStage.SURRENDERED,
                        "4/20 HP Bandit should surrender calmly");
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.EMERALD, 1));
                CharacterRedemption.Outcome redeem = CharacterRedemption.redeem(owner, bandit, InteractionHand.MAIN_HAND);
                h.assertTrue(redeem.done(), "Bandit redemption failed: " + redeem.messageKey());
                h.assertTrue(CharacterRedemption.redeemedStamp(banditProxy) != null, "Bandit must be marked redeemed");
                h.assertFalse(banditProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Bandit proxy hostile tag must clear on redemption");

                for (Entity e : List.of(tavernkeep, mercenary, exclusiveMerc, bandit, tim, chuchu, fizzle)) {
                    if (e.isAlive()) {
                        e.discard();
                    }
                }
                h.succeed();
            } finally {
                TestPlayers.leave(owner);
                TestPlayers.leave(stranger);
            }
        });
    }
}
