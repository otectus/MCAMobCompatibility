package dev.otectus.mcamobcompat.probe;

import com.mojang.brigadier.CommandDispatcher;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;
import java.util.UUID;

/**
 * Server-side probe coordinator for head-rotation reproduction and verification
 * ({@code -PwithAlexCavesProbe}). Active only when {@code -Dmcamobcompat.alexCavesProbe=true}.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe")
public final class AlexCavesHeadProbe {

    private static final String PROBE_PLAYER = "ProbeAlexCaves";
    static final String MCA_PILLAGER_NAME = "ProbeMcaPillager";
    static final String NATIVE_COUNTERPART_NAME = "ProbeNativeCounterpart";
    static final String ORDINARY_VILLAGER_NAME = "ProbeOrdinaryVillager";

    private static boolean setupStarted;
    private static boolean stopRequested;
    private static int stage = 1;
    private static int stageTicks;
    private static int totalTicks;
    private static UUID playerId;

    private static Mob primaryPillager;
    private static Mob counterpartMob;
    private static Mob ordinaryVillager;
    private static IronGolem combatTarget;
    private static boolean stage3Surrendered;

    private AlexCavesHeadProbe() {
    }

    static boolean enabled() {
        return Boolean.getBoolean("mcamobcompat.alexCavesProbe");
    }

    private static void log(String message) {
        McaMobCompat.LOGGER.info("AC_HEAD_PROBE_SERVER {}", message);
    }

    private static void cleanupPins() {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.pillagersEnabled);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.pillagersAppearance);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersAppearance);
        ClassificationCache.invalidate();
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        if (!enabled()) {
            return;
        }
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("mcamobcompatacprobe")
                .requires(source -> true)
                .then(Commands.literal("stage2").executes(c -> requestStage(c.getSource().getServer(), 2)))
                .then(Commands.literal("stage3").executes(c -> requestStage(c.getSource().getServer(), 3)))
                .then(Commands.literal("stop").executes(c -> {
                    cleanupPins();
                    log("STOP_REQUESTED");
                    stopRequested = true;
                    c.getSource().getServer().halt(false);
                    return 1;
                })));
    }

    private static int requestStage(MinecraftServer server, int nextStage) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return 0;
        }
        startStage(server, player.serverLevel(), player, nextStage);
        return 1;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !enabled() || stopRequested) {
            return;
        }
        MinecraftServer server = event.getServer();
        if (!setupStarted) {
            ServerPlayer player = findProbePlayer(server);
            if (player == null || !player.isAlive() || player.tickCount < 10) {
                return;
            }
            beginArena(server, player);
            return;
        }
        totalTicks++;
        stageTicks++;
        if (totalTicks > 1800) {
            log("FAIL timeout totalTicks=" + totalTicks + " stage=" + stage);
            cleanupPins();
            stopRequested = true;
            server.halt(false);
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        switch (stage) {
            case 1, 2 -> tickTrackingStage(level, player);
            case 3 -> tickMotionAndSurrenderStage(level, player);
            default -> {
            }
        }
    }

    private static ServerPlayer findProbePlayer(MinecraftServer server) {
        for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
            if (PROBE_PLAYER.equals(candidate.getGameProfile().getName())) {
                return candidate;
            }
        }
        return null;
    }

    private static void beginArena(MinecraftServer server, ServerPlayer player) {
        setupStarted = true;
        playerId = player.getUUID();
        ServerLevel level = player.serverLevel();
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            server.setDifficulty(Difficulty.NORMAL, true);
        }
        for (int x = 4; x <= 28; x++) {
            for (int z = -8; z <= 16; z++) {
                level.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.STONE.defaultBlockState());
                for (int y = 100; y <= 105; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 16.5D, 100.0D, 8.0D, Set.of(), 180.0F, 6.0F);
        startStage(server, level, player, 1);
    }

    private static void clearArenaEntities(ServerLevel level) {
        AABB box = new AABB(16.5D, 100.0D, 4.0D, 16.5D, 102.0D, 4.0D).inflate(24.0D);
        for (Entity entity : level.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof ServerPlayer))) {
            entity.discard();
        }
        primaryPillager = null;
        counterpartMob = null;
        ordinaryVillager = null;
        combatTarget = null;
        stage3Surrendered = false;
    }

    private static void startStage(MinecraftServer server, ServerLevel level, ServerPlayer player, int newStage) {
        clearArenaEntities(level);
        cleanupPins();
        stage = newStage;
        stageTicks = 0;

        if (newStage == 1) {
            ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersEnabled, true);
            ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersAppearance, AppearanceMode.MCA);
            ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.NATIVE);
            ClassificationCache.invalidate();
            ProxyPairs.broadcastPolicy(server);
            player.teleportTo(level, 16.5D, 100.0D, 8.0D, Set.of(), 180.0F, 6.0F);
            primaryPillager = spawnNamed(level, EntityType.PILLAGER, MCA_PILLAGER_NAME, 13.5D, 100.0D, 4.0D);
            counterpartMob = spawnNamed(level, EntityType.VINDICATOR, NATIVE_COUNTERPART_NAME, 16.5D, 100.0D, 4.0D);
            ordinaryVillager = spawnOrdinaryVillager(level, 19.5D, 100.0D, 4.0D);
            log("STAGE_1_STARTED");
        } else if (newStage == 2) {
            ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersEnabled, true);
            ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersAppearance, AppearanceMode.NATIVE);
            ClassificationCache.invalidate();
            ProxyPairs.broadcastPolicy(server);
            player.teleportTo(level, 16.5D, 100.0D, 8.0D, Set.of(), 180.0F, 6.0F);
            counterpartMob = spawnNamed(level, EntityType.PILLAGER, NATIVE_COUNTERPART_NAME, 13.5D, 100.0D, 4.0D);
            ordinaryVillager = spawnOrdinaryVillager(level, 19.5D, 100.0D, 4.0D);
            log("STAGE_2_STARTED");
        } else if (newStage == 3) {
            ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersEnabled, true);
            ConfigAccess.pin(McaMobCompatConfig.SERVER.pillagersAppearance, AppearanceMode.MCA);
            ClassificationCache.invalidate();
            ProxyPairs.broadcastPolicy(server);
            player.teleportTo(level, 16.5D, 100.0D, 8.5D, Set.of(), 180.0F, 6.0F);
            primaryPillager = spawnNamed(level, EntityType.PILLAGER, MCA_PILLAGER_NAME, 13.5D, 100.0D, 4.0D);
            ordinaryVillager = spawnOrdinaryVillager(level, 19.5D, 100.0D, 4.0D);
            combatTarget = EntityType.IRON_GOLEM.create(level);
            combatTarget.moveTo(16.5D, 100.0D, 4.0D, 90.0F, 0.0F);
            combatTarget.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500.0D);
            combatTarget.setHealth(500.0F);
            combatTarget.setNoAi(true);
            combatTarget.setPersistenceRequired();
            level.addFreshEntity(combatTarget);
            primaryPillager.setTarget(combatTarget);
            log("STAGE_3_STARTED");
        }
    }

    private static void tickTrackingStage(ServerLevel level, ServerPlayer player) {
        int cycle = stageTicks % 80;
        double px = cycle < 40 ? 10.5D + (cycle / 40.0D) * 12.0D : 22.5D - ((cycle - 40) / 40.0D) * 12.0D;
        double pz = cycle < 40 ? 8.0D : 0.5D;
        float yaw = cycle < 40 ? 180.0F : 0.0F;
        player.teleportTo(level, px, 100.0D, pz, Set.of(), yaw, 6.0F);
        anchorAndLook(primaryPillager, 13.5D, 4.0D, player);
        anchorAndLook(counterpartMob, 16.5D, 4.0D, player);
        anchorAndLook(ordinaryVillager, 19.5D, 4.0D, player);
    }

    private static void tickMotionAndSurrenderStage(ServerLevel level, ServerPlayer player) {
        if (!stage3Surrendered) {
            if (primaryPillager != null && primaryPillager.isAlive() && combatTarget != null) {
                if (primaryPillager.getTarget() != combatTarget) {
                    primaryPillager.setTarget(combatTarget);
                }
            }
            if (stageTicks >= 35 && primaryPillager != null && primaryPillager.isAlive()
                    && GuardProxy.proxyOf(primaryPillager) != null) {
                stage3Surrendered = true;
                combatTarget.discard();
                combatTarget = null;
                SurrenderSystem.enterSurrendered(level, primaryPillager, player, false, player, "low_health");
                player.teleportTo(level, 15.0D, 100.0D, 5.8D, Set.of(), 155.0F, 6.0F);
                log("STAGE_3_SURRENDERED");
            }
        } else {
            double px = 13.0D + ((stageTicks % 30) / 30.0D) * 5.0D;
            player.teleportTo(level, px, 100.0D, 5.8D, Set.of(), 170.0F, 6.0F);
            anchorAndLook(primaryPillager, 15.5D, 4.0D, player);
            anchorAndLook(ordinaryVillager, 19.5D, 4.0D, player);
        }
    }

    private static void anchorAndLook(Mob mob, double x, double z, Entity target) {
        if (mob == null || !mob.isAlive()) {
            return;
        }
        if (mob.distanceToSqr(x, 100.0D, z) > 0.25D) {
            mob.setPos(x, 100.0D, z);
        }
        mob.setDeltaMovement(0.0D, mob.getDeltaMovement().y, 0.0D);
        mob.getNavigation().stop();
        mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
    }

    private static Mob spawnNamed(ServerLevel level, EntityType<? extends Mob> type, String name,
                                  double x, double y, double z) {
        Mob mob = type.create(level);
        mob.moveTo(x, y, z, 0.0F, 0.0F);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null, null);
        mob.setCustomName(Component.literal(name));
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    private static Mob spawnOrdinaryVillager(ServerLevel level, double x, double y, double z) {
        EntityType<?> type = EntityType.byString("mca:male_villager").orElse(EntityType.VILLAGER);
        Entity created = type.create(level);
        if (!(created instanceof Mob mob)) {
            Villager fallback = EntityType.VILLAGER.create(level);
            fallback.moveTo(x, y, z, 0.0F, 0.0F);
            fallback.setCustomName(Component.literal(ORDINARY_VILLAGER_NAME));
            fallback.setPersistenceRequired();
            level.addFreshEntity(fallback);
            return fallback;
        }
        mob.moveTo(x, y, z, 0.0F, 0.0F);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null, null);
        mob.setCustomName(Component.literal(ORDINARY_VILLAGER_NAME));
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }
}
