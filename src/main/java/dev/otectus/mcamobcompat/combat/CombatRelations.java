package dev.otectus.mcamobcompat.combat;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.McaMobCompatConfig;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapter;
import dev.otectus.mcamobcompat.character.NativeCharacterAdapters;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardReflection;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import dev.otectus.mcamobcompat.integration.workers.WorkersAdapter;
import dev.otectus.mcamobcompat.mca.McaEntities;
import dev.otectus.mcamobcompat.util.ConfigAccess;
import dev.otectus.mcamobcompat.util.ModIds;
import dev.otectus.mcamobcompat.integration.guardvillagers.GuardVillagersAdapter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.scores.Team;

import java.util.Optional;
import java.util.UUID;

/**
 * The facts {@link CombatPolicy} decides on, read from the live entities: who really dealt a hit and who
 * really took it, what each is, and how they stand.
 *
 * <p>A projectile is resolved to its shooter, and a hidden identity to its actor, before anything is
 * decided, so a hit is judged between the two bodies that fight. Owners are read through each native
 * mod's own accessor (Recruits' owner, the player a Guard Villagers guard follows, vanilla
 * {@link OwnableEntity}); factions are vanilla scoreboard teams, with Villager Recruits' own diplomacy
 * between them. MCA villages have no teams: a native NPC that is fighting an MCA villager is the village's
 * enemy, and one that is not is treated as friendly to it.
 */
public final class CombatRelations {

    private static final ResourceLocation MCA_GUARD = McaMobCompat.location(ModIds.MCA, "guard");
    private static final ResourceLocation MCA_ARCHER = McaMobCompat.location(ModIds.MCA, "archer");

    private CombatRelations() {
    }

    /** One hit, resolved and classified. */
    public record Hit(LivingEntity attacker, LivingEntity victim, CombatPolicy.Kind attackerKind,
                      CombatPolicy.Kind victimKind, CombatPolicy.Relation relation, boolean deliberate,
                      boolean selfDefence) {

        public boolean protectedHit() {
            return CombatPolicy.protects(attackerKind, victimKind, relation, deliberate, selfDefence, options());
        }

        public boolean socialConsequences() {
            return CombatPolicy.socialConsequences(relation, selfDefence);
        }
    }

    /** The server's options. */
    public static CombatPolicy.Options options() {
        return new CombatPolicy.Options(
                ConfigAccess.bool(McaMobCompatConfig.SERVER.protectAlliedFire, true),
                ConfigAccess.bool(McaMobCompatConfig.SERVER.protectNeutralCivilians, true));
    }

    /**
     * The hit from {@code source} (the damage source's entity, or a projectile) on {@code victim}, resolved
     * to the bodies that fight; null when either side is missing or they are the same body.
     */
    public static Hit resolve(Entity source, Entity victim) {
        LivingEntity attacker = body(shooter(source));
        LivingEntity target = body(victim);
        if (attacker == null || target == null || attacker == target) {
            return null;
        }
        CombatPolicy.Kind attackerKind = kind(attacker);
        CombatPolicy.Kind victimKind = kind(target);
        boolean deliberate = attacker instanceof Mob mob && targets(mob, target);
        boolean selfDefence = target instanceof Mob mob && targets(mob, attacker);
        return new Hit(attacker, target, attackerKind, victimKind, relation(attacker, attackerKind, target, victimKind),
                deliberate, selfDefence);
    }

    /** Whether this mob's current target is that body (or that body's hidden identity). */
    private static boolean targets(Mob mob, LivingEntity body) {
        LivingEntity target = mob.getTarget();
        return target != null && (target == body || body(target) == body);
    }

    /** The shooter of a projectile, or the entity itself. */
    private static Entity shooter(Entity source) {
        Entity current = source;
        for (int i = 0; i < 4 && current instanceof Projectile projectile && projectile.getOwner() != null; i++) {
            current = projectile.getOwner();
        }
        return current;
    }

    /** The body that fights: a hidden identity's actor, or the entity itself. */
    private static LivingEntity body(Entity entity) {
        if (entity != null && !entity.level().isClientSide && GuardProxy.isProxy(entity)) {
            Mob actor = GuardProxy.guardOf(entity);
            return actor;
        }
        return entity instanceof LivingEntity living ? living : null;
    }

    static CombatPolicy.Kind kind(LivingEntity entity) {
        if (entity instanceof Player) {
            return CombatPolicy.Kind.PLAYER;
        }
        if (McaEntities.isMcaVillager(entity) && entity instanceof Villager villager) {
            ResourceLocation profession = BuiltInRegistries.VILLAGER_PROFESSION.getKey(villager.getVillagerData().getProfession());
            boolean combatant = MCA_GUARD.equals(profession) || MCA_ARCHER.equals(profession) || villager.getTarget() != null;
            return combatant ? CombatPolicy.Kind.MCA_COMBATANT : CombatPolicy.Kind.MCA_CIVILIAN;
        }
        NativeCharacterAdapter adapter = NativeCharacterAdapters.claimant(entity);
        if (adapter != null && entity instanceof Mob mob) {
            return adapter.combatKind(mob);
        }
        return CombatPolicy.Kind.OTHER;
    }

    static CombatPolicy.Relation relation(LivingEntity a, CombatPolicy.Kind aKind, LivingEntity b, CombatPolicy.Kind bKind) {
        if (dev.otectus.mcamobcompat.integration.ambush.AmbushContext.allowEncounterHostileCombat(a, b)) {
            return CombatPolicy.Relation.ENEMY;
        }
        UUID ownerA = owner(a).orElse(null);
        UUID ownerB = owner(b).orElse(null);
        if (ownerA != null && ownerA.equals(ownerB)) {
            return CombatPolicy.Relation.ALLY;
        }
        boolean mcaA = aKind == CombatPolicy.Kind.MCA_COMBATANT || aKind == CombatPolicy.Kind.MCA_CIVILIAN;
        boolean mcaB = bKind == CombatPolicy.Kind.MCA_COMBATANT || bKind == CombatPolicy.Kind.MCA_CIVILIAN;
        if (mcaA && mcaB) {
            return CombatPolicy.Relation.ALLY;
        }
        if (mcaA != mcaB) {
            // A village and a native NPC: enemies while the native NPC is fighting a villager, friends otherwise.
            LivingEntity nativeSide = mcaA ? b : a;
            return fightsVillagers(nativeSide) ? CombatPolicy.Relation.ENEMY : CombatPolicy.Relation.ALLY;
        }
        Team teamA = a.getTeam();
        Team teamB = b.getTeam();
        if (teamA != null && teamB != null) {
            if (teamA == teamB || teamA.getName().equals(teamB.getName())) {
                return CombatPolicy.Relation.ALLY;
            }
            Optional<String> diplomacy = RecruitsBinding.relation(teamA.getName(), teamB.getName());
            if (diplomacy.isPresent()) {
                return switch (diplomacy.get()) {
                    case "ALLY" -> CombatPolicy.Relation.ALLY;
                    case "ENEMY" -> CombatPolicy.Relation.ENEMY;
                    default -> CombatPolicy.Relation.NEUTRAL;
                };
            }
            return RecruitsBinding.canReadDiplomacy() ? CombatPolicy.Relation.NEUTRAL : CombatPolicy.Relation.UNKNOWN;
        }
        // At most one side is in a faction and they share no owner: nobody declared anything.
        return CombatPolicy.Relation.NEUTRAL;
    }

    /** Whether a native NPC is fighting an MCA villager (or a character's actor standing for one). */
    private static boolean fightsVillagers(LivingEntity entity) {
        if (!(entity instanceof Mob mob) || mob.getTarget() == null) {
            return false;
        }
        LivingEntity target = mob.getTarget();
        return McaEntities.isMcaVillager(target) || (target instanceof Mob actor && GuardProxy.proxyOf(actor) != null);
    }

    /** The player that owns this NPC, through its own mod's accessor, if it has one. */
    static Optional<UUID> owner(LivingEntity entity) {
        if (RecruitsBinding.isRecruit(entity)) {
            return RecruitsBinding.owner(entity);
        }
        if (entity instanceof Mob mob && NativeCharacterAdapters.claimant(mob) == GuardVillagersAdapter.INSTANCE) {
            Optional<UUID> guardOwner = GuardReflection.ownerId(mob);
            if (guardOwner.isPresent()) {
                return guardOwner;
            }
        }
        if (entity instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
            return Optional.of(ownable.getOwnerUUID());
        }
        return Optional.empty();
    }
}
