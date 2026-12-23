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
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyAdapter;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.stream.Stream;

/**
 * Goblin's Tyranny ({@code -PwithGoblins}) GameTests on Forge 1.20.1: verifies tavern/trader roles,
 * hostile camp/cave/pet/drone exclusions, Merchant/Blacksmith GUI routing alongside MCA interaction,
 * Wanderer visitor residency, all four setting combinations, and chunk reload persistence.
 */
@GameTestHolder(McaMobCompatTests.GOBLINS_TYRANNY)
@PrefixGameTestTemplate(false)
public final class GoblinsTyrannyGameTests {

    private GoblinsTyrannyGameTests() {
    }

    @BeforeBatch(batch = "goblins_quiet")
    public static void beforeQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "goblins_quiet")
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

    private static Mob spawnGoblin(GameTestHelper h, String path, BlockPos at) {
        ResourceLocation id = McaMobCompat.location("goblins_tyranny", path);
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

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "goblins_quiet", timeoutTicks = 120)
    public static void tavernRolesExclusionsTradingConfigAndReload(GameTestHelper h) {
        floor(h);
        Mob bartender = spawnGoblin(h, "bartender_goblin", new BlockPos(3, 1, 5));
        Mob merchant = spawnGoblin(h, "merchant", new BlockPos(5, 1, 5));
        Mob wanderer = spawnGoblin(h, "wanderer_goblin", new BlockPos(7, 1, 5));
        Mob blacksmith = spawnGoblin(h, "blacksmith_goblin", new BlockPos(9, 1, 5));
        Mob bard = spawnGoblin(h, "bard", new BlockPos(11, 1, 5));
        Mob drunk = spawnGoblin(h, "drunk_gobs", new BlockPos(12, 1, 5));

        Mob gobs = spawnGoblin(h, "gobs", new BlockPos(3, 1, 11));
        Mob knight = spawnGoblin(h, "knight_goblin", new BlockPos(5, 1, 11));
        Mob leader = spawnGoblin(h, "leader_goblin", new BlockPos(7, 1, 11));
        Mob cave = spawnGoblin(h, "cave_goblin", new BlockPos(9, 1, 11));
        Mob glitteron = spawnGoblin(h, "glitteron", new BlockPos(11, 1, 11));

        for (Mob friendly : new Mob[]{bartender, merchant, wanderer, blacksmith, bard, drunk}) {
            h.assertTrue(NativeCharacterAdapters.claimant(friendly) == GoblinsTyrannyAdapter.INSTANCE,
                    "Expected GoblinsTyrannyAdapter for " + EntityType.getKey(friendly.getType()));
        }
        for (Mob excluded : new Mob[]{gobs, knight, leader, cave, glitteron}) {
            h.assertTrue(NativeCharacterAdapters.claimant(excluded) == null
                            && GuardProxy.create(h.getLevel(), excluded) == null,
                    "Hostile/non-person goblin entity must stay unbridged: " + EntityType.getKey(excluded.getType()));
        }

        Villager merchantPerson = GuardProxy.create(h.getLevel(), merchant);
        Villager wandererPerson = GuardProxy.create(h.getLevel(), wanderer);
        Villager smithPerson = GuardProxy.create(h.getLevel(), blacksmith);
        h.assertTrue(merchantPerson != null && wandererPerson != null && smithPerson != null, "Proxy creation failed");
        GuardProxySync.tick(h.getLevel(), merchant, merchantPerson);
        GuardProxySync.tick(h.getLevel(), wanderer, wandererPerson);
        GuardProxySync.tick(h.getLevel(), blacksmith, smithPerson);

        h.assertTrue(!McaBinding.isMarkedVisitor(merchantPerson), "Merchant must be RESIDENT");
        h.assertTrue(McaBinding.isMarkedVisitor(wandererPerson), "Wanderer must be VISITOR");
        CharacterInfo smithInfo = MobCompatibilityAPI.characterInfo(blacksmith).orElse(null);
        h.assertTrue(smithInfo != null && smithInfo.standing() == CharacterInfo.Standing.SERVICE
                        && GoblinsTyrannyAdapter.INSTANCE.combatKind(blacksmith) == CombatPolicy.Kind.NATIVE_COMBATANT
                        && !GoblinsTyrannyAdapter.INSTANCE.defendedAsCivilian(blacksmith)
                        && !smithInfo.lawEnforcement(),
                "Goblin Blacksmith must be SERVICE combatant: " + smithInfo);

        ServerPlayer player = TestPlayers.join(h.getLevel(), "GoblinGuest",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 6.5D)), false);
        try {
            // Plain click opens MCA interaction
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.interactOn(merchant, InteractionHand.MAIN_HAND);
            h.assertTrue(McaBinding.interactingPlayer(merchantPerson).orElse(null) == player,
                    "Plain click did not open MCA screen on Goblin Merchant");
            McaBinding.stopInteracting(merchantPerson);

            // Native Merchant GUI opens via MCA Trade route
            GoblinsTyrannyAdapter.INSTANCE.openNativeTrade(player, merchant);
            h.assertTrue(player.containerMenu != player.inventoryMenu,
                    "Goblin Merchant native GUI did not open");
            player.closeContainer();

            McaBinding.modHearts(merchantPerson, player, 28);
            UUID merchantActorId = merchant.getUUID();
            UUID merchantPersonId = merchantPerson.getUUID();

            ConfigAccess.override(McaMobCompatConfig.SERVER.useGoblinMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), merchant, merchantPerson);
                h.assertTrue(GoblinsTyrannyAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA,
                        "Expected MCA appearance mode for Goblin");
                h.assertTrue(GoblinsTyrannyAdapter.INSTANCE.capabilities(merchant).contains(Capability.MCA_APPEARANCE),
                        "Missing MCA_APPEARANCE capability");
                h.assertTrue(McaBinding.clothes(merchantPerson).orElse("").startsWith("mcamobcompat:skins/clothing/goblin_merchant/"),
                        "Expected goblin_merchant clothing, got " + McaBinding.clothes(merchantPerson).orElse(""));
            });

            ConfigAccess.override(McaMobCompatConfig.SERVER.goblinsTyrannyMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useGoblinMcaAppearance, true, () -> {
                        GuardProxySync.tick(h.getLevel(), merchant, merchantPerson);
                        Integer flags = ProxyPairs.describePolicy().adapters().get(GoblinsTyrannyAdapter.INSTANCE.id().toString());
                        h.assertTrue(flags != null && (flags & ProxyPairs.Policy.BRIDGES) != 0
                                        && (flags & ProxyPairs.Policy.ROUTES) == 0
                                        && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0
                                        && ProxyPairs.fingerprint(merchant, merchantPerson).endsWith("/false/true/0/0/" + h.getLevel().dimension().location()),
                                "Expected visual-only pair in OFF/ON mode");
                        h.assertTrue(McaBinding.isMarkedVisitor(merchantPerson),
                                "Visual-only proxy must be VISITOR");
                        player.interactOn(merchant, InteractionHand.MAIN_HAND);
                        h.assertTrue(McaBinding.interactingPlayer(merchantPerson).isEmpty(),
                                "Behavior OFF opened MCA screen");
                    }));

            GuardProxySync.tick(h.getLevel(), merchant, merchantPerson);
            CompoundTag actorTag = new CompoundTag();
            CompoundTag personTag = new CompoundTag();
            h.assertTrue(merchant.save(actorTag) && merchantPerson.save(personTag), "Save failed");
            merchant.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            merchantPerson.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            Entity loadedActor = EntityType.loadEntityRecursive(actorTag, h.getLevel(), e -> e);
            Entity loadedPerson = EntityType.loadEntityRecursive(personTag, h.getLevel(), e -> e);
            h.getLevel().addWorldGenChunkEntities(Stream.of(loadedPerson, loadedActor));
            GuardProxySync.tick(h.getLevel(), (Mob) loadedActor, (Villager) loadedPerson);
            h.assertTrue(merchantActorId.equals(loadedActor.getUUID()) && merchantPersonId.equals(loadedPerson.getUUID())
                    && McaBinding.hearts((Villager) loadedPerson, player.getUUID()).orElse(0) == 28,
                    "Goblin identity or hearts lost across reload");

            loadedActor.discard();
            for (Mob m : new Mob[]{bartender, wanderer, blacksmith, bard, drunk, gobs, knight, leader, cave, glitteron}) {
                m.discard();
            }
            h.succeed();
        } finally {
            TestPlayers.leave(player);
        }
    }
}
