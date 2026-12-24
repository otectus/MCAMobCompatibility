package dev.otectus.mcamobcompat.mca;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The one place in this mod that knows MCA's <em>class</em> names, and it knows them only as
 * strings. {@link McaEntities} knows MCA's entity ids; this knows its Java package layout.
 *
 * <p><b>Nothing here holds an MCA type.</b> Every handle is a {@link Class}, a {@link Method} or a
 * plain {@link Object}. Naming an MCA type in a field or a method signature -- even in a method that
 * is never called -- makes the JVM fail this class at verification time with a
 * {@code NoClassDefFoundError} on any install without MCA, and the byte-scan tripwires catch string
 * literals rather than types, so they would not warn about it.
 *
 * <p>This is the single class exempted from the dot-form half of
 * {@code NoOptionalModStaticLinkTest} and of {@code checkJarContents}, by exact class-file name. The
 * slash-form scan still applies here as it does everywhere: these are strings, not references.
 *
 * <p><b>Binding rule: only MCA's own member names may be reflected.</b> A name MCA inherits from
 * Minecraft is SRG-named ({@code m_..._}) in production and official-named in a dev run, so it
 * cannot be bound by name at all. {@code getVillagerBrain}, {@code getCurrentJob} and
 * {@code abandonJob} are MCA's own and are safe; anything like {@code tick} or {@code hurt} is not.
 *
 * <p>Resolution is best-effort and never fatal. A missing root leaves the whole binding unavailable;
 * a missing member disables only the feature that needs it, and any throw from a reflective call
 * logs one warning, retires that member for the session, and returns empty.
 *
 * <p><b>Two MCA lines are supported, and they differ.</b> 7.6 ({@code forge.net.mca}) has an enum
 * {@code Personality}; 7.7 ({@code forge.net.conczin.mca}) turned it into a registry type with
 * {@code getId()} and a static {@code get(ResourceLocation)}. Both shapes are handled here, and an
 * identifier MCA does not know is refused rather than guessed at, so a live personality is never
 * overwritten with something MCA would not have picked. Spawn rollback removes the proxy's own
 * family-tree node, and cleans up generated parents only where MCA can say which ones those are
 * ({@code FamilyTreeNode#probablyGenerated()}, present on every build in the probe fleet, 7.6.20
 * included); on a build without it only the proxy's own node goes.
 *
 * <p>Brain <em>memories</em> are not reflected at all: they are vanilla {@code MemoryModuleType}s
 * registered under MCA's namespace, so {@link McaMemories} reaches them by registry id. That is the
 * preferred seam wherever MCA offers one.
 */
public final class McaBinding {

    /**
     * Candidate package roots, newest layout first. MCA moved from {@code net.mca} to
     * {@code net.conczin.mca}, and its Forge build carries a Forgix {@code forge.} prefix on top of
     * either. First hit wins, so a dev run on the older pinned jar and a production server on the
     * newer one both bind.
     */
    private static final String[] PACKAGE_ROOTS = {
            "forge.net.conczin.mca", "forge.net.mca", "net.conczin.mca", "net.mca",
    };

    /** The probe class. Present in every MCA layout, and the anchor for every other member. */
    private static final String VILLAGER_CLASS = ".entity.VillagerEntityMCA";

    /** The world family tree, used only to roll back a proxy whose spawn was rejected. */
    private static final String FAMILY_TREE_CLASS = ".server.world.data.FamilyTree";

    private static volatile boolean resolved;
    private static volatile String packageRoot;
    private static volatile Class<?> villagerClass;

    /** {@code VillagerEntityMCA#getVillagerBrain()}. Null means unavailable. */
    private static volatile Method getVillagerBrain;

    /** {@code VillagerBrain#getCurrentJob()}, off the return type above. Null means unavailable. */
    private static volatile Method getCurrentJob;

    /**
     * {@code VillagerBrain#abandonJob()}. Public and no-arg, so clearing a chore needs neither the
     * {@code Chore} enum nor a player to hand to {@code assignJob}.
     */
    private static volatile Method abandonJob;

    /**
     * {@code VillagerBrain#getPersonality()} and {@code #setPersonality(Personality)}.
     *
     * <p>Read for the bridged guard's identity, written only to migrate a personality this mod
     * rolled before the guard had a proxy. MCA rolls its own on {@code finalizeSpawn}, so an
     * unbound setter costs a migrated guard its old personality and nothing else.
     */
    private static volatile Method getPersonality;
    private static volatile Method setPersonality;

    /** {@code VillagerBrain#getMemories()} -- a map keyed by player UUID -- and the per-player one. */
    private static volatile Method getMemories;
    private static volatile Method getMemoriesForPlayer;

    /** {@code VillagerBrain#getMoveState()}, whose enum constants are MOVE, STAY and FOLLOW. */
    private static volatile Method getMoveState;

    /**
     * {@code VillagerBrain#setMoveState(MoveState, Player)}: puts MCA's own order back to Move when the
     * native mod refused the one it recorded, so MCA's screen never claims an order nobody carries out.
     */
    private static volatile Method setMoveState;

    /** {@code VillagerLike#getGenetics()} and {@code Genetics#getGender()}: an identity's real gender. */
    private static volatile Method getGenetics;
    private static volatile Method getGender;

    /** {@code VillagerEntityMCA#getTraits()} and {@code Traits} management across MCA 7.6/7.7/7.8. */
    private static volatile Method getTraits;
    private static volatile Field leftHandedTraitField;
    private static volatile Method hasTraitMethod;
    private static volatile Method addTraitMethod;
    private static volatile Method removeTraitMethod;
    private static volatile Method getTraitsSetMethod;
    private static volatile Method allTraitsMethod;
    private static volatile Method traitIdMethod;

    /** Residency: how a proxy gets a home village, so the addons that key a deed to one find it. */
    private static volatile Method getResidency;
    private static volatile Method seekHome;
    private static volatile Method getHomeVillage;

    /** {@code Memories#getHearts()}, {@code #modHearts(int)} and {@code #setHearts(int)}. */
    private static volatile Method getHearts;
    private static volatile Method modHearts;
    private static volatile Method setHearts;

    /** 7.7 registry personalities: {@code Personality#getId()} and static {@code #get(ResourceLocation)}. */
    private static volatile Class<?> personalityClass;
    private static volatile Method personalityId;
    private static volatile Method personalityLookup;
    private static volatile Method personalityAll;

    /** {@code VillagerLike} interface and appearance/genetics setters shared with {@code ZombieVillagerEntityMCA}. */
    private static volatile Class<?> villagerLikeClass;
    private static volatile Method villagerLikeSetClothes;
    private static volatile Method villagerLikeSetHair;
    private static volatile Method villagerLikeSetLayeredHair;
    private static volatile Object layeredHairBaseCategory;
    private static volatile Method geneticsSetGene;
    private static volatile Map<String, Object> geneTypes;

    /**
     * {@code EntityCommandHandler#entity}: the villager a command handler belongs to. Read by the command
     * hook, which receives the handler and must know whose order it is.
     */
    private static volatile java.lang.reflect.Field commandHandlerEntity;

    /** {@code VillagerLike#getClothes()} and {@code #setClothes(String)}: a render view's role outfit. */
    private static volatile Method getClothes;
    private static volatile Method setClothes;

    /**
     * {@code VillagerLike#getRawScaleFactor()}: the vertical scale MCA's renderer draws a person at. MCA's
     * 1.21.1 7.7 line names it {@code getRawVerticalScaleFactor()}, and 7.8+ names it
     * {@code getVisualVerticalScaleFactor()}, unchanged in its body.
     */
    private static volatile Method rawScaleFactor;

    /**
     * Optional static {@code VillagerEditorSyncRequest#createEditorPatch(CompoundTag)}: present on MCA
     * 7.7.36+ / 7.8.0+ (null on 7.6 and earlier 7.7 builds), filtering an editor payload down to keys MCA's
     * allowlist accepts.
     */
    private static volatile Method createEditorPatch;

    /**
     * MCA's dialogue: {@code Dialogues#getInstance()}, {@code #getQuestion(String)},
     * {@code Question#getAnswers()}, {@code Answer#getResults()}, static {@code Result#fromJson(JsonObject)},
     * and the condition registry {@code GiftPredicate#register(String, BiFunction, Factory)} with its
     * {@code Condition} and {@code Factory} interfaces, which a {@link java.lang.reflect.Proxy} implements.
     */
    private static volatile Method dialoguesInstance;
    private static volatile Method dialoguesQuestion;
    private static volatile Method questionAnswers;
    private static volatile Method answerResults;

    /**
     * {@code Question#getName()} and {@code Answer#getName()}: which question MCA is listing answers for, and
     * each of its answers in MCA's own order -- what the dialogue-answers hook needs to admit one of MCA's own
     * answers for a role MCA's constraints do not know.
     */
    private static volatile Method questionName;
    private static volatile Method answerName;
    private static volatile Method resultFromJson;
    private static volatile Method resultGetActions;
    private static volatile Method actionsTrigger;
    private static final Map<String, Object> DIALOGUE_SAY_MAIN_CACHE = new ConcurrentHashMap<>();
    private static volatile Method registerCondition;
    private static volatile Class<?> conditionInterface;
    private static volatile Class<?> factoryInterface;

    /**
     * {@code VillagerEntityMCA#getDespawnDelay()} and {@code #setDespawnDelay(int)}: MCA's own mark of a
     * temporary villager. MCA's residency asks {@code requiresHome()}, which is false while the delay is
     * positive, so a visitor's person never takes a home village -- the same rule MCA applies to its own
     * hired adventurers.
     */
    private static volatile Method getDespawnDelay;
    private static volatile Method setDespawnDelay;

    /** {@code Residency#leaveHome()}: how MCA itself takes a villager off a village's residents. */
    private static volatile Method leaveHome;

    /**
     * {@code VillagerEntityMCA#getInteractions()}, its command handler's {@code stopInteracting()} and
     * {@code getInteractingPlayer()}: MCA's own session with the player whose screen is open, closed the
     * way MCA closes it.
     */
    private static volatile Method getInteractions;
    private static volatile Method stopInteracting;
    private static volatile Method getInteractingPlayer;
    private static volatile Field interactingPlayerField;

    /**
     * {@code item.SpecialCaseGift}: the marker MCA's gift handling hands its relationship items to --
     * engagement and wedding rings, the matchmaker's ring -- instead of scoring them as gifts. Each is a
     * permanent commitment, refused for a person whose role cannot keep one.
     */
    private static volatile Class<?> specialCaseGift;

    /**
     * {@code entity.interaction.Constraint.VILLAGE_HAS_SPACE}, as the {@code BiPredicate} it is: MCA's own
     * move-in rule, true when the player's last seen village has room. MCA's dialogue refuses to let a
     * villager stay without it.
     */
    private static volatile java.util.function.BiPredicate<Object, Object> villageSpaceRule;

    /** Its field, bound by shape at start without initialising MCA's enum; read on first use. */
    private static volatile java.lang.reflect.Field villageSpaceField;

    /**
     * {@code Constraint.TRADER} and {@code NOT_TRADER}: MCA's standing for a villager who trades, which its
     * Trade button requires. Bound by shape like the field above; read only inside MCA's own constraint
     * matching, by which time MCA has initialised its enum.
     */
    private static volatile java.lang.reflect.Field traderField;
    private static volatile java.lang.reflect.Field notTraderField;

    /** {@code FamilyTree#get(ServerLevel)}, {@code #getOrEmpty(UUID)}, {@code #remove(UUID)}. */
    private static volatile Method familyGet;
    private static volatile Method familyLookup;
    private static volatile Method familyRemove;
    private static volatile Method familyWillBeRemembered;

    /** {@code Config#getInstance()} and its voice, nameplate, and zombie-villager flags. */
    private static volatile Method configInstance;
    private static volatile Field useMcaVoicesField;
    private static volatile Field useVanillaVoicesField;
    private static volatile Field showNameTagsField;
    private static volatile Field nameTagDistanceField;
    private static volatile Field overwriteOriginalZombieVillagersField;
    private static volatile Field fractionOfVanillaZombiesField;
    private static volatile Field villagerDimensionBlacklistField;
    private static volatile Field villagerTagBlacklistField;
    private static volatile Field allowedSpawnReasonsField;

    /** Lazy client-only lookup of {@code InteractScreen#villager}; never loaded on dedicated servers. */
    private static volatile Class<?> interactScreenClass;
    private static volatile Field interactScreenVillagerField;

    /** Members that failed to bind or were retired, with the reason, for {@code /mcamobcompat mca}. */
    private static final Map<String, String> FAILURES = new ConcurrentHashMap<>();

    private McaBinding() {
    }

    /**
     * Binds against whatever MCA is installed. Called once from {@code FMLCommonSetupEvent}, where
     * every mod has finished loading; repeat calls are no-ops.
     */
    public static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        bindAgainst(McaBinding.class.getClassLoader());
    }

    /**
     * Binds every member against the MCA that {@code loader} can see. {@link #resolve} hands it this
     * class's own loader; {@code McaBindingProbeTest} hands it one loader per build in the family's
     * MCA probe fleet, after {@link #resetForProbe()}, so the members bound here are exactly the ones
     * that test checks against every supported MCA release.
     */
    static synchronized void bindAgainst(ClassLoader loader) {
        Optional<String> root = probeRoot(candidate -> loadVillagerClass(candidate, loader));
        if (root.isEmpty()) {
            return;
        }
        packageRoot = root.get();
        villagerClass = loadVillagerClass(packageRoot, loader).orElse(null);
        if (villagerClass == null) {
            return;
        }

        // The family tree is needed only to undo a proxy spawn that another mod rejected, and it
        // lives beside the villager rather than under it, so it is the one second class name here.
        try {
            Class<?> family = Class.forName(packageRoot + FAMILY_TREE_CLASS, false, loader);
            familyGet = family.getMethod("get", ServerLevel.class);
            familyLookup = family.getMethod("getOrEmpty", UUID.class);
            familyRemove = family.getMethod("remove", UUID.class);
            if (!Modifier.isStatic(familyGet.getModifiers())) {
                familyGet = null;
                warnMissing("FamilyTree.get", new NoSuchMethodException("get is not static"));
            }
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing("FamilyTree", t);
        }

        // The command handler's villager field, for the command hook. Its declared type is the handler's
        // type variable, which erases to Entity; anything else is a different shape.
        try {
            Class<?> handler = Class.forName(packageRoot + ".entity.interaction.EntityCommandHandler", false, loader);
            java.lang.reflect.Field field = handler.getDeclaredField("entity");
            if (!Entity.class.isAssignableFrom(field.getType())) {
                throw new NoSuchFieldException("entity is a " + field.getType().getName());
            }
            field.setAccessible(true);
            commandHandlerEntity = field;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException t) {
            warnMissing("EntityCommandHandler.entity", t);
        }

        try {
            Class<?> marker = Class.forName(packageRoot + ".item.SpecialCaseGift", false, loader);
            if (!marker.isInterface()) {
                throw new ClassNotFoundException("SpecialCaseGift is not an interface");
            }
            specialCaseGift = marker;
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing("SpecialCaseGift", t);
        }

        try {
            // Bound by shape only: reading an enum constant initialises MCA's enum, which waits for first use.
            Class<?> constraint = Class.forName(packageRoot + ".entity.interaction.Constraint", false, loader);
            java.lang.reflect.Field field = constraint.getField("VILLAGE_HAS_SPACE");
            if (!field.isEnumConstant() || !java.util.function.BiPredicate.class.isAssignableFrom(constraint)) {
                throw new NoSuchFieldException("Constraint.VILLAGE_HAS_SPACE is not a BiPredicate constant");
            }
            villageSpaceField = field;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException t) {
            warnMissing("Constraint.VILLAGE_HAS_SPACE", t);
        }

        try {
            Class<?> constraint = Class.forName(packageRoot + ".entity.interaction.Constraint", false, loader);
            java.lang.reflect.Field trader = constraint.getField("TRADER");
            java.lang.reflect.Field notTrader = constraint.getField("NOT_TRADER");
            if (!trader.isEnumConstant() || !notTrader.isEnumConstant()) {
                throw new NoSuchFieldException("Constraint.TRADER or NOT_TRADER is not an enum constant");
            }
            traderField = trader;
            notTraderField = notTrader;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException t) {
            warnMissing("Constraint.TRADER", t);
        }

        // A visitor's temporary mark, and MCA's own interaction session. getInteractions() has a covariant
        // bridge twin, so it is bound by getMethod, which picks the most specific return type.
        getDespawnDelay = typed(villagerClass, "getDespawnDelay", int.class);
        setDespawnDelay = typed(villagerClass, "setDespawnDelay", void.class, int.class);
        getInteractions = typed(villagerClass, "getInteractions", null);
        if (getInteractions != null) {
            stopInteracting = typed(getInteractions.getReturnType(), "stopInteracting", void.class);
            getInteractingPlayer = typed(getInteractions.getReturnType(), "getInteractingPlayer", Optional.class);
            interactingPlayerField = resolveInteractingPlayerField(getInteractions.getReturnType());
        }

        // Clothes and scale: MCA's own VillagerLike defaults, on the villager class.
        getClothes = typed(villagerClass, "getClothes", String.class);
        setClothes = typed(villagerClass, "setClothes", void.class, String.class);
        bindVillagerLikeAppearance(loader);
        String scaleMethod = hasPublicMethod(villagerClass, "getRawScaleFactor") ? "getRawScaleFactor"
                : hasPublicMethod(villagerClass, "getRawVerticalScaleFactor") ? "getRawVerticalScaleFactor"
                : "getVisualVerticalScaleFactor";
        rawScaleFactor = typed(villagerClass, scaleMethod, float.class);

        // Optional editor patch filter introduced on MCA 7.7.36+ / 7.8.0+; legitimately absent on older jars.
        try {
            Class<?> editorRequestClass = Class.forName(packageRoot + ".network.c2s.VillagerEditorSyncRequest", false, loader);
            Method patch = editorRequestClass.getMethod("createEditorPatch", net.minecraft.nbt.CompoundTag.class);
            if (Modifier.isStatic(patch.getModifiers()) && patch.getReturnType() == net.minecraft.nbt.CompoundTag.class) {
                createEditorPatch = patch;
            }
        } catch (ReflectiveOperationException | LinkageError ignored) {
            createEditorPatch = null;
        }

        // Dialogue and its conditions. Each type comes off a bound accessor's return type where it can, so
        // the class names written here are the two the chain starts from.
        try {
            Class<?> dialogues = Class.forName(packageRoot + ".resources.Dialogues", false, loader);
            dialoguesInstance = dialogues.getMethod("getInstance");
            dialoguesQuestion = dialogues.getMethod("getQuestion", String.class);
            Class<?> question = dialoguesQuestion.getReturnType();
            questionAnswers = question.getMethod("getAnswers");
            questionName = typed(question, "getName", String.class);
            Class<?> answer = (Class<?>) ((java.lang.reflect.ParameterizedType) questionAnswers.getGenericReturnType())
                    .getActualTypeArguments()[0];
            answerResults = answer.getMethod("getResults");
            answerName = typed(answer, "getName", String.class);
            Class<?> result = (Class<?>) ((java.lang.reflect.ParameterizedType) answerResults.getGenericReturnType())
                    .getActualTypeArguments()[0];
            resultFromJson = result.getMethod("fromJson", com.google.gson.JsonObject.class);
            resultGetActions = result.getMethod("getActions");
            Class<?> actions = resultGetActions.getReturnType();
            actionsTrigger = actions.getMethod("trigger", villagerClass, ServerPlayer.class);
            if (!Modifier.isStatic(dialoguesInstance.getModifiers()) || !Modifier.isStatic(resultFromJson.getModifiers())) {
                throw new NoSuchMethodException("Dialogues.getInstance or Result.fromJson is not static");
            }
        } catch (ReflectiveOperationException | LinkageError | ClassCastException t) {
            dialoguesInstance = null;
            resultGetActions = null;
            actionsTrigger = null;
            warnMissing("Dialogues", t);
        }
        try {
            Class<?> gifts = Class.forName(packageRoot + ".entity.interaction.gifts.GiftPredicate", false, loader);
            for (Method method : gifts.getMethods()) {
                if (method.getName().equals("register") && method.getParameterCount() == 3
                        && Modifier.isStatic(method.getModifiers())
                        && method.getParameterTypes()[0] == String.class
                        && method.getParameterTypes()[1] == java.util.function.BiFunction.class
                        && method.getParameterTypes()[2].isInterface()) {
                    registerCondition = method;
                    factoryInterface = method.getParameterTypes()[2];
                }
            }
            if (factoryInterface != null) {
                Method parse = findMethod(factoryInterface, "parse", 1);
                conditionInterface = parse == null || !parse.getReturnType().isInterface() ? null : parse.getReturnType();
            }
            if (registerCondition == null || conditionInterface == null) {
                registerCondition = null;
                throw new NoSuchMethodException("GiftPredicate.register(String, BiFunction, Factory)");
            }
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing("GiftPredicate.register", t);
        }

        // One catch per member, so one MCA rename disables one feature rather than all of them.
        try {
            getVillagerBrain = villagerClass.getMethod("getVillagerBrain");
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing("getVillagerBrain", t);
        }
        if (getVillagerBrain == null) {
            return;
        }

        // The brain type comes from that method's return type rather than a second class-name
        // literal: one name to keep in step with MCA instead of two.
        Class<?> brainClass = getVillagerBrain.getReturnType();
        try {
            getCurrentJob = brainClass.getMethod("getCurrentJob");
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing("getCurrentJob", t);
        }
        try {
            abandonJob = brainClass.getMethod("abandonJob");
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing("abandonJob", t);
        }

        // These are looked up by name and arity rather than by signature: their parameter and
        // return types are MCA's own, and naming one here -- even as a Class literal -- would link
        // this class against MCA and defeat the whole design. The types are then read back off the
        // bound methods and checked, so a same-named member with a different shape is refused.
        getPersonality = findMethod(brainClass, "getPersonality", 0);
        if (getPersonality != null) {
            Class<?> type = getPersonality.getReturnType();
            personalityClass = type;
            setPersonality = findMethod(brainClass, "setPersonality", 1);
            if (setPersonality != null && setPersonality.getParameterTypes()[0] != type) {
                warnMissing("setPersonality", new NoSuchMethodException("setPersonality(" + type.getName() + ")"));
                setPersonality = null;
            }
            if (!type.isEnum()) {
                personalityId = typed(type, "getId", ResourceLocation.class);
                personalityLookup = typed(type, "get", Optional.class, ResourceLocation.class);
                if (personalityLookup != null && !Modifier.isStatic(personalityLookup.getModifiers())) {
                    warnMissing("Personality.get", new NoSuchMethodException("get is not static"));
                    personalityLookup = null;
                }
                try {
                    Method all = type.getMethod("all");
                    if (Modifier.isStatic(all.getModifiers()) && java.util.Collection.class.isAssignableFrom(all.getReturnType())) {
                        personalityAll = all;
                    }
                } catch (ReflectiveOperationException | LinkageError ignored) {
                    personalityAll = null;
                }
            }
        }
        getMemories = findMethod(brainClass, "getMemories", 0);
        if (getMemories != null && !Map.class.isAssignableFrom(getMemories.getReturnType())) {
            warnMissing("getMemories", new NoSuchMethodException("getMemories does not return a Map"));
            getMemories = null;
        }
        getMemoriesForPlayer = typed(brainClass, "getMemoriesForPlayer", null, Player.class);
        getMoveState = findMethod(brainClass, "getMoveState", 0);
        if (getMoveState != null && !getMoveState.getReturnType().isEnum()) {
            warnMissing("getMoveState", new NoSuchMethodException("getMoveState is not an enum"));
            getMoveState = null;
        }
        if (getMoveState != null) {
            setMoveState = typed(brainClass, "setMoveState", void.class, getMoveState.getReturnType(), Player.class);
        }

        // Gender lives in the genetics, not in the entity type: MCA's editor can change it on a
        // male_villager, so the type alone is not the person's gender.
        getGenetics = findMethod(villagerClass, "getGenetics", 0);
        if (getGenetics != null) {
            Class<?> geneticsClass = getGenetics.getReturnType();
            getGender = findMethod(geneticsClass, "getGender", 0);
            if (getGender != null && !getGender.getReturnType().isEnum()) {
                warnMissing("getGender", new NoSuchMethodException("getGender is not an enum"));
                getGender = null;
            }
            bindGeneticsSetters(geneticsClass);
        }

        getTraits = findMethod(villagerClass, "getTraits", 0);
        if (getTraits != null) {
            Class<?> traitsClass = getTraits.getReturnType();
            try {
                Field field = traitsClass.getField("LEFT_HANDED");
                if (!Modifier.isStatic(field.getModifiers())) {
                    throw new NoSuchFieldException("Traits.LEFT_HANDED is not static");
                }
                Class<?> traitType = field.getType();
                Method has = typed(traitsClass, "hasTrait", boolean.class, traitType);
                Method add = typed(traitsClass, "addTrait", void.class, traitType);
                Method remove = typed(traitsClass, "removeTrait", void.class, traitType);
                if (has != null && add != null && remove != null) {
                    leftHandedTraitField = field;
                    hasTraitMethod = has;
                    addTraitMethod = add;
                    removeTraitMethod = remove;
                }
                Method getSet = typed(traitsClass, "getTraits", Set.class);
                Method idAccessor = hasPublicMethod(traitType, "getId")
                        ? typed(traitType, "getId", ResourceLocation.class)
                        : typed(traitType, "id", String.class);
                Method allMethod = null;
                if (hasPublicMethod(traitsClass, "all")) {
                    Method candidate = typed(traitsClass, "all", java.util.Collection.class);
                    if (candidate != null && Modifier.isStatic(candidate.getModifiers())) {
                        allMethod = candidate;
                    }
                } else if (hasPublicMethod(traitType, "values")) {
                    Method candidate = typed(traitType, "values", java.util.Collection.class);
                    if (candidate != null && Modifier.isStatic(candidate.getModifiers())) {
                        allMethod = candidate;
                    }
                }
                getTraitsSetMethod = getSet;
                traitIdMethod = idAccessor;
                allTraitsMethod = allMethod;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException t) {
                warnMissing("Traits.LEFT_HANDED", t);
            }
        }

        // Residency, the same way: its type is the accessor's return type, so one MCA name to keep in
        // step. seekHome() is how MCA itself gives a villager a home village (0.2.2); without it a
        // proxy had none, MCA: Crime charged an assault on it to no community, and MCA: Reputation had
        // to fall back to the nearest village by position.
        getResidency = findMethod(villagerClass, "getResidency", 0);
        if (getResidency != null) {
            Class<?> residencyClass = getResidency.getReturnType();
            seekHome = typed(residencyClass,
                    hasPublicMethod(residencyClass, "seekHome") ? "seekHome" : "reconcileVillageMembership", void.class);
            getHomeVillage = typed(residencyClass, "getHomeVillage", Optional.class);
            leaveHome = typed(residencyClass,
                    hasPublicMethod(residencyClass, "leaveHome") ? "leaveHome" : "leaveVillage", void.class);
        }

        // Same trick as the brain class itself: the memories type is the return type of the
        // accessor that hands one out, so there is one MCA name to keep in step instead of two.
        Method perPlayer = getMemoriesForPlayer;
        if (perPlayer != null) {
            Class<?> memoriesClass = perPlayer.getReturnType();
            getHearts = typed(memoriesClass, "getHearts", int.class);
            modHearts = typed(memoriesClass, "modHearts", void.class, int.class);
            setHearts = typed(memoriesClass, "setHearts", void.class, int.class);
        }

        try {
            Class<?> configClass = Class.forName(packageRoot + ".Config", false, loader);
            Method instance = configClass.getMethod("getInstance");
            if (!Modifier.isStatic(instance.getModifiers())) {
                throw new NoSuchMethodException("Config.getInstance is not static");
            }
            Field mcaVoices = configClass.getField("useMCAVoices");
            if (mcaVoices.getType() != boolean.class) {
                throw new NoSuchFieldException("Config.useMCAVoices is a " + mcaVoices.getType().getName());
            }
            Field vanillaVoices = configClass.getField("useVanillaVoices");
            if (vanillaVoices.getType() != boolean.class) {
                throw new NoSuchFieldException("Config.useVanillaVoices is a " + vanillaVoices.getType().getName());
            }
            configInstance = instance;
            useMcaVoicesField = mcaVoices;
            useVanillaVoicesField = vanillaVoices;
            try {
                Field showTags = configClass.getField("showNameTags");
                if (showTags.getType() == boolean.class) {
                    showNameTagsField = showTags;
                }
                Field tagDist = configClass.getField("nameTagDistance");
                if (tagDist.getType() == float.class || tagDist.getType() == double.class || tagDist.getType() == int.class) {
                    nameTagDistanceField = tagDist;
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                showNameTagsField = null;
                nameTagDistanceField = null;
            }
            overwriteOriginalZombieVillagersField = optionalConfigField(configClass, "overwriteOriginalZombieVillagers", boolean.class);
            fractionOfVanillaZombiesField = optionalConfigField(configClass, "fractionOfVanillaZombies", float.class);
            villagerDimensionBlacklistField = optionalConfigField(configClass, "villagerDimensionBlacklist", List.class);
            villagerTagBlacklistField = optionalConfigField(configClass, "villagerTagBlacklist", List.class);
            allowedSpawnReasonsField = optionalConfigField(configClass, "allowedSpawnReasons", List.class);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException t) {
            configInstance = null;
            useMcaVoicesField = null;
            useVanillaVoicesField = null;
            showNameTagsField = null;
            nameTagDistanceField = null;
            overwriteOriginalZombieVillagersField = null;
            fractionOfVanillaZombiesField = null;
            villagerDimensionBlacklistField = null;
            villagerTagBlacklistField = null;
            allowedSpawnReasonsField = null;
            warnMissing("Config.voices", t);
        }
    }

    private static void bindVillagerLikeAppearance(ClassLoader loader) {
        try {
            Class<?> like = Class.forName(packageRoot + ".entity.VillagerLike", false, loader);
            villagerLikeClass = like;
            villagerLikeSetClothes = findExactMethod(like, "setClothes", void.class, String.class);
            villagerLikeSetHair = findExactMethod(like, "setHair", void.class, String.class);
            for (Method method : like.getMethods()) {
                if ("setLayeredHair".equals(method.getName()) && method.getParameterCount() == 2
                        && method.getParameterTypes()[0].isEnum()
                        && method.getParameterTypes()[1] == String.class) {
                    for (Object constant : method.getParameterTypes()[0].getEnumConstants()) {
                        if ("BASE".equals(((Enum<?>) constant).name())) {
                            villagerLikeSetLayeredHair = method;
                            layeredHairBaseCategory = constant;
                            break;
                        }
                    }
                }
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            villagerLikeClass = null;
            villagerLikeSetClothes = null;
            villagerLikeSetHair = null;
            villagerLikeSetLayeredHair = null;
            layeredHairBaseCategory = null;
        }
    }

    private static void bindGeneticsSetters(Class<?> geneticsClass) {
        try {
            Method setGene = null;
            Class<?> geneTypeClass = null;
            for (Method method : geneticsClass.getMethods()) {
                if ("setGene".equals(method.getName()) && method.getParameterCount() == 2
                        && method.getParameterTypes()[1] == float.class) {
                    setGene = method;
                    geneTypeClass = method.getParameterTypes()[0];
                    break;
                }
            }
            if (setGene == null || geneTypeClass == null) {
                return;
            }
            Map<String, Object> types = new HashMap<>();
            for (String fieldName : List.of("SIZE", "WIDTH", "BREAST", "MELANIN", "HEMOGLOBIN",
                    "EUMELANIN", "PHEOMELANIN", "SKIN", "EYE_BRIGHTNESS")) {
                try {
                    Field field = geneticsClass.getField(fieldName);
                    if (Modifier.isStatic(field.getModifiers()) && geneTypeClass.isAssignableFrom(field.getType())) {
                        Object value = field.get(null);
                        if (value != null) {
                            types.put(fieldName, value);
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                }
            }
            if (!types.isEmpty()) {
                geneticsSetGene = setGene;
                geneTypes = Map.copyOf(types);
            }
        } catch (RuntimeException | LinkageError ignored) {
            geneticsSetGene = null;
            geneTypes = null;
        }
    }

    private static Method findExactMethod(Class<?> owner, String name, Class<?> returnType, Class<?>... params) {
        try {
            Method method = owner.getMethod(name, params);
            return returnType == null || returnType.isAssignableFrom(method.getReturnType()) ? method : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    /** Whether the class has a public method of this name taking nothing; asked without a warning. */
    private static boolean hasPublicMethod(Class<?> owner, String name) {
        try {
            owner.getMethod(name);
            return true;
        } catch (ReflectiveOperationException | LinkageError absent) {
            return false;
        }
    }

    /** A public method with exactly these parameter types and, when given, this return type. */
    private static Method typed(Class<?> owner, String name, Class<?> result, Class<?>... parameters) {
        try {
            Method method = owner.getMethod(name, parameters);
            if (result != null && !result.isAssignableFrom(method.getReturnType())) {
                throw new NoSuchMethodException(name + " returns " + method.getReturnType().getName());
            }
            return method;
        } catch (ReflectiveOperationException | LinkageError t) {
            warnMissing(name, t);
            return null;
        }
    }

    /**
     * The one public method of this name and arity, or null with a single warning.
     *
     * <p>By name and arity because every signature involved names an MCA type. MCA has no
     * overloads among these members, so arity is enough to identify them; an ambiguous match is
     * treated as unbound rather than guessed at.
     */
    private static Method findMethod(Class<?> owner, String name, int arity) {
        Method found = null;
        try {
            for (Method candidate : owner.getMethods()) {
                if (candidate.getName().equals(name) && candidate.getParameterCount() == arity) {
                    if (found != null) {
                        found = null;
                        break;
                    }
                    found = candidate;
                }
            }
        } catch (LinkageError t) {
            warnMissing(name, t);
            return null;
        }
        if (found == null) {
            warnMissing(name, new NoSuchMethodException(name + "/" + arity));
        }
        return found;
    }

    /** True when the root and the brain accessor both bound. */
    public static boolean isAvailable() {
        return villagerClass != null && getVillagerBrain != null;
    }

    /** The bound package root, for logs and the {@code /mcamobcompat mca} command. */
    public static Optional<String> packageRoot() {
        return Optional.ofNullable(packageRoot);
    }

    /**
     * The chore this villager is currently running, by enum constant name ({@code NONE},
     * {@code HUNT}, ...), or empty if it is not an MCA villager or the binding is unavailable.
     */
    public static Optional<String> currentChore(Entity entity) {
        Method job = getCurrentJob;
        if (job == null || !isBoundVillager(entity)) {
            return Optional.empty();
        }
        Object brain = brainOf(entity);
        if (brain == null) {
            return Optional.empty();
        }
        try {
            Object current = job.invoke(brain);
            return current instanceof Enum<?> ? Optional.of(((Enum<?>) current).name()) : Optional.empty();
        } catch (Throwable t) {
            getCurrentJob = null;
            retire("getCurrentJob", t);
            return Optional.empty();
        }
    }

    /** Clears this villager's chore. False if it could not be done, for any reason. */
    public static boolean abandonChore(Entity entity) {
        Method abandon = abandonJob;
        if (abandon == null || !isBoundVillager(entity)) {
            return false;
        }
        Object brain = brainOf(entity);
        if (brain == null) {
            return false;
        }
        try {
            abandon.invoke(brain);
            return true;
        } catch (Throwable t) {
            abandonJob = null;
            retire("abandonJob", t);
            return false;
        }
    }

    /**
     * This villager's personality: the lower-case constant name on MCA 7.6 ({@code confident}), the
     * full registry id on 7.7 ({@code mca:confident}). Empty when it is not an MCA villager or the
     * member is unbound.
     */
    public static Optional<String> personality(Entity entity) {
        Method accessor = getPersonality;
        Object brain = boundBrain(entity, accessor);
        if (brain == null) {
            return Optional.empty();
        }
        try {
            return personalityName(accessor.invoke(brain));
        } catch (Throwable t) {
            getPersonality = null;
            retire("getPersonality", t);
            return Optional.empty();
        }
    }

    /** Either personality shape to its string form. Package-private for the unit test. */
    static Optional<String> personalityName(Object value) throws ReflectiveOperationException {
        if (value == null) {
            return Optional.empty();
        }
        if (value instanceof Enum<?> constant) {
            return Optional.of(constant.name().toLowerCase(Locale.ROOT));
        }
        Method reader = value.getClass().getMethod("getId");
        if (reader.getReturnType() != ResourceLocation.class) {
            return Optional.empty();
        }
        Object id = reader.invoke(value);
        return id instanceof ResourceLocation location ? Optional.of(location.toString()) : Optional.empty();
    }

    /**
     * The MCA personality value for this name, or null if MCA does not know it.
     *
     * <p>Accepts a bare name ({@code friendly}), which is what this mod's own roster rolls, or a
     * full id ({@code mca:friendly}, {@code custom:reserved}). A bare name is looked up in MCA's
     * namespace on 7.7 and case-insensitively among the constants on 7.6. Package-private for the
     * unit test.
     */
    static Object resolvePersonality(Class<?> type, String name) throws ReflectiveOperationException {
        if (name == null || name.isBlank()) {
            return null;
        }
        String trimmed = name.trim();
        if (type.isEnum()) {
            String bare = trimmed.contains(":") ? trimmed.substring(trimmed.indexOf(':') + 1) : trimmed;
            for (Object candidate : type.getEnumConstants()) {
                if (((Enum<?>) candidate).name().equalsIgnoreCase(bare)) {
                    return candidate;
                }
            }
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(trimmed.contains(":")
                ? trimmed : "mca:" + trimmed.toLowerCase(Locale.ROOT));
        if (id == null) {
            return null;
        }
        Method lookup = type.getMethod("get", ResourceLocation.class);
        if (!Modifier.isStatic(lookup.getModifiers()) || lookup.getReturnType() != Optional.class) {
            return null;
        }
        Object found = lookup.invoke(null, id);
        Object resolved = found instanceof Optional<?> option ? option.orElse(null) : null;
        return type.isInstance(resolved) ? resolved : null;
    }

    /**
     * Rollable personality identifiers exposed by the installed MCA runtime, in registration order,
     * excluding {@code unassigned}. Bare lowercase path for {@code mca:} built-ins (e.g. {@code crabby});
     * full namespaced id for addon-registered personalities. Empty when MCA is unbound.
     */
    public static List<String> rollablePersonalities() {
        Class<?> type = personalityClass;
        if (type == null) {
            return List.of();
        }
        try {
            return extractRollablePersonalities(type);
        } catch (Throwable ignored) {
            return List.of();
        }
    }

    /** Extracts rollable personality ids from either MCA 7.6's enum or MCA 7.7+/7.8+'s registry class. */
    static List<String> extractRollablePersonalities(Class<?> type) throws ReflectiveOperationException {
        if (type == null) {
            return List.of();
        }
        java.util.LinkedHashSet<String> result = new java.util.LinkedHashSet<>();
        if (type.isEnum()) {
            for (Field field : type.getDeclaredFields()) {
                if (field.isEnumConstant()) {
                    String name = field.getName().toLowerCase(Locale.ROOT);
                    if (!name.isEmpty() && !"unassigned".equals(name)) {
                        result.add(name);
                    }
                }
            }
            return List.copyOf(result);
        }
        Iterable<?> entries = null;
        Method allMethod = personalityAll != null && personalityAll.getDeclaringClass() == type
                ? personalityAll : findStaticAllMethod(type);
        if (allMethod != null) {
            Object raw = allMethod.invoke(null);
            if (raw instanceof Iterable<?> iterable) {
                entries = iterable;
            }
        }
        if (entries == null) {
            try {
                Field registryField = type.getDeclaredField("REGISTRY");
                if (Modifier.isStatic(registryField.getModifiers())) {
                    registryField.setAccessible(true);
                    Object registry = registryField.get(null);
                    if (registry != null) {
                        Method regAll = registry.getClass().getMethod("all");
                        Object raw = regAll.invoke(registry);
                        if (raw instanceof Iterable<?> iterable) {
                            entries = iterable;
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }
        if (entries != null) {
            for (Object entry : entries) {
                Optional<String> rawId = personalityName(entry);
                if (rawId.isEmpty()) {
                    continue;
                }
                String id = rawId.get().trim().toLowerCase(Locale.ROOT);
                if (id.startsWith("mca:")) {
                    id = id.substring("mca:".length());
                }
                if (!id.isEmpty() && !"unassigned".equals(id)) {
                    result.add(id);
                }
            }
        }
        return List.copyOf(result);
    }

    private static Method findStaticAllMethod(Class<?> type) {
        try {
            Method method = type.getMethod("all");
            return Modifier.isStatic(method.getModifiers())
                    && Iterable.class.isAssignableFrom(method.getReturnType()) ? method : null;
        } catch (NoSuchMethodException | RuntimeException ignored) {
            return null;
        }
    }

    /**
     * Deterministically seeds genetics, clothing, and hair on a detached client-side
     * {@code ZombieVillagerEntityMCA} view so visually bridged summoned zombie villagers do not
     * render naked, bald, and at zero-gene minimum scale. Client-safe: never touches server catalogs.
     */
    public static boolean seedDetachedZombieAppearance(Entity entity, UUID seed, boolean female,
                                                       String clothes, String hair) {
        Class<?> like = villagerLikeClass;
        if (entity == null || seed == null || like == null || !like.isInstance(entity)) {
            return false;
        }
        boolean seededAny = false;
        java.util.Random rng = new java.util.Random(
                seed.getMostSignificantBits() * 31L ^ seed.getLeastSignificantBits() ^ 0x5A0B1E4CL);
        Method geneticsGetter = getGenetics;
        Method setGene = geneticsSetGene;
        Map<String, Object> types = geneTypes;
        if (geneticsGetter != null && setGene != null && types != null) {
            try {
                Method entityGenetics = entity.getClass().getMethod("getGenetics");
                Object genetics = entityGenetics.invoke(entity);
                if (genetics != null) {
                    applyGene(setGene, genetics, types.get("SIZE"), 0.38F + rng.nextFloat() * 0.24F);
                    applyGene(setGene, genetics, types.get("WIDTH"), 0.38F + rng.nextFloat() * 0.24F);
                    applyGene(setGene, genetics, types.get("BREAST"), female ? 0.25F + rng.nextFloat() * 0.50F : 0.0F);
                    applyGene(setGene, genetics, types.get("MELANIN"), 0.15F + rng.nextFloat() * 0.70F);
                    applyGene(setGene, genetics, types.get("HEMOGLOBIN"), 0.15F + rng.nextFloat() * 0.70F);
                    applyGene(setGene, genetics, types.get("EUMELANIN"), rng.nextFloat());
                    applyGene(setGene, genetics, types.get("PHEOMELANIN"), rng.nextFloat());
                    applyGene(setGene, genetics, types.get("SKIN"), rng.nextFloat());
                    applyGene(setGene, genetics, types.get("EYE_BRIGHTNESS"), 0.30F + rng.nextFloat() * 0.50F);
                    seededAny = true;
                }
            } catch (Throwable ignored) {
            }
        }
        Method clothesSetter = villagerLikeSetClothes;
        if (clothesSetter != null && clothes != null && !clothes.isEmpty()) {
            try {
                clothesSetter.invoke(entity, clothes);
                seededAny = true;
            } catch (Throwable ignored) {
            }
        }
        if (hair != null && !hair.isEmpty()) {
            Method layeredSetter = villagerLikeSetLayeredHair;
            Object baseCategory = layeredHairBaseCategory;
            if (layeredSetter != null && baseCategory != null) {
                try {
                    layeredSetter.invoke(entity, baseCategory, hair);
                    seededAny = true;
                } catch (Throwable ignored) {
                }
            } else if (villagerLikeSetHair != null) {
                try {
                    villagerLikeSetHair.invoke(entity, hair);
                    seededAny = true;
                } catch (Throwable ignored) {
                }
            }
        }
        if (seededAny) {
            try {
                entity.refreshDimensions();
            } catch (Throwable ignored) {
            }
        }
        return seededAny;
    }

    private static void applyGene(Method setGene, Object genetics, Object geneType, float value) {
        if (geneType == null) {
            return;
        }
        try {
            setGene.invoke(genetics, geneType, value);
        } catch (Throwable ignored) {
        }
    }

    /**
     * Sets this villager's personality. False when the name is not one MCA knows, or the member is
     * unbound -- and in both cases MCA's existing value is left exactly as it was.
     */
    public static boolean setPersonality(Entity entity, String personality) {
        Method setter = setPersonality;
        Object brain = boundBrain(entity, setter);
        if (brain == null || personality == null || personality.isBlank()) {
            return false;
        }
        try {
            Object value = resolvePersonality(setter.getParameterTypes()[0], personality);
            if (value == null) {
                return false;
            }
            setter.invoke(brain, value);
            return true;
        } catch (Throwable t) {
            setPersonality = null;
            retire("setPersonality", t);
            return false;
        }
    }

    /**
     * The villager an MCA command handler belongs to, read from the handler the command hook received.
     * Empty for anything that is not such a handler, or when the member is unbound.
     */
    public static Optional<Entity> commandHandlerEntity(Object handler) {
        java.lang.reflect.Field field = commandHandlerEntity;
        if (field == null || handler == null || !field.getDeclaringClass().isInstance(handler)) {
            return Optional.empty();
        }
        try {
            Object value = field.get(handler);
            return value instanceof Entity entity ? Optional.of(entity) : Optional.empty();
        } catch (Throwable t) {
            commandHandlerEntity = null;
            retire("EntityCommandHandler.entity", t);
            return Optional.empty();
        }
    }

    /** Whether the command hook can tell whose command it received. */
    public static boolean canReadCommandHandler() {
        return commandHandlerEntity != null;
    }

    /** This villager's clothing texture id, as MCA stores it. Empty when unbound. */
    public static Optional<String> clothes(Entity entity) {
        Method accessor = getClothes;
        if (accessor == null || !isBoundVillager(entity)) {
            return Optional.empty();
        }
        try {
            Object value = accessor.invoke(entity);
            return value instanceof String text ? Optional.of(text) : Optional.empty();
        } catch (Throwable t) {
            getClothes = null;
            retire("getClothes", t);
            return Optional.empty();
        }
    }

    /**
     * Sets a villager's clothing texture id through MCA's own setter: a role outfit on a client's detached
     * render view, the outfit a built-in role's new person is born in, and a person's own clothes put back by
     * {@link #keepingClothes}. Never anything else on a person: their own clothes stay theirs.
     */
    public static boolean setClothes(Entity entity, String clothes) {
        Method setter = setClothes;
        if (setter == null || clothes == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            setter.invoke(entity, clothes);
            return true;
        } catch (Throwable t) {
            setClothes = null;
            retire("setClothes", t);
            return false;
        }
    }

    /**
     * Runs a profession change this mod makes on an existing person without letting it re-dress them. MCA
     * dresses a villager for its new job whenever its profession changes on the server -- its
     * {@code setVillagerData} calls {@code randomizeClothes}, outlaws excepted (and on 7.7 not when the
     * clothing is locked) -- but the profession a serving person carries for MCA, or is given back on coming
     * home, is no change of job: the person keeps the clothes they wore. A change MCA itself makes is never
     * routed through here.
     */
    public static void keepingClothes(Entity person, Runnable change) {
        String worn = clothes(person).orElse("");
        change.run();
        if (!worn.isEmpty() && !worn.equals(clothes(person).orElse(""))) {
            setClothes(person, worn);
        }
    }

    /** Whether role outfits can be drawn: MCA's clothes can be read and set by id. */
    public static boolean canDress() {
        return getClothes != null && setClothes != null;
    }

    /** The vertical scale MCA's renderer draws this person at, or 1 when it cannot be read. */
    public static float verticalScale(Entity entity) {
        Method accessor = rawScaleFactor;
        if (accessor == null || !isBoundVillager(entity)) {
            return 1.0F;
        }
        try {
            Object value = accessor.invoke(entity);
            return value instanceof Float scale && Float.isFinite(scale) && scale > 0.0F ? scale : 1.0F;
        } catch (Throwable t) {
            rawScaleFactor = null;
            retire(accessor.getName(), t);
            return 1.0F;
        }
    }

    /** Whether MCA's dialogue can be extended: its questions read, and a condition type registered. */
    public static boolean canExtendDialogue() {
        return dialoguesInstance != null && resultFromJson != null && registerCondition != null
                && conditionInterface != null && factoryInterface != null;
    }

    /**
     * Registers a dialogue condition type with MCA, under this name, evaluated by {@code test}: given the
     * villager, the player and the condition's own JSON, a weight MCA multiplies into the result's chance.
     * Implemented as a {@link java.lang.reflect.Proxy} of MCA's own {@code Condition} and {@code Factory}
     * interfaces, so no MCA type is named. A name MCA already has is left as it is.
     *
     * @return whether the type is registered now
     */
    public static boolean registerDialogueCondition(String name, DialogueCondition test) {
        Method register = registerCondition;
        Class<?> condition = conditionInterface;
        Class<?> factory = factoryInterface;
        if (register == null || condition == null || factory == null || name == null || test == null) {
            return false;
        }
        try {
            ClassLoader loader = condition.getClassLoader();
            java.util.function.BiFunction<com.google.gson.JsonElement, String, Object> parser = (json, key) -> json;
            Object factoryProxy = java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{factory},
                    (proxy, method, args) -> {
                        if (method.getName().equals("parse") && args != null && args.length == 1) {
                            com.google.gson.JsonElement json = args[0] instanceof com.google.gson.JsonElement element
                                    ? element : new com.google.gson.JsonObject();
                            return conditionProxy(loader, condition, json, test);
                        }
                        return objectMethod(proxy, method, args, "mcamobcompat dialogue factory");
                    });
            register.invoke(null, name, parser, factoryProxy);
            return true;
        } catch (Throwable t) {
            registerCondition = null;
            retire("GiftPredicate.register", t);
            return false;
        }
    }

    private static Object conditionProxy(ClassLoader loader, Class<?> condition, com.google.gson.JsonElement json,
                                         DialogueCondition test) {
        return java.lang.reflect.Proxy.newProxyInstance(loader, new Class<?>[]{condition}, (proxy, method, args) -> {
            if (method.getName().equals("test") && args != null && args.length == 3) {
                try {
                    Entity villager = args[0] instanceof Entity entity ? entity : null;
                    net.minecraft.server.level.ServerPlayer player =
                            args[2] instanceof net.minecraft.server.level.ServerPlayer serverPlayer ? serverPlayer : null;
                    return test.weight(villager, player, json);
                } catch (RuntimeException failure) {
                    return 0.0F;
                }
            }
            if (method.isDefault()) {
                return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
            }
            return objectMethod(proxy, method, args, "mcamobcompat dialogue condition");
        });
    }

    private static Object objectMethod(Object proxy, Method method, Object[] args, String label) {
        return switch (method.getName()) {
            case "equals" -> args != null && args.length == 1 && proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            case "toString" -> label;
            default -> throw new UnsupportedOperationException(method.getName());
        };
    }

    /** A dialogue condition this mod evaluates: a weight for one villager, player and JSON condition. */
    @FunctionalInterface
    public interface DialogueCondition {
        float weight(Entity villager, net.minecraft.server.level.ServerPlayer player, com.google.gson.JsonElement json);
    }

    /**
     * Adds results, built by MCA's own {@code Result.fromJson} from these JSON objects, to the first answer of
     * one of MCA's loaded questions. MCA rebuilds its questions on every reload, so this is repeated after
     * each one; {@code marker} lets the caller recognise an answer it already extended.
     *
     * @return how many results were added; -1 when the question is missing or cannot be extended
     */
    public static int addDialogueResults(String question, List<com.google.gson.JsonObject> results,
                                         java.util.Set<Object> alreadyExtended) {
        Method instance = dialoguesInstance;
        if (instance == null || !canExtendDialogue()) {
            return -1;
        }
        try {
            Object dialogues = instance.invoke(null);
            Object found = dialogues == null ? null : dialoguesQuestion.invoke(dialogues, question);
            Object answers = found == null ? null : questionAnswers.invoke(found);
            if (!(answers instanceof List<?> list) || list.isEmpty()) {
                return -1;
            }
            Object answer = list.get(0);
            if (alreadyExtended.contains(answer)) {
                return 0;
            }
            Object current = answerResults.invoke(answer);
            if (!(current instanceof List<?>)) {
                return -1;
            }
            @SuppressWarnings("unchecked")
            List<Object> target = (List<Object>) current;
            List<Object> built = new ArrayList<>();
            for (com.google.gson.JsonObject json : results) {
                built.add(resultFromJson.invoke(null, json));
            }
            target.addAll(built);
            alreadyExtended.add(answer);
            return built.size();
        } catch (UnsupportedOperationException immutable) {
            return -1;
        } catch (Throwable t) {
            dialoguesInstance = null;
            retire("Dialogues", t);
            return -1;
        }
    }

    /**
     * Deterministically runs MCA's {@code say} action for {@code phraseKey} followed by {@code next: "main"}
     * on {@code person} and {@code player}, bypassing weighted random root rolls that can pick {@code first}
     * ({@code remember: "seen"}) or warm greetings for a stranger under surrender or recent redemption.
     */
    public static boolean triggerDialogueSayAndMain(Entity person, ServerPlayer player, String phraseKey) {
        Method factory = resultFromJson;
        Method getActions = resultGetActions;
        Method trigger = actionsTrigger;
        if (factory == null || getActions == null || trigger == null
                || villagerClass == null || !villagerClass.isInstance(person) || player == null || phraseKey == null) {
            return false;
        }
        try {
            Object actions = DIALOGUE_SAY_MAIN_CACHE.get(phraseKey);
            if (actions == null) {
                com.google.gson.JsonObject actionJson = new com.google.gson.JsonObject();
                actionJson.addProperty("say", phraseKey);
                actionJson.addProperty("next", "main");
                com.google.gson.JsonObject root = new com.google.gson.JsonObject();
                root.add("actions", actionJson);
                Object result = factory.invoke(null, root);
                if (result == null) {
                    return false;
                }
                actions = getActions.invoke(result);
                if (actions == null) {
                    return false;
                }
                DIALOGUE_SAY_MAIN_CACHE.putIfAbsent(phraseKey, actions);
            }
            trigger.invoke(actions, person, player);
            return true;
        } catch (Throwable t) {
            actionsTrigger = null;
            DIALOGUE_SAY_MAIN_CACHE.clear();
            retire("Actions.trigger", t);
            return false;
        }
    }

    /** Whether a rejected proxy spawn can be undone in MCA's family tree. */
    public static boolean canRollbackSpawn() {
        return familyGet != null && familyLookup != null && familyRemove != null;
    }

    /**
     * Removes the family-tree node MCA created for a proxy whose spawn was then rejected.
     *
     * <p>The proxy's own node always goes. On 7.7, whose {@code finalizeSpawn} can also generate a
     * pair of parents for a new villager, a parent is removed too -- but only when MCA marks it
     * {@code probablyGenerated()} and its only child is this proxy, so no real villager's family
     * is ever touched. 7.6 has no such marker and generates no parents, so nothing else is done.
     */
    public static void rollbackSpawn(Entity proxy) {
        if (!canRollbackSpawn() || proxy == null || !(proxy.level() instanceof ServerLevel level)) {
            return;
        }
        UUID self = proxy.getUUID();
        try {
            Object tree = familyGet.invoke(null, level);
            Object node = ((Optional<?>) familyLookup.invoke(tree, self)).orElse(null);
            if (node == null) {
                return;
            }
            List<Object> parents = new ArrayList<>(2);
            for (String accessor : List.of("father", "mother")) {
                try {
                    parents.add(node.getClass().getMethod(accessor).invoke(node));
                } catch (NoSuchMethodException absent) {
                    // Nothing to clean up on a layout without parent links.
                }
            }
            familyRemove.invoke(tree, self);
            for (Object parentId : parents) {
                if (!(parentId instanceof UUID id)) {
                    continue;
                }
                Object parent = ((Optional<?>) familyLookup.invoke(tree, id)).orElse(null);
                if (parent == null) {
                    continue;
                }
                Method generated;
                try {
                    generated = parent.getClass().getMethod("probablyGenerated");
                } catch (NoSuchMethodException absent) {
                    continue;
                }
                Object children = parent.getClass().getMethod("children").invoke(parent);
                boolean onlyThisProxy = children instanceof Set<?> set
                        && (set.isEmpty() || (set.size() == 1 && set.contains(self)));
                if (Boolean.TRUE.equals(generated.invoke(parent)) && onlyThisProxy) {
                    familyRemove.invoke(tree, id);
                }
            }
        } catch (Throwable t) {
            retire("FamilyTree rollback", t);
        }
    }

    /**
     * This player's hearts with the villager, read from MCA's own memories.
     *
     * <p>Empty rather than zero when there is nothing to read: a player MCA has no memory of and a
     * player on zero hearts are different facts, and the bridge falls back to its own store for the
     * first one.
     */
    public static OptionalInt hearts(Entity entity, UUID player) {
        Method accessor = getMemories;
        Method reader = getHearts;
        Object brain = boundBrain(entity, accessor);
        if (brain == null || player == null || reader == null) {
            return OptionalInt.empty();
        }
        try {
            Object memories = accessor.invoke(brain);
            if (!(memories instanceof Map<?, ?> map)) {
                return OptionalInt.empty();
            }
            Object forPlayer = map.get(player);
            if (forPlayer == null) {
                return OptionalInt.empty();
            }
            Object value = reader.invoke(forPlayer);
            return value instanceof Number number
                    ? OptionalInt.of(number.intValue())
                    : OptionalInt.empty();
        } catch (Throwable t) {
            getMemories = null;
            retire("getMemories", t);
            return OptionalInt.empty();
        }
    }

    /** Every player MCA has a memory of, with their current hearts. Empty when unbound. */
    public static Map<UUID, Integer> heartSnapshot(Entity entity) {
        Method accessor = getMemories;
        Method reader = getHearts;
        Object brain = boundBrain(entity, accessor);
        if (brain == null || reader == null) {
            return Map.of();
        }
        try {
            Map<UUID, Integer> result = new HashMap<>();
            if (accessor.invoke(brain) instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> memory : map.entrySet()) {
                    if (memory.getKey() instanceof UUID player && memory.getValue() != null
                            && reader.invoke(memory.getValue()) instanceof Number hearts) {
                        result.put(player, hearts.intValue());
                    }
                }
            }
            return Map.copyOf(result);
        } catch (Throwable t) {
            getMemories = null;
            retire("getMemories", t);
            return Map.of();
        }
    }

    /** Moves this player's hearts with the villager. False if it could not be done, for any reason. */
    public static boolean modHearts(Entity entity, Player player, int delta) {
        return modHearts(entity, player, (long) delta);
    }

    /**
     * Moves this player's hearts by a delta that may exceed the int range, saturating rather than
     * wrapping. Uses {@code setHearts} when bound so the result is exact; falls back to
     * {@code modHearts} for a delta that fits.
     */
    public static boolean modHearts(Entity entity, Player player, long delta) {
        Method accessor = getMemoriesForPlayer;
        Object brain = boundBrain(entity, accessor);
        if (brain == null || player == null) {
            return false;
        }
        try {
            Object memories = accessor.invoke(brain, player);
            if (memories == null) {
                return false;
            }
            Method reader = getHearts;
            Method setter = setHearts;
            if (reader != null && setter != null) {
                long previous = ((Number) reader.invoke(memories)).longValue();
                long next = Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, previous + delta));
                setter.invoke(memories, (int) next);
                return true;
            }
            Method mutator = modHearts;
            if (mutator == null || delta < Integer.MIN_VALUE || delta > Integer.MAX_VALUE) {
                return false;
            }
            mutator.invoke(memories, (int) delta);
            return true;
        } catch (Throwable t) {
            getMemoriesForPlayer = null;
            retire("getMemoriesForPlayer", t);
            return false;
        }
    }

    /**
     * The villager's movement intent, by enum constant name ({@code MOVE}, {@code STAY},
     * {@code FOLLOW}), or empty when unbound. This is what the proxy mirrors onto its guard.
     */
    public static Optional<String> moveState(Entity entity) {
        Method accessor = getMoveState;
        Object brain = boundBrain(entity, accessor);
        if (brain == null) {
            return Optional.empty();
        }
        try {
            Object value = accessor.invoke(brain);
            return value instanceof Enum<?> ? Optional.of(((Enum<?>) value).name()) : Optional.empty();
        } catch (Throwable t) {
            getMoveState = null;
            retire("getMoveState", t);
            return Optional.empty();
        }
    }

    /**
     * Sets MCA's own movement order on this villager -- {@code MOVE}, {@code STAY} or {@code FOLLOW} --
     * with no player recorded as the leader. False when unbound or the name is not one of MCA's.
     */
    public static boolean setMoveState(Entity entity, String state) {
        return setMoveState(entity, state, null);
    }

    /**
     * Sets MCA's own movement order on this villager, with {@code leader} as the player a {@code FOLLOW} follows
     * (MCA's own follow memory), as MCA's own Follow command records it; null records nobody. False when unbound or
     * the name is not one of MCA's.
     */
    public static boolean setMoveState(Entity entity, String state, Player leader) {
        Method setter = setMoveState;
        Object brain = boundBrain(entity, setter);
        if (brain == null || state == null) {
            return false;
        }
        try {
            Class<?> type = setter.getParameterTypes()[0];
            for (Object constant : type.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals(state)) {
                    setter.invoke(brain, constant, "FOLLOW".equals(state) ? leader : null);
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            setMoveState = null;
            retire("setMoveState", t);
            return false;
        }
    }

    /**
     * This villager's gender as MCA's genetics record it: {@code MALE}, {@code FEMALE},
     * {@code NEUTRAL} or {@code UNASSIGNED}. Empty when unbound.
     */
    public static Optional<String> gender(Entity entity) {
        Method genetics = getGenetics;
        Method reader = getGender;
        if (genetics == null || reader == null || !isBoundVillager(entity)) {
            return Optional.empty();
        }
        try {
            Object value = reader.invoke(genetics.invoke(entity));
            return value instanceof Enum<?> constant ? Optional.of(constant.name()) : Optional.empty();
        } catch (Throwable t) {
            getGender = null;
            retire("getGender", t);
            return Optional.empty();
        }
    }

    /** Whether left-handedness trait binding is available on this MCA jar. */
    public static boolean canSyncLeftHanded() {
        return getTraits != null && leftHandedTraitField != null
                && hasTraitMethod != null && addTraitMethod != null && removeTraitMethod != null;
    }

    /** Whether {@code entity} currently carries MCA's {@code Traits.LEFT_HANDED} trait, or empty when unbound. */
    public static Optional<Boolean> hasLeftHandedTrait(Entity entity) {
        Method traitsAccessor = getTraits;
        Field traitField = leftHandedTraitField;
        Method has = hasTraitMethod;
        if (traitsAccessor == null || traitField == null || has == null || !isBoundVillager(entity)) {
            return Optional.empty();
        }
        try {
            Object trait = traitField.get(null);
            if (trait == null) {
                return Optional.empty();
            }
            Object traits = traitsAccessor.invoke(entity);
            return traits != null ? Optional.of(Boolean.TRUE.equals(has.invoke(traits, trait))) : Optional.empty();
        } catch (Throwable t) {
            hasTraitMethod = null;
            retire("hasTrait", t);
            return Optional.empty();
        }
    }

    /** Sets or clears MCA's {@code Traits.LEFT_HANDED} trait on {@code entity} (intended for client render views). */
    public static boolean setLeftHandedTrait(Entity entity, boolean leftHanded) {
        Method traitsAccessor = getTraits;
        Field traitField = leftHandedTraitField;
        Method has = hasTraitMethod;
        Method add = addTraitMethod;
        Method remove = removeTraitMethod;
        if (traitsAccessor == null || traitField == null || has == null || add == null || remove == null
                || !isBoundVillager(entity)) {
            return false;
        }
        try {
            Object trait = traitField.get(null);
            Object traits = traitsAccessor.invoke(entity);
            if (trait == null || traits == null) {
                return false;
            }
            boolean current = Boolean.TRUE.equals(has.invoke(traits, trait));
            if (current != leftHanded) {
                if (leftHanded) {
                    add.invoke(traits, trait);
                } else {
                    remove.invoke(traits, trait);
                }
            }
            return true;
        } catch (Throwable t) {
            addTraitMethod = null;
            removeTraitMethod = null;
            retire("setLeftHandedTrait", t);
            return false;
        }
    }

    /**
     * The fields of one of MCA's editor save requests, read from the request object MCA's network
     * handed to the hook: the command, the target's UUID and the payload. Works on both request shapes
     * -- the class with private fields and {@code getData()} of the Forge builds, and the record of the
     * NeoForge builds. The payload is the live tag inside the request, so a sanitised edit of it is
     * what MCA then applies. Empty for anything that is not such a request.
     */
    public static Optional<EditorRequest> editorRequest(Object request) {
        if (request == null) {
            return Optional.empty();
        }
        Class<?> type = request.getClass();
        try {
            Object command = readMember(type, request, "command");
            Object uuid = readMember(type, request, "uuid");
            Object data;
            try {
                data = type.getMethod("getData").invoke(request);
            } catch (NoSuchMethodException absent) {
                data = type.getMethod("data").invoke(request);
            }
            if (command instanceof String text && uuid instanceof UUID id
                    && data instanceof net.minecraft.nbt.CompoundTag tag) {
                return Optional.of(new EditorRequest(text, id, tag));
            }
            return Optional.empty();
        } catch (Throwable t) {
            FAILURES.putIfAbsent("VillagerEditorSyncRequest", t.toString());
            return Optional.empty();
        }
    }

    /**
     * Loads MCA's editor save request class without initialising it, so the editor-save hook -- which
     * Mixin applies as a class is loaded -- has landed or not by the time this mod reports its hooks.
     * NeoForge loads MCA's payload classes only when the first one is used, long after setup. False when
     * the binding found no MCA, or this MCA has no such class.
     */
    public static boolean loadEditorRequestClass() {
        String root = packageRoot;
        if (root == null) {
            return false;
        }
        try {
            Class.forName(root + ".network.c2s.VillagerEditorSyncRequest", false, McaBinding.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError absent) {
            return false;
        }
    }

    /**
     * Loads MCA's two dialogue requests, so the dialogue hook lands -- or is seen not to -- before the start-up
     * report, rather than on the first conversation. Answers whether both exist.
     */
    public static boolean loadDialogueRequestClasses() {
        String root = packageRoot;
        if (root == null) {
            return false;
        }
        try {
            Class.forName(root + ".network.c2s.InteractionDialogueMessage", false, McaBinding.class.getClassLoader());
            Class.forName(root + ".network.c2s.InteractionDialogueInitMessage", false, McaBinding.class.getClassLoader());
            try {
                Class.forName(root + ".network.c2s.InteractionCloseRequest", false, McaBinding.class.getClassLoader());
            } catch (ClassNotFoundException | LinkageError ignored) {
            }
            return true;
        } catch (ClassNotFoundException | LinkageError absent) {
            return false;
        }
    }

    /**
     * Loads MCA 7.7+'s {@code ExtendedMeleeAttackTask} without initialising it, so the combat task hook
     * lands (when Better Mob Combat is present) before the start-up report runs. False on MCA 7.6 or if absent.
     */
    public static boolean loadCombatTaskClass() {
        String root = packageRoot;
        if (root == null) {
            return false;
        }
        try {
            Class.forName(root + ".entity.ai.brain.tasks.ExtendedMeleeAttackTask", false, McaBinding.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError absent) {
            return false;
        }
    }

    /** A record accessor where there is one, the private field of that name where there is not. */
    private static Object readMember(Class<?> type, Object target, String name) throws ReflectiveOperationException {
        try {
            return type.getMethod(name).invoke(target);
        } catch (NoSuchMethodException absent) {
            java.lang.reflect.Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target);
        }
    }

    /** One editor save request: what MCA's editor asked for, and for whom. */
    public record EditorRequest(String command, UUID target, net.minecraft.nbt.CompoundTag data) {
    }

    /**
     * Narrows a rebuilt editor payload in place using MCA's own {@code createEditorPatch} filter when
     * present (MCA 7.7.36+ / 7.8.0+). On 7.8+, {@code VillagerEditorSyncRequest#handleServer} rejects any
     * payload containing keys outside MCA's top-level/MCA allowlist; older MCA builds lack
     * {@code createEditorPatch} and accept the full rebuilt tag unchanged.
     */
    public static void narrowEditorPatch(net.minecraft.nbt.CompoundTag payload) {
        Method filter = createEditorPatch;
        if (filter == null || payload == null) {
            return;
        }
        try {
            if (filter.invoke(null, payload) instanceof net.minecraft.nbt.CompoundTag narrowed) {
                for (String key : Set.copyOf(payload.getAllKeys())) {
                    payload.remove(key);
                }
                for (String key : narrowed.getAllKeys()) {
                    payload.put(key, narrowed.get(key).copy());
                }
            }
        } catch (Throwable t) {
            createEditorPatch = null;
            retire("VillagerEditorSyncRequest.createEditorPatch", t);
        }
    }

    /**
     * Asks MCA to give this villager a home village the way it would any other -- the nearest one
     * whose border reaches it -- and says whether the call could be made. Residency is what every
     * sibling addon keys a deed to: MCA: Reputation and MCA: Crime both resolve a victim's community
     * from it, so a proxy without one was a villager nobody's ledger could charge for.
     */
    public static boolean seekHome(Entity entity) {
        Method seek = seekHome;
        Method accessor = getResidency;
        if (seek == null || accessor == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            Object residency = accessor.invoke(entity);
            if (residency == null) {
                return false;
            }
            seek.invoke(residency);
            return true;
        } catch (Throwable t) {
            seekHome = null;
            retire("seekHome", t);
            return false;
        }
    }

    /** Whether MCA records a home village for this villager; false when unbound or unknown. */
    public static boolean hasHomeVillage(Entity entity) {
        Method home = getHomeVillage;
        Method accessor = getResidency;
        if (home == null || accessor == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            Object residency = accessor.invoke(entity);
            if (residency == null) {
                return false;
            }
            Object value = home.invoke(residency);
            return value instanceof Optional<?> optional && optional.isPresent();
        } catch (Throwable t) {
            getHomeVillage = null;
            retire("getHomeVillage", t);
            return false;
        }
    }

    /** The brain of a bound MCA villager, but only when {@code member} bound too. Null otherwise. */
    // ------------------------------------------------------------------------------- visitors

    /**
     * The despawn delay MCA gives a temporary villager of its own. A visitor's person carries one this
     * large, re-asserted by its pair's heartbeat, so it never runs out while this mod looks after it.
     */
    public static final int VISITOR_DELAY = Integer.MAX_VALUE / 2;

    /** Whether residency can be withheld from a person on this MCA build: the temporary mark binds. */
    public static boolean canMarkVisitors() {
        return getDespawnDelay != null && setDespawnDelay != null;
    }

    /**
     * Marks this person as a visitor to MCA -- {@code requiresHome()} false, so MCA's residency never
     * takes a village for it -- or, with {@code visitor} false, as an ordinary resident again. Re-asserted
     * only when it has drifted, so it costs nothing per tick. Answers whether the mark is as asked.
     */
    public static boolean markVisitor(Entity entity, boolean visitor) {
        Method get = getDespawnDelay;
        Method set = setDespawnDelay;
        if (get == null || set == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            int delay = (int) get.invoke(entity);
            if (visitor && delay < VISITOR_DELAY / 2) {
                set.invoke(entity, VISITOR_DELAY);
            } else if (!visitor && delay != 0) {
                set.invoke(entity, 0);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException t) {
            setDespawnDelay = null;
            getDespawnDelay = null;
            retire("setDespawnDelay", t);
            return false;
        }
    }

    /**
     * Takes this mod's own visitor mark off a person who is a resident now -- a patrol's soldier who was hired --
     * and nothing else: MCA's own despawn countdown, which an adventurer of MCA's carries in the same field, is far
     * shorter than the mark and is left alone. Answers whether a mark was taken off.
     */
    public static boolean clearVisitorMark(Entity entity) {
        Method get = getDespawnDelay;
        Method set = setDespawnDelay;
        if (get == null || set == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            if ((int) get.invoke(entity) >= VISITOR_DELAY / 2) {
                set.invoke(entity, 0);
                return true;
            }
            return false;
        } catch (ReflectiveOperationException | RuntimeException t) {
            setDespawnDelay = null;
            getDespawnDelay = null;
            retire("setDespawnDelay", t);
            return false;
        }
    }

    /** Whether MCA currently counts this person as temporary (a positive despawn delay). */
    public static boolean isMarkedVisitor(Entity entity) {
        Method get = getDespawnDelay;
        if (get == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            return (int) get.invoke(entity) > 0;
        } catch (ReflectiveOperationException | RuntimeException t) {
            getDespawnDelay = null;
            retire("getDespawnDelay", t);
            return false;
        }
    }

    /** Takes this person off its home village's residents, as MCA itself does. Answers whether it ran. */
    public static boolean leaveHome(Entity entity) {
        Method residency = getResidency;
        Method leave = leaveHome;
        if (residency == null || leave == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            leave.invoke(residency.invoke(entity));
            return true;
        } catch (ReflectiveOperationException | RuntimeException t) {
            leaveHome = null;
            retire("leaveHome", t);
            return false;
        }
    }

    /**
     * Whether a held item would make a permanent family commitment if given to a person through MCA's gift:
     * one of MCA's relationship items, or a cake (MCA's gestation gift). With the marker unbound, every item
     * of MCA's own namespace is treated as one, so an unrecognised MCA build fails closed rather than open.
     */
    public static boolean isCommitmentGift(net.minecraft.world.item.ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(net.minecraft.world.item.Items.CAKE)) {
            return true;
        }
        Class<?> marker = specialCaseGift;
        if (marker != null) {
            return marker.isInstance(stack.getItem());
        }
        return dev.otectus.mcamobcompat.util.ModIds.MCA.equals(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace());
    }

    /**
     * Whether MCA holds non-zero hearts between this person and any player: anybody whose standing with them
     * means something -- a conversation, a gift, a slight. True when it cannot be read, so a person is never
     * treated as unmet on an MCA build this mod could not bind.
     *
     * <p>Not "any memory": MCA's memories tag defaults to one shared instance, and its
     * {@code getMemoriesForPlayer} adds a player's entry to the tag in place before storing it, so the first
     * player remembered by any villager still holding the default appears, with zero hearts, on every other
     * one holding it too. A zero-hearts entry is therefore no evidence that anybody met this person.
     */
    public static boolean hasHeartsWithAnyone(Entity entity) {
        Method accessor = getMemories;
        Method reader = getHearts;
        Object brain = boundBrain(entity, accessor);
        if (brain == null || reader == null) {
            return true;
        }
        try {
            if (!(accessor.invoke(brain) instanceof Map<?, ?> map)) {
                return true;
            }
            for (Object memory : map.values()) {
                if (memory != null && reader.invoke(memory) instanceof Number hearts && hearts.intValue() != 0) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            getMemories = null;
            retire("getMemories", t);
            return true;
        }
    }

    /**
     * Whether MCA's family tree says this person will be remembered: a partner, children, or a parent who
     * is not one MCA generated. MCA asks exactly this at a death to decide whether a person leaves a trace.
     * True when it cannot be read.
     */
    public static boolean willBeRemembered(Entity entity) {
        if (!canRollbackSpawn() || entity == null || !(entity.level() instanceof ServerLevel level)) {
            return true;
        }
        try {
            Object tree = familyGet.invoke(null, level);
            Object node = ((Optional<?>) familyLookup.invoke(tree, entity.getUUID())).orElse(null);
            if (node == null) {
                return false;
            }
            Method method = familyWillBeRemembered;
            if (method == null) {
                method = node.getClass().getMethod("willBeRemembered");
                familyWillBeRemembered = method;
            }
            return !Boolean.FALSE.equals(method.invoke(node));
        } catch (Throwable t) {
            familyLookup = null;
            familyWillBeRemembered = null;
            retire("FamilyTreeNode.willBeRemembered", t);
            return true;
        }
    }

    /**
     * MCA's own move-in rule for this person and player: whether the village the player was last in has
     * room. Empty when it cannot be asked on this MCA build.
     */
    public static Optional<Boolean> villageHasSpace(Entity person, ServerPlayer player) {
        if (villageSpaceRule == null && villageSpaceField != null) {
            try {
                @SuppressWarnings("unchecked")
                java.util.function.BiPredicate<Object, Object> rule =
                        (java.util.function.BiPredicate<Object, Object>) villageSpaceField.get(null);
                villageSpaceRule = rule;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
                villageSpaceField = null;
                retire("Constraint.VILLAGE_HAS_SPACE", t);
            }
        }
        java.util.function.BiPredicate<Object, Object> test = villageSpaceRule;
        if (test == null || player == null || !isBoundVillager(person)) {
            return Optional.empty();
        }
        try {
            return Optional.of(test.test(person, player));
        } catch (RuntimeException t) {
            villageSpaceRule = null;
            villageSpaceField = null;
            retire("Constraint.VILLAGE_HAS_SPACE", t);
            return Optional.empty();
        }
    }

    /** Whether MCA's trader standing can be admitted on this MCA build (the constraints hook's half). */
    public static boolean canAdmitTrader() {
        return traderField != null && notTraderField != null;
    }

    /**
     * Gives the set MCA's {@code Constraint#allMatching} just built its trader standing: {@code TRADER} added,
     * {@code NOT_TRADER} removed. In place, so the set keeps the class MCA built (MCA 7.7.2 checks the classes in
     * its packets, as the dialogue answers taught); false, and the set as it was, when it cannot be changed.
     */
    @SuppressWarnings("unchecked")
    public static boolean admitTrader(java.util.Set<?> constraints) {
        java.lang.reflect.Field trader = traderField;
        java.lang.reflect.Field notTrader = notTraderField;
        if (constraints == null || trader == null || notTrader == null) {
            return false;
        }
        Object admitted;
        Object refused;
        try {
            admitted = trader.get(null);
            refused = notTrader.get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError t) {
            traderField = null;
            notTraderField = null;
            retire("Constraint.TRADER", t);
            return false;
        }
        if (!(admitted instanceof Enum<?> constant) || !sameEnum(constraints, constant)) {
            return false;
        }
        try {
            java.util.Set<Object> set = (java.util.Set<Object>) constraints;
            set.remove(refused);
            set.add(admitted);
            return true;
        } catch (UnsupportedOperationException | ClassCastException immutable) {
            return false;
        }
    }

    /** Whether every element of the set is a constant of the same enum as {@code constant}: MCA's own constraints. */
    private static boolean sameEnum(java.util.Set<?> constraints, Enum<?> constant) {
        for (Object element : constraints) {
            if (!(element instanceof Enum<?> other) || other.getDeclaringClass() != constant.getDeclaringClass()) {
                return false;
            }
        }
        return true;
    }

    /** The name of one of MCA's dialogue questions ({@code Question#getName()}), or empty. */
    public static Optional<String> questionName(Object question) {
        Method name = questionName;
        if (question == null || name == null || !name.getDeclaringClass().isInstance(question)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable((String) name.invoke(question));
        } catch (ReflectiveOperationException | RuntimeException t) {
            questionName = null;
            retire("Question.getName", t);
            return Optional.empty();
        }
    }

    /**
     * The names of one of MCA's dialogue questions' answers, in MCA's own order (its answers sorted by
     * priority when loaded), or an empty list when they cannot be read.
     */
    public static List<String> answerNames(Object question) {
        Method answers = questionAnswers;
        Method name = answerName;
        if (question == null || answers == null || name == null || !answers.getDeclaringClass().isInstance(question)) {
            return List.of();
        }
        try {
            if (!(answers.invoke(question) instanceof List<?> list)) {
                return List.of();
            }
            List<String> names = new ArrayList<>(list.size());
            for (Object answer : list) {
                if (answer != null && name.getDeclaringClass().isInstance(answer) && name.invoke(answer) instanceof String text) {
                    names.add(text);
                }
            }
            return names;
        } catch (ReflectiveOperationException | RuntimeException t) {
            answerName = null;
            retire("Answer.getName", t);
            return List.of();
        }
    }

    /** The name of one of MCA's dialogue answers ({@code Answer#getName()}), or empty. */
    public static Optional<String> answerName(Object answer) {
        Method name = answerName;
        if (answer == null || name == null || !name.getDeclaringClass().isInstance(answer)) {
            return Optional.empty();
        }
        try {
            return name.invoke(answer) instanceof String text ? Optional.of(text) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException t) {
            answerName = null;
            retire("Answer.getName", t);
            return Optional.empty();
        }
    }

    /** Whether one of MCA's own answers can be admitted for a role its constraints do not know. */
    public static boolean canAdmitDialogueAnswers() {
        return questionName != null && answerName != null && questionAnswers != null;
    }

    /** Dialogue request class to its villager-UUID field, bound on first use; a class without one maps to null. */
    private static final Map<Class<?>, java.util.Optional<java.lang.reflect.Field>> DIALOGUE_FIELDS = new ConcurrentHashMap<>();

    /**
     * The villager one of MCA's dialogue requests names ({@code villagerUUID}, the same field in every MCA
     * build of the fleet, a record component on NeoForge). Empty when the request has no such field, which
     * the dialogue hook treats as "not a character's person".
     */
    public static Optional<UUID> dialogueVillager(Object request) {
        if (request == null) {
            return Optional.empty();
        }
        java.util.Optional<java.lang.reflect.Field> field = DIALOGUE_FIELDS.computeIfAbsent(request.getClass(), type -> {
            try {
                java.lang.reflect.Field found = type.getDeclaredField("villagerUUID");
                if (found.getType() != UUID.class) {
                    return java.util.Optional.empty();
                }
                found.setAccessible(true);
                return java.util.Optional.of(found);
            } catch (ReflectiveOperationException | RuntimeException t) {
                FAILURES.putIfAbsent(type.getSimpleName() + ".villagerUUID", t.toString());
                return java.util.Optional.empty();
            }
        });
        try {
            return field.isPresent() && field.get().get(request) instanceof UUID id ? Optional.of(id) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException t) {
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------------------- MCA's own session

    /** The player whose MCA screen this villager has open, if any, as MCA itself records it. */
    public static Optional<Player> interactingPlayer(Entity entity) {
        Method handler = getInteractions;
        Method player = getInteractingPlayer;
        if (handler == null || player == null || !isBoundVillager(entity)) {
            return Optional.empty();
        }
        try {
            Object value = player.invoke(handler.invoke(entity));
            return value instanceof Optional<?> optional && optional.orElse(null) instanceof Player found
                    ? Optional.of(found) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException t) {
            getInteractingPlayer = null;
            retire("getInteractingPlayer", t);
            return Optional.empty();
        }
    }

    /**
     * Ends MCA's own session with this villager, the way MCA ends it: the player's screen is closed and
     * MCA forgets who was interacting. Answers whether it ran.
     */
    public static boolean stopInteracting(Entity entity) {
        Method handler = getInteractions;
        Method stop = stopInteracting;
        if (handler == null || stop == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            stop.invoke(handler.invoke(entity));
            return true;
        } catch (ReflectiveOperationException | RuntimeException t) {
            stopInteracting = null;
            retire("stopInteracting", t);
            return false;
        }
    }

    /**
     * Clears MCA's cached {@code interactingPlayer} reference directly without forcing a GUI close
     * packet, used when handing off from MCA's dialogue to a native merchant or controls screen.
     */
    public static boolean clearInteractingPlayer(Entity entity) {
        Method handlerMethod = getInteractions;
        Field field = interactingPlayerField;
        if (handlerMethod == null || field == null || !isBoundVillager(entity)) {
            return false;
        }
        try {
            Object handler = handlerMethod.invoke(entity);
            if (handler != null) {
                field.set(handler, null);
                return true;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return false;
    }

    private static Field resolveInteractingPlayerField(Class<?> type) {
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField("interactingPlayer");
                if (Player.class.isAssignableFrom(field.getType()) && !Modifier.isStatic(field.getModifiers())) {
                    field.setAccessible(true);
                    return field;
                }
            } catch (NoSuchFieldException ignored) {
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }

    /** Whether MCA's own config has MCA villager voices enabled (defaults to {@code true} if unbound). */
    public static boolean usesMcaVoices() {
        return readConfigFlag(useMcaVoicesField, true);
    }

    /** Whether MCA's own config falls back to vanilla villager voices (defaults to {@code false} if unbound). */
    public static boolean usesVanillaVoices() {
        return readConfigFlag(useVanillaVoicesField, false);
    }

    private static boolean readConfigFlag(Field field, boolean fallback) {
        Method instance = configInstance;
        if (instance == null || field == null) {
            return fallback;
        }
        try {
            Object cfg = instance.invoke(null);
            return cfg != null ? field.getBoolean(cfg) : fallback;
        } catch (Throwable t) {
            configInstance = null;
            retire("Config." + field.getName(), t);
            return fallback;
        }
    }

    private static Object boundBrain(Entity entity, Method member) {
        return member == null || !isBoundVillager(entity) ? null : brainOf(entity);
    }

    /** One line per member, ok or missing, for the diagnostic command and the setup log line. */
    public static List<String> describeBindings() {
        List<String> lines = new ArrayList<>(BINDING_LINES);
        lines.add("VillagerEntityMCA: " + state(villagerClass != null));
        lines.add("getVillagerBrain: " + state(getVillagerBrain != null));
        lines.add("getCurrentJob: " + state(getCurrentJob != null));
        lines.add("abandonJob: " + state(abandonJob != null));
        lines.add("getPersonality: " + state(getPersonality != null));
        lines.add("setPersonality: " + state(setPersonality != null));
        lines.add("getMemories: " + state(getMemories != null));
        lines.add("getMemoriesForPlayer: " + state(getMemoriesForPlayer != null));
        lines.add("getMoveState: " + state(getMoveState != null));
        lines.add("setMoveState: " + state(setMoveState != null));
        lines.add("getGenetics/getGender: " + state(getGenetics != null && getGender != null));
        lines.add("getTraits/LEFT_HANDED (handedness): " + state(canSyncLeftHanded()));
        lines.add("getHearts: " + state(getHearts != null));
        lines.add("modHearts: " + state(modHearts != null));
        lines.add("setHearts: " + state(setHearts != null));
        lines.add("getResidency: " + state(getResidency != null));
        lines.add("seekHome: " + state(seekHome != null));
        lines.add("getHomeVillage: " + state(getHomeVillage != null));
        lines.add("personality shape: " + personalityShape());
        lines.add("FamilyTree rollback: " + state(canRollbackSpawn()));
        lines.add("EntityCommandHandler.entity (command hook): " + state(commandHandlerEntity != null));
        lines.add("getClothes/setClothes (role outfits): " + state(canDress()));
        lines.add("getRawScaleFactor (seat height): " + state(rawScaleFactor != null));
        lines.add("dialogue extension: " + state(canExtendDialogue()));
        lines.add("Question/Answer names (admitted answers): " + state(canAdmitDialogueAnswers()));
        lines.add("getDespawnDelay/setDespawnDelay (visitors): " + state(getDespawnDelay != null && setDespawnDelay != null));
        lines.add("leaveHome (visitors): " + state(leaveHome != null));
        lines.add("getInteractions/stopInteracting (sessions): "
                + state(getInteractions != null && stopInteracting != null && getInteractingPlayer != null));
        lines.add("SpecialCaseGift (commitment gifts): " + state(specialCaseGift != null));
        lines.add("Constraint.VILLAGE_HAS_SPACE (settlement): " + state(villageSpaceField != null));
        lines.add("Constraint.TRADER (MCA's Trade button for a shop's person): " + state(canAdmitTrader()));
        lines.add("Config.voices (MCA/vanilla voice toggles): "
                + state(configInstance != null && useMcaVoicesField != null && useVanillaVoicesField != null));
        return lines;
    }

    /** How many lines {@link #describeBindings} always returns, bound or not. */
    public static final int BINDING_LINES = 32;

    /** Members that failed to bind or were retired this session, with the reason. */
    public static Map<String, String> failures() {
        return Map.copyOf(FAILURES);
    }

    private static String personalityShape() {
        Method accessor = getPersonality;
        if (accessor == null) {
            return "missing";
        }
        if (accessor.getReturnType().isEnum()) {
            return "enum (MCA 7.6)";
        }
        return personalityId != null && personalityLookup != null
                ? "registry (MCA 7.7)" : "unsupported";
    }

    /**
     * The root probe, with the class lookup injected so it can be driven in a unit test on a
     * classpath that has neither MCA nor Minecraft on it. A probe that throws counts as a miss.
     */
    static Optional<String> probeRoot(Function<String, Optional<Class<?>>> probe) {
        for (String root : PACKAGE_ROOTS) {
            Optional<Class<?>> found;
            try {
                found = probe.apply(root);
            } catch (Throwable t) {
                continue;
            }
            if (found != null && found.isPresent()) {
                return Optional.of(root);
            }
        }
        return Optional.empty();
    }

    private static Optional<Class<?>> loadVillagerClass(String root, ClassLoader loader) {
        try {
            return Optional.of(Class.forName(root + VILLAGER_CLASS, false, loader));
        } catch (ClassNotFoundException | LinkageError t) {
            return Optional.empty();
        }
    }

    /**
     * Forgets every binding, so {@code McaBindingProbeTest} can bind one MCA build after another in
     * one JVM and then leave the unresolved state the rest of the unit suite expects. Test-only: the
     * game binds once, from common setup, and never unbinds.
     */
    static synchronized void resetForProbe() {
        resolved = false;
        packageRoot = null;
        villagerClass = null;
        getVillagerBrain = null;
        getCurrentJob = null;
        abandonJob = null;
        getPersonality = null;
        setPersonality = null;
        getMemories = null;
        getMemoriesForPlayer = null;
        getMoveState = null;
        setMoveState = null;
        getGenetics = null;
        getGender = null;
        getTraits = null;
        leftHandedTraitField = null;
        hasTraitMethod = null;
        addTraitMethod = null;
        removeTraitMethod = null;
        getTraitsSetMethod = null;
        allTraitsMethod = null;
        traitIdMethod = null;
        getResidency = null;
        seekHome = null;
        getHomeVillage = null;
        getHearts = null;
        modHearts = null;
        setHearts = null;
        personalityClass = null;
        personalityId = null;
        personalityLookup = null;
        personalityAll = null;
        villagerLikeClass = null;
        villagerLikeSetClothes = null;
        villagerLikeSetHair = null;
        villagerLikeSetLayeredHair = null;
        layeredHairBaseCategory = null;
        geneticsSetGene = null;
        geneTypes = null;
        familyGet = null;
        familyLookup = null;
        familyRemove = null;
        familyWillBeRemembered = null;
        commandHandlerEntity = null;
        getClothes = null;
        setClothes = null;
        rawScaleFactor = null;
        createEditorPatch = null;
        dialoguesInstance = null;
        dialoguesQuestion = null;
        questionAnswers = null;
        answerResults = null;
        questionName = null;
        answerName = null;
        resultFromJson = null;
        resultGetActions = null;
        actionsTrigger = null;
        DIALOGUE_SAY_MAIN_CACHE.clear();
        registerCondition = null;
        conditionInterface = null;
        factoryInterface = null;
        getDespawnDelay = null;
        setDespawnDelay = null;
        leaveHome = null;
        getInteractions = null;
        stopInteracting = null;
        getInteractingPlayer = null;
        interactingPlayerField = null;
        specialCaseGift = null;
        villageSpaceRule = null;
        villageSpaceField = null;
        traderField = null;
        notTraderField = null;
        configInstance = null;
        useMcaVoicesField = null;
        useVanillaVoicesField = null;
        showNameTagsField = null;
        nameTagDistanceField = null;
        overwriteOriginalZombieVillagersField = null;
        fractionOfVanillaZombiesField = null;
        villagerDimensionBlacklistField = null;
        villagerTagBlacklistField = null;
        allowedSpawnReasonsField = null;
        interactScreenClass = null;
        interactScreenVillagerField = null;
        FAILURES.clear();
    }

    private static Field optionalConfigField(Class<?> configClass, String name, Class<?> expectedType) {
        try {
            Field f = configClass.getField(name);
            return expectedType.isAssignableFrom(f.getType()) ? f : null;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            return null;
        }
    }

    /** Whether MCA's {@code overwriteOriginalZombieVillagers} config is enabled (defaults true when unbound). */
    public static boolean mcaOverwriteOriginalZombieVillagers() {
        Method instance = configInstance;
        Field field = overwriteOriginalZombieVillagersField;
        if (instance == null || field == null) {
            return true;
        }
        try {
            Object cfg = instance.invoke(null);
            return cfg == null || field.getBoolean(cfg);
        } catch (Throwable t) {
            overwriteOriginalZombieVillagersField = null;
            return true;
        }
    }

    /** MCA's {@code fractionOfVanillaZombies} probability in [0, 1] (defaults 0.0F when unbound). */
    public static float mcaFractionOfVanillaZombies() {
        Method instance = configInstance;
        Field field = fractionOfVanillaZombiesField;
        if (instance == null || field == null) {
            return 0.0F;
        }
        try {
            Object cfg = instance.invoke(null);
            if (cfg == null) {
                return 0.0F;
            }
            float f = field.getFloat(cfg);
            return Float.isFinite(f) ? Math.max(0.0F, Math.min(1.0F, f)) : 0.0F;
        } catch (Throwable t) {
            fractionOfVanillaZombiesField = null;
            return 0.0F;
        }
    }

    /** Whether MCA's {@code villagerDimensionBlacklist} excludes {@code dimensionId}. */
    public static boolean mcaIsDimensionBlacklisted(String dimensionId) {
        if (dimensionId == null || dimensionId.isEmpty()) {
            return false;
        }
        Method instance = configInstance;
        Field field = villagerDimensionBlacklistField;
        if (instance == null || field == null) {
            return false;
        }
        try {
            Object cfg = instance.invoke(null);
            Object raw = cfg == null ? null : field.get(cfg);
            return raw instanceof List<?> list && list.contains(dimensionId);
        } catch (Throwable t) {
            villagerDimensionBlacklistField = null;
            return false;
        }
    }

    /** Whether MCA's {@code allowedSpawnReasons} config list includes {@code reason} (case-insensitive). */
    public static boolean mcaAllowsSpawnReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return false;
        }
        Method instance = configInstance;
        Field field = allowedSpawnReasonsField;
        if (instance == null || field == null) {
            return false;
        }
        try {
            Object cfg = instance.invoke(null);
            Object raw = cfg == null ? null : field.get(cfg);
            if (!(raw instanceof List<?> list)) {
                return false;
            }
            for (Object entry : list) {
                if (entry instanceof String s && reason.equalsIgnoreCase(s.trim())) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            allowedSpawnReasonsField = null;
            return false;
        }
    }

    /** Whether any tag in {@code entityTags} appears in MCA's {@code villagerTagBlacklist}. */
    public static boolean mcaHasBlacklistedTag(Set<String> entityTags) {
        if (entityTags == null || entityTags.isEmpty()) {
            return false;
        }
        Method instance = configInstance;
        Field field = villagerTagBlacklistField;
        if (instance == null || field == null) {
            return false;
        }
        try {
            Object cfg = instance.invoke(null);
            Object raw = cfg == null ? null : field.get(cfg);
            if (raw instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry instanceof String s && entityTags.contains(s)) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Throwable t) {
            villagerTagBlacklistField = null;
            return false;
        }
    }

    /** Whether MCA's own {@code Config.showNameTags} is enabled (defaults true when unbound). */
    public static boolean mcaShowNameTags() {
        Method instance = configInstance;
        Field field = showNameTagsField;
        if (instance == null || field == null) {
            return true;
        }
        try {
            Object cfg = instance.invoke(null);
            return cfg == null || field.getBoolean(cfg);
        } catch (Throwable t) {
            showNameTagsField = null;
            return true;
        }
    }

    /** MCA's own {@code Config.nameTagDistance} in blocks (defaults 20.0F when unbound, clamped to [1, 64]). */
    public static float mcaNameTagDistance() {
        Method instance = configInstance;
        Field field = nameTagDistanceField;
        if (instance == null || field == null) {
            return 20.0F;
        }
        try {
            Object cfg = instance.invoke(null);
            if (cfg == null) {
                return 20.0F;
            }
            Object raw = field.get(cfg);
            if (raw instanceof Number n) {
                float d = n.floatValue();
                return Float.isFinite(d) ? Math.max(1.0F, Math.min(64.0F, d)) : 20.0F;
            }
        } catch (Throwable t) {
            nameTagDistanceField = null;
        }
        return 20.0F;
    }

    /** Whether MCA's trait list can be inspected and filtered on this MCA build. */
    public static boolean canManageTraits() {
        return getTraits != null && getTraitsSetMethod != null && removeTraitMethod != null && traitIdMethod != null;
    }

    /**
     * All trait ids currently registered in MCA (including add-on traits), normalized to
     * {@code namespace:path} (bare 7.6 ids default to {@code mca:<id>}). Empty when unbound.
     */
    public static Set<String> allRegisteredTraitIds() {
        Method all = allTraitsMethod;
        Method idReader = traitIdMethod;
        if (all == null || idReader == null) {
            return Set.of();
        }
        try {
            Object raw = all.invoke(null);
            if (!(raw instanceof java.util.Collection<?> collection)) {
                return Set.of();
            }
            Set<String> ids = new java.util.LinkedHashSet<>();
            for (Object trait : collection) {
                String canonical = canonicalTraitId(trait, idReader);
                if (canonical != null) {
                    ids.add(canonical);
                }
            }
            return Set.copyOf(ids);
        } catch (Throwable t) {
            allTraitsMethod = null;
            retire("Traits.all", t);
            return Set.of();
        }
    }

    /** Active trait ids on {@code entity}, normalized to {@code namespace:path}. */
    public static List<String> traitIds(Entity entity) {
        Method traitsAccessor = getTraits;
        Method setAccessor = getTraitsSetMethod;
        Method idReader = traitIdMethod;
        if (traitsAccessor == null || setAccessor == null || idReader == null || !isBoundVillager(entity)) {
            return List.of();
        }
        try {
            Object traits = traitsAccessor.invoke(entity);
            if (traits == null) {
                return List.of();
            }
            Object raw = setAccessor.invoke(traits);
            if (!(raw instanceof Set<?> active) || active.isEmpty()) {
                return List.of();
            }
            List<String> result = new ArrayList<>(active.size());
            for (Object trait : active) {
                String canonical = canonicalTraitId(trait, idReader);
                if (canonical != null) {
                    result.add(canonical);
                }
            }
            return List.copyOf(result);
        } catch (Throwable t) {
            getTraitsSetMethod = null;
            retire("Traits.getTraits", t);
            return List.of();
        }
    }

    /**
     * Removes every trait on {@code entity} whose canonical {@code namespace:path} id matches
     * {@code predicate}. Never adds or rerolls any trait. Returns the number of traits removed.
     */
    public static int removeTraits(Entity entity, java.util.function.Predicate<String> predicate) {
        Method traitsAccessor = getTraits;
        Method setAccessor = getTraitsSetMethod;
        Method remover = removeTraitMethod;
        Method idReader = traitIdMethod;
        if (predicate == null || traitsAccessor == null || setAccessor == null || remover == null
                || idReader == null || !isBoundVillager(entity)) {
            return 0;
        }
        try {
            Object traits = traitsAccessor.invoke(entity);
            if (traits == null) {
                return 0;
            }
            Object raw = setAccessor.invoke(traits);
            if (!(raw instanceof Set<?> active) || active.isEmpty()) {
                return 0;
            }
            List<Object> toRemove = new ArrayList<>();
            for (Object trait : List.copyOf(active)) {
                String canonical = canonicalTraitId(trait, idReader);
                if (canonical != null && predicate.test(canonical)) {
                    toRemove.add(trait);
                }
            }
            for (Object trait : toRemove) {
                remover.invoke(traits, trait);
            }
            if (!toRemove.isEmpty()) {
                entity.refreshDimensions();
            }
            return toRemove.size();
        } catch (Throwable t) {
            removeTraitMethod = null;
            retire("Traits.removeTrait", t);
            return 0;
        }
    }

    /**
     * Removes ALL active traits on {@code entity}, including registered add-on traits, without
     * rerolling replacements. Returns the number of traits removed.
     */
    public static int clearAllTraits(Entity entity) {
        Method traitsAccessor = getTraits;
        Method setAccessor = getTraitsSetMethod;
        Method remover = removeTraitMethod;
        if (traitsAccessor == null || setAccessor == null || remover == null || !isBoundVillager(entity)) {
            return 0;
        }
        try {
            Object traits = traitsAccessor.invoke(entity);
            if (traits == null) {
                return 0;
            }
            Object raw = setAccessor.invoke(traits);
            if (!(raw instanceof Set<?> active) || active.isEmpty()) {
                return 0;
            }
            List<Object> snapshot = List.copyOf(active);
            for (Object trait : snapshot) {
                remover.invoke(traits, trait);
            }
            if (!snapshot.isEmpty()) {
                entity.refreshDimensions();
            }
            return snapshot.size();
        } catch (Throwable t) {
            removeTraitMethod = null;
            retire("Traits.removeTrait", t);
            return 0;
        }
    }

    private static String canonicalTraitId(Object trait, Method idReader) throws ReflectiveOperationException {
        if (trait == null) {
            return null;
        }
        Object rawId = idReader.invoke(trait);
        if (rawId == null) {
            return null;
        }
        if (rawId instanceof ResourceLocation rl) {
            return rl.toString().toLowerCase(Locale.ROOT);
        }
        String text = rawId.toString().trim().toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return null;
        }
        return text.contains(":") ? text : "mca:" + text;
    }

    /**
     * Reads MCA's {@code InteractScreen#villager} lazily without loading any client screen class during common
     * setup, so dedicated servers and {@code McaBindingProbeTest} remain clean. Returns empty for any other screen.
     */
    public static Optional<Entity> interactScreenVillager(Object screen) {
        if (screen == null) {
            return Optional.empty();
        }
        Class<?> cls = screen.getClass();
        Field field = interactScreenVillagerField;
        if (interactScreenClass != cls) {
            String name = cls.getName();
            if (!name.endsWith(".client.gui.InteractScreen") || !isMcaPackageClass(name)) {
                return Optional.empty();
            }
            field = resolveInteractScreenVillagerField(cls);
        }
        if (field == null) {
            return Optional.empty();
        }
        try {
            Object value = field.get(screen);
            return value instanceof Entity entity ? Optional.of(entity) : Optional.empty();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return Optional.empty();
        }
    }

    private static boolean isMcaPackageClass(String name) {
        for (String root : PACKAGE_ROOTS) {
            if (name.startsWith(root + ".")) {
                return true;
            }
        }
        return false;
    }

    private static synchronized Field resolveInteractScreenVillagerField(Class<?> cls) {
        if (interactScreenClass == cls) {
            return interactScreenVillagerField;
        }
        Field resolvedField = null;
        try {
            resolvedField = cls.getDeclaredField("villager");
            resolvedField.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        interactScreenVillagerField = resolvedField;
        interactScreenClass = cls;
        return resolvedField;
    }

    /** Registry-id gate first -- cheap, and authoritative -- then the bound class. */
    private static boolean isBoundVillager(Entity entity) {
        Class<?> villager = villagerClass;
        return entity != null && villager != null && McaEntities.isMcaVillager(entity)
                && villager.isInstance(entity);
    }

    private static Object brainOf(Entity entity) {
        Method accessor = getVillagerBrain;
        if (accessor == null) {
            return null;
        }
        try {
            return accessor.invoke(entity);
        } catch (Throwable t) {
            getVillagerBrain = null;
            retire("getVillagerBrain", t);
            return null;
        }
    }

    private static void warnMissing(String member, Throwable t) {
        FAILURES.putIfAbsent(member, t.toString());
        McaMobCompat.LOGGER.warn("MCA binding: '{}' not found under {} ({}). The feature that needs "
                + "it is disabled; everything else keeps working.", member, packageRoot, t.toString());
    }

    /** One warning, then the member is gone for the session, so a broken call cannot spam the log. */
    private static void retire(String member, Throwable t) {
        if (FAILURES.putIfAbsent(member, "retired: " + t) == null) {
            McaMobCompat.LOGGER.warn("MCA binding: '{}' threw and has been disabled for this session.",
                    member, t);
        }
    }

    private static String state(boolean ok) {
        return ok ? "ok" : "missing";
    }

    // ---------------------------------------------------------------- MCA Destiny reflective seam

    private static volatile boolean destinyResolved;
    private static volatile Method playerSaveDataGet;
    private static volatile Method playerSaveDataIsSet;
    private static volatile Method playerSaveDataSet;
    private static volatile Method serverInteractionInstance;
    private static volatile Method serverInteractionLaunchDestiny;
    private static volatile Method serverInteractionCloseDestinyUi;
    private static volatile Method serverInteractionClearDestinySession;
    private static volatile Method destinyResolverGetCached;
    private static volatile Method destinyDestinationLocation;
    private static volatile Method destinyDestinationDimension;
    private static volatile Field configAllowDestinyTeleportation;
    private static volatile Field configDestinySpawnLocations;
    private static volatile Field configDestinyTranslations;
    private static volatile boolean destinyClientResolved;
    private static volatile Class<?> destinyScreenClass;
    private static volatile Field destinyAllowTeleportationField;
    private static volatile Field editorPageField;
    private static volatile Method destinySetPageMethod;
    private static volatile Method destinySelectStoryString;
    private static volatile Method destinySelectStoryDest;
    private static volatile java.lang.reflect.Constructor<?> destinyDestinationCtor;
    private static volatile Method mcaClientGetDestinyManager;
    private static volatile Method destinyManagerGetDestinations;
    private static volatile Method configGetServerConfig;

    /** Parsed representation of an incoming native MCA {@code DestinyMessage} across 7.6–7.8. */
    public record NativeDestinyRequest(String location, String dimension, boolean isClosing) {
    }

    /** One destination read from MCA's own config or 7.7.29+/7.8 auto-discovery resolver. */
    public record NativeDestinyOption(String location, String dimension, String translationKey) {
    }

    private static void ensureDestinyResolved() {
        if (destinyResolved) {
            return;
        }
        resolve();
        synchronized (McaBinding.class) {
            if (destinyResolved) {
                return;
            }
            String root = packageRoot;
            if (root != null) {
                ClassLoader loader = McaBinding.class.getClassLoader();
                try {
                    Class<?> psd = Class.forName(root + ".server.world.data.PlayerSaveData", false, loader);
                    playerSaveDataGet = psd.getMethod("get", ServerPlayer.class);
                    playerSaveDataIsSet = psd.getMethod("isEntityDataSet");
                    playerSaveDataSet = psd.getMethod("setEntityDataSet", boolean.class);
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> sim = Class.forName(root + ".server.ServerInteractionManager", false, loader);
                    serverInteractionInstance = sim.getMethod("getInstance");
                    serverInteractionLaunchDestiny = sim.getMethod("launchDestiny", ServerPlayer.class);
                    try {
                        serverInteractionCloseDestinyUi = sim.getMethod("closeDestinyUi", UUID.class);
                    } catch (Throwable ignored) {
                    }
                    try {
                        serverInteractionClearDestinySession = sim.getMethod("clearDestinySession", UUID.class);
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> resolver = Class.forName(root + ".server.DestinyLocationResolver", false, loader);
                    destinyResolverGetCached = resolver.getMethod("getCachedDestinations",
                            net.minecraft.server.MinecraftServer.class);
                    Class<?> destCls = Class.forName(root + ".destiny.DestinyDestination", false, loader);
                    destinyDestinationLocation = destCls.getMethod("location");
                    destinyDestinationDimension = destCls.getMethod("dimension");
                    try {
                        destinyDestinationCtor = destCls.getConstructor(String.class, Optional.class);
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> cfg = Class.forName(root + ".Config", false, loader);
                    configAllowDestinyTeleportation = cfg.getField("allowDestinyTeleportation");
                    try {
                        configGetServerConfig = cfg.getMethod("getServerConfig");
                    } catch (Throwable ignored) {
                    }
                    Class<?> common = Class.forName(root + ".CommonConfig", false, loader);
                    configDestinySpawnLocations = common.getField("destinySpawnLocations");
                    configDestinyTranslations = common.getField("destinyLocationsToTranslationMap");
                } catch (Throwable ignored) {
                }
            }
            destinyResolved = true;
        }
    }

    /** Lazily resolves client-only {@code DestinyScreen} members; never called on a dedicated server. */
    private static void ensureDestinyClientResolved() {
        if (destinyClientResolved) {
            return;
        }
        ensureDestinyResolved();
        synchronized (McaBinding.class) {
            if (destinyClientResolved) {
                return;
            }
            String root = packageRoot;
            if (root != null) {
                ClassLoader loader = McaBinding.class.getClassLoader();
                try {
                    Class<?> screenCls = Class.forName(root + ".client.gui.DestinyScreen", false, loader);
                    destinyScreenClass = screenCls;
                    try {
                        Field tpField = screenCls.getDeclaredField("allowTeleportation");
                        tpField.setAccessible(true);
                        destinyAllowTeleportationField = tpField;
                    } catch (Throwable ignored) {
                    }
                    try {
                        Method setPage = screenCls.getDeclaredMethod("setPage", String.class);
                        setPage.setAccessible(true);
                        destinySetPageMethod = setPage;
                    } catch (Throwable ignored) {
                    }
                    for (Method m : screenCls.getDeclaredMethods()) {
                        if (!"selectStory".equals(m.getName()) || m.getParameterCount() != 1) {
                            continue;
                        }
                        m.setAccessible(true);
                        if (m.getParameterTypes()[0] == String.class) {
                            destinySelectStoryString = m;
                        } else {
                            destinySelectStoryDest = m;
                        }
                    }
                    for (Class<?> cur = screenCls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
                        try {
                            Field pageField = cur.getDeclaredField("page");
                            pageField.setAccessible(true);
                            editorPageField = pageField;
                            break;
                        } catch (NoSuchFieldException ignored) {
                        }
                    }
                } catch (Throwable ignored) {
                }
                try {
                    Class<?> clientCls = Class.forName(root + ".MCAClient", false, loader);
                    mcaClientGetDestinyManager = clientCls.getMethod("getDestinyManager");
                    Class<?> dmCls = Class.forName(root + ".DestinyManager", false, loader);
                    try {
                        destinyManagerGetDestinations = dmCls.getMethod("getDestinations");
                    } catch (Throwable ignored) {
                    }
                } catch (Throwable ignored) {
                }
            }
            destinyClientResolved = true;
        }
    }

    /** Whether MCA reports {@code player} has already completed initial Destiny setup. */
    public static Optional<Boolean> isPlayerDestinyCompleted(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        ensureDestinyResolved();
        Method get = playerSaveDataGet;
        Method isSet = playerSaveDataIsSet;
        if (get == null || isSet == null) {
            return Optional.empty();
        }
        try {
            Object data = get.invoke(null, player);
            if (data == null) {
                return Optional.empty();
            }
            Object result = isSet.invoke(data);
            return result instanceof Boolean b ? Optional.of(b) : Optional.empty();
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    /** Whether MCA's config currently enables Destiny teleportation. */
    public static boolean isMcaDestinyTeleportationAllowed() {
        ensureDestinyResolved();
        if (configInstance == null || configAllowDestinyTeleportation == null) {
            return true;
        }
        try {
            Object cfg = configInstance.invoke(null);
            return cfg == null || configAllowDestinyTeleportation.getBoolean(cfg);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Reads MCA's current Destiny destinations (auto-discovery on 7.7.29+/7.8, config list on 7.6–7.7.22). */
    @SuppressWarnings("unchecked")
    public static List<NativeDestinyOption> nativeDestinyLocations(net.minecraft.server.MinecraftServer server) {
        ensureDestinyResolved();
        Map<String, String> translations = Map.of();
        if (configInstance != null && configDestinyTranslations != null) {
            try {
                Object cfg = configInstance.invoke(null);
                Object raw = cfg == null ? null : configDestinyTranslations.get(cfg);
                if (raw instanceof Map<?, ?> map) {
                    Map<String, String> copy = new HashMap<>();
                    for (Map.Entry<?, ?> e : map.entrySet()) {
                        if (e.getKey() != null && e.getValue() != null) {
                            copy.put(e.getKey().toString(), e.getValue().toString());
                        }
                    }
                    translations = copy;
                }
            } catch (Throwable ignored) {
            }
        }
        List<NativeDestinyOption> out = new ArrayList<>();
        if (server != null && destinyResolverGetCached != null
                && destinyDestinationLocation != null && destinyDestinationDimension != null) {
            try {
                Object raw = destinyResolverGetCached.invoke(null, server);
                if (raw instanceof List<?> list && !list.isEmpty()) {
                    for (Object item : list) {
                        Object locObj = destinyDestinationLocation.invoke(item);
                        Object dimObj = destinyDestinationDimension.invoke(item);
                        String loc = locObj == null ? "" : locObj.toString().trim();
                        String dim = "";
                        if (dimObj instanceof Optional<?> opt) {
                            if (opt.isPresent()) {
                                Object inner = opt.get();
                                if (inner instanceof net.minecraft.resources.ResourceKey<?> rk) {
                                    dim = rk.location().toString();
                                } else {
                                    dim = inner.toString();
                                }
                            }
                        } else if (!"somewhere".equalsIgnoreCase(loc) && !"random".equalsIgnoreCase(loc)) {
                            dim = "minecraft:overworld";
                        }
                        if (!loc.isBlank()) {
                            out.add(new NativeDestinyOption(loc, dim, translations.getOrDefault(loc, "")));
                        }
                    }
                    return out;
                }
            } catch (Throwable ignored) {
            }
        }
        if (configInstance != null && configDestinySpawnLocations != null) {
            try {
                Object cfg = configInstance.invoke(null);
                Object raw = cfg == null ? null : configDestinySpawnLocations.get(cfg);
                if (raw instanceof List<?> list) {
                    for (Object item : list) {
                        if (item != null && !item.toString().isBlank()) {
                            String loc = item.toString().trim();
                            String dim = ("somewhere".equalsIgnoreCase(loc) || "random".equalsIgnoreCase(loc))
                                    ? "" : "minecraft:overworld";
                            out.add(new NativeDestinyOption(loc, dim, translations.getOrDefault(loc, "")));
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    /** Re-invokes MCA's own {@code ServerInteractionManager.launchDestiny(player)} after first-join deferral. */
    public static boolean launchMcaDestiny(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        ensureDestinyResolved();
        if (serverInteractionLaunchDestiny == null) {
            return false;
        }
        try {
            serverInteractionLaunchDestiny.invoke(null, player);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Finalizes MCA's Destiny onboarding state once (clears effects, closes UI session, marks data set). */
    public static void finalizeMcaDestinyOnboarding(ServerPlayer player) {
        if (player == null) {
            return;
        }
        ensureDestinyResolved();
        // Match MCA DestinyMessage: clear Invisibility & Health Boost temporary Destiny effects.
        dev.otectus.mcamobcompat.destiny.DestinyPlatform.clearDestinyEffects(player);
        try {
            if (serverInteractionInstance != null) {
                Object sim = serverInteractionInstance.invoke(null);
                if (sim != null) {
                    if (serverInteractionCloseDestinyUi != null) {
                        serverInteractionCloseDestinyUi.invoke(sim, player.getUUID());
                    }
                    if (serverInteractionClearDestinySession != null) {
                        serverInteractionClearDestinySession.invoke(sim, player.getUUID());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (playerSaveDataGet != null && playerSaveDataSet != null) {
                Object psd = playerSaveDataGet.invoke(null, player);
                if (psd != null) {
                    playerSaveDataSet.invoke(psd, true);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /** Extracts target location/dimension/closing flag from any MCA 7.6–7.8 {@code DestinyMessage}. */
    public static Optional<NativeDestinyRequest> extractDestinyMessage(Object message) {
        if (message == null) {
            return Optional.empty();
        }
        ensureDestinyResolved();
        Class<?> cls = message.getClass();
        // MCA 7.8+ record: Optional<DestinyDestination> destination()
        try {
            Field destField = cls.getDeclaredField("destination");
            destField.setAccessible(true);
            Object val = destField.get(message);
            if (val instanceof Optional<?> opt) {
                if (opt.isEmpty()) {
                    return Optional.of(new NativeDestinyRequest("", "", true));
                }
                Object dest = opt.get();
                String loc = destinyDestinationLocation != null
                        ? String.valueOf(destinyDestinationLocation.invoke(dest)) : "";
                String dim = "minecraft:overworld";
                if (destinyDestinationDimension != null) {
                    Object d = destinyDestinationDimension.invoke(dest);
                    if (d instanceof Optional<?> dopt && dopt.isPresent()) {
                        Object inner = dopt.get();
                        dim = inner instanceof net.minecraft.resources.ResourceKey<?> rk
                                ? rk.location().toString() : inner.toString();
                    }
                }
                return Optional.of(new NativeDestinyRequest(loc, dim, false));
            }
        } catch (NoSuchFieldException ignored) {
        } catch (Throwable ignored) {
            return Optional.empty();
        }
        // MCA 7.6–7.7.33: String location + boolean isClosing
        try {
            Field locField = cls.getDeclaredField("location");
            Field closeField = cls.getDeclaredField("isClosing");
            locField.setAccessible(true);
            closeField.setAccessible(true);
            Object locObj = locField.get(message);
            boolean closing = closeField.getBoolean(message);
            String loc = locObj == null ? "" : locObj.toString();
            return Optional.of(new NativeDestinyRequest(loc, "minecraft:overworld", closing));
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    /** Eagerly loads MCA's Destiny server classes during startup so {@code Hooks.armed(MCA_DESTINY_SERVER)} is accurate. */
    public static boolean loadDestinyClasses() {
        boolean loaded = false;
        String[] prefixes = {"forge.net.mca.", "forge.net.conczin.mca.", "net.conczin.mca."};
        ClassLoader cl = McaBinding.class.getClassLoader();
        for (String prefix : prefixes) {
            for (String suffix : new String[]{"server.ServerInteractionManager", "network.c2s.DestinyMessage"}) {
                try {
                    Class.forName(prefix + suffix, false, cl);
                    loaded = true;
                } catch (Throwable ignored) {
                }
            }
        }
        return loaded;
    }

    /** Client-only safe call to {@code MCAClient.getDestinyManager().allowClosing()} via reflection. */
    public static void clientAllowDestinyClosing() {
        ensureDestinyClientResolved();
        if (mcaClientGetDestinyManager == null) {
            return;
        }
        try {
            Object dm = mcaClientGetDestinyManager.invoke(null);
            if (dm != null) {
                dm.getClass().getMethod("allowClosing").invoke(dm);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Client-only check whether {@code screen} is MCA's {@code DestinyScreen}. */
    public static boolean isDestinyScreen(Object screen) {
        if (screen == null) {
            return false;
        }
        ensureDestinyClientResolved();
        Class<?> cls = destinyScreenClass;
        return (cls != null && cls.isInstance(screen))
                || "DestinyScreen".equals(screen.getClass().getSimpleName());
    }

    /** Client-only read of {@code DestinyScreen#allowTeleportation}. */
    public static boolean destinyAllowTeleportation(Object screen) {
        if (!isDestinyScreen(screen)) {
            return false;
        }
        ensureDestinyClientResolved();
        Field field = destinyAllowTeleportationField;
        if (field == null) {
            return true;
        }
        try {
            return field.getBoolean(screen);
        } catch (Throwable ignored) {
            return true;
        }
    }

    /** Client-only read of {@code VillagerEditorScreen#page} on {@code DestinyScreen}. */
    public static String destinyGetPage(Object screen) {
        if (!isDestinyScreen(screen)) {
            return "";
        }
        ensureDestinyClientResolved();
        Field field = editorPageField;
        if (field == null) {
            return "";
        }
        try {
            Object val = field.get(screen);
            return val instanceof String s ? s : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Client-only write of {@code VillagerEditorScreen#page} on {@code DestinyScreen}. */
    public static boolean destinySetPageField(Object screen, String page) {
        if (!isDestinyScreen(screen) || page == null) {
            return false;
        }
        ensureDestinyClientResolved();
        Field field = editorPageField;
        if (field == null) {
            return false;
        }
        try {
            field.set(screen, page);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Client-only invocation of {@code DestinyScreen#setPage(String)}. */
    public static boolean destinyInvokeSetPage(Object screen, String page) {
        if (!isDestinyScreen(screen) || page == null) {
            return false;
        }
        ensureDestinyClientResolved();
        Method method = destinySetPageMethod;
        if (method == null) {
            return false;
        }
        try {
            method.invoke(screen, page);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Client-only invocation of MCA's own {@code DestinyScreen#selectStory(...)} for an unmanaged
     * native destination (e.g. vanilla villages, Shipwreck, Ancient City, or {@code somewhere}),
     * preserving MCA's native story sequence and teleportation path across MCA 7.6–7.8.
     */
    public static boolean destinySelectNativeStory(Object screen, String location, String dimension) {
        if (!isDestinyScreen(screen) || location == null || location.isBlank()) {
            return false;
        }
        ensureDestinyClientResolved();
        if (destinySelectStoryDest != null) {
            try {
                Object target = findClientDestinyDestination(location, dimension);
                if (target == null && destinyDestinationCtor != null) {
                    Optional<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>> dimOpt = Optional.empty();
                    if (dimension != null && !dimension.isBlank()) {
                        ResourceLocation dimLoc = ResourceLocation.tryParse(dimension);
                        if (dimLoc != null) {
                            dimOpt = Optional.of(net.minecraft.resources.ResourceKey.create(
                                    net.minecraft.core.registries.Registries.DIMENSION, dimLoc));
                        }
                    }
                    target = destinyDestinationCtor.newInstance(location, dimOpt);
                }
                if (target != null) {
                    destinySelectStoryDest.invoke(screen, target);
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        if (destinySelectStoryString != null) {
            try {
                destinySelectStoryString.invoke(screen, location);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static Object findClientDestinyDestination(String location, String dimension) {
        if (mcaClientGetDestinyManager == null || destinyManagerGetDestinations == null
                || destinyDestinationLocation == null || destinyDestinationDimension == null) {
            return null;
        }
        String wantDim = dimension == null ? "" : dimension.trim();
        try {
            Object dm = mcaClientGetDestinyManager.invoke(null);
            Object raw = dm == null ? null : destinyManagerGetDestinations.invoke(dm);
            if (!(raw instanceof List<?> list)) {
                return null;
            }
            for (Object item : list) {
                Object locObj = destinyDestinationLocation.invoke(item);
                if (locObj == null || !location.equals(locObj.toString())) {
                    continue;
                }
                Object dimObj = destinyDestinationDimension.invoke(item);
                String itemDim = "";
                if (dimObj instanceof Optional<?> opt && opt.isPresent()) {
                    Object inner = opt.get();
                    itemDim = inner instanceof net.minecraft.resources.ResourceKey<?> rk
                            ? rk.location().toString() : inner.toString();
                }
                if (wantDim.equals(itemDim)) {
                    return item;
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * Client-only snapshot of MCA's own {@code (dimension|location)} keys so the client knows whether
     * server safety rules excluded any stock/auto-discovered destination even when zero new managed
     * settlements were added (e.g. {@code PROTECT_EXISTING} mode).
     */
    public static Set<String> clientDestinyLocationKeys() {
        ensureDestinyClientResolved();
        Set<String> keys = new java.util.LinkedHashSet<>();
        if (mcaClientGetDestinyManager != null && destinyManagerGetDestinations != null
                && destinyDestinationLocation != null && destinyDestinationDimension != null) {
            try {
                Object dm = mcaClientGetDestinyManager.invoke(null);
                Object raw = dm == null ? null : destinyManagerGetDestinations.invoke(dm);
                if (raw instanceof List<?> list && !list.isEmpty()) {
                    for (Object item : list) {
                        Object locObj = destinyDestinationLocation.invoke(item);
                        if (locObj == null || locObj.toString().isBlank()) {
                            continue;
                        }
                        String loc = locObj.toString().trim();
                        String dim = "";
                        Object dimObj = destinyDestinationDimension.invoke(item);
                        if (dimObj instanceof Optional<?> opt && opt.isPresent()) {
                            Object inner = opt.get();
                            dim = inner instanceof net.minecraft.resources.ResourceKey<?> rk
                                    ? rk.location().toString() : inner.toString();
                        }
                        keys.add(dim + "|" + loc);
                    }
                    return keys;
                }
            } catch (Throwable ignored) {
            }
        }
        if (configGetServerConfig != null && configDestinySpawnLocations != null) {
            try {
                Object cfg = configGetServerConfig.invoke(null);
                Object raw = cfg == null ? null : configDestinySpawnLocations.get(cfg);
                if (raw instanceof List<?> list) {
                    for (Object item : list) {
                        if (item != null && !item.toString().isBlank()) {
                            String loc = item.toString().trim();
                            String dim = ("somewhere".equalsIgnoreCase(loc) || "random".equalsIgnoreCase(loc))
                                    ? "" : "minecraft:overworld";
                            keys.add(dim + "|" + loc);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return keys;
    }
}
