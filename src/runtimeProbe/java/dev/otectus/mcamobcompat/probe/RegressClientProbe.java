package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The 0.3.8 regression probe, client half. {@code RegressOne} drives the server through the scenario;
 * {@code RegressTwo} observes the same characters from elsewhere and edits a different recruit at the same time;
 * {@code RegressPersist} checks what a restart kept. Logs what this client draws for every character: the actor's
 * own rotation, the rotation the MCA view was drawn with, and the model's head and arms after the draw.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe", value = Dist.CLIENT)
public final class RegressClientProbe {

    private static int ticks;
    private static boolean started;
    private static int waited;
    private static boolean holding;
    private static String lastScreen = "";

    /** What was drawn for an actor, last frame: view yaw, body, head, model head yaw, arms. */
    private static final class Drawn {
        float viewYRot, viewBody, viewHead, modelHead, rightArmX, leftArmX, actorBodyAtDraw, actorHeadAtDraw;
        float maxBodyDelta, maxHeadDelta;
        String rightPose = "", leftPose = "";
        boolean view;
        int frames;
        int rangedFrames;
    }

    private static final Map<UUID, Drawn> DRAWN = new HashMap<>();

    private RegressClientProbe() {
    }

    static boolean active() {
        return RegressProbe.isRegress(Minecraft.getInstance().getUser().getName());
    }

    private static void cmd(Minecraft mc, String command) {
        mc.player.connection.sendCommand("mcamobcompatprobe regress " + command);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !active()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String screen = mc.screen == null ? "none" : mc.screen.getClass().getName();
        if (!screen.equals(lastScreen)) {
            lastScreen = screen;
            RegressProbe.log("SCREEN user=" + mc.getUser().getName() + " " + screen);
        }
        if (mc.level == null && mc.screen != null && screen.endsWith("ConfirmScreen")) {
            // Single player: the world-load confirmation (experimental settings, or a backup offer) is accepted.
            for (var child : mc.screen.children()) {
                if (child instanceof net.minecraft.client.gui.components.Button button && button.active) {
                    String label = button.getMessage().getString();
                    if (label.equals("Proceed") || label.equals("Yes") || label.equals("Load")
                            || label.startsWith("I know what") || label.equals("Continue")) {
                        RegressProbe.log("CONFIRM pressed=" + label);
                        button.onPress();
                        break;
                    }
                }
            }
        }
        if (mc.level == null || mc.player == null) {
            return;
        }
        // MCA's first-join destiny flow is closed rather than answered; it would otherwise sit over the world.
        if (mc.screen != null && screen.endsWith("DestinyScreen")) {
            ClientProbe.allowDestinyClosing(mc.screen);
            mc.setScreen(null);
        }
        String user = mc.getUser().getName();
        if (!started) {
            // RegressOne and RegressTwo run one timeline: both count from the moment both are in the world.
            waited++;
            boolean both = mc.getConnection() != null && mc.getConnection().getOnlinePlayers().size() >= 2;
            if (user.equals("RegressPersist") || both || waited > 2400) {
                started = true;
                RegressProbe.log("TIMELINE_START user=" + user + " waited=" + waited + " both=" + both);
            } else {
                return;
            }
        }
        ticks++;
        Mob watched = mc.getUser().getName().equals("RegressTwo") && ticks >= 1620 ? nearestOfType(mc, "guardvillagers:guard") : null;
        if (watched != null && mc.screen == null) {
            // RegressTwo follows the guard through the ranged phase: a guard patrols out of any fixed view.
            double dx = watched.getX() - mc.player.getX(), dz = watched.getZ() - mc.player.getZ();
            mc.player.setYRot((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F);
            mc.player.setXRot((float) (Mth.atan2(mc.player.getEyeY() - watched.getEyeY(), Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG));
            mc.player.yRotO = mc.player.getYRot();
            mc.player.xRotO = mc.player.getXRot();
        } else if (mc.screen == null && !holding) {
            // Look at the lineup (or the pen, from beside it), so every character sampled is actually drawn.
            double tx = RegressProbe.X0 - 2.0, tz = RegressProbe.Z0 + (mc.player.getZ() > RegressProbe.Z0 + 5 ? 10.0 : 2.0);
            double dx = tx - mc.player.getX(), dz = tz - mc.player.getZ();
            float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
            float pitch = (float) (Mth.atan2(1.2, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
            mc.player.setYRot(yaw); mc.player.setXRot(pitch); mc.player.yRotO = yaw; mc.player.xRotO = pitch;
        }
        if (user.equals("RegressPersist")) {
            persist(mc);
        } else if (user.equals("RegressTwo")) {
            observer(mc);
        } else {
            driver(mc);
        }
    }

    private static void driver(Minecraft mc) {
        int t = ticks;
        if (t == 80) cmd(mc, "setup");
        sampleTimeline(mc, t);
        if (t == 220) cmd(mc, "tp 1");
        if (t == 300) cmd(mc, "tp 2");
        if (t == 380) cmd(mc, "tp 3");
        if (t == 460) cmd(mc, "tp 0");
        // Appearance editing on the recruit: the comb (saved), the comb again (cancelled), the needle, the editor.
        if (t == 560) { cmd(mc, "look before"); cmd(mc, "names before"); }
        editWith(mc, t, 580, "comb", "recruit", "hair", true);
        if (t == 760) cmd(mc, "look afterComb");
        editWith(mc, t, 780, "comb", "recruit", "hair", false);
        if (t == 860) cmd(mc, "look afterCancel");
        editWith(mc, t, 880, "needle_and_thread", "recruit", "clothing", true);
        if (t == 1040) cmd(mc, "look afterNeedle");
        editWith(mc, t, 1060, "villager_editor", "recruit", "", true);
        if (t == 1220) { cmd(mc, "look afterEditor"); cmd(mc, "names afterEdit"); cmd(mc, "give air"); }
        if (t == 1240) cmd(mc, "tp 1");
        if (t == 1300) { sample(mc, "postEdit1"); cmd(mc, "rot postEdit1"); }
        if (t == 1320) cmd(mc, "tp 2");
        if (t == 1380) { sample(mc, "postEdit2"); cmd(mc, "rot postEdit2"); ClientProbe.capture(mc, "regress-postedit"); }
        if (t == 1400) cmd(mc, "spawn 3");
        if (t == 1600) cmd(mc, "names afterSpawn");
        if (t == 1620) { cmd(mc, "tp 0"); cmd(mc, "target"); }
        if (t >= 1640 && t <= 2040 && t % 40 == 0) { cmd(mc, "ranged r" + t); ranged(mc, "r" + t); }
        if (t == 1760 || t == 1900) ClientProbe.capture(mc, "regress-ranged-" + t);
        if (t == 2060) cmd(mc, "tables final");
        if (t == 2100) finish(mc);
    }

    private static void observer(Minecraft mc) {
        int t = ticks;
        if (t == 80) cmd(mc, "observer");
        sampleTimeline(mc, t);
        // At the same time as the driver's comb, a needle on another recruit.
        editWith(mc, t, 580, "needle_and_thread", "bowman", "clothing", true);
        if (t == 760) cmd(mc, "look twoAfterNeedle");
        if (t == 780) cmd(mc, "observer");
        if (t >= 1640 && t <= 2040 && t % 40 == 0) ranged(mc, "r" + t);
        if (t == 1760 || t == 1900) ClientProbe.capture(mc, "regress-ranged-" + t);
        if (t == 2140) finish(mc);
    }

    private static void persist(Minecraft mc) {
        int t = ticks;
        if (t == 200) { cmd(mc, "persist"); sample(mc, "afterRestart"); ClientProbe.capture(mc, "regress-persist"); }
        if (t == 260) finish(mc);
    }

    private static void sampleTimeline(Minecraft mc, int t) {
        if (t == 200 || t == 280 || t == 360 || t == 440 || t == 520) {
            String label = "t" + t;
            sample(mc, label);
            if (mc.getUser().getName().equals("RegressOne")) {
                cmd(mc, "rot " + label);
            }
            if (t != 200) {
                ClientProbe.capture(mc, "regress-rot-" + t);
            }
        }
    }

    private static void finish(Minecraft mc) {
        RegressProbe.log("CLIENT_FINISHED " + mc.getUser().getName());
        mc.stop();
    }

    // ------------------------------------------------------------------------------------------ editing

    /**
     * One edit, through MCA's own screen: the tool in hand, a real click on the actor, then MCA's own screen
     * methods -- a hair or clothing command, then the screen's own save -- or, for a cancel, closing it unsaved.
     */
    private static void editWith(Minecraft mc, int t, int start, String item, String slot, String command, boolean save) {
        if (t == start) {
            holding = true;
            cmd(mc, "give " + item);
            cmd(mc, "near " + slot);
        } else if (t == start + 40) {
            Mob target = nearestActor(mc, slot);
            if (target != null) {
                double dx = target.getX() - mc.player.getX(), dz = target.getZ() - mc.player.getZ();
                mc.player.setYRot((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F);
                mc.player.setXRot(20.0F);
            }
            if (target == null) {
                RegressProbe.log("EDIT_NO_TARGET user=" + mc.getUser().getName() + " slot=" + slot);
                return;
            }
            ClientProbe.click(mc, target);
        } else if (t == start + 80) {
            String screen = mc.screen == null ? "none" : mc.screen.getClass().getName();
            RegressProbe.log("EDIT_SCREEN user=" + mc.getUser().getName() + " item=" + item + " slot=" + slot + " screen="
                    + screen + " " + (screen.contains("mca") ? "PASS" : "FAIL"));
            if (mc.screen != null && save && !command.isEmpty()) {
                CompoundTag offset = new CompoundTag();
                offset.putInt("offset", 1);
                call(mc.screen, "sendCommand", new Class<?>[]{String.class, CompoundTag.class}, command, offset);
            }
        } else if (t == start + 121) {
            holding = false;
        } else if (t == start + 120 && mc.screen != null && mc.screen.getClass().getName().contains("mca")) {
            if (save) {
                call(mc.screen, "syncVillagerData", new Class<?>[0]);
            }
            mc.screen.onClose();
            holding = false;
            RegressProbe.log("EDIT_DONE user=" + mc.getUser().getName() + " item=" + item + " saved=" + save);
        }
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, types);
                m.setAccessible(true);
                return m.invoke(target, args);
            } catch (NoSuchMethodException next) {
                // the superclass
            } catch (ReflectiveOperationException | RuntimeException failure) {
                RegressProbe.log("CALL_FAILED " + name + " " + failure);
                return null;
            }
        }
        RegressProbe.log("CALL_MISSING " + name + " on " + target.getClass().getName());
        return null;
    }

    private static Mob nearestOfType(Minecraft mc, String id) {
        Mob best = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Mob m && EntityType.getKey(m.getType()).toString().equals(id)
                    && (best == null || m.distanceTo(mc.player) < best.distanceTo(mc.player))) {
                best = m;
            }
        }
        return best;
    }

    private static Mob nearestActor(Minecraft mc, String slot) {
        String path = switch (slot) {
            case "recruit", "gunrecruit" -> "recruits:recruit";
            case "bowman" -> "recruits:bowman";
            case "crossbowman" -> "recruits:crossbowman";
            case "guard" -> "guardvillagers:guard";
            default -> slot;
        };
        Mob best = null;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Mob m && EntityType.getKey(m.getType()).toString().equals(path)
                    && (best == null || m.distanceTo(mc.player) < best.distanceTo(mc.player))) {
                best = m;
            }
        }
        return best != null && best.distanceTo(mc.player) < 4.0F ? best : null;
    }

    // ------------------------------------------------------------------------------------------ observation

    private static boolean interesting(Minecraft mc, Mob mob) {
        if (mob.distanceTo(mc.player) > 32.0F || ProxyPairs.isClientProxy(mob)) {
            return false;
        }
        String ns = EntityType.getKey(mob.getType()).getNamespace();
        return ProxyPairs.clientPairOfActor(mob) != null || ns.equals("mca") || ns.equals("recruits")
                || ns.equals("guardvillagers") || mob instanceof net.minecraft.world.entity.monster.AbstractIllager;
    }

    private static void sample(Minecraft mc, String label) {
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Mob mob) || !interesting(mc, mob)) {
                continue;
            }
            Drawn d = DRAWN.get(mob.getUUID());
            float toPlayer = RegressProbe.yawTo(mob, mc.player);
            ProxyPairs.Pair pair = ProxyPairs.clientPairOfActor(mob);
            RegressProbe.log(String.format(Locale.ROOT,
                    "ROT_CLIENT user=%s label=%s type=%s actor=%s mcaDrawn=%s yRot=%.1f body=%.1f head=%.1f toPlayer=%.1f "
                            + "headErr=%.1f viewYRot=%s viewBody=%s viewHead=%s modelHeadYawDeg=%s frames=%d "
                            + "drawBodyDelta=%s drawHeadDelta=%s",
                    mc.getUser().getName(), label, EntityType.getKey(mob.getType()), mob.getUUID(),
                    pair != null && pair.mcaAppearance(), Mth.wrapDegrees(mob.getYRot()), Mth.wrapDegrees(mob.yBodyRot),
                    Mth.wrapDegrees(mob.yHeadRot), Mth.wrapDegrees(toPlayer), Mth.wrapDegrees(mob.yHeadRot - toPlayer),
                    d == null || !d.view ? "-" : fmt(Mth.wrapDegrees(d.viewYRot)),
                    d == null || !d.view ? "-" : fmt(Mth.wrapDegrees(d.viewBody)),
                    d == null || !d.view ? "-" : fmt(Mth.wrapDegrees(d.viewHead)),
                    d == null ? "-" : fmt(d.modelHead * Mth.RAD_TO_DEG), d == null ? 0 : d.frames,
                    d == null || !d.view || d.frames == 0 ? "-" : fmt(d.maxBodyDelta),
                    d == null || !d.view || d.frames == 0 ? "-" : fmt(d.maxHeadDelta)));
        }
        DRAWN.values().forEach(d -> { d.frames = 0; d.maxBodyDelta = 0; d.maxHeadDelta = 0; });
    }

    private static void ranged(Minecraft mc, String label) {
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof Mob mob) || !interesting(mc, mob) || mob.getMainHandItem().isEmpty()) {
                continue;
            }
            Drawn d = DRAWN.get(mob.getUUID());
            RegressProbe.log(String.format(Locale.ROOT,
                    "RANGED_CLIENT user=%s label=%s type=%s main=%s using=%s useLeft=%d aggressive=%s rightPose=%s leftPose=%s "
                            + "rightArmX=%s leftArmX=%s view=%s frames=%d",
                    mc.getUser().getName(), label, EntityType.getKey(mob.getType()),
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(mob.getMainHandItem().getItem()),
                    mob.isUsingItem(), mob.getUseItemRemainingTicks(), mob.isAggressive(),
                    d == null ? "-" : d.rightPose, d == null ? "-" : d.leftPose,
                    d == null ? "-" : fmt(d.rightArmX * Mth.RAD_TO_DEG), d == null ? "-" : fmt(d.leftArmX * Mth.RAD_TO_DEG),
                    d != null && d.view, d == null ? 0 : d.rangedFrames));
            if (d != null) {
                d.rangedFrames = 0;
            }
        }
    }

    private static String fmt(float value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    /** The actor an entity being drawn stands for: itself, or -- for a detached MCA view -- the actor at its spot. */
    private static LivingEntity actorFor(Minecraft mc, LivingEntity drawn) {
        if (mc.level == null) {
            return null;
        }
        if (mc.level.getEntity(drawn.getId()) == drawn) {
            return drawn;
        }
        if (!(drawn instanceof Villager) || mc.screen != null) {
            return null;
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof Mob mob && e != drawn && ProxyPairs.clientPairOfActor(mob) != null
                    && e.position().distanceToSqr(drawn.position()) < 1.0E-4) {
                return mob;
            }
        }
        return null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void pre(RenderLivingEvent.Pre<?, ?> e) {
        if (!active() || e.isCanceled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LivingEntity drawn = e.getEntity();
        LivingEntity actor = actorFor(mc, drawn);
        if (actor == null || actor == drawn) {
            return;
        }
        Drawn d = DRAWN.computeIfAbsent(actor.getUUID(), k -> new Drawn());
        d.view = true;
        d.viewYRot = drawn.getYRot();
        d.viewBody = drawn.yBodyRot;
        d.viewHead = drawn.yHeadRot;
        d.actorBodyAtDraw = actor.yBodyRot;
        d.actorHeadAtDraw = actor.yHeadRot;
        d.maxBodyDelta = Math.max(d.maxBodyDelta, Math.abs(Mth.wrapDegrees(drawn.yBodyRot - actor.yBodyRot)));
        d.maxHeadDelta = Math.max(d.maxHeadDelta, Math.abs(Mth.wrapDegrees(drawn.yHeadRot - actor.yHeadRot)));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void post(RenderLivingEvent.Post<?, ?> e) {
        if (!active()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LivingEntity drawn = e.getEntity();
        LivingEntity actor = actorFor(mc, drawn);
        if (actor == null || !(e.getRenderer().getModel() instanceof HumanoidModel<?> model)) {
            return;
        }
        if (actor == drawn && ProxyPairs.clientPairOfActor(actor) != null && DRAWN.containsKey(actor.getUUID())
                && DRAWN.get(actor.getUUID()).view) {
            return; // the Post this mod replays for the actor after drawing its view; the view's own Post counted
        }
        Drawn d = DRAWN.computeIfAbsent(actor.getUUID(), k -> new Drawn());
        d.modelHead = model.head.yRot;
        d.rightArmX = model.rightArm.xRot;
        d.leftArmX = model.leftArm.xRot;
        d.rightPose = String.valueOf(model.rightArmPose);
        d.leftPose = String.valueOf(model.leftArmPose);
        d.frames++;
        d.rangedFrames++;
    }

    static Field field(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException next) {
                // the superclass
            }
        }
        return null;
    }
}
