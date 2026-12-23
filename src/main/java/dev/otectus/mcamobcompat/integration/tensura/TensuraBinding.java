package dev.otectus.mcamobcompat.integration.tensura;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.UUID;

/**
 * Audited reflective binding to Tensura: Reincarnated 2.0.1.5 and ManasCore 4.0.0.2.
 *
 * <p>Holds Tensura's and ManasCore's dotted package names and is the exact allowlist entry for them;
 * names no foreign type. All reads of {@code IExistence}, {@code ITensuraPlayer}, and {@code Races}
 * are strictly read-only — Mob Compat never mutates EP, magicules, skills, race, or Tensura naming state.
 */
public final class TensuraBinding {

    private static volatile boolean probed;
    private static volatile boolean available;
    private static volatile String problem = "";

    private static Class<?> arenaBossClass;
    private static Class<?> genderClass;
    private static Class<?> mountClass;
    private static Class<?> merchantClass;
    private static Class<?> dwarfClass;
    private static Class<?> tamableClass;

    private static Method storagesGetPlayerData;
    private static Method storagesGetExistence;
    private static Method playerGetReputationByType;
    private static Method playerGetReputationById;

    private static Method existenceGetSummoner;
    private static Method existenceGetSummonedSecond;
    private static Method existenceGetPermanentOwner;
    private static Method existenceGetTemporaryOwner;
    private static Method existenceGetName;
    private static Method existenceIsSpiritualForm;
    private static Method existenceIsNameable;

    private static Method raceApiGetRaceFrom;
    private static Method racesGetRace;

    private static Field gameRuleNpcWorking;
    private static Field gameRuleRimuruMode;
    private static Field dwarfReputationConfig;
    private static Field repConfigHostileReputation;

    private static Method merchantGetProfession;
    private static Method merchantIsWorking;
    private static Method merchantWantsToTrade;
    private static Method merchantShouldCancelTrading;
    private static Method merchantStartTrading;
    private static Method merchantGetTradingPlayer;
    private static Method merchantGetMerchantLevel;

    private static Method genderIsMale;
    private static Method genderIsFemale;
    private static Method tamableIsTamedByNonPlayer;

    private TensuraBinding() {
    }

    /** Immutable read-only snapshot of Tensura's {@code IExistence} state. */
    public record ExistenceSnapshot(
            UUID summoner,
            int summonedSeconds,
            UUID permanentOwner,
            UUID temporaryOwner,
            String bestowedName,
            boolean spiritualForm,
            boolean nameable) {

        public static final ExistenceSnapshot EMPTY =
                new ExistenceSnapshot(null, 0, null, null, "", false, false);

        public boolean isSummoned() {
            return summoner != null || summonedSeconds > 0;
        }
    }

    /** Immutable read-only snapshot of {@code TensuraMerchantEntity} state. */
    public record MerchantSnapshot(
            boolean isMerchant,
            String professionId,
            boolean working,
            boolean wantsToTrade,
            boolean busyTrading,
            boolean hasOffers,
            int merchantLevel) {

        public static final MerchantSnapshot NONE = new MerchantSnapshot(false, "", false, false, false, false, 0);
    }

    public static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;
        try {
            ClassLoader cl = TensuraBinding.class.getClassLoader();
            Class<?> storagesCls = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages", false, cl);
            storagesGetPlayerData = storagesCls.getMethod("getPlayerDataFrom", LivingEntity.class);
            storagesGetExistence = storagesCls.getMethod("getExistenceFrom", LivingEntity.class);

            Class<?> playerDataCls = Class.forName("io.github.manasmods.tensura.storage.player.ITensuraPlayer", false, cl);
            playerGetReputationByType = playerDataCls.getMethod("getReputation", EntityType.class);
            playerGetReputationById = playerDataCls.getMethod("getReputation", ResourceLocation.class);

            Class<?> existenceCls = Class.forName("io.github.manasmods.tensura.storage.ep.IExistence", false, cl);
            existenceGetSummoner = existenceCls.getMethod("getSummoner");
            existenceGetSummonedSecond = existenceCls.getMethod("getSummonedSecond");
            existenceGetPermanentOwner = existenceCls.getMethod("getPermanentOwner");
            existenceGetTemporaryOwner = existenceCls.getMethod("getTemporaryOwner");
            existenceGetName = existenceCls.getMethod("getName");
            existenceIsSpiritualForm = existenceCls.getMethod("isSpiritualForm");
            existenceIsNameable = existenceCls.getMethod("isNameable");

            Class<?> raceApiCls = Class.forName("io.github.manasmods.manascore.race.api.RaceAPI", false, cl);
            raceApiGetRaceFrom = raceApiCls.getMethod("getRaceFrom", LivingEntity.class);
            Class<?> racesCls = Class.forName("io.github.manasmods.manascore.race.api.Races", false, cl);
            racesGetRace = racesCls.getMethod("getRace");

            Class<?> rulesCls = Class.forName("io.github.manasmods.tensura.world.TensuraGameRules", false, cl);
            gameRuleNpcWorking = findField(rulesCls, "NPC_WORKING");
            gameRuleRimuruMode = findField(rulesCls, "RIMURU_MODE");

            arenaBossClass = Class.forName("io.github.manasmods.tensura.entity.template.subclass.IArenaBoss", false, cl);
            genderClass = Class.forName("io.github.manasmods.tensura.entity.template.subclass.IGender", false, cl);
            genderIsMale = genderClass.getMethod("isMale");
            genderIsFemale = genderClass.getMethod("isFemale");
            mountClass = Class.forName("io.github.manasmods.tensura.entity.template.subclass.ITensuraMount", false, cl);

            merchantClass = Class.forName("io.github.manasmods.tensura.entity.template.TensuraMerchantEntity", false, cl);
            merchantGetProfession = merchantClass.getMethod("getProfession");
            merchantIsWorking = merchantClass.getMethod("isWorking");
            merchantWantsToTrade = merchantClass.getMethod("wantsToTrade");
            merchantShouldCancelTrading = merchantClass.getDeclaredMethod("shouldCancelTrading", Player.class);
            merchantShouldCancelTrading.setAccessible(true);
            merchantStartTrading = merchantClass.getDeclaredMethod("startTrading", Player.class);
            merchantStartTrading.setAccessible(true);
            merchantGetTradingPlayer = merchantClass.getMethod("getTradingPlayer");
            merchantGetMerchantLevel = merchantClass.getMethod("getMerchantLevel");

            dwarfClass = Class.forName("io.github.manasmods.tensura.entity.human.DwarfEntity", false, cl);
            dwarfReputationConfig = findField(dwarfClass, "REPUTATION_CONFIG");
            if (dwarfReputationConfig != null) {
                repConfigHostileReputation = findField(dwarfReputationConfig.getType(), "hostileReputation");
            }

            tamableClass = Class.forName("io.github.manasmods.tensura.entity.template.TensuraTamableEntity", false, cl);
            tamableIsTamedByNonPlayer = findMethod(tamableClass, "isTamedByNonPlayer");

            available = true;
            problem = "";
        } catch (ClassNotFoundException e) {
            available = false;
            problem = "Tensura or ManasCore classes not present on classpath";
        } catch (Throwable t) {
            available = false;
            problem = "Tensura binding mismatch: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            McaMobCompat.LOGGER.warn("[Tensura] {}", problem);
        }
    }

    public static boolean isAvailable() {
        if (!probed) {
            probe();
        }
        return available;
    }

    public static String problem() {
        if (!probed) {
            probe();
        }
        return problem;
    }

    /**
     * True when Tensura still needs to run its first-join {@code ReincarnationMenu} race selection
     * for {@code player}, so MCA Destiny should wait until race selection finishes (§6.4).
     */
    public static boolean needsInitialRaceSelection(ServerPlayer player) {
        if (!isAvailable() || player == null || raceApiGetRaceFrom == null || racesGetRace == null) {
            return false;
        }
        try {
            if (isBooleanGameRuleTrue(player.level(), gameRuleRimuruMode)) {
                return false;
            }
            Object races = raceApiGetRaceFrom.invoke(null, player);
            if (races == null) {
                return false;
            }
            Object opt = racesGetRace.invoke(races);
            return opt instanceof Optional<?> o && o.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Checks whether {@code player}'s current Tensura standing allows peaceful entry into a dwarf settlement
     * (§7.1: race/reputation gate before spawning into dwarf village).
     */
    public static boolean canEnterDwarfSettlement(ServerPlayer player) {
        if (!isAvailable() || player == null) {
            return true;
        }
        ResourceLocation dwarfId = McaMobCompat.location("tensura", "dwarf");
        OptionalDouble rep = reputation(player, dwarfId);
        if (rep.isEmpty()) {
            return true;
        }
        double hostile = dwarfHostileThreshold();
        return rep.getAsDouble() > hostile;
    }

    public static OptionalDouble reputation(Player player, EntityType<?> type) {
        if (!isAvailable() || player == null || type == null || storagesGetPlayerData == null || playerGetReputationByType == null) {
            return OptionalDouble.empty();
        }
        try {
            Object data = storagesGetPlayerData.invoke(null, player);
            if (data == null) return OptionalDouble.empty();
            Object v = playerGetReputationByType.invoke(data, type);
            return v instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty();
        } catch (Throwable t) {
            return OptionalDouble.empty();
        }
    }

    public static OptionalDouble reputation(Player player, ResourceLocation entityId) {
        if (!isAvailable() || player == null || entityId == null || storagesGetPlayerData == null || playerGetReputationById == null) {
            return OptionalDouble.empty();
        }
        try {
            Object data = storagesGetPlayerData.invoke(null, player);
            if (data == null) return OptionalDouble.empty();
            Object v = playerGetReputationById.invoke(data, entityId);
            return v instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty();
        } catch (Throwable t) {
            return OptionalDouble.empty();
        }
    }

    public static double dwarfHostileThreshold() {
        if (!isAvailable() || dwarfReputationConfig == null || repConfigHostileReputation == null) {
            return -10.0D;
        }
        try {
            Object cfg = dwarfReputationConfig.get(null);
            if (cfg != null) {
                Object val = repConfigHostileReputation.get(cfg);
                if (val instanceof Number n) {
                    return n.doubleValue();
                }
            }
        } catch (Throwable ignored) {
        }
        return -10.0D;
    }

    public static boolean isArenaBoss(Entity entity) {
        return isAvailable() && entity != null && arenaBossClass != null && arenaBossClass.isInstance(entity);
    }

    public static boolean isTensuraMount(Entity entity) {
        return isAvailable() && entity != null && mountClass != null && mountClass.isInstance(entity);
    }

    public static boolean isTamedByNonPlayer(Entity entity) {
        if (!isAvailable() || entity == null || tamableClass == null || !tamableClass.isInstance(entity)
                || tamableIsTamedByNonPlayer == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(tamableIsTamedByNonPlayer.invoke(entity));
        } catch (Throwable t) {
            return false;
        }
    }

    public static ExistenceSnapshot readExistence(Entity entity) {
        if (!isAvailable() || !(entity instanceof LivingEntity living) || storagesGetExistence == null) {
            return ExistenceSnapshot.EMPTY;
        }
        try {
            Object ex = storagesGetExistence.invoke(null, living);
            if (ex == null) return ExistenceSnapshot.EMPTY;
            UUID summoner = (UUID) existenceGetSummoner.invoke(ex);
            int summonedSec = ((Number) existenceGetSummonedSecond.invoke(ex)).intValue();
            UUID permOwner = (UUID) existenceGetPermanentOwner.invoke(ex);
            UUID tempOwner = (UUID) existenceGetTemporaryOwner.invoke(ex);
            Object nameObj = existenceGetName.invoke(ex);
            String name = nameObj == null ? "" : nameObj.toString();
            boolean spiritual = Boolean.TRUE.equals(existenceIsSpiritualForm.invoke(ex));
            boolean nameable = Boolean.TRUE.equals(existenceIsNameable.invoke(ex));
            return new ExistenceSnapshot(summoner, summonedSec, permOwner, tempOwner, name, spiritual, nameable);
        } catch (Throwable t) {
            return ExistenceSnapshot.EMPTY;
        }
    }

    public static MerchantSnapshot readMerchant(Entity entity) {
        if (!isAvailable() || entity == null || merchantClass == null || !merchantClass.isInstance(entity)) {
            return MerchantSnapshot.NONE;
        }
        try {
            String profId = "";
            Object prof = merchantGetProfession.invoke(entity);
            if (prof instanceof VillagerProfession vp) {
                ResourceLocation key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(vp);
                profId = key == null ? vp.toString() : key.toString();
            } else if (prof != null) {
                profId = prof.toString();
            }
            boolean working = Boolean.TRUE.equals(merchantIsWorking.invoke(entity));
            boolean wants = Boolean.TRUE.equals(merchantWantsToTrade.invoke(entity));
            Object trader = merchantGetTradingPlayer.invoke(entity);
            boolean busy = trader != null;
            boolean hasOffers = false;
            if (entity instanceof Merchant m) {
                MerchantOffers offers = m.getOffers();
                hasOffers = offers != null && !offers.isEmpty();
            }
            int lvl = ((Number) merchantGetMerchantLevel.invoke(entity)).intValue();
            return new MerchantSnapshot(true, profId, working, wants, busy, hasOffers, lvl);
        } catch (Throwable t) {
            return MerchantSnapshot.NONE;
        }
    }

    public static boolean shouldCancelTrading(Mob actor, Player player) {
        if (!isAvailable() || actor == null || player == null || merchantClass == null
                || !merchantClass.isInstance(actor) || merchantShouldCancelTrading == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(merchantShouldCancelTrading.invoke(actor, player));
        } catch (Throwable t) {
            return true; // fail closed if native check throws
        }
    }

    public static boolean startNativeTrade(Mob actor, ServerPlayer player) {
        if (!isAvailable() || actor == null || player == null || merchantClass == null
                || !merchantClass.isInstance(actor) || merchantStartTrading == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(merchantStartTrading.invoke(actor, player));
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isNpcWorkingEnabled(Level level) {
        return isBooleanGameRuleTrue(level, gameRuleNpcWorking);
    }

    /** Returns {@code Optional.of(true)} for female, {@code Optional.of(false)} for male, empty if unknown. */
    public static Optional<Boolean> isFemale(Entity entity) {
        if (!isAvailable() || entity == null || genderClass == null || !genderClass.isInstance(entity)) {
            return Optional.empty();
        }
        try {
            if (Boolean.TRUE.equals(genderIsFemale.invoke(entity))) {
                return Optional.of(true);
            }
            if (Boolean.TRUE.equals(genderIsMale.invoke(entity))) {
                return Optional.of(false);
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    @SuppressWarnings("unchecked")
    private static boolean isBooleanGameRuleTrue(Level level, Field keyField) {
        if (level == null || keyField == null) {
            return false;
        }
        try {
            Object key = keyField.get(null);
            if (key instanceof GameRules.Key<?> ruleKey) {
                return level.getGameRules().getBoolean((GameRules.Key<GameRules.BooleanValue>) ruleKey);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Field findField(Class<?> cls, String name) {
        try {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            Method m = cls.getMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static void resetForTest() {
        probed = false;
        available = false;
        problem = "";
    }
}
