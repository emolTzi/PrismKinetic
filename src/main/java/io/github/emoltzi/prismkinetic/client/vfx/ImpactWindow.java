package io.github.emoltzi.prismkinetic.client.vfx;

/** Cue-clock gesture. Count shown frames, never manufacture a delayed flash after a slow frame. */
public final class ImpactWindow {
    /** Only the brief posterized pass changes its internal grid. The world, text, depth
     * snapshot and every other effect retain their native resolution and tier. */
    public static int divisor(int w,int h,String renderer) {
        if(w<=0 || h<=0) throw new IllegalArgumentException("impact target");
        String gpu=renderer==null?"":renderer.toLowerCase(java.util.Locale.ROOT);
        // The measured Intel mobile controller needs a smaller grid. Do not apply the
        // integrated profile to Intel discrete cards or unknown external drivers.
        int cap=gpu.contains("intel") && gpu.contains("mobile graphics controller")?160:420;
        return 1+(Math.max(w,h)-1)/cap;
    }
    private long start=Long.MIN_VALUE/2;
    private int frames,duration;
    public void reset() { start=Long.MIN_VALUE/2;frames=duration=0; }
    public boolean trigger(long cue,int requestedMs) {
        if(cue-start<250) return false;
        start=cue;frames=0;duration=Math.clamp(requestedMs,33,66);
        return true;
    }
    public boolean active(long cue) { return frames<3 && cue>=start && cue-start<duration; }
    public boolean first() { return frames==0; }
    public float phase(long cue) { return duration==0?1:Math.clamp((float)(cue-start)/duration,0f,1f); }
    public void presented() { if(frames<3) frames++; }
}
