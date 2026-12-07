package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterCommandRouter;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.integration.workers.WorkersAdapter;
import dev.otectus.mcamobcompat.integration.workers.WorkersBinding;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Villager Workers (2.1.0 in the dev runtime; 2.0.3 and 2.1.0 are probed): every worker is claimed once, by the
 * Workers adapter rather than the Recruits one it inherits from, and none of its work-area markers or bobbers is;
 * MCA's Move sends a worker back to work; a noble's hire of an MCA villager as a worker keeps the person; a worker
 * is defended as a villager and never defends; a restrained worker goes back to work; and a merchant's stall
 * coexists with MCA's screen. Runs with {@code -PwithWorkers}, which brings Villager Recruits along, on Forge 1.20.1.
 *
 * <p>Kept in step on NeoForge 1.21.1, where Villager Workers has no build: the namespace is never
 * enabled here, and the adapter reports itself unavailable (see {@code CharacterGameTests}).
 */
@GameTestHolder(McaMobCompatTests.WORKERS)
@PrefixGameTestTemplate(false)
public final class WorkersGameTests {

    /** The jobs Villager Workers 2.0.3 shipped; 2.1.0 adds the craftsman and the storekeeper. */
    private static final List<String> AUDITED_JOBS = List.of("farmer", "lumberjack", "miner", "builder", "merchant",
            "fisherman", "animal_farmer", "courier", "cook");

    /** Workers' working follow state, {@code AbstractWorkerEntity.isWorking()}. */
    private static final int WORKING = 6;

    private WorkersGameTests() {
    }

    /**
     * Every entity type Workers registers, read from the registry rather than from a list kept here, so a new
     * job in a new build (2.1.0's craftsman and storekeeper) is checked without being named: each worker is claimed
     * once, by the Workers adapter, is a humanoid NPC and never a guard; every work-area marker and the bobber is
     * nothing of the sort.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void everyWorkerIsClaimedOnceAndNothingElseIs(GameTestHelper h) {
        List<String> workers = new java.util.ArrayList<>();
        List<String> markers = new java.util.ArrayList<>();
        for (net.minecraft.resources.ResourceLocation id : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.keySet()) {
            if (!"workers".equals(id.getNamespace())) {
                continue;
            }
            Entity entity;
            try {
                entity = RecruitsGameTests.type(id.toString()).create(h.getLevel());
            } catch (RuntimeException needsAnOwner) {
                // A bobber cannot exist without the worker holding it; it is not a character either way.
                markers.add(id.getPath());
                continue;
            }
            if (entity instanceof Mob mob && WorkersBinding.isWorker(mob)) {
                workers.add(id.getPath());
                h.assertTrue(NativeCharacterAdapters.claimant(mob) == WorkersAdapter.INSTANCE,
                        id + " is not claimed by the Workers adapter");
                h.assertTrue(RecruitsBinding.isRecruit(mob), id + " is no longer a recruit by inheritance");
                java.util.Set<dev.otectus.mcamobcompat.api.MobRole> roles =
                        dev.otectus.mcamobcompat.api.MobCompatibilityAPI.getRoles(mob.getType());
                h.assertTrue(roles.contains(dev.otectus.mcamobcompat.api.MobRole.HUMANOID_NPC), id + " is not a humanoid NPC");
                h.assertFalse(roles.contains(dev.otectus.mcamobcompat.api.MobRole.GUARD), id + " became a guard");
            } else {
                markers.add(id.getPath());
                h.assertTrue(entity == null || NativeCharacterAdapters.claimant(entity) == null, id + " was claimed as a character");
            }
            if (entity != null) {
                entity.discard();
            }
        }
        h.assertTrue(workers.containsAll(AUDITED_JOBS), "A Workers job of the audited build is gone: " + workers);
        h.assertTrue(!markers.isEmpty(), "No work-area marker was checked");
        dev.otectus.mcamobcompat.McaMobCompat.LOGGER.info("WORKERS_TYPES workers={} markers={}", workers, markers);
        h.succeed();
    }

    /**
     * A worker is a civilian of the village: a mob choosing it as its target sends a recruit to its defence, as for
     * an MCA villager, and a worker beside an attacked villager is never sent to anybody's.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 100)
    public static void aWorkerIsDefendedAsAVillagerAndNeverDefends(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Foreman");
        Mob worker = RecruitsParityGameTests.recruit(h, "workers:farmer", new BlockPos(5, 1, 5), owner);
        Mob bystander = RecruitsParityGameTests.recruit(h, "workers:lumberjack", new BlockPos(7, 1, 7), owner);
        Mob soldier = RecruitsParityGameTests.recruit(h, "recruits:recruit", new BlockPos(9, 1, 5), owner);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(3, 1, 8));
        villager.setNoAi(true);
        net.minecraft.world.entity.animal.Wolf wolf = EntityType.WOLF.create(h.getLevel());
        wolf.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))));
        wolf.setNoAi(true);
        h.getLevel().addFreshEntity(wolf);
        h.runAtTickTime(5, () -> {
            // Only an idle defender is alerted, and a worker's own AI may have picked a monster of a neighbouring
            // test meanwhile: start from three idle NPCs, and ask only whether anyone was sent at this wolf.
            worker.setTarget(null);
            bystander.setTarget(null);
            soldier.setTarget(null);
            wolf.setTarget(worker);
            h.assertTrue(soldier.getTarget() == wolf, "No recruit came to the targeted worker's defence");
            h.assertTrue(bystander.getTarget() != wolf, "A worker was sent to defend a worker");
            soldier.setTarget(null);
            wolf.setTarget(null);
            wolf.setTarget(villager);
            h.assertTrue(bystander.getTarget() != wolf && worker.getTarget() != wolf, "A worker was sent to defend a villager: "
                    + "the worker at " + describe(worker.getTarget()) + ", the bystander at " + describe(bystander.getTarget()));
            h.assertTrue(soldier.getTarget() == wolf, "The recruit did not defend the villager");
            worker.discard();
            bystander.discard();
            soldier.discard();
            villager.discard();
            wolf.discard();
            h.succeed();
        });
    }

    private static String describe(net.minecraft.world.entity.LivingEntity target) {
        return target == null ? "nothing" : EntityType.getKey(target.getType()) + " " + target.getUUID();
    }

    /** A restrained worker is held through Recruits' own hold, and goes back to work when the restraint ends. */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void aRestrainedWorkerGoesBackToWork(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Overseer");
        Mob worker = RecruitsParityGameTests.recruit(h, "workers:miner", new BlockPos(5, 1, 5), owner);
        h.runAtTickTime(5, () -> {
            RecruitsBinding.setFollowState(worker, WORKING);
            WorkersAdapter.INSTANCE.holdForRestraint(worker, true);
            h.assertTrue(RecruitsBinding.followState(worker).orElse(-1) == 2, "The restrained worker was not held");
            WorkersAdapter.INSTANCE.holdForRestraint(worker, false);
            h.assertTrue(RecruitsBinding.followState(worker).orElse(-1) == WORKING, "The worker did not go back to work");
            worker.discard();
            h.succeed();
        });
    }

    /**
     * A Workers merchant's stall coexists with MCA's screen: a customer's crouching click, MCA's own Trade and
     * {@code character trade} open the stall through the merchant's own interaction; its owner's crouching click
     * still opens Recruits' management for it.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 120)
    public static void aMerchantsCustomersReachItsStall(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Shopkeeper");
        Mob merchant = RecruitsParityGameTests.recruit(h, "workers:merchant", new BlockPos(5, 1, 5), owner);
        ServerPlayer customer = TestPlayers.join(h.getLevel(), "Customer", h.absoluteVec(new Vec3(6.5D, 1.0D, 5.5D)), false);
        h.runAtTickTime(50, () -> {
            Villager person = GuardProxy.proxyOf(merchant);
            h.assertTrue(person != null, "The merchant has no person yet");
            h.assertTrue(WorkersAdapter.INSTANCE.tradesNatively(merchant), "The merchant keeps no stall");

            dev.otectus.mcamobcompat.bridge.GuardInteractions.withCrouch(customer, true, () -> WorkersAdapter.INSTANCE
                    .openNativeInterface(customer, merchant, net.minecraft.world.InteractionHand.MAIN_HAND));
            h.assertTrue(trading(merchant) && customer.containerMenu != customer.inventoryMenu,
                    "A customer's crouching click did not open the stall");
            customer.closeContainer();
            stopTrading(merchant);

            mcaCommand(h, person, customer, "trade");
            h.assertTrue(trading(merchant), "MCA's Trade did not open the merchant's own stall");
            customer.closeContainer();
            stopTrading(merchant);

            owner.moveTo(merchant.getX() + 1.0D, merchant.getY(), merchant.getZ());
            WorkersAdapter.INSTANCE.openNativeTrade(owner, merchant);
            h.assertTrue(trading(merchant), "character trade did not open the stall for its owner");
            owner.closeContainer();
            stopTrading(merchant);

            dev.otectus.mcamobcompat.bridge.GuardInteractions.withCrouch(owner, true, () -> WorkersAdapter.INSTANCE
                    .openNativeInterface(owner, merchant, net.minecraft.world.InteractionHand.MAIN_HAND));
            h.assertTrue(!trading(merchant) && owner.containerMenu != owner.inventoryMenu,
                    "The owner's crouching click did not open the merchant's management");
            owner.closeContainer();
            TestPlayers.leave(customer);
            merchant.discard();
            h.succeed();
        });
    }

    /** By default, a worker's nameplate stays as Workers leaves it. */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 200)
    public static void aWorkersNameplateStaysHiddenByDefault(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        Mob worker = RecruitsParityGameTests.recruit(h, "workers:cook", new BlockPos(5, 1, 5), null);
        h.runAtTickTime(110, () -> {
            h.assertTrue(GuardProxy.proxyOf(worker) != null, "The worker has no person");
            h.assertFalse(worker.isCustomNameVisible(), "A worker gained a permanent nameplate by default");
            worker.discard();
            h.succeed();
        });
    }

    private static boolean trading(Mob merchant) {
        return Boolean.TRUE.equals(RecruitsParityGameTests.invoke(merchant, "isTrading", new Class<?>[0]));
    }

    private static void stopTrading(Mob merchant) {
        RecruitsParityGameTests.invoke(merchant, "setTrading", new Class<?>[]{boolean.class}, false);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 260)
    public static void mcasMoveSendsAWorkerBackToWork(GameTestHelper h) {
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Employer");
        Mob farmer = (Mob) RecruitsGameTests.type("workers:farmer").create(h.getLevel());
        farmer.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5))));
        RecruitsBinding.initSpawn(farmer);
        List<Object> groups = RecruitsBinding.playerGroups(owner);
        h.assertTrue(!groups.isEmpty() && RecruitsBinding.handleRecruiting(owner, groups.get(0), farmer),
                "Recruits refused the hire of a farmer");
        farmer.setNoAi(true);
        farmer.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(farmer);
        UUID id = farmer.getUUID();

        // MCA's buttons arrive through MCA's own villager command handler, which the command hook enters with
        // the player who pressed them (0.3.1): the owner's Stay, then the owner's Move.
        Villager[] identity = new Villager[1];
        h.runAtTickTime(60, () -> {
            identity[0] = GuardProxy.proxyOf(farmer);
            h.assertTrue(identity[0] != null, "The farmer has no MCA person");
            CharacterCommandRouter.noteInteraction(farmer, owner.getUUID());
            mcaCommand(h, identity[0], owner, "stay");
        });
        h.runAtTickTime(110, () -> {
            h.assertTrue(RecruitsBinding.followState(farmer).orElse(-1) == 2, "MCA's Stay did not hold the farmer");
            mcaCommand(h, identity[0], owner, "move");
        });
        h.runAtTickTime(160, () -> {
            h.assertTrue(RecruitsBinding.followState(farmer).orElse(-1) == WORKING && WorkersBinding.working(farmer),
                    "MCA's Move did not send the farmer back to work");
            GuardIdentityData.Entry entry = GuardIdentityStore.get(h.getLevel().getServer()).find(id);
            h.assertTrue(entry != null && "mcamobcompat:workers".equals(entry.adapter())
                    && entry.origin() == CharacterOrigin.ADOPTED_ACTOR, "The farmer's record is not a Workers adoption");
            farmer.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 100)
    public static void aNobleHireMakesTheSamePersonAWorker(GameTestHelper h) throws Exception {
        RecruitsGameTests.floor(h);
        Villager villager = ProxyGameTests.mcaVillager(h, new BlockPos(5, 1, 5));
        UUID person = villager.getUUID();
        ServerPlayer player = RecruitsGameTests.player(h, "Steward");
        RecruitsGameTests.nobleHire(h, villager, "workers:lumberjack", player);

        h.assertTrue(!villager.isRemoved() && person.equals(villager.getUUID()), "The hire discarded the MCA villager");
        Mob worker = GuardProxy.guardOf(villager);
        h.assertTrue(worker != null && "workers:lumberjack".equals(EntityType.getKey(worker.getType()).toString()),
                "No lumberjack stands behind the person");
        GuardIdentityData.Entry entry = GuardIdentityStore.get(h.getLevel().getServer()).find(worker.getUUID());
        h.assertTrue(entry != null && "mcamobcompat:workers".equals(entry.adapter())
                && entry.origin() == CharacterOrigin.ENLISTED_PERSON && person.equals(entry.characterUuid()),
                "The record does not name the same person as a worker");
        h.assertTrue(player.getUUID().equals(RecruitsBinding.owner(worker).orElse(null)), "Recruits' own hire did not set the owner");

        CharacterTransitions.Outcome home = CharacterTransitions.returnToCivilian(player, worker);
        h.assertTrue(home.done(), "The way home was refused: " + home.messageKey());
        h.assertTrue(worker.isRemoved() && villager.isAlive() && !villager.isInvisible() && !GuardProxy.isProxy(villager),
                "The person did not come home from work");
        villager.discard();
        h.succeed();
    }

    /** MCA's own villager command handler for this person, called exactly as MCA's network message calls it. */
    private static void mcaCommand(GameTestHelper h, Villager identity, ServerPlayer player, String command) {
        h.assertTrue(dev.otectus.mcamobcompat.hook.Hooks.armed(dev.otectus.mcamobcompat.hook.Hooks.MCA_COMMAND),
                "MCA's command hook did not land");
        try {
            Object handler = identity.getClass().getMethod("getInteractions").invoke(identity);
            handler.getClass().getMethod("handle", ServerPlayer.class, String.class).invoke(handler, player, command);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's command handler is not reachable", failure);
        }
    }

}
