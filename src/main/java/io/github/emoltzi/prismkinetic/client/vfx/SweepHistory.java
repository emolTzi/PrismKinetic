package io.github.emoltzi.prismkinetic.client.vfx;

import static java.lang.Math.*;

/** Centripetal root spline plus shortest-arc direction. Scratch samples are valid for one call only. */
public final class SweepHistory {
    public static final class Sample {
        public double x,y,z,dx,dy,dz,length,time;
        public double tipX() { return x+dx*length; }
        public double tipY() { return y+dy*length; }
        public double tipZ() { return z+dz*length; }
        public double dot(Sample p) { return dx*p.dx+dy*p.dy+dz*p.dz; }
        public double distance(Sample p) { return norm(x-p.x,y-p.y,z-p.z); }
        public double arc(Sample p) { return max(distance(p),norm(tipX()-p.tipX(),tipY()-p.tipY(),tipZ()-p.tipZ())); }
        private void copy(Sample p) {
            x=p.x;y=p.y;z=p.z;dx=p.dx;dy=p.dy;dz=p.dz;length=p.length;time=p.time;
        }
    }
    @FunctionalInterface public interface Sink {
        void segment(Sample a,Sample b,double u0,double u1,double alpha0,double alpha1);
    }
    private final Sample[] ring=new Sample[16];
    private final Sample incoming=new Sample(), midpoint=new Sample(),prev=new Sample(),next=new Sample();
    private int head,size;
    private double actorX,actorY,actorZ;
    private long lastFrame=Long.MIN_VALUE;
    public SweepHistory() { for(int i=0;i<ring.length;i++) ring[i]=new Sample(); }
    public int size() { return size; }
    public void clear() { head=size=0; lastFrame=Long.MIN_VALUE; }
    private static double norm(double x,double y,double z) { return sqrt(x*x+y*y+z*z); }
    private Sample at(int i) { return ring[(head+i)&15]; }
    public boolean expired(long time,int tail) { return size==0 || time-at(size-1).time>=tail; }
    public boolean add(long frame,long time,boolean held,boolean lite,
                       double cx,double cy,double cz,double x,double y,double z,double tx,double ty,double tz) {
        if(held || frame<=lastFrame || !Double.isFinite(cx+cy+cz+x+y+z+tx+ty+tz)) return false;
        double length=norm(tx-x,ty-y,tz-z);
        if(length<1e-5 || length>12) return false;
        Sample p=incoming;
        p.x=x;p.y=y;p.z=z;p.length=length;p.time=time;
        p.dx=(tx-x)/length;p.dy=(ty-y)/length;p.dz=(tz-z)/length;
        if(size>0) {
            Sample last=at(size-1);
            double gap=time-last.time, travel=norm(cx-actorX,cy-actorY,cz-actorZ);
            double local=norm(x-cx-last.x+actorX,y-cy-last.y+actorY,z-cz-last.z+actorZ);
            if(gap>120 || gap<0 || travel>2+.085*gap || local>max(2.4,2.5*length) || last.dot(p)<-.997)
                clear();
            else if(gap==0 || last.arc(p)<.0002) return false;
        }
        lastFrame=frame; actorX=cx;actorY=cy;actorZ=cz;
        // Keep a moving head between fixed anchors. Otherwise at 500 Hz the last sixteen
        // samples span only 30 ms and a 130 ms afterimage collapses into the weapon.
        if(size>=2 && at(size-1).time-at(size-2).time<(lite?27:12)) {
            at(size-1).copy(p);
            return true;
        }
        while(size>=(lite?8:16)) { head=(head+1)&15; size--; }
        at(size++).copy(p); return true;
    }
    // Hermite form of nonuniform Catmull-Rom. One-sided endpoint tangents never extrapolate the blade.
    private static double axis(double a,double b,double c,double d,double h,double j,double k,double t) {
        double chord=c-b;
        if(j<1e-5) return b+t*chord;
        double left=h<1e-5?chord:((b-a)/h-(c-a)/(h+j))*j+chord;
        double right=k<1e-5?chord:((d-c)/k-(d-b)/(k+j))*j+chord;
        return b+t*chord+t*(1-t)*((1-t)*(left-chord)-t*(right-chord));
    }
    private void interpolate(int i,double t,Sample p) {
        Sample a=at(max(0,i-1)), b=at(i), c=at(i+1), d=at(min(size-1,i+2));
        double h=sqrt(a.distance(b)),j=sqrt(b.distance(c)),k=sqrt(c.distance(d));
        p.x=axis(a.x,b.x,c.x,d.x,h,j,k,t);
        p.y=axis(a.y,b.y,c.y,d.y,h,j,k,t);
        p.z=axis(a.z,b.z,c.z,d.z,h,j,k,t);
        double projection=(p.x-b.x)*(c.x-b.x)+(p.y-b.y)*(c.y-b.y)+(p.z-b.z)*(c.z-b.z);
        if(projection<0 || projection>j*j*j*j || p.distance(b)+p.distance(c)>1.35*j*j+1e-6) {
            p.x=b.x+t*(c.x-b.x); p.y=b.y+t*(c.y-b.y); p.z=b.z+t*(c.z-b.z);
        }
        double angle=acos(clamp(b.dot(c),-1,1));
        double u=angle<.001?1-t:sin((1-t)*angle)/sin(angle);
        double v=angle<.001?t:sin(t*angle)/sin(angle);
        double x=b.dx*u+c.dx*v,y=b.dy*u+c.dy*v,z=b.dz*u+c.dz*v;
        double len=norm(x,y,z);
        p.dx=x/len;p.dy=y/len;p.dz=z/len;
        p.length=b.length+t*(c.length-b.length);p.time=b.time+t*(c.time-b.time);
    }
    public int emit(long time,int tail,FrameBudget.Tier tier,double pixelsPerBlock,Sink sink) {
        if(size<2 || tail<=0 || expired(time,tail)) return 0;
        boolean lite=tier==FrameBudget.Tier.T0;
        int limit=lite?16:tier==FrameBudget.Tier.T1?32:48;
        double scale=clamp(pixelsPerBlock,1,1200),u=0;
        int count=0;
        // Traverse newest first so a budget edge never truncates the leading edge.
        prev.copy(at(size-1));
        for(int i=size-2;i>=0 && count<limit;i--) {
            Sample a=at(i),b=at(i+1);
            interpolate(i,.5,midpoint);
            double err=norm(midpoint.tipX()-(a.tipX()+b.tipX())*.5,
                    midpoint.tipY()-(a.tipY()+b.tipY())*.5,midpoint.tipZ()-(a.tipZ()+b.tipZ())*.5);
            double angle=acos(clamp(a.dot(b),-1,1));
            int n=(int)clamp(ceil(max(angle/toRadians(lite?15:10),
                    max(scale*a.arc(b)/(lite?24:18),sqrt(err*scale/(lite?2:1.2))))),1,4);
            for(int s=1;s<=n && count<limit;s++) {
                double t=max(1.-(double)s/n,(time-tail-a.time)/(b.time-a.time));
                if(t>=1) return count;
                interpolate(i,t,next);
                double arc=prev.arc(next);
                if(arc>1e-6 && Double.isFinite(arc)) {
                    sink.segment(prev,next,u,u+arc,clamp(1-(time-prev.time)/tail,0,1),clamp(1-(time-next.time)/tail,0,1));
                    count++; u+=arc;
                }
                prev.copy(next);
                if(next.time<=time-tail+.00001) return count;
            }
        }
        return count;
    }
}
