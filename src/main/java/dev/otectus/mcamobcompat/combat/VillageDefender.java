package dev.otectus.mcamobcompat.combat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * How one adapter's actors defend a village's people, with that adapter's own options and its own mod's
 * rules: Guard Villagers' guards under {@code [guard_villagers]}, Villager Recruits' recruits under
 * {@code [recruits]}. The bounded alert every defence obeys is {@code event.GuardAlerts}: only an actor with
 * no target of its own is ever redirected, and never more than {@link #maxAlerted} per attack.
 */
public interface VillageDefender {

    /** Whether this adapter's actors are alerted at all (its option, and its mod switched on). */
    boolean enabled();

    /** Whether an alert may name a player as the threat. */
    boolean againstPlayers();

    /** How far, in blocks, around the threatened person defenders are looked for. */
    int range();

    /** The most defenders of this adapter one attack alerts. */
    int maxAlerted();

    /**
     * Whether this idle actor takes up this threat now, by its own mod's rules and the orders its owner gave.
     * Asked only for an actor this adapter claims, with no target of its own.
     */
    boolean answers(Mob defender, LivingEntity threat);
}
