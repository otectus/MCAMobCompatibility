package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.CharacterCommand;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.CharacterTransitions;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.integration.valarian.ValarianConquestAdapter;
import dev.otectus.mcamobcompat.integration.valarian.ValarianConquestReflection;
import dev.otectus.mcamobcompat.surrender.SurrenderStage;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/**
 * End-to-end verification under {@code -PwithValarianConquest} for Valarian Conquest on Forge 1.20.1.
 */
@GameTestHolder(McaMobCompatTests.VALARIAN)
@PrefixGameTestTemplate(false)
public final class ValarianConquestGameTests {

    private ValarianConquestGameTests() {
    }

    @AfterBatch(batch = "valarian_conquest")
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
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("valarian_conquest", path))
                .orElse(null);
        h.assertTrue(type != null, "Missing entity valarian_conquest:" + path);
        return type;
    }

    private static Mob spawnValarian(GameTestHelper h, String path, BlockPos rel) {
        ServerLevel level = h.getLevel();
        Mob mob = (Mob) requireType(h, path).create(level);
        h.assertTrue(mob != null, "Could not instantiate valarian_conquest:" + path);
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(rel)));
        mob.setNoAi(true);
        ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.SPAWN_EGG, null, null);
        level.addFreshEntity(mob);
        return mob;
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "valarian_conquest", timeoutTicks = 80)
    public static void factionAllegianceOwnershipLordAndExclusions(GameTestHelper h) {
        floor(h);
        h.assertTrue(ModIntegrations.valarianConquest().isActive(), "Valarian Conquest module must be active");
        h.assertTrue(ValarianConquestReflection.bindingProblem().isEmpty(),
                "Valarian Conquest reflection binding error: " + ValarianConquestReflection.bindingProblem());

        ServerLevel level = h.getLevel();
        ServerPlayer playerA = TestPlayers.join(level, "ValarianA",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 6))), false);
        ServerPlayer playerB = TestPlayers.join(level, "ValarianB",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(10, 1, 6))), false);

        Mob soldier = spawnValarian(h, "soldier", new BlockPos(5, 1, 6));
        Mob archer = spawnValarian(h, "archer", new BlockPos(6, 1, 6));
        Mob female = spawnValarian(h, "female_citizen", new BlockPos(7, 1, 6));
        Mob troll = spawnValarian(h, "troll", new BlockPos(8, 1, 6));
        Mob cannon = spawnValarian(h, "cannon", new BlockPos(9, 1, 6));

        Scoreboard sb = level.getScoreboard();
        PlayerTeam alpha = sb.getPlayerTeam("vc_alpha") != null ? sb.getPlayerTeam("vc_alpha") : sb.addPlayerTeam("vc_alpha");
        PlayerTeam beta = sb.getPlayerTeam("vc_beta") != null ? sb.getPlayerTeam("vc_beta") : sb.addPlayerTeam("vc_beta");
        sb.addPlayerToTeam(playerA.getGameProfile().getName(), alpha);
        sb.addPlayerToTeam(playerB.getGameProfile().getName(), beta);
        sb.addPlayerToTeam(soldier.getStringUUID(), alpha);

        soldier.getPersistentData().putBoolean(ValarianConquestReflection.KEY_CLAIMED, true);
        soldier.getPersistentData().putString(ValarianConquestReflection.KEY_OWNER, playerA.getStringUUID());

        h.runAtTickTime(4, () -> {
            try {
                h.assertTrue(NativeCharacterAdapters.claimant(soldier) == ValarianConquestAdapter.INSTANCE,
                        "Soldier must claim ValarianConquestAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(archer) == ValarianConquestAdapter.INSTANCE,
                        "Archer must claim ValarianConquestAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(female) == ValarianConquestAdapter.INSTANCE,
                        "Female citizen must claim ValarianConquestAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(troll) == null,
                        "Troll must remain excluded from ValarianConquestAdapter");
                h.assertTrue(NativeCharacterAdapters.claimant(cannon) == null,
                        "Cannon siege machine must remain excluded from ValarianConquestAdapter");

                Villager soldierProxy = GuardProxy.proxyOf(soldier);
                if (soldierProxy == null) {
                    soldierProxy = GuardProxy.create(level, soldier);
                }
                h.assertTrue(soldierProxy != null, "Soldier missing MCA proxy");

                // Per-player faction hostility: hostile to rival team playerB, friendly to owner playerA, NEVER an outlaw.
                h.assertFalse(ValarianConquestAdapter.INSTANCE.isHostileTo(soldier, playerA),
                        "Soldier must be allied with owner playerA");
                h.assertTrue(ValarianConquestAdapter.INSTANCE.isHostileTo(soldier, playerB),
                        "Soldier must be faction-hostile to rival team playerB");
                h.assertFalse(soldierProxy.getTags().contains(GuardProxy.TAG_HOSTILE),
                        "Faction soldier must NEVER be tagged as a globally redeemable outlaw");
                h.assertTrue(SurrenderState.stage(soldier) == SurrenderStage.NONE,
                        "Faction soldier must never auto-enter outlaw surrender");

                // Anti-theft & owner-only command enforcement.
                h.assertTrue(ValarianConquestAdapter.INSTANCE.openNativeInterface(
                                playerB, soldier, InteractionHand.MAIN_HAND) == InteractionResult.FAIL,
                        "Rival playerB must not open owned soldier native menu");
                var denied = ValarianConquestAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, playerB.getUUID(), 1L),
                        soldier, CharacterCommand.FOLLOW);
                h.assertFalse(denied.applied(), "Non-owner playerB must be refused command authority");

                var followApplied = ValarianConquestAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, playerA.getUUID(), 2L),
                        soldier, CharacterCommand.FOLLOW);
                h.assertTrue(followApplied.applied(), "Owner playerA failed to issue FOLLOW: " + followApplied.reasonKey());
                h.assertTrue(ValarianConquestReflection.hasEffect(soldier, ValarianConquestReflection.EFFECT_FOLLOW),
                        "FOLLOW order must apply Valarian follow potion effect");

                var stayApplied = ValarianConquestAdapter.INSTANCE.applyCommand(
                        new CharacterCommand.Context(CharacterCommand.Source.MCA_SCREEN, playerA.getUUID(), 3L),
                        soldier, CharacterCommand.STAY);
                h.assertTrue(stayApplied.applied(), "Owner playerA failed to issue STAY: " + stayApplied.reasonKey());
                h.assertTrue(ValarianConquestReflection.hasEffect(soldier, ValarianConquestReflection.EFFECT_STAND_GROUND),
                        "STAY order must apply Valarian stand_ground potion effect");

                // Lord coronet faction gating.
                Item coronet = BuiltInRegistries.ITEM.getOptional(
                        McaMobCompat.location("valarian_conquest", ValarianConquestReflection.LORD_CORONET_PATH)).orElse(null);
                if (coronet != null) {
                    soldier.setItemSlot(EquipmentSlot.HEAD, new ItemStack(coronet));
                    h.assertTrue(ValarianConquestReflection.isLord(soldier), "Lord coronet helmet should identify Lord");
                    h.assertTrue(ValarianConquestAdapter.INSTANCE.openNativeInterface(
                                    playerB, soldier, InteractionHand.MAIN_HAND) == InteractionResult.FAIL,
                            "Rival faction playerB must not open Alpha Lord menu");
                }

                soldier.discard();
                archer.discard();
                female.discard();
                troll.discard();
                cannon.discard();
                h.succeed();
            } finally {
                TestPlayers.leave(playerA);
                TestPlayers.leave(playerB);
            }
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "valarian_conquest", timeoutTicks = 80)
    public static void promotionTransfersIdentityAcrossAsyncDiscard(GameTestHelper h) throws Exception {
        floor(h);
        ServerLevel level = h.getLevel();
        Mob citizen = spawnValarian(h, "male_citizen", new BlockPos(6, 1, 6));
        Villager citizenProxy = GuardProxy.createImmediate(level, citizen);
        h.assertTrue(citizenProxy != null, "Citizen missing initial MCA proxy");
        UUID personId = citizenProxy.getUUID();
        UUID oldActorId = citizen.getUUID();

        // Point Valarian Conquest WorldVariables.uuid to citizen so ValarianPromotionHandler brackets the promotion.
        Class<?> varsClass = Class.forName("net.mcreator.valarian_conquest.network.ValarianConquestModVariables$WorldVariables");
        Object vars = varsClass.getMethod("get", LevelAccessor.class).invoke(null, level);
        varsClass.getField("uuid").set(vars, citizen.getStringUUID());

        Mob promotedSoldier = (Mob) requireType(h, "soldier").create(level);
        h.assertTrue(promotedSoldier != null, "Could not create promoted soldier");
        promotedSoldier.moveTo(citizen.getX() + 0.5D, citizen.getY(), citizen.getZ());
        promotedSoldier.setNoAi(true);
        level.addFreshEntity(promotedSoldier);

        // Simulate Valarian Conquest's 1-tick queued discard on the citizen.
        citizen.discard();
        CharacterTransitions.onActorDiscarded(citizen);

        h.runAtTickTime(4, () -> {
            Villager transferredProxy = GuardProxy.proxyOf(promotedSoldier);
            h.assertTrue(transferredProxy != null, "Promoted soldier must inherit citizen MCA proxy");
            h.assertTrue(personId.equals(transferredProxy.getUUID()),
                    "Promoted soldier received a duplicate proxy instead of keeping personId " + personId);
            h.assertFalse(transferredProxy.isRemoved(), "Promoted MCA person must stay alive in level");
            GuardIdentityData data = GuardIdentityStore.get(level.getServer());
            GuardIdentityData.Entry entry = data.find(promotedSoldier.getUUID());
            h.assertTrue(entry != null && entry.state() != CharacterState.DECEASED,
                    "Rekeyed promotion record must not be deceased");
            h.assertTrue(data.find(oldActorId) == null,
                    "Old citizen actor key must rekey cleanly onto promoted soldier");
            CharacterInfo info = MobCompatibilityAPI.characterInfo(transferredProxy).orElse(null);
            h.assertTrue(info != null && personId.equals(info.identity().orElse(null)),
                    "API characterInfo mismatch after promotion");

            promotedSoldier.discard();
            h.succeed();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "valarian_conquest", timeoutTicks = 120)
    public static void valarianCastleStartEstablishesCitizenshipBeforeArrivalAndPreventsGuardAttack(GameTestHelper h) {
        floor(h);
        ServerLevel level = h.getLevel();
        Scoreboard sb = level.getScoreboard();
        PlayerTeam burgTeam = sb.getPlayerTeam("Burgundians") != null
                ? sb.getPlayerTeam("Burgundians") : sb.addPlayerTeam("Burgundians");
        PlayerTeam valTeam = sb.getPlayerTeam("Valarians") != null
                ? sb.getPlayerTeam("Valarians") : sb.addPlayerTeam("Valarians");
        PlayerTeam neutralTeam = sb.getPlayerTeam("Neutral") != null
                ? sb.getPlayerTeam("Neutral") : sb.addPlayerTeam("Neutral");
        PlayerTeam externalTeam = sb.getPlayerTeam("external_guild_test") != null
                ? sb.getPlayerTeam("external_guild_test") : sb.addPlayerTeam("external_guild_test");

        // Spawn live AI Burgundian defenders in the courtyard!
        Mob soldier = (Mob) requireType(h, "soldier").create(level);
        Mob archer = (Mob) requireType(h, "archer").create(level);
        h.assertTrue(soldier != null && archer != null, "Could not spawn Valarian defenders");
        BlockPos courtyard = h.absolutePos(new BlockPos(7, 1, 7));
        soldier.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(5, 1, 7))));
        archer.moveTo(Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(9, 1, 7))));
        level.addFreshEntity(soldier);
        level.addFreshEntity(archer);
        sb.addPlayerToTeam(soldier.getStringUUID(), burgTeam);
        sb.addPlayerToTeam(archer.getStringUUID(), burgTeam);

        // Newcomer starts on Valarian's default Neutral team, rival is Valarians, external is another mod's team.
        ServerPlayer newcomer = TestPlayers.join(level, "CastleNewcomer",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 2))), false);
        ServerPlayer rival = TestPlayers.join(level, "CastleRival",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(12, 1, 2))), false);
        ServerPlayer external = TestPlayers.join(level, "CastleExternal",
                Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(2, 1, 12))), false);

        sb.addPlayerToTeam(newcomer.getScoreboardName(), neutralTeam);
        sb.addPlayerToTeam(rival.getScoreboardName(), valTeam);
        sb.addPlayerToTeam(external.getScoreboardName(), externalTeam);

        var provider = dev.otectus.mcamobcompat.integration.valarian.ValarianMembershipProvider.INSTANCE;
        h.assertTrue(provider.isAvailable(), "ValarianMembershipProvider must be available when Valarian is active");

        // Control assertion: before joining, Burgundian defenders do NOT treat Neutral newcomer as allied.
        h.assertFalse(soldier.isAlliedTo(newcomer), "Control: Neutral newcomer must not be allied before joining");

        // Rival & external mod team players must be blocked without mutating their teams!
        var rivalPreview = provider.preview(rival, "Burgundians", true);
        h.assertFalse(rivalPreview.playable(), "Rival faction member must be blocked from free switch");
        var extPreview = provider.preview(external, "Burgundians", true);
        h.assertFalse(extPreview.playable(), "External mod team member must be blocked and preserved");

        // Newcomer previews, joins BEFORE arrival, verifies defenders, and enters the courtyard!
        var newPreview = provider.preview(newcomer, "Burgundians", true);
        h.assertTrue(newPreview.playable() && newPreview.grantsCitizenship(),
                "Unaligned Neutral newcomer must be offered starter citizenship: " + newPreview.outcome());
        var receipt = provider.joinStarter(newcomer, "Burgundians",
                dev.otectus.mcamobcompat.destiny.ValarianStartCost.FREE_START);
        h.assertTrue(receipt.success() && receipt.mutated(), "Starter citizenship join must succeed");
        var verify = provider.verify(newcomer, "Burgundians", level, courtyard);
        h.assertTrue(verify.safe() && verify.membershipConfirmed(),
                "Pre-arrival verification must confirm Burgundian standing: " + verify.detail());

        // Single atomic arrival into the courtyard beside live AI soldiers & archers.
        boolean moved = dev.otectus.mcamobcompat.destiny.DestinyPlatform.teleportPlayerOnce(newcomer, level, courtyard);
        h.assertTrue(moved, "Single atomic teleport into courtyard must succeed");

        h.runAtTickTime(50, () -> {
            try {
                h.assertTrue(soldier.isAlliedTo(newcomer) && archer.isAlliedTo(newcomer),
                        "Soldier and archer must treat arrived Burgundian citizen as allied");
                h.assertTrue(soldier.getTarget() != newcomer && archer.getTarget() != newcomer,
                        "No Burgundian guard or archer may target the newly arrived citizen");
                h.assertFalse(newcomer.getUUID().equals(ValarianConquestReflection.ownerUuid(soldier)),
                        "Ordinary starter citizenship must NOT grant soldier ownership");
                h.assertTrue(newcomer.getInventory().isEmpty(),
                        "Free starter citizenship must NOT mint items, scrolls, or a Lord's coronet");
                h.assertTrue("external_guild_test".equals(external.getTeam().getName()),
                        "External mod team must remain untouched");
                h.assertTrue("Valarians".equals(rival.getTeam().getName()),
                        "Rival faction team must remain untouched");
                h.succeed();
            } finally {
                soldier.discard();
                archer.discard();
                TestPlayers.leave(newcomer);
                TestPlayers.leave(rival);
                TestPlayers.leave(external);
            }
        });
    }
}
