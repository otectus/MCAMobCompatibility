package dev.otectus.mcamobcompat.integration.vanilla;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.WanderingTrader;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The evidence a vanilla actor's discard is read against, gathered as it happens and never guessed
 * afterwards. Transient: everything here is re-observed within a tick of the actor loading.
 *
 * <ul>
 *   <li><b>A Pillager's despawn check.</b> Vanilla asks the loader whether a mob may despawn from inside
 *       {@code checkDespawn}, just before the mob ticks, and discards it right there if it may. The mob that
 *       was last asked about is remembered until its own tick starts, so a discard in between is that
 *       check's despawn, and a discard any later is not.</li>
 *   <li><b>A trader's timer.</b> A Wandering Trader leaves when its despawn delay counts down to zero; one
 *       from a spawn egg has no delay and never leaves by itself. Each loaded trader seen with a positive
 *       delay is remembered, from the start of its tick, before its own countdown runs.</li>
 * </ul>
 */
public final class VanillaDepartures {

    /** Mobs whose despawn check is currently running, until their own tick starts or the tick ends. */
    private static final Set<UUID> IN_DESPAWN_CHECK = ConcurrentHashMap.newKeySet();

    /** Loaded traders seen with a running departure timer. */
    private static final Set<UUID> TIMED = ConcurrentHashMap.newKeySet();

    private VanillaDepartures() {
    }

    /** The loader's despawn check is deciding about this mob now. */
    public static void noteDespawnCheck(Mob mob) {
        if (mob != null) {
            IN_DESPAWN_CHECK.add(mob.getUUID());
        }
    }

    /** This mob's own tick is starting: its despawn check, if any, is over. */
    public static void onTickStart(Mob mob) {
        if (mob != null) {
            IN_DESPAWN_CHECK.remove(mob.getUUID());
        }
        if (mob instanceof WanderingTrader trader && trader.getDespawnDelay() > 0) {
            TIMED.add(trader.getUUID());
        }
    }

    /**
     * The server tick is over. A despawn check removes its mob synchronously, inside the tick that asked, so
     * a mark still held now -- a Pillager whose tick did not follow its check, outside the entity-ticking
     * range -- can only mislabel a removal that comes later, such as a command between ticks.
     */
    public static void onServerTickEnd() {
        IN_DESPAWN_CHECK.clear();
    }

    /** Whether this mob is being discarded by the despawn check that just asked about it. */
    public static boolean inDespawnCheck(Mob mob) {
        return mob != null && IN_DESPAWN_CHECK.contains(mob.getUUID());
    }

    /** Whether this trader was seen with a running timer. */
    public static boolean hadTimer(Mob trader) {
        return trader != null && TIMED.contains(trader.getUUID());
    }

    /** Forgets an actor that left the world. */
    public static void forget(Mob mob) {
        if (mob != null) {
            UUID id = mob.getUUID();
            TIMED.remove(id);
            IN_DESPAWN_CHECK.remove(id);
        }
    }

    /** Drops everything; called when the server stops. */
    public static void clear() {
        TIMED.clear();
        IN_DESPAWN_CHECK.clear();
    }
}
