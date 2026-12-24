package dev.otectus.mcamobcompat.hook;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Which of this mod's optional hooks are actually in place on this installation, and how often each
 * has run.
 *
 * <p>A hook is a narrow Mixin injection into another mod's method, used only where that mod offers no
 * event and data would otherwise be lost before any event could fire (see
 * {@code docs/NATIVE_CHARACTER_COMPATIBILITY.md}, "Hook contracts"). Every injection is optional and
 * targets the other mod by name, so a build that renamed a method simply gets no injection. That must
 * never pass for support: {@link HookPlugin} counts the injected calls in each transformed class and
 * records them here, and a feature that depends on a hook asks {@link #armed} before it offers itself.
 * An unarmed hook is reported, loudly, by {@code /mcamobcompat characters adapters} and in the log.
 *
 * <p>Plain Java, no Minecraft type, because the Mixin plugin writes to it before the game has started.
 */
public final class Hooks {

    /** MCA's editor save, before and after it is applied: validation of bridged characters' edits. */
    public static final String MCA_EDITOR_SAVE = "mca.editor_save";

    /** MCA's villager command handler: the authenticated sender of Follow, Stay and Move. */
    public static final String MCA_COMMAND = "mca.villager_command";

    /** MCA's dialogue requests: a conversation with a character's person, checked like its other actions. */
    public static final String MCA_DIALOGUE = "mca.dialogue";

    /**
     * The answers MCA's dialogue offers: one of MCA's own answers admitted for a role its constraints do not
     * know (a visiting trader may be asked MCA's own "stay", which MCA reserves for its adventurers).
     */
    public static final String MCA_DIALOGUE_ANSWERS = "mca.dialogue_answers";

    /** Villager Recruits turning a villager with a recruit profession into a recruit. */
    public static final String RECRUITS_CREATE_RECRUIT = "recruits.create_recruit";

    /** Villager Recruits turning a jobless villager into a noble. */
    public static final String RECRUITS_CREATE_NOBLE = "recruits.create_noble";

    /** Villager Recruits' (and Workers') hire of a villager picked on a noble's screen. */
    public static final String RECRUITS_HIRE_FROM_VILLAGER = "recruits.hire_from_villager";

    /** MCA's villager model animation hook: preserves combat arms, aligns breasts/wear, syncs bends. */
    public static final String MCA_MODEL_ANIMATION = "mca.model_animation";

    /** MCA 7.7+'s ExtendedMeleeAttackTask hook for Better Mob Combat range and delayed upswing. */
    public static final String MCA_COMBAT_TASK = "mca.combat_task";

    /**
     * MCA's villager {@code hurt}, at its head: a hidden person refuses every hit but this mod's relay before MCA
     * reacts to it (its hurt line, hearts, bounty and guards), as the loader's attack event would only afterwards.
     */
    public static final String MCA_PROXY_HURT = "mca.proxy_hurt";

    /**
     * MCA's constraint matching, on its way out: the person of an actor that keeps a shop of its own (a Wandering
     * Trader, a Workers merchant) stands as one of MCA's traders, so MCA's screen shows its Trade button, which
     * opens the actor's own shop.
     */
    public static final String MCA_TRADER_CONSTRAINT = "mca.trader_constraint";

    /**
     * MCA's screen layouts, on their way out (client only): the main page of a bridged person whose actor has native
     * controls gains an Other button, which opens those controls through MCA's own command.
     */
    public static final String MCA_OTHER_BUTTON = "mca.other_button";

    /**
     * Vanilla's {@code EntityRenderDispatcher#render}, at its head (client only): bridged characters whose native
     * renderer does not extend {@code LivingEntityRenderer} (such as GeckoLib casters) swap in their MCA view here.
     */
    public static final String ENTITY_RENDER = "minecraft.entity_render";

    /**
     * Vanilla's {@code Entity#playSound(SoundEvent, float, float)}, at its head (server and client):
     * upgrades vocal sounds on paired actors to entity-bound broadcasts on the server and resolves
     * client-originated vocal cries directly by actor identity, leaving fall impact thuds untouched.
     */
    public static final String ENTITY_SOUND = "minecraft.entity_sound";

    /**
     * Vanilla's {@code LivingEntity#isPickable()}, at its head (server and client): returns {@code false} for
     * hidden MCA identity proxies so custom raycast projectiles (such as TaCZ bullets) and pick queries pass
     * cleanly through to the live actor without consuming pierce or cancelling the shot, while ordinary and
     * revealed MCA villagers stay pickable.
     */
    public static final String LIVING_PROXY_PICKABLE = "minecraft.living_proxy_pickable";

    /** MCA's server-side Destiny launch &amp; selection message interception for managed settlement starts. */
    public static final String MCA_DESTINY_SERVER = "mca.destiny_server";

    /** MCA's client-side DestinyScreen location page hook for the merged settlement picker. */
    public static final String MCA_DESTINY_CLIENT = "mca.destiny_client";

    /** AMBUSH's invasion resident filter: excludes hidden MCA identity proxies from village population/supplies. */
    public static final String AMBUSH_INVASION_FILTER = "ambush.invasion_filter";

    /**
     * Vanilla's {@code Mob#serverAiStep()}, right before {@code moveControl.tick()} and at {@code TAIL}:
     * keeps actively held bridged actors stationary and smoothly facing the interacting player across
     * unflagged third-party AI goals, Brain-based mobs, and custom {@code MoveControl} subclasses.
     */
    public static final String MOB_ATTENTION = "minecraft.mob_attention";

    /**
     * MCA's {@code InteractionCloseRequest}, at its head: ignores stale tokenless close packets from
     * an earlier participant after another player has taken over a bridged character's interaction,
     * and releases the sender's attention lock synchronously when closing their own session.
     */
    public static final String MCA_INTERACTION_CLOSE = "mca.interaction_close";

    /**
     * One hook's contract: what it hooks, where, and what happens when it is missing. Targets are
     * described, not named in full: the dotted names live only in the mixin classes themselves, the
     * build-time allowlist's exact entries.
     */
    public record Contract(String id, String owner, String target, String descriptor, String artifact,
                           String side, String original, String handlers, String failure) {
    }

    /** The contract table, also printed in the compatibility document. Order is report order. */
    public static final List<Contract> CONTRACTS = List.of(
            new Contract(MCA_EDITOR_SAVE, "mca",
                    "<mca root>.network.c2s.VillagerEditorSyncRequest",
                    "receive(Lnet/minecraft/server/level/ServerPlayer;)V (Forge) / handleServer(...)V (NeoForge)",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)",
                    "server", "runs, with the payload rebuilt (and narrowed on 7.7.36+); skipped when refused",
                    "head + every return", "bridged characters cannot be opened in MCA's editor"),
            new Contract(MCA_COMMAND, "mca",
                    "<mca root>.entity.interaction.VillagerCommandHandler",
                    "handle(Lnet/minecraft/server/level/ServerPlayer;Ljava/lang/String;)Z",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "server",
                    "runs for every command; for a bridged character's Follow/Stay/Move only after the native "
                            + "order was accepted", "head",
                    "orders fall back to the heartbeat: Follow by MCA's follow memory, Stay and Move only where the "
                            + "native mod needs no owner"),
            new Contract(MCA_DIALOGUE, "mca",
                    "<mca root>.network.c2s.InteractionDialogueMessage and InteractionDialogueInitMessage",
                    "receive(Lnet/minecraft/server/level/ServerPlayer;)V (Forge) / handleServer(...)V (NeoForge)",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "server",
                    "runs for every villager; for the person of a vanilla character only while the sender may talk "
                            + "to it", "head (2 call sites)",
                    "a vanilla character's conversation is gated only by its screen, which this mod opens only for "
                            + "a sender who may talk; reported in characters adapters"),
            new Contract(MCA_DIALOGUE_ANSWERS, "mca",
                    "<mca root>.resources.data.dialogue.Question (with Dialogues#selectAnswer and Answer#isValidForConstraint)",
                    "getValidAnswers(Lnet/minecraft/server/level/ServerPlayer;L<mca root>/entity/VillagerEntityMCA;)"
                            + "Ljava/util/List;",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "server",
                    "runs for every villager; for a visiting trader's person MCA's own \"stay\" answer is added to its "
                            + "main menu and admitted on selection while settlement would be accepted", "return",
                    "MCA's \"stay\" answer stays its adventurers' alone: a trader settles through the command or the "
                            + "chat offer, as before"),
            new Contract(RECRUITS_CREATE_RECRUIT, "recruits",
                    "VillagerEvents (Villager Recruits root package)",
                    "createRecruit(Lnet/minecraft/world/entity/npc/Villager;Lnet/minecraft/world/entity/EntityType;)V",
                    "Villager Recruits 1.15.2 (Forge 1.20.1)", "server",
                    "runs for vanilla villagers; skipped for MCA villagers", "head",
                    "MCA villagers are not protected from profession conversion; warned at start"),
            new Contract(RECRUITS_CREATE_NOBLE, "recruits",
                    "VillagerEvents (Villager Recruits root package)",
                    "createNobleVillager(Lnet/minecraft/world/entity/npc/Villager;)V",
                    "Villager Recruits 1.15.2 (Forge 1.20.1)", "server",
                    "runs for vanilla villagers; skipped for MCA villagers", "head",
                    "MCA villagers are not protected from becoming nobles; warned at start"),
            new Contract(RECRUITS_HIRE_FROM_VILLAGER, "recruits",
                    "VillagerEvents (Villager Recruits root package)",
                    "createHiredRecruitFromVillager(Lnet/minecraft/server/level/ServerLevel;"
                            + "Lnet/minecraft/world/entity/npc/Villager;Lnet/minecraft/world/entity/EntityType;"
                            + "Lnet/minecraft/world/entity/player/Player;L...RecruitsGroup;)V",
                    "Villager Recruits 1.15.2 (Forge 1.20.1)", "server",
                    "runs for vanilla villagers; replaced by the enlistment for MCA villagers", "head",
                    "enlistment through a noble is unavailable and MCA villagers are not protected from it; "
                            + "warned at start"),
            new Contract(MCA_MODEL_ANIMATION, "mca",
                    "<mca root>.client.model.VillagerEntityBaseModelMCA, VillagerEntityModelMCA (7.6-7.8.0), "
                            + "and VillagerPlayerModel / VillagerOverlayModel (7.8.1+)",
                    "prepareMobModel(...)V, setupAnim(...)V, copyPropertiesTo(...)V / copyFrom(...)V, renderToBuffer(...)V",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "client",
                    "re-applies bridged actor arm poses after MCA prepareMobModel on the active model instance, "
                            + "preserves active combat-animation arms against panic poses, keeps riders seated and child "
                            + "heads anchored, aligns breasts and wear/sleeve layers, and syncs bends",
                    "prepareMobModel return + post-super + setupAnim return + copy head/tail",
                    "combat poses fall back to vanilla humanoid model setup without MCA *wear/breast alignment"),
            new Contract(MCA_COMBAT_TASK, "mca",
                    "<conczin mca root>.entity.ai.brain.tasks.ExtendedMeleeAttackTask",
                    "withinRange(LivingEntity, LivingEntity)Z and start(ServerLevel, Mob, long)V",
                    "MCA Reborn 7.7.x+ (Forge 1.20.1 / NeoForge 1.21.1)", "server",
                    "forwards weapon range and delayed upswing to Better Mob Combat when active without Reimagined",
                    "head (2 methods)",
                    "MCA 7.7+ villagers use vanilla melee timing when Better Mob Combat 1.3.0 is present"),
            new Contract(MCA_PROXY_HURT, "mca",
                    "<mca root>.entity.VillagerEntityMCA",
                    "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z (m_6469_ on Forge)",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "server",
                    "runs for every villager and every relayed hit; a hidden person refuses any other hit (a sweep, "
                            + "a splash, a blast) before MCA reacts", "head",
                    "the attack event still refuses the damage, but MCA's own reaction to it -- its hurt line, "
                            + "hearts, bounty and guards -- runs first, as before 0.3.4"),
            new Contract(MCA_TRADER_CONSTRAINT, "mca",
                    "<mca root>.entity.interaction.Constraint",
                    "static allMatching(L<mca root>/entity/VillagerLike;Lnet/minecraft/server/level/ServerPlayer;)"
                            + "Ljava/util/Set;",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "server",
                    "runs for every villager; the person of an actor that keeps a shop of its own gains MCA's "
                            + "trader standing (TRADER, never NOT_TRADER), in MCA's own set", "return",
                    "MCA's screen shows no Trade button for such a person; its Other button and "
                            + "/mcamobcompat character trade still open the shop"),
            new Contract(MCA_OTHER_BUTTON, "mca",
                    "<mca root>.client.gui.MCAScreens",
                    "getScreen(Ljava/lang/String;)Ljava/util/Optional;",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "client",
                    "runs for every layout; MCA's main page of a bridged person whose actor has native controls "
                            + "gains an Other button, sent to the server as MCA's own command", "return",
                    "MCA's screen shows no Other button; /mcamobcompat character controls still opens the native "
                            + "controls"),
            new Contract(ENTITY_RENDER, "minecraft",
                    "EntityRenderDispatcher",
                    "render(Entity, DDDFF, PoseStack, MultiBufferSource, I)V (m_114384_ on Forge)",
                    "Minecraft 1.20.1 (Forge), 1.21.1 (NeoForge)", "client",
                    "runs for every entity; replaces non-LivingEntityRenderer bridged mobs (such as GeckoLib casters) "
                            + "with their MCA character view",
                    "head",
                    "mobs rendered outside LivingEntityRenderer keep their native non-MCA model"),
            new Contract(ENTITY_SOUND, "minecraft",
                    "net.minecraft.world.entity.Entity",
                    "playSound(Lnet/minecraft/sounds/SoundEvent;FF)V (m_5496_ on Forge)",
                    "Minecraft 1.20.1 (Forge), 1.21.1 (NeoForge)", "server",
                    "routes vocal Entity#playSound calls on paired actors with exact actor identity so falls "
                            + "and adjacent mobs never drop or cross-talk MCA voices",
                    "head",
                    "fall hurt/ambient sounds emitted via Entity#playSound stay position-only"),
            new Contract(LIVING_PROXY_PICKABLE, "minecraft",
                    "net.minecraft.world.entity.LivingEntity",
                    "isPickable()Z (m_6087_ on Forge)",
                    "Minecraft 1.20.1 (Forge), 1.21.1 (NeoForge)", "server",
                    "returns false for hidden MCA identity proxies on both sides so raycasts, vanilla "
                            + "projectiles, and custom projectile queries (e.g. TaCZ) never intercept or consume hits "
                            + "on a hidden proxy while ordinary and revealed MCA villagers stay pickable",
                    "head",
                    "vanilla projectiles still skip via ProjectileImpactEvent, but custom raycast projectiles "
                            + "(such as TaCZ pierce <= 1 bullets) can be intercepted and discarded by hidden proxies"),
            new Contract(MCA_DESTINY_SERVER, "mca",
                    "<mca root>.server.ServerInteractionManager and <mca root>.network.c2s.DestinyMessage",
                    "launchDestiny(Lnet/minecraft/server/level/ServerPlayer;)V and receive(ServerPlayer)V / handle(Player)V",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.0-7.8.5 (NeoForge 1.21.1)", "server",
                    "defers Destiny when Tensura race selection is pending, pushes server-authoritative settlement "
                            + "offers, and validates managed/protected settlement selections before any teleport",
                    "head + tail (launchDestiny), head (DestinyMessage)",
                    "managed settlement starts and server-side castle protection are inactive on this MCA build"),
            new Contract(MCA_DESTINY_CLIENT, "mca",
                    "<mca root>.client.gui.DestinyScreen",
                    "setPage(String)V, render(GuiGraphics,IIF)V (m_88315_ on Forge), shouldDrawEntity()Z, "
                            + "isPauseScreen()Z (m_7043_ on Forge)",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.0-7.8.5 (NeoForge 1.21.1)", "client",
                    "adds managed settlements directly into MCA's native Destiny location grid with mod tooltips, "
                            + "in-menu citizenship confirmation, and non-pausing cooperative search feedback",
                    "setPage head + render tail + shouldDrawEntity head + isPauseScreen head",
                    "Destiny displays only stock MCA choices; server safety checks still guard raw requests"),
            new Contract(AMBUSH_INVASION_FILTER, "ambush",
                    "AmbushInvasionState (AMBUSH root package)",
                    "resident(Lnet/minecraft/world/entity/LivingEntity;)Z",
                    "Create Aeronautics: AMBUSH 1.2.0 (NeoForge 1.21.1)", "server",
                    "returns false for hidden MCA identity proxies so bridged guards/crew are never counted twice "
                            + "toward defended village population, supplies, or casualties",
                    "head",
                    "hidden MCA proxies inside an invasion radius may be counted by AMBUSH's resident scan"),
            new Contract(MOB_ATTENTION, "minecraft",
                    "net.minecraft.world.entity.Mob",
                    "serverAiStep()V (m_6140_()V on Forge)",
                    "Minecraft 1.20.1 (Forge), 1.21.1 (NeoForge)", "server",
                    "suppresses unflagged third-party movement/Brain walk targets and applies smooth facing for "
                            + "actively locked bridged actors right before MoveControl/LookControl tick",
                    "pre-MoveControl + tail",
                    "temporary InteractionAttentionGoal still suspends flagged MOVE/LOOK goals, but unflagged "
                            + "third-party goals or Brain mobs may still walk or look away mid-interaction"),
            new Contract(MCA_INTERACTION_CLOSE, "mca",
                    "<mca root>.network.c2s.InteractionCloseRequest",
                    "receive(Lnet/minecraft/server/level/ServerPlayer;)V (Forge) / handleServer(...)V (NeoForge)",
                    "MCA Reborn 7.6.20-7.7.6 (Forge 1.20.1), 7.7.x-7.8.5 (NeoForge 1.21.1)", "server",
                    "cancels stale tokenless close packets from non-owners on bridged proxies during multiplayer "
                            + "takeover and releases the owner's attention lock synchronously on menu closure",
                    "head",
                    "attention locks still release on the next tick after menu closure, but a stale close packet "
                            + "from a prior player may prematurely end a successor's MCA screen without MCA: Conversations"));

    /** Injected handler name fragment to the hook it belongs to, and how many of that kind it needs. */
    static final Map<String, String> HANDLERS = Map.ofEntries(
            Map.entry("mcamobcompat$command", MCA_COMMAND),
            Map.entry("mcamobcompat$dialogue", MCA_DIALOGUE),
            Map.entry("mcamobcompat$answers", MCA_DIALOGUE_ANSWERS),
            Map.entry("mcamobcompat$editorHead", MCA_EDITOR_SAVE),
            Map.entry("mcamobcompat$editorReturn", MCA_EDITOR_SAVE),
            Map.entry("mcamobcompat$createRecruit", RECRUITS_CREATE_RECRUIT),
            Map.entry("mcamobcompat$createNoble", RECRUITS_CREATE_NOBLE),
            Map.entry("mcamobcompat$hireFromVillager", RECRUITS_HIRE_FROM_VILLAGER),
            Map.entry("mcamobcompat$postPrepareMobModel", MCA_MODEL_ANIMATION),
            Map.entry("mcamobcompat$postSuperSetupAnim", MCA_MODEL_ANIMATION),
            Map.entry("mcamobcompat$postSetupAnim", MCA_MODEL_ANIMATION),
            Map.entry("mcamobcompat$copyPropertiesHead", MCA_MODEL_ANIMATION),
            Map.entry("mcamobcompat$copyPropertiesTail", MCA_MODEL_ANIMATION),
            Map.entry("mcamobcompat$bmcWithinRange", MCA_COMBAT_TASK),
            Map.entry("mcamobcompat$bmcStart", MCA_COMBAT_TASK),
            Map.entry("mcamobcompat$proxyHurt", MCA_PROXY_HURT),
            Map.entry("mcamobcompat$traderConstraint", MCA_TRADER_CONSTRAINT),
            Map.entry("mcamobcompat$otherButton", MCA_OTHER_BUTTON),
            Map.entry("mcamobcompat$renderNonLivingMob", ENTITY_RENDER),
            Map.entry("mcamobcompat$entityPlaySound", ENTITY_SOUND),
            Map.entry("mcamobcompat$livingProxyPickable", LIVING_PROXY_PICKABLE),
            Map.entry("mcamobcompat$destinyLaunchHead", MCA_DESTINY_SERVER),
            Map.entry("mcamobcompat$destinyLaunchTail", MCA_DESTINY_SERVER),
            Map.entry("mcamobcompat$destinyMessage", MCA_DESTINY_SERVER),
            Map.entry("mcamobcompat$destinySetPage", MCA_DESTINY_CLIENT),
            Map.entry("mcamobcompat$destinyRender", MCA_DESTINY_CLIENT),
            Map.entry("mcamobcompat$destinyShouldDrawEntity", MCA_DESTINY_CLIENT),
            Map.entry("mcamobcompat$destinyIsPauseScreen", MCA_DESTINY_CLIENT),
            Map.entry("mcamobcompat$ambushInvasionResident", AMBUSH_INVASION_FILTER),
            Map.entry("mcamobcompat$mobAttentionBefore", MOB_ATTENTION),
            Map.entry("mcamobcompat$mobAttentionAfter", MOB_ATTENTION),
            Map.entry("mcamobcompat$interactionClose", MCA_INTERACTION_CLOSE));

    /**
     * Handler name fragment to the call sites it needs before its hook counts as armed, where that is more
     * than one: a handler injected into several target classes covers its hook only once it landed in all.
     */
    static final Map<String, Integer> MINIMUM = Map.of("mcamobcompat$dialogue", 2);

    /** Handler name fragment to how many call sites the plugin found for it. */
    private static final Map<String, Integer> INJECTED = new ConcurrentHashMap<>();

    /** Hook to the class its injections landed in. */
    private static final Map<String, String> TARGETS = new ConcurrentHashMap<>();

    private static final Map<String, AtomicLong> CALLS = new ConcurrentHashMap<>();

    private Hooks() {
    }

    /** Records the call sites found for one handler in one transformed class. Called by the plugin. */
    static void recordInjections(String handler, String targetClass, int count) {
        String hook = HANDLERS.get(handler);
        if (hook == null || count <= 0) {
            return;
        }
        INJECTED.merge(handler, count, Integer::sum);
        TARGETS.put(hook, targetClass);
    }

    /** Whether every handler a hook needs was injected at least once. */
    public static boolean armed(String hook) {
        boolean any = false;
        for (Map.Entry<String, String> handler : HANDLERS.entrySet()) {
            if (handler.getValue().equals(hook)) {
                any = true;
                if (INJECTED.getOrDefault(handler.getKey(), 0) < MINIMUM.getOrDefault(handler.getKey(), 1)) {
                    return false;
                }
            }
        }
        return any;
    }

    /** Counts one run of a hook, for diagnostics. */
    public static void called(String hook) {
        CALLS.computeIfAbsent(hook, key -> new AtomicLong()).incrementAndGet();
    }

    public static long calls(String hook) {
        AtomicLong count = CALLS.get(hook);
        return count == null ? 0L : count.get();
    }

    /** The class a hook landed in, or null when it did not land. */
    public static String target(String hook) {
        return TARGETS.get(hook);
    }

    /** One line per hook, for the adapters report and the start-up log. */
    public static List<String> describe() {
        Map<String, Integer> perHook = new LinkedHashMap<>();
        for (Map.Entry<String, String> handler : HANDLERS.entrySet()) {
            perHook.merge(handler.getValue(), INJECTED.getOrDefault(handler.getKey(), 0), Integer::sum);
        }
        List<String> lines = new ArrayList<>();
        for (Contract contract : CONTRACTS) {
            if (armed(contract.id())) {
                lines.add(contract.id() + ": armed (" + perHook.getOrDefault(contract.id(), 0) + " call site(s)"
                        + (TARGETS.containsKey(contract.id()) ? " in " + TARGETS.get(contract.id()) : "")
                        + ", run " + calls(contract.id()) + " time(s))");
                continue;
            }
            String skip = skipReason(contract);
            if (skip != null) {
                lines.add(contract.id() + ": skipped (" + skip + ")");
            } else {
                lines.add(contract.id() + ": not armed (" + perHook.getOrDefault(contract.id(), 0) + " call site(s)"
                        + (TARGETS.containsKey(contract.id()) ? " in " + TARGETS.get(contract.id()) : "")
                        + ", run " + calls(contract.id()) + " time(s))");
            }
        }
        return lines;
    }

    private static String skipReason(Contract contract) {
        try {
            if ("client".equals(contract.side()) && HookPlugin.isDedicatedServer()) {
                return "dedicated server";
            }
            if (!"minecraft".equals(contract.owner()) && !HookPlugin.isOwnerLoaded(contract.owner())) {
                return contract.owner() + " not installed";
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Test-only: forgets every recorded injection. */
    static void resetForTest() {
        INJECTED.clear();
        TARGETS.clear();
        CALLS.clear();
    }
}
