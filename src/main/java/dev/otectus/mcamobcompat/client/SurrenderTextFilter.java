package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Optionally suppresses automatic unsolicited action-bar surrender notices when
 * {@code [surrender] showSurrenderText = false} on this client, while preserving intentional
 * click help, redemption feedback, and unrelated HUD/action-bar messages.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SurrenderTextFilter {

    /** Key used exclusively for unsolicited automatic surrender notices. */
    public static final String AUTO_HINT_KEY = "message.mcamobcompat.surrender.hint";

    private SurrenderTextFilter() {
    }

    @SubscribeEvent
    public static void onSystemChat(ClientChatReceivedEvent.System event) {
        boolean show = ConfigAccess.bool(McaMobCompatConfig.CLIENT.showSurrenderText, true);
        if (shouldSuppress(show, event.isOverlay(), event.getMessage())) {
            event.setCanceled(true);
        }
    }

    /** Pure decision helper for unit tests. */
    public static boolean shouldSuppress(boolean showSurrenderText, boolean overlay, Component message) {
        return !showSurrenderText && overlay && isAutomaticSurrenderNotice(message);
    }

    /** True only when {@code message} carries the automatic surrender overlay translation key. */
    public static boolean isAutomaticSurrenderNotice(Component message) {
        if (message == null) {
            return false;
        }
        if (message.getContents() instanceof TranslatableContents tc) {
            if (AUTO_HINT_KEY.equals(tc.getKey())) {
                return true;
            }
            for (Object arg : tc.getArgs()) {
                if (arg instanceof Component child && isAutomaticSurrenderNotice(child)) {
                    return true;
                }
            }
        }
        for (Component sibling : message.getSiblings()) {
            if (isAutomaticSurrenderNotice(sibling)) {
                return true;
            }
        }
        return false;
    }
}
