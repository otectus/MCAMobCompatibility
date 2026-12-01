package dev.otectus.mcamobcompat.api.event;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraftforge.eventbus.api.Event;

/**
 * Fired on the Forge bus, server side, when a character's actor -- a guard, a recruit, a worker, a Pillager, a
 * Wandering Trader -- is given a brand-new MCA person: the hidden {@code mca:*_villager} has just been made,
 * added to the world and linked to its actor, and nothing has been committed that the person does not already
 * know. Once per person for the life of the world; an actor whose person merely loads again, or moves to a
 * promoted body, does not fire it again, and an MCA adult who takes a native role keeps the person they were.
 *
 * <p>The place for a sibling add-on to seed its own record for a new character, keyed on
 * {@link #getIdentity()}'s UUID -- the canonical character UUID. {@link #getAdapter()} says which mod's
 * character it is (the ids {@code dev.otectus.mcamobcompat.api.CharacterInfo} lists). A guard also fires
 * {@link GuardIdentityCreatedEvent}, earlier, when its record is rolled.
 *
 * <p>Not cancellable: the person exists by the time listeners run.
 */
public class CharacterIdentityCreatedEvent extends Event {

    private final Mob actor;
    private final Villager identity;
    private final ResourceLocation adapter;

    public CharacterIdentityCreatedEvent(Mob actor, Villager identity, ResourceLocation adapter) {
        this.actor = actor;
        this.identity = identity;
        this.adapter = adapter;
    }

    /** The native body the person belongs to. */
    public Mob getActor() {
        return actor;
    }

    /** The new person: a real, hidden MCA villager. */
    public Villager getIdentity() {
        return identity;
    }

    /** The adapter whose character this is, such as {@code mcamobcompat:workers}. */
    public ResourceLocation getAdapter() {
        return adapter;
    }
}
