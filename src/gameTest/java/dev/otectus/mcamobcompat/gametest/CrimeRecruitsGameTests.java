package dev.otectus.mcamobcompat.gametest;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * MCA: Crime's law on a Villager Recruits recruit's person (0.3.1): Crime cuffs the villager it can see, which is
 * the hidden person, and the recruit standing for it is held -- put on Recruits' own hold, its order kept -- and
 * given that order back when the cuffs come off, as a guard stops following and patrolling. Runs with
 * {@code -PwithCrime -PcrimeJar=<jar>} and {@code -PwithRecruits}.
 */
@GameTestHolder(McaMobCompatTests.CRIME_RECRUITS)
@PrefixGameTestTemplate(false)
public final class CrimeRecruitsGameTests {

    private CrimeRecruitsGameTests() {
    }

    @GameTest(template = McaMobCompatTests.EMPTY, timeoutTicks = 300)
    public static void aRestrainedRecruitIsHeldAndGetsItsOrderBack(GameTestHelper h) {
        Holder<MobEffect> restrained = BuiltInRegistries.MOB_EFFECT.getHolder(McaMobCompat.location("mcacrime", "restrained")).orElse(null);
        h.assertTrue(restrained != null, "mcacrime:restrained is not registered; run with -PwithCrime -PcrimeJar=<jar>");
        RecruitsGameTests.floor(h);
        ServerPlayer owner = RecruitsGameTests.player(h, "Accomplice");
        Mob recruit = RecruitsParityGameTests.recruit(h, "recruits:recruit", new BlockPos(5, 1, 5), owner);
        Villager[] person = new Villager[1];
        h.runAtTickTime(50, () -> {
            person[0] = GuardProxy.proxyOf(recruit);
            h.assertTrue(person[0] != null, "The recruit has no person yet");
            RecruitsBinding.setFollowState(recruit, 1);
            // What MCA: Crime's RestrainedBadge puts on a subject that is wearing something.
            person[0].addEffect(new MobEffectInstance(restrained, MobEffectInstance.INFINITE_DURATION, 0, true, false, true));
        });
        h.runAtTickTime(55, () -> {
            h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == 2, "The cuffed person's recruit was not held");
            h.assertTrue(recruit.getNavigation().isDone(), "The cuffed person's recruit is still walking");
            person[0].removeEffect(restrained);
        });
        h.runAtTickTime(60, () -> {
            h.assertTrue(RecruitsBinding.followState(recruit).orElse(-1) == 1, "The recruit did not get its order back");
            recruit.discard();
            h.succeed();
        });
    }
}
