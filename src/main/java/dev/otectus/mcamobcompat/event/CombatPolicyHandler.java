package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.combat.CombatRelations;
import dev.otectus.mcamobcompat.destiny.ArrivalGuardTracker;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

/**
 * Applies the crossfire policy ({@code combat.CombatPolicy}) where a hit begins, so a protected hit never
 * happens at all: no damage, no knockback, no anger, no MCA hurt memory, no gossip, no crime report and no
 * guard alert, because each of those is downstream of the hit.
 *
 * <ul>
 *   <li>A projectile about to hit a protected body passes through it (its impact is cancelled), so a
 *       stray arrow can still reach the hostile mob behind the villager it would have struck.</li>
 *   <li>Any other protected hit -- a melee swing, a sweep, an area hit from a combat mod, a projectile
 *       another mod handles itself -- is cancelled at {@link LivingIncomingDamageEvent}, first of all listeners.</li>
 * </ul>
 *
 * <p>Both sides of every hit are resolved first: a projectile to its shooter, a hidden identity to its
 * actor. A relayed hit onto an identity is the damage relay's own and is never judged again. The checks
 * are gated cheaply, because both events fire for every hit in the world: only an NPC's hit on an NPC is
 * ever looked at further.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class CombatPolicyHandler {

    private CombatPolicyHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (projectile.level().isClientSide || !(event.getRayTraceResult() instanceof EntityHitResult hit)
                || !npc(projectile.getOwner()) || !npc(hit.getEntity())) {
            return;
        }
        CombatRelations.Hit resolved = CombatRelations.resolve(projectile, hit.getEntity());
        if (resolved != null && resolved.protectedHit()) {
            event.setCanceled(true);
            McaMobCompat.debug("A projectile from {} passed through protected {}", resolved.attacker().getName().getString(),
                    resolved.victim().getName().getString());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttack(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || GuardDamageRelayHandler.isRelaying(victim)) {
            return;
        }
        Entity source = event.getSource().getDirectEntity() != null ? event.getSource().getDirectEntity()
                : event.getSource().getEntity();
        Entity attacker = source instanceof Projectile projectile && projectile.getOwner() != null
                ? projectile.getOwner() : event.getSource().getEntity();
        if (!npc(attacker) || !npc(victim)) {
            return;
        }
        CombatRelations.Hit hit = CombatRelations.resolve(source, victim);
        if (hit != null && hit.protectedHit()) {
            event.setCanceled(true);
            McaMobCompat.debug("Cancelled {}'s {} hit on {} ({})", hit.attacker().getName().getString(),
                    hit.relation().name().toLowerCase(java.util.Locale.ROOT), hit.victim().getName().getString(),
                    hit.victimKind().name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTargetChange(LivingChangeTargetEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide
                && ArrivalGuardTracker.isProtectedFrom(mob, event.getNewAboutToBeSetTarget())) {
            event.setNewAboutToBeSetTarget(null);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() != null && !event.getEntity().level().isClientSide) {
            ArrivalGuardTracker.onPlayerAggression(event.getEntity().getUUID());
        }
    }

    /** The cheap gate: an MCA villager, or a mob a character adapter claims. Never a player. */
    private static boolean npc(Entity entity) {
        if (!(entity instanceof Mob mob) || entity instanceof Player) {
            return false;
        }
        return McaEntities.isMcaVillager(mob) || NativeCharacterAdapters.claimant(mob) != null;
    }
}
