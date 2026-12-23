package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.api.MobRole;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.destiny.SettlementStartCoordinator;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter;
import dev.otectus.mcamobcompat.integration.tensura.TensuraBinding;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

/**
 * End-to-end GameTests for Tensura: Reincarnated 2.0.1.5 on NeoForge 1.21.1 ({@code -PwithTensura}).
 */
@GameTestHolder(McaMobCompatTests.TENSURA)
@PrefixGameTestTemplate(false)
public final class TensuraGameTests {

    private TensuraGameTests() {
    }

    @AfterBatch(batch = "tensura")
    public static void afterBatch(ServerLevel level) {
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
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("tensura", path))
                .orElse(null);
        h.assertTrue(type != null, "Missing Tensura entity type tensura:" + path);
        return type;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "tensura", timeoutTicks = 80)
    public static void tensuraDwarfMerchantReputationNamingExclusionsAndAnimals(GameTestHelper h) throws Exception {
        floor(h);
        h.assertTrue(ModIntegrations.tensura().isActive(), "Tensura module must be active");
        h.assertTrue(TensuraBinding.isAvailable(), "Tensura binding failed: " + TensuraBinding.problem());

        ServerLevel level = h.getLevel();
        ServerPlayer player = TestPlayers.join(level, "TensuraTester",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 6))), false);

        Mob dwarf = (Mob) requireType(h, "dwarf").create(level);
        Mob babyDwarf = (Mob) requireType(h, "dwarf").create(level);
        Mob boss = (Mob) requireType(h, "gazel_dwargo").create(level);
        Mob clone = (Mob) requireType(h, "clone").create(level);
        Mob mount = (Mob) requireType(h, "direwolf").create(level);
        Mob livestock = (Mob) requireType(h, "cattledeer").create(level);
        Mob pet = (Mob) requireType(h, "winged_cat").create(level);
        h.assertTrue(dwarf != null && babyDwarf != null && boss != null && clone != null
                && mount != null && livestock != null && pet != null, "Could not spawn Tensura test entities");

        if (babyDwarf instanceof AgeableMob ageable) {
            ageable.setBaby(true);
        }
        dwarf.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 6))));
        babyDwarf.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(6, 1, 6))));
        boss.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(7, 1, 6))));
        clone.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(8, 1, 6))));
        mount.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 6))));
        livestock.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 1, 6))));
        pet.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(11, 1, 6))));
        for (Mob m : List.of(dwarf, babyDwarf, boss, clone, mount, livestock, pet)) {
            m.setNoAi(true);
            level.addFreshEntity(m);
        }

        h.runAtTickTime(5, () -> {
            try {
                // Adult dwarf claims TensuraAdapter; bosses, clones, and juveniles are strictly excluded!
                h.assertTrue(NativeCharacterAdapters.claimant(dwarf) == TensuraAdapter.INSTANCE,
                        "Adult Tensura dwarf must claim TensuraAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(babyDwarf) == null,
                        "Juvenile Tensura dwarf must be excluded from TensuraAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(boss) == null,
                        "Boss Gazel Dwargo must be hard-excluded");
                h.assertTrue(NativeCharacterAdapters.claimant(clone) == null,
                        "Tensura Clone must be hard-excluded");

                // Semantic animal recognition protects mounts, livestock, and pets from MCA chores.
                h.assertTrue(MobCompatibilityAPI.isMount(mount),
                        "Tensura direwolf must classify as MOUNT");
                h.assertTrue(MobCompatibilityAPI.isLivestock(livestock),
                        "Tensura cattledeer must classify as LIVESTOCK");
                h.assertTrue(MobCompatibilityAPI.isPet(pet),
                        "Tensura winged_cat must classify as PET");

                // Create MCA identity: must NOT overwrite native actor CustomName or trigger Tensura naming!
                String nativeCustomBefore = dwarf.hasCustomName() ? dwarf.getCustomName().getString() : "";
                Villager proxy = GuardProxy.createImmediate(level, dwarf);
                h.assertTrue(proxy != null, "Adult Tensura dwarf must receive MCA proxy");
                UUID personId = proxy.getUUID();
                String nativeCustomAfter = dwarf.hasCustomName() ? dwarf.getCustomName().getString() : "";
                h.assertTrue(nativeCustomBefore.equals(nativeCustomAfter),
                        "MCA identity creation must NEVER write a native CustomName onto a Tensura NPC");
                h.assertTrue(TensuraBinding.readExistence(dwarf).bestowedName().isEmpty(),
                        "MCA identity creation must NEVER trigger Tensura progression naming");

                // Profession change preserves the exact same MCA person UUID!
                Method setProf = dwarf.getClass().getMethod("setProfession", String.class);
                setProf.invoke(dwarf, "minecraft:weaponsmith");
                h.assertTrue(GuardProxy.proxyOf(dwarf) != null
                        && personId.equals(GuardProxy.proxyOf(dwarf).getUUID()),
                        "Profession change must preserve the exact same MCA person UUID");

                // Native reputation gate overrides high MCA hearts!
                McaBinding.modHearts(proxy, player, 100);
                Class<?> storages = Class.forName("io.github.manasmods.tensura.storage.TensuraStorages");
                Object playerData = storages.getMethod("getPlayerDataFrom", net.minecraft.world.entity.LivingEntity.class)
                        .invoke(null, player);
                playerData.getClass().getMethod("setReputation", EntityType.class, double.class)
                        .invoke(playerData, dwarf.getType(), -100.0D);
                h.assertFalse(TensuraAdapter.INSTANCE.socialAccess(dwarf, player).allowed(),
                        "Low Tensura reputation MUST block social access even at +100 MCA hearts!");
                h.assertFalse(TensuraAdapter.INSTANCE.tradesNatively(dwarf, player),
                        "Low Tensura reputation MUST block trading even at +100 MCA hearts!");

                // Restore reputation -> social access returns on the SAME person!
                playerData.getClass().getMethod("setReputation", EntityType.class, double.class)
                        .invoke(playerData, dwarf.getType(), 10.0D);
                h.assertTrue(TensuraAdapter.INSTANCE.socialAccess(dwarf, player).allowed(),
                        "Restoring Tensura reputation must restore social access on the same person");
                h.assertTrue(personId.equals(GuardProxy.proxyOf(dwarf).getUUID()),
                        "Restoring standing must not recreate the MCA person");

                // First-join race selection deferral check: a brand-new player with no race defers MCA Destiny!
                if (TensuraBinding.needsInitialRaceSelection(player)) {
                    h.assertTrue(SettlementStartCoordinator.shouldDeferLaunchForTensura(player),
                            "MCA Destiny launch must defer while Tensura initial race selection is pending");
                }

                // Operator diagnostics command exercises Tensura inspection cleanly!
                var dispatcher = level.getServer().getCommands().getDispatcher();
                var src = level.getServer().createCommandSourceStack();
                h.assertTrue(dispatcher.execute("mcamobcompat tensura inspect " + dwarf.getStringUUID(), src) > 0,
                        "/mcamobcompat tensura inspect <dwarf> must succeed");

                h.succeed();
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                for (Mob m : List.of(dwarf, babyDwarf, boss, clone, mount, livestock, pet)) {
                    m.discard();
                }
                TestPlayers.leave(player);
            }
        });
    }
}
