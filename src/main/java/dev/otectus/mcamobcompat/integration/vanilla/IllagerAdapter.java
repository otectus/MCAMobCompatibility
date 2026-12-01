package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.DepartureCause;
import dev.otectus.mcamobcompat.character.McaAction;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeRoleState;
import dev.otectus.mcamobcompat.character.Residency;
import dev.otectus.mcamobcompat.character.SocialAccess;
import dev.otectus.mcamobcompat.combat.CombatPolicy;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.SpellcasterIllager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Vanilla (non-Pillager) and modded Illagers as MCA characters ({@code [illagers]}).
 *
 * <p>Covers vanilla Vindicators, Evokers and Illusioners alongside popular Illager expansions
 * (Illager Invasion, Savage &amp; Ravage, It Takes a Pillage, Friends &amp; Foes, Enchant with Mob,
 * Illage and Spillage, Illager Revolution, Dungeons Mobs, Illager Additions) plus datapack-tagged
 * {@code #mcamobcompat:illager} entities and humanoid {@link AbstractIllager} subclasses not in
 * {@code #mcamobcompat:excluded_illagers}.
 *
 * <p>Each bridged Illager follows the same hostile-character contract as {@link PillagerAdapter}:
 * isolated, homeless, keeping its native AI/spells/raids/loot/despawning, refusing social interaction
 * while able to fight, and dying once as an outlaw with no village grief or assault consequences.
 */
public final class IllagerAdapter extends NativeCharacterAdapter {

    /** Datapack tag for extending Illager character compatibility to additional humanoid Illager mobs. */
    public static final TagKey<EntityType<?>> TAG_ILLAGER =
            TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.id("illager"));

    /** Datapack tag excluding non-humanoid beasts, constructs, undead minions, or machines. */
    public static final TagKey<EntityType<?>> TAG_EXCLUDED =
            TagKey.create(Registries.ENTITY_TYPE, McaMobCompat.id("excluded_illagers"));

    public static final IllagerAdapter VINDICATORS = exact(
            "vindicators", "Vindicators", EntityType.VINDICATOR,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersVindicators, true));

    public static final IllagerAdapter EVOKERS = exact(
            "evokers", "Evokers", EntityType.EVOKER,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersEvokers, true));

    public static final IllagerAdapter ILLUSIONERS = exact(
            "illusioners", "Illusioners", EntityType.ILLUSIONER,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersIllusioners, true));

    public static final IllagerAdapter ILLAGER_INVASION = moddedGroup(
            "illager_invasion", "Illager Invasion", ModIds.ILLAGER_INVASION,
            VanillaPolicy.KNOWN_ILLAGER_INVASION, true,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersIllagerInvasion, true));

    public static final IllagerAdapter SAVAGE_AND_RAVAGE = moddedGroup(
            "savage_and_ravage", "Savage & Ravage", ModIds.SAVAGE_AND_RAVAGE,
            VanillaPolicy.KNOWN_SAVAGE_AND_RAVAGE, true,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersSavageAndRavage, true));

    public static final IllagerAdapter IT_TAKES_A_PILLAGE = moddedGroup(
            "it_takes_a_pillage", "It Takes a Pillage", ModIds.IT_TAKES_A_PILLAGE,
            VanillaPolicy.KNOWN_IT_TAKES_A_PILLAGE, true,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersItTakesAPillage, true));

    public static final IllagerAdapter FRIENDS_AND_FOES = moddedGroup(
            "friends_and_foes", "Friends & Foes", ModIds.FRIENDS_AND_FOES,
            VanillaPolicy.KNOWN_FRIENDS_AND_FOES, true,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersFriendsAndFoes, true));

    public static final IllagerAdapter ENCHANT_WITH_MOB = moddedGroup(
            "enchant_with_mob", "Enchant with Mob", ModIds.ENCHANT_WITH_MOB,
            VanillaPolicy.KNOWN_ENCHANT_WITH_MOB, true,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersEnchantWithMob, true));

    public static final IllagerAdapter ILLAGE_AND_SPILLAGE = moddedGroup(
            "illage_and_spillage", "Illage and Spillage", ModIds.ILLAGE_AND_SPILLAGE,
            VanillaPolicy.KNOWN_ILLAGE_AND_SPILLAGE, false,
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersIllageAndSpillage, true));

    public static final IllagerAdapter OTHER_ILLAGERS = new IllagerAdapter(
            "other_illagers", "Modded Illagers",
            actor -> {
                ResourceLocation key = EntityType.getKey(actor.getType());
                if (key == null) {
                    return false;
                }
                return VanillaPolicy.matchesOtherIllager(
                        key.getNamespace(),
                        key.getPath(),
                        actor.getType().is(TAG_ILLAGER),
                        actor.getType().is(TAG_EXCLUDED),
                        actor instanceof AbstractIllager,
                        VanillaPolicy.isHumanoidDimensions(actor.getBbWidth(), actor.getBbHeight()));
            },
            () -> ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersOtherModded, true),
            true);

    private static final List<IllagerAdapter> ALL = List.of(
            VINDICATORS,
            EVOKERS,
            ILLUSIONERS,
            ILLAGER_INVASION,
            SAVAGE_AND_RAVAGE,
            IT_TAKES_A_PILLAGE,
            FRIENDS_AND_FOES,
            ENCHANT_WITH_MOB,
            ILLAGE_AND_SPILLAGE,
            OTHER_ILLAGERS);

    private final String label;
    private final Predicate<Mob> matcher;
    private final BooleanSupplier subToggle;
    private final boolean checkAutoDetectFlag;

    private IllagerAdapter(String path, String label, Predicate<Mob> matcher,
                           BooleanSupplier subToggle, boolean checkAutoDetectFlag) {
        super(path, ModIntegrations.vanilla());
        this.label = label;
        this.matcher = matcher;
        this.subToggle = subToggle;
        this.checkAutoDetectFlag = checkAutoDetectFlag;
    }

    private static IllagerAdapter exact(String path, String label, EntityType<?> type,
                                        BooleanSupplier subToggle) {
        return new IllagerAdapter(path, label, actor -> actor.getType() == type, subToggle, false);
    }

    private static IllagerAdapter moddedGroup(String path, String label, String namespace,
                                              Set<String> knownPaths, boolean allowAutoDetect,
                                              BooleanSupplier subToggle) {
        return new IllagerAdapter(path, label, actor -> {
            ResourceLocation key = EntityType.getKey(actor.getType());
            if (key == null) {
                return false;
            }
            return VanillaPolicy.matchesModdedIllagerGroup(
                    namespace,
                    key.getNamespace(),
                    key.getPath(),
                    knownPaths,
                    actor.getType().is(TAG_ILLAGER),
                    actor.getType().is(TAG_EXCLUDED),
                    actor instanceof AbstractIllager,
                    VanillaPolicy.isHumanoidDimensions(actor.getBbWidth(), actor.getBbHeight()),
                    allowAutoDetect);
        }, subToggle, false);
    }

    /** Every Illager adapter in selection order (exact vanilla types, dedicated mod groups, catch-all). */
    public static List<IllagerAdapter> all() {
        return ALL;
    }

    @Override
    public String displayName() {
        return label;
    }

    @Override
    public boolean supports(Mob actor) {
        return actor != null && matcher.test(actor);
    }

    @Override
    public boolean claimsExclusively() {
        return true;
    }

    @Override
    public boolean bridgesActors() {
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersEnabled, true)
                && subToggle.getAsBoolean();
    }

    @Override
    public boolean bridgesActor(Mob actor) {
        if (!bridgesActors()) {
            return false;
        }
        if (!checkAutoDetectFlag || actor == null) {
            return true;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (actor.getType().is(TAG_ILLAGER)
                || (key != null && VanillaPolicy.isKnownModdedIllager(key.getNamespace(), key.getPath()))) {
            return true;
        }
        return ConfigAccess.bool(McaMobCompatConfig.SERVER.illagersAutoDetect, true);
    }

    @Override
    public boolean opensMcaInteraction() {
        return bridgesActors() && Hooks.armed(Hooks.MCA_COMMAND);
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public AppearanceMode appearanceMode() {
        return ConfigAccess.enumValue(McaMobCompatConfig.SERVER.illagersAppearance, AppearanceMode.MCA);
    }

    @Override
    public SocialAccess socialAccess(Mob actor, ServerPlayer player) {
        return VanillaPolicy.illagerAccess(actor.isAlive() && !actor.isRemoved(), actor.isNoAi(),
                actor.getTarget() != null, actor.isAggressive(), raiding(actor));
    }

    @Override
    public boolean clientMayTalk(Mob actor) {
        return actor.isNoAi() && !actor.isAggressive();
    }

    @Override
    public boolean hasNativeInterface() {
        return false;
    }

    @Override
    public boolean isHostileTo(Mob actor, Player player) {
        return !(player instanceof ServerPlayer server) || !socialAccess(actor, server).allowed();
    }

    @Override
    public Residency residency(Mob actor) {
        return Residency.NONE;
    }

    @Override
    public boolean namesActor() {
        return false;
    }

    @Override
    public boolean isolatesIdentity() {
        return true;
    }

    @Override
    public boolean hostileRole() {
        return true;
    }

    @Override
    public boolean decidesMcaActions() {
        return true;
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
    }

    @Override
    public CombatPolicy.Kind combatKind(Mob actor) {
        return CombatPolicy.Kind.OTHER;
    }

    @Override
    public int socialPauseTicks(Mob actor) {
        return 0;
    }

    @Override
    public boolean relaysSocialConsequences(Mob actor, Entity attacker) {
        return false;
    }

    @Override
    public McaAction mcaAction(Mob actor, ServerPlayer player, String command) {
        return VanillaPolicy.illagerAction(socialAccess(actor, player), command,
                McaBinding.isCommitmentGift(player.getMainHandItem()));
    }

    @Override
    public DepartureCause departureCause(Mob actor) {
        return VanillaPolicy.illagerDeparture(actor.level().getDifficulty() == Difficulty.PEACEFUL,
                VanillaDepartures.inDespawnCheck(actor));
    }

    @Override
    public Set<Capability> capabilities(Mob actor) {
        EnumSet<Capability> set = EnumSet.of(Capability.IDENTITY, Capability.EDITOR);
        if (opensMcaInteraction()) {
            set.add(Capability.MCA_INTERACTION);
        }
        if (appearanceMode() == AppearanceMode.MCA) {
            set.add(Capability.MCA_APPEARANCE);
        }
        return set;
    }

    @Override
    public boolean isNativeTool(ItemStack stack) {
        return stack.getItem() instanceof SpawnEggItem;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        int index = Math.floorMod(identity.getUUID().hashCode(), PillagerAdapter.OUTFITS);
        McaBinding.setClothes(identity, VanillaCharacterAdapter.outfit("pillager", index));
    }

    @Override
    public NativeRoleState inspect(Mob actor) {
        String activity;
        if (raiding(actor)) {
            activity = "activity.mcamobcompat.raiding";
        } else if (actor instanceof SpellcasterIllager caster && caster.isCastingSpell()) {
            activity = "activity.mcamobcompat.casting";
        } else if (actor.getTarget() != null) {
            activity = "activity.mcamobcompat.fighting";
        } else if (actor instanceof Raider raider && raider.isPatrolLeader()) {
            activity = "activity.mcamobcompat.captain";
        } else {
            activity = "activity.mcamobcompat.hostile";
        }
        return new NativeRoleState(EntityType.getKey(actor.getType()).getPath(), null, activity, false);
    }

    @Override
    public boolean acceptsAddonTarget(Mob actor, LivingEntity target) {
        return false;
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }

    private static boolean raiding(Mob actor) {
        return actor instanceof Raider raider && raider.hasActiveRaid();
    }
}
