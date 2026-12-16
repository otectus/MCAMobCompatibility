package dev.otectus.mcamobcompat;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.BuiltInPackSource;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddPackFindersEvent;
import java.nio.file.Path;
import java.util.Optional;

/** MCA 7.6 reads an object and 7.7 reads an array. Expose only the installed reader's format. */
@SuppressWarnings("removal")
@EventBusSubscriber(modid = McaMobCompat.MOD_ID, bus = EventBusSubscriber.Bus.MOD)
public final class ClothingPackFinder {
    private ClothingPackFinder() {}

    @SubscribeEvent
    public static void onAddPackFinders(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) return;
        var mods = ModList.get();
        var mod = mods.getModFileById(McaMobCompat.MOD_ID);
        var mca = mods.getModContainerById("mca");
        if (mod == null || mca.isEmpty()) return;
        String folder = mca.get().getModInfo().getVersion().toString().startsWith("7.6.") ? "clothing76" : "clothing77";
        event.addRepositorySource(consumer -> {
            var pack = createPack("mcamobcompat/clothing", mod.getFile().findResource(folder));
            if (pack != null) consumer.accept(pack);
        });
    }

    static Pack createPack(String packId, Path root) {
        // Built exactly the way NeoForge's own AddPackFindersEvent.addPackFinders builds one, minus
        // its KnownPack: that helper decides at event time, and this pack's answer is only true at
        // repository-build time. No known-pack entry, because the content a client is told to skip
        // syncing must be content it can be assumed to have, and this pack's presence depends on a
        // third mod.
        PackLocationInfo location = new PackLocationInfo(packId,
                Component.literal("MCA character outfits"),
                PackSource.BUILT_IN,
                Optional.empty());
        return Pack.readMetaAndCreate(location,
                BuiltInPackSource.fromName(path -> new PathPackResources(path, root)),
                PackType.SERVER_DATA,
                new PackSelectionConfig(true, Pack.Position.BOTTOM, false));
    }

}
