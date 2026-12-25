package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.*;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;
import static org.lwjgl.opengl.GL33C.*;
import static io.github.emoltzi.prismkinetic.client.vfx.Capabilities.Feature.*;
import io.github.emoltzi.prismkinetic.client.vfx.Capabilities.Feature;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Target.*;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Pass.HEAT;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Pass.DOWN;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Pass.REDUCE;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Pass.UP;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Pass.COMBINE;

/** Render-thread owner. The host only lends its main framebuffer and textures for this frame. */
public final class PrismGpu implements AutoCloseable {
    private final Capabilities caps;
    private final TargetPool pool=new TargetPool();
    private final Map<String,Program> programs=new HashMap<>();
    private StreamBuffer mesh,chips;
    private int vao,ubo,main,color,depth,w,h,depthFormat;
    private boolean snapped,probeDone,prepared,far;
    private FramePlan frame;
    private GlScope.Rollback worldView;
    public GlScope.Rollback checkpoint() { return worldView; }
    private int version,impactDivisor;
    private long generation;
    public void diagnostics(boolean value) { GpuLifetime.check=value; }
    public int handles() { return GpuLifetime.names(); }
    public long direct() { return GpuLifetime.bytes(); }
    private static final int UBO_BYTES=224;
    public PrismGpu(Capabilities caps) { this.caps=caps; }
    public boolean ready() { return prepared; }
    public boolean soft() { return prepared && snapped && caps.allowed(Feature.DEPTH); }
    public boolean bloom() { return soft() && caps.allowed(BLOOM) && pool.layout().bloom(); }
    public boolean material() { return prepared && mesh!=null && caps.allowed(MATERIAL); }
    public boolean instances() { return prepared && chips!=null && caps.allowed(INSTANCES); }
    public boolean post() { return prepared && pool.layout()!=null && pool.layout().output(); }
    public boolean heat() { return post() && soft() && caps.allowed(DISTORTION); }
    public boolean impact() { return post() && caps.allowed(IMPACT); }
    public void resetFrame() { prepared=snapped=false;frame=null;worldView=null; }
    private void fail(Feature feature,Throwable ex) {
        if(caps.fail(feature,ex.toString())) com.mojang.logging.LogUtils.getLogger().warn(
                "Prism disabled {} for generation {}",feature,caps.generation(),ex);
    }
    private Program program(String name) {
        return programs.computeIfAbsent(name,n->new Program(n.equals("chip") || n.equals("effect")?n:"screen",n,
                n.equals("chip")?version:330));
    }
    private boolean link(Feature feature,String... names) {
        if(!caps.allowed(feature)) return false;
        try {
            if(names[0].equals(System.getProperty("prismkinetic.prism.injectFailure"))) throw new IllegalStateException("injected "+names[0]);
            for(String name:names) program(name);
            return true;
        } catch(RuntimeException ex) { fail(feature,ex);return false; }
    }
    private int checkDepth() {
        glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,depth);
        int format=glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_INTERNAL_FORMAT);
        if(format==GL_DEPTH_COMPONENT) {
            int bits=glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_DEPTH_SIZE);
            format=switch(bits) {
                case 16 -> GL_DEPTH_COMPONENT16;
                case 24 -> GL_DEPTH_COMPONENT24;
                case 32 -> glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_DEPTH_TYPE)==GL_FLOAT?
                        GL_DEPTH_COMPONENT32F:GL_DEPTH_COMPONENT32;
                default -> format;
            };
        }
        if(format!=GL_DEPTH_COMPONENT24 && format!=GL_DEPTH_COMPONENT32 && format!=GL_DEPTH_COMPONENT32F &&
                format!=GL_DEPTH_COMPONENT16 && format!=GL_DEPTH24_STENCIL8 && format!=GL_DEPTH32F_STENCIL8)
            throw new IllegalStateException("depth format "+format);
        return format;
    }
    private void probe(FrameBudget ledger) {
        if(probeDone) return;
        if(!ledger.submit(3,9,false)) return;
        ledger.resident(1,4*4*12,UBO_BYTES);
        // Only a private 4x4 target is read back, once per generation. Far red must fail after near red.
        int previousPack=glGetInteger(GL_PIXEL_PACK_BUFFER_BINDING);
        int rows=glGetInteger(GL_PACK_ROW_LENGTH),x=glGetInteger(GL_PACK_SKIP_PIXELS),y=glGetInteger(GL_PACK_SKIP_ROWS);
        glBindBuffer(GL_PIXEL_PACK_BUFFER,0);
        glPixelStorei(GL_PACK_ROW_LENGTH,0);glPixelStorei(GL_PACK_SKIP_PIXELS,0);glPixelStorei(GL_PACK_SKIP_ROWS,0);
        try(var scratch=new TargetPool.Surface(4,4,GL_RGBA8,depthFormat);
            var shader=new Program("screen","probe",330)) {
            scratch.bind();glBindVertexArray(vao);shader.use();
            glEnable(GL_DEPTH_TEST);glDepthFunc(GL_ALWAYS);glDepthMask(true);
            for(float d:new float[]{.75f,.25f,.875f}) {
                glUniform1f(shader.location("reference"),d);glDrawArrays(GL_TRIANGLES,0,3);glDepthFunc(GL_LESS);
            }
            float[] pixel=new float[4];
            glReadPixels(1,1,1,1,GL_RGBA,GL_FLOAT,pixel);
            if(Math.abs(pixel[0]-.25f)>.008f) throw new IllegalStateException("depth occlusion probe");
            probeDone=true;
        } finally {
            glBindBuffer(GL_PIXEL_PACK_BUFFER,previousPack);
            glPixelStorei(GL_PACK_ROW_LENGTH,rows);glPixelStorei(GL_PACK_SKIP_PIXELS,x);glPixelStorei(GL_PACK_SKIP_ROWS,y);
        }
    }
    private void constants(Matrix4f projection,Matrix4f view) {
        try(var stack=MemoryStack.stackPush()) {
            var bytes=stack.malloc(UBO_BYTES);
            projection.get(0,bytes);view.get(64,bytes);new Matrix4f(projection).invert().get(128,bytes);
            bytes.position(192).putFloat(w).putFloat(h).putFloat(1f/w).putFloat(1f/h)
                    .putFloat((frame.pose%600000)*.001f).putFloat((frame.cue%600000)*.001f)
                    .putFloat(Math.min(w,h)).putFloat((float)w/h);
            glBindBuffer(GL_UNIFORM_BUFFER,ubo);
            glBufferData(GL_UNIFORM_BUFFER,bytes.flip(),GL_STREAM_DRAW);
            frame.budget.upload(UBO_BYTES);
        }
    }
    public void prepare(FramePlan plan,GlScope origin,int main,int color,int depth,int w,int h,Matrix4f projection,Matrix4f view,
                        boolean allowBloom,boolean allowDistortion,boolean farGlow) {
        resetFrame();frame=plan;generation=plan.generation;this.main=main;this.color=color;this.depth=depth;this.w=w;this.h=h;far=farGlow;
        // The delayed Iris path may have bound a different draw target after the host
        // checkpoint. It must retain its local state until the very end of submission.
        if(!origin.matchesMain(main,w,h)) return;
        worldView=origin.checkpoint();
        if(plan.budget.tier==FrameBudget.Tier.T0 || !GL.getCapabilities().OpenGL33 ||
                caps.state()==Capabilities.State.SAFE || caps.state()==Capabilities.State.PROBING) return;
        try(var state=worldView) {
            GlScope.privatePass();
            if(vao==0) {
                vao=GpuLifetime.array();ubo=GpuLifetime.buffer();
                version=GL.getCapabilities().OpenGL43?430:330;
                impactDivisor=ImpactWindow.divisor(w,h,glGetString(GL_RENDERER));
            }
            if(caps.allowed(Feature.DEPTH) && !probeDone) {
                try { depthFormat=checkDepth();probe(plan.budget); }
                catch(RuntimeException ex) { fail(Feature.DEPTH,ex); }
            }
            if(link(MATERIAL,"effect") && mesh==null) mesh=new StreamBuffer(12288,false);
            if(link(INSTANCES,"chip") && chips==null) chips=new StreamBuffer(96,true);
            if(mesh!=null) mesh.clear();
            if(chips!=null) chips.clear();
            boolean depthOK=probeDone && caps.allowed(Feature.DEPTH);
            boolean hdr=allowBloom && depthOK && link(BLOOM,"down","up","combine");
            boolean heat=allowDistortion && depthOK && link(DISTORTION,"heat");
            boolean impact=link(IMPACT,"impact");
            var layout=RenderGraph.plan(plan.budget.tier,w,h,hdr,depthOK,heat || impact,depthFormat==GL_DEPTH32F_STENCIL8?8:4);
            if(!layout.bloom() && hdr) fail(BLOOM,new IllegalStateException("attachment budget"));
            try { pool.prepare(layout,depthFormat); }
            catch(RuntimeException ex) {
                fail(BLOOM,ex);
                layout=RenderGraph.plan(plan.budget.tier,w,h,false,false,impact);
                pool.prepare(layout,0);
                fail(Feature.DEPTH,ex);
            }
            if(!plan.budget.resident(layout.targets(),layout.bytes(),plan.budget.buffers()+UBO_BYTES+12288L*StreamBuffer.STRIDE+96L*StreamBuffer.INSTANCE))
                throw new IllegalStateException("Prism resource cap");
            constants(projection,view);
            prepared=true;
        } catch(RuntimeException ex) {
            fail(MATERIAL,ex);fail(Feature.DEPTH,ex);fail(IMPACT,ex);fail(INSTANCES,ex);close();
        }
    }
    private void setup() {
        GlScope.privatePass();glBindVertexArray(vao);glBindBufferBase(GL_UNIFORM_BUFFER,0,ubo);
    }
    public void snapshot() {
        if(!prepared || !pool.layout().depth() || !caps.allowed(Feature.DEPTH) || !frame.budget.submit(1,0,false)) return;
        try(var state=worldView) {
            GlScope.privatePass();
            glBindFramebuffer(GL_READ_FRAMEBUFFER,main);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,pool.get(RenderGraph.Target.DEPTH).fbo);
            glBlitFramebuffer(0,0,w,h,0,0,w,h,GL_DEPTH_BUFFER_BIT,GL_NEAREST);
            snapped=true;caps.healthy(Feature.DEPTH);
        } catch(RuntimeException ex) { fail(Feature.DEPTH,ex); }
    }
    private void present() { present(w,h); }
    private void present(int sourceWidth,int sourceHeight) {
        glBindFramebuffer(GL_READ_FRAMEBUFFER,pool.get(RESULT).fbo);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,main);
        glBlitFramebuffer(0,0,sourceWidth,sourceHeight,0,0,w,h,GL_COLOR_BUFFER_BIT,GL_NEAREST);
    }
    private void triangle(RenderGraph.Pass pass) {
        pool.get(pass.output).bind();glDrawArrays(GL_TRIANGLES,0,3);
    }
    public static final class Uniforms {
        private final Program p;
        private Uniforms(Program p) { this.p=p; }
        public void matrix(String name,Matrix4f value) {
            try(var stack=MemoryStack.stackPush()) {
                glUniformMatrix4fv(p.location(name),false,value.get(stack.mallocFloat(16)));
            }
        }
        public void one(String name,float x) { glUniform1f(p.location(name),x); }
        public void pair(String name,float x,float y) { glUniform2f(p.location(name),x,y); }
        public void vector(String name,float x,float y,float z,float w) { glUniform4f(p.location(name),x,y,z,w); }
    }
    public boolean field(boolean stage,java.util.function.Consumer<Uniforms> setup) {
        Feature feature=stage?STAGE:RIPPLE;
        String name=stage?"stage_light":"ripple";
        if(!post() || !soft() || !link(feature,name) || !frame.budget.submit(2,3,false)) return false;
        try(var state=worldView) {
            setup();var p=program(name);p.use();
            p.texture("DiffuseSampler",0,color);p.texture("SceneDepth",1,pool.get(RenderGraph.Target.DEPTH).depth);
            var uniforms=new Uniforms(p);
            uniforms.pair("OutSize",w,h);setup.accept(uniforms);
            triangle(stage?RenderGraph.Pass.STAGE_LIGHT:RenderGraph.Pass.RIPPLE_FIELD);
            present();caps.healthy(feature);return true;
        } catch(RuntimeException ex) { fail(feature,ex);return false; }
    }
    public boolean distort(float x,float y,float radius,float power,float distance) {
        return distort(x,y,radius,power,distance,0,0,0,0);
    }
    public boolean distort(float x,float y,float radius,float power,float distance,
                           float dx,float dy,float width,float dispersion) {
        if(!heat() || radius<=0 || distance<=.03f || !frame.budget.submit(2,3,false)) return false;
        try(var state=worldView) {
            setup();var p=program("heat");p.use();
            p.texture("sceneColor",0,color);p.texture("sceneDepth",1,pool.get(RenderGraph.Target.DEPTH).depth);
            glUniform4f(p.location("lens"),x,y,radius,power);glUniform1f(p.location("focusDepth"),distance);
            glUniform4f(p.location("fault"),dx,dy,width,dispersion);
            triangle(HEAT);present();caps.healthy(DISTORTION);return true;
        } catch(RuntimeException ex) { fail(DISTORTION,ex);return false; }
    }
    public boolean strike(float x,float y,float distance,float phase,boolean negative,int rgb) {
        if(!impact() || !frame.budget.submit(2,3,false)) return false;
        try(var state=worldView) {
            setup();var p=program("impact");p.use();p.texture("sceneColor",0,color);
            p.texture("sceneDepth",1,soft()?pool.get(RenderGraph.Target.DEPTH).depth:0);
            glUniform1f(p.location("hitDepth"),soft()?distance:0);
            glUniform4f(p.location("strike"),x,y,phase,negative?1:0);
            glUniform3f(p.location("pigment"),(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f);
            // Deliberate cel raster. Borrow a sub-rectangle of RESULT after bloom, then snap to whole pixels.
            int sw=Math.max(1,w/impactDivisor),sh=Math.max(1,h/impactDivisor);
            pool.get(RenderGraph.Pass.IMPACT.output).bind();
            glViewport(0,0,sw,sh);glDrawArrays(GL_TRIANGLES,0,3);
            present(sw,sh);caps.healthy(IMPACT);return true;
        } catch(RuntimeException ex) { fail(IMPACT,ex);return false; }
    }
    public boolean reserve(int count) {
        if(!material() || !mesh.room(count)) return false;
        return frame.budget.submit(mesh.count()==0?1:0,count,false);
    }
    public void vertex(double x,double y,double z,double nx,double ny,double nz,int rgb,double alpha,double u,double v,int mode,int second) {
        mesh.vertex((float)(x-frame.x),(float)(y-frame.y),(float)(z-frame.z),(float)nx,(float)ny,(float)nz,
                rgb,(float)alpha,(float)u,(float)v,mode,second);
    }
    public boolean chip(double x,double y,double z,float size,float spin,int rgb,float u0,float v0,float u1,float v1) {
        if(!instances() || !chips.room(1) || !frame.budget.submit(chips.count()==0?1:0,36,false)) return false;
        chips.instance((float)(x-frame.x),(float)(y-frame.y),(float)(z-frame.z),size,spin,rgb,u0,v0,u1,v1);
        return true;
    }
    public void opaque(int atlas) {
        if(!instances() || chips.count()==0) return;
        try(var state=worldView) {
            setup();glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glDepthMask(true);
            Program p=program("chip");p.use();p.texture("blockAtlas",0,atlas);chips.upload(frame.budget);chips.draw();
            caps.healthy(INSTANCES);
        } catch(RuntimeException ex) { fail(INSTANCES,ex); }
    }
    public int vertices() { return material()?mesh.count():0; }
    public int fragments() { return instances()?chips.count():0; }
    public void transparent(boolean replay) {
        if(vertices()==0) return;
        try(var state=worldView) {
            setup();glEnable(GL_DEPTH_TEST);glDepthFunc(GL_LEQUAL);glEnable(GL_BLEND);
            glBlendFuncSeparate(GL_SRC_ALPHA,GL_ONE,GL_ONE,GL_ONE_MINUS_SRC_ALPHA);
            var shader=program("effect");shader.use();
            boolean depth=soft() && !replay;
            shader.texture("sceneDepth",1,depth?pool.get(RenderGraph.Target.DEPTH).depth:0);
            glUniform1i(shader.location("softDepth"),depth?1:0);
            glUniform1i(shader.location("replay"),replay?1:0);
            if(!replay) mesh.upload(frame.budget);
            mesh.draw();caps.healthy(MATERIAL);
        } catch(RuntimeException ex) { fail(MATERIAL,ex); }
    }
    /** Reserve all downstream submissions before replay. An incomplete chain never reaches main. */
    public boolean beginEmission(int draws,int vertices) {
        if(!bloom()) return false;
        int replay=vertices();
        if(vertices+replay==0 || !frame.budget.submit(draws+(replay==0?0:1)+(far?5:3),
                vertices+replay+(far?12:6),false)) return false;
        pool.get(EMISSION).bind();
        glClearBufferfv(GL_COLOR,0,new float[4]);
        return true;
    }
    public void world() { glBindFramebuffer(GL_FRAMEBUFFER,main);glViewport(0,0,w,h); }
    private void blur(String name,RenderGraph.Pass pass,RenderGraph.Target source,float offset) {
        var p=program(name);p.use();p.texture("source",0,pool.get(source).color);
        glUniform1f(p.location("offsetPx"),offset);triangle(pass);
    }
    public boolean combine() {
        try(var state=worldView) {
            setup();
            float radius=Math.clamp(h/900f,.74f,1.75f);
            blur("down",DOWN,EMISSION,.85f*radius);
            if(far) {
                blur("down",REDUCE,NEAR,1.58f*radius);
                blur("up",UP,LOW,1.08f*radius);
            }
            var p=program("combine");p.use();
            p.texture("sceneColor",0,color);p.texture("nearGlow",1,pool.get(NEAR).color);
            p.texture("farGlow",2,pool.get(far?FAR:NEAR).color);glUniform1f(p.location("farGain"),far?1.19f:.57f);
            triangle(COMBINE);present();caps.healthy(BLOOM);return true;
        } catch(RuntimeException ex) { fail(BLOOM,ex);return false; }
    }
    public void abandon() {
        resetFrame();pool.abandon();programs.clear();
        if(mesh!=null) mesh.abandon();if(chips!=null) chips.abandon();
        mesh=chips=null;vao=ubo=depthFormat=0;probeDone=false;GpuLifetime.lostContext();
    }
    @Override public void close() {
        int before=handles();
        resetFrame();pool.close();programs.values().forEach(Program::close);programs.clear();
        if(mesh!=null) mesh.close();if(chips!=null) chips.close();mesh=chips=null;
        if(vao!=0) GpuLifetime.releaseArray(vao);
        if(ubo!=0) GpuLifetime.releaseBuffer(ubo);
        vao=ubo=depthFormat=0;probeDone=false;GpuLifetime.report(generation,before);
    }
}
