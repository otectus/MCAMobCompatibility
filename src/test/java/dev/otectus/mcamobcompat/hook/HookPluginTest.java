package dev.otectus.mcamobcompat.hook;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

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
        assertFalse(Hooks.armed(Hooks.MCA_MODEL_ANIMATION), "Missing copyPropertiesTail must keep hook unarmed.");
        Hooks.recordInjections("mcamobcompat$copyPropertiesTail", "a.VillagerEntityBaseModelMCA", 1);
        assertTrue(Hooks.armed(Hooks.MCA_MODEL_ANIMATION));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_MODEL_ANIMATION)));

        Hooks.recordInjections("mcamobcompat$bmcWithinRange", "a.ExtendedMeleeAttackTask", 1);
        assertFalse(Hooks.armed(Hooks.MCA_COMBAT_TASK), "Missing bmcStart must keep hook unarmed.");
        Hooks.recordInjections("mcamobcompat$bmcStart", "a.ExtendedMeleeAttackTask", 1);
        assertTrue(Hooks.armed(Hooks.MCA_COMBAT_TASK));
        assertTrue(Hooks.CONTRACTS.stream().anyMatch(contract -> contract.id().equals(Hooks.MCA_COMBAT_TASK)));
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

}
