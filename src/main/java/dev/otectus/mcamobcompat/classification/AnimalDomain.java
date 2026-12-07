package dev.otectus.mcamobcompat.classification;

import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.api.MobRole;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;

import java.util.EnumSet;
import java.util.Set;

/**
 * What counts as an animal for the hunting chore's protections: a name tag, an owner or a lead spares an
 * <em>animal</em>, never a person, a monster or a soldier.
 *
 * <p>An animal is a vanilla {@link Animal} that is not a monster, or anything a datapack tag or a provider
 * explicitly classifies with an animal role ({@code pet}, {@code mount}, {@code livestock} and the
 * species roles) -- the opt-in for a modded animal that does not extend {@code Animal}. Never an animal,
 * whatever its tags: a player, an MCA villager, a native character (a recruit, a guard, a worker),
 * anything tagged {@code humanoid_npc}, a vanilla {@link Npc}, or a monster without an explicit animal
 * role. So a named zombie threatening a villager stays attackable by an MCA guard, and a named or owned
 * enemy recruit gains nothing from being named or owned.
 */
public final class AnimalDomain {

    /** The roles that classify an entity as an animal, whatever its class. */
    public static final Set<MobRole> ANIMAL_ROLES = Set.copyOf(EnumSet.of(MobRole.PET, MobRole.MOUNT,
            MobRole.LIVESTOCK, MobRole.CATTLE, MobRole.PIG, MobRole.POULTRY, MobRole.SHEEP, MobRole.HORSE));

    private AnimalDomain() {
    }

    /** Whether this entity is an animal for the chore protections. */
    public static boolean isAnimal(Entity entity) {
        if (entity == null) {
            return false;
        }
        Set<MobRole> roles = MobCompatibilityAPI.getRoles(entity);
        return decide(entity instanceof Player, McaEntities.isMcaVillager(entity),
                NativeCharacterAdapters.claimant(entity) != null, roles.contains(MobRole.HUMANOID_NPC),
                entity instanceof Npc, entity instanceof Enemy, entity instanceof Animal,
                roles.stream().anyMatch(ANIMAL_ROLES::contains));
    }

    /** The decision itself, pure, pinned by {@code AnimalDomainTest}. */
    public static boolean decide(boolean player, boolean mcaVillager, boolean character, boolean humanoid,
                                 boolean npc, boolean monster, boolean vanillaAnimal, boolean animalRole) {
        if (player || mcaVillager || character || humanoid || npc) {
            return false;
        }
        if (animalRole) {
            return true;
        }
        return vanillaAnimal && !monster;
    }
}
