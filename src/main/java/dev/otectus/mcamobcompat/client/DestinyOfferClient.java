package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.destiny.DestinyPackets;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * Client-side state for the active server-authoritative MCA Destiny settlement start offer.
 *
 * <p>Physically client-only; called from {@link dev.otectus.mcamobcompat.network.ProxyPairs} and
 * {@link dev.otectus.mcamobcompat.hook.mixin.McaDestinyClientHook}.
 */
public final class DestinyOfferClient {

    private static volatile DestinyPackets.Offer currentOffer;
    private static volatile DestinyPackets.Status lastStatus;

    private DestinyOfferClient() {
    }

    public static void acceptOffer(DestinyPackets.Offer offer) {
        currentOffer = offer;
        lastStatus = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof SettlementDestinyScreen screen) {
            screen.updateOffer(offer);
        }
    }

    public static void acceptStatus(DestinyPackets.Status status) {
        lastStatus = status;
        if (status == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (status.kind() == DestinyPackets.StatusKind.COMPLETED
                || status.kind() == DestinyPackets.StatusKind.CANCELLED) {
            currentOffer = null;
            McaBinding.clientAllowDestinyClosing();
            if (mc.screen instanceof SettlementDestinyScreen
                    || (mc.screen != null && mc.screen.getClass().getSimpleName().equals("DestinyScreen"))) {
                mc.setScreen(null);
            }
            return;
        }
        if (mc.screen instanceof SettlementDestinyScreen screen) {
            screen.applyStatus(status);
        } else if (status.kind() == DestinyPackets.StatusKind.CONFIRM_REQUIRED && currentOffer != null) {
            SettlementDestinyScreen screen = new SettlementDestinyScreen(mc.screen, currentOffer);
            screen.applyStatus(status);
            mc.setScreen(screen);
        }
    }

    public static DestinyPackets.Offer currentOffer() {
        return currentOffer;
    }

    public static DestinyPackets.Status lastStatus() {
        return lastStatus;
    }

    /**
     * Called at {@code HEAD} of MCA's {@code DestinyScreen#setPage(String)}.
     * When entering the {@code "destiny"} location page with an active server offer that allows
     * teleportation and contains destinations, opens {@link SettlementDestinyScreen} so the player
     * sees all merged modded &amp; native settlements with clear faction citizenship confirmations.
     *
     * @return {@code true} if Mob Compat took over the {@code "destiny"} page
     */
    public static boolean onDestinySetPageHead(Object screenObj, String page) {
        Hooks.called(Hooks.MCA_DESTINY_CLIENT);
        if (!"destiny".equals(page)) {
            return false;
        }
        DestinyPackets.Offer offer = currentOffer;
        if (offer == null || !offer.allowTeleportation() || offer.entries().isEmpty()) {
            return false;
        }
        boolean hasManaged = false;
        for (DestinyPackets.Entry e : offer.entries()) {
            if (!e.nativeOption()) {
                hasManaged = true;
                break;
            }
        }
        if (!hasManaged) {
            return false;
        }
        Screen parent = screenObj instanceof Screen s ? s : Minecraft.getInstance().screen;
        Minecraft.getInstance().setScreen(new SettlementDestinyScreen(parent, offer));
        return true;
    }

    public static void clear() {
        currentOffer = null;
        lastStatus = null;
    }
}
