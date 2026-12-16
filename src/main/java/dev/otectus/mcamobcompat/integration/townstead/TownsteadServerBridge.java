package dev.otectus.mcamobcompat.integration.townstead;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Purely reflective server-side bridge to Townstead's physiological needs simulation
 * ({@code Hunger}, {@code Thirst}, {@code Fatigue/Rest}, {@code NeedSuppression}, {@code FoodSafety},
 * {@code NearbyItemSources}, {@code VillagerConsumptionManager}, and {@code Temperature} on 0.8+).
 *
 * <p>All references to {@code com.aetherianartificer.townstead.*} are confined to dotted class-name
 * lookups here so optional-dependency bytecode verification stays clean when Townstead is absent.
 */
public final class TownsteadServerBridge {

    public record NeedsSnapshot(
            int hunger,
            boolean eatingMode,
            int thirst,
            int quenched,
            boolean drinkingMode,
            int fatigue,
            boolean collapsed,
            boolean hasTemperature,
            int bodyTempTenths,
            int thermalTier,
            boolean thermalCrisis,
            boolean seekingRelief,
            boolean suppressesHunger,
            boolean suppressesThirst,
            boolean suppressesTemperature) {

        public static final NeedsSnapshot NEUTRAL = new NeedsSnapshot(
                80, false,
                20, 20, false,
                0, false,
                false, 370, 0, false, false,
                false, false, false);
    }

    public record FoodSlotRef(BlockPos pos, Object rawSlot) {
    }

    private static final class Handles {
        boolean resolved;
        boolean available;

        Method cfgHungerEnabled;
        Method cfgThirstEnabled;
        Method cfgFatigueEnabled;
        Method cfgTempEnabled;
        Object cfgNeedsCanKillObj;
        Method cfgNeedsCanKillGet;

        Method thirstResolverActive;
        Method thirstResolverGet;
        Method thirstIsDrink;
        Method thirstRestores;
        Method thirstHydration;

        Method villagersGet;
        Method villagersFlush;
        Method villagerNeeds;

        Method needsHunger;
        Method needsSetHunger;
        Method needsSetSaturation;
        Method needsSetHungerExhaustion;
        Method needsEatingMode;
        Method needsSetEatingMode;

        Method needsThirst;
        Method needsSetThirst;
        Method needsQuenched;
        Method needsSetQuenched;
        Method needsSetThirstExhaustion;
        Method needsDrinkingMode;
        Method needsSetDrinkingMode;
        Method needsSetLastDrankTime;
        Method needsApplyDrink;

        Method needsFatigue;
        Method needsSetFatigue;
        Method needsCollapsed;
        Method needsSetCollapsed;
        Method needsSetGated;
        Method needsRestoreEnergy;

        Method needsBodyTempTenths;
        Method needsSetBodyTempTenths;
        Method needsThermalTier;
        Method needsThermalCrisis;
        Method needsSetThermalCrisis;
        Method needsSeekingRelief;
        Method needsSetSeekingRelief;
        Method needsSetThermalTier;
        Method needsSetCoreThermalTier;
        Method needsSetThermalComfort;

        Method suppressesHunger;
        Method suppressesThirst;
        Method suppressesTemp;

        Method isSafeNutritiousFood;
        Method isSafeToEat;
        Method foodPropertiesOf;

        Method findBestNearbySlot;
        Method findBestNearbyDrinkSlot;
        Method extractOne;
        Method slotPos;

        Method isConsuming;
        Method applyConsumption;
        Method getConsumptionRemainder;

        Method thermalFind;
        Object thermalDefaultProfile;
        Method thermalTargetPos;

        Method foodNutritionMethod;
    }

    private static volatile Handles handles;

    private TownsteadServerBridge() {
    }

    public static boolean isAvailable() {
        return ensureHandles().available;
    }

    public static boolean isHungerActive() {
        Handles h = ensureHandles();
        return h.available && invokeBool(h.cfgHungerEnabled, null, true);
    }

    public static boolean isThirstActive() {
        Handles h = ensureHandles();
        if (!h.available || h.thirstResolverActive == null) {
            return false;
        }
        return invokeBool(h.cfgThirstEnabled, null, true) && invokeBool(h.thirstResolverActive, null, false);
    }

    public static boolean isFatigueActive() {
        Handles h = ensureHandles();
        return h.available && invokeBool(h.cfgFatigueEnabled, null, true);
    }

    public static boolean isTemperatureActive() {
        Handles h = ensureHandles();
        if (!h.available || h.cfgTempEnabled == null || h.needsBodyTempTenths == null) {
            return false;
        }
        return invokeBool(h.cfgTempEnabled, null, false);
    }

    public static boolean needsCanKill() {
        Handles h = ensureHandles();
        if (!h.available || h.cfgNeedsCanKillObj == null || h.cfgNeedsCanKillGet == null) {
            return false;
        }
        return invokeBool(h.cfgNeedsCanKillGet, h.cfgNeedsCanKillObj, false);
    }

    public static NeedsSnapshot readNeeds(Villager proxy) {
        if (proxy == null) {
            return NeedsSnapshot.NEUTRAL;
        }
        Handles h = ensureHandles();
        if (!h.available) {
            return NeedsSnapshot.NEUTRAL;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return NeedsSnapshot.NEUTRAL;
        }
        int hunger = invokeInt(h.needsHunger, needs, 80);
        boolean eating = invokeBool(h.needsEatingMode, needs, false);
        int thirst = invokeInt(h.needsThirst, needs, 20);
        int quenched = invokeInt(h.needsQuenched, needs, 5);
        boolean drinking = invokeBool(h.needsDrinkingMode, needs, false);
        int fatigue = invokeInt(h.needsFatigue, needs, 0);
        boolean collapsed = invokeBool(h.needsCollapsed, needs, false);

        boolean hasTemp = h.needsBodyTempTenths != null && isTemperatureActive();
        int bodyTemp = hasTemp ? invokeInt(h.needsBodyTempTenths, needs, 370) : 370;
        int thermalTier = hasTemp ? invokeInt(h.needsThermalTier, needs, 0) : 0;
        boolean thermalCrisis = hasTemp && invokeBool(h.needsThermalCrisis, needs, false);
        boolean seekingRelief = hasTemp && invokeBool(h.needsSeekingRelief, needs, false);

        boolean supH = h.suppressesHunger != null && invokeBool(h.suppressesHunger, null, false, proxy);
        boolean supT = h.suppressesThirst != null && invokeBool(h.suppressesThirst, null, false, proxy);
        boolean supTemp = h.suppressesTemp != null && invokeBool(h.suppressesTemp, null, false, proxy);

        return new NeedsSnapshot(
                hunger, eating,
                thirst, quenched, drinking,
                fatigue, collapsed,
                hasTemp, bodyTemp, thermalTier, thermalCrisis, seekingRelief,
                supH, supT, supTemp);
    }

    /**
     * Holds excluded (hostile / suspended) proxy needs neutral without marking {@code townstead:wild},
     * which Townstead treats as wild-spawner villagers.
     */
    public static void keepNeutral(Villager proxy) {
        if (proxy == null) {
            return;
        }
        Handles h = ensureHandles();
        if (!h.available) {
            return;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return;
        }
        try {
            if (h.needsHunger != null && invokeInt(h.needsHunger, needs, 80) != 80) {
                if (h.needsSetHunger != null) h.needsSetHunger.invoke(needs, 80);
                if (h.needsSetSaturation != null) h.needsSetSaturation.invoke(needs, 5.0F);
                if (h.needsSetHungerExhaustion != null) h.needsSetHungerExhaustion.invoke(needs, 0.0F);
            }
            if (h.needsSetEatingMode != null && invokeBool(h.needsEatingMode, needs, false)) {
                h.needsSetEatingMode.invoke(needs, false);
            }
            if (h.needsThirst != null && invokeInt(h.needsThirst, needs, 20) != 20) {
                if (h.needsSetThirst != null) h.needsSetThirst.invoke(needs, 20);
                if (h.needsSetQuenched != null) h.needsSetQuenched.invoke(needs, 20);
                if (h.needsSetThirstExhaustion != null) h.needsSetThirstExhaustion.invoke(needs, 0.0F);
            }
            if (h.needsSetDrinkingMode != null && invokeBool(h.needsDrinkingMode, needs, false)) {
                h.needsSetDrinkingMode.invoke(needs, false);
            }
            if (h.needsFatigue != null && (invokeInt(h.needsFatigue, needs, 0) != 0
                    || invokeBool(h.needsCollapsed, needs, false))) {
                if (h.needsSetFatigue != null) h.needsSetFatigue.invoke(needs, 0);
                if (h.needsSetCollapsed != null) h.needsSetCollapsed.invoke(needs, false);
                if (h.needsSetGated != null) h.needsSetGated.invoke(needs, false);
            }
            if (h.needsBodyTempTenths != null && (invokeInt(h.needsBodyTempTenths, needs, 370) != 370
                    || invokeBool(h.needsThermalCrisis, needs, false)
                    || invokeBool(h.needsSeekingRelief, needs, false))) {
                if (h.needsSetBodyTempTenths != null) h.needsSetBodyTempTenths.invoke(needs, 370);
                if (h.needsSetThermalCrisis != null) h.needsSetThermalCrisis.invoke(needs, false);
                if (h.needsSetSeekingRelief != null) h.needsSetSeekingRelief.invoke(needs, false);
                if (h.needsSetThermalTier != null) h.needsSetThermalTier.invoke(needs, 0);
                if (h.needsSetCoreThermalTier != null) h.needsSetCoreThermalTier.invoke(needs, 0);
                if (h.needsSetThermalComfort != null) h.needsSetThermalComfort.invoke(needs, 0.0F, 0.0F, 0.0F);
            }
        } catch (Throwable ignored) {
        }
    }

    public static boolean isConsuming(Villager proxy) {
        Handles h = ensureHandles();
        return proxy != null && h.available && h.isConsuming != null && invokeBool(h.isConsuming, null, false, proxy);
    }

    public static boolean isSafeFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Handles h = ensureHandles();
        if (!h.available || h.isSafeNutritiousFood == null) {
            return false;
        }
        return invokeBool(h.isSafeNutritiousFood, null, false, stack);
    }

    public static boolean isDrink(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Handles h = ensureHandles();
        if (!h.available || h.thirstResolverGet == null || h.thirstIsDrink == null) {
            return false;
        }
        Object bridge = invokeObj(h.thirstResolverGet, null);
        if (bridge == null) {
            return false;
        }
        return invokeBool(h.thirstIsDrink, bridge, false, stack)
                || (h.thirstRestores != null && invokeBool(h.thirstRestores, bridge, false, stack)
                && !isSafeFood(stack));
    }

    public static int drinkHydration(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Handles h = ensureHandles();
        if (!h.available || h.thirstResolverGet == null || h.thirstHydration == null) {
            return 0;
        }
        Object bridge = invokeObj(h.thirstResolverGet, null);
        return bridge == null ? 0 : invokeInt(h.thirstHydration, bridge, 0, stack);
    }

    public static int scoreFood(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return 0;
        }
        Handles h = ensureHandles();
        if (h.foodPropertiesOf != null && h.foodNutritionMethod != null) {
            try {
                Object props = h.foodPropertiesOf.invoke(null, stack);
                if (props != null) {
                    Object val = h.foodNutritionMethod.invoke(props);
                    if (val instanceof Integer n) {
                        return Math.max(1, n);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return isSafeFood(stack) ? 4 : 0;
    }

    public static boolean consumeFoodOrDrink(Villager proxy, ItemStack stack) {
        if (proxy == null || stack == null || stack.isEmpty()) {
            return false;
        }
        Handles h = ensureHandles();
        if (!h.available || h.applyConsumption == null) {
            return false;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return false;
        }
        try {
            Object res = h.applyConsumption.invoke(null, proxy, proxy, stack, needs);
            if (h.villagersFlush != null) {
                h.villagersFlush.invoke(null, proxy);
            }
            return res instanceof Boolean b && b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ItemStack consumptionRemainder(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        Handles h = ensureHandles();
        if (!h.available || h.getConsumptionRemainder == null) {
            return ItemStack.EMPTY;
        }
        Object res = invokeObj(h.getConsumptionRemainder, null, stack);
        return res instanceof ItemStack remainder ? remainder : ItemStack.EMPTY;
    }

    public static void hydrateFromNaturalWater(Villager proxy, long gameTime) {
        if (proxy == null) {
            return;
        }
        Handles h = ensureHandles();
        if (!h.available) {
            return;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return;
        }
        try {
            if (h.needsApplyDrink != null) {
                h.needsApplyDrink.invoke(needs, 6, 4, false);
            } else if (h.needsSetThirst != null) {
                h.needsSetThirst.invoke(needs, Math.min(20, invokeInt(h.needsThirst, needs, 20) + 6));
            }
            if (h.needsSetLastDrankTime != null) {
                h.needsSetLastDrankTime.invoke(needs, gameTime);
            }
            if (h.needsSetDrinkingMode != null) {
                h.needsSetDrinkingMode.invoke(needs, false);
            }
            if (h.villagersFlush != null) {
                h.villagersFlush.invoke(null, proxy);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void restoreFatigue(Villager proxy, int energyPoints) {
        if (proxy == null || energyPoints <= 0) {
            return;
        }
        Handles h = ensureHandles();
        if (!h.available) {
            return;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return;
        }
        try {
            if (h.needsRestoreEnergy != null) {
                h.needsRestoreEnergy.invoke(needs, energyPoints);
            } else if (h.needsSetFatigue != null) {
                int cur = invokeInt(h.needsFatigue, needs, 0);
                h.needsSetFatigue.invoke(needs, Math.max(0, cur - energyPoints));
            }
            int updated = invokeInt(h.needsFatigue, needs, 0);
            if (updated <= 12) {
                if (h.needsSetCollapsed != null) h.needsSetCollapsed.invoke(needs, false);
                if (h.needsSetGated != null) h.needsSetGated.invoke(needs, false);
            }
            if (h.villagersFlush != null) {
                h.villagersFlush.invoke(null, proxy);
            }
        } catch (Throwable ignored) {
        }
    }

    public static void setSeekingRelief(Villager proxy, boolean seeking) {
        if (proxy == null) {
            return;
        }
        Handles h = ensureHandles();
        if (!h.available || h.needsSetSeekingRelief == null) {
            return;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return;
        }
        try {
            h.needsSetSeekingRelief.invoke(needs, seeking);
        } catch (Throwable ignored) {
        }
    }

    public static void easeTemperatureTowardNeutral(Villager proxy, int stepTenths) {
        if (proxy == null || stepTenths <= 0) {
            return;
        }
        Handles h = ensureHandles();
        if (!h.available || h.needsBodyTempTenths == null || h.needsSetBodyTempTenths == null) {
            return;
        }
        Object needs = getNeedsObject(h, proxy);
        if (needs == null) {
            return;
        }
        try {
            int body = invokeInt(h.needsBodyTempTenths, needs, 370);
            if (body == 370) {
                return;
            }
            int next = body > 370
                    ? Math.max(370, body - stepTenths)
                    : Math.min(370, body + stepTenths);
            h.needsSetBodyTempTenths.invoke(needs, next);
            if (Math.abs(next - 370) < 20 && h.needsSetThermalCrisis != null) {
                h.needsSetThermalCrisis.invoke(needs, false);
            }
        } catch (Throwable ignored) {
        }
    }

    public static Optional<FoodSlotRef> findNearbyFoodSlot(
            ServerLevel level, Villager proxy, int radius, int verticalRadius) {
        if (level == null || proxy == null) {
            return Optional.empty();
        }
        Handles h = ensureHandles();
        if (!h.available || h.findBestNearbySlot == null || h.slotPos == null) {
            return Optional.empty();
        }
        try {
            Predicate<ItemStack> filter = TownsteadServerBridge::isSafeFood;
            ToIntFunction<ItemStack> scorer = TownsteadServerBridge::scoreFood;
            Object slot = h.findBestNearbySlot.invoke(null, level, proxy, radius, verticalRadius, filter, scorer);
            if (slot != null && h.slotPos.invoke(slot) instanceof BlockPos pos) {
                return Optional.of(new FoodSlotRef(pos, slot));
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public static Optional<FoodSlotRef> findNearbyDrinkSlot(
            ServerLevel level, Villager proxy, int radius, int verticalRadius) {
        if (level == null || proxy == null) {
            return Optional.empty();
        }
        Handles h = ensureHandles();
        if (!h.available || h.findBestNearbyDrinkSlot == null || h.slotPos == null) {
            return Optional.empty();
        }
        try {
            ToIntFunction<ItemStack> scorer = TownsteadServerBridge::drinkHydration;
            Object slot = h.findBestNearbyDrinkSlot.invoke(
                    null, level, proxy, radius, verticalRadius, proxy.blockPosition(), scorer);
            if (slot != null && h.slotPos.invoke(slot) instanceof BlockPos pos) {
                return Optional.of(new FoodSlotRef(pos, slot));
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public static ItemStack extractSlot(ServerLevel level, FoodSlotRef ref) {
        if (level == null || ref == null || ref.rawSlot() == null) {
            return ItemStack.EMPTY;
        }
        Handles h = ensureHandles();
        if (!h.available || h.extractOne == null) {
            return ItemStack.EMPTY;
        }
        Object res = invokeObj(h.extractOne, null, level, ref.rawSlot());
        return res instanceof ItemStack stack ? stack : ItemStack.EMPTY;
    }

    public static Optional<BlockPos> findThermalReliefSpot(ServerLevel level, Villager proxy, boolean tooHot) {
        if (level == null || proxy == null) {
            return Optional.empty();
        }
        Handles h = ensureHandles();
        if (!h.available || h.thermalFind == null || h.thermalDefaultProfile == null || h.thermalTargetPos == null) {
            return Optional.empty();
        }
        try {
            Object target = h.thermalFind.invoke(null, level, proxy, tooHot, h.thermalDefaultProfile);
            if (target != null && h.thermalTargetPos.invoke(target) instanceof BlockPos pos) {
                return Optional.of(pos);
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    private static Object getNeedsObject(Handles h, Villager proxy) {
        if (h.villagersGet == null || h.villagerNeeds == null) {
            return null;
        }
        try {
            Object tv = h.villagersGet.invoke(null, proxy);
            return tv == null ? null : h.villagerNeeds.invoke(tv);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Handles ensureHandles() {
        Handles current = handles;
        if (current != null && current.resolved) {
            return current;
        }
        synchronized (TownsteadServerBridge.class) {
            current = handles;
            if (current != null && current.resolved) {
                return current;
            }
            Handles h = new Handles();
            h.resolved = true;
            ClassLoader cl = TownsteadServerBridge.class.getClassLoader();
            Class<?> tvCls = loadClass("com.aetherianartificer.townstead.villager.TownsteadVillagers", cl);
            Class<?> villagerCls = loadClass("com.aetherianartificer.townstead.villager.TownsteadVillager", cl);
            if (tvCls == null || villagerCls == null) {
                h.available = false;
                handles = h;
                return h;
            }
            h.villagersGet = singleVillagerParamMethod(tvCls, "get");
            h.villagersFlush = singleVillagerParamMethod(tvCls, "flush");
            h.villagerNeeds = method(villagerCls, "needs");
            if (h.villagersGet == null || h.villagerNeeds == null) {
                h.available = false;
                handles = h;
                return h;
            }
            h.available = true;

            Class<?> cfgCls = loadClass("com.aetherianartificer.townstead.TownsteadConfig", cl);
            h.cfgHungerEnabled = method(cfgCls, "isVillagerHungerEnabled");
            h.cfgThirstEnabled = method(cfgCls, "isVillagerThirstEnabled");
            h.cfgFatigueEnabled = method(cfgCls, "isVillagerFatigueEnabled");
            h.cfgTempEnabled = method(cfgCls, "temperatureActive");
            if (h.cfgTempEnabled == null) {
                h.cfgTempEnabled = method(cfgCls, "isVillagerTemperatureEnabled");
            }
            if (cfgCls != null) {
                try {
                    Field f = cfgCls.getField("NEEDS_CAN_KILL");
                    h.cfgNeedsCanKillObj = f.get(null);
                    if (h.cfgNeedsCanKillObj != null) {
                        h.cfgNeedsCanKillGet = h.cfgNeedsCanKillObj.getClass().getMethod("get");
                    }
                } catch (Throwable ignored) {
                }
            }

            Class<?> thirstRes = loadClass("com.aetherianartificer.townstead.compat.thirst.ThirstBridgeResolver", cl);
            Class<?> thirstBridge = loadClass("com.aetherianartificer.townstead.compat.thirst.ThirstCompatBridge", cl);
            h.thirstResolverActive = method(thirstRes, "isActive");
            h.thirstResolverGet = method(thirstRes, "get");
            h.thirstIsDrink = method(thirstBridge, "isDrink", ItemStack.class);
            h.thirstRestores = method(thirstBridge, "itemRestoresThirst", ItemStack.class);
            h.thirstHydration = method(thirstBridge, "hydration", ItemStack.class);

            Class<?> needsCls = h.villagerNeeds.getReturnType();
            h.needsHunger = method(needsCls, "hunger");
            h.needsSetHunger = method(needsCls, "setHunger", int.class);
            h.needsSetSaturation = method(needsCls, "setSaturation", float.class);
            h.needsSetHungerExhaustion = method(needsCls, "setHungerExhaustion", float.class);
            h.needsEatingMode = method(needsCls, "eatingMode");
            h.needsSetEatingMode = method(needsCls, "setEatingMode", boolean.class);

            h.needsThirst = method(needsCls, "thirst");
            h.needsSetThirst = method(needsCls, "setThirst", int.class);
            h.needsQuenched = method(needsCls, "quenched");
            h.needsSetQuenched = method(needsCls, "setQuenched", int.class);
            h.needsSetThirstExhaustion = method(needsCls, "setThirstExhaustion", float.class);
            h.needsDrinkingMode = method(needsCls, "drinkingMode");
            h.needsSetDrinkingMode = method(needsCls, "setDrinkingMode", boolean.class);
            h.needsSetLastDrankTime = method(needsCls, "setLastDrankTime", long.class);
            h.needsApplyDrink = method(needsCls, "applyDrink", int.class, int.class, boolean.class);

            h.needsFatigue = method(needsCls, "fatigue");
            h.needsSetFatigue = method(needsCls, "setFatigue", int.class);
            h.needsCollapsed = method(needsCls, "collapsed");
            h.needsSetCollapsed = method(needsCls, "setCollapsed", boolean.class);
            h.needsSetGated = method(needsCls, "setGated", boolean.class);
            h.needsRestoreEnergy = method(needsCls, "restoreEnergy", int.class);

            h.needsBodyTempTenths = method(needsCls, "bodyTempTenths");
            h.needsSetBodyTempTenths = method(needsCls, "setBodyTempTenths", int.class);
            h.needsThermalTier = method(needsCls, "thermalTier");
            h.needsThermalCrisis = method(needsCls, "thermalCrisis");
            h.needsSetThermalCrisis = method(needsCls, "setThermalCrisis", boolean.class);
            h.needsSeekingRelief = method(needsCls, "seekingRelief");
            h.needsSetSeekingRelief = method(needsCls, "setSeekingRelief", boolean.class);
            h.needsSetThermalTier = method(needsCls, "setThermalTier", int.class);
            h.needsSetCoreThermalTier = method(needsCls, "setCoreThermalTier", int.class);
            h.needsSetThermalComfort = method(needsCls, "setThermalComfort", float.class, float.class, float.class);

            Class<?> supCls = loadClass("com.aetherianartificer.townstead.root.needs.NeedSuppression", cl);
            h.suppressesHunger = method(supCls, "suppressesHunger", LivingEntity.class);
            h.suppressesThirst = method(supCls, "suppressesThirst", LivingEntity.class);
            h.suppressesTemp = method(supCls, "suppressesTemperature", LivingEntity.class);

            Class<?> safeCls = loadClass("com.aetherianartificer.townstead.hunger.FoodSafety", cl);
            h.isSafeNutritiousFood = method(safeCls, "isSafeNutritiousFood", ItemStack.class);
            h.isSafeToEat = method(safeCls, "isSafeToEat", ItemStack.class);
            if (safeCls != null) {
                try {
                    Method fp = safeCls.getDeclaredMethod("foodPropertiesOf", ItemStack.class);
                    fp.setAccessible(true);
                    h.foodPropertiesOf = fp;
                } catch (Throwable ignored) {
                }
            }

            Class<?> sourcesCls = loadClass("com.aetherianartificer.townstead.hunger.NearbyItemSources", cl);
            Class<?> slotCls = loadClass("com.aetherianartificer.townstead.hunger.NearbyItemSources$ContainerSlot", cl);
            h.findBestNearbySlot = findNearbySlotMethod(sourcesCls);
            h.findBestNearbyDrinkSlot = findNearbyDrinkSlotMethod(sourcesCls);
            h.extractOne = method(sourcesCls, "extractOne", ServerLevel.class, slotCls);
            h.slotPos = method(slotCls, "pos");

            Class<?> consumeCls = loadClass("com.aetherianartificer.townstead.hunger.VillagerConsumptionManager", cl);
            h.isConsuming = singleVillagerParamMethod(consumeCls, "isConsuming");
            h.applyConsumption = findApplyConsumptionMethod(consumeCls, needsCls);
            h.getConsumptionRemainder = method(consumeCls, "getConsumptionRemainder", ItemStack.class);

            Class<?> thermalTargets = loadClass("com.aetherianartificer.townstead.temperature.ThermalReliefTargets", cl);
            Class<?> thermalProfile = loadClass("com.aetherianartificer.townstead.temperature.ThermalProfile", cl);
            Class<?> thermalTarget = loadClass("com.aetherianartificer.townstead.temperature.ThermalReliefTargets$Target", cl);
            if (thermalTargets != null && thermalProfile != null && thermalTarget != null) {
                try {
                    h.thermalDefaultProfile = thermalProfile.getField("DEFAULT").get(null);
                    h.thermalFind = findThermalReliefMethod(thermalTargets, thermalProfile);
                    h.thermalTargetPos = method(thermalTarget, "pos");
                } catch (Throwable ignored) {
                }
            }

            Method nutrition = method(FoodProperties.class, "nutrition");
            if (nutrition == null) {
                nutrition = method(FoodProperties.class, "getNutrition");
            }
            h.foodNutritionMethod = nutrition;

            handles = h;
            return h;
        }
    }

    private static Class<?> loadClass(String dottedName, ClassLoader cl) {
        try {
            return Class.forName(dottedName, false, cl);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method method(Class<?> cls, String name, Class<?>... params) {
        if (cls == null || name == null) {
            return null;
        }
        for (Class<?> p : params) {
            if (p == null) {
                return null;
            }
        }
        try {
            return cls.getMethod(name, params);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method singleVillagerParamMethod(Class<?> cls, String name) {
        if (cls == null) {
            return null;
        }
        try {
            for (Method m : cls.getMethods()) {
                if (m.getName().equals(name)
                        && Modifier.isStatic(m.getModifiers())
                        && m.getParameterCount() == 1
                        && Villager.class.isAssignableFrom(m.getParameterTypes()[0])) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Method findNearbySlotMethod(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        try {
            for (Method m : cls.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals("findBestNearbySlot")
                        && Modifier.isStatic(m.getModifiers())
                        && p.length == 6
                        && p[0] == ServerLevel.class
                        && Villager.class.isAssignableFrom(p[1])
                        && p[2] == int.class
                        && p[3] == int.class
                        && p[4] == Predicate.class
                        && p[5] == ToIntFunction.class) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Method findNearbyDrinkSlotMethod(Class<?> cls) {
        if (cls == null) {
            return null;
        }
        try {
            for (Method m : cls.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals("findBestNearbyDrinkSlot")
                        && Modifier.isStatic(m.getModifiers())
                        && p.length == 6
                        && p[0] == ServerLevel.class
                        && Villager.class.isAssignableFrom(p[1])
                        && p[2] == int.class
                        && p[3] == int.class
                        && p[4] == BlockPos.class
                        && p[5] == ToIntFunction.class) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Method findApplyConsumptionMethod(Class<?> cls, Class<?> needsCls) {
        if (cls == null || needsCls == null) {
            return null;
        }
        try {
            for (Method m : cls.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals("applyConsumption")
                        && Modifier.isStatic(m.getModifiers())
                        && p.length == 4
                        && Villager.class.isAssignableFrom(p[0])
                        && Villager.class.isAssignableFrom(p[1])
                        && p[2] == ItemStack.class
                        && p[3].isAssignableFrom(needsCls)) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Method findThermalReliefMethod(Class<?> cls, Class<?> profileCls) {
        if (cls == null || profileCls == null) {
            return null;
        }
        try {
            for (Method m : cls.getMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals("find")
                        && Modifier.isStatic(m.getModifiers())
                        && p.length == 4
                        && p[0] == ServerLevel.class
                        && Villager.class.isAssignableFrom(p[1])
                        && p[2] == boolean.class
                        && p[3].isAssignableFrom(profileCls)) {
                    return m;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean invokeBool(Method m, Object target, boolean fallback, Object... args) {
        if (m == null) {
            return fallback;
        }
        try {
            Object res = m.invoke(target, args);
            return res instanceof Boolean b ? b : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int invokeInt(Method m, Object target, int fallback, Object... args) {
        if (m == null) {
            return fallback;
        }
        try {
            Object res = m.invoke(target, args);
            return res instanceof Number n ? n.intValue() : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Object invokeObj(Method m, Object target, Object... args) {
        if (m == null) {
            return null;
        }
        try {
            return m.invoke(target, args);
        } catch (Throwable t) {
            McaMobCompat.debug("TownsteadServerBridge invocation failed for {}: {}", m.getName(), t.getMessage());
            return null;
        }
    }
}
