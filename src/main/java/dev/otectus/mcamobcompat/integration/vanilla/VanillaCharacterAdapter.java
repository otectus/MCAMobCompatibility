package dev.otectus.mcamobcompat.integration.vanilla;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.AppearanceMode;
import dev.otectus.mcamobcompat.character.Capability;
import dev.otectus.mcamobcompat.character.CharacterOrigin;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.hook.Hooks;
import dev.otectus.mcamobcompat.integration.ModIntegrations;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What the built-in vanilla adapters share. The actor is a vanilla mob of one exact type -- never a subclass
 * another mod derived from it, which needs an audited adapter of its own -- and it is the whole body: its
 * type, UUID, AI, equipment, loot, timers and every native mechanic stay vanilla's.
 *
 * <ul>
 *   <li><b>Exclusive claims.</b> The type belongs to this adapter whether its integration is on or off, so
 *       switching it off never hands the actor to another adapter.</li>
 *   <li><b>A person apart from the body.</b> The person's name stays on the person: clients draw it from
 *       there, and the actor's own custom name -- or the lack of one -- is never touched, so nothing native
 *       (persistence, a trader's timer, a death message) changes because a person has a name.</li>
 *   <li><b>Isolated.</b> The hidden person is never what any mob picks as a target, so every native target
 *       choice runs as it would without this mod.</li>
 *   <li><b>No profession of the role.</b> The person carries no profession ({@code minecraft:none}); the
 *       role is a separate label, so MCA and its add-ons never mistake a raider or a merchant for a guard
 *       or a tradesman.</li>
 *   <li><b>Adults, dressed for the role.</b> A new person is an adult, and is dressed once from this mod's
 *       own outfits in MCA's clothing format; MCA's editor changes it freely afterwards.</li>
 * </ul>
 */
public abstract class VanillaCharacterAdapter extends NativeCharacterAdapter {

    private final EntityType<?> type;
    private final String outfitPool;
    private final int outfitCount;

    protected VanillaCharacterAdapter(String path, EntityType<?> type, String outfitPool, int outfitCount) {
        super(path, ModIntegrations.vanilla());
        this.type = type;
        this.outfitPool = outfitPool;
        this.outfitCount = outfitCount;
    }

    /** The vanilla type this adapter speaks for, exactly. */
    public final EntityType<?> type() {
        return type;
    }

    @Override
    public boolean supports(Mob actor) {
        return actor.getType() == type;
    }

    @Override
    public final boolean claimsExclusively() {
        return true;
    }

    @Override
    public boolean opensMcaInteraction() {
        // Routing only: whether this player may actually talk is socialAccess's, per player, per moment. MCA's
        // screen opens on this person only where every action from it is checked at MCA's own command handler;
        // on an MCA build that hook did not land on, the native click is all there is (fails closed).
        return bridgesActors() && Hooks.armed(Hooks.MCA_COMMAND);
    }

    @Override
    public boolean createsIdentity(Mob actor) {
        return bridgesActor(actor);
    }

    @Override
    public final boolean namesActor() {
        return false;
    }

    @Override
    public final boolean isolatesIdentity() {
        return true;
    }

    @Override
    public final boolean decidesMcaActions() {
        return true;
    }

    @Override
    public ResourceLocation identityProfession(Mob actor, CharacterOrigin origin, String civilianProfession) {
        return GuardProxy.NO_PROFESSION;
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

    /** A spawn egg is vanilla's own interaction on the actor; nothing else of Minecraft's is a control. */
    @Override
    public boolean isNativeTool(ItemStack stack) {
        return stack.getItem() instanceof SpawnEggItem;
    }

    @Override
    public void seedIdentity(Mob actor, Villager identity) {
        if (identity.isBaby()) {
            identity.setBaby(false);
        }
        if (outfitCount > 0) {
            int index = Math.floorMod(identity.getUUID().hashCode(), outfitCount);
            McaBinding.setClothes(identity, outfit(outfitPool, index));
        }
    }

    /** An outfit's texture id, as MCA's clothing data names it: this mod's own textures. */
    public static String outfit(String pool, int index) {
        return "mcamobcompat:skins/clothing/" + pool + "/" + index + ".png";
    }

    @Override
    protected List<String> genericNames() {
        return List.of();
    }
}
