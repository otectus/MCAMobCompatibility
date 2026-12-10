package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardIdentityData;
import dev.otectus.mcamobcompat.bridge.GuardIdentityStore;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The 0.3.8 regression probe, server half: facing, ranged weapons, Recruits' work blocks, and appearance editing
 * with names. Active only for players whose name starts with {@code Regress}; every other probe ignores them.
 * Driven by {@link RegressClientProbe} through {@code /mcamobcompatprobe regress <step>}; every finding is a
 * {@code RUNTIME_PROBE REGRESS ...} log line.
 */
@Mod.EventBusSubscriber(modid = "mcamobcompat_probe")
public final class RegressProbe {

    static final int X0 = -64;
    static final int Z0 = 0;
    /** Lineup slot label to actor UUID. */
    private static final Map<String, UUID> LINEUP = new LinkedHashMap<>();
    /** Work-block test label to the villager placed there. */
    private static final Map<String, UUID> TABLES = new LinkedHashMap<>();
    private static final Map<String, String> TABLE_EXPECT = new HashMap<>();
    private static final Map<String, net.minecraft.world.phys.AABB> TABLE_PEN = new HashMap<>();
    private static final List<UUID> SPAWNED = new ArrayList<>();
    private static final Map<UUID, Integer> SHOTS = new HashMap<>();
    private static final Map<UUID, Integer> HITS = new HashMap<>();
    private static final List<UUID> TARGETS = new ArrayList<>();
    /** Per actor since the last report: ticks sampled, ticks a look goal ran, ticks locked on its own person, head turns. */
    private static final Map<UUID, int[]> LOOKS = new HashMap<>();
    private static final Map<UUID, Float> LAST_HEAD = new HashMap<>();

    private RegressProbe() {
    }

    /** A person's MCA name, read the way MCA answers it (its own tracked value), or "". */
    static String personName(Villager person) {
        var name = person == null ? null : person.getCustomName();
        return name == null || name.getString().isBlank() ? "" : name.getString();
    }

    static void log(String message) {
        RuntimeProbe.log("REGRESS " + message);
    }

    static boolean isRegress(String name) {
        return name != null && name.startsWith("Regress");
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("mcamobcompatprobe")
            .then(net.minecraft.commands.Commands.literal("regress")
                .then(net.minecraft.commands.Commands.argument("step", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(c -> step(c.getSource().getPlayerOrException(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(c, "step"), ""))
                    .then(net.minecraft.commands.Commands.argument("arg", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(c -> step(c.getSource().getPlayerOrException(),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(c, "step"),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(c, "arg")))))));
    }

    private static int step(ServerPlayer p, String step, String arg) {
        if (!isRegress(p.getName().getString())) {
            return 0;
        }
        try {
            switch (step) {
                case "setup" -> setup(p, arg);
                case "observer" -> observer(p);
                case "rot" -> rotations(p, arg);
                case "tp" -> teleport(p, Integer.parseInt(arg));
                case "near" -> near(p, arg);
                case "give" -> give(p, arg);
                case "names" -> names(p, arg);
                case "look" -> appearance(p, arg);
                case "spawn" -> spawnRecruits(p, Integer.parseInt(arg));
                case "target" -> targets(p);
                case "ranged" -> ranged(p, arg);
                case "tables" -> tables(p, arg);
                case "persist" -> persist(p);
                default -> log("UNKNOWN_STEP " + step);
            }
        } catch (RuntimeException failure) {
            log("STEP_FAILED step=" + step + " " + failure);
            McaMobCompat.LOGGER.warn("Regression probe step {} failed", step, failure);
        }
        return 1;
    }

    // ---------------------------------------------------------------------------------------------- setup

    private static void setup(ServerPlayer p, String arg) {
        ServerLevel level = p.serverLevel();
        level.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL, true);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.setDayTime(6000L);
        for (int dx = -14; dx < 50; dx++) {
            for (int dz = -12; dz < 22; dz++) {
                level.setBlockAndUpdate(new BlockPos(X0 + dx, 99, Z0 + dz), Blocks.STONE.defaultBlockState());
                for (int y = 100; y < 106; y++) {
                    level.setBlockAndUpdate(new BlockPos(X0 + dx, y, Z0 + dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(level, X0 + 0.5, 100, Z0 - 4.5, 0.0F, 10.0F);
        // The lineup, three blocks south of the player, every actor first turned to face west (yaw 90), so an
        // actor stuck at yaw 0 (south) is told apart from one that never turned.
        String[][] lineup = {
                {"recruit", "recruits:recruit"}, {"bowman", "recruits:bowman"}, {"crossbowman", "recruits:crossbowman"},
                {"guard", "guardvillagers:guard"}, {"pillager", "minecraft:pillager"},
                {"vindicator", "minecraft:vindicator"}, {"mca", "mca:male_villager"},
                {"gunslinger", "irons_artifice:gunslinger"}, {"gunrecruit", "recruits:recruit"}};
        int slot = 0;
        int hostileSlot = 0;
        pen(level, true);
        for (String[] entry : lineup) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(entry[1])).orElse(null);
            if (type == null) {
                log("LINEUP_SKIPPED " + entry[0] + " type=" + entry[1] + " (mod absent)");
                continue;
            }
            boolean hostile = entry[0].equals("pillager") || entry[0].equals("vindicator") || entry[0].equals("gunslinger");
            Mob mob = hostile ? spawn(level, type, X0 - 4 + (hostileSlot++) * 3.0 + 0.5, Z0 + 14.5, 90.0F)
                    : spawn(level, type, X0 - 8 + slot++ * 2.0 + 0.5, Z0 + 0.5, 90.0F);
            if (mob == null) {
                log("LINEUP_FAILED " + entry[0]);
                continue;
            }
            switch (entry[0]) {
                case "bowman" -> {
                    mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                    giveRecruitAmmo(mob, new ItemStack(Items.ARROW, 64));
                }
                case "crossbowman" -> {
                    mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
                    giveRecruitAmmo(mob, new ItemStack(Items.ARROW, 64));
                }
                case "guard" -> mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
                case "gunrecruit" -> {
                    var gun = BuiltInRegistries.ITEM.getOptional(new ResourceLocation("irons_artifice", "musket")).orElse(null);
                    if (gun == null) {
                        mob.discard();
                        log("LINEUP_SKIPPED gunrecruit (irons_artifice absent)");
                        continue;
                    }
                    mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(gun));
                    var ammo = BuiltInRegistries.ITEM.getOptional(new ResourceLocation("irons_artifice", "bullet")).orElse(null);
                    if (ammo != null) {
                        giveRecruitAmmo(mob, new ItemStack(ammo, 64));
                    }
                }
                default -> {
                }
            }
            LINEUP.put(entry[0], mob.getUUID());
            log("LINEUP " + entry[0] + " type=" + entry[1] + " actor=" + mob.getUUID() + " main="
                    + BuiltInRegistries.ITEM.getKey(mob.getMainHandItem().getItem()));
        }
        if (!"notables".equals(arg)) {
            tablesSetup(level);
        }
    }

    /** The illagers' glass pen: they see the players but reach no recruit until the ranged phase opens it. */
    private static void pen(ServerLevel level, boolean closed) {
        for (int dx = -6; dx <= 6; dx++) {
            for (int dz = 11; dz <= 18; dz++) {
                boolean wall = dx == -6 || dx == 6 || dz == 11 || dz == 18;
                if (!wall) {
                    continue;
                }
                for (int y = 100; y < 103; y++) {
                    level.setBlockAndUpdate(new BlockPos(X0 + dx, y, Z0 + dz),
                            closed ? Blocks.GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static void observer(ServerPlayer p) {
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(p.serverLevel(), X0 + 6.5, 100, Z0 - 4.5, 30.0F, 10.0F);
    }

    static Mob spawn(ServerLevel level, EntityType<?> type, double x, double z, float yaw) {
        Entity created = type.create(level);
        if (!(created instanceof Mob mob)) {
            if (created != null) {
                created.discard();
            }
            return null;
        }
        mob.moveTo(x, 100, z, yaw, 0.0F);
        mob.setYHeadRot(yaw);
        mob.setYBodyRot(yaw);
        ForgeEventFactory.onFinalizeSpawn(mob, level, level.getCurrentDifficultyAt(mob.blockPosition()),
                MobSpawnType.COMMAND, null, null);
        if (mob.getMainHandItem().isEmpty()) {
            invoke(mob, "initSpawn");
        }
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    private static void giveRecruitAmmo(Mob recruit, ItemStack ammo) {
        try {
            Object inventory = recruit.getClass().getMethod("getInventory").invoke(recruit);
            if (inventory instanceof net.minecraft.world.SimpleContainer container) {
                container.addItem(ammo);
            }
        } catch (ReflectiveOperationException | RuntimeException absent) {
            log("AMMO_UNSET " + EntityType.getKey(recruit.getType()) + " " + absent);
        }
    }

    private static Object invoke(Object target, String name) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                var m = c.getDeclaredMethod(name);
                m.setAccessible(true);
                return m.invoke(target);
            } catch (NoSuchMethodException next) {
                // the superclass
            } catch (ReflectiveOperationException | RuntimeException failure) {
                log("INVOKE_FAILED " + name + " " + failure);
                return null;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------------------------------- facing

    private static void teleport(ServerPlayer p, int where) {
        double[][] spots = {{X0 + 0.5, Z0 - 4.5}, {X0 - 14.5, Z0 + 6.5}, {X0 + 12.5, Z0 + 6.5}, {X0 + 0.5, Z0 + 7.5}};
        double[] spot = spots[Math.floorMod(where, spots.length)];
        p.teleportTo(p.serverLevel(), spot[0], 100, spot[1], p.getYRot(), 10.0F);
        log("TP player=" + p.getName().getString() + " spot=" + where + " x=" + spot[0] + " z=" + spot[1]);
    }

    private static void near(ServerPlayer p, String slot) {
        UUID id = LINEUP.get(slot);
        Entity e = id == null ? null : p.serverLevel().getEntity(id);
        if (!(e instanceof Mob mob)) {
            log("NEAR_MISSING " + slot);
            return;
        }
        // Hold the actor still while a screen is open on it, so the click and the save are in reach.
        mob.getNavigation().stop();
        p.teleportTo(p.serverLevel(), mob.getX(), 100, mob.getZ() - 2.0, 0.0F, 25.0F);
        log("NEAR player=" + p.getName().getString() + " slot=" + slot + " actor=" + mob.getUUID());
    }

    /** Yaw (Minecraft degrees, 0 = south) from {@code from} toward {@code to}. */
    static float yawTo(Entity from, Entity to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        return (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
    }

    @SubscribeEvent
    public static void serverTick(net.minecraftforge.event.TickEvent.ServerTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) {
            return;
        }
        sampleLooks(event.getServer());
    }

    private static void sampleLooks(net.minecraft.server.MinecraftServer server) {
        if (LINEUP.isEmpty() || server == null) {
            return;
        }
        ServerLevel level = server.overworld();
        for (UUID id : LINEUP.values()) {
            if (!(level.getEntity(id) instanceof Mob mob)) {
                continue;
            }
            int[] c = LOOKS.computeIfAbsent(id, k -> new int[4]);
            c[0]++;
            Villager person = GuardProxy.proxyOf(mob);
            for (var wrapped : mob.goalSelector.getAvailableGoals()) {
                var goal = wrapped.getGoal();
                boolean look = goal instanceof net.minecraft.world.entity.ai.goal.LookAtPlayerGoal
                        || goal instanceof net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
                if (!look || !wrapped.isRunning()) {
                    continue;
                }
                c[1]++;
                if (person != null && goal instanceof net.minecraft.world.entity.ai.goal.LookAtPlayerGoal) {
                    for (Class<?> k = goal.getClass(); k != null && k != Object.class; k = k.getSuperclass()) {
                        for (var f : k.getDeclaredFields()) {
                            if (Entity.class.isAssignableFrom(f.getType())) {
                                try {
                                    f.setAccessible(true);
                                    if (f.get(goal) == person) {
                                        c[2]++;
                                    }
                                } catch (ReflectiveOperationException | RuntimeException ignored) {
                                }
                            }
                        }
                    }
                }
                break;
            }
            Float last = LAST_HEAD.put(id, mob.getYHeadRot());
            if (last != null && Math.abs(Mth.wrapDegrees(mob.getYHeadRot() - last)) > 0.5F) {
                c[3]++;
            }
        }
    }

    private static void rotations(ServerPlayer p, String label) {
        for (var entry : LINEUP.entrySet()) {
            int[] c = LOOKS.remove(entry.getValue());
            if (c != null) {
                log("LOOK_TICKS label=" + label + " slot=" + entry.getKey() + " ticks=" + c[0] + " lookGoalRunning=" + c[1]
                        + " lockedOnOwnPerson=" + c[2] + " headTurningTicks=" + c[3]);
            }
        }
        ServerLevel level = p.serverLevel();
        for (var entry : LINEUP.entrySet()) {
            Entity e = level.getEntity(entry.getValue());
            if (!(e instanceof Mob mob)) {
                log("ROT_SERVER label=" + label + " slot=" + entry.getKey() + " missing");
                continue;
            }
            Villager person = GuardProxy.proxyOf(mob);
            var look = mob.getLookControl();
            double wx = look.getWantedX() - mob.getX(), wz = look.getWantedZ() - mob.getZ();
            boolean atSelf = look.isLookingAtTarget() && wx * wx + wz * wz < 0.01;
            StringBuilder goals = new StringBuilder();
            mob.goalSelector.getAvailableGoals().stream().filter(net.minecraft.world.entity.ai.goal.WrappedGoal::isRunning).forEach(g -> goals.append(g.getGoal().getClass().getSimpleName()).append(','));
            Entity nearestMob = level.getNearestEntity(Mob.class,
                    net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat().range(8.0D),
                    mob, mob.getX(), mob.getEyeY(), mob.getZ(), mob.getBoundingBox().inflate(8.0D, 3.0D, 8.0D));
            log(String.format(java.util.Locale.ROOT, "LOOK_SERVER label=%s slot=%s looking=%s wantDist=%.2f atOwnPosition=%s "
                            + "nearestMob=%s nearestIsOwnPerson=%s goals=%s",
                    label, entry.getKey(), look.isLookingAtTarget(), Math.sqrt(wx * wx + wz * wz), atSelf,
                    nearestMob == null ? "none" : EntityType.getKey(nearestMob.getType()),
                    nearestMob != null && nearestMob == person, goals));
            log(String.format(java.util.Locale.ROOT,
                    "ROT_SERVER label=%s slot=%s yRot=%.1f body=%.1f head=%.1f toPlayer=%.1f headErr=%.1f person=%s pYRot=%.1f pBody=%.1f pHead=%.1f",
                    label, entry.getKey(), Mth.wrapDegrees(mob.getYRot()), Mth.wrapDegrees(mob.yBodyRot),
                    Mth.wrapDegrees(mob.getYHeadRot()), Mth.wrapDegrees(yawTo(mob, p)),
                    Mth.wrapDegrees(mob.getYHeadRot() - yawTo(mob, p)), person == null ? "none" : person.getUUID(),
                    person == null ? 0F : Mth.wrapDegrees(person.getYRot()),
                    person == null ? 0F : Mth.wrapDegrees(person.yBodyRot),
                    person == null ? 0F : Mth.wrapDegrees(person.getYHeadRot())));
        }
    }

    // ---------------------------------------------------------------------------------------------- appearance & names

    private static void give(ServerPlayer p, String item) {
        ResourceLocation id = item.contains(".") ? new ResourceLocation(item.replace('.', ':'))
                : new ResourceLocation("mca", item);
        var found = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        p.setItemInHand(InteractionHand.MAIN_HAND, found == null ? ItemStack.EMPTY : new ItemStack(found));
        log("GIVE player=" + p.getName().getString() + " item=" + id + " found=" + (found != null));
    }

    private static String nbt(Villager person, String key) {
        CompoundTag tag = new CompoundTag();
        person.addAdditionalSaveData(tag);
        for (String k : tag.getAllKeys()) {
            if (k.equalsIgnoreCase(key)) {
                return tag.get(k).getAsString();
            }
        }
        return "";
    }

    private static void appearance(ServerPlayer p, String label) {
        ServerLevel level = p.serverLevel();
        for (String slot : new String[]{"recruit", "bowman", "crossbowman", "guard"}) {
            UUID id = LINEUP.get(slot);
            Entity e = id == null ? null : level.getEntity(id);
            Villager person = e instanceof Mob mob ? GuardProxy.proxyOf(mob) : null;
            if (person == null) {
                log("LOOK label=" + label + " slot=" + slot + " person=none");
                continue;
            }
            log("LOOK label=" + label + " slot=" + slot + " person=" + person.getUUID() + " hair=" + nbt(person, "hair")
                    + " clothes=" + dev.otectus.mcamobcompat.mca.McaBinding.clothes(person).orElse(nbt(person, "clothes")) + " name=" + personName(person)
                    + " actorName=" + (e.hasCustomName() ? e.getCustomName().getString() : ""));
        }
    }

    private static void spawnRecruits(ServerPlayer p, int count) {
        ServerLevel level = p.serverLevel();
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation("recruits", "recruit")).orElse(null);
        if (type == null) {
            log("SPAWN_SKIPPED recruits absent");
            return;
        }
        for (int i = 0; i < count; i++) {
            Mob mob = spawn(level, type, X0 - 8 + i * 2.0 + 0.5, Z0 + 10.5, 90.0F);
            if (mob != null) {
                SPAWNED.add(mob.getUUID());
                log("SPAWNED actor=" + mob.getUUID() + " initialName="
                        + (mob.hasCustomName() ? mob.getCustomName().getString() : ""));
            }
        }
    }

    private static void names(ServerPlayer p, String label) {
        ServerLevel level = p.serverLevel();
        List<UUID> all = new ArrayList<>();
        for (String slot : new String[]{"recruit", "bowman", "crossbowman", "gunrecruit"}) {
            if (LINEUP.containsKey(slot)) {
                all.add(LINEUP.get(slot));
            }
        }
        all.addAll(SPAWNED);
        Map<String, Integer> seen = new HashMap<>();
        int named = 0;
        for (UUID id : all) {
            Entity e = level.getEntity(id);
            if (!(e instanceof Mob mob)) {
                continue;
            }
            Villager person = GuardProxy.proxyOf(mob);
            String actorName = mob.hasCustomName() ? mob.getCustomName().getString() : "";
            String personName = personName(person);
            GuardIdentityData.Entry entry = GuardIdentityStore.get(level.getServer()).find(mob.getUUID());
            seen.merge(actorName, 1, Integer::sum);
            if (!personName.isEmpty() && personName.equals(actorName)) {
                named++;
            }
            log("NAME label=" + label + " actor=" + mob.getUUID() + " actorName=" + actorName + " personName=" + personName
                    + " person=" + (person == null ? "none" : person.getUUID()) + " record="
                    + (entry == null ? "none" : entry.name()));
        }
        int dupes = 0;
        for (var count : seen.values()) {
            if (count > 1) {
                dupes += count;
            }
        }
        log("NAMES label=" + label + " recruits=" + all.size() + " actorNamedAsPerson=" + named + " sharingAName=" + dupes
                + " distinctActorNames=" + seen.size() + " " + (dupes == 0 && named == all.size() ? "PASS" : "FAIL"));
    }

    // ---------------------------------------------------------------------------------------------- ranged

    private static void targets(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        // A two-deep pit east of the lineup: the zombies move about in it and cannot climb out.
        for (int dx = 0; dx < 6; dx++) {
            for (int dz = -3; dz < 4; dz++) {
                level.setBlockAndUpdate(new BlockPos(X0 + 14 + dx, 99, Z0 + dz), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(X0 + 14 + dx, 98, Z0 + dz), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(X0 + 14 + dx, 97, Z0 + dz), Blocks.STONE.defaultBlockState());
            }
        }
        for (int i = 0; i < 3; i++) {
            var zombie = EntityType.ZOMBIE.create(level);
            if (zombie == null) {
                continue;
            }
            zombie.moveTo(X0 + 15.5 + i * 1.5, 98, Z0 + 0.5, 0, 0);
            zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400.0D);
            zombie.setHealth(400.0F);
            zombie.setPersistenceRequired();
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
            level.addFreshEntity(zombie);
            TARGETS.add(zombie.getUUID());
        }
        pen(level, false);
        aim(level);
        log("TARGETS " + TARGETS.size());
    }

    private static void aim(ServerLevel level) {
        if (TARGETS.isEmpty()) {
            return;
        }
        int i = 0;
        for (var entry : LINEUP.entrySet()) {
            if (entry.getKey().equals("mca")) {
                continue;
            }
            Entity e = level.getEntity(entry.getValue());
            Entity t = level.getEntity(TARGETS.get(i++ % TARGETS.size()));
            if (e instanceof Mob mob && t instanceof LivingEntity target && target.isAlive()
                    && (mob.getTarget() == null || !mob.getTarget().isAlive())) {
                mob.setTarget(target);
            }
        }
    }

    @SubscribeEvent
    public static void projectile(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Projectile projectile)) {
            return;
        }
        Entity owner = projectile.getOwner();
        if (owner != null && LINEUP.containsValue(owner.getUUID())) {
            SHOTS.merge(owner.getUUID(), 1, Integer::sum);
        }
    }

    @SubscribeEvent
    public static void hurt(LivingHurtEvent event) {
        Entity source = event.getSource().getEntity();
        if (source != null && LINEUP.containsValue(source.getUUID())) {
            HITS.merge(source.getUUID(), 1, Integer::sum);
        }
    }

    private static void ranged(ServerPlayer p, String label) {
        ServerLevel level = p.serverLevel();
        aim(level);
        for (var entry : LINEUP.entrySet()) {
            Entity e = level.getEntity(entry.getValue());
            if (!(e instanceof Mob mob)) {
                continue;
            }
            int ammo = -1;
            try {
                Object inventory = mob.getClass().getMethod("getInventory").invoke(mob);
                if (inventory instanceof net.minecraft.world.SimpleContainer container) {
                    ammo = 0;
                    for (int i = 0; i < container.getContainerSize(); i++) {
                        ItemStack stack = container.getItem(i);
                        if (stack.is(Items.ARROW) || BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("bullet")) {
                            ammo += stack.getCount();
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException noInventory) {
                // not a recruit
            }
            log(String.format(java.util.Locale.ROOT,
                    "RANGED_SERVER label=%s slot=%s main=%s using=%s useTicks=%d aggressive=%s target=%s shots=%d hits=%d ammo=%d charged=%s",
                    label, entry.getKey(), BuiltInRegistries.ITEM.getKey(mob.getMainHandItem().getItem()),
                    mob.isUsingItem(), mob.getTicksUsingItem(), mob.isAggressive(),
                    mob.getTarget() == null ? "none" : EntityType.getKey(mob.getTarget().getType()),
                    SHOTS.getOrDefault(mob.getUUID(), 0), HITS.getOrDefault(mob.getUUID(), 0), ammo,
                    mob.getMainHandItem().is(Items.CROSSBOW) && net.minecraft.world.item.CrossbowItem.isCharged(mob.getMainHandItem())));
        }
    }

    // ---------------------------------------------------------------------------------------------- work blocks

    private static void tablesSetup(ServerLevel level) {
        // One enclosure per case, 4x4 inside, glass walls, so each villager can reach only its own block.
        String[][] cases = {
                {"mca_recruit_poi", "mca:male_villager", "recruits:recruit_block", "recruits:recruit"},
                {"mca_bowman_poi", "mca:female_villager", "recruits:bowman_block", "recruits:bowman"},
                {"mca_crossbowman_direct", "mca:male_villager", "", "recruits:crossbowman"},
                {"mca_shieldman_direct", "mca:female_villager", "", "recruits:recruit_shieldman"},
                {"mca_horseman_direct", "mca:male_villager", "", "recruits:horseman"},
                {"mca_nomad_direct", "mca:female_villager", "", "recruits:nomad"},
                {"vanilla_recruit_poi", "minecraft:villager", "recruits:recruit_block", "recruits:recruit"},
                {"mca_farmer_control", "mca:male_villager", "minecraft:composter", ""},
                {"mca_baby_ineligible", "mca:male_villager", "recruits:recruit_block", ""}};
        int i = 0;
        for (String[] c : cases) {
            int bx = X0 + 22 + (i % 5) * 6;
            int bz = Z0 + 4 + (i / 5) * 6;
            i++;
            for (int dx = -1; dx <= 4; dx++) {
                for (int dz = -1; dz <= 4; dz++) {
                    boolean wall = dx == -1 || dx == 4 || dz == -1 || dz == 4;
                    for (int y = 100; y < 103; y++) {
                        level.setBlockAndUpdate(new BlockPos(bx + dx, y, bz + dz),
                                wall ? Blocks.GLASS.defaultBlockState() : Blocks.AIR.defaultBlockState());
                    }
                }
            }
            if (!c[2].isEmpty()) {
                Block block = BuiltInRegistries.BLOCK.getOptional(new ResourceLocation(c[2])).orElse(null);
                if (block == null) {
                    log("TABLE_SKIPPED " + c[0] + " block=" + c[2]);
                    continue;
                }
                level.setBlockAndUpdate(new BlockPos(bx + 3, 100, bz + 3), block.defaultBlockState());
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(new ResourceLocation(c[1])).orElse(null);
            Mob mob = type == null ? null : spawn(level, type, bx + 1.5, bz + 1.5, 0.0F);
            if (!(mob instanceof Villager villager)) {
                log("TABLE_SKIPPED " + c[0] + " villager=" + c[1]);
                continue;
            }
            if (c[0].equals("mca_baby_ineligible")) {
                villager.setAge(-24000);
            }
            if (c[0].endsWith("_direct")) {
                var profession = BuiltInRegistries.VILLAGER_PROFESSION.getOptional(
                        new ResourceLocation(c[3].replace("recruit_shieldman", "shieldman"))).orElse(null);
                if (profession != null) {
                    villager.setVillagerData(villager.getVillagerData().setProfession(profession));
                }
            }
            TABLES.put(c[0], villager.getUUID());
            TABLE_PEN.put(c[0], new net.minecraft.world.phys.AABB(bx, 100, bz, bx + 4, 103, bz + 4));
            TABLE_EXPECT.put(c[0], c[3]);
            log("TABLE_CASE " + c[0] + " villager=" + villager.getUUID() + " name=" + personName(villager)
                    + " block=" + c[2] + " expect=" + (c[3].isEmpty() ? "no recruit" : c[3]));
        }
    }

    private static void tables(ServerPlayer p, String label) {
        ServerLevel level = p.serverLevel();
        for (var entry : TABLES.entrySet()) {
            Entity e = level.getEntity(entry.getValue());
            String expect = TABLE_EXPECT.getOrDefault(entry.getKey(), "");
            List<Mob> recruits = new ArrayList<>();
            var pen = TABLE_PEN.get(entry.getKey());
            if (pen != null) {
                for (Mob m : level.getEntitiesOfClass(Mob.class, pen)) {
                    if (EntityType.getKey(m.getType()).getNamespace().equals("recruits")) {
                        recruits.add(m);
                    }
                }
            }
            String profession = e instanceof Villager v
                    ? String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession())) : "gone";
            boolean proxy = e != null && GuardProxy.isProxy(e);
            Mob actor = null;
            if (proxy) {
                GuardIdentityData.Entry record = GuardIdentityStore.get(level.getServer()).findByProxy(e.getUUID());
                actor = record == null ? null : GuardIdentityStore.resolveLoaded(level.getServer(), record.uuid());
            }
            String types = recruits.stream().map(m -> EntityType.getKey(m.getType()).toString()).toList().toString();
            boolean ok;
            if (entry.getKey().startsWith("vanilla")) {
                ok = (e == null || !e.isAlive()) && recruits.size() == 1;
            } else if (expect.isEmpty()) {
                ok = e != null && e.isAlive() && !proxy && recruits.isEmpty();
            } else {
                ok = proxy && actor != null && recruits.size() == 1 && recruits.get(0) == actor
                        && EntityType.getKey(actor.getType()).toString().equals(expect)
                        && personName((Villager) e).equals(actor.hasCustomName() ? actor.getCustomName().getString() : "");
            }
            log("TABLE label=" + label + " case=" + entry.getKey() + " alive=" + (e != null && e.isAlive()) + " hidden="
                    + proxy + " profession=" + profession + " recruitsNearby=" + types + " actor="
                    + (actor == null ? "none" : actor.getUUID() + "/" + (actor.hasCustomName() ? actor.getCustomName().getString() : ""))
                    + " personName=" + (e instanceof Villager v ? personName(v) : "")
                    + " owner=" + (actor == null ? "" : String.valueOf(invoke(actor, "getOwnerUUID")))
                    + " " + (ok ? "PASS" : "FAIL"));
        }
    }

    /** After a restart on the same world: what each kind of character kept. */
    private static void persist(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        int linked = 0;
        int total = 0;
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Mob mob && EntityType.getKey(mob.getType()).getNamespace().equals("recruits")) {
                total++;
                Villager person = GuardProxy.proxyOf(mob);
                GuardIdentityData.Entry entry = GuardIdentityStore.get(level.getServer()).find(mob.getUUID());
                if (person != null) {
                    linked++;
                }
                log("PERSIST actor=" + mob.getUUID() + " type=" + EntityType.getKey(mob.getType()) + " actorName="
                        + (mob.hasCustomName() ? mob.getCustomName().getString() : "") + " person="
                        + (person == null ? "none" : person.getUUID() + "/" + personName(person) + "/hair="
                        + nbt(person, "hair") + "/clothes=" + nbt(person, "clothes"))
                        + " origin=" + (entry == null ? "none" : entry.origin()) + " ai=" + !mob.isNoAi());
            }
        }
        log("PERSIST_SUMMARY recruits=" + total + " linked=" + linked + " " + (total > 0 && linked == total ? "PASS" : "FAIL"));
    }
}
