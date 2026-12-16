package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.combat.VillageDefender;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.Comparator;
import java.util.List;

/**
 * Points nearby defenders at a threat to a village's people, boundedly: Guard Villagers' guards and Villager
 * Recruits' recruits, each through its own adapter's {@link VillageDefender} -- its own options and its own
 * mod's rules (a guard's own {@code canAttack} and do-not-attack list; a recruit's stance, held fire,
 * ownership, team and diplomacy).
 *
 * <p>Shared by the villager-defence handler and the creeper-awareness handler, so every alert obeys the same
 * rules: only a defender with no target of its own is redirected (an ongoing fight is never interrupted),
 * never an MCA villager and never a hidden person, a player only where that adapter's option allows it, and
 * never more than that adapter's cap -- the nearest first -- so one mob in a large village cannot start a
 * village-wide pathfinding storm. Defenders are commanded through vanilla {@code Mob.setTarget}, which each
 * native mod's own goals then carry out; no native class is named.
 */
public final class GuardAlerts {

    private GuardAlerts() {
    }

    /**
     * Alerts every adapter's idle defenders around {@code centre} -- within that adapter's range, up to its cap
     * -- to {@code threat}. Returns how many were alerted.
     */
    public static int alert(ServerLevel level, LivingEntity centre, LivingEntity threat) {
        if (level == null || centre == null || threat == null || !threat.isAlive()
                || SurrenderState.isCalm(threat)) {
            return 0;
        }
        int alerted = 0;
        for (NativeCharacterAdapter adapter : NativeCharacterAdapters.all()) {
            VillageDefender defender = adapter.villageDefender();
            if (defender == null || !adapter.mcaSocialBehavior() || !defender.enabled()
                    || (threat instanceof Player && !defender.againstPlayers())) {
                continue;
            }
            alerted += alert(level, centre, threat, adapter, defender);
        }
        return alerted;
    }

    private static int alert(ServerLevel level, LivingEntity centre, LivingEntity threat, NativeCharacterAdapter adapter,
                             VillageDefender defender) {
        int max = defender.maxAlerted();
        if (max <= 0) {
            return 0;
        }
        AABB search = centre.getBoundingBox().inflate(defender.range());
        List<Mob> candidates = level.getEntitiesOfClass(Mob.class, search, mob ->
                mob != threat
                        && mob != centre
                        && mob.isAlive()
                        && mob.getTarget() == null
                        && !McaEntities.isMcaVillager(mob)
                        && !GuardProxy.isProxy(mob)
                        && NativeCharacterAdapters.claimant(mob) == adapter);
        candidates.sort(Comparator.comparingDouble(mob -> mob.distanceToSqr(centre)));
        int alerted = 0;
        for (Mob mob : candidates) {
            if (alerted >= max) {
                break;
            }
            if (!defender.answers(mob, threat)) {
                continue;
            }
            mob.setTarget(threat);
            if (mob.getTarget() == threat) {
                alerted++;
            }
        }
        return alerted;
    }
}
