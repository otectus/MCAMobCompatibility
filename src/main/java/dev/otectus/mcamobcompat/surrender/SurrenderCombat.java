package dev.otectus.mcamobcompat.surrender;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import dev.otectus.mcamobcompat.util.ItemStacks;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.PatrollingMonster;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Combat interruption, Brain aggression clearing, raid/patrol exit, and bounded defender
 * disengagement for surrendered actors.
 */
public final class SurrenderCombat {

    private static final Field SPELL_TICKS_FIELD = resolveSpellTicksField();
    private static final Method SET_CASTING_SPELL_METHOD = resolveSetCastingSpellMethod();
    private static final Object SPELL_NONE_CONSTANT = resolveNoneSpellConstant();
    private static final Method SET_PATROLLING_METHOD = resolveSetPatrollingMethod();
    private static final Field PATROLLING_FIELD = resolvePatrollingField();
    private static final Field WITCH_USING_TIME_FIELD = resolveWitchUsingTimeField();
    private static final MemoryModuleType<?> MCA_GUARD_ENEMY =
            BuiltInRegistries.MEMORY_MODULE_TYPE.getOptional(McaMobCompat.location(ModIds.MCA, "nearest_guard_enemy"))
                    .orElse(null);

    private record ExternalCasterInterrupt(Method cancelCast, Method getMagicData, Method resetMagicState) {
        static final ExternalCasterInterrupt NONE = new ExternalCasterInterrupt(null, null, null);
    }

    private static final Map<Class<?>, ExternalCasterInterrupt> EXTERNAL_INTERRUPTS = new ConcurrentHashMap<>();

    private SurrenderCombat() {
    }

    /** Immediately stops active attacks, navigation, spellcasting, potion drinking, and combat memories. */
    public static void interruptActiveCombat(Mob actor) {
        if (actor == null || actor.level().isClientSide) {
            return;
        }
        actor.setTarget(null);
        actor.setLastHurtByMob(null);
        actor.setAggressive(false);
        actor.getNavigation().stop();
        actor.stopUsingItem();
        if (actor instanceof NeutralMob neutral) {
            neutral.stopBeingAngry();
        }
        if (actor instanceof CrossbowAttackMob crossbow) {
            crossbow.setChargingCrossbow(false);
        }
        if (actor instanceof SpellcasterIllager caster) {
            clearVanillaSpell(caster);
        }
        if (actor instanceof Witch witch && witch.isDrinkingPotion()) {
            clearWitchPotion(witch);
        }
        clearExternalCasting(actor);
        clearCombatMemories(actor);
        stopCombatGoals(actor);
    }

    /** Clears active vanilla spellcasting warmup/state cleanly via cached Mojmap/SRG handles. */
    public static void clearVanillaSpell(SpellcasterIllager caster) {
        if (SPELL_TICKS_FIELD != null) {
            try {
                SPELL_TICKS_FIELD.setInt(caster, 0);
            } catch (IllegalAccessException | RuntimeException ignored) {
            }
        }
        if (SET_CASTING_SPELL_METHOD != null && SPELL_NONE_CONSTANT != null) {
            try {
                SET_CASTING_SPELL_METHOD.invoke(caster, SPELL_NONE_CONSTANT);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
    }

    /** Stops an in-progress Witch potion drink and clears the drinking speed modifier. */
    public static void clearWitchPotion(Witch witch) {
        witch.setUsingItem(false);
        if (WITCH_USING_TIME_FIELD != null) {
            try {
                WITCH_USING_TIME_FIELD.setInt(witch, 0);
            } catch (IllegalAccessException | RuntimeException ignored) {
            }
        }
        ItemStack main = witch.getMainHandItem();
        if (main.getItem() instanceof PotionItem) {
            witch.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        }
        ItemStacks.clearWitchDrinkingModifier(witch);
    }

    private static void clearExternalCasting(Mob actor) {
        GoetyActorState.interruptCasting(actor);
        ExternalCasterInterrupt handles = EXTERNAL_INTERRUPTS.computeIfAbsent(actor.getClass(), cls -> {
            Method cancelCast = findZeroArgMethod(cls, "cancelCast");
            Method getMagicData = findZeroArgMethod(cls, "getMagicData");
            Method resetMagic = null;
            if (getMagicData != null && getMagicData.getReturnType() != void.class) {
                resetMagic = findZeroArgMethod(getMagicData.getReturnType(), "resetCastingState");
            }
            return (cancelCast == null && getMagicData == null)
                    ? ExternalCasterInterrupt.NONE
                    : new ExternalCasterInterrupt(cancelCast, getMagicData, resetMagic);
        });
        if (handles == ExternalCasterInterrupt.NONE) {
            return;
        }
        try {
            if (handles.cancelCast() != null) {
                handles.cancelCast().invoke(actor);
            }
            if (handles.getMagicData() != null && handles.resetMagicState() != null) {
                Object magicData = handles.getMagicData().invoke(actor);
                if (magicData != null) {
                    handles.resetMagicState().invoke(magicData);
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    /** Removes {@code actor} from any raid wave, leadership, and patrol duties without faking death. */
    public static void leaveRaidAndPatrol(Mob actor) {
        if (actor == null || actor.level().isClientSide) {
            return;
        }
        if (actor instanceof Raider raider) {
            Raid raid = raider.getCurrentRaid();
            if (raid != null) {
                int wave = raider.getWave();
                if (raid.getLeader(wave) == raider) {
                    raid.removeLeader(wave);
                }
                raid.removeFromRaid(raider, false);
            }
            raider.setCurrentRaid(null);
            raider.setCanJoinRaid(false);
            raider.setWave(0);
        }
        if (actor instanceof PatrollingMonster patroller) {
            // Both setPatrolTarget(null) AND setPatrolLeader(false) unconditionally set patrolling=true
            // in vanilla PatrollingMonster; clearPatrollingFlag MUST execute last.
            patroller.setPatrolTarget(null);
            patroller.setPatrolLeader(false);
            clearPatrollingFlag(patroller);
        }
        SurrenderState.markLeftRaid(actor);
    }

    /** Clears targets and aggression memories pointing at calm {@code surrendered} within {@code radius}. */
    public static void disengageDefenders(ServerLevel level, Mob surrendered, double radius) {
        if (level == null || surrendered == null || radius <= 0.0D) {
            return;
        }
        List<Mob> nearby = level.getEntitiesOfClass(Mob.class,
                surrendered.getBoundingBox().inflate(radius),
                other -> other != surrendered && other.isAlive());
        for (Mob other : nearby) {
            if (other.getTarget() == surrendered) {
                other.setTarget(null);
            }
            if (other.getLastHurtByMob() == surrendered) {
                other.setLastHurtByMob(null);
            }
            if (other instanceof NeutralMob neutral && surrendered.getUUID().equals(neutral.getPersistentAngerTarget())) {
                neutral.stopBeingAngry();
            }
            clearMemoryTargeting(other.getBrain(), surrendered);
        }
    }

    /** Clears all combat target / anger / walk memories inside {@code actor}'s Brain. */
    public static void clearCombatMemories(Mob actor) {
        Brain<?> brain = actor.getBrain();
        eraseIfPresent(brain, MemoryModuleType.ATTACK_TARGET);
        eraseIfPresent(brain, MemoryModuleType.HURT_BY);
        eraseIfPresent(brain, MemoryModuleType.HURT_BY_ENTITY);
        eraseIfPresent(brain, MemoryModuleType.NEAREST_ATTACKABLE);
        eraseIfPresent(brain, MemoryModuleType.WALK_TARGET);
        eraseIfPresent(brain, MemoryModuleType.ANGRY_AT);
        eraseIfPresent(brain, MemoryModuleType.UNIVERSAL_ANGER);
        if (MCA_GUARD_ENEMY != null) {
            eraseIfPresent(brain, MCA_GUARD_ENEMY);
        }
    }

    /** Clears memories inside {@code brain} if they currently point to {@code surrendered}. */
    public static void clearMemoryTargeting(Brain<?> brain, Mob surrendered) {
        if (brain == null || surrendered == null) {
            return;
        }
        eraseIfEqual(brain, MemoryModuleType.ATTACK_TARGET, surrendered);
        eraseIfEqual(brain, MemoryModuleType.HURT_BY_ENTITY, surrendered);
        eraseIfEqual(brain, MemoryModuleType.NEAREST_ATTACKABLE, surrendered);
        if (MCA_GUARD_ENEMY != null) {
            eraseIfEqual(brain, MCA_GUARD_ENEMY, surrendered);
        }
        if (brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)) {
            Optional<?> angryAt = brain.getMemoryInternal(MemoryModuleType.ANGRY_AT);
            if (angryAt != null && angryAt.isPresent() && surrendered.getUUID().equals(angryAt.get())) {
                brain.eraseMemory(MemoryModuleType.ANGRY_AT);
            }
        }
    }

    private static void eraseIfEqual(Brain<?> brain, MemoryModuleType<?> type, LivingEntity entity) {
        if (brain.hasMemoryValue(type)) {
            Optional<?> value = brain.getMemoryInternal(type);
            if (value != null && value.isPresent() && value.get() == entity) {
                brain.eraseMemory(type);
            }
        }
    }

    private static void eraseIfPresent(Brain<?> brain, MemoryModuleType<?> type) {
        if (brain != null && type != null && brain.hasMemoryValue(type)) {
            brain.eraseMemory(type);
        }
    }

    private static void stopCombatGoals(Mob actor) {
        for (WrappedGoal running : List.copyOf(actor.targetSelector.getAvailableGoals())) {
            if (running.isRunning()) {
                running.stop();
            }
        }
        for (WrappedGoal running : List.copyOf(actor.goalSelector.getAvailableGoals())) {
            Goal goal = running.getGoal();
            if (running.isRunning() && !(goal instanceof FloatGoal) && !(goal instanceof SurrenderCalmGoal)) {
                running.stop();
            }
        }
    }

    /** Reads {@code PatrollingMonster#patrolling} without widening vanilla visibility. */
    public static boolean isPatrollingFlag(PatrollingMonster patroller) {
        if (patroller == null || PATROLLING_FIELD == null) {
            return false;
        }
        try {
            return PATROLLING_FIELD.getBoolean(patroller);
        } catch (IllegalAccessException | RuntimeException ignored) {
            return false;
        }
    }

    private static void clearPatrollingFlag(PatrollingMonster patroller) {
        if (SET_PATROLLING_METHOD != null) {
            try {
                SET_PATROLLING_METHOD.invoke(patroller, false);
                return;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        if (PATROLLING_FIELD != null) {
            try {
                PATROLLING_FIELD.setBoolean(patroller, false);
            } catch (IllegalAccessException | RuntimeException ignored) {
            }
        }
    }

    private static Method findZeroArgMethod(Class<?> cls, String name) {
        try {
            Method m = cls.getMethod(name);
            m.setAccessible(true);
            return m;
        } catch (NoSuchMethodException | SecurityException ignored) {
            return null;
        }
    }

    private static Field resolveSpellTicksField() {
        for (String name : new String[]{"spellCastingTickCount", "f_33719_"}) {
            try {
                Field f = SpellcasterIllager.class.getDeclaredField(name);
                if (f.getType() == int.class) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (NoSuchFieldException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static Method resolveSetCastingSpellMethod() {
        for (Method m : SpellcasterIllager.class.getMethods()) {
            if (("setIsCastingSpell".equals(m.getName()) || "m_33727_".equals(m.getName()))
                    && m.getParameterCount() == 1) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }

    private static Object resolveNoneSpellConstant() {
        if (SET_CASTING_SPELL_METHOD == null) {
            return null;
        }
        Class<?> param = SET_CASTING_SPELL_METHOD.getParameterTypes()[0];
        Object[] constants = param.getEnumConstants();
        if (constants != null && constants.length > 0) {
            for (Object constant : constants) {
                if ("NONE".equals(constant.toString())) {
                    return constant;
                }
            }
            return constants[0];
        }
        return null;
    }

    private static Method resolveSetPatrollingMethod() {
        for (String name : new String[]{"setPatrolling", "m_33077_"}) {
            try {
                Method m = PatrollingMonster.class.getDeclaredMethod(name, boolean.class);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static Field resolvePatrollingField() {
        for (String name : new String[]{"patrolling", "f_33044_"}) {
            try {
                Field f = PatrollingMonster.class.getDeclaredField(name);
                if (f.getType() == boolean.class) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (NoSuchFieldException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static Field resolveWitchUsingTimeField() {
        for (String name : new String[]{"usingTime", "f_34129_"}) {
            try {
                Field f = Witch.class.getDeclaredField(name);
                if (f.getType() == int.class) {
                    f.setAccessible(true);
                    return f;
                }
            } catch (NoSuchFieldException | RuntimeException ignored) {
            }
        }
        return null;
    }
}
