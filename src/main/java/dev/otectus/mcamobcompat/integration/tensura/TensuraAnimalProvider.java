package dev.otectus.mcamobcompat.integration.tensura;

import dev.otectus.mcamobcompat.api.ClassificationProvider;
import dev.otectus.mcamobcompat.api.MobRole;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.util.ModIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.OwnableEntity;

import java.util.Set;

/**
 * Semantic animal recognition provider for Tensura: Reincarnated mounts, livestock, and pets (§6.1).
 *
 * <p>Protects tamed, owned, named, and leashed Tensura companions from MCA hunting/butchering/milking
 * chores and prevents villagers from commandeering player-only Tensura mounts.
 */
public final class TensuraAnimalProvider implements ClassificationProvider {

    public static final TensuraAnimalProvider INSTANCE = new TensuraAnimalProvider();

    private static final Set<MobRole> MOUNT = Set.of(MobRole.MOUNT);
    private static final Set<MobRole> LIVESTOCK = Set.of(MobRole.LIVESTOCK);
    private static final Set<MobRole> PET = Set.of(MobRole.PET);
    private static final Set<MobRole> MOUNT_AND_PET = Set.of(MobRole.MOUNT, MobRole.PET);

    private TensuraAnimalProvider() {
    }

    @Override
    public Set<MobRole> rolesFor(Entity entity) {
        if (entity == null || !ModIntegrations.tensura().isActive()
                || !ModIntegrations.tensura().animalRecognition()) {
            return Set.of();
        }
        ResourceLocation id = EntityType.getKey(entity.getType());
        if (id == null || !ModIds.TENSURA.equals(id.getNamespace())) {
            return Set.of();
        }
        boolean isMount = TensuraBinding.isTensuraMount(entity);
        boolean owned = (entity instanceof OwnableEntity o && o.getOwnerUUID() != null)
                || TensuraBinding.readExistence(entity).permanentOwner() != null;
        TensuraPolicy.AnimalCategory cat = TensuraPolicy.classifyAnimal(id.getNamespace(), id.getPath(), isMount, owned);
        return switch (cat) {
            case MOUNT -> owned ? MOUNT_AND_PET : MOUNT;
            case LIVESTOCK -> LIVESTOCK;
            case PET -> PET;
            case NONE -> Set.of();
        };
    }
}
