package dev.otectus.mcamobcompat.integration.valarian;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.scores.Team;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflective bridge into Valarian Conquest procedures, world selection UUID, texture variant,
 * faction teams, and order potion effects (NeoForge 1.21.1).
 *
 * <p>All foreign class-name literals stay strictly inside top-level methods of this class.
 */
public final class ValarianConquestReflection {

    public static final String KEY_CLAIMED = "claimed_citizen";
    public static final String KEY_OWNER = "citizen_owner";
    public static final String KEY_FOLLOW_OWNER = "FollowOwner";
    public static final String EFFECT_FOLLOW = "npc_follow_potion";
    public static final String EFFECT_STAND_GROUND = "stand_ground_potion";
    public static final String EFFECT_GUARD = "guard_potion";
    public static final String EFFECT_PATROL_POINTS = "patrol_points_potion";
    public static final String LORD_CORONET_PATH = "lord_coronet_helmet";

    private static volatile boolean initialized;
    private static volatile String initError = "";

    private static Method worldVarsGet;
    private static Field worldVarsUuid;
    private static Method npcInventoryExecute;
    private static Method lordClickExecute;

    private static final Map<Class<?>, Optional<Method>> VARIANT_METHODS = new ConcurrentHashMap<>();

    private ValarianConquestReflection() {
    }

    private static void ensureInit() {
        if (initialized || !ModIntegrations.valarianConquest().isPresent()) {
            return;
        }
        synchronized (ValarianConquestReflection.class) {
            if (initialized) {
                return;
            }
            try {
                ClassLoader loader = ValarianConquestReflection.class.getClassLoader();
                Class<?> varsClass = Class.forName(
                        "net.mcreator.valarian_conquest.network.ValarianConquestModVariables$WorldVariables",
                        false, loader);
                worldVarsGet = varsClass.getMethod("get", LevelAccessor.class);
                worldVarsUuid = varsClass.getField("uuid");

                Class<?> invProcClass = Class.forName(
                        "net.mcreator.valarian_conquest.procedures.NPCInventoryProcedureProcedure",
                        false, loader);
                npcInventoryExecute = invProcClass.getMethod("execute",
                        LevelAccessor.class, double.class, double.class, double.class, Entity.class, Entity.class);

                Class<?> lordProcClass = Class.forName(
                        "net.mcreator.valarian_conquest.procedures.PlayerClicksLordProcedure",
                        false, loader);
                lordClickExecute = lordProcClass.getMethod("execute",
                        LevelAccessor.class, double.class, double.class, double.class, Entity.class, Entity.class);
                initError = "";
            } catch (Throwable failure) {
                initError = failure.getClass().getSimpleName() + ": " + failure.getMessage();
            } finally {
                initialized = true;
            }
        }
    }

    public static Optional<String> bindingProblem() {
        if (!ModIntegrations.valarianConquest().isActive()) {
            return Optional.empty();
        }
        ensureInit();
        return initError == null || initError.isEmpty() ? Optional.empty() : Optional.of(initError);
    }

    public static String worldSelectedUuid(Level level) {
        if (level == null) {
            return "";
        }
        ensureInit();
        if (worldVarsGet == null || worldVarsUuid == null) {
            return "";
        }
        try {
            Object vars = worldVarsGet.invoke(null, level);
            if (vars == null) {
                return "";
            }
            Object value = worldVarsUuid.get(vars);
            return value instanceof String s ? s : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean openNpcInventory(ServerPlayer player, Mob actor) {
        if (player == null || actor == null) {
            return false;
        }
        ensureInit();
        if (npcInventoryExecute == null) {
            return false;
        }
        try {
            npcInventoryExecute.invoke(null, actor.level(), actor.getX(), actor.getY(), actor.getZ(), actor, player);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean openLordMenu(ServerPlayer player, Mob actor) {
        if (player == null || actor == null) {
            return false;
        }
        ensureInit();
        if (lordClickExecute == null) {
            return false;
        }
        try {
            lordClickExecute.invoke(null, actor.level(), actor.getX(), actor.getY(), actor.getZ(), actor, player);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static int textureVariant(Mob actor) {
        if (actor == null) {
            return 0;
        }
        Method method = VARIANT_METHODS.computeIfAbsent(actor.getClass(), cls -> {
            try {
                Method m = cls.getMethod("getTextureVariant");
                return Optional.of(m);
            } catch (NoSuchMethodException | SecurityException ignored) {
                return Optional.empty();
            }
        }).orElse(null);
        if (method == null) {
            return 0;
        }
        try {
            Object v = method.invoke(actor);
            return v instanceof Number n ? n.intValue() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static boolean isClaimed(Mob actor) {
        return actor != null && actor.getPersistentData().getBoolean(KEY_CLAIMED);
    }

    public static UUID ownerUuid(Mob actor) {
        if (actor == null) {
            return null;
        }
        CompoundTag data = actor.getPersistentData();
        String raw = data.getString(KEY_OWNER);
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static boolean isLord(Mob actor) {
        if (actor == null) {
            return false;
        }
        ResourceLocation entityId = EntityType.getKey(actor.getType());
        if (entityId == null || !ModIds.VALARIAN_CONQUEST.equals(entityId.getNamespace())
                || !"soldier".equals(entityId.getPath())) {
            return false;
        }
        ItemStack helmet = actor.getItemBySlot(EquipmentSlot.HEAD);
        if (helmet.isEmpty()) {
            return false;
        }
        ResourceLocation helmetId = BuiltInRegistries.ITEM.getKey(helmet.getItem());
        return helmetId != null && ModIds.VALARIAN_CONQUEST.equals(helmetId.getNamespace())
                && LORD_CORONET_PATH.equals(helmetId.getPath());
    }

    public static String teamName(Entity entity) {
        if (entity == null || entity.level() == null) {
            return "";
        }
        String key = entity instanceof Player p ? p.getGameProfile().getName() : entity.getStringUUID();
        Team team = entity.level().getScoreboard().getPlayersTeam(key);
        return team == null ? "" : team.getName();
    }

    public static boolean hasEffect(LivingEntity entity, String effectPath) {
        Holder<MobEffect> holder = findEffect(effectPath);
        return entity != null && holder != null && entity.hasEffect(holder);
    }

    public static boolean applyEffect(LivingEntity entity, String effectPath, int durationTicks) {
        Holder<MobEffect> holder = findEffect(effectPath);
        if (entity == null || holder == null) {
            return false;
        }
        return entity.addEffect(new MobEffectInstance(holder, durationTicks, 1, false, false));
    }

    public static boolean removeEffect(LivingEntity entity, String effectPath) {
        Holder<MobEffect> holder = findEffect(effectPath);
        if (entity == null || holder == null) {
            return false;
        }
        return entity.removeEffect(holder);
    }

    private static Holder<MobEffect> findEffect(String path) {
        return BuiltInRegistries.MOB_EFFECT.getHolder(McaMobCompat.location(ModIds.VALARIAN_CONQUEST, path))
                .orElse(null);
    }
}
