package dev.otectus.mcamobcompat.character;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.Optional;
import java.util.UUID;

/**
 * Shared persistent Follow / Stay / Move command carrier for peaceful/neutral native NPC adapters
 * that lack their own native command state (Ribbits, Guard Ribbits, Kobolds, Dwarves, Goblins).
 *
 * <p>Always yields while the actor holds an active combat target or custom pause predicate so native
 * guard combat, bartering, and quests run uninterrupted.
 */
public final class LandOrderHelper {

    public static final String ORDER_MOVE = "MOVE";
    public static final String ORDER_FOLLOW = "FOLLOW";
    public static final String ORDER_STAY = "STAY";

    private static final String KEY_ORDER = "mcamobcompat:char_order";
    private static final String KEY_LEADER = "mcamobcompat:char_leader";
    private static final String KEY_STAY_X = "mcamobcompat:char_stay_x";
    private static final String KEY_STAY_Y = "mcamobcompat:char_stay_y";
    private static final String KEY_STAY_Z = "mcamobcompat:char_stay_z";

    private LandOrderHelper() {
    }

    public static String activityKey(Mob actor) {
        return switch (readOrder(actor)) {
            case ORDER_FOLLOW -> "activity.mcamobcompat.following";
            case ORDER_STAY -> "activity.mcamobcompat.holding";
            default -> "";
        };
    }

    public static CharacterCommand.Result applyCommand(CharacterCommand.Context context, Mob actor,
                                                       CharacterCommand command) {
        CompoundTag data = actor.getPersistentData();
        switch (command) {
            case FOLLOW -> {
                if (context.initiator() == null) {
                    return CharacterCommand.Result.refused("message.mcamobcompat.command.no_player");
                }
                data.putString(KEY_ORDER, ORDER_FOLLOW);
                data.putUUID(KEY_LEADER, context.initiator());
                clearStayAnchor(data);
                actor.getNavigation().stop();
                return CharacterCommand.Result.APPLIED;
            }
            case STAY -> {
                data.putString(KEY_ORDER, ORDER_STAY);
                data.remove(KEY_LEADER);
                data.putDouble(KEY_STAY_X, actor.getX());
                data.putDouble(KEY_STAY_Y, actor.getY());
                data.putDouble(KEY_STAY_Z, actor.getZ());
                actor.getNavigation().stop();
                return CharacterCommand.Result.APPLIED;
            }
            case MOVE -> {
                data.putString(KEY_ORDER, ORDER_MOVE);
                data.remove(KEY_LEADER);
                clearStayAnchor(data);
                actor.getNavigation().stop();
                return CharacterCommand.Result.APPLIED;
            }
        }
        return CharacterCommand.Result.unsupported("message.mcamobcompat.command.unsupported");
    }

    public static Optional<CharacterCommand.Movement> nativeMovement(Mob actor) {
        CompoundTag data = actor.getPersistentData();
        return switch (readOrder(actor)) {
            case ORDER_FOLLOW -> {
                UUID leader = data.hasUUID(KEY_LEADER) ? data.getUUID(KEY_LEADER) : null;
                yield Optional.of(new CharacterCommand.Movement(CharacterCommand.FOLLOW, leader));
            }
            case ORDER_STAY -> Optional.of(CharacterCommand.Movement.of(CharacterCommand.STAY));
            default -> Optional.of(CharacterCommand.Movement.of(CharacterCommand.MOVE));
        };
    }

    public static void tickOrders(Mob actor, double followSpeed) {
        if (actor == null || !actor.isAlive() || actor.getTarget() != null) {
            return;
        }
        String order = readOrder(actor);
        if (ORDER_STAY.equals(order)) {
            tickStay(actor);
        } else if (ORDER_FOLLOW.equals(order)) {
            tickFollow(actor, followSpeed);
        }
    }

    private static void tickStay(Mob actor) {
        CompoundTag data = actor.getPersistentData();
        double stayX = data.contains(KEY_STAY_X) ? data.getDouble(KEY_STAY_X) : actor.getX();
        double stayY = data.contains(KEY_STAY_Y) ? data.getDouble(KEY_STAY_Y) : actor.getY();
        double stayZ = data.contains(KEY_STAY_Z) ? data.getDouble(KEY_STAY_Z) : actor.getZ();
        if (actor.distanceToSqr(stayX, stayY, stayZ) > 2.25D) {
            if (actor.tickCount % 10 == 0) {
                actor.getNavigation().moveTo(stayX, stayY, stayZ, 1.0D);
            }
        } else if (!actor.getNavigation().isDone()) {
            actor.getNavigation().stop();
        }
    }

    private static void tickFollow(Mob actor, double speed) {
        CompoundTag data = actor.getPersistentData();
        if (!data.hasUUID(KEY_LEADER)) {
            return;
        }
        Player leader = actor.level().getPlayerByUUID(data.getUUID(KEY_LEADER));
        if (leader == null || !leader.isAlive() || leader.isSpectator()) {
            return;
        }
        double distSq = actor.distanceToSqr(leader);
        if (distSq <= 16.0D * 16.0D) {
            actor.getLookControl().setLookAt(leader, 10.0F, actor.getMaxHeadXRot());
        }
        if (distSq > 3.5D * 3.5D) {
            if (actor.tickCount % 10 == 0 || actor.getNavigation().isDone()) {
                actor.getNavigation().moveTo(leader, speed);
            }
        } else if (distSq <= 2.5D * 2.5D && !actor.getNavigation().isDone()) {
            actor.getNavigation().stop();
        }
    }

    private static String readOrder(Mob actor) {
        String order = actor.getPersistentData().getString(KEY_ORDER);
        return order.isEmpty() ? ORDER_MOVE : order;
    }

    private static void clearStayAnchor(CompoundTag data) {
        data.remove(KEY_STAY_X);
        data.remove(KEY_STAY_Y);
        data.remove(KEY_STAY_Z);
    }
}
