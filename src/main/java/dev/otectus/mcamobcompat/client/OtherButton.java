package dev.otectus.mcamobcompat.client;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;

import java.util.Arrays;
import java.util.Optional;

/**
 * MCA's Other button: one more of MCA's own buttons on the main page of a bridged person whose actor has native
 * controls ({@link NativeCharacterAdapter#hasNativeInterface(Mob)}). MCA labels it from its identifier, the
 * translation key {@value #KEY}, and on press sends MCA's own command {@value #COMMAND} -- the identifier without
 * MCA's {@code gui.button.} prefix -- which the server's command hook turns into the actor's native controls
 * ({@code character.CharacterCommandRouter}).
 *
 * <p>The button is MCA's own type, built the way MCA builds its layouts: the bottom button of the page is copied
 * through Gson, so it keeps MCA's column, size and alignment, and placed one row below it, with no constraint, so it
 * always shows. The type is the layout array's own component type; no MCA type is named. Any failure retires the
 * button for the session, with one warning: MCA's screen is left exactly as MCA built it.
 */
public final class OtherButton {

    /** The button's identifier, which MCA also uses as its label's translation key. */
    public static final String KEY = "gui.button.mcamobcompat_other";

    /** The command MCA sends for it: the identifier without {@code gui.button.}. */
    public static final String COMMAND = CharacterCommandRouter.OTHER;

    /** MCA's main page, the one its villager screen opens on. */
    private static final String MAIN = "main";

    private static final Gson GSON = new Gson();

    private static volatile boolean retired;

    private OtherButton() {
    }

    /**
     * MCA's layout {@code key}, as MCA built it, with the Other button added when the screen open is MCA's screen of a
     * bridged person whose actor has native controls; null to leave MCA's layout as it is.
     */
    public static Optional<?> extend(String key, Optional<?> layout) {
        if (retired || !MAIN.equals(key) || layout == null || layout.isEmpty()
                || !(layout.get() instanceof Object[] buttons) || buttons.length == 0) {
            return null;
        }
        Mob actor = actorOnScreen();
        if (actor == null) {
            return null;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        if (adapter == null || !adapter.hasNativeInterface(actor)) {
            return null;
        }
        Hooks.called(Hooks.MCA_OTHER_BUTTON);
        try {
            Class<?> type = buttons.getClass().getComponentType();
            JsonObject bottom = null;
            int bottomY = Integer.MIN_VALUE;
            for (Object button : buttons) {
                if (button == null) {
                    continue;
                }
                JsonObject tree = GSON.toJsonTree(button).getAsJsonObject();
                if (KEY.equals(string(tree, "identifier"))) {
                    return null; // already there
                }
                int y = integer(tree, "y") + integer(tree, "row") * 21;
                if (y >= bottomY) {
                    bottomY = y;
                    bottom = tree;
                }
            }
            if (bottom == null) {
                return null;
            }
            JsonObject other = bottom.deepCopy();
            other.addProperty("identifier", KEY);
            other.addProperty("row", integer(bottom, "row") + 1);
            other.addProperty("notifyServer", true);
            other.addProperty("targetServer", false);
            other.addProperty("constraints", "");
            other.addProperty("hideOnFail", false);
            other.addProperty("isInteraction", false);
            Object button = GSON.fromJson(other, type);
            Object[] extended = Arrays.copyOf(buttons, buttons.length + 1);
            extended[buttons.length] = button;
            return Optional.of(extended);
        } catch (RuntimeException | LinkageError failure) {
            retired = true;
            McaMobCompat.LOGGER.warn("MCA's screen layout could not take the Other button; it is off for this "
                    + "session (/mcamobcompat character controls still opens a character's native controls).", failure);
            return null;
        }
    }

    /** The actor of the person whose MCA screen is open, or null when the screen is not one of a bridged person. */
    private static Mob actorOnScreen() {
        Entity target = McaBinding.interactScreenVillager(Minecraft.getInstance().screen).orElse(null);
        if (!(target instanceof Villager villager)
                || !(GuardProxy.isProxy(villager) || ProxyPairs.isClientProxy(villager))) {
            return null;
        }
        Mob actor = ProxyPairs.clientGuardOf(villager);
        if (actor == null) {
            actor = GuardProxy.nearbyGuardOf(villager);
        }
        return actor == null || !actor.isAlive() ? null : actor;
    }

    private static String string(JsonObject tree, String name) {
        JsonElement value = tree.get(name);
        return value == null || !value.isJsonPrimitive() ? null : value.getAsString();
    }

    private static int integer(JsonObject tree, String name) {
        JsonElement value = tree.get(name);
        return value == null || !value.isJsonPrimitive() ? 0 : value.getAsInt();
    }
}
