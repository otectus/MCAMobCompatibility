package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.destiny.DestinyPackets;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Pure, headless-testable layout math matching MCA Reborn's native {@code DestinyScreen}
 * (7.7.6 / 7.8.5): optional multi-dimension selector tabs, wrapped 3-column × 3-row auto-width
 * destination grid with horizontal and vertical centering, pagination controls, and a bottom row
 * for global destinations (such as {@code somewhere}).
 */
public final class DestinyMenuLayout {

    public static final int DESTINY_COLUMNS = 3;
    public static final int DESTINY_ROWS = 3;
    public static final int BUTTON_GAP = 4;
    public static final int BUTTON_HEIGHT = 20;
    public static final int ROW_PITCH = 24;
    public static final int BUTTON_HORIZONTAL_PADDING = 16;
    public static final int SCREEN_HORIZONTAL_MARGIN = 28;
    public static final int DIMENSION_SELECTOR_MAX_WIDTH = 400;

    private DestinyMenuLayout() {
    }

    /** Partitioned offer entries: global destinations (no dimension) vs per-dimension lists in server order. */
    public record PartitionedEntries(
            List<DestinyPackets.Entry> globalEntries,
            Map<String, List<DestinyPackets.Entry>> byDimension) {

        public List<String> dimensions() {
            return List.copyOf(byDimension.keySet());
        }

        public boolean hasDimensionSelector() {
            return byDimension.size() > 1;
        }
    }

    /** One measured destination button ready to place in a centered row. */
    public record ButtonSpec(
            DestinyPackets.Entry entry,
            String fullLabel,
            String displayLabel,
            boolean truncated,
            int width) {
    }

    /** Computed absolute position of one destination button. */
    public record PlacedButton(ButtonSpec spec, int x, int y, int width, int height) {
    }

    /** Computed position of one dimension selector tab button. */
    public record PlacedDimensionTab(String dimensionId, int x, int y, int width, int height, boolean selected) {
    }

    /** Partitions offer entries into global (empty dimensionId) and dimension-scoped lists preserving order. */
    public static PartitionedEntries partition(List<DestinyPackets.Entry> entries) {
        List<DestinyPackets.Entry> global = new ArrayList<>();
        Map<String, List<DestinyPackets.Entry>> byDim = new LinkedHashMap<>();
        if (entries != null) {
            for (DestinyPackets.Entry entry : entries) {
                if (entry == null) {
                    continue;
                }
                String dim = entry.dimensionId() == null ? "" : entry.dimensionId().trim();
                if (dim.isEmpty()) {
                    global.add(entry);
                } else {
                    byDim.computeIfAbsent(dim, ignored -> new ArrayList<>()).add(entry);
                }
            }
        }
        return new PartitionedEntries(List.copyOf(global), byDim);
    }

    /**
     * Resolves the active dimension tab matching MCA 7.8.5's {@code ensureSelectedDimension}:
     * keep the current selection if valid, else player's current dimension, else Overworld, else first.
     */
    public static String resolveSelectedDimension(String currentSelection,
                                                  String playerDimension,
                                                  List<String> availableDimensions) {
        if (availableDimensions == null || availableDimensions.isEmpty()) {
            return "";
        }
        if (currentSelection != null && availableDimensions.contains(currentSelection)) {
            return currentSelection;
        }
        if (playerDimension != null && availableDimensions.contains(playerDimension)) {
            return playerDimension;
        }
        if (availableDimensions.contains("minecraft:overworld")) {
            return "minecraft:overworld";
        }
        return availableDimensions.get(0);
    }

    /**
     * Wraps destination buttons into rows of at most {@code maxColumns} buttons that fit within
     * {@code screenWidth - 28} scaled pixels, truncating any oversized single label with {@code "..."}.
     * Matches MCA 7.8.5's {@code DestinyScreen.wrapDestinationRows}.
     */
    public static List<List<ButtonSpec>> wrapRows(List<DestinyPackets.Entry> entries,
                                                  int maxColumns,
                                                  int screenWidth,
                                                  Function<DestinyPackets.Entry, String> labelResolver,
                                                  ToIntFunction<String> textWidth,
                                                  BiFunction<String, Integer, String> trimToWidth) {
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        int maxRowWidth = Math.max(SCREEN_HORIZONTAL_MARGIN, screenWidth - SCREEN_HORIZONTAL_MARGIN);
        List<List<ButtonSpec>> rows = new ArrayList<>();
        List<ButtonSpec> currentRow = new ArrayList<>();
        int currentRowWidth = 0;

        for (DestinyPackets.Entry entry : entries) {
            String full = labelResolver.apply(entry);
            if (full == null) {
                full = "";
            }
            int fullTextW = textWidth.applyAsInt(full);
            int buttonWidth = Math.min(maxRowWidth, fullTextW + BUTTON_HORIZONTAL_PADDING);
            int maxTextW = Math.max(0, buttonWidth - BUTTON_HORIZONTAL_PADDING);

            String display = full;
            boolean truncated = false;
            if (fullTextW > maxTextW) {
                String ellipsis = "...";
                int avail = Math.max(0, maxTextW - textWidth.applyAsInt(ellipsis));
                display = trimToWidth.apply(full, avail) + ellipsis;
                truncated = true;
            }

            int nextRowWidth = currentRow.isEmpty()
                    ? buttonWidth
                    : currentRowWidth + BUTTON_GAP + buttonWidth;
            if (!currentRow.isEmpty() && (currentRow.size() >= maxColumns || nextRowWidth > maxRowWidth)) {
                rows.add(List.copyOf(currentRow));
                currentRow.clear();
                currentRowWidth = 0;
            }

            currentRow.add(new ButtonSpec(entry, full, display, truncated, buttonWidth));
            currentRowWidth = currentRow.size() == 1
                    ? buttonWidth
                    : currentRowWidth + BUTTON_GAP + buttonWidth;
        }
        if (!currentRow.isEmpty()) {
            rows.add(List.copyOf(currentRow));
        }
        return List.copyOf(rows);
    }

    public static int pageCount(int totalRows) {
        return Math.max(1, (totalRows + DESTINY_ROWS - 1) / DESTINY_ROWS);
    }

    public static int clampPage(int page, int totalRows) {
        return Math.max(0, Math.min(page, pageCount(totalRows) - 1));
    }

    public static List<List<ButtonSpec>> rowsForPage(List<List<ButtonSpec>> allRows, int page) {
        if (allRows == null || allRows.isEmpty()) {
            return List.of();
        }
        int clamped = clampPage(page, allRows.size());
        int start = clamped * DESTINY_ROWS;
        int end = Math.min(start + DESTINY_ROWS, allRows.size());
        return allRows.subList(start, end);
    }

    /** Places the multi-dimension tab bar matching MCA 7.8.5's {@code drawDimensionSelector}. */
    public static List<PlacedDimensionTab> placeDimensionTabs(List<String> dimensions,
                                                              String selectedDimension,
                                                              int screenWidth,
                                                              int screenHeight) {
        if (dimensions == null || dimensions.size() <= 1) {
            return List.of();
        }
        int selectorW = Math.min(DIMENSION_SELECTOR_MAX_WIDTH, screenWidth) - SCREEN_HORIZONTAL_MARGIN;
        int tabW = roundUpEven(selectorW / dimensions.size());
        int x = roundUpEven((screenWidth - selectorW) / 2);
        int y = screenHeight / 2 - 28;

        List<PlacedDimensionTab> placed = new ArrayList<>(dimensions.size());
        for (String dim : dimensions) {
            placed.add(new PlacedDimensionTab(dim, x, y, tabW, BUTTON_HEIGHT, dim.equals(selectedDimension)));
            x += tabW;
        }
        return List.copyOf(placed);
    }

    /** Places up to 3 destination rows centered horizontally and vertically in MCA's grid region. */
    public static List<PlacedButton> placeGrid(List<List<ButtonSpec>> pageRows,
                                               int screenWidth,
                                               int baseY) {
        if (pageRows == null || pageRows.isEmpty()) {
            return List.of();
        }
        float verticalRowOffset = Math.max(0, DESTINY_ROWS - pageRows.size()) / 2.0f;
        List<PlacedButton> placed = new ArrayList<>();
        for (int r = 0; r < pageRows.size(); r++) {
            int rowY = (int) (baseY + (r + verticalRowOffset) * ROW_PITCH);
            placeRow(pageRows.get(r), screenWidth, rowY, placed);
        }
        return List.copyOf(placed);
    }

    /** Places global destination rows (e.g. {@code somewhere}) centered horizontally below the grid/pagination. */
    public static List<PlacedButton> placeGlobalRows(List<List<ButtonSpec>> globalRows,
                                                     int screenWidth,
                                                     int startY) {
        if (globalRows == null || globalRows.isEmpty()) {
            return List.of();
        }
        List<PlacedButton> placed = new ArrayList<>();
        for (int r = 0; r < globalRows.size(); r++) {
            placeRow(globalRows.get(r), screenWidth, startY + r * ROW_PITCH, placed);
        }
        return List.copyOf(placed);
    }

    private static void placeRow(List<ButtonSpec> row, int screenWidth, int y, List<PlacedButton> out) {
        if (row.isEmpty()) {
            return;
        }
        int totalW = BUTTON_GAP * Math.max(0, row.size() - 1);
        for (ButtonSpec spec : row) {
            totalW += spec.width();
        }
        int x = screenWidth / 2 - totalW / 2;
        for (ButtonSpec spec : row) {
            out.add(new PlacedButton(spec, x, y, spec.width(), BUTTON_HEIGHT));
            x += spec.width() + BUTTON_GAP;
        }
    }

    public static int gridBaseY(int screenHeight, boolean hasDimensionSelector) {
        return hasDimensionSelector ? screenHeight / 2 + 2 : screenHeight / 2 - 10;
    }

    public static int paginationY(int screenHeight, boolean hasDimensionSelector) {
        return hasDimensionSelector ? screenHeight / 2 + 76 : screenHeight / 2 + 68;
    }

    public static int globalRowY(int screenHeight, boolean hasDimensions,
                                 boolean hasDimensionSelector, boolean hasPagination) {
        int y;
        if (!hasDimensions) {
            y = screenHeight / 2 + 4;
        } else if (hasPagination) {
            y = hasDimensionSelector ? screenHeight / 2 + 100 : screenHeight / 2 + 92;
        } else {
            y = hasDimensionSelector ? screenHeight / 2 + 76 : screenHeight / 2 + 68;
        }
        return Math.min(y, Math.max(4, screenHeight - BUTTON_HEIGHT - 2));
    }

    private static int roundUpEven(int value) {
        return (value & 1) == 0 ? value : value + 1;
    }
}
