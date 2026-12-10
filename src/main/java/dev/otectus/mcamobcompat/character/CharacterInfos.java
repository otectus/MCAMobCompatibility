package dev.otectus.mcamobcompat.character;

import dev.otectus.mcamobcompat.api.CharacterInfo;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.mca.McaEntities;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.util.Optional;
import java.util.Set;

/**
 * Builds the public {@link CharacterInfo} snapshots behind {@code MobCompatibilityAPI}: the record read as
 * add-ons need it, with the adapter's own answers for standing, law enforcement and native trading, and
 * the integration's switch shown as an overlay on the lifecycle rather than a state of its own.
 */
public final class CharacterInfos {

    private CharacterInfos() {
    }

    /** The snapshot for an actor, a hidden identity, or a released person by their own UUID. */
    public static Optional<CharacterInfo> of(Entity entity) {
        GuardIdentityData data = GuardIdentityStore.get(entity.getServer());
        GuardIdentityData.Entry entry = data.find(entity.getUUID());
        if (entry == null) {
            entry = data.findByProxy(entity.getUUID());
        }
        if (entry == null && entity instanceof net.minecraft.world.entity.npc.Villager villager
                && CharacterSettlement.settledStamp(villager) != null) {
            // Only a person carrying a settlement's stamp is looked up by journal: never a scan per villager.
            entry = releasedRecordOf(data, entity);
        }
        if (entry == null) {
            return Optional.empty();
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.byId(entry.adapter()).orElse(null);
        Mob actor = entity instanceof Mob mob && mob.getUUID().equals(entry.uuid()) ? mob
                : entry.proxyUuid() != null && entry.proxyUuid().equals(entity.getUUID()) ? GuardProxy.guardOf(entity) : null;
        boolean released = entry.state() == CharacterState.RELEASED;
        // An adapter's standing is a property of its role; it is asked with the actor when the actor is here.
        CharacterInfo.Standing standing = released ? CharacterInfo.Standing.RESIDENT
                : adapter != null ? adapter.standing(actor) : CharacterInfo.Standing.SERVICE;
        Set<Capability> capabilities = adapter == null || actor == null ? Set.of() : adapter.capabilities(actor);
        boolean lawEnforcement = !released && standing == CharacterInfo.Standing.SERVICE
                && capabilities.contains(Capability.LAW_ENFORCEMENT);
        boolean nativeTrading = !released && standing == CharacterInfo.Standing.VISITOR
                && (actor == null || capabilities.contains(Capability.NATIVE_INTERFACE));
        return Optional.of(new CharacterInfo(entry.characterUuid(), entry.uuid(), Optional.ofNullable(entry.proxyUuid()),
                entry.adapter(), entry.actorType(), entry.generation(), standing,
                lifecycle(data, entry, adapter), lawEnforcement, nativeTrading));
    }

    /** Whether this player may talk to this character's person now; an ordinary villager always may. */
    public static boolean maySocialize(Entity entity, Player player) {
        if (!(player instanceof ServerPlayer server)) {
            return false;
        }
        Mob actor = entity instanceof Mob mob && !McaEntities.isMcaVillager(mob) ? mob
                : GuardProxy.isProxy(entity) ? GuardProxy.guardOf(entity) : null;
        if (actor == null) {
            return McaEntities.isMcaVillager(entity) && !GuardProxy.isProxy(entity);
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.bridging(actor);
        return adapter != null && adapter.opensMcaInteraction() && adapter.socialAccess(actor, server).allowed();
    }

    static CharacterInfo.Lifecycle lifecycle(GuardIdentityData data, GuardIdentityData.Entry entry,
                                             NativeCharacterAdapter adapter) {
        if (data.isQuarantined(entry.uuid())) {
            return CharacterInfo.Lifecycle.QUARANTINED;
        }
        switch (entry.state()) {
            case DECEASED -> {
                return CharacterInfo.Lifecycle.DECEASED;
            }
            case DEPARTED -> {
                return CharacterInfo.Lifecycle.DEPARTED;
            }
            case RELEASED, SUSPENDED -> {
                return CharacterInfo.Lifecycle.RELEASED;
            }
            default -> {
            }
        }
        if (adapter != null && (!adapter.isActive() || !adapter.mcaSocialBehavior()
                || !adapter.bridgesActorType(entry.actorType()))) {
            return CharacterInfo.Lifecycle.SUSPENDED;
        }
        return entry.state() == CharacterState.ACTIVE ? CharacterInfo.Lifecycle.ACTIVE : CharacterInfo.Lifecycle.WAITING;
    }

    /** The released record whose last journal entry names this person, for a person who has gone home. */
    private static GuardIdentityData.Entry releasedRecordOf(GuardIdentityData data, Entity person) {
        for (GuardIdentityData.Entry entry : data.entries()) {
            if (entry.state() != CharacterState.RELEASED) {
                continue;
            }
            for (GuardIdentityData.Transition transition : entry.journal()) {
                if (person.getUUID().equals(transition.identity())) {
                    return entry;
                }
            }
        }
        return null;
    }
}
