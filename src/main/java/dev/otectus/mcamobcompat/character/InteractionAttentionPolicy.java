package dev.otectus.mcamobcompat.character;

import java.util.UUID;

/**
 * Pure, loader-neutral policy for holding a bridged mob's attention while a player interacts or
 * converses with its MCA identity.
 *
 * <p>Separating the decision logic from live Minecraft entities makes every precedence rule,
 * hostility veto, emergency release, range bound, and rotation step exhaustively unit-testable
 * on the plain JVM without world state.
 */
public final class InteractionAttentionPolicy {

    /** Default interaction attention range (blocks) for vanilla MCA screens. */
    public static final double DEFAULT_MAX_RANGE = 12.0D;

    /** Hard upper bound (blocks) even when MCA: Conversations widens chat/continue reach. */
    public static final double MAX_CONVERSATIONS_RANGE = 24.0D;

    /** Distance beyond which a stale, unmanaged MCA screen session is cleared on the server. */
    public static final double STALE_MCA_SESSION_CLEAR_RANGE = 16.0D;

    /** Short danger lockout (ticks) after confirmed damage so an attacked mob is never re-pinned. */
    public static final long DAMAGE_LOCKOUT_TICKS = 60L;

    /** How long an unrecognized external proxy LOOK_TARGET write stays active without refresh. */
    public static final long FALLBACK_LOOK_LEASE_TICKS = 2L;

    /** Smooth yaw step (degrees/tick) for aligning body/entity yaw with head rotation. */
    public static final float BODY_YAW_STEP_DEGREES = 15.0F;

    /** Smooth yaw/pitch turn rates passed to {@code LookControl#setLookAt}. */
    public static final float LOOK_YAW_SPEED = 24.0F;
    public static final float LOOK_PITCH_SPEED = 24.0F;

    private InteractionAttentionPolicy() {
    }

    /** What the attention controller applies to a bridged mob on the current tick. */
    public enum Mode {
        /** No active attention hold; normal native AI runs untouched. */
        NONE,
        /** Smoothly face and track the player without suppressing movement. */
        FACE,
        /** Suppress self-directed locomotion while smoothly facing and tracking the player. */
        HOLD
    }

    /** Authoritative server-side source requesting attention for a bridged mob. */
    public enum Source {
        /** Open MCA interaction screen or dialogue ({@code EntityCommandHandler#interactingPlayer}). */
        MCA_INTERACTION,
        /** Active MCA: Conversations GUI or chat-mode conversation hold ({@code Source.CONVERSATION}). */
        CONVERSATIONS_HOLD,
        /** Ambient MCA: Conversations typing glance ({@code Source.TYPING}); face-only. */
        CONVERSATIONS_GLANCE,
        /** Fallback when an unbound external addon writes {@code LOOK_TARGET} onto a NoAI proxy. */
        PROXY_LOOK_FALLBACK
    }

    /** Result of evaluating whether to hold, face, or release an actor on the current tick. */
    public enum Decision {
        APPLY_HOLD,
        APPLY_FACE,
        RELEASE_ENDED,
        RELEASE_INVALID_PLAYER,
        RELEASE_OUT_OF_RANGE,
        RELEASE_HOSTILE,
        RELEASE_EMERGENCY,
        RELEASE_UNAVAILABLE,
        RELEASE_DISABLED;

        public boolean isActive() {
            return this == APPLY_HOLD || this == APPLY_FACE;
        }

        public boolean holdsMovement() {
            return this == APPLY_HOLD;
        }

        public boolean facesPlayer() {
            return this == APPLY_HOLD || this == APPLY_FACE;
        }

        public Mode mode() {
            return switch (this) {
                case APPLY_HOLD -> Mode.HOLD;
                case APPLY_FACE -> Mode.FACE;
                default -> Mode.NONE;
            };
        }

        /** Whether this release indicates hostility or danger that warrants a brief re-lock cooldown. */
        public boolean triggersDangerLockout() {
            return this == RELEASE_EMERGENCY;
        }

        /** Whether an unmanaged MCA interactingPlayer reference should be cleared cleanly on release. */
        public boolean shouldClearStaleMcaSession() {
            return this == RELEASE_INVALID_PLAYER || this == RELEASE_OUT_OF_RANGE;
        }
    }

    /** One candidate attention claimant resolved from MCA or a companion conversation mod. */
    public record Candidate(UUID playerId, Source source, boolean requestsMovementHold, double maxRange) {

        public Candidate(UUID playerId, Source source) {
            this(playerId, source, source != Source.CONVERSATIONS_GLANCE, DEFAULT_MAX_RANGE);
        }
    }

    /** Snapshot of all pure boolean/state inputs evaluated by {@link #decide(Context)}. */
    public record Context(
            boolean configEnabled,
            boolean actorUsable,
            boolean adapterActive,
            boolean playerUsable,
            boolean withinRange,
            boolean hostile,
            boolean socialAllowed,
            boolean emergency,
            boolean dangerLockedOut,
            Source source,
            boolean requestsMovementHold,
            boolean restrainedByCrime) {
    }

    /**
     * Resolves the highest-precedence attention candidate when multiple sources are present.
     *
     * <p>Precedence:
     * <ol>
     *   <li>Open MCA interaction screen ({@link Source#MCA_INTERACTION}) — unless MCA: Conversations
     *       explicitly owns a GUI/conversation hold for the same player and reports whether movement
     *       suppression is enabled, in which case both agree on the player.</li>
     *   <li>Active MCA: Conversations conversation hold ({@link Source#CONVERSATIONS_HOLD}) — covers
     *       chat-mode conversations where MCA's screen is not open.</li>
     *   <li>Ambient MCA: Conversations typing glance ({@link Source#CONVERSATIONS_GLANCE}) — look only,
     *       never steals attention from an active interaction or conversation.</li>
     *   <li>External proxy {@code LOOK_TARGET} fallback ({@link Source#PROXY_LOOK_FALLBACK}).</li>
     * </ol>
     */
    public static Candidate selectCandidate(Candidate mcaSession,
                                            Candidate conversationsHold,
                                            Candidate fallbackLook) {
        if (mcaSession != null && mcaSession.playerId() != null) {
            if (conversationsHold != null
                    && conversationsHold.playerId() != null
                    && conversationsHold.source() == Source.CONVERSATIONS_HOLD
                    && conversationsHold.playerId().equals(mcaSession.playerId())) {
                // Same player in an MCA GUI managed by MCA: Conversations: honor its wider continue radius
                // while keeping MCA_INTERACTION authority so stale close guards and session checks agree.
                double range = clampRange(Math.max(mcaSession.maxRange(), conversationsHold.maxRange()));
                return new Candidate(mcaSession.playerId(), Source.MCA_INTERACTION,
                        mcaSession.requestsMovementHold() && conversationsHold.requestsMovementHold(), range);
            }
            return new Candidate(mcaSession.playerId(), Source.MCA_INTERACTION,
                    mcaSession.requestsMovementHold(), clampRange(mcaSession.maxRange()));
        }
        if (conversationsHold != null && conversationsHold.playerId() != null) {
            boolean holdMove = conversationsHold.source() != Source.CONVERSATIONS_GLANCE
                    && conversationsHold.requestsMovementHold();
            return new Candidate(conversationsHold.playerId(), conversationsHold.source(),
                    holdMove, clampRange(conversationsHold.maxRange()));
        }
        if (fallbackLook != null && fallbackLook.playerId() != null) {
            return new Candidate(fallbackLook.playerId(), Source.PROXY_LOOK_FALLBACK,
                    fallbackLook.requestsMovementHold(), clampRange(fallbackLook.maxRange()));
        }
        return null;
    }

    /**
     * Pure attention decision function. Priority order is strict:
     * unavailability &gt; invalid player &gt; out of range &gt; hostility/access denial &gt;
     * emergency/danger lockout &gt; config switch &gt; face-only vs full movement hold.
     */
    public static Decision decide(Context ctx) {
        if (ctx == null || ctx.source() == null) {
            return Decision.RELEASE_ENDED;
        }
        if (!ctx.actorUsable() || !ctx.adapterActive()) {
            return Decision.RELEASE_UNAVAILABLE;
        }
        if (!ctx.playerUsable()) {
            return Decision.RELEASE_INVALID_PLAYER;
        }
        if (!ctx.withinRange()) {
            return Decision.RELEASE_OUT_OF_RANGE;
        }
        if (ctx.hostile() || !ctx.socialAllowed()) {
            return Decision.RELEASE_HOSTILE;
        }
        if (ctx.emergency() || ctx.dangerLockedOut()) {
            return Decision.RELEASE_EMERGENCY;
        }
        if (!ctx.configEnabled()) {
            return Decision.RELEASE_DISABLED;
        }
        if (ctx.source() == Source.CONVERSATIONS_GLANCE
                || !ctx.requestsMovementHold()
                || ctx.restrainedByCrime()) {
            return Decision.APPLY_FACE;
        }
        return Decision.APPLY_HOLD;
    }

    /** Clamps an attention range to safe, bounded server limits. */
    public static double clampRange(double range) {
        if (!Double.isFinite(range) || range <= 0.0D) {
            return DEFAULT_MAX_RANGE;
        }
        return Math.max(DEFAULT_MAX_RANGE, Math.min(MAX_CONVERSATIONS_RANGE, range));
    }

    /** Returns the squared distance threshold for a candidate. */
    public static double maxRangeSqr(Candidate candidate) {
        double r = candidate == null ? DEFAULT_MAX_RANGE : clampRange(candidate.maxRange());
        return r * r;
    }

    /** Wraps an angle in degrees to {@code [-180, 180)}. */
    public static float wrapDegrees(float value) {
        if (!Float.isFinite(value)) {
            return 0.0F;
        }
        float wrapped = value % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    /**
     * Smoothly steps {@code current} toward {@code target} by at most {@code maxStep} degrees,
     * crossing the +/-180 seam cleanly and never returning NaN/Infinity.
     */
    public static float rotateTowards(float current, float target, float maxStep) {
        if (!Float.isFinite(current) || !Float.isFinite(target) || !Float.isFinite(maxStep) || maxStep <= 0.0F) {
            return Float.isFinite(current) ? current : 0.0F;
        }
        float delta = wrapDegrees(target - current);
        if (delta > maxStep) {
            delta = maxStep;
        } else if (delta < -maxStep) {
            delta = -maxStep;
        }
        return current + delta;
    }
}
