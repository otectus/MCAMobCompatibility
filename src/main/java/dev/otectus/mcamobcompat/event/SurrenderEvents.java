package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;

/**
 * NeoForge 1.21.1 event bindings for Surrender &amp; Retaliation.
 *
 * <p>Evaluates {@link LivingDamageEvent.Post} (after health subtraction and all mitigation) and tracks
 * {@link AttackEntityEvent} per tick so incidental sweep hits never count as direct primary melee swings.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class SurrenderEvents {

    private SurrenderEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerAttack(AttackEntityEvent event) {
        SurrenderSystem.onPlayerAttackStart(event.getEntity(), event.getTarget());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamaged(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide) {
            SurrenderSystem.onMobDamaged(mob, event.getSource(), event.getNewDamage(), mob.getHealth());
        }
    }

    @SubscribeEvent
    public static void onEquipmentChanged(LivingEquipmentChangeEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide) {
            SurrenderSystem.onEquipmentChanged(mob, event.getSlot(), event.getFrom(), event.getTo());
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (SurrenderSystem.shouldCancelTargetChange(event.getEntity(), event.getNewAboutToBeSetTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingIncomingDamage(LivingIncomingDamageEvent event) {
        if (SurrenderSystem.shouldCancelNonPlayerAttack(event.getEntity(), event.getSource())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide || event.loadedFromDisk()
                || !SurrenderSystem.hasActiveActors()) {
            return;
        }
        if (SurrenderSystem.shouldCancelSummonOrProjectile(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Projectile projectile = event.getProjectile();
        if (!projectile.level().isClientSide
                && event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof Mob victim
                && dev.otectus.mcamobcompat.surrender.SurrenderState.isCalm(victim)
                && !(projectile.getOwner() instanceof Player)) {
            event.setCanceled(true);
        }
    }
}
