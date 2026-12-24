package dev.otectus.mcamobcompat.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.destiny.DestinyPackets;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Client-side controller that integrates server-authoritative managed settlement starts directly
 * into MCA Reborn's actual {@code DestinyScreen}.
 *
 * <p>Preserves MCA's native Destiny background, {@code "Where will your journey start?"} header,
 * 3-column × 3-row auto-width paginated grid, optional multi-dimension tabs, global {@code Somewhere}
 * button, and native {@code "story"} sequence for all stock MCA destinations, while seamlessly adding
 * curated/datapack settlements, hover tooltips, in-menu faction citizenship confirmation, and
 * non-pausing cooperative search status feedback.
 *
 * <p>Physically client-only; called from {@link ProxyPairs} and
 * {@link dev.otectus.mcamobcompat.hook.mixin.McaDestinyClientHook}.
 */
public final class DestinyOfferClient {

    static final String PAGE_DESTINY = "destiny";
    static final String PAGE_CONFIRM = "mcamobcompat_confirm";
    static final String PAGE_SEARCHING = "mcamobcompat_searching";

    private static final int CONFIRM_LINE_HEIGHT = 11;
    private static final float TITLE_SCALE = 1.5f;
    private static final float STORY_SCALE = 1.25f;

    private static volatile DestinyPackets.Offer currentOffer;
    private static volatile DestinyPackets.Status lastStatus;
    private static volatile String selectedDimension;
    private static volatile int destinyPage = 0;
    private static volatile boolean searching = false;
    private static volatile DestinyPackets.Entry confirmEntry;
    private static volatile String confirmFactionOverride = "";
    private static volatile String confirmCostOverride = "";
    private static volatile Component statusBanner;
    private static volatile boolean statusIsError = false;

    private static volatile boolean screenMethodsResolved;
    private static volatile Method screenClearWidgets;
    private static volatile Method screenAddRenderableWidget;

    private record ConfirmLine(FormattedCharSequence text, int color) {
    }

    private record ConfirmLayout(
            Component title,
            int titleY,
            List<ConfirmLine> lines,
            int bodyStartY,
            int buttonY,
            int buttonWidth) {
    }

    private DestinyOfferClient() {
    }

    public static void acceptOffer(DestinyPackets.Offer offer) {
        currentOffer = offer;
        lastStatus = null;
        selectedDimension = null;
        destinyPage = 0;
        searching = false;
        confirmEntry = null;
        confirmFactionOverride = "";
        confirmCostOverride = "";
        statusBanner = null;
        statusIsError = false;

        Minecraft mc = Minecraft.getInstance();
        if (McaBinding.isDestinyScreen(mc.screen)) {
            String page = McaBinding.destinyGetPage(mc.screen);
            if (PAGE_DESTINY.equals(page) || PAGE_CONFIRM.equals(page) || PAGE_SEARCHING.equals(page)) {
                McaBinding.destinyInvokeSetPage(mc.screen, PAGE_DESTINY);
            }
        } else if (mc.screen instanceof SettlementDestinyScreen screen) {
            screen.onOfferRefreshed();
        }
    }

    public static void acceptStatus(DestinyPackets.Status status) {
        lastStatus = status;
        if (status == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        switch (status.kind()) {
            case COMPLETED, CANCELLED -> {
                clearSessionState();
                McaBinding.clientAllowDestinyClosing();
                if (mc.screen instanceof SettlementDestinyScreen || McaBinding.isDestinyScreen(mc.screen)) {
                    mc.setScreen(null);
                }
            }
            case SEARCHING -> {
                searching = true;
                statusIsError = false;
                statusBanner = formatMessage(status.messageKey(), status.args());
                if (McaBinding.isDestinyScreen(mc.screen)) {
                    McaBinding.destinyInvokeSetPage(mc.screen, PAGE_SEARCHING);
                } else if (mc.screen instanceof SettlementDestinyScreen screen) {
                    screen.applyStatus(status);
                }
            }
            case CONFIRM_REQUIRED -> {
                searching = false;
                statusIsError = false;
                confirmEntry = findByToken(status.token());
                confirmFactionOverride = status.factionName();
                confirmCostOverride = status.costSummary();
                statusBanner = formatMessage(status.messageKey(), status.args());
                if (McaBinding.isDestinyScreen(mc.screen) && confirmEntry != null) {
                    McaBinding.destinyInvokeSetPage(mc.screen, PAGE_CONFIRM);
                } else if (mc.screen instanceof SettlementDestinyScreen screen) {
                    screen.applyStatus(status);
                } else if (currentOffer != null && confirmEntry != null) {
                    mc.setScreen(new SettlementDestinyScreen(
                            mc.screen, currentOffer, confirmEntry,
                            confirmFactionOverride, confirmCostOverride, statusBanner));
                }
            }
            case FAILED_RETRY -> {
                searching = false;
                confirmEntry = null;
                confirmFactionOverride = "";
                confirmCostOverride = "";
                statusIsError = true;
                statusBanner = formatMessage(status.messageKey(), status.args());
                if (McaBinding.isDestinyScreen(mc.screen)) {
                    McaBinding.destinyInvokeSetPage(mc.screen, PAGE_DESTINY);
                } else if (mc.screen instanceof SettlementDestinyScreen screen) {
                    screen.applyStatus(status);
                }
            }
        }
    }

    public static DestinyPackets.Offer currentOffer() {
        return currentOffer;
    }

    public static DestinyPackets.Status lastStatus() {
        return lastStatus;
    }

    public static boolean isSearching() {
        return searching;
    }

    /**
     * Called at {@code HEAD} of MCA's {@code DestinyScreen#setPage(String)}.
     * Integrates managed settlements directly onto MCA's {@code "destiny"} page, plus our in-menu
     * confirmation ({@code "mcamobcompat_confirm"}) and cooperative search ({@code "mcamobcompat_searching"})
     * views, leaving all other Destiny pages ({@code "general"}, {@code "body"}, {@code "traits"},
     * {@code "story"}) completely untouched.
     *
     * @return {@code true} if Mob Compat populated {@code DestinyScreen} for this page
     */
    public static boolean onDestinySetPageHead(Object screenObj, String page) {
        Hooks.called(Hooks.MCA_DESTINY_CLIENT);
        if (!(screenObj instanceof Screen screen)) {
            return false;
        }
        if (PAGE_CONFIRM.equals(page)) {
            if (confirmEntry == null || currentOffer == null || !ensureScreenWidgetMethods()) {
                return buildDestinyLocationPage(screen);
            }
            return buildConfirmPage(screen);
        }
        if (PAGE_SEARCHING.equals(page)) {
            if (!searching || !ensureScreenWidgetMethods()) {
                return buildDestinyLocationPage(screen);
            }
            return buildSearchingPage(screen);
        }
        if (PAGE_DESTINY.equals(page)) {
            if (searching && ensureScreenWidgetMethods()) {
                // Pressing Escape during an active search routes through DestinyScreen#onClose() -> setPage("destiny").
                // Keep the player on the non-interactive searching view until the server replies.
                return buildSearchingPage(screen);
            }
            return buildDestinyLocationPage(screen);
        }

        // Entering another MCA page ("general", "body", "head", "traits", "story"): clear transient overlay state.
        if (!searching) {
            confirmEntry = null;
            confirmFactionOverride = "";
            confirmCostOverride = "";
            statusBanner = null;
            statusIsError = false;
        }
        return false;
    }

    /**
     * Called at {@code TAIL} of MCA's {@code DestinyScreen#render(GuiGraphics, int, int, float)}.
     * Draws nothing on the standard {@code "destiny"} location page unless an actionable retry/status
     * banner is active; draws MCA-styled centered typography for our in-menu confirmation and
     * searching views.
     */
    public static void onDestinyRenderTail(Object screenObj, GuiGraphics graphics) {
        if (!(screenObj instanceof Screen screen) || graphics == null) {
            return;
        }
        String page = McaBinding.destinyGetPage(screen);
        if (PAGE_DESTINY.equals(page)) {
            if (statusBanner != null) {
                renderDestinyStatusBanner(screen, graphics);
            }
            return;
        }
        if (PAGE_CONFIRM.equals(page) && confirmEntry != null) {
            renderConfirmPage(screen, graphics);
            return;
        }
        if (PAGE_SEARCHING.equals(page)) {
            renderSearchingPage(screen, graphics);
        }
    }

    /**
     * Called at {@code HEAD} of {@code DestinyScreen#shouldDrawEntity()}.
     * Suppresses the VillagerEditorScreen 3D entity preview on our custom confirmation and searching pages.
     */
    public static boolean shouldSuppressEntityDraw(Object screenObj) {
        String page = McaBinding.destinyGetPage(screenObj);
        return PAGE_CONFIRM.equals(page) || PAGE_SEARCHING.equals(page);
    }

    /**
     * Called at {@code HEAD} of {@code DestinyScreen#isPauseScreen()}.
     * Temporarily disables single-player pause ONLY while a cooperative server search is in flight so
     * the integrated server's tick loop can advance {@code SettlementLocator.tick(server)}.
     */
    public static boolean shouldDisablePause(Object screenObj) {
        return searching && McaBinding.isDestinyScreen(screenObj);
    }

    public static void clear() {
        clearSessionState();
        lastStatus = null;
    }

    private static void clearSessionState() {
        currentOffer = null;
        selectedDimension = null;
        destinyPage = 0;
        searching = false;
        confirmEntry = null;
        confirmFactionOverride = "";
        confirmCostOverride = "";
        statusBanner = null;
        statusIsError = false;
    }

    // ---------------------------------------------------------------- Page builders

    private static boolean buildDestinyLocationPage(Screen screen) {
        if (!shouldIntegrateDestinyPage(screen) || !ensureScreenWidgetMethods()) {
            return false;
        }
        DestinyPackets.Offer offer = currentOffer;
        confirmEntry = null;
        confirmFactionOverride = "";
        confirmCostOverride = "";

        if (!McaBinding.destinySetPageField(screen, PAGE_DESTINY)) {
            return false;
        }
        if (!invokeClearWidgets(screen)) {
            return false;
        }

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        boolean showSourceMod = ConfigAccess.bool(McaMobCompatConfig.CLIENT.settlementStartsShowSourceMod, true);

        DestinyMenuLayout.PartitionedEntries partitioned = DestinyMenuLayout.partition(offer.entries());
        List<String> dimensions = partitioned.dimensions();
        boolean hasDimensions = !dimensions.isEmpty();
        boolean hasDimSelector = partitioned.hasDimensionSelector();
        boolean hasPagination = false;

        if (hasDimensions) {
            String playerDim = mc.level != null ? mc.level.dimension().location().toString() : null;
            String activeDim = DestinyMenuLayout.resolveSelectedDimension(selectedDimension, playerDim, dimensions);
            if (!activeDim.equals(selectedDimension)) {
                selectedDimension = activeDim;
                destinyPage = 0;
            }

            if (hasDimSelector) {
                for (DestinyMenuLayout.PlacedDimensionTab tab :
                        DestinyMenuLayout.placeDimensionTabs(dimensions, activeDim, screen.width, screen.height)) {
                    Button tabBtn = Button.builder(dimensionDisplayName(tab.dimensionId()), b -> {
                                if (!tab.dimensionId().equals(selectedDimension)) {
                                    selectedDimension = tab.dimensionId();
                                    destinyPage = 0;
                                    McaBinding.destinyInvokeSetPage(screen, PAGE_DESTINY);
                                }
                            })
                            .bounds(tab.x(), tab.y(), tab.width(), tab.height())
                            .build();
                    tabBtn.active = !tab.selected();
                    invokeAddRenderableWidget(screen, tabBtn);
                }
            }

            List<DestinyPackets.Entry> dimEntries = partitioned.byDimension().getOrDefault(activeDim, List.of());
            List<List<DestinyMenuLayout.ButtonSpec>> allRows = DestinyMenuLayout.wrapRows(
                    dimEntries,
                    DestinyMenuLayout.DESTINY_COLUMNS,
                    screen.width,
                    DestinyOfferClient::readableEntryName,
                    font::width,
                    font::plainSubstrByWidth);
            int totalPages = DestinyMenuLayout.pageCount(allRows.size());
            destinyPage = DestinyMenuLayout.clampPage(destinyPage, allRows.size());
            hasPagination = totalPages > 1;

            int gridBaseY = DestinyMenuLayout.gridBaseY(screen.height, hasDimSelector);
            List<List<DestinyMenuLayout.ButtonSpec>> pageRows = DestinyMenuLayout.rowsForPage(allRows, destinyPage);
            for (DestinyMenuLayout.PlacedButton placed : DestinyMenuLayout.placeGrid(pageRows, screen.width, gridBaseY)) {
                addDestinationButton(screen, placed, showSourceMod);
            }

            if (hasPagination) {
                int pagY = DestinyMenuLayout.paginationY(screen.height, hasDimSelector);
                addPaginationControls(screen, pagY, totalPages);
            }
        }

        if (!partitioned.globalEntries().isEmpty()) {
            int globalY = DestinyMenuLayout.globalRowY(screen.height, hasDimensions, hasDimSelector, hasPagination);
            List<List<DestinyMenuLayout.ButtonSpec>> globalRows = DestinyMenuLayout.wrapRows(
                    partitioned.globalEntries(),
                    Integer.MAX_VALUE,
                    screen.width,
                    DestinyOfferClient::readableEntryName,
                    font::width,
                    font::plainSubstrByWidth);
            for (DestinyMenuLayout.PlacedButton placed :
                    DestinyMenuLayout.placeGlobalRows(globalRows, screen.width, globalY)) {
                addDestinationButton(screen, placed, showSourceMod);
            }
        }

        return true;
    }

    private static void addDestinationButton(Screen screen, DestinyMenuLayout.PlacedButton placed,
                                             boolean showSourceMod) {
        DestinyMenuLayout.ButtonSpec spec = placed.spec();
        DestinyPackets.Entry entry = spec.entry();
        Button btn = Button.builder(Component.literal(spec.displayLabel()), b -> onEntryClicked(screen, entry))
                .bounds(placed.x(), placed.y(), placed.width(), placed.height())
                .build();
        btn.active = !searching && entry.eligibility() != DestinyPackets.Eligibility.UNAVAILABLE;
        Component tooltip = buildEntryTooltip(entry, spec, showSourceMod);
        if (tooltip != null) {
            btn.setTooltip(Tooltip.create(tooltip));
        }
        invokeAddRenderableWidget(screen, btn);
    }

    private static void addPaginationControls(Screen screen, int y, int totalPages) {
        int centerX = screen.width / 2;

        Button prevBtn = Button.builder(Component.literal("<"), b -> {
                    if (destinyPage > 0) {
                        destinyPage--;
                        McaBinding.destinyInvokeSetPage(screen, PAGE_DESTINY);
                    }
                })
                .bounds(centerX - 68, y, 40, DestinyMenuLayout.BUTTON_HEIGHT)
                .build();
        prevBtn.active = destinyPage > 0;
        invokeAddRenderableWidget(screen, prevBtn);

        Button indicator = Button.builder(
                        Component.literal((destinyPage + 1) + "/" + totalPages),
                        b -> {})
                .bounds(centerX - 24, y, 48, DestinyMenuLayout.BUTTON_HEIGHT)
                .build();
        indicator.active = false;
        invokeAddRenderableWidget(screen, indicator);

        Button nextBtn = Button.builder(Component.literal(">"), b -> {
                    if (destinyPage + 1 < totalPages) {
                        destinyPage++;
                        McaBinding.destinyInvokeSetPage(screen, PAGE_DESTINY);
                    }
                })
                .bounds(centerX + 28, y, 40, DestinyMenuLayout.BUTTON_HEIGHT)
                .build();
        nextBtn.active = destinyPage + 1 < totalPages;
        invokeAddRenderableWidget(screen, nextBtn);
    }

    private static boolean buildConfirmPage(Screen screen) {
        if (!McaBinding.destinySetPageField(screen, PAGE_CONFIRM)) {
            return false;
        }
        if (!invokeClearWidgets(screen)) {
            return false;
        }
        ConfirmLayout layout = computeConfirmLayout(screen, Minecraft.getInstance().font);
        int centerX = screen.width / 2;
        int btnW = layout.buttonWidth();
        int gap = 8;

        Button backBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.confirm.back"),
                        b -> {
                            confirmEntry = null;
                            confirmFactionOverride = "";
                            confirmCostOverride = "";
                            statusBanner = null;
                            statusIsError = false;
                            McaBinding.destinyInvokeSetPage(screen, PAGE_DESTINY);
                        })
                .bounds(centerX - gap / 2 - btnW, layout.buttonY(), btnW, DestinyMenuLayout.BUTTON_HEIGHT)
                .build();
        backBtn.active = !searching;
        invokeAddRenderableWidget(screen, backBtn);

        String faction = effectiveConfirmFaction();
        Button confirmBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.confirm.join", faction),
                        b -> submitConfirmed(screen, confirmEntry, faction))
                .bounds(centerX + gap / 2, layout.buttonY(), btnW, DestinyMenuLayout.BUTTON_HEIGHT)
                .build();
        confirmBtn.active = !searching;
        invokeAddRenderableWidget(screen, confirmBtn);
        return true;
    }

    private static boolean buildSearchingPage(Screen screen) {
        if (!McaBinding.destinySetPageField(screen, PAGE_SEARCHING)) {
            return false;
        }
        return invokeClearWidgets(screen);
    }

    // ---------------------------------------------------------------- Rendering

    private static void renderDestinyStatusBanner(Screen screen, GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        int wrapW = Math.max(120, Math.min(360, screen.width - 24));
        List<FormattedCharSequence> lines = font.split(statusBanner, wrapW);
        if (lines.isEmpty()) {
            return;
        }
        int lineH = 10;
        int bottomY = screen.height / 2 - 56;
        int startY = Math.max(8, bottomY - lines.size() * lineH);
        int color = statusIsError ? 0xFF6B6B : 0x80DEEA;
        int centerX = screen.width / 2;
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawCenteredString(font, lines.get(i), centerX, startY + i * lineH, color);
        }
    }

    private static void renderConfirmPage(Screen screen, GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        ConfirmLayout layout = computeConfirmLayout(screen, font);
        int centerX = screen.width / 2;

        drawScaledCenteredText(graphics, font, layout.title(), centerX, layout.titleY(), TITLE_SCALE, 0xFFFFFF);
        int y = layout.bodyStartY();
        for (ConfirmLine line : layout.lines()) {
            graphics.drawCenteredString(font, line.text(), centerX, y, line.color());
            y += CONFIRM_LINE_HEIGHT;
        }
    }

    private static void renderSearchingPage(Screen screen, GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        Component msg = statusBanner != null
                ? statusBanner
                : Component.translatable("message.mcamobcompat.starts.already_searching");
        int wrapW = Math.max(120, Math.min(256, (int) ((screen.width - 32) / STORY_SCALE)));
        List<FormattedCharSequence> lines = font.split(msg, wrapW);
        int linePitch = 15;
        int y = (int) (screen.height / 2.0 - 12.0 - (lines.size() * linePitch) / 2.0);
        int centerX = screen.width / 2;
        for (FormattedCharSequence line : lines) {
            drawScaledCenteredText(graphics, font, line, centerX, y, STORY_SCALE, 0xFFFFFF);
            y += linePitch;
        }
    }

    private static ConfirmLayout computeConfirmLayout(Screen screen, Font font) {
        String faction = effectiveConfirmFaction();
        String cost = (confirmCostOverride != null && !confirmCostOverride.isEmpty())
                ? confirmCostOverride
                : (confirmEntry != null ? confirmEntry.costSummary() : "");
        Component title = Component.translatable("screen.mcamobcompat.destiny.confirm.title", faction)
                .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);

        int wrapW = Math.max(140, Math.min(300, screen.width - 32));
        List<ConfirmLine> lines = new ArrayList<>();
        if (confirmEntry != null) {
            appendWrapped(lines, font, Component.translatable("screen.mcamobcompat.destiny.confirm.destination",
                    readableEntryName(confirmEntry), confirmEntry.sourceModName()), wrapW, 0xDDDDDD);
        }
        appendWrapped(lines, font, Component.translatable("screen.mcamobcompat.destiny.confirm.allegiance", faction),
                wrapW, 0xA8E6CF);
        appendWrapped(lines, font, Component.translatable("screen.mcamobcompat.destiny.confirm.ordinary_citizen"),
                wrapW, 0xCCCCCC);
        appendWrapped(lines, font, Component.translatable("screen.mcamobcompat.destiny.confirm.no_extra_power"),
                wrapW, 0xCCCCCC);
        appendWrapped(lines, font, Component.translatable("screen.mcamobcompat.destiny.confirm.cost",
                cost.isEmpty() ? I18n.get("screen.mcamobcompat.destiny.confirm.cost_free") : cost), wrapW, 0xFFE082);
        if (statusBanner != null) {
            appendWrapped(lines, font, statusBanner, wrapW, statusIsError ? 0xFF6B6B : 0x80DEEA);
        }

        int titleH = 18;
        int titleGap = 10;
        int bodyH = lines.size() * CONFIRM_LINE_HEIGHT;
        int buttonGap = 12;
        int totalH = titleH + titleGap + bodyH + buttonGap + DestinyMenuLayout.BUTTON_HEIGHT;
        int startY = Math.max(12, (screen.height - totalH) / 2);
        int bodyStartY = startY + titleH + titleGap;
        int buttonY = Math.min(screen.height - DestinyMenuLayout.BUTTON_HEIGHT - 6, bodyStartY + bodyH + buttonGap);
        int buttonWidth = Math.max(100, Math.min(148, (screen.width - 36) / 2));

        return new ConfirmLayout(title, startY, List.copyOf(lines), bodyStartY, buttonY, buttonWidth);
    }

    private static void appendWrapped(List<ConfirmLine> out, Font font, Component comp, int wrapW, int color) {
        for (FormattedCharSequence seq : font.split(comp, wrapW)) {
            out.add(new ConfirmLine(seq, color));
        }
    }

    private static void drawScaledCenteredText(GuiGraphics graphics, Font font, Component text,
                                               int x, int y, float scale, int color) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.scale(scale, scale, scale);
        graphics.drawCenteredString(font, text, (int) (x / scale), (int) (y / scale), color);
        pose.popPose();
    }

    private static void drawScaledCenteredText(GuiGraphics graphics, Font font, FormattedCharSequence text,
                                               int x, int y, float scale, int color) {
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.scale(scale, scale, scale);
        graphics.drawCenteredString(font, text, (int) (x / scale), (int) (y / scale), color);
        pose.popPose();
    }

    // ---------------------------------------------------------------- Selection actions

    private static void onEntryClicked(Screen screen, DestinyPackets.Entry entry) {
        if (searching || currentOffer == null || entry == null) {
            return;
        }
        // Unmanaged native MCA options run through MCA's own selectStory(...) -> native "story" page!
        if (entry.nativeOption()) {
            statusBanner = null;
            statusIsError = false;
            if (McaBinding.destinySelectNativeStory(screen, entry.structureId(), entry.dimensionId())) {
                return;
            }
            // Graceful fallback if selectStory reflection was unavailable on an unknown MCA build.
            if ("somewhere".equalsIgnoreCase(entry.structureId())) {
                submitCancelOrSkip(screen);
                return;
            }
            submitDirect(screen, entry);
            return;
        }
        if (entry.eligibility() == DestinyPackets.Eligibility.CONFIRM_CITIZENSHIP || entry.grantsCitizenship()) {
            confirmEntry = entry;
            confirmFactionOverride = entry.factionName();
            confirmCostOverride = entry.costSummary();
            statusBanner = null;
            statusIsError = false;
            McaBinding.destinyInvokeSetPage(screen, PAGE_CONFIRM);
            return;
        }
        submitDirect(screen, entry);
    }

    private static void submitDirect(Screen screen, DestinyPackets.Entry entry) {
        DestinyPackets.Offer offer = currentOffer;
        if (offer == null || entry == null) {
            return;
        }
        searching = true;
        statusIsError = false;
        statusBanner = Component.translatable("message.mcamobcompat.starts.searching", readableEntryName(entry));
        McaBinding.destinyInvokeSetPage(screen, PAGE_SEARCHING);
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), entry.token(), "", false, false));
    }

    private static void submitConfirmed(Screen screen, DestinyPackets.Entry entry, String faction) {
        DestinyPackets.Offer offer = currentOffer;
        if (offer == null || entry == null) {
            return;
        }
        searching = true;
        statusIsError = false;
        statusBanner = Component.translatable("message.mcamobcompat.starts.searching", readableEntryName(entry));
        McaBinding.destinyInvokeSetPage(screen, PAGE_SEARCHING);
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), entry.token(), faction, true, false));
    }

    private static void submitCancelOrSkip(Screen screen) {
        DestinyPackets.Offer offer = currentOffer;
        if (offer == null) {
            return;
        }
        searching = true;
        statusIsError = false;
        statusBanner = Component.translatable("message.mcamobcompat.starts.cancelled");
        McaBinding.destinyInvokeSetPage(screen, PAGE_SEARCHING);
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), "", "", false, true));
    }

    // ---------------------------------------------------------------- Offer eligibility & labels

    private static boolean shouldIntegrateDestinyPage(Screen screen) {
        if (!McaBinding.destinyAllowTeleportation(screen)) {
            return false;
        }
        DestinyPackets.Offer offer = currentOffer;
        if (offer == null || !offer.allowTeleportation() || offer.entries().isEmpty()) {
            return false;
        }
        for (DestinyPackets.Entry e : offer.entries()) {
            if (!e.nativeOption()) {
                return true;
            }
        }
        // Also integrate in PROTECT_EXISTING mode if the server excluded a blocked stock/auto-discovered site.
        Set<String> stockKeys = McaBinding.clientDestinyLocationKeys();
        if (!stockKeys.isEmpty()) {
            Set<String> offeredKeys = new java.util.HashSet<>(offer.entries().size());
            for (DestinyPackets.Entry e : offer.entries()) {
                offeredKeys.add((e.dimensionId() == null ? "" : e.dimensionId().trim()) + "|" + e.structureId());
            }
            for (String stockKey : stockKeys) {
                if (!offeredKeys.contains(stockKey)) {
                    return true;
                }
            }
        }
        return false;
    }

    static String readableEntryName(DestinyPackets.Entry entry) {
        if (entry == null) {
            return "";
        }
        if (entry.labelKey() != null && !entry.labelKey().isEmpty() && I18n.exists(entry.labelKey())) {
            return I18n.get(entry.labelKey());
        }
        return (entry.labelFallback() != null && !entry.labelFallback().isEmpty())
                ? entry.labelFallback()
                : entry.structureId();
    }

    private static Component buildEntryTooltip(DestinyPackets.Entry entry, DestinyMenuLayout.ButtonSpec spec,
                                               boolean showSourceMod) {
        List<Component> lines = new ArrayList<>();
        if (spec.truncated()) {
            lines.add(Component.literal(spec.fullLabel()).withStyle(ChatFormatting.WHITE));
        }
        boolean nonVanilla = entry.sourceModId() != null
                && !entry.sourceModId().isBlank()
                && !"minecraft".equalsIgnoreCase(entry.sourceModId());
        if (showSourceMod && nonVanilla && entry.sourceModName() != null && !entry.sourceModName().isEmpty()) {
            lines.add(Component.literal(entry.sourceModName())
                    .withStyle(spec.truncated() ? ChatFormatting.GRAY : ChatFormatting.WHITE));
        }
        if (entry.eligibility() == DestinyPackets.Eligibility.UNAVAILABLE
                && entry.unavailableReasonKey() != null && !entry.unavailableReasonKey().isEmpty()) {
            lines.add(Component.translatable(entry.unavailableReasonKey(), entry.factionName())
                    .withStyle(ChatFormatting.RED));
        } else if (entry.grantsCitizenship() && entry.factionName() != null && !entry.factionName().isEmpty()) {
            lines.add(Component.translatable("screen.mcamobcompat.destiny.tooltip.citizenship", entry.factionName())
                    .withStyle(ChatFormatting.GOLD));
        } else if (!entry.nativeOption() && entry.arrivalHintKey() != null && !entry.arrivalHintKey().isEmpty()) {
            lines.add(Component.translatable(entry.arrivalHintKey()).withStyle(ChatFormatting.GRAY));
        }

        if (lines.isEmpty()) {
            return null;
        }
        MutableComponent combined = lines.get(0).copy();
        for (int i = 1; i < lines.size(); i++) {
            combined.append(Component.literal("\n")).append(lines.get(i));
        }
        return combined;
    }

    private static Component dimensionDisplayName(String dimensionId) {
        ResourceLocation loc = ResourceLocation.tryParse(dimensionId);
        if (loc == null) {
            return Component.literal(dimensionId);
        }
        String key = "dimension." + loc.getNamespace() + "." + loc.getPath();
        return Component.translatableWithFallback(key, prettifyDimensionPath(loc.getPath()));
    }

    private static String prettifyDimensionPath(String path) {
        String[] parts = path.split("[_\\-/]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.length() == 0 ? path : sb.toString();
    }

    private static DestinyPackets.Entry findByToken(String token) {
        DestinyPackets.Offer offer = currentOffer;
        if (offer == null || token == null) {
            return null;
        }
        for (DestinyPackets.Entry e : offer.entries()) {
            if (token.equals(e.token())) {
                return e;
            }
        }
        return null;
    }

    private static String effectiveConfirmFaction() {
        if (confirmFactionOverride != null && !confirmFactionOverride.isEmpty()) {
            return confirmFactionOverride;
        }
        return confirmEntry == null ? "" : confirmEntry.factionName();
    }

    private static Component formatMessage(String key, List<String> args) {
        if (key == null || key.isEmpty()) {
            return Component.empty();
        }
        Object[] arr = args == null ? new Object[0] : args.toArray();
        return Component.translatable(key, arr);
    }

    // ---------------------------------------------------------------- Screen widget reflection (vanilla Screen)

    private static boolean ensureScreenWidgetMethods() {
        if (screenMethodsResolved) {
            return screenClearWidgets != null && screenAddRenderableWidget != null;
        }
        synchronized (DestinyOfferClient.class) {
            if (screenMethodsResolved) {
                return screenClearWidgets != null && screenAddRenderableWidget != null;
            }
            screenClearWidgets = findScreenMethod(new String[]{"clearWidgets", "m_169413_"});
            screenAddRenderableWidget = findScreenMethod(
                    new String[]{"addRenderableWidget", "m_142416_"}, GuiEventListener.class);
            screenMethodsResolved = true;
            if (screenClearWidgets == null || screenAddRenderableWidget == null) {
                McaMobCompat.LOGGER.warn("[SettlementStarts] Could not resolve Screen widget methods; "
                        + "leaving stock MCA DestinyScreen active.");
            }
            return screenClearWidgets != null && screenAddRenderableWidget != null;
        }
    }

    private static Method findScreenMethod(String[] names, Class<?>... params) {
        for (String name : names) {
            try {
                Method m = Screen.class.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static boolean invokeClearWidgets(Screen screen) {
        try {
            screenClearWidgets.invoke(screen);
            screen.setFocused(null);
            return true;
        } catch (Throwable t) {
            McaMobCompat.LOGGER.warn("[SettlementStarts] Failed to clear DestinyScreen widgets", t);
            return false;
        }
    }

    private static void invokeAddRenderableWidget(Screen screen, Button button) {
        try {
            screenAddRenderableWidget.invoke(screen, button);
        } catch (Throwable t) {
            McaMobCompat.LOGGER.warn("[SettlementStarts] Failed to add DestinyScreen widget", t);
        }
    }
}
