package dev.otectus.mcamobcompat.gametest;

import com.mojang.authlib.GameProfile;
import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerOutfit;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.McaMemories;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * How an Illager's person conducts itself (0.3.4): a hit that was never the raider's own -- a sword's sweep, a
 * splash, a blast reaching the person standing inside its actor -- draws nothing from MCA, which before 0.3.4 had
 * the raider's person complain of being hit ("Ouch! Why did you hit me?"), lose hearts and raise a bounty; the
 * person carries the hostile mark siblings can read; and each kind of Illager is dressed for its kind.
 */
@GameTestHolder(McaMobCompatTests.VANILLA)
@PrefixGameTestTemplate(false)
public final class IllagerConductGameTests {

    private static final net.minecraft.resources.ResourceLocation SMALL_BOUNTY = McaMobCompat.location("mca", "small_bounty");
    private static final net.minecraft.resources.ResourceLocation HIT_BY_PLAYER = McaMobCompat.location("mca", "hit_by_player");

    private IllagerConductGameTests() {
    }

    private static void floor(GameTestHelper h) {
        for (int x = 0; x < 14; x++) {
            for (int z = 0; z < 14; z++) {
                h.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
            }
        }
    }

    private static <T extends Mob> T spawn(GameTestHelper h, EntityType<T> type, BlockPos relative) {
        T mob = type.create(h.getLevel());
        h.assertTrue(mob != null, "Could not create " + EntityType.getKey(type));
        mob.moveTo(Vec3.atBottomCenterOf(h.absolutePos(relative)));
        mob.setNoAi(true);
        mob.tickCount = GuardProxy.CREATE_GRACE_TICKS + 20;
        h.getLevel().addFreshEntity(mob);
        return mob;
    }

    private static Villager person(GameTestHelper h, Mob actor) {
        Villager person = GuardProxy.create(h.getLevel(), actor);
        h.assertTrue(person != null, "No MCA person was made for " + EntityType.getKey(actor.getType()));
        return person;
    }

    private static ServerPlayer player(GameTestHelper h, String name) {
        ServerPlayer player = FakePlayerFactory.get(h.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(("mcamobcompat-conduct-" + name).getBytes()), name));
        player.moveTo(h.absoluteVec(new Vec3(5.5D, 1.0D, 7.5D)));
        return player;
    }

    /** MCA's own memory of this kind on the person, by registry id, or empty when MCA registers none. */
    private static java.util.Optional<Object> memory(Villager person, net.minecraft.resources.ResourceLocation id) {
        MemoryModuleType<Object> type = McaMemories.type(id);
        return McaMemories.registers(person, type) ? person.getBrain().getMemory(type) : java.util.Optional.empty();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_conduct", timeoutTicks = 60)
    public static void aStrayHitOnARaidersPersonDrawsNothingFromMca(GameTestHelper h) {
        floor(h);
        Mob vindicator = spawn(h, EntityType.VINDICATOR, new BlockPos(5, 1, 5));
        Villager person = person(h, vindicator);
        ServerPlayer player = player(h, "Sweeper");
        h.assertTrue(Hooks.armed(Hooks.MCA_PROXY_HURT), "The person's hurt hook did not land on this MCA");
        OptionalInt before = McaBinding.hearts(person, player.getUUID());
        float health = person.getHealth();
        // What a sword's sweep does to every living thing beside its target: a player's hit on the person itself.
        boolean hurt = person.hurt(person.damageSources().playerAttack(player), 3.0F);
        h.assertFalse(hurt, "The raider's person took a hit that was never its own");
        h.assertTrue(person.getHealth() == health, "The person was injured");
        h.assertTrue(McaBinding.hearts(person, player.getUUID()).equals(before),
                "MCA took hearts for the hit: " + before + " -> " + McaBinding.hearts(person, player.getUUID()));
        h.assertTrue(memory(person, SMALL_BOUNTY).isEmpty() && memory(person, HIT_BY_PLAYER).isEmpty(),
                "MCA put the player on its bounty for the hit");
        h.succeedWhen(() -> {
            h.assertTrue(person.getTags().contains(GuardProxy.TAG_HOSTILE),
                    "The raider's person does not carry the hostile mark siblings read");
            vindicator.discard();
            person.discard();
        });
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_conduct", timeoutTicks = 60)
    public static void eachVanillaIllagerIsDressedForItsKind(GameTestHelper h) {
        floor(h);
        Map<EntityType<? extends Mob>, IllagerOutfit> kinds = Map.of(
                EntityType.PILLAGER, IllagerOutfit.RAIDER,
                EntityType.VINDICATOR, IllagerOutfit.BRUTE,
                EntityType.EVOKER, IllagerOutfit.CONJURER,
                EntityType.ILLUSIONER, IllagerOutfit.ILLUSIONIST);
        int x = 2;
        for (Map.Entry<EntityType<? extends Mob>, IllagerOutfit> kind : kinds.entrySet()) {
            Mob actor = spawn(h, kind.getKey(), new BlockPos(x, 1, 5));
            x += 3;
            Villager person = person(h, actor);
            String clothes = McaBinding.clothes(person).orElse("");
            h.assertTrue(kind.getValue().wears(clothes), EntityType.getKey(kind.getKey()) + " wears " + clothes
                    + ", not its kind's (" + kind.getValue().pool() + ")");
            actor.discard();
            person.discard();
        }
        h.succeed();
    }

    @GameTest(template = McaMobCompatTests.EMPTY, batch = "vanilla_conduct", timeoutTicks = 80)
    public static void anIllagerInAnOldRaidersCoatIsRedressedOnce(GameTestHelper h) {
        floor(h);
        Mob evoker = spawn(h, EntityType.EVOKER, new BlockPos(5, 1, 5));
        Villager person = person(h, evoker);
        // A person an older build made: every Illager wore a Pillager coat.
        h.assertTrue(McaBinding.setClothes(person, "mcamobcompat:skins/clothing/pillager/1.png"), "MCA's clothes are not bound");
        h.succeedWhen(() -> {
            String clothes = McaBinding.clothes(person).orElse("");
            h.assertTrue(IllagerOutfit.CONJURER.wears(clothes), "The Evoker's person still wears " + clothes);
            evoker.discard();
            person.discard();
        });
    }
}
