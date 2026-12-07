package dev.otectus.mcamobcompat.probe;

import com.mojang.brigadier.CommandDispatcher;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Dedicated-server runtime probe for {@code -PwithIronsProbe} (Forge 1.20.1).
 *
 * <p>Exercises the live Illager Invasion -> In Control! Invoker-to-Illificer replacement rule,
 * Iron's Spells Archevoker (hostile) and Priest (calm merchant wizard), and verifies strict
 * server-side ownership with zero orphan helpers before the headless client interacts with them.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe")
public final class IronsRuntimeProbe {

    private static final String REPLACE_SPAWN_JSON = """
            [
              {
                "mob": "illagerinvasion:invoker",
                "when": "onjoin",
                "result": "deny_with_actions",
                "customevent": "mcamobcompat_replace_invoker"
              },
              {
                "mob": "irons_artifice:illificer",
                "when": "onjoin",
                "customname": "InvokerReplacement",
                "helditem": "irons_artifice:musket",
                "nbt": {"PersistenceRequired": 1},
                "result": "default"
              }
            ]
            """;

    private static final String REPLACE_EVENTS_JSON = """
            [
              {
                "on": "custom",
                "parameters": {"name": "mcamobcompat_replace_invoker"},
                "spawn": {
                  "mob": "irons_artifice:illificer",
                  "mindistance": 0,
                  "maxdistance": 1,
                  "mincount": 1,
                  "maxcount": 1,
                  "norestrictions": true
                }
              }
            ]
            """;

    private static boolean setupStarted;
    private static int ticksAfterSetup;
    private static boolean serverVerified;
    private static boolean stopRequested;
    private static UUID playerId;
    private static UUID deniedInvokerUuid;
    private static Mob deniedInvokerRef;
    private static Mob archevokerRef;
    private static Mob priestRef;
    private static Mob illificerRef;

    private IronsRuntimeProbe() {
    }

    private static boolean enabled() {
        return Boolean.getBoolean("mcamobcompat.ironsProbe");
    }

    private static void log(String message) {
        McaMobCompat.LOGGER.info("IRONS_PROBE_SERVER {}", message);
    }

    private static void fail(MinecraftServer server, String reason) {
        clearInControlRules();
        log("FAIL " + reason);
        stopRequested = true;
        server.halt(false);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        if (!enabled()) {
            return;
        }
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(Commands.literal("mcamobcompatironsprobe")
                .then(Commands.literal("stop").executes(c -> {
                    clearInControlRules();
                    log("STOP_REQUESTED by " + c.getSource().getTextName());
                    stopRequested = true;
                    c.getSource().getServer().halt(false);
                    return 1;
                })));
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
            beginSetup(server, player);
            return;
        }
        ticksAfterSetup++;
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        if (player == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (illificerRef == null) {
            List<Mob> found = level.getEntitiesOfClass(Mob.class, new AABB(16, 100, 2, 17, 101, 3).inflate(12),
                    m -> m.isAlive() && "irons_artifice:illificer".equals(
                            String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()))));
            if (!found.isEmpty()) {
                illificerRef = found.get(0);
                illificerRef.setNoAi(true);
                illificerRef.setAggressive(true);
                illificerRef.moveTo(16.5D, 100.0D, 2.0D, 0.0F, 0.0F);
                illificerRef.setYHeadRot(0.0F);
            }
        } else if (illificerRef.isAlive() && ticksAfterSetup <= 35) {
            illificerRef.setNoAi(true);
            illificerRef.setAggressive(true);
            illificerRef.moveTo(16.5D, 100.0D, 2.0D, 0.0F, 0.0F);
            illificerRef.setYHeadRot(0.0F);
        }

        if (!serverVerified && ticksAfterSetup == 35) {
            verifyServerState(server, level);
        }
        if (ticksAfterSetup > 1200) {
            fail(server, "timeout waiting for client probe completion");
        }
    }

    private static ServerPlayer findProbePlayer(MinecraftServer server) {
        for (ServerPlayer candidate : server.getPlayerList().getPlayers()) {
            if ("ProbeIrons".equals(candidate.getGameProfile().getName())) {
                return candidate;
            }
        }
        return null;
    }

    private static void beginSetup(MinecraftServer server, ServerPlayer player) {
        setupStarted = true;
        playerId = player.getUUID();
        ServerLevel level = player.serverLevel();
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            server.setDifficulty(Difficulty.EASY, true);
        }

        for (int x = 4; x <= 28; x++) {
            for (int z = -10; z <= 14; z++) {
                level.setBlockAndUpdate(new BlockPos(x, 99, z), Blocks.STONE.defaultBlockState());
                for (int y = 100; y <= 104; y++) {
                    level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState());
                }
            }
        }
        for (Entity entity : level.getEntities(player, new AABB(16, 100, 2, 17, 101, 3).inflate(24))) {
            if (!(entity instanceof ServerPlayer)) {
                entity.discard();
            }
        }

        player.setGameMode(GameType.SURVIVAL);
        player.setYRot(180.0F);
        player.setXRot(0.0F);
        player.teleportTo(level, 16.5D, 100.0D, 4.5D, Set.of(), 180.0F, 0.0F);

        applyInControlRules(REPLACE_SPAWN_JSON, REPLACE_EVENTS_JSON);

        Mob deniedInvoker = createMob(level, "illagerinvasion", "invoker");
        if (deniedInvoker == null) {
            fail(server, "missing entity type illagerinvasion:invoker");
            return;
        }
        deniedInvoker.moveTo(16.5D, 100.0D, 2.0D, 0.0F, 0.0F);
        deniedInvoker.setNoAi(true);
        deniedInvokerUuid = deniedInvoker.getUUID();
        deniedInvokerRef = deniedInvoker;
        boolean addedInvoker = level.addFreshEntity(deniedInvoker);
        if (addedInvoker) {
            fail(server, "In Control! rule failed to cancel illagerinvasion:invoker join");
            return;
        }

        archevokerRef = createMob(level, "irons_spellbooks", "archevoker");
        if (archevokerRef == null) {
            fail(server, "missing entity type irons_spellbooks:archevoker");
            return;
        }
        archevokerRef.moveTo(15.2D, 100.0D, 2.5D, 0.0F, 0.0F);
        archevokerRef.setNoAi(true);
        archevokerRef.setAggressive(true);
        archevokerRef.setPersistenceRequired();
        archevokerRef.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(archevokerRef);

        priestRef = createMob(level, "irons_spellbooks", "priest");
        if (priestRef == null) {
            fail(server, "missing entity type irons_spellbooks:priest");
            return;
        }
        priestRef.moveTo(17.8D, 100.0D, 2.5D, 0.0F, 0.0F);
        priestRef.setNoAi(true);
        priestRef.setPersistenceRequired();
        priestRef.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(priestRef);

        log("SETUP invokerDenied=" + deniedInvokerUuid
                + " archevoker=" + archevokerRef.getUUID()
                + " priest=" + priestRef.getUUID());
    }

    private static void verifyServerState(MinecraftServer server, ServerLevel level) {
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.find(deniedInvokerUuid) != null || GuardProxy.proxyOf(deniedInvokerRef) != null) {
            fail(server, "denied invoker left proxy or store entry for " + deniedInvokerUuid);
            return;
        }
        if (illificerRef == null || !illificerRef.isAlive()) {
            fail(server, "replacement irons_artifice:illificer not spawned");
            return;
        }
        String customName = illificerRef.getCustomName() == null ? null : illificerRef.getCustomName().getString();
        String heldItem = String.valueOf(BuiltInRegistries.ITEM.getKey(illificerRef.getMainHandItem().getItem()));
        if (!"InvokerReplacement".equals(customName)
                || !"irons_artifice:musket".equals(heldItem)
                || !illificerRef.isPersistenceRequired()
                || !illificerRef.getTags().contains("incontrol:joined")) {
            fail(server, "replacement illificer lost In Control! state name=" + customName
                    + " held=" + heldItem
                    + " persistent=" + illificerRef.isPersistenceRequired()
                    + " tags=" + illificerRef.getTags());
            return;
        }
        Villager illProxy = GuardProxy.proxyOf(illificerRef);
        Villager archProxy = GuardProxy.proxyOf(archevokerRef);
        Villager priestProxy = GuardProxy.proxyOf(priestRef);
        if (illProxy == null || !illProxy.isAlive() || !illProxy.getTags().contains(GuardProxy.TAG_HOSTILE)
                || GuardProxy.guardOf(illProxy) != illificerRef) {
            fail(server, "replacement illificer missing valid hostile proxy");
            return;
        }
        if (archProxy == null || !archProxy.isAlive() || !archProxy.getTags().contains(GuardProxy.TAG_HOSTILE)) {
            fail(server, "archevoker missing hostile proxy");
            return;
        }
        if (priestProxy == null || !priestProxy.isAlive() || priestProxy.getTags().contains(GuardProxy.TAG_HOSTILE)) {
            fail(server, "priest missing calm non-hostile proxy");
            return;
        }
        List<Villager> villagers = level.getEntitiesOfClass(Villager.class,
                new AABB(16, 100, 2, 17, 101, 3).inflate(20), Villager::isAlive);
        Set<Villager> expected = Set.of(illProxy, archProxy, priestProxy);
        if (villagers.size() != 3 || !expected.containsAll(villagers)) {
            fail(server, "unexpected villager count=" + villagers.size() + " near arena (expected 3 owned proxies)");
            return;
        }
        clearInControlRules();
        serverVerified = true;
        log("PASS deniedInvoker=" + deniedInvokerUuid
                + " illificer=" + illificerRef.getUUID()
                + " archevoker=" + archevokerRef.getUUID()
                + " priest=" + priestRef.getUUID()
                + " proxies=3 orphans=0");
    }

    private static Mob createMob(ServerLevel level, String namespace, String path) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location(namespace, path)).orElse(null);
        Entity entity = type == null ? null : type.create(level);
        return entity instanceof Mob mob ? mob : null;
    }

    private static void applyInControlRules(String spawnJson, String eventsJson) {
        Path configDir = FMLPaths.CONFIGDIR.get();
        Path incontrolDir = configDir.resolve("incontrol");
        try {
            Files.createDirectories(incontrolDir);
            Files.writeString(incontrolDir.resolve("spawn.json"), spawnJson, StandardCharsets.UTF_8);
            Files.writeString(incontrolDir.resolve("events.json"), eventsJson, StandardCharsets.UTF_8);
            Class<?> rulesManager = Class.forName("mcjty.incontrol.rules.RulesManager");
            rulesManager.getMethod("setRulePath", Path.class).invoke(null, configDir);
            rulesManager.getMethod("reloadRules").invoke(null);
            Class<?> eventsParser = Class.forName("mcjty.incontrol.events.EventsParser");
            eventsParser.getMethod("setRulePath", Path.class).invoke(null, configDir);
            Class<?> eventsSystem = Class.forName("mcjty.incontrol.events.EventsSystem");
            eventsSystem.getMethod("reloadRules").invoke(null);
        } catch (IOException | ReflectiveOperationException e) {
            throw new IllegalStateException("Could not configure In Control! rules", e);
        }
    }

    private static void clearInControlRules() {
        applyInControlRules("[]\n", "[]\n");
    }
}
