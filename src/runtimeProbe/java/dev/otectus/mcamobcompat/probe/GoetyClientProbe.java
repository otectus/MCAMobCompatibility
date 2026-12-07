package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Headless client runtime probe for {@code -PwithGoetyProbe} (Forge 1.20.1).
 *
 * <p>Observes live client rendering and synced combat state across baseline Crusher, MCA-styled
 * Crusher (cosmetic Great Hammer + windup/slam pose), NATIVE-appearance Crusher, lightning-empowered
 * Storm Crusher (1.3333334F scale + Stormlander), Storm Caster (Storm Staff + cast pose), Piker,
 * and player-owned Crusher Servant.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe", value = Dist.CLIENT)
public final class GoetyClientProbe {

    private static final List<String> RESULTS = new ArrayList<>();

    private static int stage = 1;
    private static int stageTicks;
    private static int totalTicks;
    private static int destinyPresses;
    private static boolean finished;

    private static UUID lastStageCrusherId;
    private static UUID stageCrusherId;
    private static int nativeRenders;
    private static int substitutedRenders;
    private static int syntheticViewRenders;
    private static boolean sawHammerOnView;
    private static boolean sawCrusherWindup;
    private static boolean sawCrusherImpact;
    private static boolean sawStormlanderOnView;
    private static boolean sawStormScale;
    private static boolean sawStormStaffOnView;
    private static boolean sawCasterRaise;
    private static boolean sawPikeOnView;
    private static boolean sawServantNative;

    private GoetyClientProbe() {
    }

    private static boolean enabled() {
        return Boolean.getBoolean("mcamobcompat.goetyProbe");
    }

    private static void log(String message) {
        McaMobCompat.LOGGER.info("GOETY_PROBE_CLIENT {}", message);
    }

    private static void record(String line) {
        RESULTS.add(line);
        log(line);
    }

    private static void writeResults() {
        Path out = FMLPaths.GAMEDIR.get().resolve("goety-client-probe-results.txt");
        try {
            Files.writeString(out, String.join("\n", RESULTS) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            log("WARN failed writing " + out + ": " + e.getMessage());
        }
    }

    private static void fail(Minecraft mc, String reason) {
        record("FAIL stage=" + stage + " " + reason
                + " [nativeRenders=" + nativeRenders
                + " substitutedRenders=" + substitutedRenders
                + " views=" + syntheticViewRenders
                + " staff=" + sawStormStaffOnView
                + " castRaise=" + sawCasterRaise
                + " trident=" + sawPikeOnView
                + " servantNative=" + sawServantNative + "]");
        writeResults();
        finished = true;
        if (mc.player != null && mc.player.connection != null) {
            mc.player.connection.sendCommand("mcamobcompatgoetyprobe stop");
        }
        mc.stop();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void renderedPre(RenderLivingEvent.Pre<?, ?> event) {
        if (!enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = event.getEntity();
        String key = String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()));
        if ("goety:crusher".equals(key) && entity.getUUID().equals(stageCrusherId)) {
            if (event.isCanceled()) {
                substitutedRenders++;
            } else {
                nativeRenders++;
            }
        } else if ("goety:crusher_servant".equals(key) && !event.isCanceled()) {
            sawServantNative = true;
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void renderedPost(RenderLivingEvent.Post<?, ?> event) {
        if (!enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        if (!(event.getEntity() instanceof Villager view) || mc.level.getEntity(view.getId()) == view) {
            return;
        }
        Mob actor = findPairedActorAt(mc, view);
        if (actor == null) {
            return;
        }
        String actorKey = String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(actor.getType()));
        ItemStack viewHand = view.getMainHandItem();
        String itemKey = viewHand.isEmpty() ? "" : String.valueOf(BuiltInRegistries.ITEM.getKey(viewHand.getItem()));

        if ("goety:crusher".equals(actorKey) && actor.getUUID().equals(stageCrusherId)) {
            syntheticViewRenders++;
            if ("goety:great_hammer".equals(itemKey)) {
                sawHammerOnView = true;
            } else if ("goety:stormlander".equals(itemKey)) {
                sawStormlanderOnView = true;
            }
            if (stage == 4 && GoetyActorState.isStormCrusher(actor)) {
                Vector3f scale = new Vector3f();
                event.getPoseStack().last().pose().getScale(scale);
                if (Math.abs(scale.x - (1.25F / 0.9375F)) < 0.02F) {
                    sawStormScale = true;
                }
            }
            if (event.getRenderer().getModel() instanceof HumanoidModel<?> hm) {
                if (hm.rightArm.xRot < -1.8F && hm.leftArm.xRot < -1.8F) {
                    sawCrusherWindup = true;
                }
                if (hm.body.xRot > 0.20F) {
                    sawCrusherImpact = true;
                }
            }
        } else if ("goety:storm_caster".equals(actorKey)) {
            if ("goety:storm_staff".equals(itemKey)) {
                sawStormStaffOnView = true;
            }
            if (GoetyActorState.isCastingOrChanneling(actor)
                    && event.getRenderer().getModel() instanceof HumanoidModel<?> hm
                    && hm.rightArm.xRot < -1.5F) {
                sawCasterRaise = true;
            }
        } else if ("goety:piker".equals(actorKey) && "minecraft:trident".equals(itemKey)) {
            sawPikeOnView = true;
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (stage == 6) {
            stageTicks++;
            if (mc.level == null || mc.player == null || stageTicks >= 15) {
                finished = true;
                mc.stop();
            }
            return;
        }
        if (mc.level == null || mc.player == null) {
            return;
        }
        totalTicks++;
        stageTicks++;
        if (totalTicks > 1500) {
            fail(mc, "timeout waiting for client stage " + stage);
            return;
        }

        if (mc.screen != null && (mc.screen.getClass().getName().endsWith("DestinyScreen")
                || mc.screen.getClass().getName().endsWith("VillagerEditorScreen"))) {
            dismissDestinyScreen(mc);
            return;
        }

        switch (stage) {
            case 1 -> tickStage1Baseline(mc);
            case 2 -> tickStage2Mca(mc);
            case 3 -> tickStage3NativeAppearance(mc);
            case 4 -> tickStage4Storm(mc);
            case 5 -> tickStage5AbilitiesAndServant(mc);
            default -> {
            }
        }
    }

    private static void dismissDestinyScreen(Minecraft mc) {
        String pressed = null;
        for (String label : destinyPresses >= 4 ? new String[0] : new String[]{"Accept", "Done"}) {
            for (var child : mc.screen.children()) {
                if (child instanceof net.minecraft.client.gui.components.Button button
                        && button.active && button.getMessage().getString().equals(label)) {
                    button.onPress();
                    pressed = label;
                    break;
                }
            }
            if (pressed != null) {
                break;
            }
        }
        if (pressed != null) {
            destinyPresses++;
        } else {
            ClientProbe.allowDestinyClosing(mc.screen);
            mc.setScreen(null);
        }
    }

    private static void resetCounters(UUID newCrusherId) {
        stageCrusherId = newCrusherId;
        nativeRenders = 0;
        substitutedRenders = 0;
        syntheticViewRenders = 0;
        sawHammerOnView = false;
        sawCrusherWindup = false;
        sawCrusherImpact = false;
        sawStormlanderOnView = false;
        sawStormScale = false;
        stageTicks = 0;
    }

    private static void advance(Minecraft mc, int nextStage, String command) {
        lastStageCrusherId = stageCrusherId;
        stage = nextStage;
        resetCounters(null);
        mc.player.connection.sendCommand(command);
    }

    private static Mob findFreshCrusher(Minecraft mc) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Mob mob && mob.isAlive()
                    && !mob.getUUID().equals(lastStageCrusherId)
                    && "goety:crusher".equals(String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())))) {
                return mob;
            }
        }
        return null;
    }

    private static void tickStage1Baseline(Minecraft mc) {
        Mob crusher = findFreshCrusher(mc);
        IronGolem golem = findNearestGolem(mc);
        if (crusher == null || golem == null) {
            return;
        }
        if (!crusher.getUUID().equals(stageCrusherId)) {
            resetCounters(crusher.getUUID());
        }
        lookAt(mc, crusher);
        if (ProxyPairs.clientPairOfActor(crusher) != null) {
            fail(mc, "baseline Crusher unexpectedly had a client pair");
            return;
        }
        if (nativeRenders > 2 && golem.getHealth() < golem.getMaxHealth()) {
            if (substitutedRenders != 0 || syntheticViewRenders != 0) {
                fail(mc, "baseline Crusher rendered through MCA substitution");
                return;
            }
            ClientProbe.capture(mc, "goety_stage1_baseline");
            record("PASS stage1_baseline nativeRenders=" + nativeRenders + " golemHp=" + golem.getHealth());
            advance(mc, 2, "mcamobcompatgoetyprobe stage2");
        }
    }

    private static void tickStage2Mca(Minecraft mc) {
        Mob crusher = findFreshCrusher(mc);
        IronGolem golem = findNearestGolem(mc);
        if (crusher == null || golem == null) {
            return;
        }
        if (!crusher.getUUID().equals(stageCrusherId)) {
            resetCounters(crusher.getUUID());
        }
        lookAt(mc, crusher);
        var pair = ProxyPairs.clientPairOfActor(crusher);
        if (pair == null || !pair.mcaAppearance()) {
            return;
        }
        if (!crusher.getMainHandItem().isEmpty()) {
            fail(mc, "client Crusher actor gained live mainhand item");
            return;
        }
        if (syntheticViewRenders > 2 && nativeRenders == 0 && sawHammerOnView
                && sawCrusherWindup && sawCrusherImpact && golem.getHealth() < golem.getMaxHealth()) {
            ClientProbe.capture(mc, "goety_stage2_mca");
            record("PASS stage2_mca views=" + syntheticViewRenders
                    + " greatHammer=true windup=true impact=true golemHp=" + golem.getHealth());
            advance(mc, 3, "mcamobcompatgoetyprobe stage3");
        }
    }

    private static void tickStage3NativeAppearance(Minecraft mc) {
        Mob crusher = findFreshCrusher(mc);
        IronGolem golem = findNearestGolem(mc);
        if (crusher == null || golem == null) {
            return;
        }
        if (!crusher.getUUID().equals(stageCrusherId)) {
            resetCounters(crusher.getUUID());
        }
        lookAt(mc, crusher);
        var pair = ProxyPairs.clientPairOfActor(crusher);
        if (pair == null) {
            return;
        }
        if (pair.mcaAppearance()) {
            fail(mc, "stage 3 NATIVE appearance pair still had mcaAppearance=true");
            return;
        }
        if (nativeRenders > 2 && substitutedRenders == 0 && syntheticViewRenders == 0
                && golem.getHealth() < golem.getMaxHealth()) {
            record("PASS stage3_native_appearance nativeRenders=" + nativeRenders + " golemHp=" + golem.getHealth());
            advance(mc, 4, "mcamobcompatgoetyprobe stage4");
        }
    }

    private static void tickStage4Storm(Minecraft mc) {
        Mob crusher = findFreshCrusher(mc);
        IronGolem golem = findNearestGolem(mc);
        if (crusher == null || golem == null) {
            return;
        }
        if (!crusher.getUUID().equals(stageCrusherId)) {
            resetCounters(crusher.getUUID());
        }
        lookAt(mc, crusher);
        if (!GoetyActorState.isStormCrusher(crusher)) {
            return;
        }
        float expectedScale = 1.25F / 0.9375F;
        if (Math.abs(GoetyActorState.visualScale(crusher) - expectedScale) > 1.0E-4F) {
            fail(mc, "Storm Crusher visualScale mismatch: " + GoetyActorState.visualScale(crusher));
            return;
        }
        if (syntheticViewRenders > 2 && sawStormlanderOnView && sawStormScale
                && golem.getHealth() < golem.getMaxHealth()) {
            ClientProbe.capture(mc, "goety_stage4_storm");
            record("PASS stage4_storm views=" + syntheticViewRenders
                    + " stormlander=true poseScale=" + expectedScale);
            advance(mc, 5, "mcamobcompatgoetyprobe stage5");
        }
    }

    private static void tickStage5AbilitiesAndServant(Minecraft mc) {
        Mob caster = findActor(mc, "goety:storm_caster");
        Mob piker = findActor(mc, "goety:piker");
        Mob servant = findActor(mc, "goety:crusher_servant");
        Zombie zTarget = findNearestZombie(mc);
        if (caster == null || piker == null || servant == null || zTarget == null) {
            return;
        }
        lookAt(mc, servant);
        if (ProxyPairs.clientPairOfActor(servant) != null) {
            fail(mc, "player-owned CrusherServant unexpectedly got a client outlaw pair");
            return;
        }
        if (ProxyPairs.clientPairOfActor(caster) == null || ProxyPairs.clientPairOfActor(piker) == null) {
            return;
        }
        if (sawStormStaffOnView && sawCasterRaise && sawPikeOnView && sawServantNative
                && countDamagedGolems(mc) >= 2 && zTarget.getHealth() < zTarget.getMaxHealth() && stageTicks >= 30) {
            ClientProbe.capture(mc, "goety_stage5_caster_piker_servant");
            record("PASS stage5_caster_piker_servant stormStaff=true casterRaise=true pike=true servantNative=true");
            writeResults();
            mc.player.connection.sendCommand("mcamobcompatgoetyprobe stop");
            stage = 6;
            stageTicks = 0;
        }
    }

    private static int countDamagedGolems(Minecraft mc) {
        int count = 0;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof IronGolem golem && golem.isAlive() && golem.getHealth() < golem.getMaxHealth()) {
                count++;
            }
        }
        return count;
    }

    private static Mob findPairedActorAt(Minecraft mc, Villager view) {
        for (var entry : ProxyPairs.clientPairs(mc.level).values()) {
            Entity actor = mc.level.getEntity(entry.guardId());
            if (actor instanceof Mob m && m.position().distanceToSqr(view.position()) < 1.0E-4D) {
                return m;
            }
        }
        return null;
    }

    private static Mob findActor(Minecraft mc, String registryId) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Mob mob && mob.isAlive()
                    && registryId.equals(String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())))) {
                return mob;
            }
        }
        return null;
    }

    private static IronGolem findNearestGolem(Minecraft mc) {
        IronGolem best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof IronGolem golem && golem.isAlive()) {
                double d = golem.distanceToSqr(mc.player);
                if (d < bestDist) {
                    bestDist = d;
                    best = golem;
                }
            }
        }
        return best;
    }

    private static Zombie findNearestZombie(Minecraft mc) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Zombie z && z.isAlive()) {
                return z;
            }
        }
        return null;
    }

    private static void lookAt(Minecraft mc, Entity target) {
        Vec3 eye = mc.player.getEyePosition(1.0F);
        Vec3 aim = target.getBoundingBox().getCenter();
        double dx = aim.x - eye.x;
        double dy = aim.y - eye.y;
        double dz = aim.z - eye.z;
        float yaw = (float) (Math.atan2(dz, dx) * (180.0D / Math.PI)) - 90.0F;
        float pitch = (float) -(Math.atan2(dy, Math.hypot(dx, dz)) * (180.0D / Math.PI));
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.yRotO = yaw;
        mc.player.xRotO = pitch;
        mc.player.setYHeadRot(yaw);
    }
}
