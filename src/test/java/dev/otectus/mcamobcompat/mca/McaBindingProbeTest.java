package dev.otectus.mcamobcompat.mca;

import dev.otectus.mcamobcompat.character.EditorPatchPolicy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Replays {@link McaBinding}'s members against every real MCA jar in the family's probe fleet.
 *
 * <p>The sibling add-ons (Reputation, Quests, Crime, Conversations) already probe their bindings this
 * way. Without it this mod's binding was checked only against the one MCA build a GameTest run
 * launches, so a member MCA renamed in another release inside the supported range would reach
 * players as a silently disabled feature: no proxy personality, no hearts, no home village.
 *
 * <p>Each jar is opened in its own {@link URLClassLoader} behind a parent that hides every MCA
 * package root, because the test classpath already carries a development MCA and a
 * {@code URLClassLoader} asks its parent first; without the hiding parent every jar would bind
 * against that one build and pass vacuously. Minecraft still resolves through the parent, so the
 * parameter types the binding asks for ({@code Player}, {@code ServerLevel}, {@code ResourceLocation})
 * are the very classes MCA's signatures name.
 *
 * <p>Jar paths arrive in {@code mcamobcompat.probe.jars} (path-separated), resolved from
 * {@code mca_probe_versions} in gradle.properties by the {@code test} task. Without the property the
 * test is skipped rather than failed, so an IDE run does not turn red for lack of Gradle.
 *
 * <p>This file is loader-neutral: the Forge build probes the 1.20.1 fleet and the NeoForge build
 * probes its own 1.21.1 fleet through the same assertions.
 */
class McaBindingProbeTest {

    private static final String JARS_PROPERTY = "mcamobcompat.probe.jars";

    /** The package roots {@link McaBinding} probes, hidden from the parent loader. */
    private static final List<String> MCA_ROOTS = List.of(
            "forge.net.conczin.mca.", "forge.net.mca.", "net.conczin.mca.", "net.mca.");

    /** Whether the game had bound a real MCA before this test ran (the NeoForge unit-test runtime does). */
    private boolean boundBefore;

    @BeforeEach
    void rememberBinding() {
        boundBefore = McaBinding.packageRoot().isPresent();
    }

    /** Leaves the binding as the rest of the suite found it: unresolved, or bound to the runtime MCA. */
    @AfterEach
    void restoreBinding() {
        McaBinding.resetForProbe();
        if (boundBefore) {
            McaBinding.resolve();
        }
    }

    @Test
    void everyMemberBindsAgainstEveryProbedMcaJar() throws Exception {
        List<Path> jars = probeJars();
        Assumptions.assumeFalse(jars.isEmpty(),
                "No MCA jar to probe (" + JARS_PROPERTY + "); run via Gradle to exercise this.");

        // One loader and one fresh binding per jar: probeRoot stops at the first root that resolves,
        // so two builds in one loader would exercise whichever root won and leave the other unchecked.
        for (Path jar : jars) {
            McaBinding.resetForProbe();
            try (URLClassLoader loader = new URLClassLoader(new URL[] {jar.toUri().toURL()},
                    new McaHidingLoader(McaBindingProbeTest.class.getClassLoader()))) {
                McaBinding.bindAgainst(loader);
                String name = jar.getFileName().toString();

                Optional<String> root = McaBinding.packageRoot();
                assertTrue(root.isPresent(), "No package root matched " + name + ". If MCA has moved "
                        + "again, add the new root to McaBinding.PACKAGE_ROOTS.");
                assertTrue(McaBinding.isAvailable(), name + ": VillagerEntityMCA or getVillagerBrain did "
                        + "not bind, so every MCA feature of this mod would be off.");
                assertEquals(Map.of(), McaBinding.failures(), name + " is missing member(s) this mod "
                        + "binds. Either MCA renamed them (update McaBinding) or removed them (give the "
                        + "feature a fallback and say so in its javadoc).");

                List<String> missing = new ArrayList<>();
                for (String line : McaBinding.describeBindings()) {
                    if (line.endsWith(": missing") || line.endsWith(": unsupported")) {
                        missing.add(line);
                    }
                }
                assertEquals(List.of(), missing, name + " leaves part of the binding unbound.");

                String nodeReport = familyNodeReport(loader, root.get(), name);
                String editorReport = editorHookReport(loader, root.get(), name);
                String editorKeysReport = editorVisualKeysReport(loader, root.get(), name);
                String answersReport = answersHookReport(loader, root.get(), name);
                String hurtReport = hurtHookReport(loader, root.get(), name);
                String traderReport = traderConstraintHookReport(loader, root.get(), name);
                String destinyReport = destinyHookReport(loader, root.get(), name);
                String modelReport = modelAnimationHookReport(loader, root.get(), name);
                String screenButtonReport = screenButtonHookReport(loader, root.get(), name);
                String commandReport = commandHookReport(loader, root.get(), name);
                String combatReport = combatTaskHookReport(loader, root.get(), name);
                String personalitiesReport = rollablePersonalitiesReport(loader, root.get(), name);
                System.out.println("[probe] " + name + " -> " + root.get() + "; " + nodeReport + "; " + editorReport
                        + "; " + editorKeysReport + "; " + answersReport + "; " + hurtReport + "; " + traderReport
                        + "; " + destinyReport + "; " + modelReport + "; " + screenButtonReport + "; "
                        + commandReport + "; " + combatReport + "; " + personalitiesReport);
            }
        }
    }

    private static String modelAnimationHookReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> living = Class.forName("net.minecraft.world.entity.LivingEntity", false, loader);
        Class<?> playerModel = null;
        try {
            playerModel = Class.forName(root + ".client.model.VillagerPlayerModel", false, loader);
        } catch (ClassNotFoundException ignored) {
            // Pre-7.8.1 legacy model layout.
        }
        if (playerModel != null) {
            Class<?> vanillaPlayerModel = Class.forName("net.minecraft.client.model.PlayerModel", false, loader);
            assertTrue(vanillaPlayerModel.isAssignableFrom(playerModel),
                    jar + ": VillagerPlayerModel no longer extends PlayerModel");
            Method setupAnim = findMethodAny(playerModel, List.of("setupAnim", "m_6973_"),
                    living, float.class, float.class, float.class, float.class, float.class);
            Method prepare = findMethodAny(playerModel, List.of("prepareMobModel", "m_6839_"),
                    living, float.class, float.class, float.class);
            assertNotNull(setupAnim, jar + ": VillagerPlayerModel missing setupAnim");
            assertNotNull(prepare, jar + ": VillagerPlayerModel missing prepareMobModel");
            Class<?> overlayModel = Class.forName(root + ".client.model.VillagerOverlayModel", false, loader);
            Method copyFrom = overlayModel.getDeclaredMethod("copyFrom", vanillaPlayerModel);
            assertNotNull(copyFrom, jar + ": VillagerOverlayModel missing copyFrom(PlayerModel)");
            return "model(VillagerPlayerModel:" + setupAnim.getName() + "+" + prepare.getName() + "+copyFrom)";
        }
        Class<?> baseModel = Class.forName(root + ".client.model.VillagerEntityBaseModelMCA", false, loader);
        Class<?> humanoidModel = Class.forName("net.minecraft.client.model.HumanoidModel", false, loader);
        Method setupAnim = findMethodAny(baseModel, List.of("setupAnim", "m_6973_"),
                living, float.class, float.class, float.class, float.class, float.class);
        Method prepare = findMethodAny(baseModel, List.of("prepareMobModel", "m_6839_"),
                living, float.class, float.class, float.class);
        Method copyProps = findMethodAny(baseModel, List.of("copyPropertiesTo", "m_102872_"), humanoidModel);
        assertNotNull(setupAnim, jar + ": VillagerEntityBaseModelMCA missing setupAnim");
        assertNotNull(prepare, jar + ": VillagerEntityBaseModelMCA missing prepareMobModel");
        assertNotNull(copyProps, jar + ": VillagerEntityBaseModelMCA missing copyPropertiesTo");
        Class<?> fullModel = Class.forName(root + ".client.model.VillagerEntityModelMCA", false, loader);
        assertTrue(baseModel.isAssignableFrom(fullModel),
                jar + ": VillagerEntityModelMCA no longer extends VillagerEntityBaseModelMCA");
        return "model(legacy:" + setupAnim.getName() + "+" + prepare.getName() + "+" + copyProps.getName() + ")";
    }

    private static String screenButtonHookReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> screens = Class.forName(root + ".client.gui.MCAScreens", false, loader);
        Method getScreen = screens.getDeclaredMethod("getScreen", String.class);
        assertEquals(Optional.class, getScreen.getReturnType(), jar + ": MCAScreens#getScreen changed shape");
        return "otherButton(MCAScreens#getScreen)";
    }

    private static String commandHookReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> handler = Class.forName(root + ".entity.interaction.VillagerCommandHandler", false, loader);
        Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer", false, loader);
        Method handle = handler.getDeclaredMethod("handle", serverPlayer, String.class);
        assertEquals(boolean.class, handle.getReturnType(), jar + ": VillagerCommandHandler#handle changed shape");
        return "command(VillagerCommandHandler#handle)";
    }

    private static String combatTaskHookReport(ClassLoader loader, String root, String jar) throws Exception {
        if (!root.endsWith("conczin.mca")) {
            return "combat(7.6-native)";
        }
        Class<?> task = Class.forName(root + ".entity.ai.brain.tasks.ExtendedMeleeAttackTask", false, loader);
        Class<?> living = Class.forName("net.minecraft.world.entity.LivingEntity", false, loader);
        Class<?> serverLevel = Class.forName("net.minecraft.server.level.ServerLevel", false, loader);
        Class<?> mob = Class.forName("net.minecraft.world.entity.Mob", false, loader);
        Method withinRange = task.getDeclaredMethod("withinRange", living, living);
        assertEquals(boolean.class, withinRange.getReturnType(), jar + ": ExtendedMeleeAttackTask#withinRange changed shape");
        Method start = findMethodAny(task, List.of("start", "m_6735_"), serverLevel, mob, long.class);
        assertNotNull(start, jar + ": ExtendedMeleeAttackTask missing start(ServerLevel, Mob, long)");
        return "combat(" + withinRange.getName() + "+" + start.getName() + ")";
    }

    private static String editorVisualKeysReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> request = Class.forName(root + ".network.c2s.VillagerEditorSyncRequest", false, loader);
        Field visualField;
        try {
            visualField = request.getDeclaredField("MCA_VISUAL_KEYS");
        } catch (NoSuchFieldException absent) {
            return "editorKeys(legacy)";
        }
        visualField.setAccessible(true);
        Object raw = visualField.get(null);
        List<String> keys = new ArrayList<>();
        if (raw instanceof Collection<?> col) {
            for (Object item : col) {
                if (item != null) {
                    keys.add(item.toString());
                }
            }
        } else if (raw instanceof String[] arr) {
            keys.addAll(Arrays.asList(arr));
        }
        assertFalse(keys.isEmpty(), jar + ": MCA_VISUAL_KEYS was empty");
        List<String> missingCosmetic = new ArrayList<>();
        List<String> missingAdmin = new ArrayList<>();
        for (String key : keys) {
            if (!EditorPatchPolicy.permitted(key, true)) {
                missingAdmin.add(key);
            }
            if (!"AgeState".equalsIgnoreCase(key) && !EditorPatchPolicy.permitted(key, false)) {
                missingCosmetic.add(key);
            }
        }
        assertEquals(List.of(), missingAdmin, jar + ": EditorPatchPolicy rejects MCA_VISUAL_KEYS even for admins");
        assertEquals(List.of(), missingCosmetic, jar + ": EditorPatchPolicy rejects cosmetic MCA_VISUAL_KEYS");
        return "editorKeys(" + keys.size() + " covered)";
    }

    private static String rollablePersonalitiesReport(ClassLoader loader, String root, String jar) throws Exception {
        List<String> rollable = McaBinding.rollablePersonalities();
        if (!rollable.isEmpty()) {
            assertFalse(rollable.contains("unassigned"), jar + ": rollablePersonalities must exclude unassigned");
            assertTrue(rollable.contains("friendly"), jar + ": rollablePersonalities missing friendly");
            return "personalities(" + rollable.size() + ")";
        }
        // Raw Forge 1.20.1 7.7+ jars are SRG-obfuscated, so Personality.<clinit> (RandomSource.m_216327_)
        // cannot initialize inside a dev-Mojmap unit-test JVM; verify its registry contract structurally.
        Class<?> personality = Class.forName(root + ".entity.ai.relationship.Personality", false, loader);
        assertFalse(personality.isEnum(), jar + ": enum Personality should have reported constants without clinit");
        Method all = personality.getMethod("all");
        assertTrue(java.lang.reflect.Modifier.isStatic(all.getModifiers())
                && Collection.class.isAssignableFrom(all.getReturnType()),
                jar + ": Personality#all() must be static returning Collection");
        long declared = Arrays.stream(personality.getDeclaredFields())
                .filter(f -> java.lang.reflect.Modifier.isStatic(f.getModifiers()) && f.getType() == personality)
                .count();
        assertTrue(declared >= 10, jar + ": Personality declares too few built-in constants: " + declared);
        assertNotNull(personality.getDeclaredField("FRIENDLY"), jar + ": Personality.FRIENDLY missing");
        assertNotNull(personality.getDeclaredField("UNASSIGNED"), jar + ": Personality.UNASSIGNED missing");
        return "personalities(registry-shape:" + (declared - 1) + ")";
    }

    private static Method findMethodAny(Class<?> owner, List<String> names, Class<?>... params) {
        for (String candidate : names) {
            try {
                return owner.getDeclaredMethod(candidate, params);
            } catch (NoSuchMethodException ignored) {
                // try next mapping
            }
        }
        return null;
    }

    private static String destinyHookReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> sim = Class.forName(root + ".server.ServerInteractionManager", false, loader);
        Class<?> serverPlayer = Class.forName("net.minecraft.server.level.ServerPlayer", false, loader);
        Class<?> player = Class.forName("net.minecraft.world.entity.player.Player", false, loader);
        assertNotNull(sim.getDeclaredMethod("launchDestiny", serverPlayer),
                jar + ": ServerInteractionManager#launchDestiny(ServerPlayer)");

        Class<?> msg = Class.forName(root + ".network.c2s.DestinyMessage", false, loader);
        Method handler;
        try {
            handler = msg.getDeclaredMethod("receive", serverPlayer);
        } catch (NoSuchMethodException forgeAbsent) {
            handler = msg.getDeclaredMethod("handle", player);
        }
        assertNotNull(handler, jar + ": DestinyMessage handler");

        Class<?> screen = Class.forName(root + ".client.gui.DestinyScreen", false, loader);
        assertNotNull(screen.getDeclaredMethod("setPage", String.class),
                jar + ": DestinyScreen#setPage(String)");
        assertNotNull(screen.getDeclaredMethod("shouldDrawEntity"),
                jar + ": DestinyScreen#shouldDrawEntity()");
        Class<?> guiGraphics = Class.forName("net.minecraft.client.gui.GuiGraphics", false, loader);
        assertNotNull(findMethodAny(screen, List.of("render", "m_88315_"),
                        guiGraphics, int.class, int.class, float.class),
                jar + ": DestinyScreen#render(GuiGraphics, int, int, float)");
        assertNotNull(findMethodAny(screen, List.of("isPauseScreen", "m_7043_")),
                jar + ": DestinyScreen#isPauseScreen()");
        assertNotNull(screen.getDeclaredField("allowTeleportation"),
                jar + ": DestinyScreen#allowTeleportation");
        boolean hasSelectStory = Arrays.stream(screen.getDeclaredMethods())
                .anyMatch(m -> "selectStory".equals(m.getName()) && m.getParameterCount() == 1);
        assertTrue(hasSelectStory, jar + ": DestinyScreen#selectStory(...) missing");
        Class<?> editorScreen = Class.forName(root + ".client.gui.VillagerEditorScreen", false, loader);
        assertNotNull(editorScreen.getDeclaredField("page"),
                jar + ": VillagerEditorScreen#page");

        Class<?> psd = Class.forName(root + ".server.world.data.PlayerSaveData", false, loader);
        assertNotNull(psd.getMethod("isEntityDataSet"), jar + ": PlayerSaveData#isEntityDataSet");
        return "destiny(" + handler.getName() + ")";
    }

    /**
     * The members {@code McaBinding.rollbackSpawn} reflects on a family-tree node at call time. They
     * are not bound up front, so nothing else would notice a rename: {@code father} and
     * {@code mother} missing would silently skip the generated-parent cleanup. The rollback tolerates a
     * missing {@code probablyGenerated} (it then removes only the proxy's own node), so that one is
     * reported rather than required.
     */
    private static String familyNodeReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> tree = Class.forName(root + ".server.world.data.FamilyTree", false, loader);
        Method lookup = tree.getMethod("getOrEmpty", java.util.UUID.class);
        Type returned = lookup.getGenericReturnType();
        assertTrue(returned instanceof ParameterizedType, jar + ": FamilyTree#getOrEmpty is not a generic Optional");
        Type node = ((ParameterizedType) returned).getActualTypeArguments()[0];
        assertTrue(node instanceof Class<?>, jar + ": FamilyTree#getOrEmpty names no concrete node type");
        Class<?> nodeClass = (Class<?>) node;
        for (String accessor : List.of("father", "mother", "children")) {
            assertNotNull(nodeClass.getMethod(accessor), jar + ": " + nodeClass.getName() + "#" + accessor);
        }
        boolean generated;
        try {
            nodeClass.getMethod("probablyGenerated");
            generated = true;
        } catch (NoSuchMethodException absent) {
            generated = false;
        }
        return "family node " + nodeClass.getSimpleName() + (generated
                ? " (generated parents are cleaned up on rollback)"
                : " (no probablyGenerated: rollback removes the proxy's own node only)");
    }

    /**
     * The editor-save hook's target, as the hook contract names it: MCA's editor save request with the
     * method the hook brackets -- {@code receive(ServerPlayer)} on the Forge builds, the payload's
     * {@code handleServer(ServerPlayer)} on NeoForge -- and the members {@code McaBinding.editorRequest}
     * reads at call time: the command, the target UUID and the payload tag.
     */
    private static String editorHookReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> request = Class.forName(root + ".network.c2s.VillagerEditorSyncRequest", false, loader);
        Class<?> player = Class.forName("net.minecraft.server.level.ServerPlayer", false, loader);
        Method bracketed;
        try {
            bracketed = request.getDeclaredMethod("receive", player);
        } catch (NoSuchMethodException forgeShapeAbsent) {
            bracketed = request.getDeclaredMethod("handleServer", player);
        }
        assertEquals(void.class, bracketed.getReturnType(), jar + ": the hooked save method changed shape");
        for (String member : List.of("command", "uuid")) {
            boolean accessor = Arrays.stream(request.getMethods()).anyMatch(m -> m.getName().equals(member)
                    && m.getParameterCount() == 0);
            boolean field = Arrays.stream(request.getDeclaredFields()).anyMatch(f -> f.getName().equals(member));
            assertTrue(accessor || field, jar + ": VillagerEditorSyncRequest has no '" + member + "'");
        }
        boolean data = Arrays.stream(request.getMethods()).anyMatch(m -> (m.getName().equals("getData")
                || m.getName().equals("data")) && m.getParameterCount() == 0
                && m.getReturnType().getName().equals("net.minecraft.nbt.CompoundTag"));
        assertTrue(data, jar + ": VillagerEditorSyncRequest has no payload accessor");
        return "editor hook target " + bracketed.getName() + "(ServerPlayer)";
    }

    /**
     * The dialogue-answers hook's target, as its contract names it: {@code Question#getValidAnswers(ServerPlayer,
     * VillagerEntityMCA)} returning a {@code List}, whose villager parameter extends vanilla's {@code Villager}
     * (the hook takes it as one, through {@code @Coerce}); and the answer this mod admits for a visiting
     * trader, MCA's own {@code stay} on its main menu, still there and still reserved for its adventurers.
     */
    private static String answersHookReport(URLClassLoader loader, String root, String jar) throws Exception {
        Class<?> dialogues = Class.forName(root + ".resources.Dialogues", false, loader);
        Class<?> question = Class.forName(root + ".resources.data.dialogue.Question", false, loader);
        Class<?> answerClass = Class.forName(root + ".resources.data.dialogue.Answer", false, loader);
        Class<?> player = Class.forName("net.minecraft.server.level.ServerPlayer", false, loader);
        Class<?> villager = Class.forName(root + ".entity.VillagerEntityMCA", false, loader);
        Method answers = question.getDeclaredMethod("getValidAnswers", player, villager);
        assertEquals(List.class, answers.getReturnType(), jar + ": getValidAnswers changed shape");
        Method select = dialogues.getDeclaredMethod("selectAnswer", villager, player, String.class, String.class);
        assertEquals(void.class, select.getReturnType(), jar + ": Dialogues#selectAnswer changed shape");
        Method constraintCheck = answerClass.getDeclaredMethod("isValidForConstraint", java.util.Set.class);
        assertEquals(boolean.class, constraintCheck.getReturnType(), jar + ": Answer#isValidForConstraint changed shape");
        assertTrue(Class.forName("net.minecraft.world.entity.npc.Villager", false, loader).isAssignableFrom(villager),
                jar + ": MCA's villager no longer extends Villager, so the hook's @Coerce would not bind");
        // findResource: this jar's own file; the parent loader carries the development MCA's.
        URL dialogue = loader.findResource("data/mca/dialogues/main.json");
        assertNotNull(dialogue, jar + ": MCA's main dialogue is missing");
        try (var stream = dialogue.openStream()) {
            var main = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            boolean stay = false;
            for (var element : main.getAsJsonArray("answers")) {
                var answer = element.getAsJsonObject();
                if ("stay".equals(answer.get("name").getAsString())) {
                    stay = "adventurer".equals(answer.has("constraints") ? answer.get("constraints").getAsString() : "")
                            && answer.toString().contains("stay_in_village");
                }
            }
            assertTrue(stay, jar + ": MCA's main menu no longer has its adventurer-only \"stay\" answer with the "
                    + "stay_in_village command, which a visiting trader is offered");
        }
        return "answers hook target getValidAnswers(ServerPlayer, " + villager.getSimpleName() + ")";
    }

    /**
     * The person's hurt hook's target, as its contract names it: MCA's villager declares its own
     * {@code hurt(DamageSource, float)} returning a boolean -- under its SRG name on the Forge builds, which ship
     * SRG names for the Minecraft methods they override, and its official name on NeoForge.
     */
    private static String hurtHookReport(ClassLoader loader, String root, String jar) throws Exception {
        Class<?> villager = Class.forName(root + ".entity.VillagerEntityMCA", false, loader);
        Class<?> source = Class.forName("net.minecraft.world.damagesource.DamageSource", false, loader);
        Method hurt = null;
        for (String name : List.of("hurt", "m_6469_")) {
            try {
                hurt = villager.getDeclaredMethod(name, source, float.class);
                break;
            } catch (NoSuchMethodException absent) {
                // the other name
            }
        }
        assertNotNull(hurt, jar + ": VillagerEntityMCA no longer overrides hurt(DamageSource, float), "
                + "so the person's hurt hook would not land");
        assertEquals(boolean.class, hurt.getReturnType(), jar + ": VillagerEntityMCA#hurt changed shape");
        return "hurt hook target " + hurt.getName() + "(DamageSource, float)";
    }

    /**
     * The trader-standing hook's target, as its contract names it: MCA's static
     * {@code Constraint#allMatching(VillagerLike, ServerPlayer)} returning a {@code Set}, the only method of that
     * name; and MCA's Trade button, which still asks for the {@code trader} constraint that hook admits.
     */
    private static String traderConstraintHookReport(URLClassLoader loader, String root, String jar) throws Exception {
        Class<?> constraint = Class.forName(root + ".entity.interaction.Constraint", false, loader);
        Class<?> villagerLike = Class.forName(root + ".entity.VillagerLike", false, loader);
        Class<?> player = Class.forName("net.minecraft.server.level.ServerPlayer", false, loader);
        Method matching = constraint.getDeclaredMethod("allMatching", villagerLike, player);
        assertTrue(java.lang.reflect.Modifier.isStatic(matching.getModifiers()), jar + ": Constraint#allMatching is no longer static");
        assertEquals(java.util.Set.class, matching.getReturnType(), jar + ": Constraint#allMatching changed shape");
        assertEquals(1, java.util.Arrays.stream(constraint.getDeclaredMethods())
                .filter(method -> method.getName().equals("allMatching")).count(),
                jar + ": Constraint has another allMatching, which the hook's name-only selector would also enter");
        URL gui = loader.findResource("assets/mca/api/gui/main.json");
        assertNotNull(gui, jar + ": MCA's main screen definition is missing");
        try (var stream = gui.openStream()) {
            boolean trade = false;
            for (var element : com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(stream,
                    java.nio.charset.StandardCharsets.UTF_8)).getAsJsonArray()) {
                var button = element.getAsJsonObject();
                if ("gui.button.trade".equals(button.get("identifier").getAsString())) {
                    trade = button.has("constraints") && List.of(button.get("constraints").getAsString().split(","))
                            .contains("trader");
                }
            }
            assertTrue(trade, jar + ": MCA's Trade button no longer asks for the trader constraint the hook admits");
        }
        Class<?> interactScreen = Class.forName(root + ".client.gui.InteractScreen", false, loader);
        assertNotNull(interactScreen.getDeclaredField("villager"),
                jar + ": InteractScreen#villager is missing, so role button labels cannot resolve the person");
        return "trader hook target allMatching(" + villagerLike.getSimpleName() + ", ServerPlayer)";
    }

    /**
     * The test classpath deliberately carries a development MCA, and a {@link URLClassLoader} asks
     * its parent first, so this parent refuses every MCA root: the jar under test is then the only
     * place an MCA class can come from, while Minecraft still resolves through the parent.
     */
    private static final class McaHidingLoader extends ClassLoader {
        private McaHidingLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            for (String root : MCA_ROOTS) {
                if (name.startsWith(root)) {
                    throw new ClassNotFoundException(name + " is hidden from the probe parent loader");
                }
            }
            return super.loadClass(name, resolve);
        }
    }

    private static List<Path> probeJars() {
        List<Path> jars = new ArrayList<>();
        for (String entry : System.getProperty(JARS_PROPERTY, "").split(File.pathSeparator)) {
            if (!entry.isBlank()) {
                Path path = Paths.get(entry.trim());
                if (Files.isRegularFile(path)) {
                    jars.add(path);
                }
            }
        }
        return jars;
    }
}
