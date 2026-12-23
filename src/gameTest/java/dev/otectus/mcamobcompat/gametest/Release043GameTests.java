package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.SummonedZombieVillagerMode;
import dev.otectus.mcamobcompat.character.SummonedZombieVillagerPolicy;
import dev.otectus.mcamobcompat.character.TraitPolicy;
import dev.otectus.mcamobcompat.event.ProxySpawnHandler;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.surrender.SurrenderState;
import dev.otectus.mcamobcompat.surrender.SurrenderSystem;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.ZombieVillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Live server-engine GameTests for 0.4.3 outcomes S1, T1, and Z1 (runs in {@code mcamobcompat_vanilla},
 * requiring only MCA Reborn).
 */
@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class Release043GameTests {

    private Release043GameTests() {
    }

    private static void layFloor(GameTestHelper helper) {
        for (int x = 1; x <= 14; x++) {
            for (int z = 1; z <= 14; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
    }

    /**
     * T1: With {@code [traits] disableAllTraits = true}, newly spawned Mob Compat identities must
     * end up with zero MCA traits and {@code KEY_TRAITS_POLICY_APPLIED = true}.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void t1DisableAllTraitsClearsNewIdentityTraits(GameTestHelper helper) {
        layFloor(helper);
        ServerLevel level = helper.getLevel();
        ConfigAccess.override(McaMobCompatConfig.SERVER.traitsDisableAll, true, () -> {
            TraitPolicy.invalidate();
            try {
                for (int i = 0; i < 6; i++) {
                    Pillager actor = helper.spawn(EntityType.PILLAGER, 4 + i, 2, 7);
                    actor.tickCount = GuardProxy.CREATE_GRACE_TICKS + 1;
                    Villager identity = GuardProxy.create(helper.getLevel(), actor);
                    if (identity == null) {
                        helper.fail("Expected MCA identity for Pillager #" + i);
                        return;
                    }
                    if (!identity.getPersistentData().getBoolean(TraitPolicy.KEY_TRAITS_POLICY_APPLIED)) {
                        helper.fail("Expected KEY_TRAITS_POLICY_APPLIED on identity #" + i);
                        return;
                    }
                    List<String> traits = McaBinding.traitIds(identity);
                    if (!traits.isEmpty()) {
                        helper.fail("Expected zero traits with disableAllTraits=true, got: " + traits);
                        return;
                    }
                }
            } finally {
                TraitPolicy.invalidate();
            }
        });
        helper.succeed();
    }

    /**
     * T1: With {@code [traits] traitBlacklist} containing dwarfism, infertile, and coeliac_disease,
     * none of those traits may appear on freshly created Mob Compat identities.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 60)
    public static void t1BlacklistBlocksConfiguredTraitsOnNewIdentities(GameTestHelper helper) {
        layFloor(helper);
        List<String> blocked = List.of("mca:dwarfism", "mca:infertile", "mca:coeliac_disease");
        ConfigAccess.override(McaMobCompatConfig.SERVER.traitsBlacklist, blocked, () -> {
            TraitPolicy.invalidate();
            try {
                for (int i = 0; i < 8; i++) {
                    Pillager actor = helper.spawn(EntityType.PILLAGER, 3 + i, 2, 7);
                    actor.tickCount = GuardProxy.CREATE_GRACE_TICKS + 1;
                    Villager identity = GuardProxy.create(helper.getLevel(), actor);
                    if (identity == null) {
                        helper.fail("Expected MCA identity for Pillager #" + i);
                        return;
                    }
                    List<String> traits = McaBinding.traitIds(identity);
                    for (String id : traits) {
                        if (blocked.contains(id)) {
                            helper.fail("Blacklisted trait leaked onto identity: " + id);
                            return;
                        }
                    }
                }
            } finally {
                TraitPolicy.invalidate();
            }
        });
        helper.succeed();
    }

    /**
     * Z1 (AUTO): A vanilla {@code minecraft:zombie_villager} spawned via {@code MobSpawnType.MOB_SUMMONED}
     * (the exact path Born in Chaos Missionary uses) is replaced on tick end with an MCA undead
     * zombie villager preserving name, equipment, and potion effects.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 40)
    public static void z1AutoModeConvertsMobSummonedVanillaZombieVillagerToMca(GameTestHelper helper) {
        layFloor(helper);
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(7, 2, 7));

        ConfigAccess.override(McaMobCompatConfig.SERVER.summonedZombieVillagersMode, SummonedZombieVillagerMode.AUTO, () -> {
            SummonedZombieVillagerPolicy.invalidate();
            try {
                ZombieVillager summoned = EntityType.ZOMBIE_VILLAGER.spawn(level, abs, MobSpawnType.MOB_SUMMONED);
                if (summoned == null) {
                    helper.fail("Could not spawn vanilla ZombieVillager via MOB_SUMMONED");
                    return;
                }
                summoned.setCustomName(Component.literal("Missionary Thrall"));
                summoned.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                summoned.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 200, 0));
            } finally {
                SummonedZombieVillagerPolicy.invalidate();
            }
        });

        helper.runAfterDelay(5, () -> {
            AABB box = new AABB(abs).inflate(4.0D);
            List<ZombieVillager> found = level.getEntitiesOfClass(ZombieVillager.class, box);
            ZombieVillager mcaUndead = found.stream().filter(McaEntities::isMcaZombieVillager).findFirst().orElse(null);
            if (mcaUndead == null) {
                helper.fail("Expected summoned vanilla ZombieVillager to convert to MCA undead; found=" + found.size());
                return;
            }
            if (!mcaUndead.hasCustomName() || !"Missionary Thrall".equals(mcaUndead.getCustomName().getString())) {
                helper.fail("Converted MCA zombie villager lost custom name");
                return;
            }
            if (!mcaUndead.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.IRON_SWORD)) {
                helper.fail("Converted MCA zombie villager lost main-hand equipment");
                return;
            }
            if (!mcaUndead.hasEffect(MobEffects.DAMAGE_BOOST)) {
                helper.fail("Converted MCA zombie villager lost active potion effect");
                return;
            }
            helper.succeed();
        });
    }

    /**
     * Z1 (VISUAL_ONLY): A {@code MOB_SUMMONED} vanilla zombie villager is NOT replaced; it keeps its
     * original entity &amp; UUID and receives {@code TAG_UNDEAD_VISUAL} for client-side MCA rendering.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 40)
    public static void z1VisualOnlyTagsWithoutReplacingEntity(GameTestHelper helper) {
        layFloor(helper);
        ServerLevel level = helper.getLevel();
        BlockPos abs = helper.absolutePos(new BlockPos(7, 2, 7));

        ZombieVillager[] holder = new ZombieVillager[1];
        ConfigAccess.override(McaMobCompatConfig.SERVER.summonedZombieVillagersMode, SummonedZombieVillagerMode.VISUAL_ONLY, () -> {
            SummonedZombieVillagerPolicy.invalidate();
            try {
                ZombieVillager summoned = EntityType.ZOMBIE_VILLAGER.spawn(level, abs, MobSpawnType.MOB_SUMMONED);
                if (summoned == null) {
                    helper.fail("Could not spawn vanilla ZombieVillager via MOB_SUMMONED");
                    return;
                }
                holder[0] = summoned;
            } finally {
                SummonedZombieVillagerPolicy.invalidate();
            }
        });

        helper.runAfterDelay(5, () -> {
            ZombieVillager zv = holder[0];
            if (zv == null || zv.isRemoved() || !zv.isAlive()) {
                helper.fail("VISUAL_ONLY mode must never discard the summoned entity");
                return;
            }
            if (McaEntities.isMcaZombieVillager(zv)) {
                helper.fail("VISUAL_ONLY mode must keep the original entity type");
                return;
            }
            if (!zv.getTags().contains(SummonedZombieVillagerPolicy.TAG_UNDEAD_VISUAL)) {
                helper.fail("Expected TAG_UNDEAD_VISUAL on VISUAL_ONLY summoned zombie villager");
                return;
            }
            helper.succeed();
        });
    }

    /**
     * S1: While an active surrendered hostile actor is tracked, non-summon entities (boats, items,
     * armor stands) joining the server level must never throw or be cancelled.
     */
    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 40)
    public static void s1ActiveSurrenderNeverCancelsOrCrashesOnVehiclesItemsDecorations(GameTestHelper helper) {
        layFloor(helper);
        ServerLevel level = helper.getLevel();
        Pillager pillager = helper.spawn(EntityType.PILLAGER, 7, 2, 7);
        pillager.tickCount = GuardProxy.CREATE_GRACE_TICKS + 1;
        GuardProxy.create(level, pillager);
        SurrenderSystem.enterSurrendered(level, pillager, null, false);
        if (!SurrenderState.isCalm(pillager) || !SurrenderSystem.hasActiveActors()) {
            helper.fail("Expected active calm surrendered Pillager");
            return;
        }
        Vec3 pos = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(5, 2, 5)));
        Boat boat = new Boat(level, pos.x, pos.y, pos.z);
        ItemEntity item = new ItemEntity(level, pos.x + 1, pos.y, pos.z, new ItemStack(Items.EMERALD));
        ArmorStand stand = new ArmorStand(level, pos.x + 2, pos.y, pos.z);
        if (!level.addFreshEntity(boat) || !level.addFreshEntity(item) || !level.addFreshEntity(stand)) {
            helper.fail("Active surrender cancelled a non-summon entity (boat/item/armor stand)");
            return;
        }
        helper.succeed();
    }
}
