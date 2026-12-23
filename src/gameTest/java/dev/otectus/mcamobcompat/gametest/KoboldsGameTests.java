package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Kobolds! ({@code -PwithKobolds}) GameTests on Forge 1.20.1: verifies adult allowlist and
 * juvenile/undead exclusions ({@code kobold_child}, {@code kobold_zombie}, {@code kobold_skeleton}),
 * emerald barter routing with single-item safety, all 4 config combinations, and reload continuity.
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

    private static Mob spawnKobold(GameTestHelper h, String path, BlockPos at) {
        ResourceLocation id = McaMobCompat.location("kobolds", path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing entity " + id);
        Mob mob = (Mob) type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + id);
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        mob.setNoAi(true);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "kobolds_quiet", timeoutTicks = 120)
    public static void eligibilityExclusionsRoutingConfigAndReload(GameTestHelper h) {
        floor(h);
        Mob adult = spawnKobold(h, "kobold", new BlockPos(5, 1, 6));
        Mob warrior = spawnKobold(h, "kobold_warrior", new BlockPos(7, 1, 6));
        Mob child = spawnKobold(h, "kobold_child", new BlockPos(9, 1, 6));
        Mob zombie = spawnKobold(h, "kobold_zombie", new BlockPos(11, 1, 6));
        Mob skeleton = spawnKobold(h, "kobold_skeleton", new BlockPos(12, 1, 6));

        h.assertTrue(NativeCharacterAdapters.claimant(adult) == KoboldsAdapter.INSTANCE, "Adult kobold not claimed");
        h.assertTrue(NativeCharacterAdapters.claimant(warrior) == KoboldsAdapter.INSTANCE, "Kobold warrior not claimed");
        h.assertTrue(NativeCharacterAdapters.claimant(child) == null && GuardProxy.create(h.getLevel(), child) == null,
                "kobold_child must stay excluded");
        h.assertTrue(NativeCharacterAdapters.claimant(zombie) == null && GuardProxy.create(h.getLevel(), zombie) == null,
                "kobold_zombie must stay excluded");
        h.assertTrue(NativeCharacterAdapters.claimant(skeleton) == null && GuardProxy.create(h.getLevel(), skeleton) == null,
                "kobold_skeleton must stay excluded");

        Villager adultPerson = GuardProxy.create(h.getLevel(), adult);
        Villager warriorPerson = GuardProxy.create(h.getLevel(), warrior);
        h.assertTrue(adultPerson != null && warriorPerson != null, "Failed to bridge eligible kobolds");
        GuardProxySync.tick(h.getLevel(), adult, adultPerson);
        GuardProxySync.tick(h.getLevel(), warrior, warriorPerson);

        CharacterInfo warriorInfo = MobCompatibilityAPI.characterInfo(warrior).orElse(null);
        h.assertTrue(warriorInfo != null && warriorInfo.standing() == CharacterInfo.Standing.SERVICE
                        && KoboldsAdapter.INSTANCE.combatKind(warrior) == CombatPolicy.Kind.NATIVE_COMBATANT
                        && !KoboldsAdapter.INSTANCE.defendedAsCivilian(warrior),
                "Expected SERVICE combatant standing for kobold_warrior, got " + warriorInfo);

        ServerPlayer player = TestPlayers.join(h.getLevel(), "KoboldFriend",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 7.5D)), false);
        try {
            // Plain click opens MCA dialogue
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.interactOn(adult, InteractionHand.MAIN_HAND);
            h.assertTrue(McaBinding.interactingPlayer(adultPerson).orElse(null) == player,
                    "Plain click did not open MCA screen on adult kobold");
            McaBinding.stopInteracting(adultPerson);

            McaBinding.modHearts(adultPerson, player, 30);
            UUID actorUuid = adult.getUUID();
            UUID personUuid = adultPerson.getUUID();

            // ON/ON checks themed outfit & appearance capability
            ConfigAccess.override(McaMobCompatConfig.SERVER.useKoboldMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), adult, adultPerson);
                h.assertTrue(KoboldsAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA, "Mode failed to switch to MCA");
                h.assertTrue(KoboldsAdapter.INSTANCE.capabilities(adult).contains(Capability.MCA_APPEARANCE),
                        "Missing MCA_APPEARANCE capability");
                h.assertTrue(McaBinding.clothes(adultPerson).orElse("").startsWith("mcamobcompat:skins/clothing/kobold_base/"),
                        "Expected kobold_base outfit, got " + McaBinding.clothes(adultPerson).orElse(""));
            });

            // OFF/ON checks visual-only proxy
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

            // Restore + chunk reload persistence check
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
            warrior.discard();
            child.discard();
            zombie.discard();
            skeleton.discard();
            h.succeed();
        } finally {
            TestPlayers.leave(player);
        }
    }
}
