package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.destiny.DestinyPackets;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the integrated MCA Destiny menu layout math: global ({@code somewhere}) separation,
 * multi-dimension tab placement and selection priority, wrapped 3-column × 3-row button sizing,
 * narrow-window ellipsis truncation, and pagination clamping.
 */
class DestinyMenuLayoutTest {

    private static DestinyPackets.Entry entry(String token, String dim, String label, boolean nativeOpt) {
        return new DestinyPackets.Entry(
                token, nativeOpt ? "minecraft" : "ribbits",
                nativeOpt ? "Minecraft" : "Ribbits",
                "test:" + token, dim, "", label, "test", "", "", false, "",
                DestinyPackets.Eligibility.AVAILABLE, "", "", nativeOpt);
    }

    private static int fixedWidth(String s) {
        return s.length() * 6;
    }

    private static String fixedTrim(String s, int maxPx) {
        int chars = Math.max(0, maxPx / 6);
        return s.substring(0, Math.min(s.length(), chars));
    }

    @Test
    void partitionsGlobalSomewhereSeparatelyAndPreservesServerOrder() {
        List<DestinyPackets.Entry> input = List.of(
                entry("somewhere", "", "Somewhere", true),
                entry("plains", "minecraft:overworld", "Plains Village", true),
                entry("desert", "minecraft:overworld", "Desert Village", true),
                entry("ribbit", "minecraft:overworld", "Ribbit Village", false));

        var part = DestinyMenuLayout.partition(input);
        assertEquals(1, part.globalEntries().size());
        assertEquals("somewhere", part.globalEntries().get(0).token());
        assertFalse(part.hasDimensionSelector(), "Single Overworld dimension must not show dimension tabs");
        List<DestinyPackets.Entry> ow = part.byDimension().get("minecraft:overworld");
        assertEquals(List.of("plains", "desert", "ribbit"),
                ow.stream().map(DestinyPackets.Entry::token).toList(),
                "Native MCA entries must stay first, followed by added managed settlements");
    }

    @Test
    void multiDimensionSelectorPrioritizesCurrentPlayerDimThenOverworld() {
        List<String> dims = List.of("minecraft:the_nether", "minecraft:overworld", "mod:realm");
        assertEquals("mod:realm", DestinyMenuLayout.resolveSelectedDimension("mod:realm", "minecraft:overworld", dims));
        assertEquals("minecraft:the_nether", DestinyMenuLayout.resolveSelectedDimension("missing:dim", "minecraft:the_nether", dims));
        assertEquals("minecraft:overworld", DestinyMenuLayout.resolveSelectedDimension(null, "minecraft:the_end", dims));
        assertEquals("minecraft:the_nether", DestinyMenuLayout.resolveSelectedDimension(null, null, List.of("minecraft:the_nether", "mod:realm")));

        var tabs = DestinyMenuLayout.placeDimensionTabs(dims, "minecraft:overworld", 427, 240);
        assertEquals(3, tabs.size());
        assertFalse(tabs.get(0).selected());
        assertTrue(tabs.get(1).selected());
        assertFalse(tabs.get(2).selected());
        assertEquals(240 / 2 - 28, tabs.get(0).y());
    }

    @Test
    void wrapsRowsWithinNarrowScreenAndTruncatesOverlongLabels() {
        List<DestinyPackets.Entry> entries = List.of(
                entry("a", "minecraft:overworld", "Short", true),
                entry("b", "minecraft:overworld", "Collector Sea Dweller Settlement Village Name", false),
                entry("c", "minecraft:overworld", "Plains Village", true));

        int narrowWidth = 180; // maxRowWidth = 152px
        var rows = DestinyMenuLayout.wrapRows(entries, DestinyMenuLayout.DESTINY_COLUMNS, narrowWidth,
                DestinyPackets.Entry::labelFallback, DestinyMenuLayoutTest::fixedWidth, DestinyMenuLayoutTest::fixedTrim);

        assertEquals(3, rows.size(), "Oversized middle button must wrap onto its own row");
        var mid = rows.get(1).get(0);
        assertTrue(mid.truncated(), "Overlong label must truncate with ellipsis");
        assertTrue(mid.displayLabel().endsWith("..."));
        assertTrue(mid.width() <= narrowWidth - DestinyMenuLayout.SCREEN_HORIZONTAL_MARGIN);

        // Verify placed buttons never spill outside horizontal margins.
        var placed = DestinyMenuLayout.placeGrid(rows, narrowWidth, DestinyMenuLayout.gridBaseY(240, false));
        for (var btn : placed) {
            assertTrue(btn.x() >= 14, "Button left edge overflowed narrow window: " + btn);
            assertTrue(btn.x() + btn.width() <= narrowWidth - 14, "Button right edge overflowed narrow window: " + btn);
        }
    }

    @Test
    void paginatesThreeRowsPerPageAndClampsOutOfRangePages() {
        List<DestinyPackets.Entry> entries = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            entries.add(entry("s" + i, "minecraft:overworld", "Town " + i, i < 7));
        }
        var rows = DestinyMenuLayout.wrapRows(entries, DestinyMenuLayout.DESTINY_COLUMNS, 640,
                DestinyPackets.Entry::labelFallback, DestinyMenuLayoutTest::fixedWidth, DestinyMenuLayoutTest::fixedTrim);
        assertEquals(4, rows.size(), "11 short buttons at 3 per row = 4 rows");
        assertEquals(2, DestinyMenuLayout.pageCount(rows.size()));
        assertEquals(3, DestinyMenuLayout.rowsForPage(rows, 0).size());
        assertEquals(1, DestinyMenuLayout.rowsForPage(rows, 1).size());
        assertEquals(1, DestinyMenuLayout.clampPage(99, rows.size()));
        assertEquals(0, DestinyMenuLayout.clampPage(-5, rows.size()));

        // Global row stays within screen bounds on compact 427x240 GUI.
        int globalY = DestinyMenuLayout.globalRowY(240, true, false, true);
        assertTrue(globalY + DestinyMenuLayout.BUTTON_HEIGHT <= 240,
                "Global Somewhere button must stay inside 240px screen height: y=" + globalY);
    }
}
