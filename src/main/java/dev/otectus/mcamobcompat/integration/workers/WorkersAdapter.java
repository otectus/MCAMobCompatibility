package dev.otectus.mcamobcompat.integration.workers;

import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsAdapter;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Villager Workers' workers as MCA characters: farmer, lumberjack, miner, builder, merchant,
 * fisherman, animal farmer, courier and cook, as Workers 2.0.3 registers them. Its work-area marker
 * entities and fishing bobbers are not characters and are never claimed.
 *
 * <p>A worker is a recruit by inheritance, so ownership, hiring and orders are Recruits' and this
 * adapter extends {@link RecruitsAdapter}; it is selected before it, so a worker has one adapter and
 * one identity. What differs is work: Workers marks a worker at work with its follow state 6, so MCA's
 * Move sends a worker back to work rather than off to wander, and Follow and Stay pause the job the
 * way Workers' own orders do -- the work area, home and route assignments are kept and resume.
 *
 * <p>Workers' own animal handling stays Workers': this mod's hunting protections concern MCA
 * villagers' chores only and are not applied to workers.
 */
public final class WorkersAdapter extends RecruitsAdapter {

    public static final WorkersAdapter INSTANCE = new WorkersAdapter();

    /** Workers' working follow state: {@code AbstractWorkerEntity.isWorking()} in 2.0.3. */
    static final int WORKING = 6;

    private static final List<String> GENERIC = List.of("Farmer", "Lumberjack", "Miner", "Builder", "Merchant",
            "Fisherman", "Animal Farmer", "Courier", "Cook", "Craftsman", "Storekeeper", "Worker");

    private WorkersAdapter() {
        super("workers", ModIntegrations.workers());
    }

    @Override
    public Optional<String> bindingProblem() {
        Optional<String> recruits = RecruitsBinding.problem();
        return recruits.isPresent() ? recruits : WorkersBinding.problem();
    }

    @Override
    public boolean bridgesActors() {
        return ModIntegrations.workers().bridgesWorkers();
    }

    @Override
    public boolean opensMcaInteraction() {
        return ModIntegrations.workers().opensMcaInteraction();
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ModIntegrations.workers().appearance();
    }

    @Override
    public boolean supports(Mob actor) {
        return !McaEntities.isMcaVillager(actor) && ModIds.WORKERS.equals(EntityType.getKey(actor.getType()).getNamespace())
                && WorkersBinding.isWorker(actor);
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        Set<Capability> set = EnumSet.copyOf(super.capabilities(actor));
        // A worker is never law enforcement, and a promotion is a recruit's, not a worker's.
        set.remove(Capability.LAW_ENFORCEMENT);
        set.remove(Capability.HOST_REPLACEMENT);
        return set;
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        NativeRoleState state = super.inspect(actor);
        boolean working = WorkersBinding.working(actor);
        String activity = working ? "activity.mcamobcompat.working" : state.activityKey();
        return new NativeRoleState(state.role(), state.owner(), activity, working);
    }

    /** Move puts a worker back to work: Workers' own working state, which keeps its assignments. */
    @Override
    protected int releasedState(Mob actor) {
        return WORKING;
    }

    /** A worker is never law enforcement: its person keeps a non-policing profession while it works. */
    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return project(dev.otectus.mcamobcompat.character.ServiceProfession.Role.WORKER, origin, civilianProfession, false);
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        return false;
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        return true;
    }

    // ------------------------------------------------------------------------------ village life

    /** A worker is a civilian: never alerted to defend anybody. */
    @Override
    public dev.otectus.mcamobcompat.combat.VillageDefender villageDefender() {
        return null;
    }

    /** A worker is defended as an MCA villager is: a hostile that targets or hurts it alerts guards and recruits. */
    @Override
    public boolean defendedAsCivilian(Mob actor) {
        return true;
    }

    /** Workers inherit recruits' "attack what the owner attacks", under their own option. */
    @Override
    protected boolean preventsFriendlyFire() {
        return ModIntegrations.workers().preventsFriendlyFire();
    }

    @Override
    public boolean showsNameTag() {
        return ModIntegrations.workers().showsNameTag();
    }

    private static final String MERCHANT = "merchant";
    private static final String CRAFTSMAN = "craftsman";
    private static final String COURIER = "courier";

    private static boolean hasWorkerRole(Mob actor, String path) {
        ResourceLocation id = EntityType.getKey(actor.getType());
        return ModIds.WORKERS.equals(id.getNamespace()) && path.equals(id.getPath());
    }

    private static boolean merchant(Mob actor) {
        return hasWorkerRole(actor, MERCHANT);
    }

    static boolean craftsman(Mob actor) {
        return hasWorkerRole(actor, CRAFTSMAN);
    }

    static boolean courier(Mob actor) {
        return hasWorkerRole(actor, COURIER);
    }

    private static boolean ownedBy(Mob actor, ServerPlayer player) {
        return player != null && RecruitsBinding.owned(actor)
                && RecruitsBinding.owner(actor).map(player.getUUID()::equals).orElse(false);
    }

    /** Multi-menu workers get role-specific hints explaining how to reach both native menus and MCA. */
    @Override
    public String hintKey(Mob actor) {
        if (merchant(actor)) {
            return "message.mcamobcompat.workers.merchant_hint";
        }
        if (craftsman(actor)) {
            return "message.mcamobcompat.workers.craftsman_hint";
        }
        if (courier(actor)) {
            return "message.mcamobcompat.workers.courier_hint";
        }
        return hintKey();
    }

    /** Whether this worker exposes a primary role screen or stall beyond standard Recruits management. */
    @Override
    public boolean tradesNatively(Mob actor) {
        if (merchant(actor)) {
            return true;
        }
        if (craftsman(actor)) {
            return RecruitsBinding.owned(actor) && WorkersBinding.hasActiveWorkArea(actor);
        }
        if (courier(actor)) {
            return RecruitsBinding.owned(actor);
        }
        return false;
    }

    /**
     * Per-player access check for MCA's screen button and {@code /mcamobcompat character trade} / {@code orders}:
     * merchants trade with anyone, craftsmen open Crafting Orders for players permitted by their assigned
     * {@code WorkshopArea}, and couriers open their delivery routes screen for their owner.
     */
    @Override
    public boolean tradesNatively(Mob actor, ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (merchant(actor)) {
            return true;
        }
        if (craftsman(actor)) {
            return RecruitsBinding.owned(actor) && WorkersBinding.canPlayerAccessWorkArea(actor, player);
        }
        if (courier(actor)) {
            return ownedBy(actor, player);
        }
        return false;
    }

    @Override
    public String primaryScreenButtonKey(Mob actor) {
        if (craftsman(actor)) {
            return "gui.mcamobcompat.button.craft_orders";
        }
        if (courier(actor)) {
            return "gui.mcamobcompat.button.routes";
        }
        return null;
    }

    /**
     * Opens the worker's plain-click role screen (merchant stall, craftsman workshop orders, courier routes) by
     * replaying the native interaction with crouch cleared.
     */
    @Override
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return dev.otectus.mcamobcompat.bridge.GuardInteractions.withCrouch(player, false,
                () -> dev.otectus.mcamobcompat.bridge.GuardInteractions.interactAfterHook(player, actor,
                        net.minecraft.world.InteractionHand.MAIN_HAND));
    }

    /**
     * A crouching click opens Workers' own management for the worker's owner (or Recruits' hire screen when unhired),
     * matching Recruits. When a hired worker is crouch-clicked by a non-owner: on a merchant, opens the stall for
     * customers; on a craftsman, opens Workshop Crafting Orders for teammates or operators permitted by the assigned
     * {@code WorkshopArea}; otherwise delegates to Recruits' native handling (including faction takeover or no-op).
     */
    @Override
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, net.minecraft.world.InteractionHand hand) {
        if (RecruitsBinding.owned(actor) && !ownedBy(actor, player)) {
            if (merchant(actor) || (craftsman(actor) && WorkersBinding.canPlayerAccessWorkArea(actor, player))) {
                return openNativeTrade(player, actor);
            }
        }
        return super.openNativeInterface(player, actor, hand);
    }

    /** A worker is a recruit by inheritance: Recruits' own items are its controls as well as Workers'. */
    @Override
    public boolean isNativeTool(net.minecraft.world.item.ItemStack stack) {
        if (super.isNativeTool(stack)) {
            return true;
        }
        return !stack.isEmpty() && ModIds.RECRUITS.equals(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }

    @Override
    protected List<String> genericNames() {
        return GENERIC;
    }

    /** A worker needs its work and home areas releasable too, besides everything a recruit needs. */
    @Override
    public ReleasePlan planRelease(Mob actor) {
        if (!WorkersBinding.canReleaseAssignments()) {
            return ReleasePlan.refuse("message.mcamobcompat.release.unavailable_build");
        }
        return super.planRelease(actor);
    }

    /**
     * Frees the worker's work and home areas through Workers, then ends its service through Recruits, and
     * gives back the chunks it kept loaded only once both succeeded: a ticket released is part of a
     * completed departure, never a substitute for one.
     */
    @Override
    public ReleaseResult releaseNativeState(Mob actor, ServerPlayer player) {
        WorkersBinding.Release assignments = WorkersBinding.releaseAssignments(actor);
        if (!assignments.complete()) {
            String evidence = "work area " + assignments.workArea().name().toLowerCase(java.util.Locale.ROOT)
                    + ", home " + assignments.home().name().toLowerCase(java.util.Locale.ROOT) + ": " + assignments.failure();
            return assignments.mutated() ? ReleaseResult.partial(evidence)
                    : ReleaseResult.refused("message.mcamobcompat.release.unavailable_build", evidence);
        }
        ReleaseResult dismissal = super.releaseNativeState(actor, player);
        if (dismissal.status() != ReleaseResult.Status.RELEASED) {
            if (assignments.mutated()) {
                // The work and home areas are already free; the dismissal is not done. Neither can be undone
                // without guessing, so the transition waits for an operator with both facts.
                return ReleaseResult.partial("work and home areas released, then: " + dismissal.evidence());
            }
            return dismissal;
        }
        WorkersChunkTickets.release(actor);
        return dismissal;
    }

    /** A worker's return needs Workers' assignment release as well as Recruits' dismissal. */
    @Override
    public TransitionSupport transitions() {
        TransitionSupport base = super.transitions();
        boolean release = base.returnToCivilian() && WorkersBinding.canReleaseAssignments()
                && RecruitsBinding.canReadInventory();
        return new TransitionSupport(base.enlist(), base.enlistReason(), release,
                release ? "" : "message.mcamobcompat.release.unavailable_mod_build", false,
                "message.mcamobcompat.transition.unavailable");
    }

    /** A worker does not fight: in a crossfire it is a civilian. */
    @Override
    public dev.otectus.mcamobcompat.combat.CombatPolicy.Kind combatKind(Mob actor) {
        return dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.NATIVE_CIVILIAN;
    }

}
