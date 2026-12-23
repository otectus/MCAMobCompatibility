package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.event.CharacterSurrenderBrokenEvent;
import dev.otectus.mcamobcompat.api.event.CharacterSurrenderedEvent;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterActions;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.SpawnProvenance;
import dev.otectus.mcamobcompat.integration.huntersreturn.HuntersReturnBridge;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates surrender triggers, AI/combat suppression, raid/patrol departure, defender disengagement,
 * retaliation cooldowns, and client state broadcasting for eligible hostile actors.
 */
public final class SurrenderSystem {

    private static final int WEAPON_LOSS_CONFIRM_TICKS = 3;
    private static final int HINT_COOLDOWN_TICKS = 100;
    private static final int PLAYER_AUTO_HINT_COOLDOWN_TICKS = 40;
    private static final double DEFENDER_DISENGAGE_RANGE = 48.0D;

    public static final TagKey<EntityType<?>> SURRENDER_ELITES =
            TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.id("surrender_elites"));
    public static final TagKey<EntityType<?>> SURRENDER_EXCLUDED =
            TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.id("surrender_excluded"));
    private static final TagKey<EntityType<?>> BOSSES_C =
            TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.location("c", "bosses"));
    private static final TagKey<EntityType<?>> BOSSES_FORGE =
            TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.location("forge", "bosses"));

    private static final class MeleeContext {
        final UUID targetUuid;
        final long gameTime;
        boolean consumed;

        MeleeContext(UUID targetUuid, long gameTime) {
            this.targetUuid = targetUuid;
            this.gameTime = gameTime;
        }
    }

    private record HintKey(UUID playerId, UUID actorId) {
    }

    private static final Map<UUID, MeleeContext> ACTIVE_MELEE = new ConcurrentHashMap<>();
    private static final Map<UUID, WeakReference<DamageSource>> TRIGGER_SOURCES = new ConcurrentHashMap<>();
    private static final Map<UUID, WeakReference<Mob>> ACTIVE_ACTORS = new ConcurrentHashMap<>();
    private static final Map<HintKey, Long> HINT_COOLDOWNS = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> PLAYER_AUTO_HINT_COOLDOWNS = new ConcurrentHashMap<>();

    private SurrenderSystem() {
    }

    /** Whether {@code actor} is tagged as an eligible elite or miniboss ({@code #mcamobcompat:surrender_elites}). */
    public static boolean isElite(Mob actor) {
        return actor != null && actor.getType().is(SURRENDER_ELITES);
    }

    /** Whether {@code actor} is hard-excluded from surrender (scripted bosses or untagged loader bosses). */
    public static boolean isExcludedFromSurrender(Mob actor) {
        if (actor == null) {
            return true;
        }
        EntityType<?> type = actor.getType();
        if (type.is(SURRENDER_EXCLUDED)) {
            return true;
        }
        return !type.is(SURRENDER_ELITES) && (type.is(BOSSES_C) || type.is(BOSSES_FORGE));
    }

    /**
     * Eligibility rule: an active, enabled character adapter claiming {@code actor} with
     * {@code hostileRole() == true}, excluding MCA villagers, NoAI dummies, and excluded bosses.
     */
    public static boolean isEligible(Mob actor) {
        if (!SurrenderConfig.enabled() || actor == null || !actor.isAlive() || actor.isRemoved()
                || actor.isNoAi() || McaEntities.isMcaVillager(actor) || isExcludedFromSurrender(actor)) {
            return false;
        }
        if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksSurrender(actor)) {
            return false;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        return adapter != null && adapter.allowsSurrender(actor);
    }

    /** Records the primary target of a player's melee swing so sweep hits can be excluded later. */
    public static void onPlayerAttackStart(Player player, Entity target) {
        if (player == null || target == null || player.level().isClientSide || GuardProxy.isProxy(target)) {
            return;
        }
        ACTIVE_MELEE.put(player.getUUID(), new MeleeContext(target.getUUID(), player.level().getGameTime()));
    }

    /** Evaluates the fresh-spawn unarmed chance once, right after native equipment initialization. */
    public static void onFreshSpawn(ServerLevel level, Mob actor) {
        if (level == null || actor == null || !GuardProxy.isPresentInLevel(level, actor)
                || actor.tickCount > 2 || SurrenderState.isSpawnRolled(actor)) {
            return;
        }
        if (!isEligible(actor)) {
            return;
        }
        boolean normallyArmed = SurrenderWeapons.isNormallyArmed(actor);
        if (normallyArmed) {
            SurrenderState.markHadUsableWeapon(actor);
        }
        // Active raid waves (MobSpawnType.EVENT / active raid) and persistent structure garrisons
        // (e.g., Woodland Mansion Vindicators) must never auto-surrender on tick 0 before combat.
        MobSpawnType spawnType = SpawnProvenance.of(actor);
        boolean activeRaidSpawn = spawnType == MobSpawnType.EVENT
                || (actor instanceof Raider raider && (raider.hasActiveRaid() || raider.getCurrentRaid() != null));
        boolean persistentOrStructureSpawn = spawnType == MobSpawnType.STRUCTURE || actor.isPersistenceRequired();
        if (activeRaidSpawn || persistentOrStructureSpawn) {
            SurrenderState.markSpawnRolled(actor);
            return;
        }
        boolean elite = isElite(actor);
        double roll = actor.getRandom().nextDouble();
        boolean startUnarmed = SurrenderPolicy.shouldStartUnarmed(
                SurrenderConfig.enabled(), true, elite, false, normallyArmed,
                SurrenderConfig.unarmedSpawnChance(), roll);
        SurrenderState.markSpawnRolled(actor);
        if (startUnarmed) {
            SurrenderWeapons.disarm(actor, false);
            enterSurrendered(level, actor, null, false, null, "spawn_unarmed");
            McaMobCompat.debug("Hostile actor {} ({}) spawned unarmed and surrendered.",
                    actor.getName().getString(), actor.getUUID());
        }
    }

    /** Evaluates melee surrender triggers and subsequent retaliation hits on final post-mitigation damage. */
    public static void onMobDamaged(Mob actor, DamageSource source, float actualDamage, float remainingHealth) {
        if (actor == null || source == null || !(actor.level() instanceof ServerLevel level)) {
            return;
        }
        if (!SurrenderConfig.enabled() || actualDamage <= 0.0F || remainingHealth <= 0.0F || !actor.isAlive()) {
            return;
        }
        if (!isEligible(actor)) {
            return;
        }
        SurrenderStage currentStage = SurrenderState.stage(actor);
        if (currentStage == SurrenderStage.NONE) {
            boolean primaryMelee = isDirectPrimaryPlayerMelee(source, actor);
            boolean elite = isElite(actor);
            boolean canHeavyDisarm = !elite && !SurrenderWeapons.isInnateAttacker(actor)
                    && SurrenderWeapons.hasAnyUsableWeapon(actor);
            SurrenderPolicy.MeleeDecision decision = SurrenderPolicy.evaluateMeleeHit(
                    SurrenderConfig.enabled(),
                    true,
                    elite,
                    canHeavyDisarm,
                    currentStage,
                    primaryMelee,
                    actualDamage,
                    remainingHealth,
                    actor.getMaxHealth(),
                    SurrenderConfig.disarmMinDamage(),
                    SurrenderConfig.disarmChance(),
                    SurrenderConfig.lowHealthFraction(),
                    SurrenderConfig.eliteLowHealthFraction(),
                    actor.getRandom().nextDouble());
            if (decision != SurrenderPolicy.MeleeDecision.NONE) {
                TRIGGER_SOURCES.put(actor.getUUID(), new WeakReference<>(source));
                SurrenderWeapons.disarm(actor, true);
                ServerPlayer player = source.getEntity() instanceof ServerPlayer sp ? sp : null;
                String triggerReason = decision == SurrenderPolicy.MeleeDecision.SURRENDER_LOW_HEALTH
                        ? "low_health"
                        : "melee_disarm";
                enterSurrendered(level, actor, player, true, player, triggerReason);
                McaMobCompat.debug("Hostile actor {} surrendered via {} (damage={}, remainingHealth={}).",
                        actor.getUUID(), decision, actualDamage, remainingHealth);
            }
            return;
        }

        boolean sameTrigger = wasTriggerDamageSource(actor, source);
        LivingEntity aggressor = resolveLivingAggressor(source, actor);
        int duration = SurrenderConfig.retaliationTicks();
        SurrenderPolicy.RetaliationDecision decision = SurrenderPolicy.evaluateRetaliationHit(
                SurrenderConfig.enabled(), currentStage, sameTrigger, aggressor != null,
                actualDamage, remainingHealth, duration);
        if (decision == SurrenderPolicy.RetaliationDecision.ENTER_OR_REFRESH) {
            enterRetaliating(level, actor, aggressor, duration);
        }
    }

    /** Per-tick maintenance for eligible hostile actors (goals, weapon-loss check, retaliation expiry). */
    public static void onEligibleActorTick(ServerLevel level, Mob actor) {
        if (level == null || actor == null || !actor.isAlive()) {
            return;
        }
        if (!SurrenderConfig.enabled()) {
            if (SurrenderState.hasRecord(actor)) {
                restoreAndClear(actor);
            }
            return;
        }
        if (!SurrenderState.isSpawnRolled(actor) && actor.tickCount > 2) {
            // Disk-loaded or pre-0.4.0 actor: mark rolled without rolling fresh-spawn disarm.
            SurrenderState.markSpawnRolled(actor);
        }
        if (!isEligible(actor)) {
            if (SurrenderState.isActive(actor)) {
                restoreAndClear(actor);
            }
            return;
        }

        SurrenderStage stage = SurrenderState.stage(actor);
        if (stage == SurrenderStage.NONE) {
            boolean hasWeapon = SurrenderWeapons.hasAnyUsableWeapon(actor);
            if (hasWeapon) {
                SurrenderState.markHadUsableWeapon(actor);
                SurrenderState.resetWeaponLostTicks(actor);
                return;
            }
            boolean elite = isElite(actor);
            if (!elite
                    && !SurrenderState.isDisarmed(actor)
                    && SurrenderWeapons.isWeaponDependent(actor)
                    && SurrenderState.hadUsableWeapon(actor)) {
                boolean busy = actor.isUsingItem() || (actor instanceof Witch witch && witch.isDrinkingPotion());
                if (busy) {
                    SurrenderState.resetWeaponLostTicks(actor);
                    return;
                }
                int lostTicks = SurrenderState.incrementWeaponLostTicks(actor);
                if (SurrenderPolicy.shouldSurrenderOnWeaponLoss(
                        true, true, elite, stage, false, true, true, false, false,
                        lostTicks, WEAPON_LOSS_CONFIRM_TICKS)) {
                    SurrenderState.setDisarmed(actor, true);
                    SurrenderState.snapshotPickupLoot(actor);
                    actor.setCanPickUpLoot(false);
                    ServerPlayer combatCause = actor.getKillCredit() instanceof ServerPlayer sp
                            && sp.level() == level
                            && actor.distanceToSqr(sp) <= 32.0D * 32.0D
                            ? sp
                            : null;
                    enterSurrendered(level, actor, nearestPlayer(level, actor, 16.0D), true,
                            combatCause, "weapon_loss");
                    McaMobCompat.debug("Weapon-dependent actor {} surrendered after losing its last usable weapon.",
                            actor.getUUID());
                }
            }
            return;
        }

        ACTIVE_ACTORS.put(actor.getUUID(), new WeakReference<>(actor));
        if (SurrenderState.isDisarmed(actor) && actor.canPickUpLoot()) {
            actor.setCanPickUpLoot(false);
        }
        SurrenderCalmGoal.attachIfAbsent(actor);
        DisarmedRetaliationGoal.attachIfAbsent(actor);
        if (stage == SurrenderStage.SURRENDERED) {
            HuntersReturnBridge.suppressCalmSurrenderBoomerang(actor);
        }
        if (SurrenderState.hasLeftRaid(actor)
                && ((actor instanceof Raider raider && (raider.canJoinRaid() || raider.getCurrentRaid() != null))
                    || (actor instanceof PatrollingMonster patroller
                        && (patroller.isPatrolLeader() || patroller.hasPatrolTarget()
                            || SurrenderCombat.isPatrollingFlag(patroller))))) {
            SurrenderCombat.leaveRaidAndPatrol(actor);
        }

        if (stage == SurrenderStage.RETALIATING) {
            int remaining = SurrenderPolicy.nextRetaliationTicks(SurrenderState.retaliateTicks(actor));
            SurrenderState.setRetaliateTicks(actor, remaining);
            if (remaining <= 0) {
                enterSurrendered(level, actor, null, false, null, "retaliation_ended");
                return;
            }
            UUID aggressorId = SurrenderState.aggressor(actor);
            if (aggressorId != null && level.getEntity(aggressorId) instanceof LivingEntity aggressor
                    && aggressor.isAlive()
                    && !(aggressor instanceof Player p && (p.isCreative() || p.isSpectator()))) {
                if (actor.getTarget() != aggressor) {
                    actor.setTarget(aggressor);
                }
            }
        }
    }

    /** Records held weapon presence synchronously as equipment changes. */
    public static void onEquipmentChanged(Mob actor, EquipmentSlot slot, ItemStack from, ItemStack to) {
        if (actor == null || actor.level().isClientSide || slot.getType() != EquipmentSlot.Type.HAND) {
            return;
        }
        if (SurrenderState.stage(actor) != SurrenderStage.NONE || !isEligible(actor)) {
            return;
        }
        if (SurrenderWeapons.isUsableWeapon(from)) {
            SurrenderState.markHadUsableWeapon(actor);
        }
        if (SurrenderWeapons.isUsableWeapon(to)) {
            SurrenderState.markHadUsableWeapon(actor);
            SurrenderState.resetWeaponLostTicks(actor);
        }
    }

    /** Transitions {@code actor} into calm surrender and notifies tracking clients & nearby players. */
    public static void enterSurrendered(ServerLevel level, Mob actor, ServerPlayer hintTarget, boolean feedbackCue) {
        enterSurrendered(level, actor, hintTarget, feedbackCue, hintTarget, "unknown");
    }

    /**
     * Transitions {@code actor} into calm surrender with explicit player attribution and trigger
     * reason, then posts {@link CharacterSurrenderedEvent} on the server game bus.
     */
    public static void enterSurrendered(ServerLevel level,
                                        Mob actor,
                                        ServerPlayer hintTarget,
                                        boolean feedbackCue,
                                        ServerPlayer cause,
                                        String triggerReason) {
        boolean initialSurrender = !SurrenderState.hasEverSurrendered(actor);
        SurrenderState.enterSurrendered(actor, triggerReason, cause != null ? cause.getUUID() : null);
        SurrenderCalmGoal.attachIfAbsent(actor);
        DisarmedRetaliationGoal.attachIfAbsent(actor);
        ACTIVE_ACTORS.put(actor.getUUID(), new WeakReference<>(actor));
        SurrenderCombat.interruptActiveCombat(actor);
        SurrenderCombat.leaveRaidAndPatrol(actor);
        SurrenderCombat.disengageDefenders(level, actor, DEFENDER_DISENGAGE_RANGE);
        ProxyPairs.broadcastForActor(actor);

        if (feedbackCue) {
            level.sendParticles(ParticleTypes.CLOUD,
                    actor.getX(), actor.getY() + actor.getBbHeight() * 0.7D, actor.getZ(),
                    8, 0.25D, 0.25D, 0.25D, 0.02D);
            actor.playSound(SoundEvents.VILLAGER_CELEBRATE, 0.7F, 1.1F);
        }
        if (hintTarget != null) {
            sendAutomaticSurrenderHint(hintTarget, actor);
        } else if (feedbackCue) {
            ServerPlayer nearest = nearestPlayer(level, actor, 16.0D);
            if (nearest != null) {
                sendAutomaticSurrenderHint(nearest, actor);
            }
        }
        postSurrenderedEvent(level, actor, cause, initialSurrender, triggerReason);
    }

    private static void postSurrenderedEvent(ServerLevel level,
                                             Mob actor,
                                             ServerPlayer cause,
                                             boolean initialSurrender,
                                             String triggerReason) {
        try {
            Villager identity = GuardProxy.proxyOf(actor);
            if (identity == null && !"spawn_unarmed".equals(triggerReason) && CharacterBridge.isBridgedActor(actor)) {
                identity = GuardProxy.createImmediate(level, actor);
                if (identity != null) {
                    ProxyPairs.broadcastForActor(actor);
                }
            }
            GuardIdentityData.Entry entry = GuardIdentityStore.get(level.getServer()).find(actor.getUUID());
            NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
            UUID characterUuid = identity != null
                    ? identity.getUUID()
                    : (entry != null ? entry.characterUuid() : actor.getUUID());
            String adapterId = entry != null && !entry.adapter().isEmpty()
                    ? entry.adapter()
                    : (adapter != null ? String.valueOf(adapter.id()) : "");
            String actorType = entry != null && !entry.actorType().isEmpty()
                    ? entry.actorType()
                    : String.valueOf(EntityType.getKey(actor.getType()));
            McaMobCompat.post(new CharacterSurrenderedEvent(
                    level,
                    actor,
                    identity,
                    cause,
                    characterUuid,
                    adapterId,
                    actorType,
                    initialSurrender,
                    triggerReason));
        } catch (RuntimeException failure) {
            McaMobCompat.LOGGER.warn("Listener error while posting CharacterSurrenderedEvent for {}: {}",
                    actor.getUUID(), failure.toString());
        }
    }

    /** Breaks truce temporarily so {@code actor} can retaliate against {@code aggressor}. */
    private static void enterRetaliating(ServerLevel level, Mob actor, LivingEntity aggressor, int ticks) {
        boolean wasCalm = SurrenderState.isCalm(actor);
        SurrenderState.enterRetaliating(actor, aggressor.getUUID(), ticks, wasCalm);
        SurrenderCalmGoal.attachIfAbsent(actor);
        DisarmedRetaliationGoal.attachIfAbsent(actor);
        ACTIVE_ACTORS.put(actor.getUUID(), new WeakReference<>(actor));
        SurrenderCombat.leaveRaidAndPatrol(actor);
        actor.targetSelector.enableControlFlag(Goal.Flag.TARGET);
        actor.setTarget(aggressor);
        actor.setAggressive(true);
        ProxyPairs.broadcastForActor(actor);
        Villager proxy = GuardProxy.proxyOf(actor);
        NativeCharacterAdapter owner = NativeCharacterAdapters.claimant(actor);
        if (proxy != null && owner != null && owner.closesOvertakenSessions()) {
            CharacterActions.closeOvertakenSession(actor, proxy, owner);
        }
        postSurrenderBrokenEvent(level, actor, proxy, aggressor, ticks, !wasCalm);
        McaMobCompat.debug("Surrendered actor {} retaliates against {} for {} ticks.",
                actor.getUUID(), aggressor.getName().getString(), ticks);
    }

    private static void postSurrenderBrokenEvent(ServerLevel level,
                                                 Mob actor,
                                                 Villager identity,
                                                 LivingEntity aggressor,
                                                 int retaliationTicks,
                                                 boolean alreadyRetaliating) {
        try {
            GuardIdentityData.Entry entry = GuardIdentityStore.get(level.getServer()).find(actor.getUUID());
            NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
            UUID characterUuid = identity != null
                    ? identity.getUUID()
                    : (entry != null ? entry.characterUuid() : actor.getUUID());
            String adapterId = entry != null && !entry.adapter().isEmpty()
                    ? entry.adapter()
                    : (adapter != null ? String.valueOf(adapter.id()) : "");
            String actorType = entry != null && !entry.actorType().isEmpty()
                    ? entry.actorType()
                    : String.valueOf(EntityType.getKey(actor.getType()));
            ServerPlayer aggressorPlayer = aggressor instanceof ServerPlayer sp ? sp : null;
            int betrayalCount = SurrenderState.betrayalCount(actor);
            McaMobCompat.post(new CharacterSurrenderBrokenEvent(
                    level,
                    actor,
                    identity,
                    characterUuid,
                    adapterId,
                    actorType,
                    aggressor,
                    aggressorPlayer,
                    betrayalCount,
                    retaliationTicks,
                    alreadyRetaliating));
        } catch (RuntimeException failure) {
            McaMobCompat.LOGGER.warn("Listener error while posting CharacterSurrenderBrokenEvent for {}: {}",
                    actor.getUUID(), failure.toString());
        }
    }

    /** Sends the rate-limited automatic action-bar hint naming the configured redemption item. */
    public static void sendSurrenderHint(ServerPlayer player, Mob actor) {
        sendAutomaticSurrenderHint(player, actor);
    }

    /** Sends an automatic surrender notice throttled per actor AND per player in group fights. */
    public static void sendAutomaticSurrenderHint(ServerPlayer player, Mob actor) {
        if (player == null || actor == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        Long playerUntil = PLAYER_AUTO_HINT_COOLDOWNS.get(player.getUUID());
        if (playerUntil != null && now < playerUntil) {
            return;
        }
        HintKey key = new HintKey(player.getUUID(), actor.getUUID());
        Long until = HINT_COOLDOWNS.get(key);
        if (until != null && now < until) {
            return;
        }
        PLAYER_AUTO_HINT_COOLDOWNS.put(player.getUUID(), now + PLAYER_AUTO_HINT_COOLDOWN_TICKS);
        HINT_COOLDOWNS.put(key, now + HINT_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable("message.mcamobcompat.surrender.hint",
                actor.getDisplayName(), SurrenderConfig.redemptionItemDisplayName()), true);
    }

    /** Sends intentional right-click interaction help (never suppressed by client showSurrenderText). */
    public static void sendManualSurrenderHint(ServerPlayer player, Mob actor) {
        if (player == null || actor == null || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        long now = level.getGameTime();
        HintKey key = new HintKey(player.getUUID(), actor.getUUID());
        Long until = HINT_COOLDOWNS.get(key);
        if (until != null && now < until) {
            return;
        }
        HINT_COOLDOWNS.put(key, now + HINT_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable("message.mcamobcompat.surrender.interact_hint",
                actor.getDisplayName(), SurrenderConfig.redemptionItemDisplayName()), true);
    }

    /** Whether a {@code LivingChangeTargetEvent} must be cancelled for calm surrender or truce rules. */
    public static boolean shouldCancelTargetChange(LivingEntity changer, LivingEntity newTarget) {
        if (changer == null || changer.level().isClientSide || !SurrenderConfig.enabled()) {
            return false;
        }
        if (changer instanceof Mob mob && SurrenderState.isCalm(mob) && newTarget != null) {
            return true;
        }
        if (newTarget instanceof Mob targetMob && SurrenderState.isCalm(targetMob) && changer != targetMob) {
            return true;
        }
        if (changer instanceof Mob mob && SurrenderState.isRetaliating(mob) && newTarget != null) {
            UUID aggressorId = SurrenderState.aggressor(mob);
            if (aggressorId != null && !aggressorId.equals(newTarget.getUUID())
                    && mob.level() instanceof ServerLevel level
                    && level.getEntity(aggressorId) instanceof LivingEntity aggressor && aggressor.isAlive()) {
                return true;
            }
        }
        return false;
    }

    /** Whether an incoming attack must be cancelled (calm actor's delayed attack or non-player hitting calm actor). */
    public static boolean shouldCancelNonPlayerAttack(LivingEntity victim, DamageSource source) {
        if (victim == null || source == null || victim.level().isClientSide || !SurrenderConfig.enabled()) {
            return false;
        }
        Entity responsible = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        if (responsible instanceof Mob attacker && SurrenderState.isCalm(attacker)) {
            return true;
        }
        if (victim instanceof Mob calmVictim && SurrenderState.isCalm(calmVictim)
                && !(source.getEntity() instanceof Player)) {
            if (responsible instanceof Mob attacker && attacker != calmVictim) {
                attacker.setTarget(null);
                SurrenderCombat.clearMemoryTargeting(attacker.getBrain(), calmVictim);
            }
            return responsible != null;
        }
        return false;
    }

    /** Fast O(1) guard: true only when at least one mob is currently tracked in an active surrender state. */
    public static boolean hasActiveActors() {
        return !ACTIVE_ACTORS.isEmpty();
    }

    /**
     * Cancels summons, fangs, or projectiles freshly spawned by a calm surrendered actor.
     *
     * <p>Exits immediately on the wrong logical side, when surrender is disabled, when no calm
     * surrendered actors exist, or when {@code spawned} is an irrelevant entity kind (vehicles,
     * boats, decorations, pickups, players, ordinary pets, or mounts). Walks indirect ownership
     * chains with a strict depth cap and cycle detection, resolves UUIDs without loading chunks,
     * and cancels only when a live, unremoved, same-server calm surrendered {@link Mob} is proven.
     */
    public static boolean shouldCancelSummonOrProjectile(Entity spawned) {
        if (spawned == null || spawned.level().isClientSide || !SurrenderConfig.enabled()
                || ACTIVE_ACTORS.isEmpty()) {
            return false;
        }
        if (!OwnerResolvers.isCandidateAttackOrSummon(spawned)) {
            return false;
        }
        MinecraftServer server = spawned.getServer();
        if (server == null || !(spawned.level() instanceof ServerLevel level)) {
            return false;
        }
        Mob calmOwner = resolveCalmOwner(level, server, spawned);
        return calmOwner != null;
    }

    /**
     * Walks the owner chain of {@code spawned} up to {@link OwnerResolvers#MAX_CHAIN_DEPTH} steps
     * with cycle detection, returning the owning calm surrendered {@link Mob} or {@code null}.
     */
    private static Mob resolveCalmOwner(ServerLevel level, MinecraftServer server, Entity spawned) {
        Set<Entity> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Entity current = spawned;
        for (int depth = 0; depth < OwnerResolvers.MAX_CHAIN_DEPTH && current != null; depth++) {
            if (!visited.add(current)) {
                return null;
            }
            OwnerResolvers.OwnerStep step = OwnerResolvers.resolveDirectOwner(current);
            if (step.isEmpty()) {
                return null;
            }
            Entity next = step.entity();
            if (next == null && step.uuid() != null) {
                next = resolveLoadedOwnerWithoutLoadingChunks(level, server, step.uuid());
            }
            if (next == null) {
                return null;
            }
            if (next instanceof Player) {
                return null;
            }
            if (next instanceof Mob mob) {
                if (isProvenCalmOwner(mob, server)) {
                    return mob;
                }
                // Indirect summon (e.g. projectile -> summon -> surrendered caster): continue walking chain.
            }
            current = next;
        }
        return null;
    }

    private static Entity resolveLoadedOwnerWithoutLoadingChunks(ServerLevel level, MinecraftServer server, UUID ownerId) {
        WeakReference<Mob> ref = ACTIVE_ACTORS.get(ownerId);
        if (ref != null) {
            Mob tracked = ref.get();
            if (tracked != null && !tracked.isRemoved() && tracked.getServer() == server) {
                return tracked;
            }
            if (tracked == null || tracked.isRemoved() || tracked.getServer() != server) {
                ACTIVE_ACTORS.remove(ownerId, ref);
            }
        }
        // ServerLevel#getEntity(UUID) checks only currently loaded entities and never loads chunks.
        Entity loaded = level.getEntity(ownerId);
        if (loaded != null && !loaded.isRemoved() && loaded.getServer() == server) {
            return loaded;
        }
        return null;
    }

    private static boolean isProvenCalmOwner(Mob candidate, MinecraftServer expectedServer) {
        return candidate != null
                && candidate.isAlive()
                && !candidate.isRemoved()
                && candidate.getServer() == expectedServer
                && SurrenderState.isCalm(candidate);
    }

    /** Re-asserts raid departure and marks loaded spawns rolled when an entity joins a server level. */
    public static void onActorJoinLevel(ServerLevel level, Mob mob, boolean loadedFromDisk) {
        if (level == null || mob == null) {
            return;
        }
        if (loadedFromDisk && !SurrenderState.isSpawnRolled(mob)
                && (SurrenderState.hasRecord(mob) || isEligible(mob))) {
            SurrenderState.markSpawnRolled(mob);
        }
        if (!SurrenderState.hasRecord(mob)) {
            return;
        }
        if (!SurrenderConfig.enabled()) {
            restoreAndClear(mob);
            return;
        }
        if (SurrenderState.hasLeftRaid(mob)) {
            SurrenderCombat.leaveRaidAndPatrol(mob);
        }
        if (SurrenderState.isActive(mob)) {
            ACTIVE_ACTORS.put(mob.getUUID(), new WeakReference<>(mob));
            if (SurrenderState.isDisarmed(mob) && mob.canPickUpLoot()) {
                mob.setCanPickUpLoot(false);
            }
            SurrenderCalmGoal.attachIfAbsent(mob);
            DisarmedRetaliationGoal.attachIfAbsent(mob);
        }
    }

    /** Cleans tracking when an actor dies, is removed, or completes redemption. */
    public static void onActorRemoved(Mob actor) {
        if (actor == null) {
            return;
        }
        ACTIVE_ACTORS.remove(actor.getUUID());
        TRIGGER_SOURCES.remove(actor.getUUID());
        HINT_COOLDOWNS.keySet().removeIf(k -> k.actorId().equals(actor.getUUID()));
    }

    /** Removes feature-owned goals and state when {@code [surrender] enabled} flips off live. */
    public static void onFeatureDisabled(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (WeakReference<Mob> ref : List.copyOf(ACTIVE_ACTORS.values())) {
            Mob actor = ref.get();
            if (actor != null && actor.isAlive() && !actor.isRemoved()) {
                restoreAndClear(actor);
            }
        }
        ACTIVE_ACTORS.clear();
    }

    /** Restores owned AI/pickup state and clears surrender NBT on {@code actor}. */
    public static void restoreAndClear(Mob actor) {
        if (actor == null) {
            return;
        }
        clearOnRetire(actor);
        ProxyPairs.broadcastForActor(actor);
    }

    /**
     * Clears runtime surrender state and goals just before a mob is discarded/retired
     * without broadcasting a network sync update for the retiring entity.
     */
    public static void clearOnRetire(Mob actor) {
        if (actor == null) {
            return;
        }
        SurrenderCalmGoal.detach(actor);
        DisarmedRetaliationGoal.detach(actor);
        SurrenderState.restorePickupLootIfSnapshotted(actor);
        SurrenderState.clearAll(actor);
        onActorRemoved(actor);
    }

    public static void onServerTickEnd(MinecraftServer server) {
        long now = server == null ? Long.MIN_VALUE : server.overworld().getGameTime();
        if (!ACTIVE_MELEE.isEmpty()) {
            ACTIVE_MELEE.entrySet().removeIf(e -> e.getValue().gameTime != now);
        }
        if (!TRIGGER_SOURCES.isEmpty()) {
            TRIGGER_SOURCES.clear();
        }
        if ((server == null || server.getTickCount() % 200 == 0) && !HINT_COOLDOWNS.isEmpty()) {
            HINT_COOLDOWNS.entrySet().removeIf(e -> now >= e.getValue());
        }
        if ((server == null || server.getTickCount() % 200 == 0) && !PLAYER_AUTO_HINT_COOLDOWNS.isEmpty()) {
            PLAYER_AUTO_HINT_COOLDOWNS.entrySet().removeIf(e -> now >= e.getValue());
        }
    }

    public static void clear() {
        ACTIVE_MELEE.clear();
        TRIGGER_SOURCES.clear();
        ACTIVE_ACTORS.clear();
        HINT_COOLDOWNS.clear();
        PLAYER_AUTO_HINT_COOLDOWNS.clear();
        OwnerResolvers.clear();
    }

    private static boolean isDirectPrimaryPlayerMelee(DamageSource source, Mob victim) {
        if (!(source.getEntity() instanceof ServerPlayer player)
                || source.getDirectEntity() != player
                || !source.is(DamageTypes.PLAYER_ATTACK)) {
            return false;
        }
        MeleeContext ctx = ACTIVE_MELEE.get(player.getUUID());
        if (ctx != null && ctx.gameTime == victim.level().getGameTime()) {
            if (ctx.consumed || !ctx.targetUuid.equals(victim.getUUID())) {
                return false;
            }
            ctx.consumed = true;
            return true;
        }
        return true;
    }

    private static boolean wasTriggerDamageSource(Mob actor, DamageSource source) {
        WeakReference<DamageSource> ref = TRIGGER_SOURCES.get(actor.getUUID());
        return ref != null && ref.get() == source;
    }

    private static LivingEntity resolveLivingAggressor(DamageSource source, Mob actor) {
        Entity responsible = source.getEntity();
        if (responsible instanceof LivingEntity living && living != actor && living.isAlive()) {
            if (living instanceof Player p && p.isSpectator()) {
                return null;
            }
            return living;
        }
        return null;
    }

    private static ServerPlayer nearestPlayer(ServerLevel level, Mob actor, double range) {
        AABB box = actor.getBoundingBox().inflate(range);
        List<ServerPlayer> players = level.getEntitiesOfClass(ServerPlayer.class, box, LivingEntity::isAlive);
        ServerPlayer closest = null;
        double bestDist = Double.MAX_VALUE;
        for (ServerPlayer p : players) {
            double d = p.distanceToSqr(actor);
            if (d < bestDist) {
                bestDist = d;
                closest = p;
            }
        }
        return closest;
    }
}
