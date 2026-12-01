package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The client's own {@code [rendering] nativeRenderTypes}: entity types this client always draws with their
 * own mod's renderer, for a type whose model or animations another client mod handles in a way the MCA
 * appearance cannot follow. A visual preference of this client only; it changes nothing on the server.
 *
 * <p>Read on every actor's frame, so the list is parsed once into a set and parsed again only when the config
 * hands back a different list (a reload). An entry that is not an entity id is logged once and ignored.
 */
final class NativeRenderTypes {

    private static List<? extends String> parsed;
    private static Set<ResourceLocation> types = Set.of();

    private NativeRenderTypes() {
    }

    /** Whether this client draws this actor type natively, whatever the server allows. */
    static boolean drawnNatively(EntityType<?> type) {
        List<? extends String> configured = ConfigAccess.strings(McaMobCompatConfig.CLIENT.nativeRenderTypes, List.of());
        if (configured != parsed) {
            Set<ResourceLocation> next = new HashSet<>();
            for (String entry : configured) {
                ResourceLocation id = entry == null ? null : ResourceLocation.tryParse(entry.trim());
                if (id == null) {
                    McaMobCompat.LOGGER.warn("rendering.nativeRenderTypes: '{}' is not an entity id; ignored.", entry);
                } else {
                    next.add(id);
                }
            }
            types = Set.copyOf(next);
            parsed = configured;
        }
        return !types.isEmpty() && types.contains(EntityType.getKey(type));
    }
}
