package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.townstead.TownsteadModule;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * Reflectively mirrors Townstead's client-side Roots, life-stage, scale, senior-hair, livery, and
 * state-form data from a hidden character identity onto its detached render view, and releases
 * those entries when the view is replaced, evicted, or cleared.
 *
 * <p>No Townstead type is imported or statically linked anywhere in this mod. Every Townstead class
 * and method handle is looked up by string name at runtime in this single top-level class (with no
 * nested or anonymous classes) so the mod loads cleanly when Townstead is absent and satisfies
 * {@code NoOptionalModStaticLinkTest} and {@code checkJarContents}. Each method is resolved
 * independently so Townstead 0.7.x and 0.8.x releases degrade gracefully when newer APIs are absent.
 */
public final class TownsteadRenderBridge {

    private static final float SCALE_EPSILON = 1.0e-4f;
    private static final double ATTR_SCALE_EPSILON = 1.0e-4d;

    private static volatile boolean bound;
    private static volatile boolean testBound;
    private static volatile boolean failed;
    private static volatile boolean loggedBind;

    // RootClientStore
    private static Method rootCopy;
    private static Method rootStandIn;
    private static Method rootGet;
    private static Method rootResolve;
    private static Method rootSet;
    private static Method rootExpressedGenes;
    private static Method rootMirrorExpressed;
    private static Method rootCarriedVariants;
    private static Method rootSetCarriedVariant;
    private static Method rootRemove;

    // LifeStageScale
    private static Method lifeStageForVillager;
    private static Method lifeStageSetPreview;
    private static Method lifeStageClearPreview;

    // LifeClientStore & LifeClientStore$Snapshot
    private static Method lifeStoreGet;
    private static Method snapshotIsSenior;
    private static Method snapshotSeniorProgress;
    private static Method snapshotCurrentStageIndex;

    // SeniorHairDesat
    private static Method seniorHairSetPreview;
    private static Method seniorHairClearPreview;

    // RigModels
    private static Method rigSetPreviewStage;
    private static Method rigClearPreviewStage;
    private static Method rigBaseFor;
    private static Method rigIsAlternate;

    // LiveryClientStore, LiveryView & LiveryRender
    private static Method liveryOf;
    private static Method liveryPreview;
    private static Method liveryForget;

    // StateFormClient
    private static Method stateFormRig;
    private static Method stateFormCanTalk;
    private static Method stateFormSet;

    // 1.21.1+ vanilla Attributes.SCALE (Holder<Attribute>), absent on 1.20.1
    private static Object scaleAttribute;
    private static Method entityGetAttributeValue;
    private static Method entityGetAttribute;

    // Townstead R ("Talk to Villager") keybind and RPG dialogue screen guards (reflection-only, lazy)
    private static volatile boolean dialogueLookedUp;
    private static Field townsteadTalkKeyField;
    private static Class<?> rpgDialogueScreenClass;
    private static Constructor<?> rpgDialogueScreenCtor;
    private static Field rpgDialogueVillagerField;
    private static Field rpgDialogueUuidField;

    private TownsteadRenderBridge() {
    }

    /** Whether the Townstead module is active (or bound explicitly in a unit test) and has not failed. */
    public static boolean isModuleActive() {
        return !failed && (testBound ? ConfigAccess.bool(McaMobCompatConfig.COMMON.townsteadModule, true)
                : TownsteadModule.isModuleActive());
    }

    /** Whether at least one Townstead client rendering option is enabled while the module is active. */
    static boolean anyOptionEnabled() {
        if (!isModuleActive()) {
            return false;
        }
        return ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadLayers, true)
                || ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadScale, true)
                || ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadLivery, true);
    }

    /** Mirrors Townstead client state from {@code identity} onto {@code view}. Returns true if data was found. */
    static boolean sync(Villager identity, Villager view) {
        if (identity == null || view == null || !isModuleActive()) {
            return false;
        }
        if (!ensureBound()) {
            return false;
        }
        return syncInternal(identity.getId(), identity.getUUID(), identity, view.getId(), view);
    }

    /** Clears all Townstead client entries keyed to {@code view}'s entity id and resets scale attribute if needed. */
    static void release(Villager view) {
        if (!bound || view == null) {
            return;
        }
        releaseInternal(view.getId(), view);
    }

    /** Whether Townstead renders {@code view} using an alternate (non-MCA-villager) species rig. */
    static boolean usesAlternateRig(LivingEntity view) {
        if (view == null) {
            return false;
        }
        return usesAlternateRigInternal(view);
    }

    static boolean usesAlternateRigForTest() {
        return testBound && usesAlternateRigInternal(null);
    }

    private static boolean usesAlternateRigInternal(LivingEntity view) {
        if (!isModuleActive() || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadLayers, true)) {
            return false;
        }
        if (!ensureBound() || rigBaseFor == null || rigIsAlternate == null) {
            return false;
        }
        try {
            Object rig = rigBaseFor.invoke(null, view);
            if (!(rig instanceof String rigBase) || rigBase.isEmpty()) {
                return false;
            }
            return Boolean.TRUE.equals(rigIsAlternate.invoke(null, rigBase));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
            return false;
        }
    }

    /**
     * Returns true when {@code screen} is Townstead's {@code RpgDialogueScreen} opened against a hidden
     * proxy villager whose actor is absent, does not route to MCA, or refuses dialogue right now.
     */
    public static boolean shouldCancelDialogueScreen(Object screen, Level level) {
        if (screen == null
                || !"com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen"
                        .equals(screen.getClass().getName())) {
            return false;
        }
        ensureDialogueHandles(screen.getClass().getClassLoader());
        Entity target = resolveDialogueTarget(screen, level);
        if (!(target instanceof Villager villager)) {
            return false;
        }
        boolean proxy = ProxyPairs.isClientProxy(villager) || GuardProxy.isProxy(villager);
        if (!proxy) {
            return false;
        }
        Mob actor = ProxyPairs.clientGuardOf(villager);
        if (actor == null) {
            actor = GuardProxy.nearbyGuardOf(villager);
        }
        if (actor == null || !actor.isAlive() || actor.isRemoved() || !ProxyPairs.clientRoutes(actor)) {
            return true;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        return (adapter != null && !adapter.clientMayTalk(actor))
                || villager.getTags().contains(GuardProxy.TAG_HOSTILE);
    }

    /**
     * If Townstead's "Talk to Villager" key was pressed this tick while aiming at a bridged mob,
     * consumes the key press and returns the dialogue {@link Screen} to open only when the visible actor
     * is eligible to talk. Returns null otherwise (never opens an empty screen on an ineligible mob).
     */
    public static Screen handleTalkKeyOnBridgedActor(Mob actor, Villager identity) {
        if (actor == null) {
            return null;
        }
        ensureDialogueHandles(TownsteadRenderBridge.class.getClassLoader());
        KeyMapping talk = readTalkKey();
        if (talk == null || !talk.consumeClick()) {
            return null;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        if (identity == null || !actor.isAlive() || actor.isRemoved()
                || !ProxyPairs.clientRoutes(actor)
                || (adapter != null && !adapter.clientMayTalk(actor))
                || identity.getTags().contains(GuardProxy.TAG_HOSTILE)) {
            return null;
        }
        return instantiateDialogueScreen(identity);
    }

    static Screen createDialogueScreenForTest(Villager identity, ClassLoader loader) {
        ensureDialogueHandles(loader);
        return instantiateDialogueScreen(identity);
    }

    private static KeyMapping readTalkKey() {
        Field field = townsteadTalkKeyField;
        if (field == null) {
            return null;
        }
        try {
            Object value = field.get(null);
            return value instanceof KeyMapping mapping ? mapping : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static Screen instantiateDialogueScreen(Villager identity) {
        Constructor<?> ctor = rpgDialogueScreenCtor;
        if (ctor == null || identity == null) {
            return null;
        }
        try {
            Class<?> param = ctor.getParameterTypes()[0];
            if (!param.isInstance(identity)) {
                return null;
            }
            Object screen = ctor.newInstance(identity);
            return screen instanceof Screen s ? s : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private static Entity resolveDialogueTarget(Object screen, Level level) {
        Field vField = rpgDialogueVillagerField;
        if (vField != null) {
            try {
                Object val = vField.get(screen);
                if (val instanceof Entity entity) {
                    return entity;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        Field uField = rpgDialogueUuidField;
        if (uField != null && level != null) {
            try {
                Object val = uField.get(screen);
                if (val instanceof UUID targetUuid) {
                    for (ProxyPairs.Pair pair : ProxyPairs.clientPairs(level).values()) {
                        if (targetUuid.equals(pair.proxy())) {
                            Entity resolved = level.getEntity(pair.proxyId());
                            return resolved != null && targetUuid.equals(resolved.getUUID()) ? resolved : null;
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        return null;
    }

    private static synchronized void ensureDialogueHandles(ClassLoader loader) {
        if (dialogueLookedUp) {
            return;
        }
        if (loader == null) {
            loader = TownsteadRenderBridge.class.getClassLoader();
        }
        Class<?> keybinds = loadClass("com.aetherianartificer.townstead.client.TownsteadKeybinds", loader);
        if (keybinds != null) {
            try {
                Field talk = keybinds.getField("TALK");
                talk.setAccessible(true);
                townsteadTalkKeyField = talk;
            } catch (NoSuchFieldException | RuntimeException | LinkageError ignored) {
                townsteadTalkKeyField = null;
            }
        }
        Class<?> screenCls = loadClass("com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen", loader);
        if (screenCls != null) {
            rpgDialogueScreenClass = screenCls;
            for (Constructor<?> ctor : screenCls.getConstructors()) {
                if (ctor.getParameterCount() == 1 && !ctor.getParameterTypes()[0].isPrimitive()) {
                    rpgDialogueScreenCtor = ctor;
                    break;
                }
            }
            try {
                Field vField = screenCls.getDeclaredField("villager");
                vField.setAccessible(true);
                rpgDialogueVillagerField = vField;
            } catch (NoSuchFieldException | RuntimeException ignored) {
                rpgDialogueVillagerField = null;
            }
            try {
                Field uField = screenCls.getDeclaredField("villagerUUID");
                uField.setAccessible(true);
                rpgDialogueUuidField = uField;
            } catch (NoSuchFieldException | RuntimeException ignored) {
                rpgDialogueUuidField = null;
            }
        }
        dialogueLookedUp = true;
    }

    /** Resets all cached reflection handles and failure state on logout or test cleanup. */
    public static synchronized void reset() {
        clearHandles();
        bound = false;
        testBound = false;
        failed = false;
        loggedBind = false;
    }

    // Package-private test seams: avoid constructing client-world Villager entities in pure unit tests.

    static boolean bindForTest(ClassLoader loader) {
        reset();
        bindFrom(loader);
        bound = true;
        testBound = true;
        return hasAnyTownsteadHandle();
    }

    static boolean syncForTest(int identityId, UUID identityUuid, LivingEntity identity, int viewId) {
        if (!isModuleActive() || !ensureBound()) {
            return false;
        }
        return syncInternal(identityId, identityUuid, identity, viewId, null);
    }

    static void releaseForTest(int viewId) {
        if (!bound) {
            return;
        }
        releaseInternal(viewId, null);
    }

    private static boolean syncInternal(int identityId, UUID identityUuid, LivingEntity identity,
                                        int viewId, LivingEntity view) {
        if (identityId == viewId) {
            return false;
        }
        boolean hasData = false;
        try {
            if (ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadLayers, true)) {
                hasData |= mirrorLayers(identityId, identityUuid, identity, viewId);
            } else {
                clearLayers(viewId);
            }
            if (ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadScale, true)) {
                hasData |= mirrorScale(identity, viewId, view);
            } else {
                clearScale(viewId, view);
            }
            if (ConfigAccess.bool(McaMobCompatConfig.CLIENT.townsteadLivery, true)) {
                hasData |= mirrorLivery(identityId, viewId);
            } else {
                clearLivery(viewId);
            }
            return hasData;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
            return false;
        }
    }

    private static boolean mirrorLayers(int identityId, UUID identityUuid, LivingEntity identity, int viewId)
            throws ReflectiveOperationException {
        boolean hasData = false;

        if (rootCopy != null) {
            rootCopy.invoke(null, identityId, viewId);
            // Must run after copy: copy() transfers STAND_INS from identityId (null for a real villager),
            // which would otherwise overwrite the stand-in UUID just registered for viewId.
            if (rootStandIn != null && identityUuid != null) {
                rootStandIn.invoke(null, viewId, identityUuid);
            }
        } else {
            String rootId = readString(rootGet, identityId);
            if ((rootId == null || rootId.isEmpty()) && identity != null && rootResolve != null) {
                rootId = readString(rootResolve, identity);
            }
            if (rootId != null && !rootId.isEmpty()) {
                if (rootSet != null) {
                    rootSet.invoke(null, viewId, rootId);
                }
            } else if (rootRemove != null) {
                rootRemove.invoke(null, viewId);
            }
            if ((identity != null || testBound) && rootMirrorExpressed != null) {
                rootMirrorExpressed.invoke(null, identity, viewId);
            }
            if (rootCarriedVariants != null && rootSetCarriedVariant != null) {
                Object variants = rootCarriedVariants.invoke(null, identityId);
                if (variants instanceof Map<?, ?> map) {
                    for (Map.Entry<?, ?> entry : map.entrySet()) {
                        if (entry.getKey() instanceof String geneId && entry.getValue() instanceof String variantId) {
                            rootSetCarriedVariant.invoke(null, viewId, geneId, variantId);
                        }
                    }
                }
            }
        }

        String syncedRoot = readString(rootGet, identityId);
        if (syncedRoot != null && !syncedRoot.isEmpty()) {
            hasData = true;
        }
        if (rootExpressedGenes != null) {
            Object expressed = rootExpressedGenes.invoke(null, identityId);
            if (expressed instanceof Collection<?> genes && !genes.isEmpty()) {
                hasData = true;
            }
        }

        Object lifeSnap = lifeStoreGet != null ? lifeStoreGet.invoke(null, identityId) : null;
        if (lifeSnap != null) {
            hasData = true;
            boolean isSenior = snapshotIsSenior != null && Boolean.TRUE.equals(snapshotIsSenior.invoke(lifeSnap));
            if (isSenior && snapshotSeniorProgress != null && seniorHairSetPreview != null) {
                Object progress = snapshotSeniorProgress.invoke(lifeSnap);
                if (progress instanceof Float value) {
                    seniorHairSetPreview.invoke(null, viewId, value);
                }
            } else if (seniorHairClearPreview != null) {
                seniorHairClearPreview.invoke(null, viewId);
            }
            if (rigSetPreviewStage != null && snapshotCurrentStageIndex != null) {
                Object stage = snapshotCurrentStageIndex.invoke(lifeSnap);
                if (stage instanceof Integer stageIndex) {
                    rigSetPreviewStage.invoke(null, viewId, stageIndex);
                }
            }
        } else {
            if (seniorHairClearPreview != null) {
                seniorHairClearPreview.invoke(null, viewId);
            }
            if (rigClearPreviewStage != null) {
                rigClearPreviewStage.invoke(null, viewId);
            }
        }

        if (stateFormSet != null && stateFormRig != null) {
            String rig = readString(stateFormRig, identityId);
            if (rig != null && !rig.isEmpty()) {
                hasData = true;
                boolean canTalk = stateFormCanTalk == null || Boolean.TRUE.equals(stateFormCanTalk.invoke(null, identityId));
                stateFormSet.invoke(null, viewId, rig, canTalk, Map.of());
            } else {
                stateFormSet.invoke(null, viewId, "", true, Map.of());
            }
        }

        return hasData;
    }

    private static void clearLayers(int viewId) throws ReflectiveOperationException {
        if (rootRemove != null) {
            rootRemove.invoke(null, viewId);
        }
        if (seniorHairClearPreview != null) {
            seniorHairClearPreview.invoke(null, viewId);
        }
        if (rigClearPreviewStage != null) {
            rigClearPreviewStage.invoke(null, viewId);
        }
        if (stateFormSet != null) {
            stateFormSet.invoke(null, viewId, "", true, Map.of());
        }
    }

    private static boolean mirrorScale(LivingEntity identity, int viewId, LivingEntity view)
            throws ReflectiveOperationException {
        boolean hasData = false;
        if ((identity != null || testBound) && lifeStageForVillager != null) {
            Object raw = lifeStageForVillager.invoke(null, identity);
            if (raw instanceof Float scale && Math.abs(scale - 1.0f) > SCALE_EPSILON) {
                if (lifeStageSetPreview != null) {
                    lifeStageSetPreview.invoke(null, viewId, scale);
                }
                hasData = true;
            } else if (lifeStageClearPreview != null) {
                lifeStageClearPreview.invoke(null, viewId);
            }
        }
        if (identity != null && view != null && scaleAttribute != null
                && entityGetAttributeValue != null && entityGetAttribute != null) {
            Object rawTarget = entityGetAttributeValue.invoke(identity, scaleAttribute);
            if (rawTarget instanceof Double target) {
                Object attr = entityGetAttribute.invoke(view, scaleAttribute);
                if (attr instanceof AttributeInstance instance
                        && Math.abs(instance.getBaseValue() - target) > ATTR_SCALE_EPSILON) {
                    instance.setBaseValue(target);
                }
                if (Math.abs(target - 1.0d) > ATTR_SCALE_EPSILON) {
                    hasData = true;
                }
            }
        }
        return hasData;
    }

    private static void clearScale(int viewId, LivingEntity view) throws ReflectiveOperationException {
        if (lifeStageClearPreview != null) {
            lifeStageClearPreview.invoke(null, viewId);
        }
        if (view != null && scaleAttribute != null && entityGetAttribute != null) {
            Object attr = entityGetAttribute.invoke(view, scaleAttribute);
            if (attr instanceof AttributeInstance instance
                    && Math.abs(instance.getBaseValue() - 1.0d) > ATTR_SCALE_EPSILON) {
                instance.setBaseValue(1.0d);
            }
        }
    }

    private static boolean mirrorLivery(int identityId, int viewId) throws ReflectiveOperationException {
        if (liveryOf == null || liveryPreview == null) {
            return false;
        }
        Object livery = liveryOf.invoke(null, identityId);
        liveryPreview.invoke(null, viewId, livery);
        return livery != null;
    }

    private static void clearLivery(int viewId) throws ReflectiveOperationException {
        if (liveryPreview != null) {
            liveryPreview.invoke(null, viewId, null);
        }
        if (liveryForget != null) {
            liveryForget.invoke(null, viewId);
        }
    }

    private static void releaseInternal(int viewId, LivingEntity view) {
        try {
            clearLayers(viewId);
            clearScale(viewId, view);
            clearLivery(viewId);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            disable(failure);
        }
    }

    private static String readString(Method method, Object arg) throws ReflectiveOperationException {
        if (method == null) {
            return null;
        }
        Object value = method.invoke(null, arg);
        return value instanceof String s ? s : null;
    }

    private static boolean ensureBound() {
        if (bound) {
            return hasAnyTownsteadHandle();
        }
        if (failed || !isModuleActive()) {
            return false;
        }
        return ensureBoundSync();
    }

    private static synchronized boolean ensureBoundSync() {
        if (bound) {
            return hasAnyTownsteadHandle();
        }
        if (failed || !isModuleActive()) {
            return false;
        }
        bindFrom(TownsteadRenderBridge.class.getClassLoader());
        bound = true;
        boolean ok = hasAnyTownsteadHandle();
        if (!loggedBind) {
            loggedBind = true;
            if (ok) {
                McaMobCompat.LOGGER.info("Townstead render bridge enabled; MCA character views mirror Townstead "
                        + "appearance layers, scale and livery.");
            } else {
                McaMobCompat.LOGGER.warn("Townstead is installed, but none of its expected client stores were found; "
                        + "Townstead layer mirroring is inactive.");
            }
        }
        return ok;
    }

    private static void bindFrom(ClassLoader loader) {
        clearHandles();

        Class<?> rootStore = loadClass("com.aetherianartificer.townstead.client.root.RootClientStore", loader);
        if (rootStore != null) {
            rootCopy = findMethod(rootStore, "copy", int.class, int.class);
            rootStandIn = findMethod(rootStore, "standIn", int.class, UUID.class);
            rootGet = findMethod(rootStore, "get", int.class);
            rootResolve = findMethod(rootStore, "resolve", LivingEntity.class);
            rootSet = findMethod(rootStore, "set", int.class, String.class);
            rootExpressedGenes = findMethod(rootStore, "expressedGenes", int.class);
            rootMirrorExpressed = findMethod(rootStore, "mirrorExpressed", LivingEntity.class, int.class);
            rootCarriedVariants = findMethod(rootStore, "carriedVariants", int.class);
            rootSetCarriedVariant = findMethod(rootStore, "setCarriedVariant", int.class, String.class, String.class);
            rootRemove = findMethod(rootStore, "remove", int.class);
        }

        Class<?> lifeStageScale = loadClass("com.aetherianartificer.townstead.root.LifeStageScale", loader);
        if (lifeStageScale != null) {
            lifeStageForVillager = findMethod(lifeStageScale, "forVillager", Entity.class);
            lifeStageSetPreview = findMethod(lifeStageScale, "setPreviewOverride", int.class, float.class);
            lifeStageClearPreview = findMethod(lifeStageScale, "clearPreviewOverride", int.class);
        }

        Class<?> lifeStore = loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore", loader);
        if (lifeStore != null) {
            lifeStoreGet = findMethod(lifeStore, "get", int.class);
        }
        Class<?> lifeSnapshot = loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore$Snapshot", loader);
        if (lifeSnapshot != null) {
            snapshotIsSenior = findMethod(lifeSnapshot, "isSenior");
            snapshotSeniorProgress = findMethod(lifeSnapshot, "seniorProgress");
            snapshotCurrentStageIndex = findMethod(lifeSnapshot, "currentStageIndex");
        }

        Class<?> seniorHair = loadClass("com.aetherianartificer.townstead.client.skin.SeniorHairDesat", loader);
        if (seniorHair != null) {
            seniorHairSetPreview = findMethod(seniorHair, "setPreviewProgress", int.class, float.class);
            seniorHairClearPreview = findMethod(seniorHair, "clearPreviewProgress", int.class);
        }

        Class<?> rigModels = loadClass("com.aetherianartificer.townstead.client.species.RigModels", loader);
        if (rigModels != null) {
            rigSetPreviewStage = findMethod(rigModels, "setPreviewStage", int.class, int.class);
            rigClearPreviewStage = findMethod(rigModels, "clearPreviewStage", int.class);
            rigBaseFor = findMethod(rigModels, "rigBaseFor", LivingEntity.class);
            rigIsAlternate = findMethod(rigModels, "isAlternate", String.class);
        }

        Class<?> liveryStore = loadClass("com.aetherianartificer.townstead.client.livery.LiveryClientStore", loader);
        Class<?> liveryView = loadClass("com.aetherianartificer.townstead.livery.LiveryView", loader);
        if (liveryStore != null && liveryView != null) {
            liveryOf = findMethod(liveryStore, "of", int.class);
            liveryPreview = findMethod(liveryStore, "preview", int.class, liveryView);
        }
        Class<?> liveryRender = loadClass("com.aetherianartificer.townstead.client.livery.LiveryRender", loader);
        if (liveryRender != null) {
            liveryForget = findDeclaredMethod(liveryRender, "forget", int.class);
        }

        Class<?> stateForm = loadClass("com.aetherianartificer.townstead.client.state.StateFormClient", loader);
        if (stateForm != null) {
            stateFormRig = findMethod(stateForm, "rig", int.class);
            stateFormCanTalk = findMethod(stateForm, "canTalk", int.class);
            stateFormSet = findMethod(stateForm, "set", int.class, String.class, boolean.class, Map.class);
        }

        bindScaleAttribute();
    }

    private static void bindScaleAttribute() {
        try {
            Field scaleField = Attributes.class.getField("SCALE");
            Object holder = scaleField.get(null);
            Class<?> holderClass = Class.forName("net.minecraft.core.Holder", false,
                    Attributes.class.getClassLoader());
            if (holder != null && holderClass.isInstance(holder)) {
                scaleAttribute = holder;
                entityGetAttributeValue = LivingEntity.class.getMethod("getAttributeValue", holderClass);
                entityGetAttribute = LivingEntity.class.getMethod("getAttribute", holderClass);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError absentOrUnbootstrapped) {
            scaleAttribute = null;
            entityGetAttributeValue = null;
            entityGetAttribute = null;
        }
    }

    private static boolean hasAnyTownsteadHandle() {
        return rootCopy != null || rootGet != null || rootSet != null
                || lifeStageSetPreview != null || lifeStoreGet != null
                || seniorHairSetPreview != null || rigBaseFor != null
                || liveryPreview != null || stateFormSet != null;
    }

    private static Class<?> loadClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException | LinkageError absent) {
            return null;
        }
    }

    private static Method findMethod(Class<?> owner, String name, Class<?>... params) {
        try {
            Method method = owner.getMethod(name, params);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException | RuntimeException absent) {
            return null;
        }
    }

    private static Method findDeclaredMethod(Class<?> owner, String name, Class<?>... params) {
        try {
            Method method = owner.getDeclaredMethod(name, params);
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException | RuntimeException absent) {
            return null;
        }
    }

    private static void clearHandles() {
        rootCopy = null;
        rootStandIn = null;
        rootGet = null;
        rootResolve = null;
        rootSet = null;
        rootExpressedGenes = null;
        rootMirrorExpressed = null;
        rootCarriedVariants = null;
        rootSetCarriedVariant = null;
        rootRemove = null;
        lifeStageForVillager = null;
        lifeStageSetPreview = null;
        lifeStageClearPreview = null;
        lifeStoreGet = null;
        snapshotIsSenior = null;
        snapshotSeniorProgress = null;
        snapshotCurrentStageIndex = null;
        seniorHairSetPreview = null;
        seniorHairClearPreview = null;
        rigSetPreviewStage = null;
        rigClearPreviewStage = null;
        rigBaseFor = null;
        rigIsAlternate = null;
        liveryOf = null;
        liveryPreview = null;
        liveryForget = null;
        stateFormRig = null;
        stateFormCanTalk = null;
        stateFormSet = null;
        scaleAttribute = null;
        entityGetAttributeValue = null;
        entityGetAttribute = null;
        dialogueLookedUp = false;
        townsteadTalkKeyField = null;
        rpgDialogueScreenClass = null;
        rpgDialogueScreenCtor = null;
        rpgDialogueVillagerField = null;
        rpgDialogueUuidField = null;
    }

    private static void disable(Throwable failure) {
        if (!failed) {
            failed = true;
            McaMobCompat.LOGGER.warn("Townstead render bridge failed and is off for this session.", failure);
        }
    }
}
