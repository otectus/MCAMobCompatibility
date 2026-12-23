package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link AnimationBridge} across Mob Player Animator + Better Mob Combat, Better Mob Combat
 * - Reimagined, dual-backend coexistence, config switches, breast/torso alignment math, and clean
 * no-op behavior when neither mod is present.
 */
class AnimationBridgeTest {

    @AfterEach
    void tearDown() {
        AnimationBridge.reset();
    }

    @Test
    void noOpWhenNeitherModPresent() {
        assertFalse(AnimationBridge.active());
        assertFalse(AnimationBridge.isAnimating(null));
        assertNull(AnimationBridge.lend(null, null));
        assertNull(AnimationBridge.lendObjectsForTest(new Object(), new Object()));
        assertFalse(AnimationBridge.isObjectAnimatingForTest(new Object()));
    }

    @Test
    void leasesAndRestoresMobPlayerAnimatorAndBetterMobCombatState(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, mpaStubSources())) {
            Class<?> mobClass = loader.loadClass("synthetic.MpaActorMob");
            Class<?> applierClass = loader.loadClass("dev.kosmx.playerAnim.impl.animation.AnimationApplier");

            assertTrue(AnimationBridge.bindForTest(mobClass, loader, true, false));
            assertTrue(AnimationBridge.active());

            Object actor = mobClass.getConstructor().newInstance();
            Object view = mobClass.getConstructor().newInstance();

            Object actorApplier = applierClass.getConstructor(boolean.class).newInstance(true);
            Object viewApplier = applierClass.getConstructor(boolean.class).newInstance(false);

            setField(mobClass, actor, "bettermobcombat$modAnimationData", "actor-map");
            setField(mobClass, actor, "bettermobcombat$animationStack", "actor-stack");
            setField(mobClass, actor, "bettermobcombat$animationApplier", actorApplier);
            setField(mobClass, actor, "bettermobcombat$attackAnimation", "actor-attack");
            setField(mobClass, actor, "bettermobcombat$mainHandBodyPose", "actor-mh-body");
            setField(mobClass, actor, "bettermobcombat$mainHandItemPose", "actor-mh-item");
            setField(mobClass, actor, "bettermobcombat$offHandBodyPose", "actor-oh-body");
            setField(mobClass, actor, "bettermobcombat$offHandItemPose", "actor-oh-item");

            setField(mobClass, view, "bettermobcombat$modAnimationData", "view-map");
            setField(mobClass, view, "bettermobcombat$animationStack", "view-stack");
            setField(mobClass, view, "bettermobcombat$animationApplier", viewApplier);
            setField(mobClass, view, "bettermobcombat$attackAnimation", "view-attack");
            setField(mobClass, view, "bettermobcombat$mainHandBodyPose", "view-mh-body");
            setField(mobClass, view, "bettermobcombat$mainHandItemPose", "view-mh-item");
            setField(mobClass, view, "bettermobcombat$offHandBodyPose", "view-oh-body");
            setField(mobClass, view, "bettermobcombat$offHandItemPose", "view-oh-item");

            assertFalse(AnimationBridge.isObjectAnimatingForTest(view));
            AnimationBridge.Lease lease = AnimationBridge.lendObjectsForTest(actor, view);
            assertNotNull(lease);

            assertEquals("actor-map", getField(mobClass, view, "bettermobcombat$modAnimationData"));
            assertEquals("actor-stack", getField(mobClass, view, "bettermobcombat$animationStack"));
            assertSame(actorApplier, getField(mobClass, view, "bettermobcombat$animationApplier"));
            assertEquals("actor-attack", getField(mobClass, view, "bettermobcombat$attackAnimation"));
            assertEquals("actor-mh-body", getField(mobClass, view, "bettermobcombat$mainHandBodyPose"));
            assertEquals("actor-mh-item", getField(mobClass, view, "bettermobcombat$mainHandItemPose"));
            assertEquals("actor-oh-body", getField(mobClass, view, "bettermobcombat$offHandBodyPose"));
            assertEquals("actor-oh-item", getField(mobClass, view, "bettermobcombat$offHandItemPose"));
            assertTrue(AnimationBridge.isObjectAnimatingForTest(view));

            lease.restore();

            assertEquals("view-map", getField(mobClass, view, "bettermobcombat$modAnimationData"));
            assertEquals("view-stack", getField(mobClass, view, "bettermobcombat$animationStack"));
            assertSame(viewApplier, getField(mobClass, view, "bettermobcombat$animationApplier"));
            assertEquals("view-attack", getField(mobClass, view, "bettermobcombat$attackAnimation"));
            assertEquals("view-mh-body", getField(mobClass, view, "bettermobcombat$mainHandBodyPose"));
            assertEquals("view-mh-item", getField(mobClass, view, "bettermobcombat$mainHandItemPose"));
            assertEquals("view-oh-body", getField(mobClass, view, "bettermobcombat$offHandBodyPose"));
            assertEquals("view-oh-item", getField(mobClass, view, "bettermobcombat$offHandItemPose"));
            assertFalse(AnimationBridge.isObjectAnimatingForTest(view));
            assertTrue(AnimationBridge.isObjectAnimatingForTest(actor));
        }
    }

    @Test
    void leasesAndRestoresReimaginedFieldsPrimitivesAndRangedReleaseState(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, bmcrStubSources())) {
            Class<?> mobClass = loader.loadClass("synthetic.BmcrActorMob");
            Class<?> applierClass = loader.loadClass("dev.kosmx.playerAnim.impl.animation.AnimationApplier");
            Class<?> rangedClass = loader.loadClass("bmc_re.better_mob_combat.client.RangedMobAnimator");

            assertTrue(AnimationBridge.bindForTest(mobClass, loader, false, true));
            assertTrue(AnimationBridge.active());

            Object actor = mobClass.getConstructor().newInstance();
            Object view = mobClass.getConstructor().newInstance();

            Object actorApplier = applierClass.getConstructor(boolean.class).newInstance(false);
            Object viewApplier = applierClass.getConstructor(boolean.class).newInstance(false);

            setField(mobClass, actor, "bmc$associatedAnimations", "bmcr-actor-map");
            setField(mobClass, actor, "bmc$animationStack", "bmcr-actor-stack");
            setField(mobClass, actor, "bmc$animationApplier", actorApplier);
            setField(mobClass, actor, "bmc$mainHandItemPose", "bmcr-mh-item");
            setField(mobClass, actor, "bmc$mainHandBodyPose", "bmcr-mh-body");
            setField(mobClass, actor, "bmc$offHandItemPose", "bmcr-oh-item");
            setField(mobClass, actor, "bmc$offHandBodyPose", "bmcr-oh-body");
            setField(mobClass, actor, "bmc$attackAnimation", "bmcr-attack");
            setField(mobClass, actor, "bmc$renderPartialTick", 0.75F);
            setField(mobClass, actor, "bmc$attackVisualTicks", 6);
            setField(mobClass, actor, "bmc$twoHandedAttack", true);
            setField(mobClass, actor, "bmc$offHandAttack", true);
            setField(mobClass, actor, "bmc$weaponBodyPoseActive", true);
            setField(mobClass, actor, "bmc$twoHandedWeaponPoseActive", true);

            setField(mobClass, view, "bmc$associatedAnimations", "bmcr-view-map");
            setField(mobClass, view, "bmc$animationStack", "bmcr-view-stack");
            setField(mobClass, view, "bmc$animationApplier", viewApplier);

            @SuppressWarnings("unchecked")
            Map<Object, Object> releaseStates = (Map<Object, Object>) rangedClass.getField("RELEASE_STATES").get(null);
            Object releaseState = "bow-release-tick-42";
            releaseStates.put(actor, releaseState);

            assertTrue(AnimationBridge.isObjectAnimatingForTest(actor));
            assertFalse(AnimationBridge.isObjectAnimatingForTest(view));

            AnimationBridge.Lease lease = AnimationBridge.lendObjectsForTest(actor, view);
            assertNotNull(lease);

            assertEquals("bmcr-actor-map", getField(mobClass, view, "bmc$associatedAnimations"));
            assertEquals("bmcr-actor-stack", getField(mobClass, view, "bmc$animationStack"));
            assertSame(actorApplier, getField(mobClass, view, "bmc$animationApplier"));
            assertEquals("bmcr-mh-item", getField(mobClass, view, "bmc$mainHandItemPose"));
            assertEquals("bmcr-mh-body", getField(mobClass, view, "bmc$mainHandBodyPose"));
            assertEquals("bmcr-oh-item", getField(mobClass, view, "bmc$offHandItemPose"));
            assertEquals("bmcr-oh-body", getField(mobClass, view, "bmc$offHandBodyPose"));
            assertEquals("bmcr-attack", getField(mobClass, view, "bmc$attackAnimation"));
            assertEquals(0.75F, (Float) getField(mobClass, view, "bmc$renderPartialTick"), 1.0E-5F);
            assertEquals(6, getField(mobClass, view, "bmc$attackVisualTicks"));
            assertEquals(true, getField(mobClass, view, "bmc$twoHandedAttack"));
            assertEquals(true, getField(mobClass, view, "bmc$offHandAttack"));
            assertEquals(true, getField(mobClass, view, "bmc$weaponBodyPoseActive"));
            assertEquals(true, getField(mobClass, view, "bmc$twoHandedWeaponPoseActive"));
            assertSame(releaseState, releaseStates.get(view));
            assertTrue(AnimationBridge.isObjectAnimatingForTest(view));

            lease.restore();

            assertEquals("bmcr-view-map", getField(mobClass, view, "bmc$associatedAnimations"));
            assertEquals("bmcr-view-stack", getField(mobClass, view, "bmc$animationStack"));
            assertSame(viewApplier, getField(mobClass, view, "bmc$animationApplier"));
            assertNull(getField(mobClass, view, "bmc$attackAnimation"));
            assertEquals(0.0F, (Float) getField(mobClass, view, "bmc$renderPartialTick"), 1.0E-5F);
            assertEquals(0, getField(mobClass, view, "bmc$attackVisualTicks"));
            assertEquals(false, getField(mobClass, view, "bmc$twoHandedAttack"));
            assertEquals(false, getField(mobClass, view, "bmc$offHandAttack"));
            assertEquals(false, getField(mobClass, view, "bmc$weaponBodyPoseActive"));
            assertEquals(false, getField(mobClass, view, "bmc$twoHandedWeaponPoseActive"));
            assertFalse(releaseStates.containsKey(view));
            assertSame(releaseState, releaseStates.get(actor));
            assertFalse(AnimationBridge.isObjectAnimatingForTest(view));
        }
    }

    @Test
    void supportsBothBackendsSimultaneouslyWithoutInterference(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, combinedStubSources())) {
            Class<?> mobClass = loader.loadClass("synthetic.CombinedActorMob");
            Class<?> applierClass = loader.loadClass("dev.kosmx.playerAnim.impl.animation.AnimationApplier");

            assertTrue(AnimationBridge.bindForTest(mobClass, loader, true, true));
            assertTrue(AnimationBridge.active());

            Object actor = mobClass.getConstructor().newInstance();
            Object view = mobClass.getConstructor().newInstance();
            Object mpaApplier = applierClass.getConstructor(boolean.class).newInstance(true);
            Object bmcrApplier = applierClass.getConstructor(boolean.class).newInstance(false);

            setField(mobClass, actor, "bettermobcombat$modAnimationData", "mpa-map");
            setField(mobClass, actor, "bettermobcombat$animationStack", "mpa-stack");
            setField(mobClass, actor, "bettermobcombat$animationApplier", mpaApplier);
            setField(mobClass, actor, "bmc$associatedAnimations", "bmcr-map");
            setField(mobClass, actor, "bmc$animationStack", "bmcr-stack");
            setField(mobClass, actor, "bmc$animationApplier", bmcrApplier);
            setField(mobClass, actor, "bmc$attackVisualTicks", 4);

            AnimationBridge.Lease lease = AnimationBridge.lendObjectsForTest(actor, view);
            assertNotNull(lease);
            assertEquals("mpa-map", getField(mobClass, view, "bettermobcombat$modAnimationData"));
            assertEquals("bmcr-map", getField(mobClass, view, "bmc$associatedAnimations"));
            assertEquals(4, getField(mobClass, view, "bmc$attackVisualTicks"));
            assertTrue(AnimationBridge.isObjectAnimatingForTest(view));

            lease.restore();
            assertNull(getField(mobClass, view, "bettermobcombat$modAnimationData"));
            assertNull(getField(mobClass, view, "bmc$associatedAnimations"));
            assertEquals(0, getField(mobClass, view, "bmc$attackVisualTicks"));
            assertFalse(AnimationBridge.isObjectAnimatingForTest(view));
        }
    }

    @Test
    void respectsClientAndModuleConfigSwitches(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, mpaStubSources())) {
            Class<?> mobClass = loader.loadClass("synthetic.MpaActorMob");
            assertTrue(AnimationBridge.bindForTest(mobClass, loader, true, false));
            Object actor = mobClass.getConstructor().newInstance();
            Object view = mobClass.getConstructor().newInstance();

            ConfigAccess.override(McaMobCompatConfig.CLIENT.animationBridge, false, () -> {
                assertFalse(AnimationBridge.isEnabled());
                assertFalse(AnimationBridge.active());
                assertNull(AnimationBridge.lendObjectsForTest(actor, view));
            });

            ConfigAccess.override(McaMobCompatConfig.COMMON.betterMobCombatModule, false, () -> {
                assertFalse(AnimationBridge.isEnabled());
                assertFalse(AnimationBridge.active());
                assertNull(AnimationBridge.lendObjectsForTest(actor, view));
            });

            assertTrue(AnimationBridge.active());
        }
    }

    @Test
    void restoresFirearmPoseBeforeBodyRenderAndCopyPropertiesWhenPackOverwritesInRenderPass() {
        StubMcaModel model = StubMcaModel.create();
        AnimationBridge.activateGunRenderOverrideForTest(
                ArtificeGunPose.Kind.RIFLE, HumanoidArm.RIGHT, false, false, 0.0F, 12.0F, -10.0F);

        // Simulate EMF player.jem overwriting arms and animating body.y during getCommonHeadParts()
        model.body.y = 0.4F;
        model.rightArm.setRotation(0.25F, 0.0F, 0.05F);
        model.leftArm.setRotation(-0.20F, 0.0F, -0.05F);

        AnimationBridge.onBeforeRenderBodyParts(model);
        assertEquals(-1.6453292F, model.rightArm.xRot, 1.0E-4F);
        assertEquals(0.20943952F, model.rightArm.yRot, 1.0E-4F);
        assertEquals(4.4F, model.rightArm.y, 1.0E-4F);
        assertEquals(3.4F, model.leftArm.y, 1.0E-4F);
        assertTrue(model.leftArm.yRot > 0.8F);
        assertEquals(model.rightArm.xRot, model.rightArmwear.xRot, 1.0E-5F);
        assertEquals(model.leftArm.yRot, model.leftArmwear.yRot, 1.0E-5F);

        // Simulate SkinLayer.prepareParentModel re-triggering EMF before copyPropertiesTo()
        model.rightArm.setRotation(0.30F, 0.0F, 0.0F);
        model.leftArm.setRotation(-0.30F, 0.0F, 0.0F);
        AnimationBridge.onBeforeCopyProperties(model);
        assertEquals(-1.6453292F, model.rightArm.xRot, 1.0E-4F);
        assertEquals(model.leftArm.yRot, model.leftArmwear.yRot, 1.0E-5F);

        // Clearing render state ends the override for idle frames
        AnimationBridge.resetSetupDepth();
        model.rightArm.setRotation(0.18F, 0.0F, 0.0F);
        AnimationBridge.onBeforeRenderBodyParts(model);
        assertEquals(0.18F, model.rightArm.xRot, 1.0E-5F);
    }

    private static final class StubMcaModel extends HumanoidModel<LivingEntity> {
        final ModelPart leftArmwear = new ModelPart(List.of(), Map.of());
        final ModelPart rightArmwear = new ModelPart(List.of(), Map.of());

        private StubMcaModel(ModelPart root) {
            super(root);
        }

        static StubMcaModel create() {
            ModelPart root = new ModelPart(List.of(), Map.of(
                    "head", new ModelPart(List.of(), Map.of()),
                    "hat", new ModelPart(List.of(), Map.of()),
                    "body", new ModelPart(List.of(), Map.of()),
                    "right_arm", new ModelPart(List.of(), Map.of()),
                    "left_arm", new ModelPart(List.of(), Map.of()),
                    "right_leg", new ModelPart(List.of(), Map.of()),
                    "left_leg", new ModelPart(List.of(), Map.of())
            ));
            return new StubMcaModel(root);
        }
    }

    @Test
    void playerModelSleevesSyncWithFirearmPoseWhenLegacyWearFieldsAreAbsent() {
        StubPlayerModel model = StubPlayerModel.create(true);
        AnimationBridge.activateGunRenderOverrideForTest(
                ArtificeGunPose.Kind.RIFLE, HumanoidArm.RIGHT, false, false, 0.0F, 12.0F, -10.0F);
        try {
            model.body.y = 0.25F;
            model.rightArm.setRotation(0.2F, 0.0F, 0.0F);
            model.leftArm.setRotation(-0.2F, 0.0F, 0.0F);

            AnimationBridge.onBeforeCopyProperties(model);
            assertEquals(model.rightArm.xRot, model.rightSleeve.xRot, 1.0E-5F,
                    "PlayerModel rightSleeve must follow rightArm on MCA 7.8.1+ VillagerPlayerModel.");
            assertEquals(model.leftArm.yRot, model.leftSleeve.yRot, 1.0E-5F,
                    "PlayerModel leftSleeve must follow leftArm on MCA 7.8.1+ VillagerPlayerModel.");
            assertEquals(model.rightArm.y, model.rightSleeve.y, 1.0E-5F);
        } finally {
            AnimationBridge.resetSetupDepth();
        }
    }

    private static final class StubPlayerModel extends PlayerModel<LivingEntity> {
        private StubPlayerModel(ModelPart root, boolean slim) {
            super(root, slim);
        }

        static StubPlayerModel create(boolean slim) {
            Map<String, ModelPart> parts = new java.util.LinkedHashMap<>();
            for (String key : List.of("head", "hat", "body", "right_arm", "left_arm", "right_leg", "left_leg",
                    "ear", "cloak", "left_sleeve", "right_sleeve", "left_pants", "right_pants", "jacket")) {
                parts.put(key, new ModelPart(List.of(), Map.of()));
            }
            return new StubPlayerModel(new ModelPart(List.of(), parts), slim);
        }
    }

    @Test
    void alignsBreastsToTorsoTransformOnlyWhenTorsoMoves() {
        ModelPart body = new ModelPart(List.of(), Map.of());
        ModelPart breasts = new ModelPart(List.of(), Map.of());
        breasts.setPos(0.25F, 2.5F, -1.5F);
        breasts.setRotation(0.9424779F, 0.0F, 0.0F);

        AnimationBridge.alignBreastsToBody(body, breasts);
        assertEquals(0.25F, breasts.x, 1.0E-5F);
        assertEquals(2.5F, breasts.y, 1.0E-5F);
        assertEquals(-1.5F, breasts.z, 1.0E-5F);
        assertEquals(0.0F, breasts.yRot, 1.0E-5F);
        assertEquals(0.0F, breasts.zRot, 1.0E-5F);

        // 90 deg yaw around Y + torso offset should rotate (0.25, 2.5, -1.5) to (-1.5, 2.5, -0.25) + offset
        body.setPos(1.0F, -0.5F, 2.0F);
        body.setRotation(0.0F, (float) (Math.PI / 2.0), 0.0F);
        AnimationBridge.alignBreastsToBody(body, breasts);
        assertEquals(-0.5F, breasts.x, 1.0E-4F);
        assertEquals(2.0F, breasts.y, 1.0E-4F);
        assertEquals(1.75F, breasts.z, 1.0E-4F);
        assertEquals((float) (Math.PI / 2.0), breasts.yRot, 1.0E-4F);
        assertEquals(0.0F, breasts.zRot, 1.0E-4F);
    }

    private static void setField(Class<?> owner, Object target, String name, Object value) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object getField(Class<?> owner, Object target, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static URLClassLoader compileAndLoad(Path tempDir, Map<String, String> sources) throws Exception {
        Path srcDir = tempDir.resolve("src");
        Path outDir = tempDir.resolve("classes");
        Files.createDirectories(srcDir);
        Files.createDirectories(outDir);

        List<String> fileArgs = new ArrayList<>();
        for (Map.Entry<String, String> entry : sources.entrySet()) {
            Path javaFile = srcDir.resolve(entry.getKey().replace('.', '/') + ".java");
            Files.createDirectories(javaFile.getParent());
            Files.writeString(javaFile, entry.getValue(), StandardCharsets.UTF_8);
            fileArgs.add(javaFile.toString());
        }

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "JDK compiler is required for stub compilation");
        List<String> options = List.of("-classpath", System.getProperty("java.class.path"), "-d", outDir.toString());
        List<String> allArgs = new ArrayList<>(options);
        allArgs.addAll(fileArgs);
        int exit = compiler.run(null, null, null, allArgs.toArray(new String[0]));
        assertEquals(0, exit, "Synthetic animation stubs failed to compile");

        return new URLClassLoader(new URL[]{outDir.toUri().toURL()},
                new StubIsolatingLoader(AnimationBridgeTest.class.getClassLoader()));
    }

    private static final class StubIsolatingLoader extends ClassLoader {
        StubIsolatingLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("dev.kosmx.playerAnim.") || name.startsWith("bmc_re.better_mob_combat.")
                    || name.startsWith("synthetic.")) {
                throw new ClassNotFoundException(name + " is isolated to synthetic test stubs");
            }
            return super.loadClass(name, resolve);
        }
    }

    private static Map<String, String> mpaStubSources() {
        return Map.of(
                "dev.kosmx.playerAnim.core.impl.AnimationProcessor", """
                        package dev.kosmx.playerAnim.core.impl;
                        public class AnimationProcessor {
                            private final boolean active;
                            public AnimationProcessor(boolean active) { this.active = active; }
                            public boolean isActive() { return active; }
                        }
                        """,
                "dev.kosmx.playerAnim.impl.animation.AnimationApplier", """
                        package dev.kosmx.playerAnim.impl.animation;
                        import dev.kosmx.playerAnim.core.impl.AnimationProcessor;
                        public class AnimationApplier extends AnimationProcessor {
                            public AnimationApplier(boolean active) { super(active); }
                        }
                        """,
                "synthetic.MpaActorMob", """
                        package synthetic;
                        public class MpaActorMob {
                            public Object bettermobcombat$modAnimationData;
                            public Object bettermobcombat$animationStack;
                            public Object bettermobcombat$animationApplier;
                            public Object bettermobcombat$attackAnimation;
                            public Object bettermobcombat$mainHandBodyPose;
                            public Object bettermobcombat$mainHandItemPose;
                            public Object bettermobcombat$offHandBodyPose;
                            public Object bettermobcombat$offHandItemPose;
                        }
                        """
        );
    }

    private static Map<String, String> bmcrStubSources() {
        return Map.of(
                "dev.kosmx.playerAnim.core.impl.AnimationProcessor", """
                        package dev.kosmx.playerAnim.core.impl;
                        public class AnimationProcessor {
                            private final boolean active;
                            public AnimationProcessor(boolean active) { this.active = active; }
                            public boolean isActive() { return active; }
                        }
                        """,
                "dev.kosmx.playerAnim.impl.animation.AnimationApplier", """
                        package dev.kosmx.playerAnim.impl.animation;
                        import dev.kosmx.playerAnim.core.impl.AnimationProcessor;
                        public class AnimationApplier extends AnimationProcessor {
                            public AnimationApplier(boolean active) { super(active); }
                        }
                        """,
                "bmc_re.better_mob_combat.client.RangedMobAnimator", """
                        package bmc_re.better_mob_combat.client;
                        import java.util.*;
                        public final class RangedMobAnimator {
                            public static final Map<Object, Object> RELEASE_STATES = new WeakHashMap<>();
                        }
                        """,
                "synthetic.BmcrActorMob", """
                        package synthetic;
                        public class BmcrActorMob {
                            public Object bmc$associatedAnimations;
                            public Object bmc$animationStack;
                            public Object bmc$animationApplier;
                            public Object bmc$mainHandItemPose;
                            public Object bmc$mainHandBodyPose;
                            public Object bmc$offHandItemPose;
                            public Object bmc$offHandBodyPose;
                            public Object bmc$attackAnimation;
                            public float bmc$renderPartialTick;
                            public int bmc$attackVisualTicks;
                            public boolean bmc$twoHandedAttack;
                            public boolean bmc$offHandAttack;
                            public boolean bmc$weaponBodyPoseActive;
                            public boolean bmc$twoHandedWeaponPoseActive;
                        }
                        """
        );
    }

    private static Map<String, String> combinedStubSources() {
        return Map.of(
                "dev.kosmx.playerAnim.core.impl.AnimationProcessor", mpaStubSources().get(
                        "dev.kosmx.playerAnim.core.impl.AnimationProcessor"),
                "dev.kosmx.playerAnim.impl.animation.AnimationApplier", mpaStubSources().get(
                        "dev.kosmx.playerAnim.impl.animation.AnimationApplier"),
                "synthetic.CombinedActorMob", """
                        package synthetic;
                        public class CombinedActorMob {
                            public Object bettermobcombat$modAnimationData;
                            public Object bettermobcombat$animationStack;
                            public Object bettermobcombat$animationApplier;
                            public Object bmc$associatedAnimations;
                            public Object bmc$animationStack;
                            public Object bmc$animationApplier;
                            public int bmc$attackVisualTicks;
                        }
                        """
        );
    }
}
