package dev.otectus.mcamobcompat.probe;

import dev.otectus.mcamobcompat.bridge.GuardProxy;
import dev.otectus.mcamobcompat.network.ProxyPairs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The production client driver. After the 0.2 checks (pairing, MCA's own screen, the portrait), 0.3.0
 * adds: native actors drawn as their MCA persons in the world; MCA's real editor opened on the player's
 * guard and saved through MCA's own request, with every client watching each character's synced
 * appearance; Guard Villagers' own inventory from MCA's Other button; an MCA villager enlisted as a real
 * guard through the recruit gesture; and that person sent home again with the role action. 0.3.1 adds the
 * vanilla characters' stage and the parity stage (Villager Recruits and Workers beside Guard Villagers).
 */
@Mod.EventBusSubscriber(modid="mcamobcompat_probe", value=Dist.CLIENT)
public final class ClientProbe {
    private static int ticks, stage;
    private static Villager proxy;
    private static Mob guard;
    private static int hiddenWorld, hiddenPortrait, guardPortrait, viewPortrait;
    /** Set only while the probe's portrait draws its entity, so world renders behind the screen are not counted. */
    private static boolean drawingPortrait;
    private static Villager recruit;
    private static Mob enlisted;
    private static boolean sneaking, clicked, edited;
    private static int editorPresses;
    private static String lastScreen="";
    private static java.util.UUID observed;
    private static java.util.UUID recruitId;
    private static final java.util.Map<java.util.UUID,Integer> renders=new java.util.HashMap<>();
    /** Renders of a detached MCA villager drawn where an actor stands: that actor drawn as its person. */
    private static final java.util.Map<java.util.UUID,Integer> views=new java.util.HashMap<>();
    /** Native renders of an actor that the bridge cancelled. */
    private static final java.util.Map<java.util.UUID,Integer> substituted=new java.util.HashMap<>();
    /** The last appearance seen for each character: its revision and its SIZE gene. */
    private static final java.util.Map<java.util.UUID,String> appearance=new java.util.HashMap<>();
    /** 0.3.1: the player's own vanilla characters, the last person view drawn for each actor, and what was sampled. */
    private static boolean minimal;
    private static Mob myPillager, myTrader;
    private static final java.util.Map<java.util.UUID,Villager> lastView=new java.util.HashMap<>();
    private static final java.util.List<String> chargeSamples=new java.util.ArrayList<>();
    /** The MCA question the stay walk last answered, to tell a click the screen did not take. */
    private static Object walked;
    private static boolean vanillaEdited;
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        if (Boolean.getBoolean("mcamobcompat.ironsProbe") || Boolean.getBoolean("mcamobcompat.goetyProbe")
                || Boolean.getBoolean("mcamobcompat.alexCavesProbe")) return;
        if (RegressClientProbe.active() || CrouchClientProbe.active()) return;
        var mc=Minecraft.getInstance();
        // Before the world: report each screen once, so a launch that stalls says where.
        String screen=mc.screen==null?"none":mc.screen.getClass().getName();
        if(!screen.equals(lastScreen)) { lastScreen=screen; RuntimeProbe.log("SCREEN "+screen+" inWorld="+(mc.level!=null)); }
        if(mc.level==null || mc.player==null) return;
        ticks++;
        if (!net.minecraftforge.fml.ModList.get().isLoaded("guardvillagers") && ticks == 100 && !minimal) {
            // MCA and this mod alone: the vanilla characters need nothing else, so they are checked here too.
            RuntimeProbe.log("MINIMAL_CLIENT_READY " + mc.getUser().getName());capture(mc,"minimal");
            minimal=true;stage=11;ticks=0;return;
        }
        // MCA's first-join Destiny screen: accept the destiny, then finish its character page ("Done"),
        // so the probe's screenshots show the world rather than the editor. Never during the editor stage,
        // whose editor is this probe's own.
        // The probe's own editor windows (the guard's, then the vanilla characters') are left to the probe.
        boolean probeEditing = stage == 9 || (stage == 11 && ticks >= 60 && ticks <= 530)
                || (stage == 12 && ticks >= 265 && ticks <= 720);
        if (!probeEditing && mc.screen != null && (mc.screen.getClass().getName().endsWith("DestinyScreen")
                || mc.screen.getClass().getName().endsWith("VillagerEditorScreen"))) {
            String pressed = null;
            // A few presses finish the first-join flow; a screen MCA opens again later is just closed,
            // since in single player it would pause the game under the probe.
            for (String label : editorPresses >= 4 ? new String[0] : new String[]{"Accept", "Done"}) {
                for (var child : mc.screen.children()) if (child instanceof net.minecraft.client.gui.components.Button button
                        && button.active && button.getMessage().getString().equals(label)) { button.onPress(); pressed = label; break; }
                if (pressed != null) break;
            }
            if (pressed != null && editorPresses++ < 4) RuntimeProbe.log("DESTINY_SCREEN pressed=" + pressed);
            // Its last page picks a starting village and would move the player; leave it unanswered and
            // close the flow the way MCA's own story pages do, or MCA reopens it every tick and, in single
            // player, keeps the integrated server paused under the probe.
            if (pressed == null) { allowDestinyClosing(mc.screen); mc.setScreen(null); }
        }
        if(stage>0 && ticks%20==0) observeAppearance(mc);
        if(stage==0) {
            for(var entity:mc.level.entitiesForRendering()) if(entity instanceof Villager v && ProxyPairs.isClientProxy(v)) {
                Mob candidate=ProxyPairs.clientGuardOf(v);
                if(candidate!=null && candidate.distanceTo(mc.player)<4 && isGuardActor(candidate)) { proxy=v;guard=candidate;break; }
            }
            if(proxy==null) return;
            var pair=ProxyPairs.clientPairOfActor(guard);
            RuntimeProbe.log("CLIENT_PAIR user="+mc.getUser().getName()+" guard="+guard.getUUID()+" proxy="+proxy.getUUID()
                    +" routed="+ProxyPairs.clientRoutesGuard(guard)+" mcaAppearance="+(pair!=null && pair.mcaAppearance())
                    +" generation="+(pair==null?-1:pair.generation()));
            mc.player.connection.sendCommand("mcamobcompatprobe ready");
            stage=1;ticks=0;
        } else if(stage==1 && ticks==60) {
            mc.setScreen(null);
            mc.player.setYRot(180); mc.player.setXRot(0);
        } else if(stage==1 && ticks==100) {
            capture(mc,"world");
            // Every paired actor this client can see, and how it was drawn: as its MCA person, or natively.
            for(var entry:ProxyPairs.clientPairs(mc.level).values()) {
                Entity actor=mc.level.getEntity(entry.guardId());
                if(actor==null) continue;
                RuntimeProbe.log("WORLD_DRAW user="+mc.getUser().getName()+" actor="+EntityType.getKey(actor.getType())
                        +" uuid="+actor.getUUID()+" mcaAppearance="+entry.mcaAppearance()+" asPerson="+views.getOrDefault(actor.getUUID(),0)
                        +" nativeCancelled="+substituted.getOrDefault(actor.getUUID(),0)+" native="+renders.getOrDefault(actor.getUUID(),0)
                        +(actor instanceof Mob mob && mob.isInvisible() ? " invisible=true" : ""));
                if(actor.getType()==EntityType.PILLAGER || actor.getType()==EntityType.WANDERING_TRADER) {
                    // The name a client draws for a vanilla actor is its person's, though the actor itself has none.
                    var person=ProxyPairs.clientIdentityOf(actor);
                    RuntimeProbe.log("VANILLA_NAME user="+mc.getUser().getName()+" actor="+EntityType.getKey(actor.getType())
                            +" uuid="+actor.getUUID()+" actorNamed="+actor.hasCustomName()+" person="
                            +(person==null || person.getCustomName()==null ? "" : person.getCustomName().getString()));
                }
            }
            mc.gameMode.interactAt(mc.player,guard,new EntityHitResult(guard,guard.position().add(0,1,0)),InteractionHand.MAIN_HAND);
        } else if(stage==1 && ticks==160) {
            RuntimeProbe.log("INTERACTION_SCREEN " + (mc.screen==null ? "none" : mc.screen.getClass().getName()));
            capture(mc,"interaction");
            if (press(mc,"Quests")) {stage=4;ticks=0;}
            else {mc.setScreen(new PortraitScreen());stage=2;ticks=0;}
        } else if(stage==4 && ticks==80) {
            RuntimeProbe.log("QUEST_SCREEN "+(mc.screen==null?"none":mc.screen.getClass().getName()));capture(mc,"quests");
            mc.setScreen(null);mc.gameMode.interactAt(mc.player,guard,new EntityHitResult(guard,guard.position().add(0,1,0)),InteractionHand.MAIN_HAND);
            stage=5;ticks=0;
        } else if(stage==5 && ticks==60) {
            press(mc,"Talk");stage=6;ticks=0;
        } else if(stage==6 && ticks==60) {
            if (!press(mc,"Conversations") && mc.screen!=null) mc.screen.keyPressed(56,0,0);
            stage=7;ticks=0;
        } else if(stage==7 && ticks==80) {
            RuntimeProbe.log("CONVERSATION_SCREEN "+(mc.screen==null?"none":mc.screen.getClass().getName()));capture(mc,"conversations");
            mc.setScreen(new PortraitScreen());stage=2;ticks=0;
        } else if(stage==2 && ticks==60) {
            capture(mc,"portrait");
            // 0.3.0: a portrait of the hidden identity draws the person; before, it drew the guard.
            RuntimeProbe.log("RENDER_COUNTS hiddenWorld="+hiddenWorld+" hiddenPortrait="+hiddenPortrait
                    +" personPortrait="+viewPortrait+" guardPortrait="+guardPortrait);
            mc.setScreen(null);stage=9;ticks=0;
        } else if(stage==9) {
            editorStage(mc);
        } else if(stage==10) {
            nativeControlsStage(mc);
        } else if(stage==11) {
            vanillaStage(mc);
        } else if(stage==12) {
            parityStage(mc);
        } else if(stage==3 && ticks==60) {
            capture(mc,"world-final");
        } else if(stage==3 && ticks==80) {
            // Recruit: the real client click path, crouched, holding a sword, on a plain MCA villager.
            mc.player.connection.sendCommand("mcamobcompatprobe recruit");stage=8;ticks=0;
        } else if(stage==8) {
            enlistStage(mc);
        }
    }

    /**
     * The vanilla characters (0.3.1), each through the real client: the trader's caravan led by the trader the
     * client draws as a person; MCA's own editor on the Pillager and on the trader; the Pillager charging its
     * crossbow, sampled from the person view MCA's renderer draws; MCA's own "Ask to stay" offered in MCA's own
     * dialogue and chosen; and the trader drinking its potion and vanishing.
     */
    private static void vanillaStage(Minecraft mc) {
        if(ticks==1) {
            mc.setScreen(null);
            mc.player.setYRot(180); mc.player.setXRot(10);
            myPillager=nearestActor(mc, EntityType.PILLAGER, false);
            myTrader=nearestActor(mc, EntityType.WANDERING_TRADER, false);
            renders.clear(); views.clear(); substituted.clear();
            RuntimeProbe.log("VANILLA_STAGE user="+mc.getUser().getName()+" pillager="+(myPillager==null?"none":myPillager.getUUID())
                    +" trader="+(myTrader==null?"none":myTrader.getUUID()));
        } else if(ticks==40) {
            int llamas=0, led=0, llamaDrawn=0;
            for(var entity:mc.level.entitiesForRendering()) {
                if(entity instanceof net.minecraft.world.entity.animal.horse.TraderLlama llama && myTrader!=null && llama.distanceTo(myTrader)<8) {
                    llamas++;
                    if(llama.getLeashHolder()==myTrader) led++;
                    llamaDrawn+=renders.getOrDefault(llama.getUUID(),0);
                }
            }
            RuntimeProbe.log("CARAVAN_CLIENT user="+mc.getUser().getName()+" llamas="+llamas+" ledByTrader="+led
                    +" llamaRenders="+llamaDrawn+" traderAsPerson="+(myTrader==null?0:views.getOrDefault(myTrader.getUUID(),0))
                    +" traderNative="+(myTrader==null?0:renders.getOrDefault(myTrader.getUUID(),0)));
            capture(mc,"caravan");
        } else if(ticks==60) {
            mc.player.connection.sendCommand("mcamobcompatprobe editor");vanillaEdited=false;
        } else if(ticks==80 && myPillager!=null) {
            click(mc,myPillager);
        } else if(ticks>80 && ticks<=260) {
            vanillaEditor(mc,myPillager,"pillager",260);
        } else if(ticks==290) {
            mc.player.connection.sendCommand("mcamobcompatprobe editorcheck pillager");vanillaEdited=false;
        } else if(ticks==320 && myTrader!=null) {
            click(mc,myTrader);
        } else if(ticks>320 && ticks<=500) {
            vanillaEditor(mc,myTrader,"trader",500);
        } else if(ticks==530) {
            mc.player.connection.sendCommand("mcamobcompatprobe editorcheck trader");
        } else if(ticks==560) {
            mc.player.connection.sendCommand("mcamobcompatprobe emptyhand");
            mc.player.connection.sendCommand("mcamobcompatprobe charge");
            chargeSamples.clear();
        } else if(ticks>562 && ticks<=600) {
            Villager view=myPillager==null?null:lastView.get(myPillager.getUUID());
            if(view!=null && ticks%4==0) chargeSamples.add(view.getTicksUsingItem()+"/"+(myPillager.getTicksUsingItem()));
            if(ticks==574) capture(mc,"charge");
            if(ticks==600) {
                RuntimeProbe.log("CHARGE_VIEW user="+mc.getUser().getName()+" actorUsing="+(myPillager!=null && myPillager.isUsingItem())
                        +" actorCharging="+(myPillager instanceof net.minecraft.world.entity.monster.Pillager pl && pl.isChargingCrossbow())
                        +" viewUsing="+(view!=null && view.isUsingItem())+" viewItem="+(view==null?"none":view.getUseItem().getItem())
                        +" viewSameStackAsHand="+(view!=null && view.getUseItem()==view.getMainHandItem())
                        +" samples(view/actor)="+chargeSamples);
            }
        } else if(ticks==620) {
            mc.player.connection.sendCommand("mcamobcompatprobe befriend");
        } else if(ticks==640 && myTrader!=null) {
            click(mc,myTrader);
        } else if(ticks==690) {
            RuntimeProbe.log("VANILLA_SCREEN user="+mc.getUser().getName()+" screen="+(mc.screen==null?"none":mc.screen.getClass().getName()));
            press(mc,"Talk");
        } else if(ticks==715 || ticks==740 || ticks==765) {
            // MCA's conversation may open on a first meeting or a greeting before its main menu: each answered
            // with its first answer, as a player would, until MCA shows its main menu. A click the screen did
            // not take (MCA: Conversations draws the answers itself) is answered with MCA's own message.
            Object question=mc.screen==null?null:field(mc.screen,"dialogQuestionId");
            if(question!=null && !"main".equals(question) && field(mc.screen,"dialogAnswers") instanceof java.util.List<?> asked
                    && !asked.isEmpty()) {
                RuntimeProbe.log("STAY_WALK user="+mc.getUser().getName()+" question="+question+" answers="+asked);
                if(question.equals(walked)) sendAnswer(mc,String.valueOf(asked.get(0)));
                else chooseAnswer(mc,String.valueOf(asked.get(0)));
            }
            walked=question;
        } else if(ticks==790) {
            Object answers=mc.screen==null?null:field(mc.screen,"dialogAnswers");
            boolean offered=answers instanceof java.util.List<?> list && list.contains("stay");
            RuntimeProbe.log("STAY_OFFERED "+(offered?"PASS":"FAIL")+" user="+mc.getUser().getName()+" question="
                    +(mc.screen==null?"none":field(mc.screen,"dialogQuestionId"))+" answers="+answers);
            capture(mc,"stay-offered");
            if(offered) chooseAnswer(mc,"stay");
        } else if(ticks==810) {
            // With MCA: Conversations the answers are its own to draw, and a click at the corner does not reach
            // them: a choice that left MCA's main menu standing as it was is sent as MCA's own message.
            if(mc.screen!=null && "main".equals(field(mc.screen,"dialogQuestionId"))
                    && field(mc.screen,"dialogAnswers") instanceof java.util.List<?> still && still.contains("stay")) {
                RuntimeProbe.log("STAY_RETRY user="+mc.getUser().getName());
                sendAnswer(mc,"stay");
            }
        } else if(ticks==835) {
            RuntimeProbe.log("STAY_REPLY user="+mc.getUser().getName()+" question="+(mc.screen==null?"none":field(mc.screen,"dialogQuestionId"))
                    +" answers="+(mc.screen==null?"none":field(mc.screen,"dialogAnswers")));
            capture(mc,"stay-reply");
            mc.setScreen(null);
            mc.player.connection.sendCommand("mcamobcompatprobe staycheck");
        } else if(ticks==860) {
            mc.player.connection.sendCommand("mcamobcompatprobe drink");
        } else if(ticks==872) {
            Villager view=myTrader==null?null:lastView.get(myTrader.getUUID());
            RuntimeProbe.log("DRINK_CLIENT user="+mc.getUser().getName()+" actorUsing="+(myTrader!=null && myTrader.isUsingItem())
                    +" actorItem="+(myTrader==null?"none":myTrader.getUseItem().getItem())
                    +" viewUsing="+(view!=null && view.isUsingItem())+" viewItem="+(view==null?"none":view.getUseItem().getItem())
                    +" viewHolds="+(view==null?"none":view.getMainHandItem().getItem()));
            capture(mc,"drink");
        } else if(ticks==920) {
            if(myTrader!=null) { renders.remove(myTrader.getUUID()); views.remove(myTrader.getUUID()); substituted.remove(myTrader.getUUID()); }
        } else if(ticks==960) {
            RuntimeProbe.log("INVISIBLE_CLIENT user="+mc.getUser().getName()+" actorInvisible="+(myTrader!=null && myTrader.isInvisible())
                    +" asPerson="+(myTrader==null?0:views.getOrDefault(myTrader.getUUID(),0))
                    +" nativeCancelled="+(myTrader==null?0:substituted.getOrDefault(myTrader.getUUID(),0))
                    +" nativeEvents="+(myTrader==null?0:renders.getOrDefault(myTrader.getUUID(),0)));
            capture(mc,"invisible");
        } else if(ticks==970) {
            if(minimal) finish(mc); else {stage=3;ticks=0;}
        }
    }

    /** MCA's own editor, opened on a vanilla character's person by the click before: one gene changed, saved. */
    private static void vanillaEditor(Minecraft mc, Mob actor, String kind, int last) {
        if(!vanillaEdited && mc.screen!=null && mc.screen.getClass().getName().endsWith("VillagerEditorScreen")) {
            Object page=field(mc.screen,"page");
            if("loading".equals(page)) return;
            Object target=field(mc.screen,"villagerUUID");
            Object preview=field(mc.screen,"villager");
            Villager person=actor==null?null:ProxyPairs.clientIdentityOf(actor);
            float size=0.15F+0.1F*Math.floorMod((mc.getUser().getName()+kind).hashCode(),7);
            boolean set=setSize(preview,size);
            try { mc.screen.getClass().getMethod("syncVillagerData").invoke(mc.screen); }
            catch (ReflectiveOperationException e) { RuntimeProbe.log("EDITOR_SAVED FAIL "+e); }
            RuntimeProbe.log("EDITOR_SAVED user="+mc.getUser().getName()+" kind="+kind+" character="+target
                    +" isPerson="+(person!=null && person.getUUID().equals(target))+" size="+size+" set="+set);
            capture(mc,"editor-"+kind);
            mc.setScreen(null);vanillaEdited=true;
        } else if(ticks==last && !vanillaEdited) {
            RuntimeProbe.log("EDITOR_SAVED FAIL user="+mc.getUser().getName()+" kind="+kind+" no editor opened; screen="
                    +(mc.screen==null?"none":mc.screen.getClass().getName()));
            mc.setScreen(null);
        }
    }

    /** Chooses one of MCA's dialogue answers as a click on it does: MCA's screen sends whatever answer is hovered. */
    /**
     * Sends MCA's own answer message, exactly what MCA's screen sends for a click: for a screen whose answers an
     * add-on draws and takes the clicks of itself (MCA: Conversations' dialogue frame).
     */
    private static void sendAnswer(Minecraft mc, String answer) {
        try {
            String screen=mc.screen.getClass().getName();
            String root=screen.substring(0,screen.indexOf(".client.gui."));
            Object villager=field(mc.screen,"villager");
            java.util.UUID id=((net.minecraft.world.entity.Entity)villager.getClass().getMethod("asEntity").invoke(villager)).getUUID();
            Object message=Class.forName(root+".network.c2s.InteractionDialogueMessage")
                    .getConstructor(java.util.UUID.class,String.class,String.class)
                    .newInstance(id,String.valueOf(field(mc.screen,"dialogQuestionId")),answer);
            for(String network:new String[]{root+".cobalt.network.NetworkHandler",root+".network.Network"}) {
                Class<?> type;
                try { type=Class.forName(network); } catch (ClassNotFoundException absent) { continue; }
                for(java.lang.reflect.Method send:type.getMethods()) {
                    if(send.getName().equals("sendToServer") && send.getParameterCount()==1
                            && java.lang.reflect.Modifier.isStatic(send.getModifiers()) && send.getParameterTypes()[0].isInstance(message)) {
                        send.invoke(null,message);
                        RuntimeProbe.log("STAY_SENT user="+mc.getUser().getName()+" answer="+answer+" via "+type.getSimpleName());
                        return;
                    }
                }
            }
            RuntimeProbe.log("STAY_SENT FAIL no MCA network under "+root);
        } catch (ReflectiveOperationException | RuntimeException e) {
            RuntimeProbe.log("STAY_SENT FAIL "+e);
        }
    }

    private static void chooseAnswer(Minecraft mc, String answer) {
        try {
            for(Class<?> c=mc.screen.getClass();c!=null;c=c.getSuperclass()) {
                try {
                    var hover=c.getDeclaredField("dialogAnswerHover"); hover.setAccessible(true); hover.set(mc.screen, answer);
                    mc.screen.mouseClicked(1.0D, 1.0D, 0);
                    RuntimeProbe.log("STAY_CHOSEN user="+mc.getUser().getName()+" answer="+answer);
                    return;
                } catch (NoSuchFieldException absent) { }
            }
            RuntimeProbe.log("STAY_CHOSEN FAIL no dialogAnswerHover on "+mc.screen.getClass().getName());
        } catch (ReflectiveOperationException e) {
            RuntimeProbe.log("STAY_CHOSEN FAIL "+e);
        }
    }

    /** The player's own vanilla actor of this type: the nearest one this client knows is paired. */
    private static Mob nearestActor(Minecraft mc, EntityType<?> type, boolean invisible) {
        Mob best=null;
        for(var entry:ProxyPairs.clientPairs(mc.level).values()) {
            if(mc.level.getEntity(entry.guardId()) instanceof Mob m && m.getType()==type && m.isInvisible()==invisible
                    && (best==null || m.distanceTo(mc.player)<best.distanceTo(mc.player))) best=m;
        }
        return best;
    }

    /** MCA's real editor on the player's own guard: opened by the item, edited, saved by MCA's request. */
    private static void editorStage(Minecraft mc) {
        if(ticks==1) {
            mc.player.connection.sendCommand("mcamobcompatprobe editor");
        } else if(ticks==20) {
            var hit=new EntityHitResult(guard,guard.position().add(0,1,0));
            InteractionResult result=mc.gameMode.interactAt(mc.player,guard,hit,InteractionHand.MAIN_HAND);
            if(!result.consumesAction()) mc.gameMode.interact(mc.player,guard,InteractionHand.MAIN_HAND);
        } else if(ticks>20 && ticks<=200 && !edited && mc.screen!=null && mc.screen.getClass().getName().endsWith("VillagerEditorScreen")) {
            Object page=field(mc.screen,"page");
            if("loading".equals(page)) return;
            Object target=field(mc.screen,"villagerUUID");
            Object preview=field(mc.screen,"villager");
            float size=0.05F+0.1F*Math.floorMod(mc.getUser().getName().hashCode(),8);
            boolean set=setSize(preview,size);
            try { mc.screen.getClass().getMethod("syncVillagerData").invoke(mc.screen); }
            catch (ReflectiveOperationException e) { RuntimeProbe.log("EDITOR_SAVED FAIL "+e); }
            RuntimeProbe.log("EDITOR_SAVED user="+mc.getUser().getName()+" character="+target+" isGuardsPerson="
                    +proxy.getUUID().equals(target)+" size="+size+" set="+set);
            capture(mc,"editor");
            mc.setScreen(null);edited=true;ticks=200;
        } else if(ticks==201 && !edited) {
            RuntimeProbe.log("EDITOR_SAVED FAIL user="+mc.getUser().getName()+" no editor opened; screen="
                    +(mc.screen==null?"none":mc.screen.getClass().getName()));
            mc.setScreen(null);
        } else if(ticks==230) {
            mc.player.connection.sendCommand("mcamobcompatprobe editorcheck");
        } else if(ticks==260) {
            stage=10;ticks=0;
        }
    }

    /**
     * MCA's Other button on a native NPC's screen opens its own mod's screen: Guard Villagers' inventory on the
     * guard, and Recruits' own screen on the adopted bowman. A plain click opens MCA's screen; the button is pressed
     * once MCA has laid its main page out.
     */
    private static void nativeControlsStage(Minecraft mc) {
        if(ticks==1) {
            mc.player.connection.sendCommand("mcamobcompatprobe emptyhand");
            mc.player.connection.sendCommand("mcamobcompatprobe ai true");
        } else if(ticks==20) {
            clicked=false;click(mc,guard);
        } else if(ticks>=35 && ticks<=60 && !clicked) {
            if(press(mc,"Other")) clicked=true;
        } else if(ticks==80) {
            RuntimeProbe.log("NATIVE_SCREEN user="+mc.getUser().getName()+" actor=guardvillagers:guard screen="
                    +(mc.screen==null?"none":mc.screen.getClass().getName()));
            capture(mc,"native");
        } else if(ticks==90) {
            if(mc.player.containerMenu!=mc.player.inventoryMenu) mc.player.closeContainer(); else mc.setScreen(null);
            clicked=false;
        } else if(ticks==100) {
            Mob bowman=null;
            for(var entry:ProxyPairs.clientPairs(mc.level).values())
                if(mc.level.getEntity(entry.guardId()) instanceof Mob m && "recruits".equals(EntityType.getKey(m.getType()).getNamespace())
                        && m.distanceTo(mc.player)<5) { bowman=m; break; }
            if(bowman!=null) click(mc,bowman);
        } else if(ticks>=115 && ticks<=135 && !clicked) {
            if(press(mc,"Other")) clicked=true;
        } else if(ticks==140) {
            RuntimeProbe.log("NATIVE_SCREEN user="+mc.getUser().getName()+" actor=recruits screen="
                    +(mc.screen==null?"none":mc.screen.getClass().getName()));
            capture(mc,"native-recruit");
        } else if(ticks==150) {
            if(mc.player.containerMenu!=mc.player.inventoryMenu) mc.player.closeContainer(); else mc.setScreen(null);
            mc.player.connection.sendCommand("mcamobcompatprobe ai false");
            clicked=false;stage=12;ticks=0;
        }
    }

    private static Mob merchant, horseman, shared;
    private static boolean hasRecruits, hasWorkers, sharedOpened, sharedSaved, sharedChecked;
    private static int sharedRevision, sharedSavedAt;
    /**
     * 0.3.1's parity with Guard Villagers where only a real client sees it: the adopted bowman's and farmer's
     * nameplates hidden by default though they carry their persons' names; a mounted recruit drawn as its person
     * facing its mount as vanilla draws a rider; a Workers merchant's stall reached by a customer's Other button
     * and by {@code /mcamobcompat character trade}, beside MCA's own screen on a plain click, where MCA shows no
     * Trade button for a person whose profession does not trade; and two clients editing one character, where the
     * second save is refused and that editor reopened on the first's. Each part runs where its mod is present; the
     * player is sent home at the end, where the next stage looks for its own characters.
     */
    private static void parityStage(Minecraft mc) {
        var eyes=net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES;
        String user=mc.getUser().getName();
        if(ticks==1) {
            mc.setScreen(null); holdSneak(mc,false); clicked=false; merchant=null; horseman=null; shared=null;
            sharedOpened=false; sharedSaved=false; sharedChecked=false; sharedRevision=-1; sharedSavedAt=0;
            hasRecruits=BuiltInRegistries.ENTITY_TYPE.containsKey(net.minecraft.resources.ResourceLocation.tryParse("recruits:horseman"));
            hasWorkers=BuiltInRegistries.ENTITY_TYPE.containsKey(net.minecraft.resources.ResourceLocation.tryParse("workers:merchant"));
            RuntimeProbe.log("PARITY_STAGE user="+user+" recruits="+hasRecruits+" workers="+hasWorkers);
            if(!hasRecruits && !hasWorkers) { stage=11; ticks=0; return; }
            for(var entry:ProxyPairs.clientPairs(mc.level).values()) {
                if(!(mc.level.getEntity(entry.guardId()) instanceof Mob m) || m.distanceTo(mc.player)>24) continue;
                String type=String.valueOf(EntityType.getKey(m.getType()));
                if("recruits:bowman".equals(type) || "workers:farmer".equals(type))
                    RuntimeProbe.log("NAMEPLATE "+(m.hasCustomName() && !m.isCustomNameVisible()?"PASS":"FAIL")+" user="+user
                            +" actor="+type+" uuid="+m.getUUID()+" named="+m.hasCustomName()+" shown="+m.isCustomNameVisible());
            }
            // The server stands the player beside their own horseman, then their own merchant: each is chosen as the
            // nearest only once the player is there, so two clients never share one.
            if(hasRecruits) mc.player.connection.sendCommand("mcamobcompatprobe tohorseman"); else ticks=59;
        } else if(ticks==25) {
            horseman=nearestProbeActor(mc, "recruits:horseman");
            RuntimeProbe.log("PARITY_STAGE user="+user+" horseman="+(horseman==null?"none":horseman.getUUID()));
        } else if(ticks>25 && ticks<60) {
            if(horseman!=null) {
                mc.player.lookAt(eyes, horseman.getBoundingBox().getCenter());
                if(ticks==30) { lastView.remove(horseman.getUUID()); views.remove(horseman.getUUID()); }
            }
        } else if(ticks==60) {
            if(hasRecruits) {
                Villager view=horseman==null?null:lastView.get(horseman.getUUID());
                Entity mount=horseman==null?null:horseman.getVehicle();
                if(view==null || !(mount instanceof net.minecraft.world.entity.LivingEntity living)) {
                    RuntimeProbe.log("MOUNTED_VIEW FAIL user="+user+" view="+(view!=null)
                            +" mount="+(mount==null?"none":EntityType.getKey(mount.getType())));
                } else {
                    float expected=riderBody(living.yBodyRot, view.yHeadRot);
                    float off=net.minecraft.util.Mth.wrapDegrees(view.yBodyRot-expected);
                    RuntimeProbe.log("MOUNTED_VIEW "+(Math.abs(off)<0.5F?"PASS":"FAIL")+" user="+user
                            +" mount="+EntityType.getKey(mount.getType())+" mountBody="+living.yBodyRot+" viewBody="+view.yBodyRot
                            +" viewHead="+view.yHeadRot+" riderBody="+expected+" actorBody="+horseman.yBodyRot
                            +" asPerson="+views.getOrDefault(horseman.getUUID(),0));
                }
                capture(mc,"mounted");
            }
            if(hasWorkers) mc.player.connection.sendCommand("mcamobcompatprobe tomerchant"); else ticks=264;
        } else if(ticks==75) {
            merchant=nearestProbeActor(mc, "workers:merchant");
            RuntimeProbe.log("PARITY_STAGE user="+user+" merchant="+(merchant==null?"none":merchant.getUUID()));
        } else if(ticks==80) {
            clicked=false;
            if(merchant!=null) click(mc,merchant);
        } else if(ticks>=95 && ticks<=115 && !clicked) {
            if(press(mc,"Other")) clicked=true;
        } else if(ticks==130) {
            RuntimeProbe.log("MERCHANT_SCREEN user="+user+" gesture=other screen="+(mc.screen==null?"none":mc.screen.getClass().getName()));
            capture(mc,"merchant-stall");
            mc.player.connection.sendCommand("mcamobcompatprobe merchantcheck other");
        } else if(ticks==140) {
            if(mc.player.containerMenu!=mc.player.inventoryMenu) mc.player.closeContainer(); else mc.setScreen(null);
            clicked=false;
        } else if(ticks==160) {
            if(merchant!=null) click(mc,merchant);
        } else if(ticks==200) {
            RuntimeProbe.log("MERCHANT_MCA user="+user+" screen="+(mc.screen==null?"none":mc.screen.getClass().getName())
                    +" tradeButton="+hasButton(mc,"Trade"));
            capture(mc,"merchant-mca");
            if(mc.screen!=null) { allowDestinyClosing(mc.screen); mc.setScreen(null); }
        } else if(ticks>200 && ticks<=215) {
            if(merchant!=null) mc.player.lookAt(eyes, merchant.getBoundingBox().getCenter());
            if(ticks==215) mc.player.connection.sendCommand("mcamobcompat character trade");
        } else if(ticks==255) {
            RuntimeProbe.log("MERCHANT_SCREEN user="+user+" gesture=command screen="+(mc.screen==null?"none":mc.screen.getClass().getName()));
            capture(mc,"merchant-command");
            mc.player.connection.sendCommand("mcamobcompatprobe merchantcheck command");
        } else if(ticks==265) {
            if(mc.player.containerMenu!=mc.player.inventoryMenu) mc.player.closeContainer(); else mc.setScreen(null);
            // Two clients, one character: ProbeOne's unowned bowman. Anybody else runs alone and skips this.
            if(hasRecruits && ("ProbeOne".equals(user) || "ProbeTwo".equals(user))) {
                mc.player.connection.sendCommand("mcamobcompatprobe toshared");
                mc.player.connection.sendCommand("mcamobcompatprobe editor");
            } else {
                ticks=719;
            }
        } else if(ticks==290) {
            shared=nearestProbeActor(mc, "recruits:bowman");
            var pair=shared==null?null:ProxyPairs.clientPairOfActor(shared);
            sharedRevision=pair==null?-1:pair.appearanceRevision();
            if(shared!=null) click(mc,shared);
            else RuntimeProbe.log("SHARED_OPEN FAIL user="+user+" no bowman beside the player");
        } else if(ticks>290 && ticks<700) {
            // Both editors open first. ProbeOne saves once both have had time to open; ProbeTwo saves only after it
            // has seen ProbeOne's save land (the shared character's appearance revision moves), so the order holds
            // however far apart the two clients run. ProbeTwo's save must be refused, and its editor reopened on the
            // latest version: ProbeOne's.
            var pair=shared==null?null:ProxyPairs.clientPairOfActor(shared);
            int revision=pair==null?-1:pair.appearanceRevision();
            boolean first="ProbeOne".equals(user);
            if(!sharedOpened && !sharedSaved && editorLoaded(mc)) {
                sharedOpened=true;
                RuntimeProbe.log("SHARED_OPEN user="+user+" character="+field(mc.screen,"villagerUUID")
                        +" size="+RuntimeProbe.gene((Villager)field(mc.screen,"villager"))+" revision="+revision);
            }
            if(!sharedSaved && sharedOpened && editorLoaded(mc) && (first ? ticks>=460 : revision>sharedRevision)) {
                float size=first?0.25F:0.85F;
                boolean set=setSize(field(mc.screen,"villager"),size);
                try { mc.screen.getClass().getMethod("syncVillagerData").invoke(mc.screen); sharedSaved=true; sharedSavedAt=ticks; }
                catch (ReflectiveOperationException e) { RuntimeProbe.log("SHARED_SAVED FAIL "+e); }
                RuntimeProbe.log("SHARED_SAVED user="+user+" character="+field(mc.screen,"villagerUUID")+" size="+size+" set="+set
                        +" revisionSeen="+revision+" revisionAtOpen="+sharedRevision);
                mc.setScreen(null);
            } else if(!sharedSaved && ticks==(first?470:660)) {
                RuntimeProbe.log("SHARED_SAVED FAIL user="+user+" opened="+sharedOpened+" revision="+revision+" revisionAtOpen="
                        +sharedRevision+" screen="+(mc.screen==null?"none":mc.screen.getClass().getName()));
            }
            if(!first && sharedSaved && !sharedChecked && ticks>=sharedSavedAt+40) {
                sharedChecked=true;
                boolean reopened=editorLoaded(mc);
                String seen=reopened?RuntimeProbe.gene((Villager)field(mc.screen,"villager")):"none";
                boolean latest=false;
                try { latest=reopened && Math.abs(Float.parseFloat(seen)-0.25F)<1.0E-3F; } catch (NumberFormatException ignored) { }
                RuntimeProbe.log("SHARED_REOPENED "+(reopened && latest?"PASS":"FAIL")+" user="+user
                        +" reopened="+reopened+" size="+seen+" expected=0.25");
                capture(mc,"shared-reopened");
            }
        } else if(ticks==700) {
            mc.player.connection.sendCommand("mcamobcompatprobe sharedcheck");
        } else if(ticks==720) {
            if(mc.player.containerMenu!=mc.player.inventoryMenu) mc.player.closeContainer(); else mc.setScreen(null);
            mc.player.connection.sendCommand("mcamobcompatprobe emptyhand");
            mc.player.connection.sendCommand("mcamobcompatprobe home");
        } else if(ticks==750) {
            stage=11;ticks=0;
        }
    }

    /** Whether MCA's villager editor is open and has loaded its villager. */
    private static boolean editorLoaded(Minecraft mc) {
        return mc.screen!=null && mc.screen.getClass().getName().endsWith("VillagerEditorScreen")
                && !"loading".equals(field(mc.screen,"page")) && field(mc.screen,"villager") instanceof Villager;
    }

    /** The nearest paired actor of a type within four blocks of the player. */
    private static Mob nearestProbeActor(Minecraft mc, String id) {
        Mob best=null;
        for(var entry:ProxyPairs.clientPairs(mc.level).values())
            if(mc.level.getEntity(entry.guardId()) instanceof Mob m && id.equals(String.valueOf(EntityType.getKey(m.getType())))
                    && m.distanceTo(mc.player)<4.0F && (best==null || m.distanceTo(mc.player)<best.distanceTo(mc.player))) best=m;
        return best;
    }

    /** Vanilla's rider body yaw for a mount body yaw and the rider's head yaw, as {@code LivingEntityRenderer} has it. */
    private static float riderBody(float mountBody, float head) {
        float turn=net.minecraft.util.Mth.wrapDegrees(head-mountBody);
        if(turn<-85.0F) turn=-85.0F;
        if(turn>=85.0F) turn=85.0F;
        float body=head-turn;
        if(turn*turn>2500.0F) body+=turn*0.2F;
        return body;
    }

    /** An MCA villager becomes a real guard through the recruit gesture, and goes home again. */
    private static void enlistStage(Minecraft mc) {
        if(ticks==40) {
            recruit=nearestRecruitable(mc);
            if(recruit==null){RuntimeProbe.log("RECRUIT_CLIENT FAIL no villager to recruit");finish(mc);return;}
            recruitId=recruit.getUUID();holdSneak(mc,true);
        } else if(ticks>=50 && ticks<=85 && !clicked) {
            // Click once the crouch has actually taken hold; a paused single-player tick can delay it.
            if(mc.player.isCrouching() || ticks==85) {click(mc,recruit);clicked=true;}
        } else if(ticks==90) {
            holdSneak(mc,false);
            Entity seen=mc.level.getEntity(recruit.getId());
            boolean present=seen==recruit && !recruit.isRemoved() && recruitId.equals(recruit.getUUID());
            enlisted=ProxyPairs.clientGuardOf(recruit);
            boolean hidden=ProxyPairs.isClientProxy(recruit);
            RuntimeProbe.log("RECRUIT_CLIENT "+(present&&hidden&&enlisted!=null&&isGuardActor(enlisted)?"PASS":"FAIL")
                    +" user="+mc.getUser().getName()+" person="+recruitId+" present="+present+" hidden="+hidden
                    +" actor="+(enlisted==null?"none":EntityType.getKey(enlisted.getType())+" "+enlisted.getUUID())
                    +" actorHand="+(enlisted==null?"":enlisted.getMainHandItem().getHoverName().getString()));
            mc.player.connection.sendCommand("mcamobcompatprobe recruitcheck first");
            if(enlisted!=null) { views.remove(enlisted.getUUID()); substituted.remove(enlisted.getUUID()); }
        } else if(ticks==130) {
            if(enlisted!=null) RuntimeProbe.log("RECRUIT_DRAWN "+(views.getOrDefault(enlisted.getUUID(),0)>0?"PASS":"FAIL")
                    +" user="+mc.getUser().getName()+" actor="+enlisted.getUUID()+" asPerson="+views.getOrDefault(enlisted.getUUID(),0)
                    +" nativeCancelled="+substituted.getOrDefault(enlisted.getUUID(),0));
            capture(mc,"recruit");
        } else if(ticks==140) {
            mc.player.connection.sendCommand("mcamobcompatprobe resword");clicked=false;
        } else if(ticks==160) {
            holdSneak(mc,true);
        } else if(ticks==165) {
            // The enlisted guard has its own AI and wanders, and 1.21.1's interaction reach is short:
            // walk up to it just before the click.
            mc.player.connection.sendCommand("mcamobcompatprobe approach");
        } else if(ticks>=170 && ticks<=195 && !clicked) {
            // A player clicks the guard they can see; the person behind it is never enlisted twice.
            if(enlisted!=null && (mc.player.isCrouching() || ticks==195)) {click(mc,enlisted);clicked=true;}
        } else if(ticks==200) {
            holdSneak(mc,false);
            RuntimeProbe.log("SECOND_CLICK_SCREEN user="+mc.getUser().getName()+" screen="+(mc.screen==null?"none":mc.screen.getClass().getName()));
            if(mc.player.containerMenu!=mc.player.inventoryMenu) mc.player.closeContainer(); else mc.setScreen(null);
            mc.player.connection.sendCommand("mcamobcompatprobe recruitcheck second");
        } else if(ticks==210) {
            // Turn to another player's enlisted guard, if there is one, so its drawing can be counted too.
            for(var entry:ProxyPairs.clientPairs(mc.level).values()) {
                Entity actor=mc.level.getEntity(entry.guardId());
                if(actor instanceof Mob mob && mob!=guard && mob!=enlisted && isGuardActor(mob) && actor.distanceTo(mc.player)<16) {
                    mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,mob.position().add(0,1,0));
                    observed=mob.getUUID();views.remove(observed);break;
                }
            }
        } else if(ticks==240) {
            RuntimeProbe.log("RECRUIT_OBSERVER user="+mc.getUser().getName()+" lookedAt="+observed
                    +(observed==null?"":" asPerson="+views.getOrDefault(observed,0)));
            capture(mc,"recruit-final");
        } else if(ticks==241) {
            // A look-targeted command: the guard is brought beside the player, clear of the others.
            mc.player.connection.sendCommand("mcamobcompatprobe present");
        } else if(ticks>241 && ticks<=250) {
            // The enlisted guard has its own AI and walks: keep the crosshair on it, as a player does, and
            // run the role action while looking at it.
            if(enlisted!=null) mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                    enlisted.getBoundingBox().getCenter());
            if(ticks==250) {
                renders.remove(recruitId);
                mc.player.connection.sendCommand("mcamobcompat character release");
            }
        } else if(ticks==300) {
            boolean present=mc.level.getEntity(recruit.getId())==recruit && !recruit.isRemoved();
            boolean visible=present && !recruit.isInvisible() && !ProxyPairs.isClientProxy(recruit);
            int drawn=renders.getOrDefault(recruitId,0);
            RuntimeProbe.log("RELEASE_CLIENT "+(present&&visible&&drawn>0?"PASS":"FAIL")+" user="+mc.getUser().getName()
                    +" person="+recruitId+" present="+present+" visible="+visible+" rendered="+drawn
                    +" actorGone="+(enlisted==null || enlisted.isRemoved()));
            capture(mc,"released");
            mc.player.connection.sendCommand("mcamobcompatprobe releasecheck");
        } else if(ticks==340) {
            finish(mc);
        }
    }

    private static void finish(Minecraft mc) {
        observeAppearance(mc);
        RuntimeProbe.log("CLIENT_FINISHED " + mc.getUser().getName()); mc.stop();
    }

    /** Logs every change in any character's synced appearance this client can see: its revision and SIZE gene. */
    private static void observeAppearance(Minecraft mc) {
        for(var entry:ProxyPairs.clientPairs(mc.level).values()) {
            Entity identity=mc.level.getEntity(entry.proxyId());
            String now=entry.appearanceRevision()+"/"+(identity instanceof Villager v ? RuntimeProbe.gene(v) : "unloaded");
            String before=appearance.put(entry.character(),now);
            if(before!=null && !before.equals(now))
                RuntimeProbe.log("APPEARANCE user="+mc.getUser().getName()+" character="+entry.character()+" from="+before+" to="+now);
        }
    }

    static boolean isGuardActor(Mob mob) {
        return "guardvillagers:guard".equals(String.valueOf(EntityType.getKey(mob.getType())));
    }

    /** A field of MCA's editor screen, found by name up its class hierarchy. */
    static Object field(Object owner,String name) {
        for(Class<?> c=owner.getClass();c!=null;c=c.getSuperclass()) {
            try { var f=c.getDeclaredField(name); f.setAccessible(true); return f.get(owner); }
            catch (NoSuchFieldException absent) { }
            catch (ReflectiveOperationException e) { return null; }
        }
        return null;
    }

    /** Sets the SIZE gene on MCA's editor preview villager, which is what MCA's save sends. */
    static boolean setSize(Object villager,float size) {
        try {
            Object genetics=villager.getClass().getMethod("getGenetics").invoke(villager);
            Object gene=genetics.getClass().getField("SIZE").get(null);
            genetics.getClass().getMethod("setGene",gene.getClass(),float.class).invoke(genetics,gene,size);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            RuntimeProbe.log("EDITOR_GENE unavailable: "+e);
            return false;
        }
    }

    /**
     * Holds the sneak key the way a player does, at the input the player reads each tick, so the
     * crouching pose, the client-side click event and the shift state sent to the server all agree.
     * (A key mapping set from here is released again by the unfocused headless window.)
     */
    static void holdSneak(Minecraft mc,boolean held) {
        sneaking=held;
        if(!(mc.player.input instanceof HeldSneak)) mc.player.input=new HeldSneak(mc.options);
    }
    static final class HeldSneak extends net.minecraft.client.player.KeyboardInput {
        HeldSneak(net.minecraft.client.Options options) {super(options);}
        @Override public void tick(boolean slow,float factor) {super.tick(slow,factor); if(sneaking) this.shiftKeyDown=true;}
    }
    /** The nearest plain MCA villager -- not an identity, not a guard -- within five blocks. */
    static Villager nearestRecruitable(Minecraft mc) {
        Villager best=null;
        for(var entity:mc.level.entitiesForRendering()) if(entity instanceof Villager v && !ProxyPairs.isClientProxy(v)
                && dev.otectus.mcamobcompat.mca.McaEntities.isMcaVillager(v) && v.distanceTo(mc.player)<5 && !v.isInvisible()
                && !"mca:guard".equals(String.valueOf(BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().getProfession())))
                && (best==null || v.distanceTo(mc.player)<best.distanceTo(mc.player))) best=v;
        return best;
    }
    /** Vanilla's own entity right-click: the positional interaction first, the plain one if it passed. */
    static void click(Minecraft mc,Entity target) {
        var hit=new EntityHitResult(target,target.position().add(0,1,0));
        InteractionResult result=mc.gameMode.interactAt(mc.player,target,hit,InteractionHand.MAIN_HAND);
        if(!result.consumesAction()) result=mc.gameMode.interact(mc.player,target,InteractionHand.MAIN_HAND);
        RuntimeProbe.log("CLICK user="+mc.getUser().getName()+" target="+EntityType.getKey(target.getType())+" result="+result
                +" crouching="+mc.player.isCrouching());
    }
    /** MCA's {@code DestinyManager.allowClosing()}, found by name from the screen's own package. */
    static void allowDestinyClosing(net.minecraft.client.gui.screens.Screen screen) {
        String name = screen.getClass().getName();
        int gui = name.indexOf(".client.gui.");
        if (gui < 0) return;
        try {
            Object manager = Class.forName(name.substring(0, gui) + ".MCAClient").getMethod("getDestinyManager").invoke(null);
            manager.getClass().getMethod("allowClosing").invoke(manager);
        } catch (ReflectiveOperationException e) {
            RuntimeProbe.log("DESTINY_SCREEN allowClosing unavailable: " + e);
        }
    }
    static boolean hasButton(Minecraft mc,String text) {
        if (mc.screen == null) return false;
        for(var child:mc.screen.children()) if(child instanceof net.minecraft.client.gui.components.Button button
                && button.visible && button.getMessage().getString().equalsIgnoreCase(text)) return true;
        return false;
    }
    static boolean press(Minecraft mc,String text) {
        if (mc.screen == null) return false;
        for(var child:mc.screen.children()) if(child instanceof net.minecraft.client.gui.components.Button button) {
            RuntimeProbe.log("BUTTON "+button.getMessage().getString()+" active="+button.active);
            if(button.active && button.getMessage().getString().equalsIgnoreCase(text)) {button.onPress();return true;}
        }
        RuntimeProbe.log("BUTTON_NOT_FOUND "+text);return false;
    }
    static void capture(Minecraft mc,String label) {
        Screenshot.grab(mc.gameDirectory, "probe-"+label+".png",mc.getMainRenderTarget(), message->RuntimeProbe.log("SCREENSHOT "+message.getString()));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void rendered(RenderLivingEvent.Pre<?,?> e) {
        if (Boolean.getBoolean("mcamobcompat.ironsProbe") || Boolean.getBoolean("mcamobcompat.goetyProbe")) return;
        if (RegressClientProbe.active() || CrouchClientProbe.active()) return;
        var mc=Minecraft.getInstance();
        var entity=e.getEntity();
        if(!e.isCanceled()) renders.merge(entity.getUUID(),1,Integer::sum);
        if(drawingPortrait) {
            // Inside the probe's portrait: the hidden identity is cancelled, and what is drawn in its place.
            if(entity==proxy && e.isCanceled()) hiddenPortrait++;
            else if(entity==guard && !e.isCanceled()) guardPortrait++;
            else if(entity instanceof Villager v && !e.isCanceled() && mc.level!=null && mc.level.getEntity(v.getId())!=v) viewPortrait++;
            return;
        }
        if(entity==proxy && e.isCanceled()) hiddenWorld++;
        if(mc.level==null) return;
        if(entity instanceof Mob mob && e.isCanceled() && ProxyPairs.clientPairOfActor(mob)!=null)
            substituted.merge(mob.getUUID(),1,Integer::sum);
        // A detached MCA villager -- in no level's entity list -- is a person drawn for an actor, or MCA's own
        // editor preview. Outside any screen and at an actor's exact position, it is that actor's person.
        if(entity instanceof Villager v && !e.isCanceled() && mc.level.getEntity(v.getId())!=v) {
            if(mc.screen!=null && !(mc.screen instanceof PortraitScreen)) return;
            for(var entry:ProxyPairs.clientPairs(mc.level).values()) {
                Entity actor=mc.level.getEntity(entry.guardId());
                if(actor!=null && actor.position().distanceToSqr(v.position())<1.0E-4) {
                    views.merge(actor.getUUID(),1,Integer::sum); lastView.put(actor.getUUID(),v); break;
                }
            }
        }
    }
    static final class PortraitScreen extends Screen {
        PortraitScreen() {super(Component.literal("Proxy portrait validation"));}
        @Override public void render(GuiGraphics graphics,int mouseX,int mouseY,float partialTick) {
            graphics.fill(0,0,width,height,0xFF17202A);
            graphics.drawCenteredString(font,"Production JAR: the person in the portrait",width/2,25,0xFFFFFF);
            drawingPortrait=true;
            try { InventoryScreen.renderEntityInInventoryFollowsMouse(graphics,width/2,height-20,70,width/2-mouseX,height/2-mouseY,proxy); }
            finally { drawingPortrait=false; }
        }
        @Override public boolean isPauseScreen() {return false;}
    }
}
