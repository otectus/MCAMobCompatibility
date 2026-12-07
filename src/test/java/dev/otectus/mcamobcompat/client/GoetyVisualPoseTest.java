package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link GoetyActorState} reflective state extraction and {@link AnimationBridge} Goety
 * combat, storm-scale, casting, and healing poses against headless {@link ModelPart} hierarchies.
 */
class GoetyVisualPoseTest {

    private static ModelPart part() {
        return new ModelPart(List.of(), Map.of());
    }

    public static final class StubCrusher {
        public boolean meleeAttacking;
        public int attackTick;
        public boolean storm;

        public boolean isMeleeAttacking() {
            return meleeAttacking;
        }

        public boolean isStorm() {
            return storm;
        }
    }

    public static final class StubPiker {
        public boolean meleeAttacking;
        public int attackTick;

        public boolean isMeleeAttacking() {
            return meleeAttacking;
        }
    }

    public static final class StubStormCaster {
        public boolean attacking;
        public int anim;

        public boolean isAttacking() {
            return attacking;
        }

        public int getCurrentAnimation() {
            return anim;
        }
    }

    public static final class StubCryologer {
        public boolean breathing;
        public int anim;

        public boolean isBreathing() {
            return breathing;
        }

        public int getCurrentAnimation() {
            return anim;
        }
    }

    public static final class StubPreacher {
        public boolean healing;
        public int healTick;

        public boolean isHealing() {
            return healing;
        }
    }

    @Test
    void crusherStormScaleAndFullSmashCurveFollowsSyncedAttackTick() {
        StubCrusher crusher = new StubCrusher();
        assertEquals(1.0F, GoetyActorState.visualScaleForPath("crusher", crusher), 1.0E-4F);
        crusher.storm = true;
        assertEquals(GoetyActorState.STORM_CRUSHER_VISUAL_SCALE,
                GoetyActorState.visualScaleForPath("crusher", crusher), 1.0E-4F);

        ModelPart r = part();
        ModelPart l = part();
        ModelPart b = part();
        ModelPart h = part();

        // Ready stance (two-handed hammer grip in front).
        AnimationBridge.applyGoetyPosePartsForTest("crusher", crusher, r, l, b, h, 0.0F, 0.0F);
        assertTrue(r.xRot < -0.5F && l.xRot < -0.5F);
        assertEquals(0.0F, b.xRot, 1.0E-5F);

        // Peak overhead windup at attackTick = 11.
        crusher.meleeAttacking = true;
        crusher.attackTick = 11;
        b.setRotation(0.0F, 0.0F, 0.0F);
        h.setRotation(0.0F, 0.0F, 0.0F);
        AnimationBridge.applyGoetyPosePartsForTest("crusher", crusher, r, l, b, h, 0.0F, 0.0F);
        assertTrue(r.xRot < -2.4F && l.xRot < -2.3F, "Both arms must raise overhead during windup");
        assertTrue(b.xRot < -0.15F, "Torso must arch back during hammer windup");

        // Impact slam at attackTick = 13.
        crusher.attackTick = 13;
        b.setRotation(0.0F, 0.0F, 0.0F);
        h.setRotation(0.0F, 0.0F, 0.0F);
        AnimationBridge.applyGoetyPosePartsForTest("crusher", crusher, r, l, b, h, 0.0F, 0.0F);
        assertTrue(r.xRot > -0.6F && l.xRot > -0.6F, "Arms must slam down at impact tick 13");
        assertTrue(b.xRot > 0.35F, "Torso must pitch forward at hammer impact");

        // Complete recovery at attackTick = 26.
        crusher.attackTick = 26;
        b.setRotation(0.0F, 0.0F, 0.0F);
        h.setRotation(0.0F, 0.0F, 0.0F);
        AnimationBridge.applyGoetyPosePartsForTest("crusher", crusher, r, l, b, h, 0.0F, 0.0F);
        assertEquals(-0.80F, r.xRot, 0.05F);
        assertEquals(0.0F, b.xRot, 1.0E-4F);
    }

    @Test
    void pikerStormCasterCryologerAndPreacherReadSyncedGoetyStates() {
        StubPiker piker = new StubPiker();
        piker.meleeAttacking = true;
        piker.attackTick = 7;
        ModelPart r = part();
        ModelPart l = part();
        ModelPart b = part();
        ModelPart h = part();
        AnimationBridge.applyGoetyPosePartsForTest("piker", piker, r, l, b, h, 0.0F, 0.0F);
        assertTrue(r.xRot > 0.3F, "Piker should cock right arm back before thrust");

        piker.attackTick = 9;
        AnimationBridge.applyGoetyPosePartsForTest("piker", piker, r, l, b, h, 0.0F, 0.0F);
        assertTrue(r.xRot < -1.1F && b.yRot < -0.1F, "Piker should thrust pike forward at impact");

        StubStormCaster storm = new StubStormCaster();
        assertFalse(GoetyActorState.isCastingOrChannelingForPath("storm_caster", storm, false));
        storm.attacking = true;
        storm.anim = 2;
        assertTrue(GoetyActorState.isCastingOrChannelingForPath("storm_caster", storm, false),
                "Storm Caster goal-driven ANIM_STATE must report casting even when IS_CASTING_SPELL is false");
        AnimationBridge.applyGoetyPosePartsForTest("storm_caster", storm, r, l, b, h, 5.0F, 0.0F);
        assertTrue(r.xRot < -1.8F, "Storm Caster staff arm must raise while casting");

        StubCryologer cryo = new StubCryologer();
        assertFalse(GoetyActorState.isCastingOrChannelingForPath("cryologer", cryo, false));
        cryo.breathing = true;
        cryo.anim = 2;
        assertTrue(GoetyActorState.isCastingOrChannelingForPath("cryologer", cryo, false));
        h.setRotation(0.0F, 0.0F, 0.0F);
        AnimationBridge.applyGoetyPosePartsForTest("cryologer", cryo, r, l, b, h, 3.0F, 0.0F);
        assertTrue(r.xRot < -1.3F && l.xRot < -1.3F, "Cryologer frost breath thrusts both arms forward");

        StubPreacher preacher = new StubPreacher();
        assertFalse(GoetyActorState.isCastingOrChannelingForPath("preacher", preacher, false));
        preacher.healing = true;
        preacher.healTick = 10;
        assertTrue(GoetyActorState.isCastingOrChannelingForPath("preacher", preacher, false));
        h.setRotation(0.0F, 0.0F, 0.0F);
        AnimationBridge.applyGoetyPosePartsForTest("preacher", preacher, r, l, b, h, 10.0F, 0.0F);
        assertTrue(r.xRot < -2.0F && l.xRot < -2.1F && b.xRot < -0.1F,
                "Preacher heal must raise book and staff overhead");
    }
}
