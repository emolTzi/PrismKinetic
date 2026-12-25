package io.github.emoltzi.prismkinetic.client.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State.*;
import static org.junit.jupiter.api.Assertions.*;

/** Sample the actual filtered draw at 60 Hz. Coordinates are model pixels,
 * +Y above the floor, +Z towards the target. Times are thirds of a tick. */
class CombatMotionTest {
    static KineticPoseSolver demo() throws IOException {
        try(var reader=java.nio.file.Files.newBufferedReader(java.nio.file.Path.of("src/main/resources/assets/prismkinetic/geo/demo_fighter.geo.json"))) {
            return KineticPoseSolver.bind(KineticRigSpec.HUMANOID,BedrockGeoLoader.parse(reader).bake(),Map.of());
        }
    }
    private record Pose(float hip,float waist,float chest,float clavicle,float arm,float elbow,float wrist,
                        float knee,float pitch,float head,float roll,
                        Vector3f pelvis,Vector3f fist,Vector3f check) {}

    private static Vector3f point(PoseStack stack,float floor) {
        var m=stack.last().pose();
        return new Vector3f(m.m30(),1.5f+floor-m.m31(),-m.m32()).mul(16);
    }

    private static Map<Integer,Pose> take(State action,float bearing) throws IOException {
        var mixer=demo();
        var rig=mixer.rig();
        var h=rig.new History();
        var fit=1f;
        var poses=new HashMap<Integer,Pose>();
        var hip=rig.bone("pelvis");
        var waist=rig.bone("waist");
        var chest=rig.bone("chest");
        var side=action==ATTACK_LIGHT?"left_":"right_";
        var knee=rig.bone((action==ATTACK_LIGHT?"right":"left")+"_knee");
        var recovery=new KineticFrame(action,0,18,0,0).recovery();
        for(int i=-90;i<=105;i++) {
            int tick=Math.floorDiv(i,3);
            float partial=Math.floorMod(i,3)/3f;
            int hurt=action==HURT && tick>=0?Math.max(0,12-tick):0;
            int stun=action==HURT && tick>=4?Math.max(0,32-tick):0;
            State state=stun>0?STAGGER:action==HURT || tick< -18 || tick>=recovery?IDLE:action;
            var frame=new KineticFrame(state,state==STAGGER?tick-4:state==IDLE?tick+30:tick,18,hurt,stun,bearing);
            float age=40+tick+partial;
            mixer.sample(h,frame,age,h.travel(0,0,0,age,fit),0,partial);
            var stack=new PoseStack();
            h.place(stack);
            float floor=rig.groundOffset();
            rig.bone("root").translateAndRotate(stack);
            hip.translateAndRotate(stack);
            var center=point(stack,floor);
            if(hip.hasChild("body"))rig.bone("body").translateAndRotate(stack);
            waist.translateAndRotate(stack);
            if(waist.hasChild("body"))rig.bone("body").translateAndRotate(stack);
            chest.translateAndRotate(stack);
            var wrists=new Vector3f[2];
            for(int j=0;j<2;j++) {
                String prefix=j==0?"right_":"left_";
                stack.pushPose();
                for(var name:List.of("clavicle","arm","forearm","hand"))
                    rig.bone(prefix+name).translateAndRotate(stack);
                wrists[j]=point(stack,floor);
                stack.popPose();
            }
            poses.put(i,new Pose(hip.yRot,waist.yRot,chest.yRot,rig.bone(side+"clavicle").xRot,
                    rig.bone(side+"arm").xRot,rig.bone(side+"forearm").xRot,rig.bone(side+"hand").xRot,
                    knee.xRot,chest.xRot,rig.bone("neck").xRot+rig.bone("head").xRot,chest.zRot,center,wrists[0],wrists[1]));
        }
        return poses;
    }

    @Test void drivePassesUpTheBodyBeforeElbowAndWristEvenAfterFiltering() throws IOException {
        for(var action:List.of(ATTACK_HEAVY,ATTACK_LIGHT,SKILL_SIGNATURE)) {
            var p=take(action,0);
            int previous=-21;
            // Crossing halfway gives a stable phase marker for velocity-limited links.
            for(var channel:List.<ToDoubleFunction<Pose>>of(k->k.pelvis.z,Pose::hip,Pose::waist,Pose::chest,
                    Pose::clavicle,Pose::elbow,Pose::wrist)) {
                double start=channel.applyAsDouble(p.get(-21));
                double span=channel.applyAsDouble(p.get(0))-start;
                assertTrue(Math.abs(span)>.18,action+" missing excursion");
                int half=-21;
                while((channel.applyAsDouble(p.get(half))-start)/span<.5)half++;
                assertTrue(half>previous,action+" phase inversion "+previous+" then "+half);
                previous=half;
            }
            int lastHeld=(int)(new KineticFrame(action,0,18,0,0).impactHold()*3);
            for(int i=1;i<=lastHeld;i++) {
                assertEquals(0,p.get(i).fist.distance(p.get(0).fist),.025,action.name());
                assertEquals(0,p.get(i).check.distance(p.get(0).check),.025,action.name());
            }
        }
    }

    @Test void crossDrivesForwardPullsTheGuardBackAndPunchesThrough() throws IOException {
        var p=take(ATTACK_HEAVY,0);
        var coil=p.get(-21);
        var contact=p.get(0);
        assertTrue(coil.pelvis.y<p.get(-55).pelvis.y-2);
        assertTrue(contact.pelvis.z-coil.pelvis.z>3.5);
        assertTrue(contact.knee>1.2 && contact.knee>coil.knee+.25);
        assertTrue(coil.arm-contact.arm>1.95 && contact.elbow-coil.elbow>1.1);
        assertTrue(p.get(8).fist.z>contact.fist.z+.4);
        assertTrue(p.get(30).fist.z<contact.fist.z-8);
    }
    @Test void recoilFollowsTheHitThenTheHeadAndKneesAbsorbIt() throws IOException {
        var p=take(HURT,0);
        assertTrue(p.get(9).pitch< -.28 && p.get(12).head<p.get(6).head-.12);
        assertTrue(p.get(12).pelvis.z<p.get(0).pelvis.z-1);
        assertTrue(p.get(30).knee>1.1 && p.get(30).pelvis.y<p.get(0).pelvis.y-2);
        assertTrue(p.get(102).knee<.15 && Math.abs(p.get(102).pitch)<.05);
        var left=take(HURT,(float)-Math.PI/2);
        var right=take(HURT,(float)Math.PI/2);
        assertTrue(left.get(9).roll-right.get(9).roll>.40);
    }

    @Test void offPhaseAndLateEntityPacketsCannotRewindACommittedPunch() throws IOException {
        var mixer=demo();
        var rig=mixer.rig();
        for(float offset:new float[]{.08f,.43f,.78f}) {
            var history=rig.new History();
            float hip=-1,waist=-1,chest=-1,arm=1,elbow=-2;
            for(int i=-120;i<=8;i++) {
                float local=i/5f+offset;
                float partial=local-(float)Math.floor(local);
                // Server packets normally arrive at local fraction 'offset'.
                // Occasionally the previous packet remains current for two more renders.
                int tick=Math.floorDiv(i,5);
                if(Math.floorMod(i,5)<2 && (tick==-10 || tick==-4 || tick==-1))tick--;
                var frame=new KineticFrame(tick< -18?IDLE:ATTACK_HEAVY,tick,18,0,0);
                float age=60+local;
                mixer.sample(history,frame,age,history.travel(0,0,0,age,1),0,partial);
                if(tick< -6 || tick>0)continue;
                assertTrue(rig.bone("pelvis").yRot>=hip-.0001f);
                assertTrue(rig.bone("waist").yRot>=waist-.0001f);
                assertTrue(rig.bone("chest").yRot>=chest-.0001f);
                assertTrue(rig.bone("right_arm").xRot<=arm+.0001f);
                assertTrue(rig.bone("right_forearm").xRot>=elbow-.0001f);
                hip=rig.bone("pelvis").yRot;
                waist=rig.bone("waist").yRot;
                chest=rig.bone("chest").yRot;
                arm=rig.bone("right_arm").xRot;
                elbow=rig.bone("right_forearm").xRot;
            }
            assertTrue(hip>.31 && chest>.27 && arm< -1.92 && elbow>-.12);
        }
    }

    @Test void socketIncludesParentTransformsAndPreservesTheWorldOrigin() throws IOException {
        var rig=demo().rig();
        var stack=new PoseStack();
        var origin=new net.minecraft.world.phys.Vec3(25_000_000,70,-12_000_000);
        var path=rig.path("right_socket");
        var rest=rig.worldSocket(stack,path,origin,0,0,0);
        assertEquals(origin.x+6./16,rest.x,1e-6);
        assertEquals(origin.y+11./16,rest.y,1e-6);
        rig.bone("waist").yRot=1.4f;
        assertTrue(rest.distanceTo(rig.worldSocket(stack,path,origin,0,0,0))>.25);
        assertThrows(IllegalArgumentException.class,()->rig.worldSocket(stack,"/missing",origin,0,0,0));
        assertTrue(stack.clear());
    }

    @Test void historiesCannotLeakBetweenDifferentBakes() throws IOException {
        var solver=demo();
        var foreign=demo().rig().new History();
        assertThrows(IllegalArgumentException.class,()->solver.sample(foreign,new KineticFrame(IDLE,0,0,0,0),1,0,0,0));
    }

    @Test void plantedFootRemainsAnchoredDuringContact() throws IOException {
        var solver=demo();
        var rig=solver.rig();
        var h=rig.new History();
        var origin=net.minecraft.world.phys.Vec3.ZERO;
        var stack=new PoseStack();
        net.minecraft.world.phys.Vec3 first=null;
        for(int i=-54;i<=9;i++) {
            float age=20+i/3f;
            var frame=new KineticFrame(ATTACK_HEAVY,Math.floorDiv(i,3),18,0,0);
            solver.sample(h,frame,age,h.travel(0,0,0,age,1),0,Math.floorMod(i,3)/3f);
            if(i< -12) continue;
            stack.setIdentity();
            h.place(stack);
            var ankle=rig.worldSocket(stack,rig.path("left_foot"),origin,0,0,0);
            if(first==null) first=ankle;
            assertEquals(first.x,ankle.x,.001);
            assertEquals(first.z,ankle.z,.001);
        }
    }
}
