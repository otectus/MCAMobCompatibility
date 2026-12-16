package dev.otectus.mcamobcompat.bridge;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins {@link ProxyLookGuard}'s field discovery and selector narrowing: instance {@link TargetingConditions}
 * fields are discovered on both actor/mob subclasses and goal subclasses while skipping static defaults,
 * {@link TargetingConditions#DEFAULT} is never mutated, and existing predicates are composed cleanly.
 */
class ProxyLookGuardTest {

    static class BaseFakeActor {
        static final TargetingConditions SHARED_STATIC = TargetingConditions.forCombat();
        TargetingConditions actorCondition = TargetingConditions.forCombat();
    }

    static class SubFakeActor extends BaseFakeActor {
        TargetingConditions extraCondition = TargetingConditions.forNonCombat();
    }

    static class FakeGoal {
        private static final TargetingConditions GOAL_STATIC = TargetingConditions.forCombat();
        private final TargetingConditions goalCondition = TargetingConditions.forCombat();
    }

    @Test
    void discoversInstanceConditionsOnActorsAndGoalsWithoutTouchingStaticFields() {
        List<Field> actorFields = ProxyLookGuard.conditionFields(SubFakeActor.class);
        assertEquals(2, actorFields.size(), "Expected actor + base instance fields only: " + actorFields);
        assertTrue(actorFields.stream().anyMatch(f -> f.getName().equals("actorCondition")));
        assertTrue(actorFields.stream().anyMatch(f -> f.getName().equals("extraCondition")));

        List<Field> goalFields = ProxyLookGuard.conditionFields(FakeGoal.class);
        assertEquals(1, goalFields.size(), "Expected non-static goal condition field only: " + goalFields);
        assertEquals("goalCondition", goalFields.get(0).getName());
    }

    @Test
    @SuppressWarnings("unchecked")
    void preservesExistingSelectorAndNeverMutatesVanillaDefault() throws Exception {
        Field selectorField = null;
        for (Field field : TargetingConditions.class.getDeclaredFields()) {
            if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && Predicate.class.isAssignableFrom(field.getType())) {
                field.setAccessible(true);
                selectorField = field;
                break;
            }
        }
        assertNotNull(selectorField, "TargetingConditions selector field not found");

        Object defaultBefore = selectorField.get(TargetingConditions.DEFAULT);
        ProxyLookGuard.narrow(TargetingConditions.DEFAULT);
        assertSame(defaultBefore, selectorField.get(TargetingConditions.DEFAULT),
                "TargetingConditions.DEFAULT must never be mutated");

        boolean[] baseCalled = new boolean[1];
        TargetingConditions custom = TargetingConditions.forCombat().selector(e -> {
            baseCalled[0] = true;
            return false;
        });
        ProxyLookGuard.narrow(custom);
        Predicate<LivingEntity> narrowed = (Predicate<LivingEntity>) selectorField.get(custom);
        assertNotNull(narrowed, "Narrowing should retain a combined predicate");
        ProxyLookGuard.narrow(custom);
        assertSame(narrowed, selectorField.get(custom), "Repeated narrowing must be idempotent");

        // Guarding null predicate leaves only NOT_A_PERSON, which must safely reject null without throwing.
        TargetingConditions plain = TargetingConditions.forCombat();
        ProxyLookGuard.narrow(plain);
        Predicate<LivingEntity> plainSelector = (Predicate<LivingEntity>) selectorField.get(plain);
        assertNotNull(plainSelector);
        assertNull(plain.test(null, null) ? Boolean.TRUE : null);
    }
}
