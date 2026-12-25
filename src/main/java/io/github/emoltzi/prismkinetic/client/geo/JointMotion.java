package io.github.emoltzi.prismkinetic.client.geo;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.smooth;
import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State.*;

/** Bind once per skin. All temporal state (including the plant anchor) belongs to the actor. */
final class JointMotion {
    private final BedrockGeoRig rig;
    private final boolean mechanical;
    private final ModelPart pelvis, chest, neck, head;
    private final Limb right, left;
    final CombatMotion combat;
    private final ModelPart[] tail;
    private final ModelPart[] hair;

    private ModelPart first(String... names) {
        for (String name:names) {
            var p=rig.bone(name);
            if(p!=null)return p;
        }
        return null;
    }

    JointMotion(KineticRigSpec spec,BedrockGeoRig rig) {
        this.rig=rig;
        mechanical=spec.mechanical();
        pelvis=rig.bone("pelvis");
        chest=rig.bone("chest");
        neck=rig.bone("neck");
        head=rig.bone("head");
        right=new Limb("right",1);
        left=new Limb("left",-1);
        combat=new CombatMotion(spec,rig,right,left);
        tail=chain("tail_01","tail_02","tail_03");
        hair=chain("hair","hair_back","hair_tips");
    }

    private ModelPart[] chain(String... names) {
        return java.util.Arrays.stream(names).map(rig::bone).filter(java.util.Objects::nonNull).toArray(ModelPart[]::new);
    }

    final class Limb {
        final ModelPart shoulder,arm,elbow,hand,hip,knee,ankle,elytron,tip;
        final float side,upper,lower;
        Limb(String s,float side) {
            this.side=side;
            shoulder=rig.bone(s+"_clavicle");
            arm=first(s+"_arm","arm_"+s);
            elbow=first(s+"_forearm","forearm_"+s);
            hand=first(s+"_hand","hand_"+s);
            hip=first(s+"_leg","leg_"+s);
            knee=first(s+"_shin",s+"_boot",s+"_knee","shin_"+s);
            ankle=first(s+"_foot","foot_"+s);
            upper=knee==null?0:knee.getInitialPose().y;
            lower=ankle==null?0:ankle.getInitialPose().y;
            elytron=rig.bone("elytron_"+s);
            tip=rig.bone(s+"_elytron_tip");
        }

        void animate(float phase,float walk,float across,float forward,float span,float load,
                     float buckle,float lag,float age) {
            float wave=side*Mth.cos(phase);
            if(shoulder!=null) {
                shoulder.xRot+=.058f*wave*walk;
            }
            if(arm!=null && elbow!=null && hand!=null) {
                // Shift the authored walk to the same foot clock, preserving the original guard.
                arm.xRot=Mth.lerp(walk*.82f,arm.xRot,arm.getInitialPose().xRot-.13f+.39f*wave);
                elbow.xRot-=walk*(.17f-.11f*side*Mth.cos(phase-.52f));
                hand.xRot+=.09f*walk*side*Mth.cos(phase-.85f);
            }
            if(elytron!=null && tip!=null) {
                elytron.yRot+=side*(.045f*Mth.sin(age*.16f)+.12f*load-.09f*lag);
                tip.xRot+=.085f*Mth.sin(age*.16f-.6f)+.105f*lag;
            }
            if(hip==null || ankle==null || upper<=0 || lower<=0)return;
            float bend=buckle*(mechanical?.75f:1);
            hip.xRot-=.48f*bend;
            knee.xRot+=bend;
            ankle.xRot-=.52f*bend;
            if(walk<=0)return;
            // First half is a constant-speed plant, second a smooth return with toe lift.
            float u=Mth.positiveModulo(phase+(side<0?Mth.PI:0),Mth.TWO_PI)/Mth.PI;
            float swing=Math.max(0,u-1);
            float lift=Mth.sin(Mth.PI*swing);
            lift*=lift;
            float stride=Math.min(1.25f,span*1.09f)*(u-.5f-2*(.65f*swing+.35f*smooth(swing)));
            float length=upper+lower;
            float z=length*stride*forward;
            // Open the stance into a side step and gather the trailing foot on the
            // next transfer. A hard lateral clamp makes the ankle stop mid-stride.
            float x=length*(side*.35f*Math.abs(across)+.38f*span*Mth.cos(u*Mth.PI-.2f)*across);
            float y=(float)Math.sqrt((.954f-.246f*lift)*length*length-x*x-z*z);
            float pitch=(float)Math.atan2(z,Math.hypot(y,x));
            float flex=(float)Math.acos(Math.clamp((x*x+y*y+z*z-upper*upper-lower*lower)/(2*upper*lower),-1,1));
            float thigh=pitch-(float)Math.atan2(lower*Mth.sin(flex),upper+lower*Mth.cos(flex));
            float roll=-(float)Math.atan2(x,y);
            float weight=mechanical && hip.getInitialPose().yRot!=0?.9f:1;
            walk=smooth(walk*1.6f);
            hip.xRot=Mth.lerp(walk*weight,hip.xRot,thigh-.48f*bend);
            hip.zRot=Mth.lerp(walk,hip.zRot,roll);
            // Turn splayed bind poses towards the line of travel under load.
            hip.yRot*=1-.65f*walk;
            knee.xRot=Mth.lerp(walk*weight,knee.xRot,flex+bend);
            knee.zRot*=1-walk;
            // Roll onto the toe at transfer, then lead the next contact with the heel.
            float toe=.14f*(float)Math.exp(-Math.pow((u-1.05f)/.16f,2));
            float heel=.10f*(float)Math.exp(-Math.pow(Math.min(u,2-u)/.14f,2));
            ankle.xRot=Mth.lerp(walk,ankle.xRot,-thigh-flex+.26f*lift+toe-heel-.52f*bend);
            ankle.zRot=Mth.lerp(walk,ankle.zRot,-roll);
        }
    }

    void plant(BedrockGeoRig.History history,float phase,float weight,KineticFrame frame,float partial) {
        float supportAngle=Mth.positiveModulo(phase-.32f,Mth.PI);
        Limb stance=Mth.sin(phase-.32f)>=0?right:left;
        // The heel and toe rotate around the sole at transfer, not around the ankle.
        if(supportAngle<.58f || supportAngle>2.63f)weight=0;
        var lead=combat.support(frame,partial);
        if(lead!=null) { stance=lead; weight=1; }
        history.plant(pelvis,stance.hip,stance.knee,stance.ankle,weight);
    }

    void pose(KineticFrame frame,float age,float phase,float walk,float partial,float load,
              float across,float forward,float span) {
        if(pelvis==null || chest==null || frame.base()==DEATH)return;
        float since=KineticFrame.RECOIL-frame.hurtTick()+partial;
        float lag=frame.hurtTick()==0?0:smooth((since-1.3f)/3)*smooth((12-since)/6);
        float buckle=.44f*lag;
        float breath=Mth.sin(age*.116f);
        pelvis.yRot+=.065f*walk*Mth.cos(phase);
        pelvis.zRot+=.032f*walk*Mth.sin(phase);
        chest.yRot-=.11f*walk*Mth.cos(phase-.23f);
        chest.xRot+=.012f*breath;
        if(neck!=null) {
            neck.xRot+=.022f*breath;
            neck.yRot+=.048f*walk*Mth.cos(phase-.4f);
            if(head!=null)head.xRot-=.012f*breath;
        }
        for(int i=0;i<tail.length;i++) {
            tail[i].yRot+=.081f*Mth.sin(age*.205f-i*.68f)+.045f*walk*Mth.sin(phase-i*.52f);
            tail[i].xRot+=.04f*(lag-load)+.037f*Mth.cos(age*.205f-i*.61f);
        }
        for(int i=0;i<hair.length;i++) {
            float follow=.022f*Mth.sin(age*.16f-i*.52f)+.034f*walk*Mth.sin(phase-i*.45f);
            hair[i].xRot+=follow-.062f*lag;
            hair[i].zRot+=.45f*follow;
        }
        right.animate(phase,walk,across,forward,span,load,buckle,lag,age);
        left.animate(phase,walk,across,forward,span,load,buckle,lag,age);
    }
}
