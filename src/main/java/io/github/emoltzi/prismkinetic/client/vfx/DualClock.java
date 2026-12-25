package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.HashMap;
import java.util.Map;

/** A cue timestamp never pauses. Each actor accumulates the union of its own hitstop intervals. */
public final class DualClock {
    private final Map<Integer,Timeline> actors=new HashMap<>();
    private static final class Timeline {
        private long lost;
        private long[] intervals=new long[8];
        private int n;
        void advance(long time) {
            int first=0;
            while(first<n && intervals[first+1]<=time) {
                lost+=intervals[first+1]-intervals[first];
                first+=2;
            }
            if(first>0) {
                n-=first;
                System.arraycopy(intervals,first,intervals,0,n);
            }
        }
        void hold(long start,long end) {
            int i=0;
            while(i<n && intervals[i+1]<start) i+=2;
            int j=i;
            while(j<n && intervals[j]<=end) {
                start=Math.min(start,intervals[j]); end=Math.max(end,intervals[j+1]); j+=2;
            }
            if(n+2>intervals.length) intervals=java.util.Arrays.copyOf(intervals,n*2);
            System.arraycopy(intervals,j,intervals,i+2,n-j);
            n+=2+i-j; intervals[i]=start; intervals[i+1]=end;
        }
        long sample(long time) {
            long t=time-lost;
            for(int i=0;i<n && intervals[i]<time;i+=2) t-=Math.min(time,intervals[i+1])-intervals[i];
            return t;
        }
    }
    public void hold(int actor,long start,int durationMs) {
        if(actor<0 || durationMs<=0) return;
        actors.computeIfAbsent(actor,k->new Timeline()).hold(start,Math.addExact(start,durationMs));
    }
    public void advance(long cue) { for(var t:actors.values()) t.advance(cue); }
    public long pose(int actor,long cue) {
        Timeline t=actors.get(actor);
        return t==null?cue:t.sample(cue);
    }
    public boolean held(int actor,long cue) {
        Timeline t=actors.get(actor);
        if(t!=null) for(int i=0;i<t.n && t.intervals[i]<=cue;i+=2) if(cue<t.intervals[i+1]) return true;
        return false;
    }
    public void cancel(int actor) { actors.remove(actor); }
    public void clear() { actors.clear(); }
}
