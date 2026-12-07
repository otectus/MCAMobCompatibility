package dev.otectus.mcamobcompat.probe;

import com.mojang.brigadier.CommandDispatcher;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated-server runtime probe for {@code -PwithGoetyProbe} (Forge 1.20.1).
 *
 * <p>Stages live encounters for baseline Crusher, MCA-styled Crusher, NATIVE-appearance Crusher,
 * lightning-empowered Storm Crusher, Storm Caster, Piker, and player-owned Crusher Servant
 * while recording server damage/ownership parity next to the connected client probe.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe")
public final class GoetyRuntimeProbe {

    private static final String PROBE_PLAYER = "ProbeGoety";
    private static final List<String> RESULTS = new ArrayList<>();

    private static boolean setupStarted;
    private static boolean stopRequested;
    private static int stage;
    private static int stageTicks;
    private static int totalTicks;
    private static UUID playerId;

    private static Mob crusher;
    private static Mob allyPiker;
    private static IronGolem primary;
    private static IronGolem secondary;
    private static Villager crusherProxy;
    private static Villager allyProxy;
    private static boolean crusherReleased;
    private static boolean strikeQueued;
    private static boolean stormVerified;
    private static float baselinePrimaryLoss = -1.0F;
    private static float baselineSecondaryLoss = -1.0F;

    private static Mob stormCaster;
    private static IronGolem casterTarget;
    private static Mob combatPiker;
    private static IronGolem pikerTarget;
    private static Mob crusherServant;
    private static Zombie servantTarget;

    private static boolean s1ServerOk;
    private static boolean s2ServerOk;
    private static boolean s3ServerOk;
    private static boolean s4ServerOk;
    private static boolean s5ServerOk;

    private GoetyRuntimeProbe() {
    }

    private static boolean enabled() {
        return Boolean.getBoolean("mcamobcompat.goetyProbe");
    }

    private static void log(String message) {
        McaMobCompat.LOGGER.info("GOETY_PROBE_SERVER {}", message);
    }

    private static void record(String line) {
        RESULTS.add(line);
        log(line);
    }

    private static void writeResults() {
        Path out = FMLPaths.GAMEDIR.get().resolve("goety-probe-results.txt");
        try {
            Files.writeString(out, String.join("\n", RESULTS) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            log("WARN failed writing " + out + ": " + e.getMessage());
        }
    }

    private static void cleanupPins() {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersGoety);
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.illagersAppearance);
        ClassificationCache.invalidate();
    }

    private static void fail(MinecraftServer server, String reason) {
        record("FAIL stage=" + stage + " " + reason);
        writeResults();
        cleanupPins();
        stopRequested = true;
        server.halt(false);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        if (!enabled()) {
            return;
        }
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("mcamobcompatgoetyprobe")
                .requires(source -> true)
                .then(Commands.literal("stage2").executes(c -> requestStage(c.getSource().getServer(), 2)))
                .then(Commands.literal("stage3").executes(c -> requestStage(c.getSource().getServer(), 3)))
                .then(Commands.literal("stage4").executes(c -> requestStage(c.getSource().getServer(), 4)))
                .then(Commands.literal("stage5").executes(c -> requestStage(c.getSource().getServer(), 5)))
                .then(Commands.literal("stop").executes(c -> {
                    writeResults();
                    cleanupPins();
                    log("STOP_REQUESTED by " + c.getSource().getTextName());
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
            fail(server, "timeout waiting for Goety probe completion");
            return;
        }
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        keepPlayerStationary(level, player);

        switch (stage) {
            case 1 -> tickCrusherStage(server, level, false, false);
            case 2 -> tickCrusherStage(server, level, true, true);
            case 3 -> tickNativeAppearanceStage(server, level);
            case 4 -> tickStormCrusherStage(server, level);
            case 5 -> tickAbilityAndServantStage(server, level, player);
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

    private static void keepPlayerStationary(ServerLevel level, ServerPlayer player) {
        if (player.distanceToSqr(16.5D, 100.0D, 8.0D) > 0.5D) {
            player.teleportTo(level, 16.5D, 100.0D, 8.0D, Set.of(), 180.0F, 6.0F);
        }
    }

    private static void beginArena(MinecraftServer server, ServerPlayer player) {
        setupStarted = true;
        playerId = player.getUUID();
        RESULTS.clear();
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
        AABB box = new AABB(16.5D, 100.0D, 3.0D, 16.5D, 102.0D, 3.0D).inflate(24.0D);
        for (Entity entity : level.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof ServerPlayer))) {
            entity.discard();
        }
        crusher = null;
        allyPiker = null;
        primary = null;
        secondary = null;
        crusherProxy = null;
        allyProxy = null;
        crusherReleased = false;
        strikeQueued = false;
        stormVerified = false;
        stormCaster = null;
        casterTarget = null;
        combatPiker = null;
        pikerTarget = null;
        crusherServant = null;
        servantTarget = null;
    }

    private static void startStage(MinecraftServer server, ServerLevel level, ServerPlayer player, int newStage) {
        clearArenaEntities(level);
        cleanupPins();
        stage = newStage;
        stageTicks = 0;

        switch (newStage) {
            case 1 -> {
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, false);
                ClassificationCache.invalidate();
                ProxyPairs.broadcastPolicy(server);
                spawnCrusherArena(server, level, true);
            }
            case 2 -> {
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
                ClassificationCache.invalidate();
                ProxyPairs.broadcastPolicy(server);
                spawnCrusherArena(server, level, true);
            }
            case 3 -> {
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.NATIVE);
                ClassificationCache.invalidate();
                ProxyPairs.broadcastPolicy(server);
                spawnCrusherArena(server, level, false);
            }
            case 4 -> {
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
                ClassificationCache.invalidate();
                ProxyPairs.broadcastPolicy(server);
                crusher = spawnGoety(server, level, "crusher", 16.5D, 100.0D, 1.0D, 0.0F, true);
            }
            case 5 -> {
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersGoety, true);
                ConfigAccess.pin(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
                ClassificationCache.invalidate();
                ProxyPairs.broadcastPolicy(server);
                stormCaster = spawnGoety(server, level, "storm_caster", 13.5D, 100.0D, 2.0D, 0.0F, false);
                casterTarget = spawnDummyGolem(level, 13.5D, 100.0D, 4.5D, 200.0D);
                combatPiker = spawnGoety(server, level, "piker", 19.5D, 100.0D, 2.0D, 0.0F, false);
                pikerTarget = spawnDummyGolem(level, 19.5D, 100.0D, 4.0D, 200.0D);
                crusherServant = spawnGoety(server, level, "crusher_servant", 16.5D, 100.0D, 5.0D, 180.0F, false);
                invoke(crusherServant, "setTrueOwner", new Class<?>[]{LivingEntity.class}, player);
                invoke(crusherServant, "setHostile", new Class<?>[]{boolean.class}, false);
                servantTarget = EntityType.ZOMBIE.create(level);
                servantTarget.moveTo(16.5D, 100.0D, 3.0D, 0.0F, 0.0F);
                servantTarget.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500.0D);
                servantTarget.setHealth(500.0F);
                servantTarget.setNoAi(true);
                servantTarget.setPersistenceRequired();
                level.addFreshEntity(servantTarget);
                stormCaster.setTarget(casterTarget);
                combatPiker.setTarget(pikerTarget);
                crusherServant.setTarget(servantTarget);
            }
            default -> fail(server, "Unknown stage " + newStage);
        }
    }

    private static void spawnCrusherArena(MinecraftServer server, ServerLevel level, boolean withSecondary) {
        crusher = spawnGoety(server, level, "crusher", 16.5D, 100.0D, 1.0D, 0.0F, true);
        if (withSecondary) {
            allyPiker = spawnGoety(server, level, "piker", 15.5D, 100.0D, 3.0D, 0.0F, true);
            secondary = spawnDummyGolem(level, 17.5D, 100.0D, 3.0D, 200.0D);
        }
        primary = spawnDummyGolem(level, 16.5D, 100.0D, 3.0D, 200.0D);
    }

    private static void tickCrusherStage(MinecraftServer server, ServerLevel level,
                                         boolean expectBridged, boolean expectSecondary) {
        if (!crusherReleased && stageTicks == 22) {
            if (expectBridged) {
                crusherProxy = GuardProxy.proxyOf(crusher);
                if (crusherProxy == null || !crusherProxy.isAlive()) {
                    fail(server, "stage " + stage + " Crusher missing live MCA proxy");
                    return;
                }
                if (NativeCharacterAdapters.claimant(crusher) != IllagerAdapter.GOETY) {
                    fail(server, "stage " + stage + " Crusher claimant mismatch");
                    return;
                }
                if (allyPiker != null) {
                    allyProxy = GuardProxy.proxyOf(allyPiker);
                    if (allyProxy == null || !allyProxy.isAlive()) {
                        fail(server, "stage " + stage + " ally Piker missing live MCA proxy");
                        return;
                    }
                }
            } else if (GuardProxy.proxyOf(crusher) != null) {
                fail(server, "stage 1 baseline Crusher unexpectedly got a proxy");
                return;
            }
            crusher.setNoAi(false);
            crusher.setTarget(primary);
            crusherReleased = true;
            return;
        }
        if (!crusherReleased) {
            return;
        }
        if (!crusher.getMainHandItem().isEmpty()) {
            fail(server, "stage " + stage + " Crusher server mainhand must stay empty");
            return;
        }
        if (allyPiker != null && (!allyPiker.isAlive() || allyPiker.getHealth() < allyPiker.getMaxHealth())) {
            fail(server, "stage " + stage + " ally Piker took damage from Crusher smash");
            return;
        }
        if (crusherProxy != null && (!crusherProxy.isAlive() || crusherProxy.getHealth() < crusherProxy.getMaxHealth())) {
            fail(server, "stage " + stage + " Crusher proxy suffered damage");
            return;
        }
        if (crusher.getTarget() != primary && primary.isAlive()) {
            crusher.setTarget(primary);
        }
        if (GoetyActorState.isMeleeAttacking(crusher) && GoetyActorState.attackTick(crusher) >= 13) {
            primary.setDeltaMovement(0.0D, 0.0D, 0.0D);
            primary.setPos(16.5D, 100.0D, 3.0D);
            if (secondary != null) {
                secondary.setDeltaMovement(0.0D, 0.0D, 0.0D);
                secondary.setPos(17.5D, 100.0D, 3.0D);
            }
        }
        float pLoss = primary.getMaxHealth() - primary.getHealth();
        float sLoss = secondary == null ? 0.0F : secondary.getMaxHealth() - secondary.getHealth();
        if (!expectBridged && !s1ServerOk && pLoss > 10.0F && sLoss > 10.0F) {
            baselinePrimaryLoss = pLoss;
            baselineSecondaryLoss = sLoss;
            s1ServerOk = true;
            record("PASS stage1_baseline primaryLoss=" + pLoss + " secondaryLoss=" + sLoss);
        } else if (expectBridged && !s2ServerOk && expectSecondary && pLoss > 10.0F && sLoss > 10.0F) {
            if (Math.abs(pLoss - baselinePrimaryLoss) < 0.01F
                    || Math.abs(pLoss - baselinePrimaryLoss * 2.0F) < 0.02F) {
                // Single smash or two full smashes must match baseline multiples cleanly.
                if (Math.abs(pLoss - baselinePrimaryLoss) < 0.01F
                        && Math.abs(sLoss - baselineSecondaryLoss) < 0.01F) {
                    s2ServerOk = true;
                    record("PASS stage2_mca_appearance primaryLoss=" + pLoss + " secondaryLoss=" + sLoss);
                }
            }
        }
    }

    private static void tickNativeAppearanceStage(MinecraftServer server, ServerLevel level) {
        if (!crusherReleased && stageTicks == 22) {
            crusherProxy = GuardProxy.proxyOf(crusher);
            if (crusherProxy == null || !crusherProxy.isAlive()) {
                fail(server, "stage 3 Crusher missing live MCA proxy");
                return;
            }
            if (IllagerAdapter.GOETY.capabilities(crusher).contains(Capability.MCA_APPEARANCE)) {
                fail(server, "stage 3 AppearanceMode.NATIVE did not clear MCA_APPEARANCE");
                return;
            }
            crusher.setNoAi(false);
            crusher.setTarget(primary);
            crusherReleased = true;
            return;
        }
        if (!crusherReleased) {
            return;
        }
        if (crusher.getTarget() != primary && primary.isAlive()) {
            crusher.setTarget(primary);
        }
        float pLoss = primary.getMaxHealth() - primary.getHealth();
        if (!s3ServerOk && pLoss > 10.0F) {
            if (Math.abs(pLoss - baselinePrimaryLoss) >= 0.01F
                    && Math.abs(pLoss - baselinePrimaryLoss * 2.0F) >= 0.02F) {
                fail(server, "stage 3 native damage diverged from baseline: pLoss=" + pLoss
                        + " baseline=" + baselinePrimaryLoss);
                return;
            }
            s3ServerOk = true;
            record("PASS stage3_native_appearance primaryLoss=" + pLoss);
        }
    }

    private static void tickStormCrusherStage(MinecraftServer server, ServerLevel level) {
        if (!strikeQueued && stageTicks == 22) {
            crusherProxy = GuardProxy.proxyOf(crusher);
            if (crusherProxy == null || !crusherProxy.isAlive()) {
                fail(server, "stage 4 Crusher missing proxy before lightning");
                return;
            }
            LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
            bolt.moveTo(crusher.getX(), crusher.getY(), crusher.getZ());
            bolt.setVisualOnly(false);
            level.addFreshEntity(bolt);
            strikeQueued = true;
            return;
        }
        if (strikeQueued && !stormVerified && GoetyActorState.isStormCrusher(crusher) && stageTicks >= 20) {
            stormVerified = true;
            if (!crusherProxy.isAlive() || GuardProxy.proxyOf(crusher) != crusherProxy) {
                fail(server, "stage 4 Storm Crusher lost proxy on lightning strike");
                return;
            }
            if (!level.getEntitiesOfClass(Witch.class, crusher.getBoundingBox().inflate(12.0D)).isEmpty()) {
                fail(server, "stage 4 lightning converted proxy into Witch");
                return;
            }
            crusher.setHealth(crusher.getMaxHealth());
            primary = spawnDummyGolem(level, 16.5D, 100.0D, 3.0D, 200.0D);
            secondary = spawnDummyGolem(level, 16.5D, 100.0D, 7.0D, 200.0D);
            crusher.setNoAi(false);
            crusher.setTarget(primary);
            crusherReleased = true;
            return;
        }
        if (!crusherReleased) {
            return;
        }
        if (crusher.getTarget() != primary && primary.isAlive()) {
            crusher.setTarget(primary);
        }
        if (!s4ServerOk && primary.getHealth() < primary.getMaxHealth()
                && secondary.getHealth() < secondary.getMaxHealth()) {
            if (!crusherProxy.isAlive() || crusherProxy.getHealth() < crusherProxy.getMaxHealth()) {
                fail(server, "stage 4 Storm Crusher proxy damaged during chain-lightning smash");
                return;
            }
            s4ServerOk = true;
            record("PASS stage4_storm_crusher primaryLoss=" + (primary.getMaxHealth() - primary.getHealth())
                    + " chainLoss=" + (secondary.getMaxHealth() - secondary.getHealth()));
        }
    }

    private static void tickAbilityAndServantStage(MinecraftServer server, ServerLevel level, ServerPlayer player) {
        if (stormCaster.getTarget() != casterTarget && casterTarget.isAlive()) {
            stormCaster.setTarget(casterTarget);
        }
        if (combatPiker.getTarget() != pikerTarget && pikerTarget.isAlive()) {
            combatPiker.setTarget(pikerTarget);
        }
        if (crusherServant.getTarget() != servantTarget && servantTarget.isAlive()) {
            crusherServant.setTarget(servantTarget);
        }
        if (stageTicks >= 10) {
            if (GuardProxy.proxyOf(stormCaster) == null || GuardProxy.proxyOf(combatPiker) == null) {
                fail(server, "stage 5 Storm Caster or Piker missing proxy");
                return;
            }
            if (GuardProxy.proxyOf(crusherServant) != null) {
                fail(server, "stage 5 CrusherServant unexpectedly got a proxy");
                return;
            }
            if (invokeNoArg(crusherServant, "getTrueOwner") != player) {
                fail(server, "stage 5 CrusherServant lost owner");
                return;
            }
        }
        if (!s5ServerOk && casterTarget.getHealth() < casterTarget.getMaxHealth()
                && pikerTarget.getHealth() < pikerTarget.getMaxHealth()
                && servantTarget.getHealth() < servantTarget.getMaxHealth()) {
            s5ServerOk = true;
            record("PASS stage5_caster_piker_servant casterLoss=" + (casterTarget.getMaxHealth() - casterTarget.getHealth())
                    + " pikerLoss=" + (pikerTarget.getMaxHealth() - pikerTarget.getHealth())
                    + " servantLoss=" + (servantTarget.getMaxHealth() - servantTarget.getHealth()));
            writeResults();
        }
    }

    private static Mob spawnGoety(MinecraftServer server, ServerLevel level, String path,
                                  double x, double y, double z, float yaw, boolean noAi) {
        ResourceLocation id = McaMobCompat.location("goety", path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        if (type == null || !(type.create(level) instanceof Mob mob)) {
            fail(server, "Missing entity type " + id);
            return null;
        }
        mob.moveTo(x, y, z, yaw, 0.0F);
        mob.setYBodyRot(yaw);
        mob.setYHeadRot(yaw);
        mob.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(x, y, z)),
                MobSpawnType.MOB_SUMMONED, null, null);
        mob.setNoAi(noAi);
        mob.setPersistenceRequired();
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(mob);
        return mob;
    }

    private static IronGolem spawnDummyGolem(ServerLevel level, double x, double y, double z, double hp) {
        IronGolem golem = EntityType.IRON_GOLEM.create(level);
        golem.moveTo(x, y, z, 180.0F, 0.0F);
        golem.getAttribute(Attributes.MAX_HEALTH).setBaseValue(hp);
        golem.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.0D);
        golem.setHealth((float) hp);
        golem.setNoAi(true);
        golem.setPersistenceRequired();
        level.addFreshEntity(golem);
        return golem;
    }

    private static Object invoke(Object target, String name, Class<?>[] paramTypes, Object... args) {
        try {
            Method m = target.getClass().getMethod(name, paramTypes);
            m.setAccessible(true);
            return m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed invoking " + name, e);
        }
    }

    private static Object invokeNoArg(Object target, String name) {
        return invoke(target, name, new Class<?>[0]);
    }
}
