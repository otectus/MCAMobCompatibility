package dev.otectus.mcamobcompat.client;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtificeGunPoseTest {

    @Test
    void identifiesArtificeArmPoseNamesWithoutLinkingUpstreamMod() {
        assertEquals(ArtificeGunPose.Kind.PISTOL, ArtificeGunPose.kindOfName("IRONS_ARTIFICE_PISTOL"));
        assertEquals(ArtificeGunPose.Kind.RIFLE, ArtificeGunPose.kindOfName("IRONS_ARTIFICE_RIFLE"));
        assertNull(ArtificeGunPose.kindOfName("ITEM"));
        assertNull(ArtificeGunPose.kindOfName("CROSSBOW_HOLD"));
        assertNull(ArtificeGunPose.kindOfName(null));
    }

    @Test
    void lowersFirearmWhenMobIsIdleAndRaisesWhenAimingFiringOrReloading() {
        assertFalse(ArtificeGunPose.shouldRaiseForMobState(false, false, false, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(true, false, false, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(false, true, false, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(false, false, true, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(false, false, false, true, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(false, false, false, false, true));
        // A recruit or guard holding an Artifice gun cannot fire it: aggression alone leaves it lowered.
        assertFalse(ArtificeGunPose.shouldRaiseForMobState(false, true, false, false, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(true, true, false, false, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(false, true, true, false, false, false));
        assertTrue(ArtificeGunPose.shouldRaiseForMobState(false, false, false, true, false, false));
    }

    @Test
    void computesReloadProgressWithSkipRangeAccurately() {
        assertEquals(0.0F, ArtificeGunPose.computeReloadPercent(0.0D, 2.0D, 0.0D, 0.0D, 0.0F), 1.0E-5F);
        assertEquals(0.5F, ArtificeGunPose.computeReloadPercent(1.0D, 2.0D, 0.0D, 0.0D, 0.0F), 1.0E-5F);
        assertEquals(1.0F, ArtificeGunPose.computeReloadPercent(3.0D, 2.0D, 0.0D, 0.0D, 0.0F), 1.0E-5F);
        // 3s duration with [1.0, 2.0] skipped => effective duration 2.0s; at progress=1.2s -> skips to 2.0s => eff 1.0s => 0.5
        assertEquals(0.5F, ArtificeGunPose.computeReloadPercent(1.2D, 3.0D, 1.0D, 2.0D, 0.0F), 1.0E-5F);
    }

    @Test
    void aimsTwoHandedRifleAlongHeadPitchYawSymmetricallyForBothHandsAndCrouch() {
        ModelPart rightGun = part(-5.0F, 2.0F, 0.0F);
        ModelPart rightSupport = part(5.0F, 2.0F, 0.0F);
        float yaw = 0.35F;
        float pitch = -0.25F;
        ArtificeGunPose.applyRifleAim(rightGun, rightSupport, true, yaw, pitch, false, false, false);

        assertEquals(yaw, rightGun.yRot, 1.0E-5F);
        assertEquals(-Mth.HALF_PI + pitch + 0.1F, rightGun.xRot, 1.0E-5F);
        assertEquals(0.8F + yaw, rightSupport.yRot, 1.0E-5F);
        assertEquals(-1.5F + pitch, rightSupport.xRot, 1.0E-5F);
        assertTrue(rightSupport.x < 5.0F, "Right-handed look-right slides left support arm inward toward barrel");

        ModelPart leftGun = part(5.0F, 2.0F, 0.0F);
        ModelPart leftSupport = part(-5.0F, 2.0F, 0.0F);
        ArtificeGunPose.applyRifleAim(leftGun, leftSupport, false, -yaw, pitch, true, false, false);

        assertEquals(-yaw, leftGun.yRot, 1.0E-5F);
        assertEquals(-Mth.HALF_PI + pitch + 0.1F - 0.4F, leftGun.xRot, 1.0E-5F);
        assertEquals(-0.8F - yaw, leftSupport.yRot, 1.0E-5F);
        assertEquals(-1.5F + pitch - 0.4F, leftSupport.xRot, 1.0E-5F);
        assertTrue(leftSupport.x > -5.0F, "Left-handed look-left slides right support arm inward toward barrel");
    }

    @Test
    void reloadPoseBringsSupportingArmToMeetMainHand() {
        ModelPart r = part(-5.0F, 2.0F, 0.0F);
        ModelPart l = part(5.0F, 2.0F, 0.0F);
        ArtificeGunPose.applyReloadPose(r, l, 0.25F, true);
        assertEquals(-0.8F, r.yRot, 1.0E-5F);
        assertEquals(-0.97079635F, r.xRot, 1.0E-5F);
        assertTrue(l.yRot > 0.8F, "Support hand sweeps inward to reload");
        assertTrue(l.xRot < -1.5F, "Support hand rises up to charge");
    }

    private static ModelPart part(float x, float y, float z) {
        ModelPart p = new ModelPart(List.of(), Map.of());
        p.x = x;
        p.y = y;
        p.z = z;
        return p;
    }
}
