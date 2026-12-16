package dev.otectus.mcamobcompat;

import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.resource.PathPackResources;
import java.nio.file.Path;

/** MCA 7.6 reads an object and 7.7 reads an array. Expose only the installed reader's format. */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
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
        return Pack.readMetaAndCreate(packId,
                Component.literal("MCA character outfits"),
                true,
                id -> new PathPackResources(id, true, root),
                PackType.SERVER_DATA,
                Pack.Position.BOTTOM,
                PackSource.BUILT_IN);
    }

}
