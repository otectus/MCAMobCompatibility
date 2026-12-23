package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection-free-of-foreign-types helper that reads Goety Illagers' actual synced combat,
 * spellcasting, heal, and empowerment states without linking any Goety class.
 *
 * <p>Safe on both logical sides: server diagnostics ({@link IllagerAdapter#inspect}) read
 * {@link #isCastingOrChanneling(LivingEntity)}, while client rendering consumes attack ticks,
 * empowerment state, and cosmetic view items (never modifying the server or actor equipment).
 */
public final class GoetyActorState {

    /** Storm Crusher native scale relative to vanilla humanoid scale ({@code 1.25F / 0.9375F}). */
    public static final float STORM_CRUSHER_VISUAL_SCALE = 1.25F / 0.9375F;

    private static final Map<Class<?>, Handles> HANDLES = new ConcurrentHashMap<>();
    private static final Map<String, ItemStack> COSMETIC_ITEMS = new ConcurrentHashMap<>();

    private GoetyActorState() {
    }

    /** Registry path for a {@code goety:*} entity, or null for any other entity. */
    public static String goetyPath(LivingEntity actor) {
        if (actor == null) {
            return null;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        return key != null && ModIds.GOETY.equals(key.getNamespace()) ? key.getPath() : null;
    }

    public static boolean isStormCrusher(LivingEntity actor) {
        return "crusher".equals(goetyPath(actor)) && isStorm(actor);
    }

    /** Visual scale multiplier to match Goety's native {@code CrusherRenderer#scale}. */
    public static float visualScale(LivingEntity actor) {
        return isStormCrusher(actor) ? STORM_CRUSHER_VISUAL_SCALE : 1.0F;
    }

    public static float visualScaleForPath(String path, Object actor) {
        return "crusher".equals(path) && isStormObj(actor) ? STORM_CRUSHER_VISUAL_SCALE : 1.0F;
    }

    public static boolean isStorm(LivingEntity actor) {
        return isStormObj(actor);
    }

    public static boolean isStormObj(Object actor) {
        return actor != null && invokeBoolean(handles(actor.getClass()).isStorm, actor);
    }

    public static boolean isMeleeAttacking(LivingEntity actor) {
        return isMeleeAttackingObj(actor);
    }

    public static boolean isMeleeAttackingObj(Object actor) {
        return actor != null && invokeBoolean(handles(actor.getClass()).isMeleeAttacking, actor);
    }

    public static int attackTick(LivingEntity actor) {
        return attackTickObj(actor);
    }

    public static int attackTickObj(Object actor) {
        return actor == null ? 0 : readInt(handles(actor.getClass()).attackTick, actor);
    }

    public static int currentAnimation(LivingEntity actor) {
        return currentAnimationObj(actor);
    }

    public static int currentAnimationObj(Object actor) {
        return actor == null ? 0 : invokeInt(handles(actor.getClass()).getCurrentAnimation, actor);
    }

    public static boolean isAttacking(LivingEntity actor) {
        return isAttackingObj(actor);
    }

    public static boolean isAttackingObj(Object actor) {
        return actor != null && invokeBoolean(handles(actor.getClass()).isAttacking, actor);
    }

    public static boolean isBreathing(LivingEntity actor) {
        return isBreathingObj(actor);
    }

    public static boolean isBreathingObj(Object actor) {
        return actor != null && invokeBoolean(handles(actor.getClass()).isBreathing, actor);
    }

    public static boolean isHealing(LivingEntity actor) {
        return isHealingObj(actor);
    }

    public static boolean isHealingObj(Object actor) {
        return actor != null && invokeBoolean(handles(actor.getClass()).isHealing, actor);
    }

    public static int healTick(LivingEntity actor) {
        return healTickObj(actor);
    }

    public static int healTickObj(Object actor) {
        return actor == null ? 0 : readInt(handles(actor.getClass()).healTick, actor);
    }

    public static boolean isShoot(LivingEntity actor) {
        return isShootObj(actor);
    }

    public static boolean isShootObj(Object actor) {
        return actor != null && invokeBoolean(handles(actor.getClass()).isShoot, actor);
    }

    /**
     * Whether a Goety entity currently belongs to a player or master owner ({@code getTrueOwner} or
     * {@code getMasterOwner} returns non-null). Checked per instance so servants never turn into wild outlaws.
     */
    public static boolean isOwned(LivingEntity actor) {
        if (actor == null) {
            return false;
        }
        Handles h = handles(actor.getClass());
        return invokeObject(h.getTrueOwner, actor) != null || invokeObject(h.getMasterOwner, actor) != null;
    }

    /**
     * Whether this Goety caster/channeler is actively in a casting, channeling, or healing state,
     * including goals that drive {@code ANIM_STATE} rather than {@code SpellcasterIllager#IS_CASTING_SPELL}.
     */
    public static boolean isCastingOrChanneling(LivingEntity actor) {
        String path = goetyPath(actor);
        if (path == null) {
            return false;
        }
        return isCastingOrChannelingForPath(path, actor, actor instanceof SpellcasterIllager si && si.isCastingSpell());
    }

    /** Clears active Goety casting, channeling, healing, or animation states without linking Goety classes. */
    public static void interruptCasting(LivingEntity actor) {
        if (actor == null || goetyPath(actor) == null) {
            return;
        }
        Handles h = handles(actor.getClass());
        invokeIntSetter(h.setIsCastingSpell, actor, 0);
        invokeIntSetter(h.setAnimationState, actor, 0);
        invokeBoolSetter(h.setBreathing, actor, false);
        invokeBoolSetter(h.setHealing, actor, false);
        invokeBoolSetter(h.setShoot, actor, false);
        invokeBoolSetter(h.setCharging, actor, false);
        invokeBoolSetter(h.setMeleeAttacking, actor, false);
        if (h.setSpellType != null && h.spellTypeNone != null) {
            try {
                h.setSpellType.invoke(actor, h.spellTypeNone);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        writeInt(h.castingTime, actor, 0);
        writeInt(h.spellTicks, actor, 0);
        writeInt(h.healTick, actor, 0);
        writeInt(h.attackTick, actor, 0);
    }

    public static boolean isCastingOrChannelingForPath(String path, Object actor, boolean spellcasterCasting) {
        if (path == null || actor == null) {
            return false;
        }
        return switch (path) {
            case "storm_caster" -> isAttackingObj(actor) || currentAnimationObj(actor) >= 2 || spellcasterCasting;
            case "cryologer" -> isBreathingObj(actor) || currentAnimationObj(actor) >= 2 || spellcasterCasting;
            case "preacher" -> isHealingObj(actor) || healTickObj(actor) > 0;
            case "sorcerer" -> isShootObj(actor) || spellcasterCasting;
            default -> false;
        };
    }

    /**
     * Whether the MCA client model should override its generic humanoid arm/body animation with the
     * native Goety combat/cast/heal motion for this entity on the current frame.
     */
    public static boolean hasCustomActionAnimation(LivingEntity actor) {
        String path = goetyPath(actor);
        if (path == null) {
            return false;
        }
        return switch (path) {
            case "crusher" -> isMeleeAttacking(actor);
            case "piker" -> isMeleeAttacking(actor);
            case "preacher", "storm_caster", "cryologer", "sorcerer" -> isCastingOrChanneling(actor);
            default -> false;
        };
    }

    /** Whether an idle/pursuing Goety mob with a two-handed baked weapon uses a ready combat stance. */
    public static boolean hasReadyStance(LivingEntity actor) {
        String path = goetyPath(actor);
        if (path == null) {
            return false;
        }
        return ("crusher".equals(path) || "piker".equals(path))
                && (!(actor instanceof Mob mob) || mob.isAggressive() || mob.walkAnimation.speed() > 0.05F);
    }

    /**
     * Returns the view-only cosmetic {@link ItemStack} representing weapons/staffs baked natively into
     * Goety's custom models whenever the actor's actual equipment slot is empty. Never modifies {@code actor}.
     */
    public static ItemStack cosmeticViewItem(LivingEntity actor, EquipmentSlot slot) {
        if (actor == null || slot == null || !actor.getItemBySlot(slot).isEmpty()) {
            return ItemStack.EMPTY;
        }
        String path = goetyPath(actor);
        if (path == null) {
            return ItemStack.EMPTY;
        }
        return switch (path) {
            case "crusher" -> slot == EquipmentSlot.MAINHAND
                    ? cachedStack(ModIds.GOETY, isStorm(actor) ? "stormlander" : "great_hammer")
                    : ItemStack.EMPTY;
            case "piker" -> slot == EquipmentSlot.MAINHAND
                    ? cachedStack("minecraft", "trident")
                    : ItemStack.EMPTY;
            case "storm_caster" -> slot == EquipmentSlot.MAINHAND
                    ? cachedStack(ModIds.GOETY, "storm_staff")
                    : ItemStack.EMPTY;
            case "cryologer" -> slot == EquipmentSlot.MAINHAND
                    ? cachedStack(ModIds.GOETY, "frost_staff")
                    : ItemStack.EMPTY;
            case "preacher" -> switch (slot) {
                case MAINHAND -> cachedStack("minecraft", "book");
                case OFFHAND -> cachedStack(ModIds.GOETY, "ominous_staff");
                default -> ItemStack.EMPTY;
            };
            case "sorcerer" -> slot == EquipmentSlot.MAINHAND
                    ? cachedStack(ModIds.GOETY, isShoot(actor) ? "storm_staff" : "ominous_staff")
                    : ItemStack.EMPTY;
            default -> ItemStack.EMPTY;
        };
    }

    private static ItemStack cachedStack(String namespace, String path) {
        String id = namespace + ":" + path;
        return COSMETIC_ITEMS.computeIfAbsent(id, key -> {
            Optional<Item> item = BuiltInRegistries.ITEM.getOptional(McaMobCompat.location(namespace, path));
            return item.map(ItemStack::new).orElse(ItemStack.EMPTY);
        });
    }

    private static Handles handles(Class<?> cls) {
        return HANDLES.computeIfAbsent(cls, Handles::resolve);
    }

    private static boolean invokeBoolean(Method method, Object target) {
        if (method == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.invoke(target));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    private static int invokeInt(Method method, Object target) {
        if (method == null) {
            return 0;
        }
        try {
            Object value = method.invoke(target);
            return value instanceof Number n ? n.intValue() : 0;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return 0;
        }
    }

    private static Object invokeObject(Method method, Object target) {
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static int readInt(Field field, Object target) {
        if (field == null) {
            return 0;
        }
        try {
            return field.getInt(target);
        } catch (IllegalAccessException | RuntimeException ignored) {
            return 0;
        }
    }

    private static void writeInt(Field field, Object target, int value) {
        if (field == null) {
            return;
        }
        try {
            field.setInt(target, value);
        } catch (IllegalAccessException | RuntimeException ignored) {
        }
    }

    private static void invokeIntSetter(Method method, Object target, int value) {
        if (method == null) {
            return;
        }
        try {
            method.invoke(target, value);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static void invokeBoolSetter(Method method, Object target, boolean value) {
        if (method == null) {
            return;
        }
        try {
            method.invoke(target, value);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }

    private static final class Handles {
        final Method isStorm;
        final Method isMeleeAttacking;
        final Method getCurrentAnimation;
        final Method isAttacking;
        final Method isBreathing;
        final Method isHealing;
        final Method isShoot;
        final Method getTrueOwner;
        final Method getMasterOwner;
        final Method setIsCastingSpell;
        final Method setAnimationState;
        final Method setBreathing;
        final Method setHealing;
        final Method setShoot;
        final Method setCharging;
        final Method setMeleeAttacking;
        final Method setSpellType;
        final Object spellTypeNone;
        final Field attackTick;
        final Field healTick;
        final Field castingTime;
        final Field spellTicks;

        private Handles(Method isStorm, Method isMeleeAttacking, Method getCurrentAnimation,
                        Method isAttacking, Method isBreathing, Method isHealing, Method isShoot,
                        Method getTrueOwner, Method getMasterOwner,
                        Method setIsCastingSpell, Method setAnimationState, Method setBreathing,
                        Method setHealing, Method setShoot, Method setCharging,
                        Method setMeleeAttacking, Method setSpellType, Object spellTypeNone,
                        Field attackTick, Field healTick, Field castingTime, Field spellTicks) {
            this.isStorm = isStorm;
            this.isMeleeAttacking = isMeleeAttacking;
            this.getCurrentAnimation = getCurrentAnimation;
            this.isAttacking = isAttacking;
            this.isBreathing = isBreathing;
            this.isHealing = isHealing;
            this.isShoot = isShoot;
            this.getTrueOwner = getTrueOwner;
            this.getMasterOwner = getMasterOwner;
            this.setIsCastingSpell = setIsCastingSpell;
            this.setAnimationState = setAnimationState;
            this.setBreathing = setBreathing;
            this.setHealing = setHealing;
            this.setShoot = setShoot;
            this.setCharging = setCharging;
            this.setMeleeAttacking = setMeleeAttacking;
            this.setSpellType = setSpellType;
            this.spellTypeNone = spellTypeNone;
            this.attackTick = attackTick;
            this.healTick = healTick;
            this.castingTime = castingTime;
            this.spellTicks = spellTicks;
        }

        static Handles resolve(Class<?> cls) {
            Method spellTypeMethod = findSingleArgEnumMethod(cls, "setSpellType");
            Object noneConst = resolveNoneEnumConstant(spellTypeMethod);
            return new Handles(
                    findBoolMethod(cls, "isStorm"),
                    findBoolMethod(cls, "isMeleeAttacking"),
                    findIntMethod(cls, "getCurrentAnimation"),
                    findBoolMethod(cls, "isAttacking"),
                    findBoolMethod(cls, "isBreathing"),
                    findBoolMethod(cls, "isHealing"),
                    findBoolMethod(cls, "isShoot"),
                    findObjectMethod(cls, "getTrueOwner"),
                    findObjectMethod(cls, "getMasterOwner"),
                    findIntSetter(cls, "setIsCastingSpell"),
                    findIntSetter(cls, "setAnimationState"),
                    findBoolSetter(cls, "setBreathing"),
                    findBoolSetter(cls, "setHealing"),
                    findBoolSetter(cls, "setShoot"),
                    findBoolSetter(cls, "setCharging"),
                    findBoolSetter(cls, "setMeleeAttacking"),
                    spellTypeMethod,
                    noneConst,
                    findDeclaredIntField(cls, "attackTick"),
                    findDeclaredIntField(cls, "healTick"),
                    findDeclaredIntField(cls, "castingTime"),
                    findDeclaredIntField(cls, "spellTicks"));
        }

        private static Method findObjectMethod(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name);
                if (!m.getReturnType().isPrimitive()) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
            }
            return null;
        }

        private static Method findBoolMethod(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name);
                if (m.getReturnType() == boolean.class || m.getReturnType() == Boolean.class) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
            }
            return null;
        }

        private static Method findIntMethod(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name);
                if (m.getReturnType() == int.class || m.getReturnType() == Integer.class) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
            }
            return null;
        }

        private static Method findIntSetter(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name, int.class);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
                return null;
            }
        }

        private static Method findBoolSetter(Class<?> cls, String name) {
            try {
                Method m = cls.getMethod(name, boolean.class);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException | LinkageError | RuntimeException ignored) {
                return null;
            }
        }

        private static Method findSingleArgEnumMethod(Class<?> cls, String name) {
            try {
                for (Method m : cls.getMethods()) {
                    if (name.equals(m.getName()) && m.getParameterCount() == 1
                            && m.getParameterTypes()[0].isEnum()) {
                        m.setAccessible(true);
                        return m;
                    }
                }
            } catch (LinkageError | RuntimeException ignored) {
            }
            return null;
        }

        private static Object resolveNoneEnumConstant(Method method) {
            if (method == null) {
                return null;
            }
            Object[] constants = method.getParameterTypes()[0].getEnumConstants();
            if (constants == null || constants.length == 0) {
                return null;
            }
            for (Object c : constants) {
                if ("NONE".equals(c.toString())) {
                    return c;
                }
            }
            return constants[0];
        }

        private static Field findDeclaredIntField(Class<?> cls, String name) {
            for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                try {
                    Field f = cur.getDeclaredField(name);
                    if (f.getType() == int.class) {
                        f.setAccessible(true);
                        return f;
                    }
                } catch (NoSuchFieldException | LinkageError | RuntimeException ignored) {
                }
            }
            return null;
        }
    }
}
