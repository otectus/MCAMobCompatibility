package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Makes a village's defenders defend MCA villagers -- and the civilians among the characters, Villager
 * Workers' workers -- and stops them attacking MCA villagers.
 *
 * <p>Both halves close the same gap. Guard Villagers decides who to protect and who not to attack by
 * matching {@code Entity.getEncodeId()} against string lists in its own config, and both lists ship
 * naming {@code minecraft:villager}. An MCA villager encodes as {@code mca:male_villager}, so out of
 * the box it is on neither: guards will not come to its defence, and nothing stops them choosing it
 * as a target. Villager Recruits fights monsters near it on its own, but never goes to a villager's defence.
 * Neither reads entity-type tags for this, so the behaviour is mirrored here.
 *
 * <p>Every defender is reached through its adapter ({@code VillageDefender}, alerted by {@link GuardAlerts}):
 * Guard Villagers' guards under {@code [guard_villagers]}, Villager Recruits' recruits under
 * {@code [recruits]}, each by its own mod's rules -- a guard's own do-not-attack list, a recruit's stance, held
 * fire, ownership, team and diplomacy -- and commanded through vanilla {@code Mob.setTarget}. No native class
 * is named.
 *
 * <p>Friendly fire is stopped at both ends: a defender is stopped from <em>choosing</em> an MCA villager as a
 * target where its adapter's rule says so ({@code vetoesVillagerTarget}: a guard always, with
 * {@code preventGuardFriendlyFire}; a recruit or a worker only joining its owner's fight, with its own
 * {@code preventFriendlyFire}), and any damage a guard deals to one -- a stray arrow aimed at a zombie behind
 * it, a sweeping blow -- is cancelled before it lands. Every other NPC's stray hit is the crossfire policy's
 * ({@code CombatPolicyHandler}).
 *
 * <p>Deliberately not mirrored: appending the MCA villager ids to the Guard Villagers config lists
 * at runtime would be the smaller change, but writing to another mod's config file is exactly the
 * kind of reaching-in this mod refuses to do.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class GuardDefenseHandler {

    private GuardDefenseHandler() {
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        LivingEntity changer = event.getEntity();
        if (changer.level().isClientSide) {
            return;
        }
        LivingEntity newTarget = event.getNewAboutToBeSetTarget();
        if (defendedCivilian(newTarget)) {
            // A worker is a civilian of the village: a mob choosing it as its target is answered as for a villager.
            alertDefenders(newTarget, changer);
            return;
        }
        if (!McaEntities.isMcaVillager(newTarget) || isolated(newTarget)) {
            // An isolated person (a Pillager's, a trader's) is never a target at all (GuardProxyHandler cancels
            // the choice), so a mob that picked it neither attacked a villager nor needs a guard sent after it.
            return;
        }

        // A native NPC has just decided to attack an MCA villager: its adapter's friendly-fire rule decides.
        NativeCharacterAdapter adapter = changer instanceof Mob mob ? NativeCharacterAdapters.claimant(mob) : null;
        if (adapter != null && adapter.vetoesVillagerTarget((Mob) changer, newTarget)) {
            event.setCanceled(true);
            McaMobCompat.debug("Stopped {} from targeting the MCA villager {}",
                    changer.getName().getString(), newTarget.getName().getString());
            return;
        }
        if (MobCompatibilityAPI.isGuard(changer)) {
            // A guard doing its job is not an attack to answer.
            return;
        }

        // Something else has decided to attack an MCA villager. Call for help.
        alertDefenders(newTarget, changer);
    }

    /**
     * A guard's damage never lands on an MCA villager. Runs early so the villager takes no damage,
     * knockback or hurt reaction at all.
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onAttack(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !McaEntities.isMcaVillager(victim) || GuardProxy.isProxy(victim)) {
            return;
        }
        Entity source = event.getSource().getEntity();
        if (source instanceof LivingEntity attacker && attacker != victim && !McaEntities.isMcaVillager(attacker)
                && MobCompatibilityAPI.isGuard(attacker) && ModIntegrations.guardVillagers().preventsFriendlyFire()) {
            event.setCanceled(true);
            McaMobCompat.debug("Cancelled friendly fire from {} on the MCA villager {}",
                    attacker.getName().getString(), victim.getName().getString());
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingDamageEvent.Pre event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(event.getSource().getEntity() instanceof LivingEntity attacker)) {
            return;
        }
        if (defendedCivilian(victim)) {
            alertDefenders(victim, attacker);
            return;
        }
        if (!McaEntities.isMcaVillager(victim) || hostileIdentity(victim) || civilianIdentity(victim)) {
            // A raider's person is never a villager to defend, whoever hurt it; and a worker's person, hurt as its
            // worker's hit is relayed, was answered at the worker itself.
            return;
        }
        alertDefenders(victim, attacker);
    }

    /** Whether this is the hidden person of an actor whose adapter isolates it from every target choice. */
    private static boolean isolated(LivingEntity entity) {
        if (!GuardProxy.isProxy(entity)) {
            return false;
        }
        Mob actor = GuardProxy.guardOf(entity);
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.claimant(actor);
        return adapter != null && adapter.isolatesIdentity();
    }

    /** Whether this is the hidden person of an actor whose native role is hostile (a Pillager's). */
    private static boolean hostileIdentity(LivingEntity entity) {
        if (!GuardProxy.isProxy(entity)) {
            return false;
        }
        Mob actor = GuardProxy.guardOf(entity);
        NativeCharacterAdapter adapter = actor == null ? null : NativeCharacterAdapters.claimant(actor);
        return adapter != null && adapter.hostileRole();
    }

    /** Whether this is the hidden person of an actor defended as a civilian in its own right (a worker's). */
    private static boolean civilianIdentity(LivingEntity entity) {
        if (!GuardProxy.isProxy(entity)) {
            return false;
        }
        Mob actor = GuardProxy.guardOf(entity);
        return defendedCivilian(actor);
    }

    /** Whether this is a native actor its village defends as an MCA villager: a worker or peaceful villager. */
    private static boolean defendedCivilian(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || McaEntities.isMcaVillager(mob)) {
            return false;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(mob);
        return adapter != null && adapter.mcaSocialBehavior() && adapter.defendedAsCivilian(mob);
    }

    /**
     * Points nearby defenders at whoever is attacking this villager or civilian, each adapter within its own
     * range and cap. See {@link GuardAlerts} for the rules every alert obeys.
     */
    private static void alertDefenders(LivingEntity victim, LivingEntity attacker) {
        if (attacker == null || attacker == victim || !attacker.isAlive()) {
            return;
        }
        // A squabble between villagers, a calm surrendered actor, or a guard already doing its job is not an attack to answer.
        if (McaEntities.isMcaVillager(attacker) || MobCompatibilityAPI.isGuard(attacker)
                || SurrenderState.isCalm(attacker)) {
            return;
        }
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        int alerted = GuardAlerts.alert(level, victim, attacker);
        if (alerted > 0) {
            McaMobCompat.debug("Alerted {} defender(s) to {} attacking {}",
                    alerted, attacker.getName().getString(), victim.getName().getString());
        }
    }
}
