package dev.otectus.mcamobcompat.integration.bountiful;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.npc.Villager;

import java.lang.reflect.Method;

/**
 * Reflective bridge for Bountiful Villager ({@code bountiful_npc}) on NeoForge 1.21.1.
 *
 * <p>All foreign class-name literals live strictly in this class for static-linkage isolation.
 */
public final class BountifulVillagerBridge {

    public static final ResourceLocation RECEPTIONIST_PROFESSION =
            McaMobCompat.location(ModIds.BOUNTIFUL_NPC, "receptionist");
    public static final String BOARD_TAG_PREFIX = "bountiful_npc:board=";

    private static volatile boolean guildInit;
    private static Method isWaitingForBoardMethod;

    private BountifulVillagerBridge() {
    }

    public static boolean isP1neroDialogLoaded() {
        return false;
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

    /** No-op on NeoForge 1.21.1, where {@code bountiful_npc} ships native dialogue instead of {@code p1nero_dl}. */
    public static void registerMcaDialogueExtensionsIfNeeded() {
    }
}
