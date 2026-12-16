package dev.otectus.mcamobcompat.integration.recruits;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.EnlistContext;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.PlayerReceipts;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;

/**
 * Villager Recruits' recruits as MCA characters: every combatant, companion and noble Recruits 1.15.2
 * registers, each a real recruit with Recruits' own AI, groups, formations, upkeep and orders, and an
 * MCA person behind it.
 *
 * <p><b>Follow states.</b> Recruits keeps one integer: 0 wander, 1 follow its owner, 2 hold the
 * current spot, 3 hold its hold position, 4 hold the owner's spot, 5 protect, 6 (workers) work. MCA's
 * Follow, Stay and Move become 1, 2 and 0 through Recruits' own {@code setFollowState}, and only for a
 * player Recruits itself would take orders from ({@code isEffectedByCommand}): MCA hearts never give
 * anyone command of another player's soldier.
 *
 * <p><b>No navigation is replayed.</b> An add-on's path on the hidden identity is dropped, not handed
 * to a recruit: it would fight the formation the owner set.
 *
 * <p><b>Not law enforcement.</b> A recruit's person keeps a civilian profession unless the server
 * opts in with {@code [recruits] lawEnforcement}; a soldier is not a constable to MCA: Crime.
 */
public class RecruitsAdapter extends NativeCharacterAdapter {

    public static final RecruitsAdapter INSTANCE = new RecruitsAdapter();

    static final int WANDER = 0;
    static final int FOLLOW = 1;
    static final int HOLD = 2;

    /** Recruits' default names: labels, not names, so an adopted recruit gets an MCA name instead. */
    private static final List<String> GENERIC = List.of("Recruit", "Shieldman", "Bowman", "Crossbowman", "Horseman",
            "Nomad", "Scout", "Messenger", "Captain", "Commander", "Patrol Leader", "Noble", "Villager Noble",
            "Siege Engineer", "Assassin", "Governor", "Village Guard", "Village Guard Leader");

    protected RecruitsAdapter() {
        this("recruits", ModIntegrations.recruits());
    }

    protected RecruitsAdapter(String path, IntegrationModule module) {
        super(path, module);
    }

    @Override
    public Optional<String> bindingProblem() {
        return RecruitsBinding.problem();
    }

    @Override
    public boolean bridgesActors() {
        return ModIntegrations.recruits().bridgesRecruits();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.recruits().opensMcaInteraction();
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.recruits().appearance();
    }

    @Override
    public boolean supports(Mob actor) {
        return !McaEntities.isMcaVillager(actor) && ModIds.RECRUITS.equals(EntityType.getKey(actor.getType()).getNamespace())
                && RecruitsBinding.isRecruit(actor);
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        Set<Capability> set = EnumSet.copyOf(super.capabilities(actor));
        set.add(Capability.NATIVE_INTERFACE);
        if (!RecruitsBinding.isNoble(actor)) {
            set.add(Capability.FOLLOW);
            set.add(Capability.STAY);
            set.add(Capability.MOVE);
            set.add(Capability.HOST_REPLACEMENT);
        }
        if (transitions().enlist()) {
            set.add(Capability.ENLIST);
        }
        if (transitions().returnToCivilian()) {
            set.add(Capability.RETURN_TO_CIVILIAN);
        }
        if (ModIntegrations.recruits().lawEnforcement()) {
            set.add(Capability.LAW_ENFORCEMENT);
            // An add-on's target reaches a law-enforcement recruit, within its orders (acceptsAddonTarget).
            set.add(Capability.ADDON_TARGETS);
        }
        return set;
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String role = EntityType.getKey(actor.getType()).getPath();
        UUID owner = RecruitsBinding.owner(actor).orElse(null);
        OptionalInt state = RecruitsBinding.followState(actor);
        String activity = actor.getTarget() != null ? "activity.mcamobcompat.fighting"
                : state.isEmpty() ? "" : switch (state.getAsInt()) {
                    case FOLLOW -> "activity.mcamobcompat.following";
                    case HOLD, 3, 4 -> "activity.mcamobcompat.holding";
                    case 5 -> "activity.mcamobcompat.protecting";
                    case 6 -> "activity.mcamobcompat.working";
                    default -> "activity.mcamobcompat.wandering";
                };
        return new NativeRoleState(role, owner, activity, state.isPresent() && state.getAsInt() == 6);
    }

    @Override
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        if (RecruitsBinding.isNoble(actor)) {
            return CharacterCommand.Result.unsupported("message.mcamobcompat.command.noble");
        }
        if (!RecruitsBinding.owned(actor)) {
            return CharacterCommand.Result.refused("message.mcamobcompat.command.unowned");
        }
        if (context.initiator() == null || !RecruitsBinding.acceptsCommandFrom(actor, context.initiator())) {
            return CharacterCommand.Result.refused("message.mcamobcompat.command.not_owner");
        }
        int state = switch (command) {
            case FOLLOW -> FOLLOW;
            case STAY -> HOLD;
            case MOVE -> releasedState(actor);
        };
        OptionalInt current = RecruitsBinding.followState(actor);
        if (current.isPresent() && current.getAsInt() == state) {
            return CharacterCommand.Result.APPLIED;
        }
        return RecruitsBinding.setFollowState(actor, state) ? CharacterCommand.Result.APPLIED
                : CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
    }

    /**
     * Recruits' own order, from its follow state: following its owner (1), holding a spot (2, 3 or 4), or anything
     * else -- wandering, protecting, a worker at its work -- which MCA calls moving. Empty for a noble, which takes no
     * orders, and an unowned recruit, which takes none from MCA.
     */
    @Override
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        if (RecruitsBinding.isNoble(actor) || !RecruitsBinding.owned(actor)) {
            return Optional.empty();
        }
        OptionalInt state = RecruitsBinding.followState(actor);
        if (state.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(switch (state.getAsInt()) {
            case FOLLOW -> new CharacterCommand.Movement(CharacterCommand.FOLLOW, RecruitsBinding.owner(actor).orElse(null));
            case HOLD, 3, 4 -> CharacterCommand.Movement.of(CharacterCommand.STAY);
            default -> CharacterCommand.Movement.of(CharacterCommand.MOVE);
        });
    }

    /** The follow state MCA's Move releases a recruit to: wandering, Recruits' own default. */
    protected int releasedState(Mob actor) {
        return WANDER;
    }

    /**
     * Recruits opens its own screen on a crouching click from the owner -- its inventory and orders --
     * and its hire screen on any click on an unhired recruit; MCA's Other button and {@code character
     * controls} replay that click for a player who is standing. Recruits reads the crouch from the player's
     * pose as well as the sneak flag, and reaching its standing branch instead would toggle the recruit's
     * follow order. So the click is replayed crouched, flag and pose, for its one call.
     */
    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        return dev.otectus.mcamobcompat.bridge.GuardInteractions.withCrouch(player, true,
                () -> dev.otectus.mcamobcompat.bridge.GuardInteractions.interactAfterHook(player, actor, hand));
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return actor.getTarget() == player;
    }

    /**
     * A recruit's person is a civilian to MCA unless the server makes recruits law enforcement, and stops
     * being police the moment it does not. An enlisted person keeps the profession they had, unless it was
     * a policing one; an adopted recruit's new person has none. See {@link ServiceProfession}.
     */
    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return project(dev.otectus.mcamobcompat.character.ServiceProfession.Role.RECRUIT, origin, civilianProfession,
                ModIntegrations.recruits().lawEnforcement());
    }

    /**
     * With {@code lawEnforcement} on, a target an MCA add-on set on the identity -- MCA: Crime's pursuit of
     * a wanted player -- is carried out by the recruit, within Recruits' own lines and its owner's orders:
     * a player only under {@code [recruits] followAddonTargets}; never an MCA villager or a character's actor;
     * never for a passive or hold-fire recruit, nor a noble; never against a player of the recruit's faction or
     * one its diplomacy calls an ally; and only where Recruits' own {@code canAttack} lets it attack (never its
     * owner, the one it protects, a creative or spectator player, its team, an ally or a treaty). Off (the
     * default), nothing an add-on sets reaches a recruit. See {@link RecruitsPolicy#acceptsAddonTarget}.
     */
    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        RecruitsPolicy.TargetKind kind = target == null ? null
                : McaEntities.isMcaVillager(target) || dev.otectus.mcamobcompat.character.CharacterBridge.isBridgedActor(target)
                ? RecruitsPolicy.TargetKind.VILLAGER
                : target instanceof Player ? RecruitsPolicy.TargetKind.PLAYER : RecruitsPolicy.TargetKind.OTHER;
        boolean sameFaction = false;
        boolean allied = false;
        if (target instanceof Player player && actor.getTeam() != null && player.getTeam() != null) {
            sameFaction = actor.getTeam().getName().equals(player.getTeam().getName());
            allied = !sameFaction && RecruitsBinding.relation(actor.getTeam().getName(), player.getTeam().getName())
                    .map("ALLY"::equals).orElse(false);
        }
        return RecruitsPolicy.acceptsAddonTarget(ModIntegrations.recruits().lawEnforcement(),
                ModIntegrations.recruits().followsAddonTargets(), stance(actor),
                RecruitsBinding.rangedFire(actor).orElse(false), RecruitsBinding.isNoble(actor), kind, sameFaction, allied,
                target != null && actor.canAttack(target));
    }

    /** Recruits' stance for this recruit, or {@link RecruitsPolicy#UNKNOWN} where it cannot be read. */
    static int stance(Mob actor) {
        return RecruitsBinding.stance(actor).orElse(RecruitsPolicy.UNKNOWN);
    }

    // ------------------------------------------------------------------------------ village life

    private static final dev.otectus.mcamobcompat.combat.VillageDefender DEFENDER =
            new dev.otectus.mcamobcompat.combat.VillageDefender() {
                @Override
                public boolean enabled() {
                    return ModIntegrations.recruits().protectsVillagers() && RecruitsBinding.canReadOrders();
                }

                @Override
                public boolean againstPlayers() {
                    return ModIntegrations.recruits().retaliatesAgainstPlayers();
                }

                @Override
                public int range() {
                    return ModIntegrations.recruits().helpRange();
                }

                @Override
                public int maxAlerted() {
                    return ModIntegrations.recruits().maxAlerted();
                }

                @Override
                public boolean answers(Mob recruit, LivingEntity threat) {
                    boolean owner = threat instanceof Player player
                            && RecruitsBinding.owner(recruit).map(player.getUUID()::equals).orElse(false);
                    return RecruitsPolicy.defends(stance(recruit), RecruitsBinding.rangedFire(recruit).orElse(false),
                            RecruitsBinding.isNoble(recruit), threat instanceof Player,
                            ModIntegrations.recruits().retaliatesAgainstPlayers(), owner, recruit.canAttack(threat));
                }
            };

    /**
     * A recruit defends the people around it as a guard does, under {@code [recruits]}: alerted only where its
     * stance, held fire and Recruits' own {@code canAttack} would let it fight that threat
     * ({@link RecruitsPolicy#defends}).
     */
    @Override
    public dev.otectus.mcamobcompat.combat.VillageDefender villageDefender() {
        return DEFENDER;
    }

    /** The friendly-fire option this adapter's actors follow. */
    protected boolean preventsFriendlyFire() {
        return ModIntegrations.recruits().preventsFriendlyFire();
    }

    /**
     * With {@code preventFriendlyFire} on, a recruit's own choice of an MCA villager is cancelled unless it is the
     * owner's raid order or a defence: the villager is attacking, or last hurt, the recruit, its owner or the one
     * it protects. See {@link RecruitsPolicy#vetoesVillagerTarget}.
     */
    @Override
    public boolean vetoesVillagerTarget(Mob actor, LivingEntity villager) {
        if (!preventsFriendlyFire()) {
            return false;
        }
        return RecruitsPolicy.vetoesVillagerTarget(true, stance(actor), defending(actor, villager));
    }

    /**
     * Whether the villager is attacking, or last hurt, this recruit, its owner or the one it protects. Whom it
     * attacks is matched by UUID, so an owner who is not in this level still counts.
     */
    static boolean defending(Mob recruit, LivingEntity villager) {
        LivingEntity attacking = targetOf(villager);
        if (attacking == recruit || recruit.getLastHurtByMob() == villager) {
            return true;
        }
        UUID ownerId = RecruitsBinding.owner(recruit).orElse(null);
        if (ownerId != null) {
            if (attacking != null && ownerId.equals(attacking.getUUID())) {
                return true;
            }
            LivingEntity owner = recruit.level().getPlayerByUUID(ownerId);
            if (owner != null && owner.getLastHurtByMob() == villager) {
                return true;
            }
        }
        UUID protectedId = RecruitsBinding.protecting(recruit).orElse(null);
        if (protectedId != null) {
            if (attacking != null && protectedId.equals(attacking.getUUID())) {
                return true;
            }
            if (recruit.level() instanceof ServerLevel level && level.getEntity(protectedId) instanceof LivingEntity protectee) {
                return protectee.getLastHurtByMob() == villager;
            }
        }
        return false;
    }

    /** Whom a villager is attacking: its target, or its brain's attack target, which MCA's guards act on. */
    private static LivingEntity targetOf(LivingEntity villager) {
        if (!(villager instanceof Mob mob)) {
            return null;
        }
        LivingEntity target = mob.getTarget();
        if (target == null && dev.otectus.mcamobcompat.mca.McaMemories.registers(mob,
                net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET)) {
            target = mob.getBrain().getMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET)
                    .orElse(null);
        }
        return target;
    }

    /** Persistent-data key on a restrained recruit: the follow state it had before the restraint held it. */
    static final String KEY_RESTRAINT_ORDER = "mcamobcompat:restraint_order";

    /**
     * A restrained person's recruit is held through Recruits' own hold order (2, hold the current spot), the order
     * it had kept on the recruit for the restraint's end; then that order comes back -- unless its owner gave it a
     * new one meanwhile, which stands. Persisted, so a restart in between neither loses the order nor mistakes the
     * hold for it.
     */
    @Override
    public void holdForRestraint(Mob actor, boolean held) {
        CompoundTag data = actor.getPersistentData();
        if (held) {
            if (!data.contains(KEY_RESTRAINT_ORDER)) {
                OptionalInt current = RecruitsBinding.followState(actor);
                if (current.isEmpty()) {
                    return;
                }
                data.putInt(KEY_RESTRAINT_ORDER, current.getAsInt());
            }
            if (RecruitsBinding.followState(actor).orElse(HOLD) != HOLD) {
                RecruitsBinding.setFollowState(actor, HOLD);
            }
            return;
        }
        if (!data.contains(KEY_RESTRAINT_ORDER)) {
            return;
        }
        int before = data.getInt(KEY_RESTRAINT_ORDER);
        data.remove(KEY_RESTRAINT_ORDER);
        if (RecruitsBinding.followState(actor).orElse(-1) == HOLD && before != HOLD) {
            RecruitsBinding.setFollowState(actor, before);
        }
    }

    @Override
    public boolean heldForRestraint(Mob actor) {
        return actor.getPersistentData().contains(KEY_RESTRAINT_ORDER);
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.recruits().showsNameTag();
    }

    /**
     * A patrol or caravan member -- unowned, with the despawn timer Recruits arms on one -- passes through and
     * takes no home; every hired recruit, and an unowned one that never despawns, is a resident.
     */
    @Override
    public dev.otectus.mcamobcompat.character.Residency residency(Mob actor) {
        if (actor == null) {
            return dev.otectus.mcamobcompat.character.Residency.RESIDENT;
        }
        return RecruitsPolicy.residency(RecruitsBinding.owned(actor), RecruitsBinding.despawnTimer(actor).orElse(-1));
    }

    /** A recruit is in service, owned or not: a patrol passing a village is still a soldier, not a visitor. */
    @Override
    public dev.otectus.mcamobcompat.api.CharacterInfo.Standing standing(Mob actor) {
        return dev.otectus.mcamobcompat.api.CharacterInfo.Standing.SERVICE;
    }

    /**
     * Why an adopted recruit left the world as discarded: Recruits' own despawn of a patrol member, or a removal
     * nothing explained (a desertion for want of pay among them). Either way it is a departure -- the person is
     * archived if anybody knew them, and otherwise forgotten with the family-tree entries MCA made for them --
     * never a death. An enlisted person's discard is the transition's, which sends them home.
     */
    @Override
    public dev.otectus.mcamobcompat.character.DepartureCause departureCause(Mob actor) {
        return RecruitsPolicy.departure(RecruitsBinding.owned(actor), RecruitsBinding.despawnTimer(actor).orElse(-1));
    }

    private static boolean hasRecruitRole(Mob actor, String path) {
        ResourceLocation id = EntityType.getKey(actor.getType());
        return ModIds.RECRUITS.equals(id.getNamespace()) && path.equals(id.getPath());
    }

    private static boolean messenger(Mob actor) {
        return hasRecruitRole(actor, "messenger");
    }

    private static boolean governor(Mob actor) {
        return hasRecruitRole(actor, "governor");
    }

    private static boolean ownedBy(Mob actor, ServerPlayer player) {
        return player != null && RecruitsBinding.owned(actor)
                && RecruitsBinding.owner(actor).map(player.getUUID()::equals).orElse(false);
    }

    /**
     * A noble's hiring is its shop; a hired governor also exposes its governor screen via MCA's primary button
     * and {@code character trade} / {@code orders}, while delivering messengers expose their answer screen per
     * recipient via {@link #tradesNatively(Mob, ServerPlayer)}.
     */
    @Override
    public boolean tradesNatively(Mob actor) {
        return RecruitsBinding.isNoble(actor) || (governor(actor) && RecruitsBinding.owned(actor));
    }

    @Override
    public boolean tradesNatively(Mob actor, ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (RecruitsBinding.isNoble(actor)) {
            return true;
        }
        if (governor(actor)) {
            return ownedBy(actor, player);
        }
        if (messenger(actor)) {
            return RecruitsBinding.isDeliveringMessengerTo(actor, player);
        }
        return false;
    }

    @Override
    public String primaryScreenButtonKey(Mob actor) {
        if (messenger(actor)) {
            return "gui.mcamobcompat.button.message";
        }
        if (governor(actor)) {
            return "gui.mcamobcompat.button.govern";
        }
        return null;
    }

    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return dev.otectus.mcamobcompat.bridge.GuardInteractions.withCrouch(player, false,
                () -> dev.otectus.mcamobcompat.bridge.GuardInteractions.interactAfterHook(player, actor, InteractionHand.MAIN_HAND));
    }

    /**
     * Battle is not assault. A hit from somebody the recruit is fighting, or who is fighting the
     * recruit's own side, stays a native combat matter, and so does any hit between factions Villager
     * Recruits' own diplomacy says are at war; anything else -- a player striking a hired soldier out of the
     * blue -- is relayed to MCA like a hit on any villager. A different team is not by itself a war.
     */
    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        Entity source = attacker instanceof Projectile projectile && projectile.getOwner() != null
                ? projectile.getOwner() : attacker;
        if (source == null) {
            return true;
        }
        if (actor.getTarget() == source) {
            return false;
        }
        if (source instanceof Mob mob && mob.getTarget() != null) {
            LivingEntity enemy = mob.getTarget();
            if (enemy == actor || RecruitsBinding.owner(actor).map(enemy.getUUID()::equals).orElse(false)) {
                return false;
            }
        }
        dev.otectus.mcamobcompat.combat.CombatRelations.Hit hit =
                dev.otectus.mcamobcompat.combat.CombatRelations.resolve(source, actor);
        return hit == null || hit.socialConsequences();
    }

    @Override
    protected List<String> genericNames() {
        return GENERIC;
    }

    @Override
    public TransitionSupport transitions() {
        boolean hire = RecruitsBinding.canHire() && Hooks.armed(Hooks.RECRUITS_HIRE_FROM_VILLAGER);
        boolean release = RecruitsBinding.canDisband() && RecruitsBinding.canReadInventory();
        boolean host = RecruitsBinding.promotedEventClass() != null;
        return new TransitionSupport(hire, hire ? "" : "message.mcamobcompat.enlist.unavailable_build",
                release, release ? "" : "message.mcamobcompat.release.unavailable",
                host, host ? "" : "message.mcamobcompat.transition.unavailable");
    }

    /**
     * A recruit or a worker for an enlisting villager, hired through Recruits' own hire: Recruits'
     * spawn initialisation and variant choice, then {@code handleRecruiting}, which checks and takes the
     * player's payment, sets the owner, the group and the unit count and posts Recruits' own
     * {@code Hired} event -- exactly the steps of Recruits' hire-from-villager, without its discard of
     * the villager. What the payment took is measured into the receipt, so a failure afterwards can be
     * refunded exactly; a hire Recruits refuses has already told the player why, and takes nothing.
     */
    @Override
    public Mob createEnlistedActor(EnlistContext context) {
        ResourceLocation role = context.role();
        ServerLevel level = context.level();
        Villager person = context.person();
        ServerPlayer player = context.player();
        EntityType<?> type = role == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(role).orElse(null);
        if (type == null || !role.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type))
                || !module().namespace().equals(role.getNamespace())) {
            context.refuse("message.mcamobcompat.enlist.unknown_role");
            return null;
        }
        Entity created = type.create(level);
        if (!(created instanceof Mob actor) || !supports(actor)) {
            if (created != null) {
                created.discard();
            }
            context.refuse("message.mcamobcompat.enlist.unknown_role");
            return null;
        }
        actor.moveTo(person.getX(), person.getY(), person.getZ(), person.getYRot(), person.getXRot());
        actor.setYHeadRot(person.getYHeadRot());
        actor.setYBodyRot(person.yBodyRot);
        if (!RecruitsBinding.initSpawn(actor)) {
            actor.discard();
            context.refuse("message.mcamobcompat.enlist.unavailable_build");
            return null;
        }
        RecruitsBinding.applyVariantFromVillager(actor, person);
        if (!GuardProxy.personName(person).isEmpty()) {
            actor.setCustomName(Component.literal(GuardProxy.personName(person)));
        }
        if (player == null) {
            // Recruits' work-block conversion: an unowned recruit, hired later through Recruits' own screen.
            context.prepare(actor);
            if (!level.addFreshEntity(actor)) {
                actor.discard();
                context.refuse("message.mcamobcompat.enlist.spawn_refused");
                return null;
            }
            return actor;
        }
        Object group = context.group();
        if (group == null) {
            List<Object> groups = RecruitsBinding.playerGroups(player);
            group = groups.isEmpty() ? null : groups.get(0);
        }
        if (group == null || !RecruitsBinding.isGroup(group)) {
            actor.discard();
            context.refuse("message.mcamobcompat.enlist.no_group");
            return null;
        }
        // Recruits takes its fee inside its own hire; what it took is measured, as exact stacks of its own
        // configured currency, so a rollback gives back those very stacks and nothing a listener changed.
        List<ItemStack> before = PlayerReceipts.snapshot(player);
        Optional<Item> currency = RecruitsBinding.currency();
        boolean hired = RecruitsBinding.handleRecruiting(player, group, actor);
        PlayerReceipts.record(before, PlayerReceipts.snapshot(player), context.receipt(),
                currency.<java.util.function.Predicate<ItemStack>>map(item -> stack -> stack.is(item)).orElse(null));
        if (!hired) {
            // Recruits refused (cost, unit cap, a listener) and said why; anything it took goes back.
            PlayerReceipts.refund(player, context.receipt());
            actor.discard();
            context.refuse("message.mcamobcompat.enlist.hire_refused");
            return null;
        }
        RecruitsBinding.setFollowState(actor, FOLLOW);
        RecruitsBinding.groupUuid(group).ifPresent(id -> RecruitsBinding.setGroup(actor, id));
        RecruitsBinding.setUpCompanion(actor);
        float fraction = person.getMaxHealth() <= 0.0F ? 1.0F : person.getHealth() / person.getMaxHealth();
        actor.setHealth(Math.max(1.0F, actor.getMaxHealth() * Math.min(1.0F, fraction)));
        context.prepare(actor);
        if (!level.addFreshEntity(actor)) {
            rollbackEnlistedActor(context, actor);
            actor.discard();
            context.refuse("message.mcamobcompat.enlist.spawn_refused");
            return null;
        }
        return actor;
    }

    /** Undoes the hire through Recruits' own dismissal, then refunds exactly what the hire took, once. */
    @Override
    public void rollbackEnlistedActor(EnlistContext context, Mob actor) {
        if (context.player() == null) {
            return; // a work-block conversion: nothing was hired or paid
        }
        if (RecruitsBinding.owned(actor)) {
            RecruitsBinding.disband(actor, context.player());
        }
        PlayerReceipts.refund(context.player(), context.receipt());
    }

    /**
     * A recruit can go home only when Recruits' own dismissal is bound and its whole inventory -- which
     * holds its equipment too -- can be read. A recruit whose inventory cannot be read is refused rather
     * than sent home with its equipment only: everything else it carried would leave with the actor.
     */
    @Override
    public ReleasePlan planRelease(Mob actor) {
        if (!RecruitsBinding.canDisband()) {
            return ReleasePlan.refuse("message.mcamobcompat.release.unavailable_build");
        }
        Optional<SimpleContainer> inventory = RecruitsBinding.inventory(actor);
        if (inventory.isEmpty()) {
            return ReleasePlan.refuse("message.mcamobcompat.release.inventory_unreadable");
        }
        List<ItemStack> stacks = new ArrayList<>();
        SimpleContainer container = inventory.get();
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }
        return ReleasePlan.ready(stacks);
    }

    /**
     * Ends a recruit's service through Recruits' own dismissal -- owner, team, group and unit count --
     * before it leaves the world for a civilian return. It is not killed, so no death effect runs. A
     * dismissal Recruits' own {@code Dismissed} event cancelled changes nothing and is reported as a
     * refusal; one that threw part-way is reported as partial, for an operator.
     */
    @Override
    public ReleaseResult releaseNativeState(Mob actor, ServerPlayer player) {
        if (RecruitsBinding.owned(actor)) {
            RecruitsBinding.Call call = RecruitsBinding.disbandChecked(actor, player);
            switch (call) {
                case MISSING -> {
                    return ReleaseResult.refused("message.mcamobcompat.release.unavailable_build", "disband is not bound");
                }
                case THREW -> {
                    return ReleaseResult.partial("Recruits' disband threw part-way; owned=" + RecruitsBinding.owned(actor)
                            + ", owner=" + RecruitsBinding.owner(actor).orElse(null)
                            + ", group=" + RecruitsBinding.group(actor).orElse(null));
                }
                case COMPLETED -> {
                    if (RecruitsBinding.owned(actor)) {
                        // Recruits posts its Dismissed event before it changes anything; still owned after a
                        // completed call means a listener cancelled the dismissal.
                        return ReleaseResult.refused("message.mcamobcompat.release.cancelled",
                                "Recruits' Dismissed event was cancelled");
                    }
                }
            }
        }
        actor.setTarget(null);
        actor.getNavigation().stop();
        return ReleaseResult.released();
    }

    /** A recruit's possessions: its equipment and its inventory, which Recruits keeps apart. */
    @Override
    public List<ItemStack> possessions(Mob actor) {
        List<ItemStack> stacks = new ArrayList<>();
        Optional<SimpleContainer> inventory = RecruitsBinding.inventory(actor);
        if (inventory.isPresent()) {
            // Recruits mirrors the equipment into the first slots of this container, so the container
            // alone is the whole set; reading the equipment as well would count those items twice.
            SimpleContainer container = inventory.get();
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) {
                    stacks.add(stack.copy());
                }
            }
            return stacks;
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = actor.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                stacks.add(stack.copy());
            }
        }
        return stacks;
    }

    @Override
    public void clearPossessions(Mob actor) {
        RecruitsBinding.inventory(actor).ifPresent(SimpleContainer::clearContent);
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            actor.setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    /** The owner sends a hired recruit home; an operator may send any. */
    @Override
    public boolean mayReleaseToCivilian(Mob actor, ServerPlayer player) {
        Optional<UUID> owner = RecruitsBinding.owner(actor);
        return player.hasPermissions(2) || owner.map(player.getUUID()::equals).orElse(false);
    }
}
