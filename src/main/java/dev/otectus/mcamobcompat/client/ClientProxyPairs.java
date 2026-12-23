package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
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
        ProxyPairs.store(level, pair);
        ProxyPairs.Pair stored = ProxyPairs.clientPairs(level).get(pair.proxy());
        boolean changed = !java.util.Objects.equals(previous, stored);
        if (changed) {
            CharacterRenderViews.invalidate(pair.proxy());
        }
        Entity proxy = level.getEntity(pair.proxyId());
        if (proxy instanceof Villager villager && villager.getUUID().equals(pair.proxy())) {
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

    /** Queries optional client item extensions (e.g. modded firearm poses) without naming mod classes. */
    public static HumanoidModel.ArmPose customItemArmPose(LivingEntity actor, InteractionHand hand, ItemStack stack) {
        if (actor == null || hand == null || stack == null || stack.isEmpty()) {
            return null;
        }
        return IClientItemExtensions.of(stack).getArmPose(actor, hand, stack);
    }

    @SubscribeEvent
    public static void onClientTick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().level().isClientSide && event.getEntity() instanceof Villager villager
                && GuardProxy.isProxy(villager)) {
            GuardProxy.hide(villager);
        }
    }

    /** Redirects crosshair targeting away from any hidden proxy before other mods inspect it. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        normalizeCrosshairTarget(mc);
        if (event.phase == TickEvent.Phase.END && mc.level != null) {
            CharacterRenderViews.tick(mc.level);
        }
    }

    /** Handles Townstead's talk key against a bridged mob after crosshair normalization and before Townstead's own listener. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onTickTalkKey(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null && mc.level != null && mc.crosshairPickEntity instanceof Mob actor) {
            Villager identity = ProxyPairs.clientIdentityOf(actor);
            if (identity != null || ProxyPairs.clientPairOfActor(actor) != null) {
                Screen screen = TownsteadRenderBridge.handleTalkKeyOnBridgedActor(actor, identity);
                if (screen != null) {
                    mc.setScreen(screen);
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.hitResult instanceof EntityHitResult ehr
                && ehr.getEntity() instanceof Villager villager
                && (GuardProxy.isProxy(villager) || ProxyPairs.isClientProxy(villager))) {
            normalizeCrosshairTarget(mc);
            if (!(mc.hitResult instanceof EntityHitResult next) || next.getEntity() == villager) {
                event.setCanceled(true);
                event.setSwingHand(false);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (TownsteadRenderBridge.shouldCancelDialogueScreen(event.getNewScreen(), Minecraft.getInstance().level)) {
            event.setCanceled(true);
        }
    }

    /**
     * Relabels MCA's {@code gui.button.trade} button on {@code InteractScreen} when the bridged character opens
     * a role-specific primary GUI (such as Craftsman {@code Craft Orders} or Courier {@code Routes}).
     */
    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Pre event) {
        Entity target = McaBinding.interactScreenVillager(event.getScreen()).orElse(null);
        if (!(target instanceof Villager villager) || !(GuardProxy.isProxy(villager) || ProxyPairs.isClientProxy(villager))) {
            return;
        }
        Mob actor = ProxyPairs.clientGuardOf(villager);
        if (actor == null) {
            actor = GuardProxy.nearbyGuardOf(villager);
        }
        if (actor == null) {
            return;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(actor);
        String labelKey = adapter == null ? null : adapter.primaryScreenButtonKey(actor);
        if (labelKey == null) {
            return;
        }
        for (GuiEventListener child : event.getScreen().children()) {
            if (child instanceof AbstractWidget widget
                    && widget.getMessage().getContents() instanceof TranslatableContents contents
                    && "gui.button.trade".equals(contents.getKey())) {
                widget.setMessage(Component.translatable(labelKey));
            }
        }
    }

    private static void normalizeCrosshairTarget(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        if (mc.hitResult instanceof EntityHitResult ehr
                && ehr.getEntity() instanceof Villager villager
                && (GuardProxy.isProxy(villager) || ProxyPairs.isClientProxy(villager))) {
            Mob actor = ProxyPairs.clientGuardOf(villager);
            if (actor == null) {
                actor = GuardProxy.nearbyGuardOf(villager);
            }
            if (actor != null && actor.isAlive() && !actor.isRemoved()) {
                mc.hitResult = new EntityHitResult(actor, ehr.getLocation());
                mc.crosshairPickEntity = actor;
            } else {
                mc.crosshairPickEntity = null;
                double range = mc.gameMode != null ? mc.gameMode.getPickRange() : 4.5D;
                mc.hitResult = mc.player.pick(range, 1.0F, false);
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            ProxyPairs.clearClient(level);
            CharacterRenderViews.clear();
            UndeadVisualBridge.clear();
            CharacterRenderHandler.resetFailures();
            DestinyOfferClient.clear();
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ProxyPairs.clearClient();
        CharacterRenderViews.clear();
        UndeadVisualBridge.clear();
        CharacterRenderHandler.resetFailures();
        PortraitFraming.invalidate();
        AnimationBridge.reset();
        TownsteadRenderBridge.reset();
        DestinyOfferClient.clear();
    }
}
