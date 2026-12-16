package dev.otectus.mcamobcompat.api.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.UUID;

/**
 * Fired on the Forge bus, server side, when an eligible hostile character actor enters calm
 * surrender ({@code SurrenderStage.SURRENDERED}).
 *
 * <p>{@link #isInitialSurrender()} is {@code true} only on the first surrender of that actor
 * (never when calm surrender resumes after temporary retaliation expires). External listeners
 * awarding progression or quest credit should require {@link #isInitialSurrender()} and check
 * {@link #getCause()} to ignore player-unattributed spawn surrenders ({@code "spawn_unarmed"}).
 *
 * <p>Not cancellable.
 */
public class CharacterSurrenderedEvent extends Event {

    private final ServerLevel level;
    private final Mob actor;
    @Nullable
    private final Villager identity;
    @Nullable
    private final ServerPlayer cause;
    private final UUID characterUuid;
    private final String adapter;
    private final String actorType;
    private final boolean initialSurrender;
    private final String triggerReason;

    public CharacterSurrenderedEvent(
            ServerLevel level,
            Mob actor,
            @Nullable Villager identity,
            @Nullable ServerPlayer cause,
            UUID characterUuid,
            String adapter,
            String actorType,
            boolean initialSurrender,
            String triggerReason) {
        this.level = Objects.requireNonNull(level, "level");
        this.actor = Objects.requireNonNull(actor, "actor");
        this.identity = identity;
        this.cause = cause;
        this.characterUuid = Objects.requireNonNull(characterUuid, "characterUuid");
        this.adapter = adapter == null ? "" : adapter;
        this.actorType = actorType == null ? "" : actorType;
        this.initialSurrender = initialSurrender;
        this.triggerReason = triggerReason == null ? "unknown" : triggerReason;
    }

    public ServerLevel getLevel() {
        return level;
    }

    public Mob getActor() {
        return actor;
    }

    @Nullable
    public Villager getIdentity() {
        return identity;
    }

    @Nullable
    public ServerPlayer getCause() {
        return cause;
    }

    public UUID getCharacterUuid() {
        return characterUuid;
    }

    public String getAdapter() {
        return adapter;
    }

    public String getActorType() {
        return actorType;
    }

    public boolean isInitialSurrender() {
        return initialSurrender;
    }

    public String getTriggerReason() {
        return triggerReason;
    }
}
