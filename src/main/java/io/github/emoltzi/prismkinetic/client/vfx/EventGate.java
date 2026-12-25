package io.github.emoltzi.prismkinetic.client.vfx;

/** Deduplicate interleaved packet presentations. Stable seeds are independent of unrelated effects. */
public final class EventGate {
    private static final int LIMIT=64;
    private final long[] keys=new long[LIMIT],stamps=new long[LIMIT];
    private final int[] owners=new int[LIMIT];
    private int size,head;
    public void clear() { size=head=0; }
    public void cancel(int actor) {
        for(int i=0;i<size;i++) if(owners[i]==actor) stamps[i]=Long.MIN_VALUE;
    }
    public static long key(long seed,int kind,double x,double y,double z) {
        long h=ParticlePool.mix(seed^((long)kind<<40));
        h=ParticlePool.mix(h^Math.round(128*x));h=ParticlePool.mix(h^Math.round(128*y));
        return ParticlePool.mix(h^Math.round(128*z));
    }
    public boolean accept(int actor,long key,long time) {
        for(int i=0;i<size;i++) {
            if(stamps[i]!=Long.MIN_VALUE && keys[i]==key && owners[i]==actor && time-stamps[i]<65) return false;
        }
        owners[head]=actor;keys[head]=key;stamps[head]=time;
        size=Math.min(size+1,LIMIT);head=(head+1)&(LIMIT-1);return true;
    }
}
