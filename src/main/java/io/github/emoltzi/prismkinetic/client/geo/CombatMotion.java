package io.github.emoltzi.prismkinetic.client.geo;

import io.github.emoltzi.prismkinetic.client.geo.JointMotion.Limb;
import io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State;
import io.github.emoltzi.prismkinetic.client.geo.KineticRigSpec.Style;
import net.minecraft.client.model.geom.ModelPart;

import java.util.ArrayList;
import java.util.List;

import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.smooth;
import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State.*;
import static net.minecraft.util.Mth.lerp;

/**
 * Contact-relative choreography on the bound skeleton. The source clips
 * supply the guard, equipment, flourishes and recovery. During a committed
 * blow each joint is steered towards a local target, so a source's opposite
 * Euler convention or an already animated torso cannot double the twist.
 */
final class CombatMotion {
    private final KineticRigSpec spec;
    private final BedrockGeoRig rig;
    private final Limb right,left;
    private final ModelPart root,pelvis,waist,chest,body,neck,head;
    private final CombatStance stance;
    private final List<Trail> trails=new ArrayList<>();

    CombatMotion(KineticRigSpec spec,BedrockGeoRig rig,Limb right,Limb left) {
        this.spec=spec;
        this.rig=rig;
        this.right=right;
        this.left=left;
        root=rig.bone("root");
        pelvis=rig.bone("pelvis");
        waist=rig.bone("waist");
        body=rig.bone("body");
        chest=rig.bone("chest");
        neck=rig.bone("neck");
        head=rig.bone("head");
        // Rigid greaves require a few degrees of constant forefoot loading.
        // The contact patch stays stationary as the lead knee takes the weight.
        stance=pelvis==null || right.hip==null || left.hip==null || right.knee==null || left.knee==null || right.ankle==null || left.ankle==null ? null :
                new CombatStance(rig,right,left,spec.toePressure());
        trail("hair_back",.65f,.15f);
        trail("hair_tips",1.55f,.22f);
        trail("mane_back",.8f,.11f);
        trail("mane_tips",1.6f,.18f);
        trail("scarf_end",1.65f,.22f);
        trail("cape2",.8f,.13f);
        trail("cape3",1.8f,.18f);
        for(String s:List.of("right_","left_")) {
            trail(s+"bell",.85f,.22f);
            trail(s+"clapper",1.95f,.34f);
            trail(s+"mantle_train",.8f,.16f);
            trail(s+"mantle_outer",1.8f,.22f);
            trail(s+"braid_end",1.45f,.19f);
            trail(s+"coat_hem",1.5f,.14f);
            trail(s+"wing_streamer",1.2f,.09f);
            trail(s+"wing_end",1.85f,.13f);
            trail(s+"wing_fold",.96f,.10f);
            trail(s+"elytron_tip",1.3f,.15f);
            trail(s+"ribbon_end",1.5f,.12f);
        }
    }

    private record Trail(ModelPart part,float delay,float amount) {}
    private void trail(String name,float delay,float amount) {
        var p=rig.bone(name);
        if(p!=null)trails.add(new Trail(p,delay,amount));
    }

    private Limb striking(State action) {
        return spec.leftHanded(action)?left:right;
    }

    private Style aerialStyle(State action,float lift) {
        return spec.style(action,lift>.5f);
    }

    Limb support(KineticFrame frame,float partial) {
        float t=frame.tick()+partial;
        if(stance==null || frame.impactHold()==0 || t< -6 || t>=3.5f)return null;
        return striking(frame.base())==right?left:right;
    }

    static void rotate(ModelPart p,float w,float x,float y,float z) {
        if(p==null)return;
        p.xRot=lerp(w,p.xRot,x);
        p.yRot=lerp(w,p.yRot,y);
        p.zRot=lerp(w,p.zRot,z);
    }

    private static void anchor(ModelPart p,float w) {
        if(p==null)return;
        var bind=p.getInitialPose();
        p.x=lerp(w,p.x,bind.x);
        p.y=lerp(w,p.y,bind.y);
        p.z=lerp(w,p.z,bind.z);
        p.xScale=lerp(w,p.xScale,1);
        p.yScale=lerp(w,p.yScale,1);
        p.zScale=lerp(w,p.zScale,1);
    }

    private static void atBind(ModelPart p,float w) {
        anchor(p,w);
        var bind=p.getInitialPose();
        rotate(p,w,bind.xRot,bind.yRot,bind.zRot);
    }

    private static float ramp(float time,float start,float end) {
        return smooth((time-start)/(end-start));
    }
    private static float lobe(float t,float start,float peak,float end) {
        return ramp(t,start,peak)*ramp(t,end,peak);
    }

    /** All timings in game ticks. The pelvis is already braking while the
     * ribcage is accelerating. The wrist is last and all primary links reach
     * the contact plateau at or before zero, including at sub-tick samples. */
    private static final class Beat {
        final boolean light,signature;
        final float t,w,power,push,hip,waist,chest,shoulder,elbow,wrist,through,guard,up,fast;
        Beat(KineticFrame f,float partial,boolean slam) {
            t=f.tick()+partial;
            light=f.base()==ATTACK_LIGHT;
            signature=f.base()==SKILL_SIGNATURE;
            float rate=Math.min(light?.81f:signature?1.09f:1,f.warning()*.073f);
            float u=t/Math.max(.1f,rate);
            power=light?.74f:signature?1.09f:1;
            float warning=Math.max(1,f.warning());
            // The overhead gather needs a separate, readable bottom before the lift.
            float wound=slam?Math.min(warning*.71f,12.2f):Math.min(warning*.51f,9.25f);
            float wind=ramp(t,-warning,-wound);
            w=wind*ramp(t,f.recovery(),4);
            push=ramp(u,-6.65f,-1.5f);
            hip=ramp(u,-6.1f,-1.3f);
            waist=ramp(u,-5.35f,-.88f);
            chest=ramp(u,-4.65f,-.38f);
            shoulder=ramp(u,-4.25f,-.17f);
            elbow=ramp(u,-3.12f,0);
            wrist=ramp(u,-2.05f,0);
            float after=(t-f.impactHold())/(light?.78f:1);
            through=lobe(after,0,1.48f,4.8f);
            guard=ramp(after,1.5f,8.2f);
            up=ramp(u,-11.3f,-6.55f);
            fast=ramp(u,-14,-10)*ramp(t,8,3.5f);
        }
    }

    float pose(KineticFrame frame,float partial,float age,FlightMotion air) {
        if(frame.base()==DEATH || root==null)return 0;
        Beat beat=frame.impactHold()>0?new Beat(frame,partial,aerialStyle(frame.base(),air.weight())==Style.SLAM):null;
        float t=frame.tick()+partial;
        float since=KineticFrame.RECOIL-frame.hurtTick()+partial;
        float shock=frame.hurtTick()==0?0:lobe(since,0,1.75f,7.2f);
        float lag=frame.hurtTick()==0?0:lobe(since,.6f,2.7f,8.1f);
        float fold=frame.hurtTick()==0?0:lobe(since,3.1f,7.1f,12);
        float stun=frame.base()==STAGGER?ramp(t,0,5)*smooth((frame.staggerTicks()-partial)/7):0;
        if(chest!=null && pelvis!=null && waist!=null) {
            if(beat!=null && right.arm!=null && left.arm!=null)strike(frame,beat,air.weight());
            if(shock+lag+fold+stun>0)recoil(frame,shock,lag,fold,stun,t);
            for(var trail:trails) {
                float whip=0;
                if(beat!=null) {
                    float local=beat.t-trail.delay;
                    whip=beat.w*(lobe(local,-4,-1,1.6f)-1.14f*lobe(local,.1f,2.8f,6.3f)
                            +.4f*lobe(local,4.8f,7.1f,10.6f));
                }
                if(frame.hurtTick()>0)whip-=lobe(since-trail.delay,0,2,6);
                trail.part.xRot+=trail.amount*whip;
                trail.part.yRot+=.5f*trail.amount*whip;
            }
        }
        if(air.weight()>0 || air.landing()>.001f)flight(frame,age,air,t,beat);
        return beat==null?0:beat.fast;
    }

    private void flight(KineticFrame frame,float age,FlightMotion air,float t,Beat beat) {
        float w=air.weight(),run=air.speed(),up=air.climb(),down=air.dive();
        float commit=FlightMotion.commitment(frame,t);
        float coil=beat==null?0:commit*(1-beat.hip);
        float drive=beat==null?0:commit*beat.hip*(1-beat.guard);
        float slam=frame.base()==ATTACK_HEAVY?drive:0;
        float pitch=air.pitch()*(1-.83f*commit)+w*(-.26f*coil+.31f*drive+.31f*slam);
        float roll=air.roll()*(1-.66f*commit);
        // Rotate about the centre of mass, not the soles. Bedrock +Y is down
        // after baking and the frontal normal points towards negative Z.
        float lever=pelvis==null?10:-pelvis.getInitialPose().y;
        root.xRot+=pitch;
        root.zRot+=roll;
        root.x-=lever*(float)(Math.cos(pitch)*Math.sin(roll));
        root.y+=lever*((float)(Math.cos(pitch)*Math.cos(roll))-1)+w*.55f*(float)Math.sin(age*.143);
        root.z+=lever*(float)Math.sin(pitch);
        if(neck!=null) {neck.xRot-=pitch*.36f;neck.zRot-=roll*.38f;}
        if(head!=null) {head.xRot-=pitch*(neck==null?.7f:.43f);head.zRot-=roll*.49f;}
        if(pelvis!=null) {
            anchor(pelvis,w);
            pelvis.yRot+=w*(drive-coil)*.11f;
        }
        float sweep=Math.max(run,down);
        wingLeg(right,w,up,sweep,commit,coil,drive,air.landing());
        wingLeg(left,w,up,sweep,commit,coil,drive,air.landing());
        for(var trail:trails) {
            float drift=(float)Math.sin(age*.24-trail.delay);
            trail.part.xRot+=w*trail.amount*(.34f*drift+.43f*(run+up)-.28f*down);
            trail.part.zRot-=trail.amount*roll;
        }
        for(String side:List.of("left","right")){
            var wing=rig.bone(side+"_wing");
            if(wing!=null)wing.zRot+=w*(side.equals("right")?1:-1)*.075f*(float)Math.sin(age*.82);
        }
    }

    private void wingLeg(Limb limb,float w,float up,float sweep,float commit,float coil,float drive,float land) {
        float side=limb==right?1:-1;
        if(limb.hip!=null && limb.knee!=null && limb.ankle!=null) {
            float tuck=(.34f+.19f*side)*(1-sweep)+up*(.43f+.29f*side)+coil*.69f;
            rotate(limb.hip,w,-tuck+.14f*sweep+.28f*drive*side,0,-side*.095f);
            rotate(limb.knee,w,.21f+.94f*tuck+.16f*side,.02f*side,0);
            rotate(limb.ankle,w,.15f+.24f*sweep-.25f*tuck,0,0);
            limb.hip.xRot-=.39f*land;
            limb.knee.xRot+=.76f*land;
            limb.ankle.xRot-=.37f*land;
        }
        if(limb.arm==null || limb.elbow==null)return;
        float free=w*(1-commit);
        boolean fist=side>0;
        float sign=Math.signum(limb.arm.getInitialPose().x);
        rotate(limb.arm,free,lerp(sweep,-.18f,fist?-2.72f:.46f),-.09f*sign,
                sign*lerp(sweep,-.23f,fist?.26f:-.33f));
        rotate(limb.elbow,free,lerp(sweep,-.79f,-.12f),0,0);
    }

    private void strike(KineticFrame frame,Beat b,float lift) {
        var lead=striking(frame.base());
        var style=aerialStyle(frame.base(),lift);
        boolean slam=style==Style.SLAM;
        boolean cut=style==Style.CUT;
        float side=Math.signum(lead.arm.getInitialPose().x);
        float stay=1-b.guard;
        float turn=side*b.power*(slam?.48f:cut?1.16f:style==Style.CAST?.82f:1);
        float hipY=turn*stay*lerp(b.hip,-.36f,.32f);
        float waistY=turn*stay*(lerp(b.waist,-.26f,.215f)+.028f*b.through);
        float chestY=turn*stay*(lerp(b.chest,-.34f,.275f)+.064f*b.through);
        float tilt=b.power*stay*(lerp(b.waist,-.08f,.21f)+.032f*b.through);
        float lean=b.power*stay*(lerp(b.chest,-.10f,.265f)+.043f*b.through);
        if(slam) {
            tilt=stay*(lerp(b.up,.20f,-.08f)+.58f*b.waist+.065f*b.through);
            lean=stay*(lerp(b.up,.21f,-.115f)+.645f*b.chest+.09f*b.through);
        }
        // The body bone can be above or below the waist or a sibling of the
        // clavicles. Keep torso plates with the driven chest in all three cases.
        atBind(root,b.w);
        if(body!=null)atBind(body,b.w);
        // Some imported punches stretch root Z to 140% and translate detached
        // shoulders. Let the kinetic chain supply that reach instead.
        anchor(waist,b.w);
        anchor(chest,b.w);
        if(stance!=null) {
            float back=b.power*stay*(lerp(b.push,.164f,-.207f)-.027f*b.through);
            float sway=side*stay*lerp(b.push,.084f,-.089f);
            float height=lerp(b.push,.728f,.75f)-.046f*b.through;
            if(slam)height=lerp(b.up,.569f,.795f)-.222f*b.hip-.029f*b.through;
            else height+=.062f*(1-b.power);
            float heel=stay*lerp(b.push,.248f,Math.max(.425f,b.power*.44f)+.048f*b.through);
            float legs=b.w*ramp(b.t,frame.recovery()*.65f,3.5f);
            anchor(right.hip,b.w);
            anchor(left.hip,b.w);
            stance.pose(legs,side,hipY,sway,back,lerp(b.guard,height,.90f),heel,.305f,0,slam?.23f:.156f);
        }
        rotate(waist,b.w,tilt,waistY,turn*stay*lerp(b.waist,-.067f,.08f));
        rotate(chest,b.w,lean,chestY,turn*stay*lerp(b.chest,-.084f,.07f));
        float yaw=hipY+waistY+chestY;
        // Keep the eyes on the line of attack. The head is carried by the lean
        // but turns considerably less than either shoulder.
        rotate(neck,b.w,-.46f*(tilt+lean),-.48f*yaw,-.08f*turn*stay);
        rotate(head,b.w,-.25f*(tilt+lean)+.063f*stay,-.31f*yaw,.035f*turn*stay);
        if(slam && head!=null)head.xRot+=.21f*b.w*b.up*(1-b.chest);
        arm(right,lead==right,b,style);
        arm(left,lead==left,b,style);
    }

    private void arm(Limb link,boolean strike,Beat b,Style style) {
        if(link.arm==null || link.shoulder==null || link.elbow==null || link.hand==null)return;
        anchor(link.arm,b.w);
        anchor(link.elbow,b.w);
        anchor(link.hand,b.w);
        float side=Math.signum(link.arm.getInitialPose().x);
        float s=b.shoulder, e=b.elbow, wrist=b.wrist, over=b.through;
        float arm,yaw,spread,elbow,hand;
        float layer=b.w;
        boolean together=style==Style.SLAM || style==Style.CAST;
        if(style==Style.SLAM) {
            // Gather low, lift both fists clear of the crown, arrest them below
            // the shoulder line. The bell and clapper continue after the stop.
            arm=lerp(b.up,-.32f,-2.92f)+1.69f*s+.09f*over;
            yaw=lerp(s,-.18f,-.24f);
            spread=lerp(b.up,-.38f,.86f)-1.0f*s;
            elbow=lerp(b.up,-1.06f,-.19f)+.08f*e+.066f*over;
            hand=lerp(wrist,-.21f,.12f)+.12f*over;
        } else if(style==Style.CAST) {
            // Keep the original spell or weapon silhouette. Imports without a
            // signature track brace a two-handed discharge at different heights.

            arm=lerp(s,strike?.05f:-.43f,strike?-1.86f:-1.68f);
            yaw=lerp(s,-.32f,-.35f);
            spread=lerp(s,-.42f,-.105f);
            elbow=lerp(e,-1.08f,-.11f)+.056f*over;
            hand=lerp(wrist,.075f,-.185f)-.075f*over;
        } else if(strike) {
            boolean cut=style==Style.CUT;
            float start=b.light?-.46f:.135f;
            arm=lerp(s,cut?-1.49f:start,cut?-1.60f:-1.94f)+(cut?.28f:-.07f)*over;
            yaw=lerp(s,cut?-.92f:-.19f,cut?-.375f:-.595f)+(cut?.09f:-.045f)*over;
            spread=lerp(s,cut?-.17f:-.345f,-.115f);
            elbow=lerp(e,cut?-.78f:b.light?-1.08f:-1.39f,-.102f)+.057f*over;
            hand=lerp(wrist,cut?.35f:.19f,cut?-.31f:-.035f)-.086f*over;
            if(style==Style.WEAPON)layer*=.44f;
        } else {
            // Long checking hand on the coil. Pull its elbow back to the ribs
            // as the opposite scapula protracts, keeping the wrist in guard.
            arm=lerp(s,-1.27f,.47f)+.08f*over;
            yaw=lerp(s,-.52f,-.13f);
            spread=lerp(s,-.18f,-.32f);
            if(style==Style.CUT)spread-=.23f*s;
            elbow=lerp(e,-.48f,-1.22f);
            if(style==Style.CUT)elbow+=.195f*e;
            hand=lerp(wrist,-.15f,.135f);
            if(style==Style.WEAPON)layer*=.53f;
        }
        float drive=(strike || together?1:-1)*lerp(s,-.135f,.19f);
        float shrug=style==Style.SLAM?.74f*b.up*(1-s):0;
        rotate(link.shoulder,b.w,lerp(b.guard,-drive,-.045f),side*drive*(1-b.guard),-side*(.05f+shrug));
        rotate(link.arm,layer,lerp(b.guard,arm,-.43f),side*lerp(b.guard,yaw,-.145f),side*lerp(b.guard,spread,-.24f));
        rotate(link.elbow,layer,lerp(b.guard,elbow,-.92f),0,0);
        rotate(link.hand,layer,lerp(b.guard,hand,.05f),side*(.17f*wrist-.095f)*(1-b.guard),0);
    }

    private void recoil(KineticFrame f,float shock,float lag,float fold,float stun,float time) {
        float front=(float)Math.cos(f.hitBearing()),side=(float)Math.sin(f.hitBearing());
        float absorb=.24f*fold+.26f*stun;
        // Thorax takes the blow first. Head follows, then the spine folds over
        // the bracing leg. A late hit can still bend a committed punch.
        waist.xRot+=-.195f*front*shock+absorb*.68f;
        chest.xRot+=-.395f*front*shock+absorb;
        chest.zRot-=.32f*side*shock+.073f*lag;
        chest.yRot+=(.19f+.14f*side)*shock-.145f*fold;
        if(neck!=null) {
            neck.xRot+=-(front>0?.245f:.095f)*front*lag+.135f*fold+.084f*stun;
            neck.zRot-=.125f*side*lag;
        }
        if(head!=null)head.xRot+=.075f*shock-(front>0?.19f:.053f)*front*lag+.085f*fold;
        for(var limb:new Limb[]{right,left}) {
            if(limb.arm==null || limb.shoulder==null || limb.elbow==null)continue;
            float struck=1+limb.side*(.22f+.24f*side);
            limb.shoulder.xRot+=.125f*shock*struck;
            // Even for a blow from behind, open the elbow away from the face.
            // Reversing an additive arm pitch would close the guard into the head.
            limb.arm.xRot+=struck*((.35f+.06f*front)*lag-.17f*fold);
            // Abduction changes roll sign when the arm is up over the crown.
            float outward=spec.style(f.base(),false)==Style.SLAM?(float)Math.cos(limb.arm.xRot):1;
            limb.arm.zRot-=limb.side*outward*(.24f*lag+.10f*stun);
            limb.elbow.xRot-=struck*(.35f*lag+.16f*fold);
            if(limb.hand!=null)limb.hand.xRot+=(.21f*fold-.16f*lag);
        }
        if(stance!=null) {
            float length=stance.length;
            pelvis.z+=length*front*(.136f*lag+.06f*fold);
            pelvis.x-=length*side*.12f*lag;
            if(stun>0) {
                float step=ramp(time,.6f,5.7f);
                float lift=lobe(time,0,2.85f,5.7f);
                float staggerSide=side>.1f?-1:1;
                // The escaping boot lifts once, lands farther behind the hip,
                // then carries the weight until the stun releases.
                stance.pose(stun,staggerSide,staggerSide*-.18f,staggerSide*.083f,
                        .12f*front,.66f-.09f*lobe(time,1,6,13),0,.16f+.31f*step,.16f*lift,.176f);
            }
        }
    }

}
