package dev.otectus.mcamobcompat.hook;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * An injection that found nothing must never pass for support: a hook is armed only when the plugin
 * counted its handlers' call sites in the transformed class, every handler it needs at least once.
 */
class HookPluginTest {

    /**
     * Before as well as after: where the unit tests run inside the game's transforming class loader (NeoForge),
     * a real MCA class loaded during start-up records its real injections before the first test.
     */
    @BeforeEach
    @AfterEach
    void forget() {
        Hooks.resetForTest();
    }

    /** A target class as Mixin leaves it: its own method, now calling the merged handlers. */
    private static ClassNode transformed(String owner, String... handlers) {
        ClassNode node = new ClassNode();
        node.name = owner;
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, "receive", "()V", null, null);
        for (String handler : handlers) {
            method.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, owner, "handler$zza000$" + handler, "()V", false));
        }
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        node.methods.add(method);
        return node;
    }

    @Test
    void handlersAreCountedOnlyWhereTheyLanded() {
        Map<String, Integer> counts = HookPlugin.countHandlers(transformed("a/Target",
                "mcamobcompat$editorHead", "mcamobcompat$editorReturn", "mcamobcompat$editorReturn", "other$handler"));
        assertEquals(1, counts.get("mcamobcompat$editorHead"));
        assertEquals(2, counts.get("mcamobcompat$editorReturn"));
        assertEquals(2, counts.size(), "A foreign handler was counted as this mod's.");
    }

    @Test
    void aHookIsArmedOnlyWithEveryHandlerItNeeds() {
        assertFalse(Hooks.armed(Hooks.MCA_EDITOR_SAVE), "Nothing has landed yet.");
        Hooks.recordInjections("mcamobcompat$editorHead", "a.Target", 1);
        assertFalse(Hooks.armed(Hooks.MCA_EDITOR_SAVE), "The head alone would apply saves it could not finish.");
        Hooks.recordInjections("mcamobcompat$editorReturn", "a.Target", 1);
        assertTrue(Hooks.armed(Hooks.MCA_EDITOR_SAVE));
        assertFalse(Hooks.armed(Hooks.RECRUITS_HIRE_FROM_VILLAGER), "One hook armed another.");
    }

    @Test
    void zeroCallSitesNeverArm() {
        Hooks.recordInjections("mcamobcompat$hireFromVillager", "b.Target", 0);
        assertFalse(Hooks.armed(Hooks.RECRUITS_HIRE_FROM_VILLAGER));
    }

    @Test
    void anAbsentTargetIsSkippedOnlyWhenTheOwnerSaysSo() {
        assertTrue(HookPlugin.applies(null), "An undecidable target must apply, as without the plugin.");
        assertTrue(HookPlugin.applies(Boolean.TRUE));
        assertFalse(HookPlugin.applies(Boolean.FALSE));
    }

    @Test
    void theDialogueHookIsArmedOnlyWithBothRequestsCovered() {
        Hooks.recordInjections("mcamobcompat$dialogue", "a.InteractionDialogueMessage", 1);
        assertFalse(Hooks.armed(Hooks.MCA_DIALOGUE), "One of MCA's two dialogue requests would go unchecked.");
        Hooks.recordInjections("mcamobcompat$dialogue", "a.InteractionDialogueInitMessage", 1);
        assertTrue(Hooks.armed(Hooks.MCA_DIALOGUE));
    }

    @Test
    void theAnswersHookIsItsOwnAndArmedByTheQuestionAlone() {
        Hooks.recordInjections("mcamobcompat$dialogue", "a.InteractionDialogueMessage", 1);
        Hooks.recordInjections("mcamobcompat$dialogue", "a.InteractionDialogueInitMessage", 1);
        assertFalse(Hooks.armed(Hooks.MCA_DIALOGUE_ANSWERS), "The requests' hook says nothing about MCA's answer list.");
        Hooks.recordInjections("mcamobcompat$answers", "a.Question", 1);
        assertTrue(Hooks.armed(Hooks.MCA_DIALOGUE_ANSWERS));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_DIALOGUE_ANSWERS)),
                "Every hook's contract is in the report.");
    }

    @Test
    void modelAnimationAndCombatTaskHooksArmOnlyWhenAllHandlersLand() {
        Hooks.recordInjections("mcamobcompat$postSuperSetupAnim", "a.VillagerEntityBaseModelMCA", 1);
        Hooks.recordInjections("mcamobcompat$postSetupAnim", "a.VillagerEntityBaseModelMCA", 1);
        Hooks.recordInjections("mcamobcompat$copyPropertiesHead", "a.VillagerEntityBaseModelMCA", 1);
        Hooks.recordInjections("mcamobcompat$copyPropertiesTail", "a.VillagerEntityBaseModelMCA", 1);
        assertFalse(Hooks.armed(Hooks.MCA_MODEL_ANIMATION), "Missing postPrepareMobModel must keep hook unarmed.");
        Hooks.recordInjections("mcamobcompat$postPrepareMobModel", "a.VillagerEntityBaseModelMCA", 1);
        assertTrue(Hooks.armed(Hooks.MCA_MODEL_ANIMATION));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_MODEL_ANIMATION)));

        // MCA 7.8.1+ splits setupAnim/prepareMobModel (VillagerPlayerModel) and copyFrom (VillagerOverlayModel).
        Hooks.resetForTest();
        Map<String, Integer> playerCounts = HookPlugin.countHandlers(transformed("a/VillagerPlayerModel",
                "mcamobcompat$postPrepareMobModel", "mcamobcompat$postSuperSetupAnim", "mcamobcompat$postSetupAnim"));
        Map<String, Integer> overlayCounts = HookPlugin.countHandlers(transformed("a/VillagerOverlayModel",
                "mcamobcompat$copyPropertiesHeadOverlay", "mcamobcompat$copyPropertiesTailOverlay"));
        playerCounts.forEach((h, c) -> Hooks.recordInjections(h, "a.VillagerPlayerModel", c));
        assertFalse(Hooks.armed(Hooks.MCA_MODEL_ANIMATION), "Overlay copyFrom handlers must also land.");
        overlayCounts.forEach((h, c) -> Hooks.recordInjections(h, "a.VillagerOverlayModel", c));
        assertTrue(Hooks.armed(Hooks.MCA_MODEL_ANIMATION));

        Hooks.recordInjections("mcamobcompat$bmcWithinRange", "a.ExtendedMeleeAttackTask", 1);
        assertFalse(Hooks.armed(Hooks.MCA_COMBAT_TASK), "Missing bmcStart must keep hook unarmed.");
        Hooks.recordInjections("mcamobcompat$bmcStart", "a.ExtendedMeleeAttackTask", 1);
        assertTrue(Hooks.armed(Hooks.MCA_COMBAT_TASK));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_COMBAT_TASK)));
    }

    @Test
    void modelAnimationGatingSkipsLegacyModelsWhenVillagerPlayerModelExists() {
        assertFalse(HookPlugin.shouldApplyModelAnimationTarget(
                "pkg.VillagerEntityBaseModelMCA", Boolean.TRUE, Boolean.TRUE));
        assertFalse(HookPlugin.shouldApplyModelAnimationTarget(
                "pkg.VillagerEntityModelMCA", Boolean.TRUE, Boolean.TRUE));
        assertTrue(HookPlugin.shouldApplyModelAnimationTarget(
                "pkg.VillagerPlayerModel", Boolean.TRUE, Boolean.TRUE));
        assertTrue(HookPlugin.shouldApplyModelAnimationTarget(
                "pkg.VillagerOverlayModel", Boolean.TRUE, Boolean.TRUE));
        assertTrue(HookPlugin.shouldApplyModelAnimationTarget(
                "pkg.VillagerEntityBaseModelMCA", Boolean.TRUE, Boolean.FALSE));
        assertFalse(HookPlugin.shouldApplyModelAnimationTarget(
                "pkg.VillagerPlayerModel", Boolean.FALSE, Boolean.FALSE));
    }

    @Test
    void securityGateMixinsDeclarePriority1200() throws Exception {
        Path classesDir = Paths.get(System.getProperty("mcamobcompat.projectDir", "."),
                "build", "classes", "java", "main");
        for (String mixin : List.of("McaDialogueHook.class", "McaCommandHook.class")) {
            Path classFile = classesDir.resolve("dev/otectus/mcamobcompat/hook/mixin/" + mixin);
            assertTrue(Files.isRegularFile(classFile), "Expected compiled mixin class at " + classFile);
            ClassNode node = new ClassNode();
            new ClassReader(Files.readAllBytes(classFile)).accept(node, ClassReader.SKIP_CODE);
            Integer priority = null;
            if (node.invisibleAnnotations != null) {
                for (AnnotationNode ann : node.invisibleAnnotations) {
                    if ("Lorg/spongepowered/asm/mixin/Mixin;".equals(ann.desc) && ann.values != null) {
                        for (int i = 0; i + 1 < ann.values.size(); i += 2) {
                            if ("priority".equals(ann.values.get(i))) {
                                priority = (Integer) ann.values.get(i + 1);
                            }
                        }
                    }
                }
            }
            assertEquals(1200, priority, mixin + " must declare @Mixin(priority = 1200) so server security gates "
                    + "execute first at @At(\"HEAD\") ahead of lower-priority sibling add-on mixins.");
        }
    }

    @Test
    void thePersonsHurtHookIsItsOwnAndArmedByItsOneHandler() {
        assertFalse(Hooks.armed(Hooks.MCA_PROXY_HURT), "Nothing has landed yet.");
        Hooks.recordInjections("mcamobcompat$command", "a.VillagerCommandHandler", 1);
        assertFalse(Hooks.armed(Hooks.MCA_PROXY_HURT), "The command hook says nothing about a person's hurt.");
        Hooks.recordInjections("mcamobcompat$proxyHurt", "a.VillagerEntityMCA", 1);
        assertTrue(Hooks.armed(Hooks.MCA_PROXY_HURT));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_PROXY_HURT)));
    }

    @Test
    void theTraderStandingHookIsItsOwnAndArmedByItsOneHandler() {
        assertFalse(Hooks.armed(Hooks.MCA_TRADER_CONSTRAINT), "Nothing has landed yet.");
        Hooks.recordInjections("mcamobcompat$answers", "a.Question", 1);
        assertFalse(Hooks.armed(Hooks.MCA_TRADER_CONSTRAINT), "The answers hook says nothing about MCA's constraints.");
        Hooks.recordInjections("mcamobcompat$traderConstraint", "a.Constraint", 1);
        assertTrue(Hooks.armed(Hooks.MCA_TRADER_CONSTRAINT));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_TRADER_CONSTRAINT)));
    }

    @Test
    void theOtherButtonHookIsItsOwnAndArmedByItsOneHandler() {
        assertFalse(Hooks.armed(Hooks.MCA_OTHER_BUTTON), "Nothing has landed yet.");
        Hooks.recordInjections("mcamobcompat$traderConstraint", "a.Constraint", 1);
        assertFalse(Hooks.armed(Hooks.MCA_OTHER_BUTTON), "The trader hook says nothing about MCA's layouts.");
        Hooks.recordInjections("mcamobcompat$otherButton", "a.MCAScreens", 1);
        assertTrue(Hooks.armed(Hooks.MCA_OTHER_BUTTON));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_OTHER_BUTTON)));
    }

    @Test
    void theEntityRenderHookIsItsOwnAndArmedByItsOneHandler() {
        assertFalse(Hooks.armed(Hooks.ENTITY_RENDER), "Nothing has landed yet.");
        Hooks.recordInjections("mcamobcompat$proxyHurt", "a.VillagerEntityMCA", 1);
        assertFalse(Hooks.armed(Hooks.ENTITY_RENDER), "The hurt hook says nothing about EntityRenderDispatcher.");
        Hooks.recordInjections("mcamobcompat$renderNonLivingMob",
                "net.minecraft.client.renderer.entity.EntityRenderDispatcher", 1);
        assertTrue(Hooks.armed(Hooks.ENTITY_RENDER));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.ENTITY_RENDER)));
        assertTrue(Hooks.describe().stream().anyMatch(line -> line.startsWith(Hooks.ENTITY_RENDER + ": armed")));
    }

    @Test
    void theLivingProxyPickableHookIsItsOwnAndArmedByItsOneHandler() {
        assertFalse(Hooks.armed(Hooks.LIVING_PROXY_PICKABLE), "Nothing has landed yet.");
        Hooks.recordInjections("mcamobcompat$entityPlaySound", "net.minecraft.world.entity.Entity", 1);
        assertFalse(Hooks.armed(Hooks.LIVING_PROXY_PICKABLE), "The sound hook says nothing about LivingEntity#isPickable.");
        Hooks.recordInjections("mcamobcompat$livingProxyPickable", "net.minecraft.world.entity.LivingEntity", 1);
        assertTrue(Hooks.armed(Hooks.LIVING_PROXY_PICKABLE));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.LIVING_PROXY_PICKABLE)));
        assertTrue(Hooks.describe().stream().anyMatch(line -> line.startsWith(Hooks.LIVING_PROXY_PICKABLE + ": armed")));
    }

    @Test
    void destinyAndAmbushHooksArmOnlyWhenAllHandlersLand() {
        assertFalse(Hooks.armed(Hooks.MCA_DESTINY_SERVER));
        Hooks.recordInjections("mcamobcompat$destinyLaunchHead", "a.ServerInteractionManager", 1);
        Hooks.recordInjections("mcamobcompat$destinyLaunchTail", "a.ServerInteractionManager", 1);
        assertFalse(Hooks.armed(Hooks.MCA_DESTINY_SERVER), "Missing destinyMessage must keep server hook unarmed.");
        Hooks.recordInjections("mcamobcompat$destinyMessage", "a.DestinyMessage", 1);
        assertTrue(Hooks.armed(Hooks.MCA_DESTINY_SERVER));

        assertFalse(Hooks.armed(Hooks.MCA_DESTINY_CLIENT));
        Hooks.recordInjections("mcamobcompat$destinySetPage", "a.DestinyScreen", 1);
        Hooks.recordInjections("mcamobcompat$destinyRender", "a.DestinyScreen", 1);
        Hooks.recordInjections("mcamobcompat$destinyShouldDrawEntity", "a.DestinyScreen", 1);
        assertFalse(Hooks.armed(Hooks.MCA_DESTINY_CLIENT),
                "Missing destinyIsPauseScreen must keep client hook unarmed (prevents single-player search stall).");
        Hooks.recordInjections("mcamobcompat$destinyIsPauseScreen", "a.DestinyScreen", 1);
        assertTrue(Hooks.armed(Hooks.MCA_DESTINY_CLIENT));

        assertFalse(Hooks.armed(Hooks.AMBUSH_INVASION_FILTER));
        Hooks.recordInjections("mcamobcompat$ambushInvasionResident", "com.tiyunsol.ambush.AmbushInvasionState", 1);
        assertTrue(Hooks.armed(Hooks.AMBUSH_INVASION_FILTER));
    }

    @Test
    void mobAttentionAndInteractionCloseHooksArmCorrectly() {
        assertFalse(Hooks.armed(Hooks.MOB_ATTENTION));
        // Mojmap handler names.
        Map<String, Integer> mojmapCounts = HookPlugin.countHandlers(transformed("net/minecraft/world/entity/Mob",
                "mcamobcompat$mobAttentionBefore", "mcamobcompat$mobAttentionAfter"));
        assertEquals(1, mojmapCounts.get("mcamobcompat$mobAttentionBefore"));
        assertEquals(1, mojmapCounts.get("mcamobcompat$mobAttentionAfter"));
        Hooks.recordInjections("mcamobcompat$mobAttentionBefore", "net.minecraft.world.entity.Mob", 1);
        assertFalse(Hooks.armed(Hooks.MOB_ATTENTION), "Missing after-controls hook must keep MOB_ATTENTION unarmed.");
        Hooks.recordInjections("mcamobcompat$mobAttentionAfter", "net.minecraft.world.entity.Mob", 1);
        assertTrue(Hooks.armed(Hooks.MOB_ATTENTION));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MOB_ATTENTION)));

        // Forge SRG suffixed handler names must also match via substring counting.
        Hooks.resetForTest();
        Map<String, Integer> srgCounts = HookPlugin.countHandlers(transformed("net/minecraft/world/entity/Mob",
                "mcamobcompat$mobAttentionBeforeSrg", "mcamobcompat$mobAttentionAfterSrg"));
        assertEquals(1, srgCounts.get("mcamobcompat$mobAttentionBefore"));
        assertEquals(1, srgCounts.get("mcamobcompat$mobAttentionAfter"));
        srgCounts.forEach((h, c) -> Hooks.recordInjections(h, "net.minecraft.world.entity.Mob", c));
        assertTrue(Hooks.armed(Hooks.MOB_ATTENTION));

        assertFalse(Hooks.armed(Hooks.MCA_INTERACTION_CLOSE));
        Hooks.recordInjections("mcamobcompat$interactionClose", "a.InteractionCloseRequest", 1);
        assertTrue(Hooks.armed(Hooks.MCA_INTERACTION_CLOSE));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_INTERACTION_CLOSE)));
    }

}
