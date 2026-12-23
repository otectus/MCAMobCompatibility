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
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitsAdapter;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitsAdapter;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.BeforeBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Guard Ribbits ({@code -PwithGuardRibbits}) GameTests on Forge 1.20.1: verifies exclusive priority
 * over {@code RibbitsAdapter} when both Ribbits and Guard Ribbits are loaded, combat targeting and
 * hit execution under both native and themed MCA appearances, and all four config combinations.
 */
@GameTestHolder(McaMobCompatTests.GUARD_RIBBITS)
@PrefixGameTestTemplate(false)
public final class GuardRibbitsGameTests {

    private static Difficulty savedDifficulty;
    private static Boolean savedMobSpawning;

    private GuardRibbitsGameTests() {
    }

    private static void setupCombatWorld(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
        if (savedDifficulty == null) {
            savedDifficulty = level.getDifficulty();
        }
        level.getServer().setDifficulty(Difficulty.NORMAL, true);
        GameRules.BooleanValue mobSpawning = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        if (savedMobSpawning == null) {
            savedMobSpawning = mobSpawning.get();
        }
        mobSpawning.set(false, level.getServer());
    }

    private static void restoreWorld(ServerLevel level) {
        TestPlayers.clearLeftovers(level);
        if (savedDifficulty != null) {
            level.getServer().setDifficulty(savedDifficulty, true);
            savedDifficulty = null;
        }
        if (savedMobSpawning != null) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(savedMobSpawning, level.getServer());
            savedMobSpawning = null;
        }
    }

    @BeforeBatch(batch = "guardribbits_quiet")
    public static void beforeQuiet(ServerLevel level) {
        setupCombatWorld(level);
    }

    @AfterBatch(batch = "guardribbits_quiet")
    public static void afterQuiet(ServerLevel level) {
        restoreWorld(level);
    }

    @BeforeBatch(batch = "guardribbits_combat_mca")
    public static void beforeCombatMca(ServerLevel level) {
        setupCombatWorld(level);
        ConfigAccess.pin(McaMobCompatConfig.SERVER.useGuardRibbitMcaAppearance, true);
    }

    @AfterBatch(batch = "guardribbits_combat_mca")
    public static void afterCombatMca(ServerLevel level) {
        ConfigAccess.unpin(McaMobCompatConfig.SERVER.useGuardRibbitMcaAppearance);
        restoreWorld(level);
    }

    private static void buildArena(GameTestHelper h) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
                boolean wall = x == 1 || x == 14 || z == 1 || z == 14;
                if (wall) {
                    h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                    h.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                }
            }
        }
    }

    private static Mob spawn(GameTestHelper h, String ns, String path, BlockPos at, boolean noAi) {
        ResourceLocation id = McaMobCompat.location(ns, path);
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
        h.assertTrue(type != null, "Missing entity " + id);
        Mob mob = (Mob) type.create(h.getLevel());
        h.assertTrue(mob != null, "Failed to instantiate " + id);
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(at)));
        mob.setNoAi(noAi);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guardribbits_quiet", timeoutTicks = 100)
    public static void coexistencePriorityAndConfigMatrix(GameTestHelper h) {
        buildArena(h);
        Mob guard = spawn(h, "guardribbits", "guard_ribbit", new BlockPos(5, 1, 6), true);
        Mob civilian = spawn(h, "ribbits", "ribbit", new BlockPos(9, 1, 6), true);

        // Guard Ribbit must always be claimed by GuardRibbitsAdapter while Ribbit gets RibbitsAdapter
        h.assertTrue(NativeCharacterAdapters.claimant(guard) == GuardRibbitsAdapter.INSTANCE,
                "Guard Ribbit received wrong adapter: " + NativeCharacterAdapters.claimant(guard));
        h.assertTrue(NativeCharacterAdapters.claimant(civilian) == RibbitsAdapter.INSTANCE,
                "Ribbit received wrong adapter: " + NativeCharacterAdapters.claimant(civilian));

        Villager guardPerson = GuardProxy.create(h.getLevel(), guard);
        Villager civilianPerson = GuardProxy.create(h.getLevel(), civilian);
        h.assertTrue(guardPerson != null && civilianPerson != null, "Failed to create MCA identities");
        GuardProxySync.tick(h.getLevel(), guard, guardPerson);

        CharacterInfo guardInfo = MobCompatibilityAPI.characterInfo(guard).orElse(null);
        h.assertTrue(guardInfo != null && guardInfo.standing() == CharacterInfo.Standing.SERVICE
                        && GuardRibbitsAdapter.INSTANCE.combatKind(guard) == CombatPolicy.Kind.NATIVE_COMBATANT
                        && !GuardRibbitsAdapter.INSTANCE.defendedAsCivilian(guard)
                        && !guardInfo.lawEnforcement(),
                "Guard Ribbit must report SERVICE combatant standing: " + guardInfo);

        ServerPlayer player = TestPlayers.join(h.getLevel(), "GuardFriend",
                h.absoluteVec(new Vec3(5.0D, 1.0D, 7.5D)), false);
        try {
            McaBinding.modHearts(guardPerson, player, 25);
            UUID guardUuid = guard.getUUID();
            UUID personUuid = guardPerson.getUUID();

            // Check Follow / Stay
            CharacterCommand.Result stay = GuardRibbitsAdapter.INSTANCE.applyCommand(
                    new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, player.getUUID(), 1L),
                    guard, CharacterCommand.STAY);
            h.assertTrue(stay.applied(), "Stay failed on Guard Ribbit");

            // Check ON/ON themed appearance + guard outfit
            ConfigAccess.override(McaMobCompatConfig.SERVER.useGuardRibbitMcaAppearance, true, () -> {
                GuardProxySync.tick(h.getLevel(), guard, guardPerson);
                h.assertTrue(GuardRibbitsAdapter.INSTANCE.appearanceMode() == AppearanceMode.MCA,
                        "Guard Ribbit mode did not toggle to MCA");
                h.assertTrue(GuardRibbitsAdapter.INSTANCE.capabilities(guard).contains(Capability.MCA_APPEARANCE),
                        "MCA_APPEARANCE missing");
                h.assertTrue(McaBinding.clothes(guardPerson).orElse("").startsWith("mcamobcompat:skins/clothing/guard_ribbit/"),
                        "Expected guard_ribbit clothes, got " + McaBinding.clothes(guardPerson).orElse(""));
            });

            // Check OFF/ON visual-only isolation
            ConfigAccess.override(McaMobCompatConfig.SERVER.guardRibbitsMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useGuardRibbitMcaAppearance, true, () -> {
                        GuardProxySync.tick(h.getLevel(), guard, guardPerson);
                        Integer flags = ProxyPairs.describePolicy().adapters().get(GuardRibbitsAdapter.INSTANCE.id().toString());
                        h.assertTrue(flags != null && (flags & ProxyPairs.Policy.BRIDGES) != 0
                                        && (flags & ProxyPairs.Policy.ROUTES) == 0
                                        && (flags & ProxyPairs.Policy.MCA_APPEARANCE) != 0
                                        && ProxyPairs.fingerprint(guard, guardPerson).endsWith("/false/true/0/0/" + h.getLevel().dimension().location()),
                                "Expected visual-only pair in OFF/ON mode");
                        h.assertTrue(McaBinding.isMarkedVisitor(guardPerson),
                                "Visual-only guard proxy must be VISITOR");
                    }));

            // Check OFF/OFF unbridged
            ConfigAccess.override(McaMobCompatConfig.SERVER.guardRibbitsMcaCharacters, false, () ->
                    ConfigAccess.override(McaMobCompatConfig.SERVER.useGuardRibbitMcaAppearance, false, () -> {
                        Mob second = spawn(h, "guardribbits", "guard_ribbit", new BlockPos(11, 1, 9), true);
                        h.assertTrue(GuardProxy.create(h.getLevel(), second) == null,
                                "Guard Ribbit created proxy when OFF/OFF");
                        second.discard();
                    }));

            GuardProxySync.tick(h.getLevel(), guard, guardPerson);
            h.assertTrue(guardUuid.equals(guard.getUUID()) && personUuid.equals(guardPerson.getUUID())
                    && McaBinding.hearts(guardPerson, player.getUUID()).orElse(0) == 25,
                    "Guard Ribbit lost identity or hearts across toggles");

            guard.discard();
            civilian.discard();
            h.succeed();
        } finally {
            TestPlayers.leave(player);
        }
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guardribbits_quiet", timeoutTicks = 120)
    public static void combatUnderNativeAppearance(GameTestHelper h) {
        verifyCombat(h, false);
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "guardribbits_combat_mca", timeoutTicks = 120)
    public static void combatUnderThemedMcaAppearance(GameTestHelper h) {
        verifyCombat(h, true);
    }

    private static void verifyCombat(GameTestHelper h, boolean expectedMcaAppearance) {
        buildArena(h);
        Mob guard = spawn(h, "guardribbits", "guard_ribbit", new BlockPos(4, 1, 7), false);
        Villager person = GuardProxy.create(h.getLevel(), guard);
        h.assertTrue(person != null, "Missing guard proxy before combat");
        GuardProxySync.tick(h.getLevel(), guard, person);
        String expectedSuffix = "/true/" + expectedMcaAppearance + "/0/0/" + h.getLevel().dimension().location();
        h.assertTrue(ProxyPairs.fingerprint(guard, person).endsWith(expectedSuffix),
                "Unexpected appearance mode before combat: " + ProxyPairs.fingerprint(guard, person));

        Zombie zombie = EntityType.ZOMBIE.create(h.getLevel());
        h.assertTrue(zombie != null, "Zombie missing");
        zombie.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 7))));
        zombie.setNoAi(true);
        h.getLevel().addFreshEntity(zombie);
        float zombieStartHp = zombie.getHealth();
        Vec3 guardStartPos = guard.position();

        h.runAtTickTime(h.getTick() + 80, () -> {
            h.assertTrue(zombie.isDeadOrDying() || zombie.getHealth() < zombieStartHp,
                    "Guard Ribbit did not land a melee hit on Zombie under appearance=" + expectedMcaAppearance);
            h.assertTrue(guard.position().distanceToSqr(guardStartPos) > 0.25D,
                    "Guard Ribbit did not move toward target");
            guard.discard();
            zombie.discard();
            h.succeed();
        });
    }
}
