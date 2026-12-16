package dev.otectus.mcamobcompat.gametest;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterActions;
import dev.otectus.mcamobcompat.character.CharacterBridge;
import dev.otectus.mcamobcompat.character.CharacterSettlement;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.TransitionKind;
import dev.otectus.mcamobcompat.character.TransitionStage;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.PillagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WitchAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.animal.horse.Mule;
import net.minecraft.world.entity.animal.horse.TraderLlama;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Vanilla Pillagers and Wandering Traders as MCA characters, against the real MCA, with no optional NPC
 * mod needed: the suite runs in every default run and, under {@code -PmcaOnly}, with MCA alone.
 *
 * <p>Each test drives the path a game would: real AI target selection, real damage and death, a real
 * despawn timer, MCA's own command handler (through the command hook), the trader's own merchant
 * interaction, and the settlement transition. Listeners filter on the test's own entities, since a batch
 * of tests runs side by side in one level.
 */
@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class VanillaCharacterGameTests {

    private VanillaCharacterGameTests() {
    }

    // ---------------------------------------------------------------------------------- fixtures

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static void walledFloor(GameTestHelper h) {
        floor(h);
        for (int i = 0; i < 14; i++) {
            for (int y = 1; y <= 2; y++) {
                h.setBlock(new BlockPos(i, y, 0), Blocks.STONE);
                h.setBlock(new BlockPos(i, y, 13), Blocks.STONE);
                h.setBlock(new BlockPos(0, y, i), Blocks.STONE);
                h.setBlock(new BlockPos(13, y, i), Blocks.STONE);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, BlockPos relative, boolean noAi) {
        T mob = type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + EntityType.getKey(type));
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        mob.setNoAi(noAi);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static Villager person(GameTestHelper h, Mob actor) {
        Villager person = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(person != null, "No MCA person was made for " + EntityType.getKey(actor.getType())
                + "; see /mcamobcompat characters adapters");
        return person;
    }

    private static ServerPlayer player(GameTestHelper h, String name) {
        UUID id = UUID.nameUUIDFromBytes(("mcamobcompat-vanilla-" + name).getBytes());
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(), new GameProfile(id, name));
        player.moveTo(h.absoluteVec(new Vec3(5.5D, 1.0D, 7.5D)));
        player.getAbilities().instabuild = false;
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(false);
        return player;
    }

    private static Villager mcaVillager(GameTestHelper h, BlockPos relative) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("mca", "male_villager")).orElse(null);
        h.assertTrue(type != null, "MCA is not installed");
        Villager villager = (Villager) type.create(h.getLevel());
        villager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        villager.setNoAi(true);
        h.getLevel().addFreshEntity(villager);
        return villager;
    }

    /** The trader's offers exactly as it saves them. */
    private static Tag offers(WanderingTrader trader) {
        return trader.saveWithoutId(new CompoundTag()).get("Offers");
    }

    private static String profession(Villager villager) {
        return String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession()));
    }

    private static GuardIdentityData store(GameTestHelper h) {
        MinecraftServer server = h.getLevel().getServer();
        return GuardIdentityStore.get(server);
    }

    private static <T extends net.minecraftforge.eventbus.api.Event> Consumer<T> listen(Class<T> type, Consumer<T> listener) {
        MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, type, listener);
        return listener;
    }

    private static boolean click(ServerPlayer player, Entity target, boolean crouch) {
        player.setShiftKeyDown(crouch);
        try {
            var click = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target);
            MinecraftForge.EVENT_BUS.post(click);
            return click.isCanceled();
        } finally {
            player.setShiftKeyDown(false);
        }
    }

    /** MCA's own villager command handler for this person, called exactly as MCA's network message calls it. */
    private static boolean mcaCommand(Villager person, ServerPlayer player, String command) {
        try {
            Object handler = person.getClass().getMethod("getInteractions").invoke(person);
            Method handle = handler.getClass().getMethod("handle", ServerPlayer.class, String.class);
            return (boolean) handle.invoke(handler, player, command);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's command handler is not reachable", failure);
        }
    }

    // ---------------------------------------------------------------------------------- pillagers

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aPillagerHasAnIsolatedPersonWhoBelongsToNoVillage(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        h.assertTrue(NativeCharacterAdapters.claimant(pillager) == PillagerAdapter.INSTANCE, "The Pillager adapter did not claim it");
        Villager person = person(h, pillager);
        h.assertTrue(person.isInvisible() && person.isNoAi() && person.isInvulnerable(),
                "The person is not hidden and isolated from target choice");
        h.assertTrue(McaBinding.isMarkedVisitor(person) && !McaBinding.hasHomeVillage(person),
                "MCA could give a raider's person a home village");
        h.assertTrue(!pillager.hasCustomName(), "The person's MCA name was written onto the Pillager");
        h.assertTrue(person.getCustomName() != null && !person.getCustomName().getString().isBlank(),
                "MCA did not name the person");
        h.assertTrue("minecraft:none".equals(profession(person)), "A raider's person has a profession: " + profession(person));
        h.assertTrue(!person.isBaby(), "A raider's person is a child");
        String clothes = McaBinding.clothes(person).orElse("");
        h.assertTrue(clothes.startsWith("mcamobcompat:skins/clothing/pillager/"), "Not dressed as a raider: " + clothes);
        GuardIdentityData.Entry entry = store(h).find(pillager.getUUID());
        h.assertTrue(entry != null && "mcamobcompat:pillagers".equals(entry.adapter())
                && entry.state() == CharacterState.ACTIVE && person.getUUID().equals(entry.proxyUuid()), "No live record");
        CharacterInfo info = MobCompatibilityAPI.characterInfo(pillager).orElse(null);
        h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.HOSTILE && !info.civilian()
                && !info.lawEnforcement() && !info.questGiver(), "The API does not report a hostile raider: " + info);
        h.assertTrue(!MobCompatibilityAPI.isGuard(pillager), "A Pillager counts as a guard");
        pillager.discard();
        h.succeed();
    }

    /**
     * No potion shows a person. Vanilla works out an entity's invisibility again from its effects in that
     * entity's own tick, and a splash potion reaches every living thing where it bursts: in a raid, a witch's
     * potion thrown at a Pillager lands on its person as well. The person stays hidden through an effect's
     * arrival, its renewal, its removal and its running out.
     */
    /**
     * A bridged actor's look goals never choose its own hidden person: the person stands inside the actor, and a
     * look target at the actor's own position turns no head, which froze every bridged character at the yaw it
     * spawned or loaded with (0.3.8). Another mob nearby is still a valid thing to look at.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 80)
    public static void anActorsLookGoalsNeverChooseItsOwnPerson(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, pillager);
        Mob other = EntityType.SHEEP.create(h.getLevel());
        other.moveTo(net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 5))));
        other.setNoAi(true);
        h.getLevel().addFreshEntity(other);
        h.succeedWhen(() -> {
            dev.otectus.mcamobcompat.bridge.GuardProxySync.tick(h.getLevel(), pillager, person);
            int looks = 0;
            for (var wrapped : pillager.goalSelector.getAvailableGoals()) {
                if (!(wrapped.getGoal() instanceof net.minecraft.world.entity.ai.goal.LookAtPlayerGoal goal)) {
                    continue;
                }
                for (var field : dev.otectus.mcamobcompat.bridge.ProxyLookGuard.conditionFields(goal.getClass())) {
                    try {
                        var conditions = (net.minecraft.world.entity.ai.targeting.TargetingConditions) field.get(goal);
                        looks++;
                        h.assertTrue(!conditions.test(pillager, person),
                                "A look goal (" + goal.getClass().getSimpleName() + ") still accepts the actor's own person");
                        if (goal.getClass() == net.minecraft.world.entity.ai.goal.LookAtPlayerGoal.class
                                && conditions.test(pillager, other)) {
                            looks += 1000;
                        }
                    } catch (IllegalAccessException failure) {
                        throw new IllegalStateException(failure);
                    }
                }
            }
            h.assertTrue(looks > 0, "The Pillager has no look goal to check");
            h.assertTrue(looks >= 1000, "No look goal accepts another mob any more");
            other.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 80)
    public static void noPotionShowsAPerson(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, pillager);
        long start = h.getTick();
        h.onEachTick(() -> {
            long now = h.getTick() - start;
            if (now > 2) {
                h.assertTrue(person.isInvisible(), "The person showed " + now + " ticks in, with " + person.getActiveEffects());
            }
            if (now == 2) {
                // What a witch's splash of regeneration gives each entity it reaches.
                person.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 40));
            } else if (now == 8) {
                person.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 1));
            } else if (now == 14) {
                person.removeEffect(MobEffects.REGENERATION);
                person.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 6));
            } else if (now == 40) {
                h.assertTrue(person.getActiveEffects().isEmpty(), "An effect did not run out: " + person.getActiveEffects());
                pillager.discard();
                h.succeed();
            }
        });
    }

    /**
     * The role outfits are MCA clothing, registered through MCA's own clothing data in the format each MCA
     * line reads, so MCA's load-time validation -- which rerolls clothes it does not know -- keeps them.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 40)
    public static void theRoleOutfitsAreMcaClothingThatSurvivesItsValidation(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, pillager);
        String before = McaBinding.clothes(person).orElse("");
        try {
            Class<?> list = Class.forName(McaBinding.packageRoot().orElseThrow() + ".resources.ClothingList");
            Object instance = list.getMethod("getInstance").invoke(null);
            java.util.Map<?, ?> clothing = (java.util.Map<?, ?>) list.getField("clothing").get(instance);
            for (String pool : new String[]{"pillager", "witch", "wandering_trader", "wandering_winemaker", "recruit", "noble", "worker", "cook"}) {
                for (int i = 0; i < 4; i++) {
                    String id = dev.otectus.mcamobcompat.integration.vanilla.VanillaCharacterAdapter.outfit(pool, i);
                    h.assertTrue(clothing.containsKey(id), "MCA's clothing list does not know " + id);
                }
            }
            person.getClass().getMethod("validateClothes").invoke(person);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's clothing list is not reachable", failure);
        }
        h.assertTrue(before.equals(McaBinding.clothes(person).orElse("")),
                "MCA's own validation rerolled the outfit: " + McaBinding.clothes(person).orElse(""));
        pillager.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aSwitchedOffPillagerStaysVanillaAndBelongsToNoOtherAdapter(GameTestHelper h) {
        floor(h);
        ConfigAccess.override(McaMobCompatConfig.SERVER.pillagersEnabled, false, () -> {
            Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
            h.assertTrue(NativeCharacterAdapters.claimant(pillager) == PillagerAdapter.INSTANCE,
                    "A switched-off Pillager fell through to another adapter");
            h.assertTrue(NativeCharacterAdapters.bridging(pillager) == null, "Bridged while switched off");
            h.assertTrue(GuardProxy.create(h.getLevel(), pillager) == null && GuardIdentityStore.record(pillager) == null,
                    "A person or a record was made while switched off");
            pillager.discard();
        });
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 240)
    public static void aPillagerStillHuntsVillagersPastItsOwnPerson(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(3, 1, 5), false);
        Villager person = person(h, pillager);
        Villager villager = mcaVillager(h, new BlockPos(10, 1, 5));
        h.succeedWhen(() -> {
            h.assertTrue(pillager.getTarget() == villager, "The Pillager has not chosen the villager (target: "
                    + pillager.getTarget() + "); its own person must never stand in the way");
            h.assertTrue(person.getTarget() == null, "The isolated person holds a target");
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 120)
    public static void aZombieNeverHuntsAPillagerThroughItsPerson(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(8, 1, 5), true);
        person(h, pillager);
        Mob zombie = spawn(h, EntityType.ZOMBIE, new BlockPos(7, 1, 5), false);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        Mob vindicator = spawn(h, EntityType.VINDICATOR, new BlockPos(9, 1, 6), false);
        h.runAtTickTime(100, () -> {
            h.assertTrue(zombie.getTarget() == null, "The zombie chose " + zombie.getTarget()
                    + ": a villager-shaped person invented a raider as its target");
            h.assertTrue(vindicator.getTarget() == null, "The vindicator chose " + vindicator.getTarget()
                    + ": an ally's person made it attack its own side");
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 60)
    public static void aHostilePillagersClickStaysItsOwn(GameTestHelper h) {
        floor(h);
        Mob hostile = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), false);
        person(h, hostile);
        ServerPlayer player = player(h, "Shieldbearer");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
        h.assertFalse(click(player, hostile, false), "A plain click at a hostile Pillager was taken from the player");
        h.assertFalse(click(player, hostile, true), "A crouching click at a Pillager was taken from the player");
        h.assertTrue(!MobCompatibilityAPI.maySocialize(hostile, player), "The API says a raider will talk");
        hostile.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 80)
    public static void killingAPillagerIsNoAssaultAndItsPersonDiesOnceAsAnOutlaw(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, pillager);
        ServerPlayer player = player(h, "Defender");
        UUID actorId = pillager.getUUID();
        UUID personId = person.getUUID();
        AtomicReference<DamageSource> death = new AtomicReference<>();
        AtomicReference<String> professionAtDeath = new AtomicReference<>();
        List<Object> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
            if (event.getEntity().getUUID().equals(personId)) {
                deaths.add(event);
                death.set(event.getSource());
                professionAtDeath.set(profession((Villager) event.getEntity()));
            }
        });
        float before = person.getHealth();
        pillager.hurt(pillager.damageSources().playerAttack(player), 2.0F);
        h.assertTrue(person.getHealth() == before && !McaBinding.hasHeartsWithAnyone(person),
                "A blow against a raider reached its person as an assault");
        pillager.hurt(pillager.damageSources().playerAttack(player), 1000.0F);
        h.succeedWhen(() -> {
            h.assertTrue(person.isRemoved() || person.isDeadOrDying(), "The person did not die with the Pillager");
            h.assertTrue(deaths.size() == 1, "The person died " + deaths.size() + " times");
            h.assertTrue(death.get().getEntity() == null, "MCA's death named a killer for a battle: " + death.get().getEntity());
            h.assertTrue("mca:outlaw".equals(professionAtDeath.get()),
                    "MCA did not take its hostile-villager death: " + professionAtDeath.get());
            h.assertTrue(store(h).find(actorId) == null, "A raider nobody met left its record behind");
            MinecraftForge.EVENT_BUS.unregister(listener);
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aPillagersDespawnIsADepartureAndNeverADeath(GameTestHelper h) {
        floor(h);
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, pillager);
        ServerPlayer player = player(h, "Witness");
        McaBinding.modHearts(person, player, 3);
        UUID actorId = pillager.getUUID();
        List<Object> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
            if (event.getEntity() == person) {
                deaths.add(event);
            }
        });
        // Exactly what vanilla's despawn check does: the loader is asked, then the mob is discarded on the spot.
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.noteDespawnCheck(pillager);
        pillager.discard();
        MinecraftForge.EVENT_BUS.unregister(listener);
        GuardIdentityData.Entry entry = store(h).find(actorId);
        h.assertTrue(person.isRemoved() && person.getRemovalReason() == Entity.RemovalReason.DISCARDED && deaths.isEmpty(),
                "The person did not leave with the Pillager, or it died");
        h.assertTrue(entry != null && entry.state() == CharacterState.DEPARTED && entry.departure() == DepartureCause.DESPAWN
                && !entry.deceased(), "The record does not say the Pillager despawned: " + (entry == null ? "none" : entry.state()));
        h.assertTrue(entry.hasArchive() && person.getUUID().equals(entry.archive().getUUID("Identity")),
                "A person somebody met was not archived");
        h.succeed();
    }

    // --------------------------------------------------------------------------- wandering traders

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aTradersPersonLeavesItsShopExactlyAsItWas(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        Tag offers = offers(trader);
        Villager person = person(h, trader);
        h.assertTrue(offers != null && offers.equals(offers(trader)), "Making the person changed the trader's offers");
        h.assertTrue(person.isInvisible() && person.isInvulnerable() && McaBinding.isMarkedVisitor(person)
                && !McaBinding.hasHomeVillage(person), "The visitor's person is not hidden, isolated and temporary");
        h.assertTrue(!trader.hasCustomName(), "The person's name was written onto the trader");
        h.assertTrue(McaBinding.clothes(person).orElse("").startsWith("mcamobcompat:skins/clothing/wandering_trader/"),
                "Not dressed as a travelling merchant");
        h.assertTrue(WanderingTraderAdapter.INSTANCE.capabilities(trader).contains(Capability.NATIVE_INTERFACE)
                && WanderingTraderAdapter.INSTANCE.capabilities(trader).contains(Capability.SETTLE), "Capabilities");
        CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
        h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.VISITOR && info.nativeTrading()
                && info.civilian() && !info.residentActions(), "The API does not report a visiting merchant: " + info);
        trader.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aPlainClickTalksAndMcasOtherButtonTrades(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        trader.getOffers();
        Villager person = person(h, trader);
        ServerPlayer player = player(h, "Customer");
        h.assertTrue(click(player, trader, true) && trader.getTradingPlayer() == null,
                "A crouching click was not the person's, or opened the trader's shop");
        h.assertFalse(mcaCommand(person, player, "mcamobcompat_other"),
                "MCA was told to close its session after the trader's shop opened");
        h.assertTrue(trader.getTradingPlayer() == player, "MCA's Other button did not open the trader's own shop");
        trader.setTradingPlayer(null);
        player.closeContainer();
        h.runAtTickTime(h.getTick() + 2, () -> {
            h.assertTrue(click(player, trader, false), "A plain click was not routed to MCA");
            h.assertTrue(trader.getTradingPlayer() == null, "A plain click opened the shop instead of MCA");
            h.assertTrue(McaBinding.interactingPlayer(person).orElse(null) == player, "MCA's screen did not open");
            trader.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aVisitorsPersonRefusesWhatOnlyAResidentCanDo(GameTestHelper h) {
        floor(h);
        h.assertTrue(Hooks.armed(Hooks.MCA_COMMAND), "The MCA command hook did not land: " + Hooks.describe());
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        trader.getOffers();
        Villager person = person(h, trader);
        ServerPlayer player = player(h, "Suitor");
        h.assertTrue(mcaCommand(person, player, "sethome") && !McaBinding.hasHomeVillage(person)
                && McaBinding.isMarkedVisitor(person), "A visitor took a home");
        String move = McaBinding.moveState(person).orElse("");
        mcaCommand(person, player, "follow");
        h.assertTrue(move.equals(McaBinding.moveState(person).orElse("")), "A visitor's hidden person took an order");
        ItemStack ring = new ItemStack(BuiltInRegistries.ITEM.get(McaMobCompat.location("mca", "wedding_ring")));
        h.assertTrue(!ring.isEmpty() && McaBinding.isCommitmentGift(ring), "MCA's wedding ring is not a commitment gift");
        player.setItemInHand(InteractionHand.MAIN_HAND, ring.copy());
        mcaCommand(person, player, "gift");
        h.assertTrue(player.getMainHandItem().getCount() == 1 && ItemStack.isSameItem(player.getMainHandItem(), ring),
                "A ring was given to a passing visitor");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        mcaCommand(person, player, "trade");
        h.assertTrue(trader.getTradingPlayer() == player, "MCA's Trade did not open the trader's own shop");
        trader.setTradingPlayer(null);
        trader.discard();
        h.succeed();
    }

    /**
     * MCA's screen asks MCA's constraints, computed on the server, whether to show its Trade button: a trader's
     * person (no profession, no offers of its own) failed MCA's {@code trader} constraint, so the screen a plain
     * click opens had no Trade button and the trader no longer traded. The person now stands as a trader, and an
     * ordinary MCA villager's standing is MCA's own.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aTradersPersonShowsMcasTradeButton(GameTestHelper h) {
        floor(h);
        h.assertTrue(Hooks.armed(Hooks.MCA_TRADER_CONSTRAINT), "The MCA trader-standing hook did not land: " + Hooks.describe());
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        trader.getOffers();
        Villager person = person(h, trader);
        Villager ordinary = mcaVillager(h, new BlockPos(9, 1, 5));
        ServerPlayer player = player(h, "Shopper");
        h.assertTrue(WanderingTraderAdapter.INSTANCE.tradesNatively(trader), "A trader says it keeps no shop");
        h.assertTrue(constraints(person, player).contains("TRADER") && !constraints(person, player).contains("NOT_TRADER"),
                "A trader's person does not stand as MCA's trader: " + constraints(person, player));
        java.util.Set<String> before = constraints(ordinary, player);
        h.assertFalse(CharacterActions.traderConstraint(ordinary, player, new java.util.HashSet<>()),
                "An ordinary villager's standing was changed");
        h.assertTrue(before.equals(constraints(ordinary, player)), "An ordinary villager's standing is not MCA's own");
        trader.setTradingPlayer(player(h, "Other customer"));
        h.assertTrue(!WanderingTraderAdapter.INSTANCE.socialAccess(trader, player).allowed()
                && mcaCommand(person, player, "trade") && trader.getTradingPlayer() != player,
                "MCA's Trade took a trader already serving another customer");
        trader.setTradingPlayer(null);
        mcaCommand(person, player, "trade");
        h.assertTrue(trader.getTradingPlayer() == player, "MCA's Trade did not open the trader's own shop");
        trader.setTradingPlayer(null);
        trader.discard();
        ordinary.discard();
        h.succeed();
    }

    /** MCA's own constraint matching for this villager and player, by constant name: what its screen is sent. */
    private static java.util.Set<String> constraints(Villager villager, ServerPlayer player) {
        try {
            String root = McaBinding.packageRoot().orElseThrow();
            Class<?> constraint = Class.forName(root + ".entity.interaction.Constraint");
            Class<?> villagerLike = Class.forName(root + ".entity.VillagerLike");
            Object found = constraint.getMethod("allMatching", villagerLike, ServerPlayer.class).invoke(null, villager, player);
            java.util.Set<String> names = new java.util.TreeSet<>();
            for (Object value : (java.util.Set<?>) found) {
                names.add(((Enum<?>) value).name());
            }
            return names;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's constraint matching is not reachable", failure);
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 60)
    public static void aRaidersPersonRefusesDialogueWhileHostile(GameTestHelper h) {
        floor(h);
        h.assertTrue(Hooks.armed(Hooks.MCA_DIALOGUE), "The MCA dialogue hook did not land: " + Hooks.describe());
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(5, 1, 5), false);
        Villager person = person(h, pillager);
        Villager ordinary = mcaVillager(h, new BlockPos(9, 1, 5));
        ServerPlayer player = player(h, "Talker");
        try {
            Class<?> request = Class.forName(McaBinding.packageRoot().orElseThrow() + ".network.c2s.InteractionDialogueInitMessage");
            Object toRaider = request.getConstructor(UUID.class).newInstance(person.getUUID());
            Object toVillager = request.getConstructor(UUID.class).newInstance(ordinary.getUUID());
            h.assertFalse(CharacterActions.mayDialogue(toRaider, player), "A hostile raider's person opened a conversation");
            h.assertTrue(CharacterActions.mayDialogue(toVillager, player), "An ordinary villager's conversation was refused");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("MCA's dialogue request is not reachable", failure);
        }
        pillager.discard();
        ordinary.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 100)
    public static void aTradersDepartureTakesItsPersonWithoutADeath(GameTestHelper h) {
        floor(h);
        WanderingTrader unmet = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(3, 1, 5), true);
        Villager unmetPerson = person(h, unmet);
        WanderingTrader friend = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(9, 1, 5), true);
        Villager friendPerson = person(h, friend);
        ServerPlayer player = player(h, "Regular");
        McaBinding.modHearts(friendPerson, player, 5);
        UUID unmetId = unmet.getUUID();
        UUID friendId = friend.getUUID();
        List<Object> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
            if (event.getEntity() == unmetPerson || event.getEntity() == friendPerson) {
                deaths.add(event);
            }
        });
        String readings = dev.otectus.mcamobcompat.character.CharacterDepartures.disposability(
                store(h).find(unmet.getUUID()), unmetPerson);
        unmet.setDespawnDelay(4);
        friend.setDespawnDelay(4);
        h.succeedWhen(() -> {
            h.assertTrue(unmet.isRemoved() && friend.isRemoved(), "The traders have not left yet");
            MinecraftForge.EVENT_BUS.unregister(listener);
            h.assertTrue(deaths.isEmpty(), "A departure was a death");
            h.assertTrue(unmetPerson.isRemoved() && friendPerson.isRemoved(), "A departed trader's person stayed behind");
            GuardIdentityData.Entry left = store(h).find(unmetId);
            h.assertTrue(left == null, "A trader nobody met left its record behind (" + (left == null ? ""
                    : left.state().id() + ", archive " + left.hasArchive()) + "; readings before it left: " + readings + ")");
            GuardIdentityData.Entry entry = store(h).find(friendId);
            h.assertTrue(entry != null && entry.state() == CharacterState.DEPARTED
                    && entry.departure() == DepartureCause.DEPARTURE && entry.hasArchive(), "The friend was not archived");
            h.assertTrue(friendPerson.getUUID().equals(entry.archive().getUUID("Identity"))
                    && entry.archive().getCompound("Data").contains("Pos"), "The archive is not the person's own data");
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void settlingMakesTheSamePersonAVisibleResident(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, trader);
        ServerPlayer player = player(h, "Neighbour");
        TraderLlama llama = EntityType.TRADER_LLAMA.create(h.getLevel());
        llama.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 5))));
        h.getLevel().addFreshEntity(llama);
        llama.setLeashedTo(trader, true);
        UUID personId = person.getUUID();
        UUID actorId = trader.getUUID();
        String name = person.getName().getString();

        CharacterSettlement.Outcome refused = CharacterSettlement.settle(player, trader, false);
        h.assertTrue(!refused.done() && "message.mcamobcompat.settle.not_liked".equals(refused.messageKey()),
                "A stranger settled a visitor: " + refused.messageKey());
        h.assertTrue(!trader.isRemoved() && person.isInvisible() && GuardProxy.isProxy(person), "A refusal changed something");

        CharacterSettlement.Outcome done = CharacterSettlement.settle(player, trader, true);
        h.assertTrue(done.done(), "An operator could not settle the visitor: " + done.messageKey());
        h.assertTrue(trader.isRemoved() && trader.getRemovalReason() == Entity.RemovalReason.DISCARDED,
                "The trader did not leave as a role change");
        h.assertTrue(!person.isRemoved() && personId.equals(person.getUUID()) && name.equals(person.getName().getString()),
                "The resident is not the same person");
        h.assertTrue(!person.isInvisible() && !person.isNoAi() && !person.isInvulnerable() && !GuardProxy.isProxy(person),
                "The resident is still hidden");
        h.assertTrue(!McaBinding.isMarkedVisitor(person), "The resident is still temporary to MCA");
        GuardIdentityData.Entry entry = store(h).find(actorId);
        h.assertTrue(entry != null && entry.state() == CharacterState.RELEASED && entry.proxyUuid() == null,
                "The record does not say the character was released");
        GuardIdentityData.Transition last = entry.journal().get(entry.journal().size() - 1);
        h.assertTrue(last.kind() == TransitionKind.SETTLE && last.stage() == TransitionStage.CLEANED, "The journal");
        h.assertTrue(!llama.isLeashed() && done.llamas() == 1, "The caravan's llama is still tied to a trader who left");
        h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16),
                item -> item.getItem().is(Items.LEAD)).isEmpty(), "A lead was dropped");
        CharacterInfo info = MobCompatibilityAPI.characterInfo(person).orElse(null);
        h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.RESIDENT && info.residentActions(),
                "The API does not report a resident: " + info);
        // A store saved before the settlement must never hide the resident again.
        h.assertTrue(GuardIdentityStore.link(h.getLevel().getServer(), actorId, personId), "Could not stage a stale store");
        h.assertFalse(GuardProxy.isProxy(person), "A stale store hid the resident again");
        h.assertTrue(store(h).find(actorId).proxyUuid() == null, "The stale store was not rolled forward");
        person.discard();
        llama.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void switchingTradersOffSuspendsThePersonAndOnResumesTheSameOne(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        trader.getOffers();
        Villager person = person(h, trader);
        UUID personId = person.getUUID();
        ServerPlayer player = player(h, "Traveller");
        ConfigAccess.override(McaMobCompatConfig.SERVER.wanderingTradersEnabled, false, () -> {
            h.assertTrue(!CharacterBridge.routesToMca(trader), "Still routed to MCA while switched off");
            GuardProxySync.tick(h.getLevel(), trader, person);
            h.assertTrue(!person.isRemoved() && person.isInvisible() && person.isInvulnerable()
                    && McaBinding.isMarkedVisitor(person), "Switching off exposed or lost the person");
            h.assertFalse(click(player, trader, false), "A switched-off trader's plain click was taken from vanilla");
            // The whole vanilla click, hooks included: a switched-off trader trades on a plain click as vanilla does.
            player.interactOn(trader, InteractionHand.MAIN_HAND);
            h.assertTrue(trader.getTradingPlayer() == player, "A switched-off trader did not trade natively");
            trader.setTradingPlayer(null);
            WanderingTrader other = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(9, 1, 5), true);
            h.assertTrue(GuardProxy.create(h.getLevel(), other) == null, "A new person was made while switched off");
            CharacterInfo info = MobCompatibilityAPI.characterInfo(trader).orElse(null);
            h.assertTrue(info != null && info.lifecycle() == CharacterInfo.Lifecycle.SUSPENDED,
                    "Suspension is not reported as an overlay: " + info);
            other.discard();
        });
        Villager resumed = GuardProxy.proxyOf(trader);
        h.assertTrue(resumed == person && personId.equals(resumed.getUUID()), "Switching back on did not resume the same person");
        trader.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 100)
    public static void aStaleCopyOfADepartedTraderIsRemovedAgain(GameTestHelper h) {
        floor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(5, 1, 5), true);
        Villager person = person(h, trader);
        ServerPlayer player = player(h, "Archivist");
        McaBinding.modHearts(person, player, 2);
        UUID actorId = trader.getUUID();
        UUID personId = person.getUUID();
        trader.setDespawnDelay(2);
        h.runAtTickTime(h.getTick() + 10, () -> {
            h.assertTrue(trader.isRemoved(), "The trader did not leave");
            // A chunk saved before the departure brings the same trader, still naming its person, back.
            WanderingTrader stale = EntityType.WANDERING_TRADER.create(h.getLevel());
            stale.setUUID(actorId);
            stale.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5))));
            stale.setNoAi(true);
            stale.getPersistentData().putUUID(GuardProxy.KEY_PROXY, personId);
            stale.tickCount = 19;
            h.getLevel().addFreshEntity(stale);
            h.succeedWhen(() -> {
                h.assertTrue(stale.isRemoved(), "The stale trader is still in the world");
                GuardIdentityData.Entry entry = store(h).find(actorId);
                h.assertTrue(entry != null && entry.state() == CharacterState.DEPARTED && entry.proxyUuid() == null,
                        "The departed record was revived");
                h.assertTrue(h.getLevel().getEntity(personId) == null, "A person was made for the stale trader");
            });
        });
    }

    // ------------------------------------------------------------------------------------ witches

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void aWitchGetsAnIsolatedOutlawPersonInAWitchOutfit(GameTestHelper h) {
        floor(h);
        Mob witch = spawn(h, EntityType.WITCH, new BlockPos(5, 1, 5), true);
        h.assertTrue(NativeCharacterAdapters.claimant(witch) == WitchAdapter.INSTANCE, "The Witch adapter did not claim it");
        Villager person = person(h, witch);
        h.assertTrue(person.isInvisible() && person.isNoAi() && person.isInvulnerable(),
                "The person is not hidden and isolated from target choice");
        h.assertTrue(McaBinding.isMarkedVisitor(person) && !McaBinding.hasHomeVillage(person),
                "MCA could give a witch's person a home village");
        h.assertTrue(!witch.hasCustomName(), "The person's MCA name was written onto the Witch");
        h.assertTrue(person.getCustomName() != null && !person.getCustomName().getString().isBlank(),
                "MCA did not name the person");
        h.assertTrue("minecraft:none".equals(profession(person)), "A witch's person has a profession: " + profession(person));
        h.assertTrue(!person.isBaby(), "A witch's person is a child");
        String clothes = McaBinding.clothes(person).orElse("");
        h.assertTrue(clothes.startsWith("mcamobcompat:skins/clothing/witch/"), "Not dressed as a witch: " + clothes);
        GuardIdentityData.Entry entry = store(h).find(witch.getUUID());
        h.assertTrue(entry != null && CharacterInfo.WITCHES.equals(entry.adapter())
                && entry.state() == CharacterState.ACTIVE && person.getUUID().equals(entry.proxyUuid()), "No live record");
        CharacterInfo info = MobCompatibilityAPI.characterInfo(witch).orElse(null);
        h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.HOSTILE && !info.civilian()
                && !info.lawEnforcement() && !info.questGiver() && MobCompatibilityAPI.isHostileCharacter(witch),
                "The API does not report a hostile witch: " + info);
        h.assertTrue(!MobCompatibilityAPI.isGuard(witch), "A Witch counts as a guard");
        witch.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 60)
    public static void aHostileWitchRefusesDialogueAndANoAiWitchTakesGiftsOnly(GameTestHelper h) {
        floor(h);
        Mob hostile = spawn(h, EntityType.WITCH, new BlockPos(5, 1, 5), false);
        Villager hostilePerson = person(h, hostile);
        ServerPlayer player = player(h, "Alchemist");
        h.assertFalse(click(player, hostile, false), "A plain click at a hostile Witch was taken from the player");
        h.assertFalse(MobCompatibilityAPI.maySocialize(hostile, player), "A hostile witch must not socialize");
        if (Hooks.armed(Hooks.MCA_DIALOGUE)) {
            try {
                Class<?> request = Class.forName(McaBinding.packageRoot().orElseThrow() + ".network.c2s.InteractionDialogueInitMessage");
                Object toHostile = request.getConstructor(UUID.class).newInstance(hostilePerson.getUUID());
                h.assertFalse(CharacterActions.mayDialogue(toHostile, player), "A hostile witch opened MCA dialogue");
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("MCA's dialogue request is not reachable", failure);
            }
        }
        if (Hooks.armed(Hooks.MCA_COMMAND)) {
            ItemStack gift = new ItemStack(Items.EMERALD);
            player.setItemInHand(InteractionHand.MAIN_HAND, gift.copy());
            h.assertTrue(mcaCommand(hostilePerson, player, "gift"), "Command hook did not intercept hostile witch gift");
            h.assertTrue(player.getMainHandItem().getCount() == 1 && !McaBinding.hasHeartsWithAnyone(hostilePerson),
                    "A hostile witch accepted a gift");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        hostile.discard();

        Mob tamed = spawn(h, EntityType.WITCH, new BlockPos(7, 1, 5), true);
        Villager tamedPerson = person(h, tamed);
        h.assertTrue(MobCompatibilityAPI.maySocialize(tamed, player), "A NoAI non-aggressive witch should socialize");
        if (Hooks.armed(Hooks.MCA_DIALOGUE)) {
            try {
                Class<?> request = Class.forName(McaBinding.packageRoot().orElseThrow() + ".network.c2s.InteractionDialogueInitMessage");
                Object toTamed = request.getConstructor(UUID.class).newInstance(tamedPerson.getUUID());
                h.assertTrue(CharacterActions.mayDialogue(toTamed, player), "A NoAI witch refused MCA dialogue");
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("MCA's dialogue request is not reachable", failure);
            }
        }
        if (Hooks.armed(Hooks.MCA_COMMAND)) {
            String moveBefore = McaBinding.moveState(tamedPerson).orElse("");
            h.assertTrue(mcaCommand(tamedPerson, player, "follow")
                    && moveBefore.equals(McaBinding.moveState(tamedPerson).orElse("")),
                    "A witch accepted a follow order");
            h.assertTrue(mcaCommand(tamedPerson, player, "sethome")
                    && !McaBinding.hasHomeVillage(tamedPerson) && McaBinding.isMarkedVisitor(tamedPerson),
                    "A witch accepted a home");
            ItemStack ring = new ItemStack(BuiltInRegistries.ITEM.get(McaMobCompat.location("mca", "wedding_ring")));
            if (!ring.isEmpty() && McaBinding.isCommitmentGift(ring)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, ring.copy());
                h.assertTrue(mcaCommand(tamedPerson, player, "gift")
                        && player.getMainHandItem().getCount() == 1,
                        "A witch accepted a commitment ring");
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            }
        }
        tamed.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_hostile", timeoutTicks = 80)
    public static void killingAWitchIsNoAssaultAndDespawnIsADeparture(GameTestHelper h) {
        floor(h);
        Mob witch = spawn(h, EntityType.WITCH, new BlockPos(5, 1, 5), true);
        Villager person = person(h, witch);
        ServerPlayer player = player(h, "Hunter");
        UUID actorId = witch.getUUID();
        UUID personId = person.getUUID();
        List<Object> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
            if (event.getEntity().getUUID().equals(personId)) {
                deaths.add(event);
            }
        });
        float before = person.getHealth();
        witch.hurt(witch.damageSources().playerAttack(player), 2.0F);
        h.assertTrue(person.getHealth() == before && !McaBinding.hasHeartsWithAnyone(person),
                "A blow against a witch reached its person as an assault");
        witch.hurt(witch.damageSources().playerAttack(player), 1000.0F);

        Mob despawning = spawn(h, EntityType.WITCH, new BlockPos(8, 1, 5), true);
        Villager despawnPerson = person(h, despawning);
        McaBinding.modHearts(despawnPerson, player, 3);
        UUID despawnId = despawning.getUUID();
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.noteDespawnCheck(despawning);
        despawning.discard();

        h.succeedWhen(() -> {
            h.assertTrue(person.isRemoved() || person.isDeadOrDying(), "The witch's person did not die with it");
            h.assertTrue(deaths.size() == 1, "The witch's person died " + deaths.size() + " times");
            h.assertTrue(store(h).find(actorId) == null, "A witch nobody met left its record behind");
            GuardIdentityData.Entry left = store(h).find(despawnId);
            h.assertTrue(despawnPerson.isRemoved() && left != null && left.state() == CharacterState.DEPARTED
                    && left.departure() == DepartureCause.DESPAWN && left.hasArchive(),
                    "A despawned witch somebody knew was not archived as departed");
            MinecraftForge.EVENT_BUS.unregister(listener);
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void switchingWitchesOffSuspendsWithoutAffectingPillagersOrTraders(GameTestHelper h) {
        floor(h);
        Mob witch = spawn(h, EntityType.WITCH, new BlockPos(5, 1, 5), true);
        Villager witchPerson = person(h, witch);
        UUID witchPersonId = witchPerson.getUUID();
        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(8, 1, 5), true);
        Villager pillagerPerson = person(h, pillager);

        ConfigAccess.override(McaMobCompatConfig.SERVER.witchesEnabled, false, () -> {
            h.assertTrue(NativeCharacterAdapters.claimant(witch) == WitchAdapter.INSTANCE,
                    "A switched-off Witch fell through to another adapter");
            h.assertTrue(NativeCharacterAdapters.bridging(witch) == null, "Witch bridged while switched off");
            h.assertTrue(NativeCharacterAdapters.bridging(pillager) == PillagerAdapter.INSTANCE,
                    "Switching witches off suppressed Pillagers");
            GuardProxySync.tick(h.getLevel(), witch, witchPerson);
            h.assertTrue(!witchPerson.isRemoved() && witchPerson.isInvisible(), "Switching off exposed or lost the witch person");
            Mob extra = spawn(h, EntityType.WITCH, new BlockPos(5, 1, 8), true);
            h.assertTrue(GuardProxy.create(h.getLevel(), extra) == null && GuardIdentityStore.record(extra) == null,
                    "A new witch person was made while switched off");
            extra.discard();
        });
        ConfigAccess.override(McaMobCompatConfig.SERVER.witchesIncludeSpecialMobs, false, () -> {
            h.assertTrue(NativeCharacterAdapters.bridging(witch) == WitchAdapter.INSTANCE,
                    "Switching off Special Mobs witches suppressed vanilla Witches");
        });
        Villager resumed = GuardProxy.proxyOf(witch);
        h.assertTrue(resumed == witchPerson && witchPersonId.equals(resumed.getUUID()),
                "Switching witches back on did not resume the same person");
        h.assertTrue(GuardProxy.proxyOf(pillager) == pillagerPerson, "Pillager person was affected");
        witch.discard();
        pillager.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 40)
    public static void aFreshlySpawnedPillagerAndWitchGetTheirPersonsOnTheFirstTick(GameTestHelper h) {
        floor(h);
        Mob pillager = EntityType.PILLAGER.create(h.getLevel());
        Mob witch = EntityType.WITCH.create(h.getLevel());
        h.assertTrue(pillager != null && witch != null, "Could not create fresh mobs");
        pillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 5))));
        witch.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 5))));
        pillager.setNoAi(true);
        witch.setNoAi(true);
        h.assertTrue(pillager.tickCount == 0 && witch.tickCount == 0, "Expected tickCount == 0 on fresh mobs");
        h.getLevel().addFreshEntity(pillager);
        h.getLevel().addFreshEntity(witch);

        h.runAtTickTime(h.getTick() + 1, () -> {
            h.assertTrue(GuardProxy.proxyOf(pillager) != null,
                    "Fresh Pillager did not receive its MCA person on the first tick");
            h.assertTrue(GuardProxy.proxyOf(witch) != null,
                    "Fresh Witch did not receive its MCA person on the first tick");
            pillager.discard();
            witch.discard();
            h.succeed();
        });
    }

    // ------------------------------------------------------------------------------------ illagers

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 80)
    public static void vanillaIllagersGetIsolatedOutlawPersonsAndTrackDespawns(GameTestHelper h) {
        floor(h);
        Mob vindicator = spawn(h, EntityType.VINDICATOR, new BlockPos(4, 1, 5), true);
        Mob evoker = spawn(h, EntityType.EVOKER, new BlockPos(7, 1, 5), true);
        Mob illusioner = spawn(h, EntityType.ILLUSIONER, new BlockPos(10, 1, 5), true);

        h.assertTrue(NativeCharacterAdapters.claimant(vindicator) == IllagerAdapter.VINDICATORS,
                "Vindicator adapter did not claim Vindicator");
        h.assertTrue(NativeCharacterAdapters.claimant(evoker) == IllagerAdapter.EVOKERS,
                "Evoker adapter did not claim Evoker");
        h.assertTrue(NativeCharacterAdapters.claimant(illusioner) == IllagerAdapter.ILLUSIONERS,
                "Illusioner adapter did not claim Illusioner");

        Villager vindicatorPerson = person(h, vindicator);
        Villager evokerPerson = person(h, evoker);
        Villager illusionerPerson = person(h, illusioner);
        for (Villager person : List.of(vindicatorPerson, evokerPerson, illusionerPerson)) {
            h.assertTrue(person.isInvisible() && person.isNoAi() && person.isInvulnerable(),
                    "Illager person is not hidden and isolated");
            h.assertTrue(McaBinding.isMarkedVisitor(person) && !McaBinding.hasHomeVillage(person),
                    "Illager person was given a home village");
            h.assertTrue(!person.isBaby(), "Illager person is a child");
            h.assertTrue("minecraft:none".equals(profession(person)),
                    "Illager person has a non-empty profession: " + profession(person));
        }
        // Since 0.3.4 each kind wears its own: a brute's jerkin, a conjurer's robe, an illusionist's hood.
        h.assertTrue(dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit.BRUTE.wears(
                McaBinding.clothes(vindicatorPerson).orElse("")), "Vindicator not dressed as a brute: "
                + McaBinding.clothes(vindicatorPerson).orElse(""));
        h.assertTrue(dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit.CONJURER.wears(
                McaBinding.clothes(evokerPerson).orElse("")), "Evoker not dressed as a conjurer: "
                + McaBinding.clothes(evokerPerson).orElse(""));
        h.assertTrue(dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit.ILLUSIONIST.wears(
                McaBinding.clothes(illusionerPerson).orElse("")), "Illusioner not dressed as an illusionist: "
                + McaBinding.clothes(illusionerPerson).orElse(""));
        CharacterInfo info = MobCompatibilityAPI.characterInfo(evoker).orElse(null);
        h.assertTrue(info != null && info.standing() == CharacterInfo.Standing.HOSTILE && !info.civilian()
                && !info.lawEnforcement(), "Evoker did not report as HOSTILE: " + info);

        ServerPlayer player = player(h, "IllagerTester");
        UUID vindicatorId = vindicator.getUUID();
        UUID vindicatorPersonId = vindicatorPerson.getUUID();
        List<Object> deaths = new ArrayList<>();
        Consumer<LivingDeathEvent> listener = listen(LivingDeathEvent.class, event -> {
            if (event.getEntity().getUUID().equals(vindicatorPersonId)) {
                deaths.add(event);
            }
        });
        vindicator.hurt(vindicator.damageSources().playerAttack(player), 1000.0F);

        McaBinding.modHearts(evokerPerson, player, 3);
        UUID evokerId = evoker.getUUID();
        dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures.noteDespawnCheck(evoker);
        evoker.discard();
        illusioner.discard();

        h.succeedWhen(() -> {
            h.assertTrue(vindicatorPerson.isRemoved() || vindicatorPerson.isDeadOrDying(),
                    "Vindicator's person did not die with it");
            h.assertTrue(deaths.size() == 1, "Vindicator's person died " + deaths.size() + " times");
            h.assertTrue(store(h).find(vindicatorId) == null,
                    "An unmet Vindicator left its record behind");
            GuardIdentityData.Entry left = store(h).find(evokerId);
            h.assertTrue(evokerPerson.isRemoved() && left != null && left.state() == CharacterState.DEPARTED
                    && left.departure() == DepartureCause.DESPAWN && left.hasArchive(),
                    "Despawned Evoker with player hearts was not archived as departed");
            MinecraftForge.EVENT_BUS.unregister(listener);
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 60)
    public static void switchingIllagersOffSuspendsOnlySelectedIllagerGroups(GameTestHelper h) {
        floor(h);
        Mob vindicator = spawn(h, EntityType.VINDICATOR, new BlockPos(4, 1, 5), true);
        Villager vindicatorPerson = person(h, vindicator);
        UUID vindicatorPersonId = vindicatorPerson.getUUID();

        Mob evoker = spawn(h, EntityType.EVOKER, new BlockPos(7, 1, 5), true);
        Villager evokerPerson = person(h, evoker);

        Mob pillager = spawn(h, EntityType.PILLAGER, new BlockPos(10, 1, 5), true);
        Villager pillagerPerson = person(h, pillager);

        ConfigAccess.override(McaMobCompatConfig.SERVER.illagersVindicators, false, () -> {
            h.assertTrue(NativeCharacterAdapters.claimant(vindicator) == IllagerAdapter.VINDICATORS,
                    "A switched-off Vindicator fell through to another adapter");
            h.assertTrue(NativeCharacterAdapters.bridging(vindicator) == null, "Vindicator bridged while disabled");
            h.assertTrue(NativeCharacterAdapters.bridging(evoker) == IllagerAdapter.EVOKERS,
                    "Disabling Vindicators affected Evokers");
            h.assertTrue(NativeCharacterAdapters.bridging(pillager) == PillagerAdapter.INSTANCE,
                    "Disabling Vindicators affected Pillagers");
            GuardProxySync.tick(h.getLevel(), vindicator, vindicatorPerson);
            h.assertTrue(!vindicatorPerson.isRemoved() && vindicatorPerson.isInvisible(),
                    "Switching off exposed or removed Vindicator person");
        });

        ConfigAccess.override(McaMobCompatConfig.SERVER.illagersEnabled, false, () -> {
            h.assertTrue(NativeCharacterAdapters.bridging(vindicator) == null, "Vindicator bridged while master off");
            h.assertTrue(NativeCharacterAdapters.bridging(evoker) == null, "Evoker bridged while master off");
            h.assertTrue(NativeCharacterAdapters.bridging(pillager) == PillagerAdapter.INSTANCE,
                    "Disabling [illagers] master suppressed Pillagers");
        });

        Villager resumedVindicator = GuardProxy.proxyOf(vindicator);
        h.assertTrue(resumedVindicator == vindicatorPerson && vindicatorPersonId.equals(resumedVindicator.getUUID()),
                "Switching Illagers back on did not resume the exact same person");
        h.assertTrue(GuardProxy.proxyOf(evoker) == evokerPerson, "Evoker person changed");
        h.assertTrue(GuardProxy.proxyOf(pillager) == pillagerPerson, "Pillager person changed");

        vindicator.discard();
        evoker.discard();
        pillager.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 40)
    public static void freshIllagersGetTheirPersonsOnTheFirstTick(GameTestHelper h) {
        floor(h);
        Mob vindicator = EntityType.VINDICATOR.create(h.getLevel());
        Mob evoker = EntityType.EVOKER.create(h.getLevel());
        h.assertTrue(vindicator != null && evoker != null, "Could not create fresh Illagers");
        vindicator.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 5))));
        evoker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 5))));
        vindicator.setNoAi(true);
        evoker.setNoAi(true);
        h.getLevel().addFreshEntity(vindicator);
        h.getLevel().addFreshEntity(evoker);

        h.runAtTickTime(h.getTick() + 1, () -> {
            h.assertTrue(GuardProxy.proxyOf(vindicator) != null,
                    "Fresh Vindicator did not receive its MCA person on the first tick");
            h.assertTrue(GuardProxy.proxyOf(evoker) != null,
                    "Fresh Evoker did not receive its MCA person on the first tick");
            vindicator.discard();
            evoker.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_quiet", timeoutTicks = 40)
    public static void ownedIllagersAreSkippedWithoutPoisoningClaimCache(GameTestHelper h) {
        floor(h);
        java.util.UUID ownerId = java.util.UUID.randomUUID();
        class OwnedVindicator extends net.minecraft.world.entity.monster.Vindicator
                implements net.minecraft.world.entity.OwnableEntity {
            OwnedVindicator() {
                super(EntityType.VINDICATOR, h.getLevel());
            }

            @Override
            public java.util.UUID getOwnerUUID() {
                return ownerId;
            }

            @Override
            public net.minecraft.world.entity.LivingEntity getOwner() {
                return null;
            }
        }
        Villager master = spawn(h, EntityType.VILLAGER, new BlockPos(3, 1, 3), true);
        class MasterOwnedVindicator extends net.minecraft.world.entity.monster.Vindicator {
            MasterOwnedVindicator() {
                super(EntityType.VINDICATOR, h.getLevel());
            }

            @SuppressWarnings("unused")
            public net.minecraft.world.entity.LivingEntity getTrueOwner() {
                return master;
            }
        }
        OwnedVindicator ownedByUuid = new OwnedVindicator();
        MasterOwnedVindicator masterOwned = new MasterOwnedVindicator();
        net.minecraft.world.entity.monster.Vindicator wild = new net.minecraft.world.entity.monster.Vindicator(
                EntityType.VINDICATOR, h.getLevel());
        try {
            NativeCharacterAdapters.invalidate();
            h.assertTrue(NativeCharacterAdapters.claimant(ownedByUuid) == null
                            && !IllagerAdapter.VINDICATORS.bridges(ownedByUuid),
                    "OwnableEntity Vindicator with owner must not be claimed or bridged");
            h.assertTrue(NativeCharacterAdapters.claimant(masterOwned) == null
                            && !IllagerAdapter.VINDICATORS.bridges(masterOwned),
                    "Goety-style getTrueOwner() Vindicator must not be claimed or bridged");
            h.assertTrue(NativeCharacterAdapters.claimant(wild) == IllagerAdapter.VINDICATORS
                            && IllagerAdapter.VINDICATORS.bridges(wild),
                    "Owned illager instances poisoned CLAIMS cache for standard wild Vindicator");
        } finally {
            master.discard();
        }
        h.succeed();
    }

    // ---------------------------------------------------------------------------------- caravans

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_caravan", timeoutTicks = 200)
    public static void aBridgedTraderWalksAndLeadsItsCaravanAcrossReplacementsAndSettlement(GameTestHelper h) {
        walledFloor(h);
        WanderingTrader trader = spawn(h, EntityType.WANDERING_TRADER, new BlockPos(2, 1, 7), false);
        trader.setDespawnDelay(48000);
        Villager person = person(h, trader);

        TraderLlama llama1 = EntityType.TRADER_LLAMA.create(h.getLevel());
        h.assertTrue(llama1 != null, "Could not create TraderLlama");
        llama1.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 5))));
        h.getLevel().addFreshEntity(llama1);
        llama1.setLeashedTo(trader, true);

        // Reproduce WanderingTraderSpawner.tryToSpawnLlamaFor + an EntityJoinLevelEvent overhaul replacer:
        // EntityJoinLevelEvent fires during spawn before Mojang calls setLeashedTo on the original llama.
        TraderLlama toReplace = EntityType.TRADER_LLAMA.create(h.getLevel());
        h.assertTrue(toReplace != null, "Could not create replacement-target TraderLlama");
        toReplace.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 9))));
        Mule[] replaced = new Mule[1];
        Consumer<EntityJoinLevelEvent> joinReplacer = event -> {
            if (event.getEntity() == toReplace) {
                Mule replacement = EntityType.MULE.create(h.getLevel());
                h.assertTrue(replacement != null, "Could not create replacement Mule");
                replacement.moveTo(toReplace.getX(), toReplace.getY(), toReplace.getZ(),
                        toReplace.getYRot(), toReplace.getXRot());
                replaced[0] = replacement;
                h.getLevel().addFreshEntity(replacement);
                toReplace.discard();
            }
        };
        MinecraftForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, EntityJoinLevelEvent.class, joinReplacer);
        try {
            h.getLevel().addFreshEntity(toReplace);
        } finally {
            MinecraftForge.EVENT_BUS.unregister(joinReplacer);
        }
        toReplace.setLeashedTo(trader, true);
        Mule replacementMule = replaced[0];
        h.assertTrue(replacementMule != null, "Replacement Mule was not created during join");

        double startTraderX = trader.getX();
        double startLlamaX = llama1.getX();
        double startMuleX = replacementMule.getX();
        long startTick = h.getTick();
        BlockPos destBlock = h.absolutePos(new BlockPos(10, 1, 7));
        Vec3 destVec = Vec3.atBottomCenterOf(destBlock);
        boolean[] finished = new boolean[1];

        h.onEachTick(() -> {
            if (!finished[0] && trader.isAlive()) {
                trader.setWanderTarget(destBlock);
                if (trader.distanceToSqr(destVec) > 2.25D && trader.getNavigation().isDone()) {
                    trader.getNavigation().moveTo(destVec.x, destVec.y, destVec.z, 0.55D);
                }
            }
        });

        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() > startTick, "Waiting for end-of-tick leash rescue");
            h.assertTrue(replacementMule.getLeashHolder() == trader && !toReplace.isLeashed(),
                    "Post-spawn replacement companion lost its Wandering Trader leash");
            h.assertTrue(llama1.getLeashHolder() == trader,
                    "Native TraderLlama lost its Wandering Trader leash");
            h.assertTrue(GuardProxy.proxyOf(trader) == person && person.isInvisible()
                            && person.distanceToSqr(trader) < 1.0D,
                    "Hidden MCA person did not stay pinned to moving Wandering Trader");
            h.assertTrue(trader.getX() >= startTraderX + 6.5D,
                    "Bridged Wandering Trader has not walked far enough yet: x=" + trader.getX());
            h.assertTrue(llama1.getX() >= startLlamaX + 2.0D,
                    "Leashed TraderLlama has not followed trader yet: x=" + llama1.getX());
            h.assertTrue(replacementMule.getX() >= startMuleX + 2.0D,
                    "Leashed replacement Mule has not followed trader yet: x=" + replacementMule.getX());

            AABB arena = new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16.0D);
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, arena,
                    item -> item.getItem().is(Items.LEAD)).isEmpty(), "A lead dropped while leading caravan");

            ServerPlayer host = player(h, "CaravanHost");
            host.moveTo(trader.getX() + 1.0D, trader.getY(), trader.getZ());
            CharacterSettlement.Outcome settled = CharacterSettlement.settle(host, trader, true);
            h.assertTrue(settled.done() && settled.llamas() == 2,
                    "Settlement did not release both caravan companions cleanly: "
                            + settled.messageKey() + ", count=" + settled.llamas());
            finished[0] = true;
            h.assertTrue(!llama1.isLeashed() && !replacementMule.isLeashed(),
                    "Settled trader left companions leashed");
            llama1.tick();
            replacementMule.tick();
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, arena,
                    item -> item.getItem().is(Items.LEAD)).isEmpty(), "Settlement dropped a duplicate lead");

            person.discard();
            llama1.discard();
            replacementMule.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_caravan", timeoutTicks = 80)
    public static void villagerCaravanConversionPreservesIncomingLeashesAndFollowGoal(GameTestHelper h) {
        walledFloor(h);
        Villager vanillaVillager = EntityType.VILLAGER.create(h.getLevel());
        h.assertTrue(vanillaVillager != null, "Could not create vanilla Villager");
        vanillaVillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 7))));
        vanillaVillager.finalizeSpawn(h.getLevel(),
                h.getLevel().getCurrentDifficultyAt(vanillaVillager.blockPosition()),
                MobSpawnType.COMMAND, null, null);
        vanillaVillager.setNoAi(true);
        h.assertTrue(h.getLevel().addFreshEntity(vanillaVillager), "Vanilla Villager did not enter the level");

        Llama llama = EntityType.LLAMA.create(h.getLevel());
        Horse horse = EntityType.HORSE.create(h.getLevel());
        h.assertTrue(llama != null && horse != null, "Could not create caravan animals");
        llama.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 6))));
        horse.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 8))));
        h.getLevel().addFreshEntity(llama);
        h.getLevel().addFreshEntity(horse);
        llama.setLeashedTo(vanillaVillager, true);
        horse.setLeashedTo(vanillaVillager, true);

        UUID leaderId = ModIntegrations.recruits().isActive() && RecruitsBinding.canTransferCaravanFollow()
                ? UUID.randomUUID() : null;
        if (leaderId != null) {
            h.assertTrue(RecruitsBinding.attachCaravanFollowGoal(vanillaVillager, leaderId),
                    "Could not attach Recruits FollowCaravanOwner goal");
        }

        // Reproduce MCA SpawnQueue.tick(): discards the fresh vanilla villager and spawns an MCA villager at its spot.
        vanillaVillager.discard();
        Villager mcaVillager = mcaVillager(h, new BlockPos(5, 1, 7));

        // Also exercise MCA's live MixinServerWorld -> SpawnQueue intercept when active on NATURAL-reason villagers.
        Villager queuedVillager = EntityType.VILLAGER.create(h.getLevel());
        h.assertTrue(queuedVillager != null, "Could not create queued vanilla Villager");
        queuedVillager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 7))));
        UUID queuedLeaderId = ModIntegrations.recruits().isActive() && RecruitsBinding.canTransferCaravanFollow()
                ? UUID.randomUUID() : null;
        if (queuedLeaderId != null) {
            h.assertTrue(RecruitsBinding.attachCaravanFollowGoal(queuedVillager, queuedLeaderId),
                    "Could not attach FollowCaravanOwner to queued villager");
        }
        boolean addedDirectly = h.getLevel().addFreshEntity(queuedVillager);
        Mule queuedMule;
        if (!addedDirectly) {
            queuedMule = EntityType.MULE.create(h.getLevel());
            h.assertTrue(queuedMule != null, "Could not create queued caravan Mule");
            queuedMule.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 5))));
            h.getLevel().addFreshEntity(queuedMule);
            queuedMule.setLeashedTo(queuedVillager, true);
        } else {
            queuedMule = null;
            queuedVillager.discard();
        }

        long minCheckTick = h.getTick() + 10;
        h.succeedWhen(() -> {
            h.assertTrue(h.getTick() >= minCheckTick, "Waiting 10 ticks for explicit conversion leash stability");
            h.assertTrue(llama.isLeashed() && llama.getLeashHolder() == mcaVillager,
                    "Caravan llama lost its leash during villager conversion");
            h.assertTrue(horse.isLeashed() && horse.getLeashHolder() == mcaVillager,
                    "Caravan horse lost its leash during villager conversion");
            if (leaderId != null) {
                h.assertTrue(leaderId.equals(RecruitsBinding.caravanLeaderUuid(mcaVillager).orElse(null)),
                        "Recruits FollowCaravanOwner goal was not transferred across villager conversion");
            }
            if (queuedMule != null) {
                h.assertTrue(queuedVillager.isRemoved(), "MCA SpawnQueue has not converted queued villager yet");
                h.assertTrue(queuedMule.isLeashed()
                                && queuedMule.getLeashHolder() instanceof Villager converted
                                && McaEntities.isMcaVillager(converted),
                        "Queued SpawnQueue villager conversion lost caravan mule leash");
                if (queuedLeaderId != null) {
                    h.assertTrue(queuedLeaderId.equals(
                                    RecruitsBinding.caravanLeaderUuid((Villager) queuedMule.getLeashHolder()).orElse(null)),
                            "Queued SpawnQueue conversion lost FollowCaravanOwner goal");
                }
            }
            AABB arena = new AABB(h.absolutePos(BlockPos.ZERO)).inflate(16.0D);
            h.assertTrue(h.getLevel().getEntitiesOfClass(ItemEntity.class, arena,
                    item -> item.getItem().is(Items.LEAD)).isEmpty(),
                    "Villager conversion dropped a lead on the ground");
            mcaVillager.discard();
            llama.discard();
            horse.discard();
            if (queuedMule != null) {
                Entity converted = queuedMule.getLeashHolder();
                if (converted != null) {
                    converted.discard();
                }
                queuedMule.discard();
            }
        });
    }
}
