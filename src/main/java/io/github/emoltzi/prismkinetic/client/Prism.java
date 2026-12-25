package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.client.vfx.*;
import io.github.emoltzi.prismkinetic.client.vfx.FrameBudget.Tier;
import io.github.emoltzi.prismkinetic.client.vfx.Capabilities.Feature;
import io.github.emoltzi.prismkinetic.client.vfx.Capabilities.Pack;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.lwjgl.opengl.GL;

import static org.lwjgl.opengl.GL33C.*;

/** Main-view coordinator. No static references to optional shader or lighting classes. */
final class Prism {
    private Prism() {}
    static final net.minecraft.client.Minecraft mc=net.minecraft.client.Minecraft.getInstance();
    static long now() { return net.minecraft.Util.getMillis(); }
    static final Capabilities caps=new Capabilities();
    static final DualClock clock=new DualClock();
    static final SocketTrails trails=new SocketTrails(clock);
    static final ParticlePool particles=new ParticlePool();
    static final PrismGpu gpu=new PrismGpu(caps);
    static final QualityController quality=new QualityController();
    static final PrismEffects effects=new PrismEffects();
    static PrismOptions options;
    static FramePlan frame;
    private static long serial,lastStart,totalNs;
    private static final FrameTimer timer=new FrameTimer();
    private static long cpuNs;
    private static boolean measuring;
    private static int beforeError;
    static boolean diagnostic() { return diagnostics; }
    static void startDraw() {
        measuring=diagnostic();
        if(measuring) beforeError=glGetError();
        timer.start(serial);
    }
    private static final int[] viewport=new int[4];
    private static String platform;
    private static Object context,level;
    private static Pack pack;
    private static int fbo,depth,color,width,height;
    private static boolean external;
    static boolean diagnostics=Boolean.getBoolean("prismkinetic.prism.diagnostics");
    private static boolean shaderClasses,checked;
    static void reload() {
        clear();
        options=PrismOptions.load(net.neoforged.fml.loading.FMLPaths.CONFIGDIR.get().resolve("prismkinetic-prism.properties"));
        IrisBridge.probe();diagnostics=options.diagnostics();checked=false;platform=null;gpu.diagnostics(diagnostic());
    }
    static void clear() {
        if(frame!=null) frame.release();
        frame=null;quality.clear();clock.clear();trails.clear();particles.clear();effects.clear();
        gpu.close();timer.close();caps.invalidate();VeilBridge.clear();
        PrismMesh.release();
        lastStart=0;context=level=null;
    }
    static void cancel(int actor) {
        trails.cancel(actor);particles.cancel(actor);clock.cancel(actor);
    }
    static long cue() {
        return frame==null || frame.phase()==FramePlan.Phase.RELEASED?now():frame.cue;
    }
    static long pose(int actor) { return clock.pose(actor,cue()); }
    static FrameBudget budget() { return frame==null?null:frame.budget; }
    static Tier tier() { return frame==null?Tier.T0:frame.budget.tier; }
    static boolean lite() { return tier()==Tier.T0; }
    static boolean enabled(Feature f) { return caps.allowed(f) && frame!=null && frame.phase()!=FramePlan.Phase.RELEASED; }
    static boolean nativePath() { return !external && enabled(Feature.MATERIAL); }
    static boolean shadow() { return IrisBridge.shadowPass(); }
    static Tier requested() {
        if(options==null || !GL.getCapabilities().OpenGL33) return Tier.T0;
        if(platform==null) {
            platform=String.join(" ",System.getProperty("os.name",""),System.getProperty("java.vm.name",""),
                    System.getProperty("java.vendor",""),System.getProperty("java.runtime.name",""),
                    String.valueOf(glGetString(GL_VENDOR)),String.valueOf(glGetString(GL_RENDERER)),String.valueOf(glGetString(GL_VERSION)),
                    System.getenv("POJAV_GAME_DIR")!=null?"pojav":"", System.getenv("FCL_HOME")!=null?"fcl":"");
        }
        if(!checked) {
            if(diagnostic()) com.mojang.logging.LogUtils.getLogger().info("PRISM_DEVICE platform={} heapMiB={} GL43={} GL45={}",
                    platform,Runtime.getRuntime().maxMemory()>>20,GL.getCapabilities().OpenGL43,GL.getCapabilities().OpenGL45);
            checked=true;shaderClasses=false;
            if(VeilBridge.INSTALLED) try {
                Class.forName("io.github.emoltzi.prismkinetic.client.VeilDriver",false,Prism.class.getClassLoader());shaderClasses=true;
            } catch(ClassNotFoundException | LinkageError ignored) {}
        }
        return quality.clamp(Capabilities.classify(options.quality(),options.safe(),false,Runtime.getRuntime().maxMemory()>>20,
                platform,options.lights() && shaderClasses && !VeilBridge.failed()));
    }
    static void nextFrame() {
        if(frame!=null) frame.release();
        frame=null;serial++;gpu.resetFrame();external=false;
        long nano=System.nanoTime();
        totalNs=lastStart>0?nano-lastStart:0;
        lastStart=nano;
    }
    static boolean accepts(RenderLevelStageEvent e) {
        return mc.level!=null && mc.player!=null && e.getCamera()==mc.gameRenderer.getMainCamera() && !shadow();
    }
    static boolean begin(RenderLevelStageEvent e) {
        if(frame!=null || !accepts(e)) return false;
        if(options==null) reload();
        var target=mc.getMainRenderTarget();
        var cam=e.getCamera().getPosition();
        long t=now();
        if(context!=null && context!=GL.getCapabilities()) {
            // The old names are invalid in the new context. Do not delete another owner's reused names.
            gpu.abandon();timer.abandon();caps.invalidate();VeilBridge.clear();platform=null;
        }
        if(level!=null && level!=mc.level) {
            clock.clear();particles.clear();effects.clear();
        }
        level=mc.level;
        context=GL.getCapabilities();
        pack=IrisBridge.packState();
        fbo=target.frameBufferId;depth=target.getDepthTextureId();color=target.getColorTextureId();
        width=target.width;height=target.height;
        var request=requested();
        boolean valid=options.enabled() && target.useDepth && width==target.viewWidth && height==target.viewHeight &&
                color>0 && Double.isFinite(cam.x+cam.y+cam.z) && e.getProjectionMatrix().isFinite() && e.getModelViewMatrix().isFinite();
        external=pack.external() || glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=fbo;
        var surface=new Capabilities.Surface(context,mc.level,fbo,color,depth,width,height,pack,request);
        if(caps.begin(surface,serial,valid,!external)) {
            gpu.close();VeilBridge.clear();trails.clear();
        }
        if(!valid || !caps.world()) { VeilBridge.clear();gpu.close();return false; }
        if(external && gpu.handles()>0) gpu.close();
        clock.advance(t);
        frame=new FramePlan(serial,caps.generation(),t,clock.pose(mc.player.getId(),t),
                e.getPartialTick().getGameTimeDeltaPartialTick(false),cam.x,cam.y,cam.z,caps.tier());
        budget().resident(0,0,16L*tier().vertices+65536);
        trails.begin(frame);particles.trim(t,tier());effects.begin(t);
        return true;
    }
    private static void restrict() {
        external=true;caps.restrict();
        if(gpu.handles()>0) gpu.close();
        VeilBridge.clear();
    }
    static boolean claim(RenderLevelStageEvent e) {
        var main=mc.getMainRenderTarget();
        if(frame==null || !accepts(e) || main.frameBufferId!=fbo || main.getColorTextureId()!=color ||
                main.getDepthTextureId()!=depth || main.width!=width || main.height!=height ||
                !e.getProjectionMatrix().isFinite() || !e.getModelViewMatrix().isFinite() ||
                Math.abs(e.getProjectionMatrix().determinant())<1e-10 ||
                e.getCamera().getPosition().distanceToSqr(frame.x,frame.y,frame.z)>.00001) return false;
        glGetIntegerv(GL_VIEWPORT,viewport);
        if(glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING)!=fbo || viewport[0]!=0 || viewport[1]!=0 ||
                viewport[2]!=width || viewport[3]!=height || glGetInteger(GL_SAMPLES)>1 ||
                glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE) return false;
        if(glGetInteger(GL_READ_FRAMEBUFFER_BINDING)!=fbo || IrisBridge.packState()!=pack) restrict();
        return frame.submitOnce(serial,caps.generation());
    }
    static void prepare(RenderLevelStageEvent e,GlScope gl) {
        gpu.prepare(frame,gl,fbo,color,depth,width,height,e.getProjectionMatrix(),e.getModelViewMatrix(),
                options.bloom(),options.distortion() && quality.pressure()<2,quality.pressure()<3);
    }
    static void diagnostics(net.minecraft.client.gui.GuiGraphics graphics) {
        if(!diagnostic() || frame==null || mc.options.hideGui) return;
        var budget=frame.budget;
        String line="Prism "+budget.tier+"  "+caps.state()+" / "+pack+"  #"+frame.generation+
                "   "+budget.draws()+" draws  "+budget.vertices()+" vtx  "+budget.particles()+" particles";
        String memory="FBO "+budget.targets()+"  "+budget.attachments()/1048576+" MiB    lights "+budget.lights()+
                "    CPU "+(cpuNs/1000)+" us    GPU "+(timer.gpu()<0?"n/a":timer.gpu()/1000+" us");
        int y=graphics.guiHeight()-38;
        graphics.drawString(mc.font,line,5,y,0xffa7ecff,true);
        graphics.drawString(mc.font,memory,5,y+10,0xffd6e4ee,true);
        for(Feature feature:Feature.values()) {
            var failure=caps.failure(feature);
            if(failure==null) continue;
            String why=feature+"    "+failure.reason();
            graphics.drawString(mc.font,mc.font.plainSubstrByWidth(why,graphics.guiWidth()-12),5,y-=10,0xffffaa74,true);
        }
    }
    static void finish() {
        if(frame==null) return;
        var b=frame.budget;
        cpuNs=timer.end();
        if(!mc.isPaused() && b.draws()>0) {
            long cpuBudget=b.tier==Tier.T2?2_000_000:1_500_000;
            long gpuBudget=b.tier==Tier.T0?3_000_000:b.tier==Tier.T1?2_500_000:4_000_000;
            long cost=cpuNs;
            if(timer.gpu()>0 && timer.gpu()<1_000_000_000L) cost=Math.max(cost,timer.gpu()*cpuBudget/gpuBudget);
            else if(!timer.supported() && totalNs>0 && totalNs<250_000_000L)
                cost=Math.max(cost,totalNs*cpuBudget/(b.tier==Tier.T0?33_333_334L:16_666_667L));
            quality.sample(frame.cue,cost,cpuBudget);
        }
        frame.release();
        if(measuring) {
            int error=glGetError();
            if(error!=GL_NO_ERROR || beforeError!=GL_NO_ERROR) com.mojang.logging.LogUtils.getLogger().error(
                    "Prism GL error frame={} before={} after={}",serial,beforeError,error);
        }
    }
}
