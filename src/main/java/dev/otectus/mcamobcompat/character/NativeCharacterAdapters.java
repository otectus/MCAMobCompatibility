package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.integration.dwarfstyranny.DwarfsTyrannyAdapter;
import dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsAdapter;
import dev.otectus.mcamobcompat.integration.fantasyknights.FantasyKnightsHostileAdapter;
import dev.otectus.mcamobcompat.integration.goblins.GoblinsTyrannyAdapter;
import dev.otectus.mcamobcompat.integration.guardribbits.GuardRibbitsAdapter;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import dev.otectus.mcamobcompat.integration.huntersreturn.HuntersReturnAdapter;
import dev.otectus.mcamobcompat.integration.kobolds.KoboldsAdapter;
import dev.otectus.mcamobcompat.integration.magicrealms.MagicRealmsAdapter;
import dev.otectus.mcamobcompat.integration.magicrealms.MagicRealmsHostileAdapter;
import dev.otectus.mcamobcompat.integration.millager.MillagerAdapter;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsAdapter;
import dev.otectus.mcamobcompat.integration.ribbits.RibbitsAdapter;
import dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter;
import dev.otectus.mcamobcompat.integration.tensura.TensuraAdapter;
import dev.otectus.mcamobcompat.integration.valarian.ValarianConquestAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.IllagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.IronsWizardAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.PillagerAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WanderingTraderAdapter;
import dev.otectus.mcamobcompat.integration.vanilla.WitchAdapter;
import dev.otectus.mcamobcompat.integration.visitingvillagers.VisitingVillagersAdapter;
import dev.otectus.mcamobcompat.integration.workers.WorkersAdapter;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The adapter registry: exactly one adapter per actor, the most specific first.
 *
 * <p>The order is the whole rule. Villager Workers' workers are Villager Recruits recruits by
 * inheritance, so Workers is asked before Recruits. Vanilla Pillagers and Wandering Traders come next:
 * their claims are exact entity types, and they are <em>exclusive</em> -- such an actor belongs to its
 * vanilla adapter whether that integration is switched on or not, so switching it off never hands the actor
 * to another adapter. Guard Villagers is last, because its claim is a datapack tag that a pack could, in
 * principle, put on anything. An actor is never given to two.
 *
 * <p>Which adapter structurally claims an entity type is cached per type -- it depends only on the
 * type's class, its namespace and its tags -- and dropped whenever tags or the config reload. Whether
 * that adapter is switched on is read live, so a config change applies at once.
 */
public final class NativeCharacterAdapters {

    private static final List<NativeCharacterAdapter> ORDER = buildOrder();

    private static List<NativeCharacterAdapter> buildOrder() {
        List<NativeCharacterAdapter> order = new ArrayList<>();
        order.add(WorkersAdapter.INSTANCE);
        order.add(RecruitsAdapter.INSTANCE);
        order.add(SeaDwellersAdapter.INSTANCE);
        order.add(GuardRibbitsAdapter.INSTANCE);
        order.add(RibbitsAdapter.INSTANCE);
        order.add(KoboldsAdapter.INSTANCE);
        order.add(DwarfsTyrannyAdapter.INSTANCE);
        order.add(GoblinsTyrannyAdapter.INSTANCE);
        order.add(MagicRealmsAdapter.INSTANCE);
        order.add(MagicRealmsHostileAdapter.INSTANCE);
        order.add(HuntersReturnAdapter.INSTANCE);
        order.add(ValarianConquestAdapter.INSTANCE);
        order.add(TensuraAdapter.INSTANCE);
        order.add(VisitingVillagersAdapter.INSTANCE);
        order.add(FantasyKnightsAdapter.INSTANCE);
        order.add(FantasyKnightsHostileAdapter.INSTANCE);
        order.add(MillagerAdapter.INSTANCE);
        order.add(PillagerAdapter.INSTANCE);
        order.add(WitchAdapter.INSTANCE);
        order.add(WanderingTraderAdapter.INSTANCE);
        order.add(IronsWizardAdapter.INSTANCE);
        order.addAll(IllagerAdapter.all());
        order.add(GuardVillagersAdapter.INSTANCE);
        return List.copyOf(order);
    }

    /** A sentinel for "no adapter claims this type", since the map cannot hold null. */
    private static final Object NONE = new Object();

    private static final Map<EntityType<?>, Object> CLAIMS = new ConcurrentHashMap<>();

    private NativeCharacterAdapters() {
    }

    /** Every adapter, in selection order. */
    public static List<NativeCharacterAdapter> all() {
        return ORDER;
    }

    /** The adapter with this id, from a record; empty for one this version does not have. */
    public static Optional<NativeCharacterAdapter> byId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        for (NativeCharacterAdapter adapter : ORDER) {
            if (adapter.id().toString().equals(id)) {
                return Optional.of(adapter);
            }
        }
        return Optional.empty();
    }

    /**
     * The adapter whose mod this actor belongs to, whether or not it is switched on: the one that
     * would bridge it. Null for anything no adapter claims, MCA's own villagers included.
     */
    public static NativeCharacterAdapter claimant(Entity entity) {
        if (!(entity instanceof Mob mob) || McaEntities.isMcaVillager(entity)) {
            return null;
        }
        Object cached = CLAIMS.get(mob.getType());
        if (cached == null) {
            cached = NONE;
            for (NativeCharacterAdapter adapter : ORDER) {
                if (adapter.claimsExclusively() && adapter.module().isPresent() && adapter.supports(mob)) {
                    // Structural ownership, on or off: never offered to a later adapter.
                    cached = adapter;
                    break;
                }
                if (adapter.isActive() && adapter.bindingProblem().isEmpty() && adapter.supports(mob)) {
                    cached = adapter;
                    break;
                }
            }
            CLAIMS.put(mob.getType(), cached);
        }
        return cached instanceof NativeCharacterAdapter adapter && adapter.acceptsInstance(mob) ? adapter : null;
    }

    /** The adapter bridging this actor right now: it claims it, its bindings hold and its bridge is switched on. */
    public static NativeCharacterAdapter bridging(Entity entity) {
        if (!(entity instanceof Mob mob)) {
            return null;
        }
        NativeCharacterAdapter adapter = claimant(mob);
        return adapter != null && adapter.isActive() && adapter.bindingProblem().isEmpty() && adapter.bridgesActor(mob)
                ? adapter : null;
    }

    /** Forgets which adapter claims which type. Called when tags or the config reload. */
    public static void invalidate() {
        CLAIMS.clear();
    }
}
