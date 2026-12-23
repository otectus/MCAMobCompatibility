package dev.otectus.mcamobcompat.destiny;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Datapack reload listener loading schema-1 settlement start rules from
 * {@code data/<namespace>/mcamobcompat/starts/<path>.json} (NeoForge 1.21.1).
 */
@EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class SettlementRuleLoader extends SimpleJsonResourceReloadListener {

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    public static final String DIRECTORY = "mcamobcompat/starts";

    public SettlementRuleLoader() {
        super(GSON, DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new SettlementRuleLoader());
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> entries, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, SettlementRule> loaded = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        for (Map.Entry<ResourceLocation, JsonElement> entry : entries.entrySet()) {
            ResourceLocation id = entry.getKey();
            JsonElement elem = entry.getValue();
            if (!elem.isJsonObject()) {
                errors.add(id + " ($): expected JSON object");
                continue;
            }
            JsonObject obj = elem.getAsJsonObject();
            SettlementRule.ParseResult res = SettlementRule.parseJson(id, obj);
            if (!res.ok()) {
                errors.add(id + " (" + res.errorField() + "): " + res.errorReason());
                continue;
            }
            loaded.put(id, res.rule());
        }
        SettlementCatalog.publishDatapackRules(loaded, errors);
        SettlementLocator.invalidateCache();
        SettlementStartCoordinator.onCatalogReloaded();
        if (!errors.isEmpty()) {
            for (String err : errors) {
                McaMobCompat.LOGGER.warn("[SettlementStarts] Rejected datapack rule: {}", err);
            }
        }
        McaMobCompat.LOGGER.info("[SettlementStarts] Loaded {} datapack rule(s) ({} rejected), catalog rev {}.",
                loaded.size(), errors.size(), SettlementCatalog.revision());
    }
}
