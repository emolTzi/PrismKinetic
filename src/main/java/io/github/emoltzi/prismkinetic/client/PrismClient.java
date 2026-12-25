package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.PrismKinetic;
import io.github.emoltzi.prismkinetic.client.vfx.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import static net.minecraft.commands.Commands.literal;
import static io.github.emoltzi.prismkinetic.client.Prism.*;

@EventBusSubscriber(modid=PrismKinetic.ID,value=Dist.CLIENT)
public final class PrismClient {
    @EventBusSubscriber(modid=PrismKinetic.ID,value=Dist.CLIENT)
    public static final class Resources {
        @SubscribeEvent public static void register(RegisterClientReloadListenersEvent e) {
            e.registerReloadListener((ResourceManagerReloadListener)resources->{
                AssetLibrary.reload(resources);
                Prism.reload();
            });
        }
    }
    @SubscribeEvent public static void left(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent e) {
        if(e.getLevel().isClientSide()) cancel(e.getEntity().getId());
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }
    @SubscribeEvent public static void hud(RenderGuiEvent.Post e) { diagnostics(e.getGuiGraphics()); }
    @SubscribeEvent public static void start(RenderFrameEvent.Pre e) { nextFrame(); }
    @SubscribeEvent public static void stage(RenderLevelStageEvent e) {
        if(!accepts(e)) return;
        var stage=e.getStage();
        if(stage==RenderLevelStageEvent.Stage.AFTER_SKY || stage==RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS) {
            begin(e);
            return;
        }
        if(stage!=RenderLevelStageEvent.Stage.AFTER_LEVEL || frame==null || !frame.collecting()) return;
        if(!frame.seal(effects.active() || particles.size()>0,false,trails.active(),false,false) || !claim(e)) {
            VeilBridge.clear();
            frame.release();
            return;
        }
        startDraw();
        try(var gl=new GlScope(true)) {
            prepare(e,gl);
            effects.render(e);
        } finally { finish(); }
    }
    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        var command=literal("prismkinetic").executes(ctx->{
            ctx.getSource().sendSystemMessage(Component.literal("Prism "+tier()+" / "+caps.state()+
                    "  |  diagnostics, beam, clash, dome, fracture, impact, sweep, demo"));
            return 1;
        });
        command.then(literal("diagnostics").executes(ctx->{
            diagnostics=!diagnostics;
            gpu.diagnostics(diagnostics);
            ctx.getSource().sendSystemMessage(Component.literal("Prism diagnostics "+diagnostics));
            return 1;
        }));
        for(String name:new String[]{"beam","clash","dome","fracture","impact","sweep","demo"}) {
            command.then(literal(name).executes(ctx->{
                var player=mc.player;
                if(player==null) return 0;
                Vec3 eye=player.getEyePosition(),look=player.getLookAngle();
                Vec3 up=new Vec3(0,1,0),side=player.getViewVector(1).cross(up).normalize();
                Vec3 center=eye.add(look.scale(5));
                Vec3 ground=player.pick(12,1,false).getLocation();
                switch(name) {
                    case "beam" -> PrismApi.beam(eye.add(side.scale(.7)).add(0,-.38,0),center,0x58eeff);
                    case "clash" -> PrismApi.clash(center.subtract(side.scale(3)),center.add(side.scale(3)));
                    case "dome" -> PrismApi.dome(center,2.6,0x8a6bff);
                    case "fracture" -> PrismApi.fracture(ground,0xff8740);
                    case "impact" -> PrismApi.impact(center,0xff9922);
                    case "sweep" -> effects.preview(center);
                    case "demo" -> {
                        if(!PrismApi.play("prismkinetic:demo","confirmed_hit",ground,up,now())) return 0;
                    }
                }
                return 1;
            }));
        }
        event.getDispatcher().register(command);
    }
}
