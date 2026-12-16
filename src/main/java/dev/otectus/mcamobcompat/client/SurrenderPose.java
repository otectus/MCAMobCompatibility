package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Applies a synchronized arms-up surrender pose on humanoid / MCA villager models when the backed
 * world actor is in calm surrender. Never affects portraits where no world actor is bound.
 */
final class SurrenderPose {

    static final float RIGHT_ARM_X = -5.0F;
    static final float LEFT_ARM_X = 5.0F;
    static final float ARM_X_ROT_BASE = -2.85F;
    static final float RIGHT_ARM_Z_ROT = -0.18F;
    static final float LEFT_ARM_Z_ROT = 0.18F;

    private SurrenderPose() {
    }

    /** Returns {@code true} when {@code actor} is synced as calmly surrendered on this client. */
    static boolean isSurrenderedActor(LivingEntity actor) {
        return actor instanceof Mob mob && ProxyPairs.isClientSurrendered(mob);
    }

    /** Raises both arms overhead with a slight gentle sway and clears held-item arm poses. */
    static void apply(HumanoidModel<?> model, int tickCount, float partialTick) {
        if (model == null) {
            return;
        }
        model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
        model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        applyParts(model.rightArm, model.leftArm, tickCount, partialTick);
    }

    /** Updates arm model parts directly so unit tests can assert pose math without bootstrapping MCA. */
    static void applyParts(ModelPart rightArm, ModelPart leftArm, int tickCount, float partialTick) {
        if (rightArm == null || leftArm == null) {
            return;
        }
        float age = tickCount + partialTick;
        float sway = Mth.sin(age * 0.12F) * 0.04F;
        rightArm.x = RIGHT_ARM_X;
        rightArm.z = 0.0F;
        leftArm.x = LEFT_ARM_X;
        leftArm.z = 0.0F;
        rightArm.setRotation(ARM_X_ROT_BASE + sway, 0.0F, RIGHT_ARM_Z_ROT);
        leftArm.setRotation(ARM_X_ROT_BASE - sway, 0.0F, LEFT_ARM_Z_ROT);
    }
}
