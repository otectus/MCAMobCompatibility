package dev.otectus.mcamobcompat.character;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Role greetings ({@code [characters] roleDialogue}): a serving character greets the player it serves in words
 * that know its role, through MCA's own dialogue.
 *
 * <p><b>MCA's dialogue, not a copy of it.</b> MCA opens every conversation with its automatic {@code root}
 * question, whose one answer picks one weighted result: a greeting line and the main menu, the first-meeting
 * talk, "busy". This adds one result per role to that answer, built by MCA's own {@code Result.fromJson}, each
 * gated by a condition type this mod registers with MCA ({@link #CONDITION}) and saying its line through MCA's
 * own {@code say} action, after which MCA's main menu follows exactly as after its own greetings. The lines are
 * ordinary MCA phrases, {@code dialogue.mcamobcompat.serving.<role>/<n>}, picked and personalised by MCA's own
 * phrase pool, so a resource pack can reword or add to them.
 *
 * <p><b>Nobody else hears them.</b> The condition weighs a result 1 only for the person of a live character in
 * service whose actor's role is the result's and whose native owner -- the player the guard, recruit or worker
 * serves -- is the player talking; 0 for everyone and everything else, and 0 with the option off, so ordinary
 * villagers and characters talking to anyone else keep MCA's own lines exactly. Each result's own chance is
 * nothing but that condition's, so if MCA ever failed to register the condition the result could never be
 * chosen. A noble serves nobody and has no greeting.
 *
 * <p>MCA rebuilds its questions whenever the server's data reloads, so the results are added again after
 * every reload ({@link #extend}); an answer already extended is recognised and left alone.
 */
public final class RoleDialogue {

    /** The condition type registered with MCA: its value is the role a result greets as. */
    public static final String CONDITION = "mcamobcompat_serving";

    /** MCA's automatic opening question. */
    static final String ROOT = "root";

    /** The roles that greet: those whose actor has a native owner. */
    static final List<CharacterRole> GREETING_ROLES =
            List.of(CharacterRole.GUARD, CharacterRole.RECRUIT, CharacterRole.WORKER, CharacterRole.COOK);

    /**
     * Each result's weight when its condition holds. MCA's ordinary root results weigh 5 to 30 apiece, so a
     * serving character greets its own player in its role most of the time, and still with MCA's own lines now
     * and then.
     */
    static final int CHANCE = 100;

    /** MCA's root answers already extended, by identity: MCA builds new ones on every reload. */
    private static final Set<Object> EXTENDED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

    private static volatile boolean registered;
    private static volatile boolean warned;

    private RoleDialogue() {
    }

    /** Registers the condition type with MCA. Once, during common setup, after MCA's binding resolved. */
    public static synchronized boolean register() {
        if (!registered && McaBinding.canExtendDialogue()) {
            registered = McaBinding.registerDialogueCondition(CONDITION, RoleDialogue::weight);
        }
        return registered;
    }

    /** Whether the condition type is registered, so the greetings can be offered at all. */
    public static boolean available() {
        return registered && McaBinding.canExtendDialogue();
    }

    /**
     * Adds the role greetings to MCA's freshly loaded root question, once per load. Called after the server's
     * data loaded or reloaded. The results are added whether or not the option is on: the condition reads the
     * option every time, so switching it takes effect at once, without a reload.
     *
     * @return how many results were added now
     */
    public static int extend() {
        if (!available()) {
            return 0;
        }
        int added = McaBinding.addDialogueResults(ROOT, results(), EXTENDED);
        if (added < 0 && !warned) {
            warned = true;
            McaMobCompat.LOGGER.warn("MCA's '{}' dialogue question could not be extended; serving characters greet with "
                    + "MCA's own lines.", ROOT);
        } else if (added > 0) {
            McaMobCompat.debug("Role greetings added to MCA's {} question ({} results)", ROOT, added);
        }
        return Math.max(added, 0);
    }

    /** The results added to MCA's root answer, as MCA's own dialogue JSON. */
    static List<JsonObject> results() {
        List<JsonObject> results = new ArrayList<>();
        for (CharacterRole role : GREETING_ROLES) {
            JsonObject condition = new JsonObject();
            condition.addProperty("chance", CHANCE);
            condition.addProperty(CONDITION, role.id());
            JsonArray conditions = new JsonArray();
            conditions.add(condition);
            JsonObject actions = new JsonObject();
            actions.addProperty("next", "main");
            actions.addProperty("say", phrase(role));
            JsonObject result = new JsonObject();
            result.addProperty("baseChance", 0);
            result.add("conditions", conditions);
            result.add("actions", actions);
            results.add(result);
        }
        return results;
    }

    /** The phrase MCA's {@code say} action is given: MCA looks it up as {@code dialogue.<phrase>/<n>}. */
    static String phrase(CharacterRole role) {
        return "mcamobcompat.serving." + role.id();
    }

    /** The condition MCA evaluates: 1 when this person's character serves this player in this role, else 0. */
    public static float weight(Entity villager, ServerPlayer player, JsonElement json) {
        if (villager == null || player == null || json == null || !json.isJsonPrimitive()
                || !ConfigAccess.bool(McaMobCompatConfig.SERVER.roleDialogue, true)) {
            return 0.0F;
        }
        CharacterRole wanted = CharacterRole.parse(json.getAsString());
        if (wanted == null || !GuardProxy.isProxy(villager)) {
            return 0.0F;
        }
        if (villager instanceof net.minecraft.world.entity.npc.Villager mcaVillager
                && SurrenderDialogue.classify(mcaVillager, player) != SurrenderDialogue.SurrenderContext.NONE) {
            return 0.0F;
        }
        Mob actor = GuardProxy.guardOf(villager);
        return serves(actor, player.getUUID(), wanted) ? 1.0F : 0.0F;
    }

    /** Whether this live actor is a character in service, in this role, whose native owner is this player. */
    static boolean serves(Mob actor, UUID player, CharacterRole wanted) {
        if (actor == null || !actor.isAlive() || player == null
                || CharacterRole.of(EntityType.getKey(actor.getType())) != wanted) {
            return false;
        }
        NativeCharacterAdapter adapter = CharacterBridge.adapterOf(actor);
        if (adapter == null || !adapter.isActive()
                || adapter.standing(actor) != dev.otectus.mcamobcompat.api.CharacterInfo.Standing.SERVICE) {
            return false;
        }
        return player.equals(adapter.inspect(actor).owner());
    }

    /** Forgets every extended answer; MCA's own are rebuilt with the next server's data. */
    public static void clear() {
        EXTENDED.clear();
        warned = false;
    }
}
