package dev.otectus.mcamobcompat.client;

import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies overhead hands-up arm geometry and null safety for client surrender pose overrides.
 */
class SurrenderPoseTest {

    @Test
    void raisesBothArmsOverheadAndHandlesNullSafety() {
        assertFalse(SurrenderPose.isSurrenderedActor(null));
        SurrenderPose.apply(null, 0, 0.0F);
        SurrenderPose.applyParts(null, null, 0, 0.0F);

        ModelPart right = new ModelPart(List.of(), Map.of());
        ModelPart left = new ModelPart(List.of(), Map.of());
        right.setRotation(-1.5F, 0.8F, 2.3F);
        left.setRotation(-1.5F, -0.8F, -2.3F);

        SurrenderPose.applyParts(right, left, 10, 0.5F);
        assertEquals(SurrenderPose.RIGHT_ARM_X, right.x, 1.0E-5F);
        assertEquals(SurrenderPose.LEFT_ARM_X, left.x, 1.0E-5F);
        assertEquals(0.0F, right.z, 1.0E-5F);
        assertEquals(0.0F, left.z, 1.0E-5F);
        assertTrue(right.xRot < -2.7F && right.xRot > -3.0F, "Right arm should point overhead: " + right.xRot);
        assertTrue(left.xRot < -2.7F && left.xRot > -3.0F, "Left arm should point overhead: " + left.xRot);
        assertEquals(SurrenderPose.RIGHT_ARM_Z_ROT, right.zRot, 1.0E-5F);
        assertEquals(SurrenderPose.LEFT_ARM_Z_ROT, left.zRot, 1.0E-5F);
        assertEquals(0.0F, right.yRot, 1.0E-5F);
        assertEquals(0.0F, left.yRot, 1.0E-5F);
    }
}
