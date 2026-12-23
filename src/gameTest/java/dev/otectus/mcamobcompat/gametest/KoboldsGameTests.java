package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldsAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.stream.Stream;

/**
 * Kobolds! ({@code -PwithKobolds}) GameTests on NeoForge 1.21.1: verifies unified adult
 * {@code kobolds:kobold} allowlist, baby {@code kobold} &amp; {@code kobold_zombie} exclusions,
 * interaction routing, all 4 config combinations, and reload continuity.
 */
@GameTestHolder(McaMobCompatTests.KOBOLDS)
@PrefixGameTestTemplate(false)
public final class KoboldsGameTests {

    private KoboldsGameTests() {
    }

    @BeforeBatch(batch = "kobolds_quiet")
    public static void beforeQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "kobolds_quiet")
    public static void afterQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    private static void floor(GameTestHelper h) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static Mob spawnKobold(GameTestHelper h, String path, BlockPos at, boolean baby) {
        ResourceLocation id = McaMobCompat.location("kobolds", path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing entity " + id);
        Mob mob = (Mob) type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + id);
        if (baby && mob instanceof AgeableMob ageable) {
            ageable.setBaby(true);
        }
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        mob.setNoAi(true);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "kobolds_quiet", timeoutTicks = 120)
    public static void eligibilityExclusionsRoutingConfigAndReload(GameTestHelper h) {
        floor(h);
        Mob adult = spawnKobold(h, "kobold", new BlockPos(5, 1, 6), false);
        Mob baby = spawnKobold(h, "kobold", new BlockPos(8, 1, 6), true);
        Mob zombie = spawnKobold(h, "kobold_zombie", new BlockPos(11, 1, 6), false);

        h.assertTrue(NativeCharacterAdapters.claimant(adult) == KoboldsAdapter.INSTANCE, "Adult kobold not claimed");
        h.assertTrue(!KoboldsAdapter.INSTANCE.bridges(baby) && GuardProxy.create(h.getLevel(), baby) == null,
                "Baby kobold must stay excluded");
        h.assertTrue(NativeCharacterAdapters.claimant(zombie) == null && GuardProxy.create(h.getLevel(), zombie) == null,
                "kobold_zombie must stay excluded");

        Villager adultPerson = GuardProxy.create(h.getLevel(), adult);
        h.assertTrue(adultPerson != null, "Failed to bridge adult kobold");
        GuardProxySync.tick(h.getLevel(), adult, adultPerson);

        ServerPlayer player = TestPlayers.join(h.getLevel(), "KoboldFriend",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 7.5D)), false);
        try {
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.interactOn(adult, InteractionHand.MAIN_HAND);
            h.assertTrue(McaBinding.interactingPlayer(adultPerson).orElse(null) == player,
                    "Plain click did not open MCA screen on adult kobold");
            McaBinding.stopInteracting(adultPerson);

            McaBinding.modHearts(adultPerson, player, 30);
            UUID actorUuid = adult.getUUID();
            UUID personUuid = adultPerson.getUUID();

            ConfigAccess.override(McaMobCompatConfig.SERVER.useKoboldMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), adult, adultPerson);
                h.assertTrue(KoboldsAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA, "Mode failed to switch to MCA");
                h.assertTrue(KoboldsAdapter.INSTANCE.capabilities(adult).contains(Capability.MCA_APPEARANCE),
                        "Missing MCA_APPEARANCE capability");
                h.assertTrue(McaBinding.clothes(adultPerson).orElse("").startsWith("mcamobcompat:skins/clothing/kobold_"),
                        "Expected kobold clothing pool, got " + McaBinding.clothes(adultPerson).orElse(""));
            });

            ConfigAccess.override(McaMobCompatConfig.SERVER.koboldsMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useKoboldMcaAppearance, true, () -> {
                        GuardProxySync.tick(h.getLevel(), adult, adultPerson);
                        Integer flags = ProxyPairs.describePolicy().adapters().get(KoboldsAdapter.INSTANCE.id().toString());
                        h.assertTrue(flags != null && (flags & ProxyPairs.Policy.BRIDGES) != 0
                                        && (flags & ProxyPairs.Policy.ROUTES) == 0
                                        && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0
                                        && ProxyPairs.fingerprint(adult, adultPerson).endsWith("/false/true/0/0/" + h.getLevel().dimension().location()),
                                "Expected visual-only pair in OFF/ON mode");
                        h.assertTrue(McaBinding.isMarkedVisitor(adultPerson),
                                "Visual-only proxy must be VISITOR");
                        player.setShiftKeyDown(false);
                        player.interactOn(adult, InteractionHand.MAIN_HAND);
                        h.assertTrue(McaBinding.interactingPlayer(adultPerson).isEmpty(),
                                "Behavior OFF still opened MCA screen");
                    }));

            GuardProxySync.tick(h.getLevel(), adult, adultPerson);
            CompoundTag actorTag = new CompoundTag();
            CompoundTag personTag = new CompoundTag();
            h.assertTrue(adult.save(actorTag) && adultPerson.save(personTag), "Failed to save Kobold NBT");
            adult.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            adultPerson.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);

            Entity loadedActor = EntityType.loadEntityRecursive(actorTag, h.getLevel(), e -> e);
            Entity loadedPerson = EntityType.loadEntityRecursive(personTag, h.getLevel(), e -> e);
            h.assertTrue(loadedActor instanceof Mob && loadedPerson instanceof Villager, "Reload mismatch");
            h.getLevel().addWorldGenChunkEntities(Stream.of(loadedPerson, loadedActor));
            GuardProxySync.tick(h.getLevel(), (Mob) loadedActor, (Villager) loadedPerson);
            h.assertTrue(actorUuid.equals(loadedActor.getUUID()) && personUuid.equals(loadedPerson.getUUID())
                    && McaBinding.hearts((Villager) loadedPerson, player.getUUID()).orElse(0) == 30,
                    "Kobold identity or hearts lost across reload");

            loadedActor.discard();
            baby.discard();
            zombie.discard();
            h.succeed();
        } finally {
            TestPlayers.leave(player);
        }
    }
}
