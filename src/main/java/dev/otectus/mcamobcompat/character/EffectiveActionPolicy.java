package dev.otectus.mcamobcompat.character;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Pure server-side decision table resolving effective permitted actions for a character actor and
 * player in one canonical order:
 * <ol>
 *   <li>Validity / association / reach / hidden-proxy checks</li>
 *   <li>Native role and temporary encounter/duty context (preserving native-critical interactions)</li>
 *   <li>Mandatory restrictions (live objectives, hostility, minors, ownership, protected NPCs, per-player standing)</li>
 *   <li>Intersection with active module settings, datapack restrictions, global policy, and adapter capabilities</li>
 *   <li>Final action set plus localized refusal reason per blocked action</li>
 * </ol>
 *
 * <p>Pure Java with zero Minecraft runtime dependencies so every branch can be verified directly
 * by unit tests.
 */
public final class EffectiveActionPolicy {

    /** Concrete actions evaluated through the unified server policy. */
    public enum Action {
        SOCIAL_TALK,
        TRADE,
        NATIVE_INTERFACE,
        ORDER_FOLLOW,
        ORDER_STAY,
        ORDER_MOVE,
        EDITOR,
        CARRY_ON,
        SETTLE,
        ROMANCE,
        PARENTING,
        SURRENDER,
        REDEMPTION,
        SOCIAL_PAUSE,
        TOWNSTEAD_NEEDS
    }

    /** Immutable server-evaluated inputs for one (actor, player) decision. */
    public record Request(
            boolean associationValid,
            boolean hiddenProxyDirect,
            boolean actorAliveInDimension,
            boolean withinReach,
            boolean actorBusyOrLocked,
            boolean nativeCriticalGesture,
            boolean protectedActor,
            boolean juvenile,
            boolean hostileToPlayer,
            boolean inCombat,
            boolean nativeTradeAvailable,
            boolean nativeReputationBlocked,
            boolean ownedByOtherPlayer,
            boolean ownedByThisPlayer,
            boolean temporaryVisitor,
            boolean encounterActive,
            boolean encounterCaptiveOrObjective,
            boolean encounterMerchant,
            boolean encounterFriendlyIdleAllowed,
            boolean encounterBlocksSurrender,
            boolean adapterBridgingEnabled,
            boolean adapterMcaInteractionEnabled,
            boolean moduleRomanceEnabled,
            boolean moduleParentingEnabled,
            boolean moduleSettlementEnabled,
            boolean carryOnEnabled,
            boolean editorPermitted,
            boolean surrenderEligible,
            boolean surrenderedCalm,
            Set<Capability> adapterCapabilities) {

        public static Builder builder() {
            return new Builder();
        }
    }

    /** Immutable decision result: allowed actions, refusal reason keys, and optional status hint. */
    public record Decision(Set<Action> allowed, Map<Action, String> refusals, String statusHintKey) {

        public boolean allows(Action action) {
            return allowed.contains(action);
        }

        public String refusal(Action action) {
            return refusals.getOrDefault(action, "message.mcamobcompat.action.unavailable");
        }
    }

    private EffectiveActionPolicy() {
    }

    /** Evaluates the single unified decision table for one server request. */
    public static Decision evaluate(Request req) {
        EnumSet<Action> allowed = EnumSet.noneOf(Action.class);
        EnumMap<Action, String> refusals = new EnumMap<>(Action.class);
        String hint = "";

        // Step 1: Reject invalid/stale associations, direct hidden-proxy access, dead/unreachable actors.
        if (req == null || !req.associationValid() || !req.actorAliveInDimension()) {
            return denyAll("message.mcamobcompat.vanilla.unavailable", "");
        }
        if (req.hiddenProxyDirect()) {
            return denyAll("message.mcamobcompat.action.hidden_proxy", "");
        }
        if (!req.withinReach()) {
            return denyAll("message.mcamobcompat.action.out_of_reach", "");
        }

        // Step 2: Protected actors & native critical gestures preserve native gameplay exclusively.
        if (req.protectedActor()) {
            return denyAll("message.mcamobcompat.action.protected", "");
        }
        if (req.nativeCriticalGesture()) {
            Decision d = denyAll("message.mcamobcompat.action.native_priority", "");
            return d;
        }

        // Start from adapter-granted capabilities intersected with module switches (Step 4 baseline),
        // then strip mandatory restrictions (Steps 2-3).
        Set<Capability> caps = req.adapterCapabilities() == null ? Set.of() : req.adapterCapabilities();
        if (req.adapterBridgingEnabled() && req.adapterMcaInteractionEnabled()
                && caps.contains(Capability.MCA_INTERACTION)) {
            allowed.add(Action.SOCIAL_TALK);
            allowed.add(Action.SOCIAL_PAUSE);
            allowed.add(Action.TOWNSTEAD_NEEDS);
        } else {
            refusals.put(Action.SOCIAL_TALK, "message.mcamobcompat.action.mca_disabled");
        }
        if (req.nativeTradeAvailable() && caps.contains(Capability.NATIVE_INTERFACE)) {
            allowed.add(Action.TRADE);
        } else {
            refusals.put(Action.TRADE, "message.mcamobcompat.action.trade_unavailable");
        }
        if (caps.contains(Capability.NATIVE_INTERFACE)) {
            allowed.add(Action.NATIVE_INTERFACE);
        } else {
            refusals.put(Action.NATIVE_INTERFACE, "message.mcamobcompat.action.no_native_interface");
        }
        if (caps.contains(Capability.FOLLOW)) {
            allowed.add(Action.ORDER_FOLLOW);
        }
        if (caps.contains(Capability.STAY)) {
            allowed.add(Action.ORDER_STAY);
        }
        if (caps.contains(Capability.MOVE)) {
            allowed.add(Action.ORDER_MOVE);
        }
        if (req.editorPermitted() && caps.contains(Capability.EDITOR)) {
            allowed.add(Action.EDITOR);
        } else {
            refusals.put(Action.EDITOR, "message.mcamobcompat.action.editor_denied");
        }
        if (req.carryOnEnabled()) {
            allowed.add(Action.CARRY_ON);
        } else {
            refusals.put(Action.CARRY_ON, "message.mcamobcompat.carryon.disabled");
        }
        if (req.moduleSettlementEnabled() && caps.contains(Capability.SETTLE)) {
            allowed.add(Action.SETTLE);
        } else {
            refusals.put(Action.SETTLE, "message.mcamobcompat.action.settle_denied");
        }
        if (req.moduleRomanceEnabled() && allowed.contains(Action.SOCIAL_TALK)) {
            allowed.add(Action.ROMANCE);
        } else {
            refusals.put(Action.ROMANCE, "message.mcamobcompat.action.romance_disabled");
        }
        if (req.moduleParentingEnabled() && allowed.contains(Action.ROMANCE)) {
            allowed.add(Action.PARENTING);
        } else {
            refusals.put(Action.PARENTING, "message.mcamobcompat.action.parenting_disabled");
        }
        if (req.surrenderEligible()) {
            allowed.add(Action.SURRENDER);
        } else {
            refusals.put(Action.SURRENDER, "message.mcamobcompat.action.surrender_ineligible");
        }
        if (req.surrenderEligible() && req.surrenderedCalm()) {
            allowed.add(Action.REDEMPTION);
        } else {
            refusals.put(Action.REDEMPTION, "message.mcamobcompat.action.redemption_ineligible");
        }

        // Step 3a: AMBUSH / temporary encounter duties (restrictions only — never grant ownership).
        if (req.encounterActive()) {
            // Never pull active encounter actors off duty or settle/emancipate them.
            revoke(allowed, refusals, Action.ORDER_FOLLOW, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.ORDER_STAY, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.ORDER_MOVE, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.CARRY_ON, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.SETTLE, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.ROMANCE, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.SOCIAL_PAUSE, "message.mcamobcompat.ambush.on_duty");
            revoke(allowed, refusals, Action.TOWNSTEAD_NEEDS, "message.mcamobcompat.ambush.on_duty");
            if (req.encounterBlocksSurrender()) {
                revoke(allowed, refusals, Action.SURRENDER, "message.mcamobcompat.ambush.on_duty");
                revoke(allowed, refusals, Action.REDEMPTION, "message.mcamobcompat.ambush.on_duty");
            }
            if (req.encounterCaptiveOrObjective()) {
                hint = "message.mcamobcompat.ambush.captive_status";
                revoke(allowed, refusals, Action.SOCIAL_TALK, "message.mcamobcompat.ambush.captive_locked");
                revoke(allowed, refusals, Action.EDITOR, "message.mcamobcompat.ambush.captive_locked");
                revoke(allowed, refusals, Action.TRADE, "message.mcamobcompat.ambush.captive_locked");
                revoke(allowed, refusals, Action.SURRENDER, "message.mcamobcompat.ambush.captive_locked");
                revoke(allowed, refusals, Action.REDEMPTION, "message.mcamobcompat.ambush.captive_locked");
            } else if (req.encounterMerchant()) {
                hint = "message.mcamobcompat.ambush.merchant_duty";
                if (!req.encounterFriendlyIdleAllowed() || req.inCombat()) {
                    revoke(allowed, refusals, Action.SOCIAL_TALK, "message.mcamobcompat.ambush.on_duty");
                }
            } else {
                hint = "message.mcamobcompat.ambush.crew_duty";
                if (!req.encounterFriendlyIdleAllowed() || req.inCombat() || req.hostileToPlayer()) {
                    revoke(allowed, refusals, Action.SOCIAL_TALK, "message.mcamobcompat.ambush.on_duty");
                }
            }
        }

        // Step 3b: Mandatory age, hostility, reputation, combat, busy-lock, ownership, and visitor gates.
        if (req.juvenile()) {
            revoke(allowed, refusals, Action.ROMANCE, "message.mcamobcompat.action.juvenile");
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.action.juvenile");
            revoke(allowed, refusals, Action.TRADE, "message.mcamobcompat.action.juvenile");
        }
        if (req.temporaryVisitor()) {
            revoke(allowed, refusals, Action.ROMANCE, "message.mcamobcompat.action.visitor");
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.action.visitor");
            revoke(allowed, refusals, Action.TOWNSTEAD_NEEDS, "message.mcamobcompat.action.visitor");
        }
        if (req.ownedByOtherPlayer()) {
            revoke(allowed, refusals, Action.ORDER_FOLLOW, "message.mcamobcompat.action.not_owner");
            revoke(allowed, refusals, Action.ORDER_STAY, "message.mcamobcompat.action.not_owner");
            revoke(allowed, refusals, Action.ORDER_MOVE, "message.mcamobcompat.action.not_owner");
            revoke(allowed, refusals, Action.NATIVE_INTERFACE, "message.mcamobcompat.action.not_owner");
            revoke(allowed, refusals, Action.CARRY_ON, "message.mcamobcompat.action.not_owner");
            revoke(allowed, refusals, Action.ROMANCE, "message.mcamobcompat.action.owned");
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.action.owned");
        } else if (req.ownedByThisPlayer()) {
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.action.owned");
        }
        if (req.nativeReputationBlocked()) {
            revoke(allowed, refusals, Action.SOCIAL_TALK, "message.mcamobcompat.tensura.reputation_denied");
            revoke(allowed, refusals, Action.TRADE, "message.mcamobcompat.tensura.reputation_denied");
            revoke(allowed, refusals, Action.ROMANCE, "message.mcamobcompat.tensura.reputation_denied");
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.tensura.reputation_denied");
        }
        if (req.hostileToPlayer() && !req.surrenderedCalm()) {
            revoke(allowed, refusals, Action.SOCIAL_TALK, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.TRADE, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.NATIVE_INTERFACE, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.ORDER_FOLLOW, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.ORDER_STAY, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.ORDER_MOVE, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.ROMANCE, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.PARENTING, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.CARRY_ON, "message.mcamobcompat.action.hostile");
            revoke(allowed, refusals, Action.SOCIAL_PAUSE, "message.mcamobcompat.action.hostile");
        }
        if (req.inCombat()) {
            revoke(allowed, refusals, Action.SOCIAL_TALK, "message.mcamobcompat.action.in_combat");
            revoke(allowed, refusals, Action.TRADE, "message.mcamobcompat.action.in_combat");
            revoke(allowed, refusals, Action.SOCIAL_PAUSE, "message.mcamobcompat.action.in_combat");
        }
        if (req.actorBusyOrLocked()) {
            revoke(allowed, refusals, Action.TRADE, "message.mcamobcompat.action.busy");
            revoke(allowed, refusals, Action.SOCIAL_PAUSE, "message.mcamobcompat.action.busy");
        }

        return new Decision(Collections.unmodifiableSet(allowed), Collections.unmodifiableMap(refusals), hint);
    }

    private static void revoke(EnumSet<Action> allowed, EnumMap<Action, String> refusals, Action action, String key) {
        allowed.remove(action);
        refusals.putIfAbsent(action, key);
    }

    private static Decision denyAll(String reasonKey, String hint) {
        EnumMap<Action, String> refusals = new EnumMap<>(Action.class);
        for (Action action : Action.values()) {
            refusals.put(action, reasonKey);
        }
        return new Decision(Set.of(), Collections.unmodifiableMap(refusals), hint);
    }

    public static final class Builder {
        private boolean associationValid = true;
        private boolean hiddenProxyDirect;
        private boolean actorAliveInDimension = true;
        private boolean withinReach = true;
        private boolean actorBusyOrLocked;
        private boolean nativeCriticalGesture;
        private boolean protectedActor;
        private boolean juvenile;
        private boolean hostileToPlayer;
        private boolean inCombat;
        private boolean nativeTradeAvailable;
        private boolean nativeReputationBlocked;
        private boolean ownedByOtherPlayer;
        private boolean ownedByThisPlayer;
        private boolean temporaryVisitor;
        private boolean encounterActive;
        private boolean encounterCaptiveOrObjective;
        private boolean encounterMerchant;
        private boolean encounterFriendlyIdleAllowed;
        private boolean encounterBlocksSurrender;
        private boolean adapterBridgingEnabled = true;
        private boolean adapterMcaInteractionEnabled = true;
        private boolean moduleRomanceEnabled = true;
        private boolean moduleParentingEnabled;
        private boolean moduleSettlementEnabled;
        private boolean carryOnEnabled;
        private boolean editorPermitted;
        private boolean surrenderEligible;
        private boolean surrenderedCalm;
        private Set<Capability> adapterCapabilities = Set.of();

        public Builder associationValid(boolean v) { this.associationValid = v; return this; }
        public Builder hiddenProxyDirect(boolean v) { this.hiddenProxyDirect = v; return this; }
        public Builder actorAliveInDimension(boolean v) { this.actorAliveInDimension = v; return this; }
        public Builder withinReach(boolean v) { this.withinReach = v; return this; }
        public Builder actorBusyOrLocked(boolean v) { this.actorBusyOrLocked = v; return this; }
        public Builder nativeCriticalGesture(boolean v) { this.nativeCriticalGesture = v; return this; }
        public Builder protectedActor(boolean v) { this.protectedActor = v; return this; }
        public Builder juvenile(boolean v) { this.juvenile = v; return this; }
        public Builder hostileToPlayer(boolean v) { this.hostileToPlayer = v; return this; }
        public Builder inCombat(boolean v) { this.inCombat = v; return this; }
        public Builder nativeTradeAvailable(boolean v) { this.nativeTradeAvailable = v; return this; }
        public Builder nativeReputationBlocked(boolean v) { this.nativeReputationBlocked = v; return this; }
        public Builder ownedByOtherPlayer(boolean v) { this.ownedByOtherPlayer = v; return this; }
        public Builder ownedByThisPlayer(boolean v) { this.ownedByThisPlayer = v; return this; }
        public Builder temporaryVisitor(boolean v) { this.temporaryVisitor = v; return this; }
        public Builder encounterActive(boolean v) { this.encounterActive = v; return this; }
        public Builder encounterCaptiveOrObjective(boolean v) { this.encounterCaptiveOrObjective = v; return this; }
        public Builder encounterMerchant(boolean v) { this.encounterMerchant = v; return this; }
        public Builder encounterFriendlyIdleAllowed(boolean v) { this.encounterFriendlyIdleAllowed = v; return this; }
        public Builder encounterBlocksSurrender(boolean v) { this.encounterBlocksSurrender = v; return this; }
        public Builder adapterBridgingEnabled(boolean v) { this.adapterBridgingEnabled = v; return this; }
        public Builder adapterMcaInteractionEnabled(boolean v) { this.adapterMcaInteractionEnabled = v; return this; }
        public Builder moduleRomanceEnabled(boolean v) { this.moduleRomanceEnabled = v; return this; }
        public Builder moduleParentingEnabled(boolean v) { this.moduleParentingEnabled = v; return this; }
        public Builder moduleSettlementEnabled(boolean v) { this.moduleSettlementEnabled = v; return this; }
        public Builder carryOnEnabled(boolean v) { this.carryOnEnabled = v; return this; }
        public Builder editorPermitted(boolean v) { this.editorPermitted = v; return this; }
        public Builder surrenderEligible(boolean v) { this.surrenderEligible = v; return this; }
        public Builder surrenderedCalm(boolean v) { this.surrenderedCalm = v; return this; }
        public Builder adapterCapabilities(Set<Capability> v) { this.adapterCapabilities = v; return this; }

        public Request build() {
            return new Request(associationValid, hiddenProxyDirect, actorAliveInDimension, withinReach,
                    actorBusyOrLocked, nativeCriticalGesture, protectedActor, juvenile, hostileToPlayer, inCombat,
                    nativeTradeAvailable, nativeReputationBlocked, ownedByOtherPlayer, ownedByThisPlayer,
                    temporaryVisitor, encounterActive, encounterCaptiveOrObjective, encounterMerchant,
                    encounterFriendlyIdleAllowed, encounterBlocksSurrender, adapterBridgingEnabled,
                    adapterMcaInteractionEnabled, moduleRomanceEnabled, moduleParentingEnabled,
                    moduleSettlementEnabled, carryOnEnabled, editorPermitted, surrenderEligible, surrenderedCalm,
                    adapterCapabilities);
        }
    }
}
