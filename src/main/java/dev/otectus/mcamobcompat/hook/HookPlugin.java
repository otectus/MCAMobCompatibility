package dev.otectus.mcamobcompat.hook;

import net.minecraftforge.fml.loading.LoadingModList;
import net.minecraftforge.fml.loading.moddiscovery.ModFileInfo;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.nio.file.Files;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The Mixin config plugin for this mod's optional hooks.
 *
 * <p>Two jobs. <b>Before</b>: a hook names its targets as strings, some of which cannot all exist at
 * once (MCA's two package roots) and some of which belong to mods that are not installed. Mixin would
 * look each up and log a warning per miss, indistinguishable in a report from a broken hook; so a
 * target the owning mod's jar does not contain is skipped here, read from the jar's file listing
 * through {@link LoadingModList} without loading anything. The owning mod is known from which hook
 * class asks, so no foreign package name is written here. Anything this plugin cannot decide applies,
 * as it would without a plugin.
 *
 * <p><b>After</b>: an injection that found nothing applies silently, and that must never pass for
 * support. Once a hook is applied to a class, the injected call sites are counted in the transformed
 * bytecode and recorded in {@link Hooks}, which the features that depend on them consult.
 *
 * <p>Deliberately outside the mixin package: a config plugin is constructed before its own
 * configuration's package is processed, and a mixin package may hold nothing but mixins.
 */
public final class HookPlugin implements IMixinConfigPlugin {

    /** Hook class simple name to the mod whose jar must contain its target. */
    private static final Map<String, String> OWNERS = Map.ofEntries(
            Map.entry("AmbushInvasionHook", "ambush"),
            Map.entry("McaCombatTaskHook", "mca"),
            Map.entry("McaCommandHook", "mca"),
            Map.entry("McaDestinyClientHook", "mca"),
            Map.entry("McaDestinyServerHook", "mca"),
            Map.entry("McaDialogueHook", "mca"),
            Map.entry("McaEditorSaveHook", "mca"),
            Map.entry("McaModelAnimationHook", "mca"),
            Map.entry("McaProxyHurtHook", "mca"),
            Map.entry("McaScreenButtonHook", "mca"),
            Map.entry("McaTraderConstraintHook", "mca"),
            Map.entry("RecruitsConversionHook", "recruits"));

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        String simpleMixin = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        String owner = OWNERS.get(simpleMixin);
        if (owner == null) {
            return true;
        }
        Boolean targetPresent = present(owner, targetClassName);
        if ("McaModelAnimationHook".equals(simpleMixin) && isLegacyVillagerModelTarget(targetClassName)) {
            int dot = targetClassName.lastIndexOf('.');
            Boolean playerModelPresent = dot > 0
                    ? present(owner, targetClassName.substring(0, dot + 1) + "VillagerPlayerModel")
                    : null;
            return shouldApplyModelAnimationTarget(targetClassName, targetPresent, playerModelPresent);
        }
        return applies(targetPresent);
    }

    /** Whether a target class name is one of MCA 7.6-7.8.0's legacy villager model classes. */
    static boolean isLegacyVillagerModelTarget(String targetClassName) {
        if (targetClassName == null) {
            return false;
        }
        int dot = targetClassName.lastIndexOf('.');
        String simple = dot >= 0 ? targetClassName.substring(dot + 1) : targetClassName;
        return "VillagerEntityBaseModelMCA".equals(simple) || "VillagerEntityModelMCA".equals(simple);
    }

    /**
     * Gates {@code McaModelAnimationHook} targets so MCA 7.8.1+ hooks {@code VillagerPlayerModel}
     * (and {@code VillagerOverlayModel}) exclusively, while MCA 7.6-7.8.0 retains legacy model targets.
     */
    static boolean shouldApplyModelAnimationTarget(String targetClassName, Boolean targetPresent,
                                                   Boolean playerModelPresent) {
        if (!applies(targetPresent)) {
            return false;
        }
        if (isLegacyVillagerModelTarget(targetClassName) && Boolean.TRUE.equals(playerModelPresent)) {
            return false;
        }
        return true;
    }

    /** Only a definite "not here" skips a target; "cannot tell" applies it. */
    static boolean applies(Boolean present) {
        return present == null || present;
    }

    /** Whether the owning mod's jar contains the class; null when that cannot be determined. */
    static Boolean present(String ownerModId, String targetClassName) {
        try {
            LoadingModList mods = LoadingModList.get();
            if (mods == null) {
                return null;
            }
            ModFileInfo file = mods.getModFileById(ownerModId);
            if (file == null) {
                return Boolean.FALSE;
            }
            return Files.exists(file.getFile().findResource(targetClassName.replace('.', '/') + ".class"));
        } catch (Throwable t) {
            return null;
        }
    }

    /** Whether the current environment is a dedicated server. Safe in uninitialized test harnesses. */
    static boolean isDedicatedServer() {
        try {
            Object dist = net.minecraftforge.fml.loading.FMLEnvironment.dist;
            return dist != null && "DEDICATED_SERVER".equals(String.valueOf(dist));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Whether {@code ownerModId} is loaded in this runtime; returns {@code true} when undecidable in tests. */
    static boolean isOwnerLoaded(String ownerModId) {
        try {
            net.minecraftforge.fml.ModList modList = net.minecraftforge.fml.ModList.get();
            if (modList != null) {
                return modList.isLoaded(ownerModId);
            }
        } catch (Throwable ignored) {
        }
        try {
            LoadingModList mods = LoadingModList.get();
            if (mods != null) {
                return mods.getModFileById(ownerModId) != null;
            }
        } catch (Throwable ignored) {
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        for (Map.Entry<String, Integer> found : countHandlers(targetClass).entrySet()) {
            Hooks.recordInjections(found.getKey(), targetClassName, found.getValue());
        }
    }

    /**
     * How many calls to each of this mod's handlers the transformed class contains. Mixin renames a
     * merged handler but keeps its original name inside the new one, so a fragment match is exact
     * enough: the fragments are this mod's own and prefixed with its id.
     */
    static Map<String, Integer> countHandlers(ClassNode targetClass) {
        Map<String, Integer> counts = new HashMap<>();
        if (targetClass == null || targetClass.methods == null) {
            return counts;
        }
        for (MethodNode method : targetClass.methods) {
            if (method.instructions == null) {
                continue;
            }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(targetClass.name)) {
                    for (String handler : Hooks.HANDLERS.keySet()) {
                        if (call.name.contains(handler)) {
                            counts.merge(handler, 1, Integer::sum);
                        }
                    }
                }
            }
        }
        return counts;
    }
}
