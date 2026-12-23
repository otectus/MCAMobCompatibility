package dev.otectus.mcamobcompat.bridge;

import dev.otectus.mcamobcompat.api.GuardGender;
import dev.otectus.mcamobcompat.character.CharacterState;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.OperationKind;
import dev.otectus.mcamobcompat.character.TransitionKind;
import dev.otectus.mcamobcompat.character.TransitionStage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins what schema 5 adds for vanilla characters: a departed record keeps why and when its actor left and,
 * for a person somebody could miss, an archive of the person; a civilian return that 0.3.0 wrote as
 * {@code suspended} loads as {@code released}; terminal records stay terminal; and only a record nobody
 * could ever have named is forgotten. Version 4 files are built by hand, as the other migration tests do.
 */
class DepartureSchemaTest {

    private static final UUID TRADER = UUID.fromString("00000000-0000-4000-8000-0000000000e1");
    private static final UUID PERSON = UUID.fromString("00000000-0000-4000-8000-0000000000e2");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-4000-8000-0000000000e3");
    private static final UUID RETURNED = UUID.fromString("00000000-0000-4000-8000-0000000000e4");

    /** A version 4 file with one active trader record and one record 0.3.0 settled as 'suspended'. */
    private static CompoundTag versionFourFile() {
        CompoundTag active = new CompoundTag();
        active.putUUID("UUID", TRADER);
        active.putString("Name", "Odile");
        active.putString("Gender", "female");
        active.putString("Personality", "");
        active.putLong("Created", 10L);
        active.putUUID("Proxy", PERSON);
        active.putBoolean("Seeded", true);
        active.putString("Adapter", "mcamobcompat:wandering_traders");
        active.putString("ActorType", "minecraft:wandering_trader");
        active.putString("Origin", "adopted_actor");
        active.putString("State", "active");
        active.putInt("Generation", 1);

        CompoundTag returned = new CompoundTag();
        returned.putUUID("UUID", RETURNED);
        returned.putString("Name", "Bram");
        returned.putString("Gender", "male");
        returned.putLong("Created", 20L);
        returned.putString("Adapter", "mcamobcompat:recruits");
        returned.putString("Origin", "enlisted_person");
        returned.putString("State", "suspended");
        returned.putInt("Generation", 2);

        ListTag guards = new ListTag();
        guards.add(active);
        guards.add(returned);
        CompoundTag file = new CompoundTag();
        file.putInt("Version", 4);
        file.put("Guards", guards);
        return file;
    }

    @Test
    void aVersionFourFileLoadsUnchangedWithReleaseReadAsReleased() {
        GuardIdentityData data = GuardIdentityData.load(versionFourFile());
        GuardIdentityData.Entry trader = data.find(TRADER);
        assertNotNull(trader);
        assertEquals(CharacterState.ACTIVE, trader.state());
        assertEquals(PERSON, trader.proxyUuid());
        assertNull(trader.departure(), "A record that never departed has no cause.");
        assertFalse(trader.hasArchive());
        assertEquals(CharacterState.RELEASED, data.find(RETURNED).state(),
                "0.3.0 wrote 'suspended' only for a civilian return; it is a release, not a switched-off integration.");
        assertTrue(data.isDirty(), "A migrated file is written back at the current version.");
        assertEquals(GuardIdentityData.SCHEMA_VERSION, data.save(new CompoundTag()).getInt("Version"));
    }

    @Test
    void aDepartureAndItsArchiveSurviveASave() {
        GuardIdentityData data = GuardIdentityData.load(versionFourFile());
        GuardIdentityData.Entry trader = data.find(TRADER);
        data.markDeparted(trader, DepartureCause.DEPARTURE, 500L);
        CompoundTag archive = new CompoundTag();
        archive.putInt("Version", GuardIdentityData.ARCHIVE_VERSION);
        archive.putUUID("Identity", PERSON);
        archive.put("Data", new CompoundTag());
        assertTrue(data.storeArchive(trader, archive));
        assertFalse(data.storeArchive(trader, archive), "An archive is written once.");
        data.markDeparted(trader, DepartureCause.UNEXPLAINED, 900L);

        GuardIdentityData.Entry reloaded = GuardIdentityData.load(data.save(new CompoundTag())).find(TRADER);
        assertEquals(CharacterState.DEPARTED, reloaded.state());
        assertEquals(DepartureCause.DEPARTURE, reloaded.departure(), "The first cause recorded is kept.");
        assertEquals(500L, reloaded.departedAt());
        assertTrue(reloaded.hasArchive());
        assertEquals(PERSON, reloaded.archive().getUUID("Identity"));
        assertFalse(reloaded.deceased(), "A departure is never a death.");
    }

    @Test
    void aDepartedRecordStaysDeparted() {
        GuardIdentityData data = GuardIdentityData.load(versionFourFile());
        GuardIdentityData.Entry trader = data.find(TRADER);
        data.markDeparted(trader, DepartureCause.DESPAWN, 1L);
        data.setState(trader, CharacterState.ACTIVE);
        assertEquals(CharacterState.DEPARTED, trader.state(), "Nothing revives a departed character.");
        data.linkProxy(trader, null);
        assertEquals(CharacterState.DEPARTED, trader.state(), "Ending the association is not a state change.");
        assertTrue(trader.state().isTerminal());
    }

    @Test
    void aDepartedRecordWithoutItsCauseSaysItDoesNotKnow() {
        CompoundTag file = versionFourFile();
        file.putInt("Version", 5);
        file.getList("Guards", 10).getCompound(0).putString("State", "departed");
        assertEquals(DepartureCause.UNEXPLAINED, GuardIdentityData.load(file).find(TRADER).departure());
    }

    @Test
    void onlyARecordNobodyCouldNameIsForgotten() {
        GuardIdentityData data = new GuardIdentityData();
        GuardIdentityData.Entry living = data.create(TRADER, "", GuardGender.MALE, "", 0L);
        assertFalse(data.forgetDisposable(living), "A living record is never forgotten.");

        data.markDeparted(living, DepartureCause.DESPAWN, 1L);
        data.addOperation(OperationKind.FINISH_DEPARTURE, TRADER, PERSON, null, 1, 1L, "pending", new CompoundTag());
        assertFalse(data.forgetDisposable(living), "Work still owed to it keeps it.");
        data.settleOperation(data.pendingOperation(OperationKind.FINISH_DEPARTURE, TRADER), "done", 2L);
        assertTrue(data.forgetDisposable(living));
        assertNull(data.find(TRADER));

        GuardIdentityData.Entry met = data.create(PERSON, "", GuardGender.FEMALE, "", 0L);
        data.markDeparted(met, DepartureCause.DEPARTURE, 1L);
        data.addHearts(met, PLAYER, 3);
        assertFalse(data.forgetDisposable(met), "A person with hearts on record is somebody's.");
        data.addHearts(met, PLAYER, -3);
        assertTrue(data.forgetDisposable(met),
                "A zero snapshot is nobody's standing (MCA can leave one on a villager nobody met).");

        GuardIdentityData.Entry archived = data.create(RETURNED, "", GuardGender.FEMALE, "", 0L);
        data.markDeparted(archived, DepartureCause.DEPARTURE, 1L);
        data.storeArchive(archived, new CompoundTag());
        assertFalse(data.forgetDisposable(archived), "A person whose archive was kept is never forgotten.");
    }

    @Test
    void aSettlementIsJournaledAndReleasesTheRecord() {
        GuardIdentityData data = GuardIdentityData.load(versionFourFile());
        GuardIdentityData.Entry trader = data.find(TRADER);
        UUID tx = data.beginTransition(trader, TransitionKind.SETTLE, TRADER, PLAYER, 30L, new CompoundTag());
        assertEquals(CharacterState.TRANSITIONING, trader.state());
        assertEquals(PERSON, trader.openTransition().identity(), "The transition names the person it is about.");
        data.advanceTransition(trader, tx, TransitionStage.ASSOCIATION_COMMITTED, null, 31L, "settling", null);
        data.linkProxy(trader, null);
        data.advanceTransition(trader, tx, TransitionStage.CLEANED, null, 31L, "settled", CharacterState.RELEASED);

        GuardIdentityData.Entry reloaded = GuardIdentityData.load(data.save(new CompoundTag())).find(TRADER);
        assertEquals(CharacterState.RELEASED, reloaded.state());
        assertNull(reloaded.proxyUuid());
        assertEquals(tx, reloaded.lastTransition());
        assertEquals(TransitionKind.SETTLE, reloaded.journal().get(reloaded.journal().size() - 1).kind());
    }

    @Test
    void rehabilitatesOnlyUnexplainedDeparturesAndPreservesArchive() {
        assertTrue(dev.otectus.mcamobcompat.character.CharacterDepartures.isActorProvenDeparture(DepartureCause.DESPAWN));
        assertTrue(dev.otectus.mcamobcompat.character.CharacterDepartures.isActorProvenDeparture(DepartureCause.PEACEFUL));
        assertTrue(dev.otectus.mcamobcompat.character.CharacterDepartures.isActorProvenDeparture(DepartureCause.DEPARTURE));
        assertFalse(dev.otectus.mcamobcompat.character.CharacterDepartures.isActorProvenDeparture(DepartureCause.UNEXPLAINED));
        assertFalse(dev.otectus.mcamobcompat.character.CharacterDepartures.isActorProvenDeparture(null));

        GuardIdentityData data = GuardIdentityData.load(versionFourFile());
        GuardIdentityData.Entry unexplained = data.find(TRADER);
        data.markDeparted(unexplained, DepartureCause.UNEXPLAINED, 700L);
        CompoundTag archive = new CompoundTag();
        archive.putInt("Version", GuardIdentityData.ARCHIVE_VERSION);
        archive.putUUID("Identity", PERSON);
        archive.put("Data", new CompoundTag());
        assertTrue(data.storeArchive(unexplained, archive));
        data.linkProxy(unexplained, null);
        assertEquals(CharacterState.DEPARTED, unexplained.state());

        assertTrue(data.rehabilitateUnexplainedDeparture(unexplained),
                "An unexplained departure must rehabilitate cleanly when its actor proves alive.");
        GuardIdentityData.Entry reloaded = GuardIdentityData.load(data.save(new CompoundTag())).find(TRADER);
        assertEquals(CharacterState.AWAITING_IDENTITY, reloaded.state());
        assertNull(reloaded.departure());
        assertEquals(0L, reloaded.departedAt());
        assertTrue(reloaded.hasArchive(), "Rehabilitation must preserve any stored archive.");

        // Proven departures and deceased records must never be rehabilitated.
        for (DepartureCause proven : new DepartureCause[]{
                DepartureCause.DESPAWN, DepartureCause.PEACEFUL, DepartureCause.DEPARTURE}) {
            GuardIdentityData check = new GuardIdentityData();
            GuardIdentityData.Entry e = check.create(UUID.randomUUID(), "", GuardGender.MALE, "", 1L);
            check.markDeparted(e, proven, 10L);
            assertFalse(check.rehabilitateUnexplainedDeparture(e),
                    "Proven departure " + proven + " must remain terminal.");
            assertEquals(CharacterState.DEPARTED, e.state());
        }
        GuardIdentityData deadData = new GuardIdentityData();
        GuardIdentityData.Entry dead = deadData.create(UUID.randomUUID(), "", GuardGender.FEMALE, "", 1L);
        deadData.markDeceased(dead.uuid(), 50L);
        assertFalse(deadData.rehabilitateUnexplainedDeparture(dead), "Deceased record must never rehabilitate.");
    }
}
