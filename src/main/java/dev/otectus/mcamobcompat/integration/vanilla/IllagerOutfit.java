package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.McaMobCompat;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;

import java.util.Locale;
import java.util.Map;

/**
 * Which outfit an Illager's person wears, by the kind of Illager it is (0.3.4), so a raid reads at a glance: the
 * crossbowman's coat, the brute's black jerkin, the shield-bearer's helm and plate, the conjurer's gold-trimmed
 * robe, the illusionist's blue hood, and so on. Before 0.3.4 every Illager wore one of the four Pillager coats.
 *
 * <p>Decided once, when the person is made, in this order: a datapack's {@code #mcamobcompat:illager_outfits/<kind>}
 * tag on the entity type; the curated table of vanilla and known modded Illagers; then, for any other Illager, its
 * type name, whether it is a spellcaster, what it wears and what it holds. MCA's editor may change the clothes
 * freely afterwards.
 *
 * <p>The pure half ({@link #of}) is plain Java, pinned by {@code IllagerOutfitTest}.
 */
public enum IllagerOutfit {

    /** A crossbow or bow raider: the Pillager's own coats. */
    RAIDER("pillager"),
    /** An axe or blade fighter: a sleeveless black jerkin, a pauldron, a sash. */
    BRUTE("illager_brute"),
    /** A shield-bearer or armoured knight: a kettle helm, plate and mail, a tabard. */
    HEAVY("illager_heavy"),
    /** A summoner: a long black robe with gold trim. */
    CONJURER("illager_conjurer"),
    /** A trickster: a blue hooded cloak. */
    ILLUSIONIST("illager_illusionist"),
    /** A raiser of the dead: a near-black robe, a bone skull, a sickly glow. */
    NECROMANCER("illager_necromancer"),
    /** A potion thrower: a leather apron, a bandolier of vials, goggles. */
    ALCHEMIST("illager_alchemist"),
    /** A fire caster: a crimson robe licked by flames. */
    PYROMANCER("illager_pyromancer"),
    /** An ice caster: a pale robe, a fur collar, crystals. */
    CRYOMANCER("illager_cryomancer"),
    /** A book-wielding archivist: a long coat, a parchment collar, a cap. */
    SCHOLAR("illager_scholar"),
    /** A sapper or tinker: work clothes, a bandolier of charges, goggles. */
    ENGINEER("illager_engineer");

    /** How many outfits each pool ships (assets/mcamobcompat/skins/clothing/&lt;pool&gt;). */
    public static final int OUTFITS = 4;

    /** The curated kinds of the vanilla and known modded Illagers, by {@code namespace:path}. */
    private static final Map<String, IllagerOutfit> KNOWN = Map.ofEntries(
            Map.entry("minecraft:pillager", RAIDER),
            Map.entry("minecraft:vindicator", BRUTE),
            Map.entry("minecraft:evoker", CONJURER),
            Map.entry("minecraft:illusioner", ILLUSIONIST),
            // Illager Invasion
            Map.entry("illagerinvasion:provoker", RAIDER),
            Map.entry("illagerinvasion:basher", HEAVY),
            Map.entry("illagerinvasion:marauder", BRUTE),
            Map.entry("illagerinvasion:alchemist", ALCHEMIST),
            Map.entry("illagerinvasion:firecaller", PYROMANCER),
            Map.entry("illagerinvasion:archivist", SCHOLAR),
            Map.entry("illagerinvasion:inquisitor", HEAVY),
            Map.entry("illagerinvasion:necromancer", NECROMANCER),
            Map.entry("illagerinvasion:sorcerer", CONJURER),
            Map.entry("illagerinvasion:invoker", CONJURER),
            // Savage & Ravage
            Map.entry("savage_and_ravage:griefer", ENGINEER),
            Map.entry("savage_and_ravage:executioner", BRUTE),
            Map.entry("savage_and_ravage:iceologer", CRYOMANCER),
            Map.entry("savage_and_ravage:trickster", ILLUSIONIST),
            // It Takes a Pillage
            Map.entry("takesapillage:archer", RAIDER),
            Map.entry("takesapillage:skirmisher", BRUTE),
            Map.entry("takesapillage:legioner", HEAVY),
            // Friends & Foes
            Map.entry("friendsandfoes:iceologer", CRYOMANCER),
            Map.entry("friendsandfoes:illusioner", ILLUSIONIST),
            // Enchant with Mob
            Map.entry("enchantwithmob:enchanter", CONJURER),
            // Illage and Spillage
            Map.entry("illageandspillage:igniter", PYROMANCER),
            Map.entry("illageandspillage:engineer", ENGINEER),
            Map.entry("illageandspillage:preserver", CONJURER),
            Map.entry("illageandspillage:magispeller", CONJURER),
            Map.entry("illageandspillage:spiritcaller", NECROMANCER),
            // The short-fused one, whose attack is an explosion.
            Map.entry("illageandspillage:twittollager", ENGINEER),
            // The boss, a twisted biologist who throws out minions.
            Map.entry("illageandspillage:freakager", ALCHEMIST),
            // Illager Revolution
            Map.entry("illagerrevolutionmod:blade_knight", HEAVY),
            Map.entry("illagerrevolutionmod:soul_sage", NECROMANCER),
            Map.entry("illagerrevolutionmod:scavenger", ENGINEER),
            // Dungeons Mobs
            Map.entry("dungeons_mobs:geomancer", CONJURER),
            Map.entry("dungeons_mobs:iceologer", CRYOMANCER),
            Map.entry("dungeons_mobs:mountaineer", BRUTE),
            Map.entry("dungeons_mobs:royal_guard", HEAVY),
            Map.entry("dungeons_mobs:windcaller", CONJURER),
            Map.entry("dungeons_mobs:mage", ILLUSIONIST),
            // Illager Additions
            Map.entry("illager_additions:spearman", BRUTE),
            // Iron's Spells 'n Spellbooks
            Map.entry("irons_spellbooks:archevoker", CONJURER),
            Map.entry("irons_spellbooks:magehunter_vindicator", BRUTE),
            Map.entry("irons_spellbooks:cultist", NECROMANCER),
            // Iron's Arms 'n Artifice
            Map.entry("irons_artifice:illificer", ENGINEER),
            Map.entry("irons_artifice:gunslinger", RAIDER),
            // Goety - The Dark Arts
            Map.entry("goety:crusher", BRUTE),
            Map.entry("goety:piker", HEAVY),
            Map.entry("goety:storm_caster", CONJURER),
            Map.entry("goety:cryologer", CRYOMANCER),
            Map.entry("goety:preacher", SCHOLAR),
            Map.entry("goety:sorcerer", CONJURER),
            Map.entry("goety:envioker", CONJURER),
            Map.entry("goety:inquillager", ALCHEMIST),
            Map.entry("goety:conquillager", RAIDER));

    /**
     * Words in an unknown Illager's type name, first match wins: the most specific magic first, the generic fighter
     * words last, so {@code frost_archer} is a cryomancer and {@code bone_knight} a necromancer.
     */
    private static final String[][] WORDS = {
            {"PYROMANCER", "fire", "flame", "pyro", "ignit", "blaze", "ember", "burn", "inferno", "scorch"},
            {"CRYOMANCER", "ice", "frost", "snow", "cryo", "freez", "glacier", "winter", "chill"},
            {"NECROMANCER", "necro", "soul", "spirit", "bone", "grave", "death", "undead", "lich", "wraith", "reaper"},
            {"ALCHEMIST", "alchem", "potion", "brew", "apothec", "poison", "plague"},
            {"ILLUSIONIST", "illusion", "trick", "mirage", "phantasm", "decei"},
            {"SCHOLAR", "archiv", "scholar", "book", "scribe", "librar", "sage"},
            {"ENGINEER", "engineer", "tinker", "bomb", "grief", "demol", "sapper", "scaveng", "mechan", "artillery", "clockwork"},
            {"CONJURER", "evok", "invok", "sorcer", "conjur", "wizard", "warlock", "enchant", "summon", "shaman",
                    "caller", "magi", "spell", "mage", "geomancer", "druid", "priest", "witch"},
            {"HEAVY", "knight", "guard", "shield", "bash", "legion", "inquisit", "paladin", "templar", "warden",
                    "juggernaut", "heavy", "armor", "armour"},
            {"RAIDER", "archer", "bow", "crossbow", "marksman", "hunter", "scout", "ranger", "pillag", "provok",
                    "sniper", "gun", "rifle", "pistol", "musket"},
            {"BRUTE", "vindic", "axe", "berserk", "marauder", "executioner", "raider", "warrior", "spear", "blade",
                    "sword", "skirmish", "fighter", "butcher", "mountaineer", "brute"}};

    /** What an unknown Illager holds, for the last guess. */
    public enum Weapon {
        NONE, RANGED, MELEE, POTION
    }

    private final String pool;

    /** Made on first use, in the game: the pure half never touches Minecraft's registries. */
    private volatile TagKey<EntityType<?>> tag;

    IllagerOutfit(String pool) {
        this.pool = pool;
    }

    /** The clothing pool's folder name. */
    public String pool() {
        return pool;
    }

    /** The datapack tag that dresses an entity type as this kind: {@code #mcamobcompat:illager_outfits/<kind>}. */
    public TagKey<EntityType<?>> tag() {
        TagKey<EntityType<?>> made = tag;
        if (made == null) {
            made = TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.id("illager_outfits/" + name().toLowerCase(Locale.ROOT)));
            tag = made;
        }
        return made;
    }

    /** This kind's outfit for a person, as MCA's clothing value, chosen by the person's own UUID. */
    public String outfit(java.util.UUID person) {
        return VanillaCharacterAdapter.outfit(pool, Math.floorMod(person.hashCode(), OUTFITS));
    }

    /** Whether this clothing value is one of this kind's own outfits. */
    public boolean wears(String clothes) {
        return clothes != null && clothes.startsWith("mcamobcompat:skins/clothing/" + pool + "/");
    }

    /**
     * The kind of an Illager from what can be read without a world: its type id, whether a datapack tag names a
     * kind for it ({@code tagged}, null when none), whether it is a spellcaster, whether it wears body armour or
     * carries a shield, and what it holds. Plain Java.
     */
    public static IllagerOutfit of(String namespace, String path, IllagerOutfit tagged, boolean spellcaster,
                                   boolean armoured, Weapon weapon) {
        if (tagged != null) {
            return tagged;
        }
        IllagerOutfit known = curated(namespace, path);
        if (known != null) {
            return known;
        }
        String name = path == null ? "" : path.toLowerCase(Locale.ROOT);
        for (String[] kind : WORDS) {
            for (int i = 1; i < kind.length; i++) {
                if (name.contains(kind[i])) {
                    return valueOf(kind[0]);
                }
            }
        }
        if (spellcaster) {
            return CONJURER;
        }
        if (weapon == Weapon.POTION) {
            return ALCHEMIST;
        }
        if (armoured) {
            return HEAVY;
        }
        if (weapon == Weapon.RANGED) {
            return RAIDER;
        }
        if (weapon == Weapon.MELEE) {
            return BRUTE;
        }
        return RAIDER;
    }

    /** The kind the curated table gives this Illager type, or null for a type it does not list. */
    static IllagerOutfit curated(String namespace, String path) {
        return KNOWN.get(namespace + ":" + path);
    }

    /** The kind of this live Illager: its datapack tag, the table, or the guess from its type and equipment. */
    public static IllagerOutfit of(Mob actor) {
        ResourceLocation key = EntityType.getKey(actor.getType());
        IllagerOutfit tagged = null;
        for (IllagerOutfit kind : values()) {
            if (actor.getType().is(kind.tag())) {
                tagged = kind;
                break;
            }
        }
        ItemStack main = actor.getMainHandItem();
        ItemStack off = actor.getOffhandItem();
        boolean armoured = off.getItem() instanceof ShieldItem
                || actor.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ArmorItem;
        return of(key == null ? "" : key.getNamespace(), key == null ? "" : key.getPath(), tagged,
                actor instanceof SpellcasterIllager, armoured, weapon(main.isEmpty() ? off : main));
    }

    private static Weapon weapon(ItemStack held) {
        if (held.isEmpty()) {
            return Weapon.NONE;
        }
        if (held.getItem() instanceof CrossbowItem || held.getItem() instanceof BowItem) {
            return Weapon.RANGED;
        }
        if (held.getItem() instanceof PotionItem) {
            return Weapon.POTION;
        }
        if (held.getItem() instanceof AxeItem || held.getItem() instanceof SwordItem
                || held.getItem() instanceof TridentItem) {
            return Weapon.MELEE;
        }
        return Weapon.NONE;
    }
}
