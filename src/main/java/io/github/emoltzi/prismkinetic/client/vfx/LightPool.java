package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.Arrays;

/** Rank world events by class then projected influence. Stable IDs get 20% hysteresis within class. */
public final class LightPool {
    public enum Priority { AMBIENT, BURST, CLASH, LOCAL_HIT }
    public record Intent(long id,Priority priority,double x,double y,double z,int color,float energy,float radius) {
        private double distance(double a,double b,double c) {
            double dx=x-a,dy=y-b,dz=z-c;
            return dx*dx+dy*dy+dz*dz;
        }
    }
    private final Intent[] selected=new Intent[5];
    private final double[] scores=new double[5];
    private final long[] last=new long[5];
    private int size,previous;
    private double x,y,z;
    public void clear() { Arrays.fill(selected,null); size=previous=0; }
    public void begin(double x,double y,double z) {
        previous=size;
        for(int i=0;i<size;i++) last[i]=selected[i].id;
        this.x=x;this.y=y;this.z=z;size=0;
    }
    public int size() { return size; }
    public Intent get(int index) {
        if(index<0 || index>=size) throw new IndexOutOfBoundsException();
        return selected[index];
    }
    public void offer(Intent p) {
        double d=p.distance(x,y,z);
        if(!(d<72*72 && p.energy>.003 && p.radius>0 && p.radius<=48 && Float.isFinite(p.energy))) return;
        double score=p.radius*p.radius*p.energy/(4+d);
        for(int i=0;i<previous;i++) if(last[i]==p.id) { score*=1.2;break; }
        int index=size;
        for(int i=0;i<size;i++) {
            Intent old=selected[i];
            if(old.id==p.id || old.priority==p.priority && old.color==p.color && old.distance(p.x,p.y,p.z)<1.44) {
                if(scores[i]>=score) return;
                index=i;break;
            }
        }
        if(index==selected.length) {
            index=0;
            for(int i=1;i<size;i++) if(better(selected[index],scores[index],i)) index=i;
            if(!better(p,score,index)) return;
        } else if(index==size) size++;
        selected[index]=p; scores[index]=score;
    }
    private boolean better(Intent p,double score,int index) {
        Intent q=selected[index];
        return p.priority!=q.priority?p.priority.ordinal()>q.priority.ordinal():score>scores[index];
    }
}
