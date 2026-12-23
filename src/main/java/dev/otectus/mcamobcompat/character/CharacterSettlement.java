package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ItemStacks;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A visitor settling down: the travelling role ends by choice, and the same MCA person becomes an ordinary,
 * visible resident where the actor stood. The safe route to everything only a resident can do -- a home,
 * work, following, marriage and family -- because none of it could be real on a hidden person pinned to a
 * merchant who leaves.
 *
 * <p><b>Who may ask.</b> A player standing by an adult visiting trader whose integration and
 * {@code allowSettlement} are on, who is not mid-trade or in danger and is not in another transition, with a
 * loaded, linked person -- and, as MCA itself asks before a villager stays, whom the person likes (MCA
 * hearts above zero, the condition under which MCA's own "stay" answer can succeed at all) in a village with
 * room (MCA's own {@code village_has_space}, the village the player was last in). An operator may settle a
 * visitor without the relationship and room checks, for testing and repair.
 *
 * <p><b>One journaled transition, in one tick.</b> {@code PREPARED} records the actor, the person and what
 * will move; nothing in the world changes before the commit, so a refusal or a failure before it changes
 * nothing. {@code ASSOCIATION_COMMITTED} stamps the person with the settlement and ends the association in
 * the store; from there it only rolls forward: the trader's actual possessions move into the person's own
 * inventory once (checked for room first; its offers are a shop, never stock), its llamas are let go -- no
 * lead dropped, nobody's llama moved, a player's untouched -- the person is revealed at the trader's place
 * with its health fraction and effects, no longer a visitor to MCA and given a home village by MCA itself,
 * and the trader leaves as a role change: no death, no loot, no experience. {@code CLEANED} records the
 * character as {@link CharacterState#RELEASED}. The person's UUID, name, genes, memories, hearts, family and
 * appearance are the person's own throughout.
 *
 * <p><b>Recovery.</b> Minecraft never saves mid-tick, but the store and each chunk are written at different
 * times. A store that recorded the settlement with a chunk saved before it brings back a stale trader and a
 * hidden person: the settlement is completed again from the entities' own evidence, moving the stale
 * trader's possessions only when the person's own stamp shows it never received them, and never creating a
 * second shop or person. The reverse, a store saved before the settlement, is recognised by the person's
 * stamp and rolled forward the same way.
 */
public final class CharacterSettlement {

    /** Persistent-data key on a settled person: the settlement's transaction, proving what it received. */
    public static final String KEY_SETTLED = McaMobCompat.MOD_ID + ":settled";

    /** How far a player may stand from the visitor they ask to settle. */
    private static final double RANGE_SQR = 8.0D * 8.0D;

    /** How far around the trader its caravan llamas are looked for: beyond any leash's reach. */
    private static final double LLAMA_RANGE = 16.0D;

    private CharacterSettlement() {
    }

    /** The result for the player, with the message to show. */
    public record Outcome(boolean done, String messageKey, int llamas) {

        static Outcome refused(String key) {
            return new Outcome(false, key, 0);
        }
    }

    // ------------------------------------------------------------------------------- eligibility

    /**
     * Why this player cannot settle this actor's person now, or empty when they can. {@code administrative}
     * skips the relationship and room checks, for operators; every structural check still applies.
     */
    public static String refusal(ServerPlayer player, Mob actor, boolean administrative) {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        if (adapter == null || adapter.residency(actor) != Residency.VISITOR) {
            return "message.mcamobcompat.settle.not_visitor";
        }
        if (NativeCharacterAdapters.bridging(actor) == null || !adapter.allowsSettlement()) {
            return "message.mcamobcompat.settle.disabled";
        }
        if (!dev.otectus.mcamobcompat.integration.ambush.AmbushContext.allowsSettlement(actor)) {
            return "message.mcamobcompat.ambush.encounter_controlled";
        }
        MinecraftServer server = actor.getServer();
        if (server == null || !actor.isAlive() || actor.isRemoved()) {
            return "message.mcamobcompat.command.actor_unavailable";
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        if (data.isReadOnly() || entry == null || data.blocksPairing(actor.getUUID())) {
            return "message.mcamobcompat.character.not_bridged";
        }
        if (entry.openTransition() != null || entry.state() != CharacterState.ACTIVE) {
            return "message.mcamobcompat.settle.busy";
        }
        if (actor.level() != player.level() || player.distanceToSqr(actor) > RANGE_SQR) {
            return "message.mcamobcompat.character.too_far";
        }
        Villager person = GuardProxy.proxyOf(actor);
        if (person == null || !person.isAlive() || person.level() != actor.level()
                || !person.getUUID().equals(entry.proxyUuid())) {
            return "message.mcamobcompat.settle.identity_unloaded";
        }
        if (person.isBaby()) {
            return "message.mcamobcompat.settle.not_adult";
        }
        if (actor instanceof WanderingTrader trader && trader.isTrading()) {
            return "message.mcamobcompat.trader.trading";
        }
        SocialAccess access = adapter.socialAccess(actor, player);
        if (!access.allowed()) {
            return access.reasonKey();
        }
        if (CharacterTransitions.overflow(person.getInventory(), adapter.possessions(actor)) > 0) {
            return "message.mcamobcompat.settle.no_room";
        }
        if (!administrative) {
            if (McaBinding.hearts(person, player.getUUID()).orElse(0) <= 0) {
                return "message.mcamobcompat.settle.not_liked";
            }
            if (!McaBinding.villageHasSpace(person, player).orElse(false)) {
                return NO_SPACE;
            }
        }
        return "";
    }

    /** The refusal MCA's own "stay" answer gives in its own words: no room in the village. */
    static final String NO_SPACE = "message.mcamobcompat.settle.no_space";

    /**
     * Whether MCA's own "stay" answer may be offered to this player for this visitor: asking would settle
     * them, or would be refused only for want of room, which MCA's answer itself reports
     * ({@code stay.no_space}, from the same {@code village_has_space} rule). Any other refusal -- a stranger, a
     * trader mid-trade or in danger, belongings that would not fit -- keeps the answer away, so MCA never
     * agrees to something the settlement would then refuse.
     */
    public static boolean mayAskToStay(ServerPlayer player, Mob actor) {
        if (player == null || actor == null) {
            return false;
        }
        String refusal = refusal(player, actor, false);
        return refusal.isEmpty() || NO_SPACE.equals(refusal);
    }

    // ------------------------------------------------------------------------------- the transition

    /** Settles the visitor's person, or refuses with nothing changed. */
    public static Outcome settle(ServerPlayer player, Mob actor, boolean administrative) {
        String refusal = refusal(player, actor, administrative);
        if (!refusal.isEmpty()) {
            return Outcome.refused(refusal);
        }
        MinecraftServer server = actor.getServer();
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry entry = data.find(actor.getUUID());
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        Villager person = GuardProxy.proxyOf(actor);
        List<ItemStack> possessions = adapter.possessions(actor);
        long now = actor.level().getGameTime();

        CompoundTag receipt = new CompoundTag();
        receipt.putInt("Possessions", possessions.size());
        receipt.putString("ActorType", EntityType.getKey(actor.getType()).toString());
        receipt.putUUID("Person", person.getUUID());
        receipt.putBoolean("Administrative", administrative);
        if (actor instanceof WanderingTrader trader) {
            // For the record only: the shop ends with the role and is never restored or handed over.
            receipt.putInt("Offers", trader.getOffers().size());
            receipt.putInt("DespawnDelay", trader.getDespawnDelay());
        }
        UUID tx = data.beginTransition(entry, TransitionKind.SETTLE, actor.getUUID(), player.getUUID(), now, receipt);
        int llamas;
        try {
            // The commit: the person carries the settlement, the store ends the association. Nothing in the
            // world changed before this line, so everything after it only ever rolls forward.
            int generation = data.bumpGeneration(entry);
            person.getPersistentData().putUUID(KEY_SETTLED, tx);
            person.getPersistentData().putUUID(CharacterTransitions.KEY_TX, tx);
            person.getPersistentData().putInt(CharacterTransitions.KEY_GENERATION, generation);
            GuardIdentityStore.synchronize(actor);
            data.advanceTransition(entry, tx, TransitionStage.ASSOCIATION_COMMITTED, null, now, "settling", null);
            llamas = complete(server, entry, actor, person, possessions, adapter);
        } catch (RuntimeException failure) {
            GuardIdentityData.Transition open = entry.openTransition();
            if (open != null && !open.stage().isCommitted()) {
                person.getPersistentData().remove(KEY_SETTLED);
                data.advanceTransition(entry, tx, TransitionStage.ROLLED_BACK, null, now,
                        "failed before its commit: " + failure, null);
                McaMobCompat.LOGGER.warn("Settling {} failed before its commit; nothing changed.", actor.getUUID(), failure);
                return Outcome.refused("message.mcamobcompat.settle.failed");
            }
            CompoundTag evidence = new CompoundTag();
            evidence.putString("Evidence", failure.toString());
            data.recordRepairEvidence(entry, tx, evidence);
            data.advanceTransition(entry, tx, TransitionStage.REPAIR_REQUIRED, null, now, failure.toString(), null);
            data.addOperation(OperationKind.REPAIR, entry.uuid(), person.getUUID(), tx, entry.generation(), now,
                    "settlement stopped after its commit: " + failure, evidence);
            McaMobCompat.LOGGER.error("Settling {} stopped after its commit; kept for an operator.", actor.getUUID(), failure);
            return Outcome.refused("message.mcamobcompat.settle.failed");
        }
        data.advanceTransition(entry, tx, TransitionStage.CLEANED, null, now, "settled", CharacterState.RELEASED);
        McaMobCompat.LOGGER.info("{} settled {} ({}) from {} {}{}.", player.getName().getString(),
                person.getName().getString(), person.getUUID(), EntityType.getKey(actor.getType()), actor.getUUID(),
                administrative ? " by an operator" : "");
        return new Outcome(true, "message.mcamobcompat.settle.done", llamas);
    }

    /**
     * Everything after the commit, in order: possessions once, llamas let go, the association ended on the
     * entities, the person revealed as a resident, the actor gone as a role change. Answers how many llamas
     * were let go.
     */
    private static int complete(MinecraftServer server, GuardIdentityData.Entry entry, Mob actor, Villager person,
                                List<ItemStack> possessions, NativeCharacterAdapter adapter) {
        SimpleContainer inventory = person.getInventory();
        for (ItemStack stack : possessions) {
            ItemStack rest = inventory.addItem(stack.copy());
            if (!rest.isEmpty()) {
                // Cannot happen after the room check; an item is never deleted if it does.
                person.spawnAtLocation(rest);
            }
        }
        adapter.clearPossessions(actor);
        int llamas = releaseLlamas(actor);
        GuardIdentityStore.unlink(server, actor.getUUID());
        actor.getPersistentData().remove(GuardProxy.KEY_PROXY);
        ProxyPairs.broadcastRemoval(actor, person);
        revealAsResident(person, actor);
        GuardProxySync.forget(actor);
        CharacterTransitions.removeAsRoleChange(actor);
        return llamas;
    }

    /**
     * Lets the trader's own caravan go: every companion leashed to the departing actor is unleashed without a lead
     * dropping, covering vanilla trader llamas, Vinery caravan mules, and replacement animals from mods such as
     * Genetic Animals or DragN's Livestock Overhaul alike, so no lead is duplicated and no leash names a removed
     * trader. Nothing is tamed, re-leashed or given an owner, and an animal leashed to a player or fence is never
     * touched. Freed caravan companions keep their own timer and wander off when their caravan's time ends.
     */
    static int releaseLlamas(Mob actor) {
        int released = 0;
        for (Mob companion : actor.level().getEntitiesOfClass(Mob.class,
                actor.getBoundingBox().inflate(LLAMA_RANGE),
                mob -> mob != actor && mob.getLeashHolder() == actor)) {
            companion.dropLeash(true, false);
            released++;
        }
        return released;
    }

    /**
     * Brings the person into the world as an ordinary resident at the actor's place: visible, with AI, no
     * longer isolated or temporary to MCA, with the actor's health fraction (never healed beyond it) and its
     * effects, and a home village given by MCA itself. The settlement stamp stays, as the evidence of what
     * the person received.
     */
    static void revealAsResident(Villager person, Mob actor) {
        UUID settled = person.getPersistentData().hasUUID(KEY_SETTLED) ? person.getPersistentData().getUUID(KEY_SETTLED) : null;
        CharacterTransitions.unlinkPerson(person);
        if (settled != null) {
            person.getPersistentData().putUUID(KEY_SETTLED, settled);
        }
        GuardProxy.reveal(person, residentFlags());
        if (actor != null) {
            person.moveTo(actor.getX(), actor.getY(), actor.getZ(), actor.getYRot(), actor.getXRot());
            float fraction = actor.getMaxHealth() <= 0.0F ? 1.0F : actor.getHealth() / actor.getMaxHealth();
            person.setHealth(Math.max(1.0F, Math.min(person.getHealth(), person.getMaxHealth() * Math.min(1.0F, fraction))));
            for (MobEffectInstance effect : actor.getActiveEffects()) {
                person.addEffect(new MobEffectInstance(effect));
            }
        }
        McaBinding.markVisitor(person, false);
        if (!McaBinding.hasHomeVillage(person)) {
            McaBinding.seekHome(person);
        }
    }

    /** The flags of an ordinary resident who was never anybody's hidden person. */
    static CompoundTag residentFlags() {
        CompoundTag flags = new CompoundTag();
        flags.putBoolean("NoAI", false);
        flags.putBoolean("Invisible", false);
        flags.putBoolean("Silent", false);
        flags.putBoolean("NoGravity", false);
        flags.putBoolean("CanPickUpLoot", true);
        flags.putBoolean("Glowing", false);
        flags.putBoolean("Invulnerable", false);
        flags.putString("MoveState", "MOVE");
        return flags;
    }

    // ------------------------------------------------------------------------------------ recovery

    /**
     * A stale actor of a character whose settlement the store recorded: its chunk was saved before the
     * settlement. The settlement is completed again on what came back. With the person loaded, the person's
     * own stamp decides whether the stale actor's possessions are theirs still to receive; without it, the
     * possessions are kept in a {@link OperationKind#RESOLVE_SETTLE} operation that hands them over only to a
     * person whose stamp proves it never received them, and discards them otherwise. Answers whether the
     * actor was removed.
     */
    public static boolean resolveStaleActor(Mob actor, GuardIdentityData.Entry entry) {
        GuardIdentityData.Transition settled = lastSettlement(entry, actor.getUUID());
        MinecraftServer server = actor.getServer();
        if (settled == null || server == null) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return false;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        List<ItemStack> possessions = adapter == null ? List.of() : adapter.possessions(actor);
        Villager person = stalePerson(actor);
        long now = actor.level().getGameTime();
        if (person != null) {
            boolean received = settled.id().equals(settledStamp(person));
            if (!received) {
                person.getPersistentData().putUUID(KEY_SETTLED, settled.id());
                for (ItemStack stack : possessions) {
                    ItemStack rest = person.getInventory().addItem(stack.copy());
                    if (!rest.isEmpty()) {
                        person.spawnAtLocation(rest);
                    }
                }
                releaseLlamas(actor);
                revealAsResident(person, actor);
            }
        } else if (settled.identity() != null) {
            CompoundTag evidence = new CompoundTag();
            evidence.put("Possessions", save(possessions, server));
            evidence.putUUID("Tx", settled.id());
            releaseLlamas(actor);
            data.addOperation(OperationKind.RESOLVE_SETTLE, actor.getUUID(), settled.identity(), settled.id(),
                    entry.generation(), now, "a stale actor of a recorded settlement came back without its person",
                    evidence);
        }
        if (adapter != null) {
            adapter.clearPossessions(actor);
        }
        actor.getPersistentData().remove(GuardProxy.KEY_PROXY);
        CharacterTransitions.removeAsRoleChange(actor);
        McaMobCompat.LOGGER.warn("{} {} came back from a save made before its settlement {}; the settlement was "
                + "completed again.", EntityType.getKey(actor.getType()), actor.getUUID(), settled.id());
        return true;
    }

    /**
     * The {@link OperationKind#RESOLVE_SETTLE} operation, run as its person loads: a person without the
     * settlement's stamp was saved before it and is revealed as a resident with the kept possessions; one
     * with the stamp already received them, and the kept copies -- duplicates -- are dropped.
     */
    static void resolveOperation(MinecraftServer server, GuardIdentityData data, GuardIdentityData.Operation operation) {
        Villager person = operation.identity() == null ? null : RecoveryOperations.resolvePerson(server, operation.identity());
        if (person == null) {
            return;
        }
        long now = server.overworld().getGameTime();
        CompoundTag evidence = operation.data();
        UUID tx = evidence.hasUUID("Tx") ? evidence.getUUID("Tx") : operation.tx();
        if (tx != null && tx.equals(settledStamp(person))) {
            data.settleOperation(operation, "the person had already received its possessions", now);
            return;
        }
        UUID named = GuardProxy.linkedGuardUuid(person);
        if (named != null && !named.equals(operation.actor())) {
            data.settleOperation(operation, "the person names another actor now; nothing done", now);
            return;
        }
        if (tx != null) {
            person.getPersistentData().putUUID(KEY_SETTLED, tx);
        }
        for (ItemStack stack : load(evidence.getList("Possessions", Tag.TAG_COMPOUND), server)) {
            ItemStack rest = person.getInventory().addItem(stack);
            if (!rest.isEmpty()) {
                person.spawnAtLocation(rest);
            }
        }
        revealAsResident(person, null);
        data.settleOperation(operation, "the person was revealed as a resident with its possessions", now);
    }

    /**
     * A person carrying a settlement's stamp whom the store still records as a hidden identity: the store
     * was saved before the settlement. The store rolls forward to the settlement, and the person stays the
     * visible resident it is. Answers whether it did.
     */
    public static boolean rollForwardFromPerson(Villager person) {
        MinecraftServer server = person.getServer();
        UUID stamp = settledStamp(person);
        if (server == null || stamp == null) {
            return false;
        }
        GuardIdentityData data = GuardIdentityStore.get(server);
        if (data.isReadOnly()) {
            return false;
        }
        GuardIdentityData.Entry entry = data.findByProxy(person.getUUID());
        if (data.isReadOnly() || entry == null) {
            return false;
        }
        long now = person.level().getGameTime();
        GuardIdentityStore.unlink(server, entry.uuid());
        GuardIdentityData.Transition open = entry.openTransition();
        UUID tx = open != null ? open.id()
                : data.beginTransition(entry, TransitionKind.SETTLE, entry.uuid(), null, now, new CompoundTag());
        data.advanceTransition(entry, tx, TransitionStage.CLEANED, null, now,
                "rolled forward from the settled person's own stamp: the store was saved before the settlement",
                CharacterState.RELEASED);
        McaMobCompat.LOGGER.warn("Person {} was settled after the store was last saved; the record was rolled forward.",
                person.getUUID());
        return true;
    }

    /** The settlement stamp a person carries, or null. */
    public static UUID settledStamp(Villager person) {
        CompoundTag persistent = person.getPersistentData();
        return persistent.hasUUID(KEY_SETTLED) ? persistent.getUUID(KEY_SETTLED) : null;
    }

    private static GuardIdentityData.Transition lastSettlement(GuardIdentityData.Entry entry, UUID actor) {
        GuardIdentityData.Transition found = null;
        for (GuardIdentityData.Transition transition : entry.journal()) {
            if (transition.kind() == TransitionKind.SETTLE && transition.stage().isCommitted()
                    && actor.equals(transition.sourceActor())) {
                found = transition;
            }
        }
        return found;
    }

    private static Villager stalePerson(Mob actor) {
        CompoundTag persistent = actor.getPersistentData();
        if (!persistent.hasUUID(GuardProxy.KEY_PROXY)
                || !(actor.level() instanceof net.minecraft.server.level.ServerLevel level)) {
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

    // ------------------------------------------------------------------------------------ messages

    /**
     * The refusal of a resident-only action, with the way to settle offered as a clickable line when this
     * player could take it: settling is never done for them, only offered.
     */
    public static Component residentOnlyOffer(ServerPlayer player, Mob actor, String reasonKey) {
        MutableComponent line = Component.translatable(reasonKey, actor.getName()).copy();
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        if (adapter != null && adapter.allowsSettlement()) {
            String command = "/mcamobcompat character settle " + actor.getUUID();
            line.append(" ").append(Component.translatable("message.mcamobcompat.settle.offer")
                    .withStyle(Style.EMPTY.withUnderlined(true)
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("message.mcamobcompat.settle.offer_hover", actor.getName())))));
        }
        return line;
    }
}
