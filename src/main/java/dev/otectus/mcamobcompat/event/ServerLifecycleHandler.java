package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.CharacterTransport;
import dev.otectus.mcamobcompat.character.McaEditorBridge;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.RoleDialogue;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Per-server bookkeeping: what to settle when a server starts, at the end of each tick, when a player
 * leaves and when the server stops.
 *
 * <p>An integrated server stops every time a player leaves a single-player world and starts again
 * for the next one in the same JVM; state keyed by entity or player UUID, or holding live entities,
 * must not survive into a different world. A transition left open by an unclean stop is settled at
 * start, before any entity of that world has ticked.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class ServerLifecycleHandler {

    private ServerLifecycleHandler() {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        GuardProxySync.logMirroredEffects();
        CharacterTransitions.recover(event.getServer());
        RoleDialogue.extend();
    }

    /** Host replacements settle once the tick that opened them is over. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            CharacterTransitions.onServerTickEnd(event.getServer());
            CharacterTransport.onServerTick(event.getServer());
            dev.otectus.mcamobcompat.character.RecoveryOperations.tick(event.getServer());
            dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.onServerTickEnd();
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        McaEditorBridge.forget(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // Release temporary force-loaded Carry On chunks BEFORE worlds save chunks.dat.
        CharacterTransport.clear(event.getServer());
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) {
            GuardProxyHandler.clearLevel(level);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        GuardDamageRelayHandler.clear();
        GuardProxyHandler.clearPending();
        GuardProxySync.clear();
        GuardBridgeHandler.clear();
        MountPolicyHandler.clear();
        McaEditorBridge.clear();
        CharacterTransitions.clear();
        CharacterTransport.clear(event.getServer());
        RoleDialogue.clear();
        IllagerAdapter.clear();
        WanderingTraderAdapter.clear();
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.clear();
        dev.otectus.mcamobcompat.threat.ThreatHandler.clear();
        ClassificationCache.invalidate();
        NativeCharacterAdapters.invalidate();
        ChoreSafetyHandler.invalidateConfig();
    }
}
