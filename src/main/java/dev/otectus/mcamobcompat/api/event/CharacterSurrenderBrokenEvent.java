package dev.otectus.mcamobcompat.api.event;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.eventbus.api.Event;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.UUID;

/**
 * Fired on the Forge game bus (server side) when a surrendered character breaks truce to retaliate
 * after taking a subsequent damaging attack, or refreshes retaliation under further attack.
 */
public class CharacterSurrenderBrokenEvent extends Event {

    private final ServerLevel level;
    private final Mob actor;
    @Nullable
    private final Villager identity;
    private final UUID characterUuid;
    private final String adapter;
    private final String actorType;
    private final LivingEntity aggressor;
    @Nullable
    private final ServerPlayer aggressorPlayer;
    private final int betrayalCount;
    private final int retaliationTicks;
    private final boolean alreadyRetaliating;

    public CharacterSurrenderBrokenEvent(
            ServerLevel level,
            Mob actor,
            @Nullable Villager identity,
            UUID characterUuid,
            String adapter,
            String actorType,
            LivingEntity aggressor,
            @Nullable ServerPlayer aggressorPlayer,
            int betrayalCount,
            int retaliationTicks,
            boolean alreadyRetaliating) {
        this.level = Objects.requireNonNull(level, "level");
        this.actor = Objects.requireNonNull(actor, "actor");
        this.identity = identity;
        this.characterUuid = Objects.requireNonNull(characterUuid, "characterUuid");
        this.adapter = adapter == null ? "" : adapter;
        this.actorType = actorType == null ? "" : actorType;
        this.aggressor = Objects.requireNonNull(aggressor, "aggressor");
        this.aggressorPlayer = aggressorPlayer;
        this.betrayalCount = Math.max(0, betrayalCount);
        this.retaliationTicks = Math.max(0, retaliationTicks);
        this.alreadyRetaliating = alreadyRetaliating;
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

    public UUID getCharacterUuid() {
        return characterUuid;
    }

    public String getAdapter() {
        return adapter;
    }

    public String getActorType() {
        return actorType;
    }

    public LivingEntity getAggressor() {
        return aggressor;
    }

    @Nullable
    public ServerPlayer getAggressorPlayer() {
        return aggressorPlayer;
    }

    /** Total number of times this actor was struck while calmly surrendered. */
    public int getBetrayalCount() {
        return betrayalCount;
    }

    public int getRetaliationTicks() {
        return retaliationTicks;
    }

    /** True when the actor was already retaliating and this blow merely refreshed the timer. */
    public boolean isAlreadyRetaliating() {
        return alreadyRetaliating;
    }
}
