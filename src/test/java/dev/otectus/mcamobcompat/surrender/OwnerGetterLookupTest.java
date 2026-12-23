package dev.otectus.mcamobcompat.surrender;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * S1 dedicated-server regression tests for surrender owner discovery, adapter failure isolation,
 * bounded chain walks, cycle detection, and fatal VM error preservation.
 */
class OwnerGetterLookupTest {

    public static class Owner {
    }

    public static class ClientOnly {
    }

    public static class Summon {
        private final Owner owner;

        public Summon() {
            this(null);
        }

        public Summon(Owner owner) {
            this.owner = owner;
        }

        public Owner getOwner() {
            return owner;
        }
    }

    public static class SummonWithClientMethod extends Summon {
        public SummonWithClientMethod() {
            super(null);
        }

        public SummonWithClientMethod(Owner owner) {
            super(owner);
        }

        public void draw(ClientOnly graphics) {
        }
    }

    public static class VehicleWithClientMethod {
        public void animatePaddle(ClientOnly modelPart) {
        }
    }

    public static class BrokenOptionalSummon {
        static final AtomicInteger CALLS = new AtomicInteger();

        public Owner getOwner() {
            CALLS.incrementAndGet();
            throw new NoClassDefFoundError("net/minecraft/client/model/geom/ModelPart");
        }
    }

    public static class FatalVmErrorSummon {
        public Owner getOwner() {
            throw new InternalError("simulated fatal VM error");
        }
    }

    public static class UuidSummon {
        private final UUID id;

        public UuidSummon(UUID id) {
            this.id = id;
        }

        public UUID getOwnerId() {
            return id;
        }
    }

    public static class NotOwned {
        public String getOwner() {
            return "";
        }
    }

    private static final class FakeActor {
        final UUID uuid;
        final Object serverSession;
        final boolean player;
        final boolean alive;
        final boolean removed;
        final boolean calm;
        FakeActor owner;

        FakeActor(UUID uuid, Object serverSession, boolean player, boolean alive, boolean removed, boolean calm) {
            this.uuid = uuid;
            this.serverSession = serverSession;
            this.player = player;
            this.alive = alive;
            this.removed = removed;
            this.calm = calm;
        }
    }

    /** Refuses {@link ClientOnly} the way Forge's RuntimeDistCleaner or a dedicated server JVM does. */
    private static final class ServerLoader extends ClassLoader {
        private final boolean throwLinkage;

        private ServerLoader(boolean throwLinkage) {
            super(OwnerGetterLookupTest.class.getClassLoader());
            this.throwLinkage = throwLinkage;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(ClientOnly.class.getName())) {
                if (throwLinkage) {
                    throw new NoClassDefFoundError(name.replace('.', '/'));
                }
                throw new RuntimeException("Attempted to load class " + name + " for invalid dist DEDICATED_SERVER");
            }
            if (!name.equals(SummonWithClientMethod.class.getName())
                    && !name.equals(VehicleWithClientMethod.class.getName())) {
                return super.loadClass(name, resolve);
            }
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                return loaded;
            }
            try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                byte[] bytes = in.readAllBytes();
                return defineClass(name, bytes, 0, bytes.length);
            } catch (IOException e) {
                throw new ClassNotFoundException(name, e);
            }
        }
    }

    @BeforeEach
    void resetCaches() {
        OwnerResolvers.clear();
        BrokenOptionalSummon.CALLS.set(0);
    }

    @Test
    void fallsBackToTheSuperclassWhenASignatureCannotBeLoadedOnDistCleaner() throws Exception {
        Class<?> type = new ServerLoader(false).loadClass(SummonWithClientMethod.class.getName());
        assertThrows(RuntimeException.class, () -> type.getMethod("getOwner"));
        Owner expected = new Owner();
        Object instance = type.getConstructor(Owner.class).newInstance(expected);
        OwnerResolvers.AdapterSpec adapter = new OwnerResolvers.AdapterSpec("test_summon", "test", List.of("getOwner"));
        assertSame(expected, OwnerResolvers.invokeAdapter(adapter, instance, Owner.class));
    }

    @Test
    void survivesNoClassDefFoundErrorOnVehicleClassAndCachesNegativeResult() throws Exception {
        Class<?> type = new ServerLoader(true).loadClass(VehicleWithClientMethod.class.getName());
        assertThrows(NoClassDefFoundError.class, () -> type.getMethod("getOwner"));
        Object ship = type.getConstructor().newInstance();
        OwnerResolvers.AdapterSpec adapter = new OwnerResolvers.AdapterSpec("test_vehicle", "smallships", List.of("getOwner"));
        assertNull(OwnerResolvers.invokeAdapter(adapter, ship, Owner.class));
        assertNull(OwnerResolvers.invokeAdapter(adapter, ship, Owner.class));
        assertEquals(1, OwnerResolvers.cacheSize());
    }

    @Test
    void failingOptionalResolverDegradesSafelyAndOnlyDisablesFailedAccessor() {
        OwnerResolvers.AdapterSpec adapter = new OwnerResolvers.AdapterSpec("broken_mod", "broken", List.of("getOwner"));
        BrokenOptionalSummon broken = new BrokenOptionalSummon();
        assertNull(OwnerResolvers.invokeAdapter(adapter, broken, Owner.class));
        assertNull(OwnerResolvers.invokeAdapter(adapter, broken, Owner.class));
        assertEquals(1, BrokenOptionalSummon.CALLS.get(), "Failed accessor must be disabled after first linkage failure");

        // A working class under the same adapter continues to resolve normally.
        Owner realOwner = new Owner();
        assertSame(realOwner, OwnerResolvers.invokeAdapter(adapter, new Summon(realOwner), Owner.class));
    }

    @Test
    void nullOwnerOnOneInstanceDoesNotDisableWorkingAccessor() {
        OwnerResolvers.AdapterSpec adapter = new OwnerResolvers.AdapterSpec("working", "working", List.of("getOwner"));
        assertNull(OwnerResolvers.invokeAdapter(adapter, new Summon(null), Owner.class));
        Owner owner = new Owner();
        assertSame(owner, OwnerResolvers.invokeAdapter(adapter, new Summon(owner), Owner.class));
    }

    @Test
    void supportsUuidGettersAndIgnoresUnrelatedReturnTypes() {
        UUID id = UUID.randomUUID();
        OwnerResolvers.AdapterSpec uuidAdapter = new OwnerResolvers.AdapterSpec("uuid_mod", "uuid", List.of("getOwnerId"));
        assertEquals(id, OwnerResolvers.invokeAdapter(uuidAdapter, new UuidSummon(id), Owner.class));

        OwnerResolvers.AdapterSpec wrongAdapter = new OwnerResolvers.AdapterSpec("wrong", "wrong", List.of("getOwner"));
        assertNull(OwnerResolvers.invokeAdapter(wrongAdapter, new NotOwned(), Owner.class));
    }

    @Test
    void fatalVmErrorsAreNeverSwallowed() {
        OwnerResolvers.AdapterSpec adapter = new OwnerResolvers.AdapterSpec("fatal", "fatal", List.of("getOwner"));
        assertThrows(VirtualMachineError.class,
                () -> OwnerResolvers.invokeAdapter(adapter, new FatalVmErrorSummon(), Owner.class));
    }

    @Test
    void ownerChainResolvesNestedSummonsDetectsCyclesAndValidatesServerState() {
        Object serverA = new Object();
        Object serverB = new Object();
        UUID sharedId = UUID.randomUUID();

        // Direct calm mob -> cancels
        FakeActor calmCaster = new FakeActor(sharedId, serverA, false, true, false, true);
        FakeActor directSpell = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        directSpell.owner = calmCaster;
        assertSame(calmCaster, resolveForServer(directSpell, serverA));

        // Nested: projectile -> minion -> calm caster -> cancels
        FakeActor minion = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        minion.owner = calmCaster;
        FakeActor arrow = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        arrow.owner = minion;
        assertSame(calmCaster, resolveForServer(arrow, serverA));

        // Retaliating / active / redeemed (calm = false) -> does NOT cancel
        FakeActor activeCaster = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        FakeActor activeSpell = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        activeSpell.owner = activeCaster;
        assertNull(resolveForServer(activeSpell, serverA));

        // Removed or dead calm actor -> does NOT cancel
        FakeActor removedCaster = new FakeActor(UUID.randomUUID(), serverA, false, true, true, true);
        FakeActor staleSpell = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        staleSpell.owner = removedCaster;
        assertNull(resolveForServer(staleSpell, serverA));

        // Reused UUID in different server session -> does NOT cancel
        FakeActor crossSessionSpell = new FakeActor(UUID.randomUUID(), serverB, false, true, false, false);
        crossSessionSpell.owner = calmCaster;
        assertNull(resolveForServer(crossSessionSpell, serverB));

        // Player owner -> does NOT cancel
        FakeActor player = new FakeActor(UUID.randomUUID(), serverA, true, true, false, true);
        FakeActor playerArrow = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        playerArrow.owner = player;
        assertNull(resolveForServer(playerArrow, serverA));

        // Cycle A -> B -> A -> terminates cleanly with null
        FakeActor cycleA = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        FakeActor cycleB = new FakeActor(UUID.randomUUID(), serverA, false, true, false, false);
        cycleA.owner = cycleB;
        cycleB.owner = cycleA;
        assertNull(resolveForServer(cycleA, serverA));

        // Clear resets caches cleanly
        OwnerResolvers.clear();
        assertEquals(0, OwnerResolvers.cacheSize());
        assertTrue(OwnerResolvers.OPTIONAL_ADAPTERS.stream().noneMatch(a -> "smallships".equals(a.namespace())));
    }

    private static FakeActor resolveForServer(FakeActor start, Object expectedServer) {
        return OwnerResolvers.resolveChain(
                start,
                a -> a.owner,
                a -> a.player,
                a -> !a.player && a.alive && !a.removed && a.serverSession == expectedServer && a.calm);
    }
}
