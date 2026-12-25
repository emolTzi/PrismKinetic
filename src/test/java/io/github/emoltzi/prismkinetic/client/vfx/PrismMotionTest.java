package io.github.emoltzi.prismkinetic.client.vfx;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.emoltzi.prismkinetic.client.geo.BedrockGeoLoader;
import java.io.StringReader;
import java.util.*;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import static io.github.emoltzi.prismkinetic.client.vfx.FrameBudget.Tier.*;
import static org.junit.jupiter.api.Assertions.*;

class PrismMotionTest {
    @Test void locatorOnlyLeafSurvivesNegativeScalingAndHalfTurn() {
        var rig=BedrockGeoLoader.parse(new StringReader("""
                {"minecraft:geometry":[{"description":{"texture_width":16,"texture_height":16},
                "bones":[{"name":"root","pivot":[0,24,0]},
                {"name":"hand","parent":"root","pivot":[-8,16,0]},
                {"name":"tip","parent":"hand","pivot":[-8,8,4]}]}]}
                """)).bake();
        var stack=new PoseStack();
        stack.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));stack.scale(-2,-2,2);
        assertNotNull(rig.bone("tip"));
        assertFalse(rig.socket(stack,"/root/tip"));
        assertTrue(rig.socket(stack,"/root/hand/tip"));
        var point=stack.last().pose().transformPosition(new Vector3f());
        assertEquals(1,point.x,1e-5);assertEquals(-2,point.y,1e-5);assertEquals(-.5,point.z,1e-5);
    }
    private static boolean add(SweepHistory h,int id,long time,double x,double angle,boolean lite) {
        return h.add(id,time,false,lite,x,0,0,x,0,0,x+Math.cos(angle),Math.sin(angle),0);
    }
    @Test void sampledAt20To120FpsPreservesBladeLengthAndNewEndpoint() {
        for(int fps:new int[]{20,30,60,120}) for(var tier:FrameBudget.Tier.values()) {
            SweepHistory path=new SweepHistory();
            for(int i=0;i<=fps;i++) assertTrue(add(path,i,Math.round(i*1000./fps),i*2./fps,i*8./fps,tier==T0));
            assertTrue(path.size()<=(tier==T0?8:16));
            double[] previous={0};int[] n={0};
            int count=path.emit(1000,140,tier,720,(a,b,u,v,fa,fb)->{
                if(n[0]++==0) { assertEquals(2,a.x,1e-6);assertEquals(1,fa,1e-6); }
                assertEquals(1,a.length,1e-7);assertEquals(1,b.length,1e-7);
                assertEquals(1,a.dot(a),1e-7);assertEquals(1,b.dot(b),1e-7);
                assertTrue(u>=previous[0] && v>u && fa>=fb && fb>=0);
                previous[0]=v;
            });
            assertEquals(n[0],count);assertTrue(count>=1 && count<=16*(tier.ordinal()+1));
        }
    }
    @Test void highRefreshKeepsTheLiveTipAndTheWholeTimeWindow() {
        for(int fps:new int[]{120,240,500,1000}) for(var tier:FrameBudget.Tier.values()) {
            var path=new SweepHistory();
            for(int i=0;i<=fps;i++) assertTrue(add(path,i,Math.round(i*1000./fps),i*1.5/fps,i*1.3/fps,tier==T0));
            double[] bounds={-1,0};
            path.emit(1000,160,tier,100,(a,b,u,v,fa,fb)->{
                if(bounds[0]<0) bounds[0]=a.time;
                bounds[1]=b.time;
            });
            assertEquals(1000,bounds[0]);
            assertEquals(840,bounds[1],.001,tier+" at "+fps);
            assertTrue(path.size()<=(tier==T0?8:16));
        }
    }
    @Test void pureRotationDuplicateReverseGapAndTeleport() {
        var path=new SweepHistory();
        assertTrue(add(path,1,0,0,0,false));
        assertFalse(add(path,1,1,1,1,false));assertFalse(add(path,2,5,0,0,false));
        assertTrue(add(path,3,50,0,Math.PI/2,false));
        assertEquals(4,path.emit(50,130,T1,600,(a,b,u,v,l,r)->assertTrue(a.dot(b)>0)));
        assertTrue(add(path,4,100,0,-Math.PI/2,false));assertEquals(1,path.size());
        add(path,5,140,3,0,false);assertEquals(2,path.size());
        add(path,6,280,3.1,.1,false);assertEquals(1,path.size());
        add(path,7,296,45,.5,false);assertEquals(1,path.size());
        assertFalse(add(path,8,300,Double.NaN,1,false));
        assertFalse(path.add(9,310,false,false,0,0,0,0,0,0,0,0,0));
    }
    @Test void sameSkinEntitiesHoldIndependentlyAndClearAcrossWorlds() {
        var clock=new DualClock();var trails=new SocketTrails(clock);
        UUID[] actors={UUID.randomUUID(),UUID.randomUUID()};
        for(int frame=1;frame<=3;frame++) {
            if(frame==3) clock.hold(0,100,120);
            trails.begin(new FramePlan(frame,1,frame*50,0,0,0,0,0,T1));
            for(int i=0;i<2;i++) {
                double x=i*8+frame*.2;
                trails.publish(actors[i],i,"stag",11,"blade",x,0,0,x,0,0,x,1,0,0xffffff,130);
            }
        }
        int[] sizes=new int[2];
        trails.visit((trail,time,held)->{
            sizes[trail.entity()]=trail.path.size();
            assertEquals(trail.entity()==0,held);
            assertEquals(held?100:150,time);
        });
        assertArrayEquals(new int[]{2,3},sizes);
        trails.cancel(1);assertTrue(trails.active());
        trails.begin(new FramePlan(4,2,200,0,0,0,0,0,T1));assertFalse(trails.active());
    }
    @Test void stopBetweenFramesPreservesLastDrawnGeometryAndIntensity() {
        var clock=new DualClock();var trails=new SocketTrails(clock);var uuid=UUID.randomUUID();
        double[] width=new double[3],arc=new double[3],age=new double[3];
        for(int i=0;i<4;i++) {
            int j=i-1;
            if(i==2) clock.hold(13,92,104);
            long cue=new long[]{17,67,117,167}[i];
            clock.advance(cue);trails.begin(new FramePlan(i,1,cue,0,0,0,0,0,T1));
            double x=i*.4;
            trails.publish(uuid,13,"stag",7,"tip",x,0,0,x,0,0,x,1,0,0xabcdef,130);
            if(i>0) trails.visit((tr,time,held)->{
                assertEquals(2,tr.path.size());assertEquals(67,time);
                tr.path.emit(time,tr.tail(),T1,480,(a,b,u,v,fa,fb)->{
                    width[j]+=fa+fb;arc[j]+=v-u;age[j]+=a.time-b.time;
                });
            });
        }
        assertTrue(width[0]>0 && arc[0]>0 && age[0]>0);
        for(int i=1;i<3;i++) {
            assertEquals(width[0],width[i]);assertEquals(arc[0],arc[i]);assertEquals(age[0],age[i]);
        }
    }
    @Test void noAirBridgeUnderTopSlabOrHiddenInteriorFace() {
        VoxelTrace.Grid world=(x,z)->switch(x) {
            case -1 -> List.of(new VoxelTrace.Box(-1,.5,0,0,1,1));
            case 0 -> List.of(new VoxelTrace.Box(0,-1,0,1,0,1));
            case 1 -> List.of(new VoxelTrace.Box(1,-1,0,2,0,1),new VoxelTrace.Box(1,0,0,2,1,1));
            default -> List.of();
        };
        var segments=new ArrayList<VoxelTrace.Segment>();
        VoxelTrace.trace(world,-.8,1,.7,0,9,segments);
        assertEquals(2,segments.size());
        assertEquals(.5,segments.getLast().endY(),1e-6);
        assertEquals(1,segments.getLast().nx(),1e-6);
        assertFalse(Double.isFinite(VoxelTrace.floor(world,1.5,.2,.8)));
        segments.clear();
        VoxelTrace.trace(world,1.5,1,.7,Math.PI,9,segments);
        assertEquals(3,segments.size());
        assertEquals(0,segments.getLast().y(),1e-6);
        assertEquals(0,segments.getLast().endX(),1e-6);
    }
    @Test void branchedCracksFollowTheSurfaceAtEveryBend() {
        VoxelTrace.Grid world=(x,z)->x<0 || x>3 || Math.abs(z)>4?List.of():
                List.of(new VoxelTrace.Box(x,0,z,x+1,1+.5*x,z+1));
        for(long seed=0;seed<64;seed++) {
            var a=new ArrayList<VoxelTrace.Segment>();var b=new ArrayList<VoxelTrace.Segment>();
            VoxelTrace.fracture(world,.43,1,.5,0,4.7,seed,true,a);
            VoxelTrace.fracture(world,.43,1,.5,0,4.7,seed,true,b);
            assertEquals(a,b);assertTrue(a.size()<=128);
            assertTrue(a.stream().anyMatch(s->s.width()<1 && s.start()>0));
            assertTrue(a.stream().anyMatch(s->s.ny()==0));
            for(var s:a) {
                assertTrue(s.start()>=0 && s.end()<=4.70001 && s.end()>s.start());
                double x=.5*(s.x()+s.endX()),y=.5*(s.y()+s.endY()),z=.5*(s.z()+s.endZ());
                assertTrue(x>=0 && x<=4);
                if(s.ny()==1) assertEquals(1+.5*Math.floor(x),y,1e-6);
                else {
                    assertEquals(Math.rint(x),x,1e-6);
                    assertTrue(y>=1+.5*(x-1)-.0001 && y<=1+.5*x+.0001);
                    assertEquals(-1,s.nx());
                }
            }
        }
    }
    @Test void collisionTraceFollowsStepsAndStopsAtMissingColumn() {
        VoxelTrace.Grid world=(x,z)->switch(x) {
            case 0 -> List.of(new VoxelTrace.Box(0,0,0,1,1,1));
            case 1 -> List.of(new VoxelTrace.Box(1,0,0,2,1.5,1),new VoxelTrace.Box(1.5,1.5,0,2,2,1));
            case 2 -> List.of(new VoxelTrace.Box(2,0,0,3,4,1));
            default -> List.of();
        };
        var segments=new ArrayList<VoxelTrace.Segment>();
        VoxelTrace.trace(world,.5,1,.5,0,9,segments);
        assertEquals(6,segments.size());
        assertEquals(1.5,segments.get(1).endY());
        assertEquals(2,segments.get(3).endY());
        assertEquals(-1,segments.getLast().nx());assertEquals(2,segments.getLast().x());
        for(int i=1;i<segments.size();i++) {
            assertEquals(segments.get(i-1).endY(),segments.get(i).y(),1e-6);
            assertEquals(segments.get(i-1).endX(),segments.get(i).x(),1e-6);
        }
        assertEquals(1.5,VoxelTrace.floor(world,1.2,1.72,.5));
        assertFalse(Double.isFinite(VoxelTrace.floor(world,45,1,.5)));
        segments.clear();VoxelTrace.trace(world,.5,1,.5,Math.PI,9,segments);
        assertEquals(1,segments.size());assertEquals(0,segments.getFirst().endX(),1e-6);
    }
}
