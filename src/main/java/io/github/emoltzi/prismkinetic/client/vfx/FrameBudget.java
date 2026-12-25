package io.github.emoltzi.prismkinetic.client.vfx;

/** One ledger for the entire main view, including legacy emitters, blits and replay. */
public final class FrameBudget {
    public static final long MIB = 1L << 20;
    public enum Tier {
        T0(10,16384,128,12,0,0,8,0,.75),
        T1(32,98304,512,48,6,64,32,0,2),
        T2(48,196608,1024,96,8,128,64,5,3);
        public final int draws, vertices, particles, rocks, targets, lights;
        public final long attachments, buffers;
        public final double screens;
        Tier(int d,int v,int p,int r,int f,int a,int b,int l,double s) {
            draws=d; vertices=v; particles=p; rocks=r; targets=f;
            attachments=a*MIB; buffers=b*MIB; lights=l; screens=s;
        }
    }
    public final Tier tier;
    private int draws, vertices, particles, rocks, lights, occluded, targets, dropped;
    private long attachments, buffers, uploaded;
    private double screens;
    private boolean protectedCues=true;

    public FrameBudget(Tier tier) { this.tier=tier; }
    public int draws() { return draws; }
    public int vertices() { return vertices; }
    public int particles() { return particles; }
    public int rocks() { return rocks; }
    public int lights() { return lights; }
    public int targets() { return targets; }
    public long attachments() { return attachments; }
    public long buffers() { return buffers; }
    public long uploaded() { return uploaded; }
    public int dropped() { return dropped; }
    public double screens() { return screens; }
    public void cuesComplete() { protectedCues=false; }
    public int freeVertices(boolean cue) {
        return Math.max(0,tier.vertices-vertices-(protectedCues&&!cue?tier.vertices/4:0));
    }
    public boolean fits(int d,int v,boolean cue) {
        return d>=0 && v>=0 && d<=tier.draws-draws-(protectedCues&&!cue?2:0) && v<=freeVertices(cue);
    }
    public boolean submit(int d,int v,boolean cue) {
        if(!fits(d,v,cue)) { dropped++; return false; }
        draws+=d; vertices+=v; return true;
    }
    public boolean decoration(double area) {
        if(!(area>=0 && area<=tier.screens-screens)) { dropped++; return false; }
        screens+=area; return true;
    }
    public boolean particle(boolean rock) {
        if(particles>=tier.particles || rock && rocks>=tier.rocks) return false;
        particles++; if(rock) rocks++; return true;
    }
    public boolean light(boolean shadow) {
        if(lights>=tier.lights || shadow && occluded!=0) return false;
        lights++; if(shadow) occluded++; return true;
    }
    /** Report peak resident resources, not a sum over sequential users of the same storage. */
    public boolean resident(int count,long targetBytes,long otherBytes) {
        if(count<0 || count>tier.targets || targetBytes<0 || targetBytes>tier.attachments ||
                otherBytes<0 || otherBytes>tier.buffers) return false;
        targets=Math.max(targets,count); attachments=Math.max(attachments,targetBytes);
        buffers=Math.max(buffers,otherBytes); return true;
    }
    public void upload(long bytes) {
        if(bytes<0) throw new IllegalArgumentException("upload");
        uploaded=Math.addExact(uploaded,bytes);
    }
}
