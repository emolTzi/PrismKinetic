package io.github.emoltzi.prismkinetic.client.vfx;

import static org.lwjgl.opengl.GL33C.*;
import static io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.Target.*;
import io.github.emoltzi.prismkinetic.client.vfx.RenderGraph.*;
import java.util.EnumMap;

/** Own only textures and framebuffer names created here. Release before resize, including partial allocations. */
final class TargetPool implements AutoCloseable {
    static final class Surface implements AutoCloseable {
        final int fbo,w,h;
        int color,depth;
        Surface(int w,int h,int format,int depthFormat) {
            this.w=w; this.h=h; fbo=GpuLifetime.framebuffer();
            try {
                glBindFramebuffer(GL_FRAMEBUFFER,fbo);
                if(format!=0) {
                    color=texture(format,false);
                    glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,color,0);
                } else { glDrawBuffer(GL_NONE);glReadBuffer(GL_NONE); }
                if(depthFormat!=0) {
                    depth=texture(depthFormat,true);
                    glFramebufferTexture2D(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_TEXTURE_2D,depth,0);
                }
                if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE)
                    throw new IllegalStateException("incomplete Prism target");
            } catch(RuntimeException ex) { close();throw ex; }
        }
        private int texture(int format,boolean depth) {
            int id=GpuLifetime.texture();
            int unpack=glGetInteger(GL_PIXEL_UNPACK_BUFFER_BINDING);
            if(unpack!=0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER,0);
            try {
                glBindTexture(GL_TEXTURE_2D,id);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,depth?GL_NEAREST:GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,depth?GL_NEAREST:GL_LINEAR);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                boolean packed=format==GL_DEPTH24_STENCIL8 || format==GL_DEPTH32F_STENCIL8;
                glTexImage2D(GL_TEXTURE_2D,0,format,w,h,0,packed?GL_DEPTH_STENCIL:depth?GL_DEPTH_COMPONENT:GL_RGBA,
                        format==GL_DEPTH32F_STENCIL8?GL_FLOAT_32_UNSIGNED_INT_24_8_REV:packed?GL_UNSIGNED_INT_24_8:depth?GL_FLOAT:format==GL_RGBA16F?GL_HALF_FLOAT:GL_UNSIGNED_BYTE,0L);
                if(glGetTexLevelParameteri(GL_TEXTURE_2D,0,GL_TEXTURE_INTERNAL_FORMAT)!=format)
                    throw new IllegalStateException("target format "+format);
                return id;
            } catch(RuntimeException ex) { GpuLifetime.releaseTexture(id);throw ex; }
            finally { if(unpack!=0) glBindBuffer(GL_PIXEL_UNPACK_BUFFER,unpack); }
        }
        void bind() { glBindFramebuffer(GL_FRAMEBUFFER,fbo);glViewport(0,0,w,h); }
        @Override public void close() {
            if(depth!=0) GpuLifetime.releaseTexture(depth);
            if(color!=0) GpuLifetime.releaseTexture(color);
            GpuLifetime.releaseFramebuffer(fbo);
        }
    }
    private final EnumMap<Target,Surface> active=new EnumMap<>(Target.class);
    private Layout layout;
    private int format;
    Surface get(Target target) { return active.get(target==DEPTH?EMISSION:target); }
    Layout layout() { return layout; }
    void prepare(Layout request,int depthFormat) {
        if(request.equals(layout) && depthFormat==format) return;
        close();
        try {
            int w=request.w(),h=request.h(),d=request.divisor();
            if(request.depth()) active.put(EMISSION,new Surface(w,h,d>0?GL_RGBA16F:0,depthFormat));
            if(request.output()) active.put(RESULT,new Surface(w,h,GL_RGBA8,0));
            if(d>0) {
                active.put(NEAR,new Surface(request.width(d),request.height(d),GL_RGBA16F,0));
                active.put(LOW,new Surface(request.width(2*d),request.height(2*d),GL_RGBA16F,0));
                active.put(FAR,new Surface(request.width(d),request.height(d),GL_RGBA16F,0));
            }
            if(active.size()!=request.targets()) throw new IllegalStateException("target count");
            layout=request;format=depthFormat;
        } catch(RuntimeException ex) { close();throw ex; }
    }
    void abandon() { active.clear();layout=null; }
    @Override public void close() { active.values().forEach(Surface::close);active.clear();layout=null; }
}
