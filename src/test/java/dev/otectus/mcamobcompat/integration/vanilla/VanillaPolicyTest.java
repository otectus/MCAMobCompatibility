package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.SocialAccess;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The vanilla characters' decisions, exactly: when a Pillager or a Wandering Trader may talk, what each of
 * MCA's own commands does for each role, and how a discard is read. MCA's command names are the ones its
 * villager command handler matches in 7.6 and 7.7 (see {@link VanillaPolicy}).
 */
class VanillaPolicyTest {

    private static final SocialAccess TALKS = SocialAccess.ALLOWED;

    // ---------------------------------------------------------------------------------- pillagers

    @Test
    void aPillagerIsHostileUntilItsAiIsProvablyOff() {
        assertFalse(VanillaPolicy.pillagerAccess(true, false, false, false, false).allowed(),
                "No target is not peace: a Pillager with AI is hostile.");
        assertFalse(VanillaPolicy.pillagerAccess(true, false, true, true, false).allowed());
        assertFalse(VanillaPolicy.pillagerAccess(true, true, true, false, false).allowed(), "A target keeps it closed.");
        assertFalse(VanillaPolicy.pillagerAccess(true, true, false, true, false).allowed(), "So does aggression.");
        assertFalse(VanillaPolicy.pillagerAccess(true, true, false, false, true).allowed(), "So does a raid.");
        assertTrue(VanillaPolicy.pillagerAccess(true, true, false, false, false).allowed());
        assertEquals(VanillaPolicy.ACTOR_UNAVAILABLE,
                VanillaPolicy.pillagerAccess(false, true, false, false, false).reasonKey());
        assertEquals(VanillaPolicy.HOSTILE, VanillaPolicy.pillagerAccess(true, false, false, false, false).reasonKey());

        assertTrue(VanillaPolicy.pillagerAccess(true, false, false, false, false, true).allowed(),
                "Calmly surrendered Pillager with AI enabled must be open to dialogue.");
        assertFalse(VanillaPolicy.pillagerAccess(true, false, true, false, false, true).allowed(),
                "Targeted Pillager cannot talk even if marked calmly surrendered.");
        assertFalse(VanillaPolicy.pillagerAccess(true, false, false, true, false, true).allowed(),
                "Aggressive Pillager cannot talk.");
        assertFalse(VanillaPolicy.pillagerAccess(true, false, false, false, true, true).allowed(),
                "Raiding Pillager cannot talk.");
    }

    @Test
    void aHostilePillagerRefusesEveryCommand() {
        SocialAccess hostile = SocialAccess.refused(VanillaPolicy.HOSTILE);
        for (String command : new String[]{"gift", "follow", "trade", "location.minecraft:village", "othermod_thing"}) {
            McaAction action = VanillaPolicy.pillagerAction(hostile, command, false);
            assertEquals(McaAction.Kind.REFUSE, action.kind(), command);
            assertEquals(VanillaPolicy.HOSTILE, action.reasonKey(), command);
        }
    }

    @Test
    void aPillagerThatMayTalkTakesTalkAndGiftsButNoOrdersHomesOrVows() {
        for (String social : new String[]{"gift", "location", "location.minecraft:village", "apologize", "slap"}) {
            assertEquals(McaAction.Kind.MCA, VanillaPolicy.pillagerAction(TALKS, social, false).kind(), social);
        }
        assertEquals(McaAction.Kind.REFUSE, VanillaPolicy.pillagerAction(TALKS, "gift", true).kind(),
                "A ring is a vow a raider cannot keep.");
        for (String refused : new String[]{"follow", "stay", "move", "hunting", "stopworking", "sethome", "gohome",
                "setworkplace", "ridehorse", "inventory", "procreate", "adopt", "divorceConfirm", "trade",
                "stay_in_village", "hire_short", "profession.guard", "execute"}) {
            McaAction action = VanillaPolicy.pillagerAction(TALKS, refused, false);
            assertEquals(McaAction.Kind.REFUSE, action.kind(), refused);
            assertEquals(VanillaPolicy.PILLAGER_UNSUPPORTED, action.reasonKey(), refused);
        }
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.pillagerAction(TALKS, "othermod_thing", false).kind(),
                "Another mod's command is that mod's to rule on, for a person who may talk at all.");
    }

    // --------------------------------------------------------------------------- wandering traders

    @Test
    void aTraderTalksUnlessItIsTradingRunningOrGone() {
        assertTrue(VanillaPolicy.traderAccess(true, false, false).allowed());
        assertEquals(VanillaPolicy.TRADER_TRADING, VanillaPolicy.traderAccess(true, false, true).reasonKey());
        assertEquals(VanillaPolicy.TRADER_DANGER, VanillaPolicy.traderAccess(true, true, true).reasonKey(),
                "Danger comes first.");
        assertEquals(VanillaPolicy.ACTOR_UNAVAILABLE, VanillaPolicy.traderAccess(false, false, false).reasonKey());
    }

    @Test
    void aVisitorTalksTradesAndMaySettleButMakesNoResidentCommitment() {
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.traderAction(TALKS, "gift", false, true).kind());
        assertEquals(McaAction.Kind.NATIVE_TRADE, VanillaPolicy.traderAction(TALKS, "trade", false, true).kind(),
                "MCA's Trade is the trader's own shop, never the person's.");
        assertEquals(McaAction.Kind.SETTLE, VanillaPolicy.traderAction(TALKS, "stay_in_village", false, true).kind());
        assertEquals(VanillaPolicy.SETTLEMENT_OFF,
                VanillaPolicy.traderAction(TALKS, "stay_in_village", false, false).reasonKey());
        McaAction ring = VanillaPolicy.traderAction(TALKS, "gift", true, true);
        assertEquals(McaAction.Kind.RESIDENT_ONLY, ring.kind(), "A ring waits for a resident.");
        assertEquals(VanillaPolicy.VISITOR_COMMITMENT, ring.reasonKey());
        for (String residentOnly : new String[]{"follow", "stay", "move", "prospecting", "harvesting", "chopping",
                "hunting", "fishing", "none", "stopworking", "sethome", "gohome", "setworkplace", "ridehorse", "pick_up",
                "inventory", "armor", "procreate", "adopt", "divorcePapers", "divorceConfirm"}) {
            McaAction action = VanillaPolicy.traderAction(TALKS, residentOnly, false, true);
            assertEquals(McaAction.Kind.RESIDENT_ONLY, action.kind(), residentOnly);
            assertEquals(VanillaPolicy.VISITOR_RESIDENT_ONLY, action.reasonKey(), residentOnly);
        }
        assertEquals(VanillaPolicy.VISITOR_NOT_FOR_HIRE, VanillaPolicy.traderAction(TALKS, "hire_long", false, true).reasonKey());
        assertEquals(VanillaPolicy.VISITOR_UNSUPPORTED,
                VanillaPolicy.traderAction(TALKS, "profession.archer", false, true).reasonKey());
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.traderAction(TALKS, "location.minecraft:village", false, true).kind());
    }

    @Test
    void aTraderThatMayNotTalkRefusesEverythingWithItsReason() {
        SocialAccess trading = SocialAccess.refused(VanillaPolicy.TRADER_TRADING);
        for (String command : new String[]{"gift", "trade", "stay_in_village", "follow"}) {
            McaAction action = VanillaPolicy.traderAction(trading, command, false, true);
            assertEquals(McaAction.Kind.REFUSE, action.kind(), command);
            assertEquals(VanillaPolicy.TRADER_TRADING, action.reasonKey(), command);
        }
    }

    @Test
    void mcasOwnStayIsOfferedOnItsMainMenuOnlyWhileAskingWouldBeHonoured() {
        assertEquals(java.util.Set.of("stay"), VanillaPolicy.traderAnswers("main", true));
        assertEquals(java.util.Set.of(), VanillaPolicy.traderAnswers("main", false),
                "A stranger, a busy trader or a full pack keeps MCA's answer away.");
        assertEquals(java.util.Set.of(), VanillaPolicy.traderAnswers("chat", true), "Only MCA's main menu carries it.");
        assertEquals(java.util.Set.of(), VanillaPolicy.traderAnswers(null, true));
        assertFalse(VanillaPolicy.traderAnswers("main", true).contains("hire"),
                "MCA's mercenary hire shares the adventurer constraint and is never admitted.");
        assertEquals(McaAction.Kind.SETTLE, VanillaPolicy.traderAction(TALKS, "stay_in_village", false, true).kind(),
                "The admitted answer's own command is the settlement.");
    }

    @Test
    void commandsAreMatchedAsMcaMatchesThem() {
        assertEquals("location", VanillaPolicy.verb("location.minecraft:village"));
        assertEquals("divorceconfirm", VanillaPolicy.verb(" divorceConfirm "));
        assertEquals("", VanillaPolicy.verb(null));
        assertTrue(VanillaPolicy.known("stay_in_village"));
        assertFalse(VanillaPolicy.known("othermod_thing"));
    }

    // ------------------------------------------------------------------------------------ removal

    @Test
    void aDiscardIsReadFromItsEvidenceAndNeverCalledNaturalByDefault() {
        assertEquals(DepartureCause.PEACEFUL, VanillaPolicy.pillagerDeparture(true, false));
        assertEquals(DepartureCause.PEACEFUL, VanillaPolicy.pillagerDeparture(true, true));
        assertEquals(DepartureCause.DESPAWN, VanillaPolicy.pillagerDeparture(false, true));
        assertEquals(DepartureCause.UNEXPLAINED, VanillaPolicy.pillagerDeparture(false, false),
                "A command or another mod's discard is not a despawn.");
        assertEquals(DepartureCause.PEACEFUL, VanillaPolicy.witchDeparture(true, false));
        assertEquals(DepartureCause.DESPAWN, VanillaPolicy.witchDeparture(false, true));
        assertEquals(DepartureCause.UNEXPLAINED, VanillaPolicy.witchDeparture(false, false));
        assertEquals(DepartureCause.DEPARTURE, VanillaPolicy.traderDeparture(0, true));
        assertEquals(DepartureCause.UNEXPLAINED, VanillaPolicy.traderDeparture(0, false),
                "A trader that never had a timer never leaves by itself.");
        assertEquals(DepartureCause.UNEXPLAINED, VanillaPolicy.traderDeparture(1200, true),
                "Removed with time left on its timer: something else did it.");
    }

    // ------------------------------------------------------------------------------------ witches

    @Test
    void aWitchIsHostileUntilItsAiIsProvablyOff() {
        assertFalse(VanillaPolicy.witchAccess(true, false, false, false, false).allowed());
        assertFalse(VanillaPolicy.witchAccess(true, true, true, false, false).allowed());
        assertFalse(VanillaPolicy.witchAccess(true, true, false, true, false).allowed());
        assertFalse(VanillaPolicy.witchAccess(true, true, false, false, true).allowed());
        assertTrue(VanillaPolicy.witchAccess(true, true, false, false, false).allowed());
        assertEquals(VanillaPolicy.ACTOR_UNAVAILABLE,
                VanillaPolicy.witchAccess(false, true, false, false, false).reasonKey());
        assertEquals(VanillaPolicy.WITCH_HOSTILE,
                VanillaPolicy.witchAccess(true, false, false, false, false).reasonKey());
        assertTrue(VanillaPolicy.witchAccess(true, false, false, false, false, true).allowed());
        assertFalse(VanillaPolicy.witchAccess(true, false, false, true, false, true).allowed());
    }

    @Test
    void aWitchRefusesWhileHostileAndTakesGiftsOnlyWhenTamedNoAi() {
        SocialAccess hostile = SocialAccess.refused(VanillaPolicy.WITCH_HOSTILE);
        assertEquals(McaAction.Kind.REFUSE, VanillaPolicy.witchAction(hostile, "gift", false).kind());
        assertEquals(VanillaPolicy.WITCH_HOSTILE, VanillaPolicy.witchAction(hostile, "gift", false).reasonKey());
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.witchAction(TALKS, "gift", false).kind());
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.witchAction(TALKS, "apologize", false).kind());
        assertEquals(VanillaPolicy.WITCH_UNSUPPORTED, VanillaPolicy.witchAction(TALKS, "gift", true).reasonKey());
        for (String refused : new String[]{"follow", "stay", "move", "sethome", "setworkplace", "procreate", "trade"}) {
            McaAction action = VanillaPolicy.witchAction(TALKS, refused, false);
            assertEquals(McaAction.Kind.REFUSE, action.kind(), refused);
            assertEquals(VanillaPolicy.WITCH_UNSUPPORTED, action.reasonKey(), refused);
        }
    }

    @Test
    void specialMobsNamespaceMatchesOnlySpecialMobs() {
        assertTrue(VanillaPolicy.isSpecialMobsNamespace("specialmobs"));
        assertFalse(VanillaPolicy.isSpecialMobsNamespace("minecraft"));
        assertFalse(VanillaPolicy.isSpecialMobsNamespace("other"));
        assertFalse(VanillaPolicy.isSpecialMobsNamespace(null));
    }

    // ------------------------------------------------------------------------------------ illagers

    @Test
    void anIllagerIsHostileUntilItsAiIsProvablyOff() {
        assertFalse(VanillaPolicy.illagerAccess(true, false, false, false, false).allowed());
        assertFalse(VanillaPolicy.illagerAccess(true, true, true, false, false).allowed());
        assertFalse(VanillaPolicy.illagerAccess(true, true, false, true, false).allowed());
        assertFalse(VanillaPolicy.illagerAccess(true, true, false, false, true).allowed());
        assertTrue(VanillaPolicy.illagerAccess(true, true, false, false, false).allowed());
        assertEquals(VanillaPolicy.ACTOR_UNAVAILABLE,
                VanillaPolicy.illagerAccess(false, true, false, false, false).reasonKey());
        assertEquals(VanillaPolicy.ILLAGER_HOSTILE,
                VanillaPolicy.illagerAccess(true, false, false, false, false).reasonKey());
        assertTrue(VanillaPolicy.illagerAccess(true, false, false, false, false, true).allowed());
        assertFalse(VanillaPolicy.illagerAccess(true, false, true, false, false, true).allowed());
    }

    @Test
    void anIllagerActionAndDepartureFollowTheHostileContract() {
        SocialAccess hostile = SocialAccess.refused(VanillaPolicy.ILLAGER_HOSTILE);
        assertEquals(McaAction.Kind.REFUSE, VanillaPolicy.illagerAction(hostile, "gift", false).kind());
        assertEquals(VanillaPolicy.ILLAGER_HOSTILE, VanillaPolicy.illagerAction(hostile, "gift", false).reasonKey());
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.illagerAction(TALKS, "gift", false).kind());
        assertEquals(VanillaPolicy.ILLAGER_UNSUPPORTED, VanillaPolicy.illagerAction(TALKS, "gift", true).reasonKey());
        assertEquals(VanillaPolicy.ILLAGER_UNSUPPORTED, VanillaPolicy.illagerAction(TALKS, "follow", false).reasonKey());
        assertEquals(DepartureCause.PEACEFUL, VanillaPolicy.illagerDeparture(true, false));
        assertEquals(DepartureCause.DESPAWN, VanillaPolicy.illagerDeparture(false, true));
        assertEquals(DepartureCause.UNEXPLAINED, VanillaPolicy.illagerDeparture(false, false));
    }

    @Test
    void illagerMatchingIncludesCuratedHumanoidIllagersAndExcludesMinionsAndBeasts() {
        assertTrue(VanillaPolicy.isHumanoidDimensions(0.6F, 1.95F));
        assertFalse(VanillaPolicy.isHumanoidDimensions(1.95F, 2.2F));
        assertFalse(VanillaPolicy.isHumanoidDimensions(0.4F, 0.8F));

        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("illagerinvasion", "illagerinvasion", "provoker",
                VanillaPolicy.KNOWN_ILLAGER_INVASION, false, false, true, true, true));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("illagerinvasion", "illagerinvasion", "invoker",
                VanillaPolicy.KNOWN_ILLAGER_INVASION, false, false, true, true, true));
        assertFalse(VanillaPolicy.matchesModdedIllagerGroup("illagerinvasion", "illagerinvasion", "surrendered",
                VanillaPolicy.KNOWN_ILLAGER_INVASION, false, true, false, false, true));
        assertFalse(VanillaPolicy.matchesModdedIllagerGroup("illagerinvasion", "illagerinvasion", "invoker_fangs",
                VanillaPolicy.KNOWN_ILLAGER_INVASION, false, false, false, false, true));

        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("savage_and_ravage", "savage_and_ravage", "executioner",
                VanillaPolicy.KNOWN_SAVAGE_AND_RAVAGE, false, false, true, true, true));
        assertFalse(VanillaPolicy.matchesModdedIllagerGroup("savage_and_ravage", "savage_and_ravage", "creepie",
                VanillaPolicy.KNOWN_SAVAGE_AND_RAVAGE, false, true, false, false, true));

        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("takesapillage", "takesapillage", "legioner",
                VanillaPolicy.KNOWN_IT_TAKES_A_PILLAGE, false, false, true, true, true));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("friendsandfoes", "friendsandfoes", "iceologer",
                VanillaPolicy.KNOWN_FRIENDS_AND_FOES, false, false, true, true, true));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("enchantwithmob", "enchantwithmob", "enchanter",
                VanillaPolicy.KNOWN_ENCHANT_WITH_MOB, false, false, true, true, true));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("illageandspillage", "illageandspillage", "magispeller",
                VanillaPolicy.KNOWN_ILLAGE_AND_SPILLAGE, false, false, true, true, false));
        assertFalse(VanillaPolicy.matchesModdedIllagerGroup("illageandspillage", "illageandspillage", "absorber",
                VanillaPolicy.KNOWN_ILLAGE_AND_SPILLAGE, false, true, true, false, false));

        assertTrue(VanillaPolicy.matchesOtherIllager("illagerrevolutionmod", "blade_knight",
                false, false, false, true));
        assertTrue(VanillaPolicy.matchesOtherIllager("dungeons_mobs", "geomancer",
                false, false, false, true));
        assertTrue(VanillaPolicy.matchesOtherIllager("illager_additions", "spearman",
                false, false, false, true));
        assertTrue(VanillaPolicy.matchesOtherIllager("custom_illagers", "archmage",
                false, false, true, true));
        assertFalse(VanillaPolicy.matchesOtherIllager("minecraft", "pillager",
                false, false, true, true));
        assertFalse(VanillaPolicy.matchesOtherIllager("illagerinvasion", "surrendered",
                false, true, false, false));
        assertFalse(VanillaPolicy.matchesOtherIllager("illagerrevolutionmod", "wild_ravager",
                false, true, false, false));
    }

    @Test
    void vineryWinemakerAndMuleMatchOnlyTheirExactEntityIds() {
        assertTrue(VanillaPolicy.isVineryWinemaker("vinery", "wandering_winemaker"));
        assertFalse(VanillaPolicy.isVineryWinemaker("minecraft", "wandering_trader"));
        assertFalse(VanillaPolicy.isVineryWinemaker("vinery", "mule"));
        assertFalse(VanillaPolicy.isVineryWinemaker(null, "wandering_winemaker"));

        assertTrue(VanillaPolicy.isVineryMule("vinery", "mule"));
        assertFalse(VanillaPolicy.isVineryMule("minecraft", "trader_llama"));
        assertFalse(VanillaPolicy.isVineryMule("minecraft", "mule"));
        assertFalse(VanillaPolicy.isVineryMule("vinery", "wandering_winemaker"));
    }

    // --------------------------------------------------------------------------- iron's integrations

    @Test
    void ironsHostileCastersAndArtificeIllagersMatchAndExcludedEntitiesStayRejected() {
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("irons_spellbooks", "irons_spellbooks", "archevoker",
                VanillaPolicy.KNOWN_IRONS_SPELLBOOKS_HOSTILES, false, false, false, true, false));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("irons_spellbooks", "irons_spellbooks", "cultist",
                VanillaPolicy.KNOWN_IRONS_SPELLBOOKS_HOSTILES, false, false, false, true, false));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("irons_spellbooks", "irons_spellbooks", "magehunter_vindicator",
                VanillaPolicy.KNOWN_IRONS_SPELLBOOKS_HOSTILES, false, false, true, true, false));

        for (String excluded : new String[]{
                "priest", "apothecarist", "pyromancer", "cryomancer",
                "necromancer", "dead_king", "dead_king_corpse", "catacombs_zombie",
                "citadel_keeper", "fire_boss", "cursed_armor_stand", "frozen_humanoid",
                "ice_spider", "debug_wizard", "scapegoat", "spectral_steed",
                "summoned_vex", "summoned_zombie", "summoned_skeleton", "wisp", "root"}) {
            assertFalse(VanillaPolicy.matchesModdedIllagerGroup("irons_spellbooks", "irons_spellbooks", excluded,
                    VanillaPolicy.KNOWN_IRONS_SPELLBOOKS_HOSTILES, true, false, true, true, true), excluded);
            assertFalse(VanillaPolicy.matchesOtherIllager("irons_spellbooks", excluded, true, false, true, true), excluded);
        }

        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("irons_artifice", "irons_artifice", "illificer",
                VanillaPolicy.KNOWN_IRONS_ARTIFICE_ILLAGERS, false, false, true, true, true));
        assertTrue(VanillaPolicy.matchesModdedIllagerGroup("irons_artifice", "irons_artifice", "gunslinger",
                VanillaPolicy.KNOWN_IRONS_ARTIFICE_ILLAGERS, false, false, true, true, true));
        for (String excluded : new String[]{"bullet", "chain", "soul"}) {
            assertFalse(VanillaPolicy.matchesModdedIllagerGroup("irons_artifice", "irons_artifice", excluded,
                    VanillaPolicy.KNOWN_IRONS_ARTIFICE_ILLAGERS, true, false, true, true, true), excluded);
            assertFalse(VanillaPolicy.matchesOtherIllager("irons_artifice", excluded, true, false, true, true), excluded);
        }
    }

    @Test
    void ironsMerchantWizardsFollowVisitorRulesAndRefuseProvokedOrTradingInteraction() {
        assertTrue(VanillaPolicy.isIronsMerchantWizard("irons_spellbooks", "priest"));
        assertTrue(VanillaPolicy.isIronsMerchantWizard("irons_spellbooks", "apothecarist"));
        assertTrue(VanillaPolicy.isIronsMerchantWizard("irons_spellbooks", "pyromancer"));
        assertTrue(VanillaPolicy.isIronsMerchantWizard("irons_spellbooks", "cryomancer"));
        assertFalse(VanillaPolicy.isIronsMerchantWizard("irons_spellbooks", "archevoker"));
        assertFalse(VanillaPolicy.isIronsMerchantWizard("irons_spellbooks", "cultist"));

        assertTrue(VanillaPolicy.wizardAccess(true, false, false).allowed());
        assertEquals(VanillaPolicy.ACTOR_UNAVAILABLE, VanillaPolicy.wizardAccess(false, false, false).reasonKey());
        assertEquals(VanillaPolicy.WIZARD_HOSTILE, VanillaPolicy.wizardAccess(true, true, false).reasonKey());
        assertEquals(VanillaPolicy.WIZARD_TRADING, VanillaPolicy.wizardAccess(true, false, true).reasonKey());

        assertEquals(McaAction.Kind.NATIVE_TRADE, VanillaPolicy.wizardAction(TALKS, "trade", false).kind());
        assertEquals(VanillaPolicy.SETTLEMENT_OFF, VanillaPolicy.wizardAction(TALKS, "stay_in_village", false).reasonKey());
        assertEquals(McaAction.Kind.RESIDENT_ONLY, VanillaPolicy.wizardAction(TALKS, "follow", false).kind());
        assertEquals(McaAction.Kind.MCA, VanillaPolicy.wizardAction(TALKS, "gift", false).kind());
        assertEquals(McaAction.Kind.RESIDENT_ONLY, VanillaPolicy.wizardAction(TALKS, "gift", true).kind());
        assertEquals(VanillaPolicy.WIZARD_HOSTILE,
                VanillaPolicy.wizardAction(SocialAccess.refused(VanillaPolicy.WIZARD_HOSTILE), "gift", false).reasonKey());
    }

    // --------------------------------------------------------------------------- goety

    @Test
    void goetyHostileIllagersMatchAndExcludedBossesSummonsAndServantsStayRejected() {
        for (String illager : new String[]{
                "crusher", "storm_caster", "cryologer", "preacher",
                "piker", "sorcerer", "envioker", "inquillager", "conquillager"}) {
            assertTrue(VanillaPolicy.isKnownModdedIllager("goety", illager), illager);
            assertTrue(VanillaPolicy.matchesModdedIllagerGroup("goety", "goety", illager,
                    VanillaPolicy.KNOWN_GOETY_ILLAGERS, false, false, true, true, false), illager);
            assertFalse(VanillaPolicy.matchesOtherIllager("goety", illager, false, false, true, true), illager);
        }
        for (String excluded : new String[]{
                "minister", "vizier", "vizier_clone", "tormentor", "apostle",
                "crone", "heresiarch", "warlock", "heretic", "maverick", "reprobate",
                "ripper", "trampler", "armored_ravager", "hostile_redstone_golem",
                "hostile_redstone_monstrosity", "raid_boss_summon",
                "crusher_servant", "piker_servant", "storm_caster_servant", "cryologer_servant",
                "pillager_servant", "vindicator_servant", "evoker_servant",
                "bound_evoker", "bound_cryologer", "bound_storm_caster", "neollager", "prisoner"}) {
            assertFalse(VanillaPolicy.isKnownModdedIllager("goety", excluded), excluded);
            assertTrue(VanillaPolicy.isExcludedGoetyEntity("goety", excluded), excluded);
            assertFalse(VanillaPolicy.matchesModdedIllagerGroup("goety", "goety", excluded,
                    VanillaPolicy.KNOWN_GOETY_ILLAGERS, true, false, true, true, true), excluded);
            assertFalse(VanillaPolicy.matchesOtherIllager("goety", excluded, true, false, true, true), excluded);
        }
    }

    @Test
    void selfTradingIsNotTreatedAsBusyWhileOtherPlayerTradingRemainsLocked() {
        assertTrue(VanillaPolicy.traderAccess(true, false, false).allowed());
        assertEquals(VanillaPolicy.TRADER_TRADING, VanillaPolicy.traderAccess(true, false, true).reasonKey());
        assertTrue(VanillaPolicy.wizardAccess(true, false, false).allowed());
        assertEquals(VanillaPolicy.WIZARD_TRADING, VanillaPolicy.wizardAccess(true, false, true).reasonKey());
    }
}
