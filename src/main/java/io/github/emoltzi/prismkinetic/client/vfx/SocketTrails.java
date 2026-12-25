package io.github.emoltzi.prismkinetic.client.vfx;

import java.util.UUID;

/** Bounded cache. Each independently moving actor gets a distinct history even with a shared model. */
public final class SocketTrails implements BoneSocketSink {
    private static final int LIMIT=48;
    private final Trail[] trails=new Trail[LIMIT];
    private final DualClock clock;
    private FramePlan plan;
    public static final class Trail {
        public final SweepHistory path=new SweepHistory();
        private UUID actor;
        private String model,pair;
        private long action,visibleTime=Long.MIN_VALUE;
        private boolean held;
        private void advance(DualClock clock,long cue) {
            held=clock.held(entity,cue);
            if(!held || visibleTime==Long.MIN_VALUE) visibleTime=clock.pose(entity,cue);
        }
        private int entity,color,tail;
        public double x,y,z;
        public int color() { return color; }
        public int tail() { return tail; }
        public int entity() { return entity; }
        private void clear() { actor=null;path.clear();visibleTime=Long.MIN_VALUE;held=false; }
    }
    public SocketTrails(DualClock clock) {
        this.clock=clock;
        for(int i=0;i<LIMIT;i++) trails[i]=new Trail();
    }
    public void clear() { for(var trail:trails) trail.clear();plan=null; }
    public void cancel(int entity) { for(var trail:trails) if(trail.entity==entity) trail.clear(); }
    public void begin(FramePlan next) {
        if(plan!=null && next.generation!=plan.generation) clear();
        plan=next;
        for(var t:trails) if(t.actor!=null) {
            t.advance(clock,next.cue);
            if(t.path.expired(t.visibleTime,t.tail)) t.clear();
        }
    }
    public boolean active() { for(var t:trails) if(t.actor!=null && t.path.size()>1) return true; return false; }
    public interface Visitor { void draw(Trail trail,long time,boolean held); }
    public void visit(Visitor visitor) {
        for(var t:trails) if(t.actor!=null && t.path.size()>1)
            visitor.draw(t,t.visibleTime,t.held);
    }
    @Override public void publish(UUID actor,int entity,String model,long action,String pair,
            double x,double y,double z,double rx,double ry,double rz,double tx,double ty,double tz,int color,int tail) {
        if(plan==null || !plan.collecting() || clock.held(entity,plan.cue)) return;
        Trail slot=null;
        for(var t:trails) {
            if(t.actor==null) { if(slot==null) slot=t;continue; }
            if(actor.equals(t.actor) && pair.equals(t.pair)) { slot=t;break; }
        }
        if(slot==null) return;
        if(slot.actor!=null && (slot.action!=action || !model.equals(slot.model) || slot.entity!=entity)) slot.clear();
        if(!slot.path.add(plan.id,clock.pose(entity,plan.cue),false,plan.budget.tier==FrameBudget.Tier.T0,
                x,y,z,rx,ry,rz,tx,ty,tz)) return;
        slot.actor=actor;slot.entity=entity;slot.model=model;slot.action=action;slot.pair=pair;
        slot.x=x;slot.y=y;slot.z=z;slot.color=color;slot.tail=tail;
        slot.advance(clock,plan.cue);
    }
}
