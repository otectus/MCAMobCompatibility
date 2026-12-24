package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityStruckByLightningEvent;
import net.neoforged.neoforge.event.entity.living.LivingConversionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Makes MCA feel a hit that landed on a guard, and a death that really happened to one.
 *
 * <p>The guard takes the damage -- it is the entity with the model, the armour and the health bar --
 * but MCA, MCACrime and MCAReputation all watch for a <em>villager</em> being hurt or killed. So each
 * hit is replayed onto the hidden proxy with the same damage source, which is what makes an assault
 * on a guard an assault on a villager to every addon in the suite, and what lets MCA apply its own
 * memory penalty instead of a second scale invented here.
 *
 * <p><b>Final damage, exactly once.</b> The relay listens to {@link LivingDamageEvent.Post} at
 * {@code LOWEST}, which on NeoForge carries the health damage after armour, enchantments, absorption
 * and every other mod's mitigation, and only for a hit nothing cancelled. The proxy receives that
 * exact amount (its own mitigation is overridden for the relay) and is topped back up afterwards,
 * so relayed hits never accumulate into a death. The identity's snapshot of MCA's hearts is taken
 * straight after each relay, so a heart penalty MCA applied for the hit is on record at once.
 *
 * <p><b>Death is confirmed, not assumed.</b> A hit that would be lethal is held until the end of the
 * server tick, when the guard's real outcome is known: a totem of undying or a listener that cancels
 * the death leaves a living guard, and killing its MCA identity then would be unrecoverable. A death
 * that stands is relayed once, through {@code hurt} rather than {@code kill} -- {@code kill()}
 * hides the killer, and MCACrime and MCAReputation read the damage source to decide who murdered a
 * villager -- and the link is released only once the proxy is really dying, so MCA's own death
 * handling (family tree, grave, village announcement) runs undisturbed. A relayed death another mod
 * cancels is never retried: MCA's own death override may already have run its relationship
 * callbacks, and the link is kept for an operator to look at.
 *
 * <p>Nothing else may damage a proxy. It stands in lava, in fire and in front of whatever is
 * attacking the guard, with no AI to get out of the way; without a veto it would die of a fall the
 * guard walked off and take the guard's MCA identity with it. The one exception is damage that
 * bypasses invulnerability -- an operator's {@code /kill}, the void -- which is how a proxy is
 * deliberately removed.
 *
 * <p><b>Every adapter's actors, one rule each.</b> Since 0.3.0 the relay covers recruits and workers
 * as well as guards. Battle is not assault: a hit from somebody a recruit is fighting, or who is
 * fighting its side, lands natively and stays a native matter -- no MCA heart penalty, no crime -- and
 * a recruit killed in such a fight dies to MCA without a named killer, so its family still mourns and
 * nobody is charged with murder for a war. The adapter decides ({@code relaysSocialConsequences}).
 * The actor drops its own loot and experience natively; an identity drops nothing, except that an
 * enlisted person's own possessions -- theirs since before the role -- fall where they died.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class GuardDamageRelayHandler {

    /** The relay in progress on this thread: which proxy, and the exact health damage it must take. */
    private record Relay(Villager proxy, float amount) {
    }

    /** A potentially lethal hit, held until the guard's real outcome is known. */
    private record Hit(Mob guard, Villager proxy, DamageSource source, float amount) {
    }

    /** A guard death, held until nothing can cancel it any more. */
    private record Death(Mob guard, DamageSource source, LivingDeathEvent event) {
    }

    /** Refused direct melee hit against a proxy on this server tick, scoped to that proxy and its paired actor. */
    record RefusedMelee(UUID attacker, UUID proxyUuid, UUID actorUuid, long gameTime) {
    }

    private static final ThreadLocal<Relay> ACTIVE = new ThreadLocal<>();
    private static final ThreadLocal<RefusedMelee> LAST_REFUSED_MELEE = new ThreadLocal<>();
    private static final List<Hit> SURVIVAL_CHECKS = new ArrayList<>();
    private static final Map<UUID, Death> DEATHS = new LinkedHashMap<>();

    private GuardDamageRelayHandler() {
    }

    /** Whether this entity is the proxy currently receiving a relayed hit. */
    public static boolean isRelaying(Entity entity) {
        Relay relay = ACTIVE.get();
        return relay != null && relay.proxy() == entity;
    }

    /** The guard took final health damage: relay it now, or hold it if it may be lethal. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGuardDamaged(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || event.getNewDamage() <= 0.0F || !(victim instanceof Mob guard)
                || McaEntities.isMcaVillager(guard) || isRelaying(guard)) {
            return;
        }
        if (NativeCharacterAdapters.claimant(guard) == null
                && !GuardIdentityStore.hasRecord(guard.getServer(), guard.getUUID())) {
            return;
        }
        if (!guard.getPersistentData().hasUUID(GuardProxy.KEY_PROXY) && !CharacterBridge.isBridgedActor(guard)) {
            return;
        }
        Villager proxy = GuardProxy.proxyOf(guard);
        if (proxy == null || !proxy.isAlive()) {
            return;
        }
        dev.otectus.mcamobcompat.character.InteractionAttention.onActorDamaged(
                guard, responsible(event.getSource()) instanceof LivingEntity);
        if (!socialConsequences(guard, event.getSource())) {
            return;
        }
        // Post runs after the health change, so a hit that may be lethal has already brought it to 0.
        float amount = event.getNewDamage();
        if (guard.getHealth() <= 0.0F) {
            SURVIVAL_CHECKS.add(new Hit(guard, proxy, event.getSource(), amount));
            return;
        }
        relay(proxy, event.getSource(), Math.min(amount, proxy.getMaxHealth() - 1.0F), false);
        GuardIdentityStore.synchronize(guard);
    }

    /** Records a guard's death, to be confirmed at the end of the tick. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGuardDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || !(victim instanceof Mob guard) || McaEntities.isMcaVillager(guard)
                || isRelaying(guard) || victim.getServer() == null) {
            return;
        }
        if (GuardIdentityStore.get(victim.getServer()).find(guard.getUUID()) != null) {
            DEATHS.put(guard.getUUID(), new Death(guard, event.getSource(), event));
        }
    }

    /** Settles every held death and lethal hit, once the tick's outcomes are final. */
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        LAST_REFUSED_MELEE.remove();
        if (DEATHS.isEmpty() && SURVIVAL_CHECKS.isEmpty()) {
            return;
        }
        for (Death death : List.copyOf(DEATHS.values())) {
            Mob guard = death.guard();
            if (death.event().isCanceled() || guard.isAlive()
                    || (guard.isRemoved() && guard.getRemovalReason() != Entity.RemovalReason.KILLED)) {
                DEATHS.remove(guard.getUUID());
            } else if (guard.isDeadOrDying() || guard.getRemovalReason() == Entity.RemovalReason.KILLED) {
                finishDeath(guard, death.source());
            }
        }
        for (Hit hit : List.copyOf(SURVIVAL_CHECKS)) {
            if (hit.guard().isAlive() && hit.proxy().isAlive()) {
                relay(hit.proxy(), hit.source(), Math.min(hit.amount(), hit.proxy().getMaxHealth() - 1.0F), false);
                GuardIdentityStore.synchronize(hit.guard());
            }
        }
        SURVIVAL_CHECKS.clear();
    }

    /**
     * The guard was removed as killed. Settles its death now if it is still held; if no death was
     * ever announced for it (another mod swallowed the event but the guard died anyway), settles it
     * with the last damage it took.
     */
    public static void confirmRemoval(Mob guard) {
        Death death = DEATHS.get(guard.getUUID());
        if (death != null) {
            finishDeath(guard, death.source());
            return;
        }
        if (guard.getServer() == null || GuardProxy.proxyOf(guard) == null) {
            return;
        }
        var entry = GuardIdentityStore.get(guard.getServer()).find(guard.getUUID());
        if (entry != null && !entry.deceased()) {
            DamageSource last = guard.getLastDamageSource();
            finishDeath(guard, last != null ? last : guard.damageSources().generic());
        }
    }

    /**
     * Whether a hit counts to MCA as an assault on the person, by the actor's adapter. The adapter is asked
     * about the entity <em>responsible</em> -- the shooter of an arrow, the igniter of an explosion, the mob
     * that swung -- so a projectile never slips past a policy for not being its owner. A hostile role's
     * person is never assaulted: fighting a raider is not a crime, whoever lands the blow.
     */
    private static boolean socialConsequences(Mob guard, DamageSource source) {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(guard);
        if (adapter != null && (!adapter.mcaSocialBehavior() || adapter.hostileRole())) {
            return false;
        }
        Entity responsible = responsible(source);
        return adapter == null || responsible == null || adapter.relaysSocialConsequences(guard, responsible);
    }

    /** The entity responsible for a hit: its owner or causing entity, else whatever struck directly. */
    public static Entity responsible(DamageSource source) {
        if (source == null) {
            return null;
        }
        return source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
    }

    /** MCA's outlaw profession: the one MCA itself calls hostile ({@code VillagerEntityMCA#isHostile}). */
    private static final net.minecraft.resources.ResourceLocation OUTLAW =
            McaMobCompat.location(dev.otectus.mcamobcompat.util.ModIds.MCA, "outlaw");

    /**
     * Enters a hostile role's person into MCA as an outlaw for its death, so MCA's own death takes its
     * hostile-villager branch: nobody nearby mourns a raider, no village's tombstone takes its body, and MCA
     * itself clears the family-tree entries of one nobody remembers. Only at the moment of a confirmed death;
     * never while alive, where MCA's guards would hunt an outlaw's hidden person. MCA does not reroll the
     * person's clothes for this change.
     */
    public static void markHostileForDeath(Villager person) {
        net.minecraft.world.entity.npc.VillagerProfession outlaw =
                net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getOptional(OUTLAW).orElse(null);
        if (outlaw != null && OUTLAW.equals(net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(outlaw))
                && person.getVillagerData().getProfession() != outlaw) {
            person.setVillagerData(person.getVillagerData().setProfession(outlaw));
        }
    }

    private static void finishDeath(Mob guard, DamageSource relayedSource) {
        // A death in battle is still a death to MCA -- family, grave, announcement -- but with no named
        // killer, so no crime or reputation penalty is invented for a fight the native mod started.
        DamageSource source = socialConsequences(guard, relayedSource) ? relayedSource : guard.damageSources().generic();
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(guard);
        boolean hostile = adapter != null && adapter.hostileRole();
        boolean visualOnly = adapter != null && !adapter.mcaSocialBehavior();
        DEATHS.remove(guard.getUUID());
        Villager proxy = GuardProxy.proxyOf(guard);
        GuardIdentityData data = null;
        GuardIdentityData.Entry entry = null;
        if (guard.getServer() != null) {
            data = GuardIdentityStore.get(guard.getServer());
            data.markDeceased(guard.getUUID(), guard.level().getGameTime());
            entry = data.find(guard.getUUID());
            if (proxy == null && entry != null && entry.proxyUuid() != null) {
                // The person is not loaded. Their death is owed, durably, until they load: no living,
                // hidden orphan is left behind a body that died.
                dev.otectus.mcamobcompat.character.RecoveryOperations.deferDeath(guard.getServer(), entry, source,
                        source == relayedSource);
            }
        }
        GuardProxySync.forget(guard);
        if (proxy == null) {
            return;
        }
        // A raider or visual-only proxy nobody ever met leaves no record behind once MCA drops it; read while it lives.
        boolean disposable = (hostile || visualOnly) && entry != null
                && dev.otectus.mcamobcompat.character.CharacterDepartures.disposable(entry, proxy);
        if (visualOnly && disposable) {
            dev.otectus.mcamobcompat.network.ProxyPairs.broadcastRemoval(guard, proxy);
            if (dev.otectus.mcamobcompat.mca.McaBinding.hasHomeVillage(proxy)) {
                dev.otectus.mcamobcompat.mca.McaBinding.leaveHome(proxy);
            }
            dev.otectus.mcamobcompat.mca.McaBinding.rollbackSpawn(proxy);
            GuardProxy.unlink(guard);
            proxy.discard();
            if (data != null) {
                data.forgetDisposable(entry);
            }
            McaMobCompat.debug("Retired visual-only proxy {} for {} with no MCA relationship.", proxy.getUUID(), guard.getUUID());
            return;
        }
        if (proxy.isAlive()) {
            if (hostile) {
                markHostileForDeath(proxy);
            }
            relay(proxy, source, proxy.getMaxHealth() + 1.0F, true);
        }
        if (proxy.isDeadOrDying() || proxy.isRemoved()) {
            // The last snapshot of MCA's hearts, while the link can still reach them.
            GuardIdentityStore.synchronize(guard);
            GuardProxy.unlink(guard);
            if (disposable && data != null && data.forgetDisposable(entry)) {
                McaMobCompat.debug("Raider {} died met by nobody; its record was not kept.", guard.getUUID());
            }
            McaMobCompat.debug("Relayed the death of bridged guard {} onto proxy {}", guard.getUUID(), proxy.getUUID());
        } else {
            McaMobCompat.LOGGER.warn("Guard {} died but its MCA proxy {} rejected the death; keeping the link "
                    + "for diagnosis rather than retrying.", guard.getUUID(), proxy.getUUID());
        }
    }

    /**
     * A death owed since the actor died while its person was not loaded, applied now that the person is:
     * through {@code hurt}, like any relayed death, so MCA's own death handling runs. Answers whether the
     * person is dying; false when another mod cancelled it, which is never retried.
     */
    public static boolean applyDeferredDeath(Villager person, DamageSource source) {
        if (person == null || !person.isAlive()) {
            return person != null;
        }
        relay(person, source, person.getMaxHealth() + 1.0F, true);
        return person.isDeadOrDying() || person.isRemoved();
    }

    private static void relay(Villager proxy, DamageSource source, float amount, boolean lethal) {
        if (amount <= 0.0F) {
            return;
        }
        Relay previous = ACTIVE.get();
        boolean invulnerable = proxy.isInvulnerable();
        ACTIVE.set(new Relay(proxy, amount));
        try {
            proxy.setInvulnerable(false);
            proxy.invulnerableTime = 0;
            proxy.setHealth(proxy.getMaxHealth());
            proxy.hurt(source, amount);
        } finally {
            // A callback may legitimately have killed the proxy. Never revive it here.
            if (!lethal && proxy.isAlive() && !proxy.isDeadOrDying()) {
                proxy.setHealth(proxy.getMaxHealth());
            }
            proxy.setInvulnerable(invulnerable);
            if (previous == null) {
                ACTIVE.remove();
            } else {
                ACTIVE.set(previous);
            }
        }
    }

    /** The proxy takes exactly the relayed amount: none of its own mitigation applies. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void relayExactAmount(LivingDamageEvent.Pre event) {
        Relay relay = ACTIVE.get();
        if (relay != null && relay.proxy() == event.getEntity()) {
            event.getEntity().setAbsorptionAmount(0.0F);
            event.setNewDamage(relay.amount());
        }
    }

    /**
     * Whether a hit on this villager is one its own {@code hurt} must refuse before MCA reacts to it: a hidden
     * person takes nothing but this mod's relay, or damage that bypasses invulnerability (an operator's
     * {@code /kill}, the void). Server side; the person's hurt hook ({@code hook.mixin.McaProxyHurtHook}) asks
     * it at the head of MCA's own override. {@link #onProxyAttacked} applies the same rule later, where the hook
     * did not land.
     */
    public static boolean refusesDirectHit(Object entity, DamageSource source) {
        if (!(entity instanceof Villager person) || person.level().isClientSide || source == null
                || isRelaying(person) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || !GuardProxy.isProxy(person)) {
            return false;
        }
        dev.otectus.mcamobcompat.hook.Hooks.called(dev.otectus.mcamobcompat.hook.Hooks.MCA_PROXY_HURT);
        recordRefusedMelee(person, source);
        return true;
    }

    /** Prevents lightning strikes near a bridged character from hitting/converting its hidden proxy villager into a witch. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onProxyStruckByLightning(EntityStruckByLightningEvent event) {
        if (GuardProxy.isProxy(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Defense in depth: never let any vanilla/modded conversion discard or transmute a hidden proxy villager. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onProxyConversion(LivingConversionEvent.Pre event) {
        if (GuardProxy.isProxy(event.getEntity())) {
            event.setCanceled(true);
            event.setConversionTimer(0);
        }
    }

    /** Nothing but a relay, or damage that bypasses invulnerability, may reach a proxy. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onProxyAttacked(LivingIncomingDamageEvent event) {
        LivingEntity victim = event.getEntity();
        DamageSource source = event.getSource();
        if (victim.level().isClientSide) {
            return;
        }
        if (!McaEntities.isMcaVillager(victim) || !GuardProxy.isProxy(victim)) {
            RefusedMelee refused = LAST_REFUSED_MELEE.get();
            if (refused != null) {
                long now = victim.level().getGameTime();
                if (refused.gameTime() != now) {
                    LAST_REFUSED_MELEE.remove();
                } else if (source.getEntity() != null && refused.attacker().equals(source.getEntity().getUUID())) {
                    boolean directMelee = isVanillaDirectMelee(source);
                    if (directMelee) {
                        LAST_REFUSED_MELEE.remove();
                    } else if (shouldCancelFollowUp(refused, victim.getUUID(), source.getEntity().getUUID(), now, false)) {
                        // Secondary follow-up spawned immediately after a refused proxy melee hit (e.g. Goety chain lightning)
                        // targeting that same proxy or its paired actor -- never unrelated mobs.
                        event.setCanceled(true);
                    }
                }
            }
            return;
        }
        if (isRelaying(victim) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        recordRefusedMelee(victim, source);
        event.setCanceled(true);
    }

    static boolean shouldCancelFollowUp(RefusedMelee refused, UUID victimUuid, UUID attackerUuid,
                                        long gameTime, boolean directMelee) {
        if (refused == null || victimUuid == null || attackerUuid == null || directMelee
                || refused.gameTime() != gameTime || !refused.attacker().equals(attackerUuid)) {
            return false;
        }
        return victimUuid.equals(refused.proxyUuid())
                || (refused.actorUuid() != null && victimUuid.equals(refused.actorUuid()));
    }

    private static void recordRefusedMelee(Entity proxy, DamageSource source) {
        if (isVanillaDirectMelee(source) && source.getEntity() != null) {
            UUID actorUuid = proxy instanceof Villager villager ? GuardProxy.linkedGuardUuid(villager) : null;
            LAST_REFUSED_MELEE.set(new RefusedMelee(
                    source.getEntity().getUUID(), proxy.getUUID(), actorUuid, proxy.level().getGameTime()));
        }
    }

    private static boolean isVanillaDirectMelee(DamageSource source) {
        return source != null && source.getEntity() != null && source.getDirectEntity() == source.getEntity()
                && (source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
                || source.is(DamageTypes.PLAYER_ATTACK));
    }

    /**
     * The visible actor drops the combat loot; an identity drops nothing of its own -- except an
     * enlisted person, whose own possessions are theirs and fall where they died.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void proxyLoot(LivingDropsEvent event) {
        if (GuardProxy.isProxy(event.getEntity()) && !enlistedPerson(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    private static boolean enlistedPerson(LivingEntity identity) {
        if (identity.getServer() == null) {
            return false;
        }
        GuardIdentityData.Entry entry = GuardIdentityStore.get(identity.getServer()).findByProxy(identity.getUUID());
        if (entry == null) {
            // The link is released once the death is relayed; the person's own stamp still says who they are.
            return identity.getPersistentData().contains(dev.otectus.mcamobcompat.character.CharacterTransitions.KEY_CIVILIAN);
        }
        return entry.origin() == CharacterOrigin.ENLISTED_PERSON;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void proxyExperience(LivingExperienceDropEvent event) {
        if (GuardProxy.isProxy(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    /** Drops every held relay; called when the server stops. */
    public static void clear() {
        DEATHS.clear();
        SURVIVAL_CHECKS.clear();
        ACTIVE.remove();
        LAST_REFUSED_MELEE.remove();
    }
}
