package dev.otectus.mcamobcompat.integration.workers;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Replays {@link WorkersBinding} against every audited Villager Workers jar (with the Recruits jar it
 * extends), each in a loader of its own that hides any development copy. Skipped without the jars, as on
 * NeoForge, where Workers has no build.
 */
class WorkersBindingProbeTest {

    @AfterEach
    void reset() {
        WorkersBinding.resetForProbe();
    }

    private static List<URL> jars(String... properties) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String property : properties) {
            for (String entry : System.getProperty(property, "").split(File.pathSeparator)) {
                if (!entry.isBlank()) {
                    Path path = Paths.get(entry.trim());
                    if (Files.isRegularFile(path)) {
                        urls.add(path.toUri().toURL());
                    }
                }
            }
        }
        return urls;
    }

    private static final class HidingLoader extends ClassLoader {
        HidingLoader(ClassLoader parent) {
            super(parent);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith("com.talhanation.")) {
                throw new ClassNotFoundException(name + " is hidden from the probe parent loader");
            }
            return super.loadClass(name, resolve);
        }
    }

    /**
     * Each Villager Workers build of the fleet ({@code workers_probe_versions}: 2.0.3 and 2.1.0), each in a loader
     * of its own beside the Recruits jar it extends, so two builds never shadow each other.
     */
    @Test
    void everyMemberBindsInEveryBuild() throws Exception {
        List<URL> workers = jars("mcamobcompat.probe.workers");
        Assumptions.assumeFalse(workers.isEmpty(), "No Villager Workers jar to probe; run via Gradle on Forge.");
        List<URL> recruits = jars("mcamobcompat.probe.recruits");
        for (URL build : workers) {
            WorkersBinding.resetForProbe();
            List<URL> all = new ArrayList<>();
            all.add(build);
            all.addAll(recruits);
            try (URLClassLoader loader = new URLClassLoader(all.toArray(URL[]::new),
                    new HidingLoader(WorkersBindingProbeTest.class.getClassLoader()))) {
                WorkersBinding.bindAgainst(loader);
                assertEquals(Map.of(), WorkersBinding.failures(), build + ": Villager Workers renamed or removed a bound member.");
                assertTrue(WorkersBinding.isAvailable(), build + " did not bind");
                for (String line : WorkersBinding.describeBindings()) {
                    assertTrue(line.endsWith(": ok"), build + " unbound: " + line);
                }
                // Workers' working state is read through isWorking(); its follow-state number is Workers'
                // own, kept in WorkersAdapter.WORKING and checked here against the shipped bytecode's intent.
                Class<?> worker = Class.forName("com.talhanation.workers.entities.AbstractWorkerEntity", false, loader);
                Method working = worker.getMethod("isWorking");
                assertEquals(boolean.class, working.getReturnType(), build + ": isWorking changed");
                assertEquals(6, WorkersAdapter.WORKING, "The adapter's working follow state drifted from Workers.");
                // The merchant's stall opens on a click that does not crouch: its entity is still the merchant.
                Class.forName("com.talhanation.workers.entities.MerchantEntity", false, loader);
                // Work area access checks must bind cleanly across both 2.0.3 and 2.1.0, and 2.1.0's Craftsman must
                // inherit AbstractWorkerEntity so currentWorkshopArea / getCurrentWorkArea remain reachable.
                Class<?> workArea = working.getReturnType() == boolean.class
                        ? worker.getMethod("getCurrentWorkArea").getReturnType() : null;
                assertTrue(workArea != null && workArea.getMethod("canPlayerSee",
                        net.minecraft.world.entity.player.Player.class).getReturnType() == boolean.class,
                        build + ": AbstractWorkAreaEntity#canPlayerSee missing");
                if (build.toString().contains("fs1nPpTf") || build.toString().contains("2.1.0")) {
                    Class<?> craftsman = Class.forName("com.talhanation.workers.entities.CraftsmanEntity", false, loader);
                    assertTrue(worker.isAssignableFrom(craftsman), build + ": CraftsmanEntity no longer extends AbstractWorkerEntity");
                }
            }
        }
        assertTrue(workers.size() >= 2, "The fleet lists fewer than the two audited Workers builds: " + workers);
    }
}
