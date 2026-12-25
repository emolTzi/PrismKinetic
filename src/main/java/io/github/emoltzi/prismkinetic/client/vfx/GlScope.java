package io.github.emoltzi.prismkinetic.client.vfx;

import static org.lwjgl.opengl.GL33C.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.GlStateManager;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryStack;

/** A reusable main-view checkpoint. The host and private passes share an explicit return
 * state, including Mojang's cache. Capturing driver state is expensive even on a fast GPU. */
public final class GlScope implements AutoCloseable {
    private final int read=glGetInteger(GL_READ_FRAMEBUFFER_BINDING),draw=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING),
            program=glGetInteger(GL_CURRENT_PROGRAM),vao=glGetInteger(GL_VERTEX_ARRAY_BINDING),
            array=glGetInteger(GL_ARRAY_BUFFER_BINDING),uniform=glGetInteger(GL_UNIFORM_BUFFER_BINDING),
            indexed=glGetIntegeri(GL_UNIFORM_BUFFER_BINDING,0),active=glGetInteger(GL_ACTIVE_TEXTURE),
            depthFunc=glGetInteger(GL_DEPTH_FUNC),face=glGetInteger(GL_CULL_FACE_MODE),
            src=glGetInteger(GL_BLEND_SRC_RGB),dst=glGetInteger(GL_BLEND_DST_RGB),
            srcA=glGetInteger(GL_BLEND_SRC_ALPHA),dstA=glGetInteger(GL_BLEND_DST_ALPHA),
            equation=glGetInteger(GL_BLEND_EQUATION_RGB),equationA=glGetInteger(GL_BLEND_EQUATION_ALPHA);
    private final long start=glGetInteger64i(GL_UNIFORM_BUFFER_START,0),length=glGetInteger64i(GL_UNIFORM_BUFFER_SIZE,0);
    private final boolean depth=glIsEnabled(GL_DEPTH_TEST),write=glGetBoolean(GL_DEPTH_WRITEMASK),
            blend=glIsEnabled(GL_BLEND),cull=glIsEnabled(GL_CULL_FACE),scissor=glIsEnabled(GL_SCISSOR_TEST),
            stencil=glIsEnabled(GL_STENCIL_TEST),srgb=glIsEnabled(GL_FRAMEBUFFER_SRGB);
    private final boolean r,g,b,a,host;
    private final boolean samplers=org.lwjgl.opengl.GL.getCapabilities().OpenGL33;
    private final int[] viewport=new int[4],box=new int[4],tex=new int[4],sampler=new int[4],bindings=new int[4];
    private final float[] color;
    private final net.minecraft.client.renderer.ShaderInstance shader;
    public GlScope(boolean host) {
        this.host=host;
        shader=host?RenderSystem.getShader():null;
        color=host?RenderSystem.getShaderColor().clone():null;
        glGetIntegerv(GL_VIEWPORT,viewport);glGetIntegerv(GL_SCISSOR_BOX,box);
        try(var stack=MemoryStack.stackPush()) {
            ByteBuffer mask=stack.malloc(4);
            glGetBooleanv(GL_COLOR_WRITEMASK,mask);
            r=mask.get(0)!=0;g=mask.get(1)!=0;b=mask.get(2)!=0;a=mask.get(3)!=0;
        }
        for(int i=0;i<tex.length;i++) {
            glActiveTexture(GL_TEXTURE0+i);
            tex[i]=glGetInteger(GL_TEXTURE_BINDING_2D);if(samplers) sampler[i]=glGetInteger(GL_SAMPLER_BINDING);
            if(host) bindings[i]=RenderSystem.getShaderTexture(i);
        }
        glActiveTexture(active);
    }
    public boolean matchesMain(int target,int w,int h) {
        return host && read==target && draw==target && viewport[0]==0 && viewport[1]==0 &&
                viewport[2]==w && viewport[3]==h;
    }
    /** Each private pass returns to the same verified world view. A pass cannot restore an
     * intermediate FBO or inherit its predecessor's color, textures or depth policy. */
    @FunctionalInterface public interface Rollback extends AutoCloseable {
        @Override void close();
    }
    private final Rollback restore=this::close;
    public Rollback checkpoint() { return restore; }
    public static void privatePass() {
        glDisable(GL_SCISSOR_TEST);glDisable(GL_STENCIL_TEST);glDisable(GL_FRAMEBUFFER_SRGB);
        glColorMask(true,true,true,true);
        glDisable(GL_DEPTH_TEST);glDepthMask(false);glDisable(GL_BLEND);glDisable(GL_CULL_FACE);
        glBlendEquation(GL_FUNC_ADD);glActiveTexture(GL_TEXTURE0);
        for(int i=0;i<4;i++) glBindSampler(i,0);
    }
    private static void flag(int key,boolean enabled) { if(enabled) glEnable(key);else glDisable(key); }
    /** Enabled only in diagnostic launches. Read the actual driver state after the outer scope unwinds. */
    public String discrepancy() {
        var q=new GlScope(host);
        if(draw!=q.draw || read!=q.read) return "framebuffer";
        if(program!=q.program || vao!=q.vao || array!=q.array) return "program/VAO/VBO";
        if(uniform!=q.uniform || indexed!=q.indexed || start!=q.start || length!=q.length) return "uniform range";
        if(!java.util.Arrays.equals(viewport,q.viewport) || !java.util.Arrays.equals(box,q.box)) return "viewport/scissor";
        if(active!=q.active || !java.util.Arrays.equals(tex,q.tex) || !java.util.Arrays.equals(sampler,q.sampler)) return "textures/samplers";
        if(depth!=q.depth || write!=q.write || depthFunc!=q.depthFunc || cull!=q.cull || face!=q.face ||
                scissor!=q.scissor || stencil!=q.stencil || srgb!=q.srgb) return "raster/depth";
        if(r!=q.r || g!=q.g || b!=q.b || a!=q.a) return "mask";
        if(blend!=q.blend || src!=q.src || dst!=q.dst || srcA!=q.srcA || dstA!=q.dstA ||
                equation!=q.equation || equationA!=q.equationA) return "blend";
        if(host && (shader!=q.shader || !java.util.Arrays.equals(color,q.color) ||
                !java.util.Arrays.equals(bindings,q.bindings))) return "RenderSystem cache";
        return null;
    }
    @Override public void close() {
        if(host) {
            if(depth) RenderSystem.enableDepthTest();else RenderSystem.disableDepthTest();
            if(blend) RenderSystem.enableBlend();else RenderSystem.disableBlend();
            if(cull) RenderSystem.enableCull();else RenderSystem.disableCull();
            RenderSystem.depthFunc(depthFunc);RenderSystem.depthMask(write);RenderSystem.colorMask(r,g,b,a);
            RenderSystem.blendFuncSeparate(src,dst,srcA,dstA);
            RenderSystem.setShader(()->shader);
            RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
            RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
        }
        glBindFramebuffer(GL_READ_FRAMEBUFFER,read);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);
        glViewport(viewport[0],viewport[1],viewport[2],viewport[3]);glScissor(box[0],box[1],box[2],box[3]);
        glColorMask(r,g,b,a);glDepthMask(write);glDepthFunc(depthFunc);glCullFace(face);
        glBlendFuncSeparate(src,dst,srcA,dstA);glBlendEquationSeparate(equation,equationA);
        flag(GL_DEPTH_TEST,depth);flag(GL_BLEND,blend);flag(GL_CULL_FACE,cull);flag(GL_SCISSOR_TEST,scissor);
        flag(GL_STENCIL_TEST,stencil);flag(GL_FRAMEBUFFER_SRGB,srgb);
        glUseProgram(program);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,array);
        if(indexed!=0 && length>0) glBindBufferRange(GL_UNIFORM_BUFFER,0,indexed,start,length);
        else glBindBufferBase(GL_UNIFORM_BUFFER,0,indexed);
        glBindBuffer(GL_UNIFORM_BUFFER,uniform);
        for(int i=0;i<tex.length;i++) {
            if(host) {
                RenderSystem.setShaderTexture(i,bindings[i]);RenderSystem.activeTexture(GL_TEXTURE0+i);
                glActiveTexture(GL_TEXTURE0+i);GlStateManager._bindTexture(tex[i]);
            }
            glActiveTexture(GL_TEXTURE0+i);glBindTexture(GL_TEXTURE_2D,tex[i]);if(samplers) glBindSampler(i,sampler[i]);
        }
        if(host) RenderSystem.activeTexture(active);
        glActiveTexture(active);
    }
}
