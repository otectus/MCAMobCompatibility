package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfRole;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyAdapter;
import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyReflection;
import dev.otectus.mcamobcompat.integration.goblins.GoblinRole;
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyAdapter;
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyReflection;
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitsAdapter;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldRole;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldsAdapter;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitRole;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitsAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.GoetyActorState;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.UUID;

/**
 * Pure client-side species silhouette scaling, cosmetic held equipment, variant caching, and
 * deterministic role outfit resolution for the 0.3.8 species integrations.
 */
public final class SpeciesRenderState {

    public record VisualScale(float x, float y, float z) {
        public static final VisualScale IDENTITY = new VisualScale(1.0F, 1.0F, 1.0F);

        public boolean isScaled() {
            return Math.abs(x - 1.0F) > 1.0E-4F
                    || Math.abs(y - 1.0F) > 1.0E-4F
                    || Math.abs(z - 1.0F) > 1.0E-4F;
        }
    }

    private record DwarfVariantKey(DwarfRole role, int textureVariant) {
    }

    private record GoblinVariantKey(GoblinRole role, String textureName) {
    }

    private static final ItemStack GUARD_RIBBIT_SWORD = new ItemStack(Items.IRON_SWORD);
    private static final ItemStack GUARD_RIBBIT_SHIELD = new ItemStack(Items.SHIELD);

    private SpeciesRenderState() {
    }

    public static VisualScale visualScale(LivingEntity actor) {
        if (actor == null) {
            return VisualScale.IDENTITY;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (key != null) {
            String ns = key.getNamespace();
            String path = key.getPath();
            if (GuardRibbitsAdapter.isEligibleEntity(ns, path)) {
                return new VisualScale(0.66F, 0.62F, 0.66F);
            }
            if (RibbitRole.isEligibleEntity(ns, path)) {
                return new VisualScale(0.62F, 0.58F, 0.62F);
            }
            if (KoboldRole.isEligibleEntity(ns, path)) {
                return new VisualScale(0.78F, 0.76F, 0.78F);
            }
            if (DwarfRole.isEligibleEntity(ns, path)) {
                return new VisualScale(1.06F, 0.78F, 1.06F);
            }
            if (GoblinRole.isEligibleEntity(ns, path)) {
                if ("drunk_gobs".equals(path)) {
                    return new VisualScale(0.62F, 0.58F, 0.62F);
                }
                if ("blacksmith_goblin".equals(path)) {
                    return new VisualScale(0.84F, 0.78F, 0.84F);
                }
                return new VisualScale(0.74F, 0.70F, 0.74F);
            }
        }
        float goetyScale = GoetyActorState.visualScale(actor);
        return Math.abs(goetyScale - 1.0F) <= 1.0E-4F
                ? VisualScale.IDENTITY
                : new VisualScale(goetyScale, goetyScale, goetyScale);
    }

    public static ItemStack cosmeticViewItem(LivingEntity actor, EquipmentSlot slot) {
        if (actor == null) {
            return ItemStack.EMPTY;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (key != null && GuardRibbitsAdapter.isEligibleEntity(key.getNamespace(), key.getPath())) {
            if (slot == EquipmentSlot.MAINHAND) {
                return GUARD_RIBBIT_SWORD;
            }
            if (slot == EquipmentSlot.OFFHAND) {
                return GUARD_RIBBIT_SHIELD;
            }
        }
        return ItemStack.EMPTY;
    }

    public static boolean isSpeciesActor(LivingEntity actor) {
        if (actor == null) {
            return false;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (key == null) {
            return false;
        }
        String ns = key.getNamespace();
        String path = key.getPath();
        return GuardRibbitsAdapter.isEligibleEntity(ns, path)
                || RibbitRole.isEligibleEntity(ns, path)
                || KoboldRole.isEligibleEntity(ns, path)
                || DwarfRole.isEligibleEntity(ns, path)
                || GoblinRole.isEligibleEntity(ns, path);
    }

    public static Object variantKey(LivingEntity actor) {
        if (!(actor instanceof Mob mob)) {
            return null;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (key == null) {
            return null;
        }
        String ns = key.getNamespace();
        String path = key.getPath();
        if (GuardRibbitsAdapter.isEligibleEntity(ns, path)) {
            return "guard_ribbit";
        }
        if (RibbitRole.isEligibleEntity(ns, path)) {
            return RibbitsAdapter.resolveRole(mob);
        }
        if (KoboldRole.isEligibleEntity(ns, path)) {
            return KoboldsAdapter.resolveRole(mob);
        }
        if (DwarfRole.isEligibleEntity(ns, path)) {
            DwarfRole role = DwarfsTyrannyAdapter.resolveRole(mob);
            return role == null ? null : new DwarfVariantKey(role, DwarfsTyrannyReflection.textureVariant(mob));
        }
        if (GoblinRole.isEligibleEntity(ns, path)) {
            GoblinRole role = GoblinsTyrannyAdapter.resolveRole(mob);
            return role == null ? null : new GoblinVariantKey(role, GoblinsTyrannyReflection.textureName(mob));
        }
        return null;
    }

    public static String resolveOutfit(LivingEntity actor, UUID characterUuid) {
        if (!(actor instanceof Mob mob)) {
            return null;
        }
        ResourceLocation key = EntityType.getKey(actor.getType());
        if (key == null) {
            return null;
        }
        String ns = key.getNamespace();
        String path = key.getPath();
        if (GuardRibbitsAdapter.isEligibleEntity(ns, path)) {
            return GuardRibbitsAdapter.outfit(characterUuid);
        }
        if (RibbitRole.isEligibleEntity(ns, path)) {
            RibbitRole role = RibbitsAdapter.resolveRole(mob);
            return role == null ? null : role.outfit(characterUuid);
        }
        if (KoboldRole.isEligibleEntity(ns, path)) {
            KoboldRole role = KoboldsAdapter.resolveRole(mob);
            return role == null ? null : role.outfit(characterUuid);
        }
        if (DwarfRole.isEligibleEntity(ns, path)) {
            DwarfRole role = DwarfsTyrannyAdapter.resolveRole(mob);
            return role == null ? null : role.outfit(DwarfsTyrannyReflection.textureVariant(mob), characterUuid);
        }
        if (GoblinRole.isEligibleEntity(ns, path)) {
            GoblinRole role = GoblinsTyrannyAdapter.resolveRole(mob);
            return role == null ? null : role.outfit(characterUuid);
        }
        return null;
    }
}
