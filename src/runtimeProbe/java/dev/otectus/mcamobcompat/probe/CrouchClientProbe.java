package dev.otectus.mcamobcompat.probe;

import com.mojang.blaze3d.platform.InputConstants;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * The crouch-click and Other-button probe, client half: real input on a real client. A crouching click is a plain
 * click, MCA's own screen; MCA's Other button opens the native controls. Sneak is pressed through the keyboard handler
 * (as GLFW's callback does, so every mapping bound to the key -- Carry On's included -- sees it) and use through the
 * use key mapping, consumed by Minecraft's own {@code handleKeybinds}, so the click goes through the live crosshair
 * selection, {@code InteractionKeyMappingTriggered}, both interaction packets and the server, as a player's does.
 * Each attempt logs the screen it opened ({@code CROUCH RESULT ... PASS|FAIL}) and every chat line received.
 *
 * <p>Timings, relative to the click: {@code held} -- sneak down ten ticks before; {@code one} -- one tick before
 * (the earliest the client itself reads sneak); {@code same} -- in the same tick, which the client reads as a
 * standing click; {@code keep} -- sneak never released since the previous attempt, through the screen's closing;
 * {@code lag} -- as {@code one}, while the server
 * stalls for 400 ms so that the sneak press and the click reach it in one batch; {@code release} -- sneak let go one tick before a plain click; {@code plain} -- no sneak; {@code other} -- a plain click, then
 * MCA's Other button on the screen it opens; {@code command} -- {@code /mcamobcompat character controls}; {@code proxy} -- a held
 * sneak with the click aimed at the hidden identity itself, which no crosshair selects; {@code direct} -- the native
 * interaction replayed by the server itself with the player crouched, the native mod's behaviour without the router.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe", value = Dist.CLIENT)
public final class CrouchClientProbe {

    /**
     * One click: the slot, the timing, the held item, and the screen class it must open ("none", or "*" for any),
     * standing three blocks off the actor, beyond Carry On's default reach of 2.5, or {@code close} at two. Beside
     * Carry On, "pickup:X" is "carry" where Carry On may take the click (its key overlaps sneak and the server's
     * policy lets it carry the actor), else X; "pickup?:X" also accepts X there, for a click Carry On may decline
     * by its own timing (the key pressed in the tick of the click). Alternatives are separated by "|".
     */
    private record Attempt(String slot, String mode, String item, String expect, boolean close) {
        Attempt(String slot, String mode, String item, String expect) {
            this(slot, mode, item, expect, false);
        }
    }

    private static final List<Attempt> PLAN = new ArrayList<>();
    private static int ticks, index = -1, at, pass, fail;
    private static boolean started, sneaking, finished;
    private static String lastScreen = "", opened = "none";
    private static final List<String> CHAT = new ArrayList<>();
    private static java.util.UUID target;
    private static boolean skip;
    /** Whether Carry On may take this attempt's click, decided at the click: a carried actor leaves the world. */
    private static boolean takes;
    /** The Other button's label key, and the expectation that MCA's main page shows no Other button. */
    private static final String OTHER_KEY = "gui.button.mcamobcompat_other";
    private static final String NO_BUTTON = "nobutton";
    /** This attempt's MCA main page was laid out (its Talk button seen), and its Other button pressed. */
    private static boolean layoutSeen, otherPressed;
    /** The client tick this attempt's MCA main page was first seen laid out. */
    private static int layoutAt;

    private CrouchClientProbe() {
    }

    static boolean active() {
        return CrouchProbe.isCrouch(Minecraft.getInstance().getUser().getName());
    }

    private static void cmd(Minecraft mc, String command) {
        mc.player.connection.sendCommand("mcamobcompatprobe crouch " + command);
    }

    /** Carry On's carry key, or null without Carry On. */
    private static KeyMapping carryKey(Minecraft mc) {
        for (KeyMapping mapping : mc.options.keyMappings) {
            if (mapping.getName().equals("key.carry.desc")) {
                return mapping;
            }
        }
        return null;
    }

    /** Whether Carry On reads sneak as its carry key: bound to the same key, or unbound (NeoForge's default). */
    private static boolean carryOverlaps(Minecraft mc) {
        KeyMapping carry = carryKey(mc);
        return carry != null && (carry.isUnbound() || carry.getKey().equals(mc.options.keyShift.getKey()));
    }

    private static void plan() {
        String inventory = "RecruitInventoryScreen";
        String mcaScreen = "InteractScreen";
        // MCA's own crouching click on a person who does not trade: no screen, and no native controls.
        String crouched = "none";
        Minecraft mc = Minecraft.getInstance();
        String rebind = System.getenv("MCAMOB_PROBE_CARRY_KEY");
        if (carryKey(mc) != null && rebind != null && !rebind.isEmpty()) {
            // As the Controls screen rebinds a key: the mapping's key, then the lookup of every mapping by key.
            carryKey(mc).setKey(com.mojang.blaze3d.platform.InputConstants.getKey(rebind));
            KeyMapping.resetMapping();
        }
        if (carryKey(mc) != null) {
            // Carry On beside the bridge. "carry" is decided at the click: a pickup Carry On may take (it is the
            // overlapping sneak, or the carry key itself) must carry the actor, and anything else must not.
            boolean overlap = carryOverlaps(mc);
            CrouchProbe.log("CARRYON overlap=" + overlap + " key=" + carryKey(mc).saveString());
            PLAN.add(new Attempt("owned", "plain", "air", mcaScreen));
            PLAN.add(new Attempt("owned", "other", "bread", inventory));
            PLAN.add(new Attempt("owned", "other", "air", inventory, true));
            // Within Carry On's reach: a pick-up it takes happens once, and opens nothing.
            for (int i = 0; i < 3; i++) {
                PLAN.add(new Attempt("owned", "held", "air", "pickup:" + crouched, true));
                PLAN.add(new Attempt("owned", "place", "air", "*"));
            }
            for (int i = 0; i < 3; i++) {
                PLAN.add(new Attempt("owned", "lag", "air", "pickup?:" + crouched, true));
                PLAN.add(new Attempt("owned", "place", "air", "*"));
            }
            if (!overlap) {
                PLAN.add(new Attempt("owned", "carrykey", "air", "carry", true));
                PLAN.add(new Attempt("owned", "place", "air", "*"));
            }
            PLAN.add(new Attempt("owned", "proxy", "air", "pickup:" + crouched, true));
            PLAN.add(new Attempt("owned", "place", "air", "*"));
            PLAN.add(new Attempt("guard", "held", "hero", "pickup:" + crouched, true));
            PLAN.add(new Attempt("guard", "place", "air", "*"));
            // Beyond Carry On's reach: the pick-up it declines is a click like any other, MCA's own crouching click.
            for (int i = 0; i < 3; i++) {
                PLAN.add(new Attempt("owned", "held", "air", crouched));
                PLAN.add(new Attempt("owned", "lag", "air", crouched));
            }
            PLAN.add(new Attempt("owned", "proxy", "air", crouched));
            PLAN.add(new Attempt("owned", "other", "air", inventory));
            PLAN.add(new Attempt("unowned", "held", "air", crouched));
            PLAN.add(new Attempt("unowned", "other", "air", "RecruitHireScreen"));
            PLAN.add(new Attempt("guard", "other", "hero", "GuardInventoryScreen"));
            PLAN.add(new Attempt("owned", "held", "bread", crouched));
            PLAN.add(new Attempt("owned", "plain", "air", mcaScreen));
            return;
        }
        // The first plain click on a character of each kind: MCA's own screen, and no hint in chat.
        PLAN.add(new Attempt("owned", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("owned", "direct", "air", inventory));
        // MCA's Other button: the native controls, every time, with the follow order untouched.
        for (int i = 0; i < 6; i++) {
            PLAN.add(new Attempt("owned", "other", "air", inventory));
        }
        PLAN.add(new Attempt("owned", "other", "bread", inventory));
        // A crouching click is no longer the native controls', at any timing: it reaches the person as MCA's own
        // crouching click, MCA's trade shortcut, which opens nothing for a person who does not trade.
        for (int i = 0; i < 3; i++) {
            PLAN.add(new Attempt("owned", "held", "air", crouched));
        }
        for (int i = 0; i < 3; i++) {
            PLAN.add(new Attempt("owned", "one", "air", crouched));
        }
        PLAN.add(new Attempt("owned", "held", "air", crouched));
        for (int i = 0; i < 3; i++) {
            PLAN.add(new Attempt("owned", "keep", "air", crouched));
        }
        for (int i = 0; i < 2; i++) {
            PLAN.add(new Attempt("owned", "same", "air", mcaScreen + "|" + crouched));
        }
        for (int i = 0; i < 2; i++) {
            PLAN.add(new Attempt("owned", "release", "air", mcaScreen));
        }
        for (int i = 0; i < 3; i++) {
            PLAN.add(new Attempt("owned", "lag", "air", crouched));
        }
        // Just after tracking: out of the actor's tracking range and back, the click within six ticks of its return,
        // when the client may not have the pair yet. Crouched, plain, on the identity itself, and the Other button.
        for (int i = 0; i < 2; i++) {
            PLAN.add(new Attempt("owned", "retrack", "air", crouched));
            PLAN.add(new Attempt("owned", "retrackplain", "air", mcaScreen));
            PLAN.add(new Attempt("owned", "retrackproxy", "air", crouched));
            PLAN.add(new Attempt("owned", "retrackother", "air", inventory));
        }
        PLAN.add(new Attempt("owned", "command", "air", inventory));
        PLAN.add(new Attempt("owned", "proxy", "air", crouched));
        PLAN.add(new Attempt("owned", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("owned", "plain", "nametag", "none"));
        PLAN.add(new Attempt("unowned", "held", "air", crouched));
        PLAN.add(new Attempt("unowned", "other", "air", "RecruitHireScreen"));
        PLAN.add(new Attempt("stranger", "other", "air", "none"));
        PLAN.add(new Attempt("guard", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("guard", "held", "hero", crouched));
        PLAN.add(new Attempt("guard", "other", "air", "none"));
        PLAN.add(new Attempt("guard", "other", "hero", "GuardInventoryScreen"));
        PLAN.add(new Attempt("trader", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("trader", "held", "air", "MerchantScreen|" + crouched));
        PLAN.add(new Attempt("trader", "other", "air", "MerchantScreen"));
        PLAN.add(new Attempt("merchant", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("merchant", "other", "air", "*"));
        PLAN.add(new Attempt("mca", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("mca", "other", "air", NO_BUTTON));
        PLAN.add(new Attempt("pillager", "plain", "air", mcaScreen));
        PLAN.add(new Attempt("pillager", "held", "air", crouched));
        PLAN.add(new Attempt("pillager", "other", "air", NO_BUTTON));
        PLAN.add(new Attempt("owned", "other", "air", inventory));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !active() || finished) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String screen = mc.screen == null ? "none" : mc.screen.getClass().getName();
        if (!screen.equals(lastScreen)) {
            lastScreen = screen;
            CrouchProbe.log("SCREEN user=" + mc.getUser().getName() + " " + screen);
        }
        if (mc.level == null && mc.screen != null && screen.endsWith("ConfirmScreen")) {
            for (var child : mc.screen.children()) {
                if (child instanceof net.minecraft.client.gui.components.Button button && button.active) {
                    String label = button.getMessage().getString();
                    if (label.equals("Proceed") || label.equals("Yes") || label.startsWith("I know what") || label.equals("Continue")) {
                        button.onPress();
                        break;
                    }
                }
            }
        }
        if (mc.level == null || mc.player == null) {
            return;
        }
        if (mc.screen != null && screen.endsWith("DestinyScreen")) {
            ClientProbe.allowDestinyClosing(mc.screen);
            mc.setScreen(null);
        }
        ticks++;
        if (!started) {
            if (ticks == 60) {
                cmd(mc, "setup");
            } else if (ticks == 160) {
                plan();
                started = true;
                index = -1;
                at = ticks;
            }
            return;
        }
        drive(mc);
    }

    /** The actor the server stood the player in front of, by the UUID it sent. */
    private static Mob slot(Minecraft mc, String slot) {
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (entity instanceof Mob m && m.getUUID().equals(target)) {
                return m;
            }
        }
        return null;
    }

    private static boolean carrying;

    /** Carry On's own carry key, where it is bound to a key of its own. */
    private static void carry(Minecraft mc, boolean down) {
        carrying = down;
        KeyMapping carry = carryKey(mc);
        if (carry != null && !carry.isUnbound()) {
            mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), carry.getKey().getValue(), 0,
                    down ? InputConstants.PRESS : InputConstants.RELEASE, 0);
        }
    }

    private static void sneak(Minecraft mc, boolean down) {
        sneaking = down;
        InputConstants.Key key = mc.options.keyShift.getKey();
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key.getValue(), 0,
                down ? InputConstants.PRESS : InputConstants.RELEASE, 0);
    }

    /** The use key, pressed: Minecraft's own handleKeybinds consumes the click next tick against the live crosshair. */
    private static void use(Minecraft mc, boolean down) {
        InputConstants.Key key = mc.options.keyUse.getKey();
        KeyMapping.set(key, down);
        if (down) {
            KeyMapping.click(key);
        }
    }

    private static void drive(Minecraft mc) {
        int t = ticks - at;
        if (index < 0 || t >= 70) {
            // Next attempt: close what the last one opened, release sneak unless the next keeps it, and move.
            if (index >= 0) {
                if (mc.screen != null) {
                    mc.screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
                    if (mc.screen != null) {
                        mc.setScreen(null);
                    }
                }
            }
            index++;
            if (index >= PLAN.size()) {
                if (sneaking) {
                    sneak(mc, false);
                }
                CrouchProbe.log("CLIENT_FINISHED user=" + mc.getUser().getName() + " pass=" + pass + " fail=" + fail);
                finished = true;
                mc.stop();
                return;
            }
            Attempt next = PLAN.get(index);
            if (next.mode().equals("keep")) {
                // A held key outlives the screen: the physical key is still down when the screen closes.
                sneak(mc, true);
            } else if (sneaking) {
                sneak(mc, false);
            }
            if (carrying) {
                carry(mc, false);
            }
            at = ticks;
            target = null;
            skip = false;
            opened = "none";
            layoutSeen = false;
            otherPressed = false;
            layoutAt = -1;
            CHAT.clear();
            cmd(mc, "prep " + next.slot() + "." + next.item() + (next.close() ? ".close" : ""));
            return;
        }
        Attempt a = PLAN.get(index);
        Mob actor = slot(mc, a.slot());
        if (a.mode().equals("place")) {
            place(mc, t);
            return;
        }
        if (actor != null && mc.screen == null && t >= 10 && t <= 40) {
            mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, actor.getBoundingBox().getCenter());
            mc.player.yRotO = mc.player.getYRot();
            mc.player.xRotO = mc.player.getXRot();
        }
        int click = 30;
        switch (a.mode()) {
            case "held", "proxy" -> {
                if (t == click - 10) sneak(mc, true);
            }
            case "retrack", "retrackplain", "retrackproxy", "retrackother" -> {
                if (t == 3) cmd(mc, "away");
                if (t == click - 6) cmd(mc, "near " + a.slot());
                if (t == click - 10 && (a.mode().equals("retrack") || a.mode().equals("retrackproxy"))) sneak(mc, true);
            }
            case "one" -> {
                if (t == click - 1) sneak(mc, true);
            }
            case "same" -> {
                if (t == click) sneak(mc, true);
            }
            case "carrykey" -> {
                if (t == click - 10) carry(mc, true);
            }
            case "lag" -> {
                if (t == click - 4) cmd(mc, "stall 400");
                if (t == click - 1) sneak(mc, true);
            }
            case "release" -> {
                if (t == click - 10) sneak(mc, true);
                if (t == click - 1) sneak(mc, false);
            }
            default -> {
            }
        }
        if (t == click) {
            if (actor == null && skip) {
                CrouchProbe.log("RESULT SKIP attempt=" + index + " slot=" + a.slot() + " mode=" + a.mode() + " absent");
                at = ticks - 70;
                return;
            }
            if (actor == null) {
                CrouchProbe.log("RESULT FAIL attempt=" + index + " slot=" + a.slot() + " mode=" + a.mode() + " actor=missing");
                fail++;
                at = ticks - 70;
                return;
            }
            var hit = mc.hitResult instanceof EntityHitResult ehr ? EntityType.getKey(ehr.getEntity().getType())
                    + (ehr.getEntity() == actor ? "(actor)" : ProxyPairs.isClientProxy(ehr.getEntity()) ? "(proxy)" : "(other)") : "block/miss";
            takes = carryKey(mc) != null && carryOverlaps(mc) && ProxyPairs.clientAllowsCarryOn(actor);
            CrouchProbe.log("CLICK attempt=" + index + " slot=" + a.slot() + " mode=" + a.mode() + " item=" + a.item()
                    + " actor=" + actor.getUUID() + " crosshair=" + hit + " clientShift=" + mc.player.isShiftKeyDown() + " clientCrouching=" + mc.player.isCrouching() + " carryTakes=" + takes + " pairKnown=" + (ProxyPairs.clientIdentityOf(actor) != null)
                    + " t=" + mc.level.getGameTime());
            switch (a.mode()) {
                case "command" -> mc.player.connection.sendCommand("mcamobcompat character controls");
                case "direct" -> cmd(mc, "direct " + a.slot());
                case "proxy", "retrackproxy" -> {
                    var identity = ProxyPairs.clientIdentityOf(actor);
                    if (identity == null) {
                        CrouchProbe.log("PROXY_MISSING attempt=" + index);
                    } else {
                        // What a click on the identity sends: its positional interaction, then the plain one if that passed.
                        var hitProxy = new EntityHitResult(identity, identity.position().add(0, 1, 0));
                        InteractionResult r = mc.gameMode.interactAt(mc.player, identity, hitProxy, InteractionHand.MAIN_HAND);
                        if (!r.consumesAction()) {
                            r = mc.gameMode.interact(mc.player, identity, InteractionHand.MAIN_HAND);
                        }
                        CrouchProbe.log("PROXY_CLICK attempt=" + index + " result=" + r);
                    }
                }
                default -> use(mc, true);
            }
        } else if (t == click + 1) {
            use(mc, false);
        } else if (a.mode().endsWith("other") && t > click + 1 && t <= 55 && !otherPressed) {
            pressOther(mc);
        } else if (t == 60) {
            cmd(mc, "state after" + index);
            String now = mc.screen == null ? "none" : mc.screen.getClass().getName();
            String seen = opened;
            boolean carried = dev.otectus.mcamobcompat.integration.carryon.CarryOnState.carryingEntity(mc.player);
            String expect = a.expect();
            if (expect.startsWith("pickup")) {
                String otherwise = expect.substring(expect.indexOf(':') + 1);
                expect = !takes ? otherwise : expect.startsWith("pickup?") ? "carry|" + otherwise : "carry";
            }
            boolean ok = false;
            if (a.mode().endsWith("other")) {
                // The plain click opened MCA's screen; what its Other button opened is what follows it.
                boolean mca = !seen.equals("none") && seen.split("\\+")[0].endsWith("InteractScreen");
                if (expect.equals(NO_BUTTON)) {
                    ok = mca && layoutSeen && !otherPressed && !carried;
                    expect = "*";
                } else {
                    int plus = seen.indexOf('+');
                    seen = plus < 0 ? "none" : seen.substring(plus + 1);
                    if (!(mca && otherPressed)) {
                        expect = "missing-other-button";
                    }
                }
            }
            for (String option : expect.split("\\|")) {
                ok |= option.equals("*") || (option.equals("carry") ? carried && seen.equals("none")
                        : option.equals("none") ? seen.equals("none") && now.equals("none") && !carried
                        : seen.endsWith(option) && !carried);
            }
            boolean hinted = false;
            for (String line : CHAT) {
                hinted |= line.contains("hint");
            }
            ok &= !hinted;
            if (ok) pass++; else fail++;
            CrouchProbe.log("RESULT " + (ok ? "PASS" : "FAIL") + " attempt=" + index + " slot=" + a.slot() + " mode=" + a.mode()
                    + " item=" + a.item() + " expect=" + expect + " close=" + a.close() + " opened=" + seen + " screen=" + now + " carried=" + carried
                    + " layout=" + layoutSeen + " otherPressed=" + otherPressed
                    + " hint=" + hinted + " chat=" + CHAT);
        }
    }

    /**
     * MCA's screen, once its main page is laid out: its Other button, clicked where a player clicks it, through the
     * screen's own mouse handling. MCA lays the page out when the server's answer arrives, a few ticks after the
     * screen opens, and ignores a button pressed within two ticks of the last, so the click waits five.
     */
    private static void pressOther(Minecraft mc) {
        if (mc.screen == null || !mc.screen.getClass().getName().endsWith("InteractScreen")) {
            return;
        }
        for (var child : mc.screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.AbstractWidget widget && widget.visible
                    && widget.getMessage().getContents() instanceof TranslatableContents contents) {
                if (contents.getKey().equals("gui.button.talk") || contents.getKey().equals(OTHER_KEY)) {
                    layoutSeen = true;
                    if (layoutAt < 0) {
                        layoutAt = ticks;
                    }
                }
                if (contents.getKey().equals(OTHER_KEY) && ticks - layoutAt >= 5) {
                    otherPressed = true;
                    double x = widget.getX() + widget.getWidth() / 2.0D;
                    double y = widget.getY() + widget.getHeight() / 2.0D;
                    CrouchProbe.log("OTHER_PRESS attempt=" + index + " label=" + widget.getMessage().getString()
                            + " at=" + (int) x + "," + (int) y + " active=" + widget.active);
                    mc.screen.mouseClicked(x, y, 0);
                    mc.screen.mouseReleased(x, y, 0);
                    return;
                }
            }
        }
    }

    /**
     * Puts a carried actor back down: the player looks at the floor two blocks ahead and right-clicks it, Carry On's
     * own placement. With nothing carried this is a click on the floor, which does nothing.
     */
    private static void place(Minecraft mc, int t) {
        if (t >= 10 && t <= 40 && mc.screen == null) {
            mc.player.lookAt(EntityAnchorArgument.Anchor.EYES, new net.minecraft.world.phys.Vec3(
                    Math.floor(mc.player.getX()) + 0.5, 100.0, Math.floor(mc.player.getZ()) - 1.5));
            mc.player.yRotO = mc.player.getYRot();
            mc.player.xRotO = mc.player.getXRot();
        }
        if (t == 30) {
            boolean carried = dev.otectus.mcamobcompat.integration.carryon.CarryOnState.carryingEntity(mc.player);
            CrouchProbe.log("PLACE attempt=" + index + " carried=" + carried + " hit=" + (mc.hitResult == null ? "null" : mc.hitResult.getType()));
            if (carried) {
                use(mc, true);
            }
        } else if (t == 31) {
            use(mc, false);
        } else if (t == 60) {
            boolean carried = dev.otectus.mcamobcompat.integration.carryon.CarryOnState.carryingEntity(mc.player);
            cmd(mc, "state after" + index);
            CrouchProbe.log("RESULT " + (carried ? "FAIL" : "PASS") + " attempt=" + index + " slot=" + PLAN.get(index).slot()
                    + " mode=place carried=" + carried);
            if (carried) fail++; else pass++;
        }
    }

    @SubscribeEvent
    public static void screenOpening(ScreenEvent.Opening e) {
        if (active() && started && e.getNewScreen() != null && !finished) {
            String name = e.getNewScreen().getClass().getName();
            if (opened.equals("none")) {
                opened = name;
            } else {
                opened = opened + "+" + name;
            }
            CrouchProbe.log("SCREEN_OPENING attempt=" + index + " screen=" + name);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void interactionKey(InputEvent.InteractionKeyMappingTriggered e) {
        if (active() && started && e.isUseItem()) {
            Minecraft mc = Minecraft.getInstance();
            var hit = mc.hitResult instanceof EntityHitResult ehr ? EntityType.getKey(ehr.getEntity().getType())
                    + (ProxyPairs.isClientProxy(ehr.getEntity()) ? "(proxy)" : "") : String.valueOf(mc.hitResult == null ? "null" : mc.hitResult.getType());
            CrouchProbe.log("USE_KEY attempt=" + index + " hit=" + hit + " canceled=" + e.isCanceled()
                    + " shift=" + mc.player.isShiftKeyDown() + " t=" + mc.level.getGameTime());
        }
    }

    @SubscribeEvent
    public static void chat(ClientChatReceivedEvent e) {
        if (!active() || !started) {
            return;
        }
        String text = e.getMessage().getContents() instanceof TranslatableContents tc ? tc.getKey() : e.getMessage().getString();
        if (text.startsWith("CROUCH_TARGET ")) {
            String id = text.substring("CROUCH_TARGET ".length());
            skip = id.equals("none");
            target = skip ? null : java.util.UUID.fromString(id);
            e.setCanceled(true);
            return;
        }
        CHAT.add(text);
        CrouchProbe.log("CHAT attempt=" + index + " system=" + e.isSystem() + " " + text);
    }
}
