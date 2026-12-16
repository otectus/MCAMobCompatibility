package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.integration.recruits.RecruitsBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The crouch-click probe, server half: one eligible crouching click on a character must run its native action
 * exactly once. Active only for players whose name starts with {@code Crouch}. It stands the player beside an owned
 * recruit and the other characters, logs every entity interaction as dispatch leaves it (phase,
 * hand, the shift flag and the pose the native mod will read, cancellation, result), every server menu opened, and
 * each slot's native state on request. Driven by {@link CrouchClientProbe} through
 * {@code /mcamobcompatprobe crouch <step> [arg]}; every finding is a {@code RUNTIME_PROBE CROUCH ...} log line.
 */
@EventBusSubscriber(modid = "mcamobcompat_probe")
public final class CrouchProbe {

    static final int X0 = 160;
    static final int Z0 = 0;
    /** Slot label to actor UUID. */
    private static final Map<String, UUID> SLOTS = new LinkedHashMap<>();
    /** Where each slot's actor last was, for a return to an actor whose chunk the server has since unloaded. */
    private static final Map<String, net.minecraft.world.phys.Vec3> PLACES = new LinkedHashMap<>();
    private static final Map<UUID, String> POSE = new java.util.HashMap<>();
    /**
     * Milliseconds the server thread sleeps once, at the end of its next tick: packets sent meanwhile -- a sneak
     * press and the click after it -- are then handled in one batch, with no player tick between them, as on a
     * server that has fallen behind.
     */
    private static volatile int STALL;

    private CrouchProbe() {
    }

    static boolean isCrouch(String name) {
        return name != null && name.startsWith("Crouch");
    }

    static void log(String message) {
        RuntimeProbe.log("CROUCH " + message);
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("mcamobcompatprobe")
            .then(net.minecraft.commands.Commands.literal("crouch")
                .then(net.minecraft.commands.Commands.argument("step", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(c -> step(c.getSource().getPlayerOrException(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(c, "step"), ""))
                    .then(net.minecraft.commands.Commands.argument("arg", com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(c -> step(c.getSource().getPlayerOrException(),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(c, "step"),
                                com.mojang.brigadier.arguments.StringArgumentType.getString(c, "arg")))))));
    }

    private static int step(ServerPlayer p, String step, String arg) {
        if (!isCrouch(p.getName().getString())) {
            return 0;
        }
        try {
            switch (step) {
                case "setup" -> setup(p);
                case "near" -> near(p, arg, false);
                case "away" -> {
                    // Beyond every actor's tracking range (view-distance 6), on a pad of its own.
                    net.minecraft.core.BlockPos pad = new net.minecraft.core.BlockPos(X0 + 300, 99, Z0);
                    p.serverLevel().setBlockAndUpdate(pad, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                    p.teleportTo(p.serverLevel(), pad.getX() + 0.5, 100, pad.getZ() + 0.5, 180.0F, 20.0F);
                    log("AWAY t=" + p.serverLevel().getGameTime());
                }
                case "state" -> state(p, arg);
                case "give" -> give(p, arg);
                case "owner" -> owner(p, arg);
                case "direct" -> direct(p, arg);
                case "stall" -> STALL = Integer.parseInt(arg);
                case "prep" -> {
                    // One command per attempt (vanilla kicks a client for more than ten a second's worth):
                    // the held item and the slot, as "<slot>.<item>[.close]", then the state before the click.
                    String[] parts = arg.split("\\.");
                    give(p, parts.length > 1 ? parts[1] : "air");
                    near(p, parts[0], parts.length > 2 && parts[2].equals("close"));
                    state(p, "before");
                }
                default -> log("UNKNOWN_STEP " + step);
            }
        } catch (RuntimeException failure) {
            log("STEP_FAILED step=" + step + " " + failure);
            McaMobCompat.LOGGER.warn("Crouch probe step {} failed", step, failure);
        }
        return 1;
    }

    /**
     * A stone floor and a row of characters, each three blocks apart and spawned two and a half blocks north of a spot:
     * an owned recruit, an unowned one, a Guard Villagers guard, a wandering trader, an MCA villager, a Pillager
     * (no native controls), and a Workers merchant where Workers is present.
     */
    private static void setup(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        p.setGameMode(GameType.SURVIVAL);
        for (int dx = -2; dx < 26; dx++) {
            for (int dz = -6; dz < 5; dz++) {
                level.setBlockAndUpdate(new BlockPos(X0 + dx, 99, Z0 + dz), Blocks.STONE.defaultBlockState());
                for (int y = 100; y < 104; y++) {
                    level.setBlockAndUpdate(new BlockPos(X0 + dx, y, Z0 + dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
        String[][] row = {
                {"owned", "recruits:recruit"}, {"unowned", "recruits:recruit"}, {"guard", "guardvillagers:guard"},
                {"trader", "minecraft:wandering_trader"}, {"mca", "mca:male_villager"}, {"pillager", "minecraft:pillager"},
                {"merchant", "workers:merchant"}, {"stranger", "recruits:recruit"}};
        p.server.setDifficulty(net.minecraft.world.Difficulty.EASY, true);
        for (int i = 0; i < row.length; i++) {
            int x = X0 + i * 3;
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location(
                    row[i][1].substring(0, row[i][1].indexOf(':')), row[i][1].substring(row[i][1].indexOf(':') + 1))).orElse(null);
            if (type == null) {
                log("SLOT_SKIPPED slot=" + row[i][0] + " type=" + row[i][1]);
                continue;
            }
            // The Pillager stands well away: a guard or a recruit would otherwise shoot at it, through the others.
            if (row[i][0].equals("pillager")) {
                x = X0 + 60;
                for (int dx = -2; dx < 3; dx++) {
                    for (int dz = -6; dz < 5; dz++) {
                        level.setBlockAndUpdate(new BlockPos(x + dx, 99, Z0 + dz), Blocks.STONE.defaultBlockState());
                    }
                }
            }
            Mob mob = spawn(level, type, x + 0.5, Z0 - 2.5);
            if (mob == null) {
                log("SLOT_FAILED slot=" + row[i][0]);
                continue;
            }
            // Every actor stays where it was put, so the crosshair finds the one meant: movement slowed to nothing.
            mob.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                    net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 1_000_000, 10, false, false));
            if (row[i][0].equals("owned") || row[i][0].equals("merchant")) {
                hire(mob, p);
            }
            if (row[i][0].equals("owned")) {
                // A standing mount order, which only Recruits' plain (standing) click clears: a crouching click that
                // reaches the owner's screen must leave it set.
                invoke(mob, "setShouldMount", new Class<?>[]{boolean.class}, true);
            }
            if (row[i][0].equals("pillager")) {
                // A captive: a Pillager without AI is the one a player may talk to; it has no native controls.
                mob.setNoAi(true);
            }
            if (row[i][0].equals("stranger")) {
                // Owned, but by somebody else: the probe player is a non-owner.
                invoke(mob, "setOwnerUUID", new Class<?>[]{Optional.class}, Optional.of(UUID.randomUUID()));
                invoke(mob, "setIsOwned", new Class<?>[]{boolean.class}, true);
                RecruitsBinding.setFollowState(mob, 2);
            }
            SLOTS.put(row[i][0], mob.getUUID());
            PLACES.put(row[i][0], mob.position());
            log("SLOT slot=" + row[i][0] + " type=" + row[i][1] + " actor=" + mob.getUUID() + " x=" + x
                    + " owned=" + RecruitsBinding.owned(mob) + " follow=" + RecruitsBinding.followState(mob));
        }
        p.getInventory().clearContent();
        p.teleportTo(level, X0 + 0.5, 100, Z0 + 0.5, 180.0F, 20.0F);
        log("SETUP player=" + p.getName().getString());
    }

    private static Mob spawn(ServerLevel level, EntityType<?> type, double x, double z) {
        Entity created = type.create(level);
        if (!(created instanceof Mob mob)) {
            if (created != null) {
                created.discard();
            }
            return null;
        }
        mob.moveTo(x, 100, z, 0.0F, 0.0F);
        mob.setYHeadRot(0.0F);
        mob.setYBodyRot(0.0F);
        net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(mob, level,
                level.getCurrentDifficultyAt(mob.blockPosition()), MobSpawnType.COMMAND, null);
        mob.setPersistenceRequired();
        level.addFreshEntity(mob);
        return mob;
    }

    /** Recruits' own hire, as its hire screen calls it: owner, follow state 2 (hold), payment and the unit count. */
    private static void hire(Mob recruit, ServerPlayer p) {
        for (var m : recruit.getClass().getMethods()) {
            if (m.getName().equals("hire") && m.getParameterCount() == 3) {
                try {
                    Object hired = m.invoke(recruit, p, null, false);
                    log("HIRED actor=" + recruit.getUUID() + " result=" + hired);
                    return;
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    log("HIRE_FAILED " + failure);
                }
            }
        }
        log("HIRE_MISSING " + recruit.getClass().getName());
    }

    private static void invoke(Object target, String name, Class<?>[] types, Object... args) {
        try {
            target.getClass().getMethod(name, types).invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            log("INVOKE_FAILED " + name + " " + failure);
        }
    }

    /**
     * Stands the player south of a slot's actor, facing it, so the crosshair selects it: three blocks off, beyond
     * Carry On's default pick-up distance of 2.5, or two when {@code close}, within it.
     */
    private static void near(ServerPlayer p, String slot, boolean close) {
        Mob mob = actor(p, slot);
        net.minecraft.world.phys.Vec3 place = mob != null ? mob.position() : PLACES.get(slot);
        if (mob != null) {
            PLACES.put(slot, place);
        } else if (place != null && SLOTS.containsKey(slot)) {
            // Unloaded with its chunk while the player was away: back to where it was, and the server loads it again.
            p.teleportTo(p.serverLevel(), Math.floor(place.x) + 0.5, 100, Math.floor(place.z) + (close ? 2.5 : 3.5), 180.0F, 20.0F);
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("CROUCH_TARGET " + SLOTS.get(slot)));
            log("NEAR_UNLOADED slot=" + slot + " actor=" + SLOTS.get(slot));
            return;
        }
        if (mob == null) {
            // A slot whose mod is absent on this loader (Workers on NeoForge): the client skips the attempt.
            p.sendSystemMessage(net.minecraft.network.chat.Component.literal("CROUCH_TARGET none"));
            log("NEAR_MISSING " + slot);
            return;
        }
        p.teleportTo(p.serverLevel(), Math.floor(mob.getX()) + 0.5, 100, Math.floor(mob.getZ()) + (close ? 2.5 : 3.5), 180.0F, 20.0F);
        // The client aims at exactly this actor.
        p.sendSystemMessage(net.minecraft.network.chat.Component.literal("CROUCH_TARGET " + mob.getUUID()));
        log("NEAR slot=" + slot + " actor=" + mob.getUUID());
    }

    private static void give(ServerPlayer p, String item) {
        ItemStack stack = switch (item) {
            case "nametag" -> {
                ItemStack tag = new ItemStack(Items.NAME_TAG);
                tag.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Tagged"));
                yield tag;
            }
            case "bread" -> new ItemStack(Items.BREAD);
            case "editor" -> new ItemStack(BuiltInRegistries.ITEM.get(McaMobCompat.location("mca", "villager_editor")));
            default -> ItemStack.EMPTY;
        };
        // "hero": Hero of the Village, which Guard Villagers asks of a player before it opens a guard's inventory.
        if (item.equals("hero")) {
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE, 1200));
        } else {
            p.removeEffect(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE);
        }
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        log("GIVE item=" + item);
    }

    /** Sets the owned recruit's owner: {@code self} or {@code other}. */
    private static void owner(ServerPlayer p, String who) {
        Mob mob = actor(p, "owned");
        if (mob != null) {
            invoke(mob, "setOwnerUUID", new Class<?>[]{Optional.class},
                    Optional.of("self".equals(who) ? p.getUUID() : UUID.randomUUID()));
        }
    }

    /** The slot's own interaction, replayed directly with the player crouched: what the native mod does, unrouted. */
    private static void direct(ServerPlayer p, String slot) {
        Mob mob = actor(p, slot);
        if (mob == null) {
            log("DIRECT_MISSING " + slot);
            return;
        }
        var result = dev.otectus.mcamobcompat.bridge.GuardInteractions.withCrouch(p, true,
                () -> dev.otectus.mcamobcompat.bridge.GuardInteractions.interactAfterHook(p, mob, InteractionHand.MAIN_HAND));
        log("DIRECT slot=" + slot + " result=" + result + " menu="
                + (p.containerMenu == p.inventoryMenu ? "none" : p.containerMenu.getClass().getName()));
    }

    private static Mob actor(ServerPlayer p, String slot) {
        UUID id = SLOTS.get(slot);
        return id != null && p.serverLevel().getEntity(id) instanceof Mob mob ? mob : null;
    }

    /** Each slot's native state, and the player's open menu: what a click changed. */
    private static void state(ServerPlayer p, String label) {
        StringBuilder line = new StringBuilder("STATE label=" + label + " menu="
                + (p.containerMenu == p.inventoryMenu ? "none" : p.containerMenu.getClass().getName())
                + " vehicle=" + (p.getVehicle() == null ? "none" : EntityType.getKey(p.getVehicle().getType()))
                + " passengers=" + p.getPassengers().size());
        for (var slot : SLOTS.entrySet()) {
            Entity e = p.serverLevel().getEntity(slot.getValue());
            if (e instanceof Mob mob) {
                line.append(' ').append(slot.getKey()).append("=[follow=").append(RecruitsBinding.followState(mob))
                        .append(" owned=").append(RecruitsBinding.owned(mob)).append(" mount=")
                        .append(readBool(mob, "getShouldMount")).append(" alive=").append(mob.isAlive())
                        .append(" name=").append(mob.hasCustomName() ? mob.getCustomName().getString() : "")
                        .append(" proxy=").append(GuardProxy.proxyOf(mob) != null)
                        .append(" mine=").append(RecruitsBinding.owner(mob).map(p.getUUID()::equals).orElse(false))
                        .append(" target=").append(mob.getTarget() == null ? "none" : EntityType.getKey(mob.getTarget().getType()))
                        .append(" hp=").append(mob.getHealth()).append(']');
            } else {
                line.append(' ').append(slot.getKey()).append("=[absent]");
            }
        }
        log(line.toString());
    }

    private static String readBool(Object target, String name) {
        try {
            return String.valueOf(target.getClass().getMethod(name).invoke(target));
        } catch (ReflectiveOperationException | RuntimeException absent) {
            return "-";
        }
    }

    /** The probe player's shift flag and pose, each time either changes, with the game time: the input timeline. */
    @SubscribeEvent
    public static void serverTick(ServerTickEvent.Post event) {
        if (STALL > 0) {
            int millis = STALL;
            STALL = 0;
            log("STALL ms=" + millis + " t=" + event.getServer().overworld().getGameTime());
            try {
                Thread.sleep(millis);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
            if (!isCrouch(p.getName().getString())) {
                continue;
            }
            String now = "shift=" + p.isShiftKeyDown() + " pose=" + p.getPose();
            if (!now.equals(POSE.put(p.getUUID(), now))) {
                log("POSE t=" + p.level().getGameTime() + " " + now);
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void specificFirst(PlayerInteractEvent.EntityInteractSpecific e) {
        trace(e, "specific", e.getTarget(), "first", e.isCanceled(), e.getCancellationResult());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void specificLast(PlayerInteractEvent.EntityInteractSpecific e) {
        trace(e, "specific", e.getTarget(), "last", e.isCanceled(), e.getCancellationResult());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
    public static void genericFirst(PlayerInteractEvent.EntityInteract e) {
        trace(e, "generic", e.getTarget(), "first", e.isCanceled(), e.getCancellationResult());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void genericLast(PlayerInteractEvent.EntityInteract e) {
        trace(e, "generic", e.getTarget(), "last", e.isCanceled(), e.getCancellationResult());
    }

    private static void trace(PlayerInteractEvent e, String phase, Entity target, String when, boolean canceled,
                              net.minecraft.world.InteractionResult result) {
        Player player = e.getEntity();
        if (!isCrouch(player.getName().getString())) {
            return;
        }
        boolean proxy = GuardProxy.isProxy(target);
        log("EVENT side=" + (e.getLevel().isClientSide ? "client" : "server") + " t=" + e.getLevel().getGameTime()
                + " phase=" + phase + " at=" + when + " hand=" + e.getHand() + " target=" + EntityType.getKey(target.getType())
                + " proxy=" + proxy + " shift=" + player.isShiftKeyDown() + " crouching=" + player.isCrouching()
                + " held=" + BuiltInRegistries.ITEM.getKey(player.getItemInHand(e.getHand()).getItem())
                + " canceled=" + canceled + " result=" + result);
    }

    @SubscribeEvent
    public static void opened(PlayerContainerEvent.Open e) {
        if (isCrouch(e.getEntity().getName().getString())) {
            log("MENU_OPEN t=" + e.getEntity().level().getGameTime() + " menu=" + e.getContainer().getClass().getName());
        }
    }

    @SubscribeEvent
    public static void closed(PlayerContainerEvent.Close e) {
        if (isCrouch(e.getEntity().getName().getString())) {
            log("MENU_CLOSE t=" + e.getEntity().level().getGameTime() + " menu=" + e.getContainer().getClass().getName());
        }
    }
}
