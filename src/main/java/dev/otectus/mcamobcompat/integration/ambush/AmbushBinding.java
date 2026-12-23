package dev.otectus.mcamobcompat.integration.ambush;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Audited reflective binding to Create Aeronautics: AMBUSH 1.2.0.
 *
 * <p>Holds AMBUSH's dotted package names and is the exact allowlist entry for them; names no AMBUSH type.
 * Never retains live {@code Level}, {@code Ship}, or {@code Entity} references across ticks or unloads.
 */
public final class AmbushBinding {

    private static volatile boolean probed;
    private static volatile boolean available;
    private static volatile String problem = "";

    private static Method factionsAvailable;
    private static Method factionsEntityFaction;
    private static Method factionsMayPlayerTargetEntity;
    private static Method factionsRelation;

    private static Method invasionGet;
    private static Method invasionIsObjective;

    private static Method outcomeGet;
    private static Method outcomeObjectiveStatus;

    private static Method entityTypesIsMcaSubstitute;

    private AmbushBinding() {
    }

    public static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;
        try {
            ClassLoader cl = AmbushBinding.class.getClassLoader();

            // Core AMBUSH classes work standalone without Create / Sable installed.
            Class<?> invasionCls = Class.forName("com.tiyunsol.ambush.AmbushInvasionState", false, cl);
            invasionGet = invasionCls.getDeclaredMethod("get", MinecraftServer.class);
            invasionGet.setAccessible(true);
            invasionIsObjective = invasionCls.getDeclaredMethod("isObjective", UUID.class);
            invasionIsObjective.setAccessible(true);

            Class<?> outcomeCls = Class.forName("com.tiyunsol.ambush.EncounterOutcomeTracker", false, cl);
            outcomeGet = outcomeCls.getDeclaredMethod("get", MinecraftServer.class);
            outcomeGet.setAccessible(true);
            outcomeObjectiveStatus = outcomeCls.getDeclaredMethod("objectiveStatus", UUID.class);
            outcomeObjectiveStatus.setAccessible(true);

            Class<?> typesCls = Class.forName("com.tiyunsol.ambush.EncounterEntityTypes", false, cl);
            entityTypesIsMcaSubstitute = typesCls.getDeclaredMethod("isMcaSubstitute", Entity.class);
            entityTypesIsMcaSubstitute.setAccessible(true);

            // AmbushFactions declares methods taking optional Sable ServerSubLevel; bind independently so
            // standalone AMBUSH (without Sable) never fails the core binding with NoClassDefFoundError!
            try {
                Class<?> factionsCls = Class.forName("com.tiyunsol.ambush.AmbushFactions", false, cl);
                factionsAvailable = factionsCls.getMethod("available");
                factionsEntityFaction = factionsCls.getMethod("entityFaction", ServerLevel.class, Entity.class);
                factionsMayPlayerTargetEntity = factionsCls.getMethod("mayPlayerTargetEntity",
                        ServerLevel.class, UUID.class, Entity.class);
                factionsRelation = factionsCls.getMethod("relation", ResourceLocation.class, ResourceLocation.class);
            } catch (Throwable sableAbsent) {
                factionsAvailable = null;
                factionsEntityFaction = null;
                factionsMayPlayerTargetEntity = null;
                factionsRelation = null;
            }

            available = true;
            problem = "";
        } catch (ClassNotFoundException e) {
            available = false;
            problem = "AMBUSH classes not present on classpath";
        } catch (Throwable t) {
            available = false;
            problem = "AMBUSH binding mismatch: " + t.getClass().getSimpleName() + ": " + t.getMessage();
            McaMobCompat.LOGGER.warn("[AMBUSH] {}", problem);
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

    /** Authoritative AMBUSH faction id of {@code entity}, if AMBUSH tracks one. */
    @SuppressWarnings("unchecked")
    public static Optional<ResourceLocation> entityFaction(ServerLevel level, Entity entity) {
        if (!isAvailable() || level == null || entity == null || factionsEntityFaction == null) {
            return Optional.empty();
        }
        try {
            Object res = factionsEntityFaction.invoke(null, level, entity);
            return res instanceof Optional<?> opt ? (Optional<ResourceLocation>) opt : Optional.empty();
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Whether {@code playerId} is permitted to target {@code entity} under AMBUSH's faction rules (true = hostile/targetable). */
    public static Optional<Boolean> mayPlayerTargetEntity(ServerLevel level, UUID playerId, Entity entity) {
        if (!isAvailable() || level == null || playerId == null || entity == null || factionsMayPlayerTargetEntity == null) {
            return Optional.empty();
        }
        try {
            Object res = factionsMayPlayerTargetEntity.invoke(null, level, playerId, entity);
            return res instanceof Boolean b ? Optional.of(b) : Optional.empty();
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Relation name between two AMBUSH factions (e.g. ALLY, NEUTRAL, HOSTILE). */
    public static Optional<String> factionRelation(ResourceLocation a, ResourceLocation b) {
        if (!isAvailable() || a == null || b == null || factionsRelation == null) {
            return Optional.empty();
        }
        try {
            Object rel = factionsRelation.invoke(null, a, b);
            return rel == null ? Optional.empty() : Optional.of(rel.toString());
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Whether {@code entityId} is currently tracked as an active invasion objective in {@code AmbushInvasionState}. */
    public static boolean isInvasionObjective(MinecraftServer server, UUID entityId) {
        if (!isAvailable() || server == null || entityId == null || invasionGet == null || invasionIsObjective == null) {
            return false;
        }
        try {
            Object state = invasionGet.invoke(null, server);
            return state != null && Boolean.TRUE.equals(invasionIsObjective.invoke(state, entityId));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Objective status from {@code EncounterOutcomeTracker} (empty if not tracked or released). */
    public static String objectiveStatus(MinecraftServer server, UUID entityId) {
        if (!isAvailable() || server == null || entityId == null || outcomeGet == null || outcomeObjectiveStatus == null) {
            return "";
        }
        try {
            Object tracker = outcomeGet.invoke(null, server);
            if (tracker == null) {
                return "";
            }
            Object status = outcomeObjectiveStatus.invoke(tracker, entityId);
            return status == null ? "" : status.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** Whether AMBUSH spawned this live MCA villager directly as an {@code ambush_mca_villager_substitute}. */
    public static boolean isMcaSubstitute(Entity entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getPersistentData().contains("ambush_mca_villager_substitute")) {
            return true;
        }
        if (!isAvailable() || entityTypesIsMcaSubstitute == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(entityTypesIsMcaSubstitute.invoke(null, entity));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Resets probe state (tests only). */
    static void resetForTest() {
        probed = false;
        available = false;
        problem = "";
    }
}
