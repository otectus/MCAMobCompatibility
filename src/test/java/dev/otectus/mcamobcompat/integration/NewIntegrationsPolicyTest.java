package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.integration.vanilla.VanillaPolicy;
import dev.otectus.mcamobcompat.util.ModIds;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins entity allowlists, explicit exclusions, adapter ordering, fallback isolation, Valarian
 * per-player team hostility, Visiting Villagers non-settlement, and Bountiful Villager identifiers.
 */
class NewIntegrationsPolicyTest {

    @Test
    void magicRealmsCoversTavernkeepMercenariesAndBanditWhileExcludingUndeadTimAndCreatures() {
        assertTrue(NewIntegrationsPolicy.isMagicRealmsFriendlyPath(ModIds.MAGIC_REALMS, "tavernkeep"));
        assertTrue(NewIntegrationsPolicy.isMagicRealmsFriendlyPath(ModIds.MAGIC_REALMS, "mercenary"));
        for (String exclusive : new String[]{
                "alshanex_mercenary", "aliana_mercenary", "catas_mercenary", "amadeus_mercenary",
                "eden_mercenary", "lilac_mercenary", "jara_mercenary", "gojo_mojo_mercenary"}) {
            assertTrue(NewIntegrationsPolicy.isMagicRealmsFriendlyPath(ModIds.MAGIC_REALMS, exclusive), exclusive);
        }
        assertTrue(NewIntegrationsPolicy.isMagicRealmsHostilePath(ModIds.MAGIC_REALMS, "bandit"));

        for (String excluded : new String[]{
                "tim", "chuchu", "summoned_chuchu", "seat", "fizzle",
                "endermage", "floating_arrow", "chimera", "homing_ice_spike_runner"}) {
            assertFalse(NewIntegrationsPolicy.isMagicRealmsFriendlyPath(ModIds.MAGIC_REALMS, excluded), excluded);
            assertFalse(NewIntegrationsPolicy.isMagicRealmsHostilePath(ModIds.MAGIC_REALMS, excluded), excluded);
        }
    }

    @Test
    void huntersReturnValarianVisitingAndBountifulAllowlistsMatchAuditedEntities() {
        assertTrue(NewIntegrationsPolicy.isHuntersReturnPath(ModIds.HUNTERS_RETURN, "hunter"));
        assertFalse(NewIntegrationsPolicy.isHuntersReturnPath(ModIds.HUNTERS_RETURN, "boomerang"));

        for (String eligible : new String[]{"male_citizen", "female_citizen", "soldier", "archer"}) {
            assertTrue(NewIntegrationsPolicy.isValarianEligiblePath(ModIds.VALARIAN_CONQUEST, eligible), eligible);
        }
        for (String excluded : new String[]{
                "troll", "cannon", "ballista", "catapult", "battering_ram",
                "carriage", "drawbridge", "gate_entity", "wooden_gate"}) {
            assertFalse(NewIntegrationsPolicy.isValarianEligiblePath(ModIds.VALARIAN_CONQUEST, excluded), excluded);
        }

        for (String visitor : new String[]{"visitor", "baby_visitor", "wandering_visitor"}) {
            assertTrue(NewIntegrationsPolicy.isVisitingVillagersPath(ModIds.VISITING_VILLAGERS, visitor), visitor);
        }
        assertFalse(NewIntegrationsPolicy.isVisitingVillagersPath(ModIds.VISITING_VILLAGERS, "guard"));

        assertEquals("bountiful_npc:receptionist", NewIntegrationsPolicy.BOUNTIFUL_RECEPTIONIST_ID);
        assertTrue(NewIntegrationsPolicy.isBountifulBoardTag("bountiful_npc:board=12345"));
        assertFalse(NewIntegrationsPolicy.isBountifulBoardTag("bountiful_npc:other=12345"));
    }

    @Test
    void valarianFactionHostilityRemainsPerPlayerWithoutBecomingOutlaw() {
        UUID playerA = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
        UUID playerB = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

        // Unclaimed teamless citizen is peaceful to all players (rescuable / claimable).
        assertFalse(NewIntegrationsPolicy.isValarianHostileToPlayer(false, false, null, "", playerA, "Alpha"));
        assertFalse(NewIntegrationsPolicy.isValarianHostileToPlayer(false, false, null, "", playerB, "Beta"));

        // Soldier owned by playerA on team Alpha: friendly to Alpha, hostile to Beta and teamless players.
        assertFalse(NewIntegrationsPolicy.isValarianHostileToPlayer(true, false, playerA, "Alpha", playerA, "Alpha"));
        assertFalse(NewIntegrationsPolicy.isValarianHostileToPlayer(true, false, playerA, "Alpha", playerB, "Alpha"));
        assertTrue(NewIntegrationsPolicy.isValarianHostileToPlayer(true, false, playerA, "Alpha", playerB, "Beta"));
        assertTrue(NewIntegrationsPolicy.isValarianHostileToPlayer(true, false, playerA, "Alpha", playerB, ""));

        // Neutral team fighters are not faction-hostile unless actively targeting that player.
        assertFalse(NewIntegrationsPolicy.isValarianHostileToPlayer(true, false, null, "Neutral", playerB, "Beta"));
        assertTrue(NewIntegrationsPolicy.isValarianHostileToPlayer(true, true, null, "Neutral", playerB, "Beta"));
    }

    @Test
    void disabledNewIntegrationsNeverLeakToOtherIllagersCatchAllAndVisitorsNeverSettle() {
        for (String ns : new String[]{
                ModIds.MAGIC_REALMS, ModIds.HUNTERS_RETURN, ModIds.VALARIAN_CONQUEST,
                ModIds.VISITING_VILLAGERS, ModIds.BOUNTIFUL_NPC}) {
            assertFalse(VanillaPolicy.matchesOtherIllager(ns, "hunter", false, false, true, true), ns);
            assertFalse(VanillaPolicy.matchesOtherIllager(ns, "bandit", false, false, true, true), ns);
            assertFalse(VanillaPolicy.matchesOtherIllager(ns, "soldier", false, false, true, true), ns);
        }

        // Visiting Villagers guest policy refuses stay_in_village and offers zero stay dialogue answers.
        McaAction settleAttempt = VanillaPolicy.traderAction(SocialAccess.ALLOWED, "stay_in_village", false, false);
        assertEquals(McaAction.Kind.REFUSE, settleAttempt.kind());
        assertTrue(VanillaPolicy.traderAnswers(VanillaPolicy.MAIN_QUESTION, false).isEmpty());
    }

    @Test
    void newAdaptersPrecedVanillaIllagerAndGuardCatchAllsAndEliteTagsExist() throws IOException {
        Path projectDir = Paths.get(System.getProperty("mcamobcompat.projectDir", "."));
        String adaptersSrc = Files.readString(projectDir.resolve(
                "src/main/java/dev/otectus/mcamobcompat/character/NativeCharacterAdapters.java"),
                StandardCharsets.UTF_8);
        int mrIdx = adaptersSrc.indexOf("order.add(MagicRealmsAdapter.INSTANCE);");
        int mrHostileIdx = adaptersSrc.indexOf("order.add(MagicRealmsHostileAdapter.INSTANCE);");
        int hrIdx = adaptersSrc.indexOf("order.add(HuntersReturnAdapter.INSTANCE);");
        int vcIdx = adaptersSrc.indexOf("order.add(ValarianConquestAdapter.INSTANCE);");
        int vvIdx = adaptersSrc.indexOf("order.add(VisitingVillagersAdapter.INSTANCE);");
        int pillagerIdx = adaptersSrc.indexOf("order.add(PillagerAdapter.INSTANCE);");
        int guardIdx = adaptersSrc.indexOf("order.add(GuardVillagersAdapter.INSTANCE);");
        assertTrue(mrIdx > 0 && mrHostileIdx > mrIdx && hrIdx > mrHostileIdx && vcIdx > hrIdx
                && vvIdx > vcIdx && pillagerIdx > vvIdx && guardIdx > pillagerIdx);

        Path tagsBase = projectDir.resolve("src/main/resources/data/mcamobcompat/tags");
        Path tagDir = Files.isDirectory(tagsBase.resolve("entity_types"))
                ? tagsBase.resolve("entity_types") : tagsBase.resolve("entity_type");
        String elites = Files.readString(tagDir.resolve("surrender_elites.json"), StandardCharsets.UTF_8);
        String excluded = Files.readString(tagDir.resolve("surrender_excluded.json"), StandardCharsets.UTF_8);
        assertTrue(elites.contains("illagerinvasion:invoker"));
        assertTrue(elites.contains("irons_spellbooks:archevoker"));
        assertTrue(excluded.contains("magic_realms:tim") || excluded.contains("boss"));
    }
}
