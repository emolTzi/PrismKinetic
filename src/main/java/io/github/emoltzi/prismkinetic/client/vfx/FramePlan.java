package io.github.emoltzi.prismkinetic.client.vfx;

/** Render-thread main-view lease. Sealing ends socket publication, even if submission throws. */
public final class FramePlan {
    public enum Phase { COLLECT, SEALED, SUBMITTED, RELEASED }
    public final long id, generation, cue, pose;
    public final double x,y,z;
    public final float partial;
    public final FrameBudget budget;
    private Phase phase=Phase.COLLECT;
    public static final int WORLD=1,DUEL=2,SOCKETS=4,LIGHTS=8,OPTICS=16;
    private int work;
    public int work() { return work; }

    public FramePlan(long id,long generation,long cue,long pose,float partial,double x,double y,double z,FrameBudget.Tier tier) {
        if(!Double.isFinite(x+y+z) || !Float.isFinite(partial)) throw new IllegalArgumentException("camera");
        this.id=id; this.generation=generation; this.cue=cue; this.pose=pose; this.partial=partial;
        this.x=x; this.y=y; this.z=z; budget=new FrameBudget(tier);
    }
    public Phase phase() { return phase; }
    public boolean collecting() { return phase==Phase.COLLECT; }
    public boolean seal(boolean effects,boolean duel,boolean sockets,boolean lights,boolean optics) {
        if(!collecting()) return false;
        phase=Phase.SEALED;
        work=(effects?WORLD:0)|(duel?DUEL:0)|(sockets?SOCKETS:0)|(lights?LIGHTS:0)|(optics?OPTICS:0);
        return work!=0;
    }
    public boolean submitOnce(long frame,long currentGeneration) {
        if(phase!=Phase.SEALED || work==0 || frame!=id || currentGeneration!=generation) return false;
        phase=Phase.SUBMITTED;
        return true;
    }
    public void release() { phase=Phase.RELEASED; }
}
