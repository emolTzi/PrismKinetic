package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.Arrays;

/** Non-blocking frame-time fallback. Never calls glFinish. Decoration degrades before resolution. */
public final class QualityController {
    private final long[] nanos=new long[1024];
    private long start=-1,coolSince=-1;
    private int n,over,pressure;
    public void clear() { start=coolSince=-1;n=over=pressure=0; }
    public int pressure() { return pressure; }
    public FrameBudget.Tier clamp(FrameBudget.Tier requested) {
        if(pressure>=6) return FrameBudget.Tier.T0;
        if(pressure>=5 && requested==FrameBudget.Tier.T2) return FrameBudget.Tier.T1;
        return requested;
    }
    public void sample(long cue,long cost,long target) {
        if(cost<=0 || target<=0) return;
        if(start<0 || cue<start || cue-start>4000) { start=cue;coolSince=-1;n=over=0; }
        if(cost>0 && n<nanos.length) nanos[n++]=cost;
        if(cue-start<2000 || n==0) return;
        Arrays.sort(nanos,0,n);
        long p95=nanos[(n*95-1)/100];
        if(p95>target) {
            coolSince=-1;
            if(++over>=3) { pressure=Math.min(6,pressure+1);over=0; }
        } else {
            over=0;
            if(p95>=target*.7) coolSince=-1;
            else if(coolSince<0) coolSince=start;
            else if(cue-coolSince>=30000) { pressure=Math.max(0,pressure-1);coolSince=cue; }
        }
        n=0;start=cue;
    }
}
