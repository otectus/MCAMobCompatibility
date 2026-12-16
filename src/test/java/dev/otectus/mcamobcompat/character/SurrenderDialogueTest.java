package dev.otectus.mcamobcompat.character;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurrenderDialogueTest {

    @Test
    void separatesTruceStrangerKnownRedeemerAndSecondPlayer() {
        // Calmly surrendered stranger -> wary truce line + intimate topic gate
        SurrenderDialogue.SurrenderContext stranger = SurrenderDialogue.classify(true, false, false, 0);
        assertEquals(SurrenderDialogue.SurrenderContext.SURRENDERED_STRANGER, stranger);
        assertTrue(SurrenderDialogue.gatesIntimateTopics(stranger));

        // Previously known (>= 15 hearts) surrendered actor -> truce-aware known greeting, no stranger wall
        SurrenderDialogue.SurrenderContext known = SurrenderDialogue.classify(true, false, false, 15);
        assertEquals(SurrenderDialogue.SurrenderContext.SURRENDERED_KNOWN, known);
        assertFalse(SurrenderDialogue.gatesIntimateTopics(known));

        // Newly redeemed villager (< 15 hearts): redeemer vs second player stranger remain separated
        assertEquals(SurrenderDialogue.SurrenderContext.REDEEMED_REDEEMER_STRANGER,
                SurrenderDialogue.classify(false, true, true, 0));
        assertEquals(SurrenderDialogue.SurrenderContext.REDEEMED_OTHER_STRANGER,
                SurrenderDialogue.classify(false, true, false, 0));

        // Genuine friendship (>= 15 hearts) graduations back to normal MCA root flow
        assertEquals(SurrenderDialogue.SurrenderContext.NONE,
                SurrenderDialogue.classify(false, true, true, 15));
        assertEquals(SurrenderDialogue.SurrenderContext.NONE,
                SurrenderDialogue.classify(false, true, false, 15));
        assertEquals(SurrenderDialogue.SurrenderContext.NONE,
                SurrenderDialogue.classify(false, false, false, 0));
    }

    @Test
    void intimateGatingCoversRomanticAnswersAndCommandsWithoutBlockingChatOrTrade() {
        assertTrue(CharacterActions.SURRENDER_GATED_ANSWERS.containsAll(List.of("flirt", "kiss", "hug", "procreate")));
        assertTrue(CharacterActions.SURRENDER_GATED_COMMANDS.containsAll(List.of("flirt", "kiss", "hug", "propose", "engage")));
        assertFalse(CharacterActions.SURRENDER_GATED_ANSWERS.contains("chat"));
        assertFalse(CharacterActions.SURRENDER_GATED_COMMANDS.contains("trade"));
    }

    @Test
    void langPoolHasStrangerSafeVariantsForAllContexts() throws Exception {
        JsonObject lang;
        try (var reader = new InputStreamReader(
                Objects.requireNonNull(SurrenderDialogueTest.class.getResourceAsStream("/assets/mcamobcompat/lang/en_us.json")),
                StandardCharsets.UTF_8)) {
            lang = JsonParser.parseReader(reader).getAsJsonObject();
        }
        for (SurrenderDialogue.SurrenderContext ctx : SurrenderDialogue.SurrenderContext.values()) {
            if (ctx == SurrenderDialogue.SurrenderContext.NONE) {
                continue;
            }
            String key = "dialogue." + ctx.phraseKey() + "/1";
            assertTrue(lang.has(key), "Missing lang key: " + key);
            assertFalse(lang.get(key).getAsString().contains("%1$s"));
        }
        assertTrue(lang.has("message.mcamobcompat.surrender.too_soon"));
    }
}
