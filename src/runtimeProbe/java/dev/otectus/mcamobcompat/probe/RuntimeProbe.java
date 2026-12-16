package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.McaMobCompat;
import dev.otectus.mcamobcompat.api.MobCompatibilityAPI;
import dev.otectus.mcamobcompat.bridge.*;
import dev.otectus.mcamobcompat.mca.McaBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import java.util.*;

@Mod("mcamobcompat_probe")
@EventBusSubscriber(modid = "mcamobcompat_probe")
public final class RuntimeProbe {
    private static final Set<UUID> prepared = new HashSet<>();
    private static final Map<UUID, UUID> pairIds = new HashMap<>();
    /** Each player's own guard, for the editor check. */
    private static final Map<UUID, UUID> guards = new HashMap<>();
    /** Each player's own vanilla characters (0.3.1): a Pillager, a visible trader with its caravan, an invisible trader. */
    private static final Map<UUID, UUID> pillagers = new HashMap<>();
    private static final Map<UUID, UUID> traders = new HashMap<>();
    private static int nextSlot = 2;
    private static final Properties expected = new Properties();
    static {
        var path = java.nio.file.Path.of("probe-pairs.properties");
        if (java.nio.file.Files.exists(path)) try (var reader=java.nio.file.Files.newBufferedReader(path)) { expected.load(reader); }
        catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }
    public static void log(String message) { McaMobCompat.LOGGER.info("RUNTIME_PROBE {}", message); }
    @SubscribeEvent
    public static void commands(RegisterCommandsEvent e) {
        e.getDispatcher().register(net.minecraft.commands.Commands.literal("mcamobcompatprobe")
            .then(net.minecraft.commands.Commands.literal("ready").executes(c -> {
                log("CLIENT_READY " + c.getSource().getTextName()); return 1;
            }))
            .then(net.minecraft.commands.Commands.literal("recruit").executes(c -> recruitSetup(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("resword").executes(c -> {
                var p=c.getSource().getPlayerOrException(); p.setItemInHand(InteractionHand.MAIN_HAND, sword("Probe sword 2")); return 1;
            }))
            .then(net.minecraft.commands.Commands.literal("editor").executes(c -> {
                var p=c.getSource().getPlayerOrException();
                p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.get(McaMobCompat.location("mca","villager_editor"))));
                return 1;
            }))
            .then(net.minecraft.commands.Commands.literal("emptyhand").executes(c -> {
                c.getSource().getPlayerOrException().setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY); return 1;
            }))
            .then(net.minecraft.commands.Commands.literal("ai")
                .then(net.minecraft.commands.Commands.argument("on", com.mojang.brigadier.arguments.BoolArgumentType.bool())
                    .executes(c -> {
                        // Guard Villagers opens its inventory only for a guard with AI; the probe's stands still.
                        var p=c.getSource().getPlayerOrException(); UUID id=guards.get(p.getUUID());
                        if(id!=null && p.serverLevel().getEntity(id) instanceof Mob g)
                            g.setNoAi(!com.mojang.brigadier.arguments.BoolArgumentType.getBool(c,"on"));
                        return 1;
                    })))
            .then(net.minecraft.commands.Commands.literal("approach").executes(c -> approach(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("present").executes(c -> present(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("editorcheck").executes(c -> editorCheck(c.getSource().getPlayerOrException(), "guard"))
                .then(net.minecraft.commands.Commands.argument("kind", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(c -> editorCheck(c.getSource().getPlayerOrException(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(c, "kind")))))
            .then(net.minecraft.commands.Commands.literal("charge").executes(c -> charge(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("drink").executes(c -> drink(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("befriend").executes(c -> befriend(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("staycheck").executes(c -> stayCheck(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("releasecheck").executes(c -> releaseCheck(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("tomerchant").executes(c -> toNative(c.getSource().getPlayerOrException(), "workers:merchant")))
            .then(net.minecraft.commands.Commands.literal("home").executes(c -> home(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("toshared").executes(c -> toShared(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("sharedcheck").executes(c -> sharedCheck(c.getSource().getPlayerOrException())))
            .then(net.minecraft.commands.Commands.literal("tohorseman").executes(c -> toNative(c.getSource().getPlayerOrException(), "recruits:horseman")))
            .then(net.minecraft.commands.Commands.literal("merchantcheck")
                .then(net.minecraft.commands.Commands.argument("gesture", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(c -> merchantCheck(c.getSource().getPlayerOrException(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(c, "gesture")))))
            .then(net.minecraft.commands.Commands.literal("recruitcheck")
                .then(net.minecraft.commands.Commands.argument("phase", com.mojang.brigadier.arguments.StringArgumentType.word())
                    .executes(c -> recruitCheck(c.getSource().getPlayerOrException(),
                            com.mojang.brigadier.arguments.StringArgumentType.getString(c, "phase"))))));
    }
    @SubscribeEvent
    public static void tick(ServerTickEvent.Post e) {
        if (Boolean.getBoolean("mcamobcompat.ironsProbe") || Boolean.getBoolean("mcamobcompat.goetyProbe")
                || Boolean.getBoolean("mcamobcompat.alexCavesProbe")) return;
        var server = e.getServer();
        if (server.getTickCount() % 20 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (RegressProbe.isRegress(p.getName().getString()) || CrouchProbe.isCrouch(p.getName().getString())) continue;
            if (!prepared.add(p.getUUID())) continue;
            var level = p.serverLevel(); int x = nextSlot++ * 8;
            for (int dx=-5;dx<13;dx++) for(int dz=-5;dz<8;dz++) {
                level.setBlockAndUpdate(new BlockPos(x+dx, 99, dz), Blocks.STONE.defaultBlockState());
                for (int y=100;y<105;y++) level.setBlockAndUpdate(new BlockPos(x+dx,y,dz), Blocks.AIR.defaultBlockState());
            }
            p.setGameMode(GameType.CREATIVE); p.teleportTo(x+.5,100,3.0); p.setYRot(180); p.setXRot(0);
            homes.put(p.getUUID(), new double[]{x+.5, 100, 3.0});
            // Vanilla characters, needing nothing but MCA: a raider, a trader with its caravan, and an invisible
            // trader (its potion drunk), which every client must draw natively -- that is, not at all.
            if (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) {
                // Peaceful removes every Pillager on its first tick (a departure this mod records, not a death).
                server.setDifficulty(net.minecraft.world.Difficulty.EASY, true);
            }
            Mob raider=vanillaActor(level, net.minecraft.world.entity.EntityType.PILLAGER, x+2.5, -1.5, p, false);
            Mob trader=vanillaActor(level, net.minecraft.world.entity.EntityType.WANDERING_TRADER, x-3.0, -1.5, p, false);
            vanillaActor(level, net.minecraft.world.entity.EntityType.WANDERING_TRADER, x+4.0, .5, p, true);
            if(raider!=null) pillagers.put(p.getUUID(), raider.getUUID());
            if(trader!=null) { traders.put(p.getUUID(), trader.getUUID()); caravan(level, trader, p); }
            var type=BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.parse("guardvillagers:guard")).orElse(null);
            if(type==null) { log("MINIMAL_PLAYER_JOIN " + p.getName().getString()); continue; }
            Mob guard;
            String saved = expected.getProperty(p.getName().getString());
            if (saved != null) {
                level.getChunk(0,0); level.getChunk(0,-1); level.getChunk(-1,0); level.getChunk(-1,-1);
                String[] fields = saved.split(" ");
                guard=(Mob)level.getEntity(UUID.fromString(fields[0]));
                if (guard==null) { prepared.remove(p.getUUID()); continue; }
                p.teleportTo(guard.getX(),guard.getY(),guard.getZ()+2.5);
                Villager old=GuardProxy.proxyOf(guard);
                if (old==null || !old.getUUID().toString().equals(fields[1])) throw new IllegalStateException("Restart changed proxy UUID");
                if (MobCompatibilityAPI.getGuardIdentity(guard).orElseThrow().hearts(p.getUUID()) != Integer.parseInt(fields[2]))
                    throw new IllegalStateException("Restart lost or duplicated hearts");
                log("RESTART_PRESERVED player="+p.getName().getString()+" guard="+fields[0]+" proxy="+fields[1]+" hearts="+fields[2]);
            } else {
                guard=(Mob)type.create(level);guard.moveTo(x+.5,100,.5,0,0);guard.setNoAi(true);guard.tickCount=60;
                guard.addTag("port_probe_guard");level.addFreshEntity(guard);
            }
            Villager proxy=GuardProxy.create(level,guard);
            if(proxy==null) throw new IllegalStateException("Runtime proxy spawn failed");
            var identity=MobCompatibilityAPI.getGuardIdentity(guard).orElseThrow();
            int before=identity.hearts(p.getUUID());identity.modHearts(p.getUUID(),7);
            if(identity.hearts(p.getUUID())!=before+7 || McaBinding.hearts(proxy,p.getUUID()).orElseThrow()!=before+7)
                throw new IllegalStateException("Live MCA hearts accounting failed");
            GuardIdentityStore.synchronize(guard);
            if(identity.hearts(p.getUUID())!=before+7) throw new IllegalStateException("Heartbeat duplicated hearts");
            try {
                // MCA's own villager command handler, as MCA's network message calls it: the command hook enters
                // it with the player who pressed the button (0.3.1), so each order is that player's, once.
                Object handler=proxy.getClass().getMethod("getInteractions").invoke(proxy);
                var handle=handler.getClass().getMethod("handle",ServerPlayer.class,String.class);
                // Guard Villagers' getOwner() admits only a Hero of the Village while its followHero
                // option is on (its default), on both loaders; 1.20.1's isFollowing() also needs it.
                p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE, 6000));
                // The last viewer is somebody else: an order must still be the sender's.
                GuardProxySync.noteInteraction(guard, UUID.randomUUID());
                handle.invoke(handler,p,"follow");
                if(!p.getUUID().equals(guard.getClass().getMethod("getOwnerId").invoke(guard))
                        || !Boolean.TRUE.equals(guard.getClass().getMethod("isFollowing").invoke(guard)))
                    throw new IllegalStateException("Follow chose the last click instead of MCA's authorized player: moveState="
                            + McaBinding.moveState(proxy) + " memory=" + dev.otectus.mcamobcompat.mca.McaMemories.followTarget(proxy)
                            + " owner=" + guard.getClass().getMethod("getOwnerId").invoke(guard)
                            + " following=" + guard.getClass().getMethod("isFollowing").invoke(guard) + " player=" + p.getUUID());
                handle.invoke(handler,p,"stay");
                if(!Boolean.TRUE.equals(guard.getClass().getMethod("isPatrolling").invoke(guard))) throw new IllegalStateException("Stay did not set patrol");
                handle.invoke(handler,p,"move");
                if(Boolean.TRUE.equals(guard.getClass().getMethod("isFollowing").invoke(guard))
                        || Boolean.TRUE.equals(guard.getClass().getMethod("isPatrolling").invoke(guard))) throw new IllegalStateException("Move did not clear stay/follow");
                log("MOVEMENT_VERIFIED player="+p.getName().getString());
            } catch (ReflectiveOperationException exception) { throw new IllegalStateException(exception); }
            pairIds.put(guard.getUUID(),proxy.getUUID());
            guards.put(p.getUUID(),guard.getUUID());
            log("PAIR player="+p.getName().getString()+" guard="+guard.getUUID()+" proxy="+proxy.getUUID()+" hearts="+identity.hearts(p.getUUID()));
            // The other native mods' NPCs, adopted where they stand: each gets its own MCA person.
            // In front of the player, inside the camera's view, clear of the villager the recruit stage adds.
            Mob bowman=nativeActor(level, "recruits:bowman", x-1.5, .5, p);
            if(bowman!=null) owned.put(p.getUUID()+" recruits:bowman", bowman.getUUID());
            nativeActor(level, "workers:farmer", x-1.0, -2.5, p);
            // 0.3.1: a Workers merchant nobody owns, whose customers this player is, and a horseman, who brings and
            // mounts its own horse on its first tick.
            for(String id:new String[]{"workers:merchant","recruits:horseman"}) {
                Mob own=nativeActor(level, id, "workers:merchant".equals(id) ? x+7.5 : x+10.0, "workers:merchant".equals(id) ? -2.5 : -1.5, p);
                if(own!=null) owned.put(p.getUUID()+" "+id, own.getUUID());
            }
        }
    }
    /**
     * A vanilla actor in front of the player, standing still, given its MCA person by the bridge exactly as
     * on any tick; the server-side guarantees are read straight away.
     */
    private static Mob vanillaActor(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.EntityType<? extends Mob> type,
                                     double x, double z, ServerPlayer p, boolean invisible) {
        Mob actor=type.create(level);
        if(actor==null) return null;
        actor.moveTo(x,100,z,0,0); actor.setNoAi(true); actor.tickCount=60; actor.addTag("port_probe_vanilla");
        if(type==net.minecraft.world.entity.EntityType.PILLAGER) {
            ItemStack crossbow=new ItemStack(Items.CROSSBOW); crossbow.set(net.minecraft.core.component.DataComponents.CHARGED_PROJECTILES,net.minecraft.world.item.component.ChargedProjectiles.of(new ItemStack(Items.ARROW)));
            actor.setItemSlot(EquipmentSlot.MAINHAND,crossbow);
        }
        if(invisible) actor.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.INVISIBILITY, 24000, 0, false, false));
        level.addFreshEntity(actor);
        Villager person=GuardProxy.create(level,actor);
        if(person==null) throw new IllegalStateException("No MCA person for "+BuiltInRegistries.ENTITY_TYPE.getKey(type));
        if(!person.isInvulnerable() || !McaBinding.isMarkedVisitor(person) || McaBinding.hasHomeVillage(person) || actor.hasCustomName())
            throw new IllegalStateException("A vanilla person is not isolated, temporary and nameless on its actor");
        log("VANILLA_PAIR player="+p.getName().getString()+" type="+BuiltInRegistries.ENTITY_TYPE.getKey(type)+" actor="+actor.getUUID()
                +" person="+person.getUUID()+" invisible="+invisible+" clothes="+McaBinding.clothes(person).orElse("")
                +" name="+(person.getCustomName()==null?"":person.getCustomName().getString()));
        return actor;
    }
    /**
     * The trader's caravan, as vanilla's own trader spawner leashes it: two trader llamas, each led by the trader
     * itself. Nothing of this mod touches them; the clients check the leads still run to the trader they see as
     * an MCA person.
     */
    private static void caravan(net.minecraft.server.level.ServerLevel level, Mob trader, ServerPlayer p) {
        // As vanilla's trader spawner sets them: a trader's llamas leave with it, so both carry its timer.
        if(trader instanceof net.minecraft.world.entity.npc.WanderingTrader wandering) wandering.setDespawnDelay(48000);
        int led=0;
        for(int i=0;i<2;i++) {
            var llama=net.minecraft.world.entity.EntityType.TRADER_LLAMA.create(level);
            if(llama==null) continue;
            llama.moveTo(trader.getX()-1.5+3.0*i, trader.getY(), trader.getZ()-2.0, 0, 0);
            llama.setNoAi(true); llama.setDespawnDelay(47999);
            level.addFreshEntity(llama);
            llama.setLeashedTo(trader, true);
            if(llama.getLeashHolder()==trader) led++;
        }
        log("CARAVAN_SERVER player="+p.getName().getString()+" trader="+trader.getUUID()+" llamas="+led
                +" traderBridged="+(GuardProxy.proxyOf(trader)!=null));
    }
    /** The player's own Pillager starts charging its crossbow, as its ranged-attack goal starts a charge. */
    private static int charge(ServerPlayer p) {
        UUID id=pillagers.get(p.getUUID());
        if(!(id!=null && p.serverLevel().getEntity(id) instanceof net.minecraft.world.entity.monster.Pillager pillager)) {
            log("CHARGE_SERVER none player="+p.getName().getString()); return 0;
        }
        pillager.stopUsingItem();
        pillager.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        pillager.startUsingItem(InteractionHand.MAIN_HAND);
        pillager.setChargingCrossbow(true);
        log("CHARGE_SERVER player="+p.getName().getString()+" pillager="+id+" using="+pillager.isUsingItem()
                +" duration="+pillager.getUseItemRemainingTicks());
        return 1;
    }
    /** The player's trader drinks an invisibility potion, as its own night-time goal makes it. */
    private static int drink(ServerPlayer p) {
        UUID id=traders.get(p.getUUID());
        if(!(id!=null && p.serverLevel().getEntity(id) instanceof Mob trader)) { log("DRINK_SERVER none"); return 0; }
        trader.setItemSlot(EquipmentSlot.MAINHAND, net.minecraft.world.item.alchemy.PotionContents.createItemStack(
                Items.POTION, net.minecraft.world.item.alchemy.Potions.INVISIBILITY));
        trader.startUsingItem(InteractionHand.MAIN_HAND);
        log("DRINK_SERVER player="+p.getName().getString()+" trader="+id+" using="+trader.isUsingItem());
        return 1;
    }
    /**
     * The player's trader's person comes to like the player, through MCA's own hearts. The probe's Pillagers
     * have done their part by now and are taken away first: a trader with a Pillager in sight is, rightly, in
     * danger, and no MCA conversation opens then.
     */
    private static int befriend(ServerPlayer p) {
        int removed=0;
        for(var raider:p.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Pillager.class,
                p.getBoundingBox().inflate(64.0D), m -> m.getTags().contains("port_probe_vanilla"))) { raider.discard(); removed++; }
        if(removed>0) log("PILLAGERS_AWAY player="+p.getName().getString()+" removed="+removed);
        UUID id=traders.get(p.getUUID());
        Villager person=id!=null && p.serverLevel().getEntity(id) instanceof Mob trader ? GuardProxy.proxyOf(trader) : null;
        if(person==null) { log("BEFRIEND none"); return 0; }
        McaBinding.modHearts(person, p, 20);
        log("BEFRIEND player="+p.getName().getString()+" person="+person.getUUID()+" hearts="+McaBinding.hearts(person,p.getUUID()).orElse(0));
        return 1;
    }
    /** After MCA's own "stay" was chosen in a world with no village: still a visitor, by MCA's own no-room answer. */
    private static int stayCheck(ServerPlayer p) {
        UUID id=traders.get(p.getUUID());
        Mob trader=id!=null && p.serverLevel().getEntity(id) instanceof Mob m ? m : null;
        Villager person=trader==null?null:GuardProxy.proxyOf(trader);
        String refusal=trader==null?"no trader":dev.otectus.mcamobcompat.character.CharacterSettlement.refusal(p, trader, false);
        log("STAY_SERVER player="+p.getName().getString()+" traderPresent="+(trader!=null && trader.isAlive())
                +" personHidden="+(person!=null && person.isInvisible())+" refusal="+refusal
                +" answersHookRuns="+dev.otectus.mcamobcompat.hook.Hooks.calls(dev.otectus.mcamobcompat.hook.Hooks.MCA_DIALOGUE_ANSWERS));
        return 1;
    }
    /** An unowned native NPC beside the player's guard, standing still; its MCA person comes from the bridge. */
    private static Mob nativeActor(net.minecraft.server.level.ServerLevel level, String id, double x, double z, ServerPlayer p) {
        var type=BuiltInRegistries.ENTITY_TYPE.getOptional(ResourceLocation.tryParse(id)).orElse(null);
        if(type==null) return null;
        Mob actor=(Mob)type.create(level);
        try { actor.getClass().getMethod("initSpawn").invoke(actor); } catch (ReflectiveOperationException ignored) { }
        actor.moveTo(x,100,z,0,0); actor.setNoAi(true); actor.tickCount=60; actor.addTag("port_probe_native");
        level.addFreshEntity(actor);
        log("NATIVE_ACTOR player="+p.getName().getString()+" type="+id+" actor="+actor.getUUID());
        return actor;
    }
    /** The probe actors made for each player, by player and type: each client works with its own. */
    private static final Map<String, UUID> owned = new HashMap<>();
    /** The player's own probe actor of a type. */
    private static Mob probeActor(ServerPlayer p, String id) {
        UUID own=owned.get(p.getUUID()+" "+id);
        return own!=null && p.serverLevel().getEntity(own) instanceof Mob m ? m : null;
    }
    /** Stands the player two and a half blocks in front of their probe actor of a type, facing it, within reach. */
    private static int toNative(ServerPlayer p, String id) {
        Mob actor=probeActor(p, id);
        if(actor==null) { log("TO_NATIVE none player="+p.getName().getString()+" type="+id); return 0; }
        p.connection.teleport(actor.getX(), actor.getY(), actor.getZ()+2.5, 180F, 15F);
        log("TO_NATIVE player="+p.getName().getString()+" type="+id+" actor="+actor.getUUID()
                +" vehicle="+(actor.getVehicle()==null?"none":BuiltInRegistries.ENTITY_TYPE.getKey(actor.getVehicle().getType()))
                +" named="+actor.hasCustomName()+" nameShown="+actor.isCustomNameVisible());
        return 1;
    }
    /** Where each player's slot starts: the probe's later stages look for the player's own characters from there. */
    private static final Map<UUID, double[]> homes = new HashMap<>();
    private static int home(ServerPlayer p) {
        double[] at=homes.get(p.getUUID());
        if(at==null) { log("HOME none player="+p.getName().getString()); return 0; }
        p.connection.teleport(at[0], at[1], at[2], 180F, 0F);
        log("HOME player="+p.getName().getString());
        return 1;
    }
    /** The one character both clients edit: the unowned bowman made for ProbeOne, which anyone may edit by default. */
    private static Mob sharedCharacter(ServerPlayer p) {
        ServerPlayer first=p.getServer().getPlayerList().getPlayerByName("ProbeOne");
        UUID id=first==null?null:owned.get(first.getUUID()+" recruits:bowman");
        return id!=null && p.serverLevel().getEntity(id) instanceof Mob m ? m : null;
    }
    /** Stands the player beside the shared character, facing it: ProbeOne in front of it, anybody else to its side. */
    private static int toShared(ServerPlayer p) {
        Mob shared=sharedCharacter(p);
        if(shared==null) { log("TO_SHARED none player="+p.getName().getString()); return 0; }
        boolean first="ProbeOne".equals(p.getName().getString());
        double x=shared.getX()+(first?0.0D:2.0D), z=shared.getZ()+2.0D;
        float yaw=(float)(net.minecraft.util.Mth.atan2(shared.getZ()-z, shared.getX()-x)*(180F/Math.PI))-90F;
        p.connection.teleport(x, shared.getY(), z, yaw, 15F);
        Villager person=GuardProxy.proxyOf(shared);
        log("TO_SHARED player="+p.getName().getString()+" shared="+shared.getUUID()+" person="+(person==null?"none":person.getUUID())
                +" size="+(person==null?"none":gene(person)));
        return 1;
    }
    /** What the server holds for the shared character after both clients saved: the gene and the appearance revision. */
    private static int sharedCheck(ServerPlayer p) {
        Mob shared=sharedCharacter(p);
        Villager person=shared==null?null:GuardProxy.proxyOf(shared);
        var entry=shared==null?null:GuardIdentityStore.record(shared);
        log("SHARED_SERVER player="+p.getName().getString()+" character="+(person==null?"none":person.getUUID())
                +" size="+(person==null?"none":gene(person))+" revision="+(entry==null?-1:entry.appearanceRevision())
                +" hidden="+(person!=null && person.isInvisible() && person.isNoAi()));
        return 1;
    }
    /** What the server holds after a gesture on the player's merchant: whether it trades with them, and the open menu. */
    private static int merchantCheck(ServerPlayer p, String gesture) {
        Mob merchant=probeActor(p, "workers:merchant");
        Object trading="unreadable";
        if(merchant!=null) try { trading=merchant.getClass().getMethod("isTrading").invoke(merchant); }
        catch (ReflectiveOperationException ignored) { }
        log("MERCHANT_SERVER player="+p.getName().getString()+" gesture="+gesture+" merchant="+(merchant==null?"none":merchant.getUUID())
                +" trading="+trading+" menu="+p.containerMenu.getClass().getName());
        return 1;
    }
    private static final Map<UUID, UUID> recruits = new HashMap<>();
    private static ItemStack sword(String name) {
        ItemStack stack=new ItemStack(Items.IRON_SWORD); stack.set(DataComponents.CUSTOM_NAME, Component.literal(name)); return stack;
    }
    /** A plain adult MCA villager in front of the player, and a named sword in a survival player's hand. */
    private static int recruitSetup(ServerPlayer p) {
        var level=p.serverLevel();
        var type=BuiltInRegistries.ENTITY_TYPE.getOptional(McaMobCompat.location("mca","male_villager")).orElseThrow();
        Villager villager=(Villager)type.create(level);
        villager.moveTo(p.getX()+1.5,p.getY(),p.getZ()-2.0,0,0);
        net.neoforged.neoforge.event.EventHooks.finalizeMobSpawn(villager,level,level.getCurrentDifficultyAt(villager.blockPosition()),
                net.minecraft.world.entity.MobSpawnType.MOB_SUMMONED,null);
        villager.setAge(0); villager.setNoAi(true); villager.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        villager.setVillagerData(villager.getVillagerData().setProfession(VillagerProfession.NONE));
        level.addFreshEntity(villager);
        p.setGameMode(GameType.SURVIVAL); p.setYRot(180); p.setXRot(20);
        p.connection.teleport(p.getX(),p.getY(),p.getZ(),180,20);
        p.setItemInHand(InteractionHand.MAIN_HAND, sword("Probe sword 1"));
        recruits.put(p.getUUID(), villager.getUUID());
        log("RECRUIT_SETUP player="+p.getName().getString()+" villager="+villager.getUUID());
        return 1;
    }
    /**
     * What the server holds after the click. 0.3.0's default recruitment makes the same person the MCA
     * identity of a real Guard Villagers guard: the person hidden behind it, the sword moved to the guard
     * exactly once. The second click, on that guard, opens its own inventory and enlists nobody again.
     */
    private static int recruitCheck(ServerPlayer p, String phase) {
        UUID id=recruits.get(p.getUUID());
        var entity=id==null?null:p.serverLevel().getEntity(id);
        boolean alive=entity instanceof Villager v && v.isAlive() && !v.isRemoved();
        Villager v=alive?(Villager)entity:null;
        Mob guard=v==null?null:GuardProxy.guardOf(v);
        boolean hidden=v!=null && GuardProxy.isProxy(v) && v.isInvisible();
        String guardType=guard==null?"none":String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(guard.getType()));
        String profession=v==null?"none":String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession()));
        String guardHand=guard==null?"":guard.getMainHandItem().getHoverName().getString();
        String playerHand=p.getMainHandItem().isEmpty()?"empty":p.getMainHandItem().getHoverName().getString();
        // Every actor near the person that names it as its identity: exactly one, however often it is clicked.
        long actors=v==null?0:p.serverLevel().getEntitiesOfClass(Mob.class, v.getBoundingBox().inflate(8.0D),
                m -> m.getPersistentData().hasUUID(GuardProxy.KEY_PROXY)
                        && v.getUUID().equals(m.getPersistentData().getUUID(GuardProxy.KEY_PROXY))).size();
        boolean base=alive && hidden && "guardvillagers:guard".equals(guardType) && "mca:guard".equals(profession)
                && "Probe sword 1".equals(guardHand) && actors==1;
        boolean ok="first".equals(phase) ? base && "empty".equals(playerHand) : base && "Probe sword 2".equals(playerHand);
        log(("first".equals(phase)?"RECRUIT_SERVER ":"ALREADY_ENLISTED ")+(ok?"PASS":"FAIL")+" player="+p.getName().getString()
                +" person="+id+" alive="+alive+" hidden="+hidden+" actor="+guardType+" actors="+actors+" profession="+profession
                +" guardHand="+guardHand+" playerHand="+playerHand);
        return 1;
    }
    /**
     * Walks the player up to the guard their enlisted person now serves as, facing it: a real guard has its
     * own AI and wanders, and the next interaction must be within reach. Nothing about the guard changes.
     */
    private static int approach(ServerPlayer p) {
        UUID id=recruits.get(p.getUUID());
        var entity=id==null?null:p.serverLevel().getEntity(id);
        Mob guard=entity instanceof Villager v ? GuardProxy.guardOf(v) : null;
        if(guard==null) { log("APPROACH none player="+p.getName().getString()); return 0; }
        var away=p.position().subtract(guard.position()); away=new net.minecraft.world.phys.Vec3(away.x,0,away.z);
        away=away.lengthSqr()<1.0E-4 ? new net.minecraft.world.phys.Vec3(0,0,2) : away.normalize().scale(2.0);
        double x=guard.getX()+away.x, z=guard.getZ()+away.z;
        float yaw=(float)(net.minecraft.util.Mth.atan2(guard.getZ()-z, guard.getX()-x)*(180F/Math.PI))-90F;
        p.connection.teleport(x, guard.getY(), z, yaw, 10F);
        return 1;
    }
    /**
     * Has the player's enlisted guard stand still beside the player, clear of the other NPCs, with the
     * player facing it: a look-targeted command needs an unobstructed look, and the guard's own AI would
     * otherwise walk it behind its neighbours. Only its position and its AI flag change.
     */
    private static int present(ServerPlayer p) {
        UUID id=recruits.get(p.getUUID());
        var entity=id==null?null:p.serverLevel().getEntity(id);
        Mob guard=entity instanceof Villager v ? GuardProxy.guardOf(v) : null;
        if(guard==null) { log("PRESENT none player="+p.getName().getString()); return 0; }
        guard.setNoAi(true);
        guard.teleportTo(p.getX()+1.5, p.getY(), p.getZ());
        p.connection.teleport(p.getX(), p.getY(), p.getZ(), -90F, 20F);
        log("PRESENT player="+p.getName().getString()+" guard="+guard.getUUID());
        return 1;
    }
    /** The player's own character's MCA person after an editor save: the gene the client sent, and the revision. */
    private static int editorCheck(ServerPlayer p, String kind) {
        UUID id=("pillager".equals(kind)?pillagers:"trader".equals(kind)?traders:guards).get(p.getUUID());
        Mob guard=id!=null && p.serverLevel().getEntity(id) instanceof Mob m ? m : null;
        Villager identity=guard==null?null:GuardProxy.proxyOf(guard);
        var entry=guard==null?null:GuardIdentityStore.record(guard);
        log("EDITOR_SERVER player="+p.getName().getString()+" kind="+kind+" character="+(identity==null?"none":identity.getUUID())
                +" size="+(identity==null?"none":gene(identity))+" revision="+(entry==null?-1:entry.appearanceRevision())
                +" invisible="+(identity!=null && identity.isInvisible())+" noAi="+(identity!=null && identity.isNoAi())
                +" actorNamed="+(guard!=null && guard.hasCustomName()));
        return 1;
    }
    static String gene(Villager identity) {
        try {
            Object genetics=identity.getClass().getMethod("getGenetics").invoke(identity);
            Object size=genetics.getClass().getField("SIZE").get(null);
            return String.valueOf(genetics.getClass().getMethod("getGene", size.getClass()).invoke(genetics, size));
        } catch (ReflectiveOperationException e) { return "unreadable"; }
    }
    /** After the release: the same person back in the world, visible, with the guard's sword, and no guard. */
    private static int releaseCheck(ServerPlayer p) {
        UUID id=recruits.get(p.getUUID());
        var entity=id==null?null:p.serverLevel().getEntity(id);
        boolean alive=entity instanceof Villager v && v.isAlive() && !v.isRemoved();
        Villager v=alive?(Villager)entity:null;
        boolean visible=v!=null && !v.isInvisible() && !GuardProxy.isProxy(v);
        boolean sword=false;
        if(v!=null) for(int i=0;i<v.getInventory().getContainerSize();i++)
            if(v.getInventory().getItem(i).getHoverName().getString().equals("Probe sword 1")) sword=true;
        String profession=v==null?"none":String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession()));
        boolean ok=alive && visible && sword && v.getUUID().equals(id) && GuardProxy.guardOf(v)==null;
        log("RELEASE_SERVER "+(ok?"PASS":"FAIL")+" player="+p.getName().getString()+" person="+id+" alive="+alive
                +" visible="+visible+" swordInInventory="+sword+" profession="+profession);
        return 1;
    }
    @SubscribeEvent(receiveCanceled=true)
    public static void generic(PlayerInteractEvent.EntityInteract e) {
        if(!e.getLevel().isClientSide && GuardProxy.isProxy(e.getTarget())) log("PROXY_GENERIC player="+e.getEntity().getName().getString()+" canceled="+e.isCanceled());
        nativeClick(e, "generic");
    }
    @SubscribeEvent(receiveCanceled=true)
    public static void specific(PlayerInteractEvent.EntityInteractSpecific e) {
        if(!e.getLevel().isClientSide && GuardProxy.isProxy(e.getTarget())) log("PROXY_SPECIFIC player="+e.getEntity().getName().getString()+" canceled="+e.isCanceled());
        nativeClick(e, "specific");
    }
    /** What a native mod's own interaction will see on a click on one of its NPCs. */
    private static void nativeClick(PlayerInteractEvent e, String kind) {
        net.minecraft.world.entity.Entity target = e instanceof PlayerInteractEvent.EntityInteract i ? i.getTarget()
                : ((PlayerInteractEvent.EntityInteractSpecific) e).getTarget();
        if(!e.getLevel().isClientSide && target instanceof Mob m && !(m instanceof Villager) && GuardProxy.proxyOf(m)!=null)
            log("NATIVE_CLICK "+kind+" player="+e.getEntity().getName().getString()+" actor="+BuiltInRegistries.ENTITY_TYPE.getKey(m.getType())
                    +" crouching="+e.getEntity().isShiftKeyDown()+" effectiveAi="+m.isEffectiveAi()
                    +" targetsPlayer="+(m.getTarget()==e.getEntity())+" hero="+e.getEntity().hasEffect(net.minecraft.world.effect.MobEffects.HERO_OF_THE_VILLAGE)
                    +" hand="+e.getEntity().getItemInHand(e.getHand()).getHoverName().getString()+" canceled="+(e instanceof net.neoforged.bus.api.ICancellableEvent c && c.isCanceled()));
    }
}
