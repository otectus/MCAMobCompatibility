package dev.otectus.mcamobcompat.api.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.eventbus.api.Event;

import java.util.Objects;
import java.util.UUID;

/**
 * Fired on the Forge bus, server side, when a surrendered hostile character completes journaled
 * redemption into a visible, resident MCA villager.
 *
 * <p>Fired strictly once upon final atomic commit completion ({@code TransitionStage.CLEANED}).
 * {@link #getCharacterUuid()} equals {@link #getRedeemedPerson()}'s UUID, matching the character's
 * former hidden MCA person UUID before redemption.
 *
 * <p>Not cancellable.
 */
public class CharacterRedeemedEvent extends Event {

    private final ServerLevel level;
    private final ServerPlayer player;
    private final Mob formerActor;
    private final Villager redeemedPerson;
    private final UUID characterUuid;
    private final UUID formerActorUuid;
    private final String formerAdapter;
    private final String formerActorType;
    private final UUID transactionId;
    private final String initialSurrenderCause;
    private final int priorBetrayalCount;
    private final boolean fromDialogue;

    public CharacterRedeemedEvent(
            ServerLevel level,
            ServerPlayer player,
            Mob formerActor,
            Villager redeemedPerson,
            UUID characterUuid,
            UUID formerActorUuid,
            String formerAdapter,
            String formerActorType,
            UUID transactionId) {
        this(level, player, formerActor, redeemedPerson, characterUuid, formerActorUuid,
                formerAdapter, formerActorType, transactionId, "unknown", 0, false);
    }

    public CharacterRedeemedEvent(
            ServerLevel level,
            ServerPlayer player,
            Mob formerActor,
            Villager redeemedPerson,
            UUID characterUuid,
            UUID formerActorUuid,
            String formerAdapter,
            String formerActorType,
            UUID transactionId,
            String initialSurrenderCause,
            int priorBetrayalCount,
            boolean fromDialogue) {
        this.level = Objects.requireNonNull(level, "level");
        this.player = Objects.requireNonNull(player, "player");
        this.formerActor = Objects.requireNonNull(formerActor, "formerActor");
        this.redeemedPerson = Objects.requireNonNull(redeemedPerson, "redeemedPerson");
        this.characterUuid = Objects.requireNonNull(characterUuid, "characterUuid");
        this.formerActorUuid = Objects.requireNonNull(formerActorUuid, "formerActorUuid");
        this.formerAdapter = formerAdapter == null ? "" : formerAdapter;
        this.formerActorType = formerActorType == null ? "" : formerActorType;
        this.transactionId = Objects.requireNonNull(transactionId, "transactionId");
        this.initialSurrenderCause = initialSurrenderCause == null || initialSurrenderCause.isBlank()
                ? "unknown" : initialSurrenderCause;
        this.priorBetrayalCount = Math.max(0, priorBetrayalCount);
        this.fromDialogue = fromDialogue;
    }

    public ServerLevel getLevel() {
        return level;
    }

    public ServerPlayer getPlayer() {
        return player;
    }

    public Mob getFormerActor() {
        return formerActor;
    }

    public Villager getRedeemedPerson() {
        return redeemedPerson;
    }

    public UUID getCharacterUuid() {
        return characterUuid;
    }

    public UUID getFormerActorUuid() {
        return formerActorUuid;
    }

    public String getFormerAdapter() {
        return formerAdapter;
    }

    public String getFormerActorType() {
        return formerActorType;
    }

    public UUID getTransactionId() {
        return transactionId;
    }

    public String getInitialSurrenderCause() {
        return initialSurrenderCause;
    }

    public int getPriorBetrayalCount() {
        return priorBetrayalCount;
    }

    public boolean isFromDialogue() {
        return fromDialogue;
    }
}
