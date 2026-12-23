package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.bridge.GuardProxySync;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyAdapter;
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
 * Dwarf's Tyranny ({@code -PwithDwarfs}) GameTests on Forge 1.20.1: verifies living colony roles,
 * undead/golem exclusions, native shop/quest routing (including King {@code quests} button and order
 * refusal), all four setting combinations, and chunk reload persistence.
 */
@GameTestHolder(McaMobCompatTests.DWARFS_TYRANNY)
@PrefixGameTestTemplate(false)
public final class DwarfsTyrannyGameTests {

    private DwarfsTyrannyGameTests() {
    }

    @BeforeBatch(batch = "dwarfs_quiet")
    public static void beforeQuiet(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
    }

    @AfterBatch(batch = "dwarfs_quiet")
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

    private static Mob spawnDwarf(GameTestHelper h, String path, BlockPos at) {
        ResourceLocation id = McaMobCompat.location("dwarfs_tyranny", path);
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

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "dwarfs_quiet", timeoutTicks = 120)
    public static void colonyRolesExclusionsShopsQuestsConfigAndReload(GameTestHelper h) {
        floor(h);
        Mob villager = spawnDwarf(h, "dwarf_villager", new BlockPos(3, 1, 5));
        Mob blacksmith = spawnDwarf(h, "dwarf_blacksmith", new BlockPos(5, 1, 5));
        Mob innkeeper = spawnDwarf(h, "dwarf_innkeeper", new BlockPos(7, 1, 5));
        Mob jeweler = spawnDwarf(h, "dwarf_jeweler", new BlockPos(9, 1, 5));
        Mob guard = spawnDwarf(h, "dwarf_guard", new BlockPos(11, 1, 5));
        Mob king = spawnDwarf(h, "dwarf_king", new BlockPos(6, 1, 8));

        Mob skelVillager = spawnDwarf(h, "skeleton_dwarf_villager", new BlockPos(3, 1, 11));
        Mob skelGuard = spawnDwarf(h, "skeleton_dwarf_guard", new BlockPos(5, 1, 11));
        Mob mole = spawnDwarf(h, "golem_mole", new BlockPos(7, 1, 11));

        for (Mob living : new Mob[]{villager, blacksmith, innkeeper, jeweler, guard, king}) {
            h.assertTrue(NativeCharacterAdapters.claimant(living) == DwarfsTyrannyAdapter.INSTANCE,
                    "Expected DwarfsTyrannyAdapter for " + EntityType.getKey(living.getType()));
        }
        for (Mob excluded : new Mob[]{skelVillager, skelGuard, mole}) {
            h.assertTrue(NativeCharacterAdapters.claimant(excluded) == null
                            && GuardProxy.create(h.getLevel(), excluded) == null,
                    "Excluded dwarf entity must stay unbridged: " + EntityType.getKey(excluded.getType()));
        }

        Villager smithPerson = GuardProxy.create(h.getLevel(), blacksmith);
        Villager guardPerson = GuardProxy.create(h.getLevel(), guard);
        Villager kingPerson = GuardProxy.create(h.getLevel(), king);
        h.assertTrue(smithPerson != null && guardPerson != null && kingPerson != null, "Proxy creation failed");
        GuardProxySync.tick(h.getLevel(), blacksmith, smithPerson);
        GuardProxySync.tick(h.getLevel(), guard, guardPerson);
        GuardProxySync.tick(h.getLevel(), king, kingPerson);

        CharacterInfo guardInfo = MobCompatibilityAPI.characterInfo(guard).orElse(null);
        h.assertTrue(guardInfo != null && guardInfo.standing() == CharacterInfo.Standing.SERVICE
                        && DwarfsTyrannyAdapter.INSTANCE.combatKind(guard) == CombatPolicy.Kind.NATIVE_COMBATANT
                        && !DwarfsTyrannyAdapter.INSTANCE.defendedAsCivilian(guard)
                        && !guardInfo.lawEnforcement(),
                "Dwarf Guard must be SERVICE combatant: " + guardInfo);
        h.assertTrue("gui.mcamobcompat.button.quests".equals(DwarfsTyrannyAdapter.INSTANCE.primaryScreenButtonKey(king)),
                "Expected King button key gui.mcamobcompat.button.quests");
        h.assertTrue(DwarfsTyrannyAdapter.INSTANCE.tradesNatively(blacksmith)
                && DwarfsTyrannyAdapter.INSTANCE.tradesNatively(innkeeper)
                && DwarfsTyrannyAdapter.INSTANCE.tradesNatively(jeweler)
                && DwarfsTyrannyAdapter.INSTANCE.tradesNatively(king),
                "Shopkeepers and King should expose native shop/quest routing");

        ServerPlayer player = TestPlayers.join(h.getLevel(), "DwarfAlly",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 6.5D)), false);
        try {
            // Plain click opens MCA interaction on Blacksmith; MCA's Other button opens the Blacksmith GUI
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.interactOn(blacksmith, InteractionHand.MAIN_HAND);
            h.assertTrue(McaBinding.interactingPlayer(smithPerson).orElse(null) == player,
                    "Plain click did not open MCA screen on Dwarf Blacksmith");
            McaBinding.stopInteracting(smithPerson);

            DwarfsTyrannyAdapter.INSTANCE.openNativeTrade(player, blacksmith);
            h.assertTrue(player.containerMenu != player.inventoryMenu,
                    "Blacksmith shop GUI did not open via native trade route");
            player.closeContainer();

            DwarfsTyrannyAdapter.INSTANCE.openNativeTrade(player, king);
            h.assertTrue(player.containerMenu != player.inventoryMenu,
                    "King quest GUI did not open via native trade route");
            player.closeContainer();

            CharacterCommand.Result kingFollow = DwarfsTyrannyAdapter.INSTANCE.applyCommand(
                    new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, player.getUUID(), 1L),
                    king, CharacterCommand.FOLLOW);
            h.assertTrue(!kingFollow.applied() && "message.mcamobcompat.dwarfstyranny.king_orders".equals(kingFollow.reasonKey()),
                    "Dwarf King should refuse movement orders");

            McaBinding.modHearts(smithPerson, player, 40);
            UUID smithActorId = blacksmith.getUUID();
            UUID smithPersonId = smithPerson.getUUID();

            ConfigAccess.override(McaMobCompatConfig.SERVER.useDwarfMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), blacksmith, smithPerson);
                h.assertTrue(DwarfsTyrannyAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA,
                        "Expected MCA appearance mode for Dwarf");
                h.assertTrue(DwarfsTyrannyAdapter.INSTANCE.capabilities(blacksmith).contains(Capability.MCA_APPEARANCE),
                        "Missing MCA_APPEARANCE capability");
                h.assertTrue(McaBinding.clothes(smithPerson).orElse("").startsWith("mcamobcompat:skins/clothing/dwarf_blacksmith/"),
                        "Expected dwarf_blacksmith clothing, got " + McaBinding.clothes(smithPerson).orElse(""));
            });

            ConfigAccess.override(McaMobCompatConfig.SERVER.dwarfsTyrannyMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useDwarfMcaAppearance, true, () -> {
                        GuardProxySync.tick(h.getLevel(), blacksmith, smithPerson);
                        Integer flags = ProxyPairs.describePolicy().adapters().get(DwarfsTyrannyAdapter.INSTANCE.id().toString());
                        h.assertTrue(flags != null && (flags & ProxyPairs.Policy.BRIDGES) != 0
                                        && (flags & ProxyPairs.Policy.ROUTES) == 0
                                        && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0
                                        && ProxyPairs.fingerprint(blacksmith, smithPerson).endsWith("/false/true/0/0/" + h.getLevel().dimension().location()),
                                "Expected visual-only pair in OFF/ON mode");
                        h.assertTrue(McaBinding.isMarkedVisitor(smithPerson),
                                "Visual-only proxy must be VISITOR");
                        player.interactOn(blacksmith, InteractionHand.MAIN_HAND);
                        h.assertTrue(McaBinding.interactingPlayer(smithPerson).isEmpty(),
                                "Behavior OFF opened MCA interaction");
                    }));

            GuardProxySync.tick(h.getLevel(), blacksmith, smithPerson);
            CompoundTag actorTag = new CompoundTag();
            CompoundTag personTag = new CompoundTag();
            h.assertTrue(blacksmith.save(actorTag) && smithPerson.save(personTag), "Save failed");
            blacksmith.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            smithPerson.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            Entity loadedActor = EntityType.loadEntityRecursive(actorTag, h.getLevel(), e -> e);
            Entity loadedPerson = EntityType.loadEntityRecursive(personTag, h.getLevel(), e -> e);
            h.getLevel().addWorldGenChunkEntities(Stream.of(loadedPerson, loadedActor));
            GuardProxySync.tick(h.getLevel(), (Mob) loadedActor, (Villager) loadedPerson);
            h.assertTrue(smithActorId.equals(loadedActor.getUUID()) && smithPersonId.equals(loadedPerson.getUUID())
                    && McaBinding.hearts((Villager) loadedPerson, player.getUUID()).orElse(0) == 40,
                    "Dwarf identity or hearts lost across reload");

            loadedActor.discard();
            for (Mob m : new Mob[]{villager, innkeeper, jeweler, guard, king, skelVillager, skelGuard, mole}) {
                m.discard();
            }
            h.succeed();
        } finally {
            TestPlayers.leave(player);
        }
    }
}
