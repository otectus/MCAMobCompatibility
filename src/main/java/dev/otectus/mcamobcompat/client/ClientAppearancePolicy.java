package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsAdapter;
import dev.otectus.mcamobcompat.integration.workers.WorkersAdapter;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

/**
 * Shared client appearance policy deciding whether a bridged actor draws as its MCA person or with
 * its native renderer on this client.
 *
 * <p>Consumed identically by world rendering, portraits, detached previews, species/aquatic overlay
 * layers, and native-render voice rules so every visual and audio path follows one precedence rule.
 */
public final class ClientAppearancePolicy {

    private ClientAppearancePolicy() {
    }

    /**
     * Whether {@code actor} is restricted to its original mod model on this client by
     * {@code rendering.keepOriginalGuardRecruitWorkerModels}. Covers Guard Villagers, Villager
     * Recruits, and Villager Workers (including promoted roles), and leaves Guard Ribbits and other
     * adapters unchanged.
     */
    public static boolean keepsOriginalModel(Mob actor) {
        if (actor == null || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.keepOriginalGuardRecruitWorkerModels, false)) {
            return false;
        }
        return isGuardRecruitOrWorkerOrigin(actor);
    }

    /** Identifies Guard Villagers, Villager Recruits, and Villager Workers by claimant adapter or entity origin. */
    public static boolean isGuardRecruitOrWorkerOrigin(Mob actor) {
        if (actor == null) {
            return false;
        }
        NativeCharacterAdapter claimant = NativeCharacterAdapters.claimant(actor);
        if (claimant != null) {
            return isGuardRecruitOrWorkerAdapter(claimant);
        }
        return isGuardRecruitOrWorkerEntityType(actor.getType());
    }

    /** Pure adapter-identity check for unit tests and live routing. */
    public static boolean isGuardRecruitOrWorkerAdapter(NativeCharacterAdapter adapter) {
        if (adapter == null) {
            return false;
        }
        if (adapter == GuardVillagersAdapter.INSTANCE
                || adapter == RecruitsAdapter.INSTANCE
                || adapter == WorkersAdapter.INSTANCE) {
            return true;
        }
        ResourceLocation id = adapter.id();
        return isGuardRecruitOrWorkerAdapterId(id);
    }

    /** Pure id check (used by {@link #isGuardRecruitOrWorkerAdapter} and unit tests). */
    public static boolean isGuardRecruitOrWorkerAdapterId(ResourceLocation id) {
        if (id == null || !McaMobCompat.MOD_ID.equals(id.getNamespace())) {
            return false;
        }
        String path = id.getPath();
        return "guardvillagers".equals(path) || "recruits".equals(path) || "workers".equals(path);
    }

    /** Fallback namespace check when an adapter claim is unavailable on the client. */
    public static boolean isGuardRecruitOrWorkerEntityType(EntityType<?> type) {
        if (type == null) {
            return false;
        }
        ResourceLocation key = BuiltInRegistries.ENTITY_TYPE.getKey(type);
        if (key == null) {
            return false;
        }
        String ns = key.getNamespace();
        return ModIds.GUARD_VILLAGERS.equals(ns) || ModIds.RECRUITS.equals(ns) || ModIds.WORKERS.equals(ns);
    }

    /**
     * Pure precedence helper (unit-testable without Minecraft entities or live configs).
     * Honors server allowance first, then client {@code mcaAppearance}, then {@code nativeRenderTypes},
     * then {@code keepOriginalGuardRecruitWorkerModels} for Guard Villagers / Recruits / Workers.
     */
    public static boolean resolveShouldRenderAsMca(boolean serverAllowsMcaAppearance,
                                                   boolean clientMcaAppearance,
                                                   boolean drawnNativelyByType,
                                                   boolean keepOriginalModelsFlag,
                                                   boolean isGuardRecruitOrWorker) {
        if (!serverAllowsMcaAppearance || !clientMcaAppearance || drawnNativelyByType) {
            return false;
        }
        return !(keepOriginalModelsFlag && isGuardRecruitOrWorker);
    }

    /** Whether this client should skip MCA appearance substitution for {@code actor}. */
    public static boolean shouldSkipAppearance(Mob actor) {
        if (actor == null) {
            return true;
        }
        return !ConfigAccess.bool(McaMobCompatConfig.CLIENT.mcaAppearance, true)
                || NativeRenderTypes.drawnNatively(actor.getType())
                || keepsOriginalModel(actor);
    }

    /** Whether {@code actor} with client pair {@code pair} should currently render as its MCA person. */
    public static boolean shouldRenderAsMca(Mob actor, ProxyPairs.Pair pair) {
        return pair != null && pair.mcaAppearance() && !shouldSkipAppearance(actor);
    }
}
