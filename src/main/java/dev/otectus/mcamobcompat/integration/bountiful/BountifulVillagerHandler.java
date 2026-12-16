package dev.otectus.mcamobcompat.integration.bountiful;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardInteractions;
import dev.otectus.mcamobcompat.character.McaEditorBridge;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates Bountiful Villager ({@code bountiful_npc:receptionist}) MCA villagers on Forge 1.20.1:
 * preserves guild-structure board binding across MCA vanilla-to-MCA villager conversion, keeps
 * sneak-click open for MCA social access without stealing plain-click bounty/board/P1nero
 * interactions, and avoids duplicate identities.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class BountifulVillagerHandler {

    private record PendingBoard(ServerLevel level, Vec3 pos, List<String> boardTags,
                                VillagerProfession profession, long tick) {
    }

    private static final Map<UUID, PendingBoard> PENDING_BOARDS = new ConcurrentHashMap<>();
    private static final double CONVERSION_SLACK_SQR = 9.0D;
    private static final long MAX_AGE_TICKS = 10L;

    private BountifulVillagerHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Villager villager)
                || !BountifulVillagerModule.isReceptionistBridgeEnabled()) {
            return;
        }
        if (McaEntities.isMcaVillager(villager)) {
            adoptBoardTagIfPresent(level, villager);
            if (BountifulVillagerBridge.isReceptionist(villager)) {
                // VillagerFactory applies the profession without refreshing the brain, leaving
                // ValidateNearbyPoi(NONE) active so LoseUnimportantJobTask strips receptionist on tick 1.
                villager.refreshBrain(level);
            }
            return;
        }
        if (villager.getType() == EntityType.VILLAGER) {
            recordBoardTags(level, villager);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof Villager villager)) {
            return;
        }
        if (!McaEntities.isMcaVillager(villager) && villager.getType() == EntityType.VILLAGER) {
            recordBoardTags(level, villager);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!ModIntegrations.bountifulVillager().isPresent()) {
            return;
        }
        BountifulVillagerBridge.registerMcaDialogueExtensionsIfNeeded();
        if (!BountifulVillagerModule.isReceptionistBridgeEnabled()) {
            return;
        }
        if (!(event.getTarget() instanceof Villager villager)
                || !McaEntities.isMcaVillager(villager)
                || !BountifulVillagerBridge.isReceptionist(villager)) {
            return;
        }
        if (!villager.getTags().isEmpty()) {
            BountifulVillagerBridge.bindGuildBoardIfWaiting(villager);
        }
        Player player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || player == null
                || McaEditorBridge.isAppearanceTool(player.getMainHandItem())
                || McaEditorBridge.isAppearanceTool(player.getOffhandItem())
                || player.getMainHandItem().getItem() instanceof SpawnEggItem) {
            return;
        }
        if (!player.isShiftKeyDown()) {
            return;
        }
        // Sneak-click belongs to MCA social access on receptionist MCA villagers even when dialogue libs are active.
        if (event.getLevel().isClientSide) {
            event.setCancellationResult(InteractionResult.SUCCESS);
            event.setCanceled(true);
            return;
        }
        if (!(player instanceof ServerPlayer serverPlayer)
                || !villager.isAlive() || villager.isRemoved()
                || villager.level() != serverPlayer.level()
                || serverPlayer.distanceToSqr(villager) > 64.0D) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
            return;
        }
        InteractionResult mcaResult = GuardInteractions.withCrouch(serverPlayer, false,
                () -> villager.interact(serverPlayer, event.getHand()));
        event.setCancellationResult(mcaResult.consumesAction() ? mcaResult : InteractionResult.SUCCESS);
        event.setCanceled(true);
    }

    private static void recordBoardTags(ServerLevel level, Villager villager) {
        List<String> tags = new ArrayList<>();
        for (String tag : villager.getTags()) {
            if (BountifulVillagerBridge.isBoardTag(tag)) {
                tags.add(tag);
            }
        }
        VillagerProfession prof = villager.getVillagerData().getProfession();
        if (!tags.isEmpty() || BountifulVillagerBridge.isReceptionist(villager)) {
            PENDING_BOARDS.put(villager.getUUID(),
                    new PendingBoard(level, villager.position(), List.copyOf(tags), prof, level.getGameTime()));
        }
    }

    private static void adoptBoardTagIfPresent(ServerLevel level, Villager mcaVillager) {
        for (String tag : mcaVillager.getTags()) {
            if (BountifulVillagerBridge.isBoardTag(tag)) {
                BountifulVillagerBridge.bindGuildBoardIfWaiting(mcaVillager);
                return;
            }
        }
        if (PENDING_BOARDS.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Vec3 pos = mcaVillager.position();
        for (Map.Entry<UUID, PendingBoard> entry : List.copyOf(PENDING_BOARDS.entrySet())) {
            PendingBoard pending = entry.getValue();
            if (now - pending.tick() > MAX_AGE_TICKS) {
                PENDING_BOARDS.remove(entry.getKey());
                continue;
            }
            if (pending.level() == level && pending.pos().distanceToSqr(pos) <= CONVERSION_SLACK_SQR) {
                if (pending.profession() != null
                        && mcaVillager.getVillagerData().getProfession() == VillagerProfession.NONE) {
                    mcaVillager.setVillagerData(mcaVillager.getVillagerData().setProfession(pending.profession()));
                }
                for (String tag : pending.boardTags()) {
                    mcaVillager.addTag(tag);
                }
                if (!pending.boardTags().isEmpty()) {
                    BountifulVillagerBridge.bindGuildBoardIfWaiting(mcaVillager);
                }
                PENDING_BOARDS.remove(entry.getKey());
                return;
            }
        }
    }

    public static void clear() {
        PENDING_BOARDS.clear();
    }
}
