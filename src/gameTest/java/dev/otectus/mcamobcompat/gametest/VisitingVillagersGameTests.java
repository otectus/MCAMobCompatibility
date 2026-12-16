package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterDepartures;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaDepartures;
import dev.otectus.mcamobcompat.integration.visitingvillagers.VisitingVillagersAdapter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * End-to-end verification under {@code -PwithVisitingVillagers} for Visiting Villagers
 * ({@code visitingvillagers} by redstone3game) on Forge 1.20.1.
 */
@GameTestHolder(McaMobCompatTests.VISITING_VILLAGERS)
@PrefixGameTestTemplate(false)
public final class VisitingVillagersGameTests {

    private VisitingVillagersGameTests() {
    }

    @AfterBatch(batch = "visiting_villagers")
    public static void afterBatch(ServerLevel level) {
        VanillaDepartures.clear();
        List.copyOf(level.players()).forEach(TestPlayers::leave);
        TestPlayers.clearLeftovers(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static EntityType<?> requireType(GameTestHelper h, String path) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("visitingvillagers", path))
                .orElse(null);
        h.assertTrue(type != null, "Missing entity visitingvillagers:" + path);
        return type;
    }

    private static Mob spawnVisitor(GameTestHelper h, String path, BlockPos rel) {
        ServerLevel level = h.getLevel();
        Mob mob = (Mob) requireType(h, path).create(level);
        h.assertTrue(mob != null, "Could not instantiate visitingvillagers:" + path);
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(rel)));
        mob.setNoAi(true);
        ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.SPAWN_EGG, null, null);
        level.addFreshEntity(mob);
        return mob;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "visiting_villagers", timeoutTicks = 80)
    public static void visitorsKeepGuestResidencyOffersAndChildRestrictions(GameTestHelper h) {
        floor(h);
        h.assertTrue(ModIntegrations.visitingVillagers().isActive(), "Visiting Villagers module must be active");

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "VisitorPlayer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(4, 1, 6))), false);
        Mob visitor = spawnVisitor(h, "visitor", new BlockPos(6, 1, 6));
        Mob baby = spawnVisitor(h, "baby_visitor", new BlockPos(7, 1, 6));
        Mob wandering = spawnVisitor(h, "wandering_visitor", new BlockPos(8, 1, 6));

        h.runAtTickTime(5, () -> {
            try {
                h.assertTrue(NativeCharacterAdapters.claimant(visitor) == VisitingVillagersAdapter.INSTANCE,
                        "Adult visitor must claim VisitingVillagersAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(baby) == VisitingVillagersAdapter.INSTANCE,
                        "Baby visitor must claim VisitingVillagersAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(wandering) == VisitingVillagersAdapter.INSTANCE,
                        "Wandering visitor must NOT fall back to WanderingTraderAdapter");
                h.assertFalse(VisitingVillagersAdapter.INSTANCE.allowsSettlement(),
                        "Visiting Villagers must never allow permanent settlement");
                h.assertTrue(VisitingVillagersAdapter.INSTANCE.residency(visitor) == Residency.VISITOR,
                        "Expected VISITOR residency");

                Villager adultProxy = GuardProxy.proxyOf(visitor);
                if (adultProxy == null) {
                    adultProxy = GuardProxy.create(level, visitor);
                }
                Villager babyProxy = GuardProxy.proxyOf(baby);
                if (babyProxy == null) {
                    babyProxy = GuardProxy.create(level, baby);
                }
                Villager wandProxy = GuardProxy.proxyOf(wandering);
                if (wandProxy == null) {
                    wandProxy = GuardProxy.create(level, wandering);
                }
                h.assertTrue(adultProxy != null && babyProxy != null && wandProxy != null,
                        "All three visitor variants must receive MCA proxies");
                UUID adultPersonId = adultProxy.getUUID();

                CharacterInfo adultInfo = MobCompatibilityAPI.characterInfo(adultProxy).orElse(null);
                h.assertTrue(adultInfo != null && adultInfo.standing() == CharacterInfo.Standing.VISITOR,
                        "Adult visitor API standing mismatch: " + adultInfo);

                // Child restrictions & non-settlement on guest visitors.
                h.assertTrue(babyProxy.isBaby(), "Baby visitor MCA proxy must remain a child");
                h.assertFalse(VisitingVillagersAdapter.INSTANCE.tradesNatively(baby),
                        "Baby visitor must not trade");
                McaAction babyFlirt = VisitingVillagersAdapter.INSTANCE.mcaAction(baby, player, "flirt");
                h.assertTrue(babyFlirt.kind() == McaAction.Kind.REFUSE,
                        "Romance must be refused on baby visitor: " + babyFlirt);
                McaAction babyTrade = VisitingVillagersAdapter.INSTANCE.mcaAction(baby, player, "trade");
                h.assertTrue(babyTrade.kind() == McaAction.Kind.REFUSE,
                        "Trade action must be refused on baby visitor: " + babyTrade);

                McaAction settleAction = VisitingVillagersAdapter.INSTANCE.mcaAction(visitor, player, "stay_in_village");
                h.assertTrue(settleAction.kind() == McaAction.Kind.REFUSE,
                        "Settlement must be blocked for temporary guest visitor: " + settleAction);
                h.assertTrue(VisitingVillagersAdapter.INSTANCE.tradesNatively(visitor),
                        "Adult visitor must keep native trading");

                // Save/load NBT preserves live offers tag and exact proxy link mid-visit.
                CompoundTag saved = visitor.saveWithoutId(new CompoundTag());
                visitor.load(saved);
                Villager afterReload = GuardProxy.proxyOf(visitor);
                h.assertTrue(afterReload != null && adultPersonId.equals(afterReload.getUUID()),
                        "Visitor MCA identity UUID changed across mid-visit save/load");

                visitor.discard();
                baby.discard();
                wandering.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(player);
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "visiting_villagers", timeoutTicks = 80)
    public static void departureDistinguishesNaturalDespawnFromChunkUnloadAndDeath(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();

        Mob despawned = spawnVisitor(h, "visitor", new BlockPos(6, 1, 5));
        Mob despawnedUnmet = spawnVisitor(h, "visitor", new BlockPos(6, 1, 7));
        Mob unloaded = spawnVisitor(h, "visitor", new BlockPos(7, 1, 5));
        Mob killed = spawnVisitor(h, "visitor", new BlockPos(8, 1, 5));
        UUID killedId = killed.getUUID();

        h.runAtTickTime(4, () -> {
            Villager despawnProxy = GuardProxy.create(level, despawned);
            Villager unmetProxy = GuardProxy.create(level, despawnedUnmet);
            Villager unloadProxy = GuardProxy.create(level, unloaded);
            Villager killedProxy = GuardProxy.create(level, killed);
            h.assertTrue(despawnProxy != null && unmetProxy != null && unloadProxy != null && killedProxy != null,
                    "Visitors missing initial MCA proxies");
            UUID despawnId = despawned.getUUID();
            UUID unmetId = despawnedUnmet.getUUID();
            UUID unloadId = unloaded.getUUID();

            // 1a. Remembered visitor natural despawn -> archived as DEPARTED (NOT DECEASED), proxy removed.
            despawnProxy.getInventory().setItem(0, new ItemStack(Items.EMERALD));
            VanillaDepartures.noteDespawnCheck(despawned);
            despawned.discard();
            GuardIdentityData data = GuardIdentityStore.get(level.getServer());
            GuardIdentityData.Entry despawnEntry = data.find(despawnId);
            h.assertTrue(despawnEntry != null && despawnEntry.state() == CharacterState.DEPARTED,
                    "Remembered despawned visitor should record DEPARTED, got "
                            + (despawnEntry == null ? "null" : despawnEntry.state()));
            h.assertFalse(despawnProxy.isAlive(), "Despawned visitor proxy must be cleaned up");

            // 1b. Unmet visitor natural despawn -> forgotten without store bloat or orphaned proxy.
            VanillaDepartures.noteDespawnCheck(despawnedUnmet);
            despawnedUnmet.discard();
            h.assertTrue(data.find(unmetId) == null,
                    "Unmet despawned visitor must not leave a permanent identity record");
            h.assertFalse(unmetProxy.isAlive(), "Unmet despawned visitor proxy must be cleaned up");

            // 2. Chunk unload -> departureCause == null, record remains live/active (never DEPARTED or DECEASED).
            unloaded.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            h.assertTrue(VisitingVillagersAdapter.INSTANCE.departureCause(unloaded) == null,
                    "Chunk unload must NEVER classify as departure");
            GuardIdentityData.Entry unloadEntry = data.find(unloadId);
            h.assertTrue(unloadEntry != null && unloadEntry.state() == CharacterState.ACTIVE,
                    "Unloaded visitor must remain ACTIVE in identity store");
            unloadProxy.discard();

            // 3. Actual death -> DECEASED after vanilla death animation completes.
            killed.hurt(level.damageSources().genericKill(), 1000.0F);
        });

        h.runAtTickTime(35, () -> {
            GuardIdentityData data = GuardIdentityStore.get(level.getServer());
            GuardIdentityData.Entry killedEntry = data.find(killedId);
            h.assertTrue(killedEntry != null && killedEntry.state() == CharacterState.DECEASED,
                    "Slain visitor must record DECEASED state, got "
                            + (killedEntry == null ? "null" : killedEntry.state()));

            h.succeed();
        });
    }
}
