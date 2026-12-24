package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.CharacterTransport;
import dev.otectus.mcamobcompat.character.InteractionAttention;
import dev.otectus.mcamobcompat.character.McaEditorBridge;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.RoleDialogue;
import dev.otectus.mcamobcompat.character.SurrenderDialogue;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.surrender.SurrenderConfig;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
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
        SurrenderDialogue.extend();
        dev.otectus.mcamobcompat.integration.bountiful.BountifulVillagerBridge
                .registerMcaDialogueExtensionsIfNeeded();
    }

    /** Host replacements settle once the tick that opened them is over. */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            CharacterTransitions.onServerTickEnd(event.getServer());
            CharacterTransport.onServerTick(event.getServer());
            dev.otectus.mcamobcompat.character.RecoveryOperations.tick(event.getServer());
            dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.onServerTickEnd();
            dev.otectus.mcamobcompat.integration.valarian.ValarianPromotionHandler.onServerTickEnd(event.getServer());
            SummonedZombieVillagerHandler.onServerTickEnd(event.getServer());
            SurrenderSystem.onServerTickEnd(event.getServer());
            InteractionAttention.onServerTickEnd(event.getServer());
            dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator.onServerTickEnd(event.getServer());
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        McaEditorBridge.forget(event.getEntity().getUUID());
        InteractionAttention.onPlayerInvalidated(event.getEntity().getServer(), event.getEntity().getUUID());
        dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator.onPlayerLogout(
                event.getEntity().getServer(), event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        InteractionAttention.onPlayerInvalidated(event.getEntity().getServer(), event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        InteractionAttention.onPlayerInvalidated(event.getEntity().getServer(), event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide && event.getEntity() instanceof ServerPlayer player) {
            InteractionAttention.onPlayerInvalidated(player.getServer(), player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        // Release temporary force-loaded Carry On chunks BEFORE worlds save chunks.dat.
        CharacterTransport.clear(event.getServer());
        dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator.clear(event.getServer());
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
        SurrenderDialogue.clear();
        IllagerAdapter.clear();
        WanderingTraderAdapter.clear();
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.clear();
        dev.otectus.mcamobcompat.integration.valarian.ValarianPromotionHandler.clear();
        dev.otectus.mcamobcompat.integration.bountiful.BountifulVillagerHandler.clear();
        dev.otectus.mcamobcompat.threat.ThreatHandler.clear();
        ClassificationCache.invalidate();
        NativeCharacterAdapters.invalidate();
        ChoreSafetyHandler.invalidateConfig();
        SurrenderConfig.invalidate();
        dev.otectus.mcamobcompat.character.TraitPolicy.invalidate();
        dev.otectus.mcamobcompat.character.SummonedZombieVillagerPolicy.invalidate();
        dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsRole.invalidate();
        dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsReflection.clear();
        dev.otectus.mcamobcompat.integration.millager.MillagerRole.invalidate();
        dev.otectus.mcamobcompat.integration.millager.MillagerReflection.clear();
        SummonedZombieVillagerHandler.clear();
        dev.otectus.mcamobcompat.character.SpawnProvenance.clear();
        SurrenderSystem.clear();
        dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator.clear(event.getServer());
        dev.otectus.mcamobcompat.integration.ambush.AmbushContext.clear();
    }
}
