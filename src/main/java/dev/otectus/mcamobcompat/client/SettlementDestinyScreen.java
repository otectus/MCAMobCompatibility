package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.destiny.DestinyPackets;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * Fallback citizenship confirmation screen shown ONLY if the server requests explicit faction
 * citizenship confirmation ({@link DestinyPackets.StatusKind#CONFIRM_REQUIRED}) when MCA's own
 * {@code DestinyScreen} is not open (for example, after an intercepted raw native
 * {@code DestinyMessage} or on an unhooked MCA build).
 *
 * <p>During normal gameplay, all settlement selection, citizenship confirmation, and search feedback
 * render directly inside MCA's native {@code DestinyScreen} via {@link DestinyOfferClient}.
 */
public final class SettlementDestinyScreen extends Screen {

    private static final int LINE_HEIGHT = 11;

    private final Screen parent;
    private final DestinyPackets.Offer offer;
    private DestinyPackets.Entry confirmEntry;
    private String confirmFaction;
    private String confirmCost;
    private Component statusBanner;
    private boolean statusIsError;
    private boolean searching;

    public SettlementDestinyScreen(Screen parent, DestinyPackets.Offer offer,
                                   DestinyPackets.Entry confirmEntry,
                                   String confirmFaction, String confirmCost,
                                   Component statusBanner) {
        super(Component.translatable("screen.mcamobcompat.destiny.title"));
        this.parent = parent;
        this.offer = offer;
        this.confirmEntry = confirmEntry;
        this.confirmFaction = confirmFaction != null ? confirmFaction : "";
        this.confirmCost = confirmCost != null ? confirmCost : "";
        this.statusBanner = statusBanner;
    }

    public void onOfferRefreshed() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    public void applyStatus(DestinyPackets.Status status) {
        if (status == null) {
            return;
        }
        switch (status.kind()) {
            case SEARCHING -> {
                this.searching = true;
                this.statusIsError = false;
                this.statusBanner = formatMessage(status.messageKey(), status.args());
            }
            case CONFIRM_REQUIRED -> {
                this.searching = false;
                this.statusIsError = false;
                this.confirmFaction = status.factionName();
                this.confirmCost = status.costSummary();
                this.statusBanner = formatMessage(status.messageKey(), status.args());
            }
            case FAILED_RETRY -> {
                this.searching = false;
                this.statusIsError = true;
                this.statusBanner = formatMessage(status.messageKey(), status.args());
            }
            case COMPLETED, CANCELLED -> {
                this.searching = false;
                if (this.minecraft != null) {
                    this.minecraft.setScreen(null);
                }
                return;
            }
        }
        rebuildButtons();
    }

    @Override
    protected void init() {
        super.init();
        rebuildButtons();
    }

    private void rebuildButtons() {
        this.clearWidgets();
        int centerX = this.width / 2;
        int btnW = Math.max(100, Math.min(148, (this.width - 36) / 2));
        int btnY = computeButtonY();

        Button backBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.confirm.back"),
                        b -> {
                            if (this.minecraft != null && !searching) {
                                this.minecraft.setScreen(parent);
                            }
                        })
                .bounds(centerX - 4 - btnW, btnY, btnW, 20)
                .build();
        backBtn.active = !searching;
        this.addRenderableWidget(backBtn);

        String faction = effectiveFaction();
        Button confirmBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.confirm.join", faction),
                        b -> submitConfirmed(faction))
                .bounds(centerX + 4, btnY, btnW, 20)
                .build();
        confirmBtn.active = !searching && confirmEntry != null;
        this.addRenderableWidget(confirmBtn);
    }

    private void submitConfirmed(String faction) {
        if (offer == null || confirmEntry == null || searching) {
            return;
        }
        this.searching = true;
        this.statusIsError = false;
        this.statusBanner = Component.translatable("message.mcamobcompat.starts.searching",
                DestinyOfferClient.readableEntryName(confirmEntry));
        rebuildButtons();
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), confirmEntry.token(), faction, true, false));
    }

    private String effectiveFaction() {
        if (confirmFaction != null && !confirmFaction.isEmpty()) {
            return confirmFaction;
        }
        return confirmEntry != null ? confirmEntry.factionName() : "";
    }

    private String effectiveCost() {
        if (confirmCost != null && !confirmCost.isEmpty()) {
            return confirmCost;
        }
        return confirmEntry != null ? confirmEntry.costSummary() : "";
    }

    private List<FormattedCharSequence> wrappedBodyLines() {
        int wrapW = Math.max(140, Math.min(300, this.width - 32));
        String faction = effectiveFaction();
        String cost = effectiveCost();
        List<FormattedCharSequence> lines = new ArrayList<>();
        if (confirmEntry != null) {
            lines.addAll(this.font.split(Component.translatable("screen.mcamobcompat.destiny.confirm.destination",
                    DestinyOfferClient.readableEntryName(confirmEntry), confirmEntry.sourceModName()), wrapW));
        }
        lines.addAll(this.font.split(Component.translatable("screen.mcamobcompat.destiny.confirm.allegiance", faction), wrapW));
        lines.addAll(this.font.split(Component.translatable("screen.mcamobcompat.destiny.confirm.ordinary_citizen"), wrapW));
        lines.addAll(this.font.split(Component.translatable("screen.mcamobcompat.destiny.confirm.no_extra_power"), wrapW));
        lines.addAll(this.font.split(Component.translatable("screen.mcamobcompat.destiny.confirm.cost",
                cost.isEmpty() ? I18n.get("screen.mcamobcompat.destiny.confirm.cost_free") : cost), wrapW));
        if (statusBanner != null) {
            lines.addAll(this.font.split(statusBanner, wrapW));
        }
        return lines;
    }

    private int computeButtonY() {
        int bodyH = wrappedBodyLines().size() * LINE_HEIGHT;
        int totalH = 18 + 10 + bodyH + 12 + 20;
        int startY = Math.max(12, (this.height - totalH) / 2);
        return Math.min(this.height - 26, startY + 28 + bodyH + 12);
    }

    private static Component formatMessage(String key, List<String> args) {
        if (key == null || key.isEmpty()) {
            return Component.empty();
        }
        Object[] arr = args == null ? new Object[0] : args.toArray();
        return Component.translatable(key, arr);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xCC12121A);
        int centerX = this.width / 2;
        String faction = effectiveFaction();
        List<FormattedCharSequence> lines = wrappedBodyLines();
        int bodyH = lines.size() * LINE_HEIGHT;
        int totalH = 18 + 10 + bodyH + 12 + 20;
        int startY = Math.max(12, (this.height - totalH) / 2);

        graphics.drawCenteredString(this.font,
                Component.translatable("screen.mcamobcompat.destiny.confirm.title", faction)
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                centerX, startY, 0xFFFFFF);

        int y = startY + 28;
        int statusCount = statusBanner == null ? 0 : this.font.split(statusBanner, Math.max(140, Math.min(300, this.width - 32))).size();
        int statusStart = lines.size() - statusCount;
        for (int i = 0; i < lines.size(); i++) {
            int color = (statusCount > 0 && i >= statusStart)
                    ? (statusIsError ? 0xFF6B6B : 0x80DEEA)
                    : 0xDDDDDD;
            graphics.drawCenteredString(this.font, lines.get(i), centerX, y, color);
            y += LINE_HEIGHT;
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return !searching && parent != null;
    }

    @Override
    public void onClose() {
        if (!searching && this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
