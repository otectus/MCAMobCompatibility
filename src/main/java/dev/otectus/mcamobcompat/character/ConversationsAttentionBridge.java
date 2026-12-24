package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.util.ModIds;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Optional, reflection-only reader for {@code MCA: Conversations}'s live attention ledger
 * ({@code VillagerAttention#activeHolds}).
 *
 * <p>Lets bridged native actors mirror both GUI conversations and chat-mode conversations (as well
 * as look-only typing glances) from {@code MCA: Conversations} without any static compile/runtime
 * dependency or cross-mod class linkage. Degrades silently to {@link Optional#empty()} when
 * {@code mcaconversations} is absent or has a different shape.
 */
public final class ConversationsAttentionBridge {

    /** Snapshot of one active {@code MCA: Conversations} hold on a hidden MCA proxy villager. */
    public record ExternalHold(UUID playerId, boolean ownsMovement, boolean guiDiscussion, double maxRange) {
    }

    private static volatile boolean initialized;
    private static volatile boolean bound;
    private static Method activeHoldsMethod;
    private static Method holdPlayerIdMethod;
    private static Method holdOwnsMovementMethod;
    private static Method holdIsGuiDiscussionMethod;
    private static Method cfgHoldDuringInteractionMethod;
    private static Method cfgChatAddressedRadiusMethod;

    private ConversationsAttentionBridge() {
    }

    /** Whether {@code mcaconversations} is installed and its attention ledger bound cleanly. */
    public static boolean isBound() {
        ensureInit();
        return bound;
    }

    /**
     * O(1) query for an active {@code MCA: Conversations} hold targeting {@code proxyUuid}.
     * Returns empty immediately when {@code mcaconversations} is absent or has no live holds.
     */
    public static Optional<ExternalHold> query(UUID proxyUuid) {
        if (proxyUuid == null) {
            return Optional.empty();
        }
        ensureInit();
        if (!bound) {
            return Optional.empty();
        }
        try {
            Object rawMap = activeHoldsMethod.invoke(null);
            if (!(rawMap instanceof Map<?, ?> holds) || holds.isEmpty()) {
                return Optional.empty();
            }
            Object hold = holds.get(proxyUuid);
            if (hold == null) {
                return Optional.empty();
            }
            Object rawPlayer = holdPlayerIdMethod.invoke(hold);
            if (!(rawPlayer instanceof UUID playerId)) {
                return Optional.empty();
            }
            boolean ownsMovement = Boolean.TRUE.equals(holdOwnsMovementMethod.invoke(hold));
            boolean guiDiscussion = holdIsGuiDiscussionMethod != null
                    && Boolean.TRUE.equals(holdIsGuiDiscussionMethod.invoke(hold));
            if (ownsMovement && cfgHoldDuringInteractionMethod != null) {
                ownsMovement = Boolean.TRUE.equals(cfgHoldDuringInteractionMethod.invoke(null));
            }
            double maxRange = InteractionAttentionPolicy.DEFAULT_MAX_RANGE;
            if (cfgChatAddressedRadiusMethod != null) {
                Object rawRadius = cfgChatAddressedRadiusMethod.invoke(null);
                if (rawRadius instanceof Number num) {
                    maxRange = InteractionAttentionPolicy.clampRange(num.doubleValue());
                }
            }
            return Optional.of(new ExternalHold(playerId, ownsMovement, guiDiscussion, maxRange));
        } catch (Throwable failure) {
            bound = false;
            McaMobCompat.LOGGER.debug("MCA: Conversations attention bridge retired after runtime error: {}",
                    failure.toString());
            return Optional.empty();
        }
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (ConversationsAttentionBridge.class) {
            if (initialized) {
                return;
            }
            if (!IntegrationModule.isModLoaded(ModIds.MCA_CONVERSATIONS)) {
                bound = false;
                initialized = true;
                return;
            }
            try {
                ClassLoader loader = ConversationsAttentionBridge.class.getClassLoader();
                Class<?> attentionClass = Class.forName(
                        "dev.otectus.mcaconversations.chat.VillagerAttention", false, loader);
                Class<?> holdClass = Class.forName(
                        "dev.otectus.mcaconversations.chat.AttentionLedger$Hold", false, loader);
                activeHoldsMethod = attentionClass.getMethod("activeHolds");
                holdPlayerIdMethod = holdClass.getMethod("playerId");
                holdOwnsMovementMethod = holdClass.getMethod("ownsMovement");
                holdIsGuiDiscussionMethod = optionalMethod(holdClass, "isGuiDiscussion");

                Class<?> configClass = Class.forName(
                        "dev.otectus.mcaconversations.McaConversationsConfig", false, loader);
                cfgHoldDuringInteractionMethod = optionalMethod(configClass, "holdVillagerDuringInteraction");
                cfgChatAddressedRadiusMethod = optionalMethod(configClass, "chatModeAddressedRadius");
                bound = true;
            } catch (Throwable failure) {
                bound = false;
                McaMobCompat.LOGGER.debug("MCA: Conversations attention ledger not bound ({}); falling back to "
                        + "MCA session and proxy look-target tracking.", failure.getClass().getSimpleName());
            }
            initialized = true;
        }
    }

    private static Method optionalMethod(Class<?> owner, String name) {
        try {
            return owner.getMethod(name);
        } catch (NoSuchMethodException | LinkageError ignored) {
            return null;
        }
    }

    /** Resets cached reflection handles (server stop / test isolation). */
    public static void clear() {
        initialized = false;
        bound = false;
        activeHoldsMethod = null;
        holdPlayerIdMethod = null;
        holdOwnsMovementMethod = null;
        holdIsGuiDiscussionMethod = null;
        cfgHoldDuringInteractionMethod = null;
        cfgChatAddressedRadiusMethod = null;
    }
}
