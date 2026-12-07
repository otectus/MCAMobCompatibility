package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * Multi-JVM save/restart and legacy migration persistence test for Goety outlaws on Forge 1.20.1,
 * activated via {@code -PgoetyRestartPhase=stageLegacy|verifyLegacy|save|verify}.
 */
@GameTestHolder(McaMobCompatTests.GOETY_RESTART)
@PrefixGameTestTemplate(false)
public final class GoetyRestartGameTests {

    private static final String MARKER_FILE = "goety_restart_state.nbt";
    private static final BlockPos SAVE_ANCHOR = new BlockPos(3184, -55, 3184);

    private GoetyRestartGameTests() {
    }

    private static EntityType<?> requireType(GameTestHelper h, String namespace, String path) {
        ResourceLocation id = McaMobCompat.location(namespace, path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing type " + id);
        return type;
    }

    private static void layPad(ServerLevel level, BlockPos center) {
        for (int dx = -6; dx <= 10; dx++) {
            for (int dz = -6; dz <= 6; dz++) {
                level.setBlockAndUpdate(center.below().offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy <= 4; dy++) {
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

    private static void unforceHalo(ServerLevel level, ChunkPos chunk) {
        level.setChunkForced(chunk.x, chunk.z, false);
    }

    private static Path markerPath(ServerLevel level) {
        return level.getServer().getWorldPath(LevelResource.ROOT).resolve(MARKER_FILE);
    }

    private static void writeMarker(ServerLevel level, CompoundTag tag) {
        try {
            NbtIo.writeCompressed(tag, markerPath(level).toFile());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write Goety restart marker", e);
        }
    }

    private static CompoundTag readMarker(ServerLevel level) {
        try {
            return NbtIo.readCompressed(markerPath(level).toFile());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read Goety restart marker", e);
        }
    }

    private static Mob spawnGoety(GameTestHelper h, ServerLevel level, String path, BlockPos pos) {
        Mob mob = (Mob) requireType(h, "goety", path).create(level);
        h.assertTrue(mob != null, "Could not create goety:" + path);
        Vec3 center = Vec3.atBottomCenterOf(pos);
        mob.moveTo(center.x, center.y, center.z, 0.0F, 0.0F);
        mob.setYBodyRot(0.0F);
        mob.setYHeadRot(0.0F);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.MOB_SUMMONED, null, null);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(mob);
        return mob;
    }

    private static IronGolem spawnDummyGolem(GameTestHelper h, ServerLevel level, BlockPos pos) {
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        h.assertTrue(golem != null, "Could not create IronGolem target");
        Vec3 center = Vec3.atBottomCenterOf(pos);
        golem.moveTo(center.x, center.y, center.z, 180.0F, 0.0F);
        golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0D);
        golem.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0D);
        golem.setHealth(200.0F);
        golem.setNoAi(true);
        golem.setPersistenceRequired();
        level.addFreshEntity(golem);
        return golem;
    }

    private static void discardAround(ServerLevel level, BlockPos center) {
        for (Entity e : level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(16))) {
            e.discard();
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goety_restart", timeoutTicks = 260)
    public static void goetyRestartPhase(GameTestHelper h) {
        if (!ModList.get().isLoaded("goety")) {
            h.succeed();
            return;
        }
        h.assertTrue(h.getLevel().getDifficulty() != Difficulty.PEACEFUL,
                "Goety restart test requires non-peaceful difficulty");
        String phase = System.getProperty("goety.restart.phase",
                System.getProperty("mcamobcompat.goetyRestartPhase", ""));
        ServerLevel level = h.getLevel();
        switch (phase) {
            case "stageLegacy" -> runStageLegacy(h, level);
            case "verifyLegacy" -> runVerifyLegacy(h, level);
            case "1", "save" -> runSave(h, level);
            case "2", "verify" -> runVerify(h, level);
            default -> h.fail("Unsupported goety.restart.phase: '" + phase + "'");
        }
    }

    private static void runStageLegacy(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceHalo(level, SAVE_ANCHOR);
        discardAround(level, SAVE_ANCHOR);
        layPad(level, SAVE_ANCHOR);

        Mob crusher = spawnGoety(h, level, "crusher", SAVE_ANCHOR);
        final boolean[] staged = {false};
        h.onEachTick(() -> {
            if (staged[0] || h.getTick() < 25) {
                return;
            }
            Villager proxy = GuardProxy.proxyOf(crusher);
            if (proxy == null) {
                return;
            }
            staged[0] = true;
            h.assertTrue(proxy.isAlive(), "stageLegacy: Crusher proxy not alive");
            GuardIdentityStore.synchronize(crusher);
            GuardIdentityData data = GuardIdentityStore.get(level.getServer());
            GuardIdentityData.Entry entry = data.find(crusher.getUUID());
            h.assertTrue(entry != null, "stageLegacy: Missing identity store entry");
            h.assertFalse(entry.name().isBlank(), "stageLegacy: Entry name remained blank before stage");

            // Downgrade store record and coat to simulate a pre-0.3.6 build saving this Crusher.
            String legacyCoat = IllagerOutfit.RAIDER.outfit(proxy.getUUID());
            data.assignActor(entry, "mcamobcompat:other_illagers", "goety:crusher");
            McaBinding.setClothes(proxy, legacyCoat);

            CompoundTag marker = new CompoundTag();
            marker.putUUID("crusherId", crusher.getUUID());
            marker.putUUID("proxyId", proxy.getUUID());
            marker.putUUID("characterUuid", entry.characterUuid());
            marker.putString("name", entry.name());
            writeMarker(level, marker);

            unforceHalo(level, chunk);
            level.getServer().saveEverything(true, true, true);
            h.succeed();
        });
    }

    private static void runVerifyLegacy(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceHalo(level, SAVE_ANCHOR);
        CompoundTag marker = readMarker(level);
        UUID crusherId = marker.getUUID("crusherId");
        UUID proxyId = marker.getUUID("proxyId");
        UUID characterUuid = marker.getUUID("characterUuid");
        String expectedName = marker.getString("name");

        final Mob[] crusherRef = {null};
        final IronGolem[] targetRef = {null};
        final boolean[] checked = {false};

        h.onEachTick(() -> {
            if (!checked[0] && level.getEntity(crusherId) instanceof Mob crusher && h.getTick() >= 42) {
                checked[0] = true;
                crusherRef[0] = crusher;
                Villager proxy = GuardProxy.proxyOf(crusher);
                h.assertTrue(proxy != null && proxy.isAlive(), "verifyLegacy: Saved Crusher lost proxy");
                h.assertTrue(proxyId.equals(proxy.getUUID()), "verifyLegacy: Proxy UUID changed");
                GuardIdentityData.Entry entry = GuardIdentityStore.get(level.getServer()).find(crusherId);
                h.assertTrue(entry != null, "verifyLegacy: Missing identity entry after reload");
                h.assertTrue(characterUuid.equals(entry.characterUuid()), "verifyLegacy: Character UUID changed");
                h.assertTrue(expectedName.equals(entry.name()), "verifyLegacy: Character name changed");
                h.assertTrue(IllagerAdapter.GOETY.id().toString().equals(entry.adapter()),
                        "verifyLegacy: Legacy adapter was not upgraded to mcamobcompat:goety (" + entry.adapter() + ")");
                String clothes = McaBinding.clothes(proxy).orElse("");
                h.assertTrue(IllagerOutfit.BRUTE.wears(clothes),
                        "verifyLegacy: Legacy pillager coat was not upgraded to Brute outfit (" + clothes + ")");

                crusher.setNoAi(false);
                IronGolem target = spawnDummyGolem(h, level, SAVE_ANCHOR.south(2));
                targetRef[0] = target;
                crusher.setTarget(target);
                return;
            }
            if (crusherRef[0] != null && targetRef[0] != null) {
                if (crusherRef[0].getTarget() != targetRef[0] && targetRef[0].isAlive()) {
                    crusherRef[0].setTarget(targetRef[0]);
                }
                if (targetRef[0].getHealth() < targetRef[0].getMaxHealth()) {
                    h.assertTrue(crusherRef[0].getMainHandItem().isEmpty(),
                            "verifyLegacy: Crusher gained server mainhand item");
                    discardAround(level, SAVE_ANCHOR);
                    unforceHalo(level, chunk);
                    level.getServer().saveEverything(true, true, true);
                    h.succeed();
                }
            }
        });
    }

    private static void runSave(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceHalo(level, SAVE_ANCHOR);
        discardAround(level, SAVE_ANCHOR);
        layPad(level, SAVE_ANCHOR);

        Mob crusher = spawnGoety(h, level, "crusher", SAVE_ANCHOR);
        Mob stormCaster = spawnGoety(h, level, "storm_caster", SAVE_ANCHOR.east(6));
        final boolean[] struck = {false};
        final boolean[] saved = {false};

        h.onEachTick(() -> {
            if (!struck[0] && h.getTick() >= 15) {
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
                h.assertTrue(bolt != null, "save: Could not create lightning bolt");
                bolt.moveTo(crusher.getX(), crusher.getY(), crusher.getZ());
                bolt.setVisualOnly(false);
                level.addFreshEntity(bolt);
                struck[0] = true;
                return;
            }
            if (struck[0] && !saved[0] && GoetyActorState.isStormCrusher(crusher) && h.getTick() >= 35) {
                Villager crusherProxy = GuardProxy.proxyOf(crusher);
                Villager casterProxy = GuardProxy.proxyOf(stormCaster);
                if (crusherProxy == null || casterProxy == null) {
                    return;
                }
                saved[0] = true;
                h.assertTrue(crusherProxy.isAlive(), "save: Storm Crusher proxy not alive");
                h.assertTrue(casterProxy.isAlive(), "save: Storm Caster proxy not alive");
                List<Witch> witches = level.getEntitiesOfClass(Witch.class, new AABB(SAVE_ANCHOR).inflate(16));
                h.assertTrue(witches.isEmpty(), "save: Lightning converted proxy into Witch");
                crusher.setHealth(crusher.getMaxHealth());

                GuardIdentityStore.synchronize(crusher);
                GuardIdentityStore.synchronize(stormCaster);
                GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                GuardIdentityData.Entry crusherEntry = data.find(crusher.getUUID());
                GuardIdentityData.Entry casterEntry = data.find(stormCaster.getUUID());
                h.assertTrue(crusherEntry != null && casterEntry != null, "save: Missing identity entries");
                h.assertFalse(crusherEntry.name().isBlank() || casterEntry.name().isBlank(),
                        "save: Blank character name before save");

                CompoundTag marker = new CompoundTag();
                marker.putUUID("crusherId", crusher.getUUID());
                marker.putUUID("crusherProxyId", crusherProxy.getUUID());
                marker.putUUID("crusherCharId", crusherEntry.characterUuid());
                marker.putString("crusherName", crusherEntry.name());
                marker.putString("crusherClothes", McaBinding.clothes(crusherProxy).orElse(""));
                marker.putUUID("casterId", stormCaster.getUUID());
                marker.putUUID("casterProxyId", casterProxy.getUUID());
                marker.putUUID("casterCharId", casterEntry.characterUuid());
                marker.putString("casterName", casterEntry.name());
                marker.putString("casterClothes", McaBinding.clothes(casterProxy).orElse(""));
                writeMarker(level, marker);

                unforceHalo(level, chunk);
                level.getServer().saveEverything(true, true, true);
                h.succeed();
            }
        });
    }

    private static void runVerify(GameTestHelper h, ServerLevel level) {
        ChunkPos chunk = forceHalo(level, SAVE_ANCHOR);
        CompoundTag marker = readMarker(level);
        UUID crusherId = marker.getUUID("crusherId");
        UUID crusherProxyId = marker.getUUID("crusherProxyId");
        UUID crusherCharId = marker.getUUID("crusherCharId");
        UUID casterId = marker.getUUID("casterId");
        UUID casterProxyId = marker.getUUID("casterProxyId");
        UUID casterCharId = marker.getUUID("casterCharId");

        final Mob[] actors = {null, null};
        final IronGolem[] targets = {null, null};
        final boolean[] checked = {false};

        h.onEachTick(() -> {
            if (!checked[0] && h.getTick() >= 25) {
                Entity crusherEnt = level.getEntity(crusherId);
                Entity casterEnt = level.getEntity(casterId);
                if (!(crusherEnt instanceof Mob crusher) || !(casterEnt instanceof Mob stormCaster)) {
                    return;
                }
                checked[0] = true;
                actors[0] = crusher;
                actors[1] = stormCaster;

                Villager crusherProxy = GuardProxy.proxyOf(crusher);
                Villager casterProxy = GuardProxy.proxyOf(stormCaster);
                h.assertTrue(crusherProxy != null && crusherProxy.isAlive(),
                        "verify: Storm Crusher missing proxy after restart");
                h.assertTrue(casterProxy != null && casterProxy.isAlive(),
                        "verify: Storm Caster missing proxy after restart");
                h.assertTrue(crusherProxyId.equals(crusherProxy.getUUID()),
                        "verify: Storm Crusher proxy UUID changed");
                h.assertTrue(casterProxyId.equals(casterProxy.getUUID()),
                        "verify: Storm Caster proxy UUID changed");
                h.assertTrue(GoetyActorState.isStormCrusher(crusher),
                        "verify: Storm Crusher lost storm empowerment across restart");

                GuardIdentityData data = GuardIdentityStore.get(level.getServer());
                GuardIdentityData.Entry crusherEntry = data.find(crusherId);
                GuardIdentityData.Entry casterEntry = data.find(casterId);
                h.assertTrue(crusherEntry != null && crusherCharId.equals(crusherEntry.characterUuid())
                                && marker.getString("crusherName").equals(crusherEntry.name()),
                        "verify: Storm Crusher identity mismatched after restart");
                h.assertTrue(casterEntry != null && casterCharId.equals(casterEntry.characterUuid())
                                && marker.getString("casterName").equals(casterEntry.name()),
                        "verify: Storm Caster identity mismatched after restart");
                h.assertTrue(marker.getString("crusherClothes").equals(McaBinding.clothes(crusherProxy).orElse("")),
                        "verify: Storm Crusher clothes changed across restart");
                h.assertTrue(marker.getString("casterClothes").equals(McaBinding.clothes(casterProxy).orElse("")),
                        "verify: Storm Caster clothes changed across restart");

                crusher.setNoAi(false);
                stormCaster.setNoAi(false);
                targets[0] = spawnDummyGolem(h, level, SAVE_ANCHOR.south(2));
                targets[1] = spawnDummyGolem(h, level, SAVE_ANCHOR.east(6).south(2));
                crusher.setTarget(targets[0]);
                stormCaster.setTarget(targets[1]);
                return;
            }

            if (checked[0] && targets[0] != null && targets[1] != null) {
                if (actors[0].getTarget() != targets[0] && targets[0].isAlive()) {
                    actors[0].setTarget(targets[0]);
                }
                if (actors[1].getTarget() != targets[1] && targets[1].isAlive()) {
                    actors[1].setTarget(targets[1]);
                }
                if (targets[0].getHealth() < targets[0].getMaxHealth()
                        && targets[1].getHealth() < targets[1].getMaxHealth()) {
                    discardAround(level, SAVE_ANCHOR);
                    unforceHalo(level, chunk);
                    h.succeed();
                }
            }
        });
    }
}
