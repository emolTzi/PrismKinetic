package io.github.emoltzi.prismkinetic.client;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import static java.lang.Math.*;
import io.github.emoltzi.prismkinetic.client.vfx.*;
import static io.github.emoltzi.prismkinetic.client.Prism.*;

/** One host color batch for safe geometry. Native volumes expand each quad into two triangles. */
final class PrismMesh implements VolumeMesh.Sink, ParticlePool.Sink, AutoCloseable {
    private static final class Layers extends RenderType {
        private Layers() { super("prismkinetic",DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,256,false,false,()->{},()->{}); }
        static RenderType ink(boolean solid) {
            return create(solid?"prismkinetic_armor":"prismkinetic_ink",DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS,262144,false,false,CompositeState.builder()
                .setShaderState(POSITION_COLOR_SHADER).setWriteMaskState(solid?COLOR_DEPTH_WRITE:COLOR_WRITE)
                .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                .setCullState(NO_CULL).createCompositeState(false));
        }
    }
    private static final RenderType COLOR=Layers.ink(false);
    private static final VolumeMesh volumes=new VolumeMesh();
    private static final int[] INDEX={0,1,2,0,2,3};
    private final float[] quad=new float[32];
    private static ByteBufferBuilder bytes;
    private static MultiBufferSource.BufferSource batch;
    private final Matrix4f matrix,projectionView;
    private final ProjectedArea area=new ProjectedArea();
    private final org.joml.Vector4f projected=new org.joml.Vector4f();
    private final Vec3 eye,right,up;
    private VertexConsumer out;
    private int cursor,rgb,mode;
    private double alpha;
    private boolean nativeVolume;

    PrismMesh(RenderLevelStageEvent e) {
        matrix=e.getPoseStack().last().pose();
        projectionView=new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix());
        eye=e.getCamera().getPosition();
        right=new Vec3(e.getCamera().getLeftVector()).scale(-1);
        up=new Vec3(e.getCamera().getUpVector());
    }
    @Override public void close() {
        if(out!=null) batch.endBatch(COLOR);
    }
    static void release() {
        if(bytes!=null) bytes.close();
        bytes=null;batch=null;
    }
    private boolean room(int count) {
        if(!budget().submit(out==null?1:0,count,true)) return false;
        if(bytes==null) {
            bytes=new ByteBufferBuilder(65536);
            batch=MultiBufferSource.immediate(bytes);
        }
        if(out==null) out=batch.getBuffer(COLOR);
        return true;
    }
    private void point(Vec3 p,int color,double opacity) {
        out.addVertex(matrix,(float)(p.x-eye.x),(float)(p.y-eye.y),(float)(p.z-eye.z))
                .setColor((color&0xffffff)|((int)clamp(255*opacity,0,255)<<24));
    }
    void quad(Vec3 a,Vec3 b,Vec3 c,Vec3 d,int color,double start,double end) {
        if(!room(4)) return;
        point(a,color,start);point(b,color,start);point(c,color,end);point(d,color,end);
    }
    void line(Vec3 a,Vec3 b,double width,int color,double opacity) {
        var n=b.subtract(a).cross(a.subtract(eye)).normalize().scale(width);
        quad(a.add(n),a.subtract(n),b.subtract(n),b.add(n),color,opacity,opacity);
    }
    void ring(Vec3 center,Vec3 axis,double radius,int color,double fade) {
        var n=axis.normalize();
        var x=n.cross(abs(n.y)>.95?new Vec3(1,0,0):new Vec3(0,1,0)).normalize();
        var y=n.cross(x);
        int count=lite()?24:56;
        Vec3 previous=center.add(x.scale(radius));
        for(int i=1;i<=count;i++){
            double t=TAU*i/count;
            Vec3 p=center.add(x.scale(cos(t)*radius)).add(y.scale(sin(t)*radius));
            line(previous,p,.028+.024*fade,color,fade);
            previous=p;
        }
    }
    private void bound(Vec3 p,double r) {
        for(int i=0;i<8;i++) {
            projected.set((float)(p.x-eye.x+((i&1)==0?-r:r)),(float)(p.y-eye.y+((i&2)==0?-r:r)),
                    (float)(p.z-eye.z+((i&4)==0?-r:r)),1).mul(projectionView);
            area.corner(projected.x,projected.y,projected.w);
        }
    }
    void core(Vec3 a,Vec3 b,double radius,double fade) {
        area.reset();
        bound(a,radius);bound(b,radius);
        if(area.charge(budget())) volume(a,b,radius,0xffffff,fade,1);
    }
    void volume(Vec3 a,Vec3 b,double radius,int color,double fade,int material) {
        boolean sphere=material!=1;
        if(!sphere && a.distanceToSqr(b)<1e-8) return;
        int n=lite()?16:VolumeMesh.slices(700*radius/max(.1,a.distanceTo(eye)),sphere?36:48);
        int faces=VolumeMesh.faces(n,sphere);
        nativeVolume=gpu.reserve(6*faces);
        if(!nativeVolume && !room(4*faces)) return;
        cursor=0;rgb=color;mode=material;alpha=fade;
        volumes.emit(this,a.x-eye.x,a.y-eye.y,a.z-eye.z,b.x-a.x,b.y-a.y,b.z-a.z,radius,n,sphere);
    }
    @Override public void energy(float x,float y,float z,float nx,float ny,float nz,float u,float v) {
        if(!nativeVolume) {
            double facing=abs(nx*x+ny*y+nz*z)/max(.001,sqrt(x*x+y*y+z*z));
            int opacity=(int)clamp(255*alpha*(.08+.55*pow(1-facing,2)),0,255);
            out.addVertex(matrix,x,y,z).setColor((rgb&0xffffff)|(opacity<<24));
            return;
        }
        quad[cursor++]=x;quad[cursor++]=y;quad[cursor++]=z;
        quad[cursor++]=nx;quad[cursor++]=ny;quad[cursor++]=nz;
        quad[cursor++]=u;quad[cursor++]=v;
        if(cursor<32) return;
        cursor=0;
        for(int index:INDEX) {
            int i=index*8;
            gpu.vertex(eye.x+quad[i],eye.y+quad[i+1],eye.z+quad[i+2],quad[i+3],quad[i+4],quad[i+5],
                    rgb,alpha,quad[i+6],quad[i+7],mode,0xffffff);
        }
    }
    void glow(Vec3 center,double radius,int color,double opacity) {
        var x=right.scale(radius);var y=up.scale(radius);
        quad(center.add(y),center.add(x),center.subtract(y),center.subtract(x),color,opacity,opacity);
    }
    @Override public void spark(double x,double y,double z,float vx,float vy,float vz,float size,int color,float opacity) {
        Vec3 p=new Vec3(x,y,z);
        line(p,p.add(-vx*.026,-vy*.026,-vz*.026),size,color,opacity);
    }
    @Override public void fragment(double x,double y,double z,float size,float angle,int color,float u,float v,float s,float t) {
        if(!gpu.chip(x,y,z,size,angle,color,u,v,s,t)) glow(new Vec3(x,y,z),size,color,.94);
    }
}
