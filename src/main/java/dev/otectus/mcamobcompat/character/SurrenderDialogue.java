package dev.otectus.mcamobcompat.character;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.fml.ModList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Separates truce-surrender, early redemption, and earned friendship in MCA's dialogue system.
 *
 * <p>When standing alone (without {@code mcaconversations}), MCA's {@code root} question weights its
 * {@code first} entry ("Welcome to our village!", remembering {@code seen}) above ordinary greetings.
 * A calmly surrendered stranger or newly redeemed former outlaw (per-player {@code hearts < 15})
 * must open with a cautious/relieved or guarded line instead, without fabricating shared history,
 * leaking the redeemer's standing to other players, or unlocking unearned intimacy.
 */
public final class SurrenderDialogue {

    /** Hearts required before a calmly surrendered or newly redeemed actor drops stranger wariness. */
    public static final int KNOWN_HEARTS_THRESHOLD = 15;

    /** MCA condition name registered alongside {@link RoleDialogue}. */
    public static final String CONDITION = "mcamobcompat_surrender_context";

    static final String ROOT = "root";
    static final int CHANCE = 100000;

    public enum SurrenderContext {
        NONE(null),
        SURRENDERED_STRANGER("mcamobcompat.surrender.stranger"),
        SURRENDERED_KNOWN("mcamobcompat.surrender.known"),
        REDEEMED_REDEEMER_STRANGER("mcamobcompat.redeemed.redeemer"),
        REDEEMED_OTHER_STRANGER("mcamobcompat.redeemed.stranger");

        private final String phraseKey;

        SurrenderContext(String phraseKey) {
            this.phraseKey = phraseKey;
        }

        public String id() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public String phraseKey() {
            return phraseKey;
        }
    }

    private static final Set<Object> EXTENDED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private static volatile boolean registered;
    private static volatile boolean warned;

    private SurrenderDialogue() {
    }

    /** Pure policy classifier for unit tests and server-side dialogue decisions. */
    public static SurrenderContext classify(boolean calmSurrendered, boolean isRedeemed, boolean isRedeemerPlayer,
                                            int hearts) {
        if (calmSurrendered) {
            return hearts >= KNOWN_HEARTS_THRESHOLD
                    ? SurrenderContext.SURRENDERED_KNOWN
                    : SurrenderContext.SURRENDERED_STRANGER;
        }
        if (isRedeemed && hearts < KNOWN_HEARTS_THRESHOLD) {
            return isRedeemerPlayer
                    ? SurrenderContext.REDEEMED_REDEEMER_STRANGER
                    : SurrenderContext.REDEEMED_OTHER_STRANGER;
        }
        return SurrenderContext.NONE;
    }

    /** Live classifier reading per-player hearts and redeemer identity on the server without mutating state. */
    public static SurrenderContext classify(Villager person, ServerPlayer player) {
        if (person == null || player == null) {
            return SurrenderContext.NONE;
        }
        Mob actor = GuardProxy.isProxy(person) ? GuardProxy.guardOf(person) : null;
        boolean calmSurrendered = actor != null && SurrenderState.isCalm(actor);
        boolean isRedeemed = CharacterRedemption.redeemedStamp(person) != null;
        UUID redeemer = isRedeemed ? CharacterRedemption.redeemedBy(person) : null;
        boolean isRedeemer = redeemer != null && redeemer.equals(player.getUUID());
        int hearts = McaBinding.hearts(person, player.getUUID()).orElse(0);
        return classify(calmSurrendered, isRedeemed, isRedeemer, hearts);
    }

    public static boolean gatesIntimateTopics(SurrenderContext context) {
        return context == SurrenderContext.SURRENDERED_STRANGER;
    }

    public static boolean gatesIntimateTopics(Villager person, ServerPlayer player) {
        return gatesIntimateTopics(classify(person, player));
    }

    public static synchronized boolean register() {
        if (!registered && McaBinding.canExtendDialogue()) {
            registered = McaBinding.registerDialogueCondition(CONDITION, SurrenderDialogue::weight);
        }
        return registered;
    }

    public static boolean available() {
        return registered && McaBinding.canExtendDialogue();
    }

    public static int extend() {
        if (!available()) {
            return 0;
        }
        int added = McaBinding.addDialogueResults(ROOT, results(), EXTENDED);
        if (added < 0 && !warned) {
            warned = true;
            McaMobCompat.LOGGER.debug("MCA '{}' dialogue question unavailable for surrender-context extension.", ROOT);
        }
        return Math.max(added, 0);
    }

    static List<JsonObject> results() {
        List<JsonObject> out = new ArrayList<>();
        for (SurrenderContext ctx : SurrenderContext.values()) {
            if (ctx == SurrenderContext.NONE) {
                continue;
            }
            JsonObject cond = new JsonObject();
            cond.addProperty("chance", CHANCE);
            cond.addProperty(CONDITION, ctx.id());
            JsonArray conditions = new JsonArray();
            conditions.add(cond);
            JsonObject actions = new JsonObject();
            actions.addProperty("next", "main");
            actions.addProperty("say", ctx.phraseKey());
            JsonObject result = new JsonObject();
            result.addProperty("baseChance", 0);
            result.add("conditions", conditions);
            result.add("actions", actions);
            out.add(result);
        }
        return out;
    }

    public static float weight(Entity entity, ServerPlayer player, JsonElement json) {
        if (!(entity instanceof Villager villager) || player == null || json == null || !json.isJsonPrimitive()) {
            return 0.0F;
        }
        if (conversationsOwnsSurrenderDialogue()) {
            return 0.0F;
        }
        SurrenderContext ctx = classify(villager, player);
        return ctx != SurrenderContext.NONE && ctx.id().equals(json.getAsString()) ? 1.0F : 0.0F;
    }

    /**
     * When standing alone (or when MCA: Conversations' MobCompat surrender/root dialogue is disabled
     * in config), deterministically executes the context-appropriate root greeting and opens {@code main}.
     */
    public static boolean interceptRootIfNeeded(Villager villager, ServerPlayer player, String question) {
        if (villager == null || player == null || !ROOT.equals(question)
                || conversationsOwnsSurrenderDialogue()) {
            return false;
        }
        SurrenderContext ctx = classify(villager, player);
        if (ctx == SurrenderContext.NONE || ctx.phraseKey() == null) {
            return false;
        }
        return McaBinding.triggerDialogueSayAndMain(villager, player, ctx.phraseKey());
    }

    private static boolean conversationsOwnsSurrenderDialogue() {
        if (!ModList.get().isLoaded(ModIds.MCA_CONVERSATIONS)) {
            return false;
        }
        try {
            Class<?> cfg = Class.forName("dev.otectus.mcaconversations.McaConversationsConfig");
            boolean root = (boolean) cfg.getMethod("mobCompatRootGreetingsEnabled").invoke(null);
            boolean surrender = (boolean) cfg.getMethod("mobCompatSurrenderDialogueEnabled").invoke(null);
            return root && surrender;
        } catch (Throwable fallback) {
            // Older MCAConversations build without those helpers: preserve existing yield behavior.
            return true;
        }
    }

    public static void clear() {
        EXTENDED.clear();
        warned = false;
    }
}
