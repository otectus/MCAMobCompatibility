package dev.otectus.mcamobcompat.api;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable public snapshot of an actor's or released resident's Surrender &amp; Redemption state.
 *
 * @param characterUuid     canonical character UUID (hidden proxy / resident villager UUID)
 * @param stage             current surrender stage id ({@code none}, {@code surrendered}, or {@code retaliating})
 * @param cause             most recent trigger reason id (e.g. {@code melee_disarm}, {@code low_health})
 * @param initialCause      original trigger reason id preserved across retaliation cooldowns and redemption
 * @param triggerPlayer     player UUID associated with entering surrender, if any
 * @param betrayalCount     number of times this character was attacked while calmly surrendered
 * @param lastBetrayer      last aggressor UUID that broke a calm surrender truce, if known
 * @param redeemed          true when this entity is a redeemed former hostile resident villager
 * @param redeemedBy        UUID of the player who redeemed this character, if known
 * @param formerAdapter     adapter id before redemption (or current adapter id when still hostile)
 * @param formerActorType   registry id of the actor type (e.g. {@code minecraft:pillager}, {@code minecraft:witch})
 * @param redemptionItemId  configured redemption item registry id (e.g. {@code minecraft:emerald})
 */
public record SurrenderInfo(
        Optional<UUID> characterUuid,
        String stage,
        String cause,
        String initialCause,
        Optional<UUID> triggerPlayer,
        int betrayalCount,
        Optional<UUID> lastBetrayer,
        boolean redeemed,
        Optional<UUID> redeemedBy,
        String formerAdapter,
        String formerActorType,
        String redemptionItemId) {

    public SurrenderInfo {
        characterUuid = characterUuid == null ? Optional.empty() : characterUuid;
        stage = stage == null || stage.isBlank() ? "none" : stage;
        cause = cause == null || cause.isBlank() ? "unknown" : cause;
        initialCause = initialCause == null || initialCause.isBlank() ? cause : initialCause;
        triggerPlayer = triggerPlayer == null ? Optional.empty() : triggerPlayer;
        betrayalCount = Math.max(0, betrayalCount);
        lastBetrayer = lastBetrayer == null ? Optional.empty() : lastBetrayer;
        redeemedBy = redeemedBy == null ? Optional.empty() : redeemedBy;
        formerAdapter = Objects.toString(formerAdapter, "");
        formerActorType = Objects.toString(formerActorType, "");
        redemptionItemId = redemptionItemId == null || redemptionItemId.isBlank()
                ? "minecraft:emerald" : redemptionItemId;
    }

    public boolean calmSurrendered() {
        return "surrendered".equals(stage);
    }

    public boolean retaliating() {
        return "retaliating".equals(stage);
    }
}
