package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies {@link TownsteadRenderBridge} against both Townstead 0.8.0 and Townstead 0.7.6 API
 * shapes using runtime-compiled stub classes isolated behind a hiding classloader, plus clean
 * no-op behaviour when Townstead is absent and per-option config gating.
 */
class TownsteadRenderBridgeTest {

    @AfterEach
    void tearDown() {
        TownsteadRenderBridge.reset();
    }

    @Test
    void noOpWhenTownsteadAbsent() {
        assertFalse(TownsteadRenderBridge.isModuleActive());
        assertFalse(TownsteadRenderBridge.anyOptionEnabled());
        assertFalse(TownsteadRenderBridge.sync(null, null));
        assertFalse(TownsteadRenderBridge.syncForTest(10, UUID.randomUUID(), null, 20));
        assertFalse(TownsteadRenderBridge.usesAlternateRig(null));
        assertFalse(TownsteadRenderBridge.usesAlternateRigForTest());
        TownsteadRenderBridge.release(null);
        TownsteadRenderBridge.releaseForTest(20);
        assertFalse(TownsteadRenderBridge.shouldCancelDialogueScreen(null, null));
        assertFalse(TownsteadRenderBridge.shouldCancelDialogueScreen(new Object(), null));
    }

    @Test
    void mirrorsAndReleasesFullTownstead080State(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, townstead080Sources())) {
            assertTrue(TownsteadRenderBridge.bindForTest(loader));
            assertTrue(TownsteadRenderBridge.isModuleActive());
            assertTrue(TownsteadRenderBridge.anyOptionEnabled());

            UUID identityUuid = UUID.fromString("12345678-1234-5678-9abc-def012345678");
            int identityId = 101;
            int viewId = 202;

            Class<?> rootStore = loader.loadClass("com.aetherianartificer.townstead.client.root.RootClientStore");
            Class<?> lifeScale = loader.loadClass("com.aetherianartificer.townstead.root.LifeStageScale");
            Class<?> lifeStore = loader.loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore");
            Class<?> snapshotCls = loader.loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore$Snapshot");
            Class<?> seniorHair = loader.loadClass("com.aetherianartificer.townstead.client.skin.SeniorHairDesat");
            Class<?> rigModels = loader.loadClass("com.aetherianartificer.townstead.client.species.RigModels");
            Class<?> liveryViewCls = loader.loadClass("com.aetherianartificer.townstead.livery.LiveryView");
            Class<?> liveryStore = loader.loadClass("com.aetherianartificer.townstead.client.livery.LiveryClientStore");
            Class<?> stateForm = loader.loadClass("com.aetherianartificer.townstead.client.state.StateFormClient");

            // Seed Townstead 0.8.0 identity state.
            rootStore.getMethod("seed", int.class, String.class, Set.class)
                    .invoke(null, identityId, "townstead:kobold", Set.of("townstead:scaly_tail"));
            lifeScale.getMethod("seedScale", float.class).invoke(null, 0.85f);
            Object snapshot = snapshotCls.getConstructor(boolean.class, float.class, int.class)
                    .newInstance(true, 0.65f, 4);
            lifeStore.getMethod("seed", int.class, snapshotCls).invoke(null, identityId, snapshot);
            Object liveryView = liveryViewCls.getConstructor(String.class).newInstance("banner:royal");
            liveryStore.getMethod("seed", int.class, liveryViewCls).invoke(null, identityId, liveryView);
            stateForm.getMethod("set", int.class, String.class, boolean.class, Map.class)
                    .invoke(null, identityId, "townstead:wolf", false, Map.of());

            assertTrue(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));

            // Verify copy ran before standIn so copy() did not wipe viewId's standIn UUID.
            @SuppressWarnings("unchecked")
            List<String> calls = (List<String>) rootStore.getField("CALL_LOG").get(null);
            assertEquals(List.of("copy:101->202", "standIn:202"), calls);
            assertEquals("townstead:kobold", rootStore.getMethod("get", int.class).invoke(null, viewId));
            @SuppressWarnings("unchecked")
            Map<Integer, UUID> standIns = (Map<Integer, UUID>) rootStore.getField("STAND_INS").get(null);
            assertEquals(identityUuid, standIns.get(viewId));

            @SuppressWarnings("unchecked")
            Map<Integer, Float> scaleOverrides = (Map<Integer, Float>) lifeScale.getField("OVERRIDES").get(null);
            assertEquals(0.85f, scaleOverrides.get(viewId));

            @SuppressWarnings("unchecked")
            Map<Integer, Float> hairOverrides = (Map<Integer, Float>) seniorHair.getField("OVERRIDES").get(null);
            assertEquals(0.65f, hairOverrides.get(viewId));

            @SuppressWarnings("unchecked")
            Map<Integer, Integer> stageOverrides = (Map<Integer, Integer>) rigModels.getField("PREVIEW_STAGES").get(null);
            assertEquals(4, stageOverrides.get(viewId));

            assertEquals(liveryView, liveryStore.getMethod("of", int.class).invoke(null, viewId));
            assertEquals("townstead:wolf", stateForm.getMethod("rig", int.class).invoke(null, viewId));
            assertEquals(false, stateForm.getMethod("canTalk", int.class).invoke(null, viewId));

            // Verify release cleans every single store keyed by viewId without touching identityId.
            TownsteadRenderBridge.releaseForTest(viewId);

            assertNull(rootStore.getMethod("get", int.class).invoke(null, viewId));
            assertFalse(standIns.containsKey(viewId));
            assertFalse(scaleOverrides.containsKey(viewId));
            assertFalse(hairOverrides.containsKey(viewId));
            assertFalse(stageOverrides.containsKey(viewId));
            assertNull(liveryStore.getMethod("of", int.class).invoke(null, viewId));
            assertNull(stateForm.getMethod("rig", int.class).invoke(null, viewId));
            assertEquals("townstead:kobold", rootStore.getMethod("get", int.class).invoke(null, identityId));
        }
    }

    @Test
    void mirrorsAndReleasesTownstead076Fallback(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, townstead076Sources())) {
            assertTrue(TownsteadRenderBridge.bindForTest(loader));
            assertTrue(TownsteadRenderBridge.isModuleActive());

            UUID identityUuid = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");
            int identityId = 31;
            int viewId = 42;

            Class<?> rootStore = loader.loadClass("com.aetherianartificer.townstead.client.root.RootClientStore");
            Class<?> lifeScale = loader.loadClass("com.aetherianartificer.townstead.root.LifeStageScale");
            Class<?> lifeStore = loader.loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore");
            Class<?> snapshotCls = loader.loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore$Snapshot");
            Class<?> seniorHair = loader.loadClass("com.aetherianartificer.townstead.client.skin.SeniorHairDesat");

            rootStore.getMethod("set", int.class, String.class).invoke(null, identityId, "townstead:elf");
            rootStore.getMethod("setCarriedVariant", int.class, String.class, String.class)
                    .invoke(null, identityId, "townstead:ears", "long");
            rootStore.getMethod("seedExpressed", Set.class)
                    .invoke(null, Set.of("townstead:pointed_ears"));
            lifeScale.getMethod("seedScale", float.class).invoke(null, 1.08f);
            Object snapshot = snapshotCls.getConstructor(boolean.class, float.class, int.class)
                    .newInstance(true, 0.42f, 3);
            lifeStore.getMethod("seed", int.class, snapshotCls).invoke(null, identityId, snapshot);

            assertTrue(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));
            assertTrue(TownsteadRenderBridge.isModuleActive());

            assertEquals("townstead:elf", rootStore.getMethod("get", int.class).invoke(null, viewId));
            assertEquals(Set.of("townstead:pointed_ears"),
                    rootStore.getMethod("expressedGenes", int.class).invoke(null, viewId));
            @SuppressWarnings("unchecked")
            Map<String, String> viewVariants = (Map<String, String>) rootStore
                    .getMethod("carriedVariants", int.class).invoke(null, viewId);
            assertEquals("long", viewVariants.get("townstead:ears"));

            @SuppressWarnings("unchecked")
            Map<Integer, Float> scaleOverrides = (Map<Integer, Float>) lifeScale.getField("OVERRIDES").get(null);
            assertEquals(1.08f, scaleOverrides.get(viewId));

            @SuppressWarnings("unchecked")
            Map<Integer, Float> hairOverrides = (Map<Integer, Float>) seniorHair.getField("OVERRIDES").get(null);
            assertEquals(0.42f, hairOverrides.get(viewId));

            TownsteadRenderBridge.releaseForTest(viewId);

            assertNull(rootStore.getMethod("get", int.class).invoke(null, viewId));
            assertEquals(Set.of(), rootStore.getMethod("expressedGenes", int.class).invoke(null, viewId));
            assertFalse(scaleOverrides.containsKey(viewId));
            assertFalse(hairOverrides.containsKey(viewId));
        }
    }

    @Test
    void respectsIndividualClientAndModuleConfigSwitches(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, townstead080Sources())) {
            assertTrue(TownsteadRenderBridge.bindForTest(loader));

            UUID identityUuid = UUID.randomUUID();
            int identityId = 7;
            int viewId = 8;

            Class<?> rootStore = loader.loadClass("com.aetherianartificer.townstead.client.root.RootClientStore");
            Class<?> lifeScale = loader.loadClass("com.aetherianartificer.townstead.root.LifeStageScale");
            Class<?> liveryViewCls = loader.loadClass("com.aetherianartificer.townstead.livery.LiveryView");
            Class<?> liveryStore = loader.loadClass("com.aetherianartificer.townstead.client.livery.LiveryClientStore");

            rootStore.getMethod("seed", int.class, String.class, Set.class)
                    .invoke(null, identityId, "townstead:orc", Set.of("townstead:tusks"));
            lifeScale.getMethod("seedScale", float.class).invoke(null, 1.15f);
            Object liveryView = liveryViewCls.getConstructor(String.class).newInstance("banner:guard");
            liveryStore.getMethod("seed", int.class, liveryViewCls).invoke(null, identityId, liveryView);

            @SuppressWarnings("unchecked")
            Map<Integer, Float> scaleOverrides = (Map<Integer, Float>) lifeScale.getField("OVERRIDES").get(null);

            // Disable only layers: scale and livery remain mirrored, layers stay absent.
            ConfigAccess.override(McaMobCompatConfig.CLIENT.townsteadLayers, false, () -> {
                assertTrue(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));
                try {
                    assertNull(rootStore.getMethod("get", int.class).invoke(null, viewId));
                    assertEquals(1.15f, scaleOverrides.get(viewId));
                    assertEquals(liveryView, liveryStore.getMethod("of", int.class).invoke(null, viewId));
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            });

            // Sync all enabled, then disable only scale -> scale override is cleared.
            assertTrue(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));
            assertEquals(1.15f, scaleOverrides.get(viewId));
            ConfigAccess.override(McaMobCompatConfig.CLIENT.townsteadScale, false, () -> {
                assertTrue(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));
                try {
                    assertEquals("townstead:orc", rootStore.getMethod("get", int.class).invoke(null, viewId));
                    assertFalse(scaleOverrides.containsKey(viewId));
                    assertEquals(liveryView, liveryStore.getMethod("of", int.class).invoke(null, viewId));
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            });

            // Disable only livery -> livery cleared while layers & scale remain mirrored.
            ConfigAccess.override(McaMobCompatConfig.CLIENT.townsteadLivery, false, () -> {
                assertTrue(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));
                try {
                    assertEquals("townstead:orc", rootStore.getMethod("get", int.class).invoke(null, viewId));
                    assertEquals(1.15f, scaleOverrides.get(viewId));
                    assertNull(liveryStore.getMethod("of", int.class).invoke(null, viewId));
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            });

            // Disable [modules] townstead -> bridge becomes inactive and skips mirroring.
            ConfigAccess.override(McaMobCompatConfig.COMMON.townsteadModule, false, () -> {
                assertFalse(TownsteadRenderBridge.isModuleActive());
                assertFalse(TownsteadRenderBridge.anyOptionEnabled());
                assertFalse(TownsteadRenderBridge.syncForTest(identityId, identityUuid, null, viewId));
            });

            TownsteadRenderBridge.releaseForTest(viewId);
        }
    }

    @Test
    void alternateRigDetection(@TempDir Path tempDir) throws Exception {
        try (URLClassLoader loader = compileAndLoad(tempDir, townstead080Sources())) {
            assertTrue(TownsteadRenderBridge.bindForTest(loader));

            Class<?> rigModels = loader.loadClass("com.aetherianartificer.townstead.client.species.RigModels");
            rigModels.getMethod("seedRig", String.class).invoke(null, "townstead:goblin");

            assertTrue(TownsteadRenderBridge.usesAlternateRigForTest());
            ConfigAccess.override(McaMobCompatConfig.CLIENT.townsteadLayers, false,
                    () -> assertFalse(TownsteadRenderBridge.usesAlternateRigForTest()));
            ConfigAccess.override(McaMobCompatConfig.COMMON.townsteadModule, false,
                    () -> assertFalse(TownsteadRenderBridge.usesAlternateRigForTest()));

            rigModels.getMethod("seedRig", String.class).invoke(null, "mca:villager");
            assertFalse(TownsteadRenderBridge.usesAlternateRigForTest());
        }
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
        List<String> options = new ArrayList<>();
        options.add("-classpath");
        options.add(System.getProperty("java.class.path"));
        options.add("-d");
        options.add(outDir.toString());
        options.addAll(fileArgs);

        int exit = compiler.run(null, null, null, options.toArray(new String[0]));
        assertEquals(0, exit, "Synthetic Townstead stubs failed to compile");

        return new URLClassLoader(new URL[]{outDir.toUri().toURL()},
                new TownsteadHidingLoader(TownsteadRenderBridgeTest.class.getClassLoader()));
    }

    private static final class TownsteadHidingLoader extends ClassLoader {
        TownsteadHidingLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("com.aetherianartificer.townstead.")) {
                throw new ClassNotFoundException(name + " is isolated to synthetic probe stubs");
            }
            return super.loadClass(name, resolve);
        }
    }

    private static Map<String, String> townstead080Sources() {
        return Map.of(
                "com.aetherianartificer.townstead.client.root.RootClientStore", """
                        package com.aetherianartificer.townstead.client.root;
                        import java.util.*;
                        public final class RootClientStore {
                            public static final Map<Integer, String> ROOTS = new HashMap<>();
                            public static final Map<Integer, Set<String>> EXPRESSED = new HashMap<>();
                            public static final Map<Integer, UUID> STAND_INS = new HashMap<>();
                            public static final List<String> CALL_LOG = new ArrayList<>();
                            public static void seed(int id, String root, Set<String> genes) {
                                ROOTS.put(id, root);
                                EXPRESSED.put(id, new HashSet<>(genes));
                            }
                            public static String get(int id) { return ROOTS.get(id); }
                            public static Set<String> expressedGenes(int id) { return EXPRESSED.getOrDefault(id, Set.of()); }
                            public static void copy(int fromId, int toId) {
                                CALL_LOG.add("copy:" + fromId + "->" + toId);
                                if (ROOTS.containsKey(fromId)) ROOTS.put(toId, ROOTS.get(fromId)); else ROOTS.remove(toId);
                                if (EXPRESSED.containsKey(fromId)) EXPRESSED.put(toId, EXPRESSED.get(fromId)); else EXPRESSED.remove(toId);
                                if (STAND_INS.containsKey(fromId)) STAND_INS.put(toId, STAND_INS.get(fromId)); else STAND_INS.remove(toId);
                            }
                            public static void standIn(int id, UUID shown) {
                                CALL_LOG.add("standIn:" + id);
                                STAND_INS.put(id, shown);
                            }
                            public static void remove(int id) {
                                ROOTS.remove(id);
                                EXPRESSED.remove(id);
                                STAND_INS.remove(id);
                            }
                        }
                        """,
                "com.aetherianartificer.townstead.root.LifeStageScale", """
                        package com.aetherianartificer.townstead.root;
                        import net.minecraft.world.entity.Entity;
                        import java.util.*;
                        public final class LifeStageScale {
                            public static float currentScale = 1.0f;
                            public static final Map<Integer, Float> OVERRIDES = new HashMap<>();
                            public static void seedScale(float scale) { currentScale = scale; }
                            public static float forVillager(Entity e) { return currentScale; }
                            public static void setPreviewOverride(int id, float scale) { OVERRIDES.put(id, scale); }
                            public static void clearPreviewOverride(int id) { OVERRIDES.remove(id); }
                        }
                        """,
                "com.aetherianartificer.townstead.calendar.LifeClientStore", """
                        package com.aetherianartificer.townstead.calendar;
                        import java.util.*;
                        public final class LifeClientStore {
                            public static final class Snapshot {
                                private final boolean senior;
                                private final float seniorProgress;
                                private final int stageIndex;
                                public Snapshot(boolean senior, float seniorProgress, int stageIndex) {
                                    this.senior = senior;
                                    this.seniorProgress = seniorProgress;
                                    this.stageIndex = stageIndex;
                                }
                                public boolean isSenior() { return senior; }
                                public float seniorProgress() { return seniorProgress; }
                                public int currentStageIndex() { return stageIndex; }
                            }
                            public static final Map<Integer, Snapshot> SNAPS = new HashMap<>();
                            public static void seed(int id, Snapshot snap) { SNAPS.put(id, snap); }
                            public static Snapshot get(int id) { return SNAPS.get(id); }
                        }
                        """,
                "com.aetherianartificer.townstead.client.skin.SeniorHairDesat", """
                        package com.aetherianartificer.townstead.client.skin;
                        import java.util.*;
                        public final class SeniorHairDesat {
                            public static final Map<Integer, Float> OVERRIDES = new HashMap<>();
                            public static void setPreviewProgress(int id, float p) { OVERRIDES.put(id, p); }
                            public static void clearPreviewProgress(int id) { OVERRIDES.remove(id); }
                        }
                        """,
                "com.aetherianartificer.townstead.client.species.RigModels", """
                        package com.aetherianartificer.townstead.client.species;
                        import net.minecraft.world.entity.LivingEntity;
                        import java.util.*;
                        public final class RigModels {
                            public static final Map<Integer, Integer> PREVIEW_STAGES = new HashMap<>();
                            public static String activeRig = "mca:villager";
                            public static void seedRig(String rig) { activeRig = rig; }
                            public static void setPreviewStage(int id, int stage) { PREVIEW_STAGES.put(id, stage); }
                            public static void clearPreviewStage(int id) { PREVIEW_STAGES.remove(id); }
                            public static String rigBaseFor(LivingEntity e) { return activeRig; }
                            public static boolean isAlternate(String rig) { return rig != null && !"mca:villager".equals(rig); }
                        }
                        """,
                "com.aetherianartificer.townstead.livery.LiveryView", """
                        package com.aetherianartificer.townstead.livery;
                        public record LiveryView(String label) {}
                        """,
                "com.aetherianartificer.townstead.client.livery.LiveryClientStore", """
                        package com.aetherianartificer.townstead.client.livery;
                        import com.aetherianartificer.townstead.livery.LiveryView;
                        import java.util.*;
                        public final class LiveryClientStore {
                            public static final Map<Integer, LiveryView> VIEWS = new HashMap<>();
                            public static void seed(int id, LiveryView view) { VIEWS.put(id, view); }
                            public static LiveryView of(int id) { return VIEWS.get(id); }
                            public static void preview(int id, LiveryView view) {
                                if (view == null) VIEWS.remove(id); else VIEWS.put(id, view);
                            }
                        }
                        """,
                "com.aetherianartificer.townstead.client.state.StateFormClient", """
                        package com.aetherianartificer.townstead.client.state;
                        import java.util.*;
                        public final class StateFormClient {
                            private static final Map<Integer, String> RIGS = new HashMap<>();
                            private static final Map<Integer, Boolean> TALK = new HashMap<>();
                            public static void set(int id, String rig, boolean talk, Map<String, Integer> variants) {
                                if (rig.isEmpty() && talk) { RIGS.remove(id); TALK.remove(id); }
                                else { RIGS.put(id, rig); TALK.put(id, talk); }
                            }
                            public static String rig(int id) { return RIGS.get(id); }
                            public static boolean canTalk(int id) { return TALK.getOrDefault(id, true); }
                        }
                        """
        );
    }

    private static Map<String, String> townstead076Sources() {
        return Map.of(
                "com.aetherianartificer.townstead.client.root.RootClientStore", """
                        package com.aetherianartificer.townstead.client.root;
                        import net.minecraft.world.entity.LivingEntity;
                        import java.util.*;
                        public final class RootClientStore {
                            private static final Map<Integer, String> ROOTS = new HashMap<>();
                            private static final Map<Integer, Set<String>> EXPRESSED = new HashMap<>();
                            private static Set<String> activeExpressed = Set.of();
                            private static final Map<Integer, Map<String, String>> VARIANTS = new HashMap<>();
                            public static void seedExpressed(Set<String> genes) {
                                activeExpressed = new HashSet<>(genes);
                            }
                            public static void set(int id, String root) { ROOTS.put(id, root); }
                            public static String get(int id) { return ROOTS.get(id); }
                            public static String resolve(LivingEntity e) { return null; }
                            public static Set<String> expressedGenes(int id) { return EXPRESSED.getOrDefault(id, Set.of()); }
                            public static void mirrorExpressed(LivingEntity src, int targetId) {
                                if (activeExpressed.isEmpty()) EXPRESSED.remove(targetId);
                                else EXPRESSED.put(targetId, new HashSet<>(activeExpressed));
                            }
                            public static Map<String, String> carriedVariants(int id) {
                                return VARIANTS.getOrDefault(id, Map.of());
                            }
                            public static void setCarriedVariant(int id, String g, String v) {
                                VARIANTS.computeIfAbsent(id, k -> new HashMap<>()).put(g, v);
                            }
                            public static void remove(int id) {
                                ROOTS.remove(id);
                                EXPRESSED.remove(id);
                                VARIANTS.remove(id);
                            }
                        }
                        """,
                "com.aetherianartificer.townstead.root.LifeStageScale", """
                        package com.aetherianartificer.townstead.root;
                        import net.minecraft.world.entity.Entity;
                        import java.util.*;
                        public final class LifeStageScale {
                            public static float currentScale = 1.0f;
                            public static final Map<Integer, Float> OVERRIDES = new HashMap<>();
                            public static void seedScale(float scale) { currentScale = scale; }
                            public static float forVillager(Entity e) { return currentScale; }
                            public static void setPreviewOverride(int id, float scale) { OVERRIDES.put(id, scale); }
                            public static void clearPreviewOverride(int id) { OVERRIDES.remove(id); }
                        }
                        """,
                "com.aetherianartificer.townstead.calendar.LifeClientStore", """
                        package com.aetherianartificer.townstead.calendar;
                        import java.util.*;
                        public final class LifeClientStore {
                            public static final class Snapshot {
                                private final boolean senior;
                                private final float seniorProgress;
                                private final int stageIndex;
                                public Snapshot(boolean senior, float seniorProgress, int stageIndex) {
                                    this.senior = senior;
                                    this.seniorProgress = seniorProgress;
                                    this.stageIndex = stageIndex;
                                }
                                public boolean isSenior() { return senior; }
                                public float seniorProgress() { return seniorProgress; }
                                public int currentStageIndex() { return stageIndex; }
                            }
                            public static final Map<Integer, Snapshot> SNAPS = new HashMap<>();
                            public static void seed(int id, Snapshot snap) { SNAPS.put(id, snap); }
                            public static Snapshot get(int id) { return SNAPS.get(id); }
                        }
                        """,
                "com.aetherianartificer.townstead.client.skin.SeniorHairDesat", """
                        package com.aetherianartificer.townstead.client.skin;
                        import java.util.*;
                        public final class SeniorHairDesat {
                            public static final Map<Integer, Float> OVERRIDES = new HashMap<>();
                            public static void setPreviewProgress(int id, float p) { OVERRIDES.put(id, p); }
                            public static void clearPreviewProgress(int id) { OVERRIDES.remove(id); }
                        }
                        """,
                "com.aetherianartificer.townstead.client.species.RigModels", """
                        package com.aetherianartificer.townstead.client.species;
                        import net.minecraft.world.entity.LivingEntity;
                        public final class RigModels {
                            public static String rigBaseFor(LivingEntity e) { return "mca:villager"; }
                            public static boolean isAlternate(String rig) { return false; }
                        }
                        """
        );
    }
}
