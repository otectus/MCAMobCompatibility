package dev.otectus.mcamobcompat.event;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.character.RoleDialogue;
import dev.otectus.mcamobcompat.character.SurrenderDialogue;
import dev.otectus.mcamobcompat.classification.ClassificationCache;
import dev.otectus.mcamobcompat.destiny.SettlementRuleLoader;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Drops the classification cache whenever the tags behind it change.
 *
 * <p>{@code TagsUpdatedEvent} is the right hook rather than {@code AddReloadListenerEvent}: tags are
 * precisely what is cached, and this fires after they are bound, on world load and on every
 * {@code /reload}. It also means the empty answers computed before any tags existed are thrown away
 * rather than becoming permanent.
 */
@Mod.EventBusSubscriber(modid = McaMobCompat.MOD_ID)
public final class ClassificationReloadHandler {

    private ClassificationReloadHandler() {
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new SettlementRuleLoader());
    }

    @SubscribeEvent
    public static void onTagsUpdated(TagsUpdatedEvent event) {
        int dropped = ClassificationCache.size();
        ClassificationCache.invalidate();
        // Which adapter claims a type rests on the guard tag too.
        NativeCharacterAdapters.invalidate();
        if (event.getUpdateCause() == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            RoleDialogue.extend();
            SurrenderDialogue.extend();
        }
        McaMobCompat.LOGGER.debug("Tags updated; dropped {} cached entity classification(s).", dropped);
    }
}
