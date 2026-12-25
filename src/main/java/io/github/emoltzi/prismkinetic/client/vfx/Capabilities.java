package io.github.emoltzi.prismkinetic.client.vfx;

import static io.github.emoltzi.prismkinetic.client.vfx.FrameBudget.Tier.*;
import io.github.emoltzi.prismkinetic.client.vfx.FrameBudget.Tier;
import java.util.EnumMap;
import java.util.Locale;

/** Only the native pipeline has known projection and composition semantics in v1. */
public final class Capabilities {
    public enum Pack { ABSENT, OFF, ON, UNKNOWN;
        public boolean external() { return this==ON || this==UNKNOWN; }
    }
    public enum State { PROBING, SAFE, VERIFIED, DEGRADED }
    public enum Feature { MATERIAL, DEPTH, BLOOM, DISTORTION, IMPACT, LIGHT, INSTANCES, RIPPLE, STAGE }
    public record Surface(Object context,Object level,int fbo,int color,int depth,int w,int h,Pack pack,Tier request) {}
    public record Failure(long generation,long frame,String reason) {}
    private final EnumMap<Feature,Failure> failures=new EnumMap<>(Feature.class);
    private final long[] healthy=new long[Feature.values().length];
    private Surface surface;
    private long generation, frame;
    private int stable;
    private boolean usable, certified, previouslyNative;
    private State state=State.PROBING;
    public long generation() { return generation; }
    public State state() { return state; }
    public Failure failure(Feature f) { return failures.get(f); }
    public long healthyFrame(Feature f) { return healthy[f.ordinal()]; }
    public void healthy(Feature f) { if(allowed(f)) healthy[f.ordinal()]=frame; }
    public void invalidate() {
        generation++; surface=null; stable=0; usable=certified=previouslyNative=false;
        state=State.PROBING; failures.clear(); java.util.Arrays.fill(healthy,0);
    }
    public boolean begin(Surface next,long id,boolean valid,boolean nativePath) {
        boolean changed=!next.equals(surface);
        if(changed) { invalidate(); surface=next; }
        frame=id; usable=valid && next.w>0 && next.h>0 && next.fbo>0 && next.depth>0;
        if(previouslyNative!=nativePath) stable=0;
        previouslyNative=nativePath;
        stable=usable?Math.min(3,stable+1):0;
        certified=usable && nativePath && !next.pack.external() && next.request!=T0;
        update();
        return changed;
    }
    private void update() {
        state=!usable || stable<3?State.PROBING:!certified?State.SAFE:
            failures.isEmpty()?State.VERIFIED:State.DEGRADED;
    }
    public void restrict() { previouslyNative=certified=false;update(); }
    public boolean world() { return usable; }
    public Tier tier() {
        if(surface==null) return T0;
        return surface.request==T2 && (!certified || failures.containsKey(Feature.LIGHT))?T1:surface.request;
    }
    public boolean allowed(Feature f) {
        if(!certified || stable<3 || failures.containsKey(f)) return false;
        return switch(f) {
            case BLOOM -> allowed(Feature.MATERIAL) && allowed(Feature.DEPTH);
            case DISTORTION,RIPPLE -> allowed(Feature.DEPTH);
            case STAGE -> allowed(Feature.LIGHT) && allowed(Feature.DEPTH);
            case LIGHT -> tier()==T2;
            default -> true;
        };
    }
    public boolean fail(Feature f,String reason) {
        boolean first=failures.putIfAbsent(f,new Failure(generation,frame,reason))==null;
        update(); return first;
    }
    public static Tier classify(String request,boolean safe,boolean mobile,long heapMiB,String platform,boolean veil) {
        String p=platform.toLowerCase(Locale.ROOT);
        if(safe || mobile || heapMiB<=2048 || "safe".equals(request) || p.contains("android") ||
                p.contains("pojav") || p.contains("fcl") || p.contains("gl4es") || p.contains("llvmpipe") ||
                p.contains("softpipe") || p.contains("swiftshader") || p.contains("gdi generic")) return T0;
        return veil && heapMiB>=4096 && ("auto".equals(request) || "flagship".equals(request))?T2:T1;
    }
}
