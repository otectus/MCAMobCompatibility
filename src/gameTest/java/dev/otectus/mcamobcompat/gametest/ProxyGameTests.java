package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.api.MobRole;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardReflection;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * The hidden-proxy bridge against the real MCA and Guard Villagers, in a running server.
 *
 * <p>Each test builds its own guard (brainless, so it stands still) and asks {@link GuardProxy} for
 * its proxy, then drives the exact path a player or a mob would: a click event, a real projectile,
 * a real hit, a real death. Listeners registered here filter on the test's own entities, since a
 * batch of tests runs side by side in one level.
 */
@GameTestHolder(McaMobCompatTests.CORE)
@PrefixGameTestTemplate(false)
public final class ProxyGameTests {

    private ProxyGameTests() {
    }

    static Mob guard(GameTestHelper h) {
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("guardvillagers", "guard")).orElse(null);
        h.assertTrue(type != null && McaMobCompat.location("guardvillagers", "guard")
                .equals(BuiltInRegistries.ENTITY_TYPE.getKey(type)), "Guard Villagers is not installed");
        Mob guard = (Mob) type.create(h.getLevel());
        guard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 5))));
        guard.setNoAi(true);
        guard.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(guard);
        h.assertTrue(MobCompatibilityAPI.isBridgedGuard(guard), "guardvillagers:guard is not a bridged guard");
        return guard;
    }

    static Villager proxy(GameTestHelper h, Mob guard) {
        Villager proxy = GuardProxy.create(h.getLevel(), guard);
        if (proxy == null) {
            ServerLevel level = h.getLevel();
            GuardIdentityData data = GuardIdentityStore.get(level.getServer());
            String diag = "present=" + GuardProxy.isPresentInLevel(level, guard)
                    + " alive=" + guard.isAlive()
                    + " ticks=" + guard.tickCount
                    + " keyProxy=" + guard.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                    + " existing=" + (GuardProxy.proxyOf(guard) != null)
                    + " storeLinked=" + GuardIdentityStore.proxyUuid(level.getServer(), guard.getUUID()).isPresent()
                    + " blocks=" + data.blocksPairing(guard.getUUID())
                    + " pendingOp=" + (data.pendingOperationFor(guard.getUUID()) != null)
                    + " readOnly=" + data.isReadOnly()
                    + " rollback=" + McaBinding.canRollbackSpawn();
            h.fail("Proxy creation failed (" + diag + "); see /mcamobcompat mca for the binding state");
        }
        return proxy;
    }

    static Villager mcaVillager(GameTestHelper h, BlockPos relative) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("mca", "male_villager")).orElse(null);
        Villager villager = (Villager) type.create(h.getLevel());
        villager.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        h.getLevel().addFreshEntity(villager);
        return villager;
    }

    /**
     * Dresses an MCA villager through MCA's own {@code randomizeClothes} -- clothing MCA's load-time validation
     * knows, on whichever MCA line runs -- and returns what it wears.
     */
    static String dress(GameTestHelper h, Villager villager) {
        try {
            villager.getClass().getMethod("randomizeClothes").invoke(villager);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("MCA's randomizeClothes is not reachable", e);
        }
        String clothes = McaBinding.clothes(villager).orElse("");
        h.assertTrue(!clothes.isEmpty(), "MCA did not dress the villager");
        return clothes;
    }

    private static <T extends net.minecraftforge.eventbus.api.Event> Consumer<T> listen(
            EventPriority priority, Class<T> type, Consumer<T> listener) {
        MinecraftForge.EVENT_BUS.addListener(priority, true, type, listener);
        return listener;
    }

    private static void stop(Object listener) {
        MinecraftForge.EVENT_BUS.unregister(listener);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void classificationsAndMcaPersonality(GameTestHelper h) {
        h.assertTrue(MobCompatibilityAPI.getRoles(EntityType.COW).contains(MobRole.CATTLE), "Cow is not cattle");
        h.assertTrue(MobCompatibilityAPI.getRoles(EntityType.COW).contains(MobRole.LIVESTOCK), "Nested livestock tag missing");
        h.assertFalse(MobCompatibilityAPI.getRoles(EntityType.HORSE).contains(MobRole.LIVESTOCK), "A horse became livestock");
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        h.assertTrue(McaBinding.setPersonality(proxy, "friendly"), "MCA personality setter failed");
        h.assertTrue(McaBinding.personality(proxy).orElse("").endsWith("friendly"), "MCA personality getter failed");
        h.assertFalse(McaBinding.setPersonality(proxy, "removed:unknown"), "An unknown personality was accepted");
        h.assertTrue(McaBinding.personality(proxy).orElse("").endsWith("friendly"), "An unknown personality overwrote MCA's");
        h.assertTrue(GuardReflection.variant(guard).isPresent(), "Guard Villagers variant binding failed");
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void stableLinksAndTwoWayNames(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        UUID uuid = proxy.getUUID();
        h.assertTrue(GuardProxy.create(h.getLevel(), guard) == proxy, "A repeated create made a second proxy");

        guard.getPersistentData().remove(GuardProxy.KEY_PROXY);
        proxy.getPersistentData().remove(GuardProxy.KEY_GUARD);
        h.assertTrue(GuardProxy.isProxy(proxy), "The store did not recover the proxy-side link");
        h.assertTrue(GuardProxy.proxyOf(guard) == proxy, "The store did not recover the guard-side link");

        proxy.tickCount = 20;
        GuardProxySync.tick(h.getLevel(), guard, proxy);
        proxy.setCustomName(Component.literal("MCA rename"));
        GuardProxySync.tick(h.getLevel(), guard, proxy);
        h.assertTrue(guard.getName().getString().equals("MCA rename"), "An MCA-side rename did not reach the guard");
        guard.setCustomName(Component.literal("Name tag rename"));
        GuardProxySync.tick(h.getLevel(), guard, proxy);
        h.assertTrue(proxy.getName().getString().equals("Name tag rename"), "A guard-side rename did not reach MCA");
        h.assertTrue(uuid.equals(GuardIdentityStore.proxyUuid(h.getLevel().getServer(), guard.getUUID()).orElse(null)),
                "The proxy UUID changed");
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 260)
    public static void unloadedOwnerNeverCausesProxyDeletion(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        guard.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        h.runAtTickTime(230, () -> {
            h.assertTrue(!proxy.isRemoved() && proxy.isAlive(), "A proxy whose guard was unloaded was deleted");
            h.assertTrue(GuardIdentityStore.proxyUuid(h.getLevel().getServer(), guard.getUUID()).isPresent(),
                    "The unloaded guard's link was lost");
            GuardProxy.discard(proxy);
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void rejectedSpawnDoesNotCommitLinks(GameTestHelper h) {
        Mob guard = guard(h);
        Consumer<EntityJoinLevelEvent> reject = listen(EventPriority.HIGH, EntityJoinLevelEvent.class, event -> {
            if (event.getEntity() instanceof Villager
                    && guard.getUUID().equals(GuardProxy.linkedGuardUuid(event.getEntity()))) {
                event.setCanceled(true);
            }
        });
        CompoundTag familyBefore = familySnapshot(h);
        try {
            h.assertTrue(GuardProxy.create(h.getLevel(), guard) == null, "A cancelled proxy spawn succeeded");
            GuardIdentityData.Entry entry = GuardIdentityStore.get(h.getLevel().getServer()).find(guard.getUUID());
            h.assertTrue(entry.proxyUuid() == null && !entry.seeded(), "A cancelled spawn committed identity data");
            h.assertFalse(guard.getPersistentData().hasUUID(GuardProxy.KEY_PROXY), "A cancelled spawn linked the guard");
            h.assertTrue(familyBefore.equals(familySnapshot(h)), "A rejected proxy left a family-tree node behind");
        } finally {
            stop(reject);
        }
        h.assertTrue(GuardProxy.create(h.getLevel(), guard) != null, "A failed spawn could not be retried");
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void cancelledInitializationNeverCommits(GameTestHelper h) {
        Mob guard = guard(h);
        Consumer<MobSpawnEvent.FinalizeSpawn> reject = listen(EventPriority.LOWEST, MobSpawnEvent.FinalizeSpawn.class,
                event -> {
                    if (event.getEntity() instanceof Villager
                            && event.getEntity().distanceToSqr(guard) < 1.0D) {
                        event.setCanceled(true);
                    }
                });
        try {
            h.assertTrue(GuardProxy.create(h.getLevel(), guard) == null, "A cancelled initialisation produced a proxy");
            GuardIdentityData.Entry entry = GuardIdentityStore.get(h.getLevel().getServer()).find(guard.getUUID());
            h.assertTrue(!entry.seeded() && entry.proxyUuid() == null, "A cancelled initialisation committed identity data");
        } finally {
            stop(reject);
        }
        proxy(h, guard);
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void protectedAnimalsAndFriendlyFire(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        Mob cow = h.spawnWithNoFreeWill(EntityType.COW, new BlockPos(8, 1, 5));
        cow.setCustomName(Component.literal("Protected"));
        float before = cow.getHealth();
        cow.hurt(h.getLevel().damageSources().mobAttack(proxy), 5.0F);
        h.assertTrue(cow.getHealth() == before, "A named animal was hurt by an MCA villager");

        Villager villager = mcaVillager(h, new BlockPos(8, 1, 8));
        before = villager.getHealth();
        villager.hurt(h.getLevel().damageSources().mobAttack(guard), 4.0F);
        h.assertTrue(villager.getHealth() == before, "A guard's hit landed on an MCA villager");

        Arrow stray = new Arrow(h.getLevel(), guard.getX(), guard.getY() + 1, guard.getZ());
        stray.setOwner(guard);
        villager.hurt(h.getLevel().damageSources().arrow(stray, guard), 4.0F);
        h.assertTrue(villager.getHealth() == before, "A guard's arrow landed on an MCA villager");
        stray.discard();
        villager.discard();
        cow.discard();
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void proxyHitboxIsNestedInsideTheGuard(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        proxy.tickCount = 20;
        GuardProxySync.tick(h.getLevel(), guard, proxy);
        AABB inner = proxy.getBoundingBox();
        AABB outer = guard.getBoundingBox();
        h.assertTrue(proxy.getBbWidth() <= GuardProxy.PROXY_WIDTH + 1.0E-3F, "The proxy kept MCA's full width");
        h.assertTrue(inner.minX > outer.minX && inner.maxX < outer.maxX && inner.minZ > outer.minZ
                && inner.maxZ < outer.maxZ && inner.maxY < outer.maxY, "The proxy box is not inside the guard's");
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 200)
    public static void arrowsUseNativeGuardCollision(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        Arrow arrow = new Arrow(h.getLevel(), guard.getX() - 3, guard.getY() + 1, guard.getZ());
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(1.5D, 0.0D, 0.0D);
        arrow.setBaseDamage(2.0D);
        arrow.setPierceLevel((byte) 1);
        h.getLevel().addFreshEntity(arrow);
        float before = guard.getHealth();
        h.succeedWhen(() -> {
            h.assertTrue(guard.getHealth() < before, "The arrow missed the guard because of its proxy");
            h.assertTrue(proxy.isAlive() && proxy.getHealth() == proxy.getMaxHealth(),
                    "The arrow hurt the MCA identity independently");
            arrow.discard();
            guard.discard();
        });
    }

    /**
     * The arrow flies only once its chunk ticks, so the check waits for the hit rather than for a fixed tick of the
     * test's, at which a chunk the world loaded late may not be entity-ticking yet (before 0.3.1 it failed that way
     * whenever the first batches started before the test's chunk did).
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 200)
    public static void tippedArrowsKeepNativePotionEffects(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        Arrow arrow = new Arrow(h.getLevel(), guard.getX() - 3, guard.getY() + 1, guard.getZ());
        arrow.setEffectsFromItem(PotionUtils.setPotion(new ItemStack(Items.TIPPED_ARROW), Potions.POISON));
        arrow.setNoGravity(true);
        arrow.setDeltaMovement(1.5D, 0.0D, 0.0D);
        h.getLevel().addFreshEntity(arrow);
        h.succeedWhen(() -> {
            h.assertTrue(guard.hasEffect(MobEffects.POISON), "The tipped arrow lost its effect (guard ticks " + guard.tickCount
                    + ", ticking " + h.getLevel().isPositionEntityTicking(guard.blockPosition()) + ", arrow at " + arrow.blockPosition()
                    + " removed " + arrow.getRemovalReason() + ", guard last hurt by " + guard.getLastHurtByMob() + " ("
                    + guard.getLastDamageSource() + "), monsters near " + h.getLevel().getEntitiesOfClass(
                    net.minecraft.world.entity.monster.Monster.class, guard.getBoundingBox().inflate(16.0D)).stream()
                    .map(m -> EntityType.getKey(m.getType()).getPath()).toList() + ")");
            h.assertFalse(proxy.hasEffect(MobEffects.POISON), "The tipped arrow's effect hit the proxy");
            arrow.discard();
            guard.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void tridentsUseOneNativeGuardImpact(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        ThrownTrident trident = new ThrownTrident(EntityType.TRIDENT, h.getLevel());
        trident.setPos(guard.getX() - 3, guard.getY() + 1, guard.getZ());
        trident.setNoGravity(true);
        trident.setDeltaMovement(1.5D, 0.0D, 0.0D);
        nativeImpact(h, guard, proxy, trident, true);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void snowballsConsumeAtTheGuard(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        Snowball snowball = new Snowball(h.getLevel(), guard.getX() - 3, guard.getY() + 1, guard.getZ());
        snowball.setNoGravity(true);
        snowball.setDeltaMovement(1.5D, 0.0D, 0.0D);
        nativeImpact(h, guard, proxy, snowball, false);
    }

    private static void nativeImpact(GameTestHelper h, Mob guard, Villager proxy, Projectile projectile, boolean damage) {
        List<Entity> hits = new ArrayList<>();
        Consumer<ProjectileImpactEvent> observe = listen(EventPriority.HIGHEST, ProjectileImpactEvent.class, event -> {
            if (event.getProjectile() == projectile && event.getRayTraceResult() instanceof EntityHitResult hit) {
                hits.add(hit.getEntity());
            }
        });
        float before = guard.getHealth();
        h.getLevel().addFreshEntity(projectile);
        h.runAtTickTime(8, () -> {
            try {
                h.assertTrue(hits.equals(List.of(guard)), "The projectile hit the wrong or a duplicate entity: " + hits);
                h.assertTrue(!damage || guard.getHealth() < before, "The projectile did no native damage");
                h.assertTrue(proxy.isAlive() && proxy.getHealth() == proxy.getMaxHealth(),
                        "The projectile hurt the MCA identity independently");
            } finally {
                stop(observe);
                projectile.discard();
                guard.discard();
            }
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void damageRelaysTheFinalAmountAndHonoursCancellation(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        guard.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        guard.setAbsorptionAmount(2.0F);
        List<Float> guardHits = new ArrayList<>();
        List<Float> proxyHits = new ArrayList<>();
        Consumer<LivingDamageEvent> observe = listen(EventPriority.LOWEST, LivingDamageEvent.class, event -> {
            if (event.getEntity() == guard) {
                guardHits.add(event.getAmount());
            } else if (event.getEntity() == proxy) {
                proxyHits.add(event.getAmount());
            }
        });
        Consumer<LivingAttackEvent> reject = event -> {
            if (event.getEntity() == guard) {
                event.setCanceled(true);
            }
        };
        try {
            guard.hurt(h.getLevel().damageSources().generic(), 9.0F);
            h.assertTrue(guardHits.size() == 1 && proxyHits.equals(guardHits),
                    "The proxy did not receive exactly the guard's final damage: " + guardHits + " / " + proxyHits);
            h.assertTrue(proxy.getHealth() == proxy.getMaxHealth(), "A relayed hit left the proxy injured");
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, false, LivingAttackEvent.class, reject);
            guard.invulnerableTime = 0;
            guard.hurt(h.getLevel().damageSources().generic(), 9.0F);
            h.assertTrue(guardHits.size() == 1 && proxyHits.size() == 1, "A cancelled hit was relayed");
        } finally {
            stop(observe);
            stop(reject);
        }
        guard.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void totemSurvivalKeepsIdentity(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        guard.hurt(h.getLevel().damageSources().generic(), 1000.0F);
        h.runAtTickTime(5, () -> {
            h.assertTrue(guard.isAlive() && proxy.isAlive(), "A totem revival killed the proxy");
            h.assertTrue(guard.getOffhandItem().isEmpty(), "The totem was not consumed");
            h.assertFalse(GuardIdentityStore.get(h.getLevel().getServer()).find(guard.getUUID()).deceased(),
                    "A totem survivor was marked deceased");
            h.assertTrue(GuardProxy.proxyOf(guard) == proxy, "A totem survivor lost its identity link");
            guard.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void lateCancelledDeathNeverKillsIdentity(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        Consumer<LivingDeathEvent> reject = listen(EventPriority.LOWEST, LivingDeathEvent.class, event -> {
            if (event.getEntity() == guard) {
                event.setCanceled(true);
                guard.setHealth(3.0F);
            }
        });
        try {
            guard.hurt(h.getLevel().damageSources().generic(), 1000.0F);
        } finally {
            stop(reject);
        }
        h.runAtTickTime(5, () -> {
            h.assertTrue(guard.isAlive() && proxy.isAlive(), "A cancelled death killed the pair");
            h.assertFalse(GuardIdentityStore.get(h.getLevel().getServer()).find(guard.getUUID()).deceased(),
                    "A cancelled death was recorded");
            guard.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void confirmedDeathRelaysOnce(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        AtomicInteger deaths = new AtomicInteger();
        Consumer<LivingDeathEvent> observe = listen(EventPriority.LOWEST, LivingDeathEvent.class, event -> {
            if (event.getEntity() == proxy) {
                deaths.incrementAndGet();
            }
        });
        guard.hurt(h.getLevel().damageSources().generic(), 1000.0F);
        h.runAtTickTime(8, () -> {
            try {
                h.assertTrue(deaths.get() == 1, "The MCA death was relayed " + deaths.get() + " times");
                h.assertFalse(proxy.isAlive(), "A confirmed guard death left the proxy alive");
                h.assertTrue(GuardIdentityStore.get(h.getLevel().getServer()).find(guard.getUUID()).deceased(),
                        "A confirmed death is missing from the store");
                h.assertTrue(GuardIdentityStore.proxyUuid(h.getLevel().getServer(), guard.getUUID()).isEmpty(),
                        "A dead guard is still linked to its proxy");
            } finally {
                stop(observe);
                guard.discard();
                proxy.discard();
            }
            h.succeed();
        });
    }

    /**
     * A killed proxy is removed by its own death animation, which runs only once its chunk entity-ticks, so the
     * check waits for the removal rather than for a fixed tick of the test's (it failed that way with the proxy
     * dead and never having ticked, the test's chunk not yet ticking).
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 300)
    public static void killingTheProxyReleasesTheLink(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        UUID first = proxy.getUUID();
        proxy.kill();
        h.succeedWhen(() -> {
            h.assertTrue(proxy.isRemoved(), "An operator's kill did not remove the proxy: alive " + proxy.isAlive()
                    + ", health " + proxy.getHealth() + ", death time " + proxy.deathTime + ", ticks " + proxy.tickCount
                    + ", ticking " + h.getLevel().isPositionEntityTicking(proxy.blockPosition()) + ", at " + proxy.blockPosition());
            h.assertFalse(first.equals(GuardIdentityStore.proxyUuid(h.getLevel().getServer(), guard.getUUID())
                    .orElse(null)), "The store still links the removed proxy");
            // The living guard is given a fresh proxy on its own tick; asking again resolves that one.
            Villager second = GuardProxy.create(h.getLevel(), guard);
            h.assertTrue(second != null && !second.getUUID().equals(first), "The guard could not get a new proxy");
            guard.discard();
            second.discard();
        });
    }

    /**
     * The operator's repair command replaces a guard's proxy with a new, linked one. Its own batch,
     * because the command acts on every loaded guard and must not reach another test's.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80, batch = "mcamobcompat_rebuild")
    public static void rebuildReplacesTheProxyAndRelinks(GameTestHelper h) {
        Mob guard = guard(h);
        Villager first = proxy(h, guard);
        var server = h.getLevel().getServer();
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), "mcamobcompat guards rebuild");
        h.assertTrue(first.isRemoved(), "Rebuild left the old proxy in the world");
        Villager second = GuardProxy.proxyOf(guard);
        h.assertTrue(second != null && !second.getUUID().equals(first.getUUID()), "Rebuild gave the guard no new proxy");
        h.assertTrue(second.getUUID().equals(GuardIdentityStore.proxyUuid(server, guard.getUUID()).orElse(null)),
                "The store does not link the rebuilt proxy");
        h.assertTrue(guard.equals(GuardProxy.guardOf(second)), "The rebuilt proxy does not resolve its guard");
        guard.discard();
        second.discard();
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void aStaleGuardKeyDoesNotBlockCreation(GameTestHelper h) {
        Mob guard = guard(h);
        GuardIdentityStore.getOrCreate(guard);
        guard.getPersistentData().putUUID(GuardProxy.KEY_PROXY, UUID.randomUUID());
        Villager proxy = GuardProxy.create(h.getLevel(), guard);
        h.assertTrue(proxy != null, "A key the store had released blocked proxy creation for good");
        guard.discard();
        h.succeed();
    }

    /** The 0.2 recruit, now the MCA_PROFESSION mode: the profession in place, MCA's own guard AI. */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void recruitmentPreservesIdentityAndItemData(GameTestHelper h) {
        ConfigAccess.override(McaMobCompatConfig.SERVER.guardRecruitmentMode,
                dev.otectus.mcamobcompat.character.GuardRecruitmentMode.MCA_PROFESSION, () -> professionRecruit(h));
    }

    private static void professionRecruit(GameTestHelper h) {
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        Villager villager = mcaVillager(h, new BlockPos(5, 1, 5));
        UUID uuid = villager.getUUID();
        player.setShiftKeyDown(true);
        player.getAbilities().instabuild = false;
        ItemStack weapon = new ItemStack(Items.IRON_SWORD);
        weapon.setHoverName(Component.literal("Heirloom"));
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        try {
            var offhand = new PlayerInteractEvent.EntityInteract(player, InteractionHand.OFF_HAND, villager);
            MinecraftForge.EVENT_BUS.post(offhand);
            h.assertTrue(offhand.isCanceled() && player.getMainHandItem().getCount() == 1,
                    "The off-hand pass consumed the weapon");
            var main = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, villager);
            MinecraftForge.EVENT_BUS.post(main);
            h.assertTrue(main.isCanceled() && !villager.isRemoved() && uuid.equals(villager.getUUID()),
                    "Recruiting replaced the MCA villager");
            h.assertTrue(villager.getMainHandItem().getHoverName().getString().equals("Heirloom")
                    && player.getMainHandItem().isEmpty(), "Recruiting lost the item's data or failed to transfer it");
            h.assertTrue(GuardProxy.GUARD_PROFESSION.equals(
                    BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession())),
                    "The villager did not become an MCA guard");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
            MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, villager));
            h.assertTrue(player.getMainHandItem().is(Items.DIAMOND_SWORD) && villager.getMainHandItem().is(Items.IRON_SWORD),
                    "A repeated recruit replaced the guard's weapon");
        } finally {
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            villager.discard();
        }
        h.succeed();
    }

    /**
     * A profession MCA's own option gave a guard's person is put back on the slow tick, and the person keeps the
     * clothes they wore then: MCA re-dresses a villager whose profession changes, and the guard's projection is no
     * change of job.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 120)
    public static void aReassertedProfessionKeepsThePersonsClothes(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        proxy.setVillagerData(proxy.getVillagerData().setProfession(net.minecraft.world.entity.npc.VillagerProfession.FARMER));
        String worn = dress(h, proxy);
        h.succeedWhen(() -> {
            h.assertTrue(GuardProxy.GUARD_PROFESSION.equals(BuiltInRegistries.VILLAGER_PROFESSION.getKey(
                    proxy.getVillagerData().getProfession())), "The guard's person was not made a guard again");
            h.assertTrue(worn.equals(McaBinding.clothes(proxy).orElse("")),
                    "Putting the guard's profession back re-dressed the person: " + McaBinding.clothes(proxy).orElse(""));
            guard.discard();
            proxy.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 600)
    public static void dimensionTravelPreservesBothUuids(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        UUID guardId = guard.getUUID();
        UUID proxyId = proxy.getUUID();
        ServerLevel destination = h.getLevel().getServer().getLevel(Level.NETHER);
        h.assertTrue(destination != null, "No nether in the test server");
        destination.setChunkForced(0, 0, true);
        // An entity is visible by UUID only once its chunk ticks entities, which needs every chunk
        // within two of it generated. The GameTest server ticks flat out, so generate them now
        // rather than hope the timeout outlasts world generation.
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                destination.getChunk(x, z);
            }
        }
        List<String> seen = new ArrayList<>();
        Consumer<EntityJoinLevelEvent> joins = listen(EventPriority.LOWEST, EntityJoinLevelEvent.class, event -> {
            if (event.getEntity().getUUID().equals(guardId) || event.getEntity().getUUID().equals(proxyId)) {
                seen.add((event.getEntity().getUUID().equals(guardId) ? "guard" : "proxy") + " joined "
                        + event.getLevel().dimension().location());
            }
        });
        h.assertTrue(guard.teleportTo(destination, 5.5D, 130.0D, 5.5D, Set.of(), 0.0F, 0.0F),
                "The guard could not change dimension");
        h.succeedWhen(() -> {
            Entity moved = destination.getEntity(guardId);
            h.assertTrue(moved instanceof Mob, "The guard has not arrived yet " + seen);
            Villager carried = GuardProxy.proxyOf((Mob) moved);
            h.assertTrue(carried != null && carried.level() == destination && carried.getUUID().equals(proxyId),
                    "Changing dimension replaced or lost the MCA identity");
            moved.discard();
            carried.discard();
            destination.setChunkForced(0, 0, false);
            stop(joins);
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void graceAndModuleToggleKeepThePair(GameTestHelper h) {
        Mob guard = guard(h);
        guard.tickCount = 1;
        h.assertTrue(GuardProxy.create(h.getLevel(), guard) == null, "An immediate create bypassed the grace period");
        guard.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        Villager proxy = proxy(h, guard);
        try {
            ConfigAccess.override(McaMobCompatConfig.COMMON.guardVillagersModule, false, () -> {
                ClassificationCache.invalidate();
                guard.moveTo(guard.position().add(2.0D, 0.0D, 0.0D));
                proxy.tickCount = 20;
                GuardProxySync.tick(h.getLevel(), guard, proxy);
                h.assertTrue(proxy.position().equals(guard.position()) && proxy.isInvisible() && proxy.isNoAi(),
                        "Turning the module off detached or exposed an existing proxy");
                h.assertTrue(GuardProxy.proxyOf(guard) == proxy, "Turning the module off lost the durable link");
            });
        } finally {
            ClassificationCache.invalidate();
            guard.discard();
        }
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void disabledBridgeRoutesASelectedProxyToTheGuard(GameTestHelper h) {
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        player.moveTo(guard.getX(), guard.getY(), guard.getZ() + 2);
        AtomicInteger hooks = new AtomicInteger();
        Consumer<PlayerInteractEvent.EntityInteract> observe = listen(EventPriority.LOWEST,
                PlayerInteractEvent.EntityInteract.class, event -> {
                    if (event.getTarget() == guard) {
                        hooks.incrementAndGet();
                    }
                });
        try {
            var click = new PlayerInteractEvent.EntityInteractSpecific(player, InteractionHand.MAIN_HAND, proxy, Vec3.ZERO);
            ConfigAccess.override(McaMobCompatConfig.SERVER.guardMcaInteraction, false,
                    () -> MinecraftForge.EVENT_BUS.post(click));
            h.assertTrue(click.isCanceled() && hooks.get() == 1,
                    "With the bridge off, a click on the proxy did not become exactly one click on the guard: "
                            + "cancelled=" + click.isCanceled() + ", result=" + click.getCancellationResult()
                            + ", guard clicks=" + hooks.get() + ", shift=" + player.isShiftKeyDown()
                            + ", distanceSqr=" + player.distanceToSqr(guard) + ", alive=" + guard.isAlive());
            h.assertTrue(GuardProxy.proxyOf(guard) == proxy, "A disabled click replaced the identity");
        } finally {
            stop(observe);
            guard.discard();
        }
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void deniedIllagerAndGuardJoinLeavesZeroProxyOrRecord(GameTestHelper h) {
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        ServerLevel level = h.getLevel();
        var server = level.getServer();
        BlockPos pos = h.absolutePos(new BlockPos(5, 1, 5));

        Mob deniedEvoker = EntityType.EVOKER.create(level);
        h.assertTrue(deniedEvoker != null, "Missing evoker type");
        deniedEvoker.moveTo(Vec3.atBottomCenterOf(pos));
        deniedEvoker.setNoAi(true);
        deniedEvoker.setPersistenceRequired();
        deniedEvoker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;

        Mob deniedGuard = guard(h);
        deniedGuard.discard();
        EntityType<?> guardType = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("guardvillagers", "guard")).orElseThrow();
        Mob secondDeniedGuard = (Mob) guardType.create(level);
        secondDeniedGuard.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 5))));
        secondDeniedGuard.setNoAi(true);
        secondDeniedGuard.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;

        Mob replacedEvoker = EntityType.EVOKER.create(level);
        replacedEvoker.moveTo(Vec3.atBottomCenterOf(pos));
        replacedEvoker.setNoAi(true);
        replacedEvoker.setPersistenceRequired();
        replacedEvoker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;

        Mob[] replacementRef = {null};
        Consumer<net.minecraftforge.event.entity.EntityJoinLevelEvent> denyAndReplace = listen(EventPriority.LOWEST,
                net.minecraftforge.event.entity.EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (entity == deniedEvoker || entity == secondDeniedGuard) {
                event.setCanceled(true);
            } else if (entity == replacedEvoker) {
                event.setCanceled(true);
                Mob replacement = EntityType.VINDICATOR.create(level);
                replacement.moveTo(entity.position());
                replacement.setNoAi(true);
                replacement.setPersistenceRequired();
                replacement.setCustomName(Component.literal("ReplacedVindicator"));
                replacement.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_AXE));
                replacement.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
                replacementRef[0] = replacement;
                level.addFreshEntity(replacement);
            }
        });

        try {
            level.addFreshEntity(deniedEvoker);
            level.addFreshEntity(secondDeniedGuard);
            level.addFreshEntity(replacedEvoker);
            h.runAtTickTime(10, () -> {
                try {
                    GuardIdentityData data = GuardIdentityStore.get(server);
                    h.assertTrue(data.find(deniedEvoker.getUUID()) == null,
                            "Denied evoker left a GuardIdentityData entry");
                    h.assertTrue(GuardProxy.proxyOf(deniedEvoker) == null,
                            "Denied evoker left a live proxy villager");
                    h.assertTrue(data.find(secondDeniedGuard.getUUID()) == null,
                            "Denied guard left a GuardIdentityData entry");
                    h.assertTrue(GuardProxy.proxyOf(secondDeniedGuard) == null,
                            "Denied guard left a live proxy villager");

                    Mob replacement = replacementRef[0];
                    h.assertTrue(replacement != null && replacement.isAlive(), "Replacement mob missing");
                    h.assertTrue("ReplacedVindicator".equals(replacement.getCustomName() != null
                                    ? replacement.getCustomName().getString() : null),
                            "Replacement custom name lost");
                    h.assertTrue(replacement.getMainHandItem().is(Items.DIAMOND_AXE),
                            "Replacement equipment lost");
                    Villager replacementProxy = GuardProxy.proxyOf(replacement);
                    h.assertTrue(replacementProxy != null && replacementProxy.isAlive(),
                            "Replacement mob did not get a linked proxy");
                    h.assertTrue(GuardProxy.guardOf(replacementProxy) == replacement,
                            "Replacement proxy reverse link broken");
                    GuardIdentityData.Entry rec = data.find(replacement.getUUID());
                    h.assertTrue(rec != null && replacementProxy.getUUID().equals(rec.proxyUuid()),
                            "Store record inconsistent for replacement");
                    h.assertTrue(replacementProxy.getBbWidth() <= GuardProxy.PROXY_WIDTH + 0.05F,
                            "Replacement proxy hitbox remained full size: " + replacementProxy.getBbWidth());

                    List<Villager> areaVillagers = level.getEntitiesOfClass(Villager.class,
                            new AABB(pos).inflate(10), Villager::isAlive);
                    h.assertTrue(areaVillagers.size() == 1 && areaVillagers.get(0) == replacementProxy,
                            "Expected exactly 1 proxy villager in arena, found " + areaVillagers.size());
                    replacement.discard();
                    h.succeed();
                } finally {
                    stop(denyAndReplace);
                }
            });
        } catch (RuntimeException e) {
            stop(denyAndReplace);
            throw e;
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void nearSimultaneousReplacementsAtSamePositionKeepDistinctIdentities(GameTestHelper h) {
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 1, 5));

        Mob sourceA = EntityType.EVOKER.create(level);
        sourceA.moveTo(Vec3.atBottomCenterOf(pos));
        sourceA.setNoAi(true);
        sourceA.setPersistenceRequired();
        Mob sourceB = EntityType.EVOKER.create(level);
        sourceB.moveTo(Vec3.atBottomCenterOf(pos));
        sourceB.setNoAi(true);
        sourceB.setPersistenceRequired();

        Mob[] replacements = new Mob[2];
        Consumer<net.minecraftforge.event.entity.EntityJoinLevelEvent> listener = listen(EventPriority.LOWEST,
                net.minecraftforge.event.entity.EntityJoinLevelEvent.class, event -> {
            Entity entity = event.getEntity();
            if (entity == sourceA || entity == sourceB) {
                event.setCanceled(true);
                int slot = entity == sourceA ? 0 : 1;
                Mob rep = (slot == 0 ? EntityType.PILLAGER : EntityType.VINDICATOR).create(level);
                rep.moveTo(Vec3.atBottomCenterOf(pos));
                rep.setNoAi(true);
                rep.setPersistenceRequired();
                rep.setCustomName(Component.literal(slot == 0 ? "Alpha" : "Beta"));
                rep.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
                replacements[slot] = rep;
                level.addFreshEntity(rep);
            }
        });

        try {
            level.addFreshEntity(sourceA);
            level.addFreshEntity(sourceB);
            h.runAtTickTime(10, () -> {
                try {
                    Mob alpha = replacements[0];
                    Mob beta = replacements[1];
                    h.assertTrue(alpha != null && beta != null && !alpha.getUUID().equals(beta.getUUID()),
                            "Distinct replacement actors required");
                    Villager proxyA = GuardProxy.proxyOf(alpha);
                    Villager proxyB = GuardProxy.proxyOf(beta);
                    h.assertTrue(proxyA != null && proxyB != null && !proxyA.getUUID().equals(proxyB.getUUID()),
                            "Near-simultaneous replacements shared or dropped a proxy");
                    h.assertTrue(GuardProxy.guardOf(proxyA) == alpha && GuardProxy.guardOf(proxyB) == beta,
                            "Reverse ownership crossed between same-position replacements");
                    alpha.discard();
                    beta.discard();
                    h.succeed();
                } finally {
                    stop(listener);
                }
            });
        } catch (RuntimeException e) {
            stop(listener);
            throw e;
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void confirmedOrphanRepairPreservesInvisibleMcaVillagerValidBridgedAndUnloadedOwner(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var server = level.getServer();
        var player = FakePlayerFactory.getMinecraft(level);

        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 12; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
        Villager invisibleMca = mcaVillager(h, new BlockPos(3, 1, 5));
        invisibleMca.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                MobEffects.INVISIBILITY, 600, 0, false, false));
        invisibleMca.setInvisible(true);

        Mob validGuard = guard(h);
        Villager validProxy = proxy(h, validGuard);

        // Unloaded-owner proxy inside this arena whose stored partner coordinates lie in an unloaded distant chunk.
        Mob unloadedGuard = guard(h);
        Villager unloadedOwnerProxy = proxy(h, unloadedGuard);
        UUID unloadedActorId = unloadedGuard.getUUID();
        GuardIdentityData data = GuardIdentityStore.get(server);
        GuardIdentityData.Entry unloadedEntry = data.find(unloadedActorId);
        data.noteLocation(unloadedEntry, level.dimension().location().toString(),
                new BlockPos(4800, 64, 4800).asLong());
        unloadedGuard.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);

        // Confirmed orphan proxy whose owner was removed in this loaded arena chunk while the proxy stayed alive.
        Mob missingOwner = EntityType.EVOKER.create(level);
        missingOwner.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 5))));
        missingOwner.setNoAi(true);
        missingOwner.setPersistenceRequired();
        missingOwner.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(missingOwner);
        Villager confirmedOrphan = GuardProxy.create(level, missingOwner);
        h.assertTrue(confirmedOrphan != null, "Expected proxy for orphan setup");
        GuardIdentityData.Entry orphanEntry = data.find(missingOwner.getUUID());
        data.noteLocation(orphanEntry, level.dimension().location().toString(),
                confirmedOrphan.blockPosition().asLong());
        missingOwner.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        // Simulate a server restarted on an older save containing a persisted phantom (no in-memory unload marker),
        // with all 3x3 neighbor chunks around the phantom entity-loaded.
        dev.otectus.mcamobcompat.event.GuardProxyHandler.forgetUnloadedActor(missingOwner.getUUID());
        var orphanChunk = confirmedOrphan.chunkPosition();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setChunkForced(orphanChunk.x + dx, orphanChunk.z + dz, true);
                level.getChunk(orphanChunk.x + dx, orphanChunk.z + dz);
            }
        }

        h.runAtTickTime(5, () -> {
            try {
                h.assertFalse(dev.otectus.mcamobcompat.event.GuardProxyHandler.tryRepairConfirmedOrphan(level, invisibleMca),
                        "Legitimate invisible MCA villager must never be flagged as orphan");
                h.assertFalse(dev.otectus.mcamobcompat.event.GuardProxyHandler.tryRepairConfirmedOrphan(level, validProxy),
                        "Valid bridged proxy must never be retired");
                h.assertFalse(dev.otectus.mcamobcompat.event.GuardProxyHandler.tryRepairConfirmedOrphan(level, unloadedOwnerProxy),
                        "Unloaded-owner proxy must never be deleted");

                var clickOrphan = new PlayerInteractEvent.EntityInteractSpecific(player, InteractionHand.MAIN_HAND,
                        confirmedOrphan, Vec3.ZERO);
                MinecraftForge.EVENT_BUS.post(clickOrphan);
                h.assertTrue(clickOrphan.isCanceled(), "Actorless orphan proxy click was not intercepted");
                if (confirmedOrphan.isAlive()) {
                    h.assertTrue(dev.otectus.mcamobcompat.event.GuardProxyHandler.tryRepairConfirmedOrphan(level, confirmedOrphan),
                            "Confirmed orphan repair returned false with all 3x3 chunks loaded");
                }

                h.assertTrue(invisibleMca.isAlive(), "Legitimate invisible MCA villager was removed");
                h.assertTrue(invisibleMca.isInvisible(), "Legitimate invisible MCA villager lost invisibility");
                h.assertTrue(validGuard.isAlive() && validProxy.isAlive() && GuardProxy.proxyOf(validGuard) == validProxy,
                        "Valid bridged guard/proxy pair was disrupted");
                h.assertTrue(unloadedOwnerProxy.isAlive()
                                && data.findByProxy(unloadedOwnerProxy.getUUID()) != null,
                        "Unloaded-owner proxy or record was deleted");
                h.assertTrue(confirmedOrphan.isRemoved() || !confirmedOrphan.isAlive(),
                        "Confirmed orphan proxy survived repair");
                h.assertTrue(data.findByProxy(confirmedOrphan.getUUID()) == null,
                        "Confirmed orphan store entry remained after repair");
            } finally {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        level.setChunkForced(orphanChunk.x + dx, orphanChunk.z + dz, false);
                    }
                }
                invisibleMca.discard();
                validGuard.discard();
                unloadedOwnerProxy.discard();
                data.remove(data.find(unloadedActorId));
            }
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void nonMirroredEffectsOnProxyAreDeniedAndApiIdentifiesProxies(GameTestHelper h) {
        Mob guard = guard(h);
        Villager guardProxy = proxy(h, guard);
        Mob evoker = EntityType.EVOKER.create(h.getLevel());
        h.assertTrue(evoker != null, "Could not create Evoker");
        evoker.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 5))));
        evoker.setNoAi(true);
        evoker.setPersistenceRequired();
        evoker.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(evoker);
        Villager evokerProxy = GuardProxy.create(h.getLevel(), evoker);
        h.assertTrue(evokerProxy != null, "Expected hostile proxy for Evoker");
        Villager ordinary = mcaVillager(h, new BlockPos(9, 1, 5));
        try {
            h.assertTrue(MobCompatibilityAPI.isProxy(guardProxy) && !MobCompatibilityAPI.isIsolatedProxy(guardProxy),
                    "Guard proxy API flags incorrect");
            h.assertTrue(MobCompatibilityAPI.isProxy(evokerProxy) && MobCompatibilityAPI.isIsolatedProxy(evokerProxy),
                    "Hostile Evoker proxy must report as isolated proxy");
            h.assertTrue(!MobCompatibilityAPI.isProxy(ordinary) && !MobCompatibilityAPI.isIsolatedProxy(ordinary)
                            && !MobCompatibilityAPI.isProxy(guard) && !MobCompatibilityAPI.isProxy(null),
                    "Non-proxy or null must report false for API proxy checks");

            guardProxy.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
            evokerProxy.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
            h.assertFalse(guardProxy.hasEffect(MobEffects.POISON),
                    "Non-mirrored poison effect applied to guard proxy");
            h.assertFalse(evokerProxy.hasEffect(MobEffects.POISON),
                    "Non-mirrored poison effect applied to hostile proxy");
        } finally {
            guard.discard();
            evoker.discard();
            ordinary.discard();
            if (!guardProxy.isRemoved()) {
                guardProxy.discard();
            }
            if (!evokerProxy.isRemoved()) {
                evokerProxy.discard();
            }
        }
        h.succeed();
    }

    /**
     * Hidden MCA proxies must be unpickable so custom projectile raycasts (e.g., TaCZ {@code EntityUtil.PROJECTILE_TARGETS})
     * and vanilla pick queries never select or consume hits on a hidden proxy inside a shooter's prone/crouching box
     * or at a moving target's position, while ordinary MCA villagers and revealed identities remain pickable.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 80)
    public static void hiddenProxyIsNotPickableAndRevealedVillagerIsPickable(GameTestHelper h) {
        h.assertTrue(dev.otectus.mcamobcompat.hook.Hooks.armed(dev.otectus.mcamobcompat.hook.Hooks.LIVING_PROXY_PICKABLE),
                "LivingEntity pickable hook did not arm");
        Mob guard = guard(h);
        Villager proxy = proxy(h, guard);
        Villager ordinary = mcaVillager(h, new BlockPos(9, 1, 5));
        Villager toReveal = mcaVillager(h, new BlockPos(3, 1, 5));
        Mob enlistActor = EntityType.PILLAGER.create(h.getLevel());
        h.assertTrue(enlistActor != null, "Could not create enlist actor");
        try {
            enlistActor.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 5))));
            enlistActor.setNoAi(true);
            enlistActor.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
            h.getLevel().addFreshEntity(enlistActor);
            CompoundTag flags = GuardProxy.civilianFlags(toReveal);
            GuardProxy.hide(toReveal, enlistActor);
            toReveal.addTag(GuardProxy.TAG_PROXY);
            toReveal.getPersistentData().putUUID(GuardProxy.KEY_GUARD, enlistActor.getUUID());
            h.assertTrue(GuardProxy.isProxy(toReveal), "Temporary hidden proxy setup failed");
            h.assertFalse(toReveal.isPickable(), "Revealing control setup: hidden proxy reported isPickable=true");

            h.assertTrue(guard.isPickable(), "Visible guard must stay pickable");
            h.assertTrue(ordinary.isPickable(), "Ordinary MCA villager must stay pickable");
            h.assertFalse(proxy.isPickable(), "Hidden MCA proxy must return isPickable=false");

            // Exact TaCZ EntityUtil.PROJECTILE_TARGETS predicate from inside shooter's prone/crouching box and target box
            guard.setPose(net.minecraft.world.entity.Pose.SWIMMING);
            GuardProxySync.pin(guard, proxy);
            List<Entity> selfBox = h.getLevel().getEntities(guard, guard.getBoundingBox().inflate(0.5D),
                    e -> e != null && e.isPickable() && !e.isSpectator());
            h.assertFalse(selfBox.contains(proxy),
                    "Projectile query from shooter's prone hitbox hit own hidden proxy: " + selfBox);

            List<Entity> targetBox = h.getLevel().getEntities((Entity) null, guard.getBoundingBox().inflate(0.25D),
                    e -> e != null && e.isPickable() && !e.isSpectator());
            h.assertTrue(targetBox.contains(guard) && !targetBox.contains(proxy),
                    "Projectile query at target returned wrong candidates: " + targetBox);

            GuardProxy.reveal(toReveal, flags);
            h.assertFalse(GuardProxy.isProxy(toReveal), "Revealed villager still reported as proxy");
            h.assertTrue(toReveal.isPickable(), "Revealed MCA villager did not regain isPickable=true");
        } finally {
            guard.discard();
            ordinary.discard();
            enlistActor.discard();
            if (!proxy.isRemoved()) {
                proxy.discard();
            }
            if (!toReveal.isRemoved()) {
                toReveal.discard();
            }
        }
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "orphan_safety", timeoutTicks = 80)
    public static void orphanRepairNeverRetiresNonDisposableOrDiscardsLiveActor(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var server = level.getServer();
        var player = FakePlayerFactory.getMinecraft(level);
        GuardIdentityData data = GuardIdentityStore.get(server);

        Mob nonDispActor = EntityType.VINDICATOR.create(level);
        nonDispActor.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 5))));
        nonDispActor.setNoAi(true);
        nonDispActor.setPersistenceRequired();
        nonDispActor.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(nonDispActor);
        Villager nonDispProxy = GuardProxy.create(level, nonDispActor);
        h.assertTrue(nonDispProxy != null, "Expected proxy for non-disposable vindicator");
        McaBinding.modHearts(nonDispProxy, player, 10);
        GuardIdentityData.Entry nonDispEntry = data.find(nonDispActor.getUUID());
        data.noteLocation(nonDispEntry, level.dimension().location().toString(), nonDispProxy.blockPosition().asLong());
        nonDispActor.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        dev.otectus.mcamobcompat.event.GuardProxyHandler.forgetUnloadedActor(nonDispActor.getUUID());

        // Legacy empty-lastDimension disposable proxy must also fail closed (F-08).
        Mob legacyActor = EntityType.PILLAGER.create(level);
        legacyActor.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 5))));
        legacyActor.setNoAi(true);
        legacyActor.setPersistenceRequired();
        legacyActor.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(legacyActor);
        Villager legacyProxy = GuardProxy.create(level, legacyActor);
        h.assertTrue(legacyProxy != null, "Expected proxy for legacy lastDimension test");
        GuardIdentityData.Entry legacyEntry = data.find(legacyActor.getUUID());
        data.noteLocation(legacyEntry, "", 0L);
        legacyActor.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        dev.otectus.mcamobcompat.event.GuardProxyHandler.forgetUnloadedActor(legacyActor.getUUID());

        // Pre-fix 0.4.3 poisoned save: live actor with UNEXPLAINED departure must rehabilitate, NOT discard!
        Mob poisonedLive = EntityType.VINDICATOR.create(level);
        poisonedLive.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 5))));
        poisonedLive.setNoAi(true);
        poisonedLive.setPersistenceRequired();
        poisonedLive.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(poisonedLive);
        Villager poisonedProxy = GuardProxy.create(level, poisonedLive);
        h.assertTrue(poisonedProxy != null, "Expected proxy for poisoned live actor");
        GuardIdentityData.Entry poisonedEntry = data.find(poisonedLive.getUUID());
        data.markDeparted(poisonedEntry, dev.otectus.mcamobcompat.character.DepartureCause.UNEXPLAINED,
                level.getGameTime());

        // Positive control: proven DESPAWN record still discards rollback-stale actor.
        Mob provenStale = EntityType.PILLAGER.create(level);
        provenStale.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 1, 5))));
        provenStale.setNoAi(true);
        provenStale.setPersistenceRequired();
        provenStale.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(provenStale);
        Villager provenProxy = GuardProxy.create(level, provenStale);
        h.assertTrue(provenProxy != null, "Expected proxy for proven stale despawn control");
        GuardIdentityData.Entry provenEntry = data.find(provenStale.getUUID());
        data.markDeparted(provenEntry, dev.otectus.mcamobcompat.character.DepartureCause.DESPAWN,
                level.getGameTime());

        var c = nonDispProxy.chunkPosition();
        List<net.minecraft.world.level.ChunkPos> newlyForced = new ArrayList<>();
        var existingForced = level.getForcedChunks();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                var cp = new net.minecraft.world.level.ChunkPos(c.x + dx, c.z + dz);
                if (!existingForced.contains(cp.toLong())) {
                    level.setChunkForced(cp.x, cp.z, true);
                    newlyForced.add(cp);
                }
                level.getChunk(cp.x, cp.z);
            }
        }
        try {
            h.assertFalse(dev.otectus.mcamobcompat.event.GuardProxyHandler.tryRepairConfirmedOrphan(level, nonDispProxy),
                    "Non-disposable helper must NEVER be retired automatically as phantom");
            h.assertTrue(nonDispProxy.isAlive() && nonDispEntry.state() == dev.otectus.mcamobcompat.character.CharacterState.ACTIVE,
                    "Non-disposable helper or record was mutated");

            h.assertFalse(dev.otectus.mcamobcompat.event.GuardProxyHandler.tryRepairConfirmedOrphan(level, legacyProxy),
                    "Empty lastDimension helper must fail closed (F-08)");
            h.assertTrue(legacyProxy.isAlive(), "Empty lastDimension helper was removed");

            h.assertFalse(dev.otectus.mcamobcompat.character.CharacterDepartures.onStaleActor(poisonedLive),
                    "UNEXPLAINED departure must never discard a living actor");
            h.assertTrue(poisonedLive.isAlive() && !poisonedLive.isRemoved(),
                    "Live actor with UNEXPLAINED departure was discarded");
            h.assertTrue(poisonedEntry.state() != dev.otectus.mcamobcompat.character.CharacterState.DEPARTED,
                    "UNEXPLAINED departure record was not rehabilitated");

            h.assertTrue(dev.otectus.mcamobcompat.character.CharacterDepartures.onStaleActor(provenStale),
                    "Proven DESPAWN stale actor must still be removed");
            h.assertTrue(provenStale.isRemoved(), "Proven DESPAWN stale actor remained alive");
        } finally {
            for (var cp : newlyForced) {
                level.setChunkForced(cp.x, cp.z, false);
            }
            if (!nonDispProxy.isRemoved()) nonDispProxy.discard();
            if (!legacyProxy.isRemoved()) legacyProxy.discard();
            if (!poisonedLive.isRemoved()) poisonedLive.discard();
            if (!poisonedProxy.isRemoved()) poisonedProxy.discard();
            if (!provenStale.isRemoved()) provenStale.discard();
            if (!provenProxy.isRemoved()) provenProxy.discard();
        }
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "orphan_safety", timeoutTicks = 80)
    public static void stalledProxyTickCountStillUpdatesLastPosAndPinsAcrossChunkBorder(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        GuardIdentityData data = GuardIdentityStore.get(level.getServer());
        Mob actor = EntityType.PILLAGER.create(level);
        BlockPos start = h.absolutePos(new BlockPos(2, 1, 2));
        actor.moveTo(Vec3.atBottomCenterOf(start));
        actor.setNoAi(true);
        actor.setPersistenceRequired();
        actor.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        level.addFreshEntity(actor);
        Villager proxy = GuardProxy.create(level, actor);
        h.assertTrue(proxy != null, "Expected proxy for stalled tick cadence test");
        try {
            // Simulate ServerCore stalling proxy.tickCount on a non-multiple of 20 while actor moves across a chunk edge.
            proxy.tickCount = 1;
            actor.tickCount = 20;
            GuardProxySync.tick(level, actor, proxy);
            BlockPos nextChunkPos = start.offset(20, 0, 0);
            actor.moveTo(Vec3.atBottomCenterOf(nextChunkPos));
            GuardProxySync.endOfLevelTick(level);

            h.assertTrue(proxy.chunkPosition().equals(actor.chunkPosition()),
                    "End-of-level-tick failed to re-pin proxy across chunk boundary when proxy tick was skipped");
            GuardIdentityData.Entry entry = data.find(actor.getUUID());
            h.assertTrue(entry != null && BlockPos.of(entry.lastPos()).distManhattan(nextChunkPos) <= 2,
                    "entry.lastPos stalled while proxy.tickCount was frozen: " + (entry == null ? "null" : BlockPos.of(entry.lastPos())));
        } finally {
            if (!actor.isRemoved()) actor.discard();
            if (!proxy.isRemoved()) proxy.discard();
        }
        h.succeed();
    }

    /** MCA's whole family tree, serialised, so a test can prove a rejected spawn left no trace. */
    private static CompoundTag familySnapshot(GameTestHelper h) {
        String root = McaBinding.packageRoot().orElseThrow();
        try {
            Class<?> type = Class.forName(root + ".server.world.data.FamilyTree");
            SavedData tree = (SavedData) type.getMethod("get", ServerLevel.class).invoke(null, h.getLevel());
            return tree.save(new CompoundTag());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
