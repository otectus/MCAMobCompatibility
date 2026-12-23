package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge 1.20.1 event bindings for Surrender &amp; Retaliation.
 *
 * <p>Evaluates {@link LivingDamageEvent} at {@code LOWEST} (post-mitigation damage prior to
 * subtraction) and tracks {@link AttackEntityEvent} per tick so incidental sweep hits never count
 * as direct primary melee swings.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class SurrenderEvents {

    private SurrenderEvents() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerAttack(AttackEntityEvent event) {
        SurrenderSystem.onPlayerAttackStart(event.getEntity(), event.getTarget());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamaged(LivingDamageEvent event) {
        if (event.getEntity() instanceof Mob mob && !mob.level().isClientSide) {
            float actualHealthDamage = Math.max(0.0F, event.getAmount() - mob.getAbsorptionAmount());
            float remainingHealth = mob.getHealth() - actualHealthDamage;
            SurrenderSystem.onMobDamaged(mob, event.getSource(), actualHealthDamage, remainingHealth);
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
        if (SurrenderSystem.shouldCancelTargetChange(event.getEntity(), event.getNewTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        if (SurrenderSystem.shouldCancelNonPlayerAttack(event.getEntity(), event.getSource())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.isCanceled() || event.getLevel().isClientSide || event.loadedFromDisk()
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
            event.setImpactResult(ProjectileImpactEvent.ImpactResult.SKIP_ENTITY);
        }
    }
}
