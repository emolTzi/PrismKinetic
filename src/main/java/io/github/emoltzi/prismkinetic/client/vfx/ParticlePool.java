package io.github.emoltzi.prismkinetic.client.vfx;

import static java.lang.Math.*;

/** Fixed SoA. Motion is evaluated from birth time so tick/render ratios cannot change trajectories. */
public final class ParticlePool {
    public static final int CAPACITY=1024;
    private final double[] x=new double[CAPACITY],y=new double[CAPACITY],z=new double[CAPACITY];
    private final float[] vx=new float[CAPACITY],vy=new float[CAPACITY],vz=new float[CAPACITY],
            radius=new float[CAPACITY],u0=new float[CAPACITY],v0=new float[CAPACITY],
            u1=new float[CAPACITY],v1=new float[CAPACITY],phase=new float[CAPACITY],distance=new float[CAPACITY];
    private final int[] owner=new int[CAPACITY],color=new int[CAPACITY],life=new int[CAPACITY],
            live=new int[CAPACITY],order=new int[CAPACITY],free=new int[CAPACITY];
    private final long[] born=new long[CAPACITY];
    private int size,rocks,sorted;
    public ParticlePool() { clear(); }
    public void clear() {
        size=rocks=sorted=0;
        for(int i=0;i<CAPACITY;i++) free[i]=i;
    }
    public int size() { return size; }
    public int rocks() { return rocks; }
    public static long mix(long x) {
        x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
        x=(x^(x>>>27))*0x94d049bb133111ebL;
        return x^(x>>>31);
    }
    public static double random(long seed) { return (mix(seed)>>>11)*0x1.0p-53; }
    public int burst(FrameBudget.Tier tier,int actor,long seed,long time,int duration,int count,int rgb,
                     double px,double py,double pz,double nx,double ny,double nz,
                     float left,float top,float right,float bottom) {
        boolean rock=right>left && bottom>top;
        if(duration<=0 || duration>10000 || count<1 ||
                !Double.isFinite(px+py+pz+nx+ny+nz+left+top+right+bottom)) return 0;
        int before=size;
        double len=sqrt(nx*nx+ny*ny+nz*nz);
        if(len<1e-5) { nx=0;ny=1;nz=0; } else { nx/=len;ny/=len;nz/=len; }
        for(int j=0;j<count && size<tier.particles && (!rock || rocks<tier.rocks);j++) {
            int i=live[size]=free[size];size++;
            long k=mix(seed+j*0x9e3779b97f4a7c15L);
            double angle=random(k)*2*PI, up=random(k+1)*2-1, horizontal=sqrt(1-up*up);
            double speed=(rock?2.6:6.7)*(.53+random(k+2));
            x[i]=px; y[i]=py; z[i]=pz;
            vx[i]=(float)((horizontal*cos(angle)+.57*nx)*speed);
            vy[i]=(float)((up*.68+.54*ny)*speed+(rock?4.1:.9));
            vz[i]=(float)((horizontal*sin(angle)+.57*nz)*speed);
            phase[i]=(float)(random(k+3)*2*PI);
            radius[i]=(float)((rock?.084:.031)*(.52+random(k+4)));
            color[i]=rgb;owner[i]=actor;born[i]=time;life[i]=max(1,(int)(duration*(.62+.38*random(k+5))));
            u0[i]=left;v0[i]=top;u1[i]=right;v1[i]=bottom;
            if(rock) rocks++;
        }
        return size-before;
    }
    private boolean rock(int i) { return u1[i]>u0[i] && v1[i]>v0[i]; }
    private void remove(int index) {
        int i=live[index];
        if(rock(i)) rocks--;
        live[index]=live[--size];free[size]=i;
    }
    public void cancel(int actor) { for(int j=size-1;j>=0;j--) if(owner[live[j]]==actor) remove(j); }
    public void trim(long cue,FrameBudget.Tier tier) {
        for(int j=size-1;j>=0;j--) {
            int i=live[j];
            if(cue-born[i]>=life[i] || rock(i) && rocks>tier.rocks) remove(j);
        }
        while(size>tier.particles) remove(size-1);
    }
    public interface Sink {
        void fragment(double x,double y,double z,float size,float spin,int rgb,float u0,float v0,float u1,float v1);
        void spark(double x,double y,double z,float vx,float vy,float vz,float radius,int rgb,float alpha);
    }
    /** 32 depth buckets, far to near. No boxing, per-particle objects or comparator allocation. */
    private final int[] buckets=new int[32],bucket=new int[CAPACITY];
    public void render(long cue,double cx,double cy,double cz,FrameBudget ledger,Sink sink) {
        trim(cue,ledger.tier);
        java.util.Arrays.fill(buckets,0);
        sorted=0;
        for(int j=0;j<size;j++) {
            int i=live[j];
            bucket[i]=-1;
            if(!ledger.particle(rock(i)) || cue<born[i]) continue;
            float t=(cue-born[i])*.001f;
            double a=x[i]+vx[i]*t,b=y[i]+vy[i]*t-(rock(i)?10:4)*t*t,c=z[i]+vz[i]*t;
            double dx=a-cx,dy=b-cy,dz=c-cz;
            distance[i]=(float)sqrt(dx*dx+dy*dy+dz*dz);
            if(rock(i)) {
                float s=radius[i]*(float)sqrt(1-(double)(cue-born[i])/life[i]);
                if(distance[i]>.35f) sink.fragment(a,b,c,s,phase[i]+t*9,color[i],u0[i],v0[i],u1[i],v1[i]);
            } else {
                bucket[i]=min(31,(int)(distance[i]*1.5f));
                buckets[bucket[i]]++;
            }
        }
        for(int i=31;i>=0;i--) { sorted+=buckets[i]; buckets[i]=sorted; }
        for(int j=0;j<size;j++) {
            int i=live[j];
            if(!rock(i) && cue>=born[i] && bucket[i]>=0) order[--buckets[bucket[i]]]=i;
        }
        for(int j=0;j<sorted;j++) {
            int i=order[j];float t=(cue-born[i])*.001f;
            float alpha=1-(float)(cue-born[i])/life[i];
            sink.spark(x[i]+vx[i]*t,y[i]+vy[i]*t-4*t*t,z[i]+vz[i]*t,vx[i],vy[i]-8*t,vz[i],
                    radius[i],color[i],alpha);
        }
    }
}
