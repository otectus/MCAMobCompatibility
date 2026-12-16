package dev.otectus.mcamobcompat.integration.magicrealms;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Pure reflective bridge into Magic Realms and RPG Dialogue.
 *
 * <p>All foreign class-name literals remain strictly at top level inside this class so
 * {@code NoOptionalModStaticLinkTest} and {@code checkJarContents} can isolate them without
 * exposing any nested class or lambda. Dormant on platforms where Magic Realms is not verified.
 */
public final class MagicRealmsReflection {

    private static volatile boolean initialized;
    private static volatile String initError = "";

    private static Class<?> mercenaryClass;
    private static Class<?> tavernKeeperClass;
    private static Class<?> contractDataClass;

    private static Object contractAttachmentType;
    private static Method entityGetDataMethod;

    private static Method cdHasActiveContract;
    private static Method cdIsContractor;
    private static Method cdGetContractorUuid;
    private static Method cdIsPermanent;

    private static Method mercIsSittingInChair;
    private static Method mercIsStunned;
    private static Method mercIsInCombat;
    private static Method mercIsPatrolMode;
    private static Method mercSetPatrolMode;
    private static Method mercGetCombatClassId;
    private static Method mercGetGender;
    private static Method mercGetEntityName;

    private static Method cuOpenAttributesScreen;
    private static Method cuHandleContractInteraction;
    private static Method tkTryToTrade;
    private static Method dialogueOpenMethod;

    private MagicRealmsReflection() {
    }

    private static void ensureInit() {
        if (initialized || !ModIntegrations.magicRealms().isPresent()
                || !dev.otectus.mcamobcompat.integration.PlatformArtifacts.verified("magic_realms")) {
            return;
        }
        synchronized (MagicRealmsReflection.class) {
            if (initialized) {
                return;
            }
            try {
                ClassLoader loader = MagicRealmsReflection.class.getClassLoader();
                mercenaryClass = Class.forName(
                        "net.alshanex.magic_realms.entity.humans.AbstractMercenaryEntity", false, loader);
                tavernKeeperClass = Class.forName(
                        "net.alshanex.magic_realms.entity.tavernkeep.TavernKeeperEntity", false, loader);
                contractDataClass = Class.forName(
                        "net.alshanex.magic_realms.data.ContractData", false, loader);

                Class<?> attachmentsClass = Class.forName(
                        "net.alshanex.magic_realms.registry.MRDataAttachments", false, loader);
                Field contractField = attachmentsClass.getField("CONTRACT_DATA");
                Object supplier = contractField.get(null);
                if (supplier instanceof Supplier<?> s) {
                    contractAttachmentType = s.get();
                }

                if (contractAttachmentType != null) {
                    for (Method m : Entity.class.getMethods()) {
                        if ("getData".equals(m.getName()) && m.getParameterCount() == 1
                                && m.getParameterTypes()[0].isInstance(contractAttachmentType)) {
                            entityGetDataMethod = m;
                            break;
                        }
                    }
                }

                cdHasActiveContract = contractDataClass.getMethod("hasActiveContract", Level.class);
                cdIsContractor = contractDataClass.getMethod("isContractor", UUID.class, Level.class);
                cdGetContractorUuid = optionalMethod(contractDataClass, "getContractorUUID");
                cdIsPermanent = optionalMethod(contractDataClass, "isPermanent");

                mercIsSittingInChair = optionalMethod(mercenaryClass, "isSittingInChair");
                mercIsStunned = optionalMethod(mercenaryClass, "isStunned");
                mercIsInCombat = optionalMethod(mercenaryClass, "isInCombat");
                mercIsPatrolMode = optionalMethod(mercenaryClass, "isPatrolMode");
                mercSetPatrolMode = optionalMethod(mercenaryClass, "setPatrolMode", Boolean.class);
                if (mercSetPatrolMode == null) {
                    mercSetPatrolMode = optionalMethod(mercenaryClass, "setPatrolMode", boolean.class);
                }
                mercGetCombatClassId = optionalMethod(mercenaryClass, "getCombatClassId");
                mercGetGender = optionalMethod(mercenaryClass, "getGender");
                mercGetEntityName = optionalMethod(mercenaryClass, "getEntityName");

                Class<?> contractUtilsClass = Class.forName(
                        "net.alshanex.magic_realms.util.contracts.ContractUtils", false, loader);
                cuOpenAttributesScreen = optionalMethod(
                        contractUtilsClass, "openAttributesScreen", Player.class, mercenaryClass);
                cuHandleContractInteraction = optionalMethod(
                        contractUtilsClass, "handleContractInteraction", Player.class, mercenaryClass, contractDataClass);
                tkTryToTrade = optionalMethod(tavernKeeperClass, "tryToTrade", Player.class);

                try {
                    Class<?> dialogueManager = Class.forName(
                            "net.pixeldreamstudios.rpgdialogue.dialogue.DialogueManager", false, loader);
                    dialogueOpenMethod = optionalMethod(
                            dialogueManager, "open", ServerPlayer.class, ResourceLocation.class, Entity.class);
                } catch (Throwable ignored) {
                    dialogueOpenMethod = null;
                }

                initError = (entityGetDataMethod == null || cuOpenAttributesScreen == null)
                        ? "missing contract attachment or screen method" : "";
            } catch (Throwable failure) {
                initError = failure.getClass().getSimpleName() + ": " + failure.getMessage();
            } finally {
                initialized = true;
            }
        }
    }

    private static Method optionalMethod(Class<?> owner, String name, Class<?>... params) {
        if (owner == null) {
            return null;
        }
        try {
            return owner.getMethod(name, params);
        } catch (NoSuchMethodException | SecurityException ignored) {
            return null;
        }
    }

    public static Optional<String> bindingProblem() {
        if (!ModIntegrations.magicRealms().isActive()) {
            return Optional.empty();
        }
        ensureInit();
        return initError == null || initError.isEmpty() ? Optional.empty() : Optional.of(initError);
    }

    public static boolean isMercenary(Entity entity) {
        ensureInit();
        return mercenaryClass != null && mercenaryClass.isInstance(entity);
    }

    public static boolean isTavernKeeper(Entity entity) {
        ensureInit();
        return tavernKeeperClass != null && tavernKeeperClass.isInstance(entity);
    }

    private static Object contractData(Mob mob) {
        ensureInit();
        if (mob == null || !isMercenary(mob) || contractAttachmentType == null || entityGetDataMethod == null) {
            return null;
        }
        try {
            return entityGetDataMethod.invoke(mob, contractAttachmentType);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean hasActiveContract(Mob mob) {
        Object data = contractData(mob);
        if (data == null || cdHasActiveContract == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(cdHasActiveContract.invoke(data, mob.level()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isContractor(Mob mob, UUID playerUuid) {
        if (playerUuid == null) {
            return false;
        }
        Object data = contractData(mob);
        if (data == null || cdIsContractor == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(cdIsContractor.invoke(data, playerUuid, mob.level()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static UUID contractorUuid(Mob mob) {
        if (!hasActiveContract(mob)) {
            return null;
        }
        Object data = contractData(mob);
        if (data == null || cdGetContractorUuid == null) {
            return null;
        }
        try {
            Object v = cdGetContractorUuid.invoke(data);
            return v instanceof UUID uuid ? uuid : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean isPermanentContract(Mob mob) {
        Object data = contractData(mob);
        if (data == null || cdIsPermanent == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(cdIsPermanent.invoke(data));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isSittingInChair(Mob mob) {
        return invokeBoolean(mob, mercIsSittingInChair);
    }

    public static boolean isStunned(Mob mob) {
        return invokeBoolean(mob, mercIsStunned);
    }

    public static boolean isInCombat(Mob mob) {
        return invokeBoolean(mob, mercIsInCombat);
    }

    public static boolean isPatrolMode(Mob mob) {
        return invokeBoolean(mob, mercIsPatrolMode);
    }

    public static boolean setPatrolMode(Mob mob, boolean patrol) {
        ensureInit();
        if (!isMercenary(mob) || mercSetPatrolMode == null) {
            return false;
        }
        try {
            mercSetPatrolMode.invoke(mob, Boolean.valueOf(patrol));
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static ResourceLocation combatClassId(Mob mob) {
        ensureInit();
        if (!isMercenary(mob) || mercGetCombatClassId == null) {
            return null;
        }
        try {
            Object v = mercGetCombatClassId.invoke(mob);
            return v instanceof ResourceLocation rl ? rl : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String genderName(Mob mob) {
        ensureInit();
        if (!isMercenary(mob) || mercGetGender == null) {
            return "";
        }
        try {
            Object v = mercGetGender.invoke(mob);
            return v instanceof Enum<?> e ? e.name() : (v == null ? "" : v.toString());
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static String entityName(Mob mob) {
        ensureInit();
        if (!isMercenary(mob) || mercGetEntityName == null) {
            return "";
        }
        try {
            Object v = mercGetEntityName.invoke(mob);
            return v instanceof String s ? s : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    public static boolean openMercenaryAttributes(ServerPlayer player, Mob mob) {
        ensureInit();
        if (player == null || !isMercenary(mob) || cuOpenAttributesScreen == null) {
            return false;
        }
        try {
            cuOpenAttributesScreen.invoke(null, player, mob);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean handleMercenaryContractInteract(ServerPlayer player, Mob mob) {
        ensureInit();
        if (player == null || !isMercenary(mob) || cuHandleContractInteraction == null) {
            return false;
        }
        Object data = contractData(mob);
        if (data == null) {
            return false;
        }
        try {
            cuHandleContractInteraction.invoke(null, player, mob, data);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean tryTavernkeepTrade(ServerPlayer player, Mob mob) {
        ensureInit();
        if (player == null || !isTavernKeeper(mob) || tkTryToTrade == null) {
            return false;
        }
        try {
            tkTryToTrade.invoke(mob, player);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean openTavernkeepDialogue(ServerPlayer player, Mob mob) {
        ensureInit();
        if (player == null || !isTavernKeeper(mob)) {
            return false;
        }
        if (dialogueOpenMethod != null) {
            try {
                dialogueOpenMethod.invoke(null, player, McaMobCompat.location("magic_realms", "tavernkeeper"), mob);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return tryTavernkeepTrade(player, mob);
    }

    private static boolean invokeBoolean(Mob mob, Method method) {
        ensureInit();
        if (!isMercenary(mob) || method == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(method.invoke(mob));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
