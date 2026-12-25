package io.github.emoltzi.prismkinetic.client.vfx;

import org.junit.jupiter.api.Test;
import static io.github.emoltzi.prismkinetic.client.vfx.FrameBudget.Tier.*;
import static io.github.emoltzi.prismkinetic.client.vfx.Capabilities.*;
import static io.github.emoltzi.prismkinetic.client.vfx.Capabilities.Feature.*;
import static org.junit.jupiter.api.Assertions.*;

class PrismPlanTest {
    private static FramePlan frame() { return new FramePlan(7,13,900,881,.4f,10,80,4,T1); }
    @Test void duelOnlyAndLightOnlyReachOneSubmission() {
        for(String cue:new String[]{"DANGER","MARK","CLASH","light","socket","optics"}) {
            var plan=frame();
            assertFalse(plan.submitOnce(7,13));
            assertTrue(plan.seal(false,Character.isUpperCase(cue.charAt(0)),cue.equals("socket"),cue.equals("light"),cue.equals("optics")));
            if(Character.isUpperCase(cue.charAt(0))) assertEquals(FramePlan.DUEL,plan.work());
            assertFalse(plan.collecting());
            assertFalse(plan.submitOnce(6,13));
            assertFalse(plan.submitOnce(7,14));
            assertTrue(plan.submitOnce(7,13),cue);
            assertFalse(plan.submitOnce(7,13));
            plan.release();assertFalse(plan.seal(true,true,true,true,true));
        }
        var idle=frame();assertFalse(idle.seal(false,false,false,false,false));assertFalse(idle.submitOnce(7,13));
        assertThrows(IllegalArgumentException.class,()->new FramePlan(1,1,0,0,0,Double.NaN,0,0,T2));
    }
    @Test void onlyAffectedActorsPauseAndNoCatchUpOrEarlyExpiry() {
        var clock=new DualClock();
        clock.hold(2,100,60);clock.hold(3,100,60);clock.hold(2,140,50);
        clock.hold(2,240,40);clock.hold(2,225,20);
        assertEquals(115,clock.pose(4,115));
        assertTrue(clock.held(3,155));assertFalse(clock.held(3,160));
        assertEquals(100,clock.pose(2,180));assertEquals(120,clock.pose(3,180));
        clock.advance(191);assertEquals(101,clock.pose(2,191));
        assertEquals(135,clock.pose(2,245));assertEquals(135,clock.pose(2,280));
        clock.advance(400);assertEquals(255,clock.pose(2,400));
        clock.cancel(2);assertEquals(400,clock.pose(2,400));
        clock.clear();assertEquals(400,clock.pose(3,400));
    }
    @Test void impactNeverExtendsTheStopOrAccumulatesAcrossHits() {
        var window=new ImpactWindow();
        assertFalse(window.active(0));
        assertTrue(window.trigger(100,50));assertTrue(window.first());
        assertFalse(window.active(99));
        for(long ms:new long[]{100,117,133}) {
            assertTrue(window.active(ms));window.presented();assertFalse(window.first());
        }
        assertFalse(window.active(150));assertFalse(window.trigger(160,50));
        assertTrue(window.trigger(410,100));assertTrue(window.active(475));assertFalse(window.active(476));
        for(int j=0;j<4;j++) window.presented();
        assertFalse(window.active(435));assertEquals(1,window.phase(600));
        window.reset();assertTrue(window.trigger(100,0));assertTrue(window.active(132));assertFalse(window.active(133));
    }
    @Test void everyLimitIsSimultaneousAndOverflowSafe() {
        for(var tier:FrameBudget.Tier.values()) {
            var b=new FrameBudget(tier);
            assertFalse(b.submit(Integer.MAX_VALUE,1,false));assertFalse(b.submit(-1,0,false));
            assertTrue(b.submit(tier.draws-2,tier.vertices*3/4,false));
            assertFalse(b.submit(1,0,false));assertFalse(b.submit(0,1,false));
            assertTrue(b.submit(2,tier.vertices/4,true));
            b.cuesComplete();assertFalse(b.submit(1,0,true));assertFalse(b.submit(0,1,true));
            assertEquals(tier.vertices,b.vertices());assertEquals(tier.draws,b.draws());
            assertTrue(b.resident(tier.targets,tier.attachments,tier.buffers));
            assertFalse(b.resident(tier.targets+1,0,0));assertFalse(b.resident(0,tier.attachments+1,0));
            assertFalse(b.resident(0,0,tier.buffers+1));
            assertTrue(b.decoration(tier.screens));assertFalse(b.decoration(.01));assertFalse(b.decoration(Double.NaN));
            for(int i=0;i<tier.rocks;i++) assertTrue(b.particle(true));
            assertFalse(b.particle(true));
            for(int i=tier.rocks;i<tier.particles;i++) assertTrue(b.particle(false));
            assertFalse(b.particle(false));
            if(tier==T2) {
                assertTrue(b.light(true));assertFalse(b.light(true));
                for(int i=1;i<5;i++) assertTrue(b.light(false));
            }
            assertFalse(b.light(false));
        }
    }
    @Test void croppedAreaResetsAndNeverSpendsTheCueReserve() {
        var p=new ProjectedArea().reset();
        var budget=new FrameBudget(T0);
        p.corner(-2,-2,1);p.corner(0,0,1);
        assertEquals(.25,p.screens());assertTrue(p.charge(budget));
        p.reset().corner(-2,-2,-1);p.corner(0,0,-.2);assertEquals(0,p.screens());
        p.corner(.5,.5,1);assertEquals(1,p.screens());assertFalse(p.charge(budget));
        p.reset().corner(1.01,-2,1);p.corner(2,2,1);assertEquals(0,p.screens());
        assertEquals(.25,budget.screens());assertEquals(T0.vertices,budget.freeVertices(true));
    }
    @Test void platformAndHeapAreHardLimits() {
        assertEquals(T0,classify("flagship",false,false,2048,"NVIDIA",true));
        assertEquals(T0,classify("auto",true,false,8192,"",true));
        assertEquals(T0,classify("auto",false,true,8192,"",true));
        for(String platform:new String[]{"Android","Pojav","GL4ES","llvmpipe","FCL","SwiftShader"})
            assertEquals(T0,classify("flagship",false,false,8192,platform,true));
        assertEquals(T1,classify("auto",false,false,4096,"Zink ARM64 Mesa",false));
        assertEquals(T1,classify("standard",false,false,8192,"",true));
        assertEquals(T1,classify("flagship",false,false,4095,"",true));
        assertEquals(T2,classify("auto",false,false,4096,"",true));
    }
    private static Surface surface(Pack pack) { return new Surface("gl","overworld",7,3,9,1920,1080,pack,T2); }
    @Test void externalSurfaceNeverInheritsNativePermissions() {
        var caps=new Capabilities();
        for(Pack p:Pack.values()) {
            var target=surface(p);
            assertTrue(caps.begin(target,1,true,true));
            assertEquals(State.PROBING,caps.state());assertFalse(caps.allowed(BLOOM));
            caps.begin(target,2,true,true);caps.begin(target,3,true,true);
            for(Feature f:Feature.values()) assertEquals(!p.external(),caps.allowed(f),f.name());
            assertEquals(p.external()?T1:T2,caps.tier());
            caps.restrict();assertEquals(State.SAFE,caps.state());
            assertTrue(caps.world());assertFalse(caps.allowed(LIGHT));
        }
    }
    @Test void transientForeignBindingsCannotImmediatelyReenableDepth() {
        var c=new Capabilities();var target=surface(Pack.OFF);
        for(int i=1;i<=3;i++) c.begin(target,i,true,true);
        assertTrue(c.allowed(DEPTH));
        c.restrict();assertEquals(State.SAFE,c.state());
        c.begin(target,4,true,true);assertEquals(State.PROBING,c.state());assertFalse(c.allowed(DEPTH));
        c.begin(target,5,true,true);assertFalse(c.allowed(DEPTH));
        c.begin(target,6,true,true);assertTrue(c.allowed(DEPTH));
    }
    @Test void failuresArePerFeatureAndGeneration() {
        var c=new Capabilities();var target=surface(Pack.OFF);
        for(int i=1;i<=3;i++) c.begin(target,i,true,true);
        c.healthy(BLOOM);assertEquals(3,c.healthyFrame(BLOOM));
        assertTrue(c.fail(DEPTH,"injected"));assertFalse(c.fail(DEPTH,"again"));
        assertEquals("injected",c.failure(DEPTH).reason());
        assertFalse(c.allowed(BLOOM));assertFalse(c.allowed(DISTORTION));assertTrue(c.allowed(MATERIAL));assertTrue(c.allowed(IMPACT));
        c.fail(LIGHT,"ABI");assertEquals(T1,c.tier());assertEquals(State.DEGRADED,c.state());
        long g=c.generation();
        c.begin(target,4,false,true);assertFalse(c.world());
        for(int i=5;i<=7;i++) c.begin(target,i,true,true);
        assertEquals(g,c.generation());assertFalse(c.allowed(DEPTH));
        c.invalidate();assertTrue(c.generation()>g);assertNull(c.failure(DEPTH));
    }
    @Test void budgetsIncludeEveryReplayAndBlit() {
        var b=new FrameBudget(T0);b.cuesComplete();
        assertTrue(b.submit(1,8192,false));assertTrue(b.submit(1,8192,false));
        assertFalse(b.submit(1,3,false));assertTrue(b.submit(8,0,false));
        assertFalse(b.submit(1,0,false));
    }
    @Test void resolutionPlanningReusesOneOutputWithPackedDepth() {
        for(int w:new int[]{1,1279,1920,2560,3840,7680,32768}) for(int depth:new int[]{4,8})
            for(var tier:FrameBudget.Tier.values()) {
                var layout=RenderGraph.plan(tier,w,Math.max(1,w*9/16),true,true,true,depth);
                assertTrue(layout.bytes()<=tier.attachments);assertTrue(layout.targets()<=tier.targets);
                if(tier==T0) assertEquals(0,layout.bytes());
            }
        var hd=RenderGraph.plan(T1,1920,1080,true,true,true);
        assertEquals(5,hd.targets());assertEquals(2,hd.divisor());assertEquals(42508800,hd.bytes());
        assertEquals(4,RenderGraph.plan(T1,2560,1440,true,true,true).divisor());
        assertFalse(RenderGraph.plan(T1,3840,2160,true,true,true).bloom());
        assertTrue(RenderGraph.plan(T1,3840,2160,true,true,true).depth());
        assertEquals(0,RenderGraph.plan(T2,0,1080,true,true,true).targets());
        for(var p:RenderGraph.Pass.values()) assertFalse(p.reads(p.output));
        assertEquals(RenderGraph.Pass.HEAT.output,RenderGraph.Pass.COMBINE.output);
        assertEquals(RenderGraph.Pass.IMPACT.output,RenderGraph.Pass.RIPPLE_FIELD.output);
    }
    @Test void adaptiveDegradationAndRecoveryRequireSustainedWindows() {
        var q=new QualityController();
        for(int i=0;i<=6000;i+=100) q.sample(i,19,16);
        assertEquals(1,q.pressure());
        for(int i=6100;i<=35000;i+=100) q.sample(i,9,16);
        assertEquals(1,q.pressure());
        for(int i=35100;i<=36000;i+=100) q.sample(i,9,16);
        assertEquals(0,q.pressure());
    }
}
