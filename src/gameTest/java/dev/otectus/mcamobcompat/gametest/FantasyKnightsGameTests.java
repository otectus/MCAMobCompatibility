package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsAdapter;
import dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsHostileAdapter;
import dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsReflection;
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
 * F1 real-mod integration GameTests ({@code -PwithFantasyKnights}) against Fantasy Knights &amp; Factions
 * ({@code villagerpatrols}).
 */
@GameTestHolder(McaMobCompatTests.FANTASY_KNIGHTS)
@PrefixGameTestTemplate(false)
public final class FantasyKnightsGameTests {

    private FantasyKnightsGameTests() {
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
        ResourceLocation id = McaMobCompat.location(ModIds.FANTASY_KNIGHTS, path);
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
    public static void friendlyKnightAndEventVisitorAndHostileAndExcludedHelper(GameTestHelper helper) {
        layFloor(helper);
        Entity knightEnt = spawnType(helper, "knight", 4, 2, 7);
        Entity evilEnt = spawnType(helper, "evil_knight", 7, 2, 7);
        Entity villagerEnt = spawnType(helper, "male_villager", 10, 2, 7);
        Entity seatEnt = spawnType(helper, "camping_seat", 12, 2, 7);
        if (!(knightEnt instanceof Mob knight) || !(evilEnt instanceof Mob evil) || !(villagerEnt instanceof Mob traveler) || seatEnt == null) {
            return;
        }

        // Friendly knight claimed by FantasyKnightsAdapter with persistent MCA identity
        NativeCharacterAdapter knightAdapter = NativeCharacterAdapters.bridging(knight);
        if (knightAdapter != FantasyKnightsAdapter.INSTANCE) {
            helper.fail("Expected FantasyKnightsAdapter for knight, got " + knightAdapter);
            return;
        }
        knight.tickCount = GuardProxy.CREATE_GRACE_TICKS + 1;
        Villager knightId = GuardProxy.create(helper.getLevel(), knight);
        if (knightId == null) {
            helper.fail("Expected MCA identity for knight");
            return;
        }
        if (knightAdapter.residency(knight) != Residency.RESIDENT) {
            helper.fail("Expected RESIDENT residency for non-event knight");
            return;
        }

        // World-event tagged traveler uses VISITOR residency
        traveler.getPersistentData().putBoolean(FantasyKnightsReflection.KEY_EVENT_ENTITY, true);
        if (FantasyKnightsAdapter.INSTANCE.residency(traveler) != Residency.VISITOR) {
            helper.fail("Expected VISITOR residency for world-event traveler");
            return;
        }

        // Evil knight claimed by FantasyKnightsHostileAdapter with surrender OFF by default
        NativeCharacterAdapter evilAdapter = NativeCharacterAdapters.bridging(evil);
        if (evilAdapter != FantasyKnightsHostileAdapter.INSTANCE) {
            helper.fail("Expected FantasyKnightsHostileAdapter for evil_knight, got " + evilAdapter);
            return;
        }
        if (SurrenderSystem.isEligible(evil)) {
            helper.fail("Expected hostile evil_knight surrender to stay OFF by default");
            return;
        }

        // Non-NPC helper camping_seat must NEVER be claimed or bridged
        if (NativeCharacterAdapters.claimant(seatEnt) != null) {
            helper.fail("camping_seat must never be claimed by any adapter");
            return;
        }
        helper.succeed();
    }
}
