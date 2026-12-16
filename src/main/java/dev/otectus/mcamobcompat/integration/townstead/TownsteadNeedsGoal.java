package dev.otectus.mcamobcompat.integration.townstead;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.ProxyEffects;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * Autonomous Townstead physiological-needs goal attached to participating bridged actors whose proxy
 * villagers carry {@code NoAI = true} and therefore cannot execute Townstead's native villager brain tasks.
 *
 * <p>Registered at moderate priority so combat, defense, swim, active trades, open MCA conversations,
 * MCACrime restraints, and non-emergency player orders always take precedence.
 */
public final class TownsteadNeedsGoal extends Goal {

    private enum Phase {
        IDLE,
        SEEK_FOOD_SLOT,
        SEEK_FOOD_ITEM,
        SEEK_DRINK_SLOT,
        SEEK_WATER,
        SEEK_BED,
        RESTING,
        IN_PLACE_RECOVERY,
        SEEK_SHELTER
    }

    private static final double MOVE_SPEED = 1.05D;
    private static final double ARRIVE_DIST_SQR = 6.25D;
    private static final int MAX_SEEK_TICKS = 300;
    private static final int MAX_REST_TICKS = 600;
    private static final int SEARCH_COOLDOWN_TICKS = 60;
    private static final int FAIL_BACKOFF_TICKS = 160;

    private final Mob actor;
    private volatile TownsteadNeedsProfile profile;

    private Phase phase = Phase.IDLE;
    private BlockPos targetPos;
    private TownsteadServerBridge.FoodSlotRef targetSlot;
    private ItemEntity targetItem;
    private int taskTicks;
    private int restPulseTicks;
    private int repathTicks;
    private long nextSearchTick;
    private boolean seekingThermalFlag;

    public TownsteadNeedsGoal(Mob actor, TownsteadNeedsProfile initialProfile) {
        this.actor = actor;
        this.profile = initialProfile;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    void detach() {
        actor.goalSelector.removeGoal(this);
    }

    boolean belongsTo(Mob entity) {
        return actor == entity;
    }

    public void updateProfile(TownsteadNeedsProfile updated) {
        if (updated != null) {
            this.profile = updated;
        }
    }

    @Override
    public boolean canUse() {
        TownsteadNeedsProfile prof = this.profile;
        if (!prof.participates() || !TownsteadModule.needsEnabled() || !TownsteadServerBridge.isAvailable()) {
            return false;
        }
        if (!(actor.level() instanceof ServerLevel level) || !baseActorReady()) {
            return false;
        }
        Villager proxy = GuardProxy.proxyOf(actor);
        if (proxy == null || McaBinding.interactingPlayer(proxy).isPresent()) {
            return false;
        }
        TownsteadServerBridge.NeedsSnapshot snap = TownsteadServerBridge.readNeeds(proxy);
        boolean hungerActive = prof.hunger() && TownsteadServerBridge.isHungerActive() && !snap.suppressesHunger();
        boolean thirstActive = prof.thirst() && TownsteadServerBridge.isThirstActive() && !snap.suppressesThirst();
        boolean fatigueActive = prof.fatigue() && TownsteadServerBridge.isFatigueActive() && TownsteadModule.needsRestEnabled();
        boolean tempActive = prof.temperature() && prof.autonomousThermalRelief()
                && TownsteadServerBridge.isTemperatureActive()
                && TownsteadModule.needsThermalReliefEnabled()
                && !snap.suppressesTemperature();

        boolean wantsFood = hungerActive && (snap.hunger() <= 45 || snap.eatingMode());
        boolean wantsDrink = thirstActive && (snap.thirst() <= 8 || snap.drinkingMode());
        boolean wantsRest = fatigueActive && (snap.fatigue() >= 14 || snap.collapsed()
                || (isNight(level) && snap.fatigue() >= 8));
        boolean wantsShelter = tempActive && (snap.thermalCrisis() || Math.abs(snap.thermalTier()) >= 2);
        if (!wantsFood && !wantsDrink && !wantsRest && !wantsShelter) {
            return false;
        }

        boolean emergency = prof.isEmergency(snap.hunger(), snap.thirst(), thirstActive, snap.collapsed(), snap.thermalCrisis());
        if (!emergency && hasActiveOrder()) {
            return false;
        }

        long gameTime = level.getGameTime();
        // Immediate self-service from actor or proxy inventory avoids unnecessary pathfinding.
        if (wantsDrink) {
            if (prof.aquaticHydration() && actor.isInWaterOrRain()) {
                TownsteadServerBridge.hydrateFromNaturalWater(proxy, gameTime);
                playConsumeFeedback(false);
                return false;
            }
            if (consumeFromInventories(proxy, false)) {
                return false;
            }
        }
        if (wantsFood && consumeFromInventories(proxy, true)) {
            return false;
        }

        if (gameTime < nextSearchTick) {
            return false;
        }
        nextSearchTick = gameTime + (emergency ? 20 : SEARCH_COOLDOWN_TICKS);

        // Priority order: critical survival needs (thirst/hunger) -> shelter -> rest.
        if (wantsDrink && snap.thirst() <= snap.hunger() / 5) {
            if (planDrinkSeek(level, proxy)) {
                return true;
            }
        }
        if (wantsFood) {
            if (planFoodSeek(level, proxy)) {
                return true;
            }
        }
        if (wantsDrink) {
            if (planDrinkSeek(level, proxy)) {
                return true;
            }
        }
        if (wantsShelter) {
            if (planShelterSeek(level, proxy, snap.bodyTempTenths() > 370)) {
                return true;
            }
        }
        if (wantsRest) {
            if (planRestSeek(level, snap.collapsed(), prof)) {
                return true;
            }
        }

        nextSearchTick = gameTime + (emergency ? 20 : FAIL_BACKOFF_TICKS);
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        if (phase == Phase.IDLE || !profile.participates()
                || !TownsteadModule.needsEnabled() || !TownsteadServerBridge.isAvailable()) {
            return false;
        }
        if (!(actor.level() instanceof ServerLevel) || !baseActorReady()) {
            return false;
        }
        Villager proxy = GuardProxy.proxyOf(actor);
        if (proxy == null || McaBinding.interactingPlayer(proxy).isPresent()) {
            return false;
        }
        int limit = (phase == Phase.RESTING || phase == Phase.IN_PLACE_RECOVERY) ? MAX_REST_TICKS : MAX_SEEK_TICKS;
        if (taskTicks >= limit) {
            return false;
        }
        TownsteadServerBridge.NeedsSnapshot snap = TownsteadServerBridge.readNeeds(proxy);
        boolean emergency = profile.isEmergency(snap.hunger(), snap.thirst(), TownsteadServerBridge.isThirstActive(),
                snap.collapsed(), snap.thermalCrisis());
        if (!emergency && hasActiveOrder()) {
            return false;
        }
        return switch (phase) {
            case SEEK_FOOD_SLOT -> targetSlot != null && snap.hunger() < 80;
            case SEEK_FOOD_ITEM -> targetItem != null && targetItem.isAlive() && snap.hunger() < 80;
            case SEEK_DRINK_SLOT -> targetSlot != null && snap.thirst() < 18;
            case SEEK_WATER -> targetPos != null && snap.thirst() < 18;
            case SEEK_BED, RESTING -> targetPos != null && snap.fatigue() > 2;
            case IN_PLACE_RECOVERY -> snap.collapsed() || snap.fatigue() > 12;
            case SEEK_SHELTER -> targetPos != null && (snap.thermalCrisis() || Math.abs(snap.thermalTier()) > 1);
            case IDLE -> false;
        };
    }

    @Override
    public void start() {
        this.taskTicks = 0;
        this.restPulseTicks = 0;
        this.repathTicks = 0;
        if (phase == Phase.SEEK_SHELTER) {
            Villager proxy = GuardProxy.proxyOf(actor);
            if (proxy != null) {
                TownsteadServerBridge.setSeekingRelief(proxy, true);
                seekingThermalFlag = true;
            }
        }
    }

    @Override
    public void stop() {
        if (seekingThermalFlag) {
            Villager proxy = GuardProxy.proxyOf(actor);
            if (proxy != null) {
                TownsteadServerBridge.setSeekingRelief(proxy, false);
            }
            seekingThermalFlag = false;
        }
        phase = Phase.IDLE;
        targetPos = null;
        targetSlot = null;
        targetItem = null;
        taskTicks = 0;
        restPulseTicks = 0;
        actor.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (!(actor.level() instanceof ServerLevel level)) {
            phase = Phase.IDLE;
            return;
        }
        Villager proxy = GuardProxy.proxyOf(actor);
        if (proxy == null) {
            phase = Phase.IDLE;
            return;
        }
        taskTicks++;
        switch (phase) {
            case SEEK_FOOD_SLOT -> tickContainerConsume(level, proxy, true);
            case SEEK_FOOD_ITEM -> tickDroppedFoodConsume(proxy);
            case SEEK_DRINK_SLOT -> tickContainerConsume(level, proxy, false);
            case SEEK_WATER -> tickNaturalWaterDrink(level, proxy);
            case SEEK_BED -> tickMoveToBed(level, proxy);
            case RESTING -> tickResting(proxy, 2, 40, false);
            case IN_PLACE_RECOVERY -> tickResting(proxy, 1, 60, true);
            case SEEK_SHELTER -> tickShelter(level, proxy);
            case IDLE -> {
            }
        }
    }

    private void tickContainerConsume(ServerLevel level, Villager proxy, boolean food) {
        if (targetSlot == null) {
            phase = Phase.IDLE;
            return;
        }
        BlockPos dest = targetSlot.pos();
        actor.getLookControl().setLookAt(dest.getX() + 0.5D, dest.getY() + 0.5D, dest.getZ() + 0.5D);
        if (actor.distanceToSqr(dest.getX() + 0.5D, dest.getY() + 0.5D, dest.getZ() + 0.5D) <= ARRIVE_DIST_SQR) {
            actor.getNavigation().stop();
            ItemStack extracted = TownsteadServerBridge.extractSlot(level, targetSlot);
            if (!extracted.isEmpty() && applyExtractedItem(proxy, extracted, food)) {
                playConsumeFeedback(food);
            }
            phase = Phase.IDLE;
            return;
        }
        maintainMove(dest.getX() + 0.5D, dest.getY(), dest.getZ() + 0.5D);
    }

    private void tickDroppedFoodConsume(Villager proxy) {
        if (targetItem == null || !targetItem.isAlive()) {
            phase = Phase.IDLE;
            return;
        }
        actor.getLookControl().setLookAt(targetItem, 30.0F, 30.0F);
        if (actor.distanceToSqr(targetItem) <= ARRIVE_DIST_SQR) {
            actor.getNavigation().stop();
            ItemStack stack = targetItem.getItem();
            if (!stack.isEmpty() && TownsteadServerBridge.isSafeFood(stack)) {
                ItemStack single = stack.copy();
                single.setCount(1);
                if (TownsteadServerBridge.consumeFoodOrDrink(proxy, single)) {
                    stack.shrink(1);
                    if (stack.isEmpty()) {
                        targetItem.discard();
                    } else {
                        targetItem.setItem(stack);
                    }
                    deliverRemainder(proxy, TownsteadServerBridge.consumptionRemainder(single));
                    playConsumeFeedback(true);
                }
            }
            phase = Phase.IDLE;
            return;
        }
        if (repathTicks-- <= 0) {
            repathTicks = 12;
            actor.getNavigation().moveTo(targetItem, MOVE_SPEED);
        }
    }

    private void tickNaturalWaterDrink(ServerLevel level, Villager proxy) {
        if (targetPos == null) {
            phase = Phase.IDLE;
            return;
        }
        actor.getLookControl().setLookAt(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D);
        if (actor.isInWaterOrRain()
                || actor.distanceToSqr(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D) <= ARRIVE_DIST_SQR) {
            actor.getNavigation().stop();
            TownsteadServerBridge.hydrateFromNaturalWater(proxy, level.getGameTime());
            playConsumeFeedback(false);
            phase = Phase.IDLE;
            return;
        }
        maintainMove(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D);
    }

    private void tickMoveToBed(ServerLevel level, Villager proxy) {
        if (targetPos == null) {
            phase = Phase.IDLE;
            return;
        }
        BlockState state = level.getBlockState(targetPos);
        if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.OCCUPIED)) {
            phase = Phase.IDLE;
            return;
        }
        if (actor.distanceToSqr(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D) <= ARRIVE_DIST_SQR) {
            actor.getNavigation().stop();
            phase = Phase.RESTING;
            restPulseTicks = 0;
            return;
        }
        maintainMove(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D);
    }

    private void tickResting(Villager proxy, int energyStep, int interval, boolean capAtRecovered) {
        actor.getNavigation().stop();
        restPulseTicks++;
        if (restPulseTicks % interval == 0) {
            if (capAtRecovered) {
                TownsteadServerBridge.NeedsSnapshot snap = TownsteadServerBridge.readNeeds(proxy);
                if (snap.fatigue() <= 10) {
                    phase = Phase.IDLE;
                    return;
                }
            }
            TownsteadServerBridge.restoreFatigue(proxy, energyStep);
        }
    }

    private void tickShelter(ServerLevel level, Villager proxy) {
        if (targetPos == null) {
            phase = Phase.IDLE;
            return;
        }
        double distSqr = actor.distanceToSqr(targetPos.getX() + 0.5D, targetPos.getY() + 0.5D, targetPos.getZ() + 0.5D);
        if (distSqr <= ARRIVE_DIST_SQR || !level.canSeeSky(actor.blockPosition())) {
            actor.getNavigation().stop();
            restPulseTicks++;
            if (restPulseTicks % 40 == 0) {
                TownsteadServerBridge.easeTemperatureTowardNeutral(proxy, 4);
            }
            return;
        }
        maintainMove(targetPos.getX() + 0.5D, targetPos.getY(), targetPos.getZ() + 0.5D);
    }

    private void maintainMove(double x, double y, double z) {
        if (repathTicks-- <= 0 || actor.getNavigation().isDone()) {
            repathTicks = 15;
            actor.getNavigation().moveTo(x, y, z, MOVE_SPEED);
        }
    }

    private boolean consumeFromInventories(Villager proxy, boolean food) {
        Optional<SimpleContainer> recruitsInv = RecruitsBinding.inventory(actor);
        if (recruitsInv.isPresent() && consumeFromContainer(recruitsInv.get(), proxy, food)) {
            return true;
        }
        if (actor instanceof InventoryCarrier carrier && consumeFromContainer(carrier.getInventory(), proxy, food)) {
            return true;
        }
        return consumeFromContainer(proxy.getInventory(), proxy, food);
    }

    private boolean consumeFromContainer(Container container, Villager proxy, boolean food) {
        if (container == null) {
            return false;
        }
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            boolean match = food ? TownsteadServerBridge.isSafeFood(stack) : TownsteadServerBridge.isDrink(stack);
            if (!match) {
                continue;
            }
            ItemStack single = stack.copy();
            single.setCount(1);
            if (TownsteadServerBridge.consumeFoodOrDrink(proxy, single)) {
                stack.shrink(1);
                container.setChanged();
                deliverRemainder(proxy, TownsteadServerBridge.consumptionRemainder(single));
                playConsumeFeedback(food);
                return true;
            }
        }
        return false;
    }

    private boolean applyExtractedItem(Villager proxy, ItemStack stack, boolean food) {
        boolean match = food ? TownsteadServerBridge.isSafeFood(stack) : TownsteadServerBridge.isDrink(stack);
        if (!match) {
            deliverRemainder(proxy, stack);
            return false;
        }
        ItemStack single = stack.copy();
        single.setCount(1);
        if (TownsteadServerBridge.consumeFoodOrDrink(proxy, single)) {
            deliverRemainder(proxy, TownsteadServerBridge.consumptionRemainder(single));
            return true;
        }
        deliverRemainder(proxy, stack);
        return false;
    }

    private void deliverRemainder(Villager proxy, ItemStack remainder) {
        if (remainder == null || remainder.isEmpty()) {
            return;
        }
        ItemStack left = remainder.copy();
        Optional<SimpleContainer> recruitsInv = RecruitsBinding.inventory(actor);
        if (recruitsInv.isPresent()) {
            left = recruitsInv.get().addItem(left);
        }
        if (!left.isEmpty() && actor instanceof InventoryCarrier carrier) {
            left = carrier.getInventory().addItem(left);
        }
        if (!left.isEmpty()) {
            left = proxy.getInventory().addItem(left);
        }
        if (!left.isEmpty()) {
            actor.spawnAtLocation(left);
        }
    }

    private boolean planFoodSeek(ServerLevel level, Villager proxy) {
        Optional<TownsteadServerBridge.FoodSlotRef> slot = TownsteadServerBridge.findNearbyFoodSlot(level, proxy, 16, 4);
        if (slot.isPresent()) {
            this.phase = Phase.SEEK_FOOD_SLOT;
            this.targetSlot = slot.get();
            this.targetPos = slot.get().pos();
            return true;
        }
        List<ItemEntity> drops = level.getEntitiesOfClass(
                ItemEntity.class,
                actor.getBoundingBox().inflate(12.0D, 3.0D, 12.0D),
                item -> item.isAlive() && !item.hasPickUpDelay() && TownsteadServerBridge.isSafeFood(item.getItem()));
        if (!drops.isEmpty()) {
            ItemEntity nearest = drops.get(0);
            double bestDist = actor.distanceToSqr(nearest);
            for (int i = 1; i < drops.size(); i++) {
                double d = actor.distanceToSqr(drops.get(i));
                if (d < bestDist) {
                    bestDist = d;
                    nearest = drops.get(i);
                }
            }
            this.phase = Phase.SEEK_FOOD_ITEM;
            this.targetItem = nearest;
            return true;
        }
        return false;
    }

    private boolean planDrinkSeek(ServerLevel level, Villager proxy) {
        Optional<TownsteadServerBridge.FoodSlotRef> slot = TownsteadServerBridge.findNearbyDrinkSlot(level, proxy, 16, 4);
        if (slot.isPresent()) {
            this.phase = Phase.SEEK_DRINK_SLOT;
            this.targetSlot = slot.get();
            this.targetPos = slot.get().pos();
            return true;
        }
        BlockPos water = findNearestWater(level, actor.blockPosition(), 14, 3);
        if (water != null) {
            this.phase = Phase.SEEK_WATER;
            this.targetPos = water;
            return true;
        }
        return false;
    }

    private boolean planRestSeek(ServerLevel level, boolean collapsed, TownsteadNeedsProfile prof) {
        if (!prof.autonomousRest()) {
            if (actor.isInWaterOrRain()) {
                this.phase = Phase.IN_PLACE_RECOVERY;
                return true;
            }
            return false;
        }
        BlockPos bed = findNearestUnoccupiedBed(level, actor.blockPosition(), 16, 4);
        if (bed != null) {
            this.phase = Phase.SEEK_BED;
            this.targetPos = bed;
            return true;
        }
        if (collapsed) {
            this.phase = Phase.IN_PLACE_RECOVERY;
            return true;
        }
        return false;
    }

    private boolean planShelterSeek(ServerLevel level, Villager proxy, boolean tooHot) {
        Optional<BlockPos> relief = TownsteadServerBridge.findThermalReliefSpot(level, proxy, tooHot);
        if (relief.isPresent()) {
            this.phase = Phase.SEEK_SHELTER;
            this.targetPos = relief.get();
            return true;
        }
        BlockPos fallback = tooHot
                ? findNearestWaterOrShade(level, actor.blockPosition(), 14, 3)
                : findNearestWarmthOrShelter(level, actor.blockPosition(), 14, 3);
        if (fallback != null) {
            this.phase = Phase.SEEK_SHELTER;
            this.targetPos = fallback;
            return true;
        }
        return false;
    }

    private BlockPos findNearestWater(ServerLevel level, BlockPos origin, int r, int v) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -v, -r), origin.offset(r, v, r))) {
            if (!level.getFluidState(pos).is(FluidTags.WATER)) {
                continue;
            }
            if (!level.getBlockState(pos.above()).isAir()) {
                continue;
            }
            double d = pos.distSqr(origin);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    private BlockPos findNearestUnoccupiedBed(ServerLevel level, BlockPos origin, int r, int v) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -v, -r), origin.offset(r, v, r))) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof BedBlock) || state.getValue(BedBlock.OCCUPIED)) {
                continue;
            }
            double d = pos.distSqr(origin);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    private BlockPos findNearestWarmthOrShelter(ServerLevel level, BlockPos origin, int r, int v) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -v, -r), origin.offset(r, v, r))) {
            BlockState state = level.getBlockState(pos);
            boolean litCampfire = state.getBlock() instanceof CampfireBlock
                    && state.hasProperty(CampfireBlock.LIT)
                    && state.getValue(CampfireBlock.LIT);
            boolean roofed = !level.canSeeSky(pos) && state.isAir() && level.getBlockState(pos.above()).isAir()
                    && !level.getBlockState(pos.below()).isAir();
            if (!litCampfire && !roofed) {
                continue;
            }
            double d = pos.distSqr(origin) + (litCampfire ? 0.0D : 25.0D);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    private BlockPos findNearestWaterOrShade(ServerLevel level, BlockPos origin, int r, int v) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-r, -v, -r), origin.offset(r, v, r))) {
            boolean water = level.getFluidState(pos).is(FluidTags.WATER) && level.getBlockState(pos.above()).isAir();
            boolean shade = !level.canSeeSky(pos) && level.getBlockState(pos).isAir()
                    && level.getBlockState(pos.above()).isAir()
                    && !level.getBlockState(pos.below()).isAir();
            if (!water && !shade) {
                continue;
            }
            double d = pos.distSqr(origin);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    private boolean baseActorReady() {
        if (!actor.isAlive() || actor.isRemoved() || actor.isNoAi() || actor.isPassenger()) {
            return false;
        }
        if (actor.getTarget() != null) {
            return false;
        }
        if (actor.getLastHurtByMob() != null && actor.tickCount - actor.getLastHurtByMobTimestamp() < 100) {
            return false;
        }
        if (actor instanceof Merchant merchant && merchant.getTradingPlayer() != null) {
            return false;
        }
        return !ProxyEffects.isHeld(actor) && !CharacterCommandRouter.isPaused(actor);
    }

    private boolean hasActiveOrder() {
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        if (adapter == null) {
            return false;
        }
        CharacterCommand.Movement move = adapter.nativeMovement(actor).orElse(null);
        return move != null && (move.command() == CharacterCommand.FOLLOW || move.command() == CharacterCommand.STAY);
    }

    private static boolean isNight(ServerLevel level) {
        long timeOfDay = level.getDayTime() % 24000L;
        return timeOfDay >= 12500L && timeOfDay < 23500L;
    }

    private void playConsumeFeedback(boolean food) {
        actor.playSound(food ? SoundEvents.GENERIC_EAT : SoundEvents.GENERIC_DRINK, 0.7F,
                0.9F + actor.getRandom().nextFloat() * 0.2F);
    }
}
