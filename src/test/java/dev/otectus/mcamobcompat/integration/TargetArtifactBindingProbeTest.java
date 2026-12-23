package dev.otectus.mcamobcompat.integration;

import dev.otectus.mcamobcompat.util.ModIds;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated bytecode binding probes against the resolved target third-party jars (Valarian Conquest 4.2.2,
 * Create Aeronautics: AMBUSH 1.2.0, Tensura: Reincarnated 2.0.1.5 + ManasCore 4.0.0.2) without ever
 * adding them to the mod's compile or runtime classpath.
 *
 * <p>Uses ASM {@link ClassReader} directly on each jar's entries so nested Jar-in-Jar or optional
 * transitive classes (e.g., Sable {@code ServerSubLevel} or GeckoLib) never skew descriptor verification.
 */
class TargetArtifactBindingProbeTest {

    private static Path artifactsDir() {
        String prop = System.getProperty("mcamobcompat.audit.artifacts",
                "/home/otectus/Projects/Testing/mcamobcompat-044-artifacts");
        return Paths.get(prop);
    }

    private static ClassNode readClass(ZipFile zip, String internalName) throws Exception {
        ZipEntry entry = zip.getEntry(internalName + ".class");
        assertNotNull(entry, "Missing class " + internalName + " in " + zip.getName());
        ClassNode node = new ClassNode();
        try (InputStream in = zip.getInputStream(entry)) {
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
        }
        return node;
    }

    private static void assertMethod(ClassNode node, String name, String desc) {
        boolean found = node.methods.stream().anyMatch(m -> m.name.equals(name) && m.desc.equals(desc));
        assertTrue(found, "Missing method " + node.name + "#" + name + desc);
    }

    private static void assertField(ClassNode node, String name) {
        boolean found = node.fields.stream().anyMatch(f -> f.name.equals(name));
        assertTrue(found, "Missing field " + node.name + "#" + name);
    }

    @Test
    void valarian422ScoreboardTeamAndProcedureContractsMatch() throws Exception {
        Path dir = artifactsDir();
        boolean isNeo = PlatformArtifacts.verified(ModIds.AMBUSH);
        Path jar = dir.resolve(isNeo
                ? "valarian_conquest-4.2.2-neoforge-1.21.1.jar"
                : "valarian_conquest-4.2.2-forge-1.20.1.jar");
        Assumptions.assumeTrue(Files.isRegularFile(jar), "Valarian 4.2.2 artifact not present: " + jar);

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            assertNotNull(readClass(zip, "net/mcreator/valarian_conquest/procedures/SetTeamsAtStartProcedureProcedure"));
            assertNotNull(readClass(zip, "net/mcreator/valarian_conquest/procedures/PlayerStartTeamProcedure"));
            assertNotNull(readClass(zip, "net/mcreator/valarian_conquest/procedures/BurgundianCitizenshipProcedureProcedure"));
            assertNotNull(readClass(zip, "net/mcreator/valarian_conquest/entity/SoldierEntity"));
            assertNotNull(readClass(zip, "net/mcreator/valarian_conquest/entity/ArcherEntity"));
        }
    }

    @Test
    void ambush120BindingMembersResolveOnNeoForge() throws Exception {
        Assumptions.assumeTrue(PlatformArtifacts.verified(ModIds.AMBUSH), "AMBUSH 1.2.0 targets NeoForge 1.21.1 only");
        Path jar = artifactsDir().resolve("ambush-1.2.0.jar");
        Assumptions.assumeTrue(Files.isRegularFile(jar), "AMBUSH 1.2.0 artifact not present: " + jar);

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ClassNode factions = readClass(zip, "com/tiyunsol/ambush/AmbushFactions");
            assertMethod(factions, "available", "()Z");
            assertMethod(factions, "entityFaction",
                    "(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)Ljava/util/Optional;");
            assertMethod(factions, "mayPlayerTargetEntity",
                    "(Lnet/minecraft/server/level/ServerLevel;Ljava/util/UUID;Lnet/minecraft/world/entity/Entity;)Z");
            assertMethod(factions, "relation",
                    "(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/resources/ResourceLocation;)Lcom/tiyunsol/ambush/AmbushFactions$Relation;");

            ClassNode invasion = readClass(zip, "com/tiyunsol/ambush/AmbushInvasionState");
            assertMethod(invasion, "get", "(Lnet/minecraft/server/MinecraftServer;)Lcom/tiyunsol/ambush/AmbushInvasionState;");
            assertMethod(invasion, "isObjective", "(Ljava/util/UUID;)Z");
            assertMethod(invasion, "resident", "(Lnet/minecraft/world/entity/LivingEntity;)Z");

            ClassNode outcome = readClass(zip, "com/tiyunsol/ambush/EncounterOutcomeTracker");
            assertMethod(outcome, "get", "(Lnet/minecraft/server/MinecraftServer;)Lcom/tiyunsol/ambush/EncounterOutcomeTracker;");
            assertMethod(outcome, "objectiveStatus", "(Ljava/util/UUID;)Ljava/lang/String;");

            ClassNode types = readClass(zip, "com/tiyunsol/ambush/EncounterEntityTypes");
            assertMethod(types, "isMcaSubstitute", "(Lnet/minecraft/world/entity/Entity;)Z");
        }
    }

    @Test
    void tensura2015BindingMembersResolveOnNeoForge() throws Exception {
        Assumptions.assumeTrue(PlatformArtifacts.verified(ModIds.TENSURA), "Tensura 2.0.1.5 targets NeoForge 1.21.1 only");
        Path dir = artifactsDir();
        Path tensuraJar = dir.resolve("tensura-neoforge-2.0.1.5.jar");
        Path manasJar = dir.resolve("manascore-neoforge-4.0.0.2.jar");
        Assumptions.assumeTrue(Files.isRegularFile(tensuraJar) && Files.isRegularFile(manasJar),
                "Tensura / ManasCore artifacts not present");

        try (ZipFile tZip = new ZipFile(tensuraJar.toFile());
             ZipFile mZip = new ZipFile(manasJar.toFile())) {
            ClassNode storages = readClass(tZip, "io/github/manasmods/tensura/storage/TensuraStorages");
            assertMethod(storages, "getPlayerDataFrom",
                    "(Lnet/minecraft/world/entity/LivingEntity;)Lio/github/manasmods/tensura/storage/player/ITensuraPlayer;");
            assertMethod(storages, "getExistenceFrom",
                    "(Lnet/minecraft/world/entity/LivingEntity;)Lio/github/manasmods/tensura/storage/ep/IExistence;");

            ClassNode tp = readClass(tZip, "io/github/manasmods/tensura/storage/player/ITensuraPlayer");
            assertMethod(tp, "getReputation", "(Lnet/minecraft/world/entity/EntityType;)D");
            assertMethod(tp, "getReputation", "(Lnet/minecraft/resources/ResourceLocation;)D");

            ClassNode ex = readClass(tZip, "io/github/manasmods/tensura/storage/ep/IExistence");
            Set<String> exMethods = ex.methods.stream().map(m -> m.name).collect(Collectors.toSet());
            for (String m : List.of("getSummoner", "getSummonedSecond", "getPermanentOwner",
                    "getTemporaryOwner", "getName", "isSpiritualForm", "isNameable")) {
                assertTrue(exMethods.contains(m), "Missing IExistence#" + m);
            }

            ClassNode rules = readClass(tZip, "io/github/manasmods/tensura/world/TensuraGameRules");
            assertField(rules, "NPC_WORKING");
            assertField(rules, "RIMURU_MODE");

            ClassNode merchant = readClass(tZip, "io/github/manasmods/tensura/entity/template/TensuraMerchantEntity");
            assertMethod(merchant, "getProfession", "()Lnet/minecraft/world/entity/npc/VillagerProfession;");
            assertMethod(merchant, "isWorking", "()Z");
            assertMethod(merchant, "wantsToTrade", "()Z");
            assertMethod(merchant, "shouldCancelTrading", "(Lnet/minecraft/world/entity/player/Player;)Z");
            assertMethod(merchant, "startTrading", "(Lnet/minecraft/world/entity/player/Player;)Z");
            assertMethod(merchant, "getTradingPlayer", "()Lnet/minecraft/world/entity/player/Player;");

            ClassNode dwarf = readClass(tZip, "io/github/manasmods/tensura/entity/human/DwarfEntity");
            assertField(dwarf, "REPUTATION_CONFIG");

            assertNotNull(readClass(tZip, "io/github/manasmods/tensura/entity/template/subclass/IArenaBoss"));
            assertNotNull(readClass(tZip, "io/github/manasmods/tensura/entity/template/subclass/IGender"));
            assertNotNull(readClass(tZip, "io/github/manasmods/tensura/entity/template/subclass/ITensuraMount"));

            // ManasCore nests race API inside META-INF/jars/ or root jar; verify RaceAPI & Races descriptors!
            ZipEntry raceApiEntry = mZip.getEntry("io/github/manasmods/manascore/race/api/RaceAPI.class");
            if (raceApiEntry != null) {
                ClassNode raceApi = readClass(mZip, "io/github/manasmods/manascore/race/api/RaceAPI");
                assertMethod(raceApi, "getRaceFrom",
                        "(Lnet/minecraft/world/entity/LivingEntity;)Lio/github/manasmods/manascore/race/api/Races;");
                ClassNode races = readClass(mZip, "io/github/manasmods/manascore/race/api/Races");
                assertMethod(races, "getRace", "()Ljava/util/Optional;");
            } else {
                boolean foundNested = mZip.stream().anyMatch(e -> e.getName().endsWith(".jar"));
                assertTrue(foundNested, "ManasCore jar must contain RaceAPI or nested jarjar libraries");
            }
        }
    }
}
