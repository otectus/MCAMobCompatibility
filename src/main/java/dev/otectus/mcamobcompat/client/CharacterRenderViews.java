package dev.otectus.mcamobcompat.client;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.character.CharacterRole;
import dev.otectus.mcamobcompat.mca.McaBinding;
import dev.otectus.mcamobcompat.mca.VillagerDataIds;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.Villager;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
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

    /** Minimum client ticks between retries when Townstead mirror data was not yet available. */
    private static final long TOWNSTEAD_RETRY_INTERVAL = 20L;

    /** Maximum number of released synthetic view IDs kept for reuse across view replacements. */
    private static final int RECYCLED_VIEW_ID_LIMIT = 512;

    /**
     * Synthetic negative entity IDs for detached preview views, guaranteed disjoint from all server-assigned
     * positive entity IDs on dedicated servers so {@link TownsteadRenderBridge} never collides with live villagers.
     */
    private static final java.util.concurrent.atomic.AtomicInteger SYNTHETIC_VIEW_IDS =
            new java.util.concurrent.atomic.AtomicInteger();

    private static final Deque<Integer> RECYCLED_VIEW_IDS = new ArrayDeque<>();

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
        /** The actor type the role below was read for, its role and outfit, and Sea Dwellers / species variants, cached per view. */
        EntityType<?> roleType;
        String roleOutfit;
        int seaVariant = Integer.MIN_VALUE;
        Object speciesVariantKey;
        /** Whether Townstead client stores hold entries keyed to this view's runtime id. */
        boolean townsteadMirrored;
        /** Whether Townstead data was found on the identity during sync. */
        boolean townsteadSynced;
        /** Client clock of the last Townstead sync check, capping retries to once per tick. */
        long townsteadCheckedAt = Long.MIN_VALUE;
        /** Cached left-handed trait alignment state matching {@code actor.getMainArm()}. */
        Boolean leftHanded;

        View(Villager villager, int identityId) {
            this.villager = villager;
            this.identityId = identityId;
        }
    }

    /**
     * The current view of this identity, created or refreshed as needed; null when no view can be made,
     * in which case the native renderer is used. Public for client portrait/minimap companions.
     */
    public static Villager viewOf(Villager identity, ProxyPairs.Pair pair, LivingEntity actor) {
        if (identity == null || !(identity.level() instanceof ClientLevel level) || FAILED.contains(identity.getUUID())) {
            return null;
        }
        View view = VIEWS.get(identity.getUUID());
        if (view == null || view.identityId != identity.getId() || view.villager.level() != level
                || view.villager.getType() != identity.getType()) {
            dispose(view);
            view = create(identity, level);
            if (view == null) {
                return null;
            }
            VIEWS.put(identity.getUUID(), view);
            while (VIEWS.size() > LIMIT) {
                Iterator<Map.Entry<UUID, View>> eldest = VIEWS.entrySet().iterator();
                View evicted = eldest.next().getValue();
                eldest.remove();
                dispose(evicted);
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
        if (!view.townsteadSynced
                && (view.townsteadCheckedAt == Long.MIN_VALUE || clock - view.townsteadCheckedAt >= TOWNSTEAD_RETRY_INTERVAL)
                && TownsteadRenderBridge.anyOptionEnabled()) {
            syncTownstead(identity, view);
        } else if (view.townsteadMirrored && !TownsteadRenderBridge.anyOptionEnabled()) {
            releaseTownstead(view);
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
        alignHandedness(view, actor);
        return view.villager;
    }

    private static void alignHandedness(View view, LivingEntity actor) {
        if (actor == null || !McaBinding.canSyncLeftHanded()) {
            return;
        }
        boolean wantLeft = actor.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
        if (Objects.equals(view.leftHanded, wantLeft)) {
            return;
        }
        Boolean current = McaBinding.hasLeftHandedTrait(view.villager).orElse(null);
        if (current != null && current.booleanValue() != wantLeft) {
            Map<Integer, Object> before = values(view.villager);
            if (McaBinding.setLeftHandedTrait(view.villager, wantLeft)) {
                Map<Integer, Object> after = values(view.villager);
                for (Map.Entry<Integer, Object> entry : after.entrySet()) {
                    if (!Objects.equals(entry.getValue(), before.get(entry.getKey()))) {
                        view.outfitIds.add(entry.getKey());
                    }
                }
            }
        }
        view.leftHanded = wantLeft;
    }

    /** Drops this identity's view for a fresh, exact copy of the person. */
    private static View replace(Villager identity, ClientLevel level) {
        dispose(VIEWS.remove(identity.getUUID()));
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
        boolean speciesEntity = SpeciesRenderState.isSpeciesActor(actor);
        Object speciesVariant = speciesEntity ? SpeciesRenderState.variantKey(actor) : null;
        boolean seaEntity = !speciesEntity && key != null
                && dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellerRole.isEligibleEntity(
                        key.getNamespace(), key.getPath());
        int seaVariant = seaEntity
                ? dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersReflection.variant(actor).orElse(0)
                : Integer.MIN_VALUE;
        if (view.roleType != type || view.seaVariant != seaVariant
                || !Objects.equals(view.speciesVariantKey, speciesVariant)) {
            view.roleType = type;
            view.seaVariant = seaVariant;
            view.speciesVariantKey = speciesVariant;
            view.roleOutfit = resolveRoleOutfit(actor, pair.character());
        }
        return view.roleOutfit;
    }

    static String resolveRoleOutfit(LivingEntity actor, UUID character) {
        if (SpeciesRenderState.isSpeciesActor(actor)) {
            return SpeciesRenderState.resolveOutfit(actor, character);
        }
        var role = actor instanceof net.minecraft.world.entity.Mob mob
                ? dev.otectus.mcamobcompat.integration.seadwellers.SeaDwellersAdapter.resolveRole(mob) : null;
        if (role != null) {
            return role.outfit(character);
        }
        CharacterRole characterRole = CharacterRole.of(EntityType.getKey(actor.getType()));
        return characterRole == null ? null : characterRole.outfit(character);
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

    static int nextSyntheticViewId() {
        synchronized (RECYCLED_VIEW_IDS) {
            Integer recycled = RECYCLED_VIEW_IDS.pollFirst();
            if (recycled != null) {
                return recycled;
            }
        }
        return -100_000 - (SYNTHETIC_VIEW_IDS.incrementAndGet() & 0x3FFF_FFFF);
    }

    private static View create(Villager identity, ClientLevel level) {
        try {
            EntityType<?> type = identity.getType();
            Entity created = type.create(level);
            if (!(created instanceof Villager villager)) {
                throw new IllegalStateException(EntityType.getKey(type) + " did not create a villager");
            }
            villager.setId(nextSyntheticViewId());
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
        view.leftHanded = null;
        List<SynchedEntityData.DataValue<?>> source = identity.getEntityData().getNonDefaultValues();
        List<SynchedEntityData.DataValue<?>> held = view.villager.getEntityData().getNonDefaultValues();
        if (held != null) {
            for (int i = 0, n = held.size(); i < n; i++) {
                int id = held.get(i).id();
                if (VillagerDataIds.isAppearanceDataId(id)
                        && !view.outfitIds.contains(id)
                        && !containsDataId(source, id)) {
                    return false;
                }
            }
        }
        if (source != null && !source.isEmpty()) {
            List<SynchedEntityData.DataValue<?>> copied = null;
            for (int i = 0, n = source.size(); i < n; i++) {
                SynchedEntityData.DataValue<?> value = source.get(i);
                if (VillagerDataIds.isAppearanceDataId(value.id())) {
                    if (copied == null) {
                        copied = new ArrayList<>();
                    }
                    copied.add(value);
                }
            }
            if (copied != null) {
                view.villager.getEntityData().assignValues(copied);
            }
        }
        view.villager.refreshDimensions();
        return true;
    }

    private static boolean containsDataId(List<SynchedEntityData.DataValue<?>> values, int id) {
        if (values == null) {
            return false;
        }
        for (int i = 0, n = values.size(); i < n; i++) {
            if (values.get(i).id() == id) {
                return true;
            }
        }
        return false;
    }

    /** A cheap hash of the identity's synced appearance: ids and values, no allocation of NBT. */
    static int fingerprint(Villager identity) {
        List<SynchedEntityData.DataValue<?>> values = identity.getEntityData().getNonDefaultValues();
        if (values == null) {
            return 0;
        }
        int hash = 1;
        for (int i = 0, n = values.size(); i < n; i++) {
            SynchedEntityData.DataValue<?> value = values.get(i);
            if (VillagerDataIds.isAppearanceDataId(value.id())) {
                hash = 31 * hash + value.id();
                hash = 31 * hash + Objects.hashCode(value.value());
            }
        }
        return hash;
    }

    private static void syncTownstead(Villager identity, View view) {
        if (TownsteadRenderBridge.anyOptionEnabled()) {
            view.townsteadSynced = TownsteadRenderBridge.sync(identity, view.villager);
            if (view.townsteadSynced) {
                view.townsteadMirrored = true;
            }
            view.townsteadCheckedAt = clock;
        } else if (view.townsteadMirrored) {
            releaseTownstead(view);
        }
    }

    private static void releaseTownstead(View view) {
        if (view != null && view.townsteadMirrored) {
            TownsteadRenderBridge.release(view.villager);
            view.townsteadMirrored = false;
            view.townsteadSynced = false;
        }
    }

    private static void dispose(View view) {
        if (view == null) {
            return;
        }
        releaseTownstead(view);
        int viewId = view.villager.getId();
        if (viewId <= -100_001) {
            synchronized (RECYCLED_VIEW_IDS) {
                if (RECYCLED_VIEW_IDS.size() < RECYCLED_VIEW_ID_LIMIT) {
                    RECYCLED_VIEW_IDS.offerLast(viewId);
                }
            }
        }
    }

    /** Forgets one identity's view and failure, after its association changed. */
    public static void invalidate(UUID identity) {
        if (identity != null) {
            dispose(VIEWS.remove(identity));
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
                dispose(view);
            }
        }
        if (clock % 1200 == 0) {
            FAILED.clear();
        }
    }

    /** Drops every view, on logout and level change. */
    public static void clear() {
        for (View view : VIEWS.values()) {
            releaseTownstead(view);
        }
        VIEWS.clear();
        FAILED.clear();
        synchronized (RECYCLED_VIEW_IDS) {
            RECYCLED_VIEW_IDS.clear();
        }
        SYNTHETIC_VIEW_IDS.set(0);
        NativePoseAdapter.clear();
        ArtificeGunPose.clear();
    }

    /** How many views are cached, for diagnostics and the profiling notes. */
    public static int size() {
        return VIEWS.size();
    }
}
