package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The client end of {@link ProxyPairs}: records each association for the level the player is in,
 * keeps a paired identity hidden and narrow on the client too, and drops what it knows when the level
 * or the connection goes.
 *
 * <p>An association can arrive before either entity's own spawn packet (the player started tracking
 * the actor first), so it is stored by UUID and resolved when used, and hiding is also re-asserted
 * from the identity's client tick rather than only on arrival. Nothing is ever matched by nearness.
 * Physically client-only; reached from common code only through {@code DistExecutor}.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientProxyPairs {

    private ClientProxyPairs() {
    }

    /** Stores an association for the current client level and applies it to the identity if present. */
    public static void accept(ProxyPairs.Pair pair) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        ProxyPairs.Pair previous = ProxyPairs.clientPairs(level).get(pair.proxy());
        boolean changed = pair.remove() || !pair.equals(previous);
        ProxyPairs.store(level, pair);
        if (changed) {
            CharacterRenderViews.invalidate(pair.proxy());
        }
        Entity proxy = level.getEntity(pair.proxyId());
        if (proxy instanceof Villager villager) {
            if (pair.remove()) {
                villager.refreshDimensions();
            } else if (GuardProxy.isProxy(villager) && (changed || villager.getBbWidth() > GuardProxy.PROXY_WIDTH + 1.0E-3F)) {
                // An unchanged pair still reshapes an identity that arrived after it: the pair is sent when the
                // player starts tracking the actor and again for the identity, and the identity's spawn sized it
                // before anything here could know it was one.
                GuardProxy.hide(villager);
                villager.refreshDimensions();
            }
        }
    }

    /** Stores the server's routing and drawing policy, which every later click and frame reads. */
    public static void acceptPolicy(ProxyPairs.Policy policy) {
        ProxyPairs.storePolicy(policy);
    }

    @SubscribeEvent
    public static void onClientTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().level().isClientSide && event.getEntity() instanceof Villager villager
                && GuardProxy.isProxy(villager)) {
            GuardProxy.hide(villager);
        }
    }

    /** Ages the render views once a second, so the cache cannot outgrow what is on screen. */
    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END && Minecraft.getInstance().level != null) {
            CharacterRenderViews.tick(Minecraft.getInstance().level);
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            ProxyPairs.clearClient(level);
            CharacterRenderViews.clear();
            CharacterRenderHandler.resetFailures();
            AnimationBridge.reset();
            TownsteadRenderBridge.reset();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ProxyPairs.clearClient();
        CharacterRenderViews.clear();
        CharacterRenderHandler.resetFailures();
        AnimationBridge.reset();
        TownsteadRenderBridge.reset();
    }
}
