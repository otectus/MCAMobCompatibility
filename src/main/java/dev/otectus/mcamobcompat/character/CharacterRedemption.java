package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.event.CharacterRedeemedEvent;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.surrender.SurrenderCombat;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.surrender.SurrenderWeapons;
import dev.otectus.mcamobcompat.util.ItemStacks;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Journaled redemption of a calmly surrendered hostile actor into a resident MCA villager.
 *
 * <p>Follows the same single-tick atomic commit &amp; recovery model as {@link CharacterSettlement}:
 * releases the actor's existing hidden MCA person (preserving its canonical UUID, name, genes,
 * appearance, traits, outfit, personality, memories, family tree and hearts), transfers remaining
 * real possessions once with overflow dropped safely, clears {@code mcamobcompat_hostile} and proxy
 * isolation, retires the native actor as a role change without death/loot/XP/omen, and charges
 * exactly one configured redemption item only after commitment succeeds (free in Creative).
 */
public final class CharacterRedemption {

    /** Persistent-data stamp on a redeemed person, proving redemption and possession delivery. */
    public static final String KEY_REDEEMED = McaMobCompat.MOD_ID + ":redeemed";
    /** Persistent-data stamp proving the actor's possessions were delivered once. */
    public static final String KEY_REDEEM_DELIVERED = McaMobCompat.MOD_ID + ":redeem_delivered";
    /** Additive persistent-data provenance stamped on the redeemed resident villager. */
    public static final String KEY_REDEEMED_BY = McaMobCompat.MOD_ID + ":redeemed_by";
    public static final String KEY_REDEEMED_ADAPTER = McaMobCompat.MOD_ID + ":redeemed_from_adapter";
    public static final String KEY_REDEEMED_ACTOR_TYPE = McaMobCompat.MOD_ID + ":redeemed_from_actor";
    public static final String KEY_REDEEMED_CAUSE = McaMobCompat.MOD_ID + ":redeemed_surrender_cause";
    public static final String KEY_REDEEMED_BETRAYALS = McaMobCompat.MOD_ID + ":redeemed_betrayal_count";
    public static final String KEY_REDEEMED_LAST_BETRAYER = McaMobCompat.MOD_ID + ":redeemed_last_betrayer";
    public static final String KEY_REDEEMED_AT = McaMobCompat.MOD_ID + ":redeemed_at";

    private static final double RANGE_SQR = 8.0D * 8.0D;

    /** Optional hooks used solely by GameTests to inject deterministic pre/post-commit failures. */
    public static volatile Runnable beforeCommitHook;
    public static volatile Runnable afterCommitHook;

    private CharacterRedemption() {
    }

    /** Outcome of a redemption attempt, carrying optional released resident UUID. */
    public record Outcome(boolean done, String messageKey, UUID residentUuid) {

        public Outcome(boolean done, String messageKey) {
            this(done, messageKey, null);
        }

        static Outcome refused(String key) {
            return new Outcome(false, key, null);
        }
    }

    /** Validates every server preflight condition for redeeming {@code actor} with {@code hand}. */
    public static String refusal(ServerPlayer player, Mob actor, InteractionHand hand) {
        ItemStack held = player == null || hand == null ? ItemStack.EMPTY : player.getItemInHand(hand);
        return refusal(player, actor, held);
    }

    /** Validates every server preflight condition for redeeming {@code actor} with {@code offered}. */
    public static String refusal(ServerPlayer player, Mob actor, ItemStack offered) {
        if (!SurrenderConfig.enabled()) {
            return "message.mcamobcompat.redeem.disabled";
        }
        if (player == null || actor == null || !(actor.level() instanceof ServerLevel level)
                || !actor.isAlive() || actor.isRemoved() || McaEntities.isMcaVillager(actor)) {
            return "message.mcamobcompat.command.actor_unavailable";
        }
        if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.blocksSurrender(actor)) {
            return "message.mcamobcompat.ambush.encounter_controlled";
        }
        if (!player.isAlive() || player.isSpectator()) {
            return "message.mcamobcompat.redeem.failed";
        }
        if (actor.level() != player.level() || player.distanceToSqr(actor) > RANGE_SQR) {
            return "message.mcamobcompat.redeem.too_far";
        }
        if (!SurrenderConfig.matchesRedemptionItem(offered)) {
            return "message.mcamobcompat.redeem.wrong_item";
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        if (adapter == null || !adapter.hostileRole()) {
            return "message.mcamobcompat.character.not_bridged";
        }
        SurrenderStage stage = SurrenderState.stage(actor);
        if (stage == SurrenderStage.RETALIATING) {
            return "message.mcamobcompat.redeem.retaliating";
        }
        if (stage != SurrenderStage.SURRENDERED) {
            return "message.mcamobcompat.redeem.not_surrendered";
        }
        MinecraftServer server = actor.getServer();
        if (server == null) {
            return "message.mcamobcompat.command.actor_unavailable";
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return "message.mcamobcompat.redeem.read_only";
        }
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        if (entry == null) {
            return "message.mcamobcompat.character.not_bridged";
        }
        if (data.blocksPairing(actor.getUUID()) || entry.openTransition() != null
                || entry.state() != CharacterState.ACTIVE
                || data.pendingOperationFor(actor.getUUID()) != null) {
            return "message.mcamobcompat.redeem.busy";
        }
        Villager person = GuardProxy.proxyOf(actor);
        if (person == null && entry.proxyUuid() == null) {
            person = GuardProxy.createImmediate(level, actor);
        }
        if (person == null || !person.isAlive() || person.isRemoved() || person.level() != actor.level()) {
            return "message.mcamobcompat.redeem.identity_unloaded";
        }
        if (entry.proxyUuid() != null && !person.getUUID().equals(entry.proxyUuid())) {
            return "message.mcamobcompat.redeem.identity_unloaded";
        }
        if (CharacterTransport.isCarried(server, actor.getUUID(), person.getUUID())) {
            return "message.mcamobcompat.redeem.busy";
        }
        UUID linkedActor = GuardProxy.linkedGuardUuid(person);
        if (linkedActor != null && !linkedActor.equals(actor.getUUID())) {
            return "message.mcamobcompat.redeem.busy";
        }
        if (person.getPersistentData().contains(CharacterTransitions.KEY_GENERATION)
                && person.getPersistentData().getInt(CharacterTransitions.KEY_GENERATION) != entry.generation()) {
            return "message.mcamobcompat.redeem.busy";
        }
        return "";
    }

    /** Redeems a calm surrendered hostile actor into a resident MCA villager, or refuses cleanly. */
    public static Outcome redeem(ServerPlayer player, Mob actor, InteractionHand hand) {
        ItemStack payment = player == null || hand == null ? ItemStack.EMPTY : player.getItemInHand(hand);
        return redeemInternal(player, actor, payment, false);
    }

    /**
     * Dialogue-triggered counterpart to {@link #redeem}: validates the exact same server rules,
     * finds one configured redemption item in the player's hands or inventory (free in Creative),
     * commits the atomic redemption, and posts {@link CharacterRedeemedEvent} with {@code fromDialogue = true}.
     */
    public static Outcome redeemFromDialogue(ServerPlayer player, Mob actor) {
        if (player == null) {
            return Outcome.refused("message.mcamobcompat.redeem.failed");
        }
        ItemStack payment = findPaymentStack(player);
        if (payment.isEmpty() && player.getAbilities().instabuild) {
            payment = new ItemStack(SurrenderConfig.redemptionItem());
        }
        return redeemInternal(player, actor, payment, true);
    }

    private static ItemStack findPaymentStack(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (SurrenderConfig.matchesRedemptionItem(main)) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        if (SurrenderConfig.matchesRedemptionItem(off)) {
            return off;
        }
        for (ItemStack slot : player.getInventory().items) {
            if (SurrenderConfig.matchesRedemptionItem(slot)) {
                return slot;
            }
        }
        return ItemStack.EMPTY;
    }

    private static Outcome redeemInternal(ServerPlayer player, Mob actor, ItemStack payment, boolean fromDialogue) {
        String refusal = refusal(player, actor, payment);
        if (!refusal.isEmpty()) {
            return Outcome.refused(refusal);
        }
        MinecraftServer server = actor.getServer();
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        Villager person = GuardProxy.proxyOf(actor);
        List<ItemStack> possessions = SurrenderWeapons.collectRealPossessions(actor, adapter);
        String initialCause = SurrenderState.initialCause(actor);
        int betrayalCount = SurrenderState.betrayalCount(actor);
        UUID lastBetrayer = SurrenderState.lastBetrayer(actor);
        long now = actor.level().getGameTime();

        CompoundTag receipt = new CompoundTag();
        receipt.putInt("Possessions", possessions.size());
        receipt.putString("ActorType", String.valueOf(EntityType.getKey(actor.getType())));
        receipt.putUUID("Person", person.getUUID());
        receipt.putString("RedemptionItem", SurrenderConfig.redemptionItemId());
        receipt.putBoolean("Creative", player.getAbilities().instabuild);
        receipt.putBoolean("FromDialogue", fromDialogue);

        UUID tx = data.beginTransition(entry, TransitionKind.REDEEM, actor.getUUID(), player.getUUID(), now, receipt);
        try {
            if (beforeCommitHook != null) {
                beforeCommitHook.run();
            }
            // Commit point: stamp person, bump association generation, sync hearts, mark committed in store.
            int generation = data.bumpGeneration(entry);
            CompoundTag personData = person.getPersistentData();
            personData.putUUID(KEY_REDEEMED, tx);
            personData.putUUID(CharacterTransitions.KEY_TX, tx);
            personData.putInt(CharacterTransitions.KEY_GENERATION, generation);
            stampProvenance(personData, player.getUUID(), entry.adapter(), entry.actorType(),
                    initialCause, betrayalCount, lastBetrayer, now);
            GuardIdentityStore.synchronize(actor);
            data.advanceTransition(entry, tx, TransitionStage.ASSOCIATION_COMMITTED, null, now, "redeeming", null);
            // Payment charged strictly once upon association commit (free in Creative).
            if (!player.getAbilities().instabuild && !payment.isEmpty()) {
                payment.shrink(1);
            }

            if (afterCommitHook != null) {
                afterCommitHook.run();
            }
            complete(server, actor, person, possessions, adapter, tx,
                    player.getUUID(), entry.adapter(), entry.actorType(), initialCause, betrayalCount, lastBetrayer, now);
        } catch (RuntimeException failure) {
            GuardIdentityData.Transition open = entry.openTransition();
            if (open != null && !open.stage().isCommitted()) {
                clearProvenance(person.getPersistentData());
                person.getPersistentData().remove(KEY_REDEEMED);
                person.getPersistentData().remove(CharacterTransitions.KEY_TX);
                data.advanceTransition(entry, tx, TransitionStage.ROLLED_BACK, null, now,
                        "redemption failed before commit: " + failure, null);
                McaMobCompat.LOGGER.warn("Redeeming {} failed before its commit; pair and payment left intact.",
                        actor.getUUID(), failure);
                return Outcome.refused("message.mcamobcompat.redeem.failed");
            }
            CompoundTag evidence = new CompoundTag();
            evidence.putString("Evidence", failure.toString());
            data.recordRepairEvidence(entry, tx, evidence);
            data.advanceTransition(entry, tx, TransitionStage.REPAIR_REQUIRED, null, now, failure.toString(), null);
            data.addOperation(OperationKind.REPAIR, entry.uuid(), person.getUUID(), tx, entry.generation(), now,
                    "redemption stopped after its commit: " + failure, evidence);
            McaMobCompat.LOGGER.error("Redeeming {} stopped after its commit; kept for recovery/repair.",
                    actor.getUUID(), failure);
            return Outcome.refused("message.mcamobcompat.redeem.failed");
        }

        data.advanceTransition(entry, tx, TransitionStage.CLEANED, null, now, "redeemed", CharacterState.RELEASED);
        McaMobCompat.LOGGER.info("{} redeemed {} ({}) from {} {} (dialogue={}).",
                player.getName().getString(), person.getName().getString(), person.getUUID(),
                EntityType.getKey(actor.getType()), actor.getUUID(), fromDialogue);
        postRedeemedEvent(player, actor, person, entry, tx, initialCause, betrayalCount, fromDialogue);
        return new Outcome(true, "message.mcamobcompat.redeem.done", person.getUUID());
    }

    private static void postRedeemedEvent(ServerPlayer player, Mob actor, Villager person,
                                          GuardIdentityData.Entry entry, UUID tx,
                                          String initialCause, int betrayalCount, boolean fromDialogue) {
        if (!(person.level() instanceof ServerLevel level)) {
            return;
        }
        try {
            McaMobCompat.post(new CharacterRedeemedEvent(
                    level,
                    player,
                    actor,
                    person,
                    person.getUUID(),
                    actor.getUUID(),
                    entry.adapter(),
                    entry.actorType(),
                    tx,
                    initialCause,
                    betrayalCount,
                    fromDialogue));
        } catch (RuntimeException failure) {
            McaMobCompat.LOGGER.warn("Listener error while posting CharacterRedeemedEvent for {}: {}",
                    person.getUUID(), failure.toString());
        }
    }

    private static void complete(MinecraftServer server, Mob actor, Villager person,
                                 List<ItemStack> possessions, NativeCharacterAdapter adapter, UUID tx,
                                 UUID redeemerUuid, String adapterId, String actorType,
                                 String initialCause, int betrayalCount, UUID lastBetrayer, long redeemedAt) {
        if (tx != null) {
            person.getPersistentData().putUUID(KEY_REDEEM_DELIVERED, tx);
        }
        SimpleContainer inventory = person.getInventory();
        for (ItemStack stack : possessions) {
            ItemStack rest = inventory.addItem(stack.copy());
            if (!rest.isEmpty()) {
                person.spawnAtLocation(rest);
            }
        }
        SurrenderWeapons.clearRealPossessions(actor, adapter);
        SurrenderSystem.clearOnRetire(actor);
        GuardIdentityStore.unlink(server, actor.getUUID());
        actor.getPersistentData().remove(GuardProxy.KEY_PROXY);
        ProxyPairs.broadcastRemoval(actor, person);
        revealAsRedeemedResident(person, actor);
        stampProvenance(person.getPersistentData(), redeemerUuid, adapterId, actorType,
                initialCause, betrayalCount, lastBetrayer, redeemedAt);
        GuardProxySync.forget(actor);
        CharacterTransitions.removeAsRoleChange(actor);
    }

    private static void stampProvenance(CompoundTag tag, UUID redeemerUuid, String adapterId, String actorType,
                                        String initialCause, int betrayalCount, UUID lastBetrayer, long redeemedAt) {
        if (redeemerUuid != null) {
            tag.putUUID(KEY_REDEEMED_BY, redeemerUuid);
        }
        if (adapterId != null && !adapterId.isBlank()) {
            tag.putString(KEY_REDEEMED_ADAPTER, adapterId);
        }
        if (actorType != null && !actorType.isBlank()) {
            tag.putString(KEY_REDEEMED_ACTOR_TYPE, actorType);
        }
        if (initialCause != null && !initialCause.isBlank()) {
            tag.putString(KEY_REDEEMED_CAUSE, initialCause);
        }
        tag.putInt(KEY_REDEEMED_BETRAYALS, Math.max(0, betrayalCount));
        if (lastBetrayer != null) {
            tag.putUUID(KEY_REDEEMED_LAST_BETRAYER, lastBetrayer);
        }
        if (redeemedAt > 0L) {
            tag.putLong(KEY_REDEEMED_AT, redeemedAt);
        }
    }

    private static void clearProvenance(CompoundTag tag) {
        tag.remove(KEY_REDEEMED_BY);
        tag.remove(KEY_REDEEMED_ADAPTER);
        tag.remove(KEY_REDEEMED_ACTOR_TYPE);
        tag.remove(KEY_REDEEMED_CAUSE);
        tag.remove(KEY_REDEEMED_BETRAYALS);
        tag.remove(KEY_REDEEMED_LAST_BETRAYER);
        tag.remove(KEY_REDEEMED_AT);
    }

    /**
     * Reveals {@code person} into civilian life at {@code actor}'s location: removes hostile &amp; proxy
     * isolation, restores ordinary AI/visibility/physics, clears MCA visitor status and seeks a home village
     * while preserving the person's uniform/clothes via {@link McaBinding#keepingClothes}.
     */
    static void revealAsRedeemedResident(Villager person, Mob actor) {
        UUID redeemed = redeemedStamp(person);
        CharacterTransitions.unlinkPerson(person);
        if (redeemed != null) {
            person.getPersistentData().putUUID(KEY_REDEEMED, redeemed);
        }
        GuardProxy.markHostile(person, false);
        GuardProxy.reveal(person, CharacterSettlement.residentFlags());
        if (person.isBaby()) {
            person.setBaby(false);
        }
        if (actor != null) {
            person.moveTo(actor.getX(), actor.getY(), actor.getZ(), actor.getYRot(), actor.getXRot());
            float fraction = actor.getMaxHealth() <= 0.0F ? 1.0F : actor.getHealth() / actor.getMaxHealth();
            person.setHealth(Math.max(1.0F, Math.min(person.getHealth(),
                    person.getMaxHealth() * Math.min(1.0F, fraction))));
            for (MobEffectInstance effect : actor.getActiveEffects()) {
                person.addEffect(new MobEffectInstance(effect));
            }
        }
        SurrenderCombat.clearCombatMemories(person);
        McaBinding.keepingClothes(person, () -> {
            if (person.getVillagerData().getProfession() != VillagerProfession.NONE) {
                person.setVillagerData(person.getVillagerData().setProfession(VillagerProfession.NONE));
            }
            McaBinding.markVisitor(person, false);
            if (!McaBinding.hasHomeVillage(person)) {
                McaBinding.seekHome(person);
            }
        });
        if (person.level() instanceof ServerLevel level) {
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER,
                    person.getX(), person.getY() + person.getBbHeight() * 0.7D, person.getZ(),
                    12, 0.35D, 0.35D, 0.35D, 0.05D);
            person.playSound(SoundEvents.VILLAGER_YES, 0.9F, 1.0F);
        }
    }

    // ------------------------------------------------------------------------------------ recovery

    /** Resolves a stale actor loaded from an older chunk after a committed redemption. */
    public static boolean resolveStaleActor(Mob actor, GuardIdentityData.Entry entry) {
        GuardIdentityData.Transition redeemed = lastRedemption(entry, actor.getUUID());
        MinecraftServer server = actor.getServer();
        if (redeemed == null || server == null) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return false;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        List<ItemStack> possessions = SurrenderWeapons.collectRealPossessions(actor, adapter);
        Villager person = stalePerson(actor);
        long now = actor.level().getGameTime();
        if (person != null) {
            boolean delivered = redeemed.id().equals(deliveredStamp(person));
            if (!delivered) {
                person.getPersistentData().putUUID(KEY_REDEEMED, redeemed.id());
                person.getPersistentData().putUUID(KEY_REDEEM_DELIVERED, redeemed.id());
                for (ItemStack stack : possessions) {
                    ItemStack rest = person.getInventory().addItem(stack.copy());
                    if (!rest.isEmpty()) {
                        person.spawnAtLocation(rest);
                    }
                }
            }
            if (!delivered || GuardProxy.isProxy(person) || person.getTags().contains(GuardProxy.TAG_HOSTILE)) {
                revealAsRedeemedResident(person, actor);
            }
        } else if (redeemed.identity() != null) {
            CompoundTag evidence = new CompoundTag();
            evidence.put("Possessions", save(possessions, server));
            evidence.putUUID("Tx", redeemed.id());
            data.addOperation(OperationKind.RESOLVE_REDEEM, actor.getUUID(), redeemed.identity(), redeemed.id(),
                    entry.generation(), now, "a stale actor of a recorded redemption came back without its person",
                    evidence);
        }
        SurrenderWeapons.clearRealPossessions(actor, adapter);
        SurrenderSystem.clearOnRetire(actor);
        actor.getPersistentData().remove(GuardProxy.KEY_PROXY);
        CharacterTransitions.removeAsRoleChange(actor);
        McaMobCompat.LOGGER.warn("{} {} came back from a save made before its redemption {}; removed cleanly.",
                EntityType.getKey(actor.getType()), actor.getUUID(), redeemed.id());
        return true;
    }

    /** Completes deferred redemption recovery once the person entity loads. */
    static void resolveOperation(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Operation operation) {
        Villager person = operation.identity() == null ? null : RecoveryOperations.resolvePerson(server, operation.identity());
        if (person == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        CompoundTag evidence = operation.data();
        UUID tx = evidence.hasUUID("Tx") ? evidence.getUUID("Tx") : operation.tx();
        if (tx != null && tx.equals(deliveredStamp(person))) {
            if (GuardProxy.isProxy(person) || person.getTags().contains(GuardProxy.TAG_HOSTILE)) {
                revealAsRedeemedResident(person, null);
            }
            data.settleOperation(operation, "the person had already received its redemption possessions", now);
            return;
        }
        UUID named = GuardProxy.linkedGuardUuid(person);
        if (named != null && !named.equals(operation.actor())) {
            data.settleOperation(operation, "the person names another actor now; nothing done", now);
            return;
        }
        if (tx != null) {
            person.getPersistentData().putUUID(KEY_REDEEMED, tx);
            person.getPersistentData().putUUID(KEY_REDEEM_DELIVERED, tx);
        }
        for (ItemStack stack : load(evidence.getList("Possessions", Tag.TAG_COMPOUND), server)) {
            ItemStack rest = person.getInventory().addItem(stack);
            if (!rest.isEmpty()) {
                person.spawnAtLocation(rest);
            }
        }
        revealAsRedeemedResident(person, null);
        data.settleOperation(operation, "the person was redeemed as a resident with its possessions", now);
    }

    /** Rolls the store forward when a redeemed person loads against a store saved before redemption. */
    public static boolean rollForwardFromPerson(Villager person) {
        MinecraftServer server = person.getServer();
        UUID stamp = redeemedStamp(person);
        if (server == null || stamp == null) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return false;
        }
        GuardIdentityData.Entry entry = data.findByProxy(person.getUUID());
        if (entry == null) {
            return false;
        }
        long now = person.level().getGameTime();
        GuardIdentityStore.unlink(server, entry.uuid());
        GuardIdentityData.Transition open = entry.openTransition();
        UUID tx = open != null ? open.id()
                : data.beginTransition(entry, TransitionKind.REDEEM, entry.uuid(), null, now, new CompoundTag());
        data.advanceTransition(entry, tx, TransitionStage.CLEANED, null, now,
                "rolled forward from the redeemed person's own stamp: the store was saved before redemption",
                CharacterState.RELEASED);
        McaMobCompat.LOGGER.warn("Person {} was redeemed after the store was last saved; record rolled forward.",
                person.getUUID());
        return true;
    }

    /** The redemption delivery stamp a person carries, or null. */
    private static UUID deliveredStamp(Villager person) {
        if (person == null) {
            return null;
        }
        CompoundTag persistent = person.getPersistentData();
        return persistent.hasUUID(KEY_REDEEM_DELIVERED) ? persistent.getUUID(KEY_REDEEM_DELIVERED) : null;
    }

    /** The redemption transaction stamp a person carries, or null. */
    public static UUID redeemedStamp(Villager person) {
        if (person == null) {
            return null;
        }
        CompoundTag persistent = person.getPersistentData();
        return persistent.hasUUID(KEY_REDEEMED) ? persistent.getUUID(KEY_REDEEMED) : null;
    }

    public static UUID redeemedBy(Entity entity) {
        if (entity == null) {
            return null;
        }
        CompoundTag persistent = entity.getPersistentData();
        return persistent.hasUUID(KEY_REDEEMED_BY) ? persistent.getUUID(KEY_REDEEMED_BY) : null;
    }

    public static String redeemedAdapter(Entity entity) {
        return entity == null ? "" : entity.getPersistentData().getString(KEY_REDEEMED_ADAPTER);
    }

    public static String redeemedActorType(Entity entity) {
        return entity == null ? "" : entity.getPersistentData().getString(KEY_REDEEMED_ACTOR_TYPE);
    }

    public static String redeemedCause(Entity entity) {
        if (entity == null) {
            return "unknown";
        }
        String raw = entity.getPersistentData().getString(KEY_REDEEMED_CAUSE);
        return raw == null || raw.isBlank() ? "unknown" : raw;
    }

    public static int redeemedBetrayalCount(Entity entity) {
        return entity == null ? 0 : Math.max(0, entity.getPersistentData().getInt(KEY_REDEEMED_BETRAYALS));
    }

    public static UUID redeemedLastBetrayer(Entity entity) {
        if (entity == null) {
            return null;
        }
        CompoundTag persistent = entity.getPersistentData();
        return persistent.hasUUID(KEY_REDEEMED_LAST_BETRAYER) ? persistent.getUUID(KEY_REDEEMED_LAST_BETRAYER) : null;
    }

    private static GuardIdentityData.Transition lastRedemption(GuardIdentityData.Entry entry, UUID actor) {
        GuardIdentityData.Transition found = null;
        for (GuardIdentityData.Transition transition : entry.journal()) {
            if (transition.kind() == TransitionKind.REDEEM && transition.stage().isCommitted()
                    && actor.equals(transition.sourceActor())) {
                found = transition;
            }
        }
        return found;
    }

    private static Villager stalePerson(Mob actor) {
        CompoundTag persistent = actor.getPersistentData();
        if (!persistent.hasUUID(GuardProxy.KEY_PROXY) || !(actor.level() instanceof ServerLevel level)) {
            return null;
        }
        return level.getEntity(persistent.getUUID(GuardProxy.KEY_PROXY)) instanceof Villager villager
                && villager.isAlive() ? villager : null;
    }

    private static ListTag save(List<ItemStack> stacks, MinecraftServer server) {
        ListTag list = new ListTag();
        for (ItemStack stack : stacks) {
            if (!stack.isEmpty()) {
                list.add(ItemStacks.save(stack, server));
            }
        }
        return list;
    }

    private static List<ItemStack> load(ListTag list, MinecraftServer server) {
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            ItemStack stack = ItemStacks.load(list.getCompound(i), server);
            if (!stack.isEmpty()) {
                stacks.add(stack);
            }
        }
        return stacks;
    }
}
