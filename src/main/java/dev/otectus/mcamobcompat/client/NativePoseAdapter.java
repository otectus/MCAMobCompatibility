package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.EntityVitalsMirror;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.WalkAnimationState;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Puts a native actor's pose onto its MCA render view, for one frame: where it stands and faces, how
 * its legs swing, its attack and hurt animations, crouching, sprinting and swimming, its handedness
 * and aggression, its equipment, its name, and whether it sits on a mount.
 *
 * <p>Only public state is read from the actor, through vanilla accessors, and only the view is written:
 * the actor is never touched, nothing is started on it, and nothing real is mounted. Three things need
 * care and are contained here:
 * <ul>
 *   <li>The walk animation's fields are private, so it is reproduced exactly with its own public
 *       {@code setSpeed} and {@code update} -- see {@link #copyWalk}.</li>
 *   <li>A sitting pose needs the view to be a passenger, so the view rides a detached seat of its own
 *       (a minecart that is never in any level), never the actor's real mount.</li>
 *   <li>An item in use -- a crossbow being charged -- is drawn from the drawn entity's own use state, so
 *       the actor's is mirrored onto the view: its flags through the view's synced data, its progress
 *       into the view's countdown -- see {@link #mirrorItemUse}.</li>
 * </ul>
 * Arm poses for held items -- a drawn bow, a charged crossbow, a raised shield -- are worked out from
 * the actor's own state and set on the renderer's model for the one render call; see
 * {@link #armPose}.
 */
final class NativePoseAdapter {

    /**
     * Each view's private seat, for an actor that sits on a mount. Never added to a level. Held weakly both
     * ways: a seat holds its passenger, so a seat held strongly here would keep its view -- the map's own key --
     * alive for good, past every eviction from the view cache. A seat lives exactly as long as the view rides it.
     */
    private static final Map<Villager, WeakReference<Entity>> SEATS = new WeakHashMap<>();

    private NativePoseAdapter() {
    }

    /**
     * Applies the actor's frame to the view. Rotation comes from {@code facing} -- the actor in the
     * world, or the entity a screen posed for a portrait -- and everything else from {@code actor}.
     */
    static void apply(LivingEntity actor, LivingEntity facing, Villager view) {
        view.setPos(actor.getX(), actor.getY(), actor.getZ());
        view.xo = actor.xo;
        view.yo = actor.yo;
        view.zo = actor.zo;
        view.xOld = actor.xOld;
        view.yOld = actor.yOld;
        view.zOld = actor.zOld;

        view.setYRot(facing.getYRot());
        view.yRotO = facing.yRotO;
        view.setXRot(facing.getXRot());
        view.xRotO = facing.xRotO;
        view.yBodyRot = facing.yBodyRot;
        view.yBodyRotO = facing.yBodyRotO;
        view.yHeadRot = facing.yHeadRot;
        view.yHeadRotO = facing.yHeadRotO;

        copyWalk(actor.walkAnimation, view.walkAnimation);
        view.swinging = actor.swinging;
        view.swingingArm = actor.swingingArm;
        view.swingTime = actor.swingTime;
        view.attackAnim = actor.attackAnim;
        view.oAttackAnim = actor.oAttackAnim;
        view.hurtTime = actor.hurtTime;
        view.hurtDuration = actor.hurtDuration;
        view.deathTime = actor.deathTime;
        view.tickCount = actor.tickCount;
        mirrorVitals(actor, view);

        if (view.getPose() != actor.getPose()) {
            view.setPose(actor.getPose());
        }
        view.setShiftKeyDown(actor.isShiftKeyDown());
        view.setSprinting(actor.isSprinting());
        view.setSwimming(actor.isSwimming());
        view.setInvisible(actor.isInvisible());
        view.setOnGround(actor.onGround());
        boolean surrendered = SurrenderPose.isSurrenderedActor(actor);
        if (actor instanceof Mob mob) {
            view.setLeftHanded(mob.isLeftHanded());
            view.setAggressive(!surrendered && mob.isAggressive());
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack worn = actor.getItemBySlot(slot);
            if (!surrendered && worn.isEmpty() && (slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND)) {
                worn = GoetyActorState.cosmeticViewItem(actor, slot);
                if (worn.isEmpty()) {
                    worn = SpeciesRenderState.cosmeticViewItem(actor, slot);
                }
            }
            if (view.getItemBySlot(slot) != worn) {
                view.setItemSlot(slot, worn);
            }
        }
        view.setCustomName(nameFor(actor, facing));
        view.setCustomNameVisible(actor.isCustomNameVisible());
        if (surrendered) {
            view.getEntityData().set(LivingData.FLAGS, (byte) 0);
        } else {
            mirrorItemUse(actor, view);
        }
        seat(actor, view);
        if (facing == actor && actor.getVehicle() instanceof LivingEntity mount && actor.getVehicle().shouldRiderSit()) {
            faceMount(view, mount);
        }
    }

    static void mirrorVitals(LivingEntity actor, Villager view) {
        EntityVitalsMirror.mirrorNonHealthVitals(actor, view);
    }

    /**
     * A rider on a living mount faces with its mount, as vanilla's living renderer draws one: the body takes the
     * mount's yaw, the head turns from it by at most 85 degrees, and a head turned far pulls the body round by a
     * fifth. The view sits on a seat of its own, which is no living thing, so the renderer would not do this for
     * it; it is done here instead, for both ends of the frame's interpolation.
     */
    static void faceMount(Villager view, LivingEntity mount) {
        view.yBodyRot = riderBody(mount.yBodyRot, view.yHeadRot);
        view.yBodyRotO = riderBody(mount.yBodyRotO, view.yHeadRotO);
    }

    /** Vanilla's rider body yaw for a mount body yaw and the rider's head yaw ({@code LivingEntityRenderer}). */
    static float riderBody(float mountBody, float head) {
        float turn = Mth.wrapDegrees(head - mountBody);
        if (turn < -85.0F) {
            turn = -85.0F;
        }
        if (turn >= 85.0F) {
            turn = 85.0F;
        }
        float body = head - turn;
        if (turn * turn > 2500.0F) {
            body += turn * 0.2F;
        }
        return body;
    }

    /**
     * Mirrors the actor's item use onto the view, so MCA's model and the held item draw it as vanilla draws
     * any living entity's: a crossbow's charge -- the arms moving through it and the string drawn back -- a bow
     * drawn, a shield raised, a potion drunk, a riptide spin. Vanilla reads all of that from the entity being
     * drawn ({@code isUsingItem}, {@code getUseItem}, {@code getTicksUsingItem}), which for a view is the view.
     *
     * <p>The flags go through the view's own synced data, which makes the view take the item in that hand as
     * its item in use, exactly as a client does for any entity whose flags arrive; the equipment was copied
     * just before, so that is the actor's own stack. How far the use has run is copied from the actor, since
     * only an entity's own tick counts it down, and the view never ticks. Without that field (a runtime that
     * names it otherwise) the use is still drawn, at its start, and that is logged once.
     */
    static void mirrorItemUse(LivingEntity actor, Villager view) {
        boolean using = actor.isUsingItem();
        InteractionHand hand = actor.getUsedItemHand();
        byte flags = (byte) ((using ? USING : 0) | (using && hand == InteractionHand.OFF_HAND ? OFF_HAND : 0)
                | (actor.isAutoSpinAttack() ? SPIN : 0));
        SynchedEntityData data = view.getEntityData();
        byte current = data.get(LivingData.FLAGS);
        if (using && (current & USING) != 0 && view.getUseItem() != view.getItemInHand(hand)) {
            // Another item, or the other hand, is in use now: the view lets go first, as a client does.
            data.set(LivingData.FLAGS, (byte) 0);
            current = 0;
        }
        if (current != flags) {
            data.set(LivingData.FLAGS, flags);
        }
        Field remaining = USE_REMAINING;
        if (using && remaining != null) {
            try {
                remaining.setInt(view, actor.getUseItemRemainingTicks());
            } catch (IllegalAccessException | RuntimeException failure) {
                USE_REMAINING = null;
                McaMobCompat.LOGGER.warn("Could not copy an item use's progress onto an MCA person; uses are drawn "
                        + "at their start from now on.", failure);
            }
        }
    }

    /** LivingEntity's synced flag bits: an item in use, that item in the off hand, and a riptide spin. */
    private static final byte USING = 1;
    private static final byte OFF_HAND = 2;
    private static final byte SPIN = 4;

    /**
     * {@code LivingEntity#useItemRemaining}, the countdown of the item in use, which only an entity's own tick
     * moves: by its name in a development run and on NeoForge, then by its 1.20.1 production (SRG) name.
     */
    private static volatile Field USE_REMAINING = useRemaining();

    private static Field useRemaining() {
        for (String name : new String[]{"useItemRemaining", "f_20936_"}) {
            try {
                Field field = LivingEntity.class.getDeclaredField(name);
                if (field.getType() == int.class && !Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    return field;
                }
            } catch (NoSuchFieldException | RuntimeException absent) {
                // The other name, or neither.
            }
        }
        McaMobCompat.LOGGER.warn("LivingEntity#useItemRemaining was not found; an item's use (a crossbow's charge, "
                + "a drawn bow) is drawn on MCA persons at its start only.");
        return null;
    }

    /**
     * LivingEntity's protected flags accessor, read the one way Java allows from outside: as a subclass. Never
     * instantiated; it exists for this static field alone.
     */
    private abstract static class LivingData extends LivingEntity {

        static final EntityDataAccessor<Byte> FLAGS = DATA_LIVING_ENTITY_FLAGS;

        private LivingData(EntityType<? extends LivingEntity> type, Level level) {
            super(type, level);
        }
    }

    /**
     * The name the view carries: the actor's own custom name when it has one -- a player's name tag, or the
     * person's name an adapter wrote onto it -- otherwise the person's MCA name, read from the identity the
     * client tracks. An adapter that keeps the person's name off the actor (a Pillager, a trader) is named
     * this way without its actor ever being renamed.
     *
     * <p>MCA keeps a villager's name in its own synced value and answers it from {@code getCustomName},
     * without vanilla's custom-name flag ({@code hasCustomName} stays false for a name MCA rolled), so the
     * person's name is read through {@code getCustomName} alone.
     */
    static Component nameFor(LivingEntity actor, LivingEntity facing) {
        if (actor.hasCustomName()) {
            return actor.getCustomName();
        }
        ProxyPairs.Pair pair = actor instanceof Mob mob ? ProxyPairs.clientPairOfActor(mob) : null;
        if (pair != null && !pair.enabled()) {
            return actor.getDisplayName();
        }
        Villager identity = facing instanceof Villager villager && villager != actor && villager.getCustomName() != null
                ? villager : ProxyPairs.clientIdentityOf(actor);
        Component name = identity == null ? null : identity.getCustomName();
        return name != null ? name : actor.getDisplayName();
    }

    /**
     * Makes {@code to} exactly equal to {@code from} -- previous speed, speed and position -- using
     * only the public methods: {@code update(x, 0)} moves the position by the current speed, and
     * {@code update(x, 1)} makes the old speed the current one and the current one {@code x}.
     */
    static void copyWalk(WalkAnimationState from, WalkAnimationState to) {
        float speedOld = from.speed(0.0F);
        float speed = from.speed();
        float position = from.position();
        to.setSpeed(position - speed - to.position());
        to.update(0.0F, 0.0F);
        to.setSpeed(speedOld);
        to.update(speed, 1.0F);
    }

    /** Seats the view on its own detached seat while the actor sits on a mount, and stands it up after. */
    private static void seat(LivingEntity actor, Villager view) {
        Entity vehicle = actor.getVehicle();
        boolean sitting = vehicle != null && vehicle.shouldRiderSit();
        if (sitting && !view.isPassenger()) {
            WeakReference<Entity> held = SEATS.get(view);
            Entity seat = held == null ? null : held.get();
            if (seat == null) {
                seat = EntityType.MINECART.create(view.level());
                if (seat != null) {
                    SEATS.put(view, new WeakReference<>(seat));
                }
            }
            if (seat != null) {
                view.startRiding(seat, true);
            }
        } else if (!sitting && view.isPassenger()) {
            view.stopRiding();
        }
    }

    /** Saved arm poses, model pivots, and torso rotations restored after rendering an actor as its MCA view. */
    record ArmState(HumanoidModel.ArmPose rightPose, HumanoidModel.ArmPose leftPose,
                    float rightX, float rightY, float rightZ,
                    float leftX, float leftY, float leftZ,
                    float bodyXRot, float bodyYRot, float bodyZRot) {
    }

    /** Optional client item extension arm pose for {@code hand}, or null when vanilla rules apply. */
    static HumanoidModel.ArmPose customArmPose(LivingEntity actor, InteractionHand hand) {
        if (actor == null || hand == null) {
            return null;
        }
        ItemStack stack = actor.getItemInHand(hand);
        if (stack.isEmpty()) {
            return null;
        }
        HumanoidModel.ArmPose custom = ClientProxyPairs.customItemArmPose(actor, hand, stack);
        if (custom == null || custom == HumanoidModel.ArmPose.EMPTY || custom == HumanoidModel.ArmPose.ITEM) {
            return null;
        }
        if (ArtificeGunPose.kindOf(custom) != null && !ArtificeGunPose.shouldRaiseGun(actor, hand, stack)) {
            return null;
        }
        return custom;
    }

    /** The arm pose for one hand, from the actor's own item and item use, as the player renderer reads it. */
    static HumanoidModel.ArmPose armPose(LivingEntity actor, InteractionHand hand) {
        if (SurrenderPose.isSurrenderedActor(actor)) {
            return HumanoidModel.ArmPose.EMPTY;
        }
        ItemStack stack = actor.getItemInHand(hand);
        if (stack.isEmpty()) {
            EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
            ItemStack cosmetic = GoetyActorState.cosmeticViewItem(actor, slot);
            if (cosmetic.isEmpty()) {
                cosmetic = SpeciesRenderState.cosmeticViewItem(actor, slot);
            }
            return cosmetic.isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        }
        HumanoidModel.ArmPose custom = customArmPose(actor, hand);
        if (custom != null) {
            return custom;
        }
        if (actor.getUsedItemHand() == hand && actor.getUseItemRemainingTicks() > 0) {
            UseAnim animation = stack.getUseAnimation();
            switch (animation) {
                case BLOCK -> {
                    return HumanoidModel.ArmPose.BLOCK;
                }
                case BOW -> {
                    return HumanoidModel.ArmPose.BOW_AND_ARROW;
                }
                case SPEAR -> {
                    return HumanoidModel.ArmPose.THROW_SPEAR;
                }
                case CROSSBOW -> {
                    return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                }
                case SPYGLASS -> {
                    return HumanoidModel.ArmPose.SPYGLASS;
                }
                case TOOT_HORN -> {
                    return HumanoidModel.ArmPose.TOOT_HORN;
                }
                case BRUSH -> {
                    return HumanoidModel.ArmPose.BRUSH;
                }
                default -> {
                }
            }
        }
        if (stack.getItem() instanceof CrossbowItem && (CrossbowItem.isCharged(stack)
                || (actor instanceof Mob mob && mob.isAggressive()))) {
            // Levelled when loaded (Recruits' renderer) or while fighting (Guard Villagers' renderer holds an
            // aggressive guard's crossbow up whether or not it is loaded).
            return HumanoidModel.ArmPose.CROSSBOW_HOLD;
        }
        if (stack.getItem() instanceof BowItem && actor instanceof Mob mob && mob.isAggressive()) {
            // Bowmen and guards draw on their target the way a skeleton does.
            return HumanoidModel.ArmPose.BOW_AND_ARROW;
        }
        return HumanoidModel.ArmPose.ITEM;
    }

    /**
     * The arm pose an illager's own model would show, translated to the humanoid model: an illager decides
     * its pose from its own synced state ({@code getArmPose}), not from item use alone -- a Pillager holds
     * its crossbow levelled whenever it carries one, charged or not, and charges it with its own flag. Null
     * where the humanoid model has no counterpart and the held item decides.
     */
    static HumanoidModel.ArmPose illagerPose(LivingEntity actor) {
        if (!(actor instanceof AbstractIllager illager)) {
            return null;
        }
        return switch (illager.getArmPose()) {
            case CROSSBOW_CHARGE -> HumanoidModel.ArmPose.CROSSBOW_CHARGE;
            case CROSSBOW_HOLD -> HumanoidModel.ArmPose.CROSSBOW_HOLD;
            case BOW_AND_ARROW -> HumanoidModel.ArmPose.BOW_AND_ARROW;
            default -> null;
        };
    }

    /** Sets both arms' poses on the model for the actor's handedness; returns the poses and pivots it replaced. */
    static ArmState poseArms(HumanoidModel<?> model, LivingEntity actor) {
        ArmState previous = new ArmState(
                model.rightArmPose, model.leftArmPose,
                model.rightArm.x, model.rightArm.y, model.rightArm.z,
                model.leftArm.x, model.leftArm.y, model.leftArm.z,
                model.body.xRot, model.body.yRot, model.body.zRot);
        if (SurrenderPose.isSurrenderedActor(actor)) {
            model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
            model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
            return previous;
        }
        HumanoidModel.ArmPose mainCustom = customArmPose(actor, InteractionHand.MAIN_HAND);
        HumanoidModel.ArmPose illager = illagerPose(actor);
        HumanoidModel.ArmPose main = mainCustom != null ? mainCustom
                : (illager != null ? illager : armPose(actor, InteractionHand.MAIN_HAND));
        HumanoidModel.ArmPose off = armPose(actor, InteractionHand.OFF_HAND);
        if (main.isTwoHanded() || ArtificeGunPose.kindOf(main) == ArtificeGunPose.Kind.RIFLE) {
            off = actor.getOffhandItem().isEmpty() ? HumanoidModel.ArmPose.EMPTY : HumanoidModel.ArmPose.ITEM;
        }
        if (actor.getMainArm() == HumanoidArm.RIGHT) {
            model.rightArmPose = main;
            model.leftArmPose = off;
        } else {
            model.rightArmPose = off;
            model.leftArmPose = main;
        }
        return previous;
    }

    static void restoreArms(HumanoidModel<?> model, ArmState previous) {
        if (model == null || previous == null) {
            return;
        }
        model.rightArmPose = previous.rightPose();
        model.leftArmPose = previous.leftPose();
        model.rightArm.x = previous.rightX();
        model.rightArm.y = previous.rightY();
        model.rightArm.z = previous.rightZ();
        model.leftArm.x = previous.leftX();
        model.leftArm.y = previous.leftY();
        model.leftArm.z = previous.leftZ();
        model.body.xRot = previous.bodyXRot();
        model.body.yRot = previous.bodyYRot();
        model.body.zRot = previous.bodyZRot();
    }

    /** Forgets every seat, with the views. */
    static void clear() {
        SEATS.clear();
    }

    /**
     * Runs {@code action} and restores {@code entity}'s rotation fields afterward so external
     * {@code RenderLivingEvent.Post} listeners cannot overwrite an MCA-substituted actor's
     * rotations when an earlier {@code RenderLivingEvent.Pre} cancellation bypassed their setup.
     */
    static void preservingRotations(LivingEntity entity, Runnable action) {
        if (entity == null) {
            action.run();
            return;
        }
        float yRot = entity.getYRot();
        float yRotO = entity.yRotO;
        float xRot = entity.getXRot();
        float xRotO = entity.xRotO;
        float yHeadRot = entity.yHeadRot;
        float yHeadRotO = entity.yHeadRotO;
        float yBodyRot = entity.yBodyRot;
        float yBodyRotO = entity.yBodyRotO;
        try {
            action.run();
        } finally {
            entity.setYRot(yRot);
            entity.yRotO = yRotO;
            entity.setXRot(xRot);
            entity.xRotO = xRotO;
            entity.yHeadRot = yHeadRot;
            entity.yHeadRotO = yHeadRotO;
            entity.yBodyRot = yBodyRot;
            entity.yBodyRotO = yBodyRotO;
        }
    }
}
