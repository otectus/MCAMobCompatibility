package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Client-side head-rotation logger & probe for {@code -PwithAlexCavesProbe} (NeoForge 1.21.1).
 *
 * <p>Captures per-frame pre-render and post-render {@code yHeadRot}, {@code yHeadRotO}, {@code yBodyRot},
 * {@code xRot}, {@code xRotO}, {@code partialTick}, and synthetic view {@code HumanoidModel.head} rotations
 * across MCA-rendered bridged actors, native-rendered counterparts, and ordinary MCA villagers.
 */
@EventBusSubscriber(modid = "mcamobcompat_probe", value = Dist.CLIENT)
public final class AlexCavesHeadClientProbe {

    private static final class FrameSample {
        float preHead;
        float preHeadO;
        float preBody;
        float prePitch;
        float partialTick;
        float postHead = Float.NaN;
        float postPitch = Float.NaN;
        float viewModelHeadY = Float.NaN;
        float viewModelHeadX = Float.NaN;
    }

    private static final class RoleStats {
        final String key;
        int frames;
        int postHookSlams;
        int jitterJumpsOver15;
        int nonzeroPreFrames;
        float maxPostHookHeadDelta;
        float maxPostHookPitchDelta;
        float maxPreFrameHeadJump;
        float prevPreHead = Float.NaN;
        final List<String> sampleLines = new ArrayList<>();

        RoleStats(String key) {
            this.key = key;
        }
    }

    private static final Map<UUID, FrameSample> PENDING = new LinkedHashMap<>();
    private static final Map<String, RoleStats> STATS = new LinkedHashMap<>();
    private static final List<String> CSV_LINES = new ArrayList<>();

    private static int stage = 1;
    private static int stageTicks;
    private static int totalTicks;
    private static int destinyPresses;
    private static int savedFpsLimit = -1;
    private static boolean finished;

    static {
        CSV_LINES.add("tag,stage,role,frame,partialTick,preHead,preHeadO,preBody,prePitch,postActorHead,postActorPitch,postHookHeadDelta,viewHeadYRotDeg,viewHeadXRotDeg");
    }

    private AlexCavesHeadClientProbe() {
    }

    private static boolean enabled() {
        return Boolean.getBoolean("mcamobcompat.alexCavesProbe");
    }

    private static String tag() {
        String raw = System.getProperty("mcamobcompat.alexCavesTag", "default").trim();
        return raw.isEmpty() ? "default" : raw.replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    private static void log(String message) {
        McaMobCompat.LOGGER.info("AC_HEAD_PROBE_CLIENT {}", message);
    }

    private static String classifyRole(Minecraft mc, Entity entity) {
        if (entity == null || mc.level == null) {
            return null;
        }
        boolean realInLevel = mc.level.getEntity(entity.getId()) == entity;
        if (!realInLevel && entity instanceof Villager view) {
            Mob paired = findPairedActorAt(mc, view);
            if (paired != null && AlexCavesHeadProbe.MCA_PILLAGER_NAME.equals(nameOf(paired))) {
                return "MCA_PILLAGER_VIEW";
            }
            return null;
        }
        String customName = nameOf(entity);
        if (AlexCavesHeadProbe.MCA_PILLAGER_NAME.equals(customName)) {
            return "MCA_PILLAGER";
        }
        if (AlexCavesHeadProbe.NATIVE_COUNTERPART_NAME.equals(customName)) {
            return "NATIVE_COUNTERPART";
        }
        if (AlexCavesHeadProbe.ORDINARY_VILLAGER_NAME.equals(customName)) {
            return "ORDINARY_MCA_VILLAGER";
        }
        return null;
    }

    private static String nameOf(Entity entity) {
        return entity.getCustomName() != null ? entity.getCustomName().getString() : "";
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

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (!enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String role = classifyRole(mc, event.getEntity());
        if (role == null || role.endsWith("_VIEW")) {
            return;
        }
        LivingEntity living = event.getEntity();
        FrameSample sample = new FrameSample();
        sample.preHead = living.yHeadRot;
        sample.preHeadO = living.yHeadRotO;
        sample.preBody = living.yBodyRot;
        sample.prePitch = living.getXRot();
        sample.partialTick = event.getPartialTick();
        PENDING.put(living.getUUID(), sample);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLivingPost(RenderLivingEvent.Post<?, ?> event) {
        if (!enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Entity entity = event.getEntity();
        String role = classifyRole(mc, entity);
        if (role == null) {
            return;
        }
        if ("MCA_PILLAGER_VIEW".equals(role) && entity instanceof Villager view) {
            Mob paired = findPairedActorAt(mc, view);
            if (paired != null) {
                FrameSample s = PENDING.get(paired.getUUID());
                if (s != null && event.getRenderer().getModel() instanceof HumanoidModel<?> hm) {
                    s.viewModelHeadY = (float) Math.toDegrees(hm.head.yRot);
                    s.viewModelHeadX = (float) Math.toDegrees(hm.head.xRot);
                }
            }
            return;
        }
        if (!(entity instanceof LivingEntity living)) {
            return;
        }
        FrameSample sample = PENDING.remove(living.getUUID());
        if (sample == null) {
            return;
        }
        sample.postHead = living.yHeadRot;
        sample.postPitch = living.getXRot();

        String statKey = "stage" + stage + ":" + role;
        RoleStats stats = STATS.computeIfAbsent(statKey, RoleStats::new);
        stats.frames++;
        if (Math.abs(Mth.wrapDegrees(sample.preHead)) > 2.0F) {
            stats.nonzeroPreFrames++;
        }
        float headDelta = Math.abs(Mth.wrapDegrees(sample.postHead - sample.preHead));
        float pitchDelta = Math.abs(sample.postPitch - sample.prePitch);
        stats.maxPostHookHeadDelta = Math.max(stats.maxPostHookHeadDelta, headDelta);
        stats.maxPostHookPitchDelta = Math.max(stats.maxPostHookPitchDelta, pitchDelta);
        if (headDelta > 1.0F || pitchDelta > 1.0F) {
            stats.postHookSlams++;
        }
        if (!Float.isNaN(stats.prevPreHead)) {
            float frameJump = Math.abs(Mth.wrapDegrees(sample.preHead - stats.prevPreHead));
            stats.maxPreFrameHeadJump = Math.max(stats.maxPreFrameHeadJump, frameJump);
            if (frameJump > 15.0F) {
                stats.jitterJumpsOver15++;
            }
        }
        stats.prevPreHead = sample.preHead;

        if (stats.frames <= 40 || headDelta > 1.0F) {
            String row = String.format(Locale.ROOT,
                    "%s,%d,%s,%d,%.3f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f,%.2f",
                    tag(), stage, role, stats.frames, sample.partialTick,
                    sample.preHead, sample.preHeadO, sample.preBody, sample.prePitch,
                    sample.postHead, sample.postPitch, headDelta,
                    sample.viewModelHeadY, sample.viewModelHeadX);
            CSV_LINES.add(row);
            if (stats.sampleLines.size() < 15 || headDelta > 1.0F && stats.sampleLines.size() < 30) {
                stats.sampleLines.add(row);
            }
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (savedFpsLimit < 0) {
            savedFpsLimit = mc.options.framerateLimit().get();
        }
        if (stage == 4) {
            stageTicks++;
            if (mc.level == null || mc.player == null || stageTicks >= 10) {
                restoreOptions(mc);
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
        if (totalTicks > 1600) {
            log("FAIL timeout stage=" + stage);
            writeOutputs();
            restoreOptions(mc);
            if (mc.player.connection != null) {
                mc.player.connection.sendCommand("mcamobcompatacprobe stop");
            }
            finished = true;
            mc.stop();
            return;
        }
        if (mc.screen != null && (mc.screen.getClass().getName().endsWith("DestinyScreen")
                || mc.screen.getClass().getName().endsWith("VillagerEditorScreen"))) {
            dismissDestinyScreen(mc);
            return;
        }

        Mob pillager = findByName(mc, AlexCavesHeadProbe.MCA_PILLAGER_NAME);
        Mob counterpart = findByName(mc, AlexCavesHeadProbe.NATIVE_COUNTERPART_NAME);
        Mob villager = findByName(mc, AlexCavesHeadProbe.ORDINARY_VILLAGER_NAME);
        Mob gazeTarget = pillager != null ? pillager : (counterpart != null ? counterpart : villager);
        if (gazeTarget != null) {
            lookAt(mc, gazeTarget);
        }

        if (stage == 1 && stageTicks >= 95 && framesOf("stage1:MCA_PILLAGER") >= 25
                && framesOf("stage1:NATIVE_COUNTERPART") >= 25
                && framesOf("stage1:ORDINARY_MCA_VILLAGER") >= 25) {
            ClientProbe.capture(mc, "ac_" + tag() + "_stage1");
            stage = 2;
            stageTicks = 0;
            PENDING.clear();
            mc.player.connection.sendCommand("mcamobcompatacprobe stage2");
        } else if (stage == 2 && stageTicks >= 95 && framesOf("stage2:NATIVE_COUNTERPART") >= 25
                && framesOf("stage2:ORDINARY_MCA_VILLAGER") >= 25) {
            ClientProbe.capture(mc, "ac_" + tag() + "_stage2");
            stage = 3;
            stageTicks = 0;
            PENDING.clear();
            mc.options.framerateLimit().set(120);
            mc.player.connection.sendCommand("mcamobcompatacprobe stage3");
        } else if (stage == 3) {
            if (stageTicks == 55) {
                mc.options.framerateLimit().set(30);
            }
            if (stageTicks >= 90 && framesOf("stage3:MCA_PILLAGER") >= 25) {
                ClientProbe.capture(mc, "ac_" + tag() + "_stage3");
                writeOutputs();
                restoreOptions(mc);
                mc.player.connection.sendCommand("mcamobcompatacprobe stop");
                stage = 4;
                stageTicks = 0;
            }
        }
    }

    private static int framesOf(String key) {
        RoleStats s = STATS.get(key);
        return s == null ? 0 : s.frames;
    }

    private static Mob findByName(Minecraft mc, String expectedName) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Mob mob && mob.isAlive() && expectedName.equals(nameOf(mob))) {
                return mob;
            }
        }
        return null;
    }

    private static void restoreOptions(Minecraft mc) {
        if (savedFpsLimit > 0) {
            mc.options.framerateLimit().set(savedFpsLimit);
        }
    }

    private static void writeOutputs() {
        Path dir = FMLPaths.GAMEDIR.get();
        String currentTag = tag();
        List<String> summary = new ArrayList<>();
        summary.add("tag=" + currentTag);
        for (RoleStats s : STATS.values()) {
            String line = String.format(Locale.ROOT,
                    "ROLE %s frames=%d nonzeroPre=%d postHookSlams=%d maxPostHookHeadDelta=%.2f maxPostHookPitchDelta=%.2f maxPreFrameJump=%.2f jitterOver15=%d",
                    s.key, s.frames, s.nonzeroPreFrames, s.postHookSlams,
                    s.maxPostHookHeadDelta, s.maxPostHookPitchDelta,
                    s.maxPreFrameHeadJump, s.jitterJumpsOver15);
            summary.add(line);
            log(line);
        }
        try {
            Files.writeString(dir.resolve("alex-caves-head-probe-results-" + currentTag + ".txt"),
                    String.join("\n", summary) + "\n", StandardCharsets.UTF_8);
            Files.writeString(dir.resolve("alex-caves-head-frames-" + currentTag + ".csv"),
                    String.join("\n", CSV_LINES) + "\n", StandardCharsets.UTF_8);
        } catch (IOException e) {
            log("WARN failed writing AC probe outputs: " + e.getMessage());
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
