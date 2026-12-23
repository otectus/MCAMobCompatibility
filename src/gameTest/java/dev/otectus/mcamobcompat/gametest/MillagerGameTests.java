package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.millager.MillagerAdapter;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * M1 real-mod integration GameTests ({@code -PwithMillager}) against Millager: Village Defenders
 * ({@code millager}).
 */
@GameTestHolder(McaMobCompatTests.MILLAGER)
@PrefixGameTestTemplate(false)
public final class MillagerGameTests {

    private MillagerGameTests() {
    }

    private static void layFloor(GameTestHelper helper) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 14; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
    }

    private static Entity spawnType(GameTestHelper helper, String path, int x, int y, int z) {
        ServerLevel level = helper.getLevel();
        ResourceLocation id = McaMobCompat.location(ModIds.MILLAGER, path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || !id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type))) {
            helper.fail("Missing entity type " + id);
            return null;
        }
        Entity entity = type.create(level);
        if (entity == null) {
            helper.fail("Could not instantiate " + id);
            return null;
        }
        BlockPos abs = helper.absolutePos(new BlockPos(x, y, z));
        entity.moveTo(abs.getX() + 0.5D, abs.getY(), abs.getZ() + 0.5D, 0.0F, 0.0F);
        level.addFreshEntity(entity);
        return entity;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 40)
    public static void millagerSoldiersBridgeWhileBeeGolemConstructStaysExcluded(GameTestHelper helper) {
        layFloor(helper);
        Entity archerEnt = spawnType(helper, "archer", 4, 2, 7);
        Entity lancerEnt = spawnType(helper, "lancer", 7, 2, 7);
        Entity doctorEnt = spawnType(helper, "doctor", 10, 2, 7);
        Entity beeGolemEnt = spawnType(helper, "bee_golem", 12, 2, 7);
        if (!(archerEnt instanceof Mob archer) || !(lancerEnt instanceof Mob lancer)
                || !(doctorEnt instanceof Mob doctor) || beeGolemEnt == null) {
            return;
        }

        for (Mob soldier : new Mob[]{archer, lancer, doctor}) {
            NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(soldier);
            if (adapter != MillagerAdapter.INSTANCE) {
                helper.fail("Expected MillagerAdapter for " + EntityType.getKey(soldier.getType()) + ", got " + adapter);
                return;
            }
            soldier.tickCount = GuardProxy.CREATE_GRACE_TICKS + 1;
            Villager id = GuardProxy.create(helper.getLevel(), soldier);
            if (id == null) {
                helper.fail("Expected MCA identity for Millager soldier " + EntityType.getKey(soldier.getType()));
                return;
            }
            if (adapter.hostileRole() || SurrenderSystem.isEligible(soldier)) {
                helper.fail("Millager village defenders must never be classified as hostile/surrender-eligible");
                return;
            }
        }

        if (NativeCharacterAdapters.claimant(beeGolemEnt) != null) {
            helper.fail("millager:bee_golem construct must never be claimed as an MCA character");
            return;
        }
        helper.succeed();
    }
}
