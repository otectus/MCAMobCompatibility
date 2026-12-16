package dev.otectus.mcamobcompat.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@code surrender.showSurrenderText} filtering so unsolicited automatic surrender notices
 * are hidden only when configured off on that client while manual click help, redemption
 * failures/confirmations, non-overlay system messages, and unrelated action bars stay untouched.
 */
class SurrenderTextFilterTest {

    @Test
    void hidesOnlyAutomaticOverlayNoticesWhenDisabled() {
        Component autoNotice = Component.translatable(SurrenderTextFilter.AUTO_HINT_KEY,
                Component.literal("Pillager"), Component.literal("Emerald"));
        MutableComponent wrappedAutoNotice = Component.literal("").append(autoNotice);

        assertFalse(SurrenderTextFilter.shouldSuppress(true, true, autoNotice),
                "Enabled client keeps automatic surrender action-bar notices.");
        assertTrue(SurrenderTextFilter.shouldSuppress(false, true, autoNotice),
                "Disabled client suppresses unsolicited automatic surrender notices.");
        assertTrue(SurrenderTextFilter.shouldSuppress(false, true, wrappedAutoNotice),
                "Nested automatic surrender components are also caught.");
        assertFalse(SurrenderTextFilter.shouldSuppress(false, false, autoNotice),
                "Non-overlay system chat is never suppressed.");

        // Intentional click help and failed/successful redemption feedback remain visible.
        Component manualHelp = Component.translatable("message.mcamobcompat.surrender.interact_hint",
                Component.literal("Pillager"), Component.literal("Emerald"));
        Component wrongItem = Component.translatable("message.mcamobcompat.redeem.wrong_item",
                Component.literal("Emerald"), Component.literal("Pillager"));
        Component retaliating = Component.translatable("message.mcamobcompat.redeem.retaliating",
                Component.literal("Pillager"));
        Component unrelatedHud = Component.literal("Sleep through the night");

        assertFalse(SurrenderTextFilter.shouldSuppress(false, true, manualHelp));
        assertFalse(SurrenderTextFilter.shouldSuppress(false, true, wrongItem));
        assertFalse(SurrenderTextFilter.shouldSuppress(false, true, retaliating));
        assertFalse(SurrenderTextFilter.shouldSuppress(false, true, unrelatedHud));
    }
}
