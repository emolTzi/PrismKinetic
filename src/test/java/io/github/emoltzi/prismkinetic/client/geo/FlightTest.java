package io.github.emoltzi.prismkinetic.client.geo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import static io.github.emoltzi.prismkinetic.client.geo.Expression.*;
import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State.*;
import static org.junit.jupiter.api.Assertions.*;

class FlightTest {
    @Test void boundariesAndAngryCombinations(){
        float[] hp={100,75,74.99f,50,49.99f,25,24.99f,0};
        Expression[] resting={NORMAL,NORMAL,HP75,HP75,HP50,HP50,HP25,HP25};
        Expression[] attacking={ANGRY,ANGRY,ANGRY75,ANGRY75,ANGRY50,ANGRY50,ANGRY25,ANGRY25};
        for(int i=0;i<hp.length;i++)for(var state:KineticFrame.State.values()){
            assertEquals(switch(state){
                case ATTACK_LIGHT,ATTACK_HEAVY,SKILL_SIGNATURE -> attacking[i];
                default -> resting[i];
            },at(2*hp[i],200,state));
        }
    }

    @ParameterizedTest @ValueSource(ints={30,60,90,144})
    void launchBankDiveAbsorbAndReturn(int fps){
        var motion=new FlightMotion();
        motion.sample(0,false,0,0,0,0);
        float last=0;
        for(int n=1;n<=2*fps;n++){
            float t=20f*n/fps;
            boolean flying=t<32;
            motion.sample(t,flying,.46*Math.min(t,16),Math.min(Math.min(t,32-t),8)*.48,.34*t,0);
            assertTrue(Math.abs(motion.weight()-last)<.30f);
            last=motion.weight();
            if(t>6 && t<8)assertTrue(motion.climb()>.94f);
            if(t>13 && t<16){
                assertTrue(motion.roll()<-.34f);
                assertTrue(motion.pitch()>1.15);
            }
            if(t>30 && t<32)assertTrue(motion.dive()>.93);
            if(t>=32 && t<33)assertTrue(motion.landing()>.40);
        }
        assertEquals(0,motion.weight());
        assertEquals(0,motion.pitch());
        assertEquals(0,motion.roll(),1e-6);
    }

    @Test void teleportAndRepeatedDrawDoNotInventVelocity(){
        var motion=new FlightMotion();
        motion.sample(1,true,0,0,0,0);
        motion.sample(2,true,8,4,9,160);
        motion.sample(2,true,9,3,0,125);
        assertEquals(0,motion.speed());assertEquals(0,motion.roll(),1e-6);
        assertEquals(0,motion.dive());assertEquals(0,motion.climb());
    }
    @Test void heavyGathersOverheadAndDropsBothHands() throws IOException {
        var mixer=CombatMotionTest.demo();
        var rig=mixer.rig();
        var h=rig.new History();
        float upper=0,hit=0,knee=0,after=0;
        for(int n=0;n<=96;n++){
            float age=n/3f;
            int t=n/3-20;
            h.flight.sample(age,true,0,3.2,0,0);
            var frame=new KineticFrame(ATTACK_HEAVY,t,20,0,0);
            mixer.sample(h,frame,age,h.travel(0,0,0,age,1),0,n%3/3f);
            float arms=(rig.bone("left_arm").xRot+rig.bone("right_arm").xRot)/2;
            if(n==39){upper=arms;knee=rig.bone("left_knee").xRot;}
            if(n==60){hit=arms;after=rig.bone("left_knee").xRot;}
        }
        assertTrue(upper< -2.4 && hit>upper+1,upper+" "+hit);
        assertTrue(knee>after+.36,knee+" "+after);
    }
}
