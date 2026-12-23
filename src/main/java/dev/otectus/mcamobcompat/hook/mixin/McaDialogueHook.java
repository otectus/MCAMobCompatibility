package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.character.CharacterActions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Set;

/**
 * The dialogue hooks: MCA's two dialogue requests -- opening a conversation and choosing an answer --
 * entered once at their head, so a conversation with a character's person is checked on the server like
 * every other MCA action of that person (see {@code character.CharacterActions}); and the answers MCA lists
 * for a question, read once on their way out, so one of MCA's own answers can be admitted for a role MCA's
 * constraints do not know, plus {@code Dialogues#selectAnswer} and {@code Answer#isValidForConstraint} so
 * MCA 7.8+'s server-side constraint re-check honors an answer this mod legitimately admitted.
 *
 * <p><b>Why a hook at all.</b> MCA resolves the villager a dialogue request names by UUID and applies the
 * chosen answer -- hearts, mood, memories -- with no check of the sender's session, distance or standing,
 * and posts no event first. A raider whose MCA screen this mod never opens could still be talked into
 * hearts by a client that sends the request anyway, and a screen left open after a trader started trading
 * would keep working. Every request for anybody else passes straight through: {@code mayDialogue} answers
 * "go ahead" for anything that is not the person of a character whose adapter decides MCA actions.
 *
 * <p><b>The answers.</b> MCA offers each answer whose constraints all hold, and its constraints are a fixed
 * set: MCA's own "stay" -- asking a passing adventurer to settle, with MCA's own chances, memory and village
 * room -- carries {@code adventurer}, a profession test no visiting trader's person passes. A dialogue file
 * cannot add a constraint, and loosening one would reach every MCA villager. So the one place MCA lists the
 * answers it offers ({@code Question#getValidAnswers}, which every answer list MCA sends goes through) is
 * read on return, and only for the person of a vanilla character is anything admitted: MCA's own answer, by
 * name, in MCA's own order, whose outcome then runs through MCA's own dialogue and its command hook here.
 * On MCA 7.8+, {@code Dialogues#selectAnswer} also re-checks {@code Answer#isValidForConstraint} before
 * triggering the answer; bracketing {@code selectAnswer} with a one-shot thread-local lets that check pass
 * only for an answer the adapter still admits right then. The villager is taken as a {@code Villager}
 * ({@code @Coerce}: MCA's own villager class extends it), so no MCA type is named.
 *
 * <p>Fifteen targets: the two requests, question, dialogues manager, and answer under each of MCA's three
 * package roots. On Forge a request's handler is {@code receive}, on NeoForge {@code handleServer}; the
 * selector naming the other matches nothing, and each selector matches nothing in the other targets.
 * {@code remap = false} -- MCA's own names; {@code require = 0} -- a reshaped MCA gets no injection, which
 * {@code hook.HookPlugin} counts: the dialogue hook is armed only with both requests covered, the answers
 * hook with the question. This class holds MCA's dotted package names and is the exact allowlist entry for
 * them; it names no MCA type.
 * <p>Priority {@code 1200} (security-gate band) ensures this mixin applies after lower-priority
 * presentation/routing add-ons (e.g. {@code 950}) and therefore executes first at {@code @At("HEAD")}
 * before sibling dialogue packet handlers can run.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.network.c2s.InteractionDialogueMessage",
        "forge.net.conczin.mca.network.c2s.InteractionDialogueMessage",
        "net.conczin.mca.network.c2s.InteractionDialogueMessage",
        "forge.net.mca.network.c2s.InteractionDialogueInitMessage",
        "forge.net.conczin.mca.network.c2s.InteractionDialogueInitMessage",
        "net.conczin.mca.network.c2s.InteractionDialogueInitMessage",
        "forge.net.mca.resources.data.dialogue.Question",
        "forge.net.conczin.mca.resources.data.dialogue.Question",
        "net.conczin.mca.resources.data.dialogue.Question",
        "forge.net.mca.resources.Dialogues",
        "forge.net.conczin.mca.resources.Dialogues",
        "net.conczin.mca.resources.Dialogues",
        "forge.net.mca.resources.data.dialogue.Answer",
        "forge.net.conczin.mca.resources.data.dialogue.Answer",
        "net.conczin.mca.resources.data.dialogue.Answer"
}, priority = 1200, remap = false)
public abstract class McaDialogueHook {

    @Inject(method = {"receive(Lnet/minecraft/server/level/ServerPlayer;)V",
            "handleServer(Lnet/minecraft/server/level/ServerPlayer;)V"}, at = @At("HEAD"), cancellable = true,
            remap = false, require = 0)
    private void mcamobcompat$dialogue(ServerPlayer player, CallbackInfo callback) {
        if (!CharacterActions.mayDialogue(this, player)) {
            callback.cancel();
        }
    }

    @Inject(method = "getValidAnswers", at = @At("HEAD"), remap = false, require = 0)
    private void mcamobcompat$clearSelectionBeforeAnswers(ServerPlayer player, @Coerce Villager villager,
                                                            CallbackInfoReturnable<List<String>> callback) {
        CharacterActions.endDialogueSelection();
    }

    /** Edits MCA's own list in place: MCA 7.7.2's packet filter refuses any other list class (see CharacterActions). */
    @Inject(method = "getValidAnswers", at = @At("RETURN"), remap = false, require = 0)
    private void mcamobcompat$answers(ServerPlayer player, @Coerce Villager villager,
                                      CallbackInfoReturnable<List<String>> callback) {
        CharacterActions.dialogueAnswers(this, player, villager, callback.getReturnValue());
    }

    @Inject(method = "selectAnswer", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$selectAnswerHead(@Coerce Villager villager, ServerPlayer player, String question,
                                               String answer, CallbackInfo callback) {
        if (CharacterActions.beginDialogueSelection(villager, player, question, answer)) {
            callback.cancel();
        }
    }

    @Inject(method = "selectAnswer", at = @At("RETURN"), remap = false, require = 0)
    private void mcamobcompat$selectAnswerReturn(@Coerce Villager villager, ServerPlayer player, String question,
                                                 String answer, CallbackInfo callback) {
        CharacterActions.endDialogueSelection();
    }

    @Inject(method = "isValidForConstraint", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$admitSelectedAnswer(Set<?> constraints, CallbackInfoReturnable<Boolean> callback) {
        if (CharacterActions.admitSelectedAnswer(this)) {
            callback.setReturnValue(true);
        }
    }
}
