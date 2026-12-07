package dev.otectus.mcamobcompat.hook.mixin;

import dev.otectus.mcamobcompat.event.GuardDamageRelayHandler;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The person's hurt hook: MCA's own {@code VillagerEntityMCA#hurt}, entered once at its head, so a hidden
 * person takes no hit but this mod's relay -- before MCA reacts to it.
 *
 * <p><b>Why a hook at all.</b> MCA's override reacts to a hit before it calls {@code super.hurt}, where the
 * loader's attack event fires: a player's hit sends the {@code villager.hurt} line ("Ouch! Why did you hit
 * me?"), costs hearts, raises the small bounty, and lets every MCA guard within 32 blocks warn the player and
 * then attack them. A hidden person stands inside its actor, so a sword's sweep, a splash potion or an
 * explosion aimed at the actor reaches the person too, and the attack event that refuses the damage comes too
 * late for all of that. A Pillager's person complained of being hit by the player fighting it, and a guard's
 * person was assaulted twice. No event fires earlier.
 *
 * <p>Only the person's own refusal is decided here ({@code GuardDamageRelayHandler.refusesDirectHit}): a hit
 * that is not this mod's relay and does not bypass invulnerability returns false at once, as the attack event
 * would have. Every relayed hit -- the actor's assault, its confirmed death -- still runs MCA's own override in
 * full. Every other villager passes straight through.
 *
 * <p>Three targets, as for the other MCA hooks: one exists in any MCA jar and {@code hook.HookPlugin} skips the
 * others. Both the official and the SRG method names are listed, since MCA's Forge jars carry SRG names for the
 * Minecraft methods they override. {@code require = 0}: where it does not land, the attack event still refuses
 * the damage, MCA's reaction comes back, and {@code /mcamobcompat characters adapters} says so. This class holds
 * MCA's dotted package names and is the exact allowlist entry for them; it names no MCA type.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.entity.VillagerEntityMCA",
        "forge.net.conczin.mca.entity.VillagerEntityMCA",
        "net.conczin.mca.entity.VillagerEntityMCA"
}, remap = false)
public abstract class McaProxyHurtHook {

    @Inject(method = {
            "hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            "m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void mcamobcompat$proxyHurt(DamageSource source, float amount, CallbackInfoReturnable<Boolean> callback) {
        if (GuardDamageRelayHandler.refusesDirectHit(this, source)) {
            callback.setReturnValue(false);
        }
    }
}
