package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.CharacterRole;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * The client's render views: one detached MCA villager per character on screen, carrying that
 * person's synced appearance, drawn in place of the native actor.
 *
 * <p><b>A view is never in the world.</b> It is created through MCA's own registered entity type for
 * the client level -- exactly as MCA's editor creates its previews -- and never added to it, never
 * ticked, never saved, and never given the identity's UUID, so nothing else can mistake it for a
 * villager. Everything MCA draws comes from MCA's own synced data, copied from the hidden identity,
 * which the client tracks like any entity: genes, gender, skin, hair, clothes, dyes, age and traits,
 * whatever this MCA build syncs, and MCA's own custom-skin loading reacts to it as it would on any
 * villager. The identity's shared entity data -- invisibility above all -- is never copied.
 *
 * <p><b>Cheap to keep current.</b> A view is refreshed when the server's appearance revision for the
 * character moves, when the identity entity was replaced, and otherwise by a bounded reconciliation: a
 * fingerprint of the identity's synced values, taken every half second for views in use, never every
 * frame and never through NBT. A view that has not been drawn for thirty seconds is dropped, and the
 * cache never holds more than {@link #LIMIT}.
 *
 * <p><b>Role outfits.</b> Where the server enables them ({@code [characters] roleOutfits}, sent as its policy)
 * and this client has not turned them off ({@code [rendering] roleOutfits}), a recruit, worker, noble or cook is
 * drawn in its role's outfit ({@link CharacterRole#outfit}): MCA's own clothing value, set on the view alone
 * after every copy of the person's appearance. The person's own clothes -- the identity's synced value, the
 * saved villager, MCA's editor -- are never touched, so they are back the moment the role or the outfit ends;
 * taking an outfit off starts the view again from an exact copy.
 */
public final class CharacterRenderViews {

    /** Upper bound on views kept, whatever a server sends. */
    static final int LIMIT = 512;

    /** Views not drawn for this long are dropped. */
    private static final long IDLE_TICKS = 600L;

    /** How often a view in use is reconciled with its identity, in client ticks. */
    private static final int RECONCILE_INTERVAL = 10;

    /** The data ids every entity shares; a person's appearance lives above them. */
    private static final int FIRST_SUBCLASS_ID = 16;

    /** Identity UUID to its view. Access-ordered, so the eldest is the least recently drawn. */
    private static final Map<UUID, View> VIEWS = new LinkedHashMap<>(64, 0.75F, true);

    /** Identities whose view could not be created on this client: drawn natively, tried again later. */
    private static final Set<UUID> FAILED = new HashSet<>();

    private static boolean warnedCreate;
    private static long clock;

    private CharacterRenderViews() {
    }

    static final class View {
        final Villager villager;
        final int identityId;
        int revision;
        int fingerprint;
        long lastUsed;
        long reconcileAt;
        /** The outfit set on this view, or null: the person's own clothes. */
        String outfit;
        /** The synced value ids the outfit changed, which the identity need not hold. */
        final Set<Integer> outfitIds = new HashSet<>();
        /** The actor type the role below was read for, its role and outfit, and Sea Dwellers variant, cached per view. */
        EntityType<?> roleType;
        CharacterRole role;
        String roleOutfit;
        int seaVariant = Integer.MIN_VALUE;
        /** Whether Townstead client stores hold entries keyed to this view's runtime id. */
        boolean townsteadMirrored;
        /** Whether Townstead data was found on the identity during sync. */
        boolean townsteadSynced;
        /** Client clock of the last Townstead sync check, capping retries to once per tick. */
        long townsteadCheckedAt = Long.MIN_VALUE;

        View(Villager villager, int identityId) {
            this.villager = villager;
            this.identityId = identityId;
        }
    }

    /**
     * The current view of this identity, created or refreshed as needed; null when no view can be made,
     * in which case the native renderer is used.
     */
    static Villager viewOf(Villager identity, ProxyPairs.Pair pair, LivingEntity actor) {
        if (identity == null || !(identity.level() instanceof ClientLevel level) || FAILED.contains(identity.getUUID())) {
            return null;
        }
        View view = VIEWS.get(identity.getUUID());
        if (view == null || view.identityId != identity.getId() || view.villager.level() != level
                || view.villager.getType() != identity.getType()) {
            release(view);
            view = create(identity, level);
            if (view == null) {
                return null;
            }
            VIEWS.put(identity.getUUID(), view);
            while (VIEWS.size() > LIMIT) {
                Iterator<Map.Entry<UUID, View>> eldest = VIEWS.entrySet().iterator();
                View evicted = eldest.next().getValue();
                eldest.remove();
                release(evicted);
            }
        }
        view.lastUsed = clock;
        int revision = pair == null ? 0 : pair.appearanceRevision();
        if (revision != view.revision || clock >= view.reconcileAt) {
            view.reconcileAt = clock + RECONCILE_INTERVAL;
            int fingerprint = fingerprint(identity);
            boolean syncedTownstead = false;
            if (fingerprint != view.fingerprint || revision != view.revision) {
                if (!copyAppearance(identity, view)) {
                    // A value went back to its default on the identity: a fresh view is the exact copy.
                    view = replace(identity, level);
                    if (view == null) {
                        return null;
                    }
                    syncedTownstead = true;
                } else if (view.outfit != null) {
                    // The copy put the person's own clothes back on the view: the outfit goes over them again.
                    String outfit = view.outfit;
                    view.outfit = null;
                    dress(view, outfit);
                }
                view.fingerprint = fingerprint;
                view.revision = revision;
            }
            if (!syncedTownstead) {
                syncTownstead(identity, view);
            }
        }
        if (!view.townsteadSynced && clock != view.townsteadCheckedAt && TownsteadRenderBridge.anyOptionEnabled()) {
            syncTownstead(identity, view);
        } else if (view.townsteadMirrored && !TownsteadRenderBridge.anyOptionEnabled()) {
            release(view);
        }
        String outfit = outfitFor(view, actor, pair);
        if (!Objects.equals(outfit, view.outfit)) {
            if (view.outfit != null) {
                // Taking an outfit off, or changing it: start from an exact copy of the person.
                int revisionSeen = view.revision;
                int fingerprintSeen = view.fingerprint;
                view = replace(identity, level);
                if (view == null) {
                    return null;
                }
                view.revision = revisionSeen;
                view.fingerprint = fingerprintSeen;
            }
            dress(view, outfit);
        }
        return view.villager;
    }

    /** Drops this identity's view for a fresh, exact copy of the person. */
    private static View replace(Villager identity, ClientLevel level) {
        release(VIEWS.remove(identity.getUUID()));
        View fresh = create(identity, level);
        if (fresh == null) {
            return null;
        }
        fresh.lastUsed = clock;
        VIEWS.put(identity.getUUID(), fresh);
        return fresh;
    }

    /**
     * The outfit this view should wear for this actor now: its role's, when the server's policy for the
     * actor's adapter enables role outfits and this client draws them; otherwise null.
     */
    private static String outfitFor(View view, LivingEntity actor, ProxyPairs.Pair pair) {
        if (actor == null || pair == null || !ConfigAccess.bool(McaMobCompatConfig.CLIENT.roleOutfits, true)) {
            return null;
        }
        if (TownsteadRenderBridge.usesAlternateRig(view.villager)) {
            return null;
        }
        Integer flags = ProxyPairs.clientPolicyFlags(actor);
        if (flags == null || (flags & ProxyPairs.Policy.ROLE_OUTFITS) == 0) {
            return null;
        }
        EntityType<?> type = actor.getType();
        var key = EntityType.getKey(type);
        boolean seaEntity = key != null
                && dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole.isEligibleEntity(
                        key.getNamespace(), key.getPath());
        int seaVariant = seaEntity
                ? dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersReflection.variant(actor).orElse(0)
                : Integer.MIN_VALUE;
        if (view.roleType != type || view.seaVariant != seaVariant) {
            view.roleType = type;
            view.seaVariant = seaVariant;
            if (seaEntity) {
                view.role = null;
                var seaRole = dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole.of(
                        key.getNamespace(), key.getPath(), seaVariant);
                view.roleOutfit = seaRole == null ? null : seaRole.outfit(pair.character());
            } else {
                view.role = CharacterRole.of(key);
                view.roleOutfit = view.role == null ? null : view.role.outfit(pair.character());
            }
        }
        return view.roleOutfit;
    }

    /** Sets this outfit on the view alone, noting which synced values it changed. */
    private static void dress(View view, String outfit) {
        if (outfit == null) {
            view.outfit = null;
            return;
        }
        Map<Integer, Object> before = values(view.villager);
        if (!McaBinding.setClothes(view.villager, outfit)) {
            return;
        }
        Map<Integer, Object> after = values(view.villager);
        for (Map.Entry<Integer, Object> entry : after.entrySet()) {
            if (!Objects.equals(entry.getValue(), before.get(entry.getKey()))) {
                view.outfitIds.add(entry.getKey());
            }
        }
        view.outfit = outfit;
    }

    private static Map<Integer, Object> values(Villager villager) {
        Map<Integer, Object> values = new java.util.HashMap<>();
        List<SynchedEntityData.DataValue<?>> held = villager.getEntityData().getNonDefaultValues();
        if (held != null) {
            for (SynchedEntityData.DataValue<?> value : held) {
                values.put(value.id(), value.value());
            }
        }
        return values;
    }

    private static View create(Villager identity, ClientLevel level) {
        try {
            EntityType<?> type = identity.getType();
            Entity created = type.create(level);
            if (!(created instanceof Villager villager)) {
                throw new IllegalStateException(EntityType.getKey(type) + " did not create a villager");
            }
            View view = new View(villager, identity.getId());
            copyAppearance(identity, view);
            view.fingerprint = fingerprint(identity);
            syncTownstead(identity, view);
            return view;
        } catch (RuntimeException failure) {
            FAILED.add(identity.getUUID());
            if (!warnedCreate) {
                warnedCreate = true;
                McaMobCompat.LOGGER.warn("Could not create an MCA render view for {}; such characters are drawn by "
                        + "their own mod's renderer.", identity.getUUID(), failure);
            }
            return null;
        }
    }

    /**
     * Copies every synced value above the shared entity data from the identity onto the view. False
     * when the view holds a value the identity no longer does, which only a fresh view can undo.
     */
    private static boolean copyAppearance(Villager identity, View view) {
        List<SynchedEntityData.DataValue<?>> source = identity.getEntityData().getNonDefaultValues();
        List<SynchedEntityData.DataValue<?>> copied = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        if (source != null) {
            for (SynchedEntityData.DataValue<?> value : source) {
                if (value.id() >= FIRST_SUBCLASS_ID) {
                    copied.add(value);
                    ids.add(value.id());
                }
            }
        }
        List<SynchedEntityData.DataValue<?>> held = view.villager.getEntityData().getNonDefaultValues();
        if (held != null) {
            for (SynchedEntityData.DataValue<?> value : held) {
                if (value.id() >= FIRST_SUBCLASS_ID && !ids.contains(value.id()) && !view.outfitIds.contains(value.id())) {
                    return false;
                }
            }
        }
        if (!copied.isEmpty()) {
            view.villager.getEntityData().assignValues(copied);
        }
        view.villager.refreshDimensions();
        return true;
    }

    /** A cheap hash of the identity's synced appearance: ids and values, no allocation of NBT. */
    static int fingerprint(Villager identity) {
        List<SynchedEntityData.DataValue<?>> values = identity.getEntityData().getNonDefaultValues();
        if (values == null) {
            return 0;
        }
        int hash = 1;
        for (SynchedEntityData.DataValue<?> value : values) {
            if (value.id() >= FIRST_SUBCLASS_ID) {
                hash = 31 * hash + value.id();
                hash = 31 * hash + (value.value() == null ? 0 : value.value().hashCode());
            }
        }
        return hash;
    }

    private static void syncTownstead(Villager identity, View view) {
        if (TownsteadRenderBridge.anyOptionEnabled()) {
            view.townsteadSynced = TownsteadRenderBridge.sync(identity, view.villager);
            view.townsteadMirrored = true;
            view.townsteadCheckedAt = clock;
        } else if (view.townsteadMirrored) {
            release(view);
        }
    }

    private static void release(View view) {
        if (view != null && view.townsteadMirrored) {
            TownsteadRenderBridge.release(view.villager);
            view.townsteadMirrored = false;
            view.townsteadSynced = false;
        }
    }

    /** Forgets one identity's view and failure, after its association changed. */
    public static void invalidate(UUID identity) {
        if (identity != null) {
            release(VIEWS.remove(identity));
            FAILED.remove(identity);
        }
    }

    /** Ages the cache: one client tick. */
    static void tick(ClientLevel level) {
        clock++;
        if (clock % 20 != 0) {
            return;
        }
        Iterator<View> it = VIEWS.values().iterator();
        while (it.hasNext()) {
            View view = it.next();
            if (clock - view.lastUsed > IDLE_TICKS || view.villager.level() != level) {
                it.remove();
                release(view);
            }
        }
        if (clock % 1200 == 0) {
            FAILED.clear();
        }
    }

    /** Drops every view, on logout and level change. */
    public static void clear() {
        for (View view : VIEWS.values()) {
            release(view);
        }
        VIEWS.clear();
        FAILED.clear();
        NativePoseAdapter.clear();
    }

    /** How many views are cached, for diagnostics and the profiling notes. */
    public static int size() {
        return VIEWS.size();
    }
}
