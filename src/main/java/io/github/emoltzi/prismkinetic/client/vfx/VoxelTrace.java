package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.*;
import static java.lang.Math.*;

/** Grid traversal subdivides again at every collision-box edge (including half slabs and stairs).
 * A missing column ends a branch. No height interpolation across air or solid corners. */
public final class VoxelTrace {
    public record Box(double x0,double y0,double z0,double x1,double y1,double z1) {
        public boolean contains(double x,double z) { return x>=x0 && x<x1 && z>=z0 && z<z1; }
    }
    public interface Grid { List<Box> boxes(int x,int z); }
    public record Segment(double x,double y,double z,double endX,double endY,double endZ,double nx,double ny,double nz,double start,double end,double width) {}
    private VoxelTrace() {}
    private static final double EPS=.000001;
    public static double floor(Grid grid,double x,double y,double z) {
        double best=Double.NEGATIVE_INFINITY;
        for(var box:grid.boxes((int)Math.floor(x),(int)Math.floor(z))) {
            if(box.contains(x,z) && box.y1<=y+.25 && box.y1>=y-2.35) best=max(best,box.y1);
        }
        if(Double.isFinite(best)) for(var box:grid.boxes((int)Math.floor(x),(int)Math.floor(z))) {
            if(box.contains(x,z) && box.y0<=best+EPS && box.y1>best+EPS) return Double.NEGATIVE_INFINITY;
        }
        return best;
    }
    private static double step(double at,double direction,double plane,double end) {
        if(abs(direction)<EPS) return end;
        double distance=(plane-at)/direction;
        return distance>EPS?min(end,distance):end;
    }
    public static void trace(Grid grid,double x,double y,double z,double angle,double reach,List<Segment> output) {
        walk(grid,x,y,z,angle,reach,output,0,0,1,false);
    }
    /** Turn before crossing a boundary, then intersect every new direction with the grid again.
     * One short, independently clipped branch shares the parent's propagation time. */
    public static void fracture(Grid grid,double x,double y,double z,double angle,double reach,long seed,
                                boolean fork,List<Segment> output) {
        int start=output.size();
        walk(grid,x,y,z,angle,reach,output,seed,0,1,true);
        if(!fork) return;
        double at=reach*(.23+.26*ParticlePool.random(seed+31));
        for(int i=start;i<output.size();i++) {
            Segment s=output.get(i);
            if(s.ny==0 || s.end<at || s.end-s.start<.13) continue;
            double fraction=clamp((at-s.start)/(s.end-s.start),.15,.85);
            double dist=s.start+fraction*(s.end-s.start);
            double turn=atan2(s.endZ-s.z,s.endX-s.x)+(ParticlePool.random(seed+17)>.5?1:-1)*
                    (.61+.5*ParticlePool.random(seed+7));
            walk(grid,s.x+fraction*(s.endX-s.x),s.y,s.z+fraction*(s.endZ-s.z),turn,
                    (reach-dist)*.61,output,ParticlePool.mix(seed),dist,.54,true);
            return;
        }
    }
    private static void walk(Grid grid,double x,double y,double z,double angle,double reach,List<Segment> output,
                             long seed,double offset,double width,boolean jagged) {
        if(!Double.isFinite(x+y+z+angle+reach) || reach<=0) return;
        double dx=cos(angle),dz=sin(angle),distance=0,nx=0,nz=0;
        double turn=jagged?.21+.33*ParticlePool.random(seed):Double.POSITIVE_INFINITY;
        for(int i=0;i<64 && distance<reach-EPS;i++) {
            double qx=x+dx*EPS,qz=z+dz*EPS;
            int cx=(int)Math.floor(qx),cz=(int)Math.floor(qz);
            List<Box> column=grid.boxes(cx,cz);
            double sx=step(x,dx,cx+(dx>0?1:0),reach-distance);
            double sz=step(z,dz,cz+(dz>0?1:0),reach-distance);
            double top=Double.NEGATIVE_INFINITY;
            for(var b:column) {
                sx=step(x,dx,b.x0,step(x,dx,b.x1,sx));
                sz=step(z,dz,b.z0,step(z,dz,b.z1,sz));
                if(b.contains(qx,qz) && b.y1>=y-1.001 && b.y1<=y+.001) top=max(top,b.y1);
            }
            // The solid wall can span more than one block. Never jump to an overhang.
            double ceiling=y;
            for(int layer=0;layer<4;layer++) {
                double before=ceiling;
                for(var b:column) if(b.contains(qx,qz) && b.y0<=ceiling+EPS && b.y1>ceiling) ceiling=b.y1;
                if(before==ceiling) break;
            }
            if(ceiling>y+EPS) top=ceiling;
            if(!Double.isFinite(top)) return;
            if(abs(top-y)>EPS) {
                if(i==0) return;
                double rise=copySign(min(abs(top-y),min(1.65,reach-distance)),top-y);
                // Descend only while the side of the previous cell is solid. A suspended slab
                // or stair with a gap below it must not paint a vertical stroke through air.
                boolean stop=false;
                if(rise<0) {
                    double ax=x-dx*EPS,az=z-dz*EPS,bottom=y;
                    var side=grid.boxes((int)Math.floor(ax),(int)Math.floor(az));
                    for(int layer=0;layer<4;layer++) {
                        double before=bottom;
                        for(var b:side) if(b.contains(ax,az) && b.y1>=bottom-EPS && b.y0<bottom) bottom=b.y0;
                        if(before==bottom) break;
                    }
                    if(bottom>=y-EPS) return;
                    if(y+rise<bottom-EPS) { rise=bottom-y;stop=true; }
                }
                double sign=rise>0?1:-1;
                output.add(new Segment(x,y,z,x,y+rise,z,nx*sign,0,nz*sign,offset+distance,offset+distance+abs(rise),width));
                distance+=abs(rise);
                if(stop || abs(rise-(top-y))>EPS || distance>=reach-EPS) return;
                y=top;
            }
            double length=min(turn,min(min(sx,sz),reach-distance));
            if(length<=EPS) return;
            double endX=x+dx*length,endZ=z+dz*length;
            output.add(new Segment(x,y,z,endX,y,endZ,0,1,0,offset+distance,offset+distance+length,width));
            x=endX;z=endZ;distance+=length;
            nx=sx<=sz?-signum(dx):0;nz=sx<=sz?0:-signum(dz);
            turn-=length;
            if(turn<=EPS) {
                double a=angle+(ParticlePool.random(seed+2L*i+1)-.5)*1.13;
                dx=cos(a);dz=sin(a);
                turn=.24+.38*ParticlePool.random(seed+2L*i+2);
            }
        }
    }
}
