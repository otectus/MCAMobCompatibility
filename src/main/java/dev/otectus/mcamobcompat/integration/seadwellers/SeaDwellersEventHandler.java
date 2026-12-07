package dev.otectus.mcamobcompat.integration.seadwellers;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Forge event handler for Realm RPG: Sea Dwellers safety and continuity:
 * <ul>
 *   <li>Blocks Sea Dwellers' Heart of the Sea conversion from destroying MCA villagers (or bridged
 *       Wandering Traders) underwater, running at {@code HIGH} priority on both logical sides.</li>
 *   <li>Opens a {@link CharacterTransitions#onNativeReplacement} bracket around 1.20.1 Seashell role
 *       changes so a befriended Mermorph keeps its MCA identity, hearts, and family history when
 *       switched to another Mermorph role.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class SeaDwellersEventHandler {

    private SeaDwellersEventHandler() {
    }

    /** Whether {@code player} currently carries {@code seadwellers:mermorph_rage}. */
    public static boolean hasMermorphRage(Player player) {
        if (player == null || !BuiltInRegistries.MOB_EFFECT.containsKey(SeaDwellersModule.MERMORPH_RAGE_ID)) {
            return false;
        }
        MobEffect rage = BuiltInRegistries.MOB_EFFECT.get(SeaDwellersModule.MERMORPH_RAGE_ID);
        return rage != null && player.hasEffect(rage);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!ModIntegrations.seaDwellers().isActive()) {
            return;
        }
        Player player = event.getEntity();
        Entity target = event.getTarget();

        if (isProtectedConversion(player, target)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            if (!event.getLevel().isClientSide && event.getHand() == InteractionHand.MAIN_HAND) {
                player.displayClientMessage(
                        Component.translatable("message.mcamobcompat.seadwellers.conversion_blocked"), true);
                McaMobCompat.debug("Blocked Sea Dwellers Heart of the Sea conversion of {} by {}",
                        target.getName().getString(), player.getName().getString());
            }
            return;
        }

        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND
                || !(target instanceof Mob mob) || !SeaDwellersAdapter.INSTANCE.bridges(mob)
                || mob.getServer() == null || !GuardIdentityStore.hasRecord(mob.getServer(), mob.getUUID())) {
            return;
        }
        String mainTarget = seashellTarget(player.getMainHandItem());
        String offTarget = seashellTarget(player.getOffhandItem());
        if ((mainTarget != null) != (offTarget != null)) {
            String targetPath = mainTarget != null ? mainTarget : offTarget;
            EntityType<?> expected = BuiltInRegistries.ENTITY_TYPE
                    .getOptional(McaMobCompat.location(ModIds.SEA_DWELLERS, targetPath)).orElse(null);
            if (expected != null && expected != mob.getType()) {
                CharacterTransitions.onNativeReplacement(mob, player, expected);
            }
        }
    }

    private static boolean isProtectedConversion(Player player, Entity target) {
        if (!ModIntegrations.seaDwellers().blocksVillagerConversion() || !(target instanceof LivingEntity living)) {
            return false;
        }
        if (living.isBaby() || !living.hasEffect(MobEffects.WATER_BREATHING) || !target.isInWaterRainOrBubble()) {
            return false;
        }
        boolean protectedTarget = McaEntities.isMcaVillager(target) && !GuardProxy.isProxy(target);
        if (!protectedTarget && target instanceof WanderingTrader trader) {
            protectedTarget = trader.level().isClientSide
                    ? ProxyPairs.clientPairOfActor(trader) != null
                    : trader.getPersistentData().hasUUID(GuardProxy.KEY_PROXY) || CharacterBridge.isBridgedActor(trader);
        }
        if (!protectedTarget) {
            return false;
        }
        return player.getMainHandItem().is(SeaDwellersModule.TURN_ITEMS)
                || player.getOffhandItem().is(SeaDwellersModule.TURN_ITEMS);
    }

    private static String seashellTarget(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return itemId == null ? null
                : SeaDwellerRole.seashellTargetEntityPath(itemId.getNamespace(), itemId.getPath());
    }
}
