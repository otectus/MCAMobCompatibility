package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.client.ClientProxyPairs;
import dev.otectus.mcamobcompat.client.TownsteadRenderBridge;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Headless client runtime probe for {@code -PwithIronsProbe} (Forge 1.20.1).
 *
 * <p>Verifies live client tracking, MCA character rendering, shrunk helper hitboxes, crosshair
 * pick &amp; normalization, gun arm poses, hostile interaction/dialogue refusal, calm merchant
 * wizard MCA vs trade routing, and captures a screenshot before stopping the dedicated server.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe", value = Dist.CLIENT)
public final class IronsClientProbe {

    private static int stage;
    private static int stageTicks;
    private static int totalTicks;
    private static int destinyPresses;
    private static boolean sneaking;
    private static boolean awaitingProxyNormalization;
    private static boolean finished;

    private static Mob illificer;
    private static Villager illificerProxy;
    private static Mob archevoker;
    private static Villager archevokerProxy;
    private static Mob priest;
    private static Villager priestProxy;

    private static final Map<UUID, Integer> NATIVE_RENDERS = new HashMap<>();
    private static final Map<UUID, Integer> SUBSTITUTED_RENDERS = new HashMap<>();
    private static final Map<UUID, Integer> PERSON_VIEWS = new HashMap<>();

    private IronsClientProbe() {
    }

    private static boolean enabled() {
        return Boolean.getBoolean("mcamobcompat.ironsProbe");
    }

    private static void log(String message) {
        McaMobCompat.LOGGER.info("IRONS_PROBE_CLIENT {}", message);
    }

    private static boolean loggedDiscovery;

    private static void fail(Minecraft mc, String reason) {
        log("FAIL stage=" + stage + " " + reason
                + " [screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getName())
                + " illificer=" + (illificer != null) + "/proxy=" + (illificerProxy != null)
                + " archevoker=" + (archevoker != null) + "/proxy=" + (archevokerProxy != null)
                + " priest=" + (priest != null) + "/proxy=" + (priestProxy != null)
                + " views=" + PERSON_VIEWS
                + " nativeRenders=" + NATIVE_RENDERS + "]");
        finished = true;
        sneaking = false;
        if (mc.player != null) {
            mc.player.setShiftKeyDown(false);
            if (mc.player.connection != null) {
                mc.player.connection.sendCommand("mcamobcompatironsprobe stop");
            }
        }
        mc.stop();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void rendered(RenderLivingEvent.Pre<?, ?> event) {
        if (!enabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity instanceof Mob mob && ProxyPairs.clientPairOfActor(mob) != null) {
            if (event.isCanceled()) {
                SUBSTITUTED_RENDERS.merge(mob.getUUID(), 1, Integer::sum);
            } else {
                NATIVE_RENDERS.merge(mob.getUUID(), 1, Integer::sum);
            }
        }
        if (entity instanceof Villager v && !event.isCanceled()
                && mc.level.getEntity(v.getId()) != v && mc.screen == null) {
            for (var entry : ProxyPairs.clientPairs(mc.level).values()) {
                Entity actor = mc.level.getEntity(entry.guardId());
                if (actor != null && actor.position().distanceToSqr(v.position()) < 1.0E-4D) {
                    PERSON_VIEWS.merge(actor.getUUID(), 1, Integer::sum);
                    break;
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onClientTickPre(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START || !enabled() || finished || !awaitingProxyNormalization) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        awaitingProxyNormalization = false;
        if (mc.crosshairPickEntity != illificer
                || !(mc.hitResult instanceof EntityHitResult ehr) || ehr.getEntity() != illificer) {
            fail(mc, "forced proxy hitResult did not normalize to illificer: pick="
                    + mc.crosshairPickEntity + " hit=" + mc.hitResult);
            return;
        }
        stage = 2;
        stageTicks = 0;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !enabled() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        totalTicks++;
        stageTicks++;
        if (totalTicks > 800) {
            fail(mc, "timeout waiting for completion (stageTicks=" + stageTicks + ")");
            return;
        }

        if (stage < 7 && mc.screen != null && (mc.screen.getClass().getName().endsWith("DestinyScreen")
                || mc.screen.getClass().getName().endsWith("VillagerEditorScreen"))) {
            dismissDestinyScreen(mc);
            return;
        }

        try {
            switch (stage) {
                case 0 -> tickDiscoverAndRender(mc);
                case 1 -> tickVerifyCrosshairAndForceProxy(mc);
                case 2 -> tickVerifyPosesAndHostileRefusal(mc);
                case 3 -> tickVerifyHostileClickStayedClosedAndOpenPriest(mc);
                case 4 -> tickAwaitPriestMcaScreen(mc);
                case 5 -> tickPressPriestOther(mc);
                case 6 -> tickAwaitPriestMerchantScreen(mc);
                case 7 -> tickCaptureAndRequestStop(mc);
                case 8 -> tickStopClient(mc);
                default -> {
                }
            }
        } catch (RuntimeException e) {
            fail(mc, "exception: " + e.getMessage());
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

    private static void tickDiscoverAndRender(Minecraft mc) {
        illificer = findActor(mc, "irons_artifice:illificer");
        archevoker = findActor(mc, "irons_spellbooks:archevoker");
        priest = findActor(mc, "irons_spellbooks:priest");
        if (illificer == null || archevoker == null || priest == null) {
            return;
        }
        illificerProxy = ProxyPairs.clientIdentityOf(illificer);
        archevokerProxy = ProxyPairs.clientIdentityOf(archevoker);
        priestProxy = ProxyPairs.clientIdentityOf(priest);
        if (illificerProxy == null || archevokerProxy == null || priestProxy == null
                || ProxyPairs.clientPairOfActor(illificer) == null
                || ProxyPairs.clientPairOfActor(archevoker) == null
                || ProxyPairs.clientPairOfActor(priest) == null) {
            return;
        }
        lookAt(mc, illificer);
        if (!loggedDiscovery) {
            loggedDiscovery = true;
            log("DISCOVERED pairs screen=" + (mc.screen == null ? "none" : mc.screen.getClass().getName()));
        }
        int illViews = PERSON_VIEWS.getOrDefault(illificer.getUUID(), 0);
        int archViews = PERSON_VIEWS.getOrDefault(archevoker.getUUID(), 0);
        int priestViews = PERSON_VIEWS.getOrDefault(priest.getUUID(), 0);
        if (illViews < 2 || archViews < 2 || priestViews < 2) {
            return;
        }
        int nativeCount = NATIVE_RENDERS.getOrDefault(illificer.getUUID(), 0)
                + NATIVE_RENDERS.getOrDefault(archevoker.getUUID(), 0)
                + NATIVE_RENDERS.getOrDefault(priest.getUUID(), 0);
        if (nativeCount != 0) {
            fail(mc, "expected 0 uncancelled native renders, saw " + nativeCount);
            return;
        }
        List<Villager> villagers = new java.util.ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Villager v && v.distanceTo(mc.player) < 20.0F) {
                villagers.add(v);
                if (!ProxyPairs.isClientProxy(v) || v.getBbWidth() > 0.21F) {
                    fail(mc, "unmapped or unshrunk villager " + v.getUUID()
                            + " proxy=" + ProxyPairs.isClientProxy(v) + " width=" + v.getBbWidth());
                    return;
                }
            }
        }
        if (villagers.size() != 3) {
            fail(mc, "expected 3 client proxies near arena, saw " + villagers.size());
            return;
        }
        stage = 1;
        stageTicks = 0;
    }

    private static void tickVerifyCrosshairAndForceProxy(Minecraft mc) {
        lookAt(mc, illificer);
        mc.gameRenderer.pick(1.0F);
        if (mc.crosshairPickEntity != illificer
                || !(mc.hitResult instanceof EntityHitResult ehr) || ehr.getEntity() != illificer) {
            fail(mc, "natural pick did not select illificer: pick=" + mc.crosshairPickEntity + " hit=" + mc.hitResult);
            return;
        }
        mc.hitResult = new EntityHitResult(illificerProxy, illificerProxy.position());
        mc.crosshairPickEntity = illificerProxy;
        awaitingProxyNormalization = true;
    }

    private static void tickVerifyPosesAndHostileRefusal(Minecraft mc) {
        if (awaitingProxyNormalization) {
            return;
        }
        Item flintlock = BuiltInRegistries.ITEM.getOptional(McaMobCompat.location("irons_artifice", "flintlock"))
                .orElse(null);
        if (ClientProxyPairs.customItemArmPose(illificer, InteractionHand.MAIN_HAND, illificer.getMainHandItem()) == null
                || flintlock == null
                || ClientProxyPairs.customItemArmPose(illificer, InteractionHand.MAIN_HAND, new ItemStack(flintlock)) == null) {
            fail(mc, "gun customItemArmPose returned null for musket or flintlock");
            return;
        }
        Screen illTalk = TownsteadRenderBridge.handleTalkKeyOnBridgedActor(illificer, illificerProxy);
        Screen archTalk = TownsteadRenderBridge.handleTalkKeyOnBridgedActor(archevoker, archevokerProxy);
        if (illTalk != null || archTalk != null || mc.screen != null) {
            fail(mc, "talk key returned screen on hostile actor: ill=" + illTalk + " arch=" + archTalk);
            return;
        }
        holdSneak(mc, false);
        mc.player.setShiftKeyDown(false);
        lookAt(mc, illificer);
        ClientProbe.click(mc, illificer);
        stage = 3;
        stageTicks = 0;
    }

    private static void tickVerifyHostileClickStayedClosedAndOpenPriest(Minecraft mc) {
        if (mc.screen != null) {
            fail(mc, "hostile click opened screen " + mc.screen.getClass().getName());
            return;
        }
        if (stageTicks < 10) {
            return;
        }
        holdSneak(mc, false);
        mc.player.setShiftKeyDown(false);
        lookAt(mc, priest);
        ClientProbe.click(mc, priest);
        stage = 4;
        stageTicks = 0;
    }

    private static void tickAwaitPriestMcaScreen(Minecraft mc) {
        if (mc.screen == null) {
            if (stageTicks > 60) {
                fail(mc, "plain click on calm priest did not open MCA InteractScreen");
            }
            return;
        }
        String screenName = mc.screen.getClass().getName();
        if (!screenName.contains("InteractScreen")) {
            fail(mc, "expected MCA InteractScreen for calm priest, got " + screenName);
            return;
        }
        stage = 5;
        stageTicks = 0;
    }

    /** MCA's Other button on the priest's screen, once MCA has laid its main page out: the priest's own shop. */
    private static void tickPressPriestOther(Minecraft mc) {
        if (stageTicks < 8) {
            return;
        }
        if (!ClientProbe.press(mc, "Other")) {
            if (stageTicks > 60) {
                fail(mc, "MCA's screen for the calm priest has no Other button");
            }
            return;
        }
        stage = 6;
        stageTicks = 0;
    }

    private static void tickAwaitPriestMerchantScreen(Minecraft mc) {
        if (mc.screen == null || mc.screen.getClass().getName().contains("InteractScreen")) {
            if (stageTicks > 60) {
                fail(mc, "the Other button on the calm priest did not open MerchantScreen");
            }
            return;
        }
        if (!(mc.screen instanceof MerchantScreen)) {
            fail(mc, "expected MerchantScreen from the Other button, got " + mc.screen.getClass().getName());
            return;
        }
        mc.player.closeContainer();
        mc.setScreen(null);
        stage = 7;
        stageTicks = 0;
    }

    private static void tickCaptureAndRequestStop(Minecraft mc) {
        if (stageTicks < 5) {
            return;
        }
        lookAt(mc, illificer);
        ClientProbe.capture(mc, "irons");
        log("PASS illificerViews=" + PERSON_VIEWS.getOrDefault(illificer.getUUID(), 0)
                + " archevokerViews=" + PERSON_VIEWS.getOrDefault(archevoker.getUUID(), 0)
                + " priestViews=" + PERSON_VIEWS.getOrDefault(priest.getUUID(), 0)
                + " nativeRenders=0 proxies=3 orphans=0 crosshairNormalized=true"
                + " musketPose=true flintlockPose=true hostileClickNull=true talkKeyNull=true"
                + " priestTalkScreen=true priestTradeScreen=true");
        mc.player.connection.sendCommand("mcamobcompatironsprobe stop");
        stage = 8;
        stageTicks = 0;
    }

    private static void tickStopClient(Minecraft mc) {
        if (stageTicks >= 15) {
            finished = true;
            mc.stop();
        }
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

    private static void holdSneak(Minecraft mc, boolean held) {
        sneaking = held;
        if (!(mc.player.input instanceof IronsHeldSneak)) {
            mc.player.input = new IronsHeldSneak(mc.options);
        }
    }

    private static final class IronsHeldSneak extends KeyboardInput {
        IronsHeldSneak(net.minecraft.client.Options options) {
            super(options);
        }

        @Override
        public void tick(boolean slow, float factor) {
            super.tick(slow, factor);
            if (sneaking) {
                this.shiftKeyDown = true;
            }
        }
    }
}
