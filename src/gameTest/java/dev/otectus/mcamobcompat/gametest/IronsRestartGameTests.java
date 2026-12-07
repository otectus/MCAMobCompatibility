package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Multi-JVM save/restart persistence test for Iron's Integrations and In Control!-replaced Illificer
 * on NeoForge 1.21.1, activated via {@code -PironsRestartPhase=1|2} (or {@code save|verify}).
 */
@GameTestHolder(McaMobCompatTests.IRONS_RESTART)
@PrefixGameTestTemplate(false)
public final class IronsRestartGameTests {

    private static final String MARKER_FILE = "irons_restart_state.nbt";
    private static final BlockPos SAVE_ANCHOR = new BlockPos(3056, -55, 3056);

    private IronsRestartGameTests() {
    }

    private static EntityType<?> requireType(GameTestHelper h, String namespace, String path) {
        ResourceLocation id = McaMobCompat.location(namespace, path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing type " + id);
        return type;
    }

    private static void layPad(ServerLevel level, BlockPos center) {
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                level.setBlockAndUpdate(center.below().offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy <= 3; dy++) {
                    level.setBlockAndUpdate(center.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static ChunkPos forceHalo(ServerLevel level, BlockPos anchor) {
        ChunkPos chunk = new ChunkPos(anchor);
        level.setChunkForced(chunk.x, chunk.z, true);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.getChunk(chunk.x + dx, chunk.z + dz);
            }
        }
        return chunk;
    }

    private static Path markerPath(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(MARKER_FILE);
    }

    private static void writeMarker(ServerLevel level, CompoundTag tag) {
        try {
            NbtIo.writeCompressed(tag, markerPath(level));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write irons restart marker", e);
        }
    }

    private static CompoundTag readMarker(ServerLevel level) {
        try {
            return NbtIo.readCompressed(markerPath(level), NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read irons restart marker", e);
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "irons_restart", timeoutTicks = 200)
    public static void ironsRestartPhase(GameTestHelper h) {
        String phase = System.getProperty("irons.restart.phase", "");
        ServerLevel level = h.getLevel();
        if ("1".equals(phase) || "save".equals(phase)) {
            runSave(h, level);
        } else if ("2".equals(phase) || "verify".equals(phase)) {
            runVerify(h, level);
        } else {
            h.fail("Unsupported irons.restart.phase: '" + phase + "'");
        }
    }

    private static void runSave(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceHalo(level, SAVE_ANCHOR);
        for (Entity e : level.getEntitiesOfClass(Mob.class, new AABB(SAVE_ANCHOR).inflate(12))) {
            e.discard();
        }
        layPad(level, SAVE_ANCHOR);

        String spawnJson = """
                [
                  {"mob":"illagerinvasion:invoker","when":"onjoin","result":"deny_with_actions","customevent":"mcamobcompat_replace_invoker"},
                  {"mob":"irons_artifice:illificer","when":"onjoin","customname":"RestartIllificer","result":"default"}
                ]
                """;
        String eventsJson = """
                [
                  {"on":"custom","parameters":{"name":"mcamobcompat_replace_invoker"},"spawn":{"mob":"irons_artifice:illificer","mindistance":0,"maxdistance":1,"mincount":1,"maxcount":1,"norestrictions":true}}
                ]
                """;
        IronsGameTests.applyInControlRules(spawnJson, eventsJson);

        Mob sourceInvoker = (Mob) requireType(h, "illagerinvasion", "invoker").create(level);
        sourceInvoker.moveTo(Vec3.atBottomCenterOf(SAVE_ANCHOR));
        sourceInvoker.setNoAi(true);
        level.addFreshEntity(sourceInvoker);

        Mob archevoker = (Mob) requireType(h, "irons_spellbooks", "archevoker").create(level);
        archevoker.moveTo(Vec3.atBottomCenterOf(SAVE_ANCHOR.east(2)));
        archevoker.setNoAi(true);
        archevoker.setPersistenceRequired();
        archevoker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(archevoker);

        Mob priest = (Mob) requireType(h, "irons_spellbooks", "priest").create(level);
        priest.moveTo(Vec3.atBottomCenterOf(SAVE_ANCHOR.west(2)));
        priest.setNoAi(true);
        priest.setPersistenceRequired();
        priest.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(priest);

        h.runAtTickTime(25, () -> {
            try {
                List<Mob> illificers = level.getEntitiesOfClass(Mob.class, new AABB(SAVE_ANCHOR).inflate(8),
                        m -> BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).toString()
                                .equals("irons_artifice:illificer") && m.isAlive());
                h.assertTrue(illificers.size() == 1, "Save: expected 1 replaced Illificer, got " + illificers.size());
                Mob rep = illificers.get(0);
                rep.setNoAi(true);
                rep.setPersistenceRequired();
                Villager repProxy = GuardProxy.proxyOf(rep);
                Villager archProxy = GuardProxy.proxyOf(archevoker);
                Villager priestProxy = GuardProxy.proxyOf(priest);
                h.assertTrue(repProxy != null && archProxy != null && priestProxy != null,
                        "Save: missing proxies in save phase");

                GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                CompoundTag marker = new CompoundTag();
                marker.putUUID("deniedInvokerId", sourceInvoker.getUUID());
                marker.putUUID("illificerId", rep.getUUID());
                marker.putUUID("illificerProxyId", repProxy.getUUID());
                marker.putString("illificerName", data.find(rep.getUUID()).name());
                marker.putString("illificerClothes", McaBinding.clothes(repProxy).orElse(""));
                marker.putUUID("archId", archevoker.getUUID());
                marker.putUUID("archProxyId", archProxy.getUUID());
                marker.putString("archName", data.find(archevoker.getUUID()).name());
                marker.putUUID("priestId", priest.getUUID());
                marker.putUUID("priestProxyId", priestProxy.getUUID());
                marker.putString("priestName", data.find(priest.getUUID()).name());
                marker.putInt("priestOffers", ((Merchant) priest).getOffers().size());
                writeMarker(level, marker);
                level.setChunkForced(chunk.x, chunk.z, false);
                level.getServer().saveEverything(true, true, true);
                h.succeed();
            } finally {
                IronsGameTests.clearInControlRules();
            }
        });
    }

    private static void runVerify(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceHalo(level, SAVE_ANCHOR);
        CompoundTag marker = readMarker(level);
        UUID deniedInvokerId = marker.getUUID("deniedInvokerId");
        UUID illificerId = marker.getUUID("illificerId");
        UUID illificerProxyId = marker.getUUID("illificerProxyId");
        UUID archId = marker.getUUID("archId");
        UUID archProxyId = marker.getUUID("archProxyId");
        UUID priestId = marker.getUUID("priestId");
        UUID priestProxyId = marker.getUUID("priestProxyId");

        h.runAtTickTime(20, () -> {
            GuardIdentityData data = GuardIdentityStore.get(level.getServer());
            h.assertTrue(data.find(deniedInvokerId) == null && level.getEntity(deniedInvokerId) == null,
                    "Verify: denied Invoker leaked across restart");

            Mob illificer = (Mob) level.getEntity(illificerId);
            Mob archevoker = (Mob) level.getEntity(archId);
            Mob priest = (Mob) level.getEntity(priestId);
            Villager repProxy = (Villager) level.getEntity(illificerProxyId);
            Villager archProxy = (Villager) level.getEntity(archProxyId);
            Villager priestProxy = (Villager) level.getEntity(priestProxyId);
            h.assertTrue(illificer != null && archevoker != null && priest != null
                            && repProxy != null && archProxy != null && priestProxy != null,
                    "Verify: missing actor or proxy after server restart");
            h.assertTrue(GuardProxy.proxyOf(illificer) == repProxy && GuardProxy.guardOf(repProxy) == illificer,
                    "Verify: replaced Illificer link diverged after restart");
            h.assertTrue(GuardProxy.proxyOf(archevoker) == archProxy && GuardProxy.guardOf(archProxy) == archevoker,
                    "Verify: Archevoker link diverged after restart");
            h.assertTrue(GuardProxy.proxyOf(priest) == priestProxy && GuardProxy.guardOf(priestProxy) == priest,
                    "Verify: Priest link diverged after restart");
            h.assertTrue(marker.getString("illificerName").equals(data.find(illificer.getUUID()).name())
                            && marker.getString("illificerName").equals(repProxy.getName().getString()),
                    "Verify: Illificer MCA name changed across restart");
            h.assertTrue(marker.getString("illificerClothes").equals(McaBinding.clothes(repProxy).orElse("")),
                    "Verify: Illificer clothes changed across restart");
            h.assertTrue(marker.getString("archName").equals(data.find(archevoker.getUUID()).name()),
                    "Verify: Archevoker MCA name changed across restart");
            h.assertTrue(marker.getString("priestName").equals(data.find(priest.getUUID()).name()),
                    "Verify: Priest MCA name changed across restart");
            h.assertTrue(((Merchant) priest).getOffers().size() == marker.getInt("priestOffers"),
                    "Verify: Priest merchant offers changed across restart");

            List<Villager> areaVillagers = level.getEntitiesOfClass(Villager.class,
                    new AABB(SAVE_ANCHOR).inflate(8), Villager::isAlive);
            h.assertTrue(areaVillagers.size() == 3,
                    "Verify: expected exactly 3 proxies in restart arena, got " + areaVillagers.size());

            illificer.discard();
            archevoker.discard();
            priest.discard();
            level.setChunkForced(chunk.x, chunk.z, false);
            h.succeed();
        });
    }
}
