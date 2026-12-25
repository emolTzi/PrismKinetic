package io.github.emoltzi.prismkinetic.client.vfx;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static io.github.emoltzi.prismkinetic.client.vfx.FrameBudget.Tier.*;
import static io.github.emoltzi.prismkinetic.client.vfx.LightPool.Priority.*;

class PrismPoolTest {
    private static final class Samples implements ParticlePool.Sink {
        int rocks,sparks;
        double sum;
        @Override public void fragment(double x,double y,double z,float size,float spin,int rgb,float u0,float v0,float u1,float v1) {
            assertTrue(size>0 && u0<u1 && v0<v1);rocks++;sum+=x+y+z;
        }
        @Override public void spark(double x,double y,double z,float vx,float vy,float vz,float radius,int rgb,float alpha) {
            assertTrue(alpha>0 && alpha<=1);sparks++;sum+=x+y+z;
        }
    }
    @Test void interleavedEventsDoNotDuplicateOrReseedTheSameHit() {
        var gate=new EventGate();
        long key=EventGate.key(782,3,12500.5,191,12500.5);
        assertTrue(gate.accept(2,key,100));assertTrue(gate.accept(7,key,101));
        assertTrue(gate.accept(2,EventGate.key(782,4,12500.5,191,12500.5),104));
        assertFalse(gate.accept(2,key,106));assertFalse(gate.accept(7,key,108));
        gate.cancel(2);assertTrue(gate.accept(2,key,109));assertTrue(gate.accept(7,key,168));
        assertNotEquals(key,EventGate.key(782,3,12500.5,191,12500.59));
        for(int i=0;i<1000;i++) assertTrue(gate.accept(1,i,200+i));
        assertEquals(key,EventGate.key(782,3,12500.5,191,12500.5));
        gate.clear();assertTrue(gate.accept(2,key,0));
    }
    @Test void particlesBoundedWhenDowngradingRecyclingAndCancelling() {
        var p=new ParticlePool();
        for(int round=0;round<12;round++) {
            assertEquals(96,p.burst(T2,1,42,10,600,3000,0xffffff,0,0,0,0,1,0,.1f,.1f,.3f,.3f));
            assertEquals(928,p.burst(T2,2,43,10,400,3000,0xffffff,0,0,0,0,1,0,0,0,0,0));
            var out=new Samples();var ledger=new FrameBudget(T0);
            p.render(100,9,3,4,ledger,out);
            assertEquals(128,p.size());assertEquals(12,p.rocks());
            assertEquals(12,out.rocks);assertEquals(116,out.sparks);assertEquals(128,ledger.particles());
            var again=new Samples();p.render(100,9,3,4,new FrameBudget(T0),again);assertEquals(out.sum,again.sum);
            p.cancel(1);assertEquals(116,p.size());assertEquals(0,p.rocks());p.trim(700,T0);assertEquals(0,p.size());
        }
        assertEquals(0,p.burst(T0,3,1,0,30,3,0,Double.NaN,0,0,0,1,0,0,0,0,0));
    }
    @Test void failedReservationsAndFutureBirthsDoNotCorruptBucketSort() {
        var pool=new ParticlePool();var out=new Samples();var ledger=new FrameBudget(T0);
        for(int i=0;i<127;i++) ledger.particle(false);
        pool.burst(T0,1,8,100,250,10,0x123456,1,1,1,0,1,0,0,0,0,0);
        pool.render(90,0,0,0,new FrameBudget(T0),out);assertEquals(0,out.sparks);
        pool.render(110,0,0,0,ledger,out);assertEquals(1,out.sparks);
    }
    private static void offer(LightPool pool,int id,float power,LightPool.Priority priority) {
        pool.offer(new LightPool.Intent(id,priority,0,0,5,id,power,3));
    }
    private static boolean contains(LightPool p,int id) {
        for(int i=0;i<p.size();i++) if(p.get(i).id()==id) return true;
        return false;
    }
    @Test void lightsPreferEventsMergeAndApplyTwentyPercentHysteresis() {
        var p=new LightPool();p.begin(0,0,0);
        for(int i=1;i<=5;i++) offer(p,i,1,AMBIENT);
        p.begin(0,0,0);
        for(int i=1;i<=5;i++) offer(p,i,1,AMBIENT);
        offer(p,6,1.19f,AMBIENT);assertFalse(contains(p,6));
        offer(p,6,1.21f,AMBIENT);assertTrue(contains(p,6));
        offer(p,7,.01f,LOCAL_HIT);assertTrue(contains(p,7));
        offer(p,8,.01f,CLASH);assertTrue(contains(p,8));assertEquals(5,p.size());
        p.clear();offer(p,1,1,BURST);
        p.offer(new LightPool.Intent(43,BURST,0,0,5.5,1,2,6));
        assertEquals(1,p.size());assertTrue(contains(p,43));
        p.offer(new LightPool.Intent(44,BURST,0,0,Double.NaN,1,2,6));assertEquals(1,p.size());
    }
}
