package dev.otectus.mcamobcompat.surrender;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The spawn check must survive entities that declare client-only types in public methods. */
class OwnerGetterLookupTest {

    public static class Owner {
    }

    public static class ClientOnly {
    }

    public static class Summon {
        public Owner getOwner() {
            return null;
        }
    }

    public static class SummonWithClientMethod extends Summon {
        public void draw(ClientOnly graphics) {
        }
    }

    public static class NotOwned {
        public String getOwner() {
            return "";
        }
    }

    /** Refuses {@link ClientOnly} the way Forge's RuntimeDistCleaner does on a dedicated server. */
    private static final class ServerLoader extends ClassLoader {
        private ServerLoader() {
            super(OwnerGetterLookupTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(ClientOnly.class.getName())) {
                throw new RuntimeException("Attempted to load class " + name + " for invalid dist DEDICATED_SERVER");
            }
            if (!name.equals(SummonWithClientMethod.class.getName())) {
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

    @Test
    void fallsBackToTheSuperclassWhenASignatureCannotBeLoaded() throws Exception {
        Class<?> type = new ServerLoader().loadClass(SummonWithClientMethod.class.getName());
        assertThrows(RuntimeException.class, () -> type.getMethod("getOwner"));
        assertEquals(Summon.class.getMethod("getOwner"), OwnerGetters.find(type, Owner.class).orElseThrow());
    }

    @Test
    void ignoresGettersThatDoNotReturnAnOwner() {
        assertTrue(OwnerGetters.find(NotOwned.class, Owner.class).isEmpty());
        assertTrue(OwnerGetters.find(Object.class, Owner.class).isEmpty());
        assertTrue(OwnerGetters.find(Summon.class, Owner.class).isPresent());
    }
}
