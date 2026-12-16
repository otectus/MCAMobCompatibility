package dev.otectus.mcamobcompat.integration.bountiful;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.IntegrationModule;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reflective bridge for Bountiful Villager ({@code bountiful_npc}) and optional P1nero's Dialog
 * Lib ({@code p1nero_dl}) on Forge 1.20.1.
 *
 * <p>All foreign class-name literals live exclusively at top level in this class so static-linkage
 * verification covers the exact top-level class file.
 */
public final class BountifulVillagerBridge {

    public static final ResourceLocation RECEPTIONIST_PROFESSION =
            McaMobCompat.location(ModIds.BOUNTIFUL_NPC, "receptionist");
    public static final String BOARD_TAG_PREFIX = "bountiful_npc:board=";

    private static final Map<Object, Boolean> PROXY_MARKERS = new IdentityHashMap<>();

    private static volatile boolean p1neroExtensionsRegistered;
    private static volatile boolean guildInit;
    private static Method isWaitingForBoardMethod;

    private BountifulVillagerBridge() {
    }

    public static boolean isP1neroDialogLoaded() {
        return IntegrationModule.isModLoaded(ModIds.P1NERO_DL);
    }

    public static boolean isReceptionist(Villager villager) {
        if (villager == null) {
            return false;
        }
        ResourceLocation profId = BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession());
        return RECEPTIONIST_PROFESSION.equals(profId);
    }

    public static boolean isBoardTag(String tag) {
        return tag != null && tag.startsWith(BOARD_TAG_PREFIX);
    }

    public static boolean bindGuildBoardIfWaiting(Villager villager) {
        if (villager == null || !ModIntegrations.bountifulVillager().isPresent()) {
            return false;
        }
        if (!guildInit) {
            synchronized (BountifulVillagerBridge.class) {
                if (!guildInit) {
                    try {
                        Class<?> grClass = Class.forName(
                                "com.p1nero.bountiful_npc.villager.GuildReceptionist",
                                false, BountifulVillagerBridge.class.getClassLoader());
                        isWaitingForBoardMethod = grClass.getMethod("isWaitingForBoard", Villager.class);
                    } catch (Throwable ignored) {
                        isWaitingForBoardMethod = null;
                    } finally {
                        guildInit = true;
                    }
                }
            }
        }
        if (isWaitingForBoardMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isWaitingForBoardMethod.invoke(null, villager));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Registers MCA villager EntityType aliases for {@code ReceptionistDialogExtension} inside
     * {@code DialogueLib.ENTITY_EXTENSIONS_MAP} when {@code p1nero_dl} is installed so plain clicks
     * open the Receptionist dialogue while sneak-clicks remain free for MCA social access.
     */
    @SuppressWarnings("unchecked")
    public static void registerMcaDialogueExtensionsIfNeeded() {
        if (p1neroExtensionsRegistered || !ModIntegrations.bountifulVillager().isPresent()
                || !isP1neroDialogLoaded()) {
            return;
        }
        synchronized (BountifulVillagerBridge.class) {
            if (p1neroExtensionsRegistered) {
                return;
            }
            try {
                ClassLoader loader = BountifulVillagerBridge.class.getClassLoader();
                Class<?> dialogueLib = Class.forName("com.p1nero.dialog_lib.DialogueLib", false, loader);
                Class<?> extIface = Class.forName(
                        "com.p1nero.dialog_lib.api.entity.IEntityDialogueExtension", false, loader);
                Class<?> receptionistExt = Class.forName(
                        "com.p1nero.bountiful_npc.dialog.ReceptionistDialogExtension", false, loader);

                Field mapField = dialogueLib.getField("ENTITY_EXTENSIONS_MAP");
                if (!(mapField.get(null) instanceof Map<?, ?> rawMap)) {
                    return;
                }
                List<?> vanillaList = (List<?>) rawMap.get(EntityType.VILLAGER);
                if (vanillaList == null || vanillaList.isEmpty()) {
                    // DialogueLib's own enqueueWork may not have populated the map yet.
                    return;
                }
                Object delegate = null;
                for (Object candidate : vanillaList) {
                    if (receptionistExt.isInstance(candidate)) {
                        delegate = candidate;
                        break;
                    }
                }
                if (delegate == null) {
                    return;
                }

                Map<EntityType<?>, List<Object>> extMap = (Map<EntityType<?>, List<Object>>) rawMap;
                int added = 0;
                for (ResourceLocation mcaId : McaEntities.villagerIds()) {
                    EntityType<?> mcaType = BuiltInRegistries.ENTITY_TYPE.getOptional(mcaId).orElse(null);
                    if (mcaType == null || mcaType == EntityType.VILLAGER) {
                        continue;
                    }
                    List<Object> list = extMap.computeIfAbsent(mcaType, k -> new ArrayList<>());
                    boolean already = list.stream().anyMatch(PROXY_MARKERS::containsKey);
                    if (!already) {
                        Object proxy = Proxy.newProxyInstance(
                                extIface.getClassLoader(),
                                new Class<?>[]{extIface},
                                new ExtensionHandler(delegate, mcaType));
                        PROXY_MARKERS.put(proxy, Boolean.TRUE);
                        list.add(proxy);
                        added++;
                    }
                }
                if (added > 0) {
                    McaMobCompat.LOGGER.info(
                            "Registered {} MCA villager P1nero Dialogue Lib extension alias(es) for Bountiful Villager.",
                            added);
                }
                p1neroExtensionsRegistered = true;
            } catch (Throwable failure) {
                McaMobCompat.LOGGER.warn("Could not bridge Bountiful Villager P1nero Dialogue Lib extensions: {}",
                        failure.toString());
                p1neroExtensionsRegistered = true;
            }
        }
    }

    static Object dispatchProxy(Object delegate, EntityType<?> mcaType, Method method, Object[] args)
            throws Throwable {
        String name = method.getName();
        if ("getEntityType".equals(name) && method.getParameterCount() == 0) {
            return mcaType;
        }
        if ("getModId".equals(name) && method.getParameterCount() == 0) {
            return ModIds.BOUNTIFUL_NPC;
        }
        if ("canInteractWith".equals(name) && args != null && args.length == 2) {
            if (!BountifulVillagerModule.isReceptionistBridgeEnabled()) {
                return false;
            }
            Player player = args[0] instanceof Player p ? p : null;
            if (player != null && player.isShiftKeyDown()) {
                return false;
            }
            if (!(args[1] instanceof Villager villager) || !isReceptionist(villager)) {
                return false;
            }
            return true;
        }
        try {
            return method.invoke(delegate, args);
        } catch (InvocationTargetException ite) {
            throw ite.getCause();
        }
    }

    private record ExtensionHandler(Object delegate, EntityType<?> mcaType) implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            return dispatchProxy(delegate, mcaType, method, args);
        }
    }
}
