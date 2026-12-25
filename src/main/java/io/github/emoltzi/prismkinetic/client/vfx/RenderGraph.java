package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.*;

/** Lifetimes are ordered, so every full-size post node can borrow one color destination.
 * No node is allowed to read its own attachment, including the shared depth of EMISSION. */
public final class RenderGraph {
    private RenderGraph() {}
    public enum Target { WORLD, EMISSION, NEAR, LOW, FAR, RESULT, DEPTH }
    public enum Pass {
        SNAPSHOT(Target.DEPTH,Target.WORLD),
        STAGE_LIGHT(Target.RESULT,Target.WORLD,Target.DEPTH),
        RIPPLE_FIELD(Target.RESULT,Target.WORLD,Target.DEPTH),
        HEAT(Target.RESULT,Target.WORLD,Target.DEPTH),
        EMIT(Target.EMISSION),
        DOWN(Target.NEAR,Target.EMISSION),
        REDUCE(Target.LOW,Target.NEAR),
        UP(Target.FAR,Target.LOW),
        COMBINE(Target.RESULT,Target.WORLD,Target.NEAR,Target.FAR),
        IMPACT(Target.RESULT,Target.WORLD),
        PRESENT(Target.WORLD,Target.RESULT);
        public final Target output;
        private final Set<Target> inputs;
        Pass(Target output,Target... inputs) {
            this.output=output;this.inputs=Set.of(inputs);
            if(this.inputs.contains(output) || output==Target.EMISSION && this.inputs.contains(Target.DEPTH))
                throw new IllegalArgumentException("feedback");
        }
        public boolean reads(Target t) { return inputs.contains(t); }
    }
    public record Layout(int w,int h,int divisor,boolean depth,boolean output,int targets,long bytes) {
        public boolean bloom() { return divisor>0; }
        public int width(int factor) { return Math.max(1,w/factor); }
        public int height(int factor) { return Math.max(1,h/factor); }
    }
    public static Layout plan(FrameBudget.Tier tier,int w,int h,boolean bloom,boolean depth,boolean output) {
        return plan(tier,w,h,bloom,depth,output,4);
    }
    public static Layout plan(FrameBudget.Tier tier,int w,int h,boolean bloom,boolean depth,boolean output,int depthBytes) {
        if(depthBytes!=4 && depthBytes!=8) throw new IllegalArgumentException("depth format cost");
        if(tier.targets==0 || w<1 || h<1 || w>32768 || h>32768) return new Layout(0,0,0,false,false,0,0);
        long pixels=(long)w*h;
        if(bloom && tier.targets>=5) {
            for(int scale:new int[]{2,4}) {
                long near=(long)Math.max(1,w/scale)*Math.max(1,h/scale);
                long low=(long)Math.max(1,w/(scale*2))*Math.max(1,h/(scale*2));
                // Full RGBA16F emission + depth, two reduced RGBA16F surfaces, one low and shared RGBA8 result.
                long bytes=(12+depthBytes)*pixels+8*(2*near+low);
                if(bytes<=tier.attachments) return new Layout(w,h,scale,true,true,5,bytes);
            }
        }
        if(4*pixels>tier.attachments) output=false;
        if(depthBytes*pixels>tier.attachments) depth=false;
        if((4+depthBytes)*pixels>tier.attachments && depth) output=false;
        int n=(depth?1:0)+(output?1:0);
        return new Layout(w,h,0,depth,output,n,((depth?depthBytes:0)+(output?4:0))*pixels);
    }
}
