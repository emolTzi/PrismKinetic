package io.github.emoltzi.prismkinetic.client;

import io.github.emoltzi.prismkinetic.client.vfx.*;
import io.github.emoltzi.prismkinetic.client.vfx.EffectAsset.Type;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector4f;
import java.util.*;
import static java.lang.Math.*;
import static io.github.emoltzi.prismkinetic.client.Prism.*;

final class PrismEffects {
    private record Cue(Type type,Vec3 at,Vec3 vector,int rgb,double from,double radius,long start,int duration,
                       List<VoxelTrace.Segment> lines) {}
    private final ArrayDeque<Cue> cues=new ArrayDeque<>();
    private final ImpactWindow window=new ImpactWindow();
    private final LightPool lights=new LightPool();
    private DemoFighter fighter;
    private Vec3 hit;
    private int pigment;
    private static final Vec3 UP=new Vec3(0,1,0);

    void clear() { fighter=null;cues.clear();window.reset();lights.clear(); }
    void begin(long time) {
        cues.removeIf(q->time-q.start>=q.duration);
        lights.begin(frame.x,frame.y,frame.z);
        if(fighter!=null && !fighter.update(time)) fighter=null;
    }
    boolean active() { return fighter!=null || !cues.isEmpty() || window.active(cue()); }
    private void offer(Cue q) {
        if(cues.size()>=64) cues.removeFirst();
        cues.addLast(q);
    }
    void add(Type type,Vec3 at,Vec3 vector,int rgb,double radius,int duration) {
        if(!(radius>0 && radius<=48) || !Double.isFinite(at.x+at.y+at.z+vector.x+vector.y+vector.z))
            throw new IllegalArgumentException("effect bounds");
        offer(new Cue(type,at,vector,rgb,0,radius,cue(),duration,List.of()));
    }
    void preview(Vec3 center) {
        try { fighter=new DemoFighter(center.add(0,-1,0)); }
        catch(java.io.IOException | RuntimeException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Unable to load preview rig",ex);
        }
    }
    void impact(Vec3 at,int rgb,int duration) {
        if(options!=null && options.impact() && window.trigger(cue(),duration)) { hit=at;pigment=rgb; }
    }
    void fracture(Vec3 at,int rgb) { chips(at,rgb,cue(),760,tier().rocks,4); }
    private void chips(Vec3 at,int rgb,long seed,int duration,int count,double radius) {
        var contact=PrismTerrain.sample(at,seed,radius,lite());
        if(contact==null) return;
        var p=contact.point();var s=contact.sprite();
        offer(new Cue(Type.CHIP,p,UP,rgb,0,radius,cue(),duration,contact.cracks()));
        particles.burst(tier(),0,seed,cue(),duration,count,0xffffff,p.x,p.y,p.z,0,1,0,
                s.getU0(),s.getV0(),s.getU1(),s.getV1());
    }
    boolean play(EffectAsset asset,String trigger,Vec3 at,Vec3 vector,long seed) {
        boolean played=false;
        for(var t:asset.tracks()) {
            if(!t.on().equals(trigger) || t.type()==Type.RIBBON) continue;
            int count=t.count(tier());
            if(!t.core() && quality.pressure()>0) count/=2;
            switch(t.type()) {
                case SPARK -> particles.burst(tier(),0,t.seed(seed),cue(),t.end(),count,t.color(),
                        at.x,at.y,at.z,vector.x,vector.y,vector.z,0,0,0,0);
                case CHIP -> chips(at,t.color(),t.seed(seed),t.end(),count,3.5);
                case IMPACT -> impact(at,t.color(),t.end());
                default -> offer(new Cue(t.type(),at,vector,t.color(),t.from(),t.radius(),cue(),t.end(),List.of()));
            }
            played=true;
        }
        return played;
    }
    private void draw(PrismMesh mesh,Cue q) {
        double age=(cue()-q.start)/(double)q.duration;
        double fade=min(1,4*(1-age)),ease=1-pow(1-age,3);
        switch(q.type) {
            case BEAM -> {
                mesh.volume(q.at,q.vector,q.radius,q.rgb,.82*fade,1);
                mesh.core(q.at,q.vector,q.radius*.38,.94*fade);
            }
            case DOME -> mesh.volume(q.at,q.at,q.radius*(.06+.94*ease),q.rgb,.8*fade,2);
            case INTERFERENCE -> mesh.volume(q.at,q.at,q.radius*(1+.09*sin(age*52)),q.rgb,fade,3);
            case RING -> mesh.ring(q.at,q.vector,q.from+ease*(q.radius-q.from),q.rgb,fade);
            case POINT_LIGHT -> {
                lights.offer(new LightPool.Intent(q.start^q.at.hashCode(),LightPool.Priority.BURST,
                        q.at.x,q.at.y,q.at.z,q.rgb,(float)fade,(float)q.radius));
                mesh.glow(q.at,.18,q.rgb,fade*.6);
            }
            case CHIP -> {
                for(var s:q.lines) {
                    if(s.start()>ease*q.radius) continue;
                    var offset=new Vec3(s.nx(),s.ny(),s.nz()).scale(.012);
                    var a=new Vec3(s.x(),s.y(),s.z()).add(offset);
                    var b=new Vec3(s.endX(),s.endY(),s.endZ()).add(offset);
                    var edge=b.subtract(a).cross(offset).normalize().scale(.036*s.width());
                    mesh.quad(a.add(edge),a.subtract(edge),b.subtract(edge),b.add(edge),q.rgb,fade,fade);
                }
            }
            default -> {} // Particle and socket queues are consumed separately.
        }
    }
    private Vector4f project(RenderLevelStageEvent e,Vec3 p) {
        return new Vector4f((float)(p.x-frame.x),(float)(p.y-frame.y),(float)(p.z-frame.z),1)
                .mul(e.getModelViewMatrix()).mul(e.getProjectionMatrix());
    }
    void render(RenderLevelStageEvent e) {
        budget().cuesComplete();
        try(var mesh=new PrismMesh(e)) {
            if(fighter!=null) fighter.draw(mesh);
            for(var q:cues) draw(mesh,q);
            trails.visit((trail,time,held)->trail.path.emit(time,trail.tail(),tier(),
                    700/max(.3,e.getCamera().getPosition().distanceTo(new Vec3(trail.x,trail.y,trail.z))),
                    (a,b,u,v,f,g)->mesh.quad(new Vec3(a.x,a.y,a.z),new Vec3(a.tipX(),a.tipY(),a.tipZ()),
                            new Vec3(b.tipX(),b.tipY(),b.tipZ()),new Vec3(b.x,b.y,b.z),trail.color(),f*.81,g*.81)));
            particles.render(cue(),frame.x,frame.y,frame.z,budget(),mesh);
            if(gpu.fragments()>0) gpu.opaque(mc.getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS).getId());
            gpu.snapshot();
            for(var q:cues) if(q.type==Type.CHIP && !lite()) {
                float size=(float)(q.radius*(1-pow(1-(cue()-q.start)/(double)q.duration,3)));
                gpu.field(false,u->u.vector("pulse",(float)(q.at.x-frame.x),(float)(q.at.y-frame.y),
                        (float)(q.at.z-frame.z),size));
                break;
            }
            gpu.transparent(false);
            if(gpu.beginEmission(0,0)) {
                try { gpu.transparent(true);gpu.combine(); } finally { gpu.world(); }
            }
            for(var q:cues) if(q.type==Type.INTERFERENCE) {
                var p=project(e,q.at);
                if(p.w>.1f) gpu.distort(.5f+.5f*p.x/p.w,.5f+.5f*p.y/p.w,.17f,.008f,p.w);
                break;
            }
            if(window.active(cue())) {
                var p=project(e,hit);
                if(p.w>.03f && abs(p.x)<p.w && abs(p.y)<p.w) {
                    if(!gpu.strike(.5f+.5f*p.x/p.w,.5f+.5f*p.y/p.w,p.w,window.phase(cue()),window.first(),pigment)) {
                        for(int i=0;i<24;i++) {
                            var d=new Vec3(cos(i*TAU/24),sin(i*TAU/24),0).yRot(-e.getCamera().getYRot()*(float)PI/180);
                            mesh.line(hit.add(d.scale(.36)),hit.add(d.scale(1.5)),.025,pigment,.95);
                        }
                    }
                    window.presented();
                }
            }
        }
        VeilBridge.submit(lights);
    }
}
