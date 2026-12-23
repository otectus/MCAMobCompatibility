package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.PlatformArtifacts;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Everything this mod knows about one native mod's NPCs as MCA characters: which entities they are,
 * what MCA's orders mean to them, how their own screens are reached, and which structural changes
 * (enlistment, civilian return, host replacement) are safe on the installed build.
 *
 * <p>An adapter <b>never runs a second controller</b>. Combat, navigation, formations and work stay
 * with the native mod; an adapter only translates an explicit, validated order through the native
 * mod's own operations, and reads native state through the native mod's own accessors. It holds no
 * native type: the actor arrives as a vanilla {@link Mob} and every native member is reached through
 * the integration's binding class.
 *
 * <p>Exactly one adapter is selected per actor (see {@link NativeCharacterAdapters}), most specific
 * first, so a Villager Workers worker -- which is a Villager Recruits recruit by inheritance -- is
 * never claimed by both.
 */
public abstract class NativeCharacterAdapter {

    private final ResourceLocation id;
    private final IntegrationModule module;

    protected NativeCharacterAdapter(String path, IntegrationModule module) {
        this.id = McaMobCompat.id(path);
        this.module = module;
    }

    /** The adapter id, persisted in each record: {@code mcamobcompat:recruits} and so on. */
    public final ResourceLocation id() {
        return id;
    }

    /** The integration module whose mod this adapter speaks for. */
    public final IntegrationModule module() {
        return module;
    }

    public String displayName() {
        return module.displayName();
    }

    /** The native mod is installed and its module is switched on, on a platform it is verified for. */
    public boolean isActive() {
        return module.isActive() && platformProblem().isEmpty();
    }

    /**
     * Why this adapter is unavailable on this platform -- no verified build of its mod exists for it --
     * or empty when it is available. Reported whether or not a mod with its id is installed. Content
     * built into Minecraft is available everywhere.
     */
    public Optional<String> platformProblem() {
        return module.isBuiltIn() ? Optional.empty() : PlatformArtifacts.unavailable(module.modId(), module.displayName());
    }

    // ------------------------------------------------------------------------------ policy seams

    /**
     * Optional third-party mod id this adapter specifically bridges when hosted on {@code minecraft}
     * (e.g. {@code goety} or {@code irons_spellbooks}), or empty when the target content is built-in.
     */
    public Optional<String> targetModId() {
        return module.isBuiltIn() ? Optional.empty() : Optional.of(module.modId());
    }

    /** Whether the target mod for this adapter is installed (always true for built-in vanilla adapters). */
    public boolean isTargetModPresent() {
        return targetModId().map(IntegrationModule::isModLoaded).orElseGet(module::isPresent);
    }

    /** Installed version of this adapter's target mod, or {@code "built in"} / version when built-in. */
    public Optional<String> targetModVersion() {
        Optional<String> target = targetModId();
        return target.isPresent() ? IntegrationModule.modVersion(target.get()) : module.installedVersion();
    }

    /**
     * Whether this adapter's claim is exclusive: an actor of a type it supports is never offered to a later
     * adapter, whether this one is switched on or not. Structural ownership is kept apart from activation,
     * so a switched-off integration never falls through to another adapter -- a datapack that tags a
     * Pillager as a guard does not hand it to Guard Villagers while the Pillager integration is off.
     */
    public boolean claimsExclusively() {
        return false;
    }

    /** Whether this adapter is currently bridging this specific actor (for per-variant config toggles). */
    public boolean bridgesActor(Mob actor) {
        return bridgesActors();
    }

    /** Whether this adapter is currently bridging records of {@code actorType} (used when the actor is unloaded). */
    public boolean bridgesActorType(String actorType) {
        return bridgesActors();
    }

    /**
     * Whether an actor with no person yet gets one now. Separate from whether anyone may talk to it: a
     * hostile Pillager has a person, a face and a name, and talks to nobody. The default is 0.3.0's rule,
     * where a person exists exactly when MCA's screen is reachable.
     */
    public boolean createsIdentity(Mob actor) {
        return opensMcaInteraction();
    }

    /**
     * Whether this player may reach the actor's person through MCA's social screen right now, and if not,
     * why. Asked on the server, per player, at the click and again at every MCA request.
     */
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        return isHostileTo(actor, player) ? SocialAccess.refused("message.mcamobcompat.character.hostile")
                : SocialAccess.ALLOWED;
    }

    /**
     * Whether a client may expect a plain click on this actor to open MCA's screen, from what the client can
     * see (synced flags only). When it may not, the click is left entirely native on both sides -- a player
     * raising a shield at a raider must never have the click taken. The server still decides who may talk.
     */
    public boolean clientMayTalk(Mob actor) {
        return true;
    }

    /**
     * Whether this kind of actor has native controls of its own: Guard Villagers' inventory, Recruits' and Workers'
     * orders, a shop. One without (a Pillager) shows no Other button on MCA's screen.
     */
    public boolean hasNativeInterface() {
        return true;
    }

    /**
     * Whether this actor has native controls to open: MCA's screen shows its person an <b>Other</b> button, which
     * opens them ({@link #openNativeControls}), as {@code /mcamobcompat character controls} does. Asked on both
     * sides, so it reads only what the client also knows; the server asks again when the button is pressed.
     */
    public boolean hasNativeInterface(Mob actor) {
        return hasNativeInterface();
    }

    /** How the person belongs to the places the actor passes through. The default is an ordinary resident. */
    public Residency residency(Mob actor) {
        return Residency.RESIDENT;
    }

    /**
     * Whether the person's MCA name is written onto the actor as its custom name, as 0.3.0 does for guards,
     * recruits and workers. An adapter that answers false keeps the name on the person only: clients draw it
     * from there, the actor's own name stays exactly what a player or a command gave it, and nothing native
     * -- persistence, a timer, a death message -- ever changes because a person was given a name.
     */
    public boolean namesActor() {
        return true;
    }

    /**
     * Whether the hidden person must be invisible to every other mob's choice of target. An isolated
     * person is never what a mob picks -- not as a villager to hunt, nor as a stand-in for its actor -- so
     * native target selection runs exactly as it would without it. 0.3.0's adapters re-aim such a choice at
     * their actor instead.
     */
    public boolean isolatesIdentity() {
        return false;
    }

    /**
     * Whether the actor's native role is hostile to people: it is never a civilian, a victim to defend, a
     * resident or law enforcement, whatever its person looks like.
     */
    public boolean hostileRole() {
        return false;
    }

    /**
     * Whether actors claimed by this adapter may enter the surrender/redemption lifecycle.
     * Defaults to {@link #hostileRole()}; adapters whose hostile factions keep surrender opt-in
     * override this to gate on their server configuration.
     */
    public boolean allowsSurrender(Mob actor) {
        return hostileRole();
    }

    /**
     * Whether this specific live actor is hostile right now (used for {@code mcamobcompat_hostile} sync).
     * Defaults to {@link #hostileRole()}; neutral-but-provocable adapters override this.
     */
    public boolean isCurrentlyHostile(Mob actor) {
        return hostileRole();
    }

    /** What this actor is in a crossfire decision ({@code combat.CombatPolicy}). */
    public dev.otectus.mcamobcompat.combat.CombatPolicy.Kind combatKind(Mob actor) {
        return dev.otectus.mcamobcompat.combat.CombatPolicy.Kind.NATIVE_COMBATANT;
    }

    // ------------------------------------------------------------------------------ village life

    /**
     * How this adapter's actors defend a village's people -- MCA villagers, and the civilians among the
     * characters -- with its own options and its own mod's rules; null when they never do, the default. Asked
     * by {@code event.GuardAlerts} for every alert.
     */
    public dev.otectus.mcamobcompat.combat.VillageDefender villageDefender() {
        return null;
    }

    /**
     * Whether this actor is a civilian whom the village defends as it defends an MCA villager: a hostile that
     * targets or hurts it alerts the defenders around it. False for a combatant, which fights for itself.
     */
    public boolean defendedAsCivilian(Mob actor) {
        return false;
    }

    /**
     * Whether this actor's own choice of {@code villager}, an MCA villager, as its target is cancelled: each
     * adapter's friendly-fire rule, with its own option. False by default.
     */
    public boolean vetoesVillagerTarget(Mob actor, LivingEntity villager) {
        return false;
    }

    /**
     * Holds the actor in place while its person is restrained (MCA: Crime's {@code mcacrime:restrained}), through
     * its own mod's orders: called with {@code held} true once when the restraint starts and false once when it
     * ends. Navigation is stopped every tick of a restraint whatever this does; the default adds nothing.
     */
    public void holdForRestraint(Mob actor, boolean held) {
    }

    /**
     * Whether a hold of this adapter's is recorded on the actor itself, so one that outlived its restraint -- the
     * effect ran out while the actor was not loaded -- is released when the actor next ticks.
     */
    public boolean heldForRestraint(Mob actor) {
        return false;
    }

    /**
     * Whether the person's MCA name is shown above the actor for good once written onto it: each adapter's own
     * option. Only ever turns a nameplate on; one already showing is never hidden.
     */
    public boolean showsNameTag() {
        return false;
    }

    /**
     * Whether the actor keeps a shop or role screen of its own for players -- a Wandering Trader's offers, a Workers
     * merchant's stall, a Craftsman's workshop orders, a Courier's routes, or a noble's hiring -- reached through
     * {@link #openNativeTrade}.
     */
    public boolean tradesNatively(Mob actor) {
        return false;
    }

    /**
     * Whether {@code player} may open this actor's primary native role screen right now via MCA's screen button or
     * {@code /mcamobcompat character trade} / {@code orders}. Defaults to {@link #tradesNatively(Mob)}.
     */
    public boolean tradesNatively(Mob actor, ServerPlayer player) {
        return player != null && tradesNatively(actor);
    }

    /**
     * Optional translation key replacing MCA's {@code gui.button.trade} label on {@code InteractScreen} when this
     * actor's primary native screen is a role menu rather than a shop (for example {@code Craft Orders} on a
     * Craftsman or {@code Routes} on a Courier). Null keeps MCA's own {@code Trade} label.
     */
    public String primaryScreenButtonKey(Mob actor) {
        return null;
    }

    /** Opens the actor's own shop for this player, through the actor's own interaction. */
    public InteractionResult openNativeTrade(ServerPlayer player, Mob actor) {
        return openNativeInterface(player, actor, InteractionHand.MAIN_HAND);
    }

    /**
     * What the character is to the people around it, for {@code MobCompatibilityAPI.characterInfo}: a hostile
     * role, a visitor passing through, or one in service. A visitor's residency is not by itself a visitor's
     * standing: a patrol's soldier passing a village is still a soldier.
     */
    public dev.otectus.mcamobcompat.api.CharacterInfo.Standing standing(Mob actor) {
        if (hostileRole()) {
            return dev.otectus.mcamobcompat.api.CharacterInfo.Standing.HOSTILE;
        }
        return residency(actor) == Residency.VISITOR ? dev.otectus.mcamobcompat.api.CharacterInfo.Standing.VISITOR
                : dev.otectus.mcamobcompat.api.CharacterInfo.Standing.SERVICE;
    }

    /**
     * How long, in ticks, a social pause may hold this actor while a player talks to it, when the server
     * allows pauses at all; zero for never. The default is 0.3.0's thirty seconds.
     */
    public int socialPauseTicks(Mob actor) {
        return 600;
    }

    /** Whether a held social pause must end now because the actor's own business comes first: danger, trade. */
    public boolean socialPauseInterrupted(Mob actor) {
        return false;
    }

    /**
     * Whether this adapter decides every MCA action for its persons ({@link #mcaAction}). False keeps 0.3.0's
     * rule: MCA runs every command, and only Follow, Stay and Move are carried to the actor.
     */
    public boolean decidesMcaActions() {
        return false;
    }

    /** Whether an open MCA session should be closed during sync ticks when {@link #socialAccess} becomes denied. */
    public boolean closesOvertakenSessions() {
        return decidesMcaActions();
    }

    /**
     * What MCA's command handler should do with {@code command} from this player, for an adapter that
     * {@linkplain #decidesMcaActions decides MCA actions}. Asked before MCA runs, so a refusal spends nothing
     * and changes nothing.
     */
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return McaAction.PASS;
    }

    /**
     * MCA's own dialogue answers, by name, that this player is offered for the person of this actor on the
     * named question beyond those MCA's constraints admit: an answer MCA ships but reserves for a role its
     * constraints do not know. Only asked for an adapter that {@link #decidesMcaActions}, for a player who may
     * make requests of this person at all; what the answer then does is MCA's, through {@link #mcaAction}.
     * None by default.
     */
    public Set<String> admittedDialogueAnswers(Mob actor, ServerPlayer player, String question) {
        return Set.of();
    }

    /**
     * Why this actor left the world, read from the evidence at its discard, for an adapter whose actors
     * leave natively; null keeps 0.3.0's rule, where the person made for a discarded actor goes with it.
     */
    public DepartureCause departureCause(Mob actor) {
        return null;
    }

    /**
     * Seeds what the role needs on a brand-new person, once, before it is committed: an adult, and a
     * deterministic outfit for the role. Never called on a person who already existed.
     */
    public void seedIdentity(Mob actor, net.minecraft.world.entity.npc.Villager identity) {
    }

    /** Whether this adapter's visitors may settle down as residents (the settlement transition). */
    public boolean allowsSettlement() {
        return false;
    }

    /**
     * Whether the binding this adapter needs resolved on the installed build. Empty when it did; the
     * reason otherwise, which the adapters report shows.
     */
    public Optional<String> bindingProblem() {
        return Optional.empty();
    }

    /** Whether the server gives this adapter's actors an MCA identity at all (its config option). */
    public abstract boolean bridgesActors();

    /**
     * Whether MCA villager social and gameplay systems are active for this adapter's actors.
     * Defaults to {@link #bridgesActors()}, and is overridden when a visual proxy is needed for
     * themed MCA appearance even while social behavior is disabled.
     */
    public boolean mcaSocialBehavior() {
        return bridgesActors();
    }

    /** Whether a plain click opens MCA's screen through the hidden identity (its config option). */
    public abstract boolean opensMcaInteraction();

    /** How clients should draw this adapter's actors (its config option). */
    public abstract AppearanceMode appearanceMode();

    /**
     * Whether this adapter claims the actor. Structural and cheap -- it runs for every mob that ticks
     * until the answer is cached per type and class -- and never consults per-entity state.
     */
    public abstract boolean supports(Mob actor);

    /**
     * Per-instance eligibility checked on every lookup AFTER type-level matching in
     * {@link NativeCharacterAdapters}, so instance-mutable state (e.g., player/master ownership or baby
     * state) can veto bridging without poisoning the per-{@code EntityType} claim cache.
     */
    public boolean acceptsInstance(Mob actor) {
        return actor != null;
    }

    /** Whether the actor is one this adapter can bridge right now: active, enabled, supported and eligible. */
    public final boolean bridges(Mob actor) {
        return isActive() && bindingProblem().isEmpty() && supports(actor) && acceptsInstance(actor)
                && bridgesActor(actor);
    }

    /** What the adapter can do for this actor on this build. */
    public Set<Capability> capabilities(Mob actor) {
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR);
        if (opensMcaInteraction()) {
            set.add(Capability.MCA_INTERACTION);
        }
        if (appearanceMode() == AppearanceMode.MCA) {
            set.add(Capability.MCA_APPEARANCE);
        }
        return set;
    }

    /** The native role and owner, read from the native mod's own state. */
    public NativeRoleState inspect(Mob actor) {
        String role = EntityType.getKey(actor.getType()).getPath();
        if (SurrenderState.isCalm(actor)) {
            return new NativeRoleState(role, null, "activity.mcamobcompat.surrendered", false);
        }
        if (SurrenderState.isRetaliating(actor)) {
            return new NativeRoleState(role, null, "activity.mcamobcompat.retaliating", false);
        }
        return NativeRoleState.of(role);
    }

    /**
     * Carries out an order through the native mod's own operations, honouring its ownership rules.
     * The default is that the adapter has no such operation.
     */
    public CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor, CharacterCommand command) {
        return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
    }

    /**
     * The order the actor is carrying out by its native mod's own state right now -- following its owner, holding,
     * or going about its business -- in MCA's terms, or empty where this adapter cannot read it. MCA's own screen
     * is kept to it, so MCA offers Follow, Stay and Move as the actor actually stands, whichever screen gave the
     * order (see {@code CharacterCommandRouter#reconcileMovement}).
     */
    public Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        return Optional.empty();
    }

    /**
     * Carries out, once a tick, the part of an order the native mod does not do by itself for a bridged actor (a
     * Guard Villagers guard following a player its own rule would not follow). Nothing by default.
     */
    public void tickOrders(Mob actor) {
    }

    /**
     * Brings an existing person up to what this adapter now gives a new one, once a second while the pair ticks
     * (an Illager's person still in the coat an older build gave every Illager). Nothing by default.
     */
    public void maintainIdentity(Mob actor, net.minecraft.world.entity.npc.Villager identity) {
    }

    /**
     * Opens the native mod's own inventory or management screen for this player: the gesture the
     * native mod expects, replayed onto the actor after the Forge hooks were already offered.
     */
    public InteractionResult openNativeInterface(ServerPlayer player, Mob actor, InteractionHand hand) {
        return GuardInteractions.interactAfterHook(player, actor, hand);
    }

    /**
     * Opens the native screen from MCA's Other button or the {@code controls} command rather than a click: the native
     * mod's own crouching gesture, with the crouch set for the one call.
     */
    public InteractionResult openNativeControls(ServerPlayer player, Mob actor) {
        return GuardInteractions.withCrouch(player, true, () -> openNativeInterface(player, actor, InteractionHand.MAIN_HAND));
    }

    /** Whether a held item belongs to the native mod's own controls and must reach the actor natively. */
    public boolean isNativeTool(ItemStack stack) {
        return !stack.isEmpty() && module.namespace().equals(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }

    /**
     * Per-actor check for items that must reach the native mod directly (e.g. an active gem request
     * item for a Dwarf villager), without overriding plain clicks for unrelated items.
     */
    public boolean isNativeTool(Mob actor, ItemStack stack) {
        return isNativeTool(stack);
    }

    /**
     * Whether this interaction click should pass directly through to the native handler untouched
     * even while MCA interaction is enabled (for example revealing an unfound Kobold Rascal once).
     */
    public boolean passesThroughNativeInteract(Mob actor, Player player, InteractionHand hand) {
        return false;
    }

    /** Whether this actor is hostile to the player right now, in which case MCA's social screen stays shut. */
    public boolean isHostileTo(Mob actor, Player player) {
        return actor.getTarget() == player;
    }

    /**
     * The profession the identity carries while it serves this actor, or null to leave whatever it has.
     * The profession is what MCA and its add-ons read, so it decides whether a character is law
     * enforcement; a native combat role is not by itself a reason to make anyone a guard. See
     * {@link ServiceProfession}: adapters that serve a role answer with its projection, worked out afresh
     * each time from the current policy, so a profession set under an old policy never lingers.
     *
     * @param civilianProfession the person's own profession recorded at enlistment, or empty
     */
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return null;
    }

    /** The {@link ServiceProfession} projection as a profession id, for an adapter of this role. */
    protected static ResourceLocation project(ServiceProfession.Role role, CharacterOrigin origin,
                                              String civilianProfession, boolean lawEnforcement) {
        return ResourceLocation.tryParse(ServiceProfession.serving(role, origin, civilianProfession, lawEnforcement));
    }

    /** Whether paths MCA lays for the identity (an add-on's escort) are replayed onto the actor. */
    public boolean relaysNavigation() {
        return false;
    }

    /** Whether a target an add-on set on the identity is pushed up to this actor. */
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        return false;
    }

    /**
     * Whether a hit on this actor counts, to MCA and its add-ons, as an assault on the person. A
     * soldier struck in a battle its own side is fighting is not a crime victim; the physical damage
     * lands natively either way.
     */
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        return true;
    }

    /** The actor's custom name if it is a real name, not a generic label the native mod gave it. */
    public Optional<String> meaningfulName(Mob actor) {
        if (!actor.hasCustomName()) {
            return Optional.empty();
        }
        String name = actor.getCustomName().getString();
        return name.isBlank() || genericNames().contains(name) ? Optional.empty() : Optional.of(name);
    }

    /** Labels the native mod uses as names that do not name anybody: "Recruit", "Village Guard". */
    protected List<String> genericNames() {
        return List.of();
    }

    /** Which structural transitions are safe on this build, with a reason for each one that is not. */
    public TransitionSupport transitions() {
        return TransitionSupport.NONE;
    }

    /**
     * Creates, initialises and adds the native actor an enlisting villager becomes, through the native
     * mod's own initialisation and, where it has one, its own hiring and payment. Null, with the reason
     * in the context, when it could not be done; nothing is left in the world and nothing is kept from
     * the player then.
     */
    public Mob createEnlistedActor(EnlistContext context) {
        context.refuse("message.mcamobcompat.enlist.unavailable");
        return null;
    }

    /**
     * Undoes {@link #createEnlistedActor} for an actor the transition could not commit: the native
     * mod's own bookkeeping first, then the payment from the receipt, then the actor itself. The
     * transition removes the actor from the world after this returns.
     */
    public void rollbackEnlistedActor(EnlistContext context, Mob actor) {
    }

    /**
     * Checks, before anything changes, everything a civilian return needs from the native mod: that the
     * bindings for its release resolved, and a complete read of the actor's possessions -- never a partial
     * one, since what is not read would leave the world with the actor. A refusal changes nothing.
     */
    public ReleasePlan planRelease(Mob actor) {
        return ReleasePlan.ready(possessions(actor));
    }

    /**
     * Releases the actor from the native mod's own bookkeeping before it leaves the world for a civilian
     * return -- groups, unit counts, work assignments, chunk tickets -- and says exactly how that went. It
     * must not kill the actor. {@link ReleaseResult.Status#REFUSED_UNCHANGED} means nothing native changed
     * (a binding is missing, or the native mod's own event cancelled it); {@link ReleaseResult.Status#PARTIAL}
     * means something changed and the release could not finish, which keeps the transition open for an
     * operator with the evidence, rather than guessing an inverse.
     */
    public ReleaseResult releaseNativeState(Mob actor, ServerPlayer player) {
        return ReleaseResult.released();
    }

    /**
     * The actor's possessions to hand to the person on a civilian return: equipment and cargo. The
     * stacks are removed from the actor only by {@link #clearPossessions}, after they have all fitted.
     */
    public List<ItemStack> possessions(Mob actor) {
        return List.of();
    }

    /** Empties what {@link #possessions} reported, once the transfer has been committed. */
    public void clearPossessions(Mob actor) {
    }

    /**
     * The player who owns this actor for the editor policy: the native owner of a hired NPC, or null
     * for one nobody owns, which anyone the policy admits may edit.
     */
    public UUID editorOwner(Mob actor) {
        return inspect(actor).owner();
    }

    /** Whether this player may end the actor's native role and send the person home. */
    public boolean mayReleaseToCivilian(Mob actor, ServerPlayer player) {
        UUID owner = inspect(actor).owner();
        return owner == null ? player.hasPermissions(2) : owner.equals(player.getUUID()) || player.hasPermissions(2);
    }

    /** A short, localised role label for the role line: the native entity's own name. */
    public Component roleLabel(Mob actor) {
        return actor.getType().getDescription();
    }

    /** What a civilian return needs, read before anything changes: exact possessions, or a refusal. */
    public record ReleasePlan(String refusalKey, List<ItemStack> possessions) {

        public static ReleasePlan ready(List<ItemStack> possessions) {
            List<ItemStack> copies = new java.util.ArrayList<>();
            for (ItemStack stack : possessions) {
                copies.add(stack.copy());
            }
            return new ReleasePlan("", List.copyOf(copies));
        }

        public static ReleasePlan refuse(String refusalKey) {
            return new ReleasePlan(refusalKey, List.of());
        }

        public boolean ready() {
            return refusalKey.isEmpty();
        }
    }

    /** How a native release went, with the reason and the evidence for anything but a clean release. */
    public record ReleaseResult(Status status, String reasonKey, String evidence) {

        public enum Status {
            /** The native mod released the actor completely. */
            RELEASED,
            /** Nothing native changed: a binding is missing, or the native mod refused or cancelled it. */
            REFUSED_UNCHANGED,
            /** Something native changed and the release could not finish. */
            PARTIAL
        }

        public static ReleaseResult released() {
            return new ReleaseResult(Status.RELEASED, "", "");
        }

        public static ReleaseResult refused(String reasonKey, String evidence) {
            return new ReleaseResult(Status.REFUSED_UNCHANGED, reasonKey, evidence == null ? "" : evidence);
        }

        public static ReleaseResult partial(String evidence) {
            return new ReleaseResult(Status.PARTIAL, "message.mcamobcompat.release.repair_required",
                    evidence == null ? "" : evidence);
        }
    }

    /**
     * What an adapter can do structurally, with a translatable reason for anything it cannot. A
     * transition whose interception is not proven on this build is reported here, never attempted.
     */
    public record TransitionSupport(boolean enlist, String enlistReason, boolean returnToCivilian,
                                    String returnReason, boolean hostReplacement, String hostReason) {

        public static final TransitionSupport NONE = new TransitionSupport(
                false, "message.mcamobcompat.enlist.unavailable",
                false, "message.mcamobcompat.release.unavailable",
                false, "message.mcamobcompat.transition.unavailable");
    }

    @Override
    public String toString() {
        return id.toString();
    }
}
