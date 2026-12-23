package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.SpawnProvenance;
import dev.otectus.mcamobcompat.character.SummonedZombieVillagerPolicy;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.surrender.OwnerResolvers;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.PlayerTeam;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Handles mod-summoned zombie villagers (Z1, e.g. Born in Chaos Missionary summons) after
 * surrender cancellation has run, making one authoritative decision per spawn.
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class SummonedZombieVillagerHandler {

    private static final int MAX_PENDING = 256;

    private record PendingConversion(WeakReference<ServerLevel> levelRef, WeakReference<ZombieVillager> entityRef) {
    }

    private static final Deque<PendingConversion> PENDING = new ArrayDeque<>();
    private static final AtomicBoolean WARNED_SPAWN_QUEUE_CONFLICT = new AtomicBoolean();

    private SummonedZombieVillagerHandler() {
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.isCanceled() || event.loadedFromDisk() || event.getLevel().isClientSide
                || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!(event.getEntity() instanceof ZombieVillager zv)) {
            return;
        }
        if (zv.getPersistentData().contains(SummonedZombieVillagerPolicy.KEY_DECISION)) {
            return;
        }
        if (McaEntities.isMcaZombieVillager(zv) || McaEntities.isMcaVillager(zv)) {
            return;
        }
        MobSpawnType reason = SpawnProvenance.of(zv);
        if (reason != MobSpawnType.MOB_SUMMONED) {
            return;
        }

        ResourceLocation entityKey = EntityType.getKey(zv.getType());
        String entityTypeId = entityKey == null ? "" : entityKey.toString();
        String summonerTypeId = resolveExplicitSummonerType(level, zv);
        boolean exactVanillaClass = zv.getClass() == ZombieVillager.class;
        String dimId = level.dimension().location().toString();

        SummonedZombieVillagerPolicy.Decision decision = SummonedZombieVillagerPolicy.current().evaluate(
                entityTypeId,
                exactVanillaClass,
                false,
                true,
                summonerTypeId,
                McaBinding.mcaOverwriteOriginalZombieVillagers(),
                McaBinding.mcaIsDimensionBlacklisted(dimId),
                McaBinding.mcaHasBlacklistedTag(zv.getTags()),
                McaBinding.mcaFractionOfVanillaZombies(),
                zv.getRandom().nextFloat());

        if (summonerTypeId != null) {
            zv.getPersistentData().putString(SummonedZombieVillagerPolicy.KEY_SUMMONER, summonerTypeId);
        }
        warnIfMcaSpawnQueueConflicts(decision.route());
        switch (decision.route()) {
            case SKIP -> zv.getPersistentData().putString(
                    SummonedZombieVillagerPolicy.KEY_DECISION, "skipped:" + decision.reason());
            case VISUAL_BRIDGE -> {
                zv.getPersistentData().putString(
                        SummonedZombieVillagerPolicy.KEY_DECISION, "visual:" + decision.reason());
                zv.addTag(SummonedZombieVillagerPolicy.TAG_UNDEAD_VISUAL);
                McaMobCompat.debug("Tagged summoned zombie villager {} ({}) for visual MCA undead bridge ({}).",
                        zv.getUUID(), entityTypeId, decision.reason());
            }
            case CONVERT_TO_MCA -> {
                zv.getPersistentData().putString(
                        SummonedZombieVillagerPolicy.KEY_DECISION, "pending_convert:" + decision.reason());
                enqueue(level, zv);
            }
        }
    }

    private static void enqueue(ServerLevel level, ZombieVillager zv) {
        if (PENDING.size() >= MAX_PENDING) {
            zv.getPersistentData().putString(SummonedZombieVillagerPolicy.KEY_DECISION, "visual:queue_full");
            zv.addTag(SummonedZombieVillagerPolicy.TAG_UNDEAD_VISUAL);
            return;
        }
        PENDING.addLast(new PendingConversion(new WeakReference<>(level), new WeakReference<>(zv)));
    }

    public static void onServerTickEnd(MinecraftServer server) {
        if (PENDING.isEmpty() || server == null) {
            return;
        }
        PendingConversion item;
        while ((item = PENDING.pollFirst()) != null) {
            ServerLevel level = item.levelRef().get();
            ZombieVillager original = item.entityRef().get();
            if (level == null || original == null || original.isRemoved() || !original.isAlive()
                    || !GuardProxy.isPresentInLevel(level, original)) {
                continue;
            }
            convertSafely(level, original);
        }
    }

    private static void convertSafely(ServerLevel level, ZombieVillager original) {
        UUID seed = original.getUUID();
        boolean female = (seed.getLeastSignificantBits() & 1L) != 0L;
        ResourceLocation targetId = female ? McaEntities.FEMALE_ZOMBIE_VILLAGER : McaEntities.MALE_ZOMBIE_VILLAGER;
        EntityType<?> mcaType = BuiltInRegistries.ENTITY_TYPE.getOptional(targetId).orElse(null);
        if (mcaType == null || !targetId.equals(BuiltInRegistries.ENTITY_TYPE.getKey(mcaType))) {
            fallbackToVisual(original, "mca_zombie_type_missing");
            return;
        }
        Entity created = mcaType.create(level);
        if (!(created instanceof ZombieVillager replacement)) {
            if (created != null) {
                created.discard();
            }
            fallbackToVisual(original, "mca_zombie_not_zombie_villager");
            return;
        }

        replacement.moveTo(original.getX(), original.getY(), original.getZ(), original.getYRot(), original.getXRot());
        replacement.setYHeadRot(original.getYHeadRot());
        replacement.setYBodyRot(original.yBodyRot);
        replacement.setDeltaMovement(original.getDeltaMovement());

        try {
            if (!ProxySpawnHandler.initialize(replacement, level)) {
                replacement.discard();
                fallbackToVisual(original, "spawn_init_rejected");
                return;
            }
            transferState(level, original, replacement);
            replacement.getPersistentData().putString(SummonedZombieVillagerPolicy.KEY_DECISION, "converted");
            if (original.getPersistentData().contains(SummonedZombieVillagerPolicy.KEY_SUMMONER)) {
                replacement.getPersistentData().putString(
                        SummonedZombieVillagerPolicy.KEY_SUMMONER,
                        original.getPersistentData().getString(SummonedZombieVillagerPolicy.KEY_SUMMONER));
            }
            if (!level.addFreshEntity(replacement)) {
                replacement.discard();
                fallbackToVisual(original, "level_refused_replacement");
                return;
            }
        } catch (RuntimeException failure) {
            replacement.discard();
            McaMobCompat.debug("Summoned zombie villager conversion failed for {}; falling back to visual bridge: {}",
                    original.getUUID(), failure.toString());
            fallbackToVisual(original, "conversion_exception");
            return;
        }

        Entity vehicle = original.getVehicle();
        List<Entity> passengers = List.copyOf(original.getPassengers());
        original.stopRiding();
        for (Entity p : passengers) {
            p.stopRiding();
        }
        if (vehicle != null && vehicle.isAlive() && !vehicle.isRemoved()) {
            replacement.startRiding(vehicle, true);
        }
        for (Entity p : passengers) {
            if (p.isAlive() && !p.isRemoved()) {
                p.startRiding(replacement, true);
            }
        }
        original.discard();
        McaMobCompat.debug("Converted summoned vanilla zombie villager {} into MCA undead {} ({}).",
                seed, replacement.getUUID(), targetId);
    }

    private static void transferState(ServerLevel level, ZombieVillager src, ZombieVillager dst) {
        dst.setBaby(src.isBaby());
        dst.setVillagerData(src.getVillagerData());
        dst.setVillagerXp(src.getVillagerXp());
        if (src.hasCustomName()) {
            dst.setCustomName(src.getCustomName());
            dst.setCustomNameVisible(src.isCustomNameVisible());
        }
        if (src.isPersistenceRequired()) {
            dst.setPersistenceRequired();
        }
        dst.setCanPickUpLoot(src.canPickUpLoot());
        dst.setLeftHanded(src.isLeftHanded());
        dst.setNoAi(src.isNoAi());
        dst.setSilent(src.isSilent());
        dst.setInvulnerable(src.isInvulnerable());

        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = src.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                dst.setItemSlot(slot, stack.copy());
            }
        }

        float srcMax = src.getMaxHealth();
        float fraction = srcMax > 0.0F ? Math.max(0.0F, Math.min(1.0F, src.getHealth() / srcMax)) : 1.0F;
        dst.setHealth(Math.max(1.0F, dst.getMaxHealth() * fraction));

        for (MobEffectInstance effect : src.getActiveEffects()) {
            dst.addEffect(new MobEffectInstance(effect));
        }
        if (src.getTarget() != null && src.getTarget().isAlive()) {
            dst.setTarget(src.getTarget());
        }
        if (src.getTeam() instanceof PlayerTeam team) {
            level.getScoreboard().addPlayerToTeam(dst.getStringUUID(), team);
        }
        for (String tag : src.getTags()) {
            if (!tag.startsWith(McaMobCompat.MOD_ID)) {
                dst.addTag(tag);
            }
        }
    }

    private static void fallbackToVisual(ZombieVillager original, String reason) {
        original.getPersistentData().putString(SummonedZombieVillagerPolicy.KEY_DECISION, "visual:" + reason);
        original.addTag(SummonedZombieVillagerPolicy.TAG_UNDEAD_VISUAL);
    }

    private static String resolveExplicitSummonerType(ServerLevel level, ZombieVillager zv) {
        OwnerResolvers.OwnerStep step = OwnerResolvers.resolveDirectOwner(zv);
        Entity owner = step.entity();
        if (owner == null && step.uuid() != null) {
            owner = level.getEntity(step.uuid());
        }
        if (owner == null) {
            return null;
        }
        ResourceLocation key = EntityType.getKey(owner.getType());
        return key == null ? null : key.toString();
    }

    private static void warnIfMcaSpawnQueueConflicts(SummonedZombieVillagerPolicy.Route route) {
        if (route == SummonedZombieVillagerPolicy.Route.SKIP) {
            return;
        }
        if (McaBinding.mcaAllowsSpawnReason("mob_summoned")
                && WARNED_SPAWN_QUEUE_CONFLICT.compareAndSet(false, true)) {
            McaMobCompat.LOGGER.warn(
                    "MCA's allowedSpawnReasons includes \"mob_summoned\", which can race with or bypass "
                            + "MCA: Mob Compatibility's summonedZombieVillagers ({}) handling via MCA's SpawnQueue. "
                            + "Remove \"mob_summoned\" from MCA's allowedSpawnReasons so summoned zombie villagers "
                            + "preserve summoner ownership, VISUAL_ONLY mode, and full state transfer.",
                    route);
        }
    }

    public static void clear() {
        PENDING.clear();
        WARNED_SPAWN_QUEUE_CONFLICT.set(false);
    }
}
