package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;

/**
 * Sound classification, family matching, client category toggles, and MCA voice mapping.
 *
 * <p>Kept free of client/loader event classes so all rules are pinned by unit tests on both
 * loaders without Minecraft running.
 */
public final class CharacterVoices {

    public enum SoundKind {
        AMBIENT,
        HURT,
        DEATH,
        YES,
        NO,
        CELEBRATE
    }

    public enum SoundFamily {
        GUARD,
        VILLAGER,
        GENERIC,
        WANDERING_TRADER,
        PILLAGER,
        WITCH,
        ILLAGER,
        MODDED_ILLAGER,
        HOSTILE,
        SEA_DWELLER,
        PIGLIN,
        RIBBIT,
        KOBOLD,
        DWARF,
        GOBLIN,
        VALARIAN,
        VISITOR,
        FANTASY_KNIGHTS
    }

    public enum VoiceCategory {
        GUARD_VILLAGERS,
        RECRUITS,
        WORKERS,
        WANDERING_TRADERS,
        PILLAGERS,
        WITCHES,
        ILLAGERS,
        IRONS_WIZARDS,
        SEA_DWELLERS,
        RIBBITS,
        GUARD_RIBBITS,
        KOBOLDS,
        DWARFS_TYRANNY,
        GOBLINS_TYRANNY,
        MAGIC_REALMS,
        HUNTERS_RETURN,
        VALARIAN_CONQUEST,
        VISITING_VILLAGERS,
        FANTASY_KNIGHTS,
        MILLAGER
    }

    public record Classification(SoundKind kind, SoundFamily family, String namespace, String entityHint) {
    }

    private static final ResourceLocation MALE_HURT = McaMobCompat.location(ModIds.MCA, "villager.male.hurt");
    private static final ResourceLocation FEMALE_HURT = McaMobCompat.location(ModIds.MCA, "villager.female.hurt");
    private static final ResourceLocation MALE_SCREAM = McaMobCompat.location(ModIds.MCA, "villager.male.scream");
    private static final ResourceLocation FEMALE_SCREAM = McaMobCompat.location(ModIds.MCA, "villager.female.scream");
    private static final ResourceLocation MALE_YES = McaMobCompat.location(ModIds.MCA, "villager.male.yes");
    private static final ResourceLocation FEMALE_YES = McaMobCompat.location(ModIds.MCA, "villager.female.yes");
    private static final ResourceLocation MALE_NO = McaMobCompat.location(ModIds.MCA, "villager.male.no");
    private static final ResourceLocation FEMALE_NO = McaMobCompat.location(ModIds.MCA, "villager.female.no");
    private static final ResourceLocation MALE_SNORE = McaMobCompat.location(ModIds.MCA, "villager.male.snore");
    private static final ResourceLocation FEMALE_SNORE = McaMobCompat.location(ModIds.MCA, "villager.female.snore");
    private static final ResourceLocation MALE_CELEBRATE = McaMobCompat.location(ModIds.MCA, "villager.male.celebrate");
    private static final ResourceLocation FEMALE_CELEBRATE = McaMobCompat.location(ModIds.MCA, "villager.female.celebrate");
    private static final ResourceLocation VANILLA_VILLAGER_AMBIENT = McaMobCompat.location("minecraft", "entity.villager.ambient");
    private static final ResourceLocation VANILLA_VILLAGER_HURT = McaMobCompat.location("minecraft", "entity.villager.hurt");
    private static final ResourceLocation VANILLA_VILLAGER_DEATH = McaMobCompat.location("minecraft", "entity.villager.death");
    private static final ResourceLocation VANILLA_VILLAGER_YES = McaMobCompat.location("minecraft", "entity.villager.yes");
    private static final ResourceLocation VANILLA_VILLAGER_NO = McaMobCompat.location("minecraft", "entity.villager.no");
    private static final ResourceLocation VANILLA_VILLAGER_CELEBRATE = McaMobCompat.location("minecraft", "entity.villager.celebrate");

    private static final Map<ResourceLocation, Classification> EXACT_SOUNDS = Map.ofEntries(
            // Guard Villagers
            entry(ModIds.GUARD_VILLAGERS, "entity.guard.ambient", SoundKind.AMBIENT, SoundFamily.GUARD, "guard"),
            entry(ModIds.GUARD_VILLAGERS, "entity.guard.hurt", SoundKind.HURT, SoundFamily.GUARD, "guard"),
            entry(ModIds.GUARD_VILLAGERS, "entity.guard.death", SoundKind.DEATH, SoundFamily.GUARD, "guard"),
            entry(ModIds.GUARD_VILLAGERS, "entity.guard.yes", SoundKind.YES, SoundFamily.GUARD, "guard"),
            entry(ModIds.GUARD_VILLAGERS, "entity.guard.no", SoundKind.NO, SoundFamily.GUARD, "guard"),
            // Vanilla villager & Recruits/Workers fallback
            entry("minecraft", "entity.villager.ambient", SoundKind.AMBIENT, SoundFamily.VILLAGER, "villager"),
            entry("minecraft", "entity.villager.hurt", SoundKind.HURT, SoundFamily.VILLAGER, "villager"),
            entry("minecraft", "entity.villager.death", SoundKind.DEATH, SoundFamily.VILLAGER, "villager"),
            entry("minecraft", "entity.villager.yes", SoundKind.YES, SoundFamily.VILLAGER, "villager"),
            entry("minecraft", "entity.villager.no", SoundKind.NO, SoundFamily.VILLAGER, "villager"),
            entry("minecraft", "entity.villager.trade", SoundKind.AMBIENT, SoundFamily.VILLAGER, "villager"),
            entry("minecraft", "entity.generic.hurt", SoundKind.HURT, SoundFamily.GENERIC, "generic"),
            entry("minecraft", "entity.generic.death", SoundKind.DEATH, SoundFamily.GENERIC, "generic"),
            entry("minecraft", "entity.hostile.hurt", SoundKind.HURT, SoundFamily.HOSTILE, "hostile"),
            entry("minecraft", "entity.hostile.death", SoundKind.DEATH, SoundFamily.HOSTILE, "hostile"),
            // Wandering Trader
            entry("minecraft", "entity.wandering_trader.ambient", SoundKind.AMBIENT, SoundFamily.WANDERING_TRADER, "wandering_trader"),
            entry("minecraft", "entity.wandering_trader.hurt", SoundKind.HURT, SoundFamily.WANDERING_TRADER, "wandering_trader"),
            entry("minecraft", "entity.wandering_trader.death", SoundKind.DEATH, SoundFamily.WANDERING_TRADER, "wandering_trader"),
            entry("minecraft", "entity.wandering_trader.yes", SoundKind.YES, SoundFamily.WANDERING_TRADER, "wandering_trader"),
            entry("minecraft", "entity.wandering_trader.no", SoundKind.NO, SoundFamily.WANDERING_TRADER, "wandering_trader"),
            entry("minecraft", "entity.wandering_trader.trade", SoundKind.AMBIENT, SoundFamily.WANDERING_TRADER, "wandering_trader"),
            // Piglin (reused by Iron's Apothecarist) and Iron's merchant wizards
            entry("minecraft", "entity.piglin.ambient", SoundKind.AMBIENT, SoundFamily.PIGLIN, "piglin"),
            entry("minecraft", "entity.piglin.hurt", SoundKind.HURT, SoundFamily.PIGLIN, "piglin"),
            entry("minecraft", "entity.piglin.death", SoundKind.DEATH, SoundFamily.PIGLIN, "piglin"),
            entry("minecraft", "entity.piglin.admiring_item", SoundKind.YES, SoundFamily.PIGLIN, "piglin"),
            entry("minecraft", "entity.piglin.jealous", SoundKind.NO, SoundFamily.PIGLIN, "piglin"),
            entry("minecraft", "entity.piglin_brute.angry", SoundKind.NO, SoundFamily.PIGLIN, "piglin_brute"),
            entry(ModIds.IRONS_SPELLBOOKS, "entity.generic.trader.yes", SoundKind.YES, SoundFamily.MODDED_ILLAGER, "trader"),
            entry(ModIds.IRONS_SPELLBOOKS, "entity.generic.trader.no", SoundKind.NO, SoundFamily.MODDED_ILLAGER, "trader"),
            // Pillager
            entry("minecraft", "entity.pillager.ambient", SoundKind.AMBIENT, SoundFamily.PILLAGER, "pillager"),
            entry("minecraft", "entity.pillager.hurt", SoundKind.HURT, SoundFamily.PILLAGER, "pillager"),
            entry("minecraft", "entity.pillager.death", SoundKind.DEATH, SoundFamily.PILLAGER, "pillager"),
            entry("minecraft", "entity.pillager.celebrate", SoundKind.CELEBRATE, SoundFamily.PILLAGER, "pillager"),
            // Witch
            entry("minecraft", "entity.witch.ambient", SoundKind.AMBIENT, SoundFamily.WITCH, "witch"),
            entry("minecraft", "entity.witch.hurt", SoundKind.HURT, SoundFamily.WITCH, "witch"),
            entry("minecraft", "entity.witch.death", SoundKind.DEATH, SoundFamily.WITCH, "witch"),
            entry("minecraft", "entity.witch.celebrate", SoundKind.CELEBRATE, SoundFamily.WITCH, "witch"),
            // Vanilla Illagers (Vindicator, Evoker, Illusioner)
            entry("minecraft", "entity.vindicator.ambient", SoundKind.AMBIENT, SoundFamily.ILLAGER, "vindicator"),
            entry("minecraft", "entity.vindicator.hurt", SoundKind.HURT, SoundFamily.ILLAGER, "vindicator"),
            entry("minecraft", "entity.vindicator.death", SoundKind.DEATH, SoundFamily.ILLAGER, "vindicator"),
            entry("minecraft", "entity.vindicator.celebrate", SoundKind.CELEBRATE, SoundFamily.ILLAGER, "vindicator"),
            entry("minecraft", "entity.evoker.ambient", SoundKind.AMBIENT, SoundFamily.ILLAGER, "evoker"),
            entry("minecraft", "entity.evoker.hurt", SoundKind.HURT, SoundFamily.ILLAGER, "evoker"),
            entry("minecraft", "entity.evoker.death", SoundKind.DEATH, SoundFamily.ILLAGER, "evoker"),
            entry("minecraft", "entity.evoker.celebrate", SoundKind.CELEBRATE, SoundFamily.ILLAGER, "evoker"),
            entry("minecraft", "entity.illusioner.ambient", SoundKind.AMBIENT, SoundFamily.ILLAGER, "illusioner"),
            entry("minecraft", "entity.illusioner.hurt", SoundKind.HURT, SoundFamily.ILLAGER, "illusioner"),
            entry("minecraft", "entity.illusioner.death", SoundKind.DEATH, SoundFamily.ILLAGER, "illusioner"),
            entry("minecraft", "entity.illusioner.celebrate", SoundKind.CELEBRATE, SoundFamily.ILLAGER, "illusioner"),
            // Sea Dwellers Mermorphs (ambient/hurt/death use vanilla squid, glow squid & guardian sounds)
            entry("minecraft", "entity.squid.ambient", SoundKind.AMBIENT, SoundFamily.SEA_DWELLER, "squid"),
            entry("minecraft", "entity.glow_squid.ambient", SoundKind.AMBIENT, SoundFamily.SEA_DWELLER, "glow_squid"),
            entry("minecraft", "entity.guardian.hurt", SoundKind.HURT, SoundFamily.SEA_DWELLER, "guardian"),
            entry("minecraft", "entity.guardian.death", SoundKind.DEATH, SoundFamily.SEA_DWELLER, "guardian"),
            // Ribbits (voices only; music instruments and step sounds stay native)
            entry(ModIds.RIBBITS, "entity.ribbit.ambient", SoundKind.AMBIENT, SoundFamily.RIBBIT, "ribbit"),
            entry(ModIds.RIBBITS, "entity.ribbit.hurt", SoundKind.HURT, SoundFamily.RIBBIT, "ribbit"),
            entry(ModIds.RIBBITS, "entity.ribbit.death", SoundKind.DEATH, SoundFamily.RIBBIT, "ribbit"),
            // Kobolds! (voices/trade only; music_kobblestone stays native)
            entry(ModIds.KOBOLDS, "kobold_idle", SoundKind.AMBIENT, SoundFamily.KOBOLD, "kobold"),
            entry(ModIds.KOBOLDS, "kobold_hurt", SoundKind.HURT, SoundFamily.KOBOLD, "kobold"),
            entry(ModIds.KOBOLDS, "kobold_death", SoundKind.DEATH, SoundFamily.KOBOLD, "kobold"),
            entry(ModIds.KOBOLDS, "kobold_purr", SoundKind.YES, SoundFamily.KOBOLD, "kobold"),
            entry(ModIds.KOBOLDS, "kobold_trade", SoundKind.YES, SoundFamily.KOBOLD, "kobold"),
            entry(ModIds.KOBOLDS, "kobold_yip", SoundKind.CELEBRATE, SoundFamily.KOBOLD, "kobold"),
            // Dwarf's Tyranny (voices only)
            entry(ModIds.DWARFS_TYRANNY, "dwarf_idle", SoundKind.AMBIENT, SoundFamily.DWARF, "dwarf"),
            entry(ModIds.DWARFS_TYRANNY, "dwarf_hurt", SoundKind.HURT, SoundFamily.DWARF, "dwarf"),
            entry(ModIds.DWARFS_TYRANNY, "dwarf_death", SoundKind.DEATH, SoundFamily.DWARF, "dwarf"),
            entry(ModIds.DWARFS_TYRANNY, "dwarf_no", SoundKind.NO, SoundFamily.DWARF, "dwarf"),
            entry(ModIds.DWARFS_TYRANNY, "dwarf_aggressive", SoundKind.NO, SoundFamily.DWARF, "dwarf"),
            // Goblin's Tyranny (vocals only; bard_music and ambient mechanics stay native)
            entry(ModIds.GOBLINS_TYRANNY, "bartender_idle", SoundKind.AMBIENT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "merchant_idle", SoundKind.AMBIENT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "merchant_hurt", SoundKind.HURT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "merchant_death", SoundKind.DEATH, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "merchant_die", SoundKind.DEATH, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "minigob_idle", SoundKind.AMBIENT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "minigob_hurt", SoundKind.HURT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "goblin_idle", SoundKind.AMBIENT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "goblin_hurt", SoundKind.HURT, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "goblin_death", SoundKind.DEATH, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "mid_goblin_death", SoundKind.DEATH, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "blacksmith_no", SoundKind.NO, SoundFamily.GOBLIN, "goblin"),
            entry(ModIds.GOBLINS_TYRANNY, "bard_em11", SoundKind.HURT, SoundFamily.GOBLIN, "goblin"),
            // Hunter's Return (hunter illager voices)
            entry(ModIds.HUNTERS_RETURN, "mob.hunterillager.idle", SoundKind.AMBIENT, SoundFamily.MODDED_ILLAGER, "hunter"),
            entry(ModIds.HUNTERS_RETURN, "mob.hunterillager.hurt", SoundKind.HURT, SoundFamily.MODDED_ILLAGER, "hunter"),
            entry(ModIds.HUNTERS_RETURN, "mob.hunterillager.death", SoundKind.DEATH, SoundFamily.MODDED_ILLAGER, "hunter"),
            entry(ModIds.HUNTERS_RETURN, "mob.hunterillager.cheer", SoundKind.CELEBRATE, SoundFamily.MODDED_ILLAGER, "hunter"),
            entry(ModIds.HUNTERS_RETURN, "mob.hunterillager.laugh", SoundKind.CELEBRATE, SoundFamily.MODDED_ILLAGER, "hunter"),
            // Valarian Conquest (eligible citizens & soldiers/archers only; troll/orc/draugr excluded)
            entry(ModIds.VALARIAN_CONQUEST, "malehmm", SoundKind.AMBIENT, SoundFamily.VALARIAN, "male"),
            entry(ModIds.VALARIAN_CONQUEST, "malehurt", SoundKind.HURT, SoundFamily.VALARIAN, "male"),
            entry(ModIds.VALARIAN_CONQUEST, "maledie", SoundKind.DEATH, SoundFamily.VALARIAN, "male"),
            entry(ModIds.VALARIAN_CONQUEST, "femalehmm", SoundKind.AMBIENT, SoundFamily.VALARIAN, "female"),
            entry(ModIds.VALARIAN_CONQUEST, "femalehurt", SoundKind.HURT, SoundFamily.VALARIAN, "female"),
            entry(ModIds.VALARIAN_CONQUEST, "femaledie", SoundKind.DEATH, SoundFamily.VALARIAN, "female"),
            entry(ModIds.VALARIAN_CONQUEST, "hurt", SoundKind.HURT, SoundFamily.VALARIAN, "generic"),
            entry(ModIds.VALARIAN_CONQUEST, "death", SoundKind.DEATH, SoundFamily.VALARIAN, "generic"),
            // Visiting Villagers
            entry(ModIds.VISITING_VILLAGERS, "entity.visitor.pillager_yes", SoundKind.YES, SoundFamily.VISITOR, "visitor"),
            entry(ModIds.VISITING_VILLAGERS, "entity.visitor.pillager_no", SoundKind.NO, SoundFamily.VISITOR, "visitor"),
            entry(ModIds.VISITING_VILLAGERS, "entity.visitor.piglin_yes", SoundKind.YES, SoundFamily.VISITOR, "visitor"),
            entry(ModIds.VISITING_VILLAGERS, "entity.visitor.piglin_no", SoundKind.NO, SoundFamily.VISITOR, "visitor")
    );

    private CharacterVoices() {
    }

    private static Map.Entry<ResourceLocation, Classification> entry(String namespace, String path, SoundKind kind,
                                                                   SoundFamily family, String hint) {
        return Map.entry(McaMobCompat.location(namespace, path), new Classification(kind, family, namespace, hint));
    }

    /** Classifies a sound event id, or returns {@code null} for non-voice / unrelated sounds. */
    public static Classification classify(ResourceLocation location) {
        if (location == null) {
            return null;
        }
        Classification exact = EXACT_SOUNDS.get(location);
        if (exact != null) {
            return exact;
        }
        String namespace = location.getNamespace();
        if ("minecraft".equals(namespace) || ModIds.MCA.equals(namespace)) {
            return null;
        }
        String path = location.getPath();
        if (!path.startsWith("entity.")) {
            return null;
        }
        // Fantasy Knights & Factions uses entity.<kind>.(male|female).(ambient|hurt|death|interact|positive|negative)
        if (ModIds.FANTASY_KNIGHTS.equals(namespace)) {
            String[] parts = path.split("\\.");
            if (parts.length == 4 && ("male".equals(parts[2]) || "female".equals(parts[2]))) {
                SoundKind fkKind = switch (parts[3]) {
                    case "ambient", "interact" -> SoundKind.AMBIENT;
                    case "hurt" -> SoundKind.HURT;
                    case "death" -> SoundKind.DEATH;
                    case "positive" -> SoundKind.YES;
                    case "negative" -> SoundKind.NO;
                    default -> null;
                };
                return fkKind == null ? null : new Classification(fkKind, SoundFamily.FANTASY_KNIGHTS, namespace, parts[1]);
            }
            return null;
        }
        // Millager custom sounds (horns, shield bash, bee_golem, arrow crafting) are mechanical/construct SFX, not vocals.
        if (ModIds.MILLAGER.equals(namespace)) {
            return null;
        }
        int firstDot = 6; // index of '.' after "entity"
        int lastDot = path.lastIndexOf('.');
        if (lastDot <= firstDot + 1 || path.indexOf('.', firstDot + 1) != lastDot) {
            return null;
        }
        String entityHint = path.substring(firstDot + 1, lastDot);
        String suffix = path.substring(lastDot + 1);
        SoundKind kind = switch (suffix) {
            case "ambient", "idle" -> SoundKind.AMBIENT;
            case "hurt" -> SoundKind.HURT;
            case "death" -> SoundKind.DEATH;
            case "yes" -> SoundKind.YES;
            case "no" -> SoundKind.NO;
            case "celebrate" -> SoundKind.CELEBRATE;
            default -> null;
        };
        return kind == null ? null : new Classification(kind, SoundFamily.MODDED_ILLAGER, namespace, entityHint);
    }

    /**
     * Whether {@code location} is a vocal speech/hurt/death event that should be routed with exact
     * actor identity rather than left as a position-only sound (excludes fall impact thuds and steps).
     */
    public static boolean isRoutableVocalSound(ResourceLocation location) {
        return classify(location) != null;
    }

    /** Maps an adapter to its client voice configuration category. */
    public static VoiceCategory categoryOf(NativeCharacterAdapter adapter) {
        return adapter == null ? null : categoryOfAdapter(adapter.id());
    }

    /** Maps an adapter id to its client voice category (pure helper for unit tests). */
    public static VoiceCategory categoryOfAdapter(ResourceLocation adapterId) {
        if (adapterId == null || !McaMobCompat.MOD_ID.equals(adapterId.getNamespace())) {
            return null;
        }
        return switch (adapterId.getPath()) {
            case "guardvillagers" -> VoiceCategory.GUARD_VILLAGERS;
            case "recruits" -> VoiceCategory.RECRUITS;
            case "workers" -> VoiceCategory.WORKERS;
            case "wandering_traders" -> VoiceCategory.WANDERING_TRADERS;
            case "irons_wizards" -> VoiceCategory.IRONS_WIZARDS;
            case "pillagers" -> VoiceCategory.PILLAGERS;
            case "witches" -> VoiceCategory.WITCHES;
            case "vindicators", "evokers", "illusioners", "illager_invasion", "savage_and_ravage",
                    "it_takes_a_pillage", "friends_and_foes", "enchant_with_mob", "illage_and_spillage",
                    "irons_spellbooks", "irons_artifice", "goety", "other_illagers" -> VoiceCategory.ILLAGERS;
            case "sea_dwellers" -> VoiceCategory.SEA_DWELLERS;
            case "ribbits" -> VoiceCategory.RIBBITS;
            case "guard_ribbits" -> VoiceCategory.GUARD_RIBBITS;
            case "kobolds" -> VoiceCategory.KOBOLDS;
            case "dwarfs_tyranny" -> VoiceCategory.DWARFS_TYRANNY;
            case "goblins_tyranny" -> VoiceCategory.GOBLINS_TYRANNY;
            case "magic_realms", "magic_realms_hostiles" -> VoiceCategory.MAGIC_REALMS;
            case "hunters_return" -> VoiceCategory.HUNTERS_RETURN;
            case "valarian_conquest" -> VoiceCategory.VALARIAN_CONQUEST;
            case "visitingvillagers" -> VoiceCategory.VISITING_VILLAGERS;
            case "fantasy_knights", "fantasy_knights_hostiles" -> VoiceCategory.FANTASY_KNIGHTS;
            case "millager" -> VoiceCategory.MILLAGER;
            default -> null;
        };
    }

    /**
     * Whether a classified sound belongs to an actor of {@code category} and {@code actorEntityId},
     * preventing nearby mobs of one type from stealing another mob's voice.
     */
    public static boolean matches(Classification sound, VoiceCategory actorCategory, ResourceLocation actorEntityId) {
        if (sound == null || actorCategory == null) {
            return false;
        }
        return switch (sound.family()) {
            case GUARD -> actorCategory == VoiceCategory.GUARD_VILLAGERS;
            case VILLAGER -> actorCategory == VoiceCategory.GUARD_VILLAGERS
                    || actorCategory == VoiceCategory.RECRUITS
                    || actorCategory == VoiceCategory.WORKERS
                    || actorCategory == VoiceCategory.IRONS_WIZARDS
                    || actorCategory == VoiceCategory.MAGIC_REALMS
                    || actorCategory == VoiceCategory.VISITING_VILLAGERS
                    || actorCategory == VoiceCategory.FANTASY_KNIGHTS
                    || actorCategory == VoiceCategory.MILLAGER
                    || (actorCategory == VoiceCategory.ILLAGERS && actorEntityId != null
                    && ModIds.IRONS_SPELLBOOKS.equals(actorEntityId.getNamespace()));
            case GENERIC -> actorCategory == VoiceCategory.RECRUITS
                    || actorCategory == VoiceCategory.WORKERS
                    || actorCategory == VoiceCategory.IRONS_WIZARDS
                    || actorCategory == VoiceCategory.GUARD_RIBBITS
                    || actorCategory == VoiceCategory.GOBLINS_TYRANNY
                    || actorCategory == VoiceCategory.MAGIC_REALMS
                    || actorCategory == VoiceCategory.VALARIAN_CONQUEST
                    || actorCategory == VoiceCategory.HUNTERS_RETURN
                    || actorCategory == VoiceCategory.FANTASY_KNIGHTS
                    || actorCategory == VoiceCategory.MILLAGER;
            case WANDERING_TRADER -> actorCategory == VoiceCategory.WANDERING_TRADERS
                    || actorCategory == VoiceCategory.IRONS_WIZARDS;
            case PILLAGER -> actorCategory == VoiceCategory.PILLAGERS
                    || actorCategory == VoiceCategory.VISITING_VILLAGERS
                    || (actorCategory == VoiceCategory.ILLAGERS && actorEntityId != null
                    && !"minecraft".equals(actorEntityId.getNamespace()));
            case WITCH -> actorCategory == VoiceCategory.WITCHES;
            case ILLAGER -> actorCategory == VoiceCategory.ILLAGERS
                    && (actorEntityId == null
                    || (!"minecraft".equals(actorEntityId.getNamespace())
                    || actorEntityId.getPath().equals(sound.entityHint())));
            case MODDED_ILLAGER -> (actorCategory == VoiceCategory.ILLAGERS
                    || actorCategory == VoiceCategory.IRONS_WIZARDS
                    || actorCategory == VoiceCategory.MAGIC_REALMS
                    || actorCategory == VoiceCategory.HUNTERS_RETURN)
                    && actorEntityId != null
                    && actorEntityId.getNamespace().equals(sound.namespace());
            case HOSTILE -> actorCategory == VoiceCategory.PILLAGERS
                    || actorCategory == VoiceCategory.WITCHES
                    || actorCategory == VoiceCategory.ILLAGERS
                    || actorCategory == VoiceCategory.HUNTERS_RETURN
                    || actorCategory == VoiceCategory.MAGIC_REALMS;
            case SEA_DWELLER -> actorCategory == VoiceCategory.SEA_DWELLERS;
            case RIBBIT -> actorCategory == VoiceCategory.RIBBITS || actorCategory == VoiceCategory.GUARD_RIBBITS;
            case KOBOLD -> actorCategory == VoiceCategory.KOBOLDS;
            case DWARF -> actorCategory == VoiceCategory.DWARFS_TYRANNY;
            case GOBLIN -> actorCategory == VoiceCategory.GOBLINS_TYRANNY;
            case VALARIAN -> actorCategory == VoiceCategory.VALARIAN_CONQUEST;
            case VISITOR -> actorCategory == VoiceCategory.VISITING_VILLAGERS;
            case FANTASY_KNIGHTS -> actorCategory == VoiceCategory.FANTASY_KNIGHTS;
            case PIGLIN -> (actorCategory == VoiceCategory.IRONS_WIZARDS
                    && actorEntityId != null
                    && ModIds.IRONS_SPELLBOOKS.equals(actorEntityId.getNamespace())
                    && "apothecarist".equals(actorEntityId.getPath()))
                    || actorCategory == VoiceCategory.VISITING_VILLAGERS;
        };
    }

    /** Whether the player enabled MCA voices for this NPC category. */
    public static boolean isCategoryEnabled(VoiceCategory category) {
        if (category == null) {
            return false;
        }
        return switch (category) {
            case GUARD_VILLAGERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.guardVillagersVoices, true);
            case RECRUITS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.recruitsVoices, true);
            case WORKERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.workersVoices, true);
            case WANDERING_TRADERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.wanderingTradersVoices, true);
            case PILLAGERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.pillagersVoices, true);
            case WITCHES -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.witchesVoices, true);
            case ILLAGERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.illagersVoices, true);
            case IRONS_WIZARDS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.ironsWizardsVoices, true);
            case SEA_DWELLERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.seaDwellersVoices, true);
            case RIBBITS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.ribbitsVoices, true);
            case GUARD_RIBBITS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.guardRibbitsVoices, true);
            case KOBOLDS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.koboldsVoices, true);
            case DWARFS_TYRANNY -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.dwarfsTyrannyVoices, true);
            case GOBLINS_TYRANNY -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.goblinsTyrannyVoices, true);
            case MAGIC_REALMS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.magicRealmsVoices, true);
            case HUNTERS_RETURN -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.huntersReturnVoices, true);
            case VALARIAN_CONQUEST -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.valarianConquestVoices, true);
            case VISITING_VILLAGERS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.visitingVillagersVoices, true);
            case FANTASY_KNIGHTS -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.fantasyKnightsVoices, true);
            case MILLAGER -> ConfigAccess.bool(McaMobCompatConfig.CLIENT.millagerVoices, true);
        };
    }

    /** Maps a sound kind, gender and sleep state to MCA's villager voice sound id, or {@code null} for silence. */
    public static ResourceLocation mcaSoundLocation(SoundKind kind, boolean female, boolean sleeping) {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case AMBIENT -> sleeping ? (female ? FEMALE_SNORE : MALE_SNORE) : null;
            case HURT -> female ? FEMALE_HURT : MALE_HURT;
            case DEATH -> female ? FEMALE_SCREAM : MALE_SCREAM;
            case YES -> female ? FEMALE_YES : MALE_YES;
            case NO -> female ? FEMALE_NO : MALE_NO;
            case CELEBRATE -> female ? FEMALE_CELEBRATE : MALE_CELEBRATE;
        };
    }

    /** Maps a voice kind to vanilla villager speech when MCA is configured to use vanilla villager voices. */
    public static ResourceLocation vanillaVillagerSoundLocation(SoundKind kind) {
        if (kind == null) {
            return null;
        }
        return switch (kind) {
            case AMBIENT -> VANILLA_VILLAGER_AMBIENT;
            case HURT -> VANILLA_VILLAGER_HURT;
            case DEATH -> VANILLA_VILLAGER_DEATH;
            case YES -> VANILLA_VILLAGER_YES;
            case NO -> VANILLA_VILLAGER_NO;
            case CELEBRATE -> VANILLA_VILLAGER_CELEBRATE;
        };
    }
}
