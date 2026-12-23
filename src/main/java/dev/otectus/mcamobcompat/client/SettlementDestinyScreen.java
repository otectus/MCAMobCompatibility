package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.destiny.DestinyPackets;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Integrated Destiny settlement-selection screen for MCA: Mob Compat.
 *
 * <p>Preserves Destiny's Back/Continue flow, supports mod grouping, search and pagination, labels each
 * destination with its providing mod, and shows an explicit citizenship confirmation step before any
 * faction start is submitted. Never closes silently on Escape and never triggers a second teleport.
 */
public final class SettlementDestinyScreen extends Screen {

    private static final int PAGE_SIZE = 7;

    private final Screen parent;
    private DestinyPackets.Offer offer;
    private final List<String> groups = new ArrayList<>();
    private final Map<String, String> groupLabels = new LinkedHashMap<>();

    private int groupIndex = 0;
    private String searchQuery = "";
    private int page = 0;

    private EditBox searchBox;
    private boolean searching = false;
    private DestinyPackets.Entry confirmEntry = null;
    private String confirmFactionOverride = "";
    private String confirmCostOverride = "";
    private Component statusBanner = null;
    private boolean statusIsError = false;

    public SettlementDestinyScreen(Screen parent, DestinyPackets.Offer offer) {
        super(Component.translatable("screen.mcamobcompat.destiny.title"));
        this.parent = parent;
        this.offer = offer;
        rebuildGroups();
    }

    public void updateOffer(DestinyPackets.Offer newOffer) {
        this.offer = newOffer;
        this.searching = false;
        this.confirmEntry = null;
        this.confirmFactionOverride = "";
        this.confirmCostOverride = "";
        this.page = 0;
        rebuildGroups();
        if (this.minecraft != null) {
            this.init(this.minecraft, this.width, this.height);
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
                this.statusBanner = formatMessage(status.messageKey(), status.args());
                this.confirmEntry = findByToken(status.token());
                this.confirmFactionOverride = status.factionName();
                this.confirmCostOverride = status.costSummary();
            }
            case FAILED_RETRY -> {
                this.searching = false;
                this.confirmEntry = null;
                this.confirmFactionOverride = "";
                this.confirmCostOverride = "";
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
        rebuildDestinyWidgets();
    }

    private void rebuildGroups() {
        groups.clear();
        groupLabels.clear();
        groups.add("all");
        groupLabels.put("all", I18n.get("screen.mcamobcompat.destiny.group.all"));
        if (offer != null) {
            for (DestinyPackets.Entry e : offer.entries()) {
                String key = e.sourceModId().isEmpty() ? e.group() : e.sourceModId();
                if (!groupLabels.containsKey(key)) {
                    groups.add(key);
                    groupLabels.put(key, e.sourceModName().isEmpty() ? key : e.sourceModName());
                }
            }
        }
        if (groupIndex >= groups.size()) {
            groupIndex = 0;
        }
    }

    @Override
    protected void init() {
        super.init();
        rebuildDestinyWidgets();
    }

    private void rebuildDestinyWidgets() {
        this.clearWidgets();
        int centerX = this.width / 2;

        if (confirmEntry != null) {
            buildConfirmView(centerX);
            return;
        }

        int panelW = Math.min(340, this.width - 24);
        int left = centerX - panelW / 2;
        int topY = 34;

        // Mod group filter button + Search box
        int filterW = Math.min(138, panelW / 2 - 4);
        String activeGroup = groups.isEmpty() ? "all" : groups.get(groupIndex);
        String groupName = groupLabels.getOrDefault(activeGroup, activeGroup);
        Button groupBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.filter", groupName),
                        btn -> {
                            if (!groups.isEmpty()) {
                                groupIndex = (groupIndex + 1) % groups.size();
                                page = 0;
                                rebuildDestinyWidgets();
                            }
                        })
                .bounds(left, topY, filterW, 20)
                .build();
        groupBtn.active = !searching && groups.size() > 1;
        this.addRenderableWidget(groupBtn);

        int searchX = left + filterW + 6;
        int searchW = panelW - filterW - 6;
        searchBox = new EditBox(this.font, searchX, topY + 1, searchW, 18,
                Component.translatable("screen.mcamobcompat.destiny.search"));
        searchBox.setMaxLength(48);
        searchBox.setValue(searchQuery);
        searchBox.setEditable(!searching);
        searchBox.setResponder(text -> {
            if (!text.equals(searchQuery)) {
                searchQuery = text;
                page = 0;
                rebuildListWidgetsOnly();
            }
        });
        this.addRenderableWidget(searchBox);

        List<DestinyPackets.Entry> filtered = filteredEntries();
        int totalPages = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (page >= totalPages) {
            page = totalPages - 1;
        }
        int start = page * PAGE_SIZE;
        int end = Math.min(filtered.size(), start + PAGE_SIZE);
        int rowY = topY + 28;
        int rowH = 22;
        boolean showSourceMod = ConfigAccess.bool(McaMobCompatConfig.CLIENT.settlementStartsShowSourceMod, true);

        for (int i = start; i < end; i++) {
            DestinyPackets.Entry entry = filtered.get(i);
            MutableComponent label = buildEntryLabel(entry, showSourceMod);
            Button btn = Button.builder(label, b -> onEntryClicked(entry))
                    .bounds(left, rowY, panelW, 20)
                    .build();
            btn.active = !searching && entry.eligibility() != DestinyPackets.Eligibility.UNAVAILABLE;
            btn.setTooltip(Tooltip.create(buildEntryTooltip(entry)));
            this.addRenderableWidget(btn);
            rowY += rowH;
        }

        // Bottom navigation bar: Back | Prev | Next | Stay Here
        int bottomY = Math.max(rowY + 8, this.height - 30);
        int navW = Math.min(80, (panelW - 18) / 4);
        Button backBtn = Button.builder(Component.translatable("gui.back"), b -> {
            if (this.minecraft != null && !searching) {
                this.minecraft.setScreen(parent);
            }
        }).bounds(left, bottomY, navW, 20).build();
        backBtn.active = !searching && parent != null;
        this.addRenderableWidget(backBtn);

        Button prevBtn = Button.builder(Component.literal("<"), b -> {
            if (page > 0) {
                page--;
                rebuildDestinyWidgets();
            }
        }).bounds(centerX - 46, bottomY, 28, 20).build();
        prevBtn.active = !searching && page > 0;
        this.addRenderableWidget(prevBtn);

        Button nextBtn = Button.builder(Component.literal(">"), b -> {
            if (page + 1 < totalPages) {
                page++;
                rebuildDestinyWidgets();
            }
        }).bounds(centerX + 18, bottomY, 28, 20).build();
        nextBtn.active = !searching && (page + 1 < totalPages);
        this.addRenderableWidget(nextBtn);

        Button skipBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.stay_here"),
                        b -> submitCancelOrSkip())
                .bounds(left + panelW - navW - 8, bottomY, navW + 8, 20)
                .build();
        skipBtn.active = !searching;
        this.addRenderableWidget(skipBtn);
    }

    private void rebuildListWidgetsOnly() {
        String saved = searchQuery;
        boolean focused = searchBox != null && searchBox.isFocused();
        rebuildDestinyWidgets();
        if (searchBox != null) {
            searchBox.setValue(saved);
            searchBox.setFocused(focused);
            if (focused) {
                this.setFocused(searchBox);
            }
        }
    }

    private void buildConfirmView(int centerX) {
        int btnY = Math.min(this.height - 44, 186);
        Button backBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.confirm.back"),
                        b -> {
                            confirmEntry = null;
                            confirmFactionOverride = "";
                            confirmCostOverride = "";
                            statusBanner = null;
                            rebuildDestinyWidgets();
                        })
                .bounds(centerX - 154, btnY, 148, 20)
                .build();
        backBtn.active = !searching;
        this.addRenderableWidget(backBtn);

        String faction = effectiveConfirmFaction();
        Button confirmBtn = Button.builder(
                        Component.translatable("screen.mcamobcompat.destiny.confirm.join", faction),
                        b -> submitConfirmed(confirmEntry, faction))
                .bounds(centerX + 6, btnY, 148, 20)
                .build();
        confirmBtn.active = !searching;
        this.addRenderableWidget(confirmBtn);
    }

    private void onEntryClicked(DestinyPackets.Entry entry) {
        if (searching || offer == null) {
            return;
        }
        if (entry.eligibility() == DestinyPackets.Eligibility.CONFIRM_CITIZENSHIP || entry.grantsCitizenship()) {
            this.confirmEntry = entry;
            this.confirmFactionOverride = entry.factionName();
            this.confirmCostOverride = entry.costSummary();
            this.statusBanner = null;
            rebuildDestinyWidgets();
            return;
        }
        submitDirect(entry);
    }

    private void submitDirect(DestinyPackets.Entry entry) {
        if (offer == null) return;
        this.searching = true;
        this.statusIsError = false;
        this.statusBanner = Component.translatable("message.mcamobcompat.starts.searching",
                readableEntryName(entry));
        rebuildDestinyWidgets();
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), entry.token(), "", false, false));
    }

    private void submitConfirmed(DestinyPackets.Entry entry, String faction) {
        if (offer == null || entry == null) return;
        this.searching = true;
        this.statusIsError = false;
        this.statusBanner = Component.translatable("message.mcamobcompat.starts.searching",
                readableEntryName(entry));
        rebuildDestinyWidgets();
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), entry.token(), faction, true, false));
    }

    private void submitCancelOrSkip() {
        if (offer == null) return;
        this.searching = true;
        ProxyPairs.sendDestinySelect(new DestinyPackets.Select(
                offer.sessionId(), offer.catalogRevision(), "", "", false, true));
    }

    private List<DestinyPackets.Entry> filteredEntries() {
        if (offer == null) {
            return List.of();
        }
        String activeGroup = groups.isEmpty() ? "all" : groups.get(groupIndex);
        String needle = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<DestinyPackets.Entry> out = new ArrayList<>();
        for (DestinyPackets.Entry e : offer.entries()) {
            if (!"all".equals(activeGroup)) {
                String key = e.sourceModId().isEmpty() ? e.group() : e.sourceModId();
                if (!activeGroup.equals(key)) {
                    continue;
                }
            }
            if (!needle.isEmpty()) {
                String hay = (readableEntryName(e) + " " + e.sourceModName() + " " + e.factionName()
                        + " " + e.structureId()).toLowerCase(Locale.ROOT);
                if (!hay.contains(needle)) {
                    continue;
                }
            }
            out.add(e);
        }
        return out;
    }

    private MutableComponent buildEntryLabel(DestinyPackets.Entry entry, boolean showSourceMod) {
        String name = readableEntryName(entry);
        MutableComponent comp = Component.literal(name);
        if (showSourceMod && !entry.sourceModName().isEmpty()) {
            comp.append(Component.literal(" [" + entry.sourceModName() + "]").withStyle(ChatFormatting.GRAY));
        }
        if (entry.grantsCitizenship() && !entry.factionName().isEmpty()) {
            comp.append(Component.literal(" — ")
                    .append(Component.translatable("screen.mcamobcompat.destiny.badge.citizen", entry.factionName()))
                    .withStyle(ChatFormatting.GOLD));
        } else if (entry.eligibility() == DestinyPackets.Eligibility.UNAVAILABLE) {
            comp.withStyle(ChatFormatting.DARK_GRAY);
        }
        return comp;
    }

    private Component buildEntryTooltip(DestinyPackets.Entry entry) {
        MutableComponent tip = Component.literal(readableEntryName(entry)).withStyle(ChatFormatting.WHITE);
        if (!entry.sourceModName().isEmpty()) {
            tip.append(Component.literal("\n"))
                    .append(Component.translatable("screen.mcamobcompat.destiny.tooltip.source", entry.sourceModName())
                            .withStyle(ChatFormatting.GRAY));
        }
        if (entry.eligibility() == DestinyPackets.Eligibility.UNAVAILABLE && !entry.unavailableReasonKey().isEmpty()) {
            tip.append(Component.literal("\n"))
                    .append(Component.translatable(entry.unavailableReasonKey(), entry.factionName())
                            .withStyle(ChatFormatting.RED));
        } else if (entry.grantsCitizenship() && !entry.factionName().isEmpty()) {
            tip.append(Component.literal("\n"))
                    .append(Component.translatable("screen.mcamobcompat.destiny.tooltip.citizenship", entry.factionName())
                            .withStyle(ChatFormatting.GOLD));
        } else if (!entry.arrivalHintKey().isEmpty()) {
            tip.append(Component.literal("\n"))
                    .append(Component.translatable(entry.arrivalHintKey()).withStyle(ChatFormatting.AQUA));
        }
        return tip;
    }

    private String readableEntryName(DestinyPackets.Entry entry) {
        if (!entry.labelKey().isEmpty() && I18n.exists(entry.labelKey())) {
            return I18n.get(entry.labelKey());
        }
        return entry.labelFallback().isEmpty() ? entry.structureId() : entry.labelFallback();
    }

    private DestinyPackets.Entry findByToken(String token) {
        if (offer == null || token == null) return null;
        for (DestinyPackets.Entry e : offer.entries()) {
            if (token.equals(e.token())) {
                return e;
            }
        }
        return null;
    }

    private String effectiveConfirmFaction() {
        if (confirmFactionOverride != null && !confirmFactionOverride.isEmpty()) {
            return confirmFactionOverride;
        }
        return confirmEntry == null ? "" : confirmEntry.factionName();
    }

    private Component formatMessage(String key, List<String> args) {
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

        if (confirmEntry != null) {
            String faction = effectiveConfirmFaction();
            String cost = (confirmCostOverride != null && !confirmCostOverride.isEmpty())
                    ? confirmCostOverride : confirmEntry.costSummary();
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.mcamobcompat.destiny.confirm.title", faction)
                            .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                    centerX, 26, 0xFFFFFF);
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.mcamobcompat.destiny.confirm.destination",
                            readableEntryName(confirmEntry), confirmEntry.sourceModName()),
                    centerX, 48, 0xDDDDDD);
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.mcamobcompat.destiny.confirm.allegiance", faction),
                    centerX, 72, 0xA8E6CF);
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.mcamobcompat.destiny.confirm.ordinary_citizen"),
                    centerX, 92, 0xCCCCCC);
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.mcamobcompat.destiny.confirm.no_extra_power"),
                    centerX, 110, 0xCCCCCC);
            graphics.drawCenteredString(this.font,
                    Component.translatable("screen.mcamobcompat.destiny.confirm.cost",
                            cost.isEmpty() ? I18n.get("screen.mcamobcompat.destiny.confirm.cost_free") : cost),
                    centerX, 132, 0xFFE082);
        } else {
            graphics.drawCenteredString(this.font, this.title, centerX, 12, 0xFFFFFF);
            List<DestinyPackets.Entry> filtered = filteredEntries();
            int totalPages = Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
            int bottomY = Math.max(34 + 28 + PAGE_SIZE * 22 + 8, this.height - 30);
            graphics.drawCenteredString(this.font,
                    Component.literal((page + 1) + "/" + totalPages), centerX, bottomY + 6, 0xCCCCCC);
        }

        if (statusBanner != null) {
            int color = statusIsError ? 0xFF6B6B : 0x80DEEA;
            graphics.drawCenteredString(this.font, statusBanner, centerX,
                    confirmEntry != null ? 156 : Math.max(22, this.height - 46), color);
        }

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
