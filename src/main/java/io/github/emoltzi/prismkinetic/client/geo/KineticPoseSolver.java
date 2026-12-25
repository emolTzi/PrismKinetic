package io.github.emoltzi.prismkinetic.client.geo;

import io.github.emoltzi.prismkinetic.client.geo.BedrockAnimationLoader.AnimationClip;
import java.util.*;
import net.minecraft.util.Mth;
import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.State.*;

/** Clip mixer used by both live draws and the headless pose sweep. Only the caller's
 * history persists between draws. The rig is scratch space shared by this skin. */
public final class KineticPoseSolver {
    private final KineticRigSpec spec;
    private final BedrockGeoRig rig;
    private final Map<String,AnimationClip> clips;
    private final JointMotion joints;

    public KineticPoseSolver(KineticRigSpec spec,BedrockGeoRig rig,Map<String,AnimationClip> clips) {
        this.spec=Objects.requireNonNull(spec);
        this.rig=Objects.requireNonNull(rig);
        this.clips=Map.copyOf(clips);
        joints=new JointMotion(spec,rig);
    }
    public BedrockGeoRig rig() { return rig; }
    public record Accents(float hit,float load) {}

    public static KineticPoseSolver bind(KineticRigSpec model, BedrockGeoRig rig,
                                  Map<String,AnimationClip> library) {
        Map<String,AnimationClip> actions=new HashMap<>();
        model.clips().forEach((key,name)->{
            var clip=library.get(name);
            if(clip!=null && !clip.bones().isEmpty())actions.put(key,clip);
        });
        return new KineticPoseSolver(model,rig,Map.copyOf(actions));
    }

    public Accents sample(BedrockGeoRig.History history, KineticFrame frame,
                          float age, float gaitPhase, float walk, float partial) {
        if(!history.belongsTo(rig)) throw new IllegalArgumentException("history belongs to another rig");
        var state=frame.base();
        walk*=1-history.flight.weight();
        partial=history.animationPartial(frame,age,partial);
        float time=frame.tick()+partial;
        float recoil=Math.max(0,(frame.hurtTick()-partial)/KineticFrame.RECOIL);
        float hit=KineticFrame.smooth((1-recoil)*4)*KineticFrame.smooth(recoil*1.6f);
        boolean attack=state==ATTACK_LIGHT || state==ATTACK_HEAVY || state==SKILL_SIGNATURE;
        var action=clips.get(state.name().toLowerCase(Locale.ROOT));
        // Imports without an authored heavy use their own skeleton's punch, retimed.
        if(attack && action==null)action=clips.get("attack_light");
        var hurt=clips.get("hurt");
        var idle=clips.get("idle");
        var gait=clips.get("walk");
        float progress=attack?frame.progress(partial,spec.contact(state)):0;
        float load=frame.windup()?KineticFrame.smooth((time+frame.warning())/6)
                *KineticFrame.smooth(-time/5):0;
        if(idle!=null)rig.resetPose();
        else rig.animate(age,gaitPhase,gait==null?walk:0,
                attack && action==null?progress:0,action==null?load:0,0);
        if(idle!=null)rig.applyClip(idle,age/20,1);
        if(gait!=null)rig.applyClip(gait,BedrockAnimationPlayer.cycleTime(gait,gaitPhase),walk);
        if(action!=null && state!=IDLE && state!=WALK) {
            float phase=attack?progress:state==DEATH?Math.min(1,time/KineticFrame.COLLAPSE):0;
            float seconds=state==STAGGER?time/20:action.length()*phase;
            float weight=attack?KineticFrame.smooth((time+frame.warning())/4)
                    *KineticFrame.smooth((frame.recovery()-time)/5):1;
            if(state==STAGGER)weight=KineticFrame.smooth(time/4)
                    *KineticFrame.smooth((frame.staggerTicks()-partial)/5);
            rig.applyClip(action,seconds,weight);
        }
        if(hurt!=null && recoil>0)rig.addClip(hurt,hurt.length()*(1-recoil),.21f*hit,.1f);
        var root=rig.bone("root");
        if(root!=null) {
            if(action==null && state==STAGGER) {
                float wobble=KineticFrame.smooth(time/4)*KineticFrame.smooth((frame.staggerTicks()-partial)/5);
                root.xRot+=.15f*wobble;
                root.zRot+=.065f*wobble*Mth.sin(time*.22f);
            }
            if(action==null && state==DEATH)root.zRot+=1.46f*KineticFrame.smooth(time/22);
        }
        // The director releases the planted body four ticks after contact. Let
        // the legs follow that return to motion under the still-recovering arms.
        float stride=state==WALK || state==IDLE?walk:0;
        if(attack) {
            float braking=KineticFrame.smooth(-(time+9)/7);
            float returning=KineticFrame.smooth((time-3)/(frame.recovery()-3));
            stride=walk*Math.max(braking,returning);
        }
        joints.pose(frame,age,gaitPhase,stride,partial,load,history.across,history.forward,history.span);
        float impulse=joints.combat.pose(frame,partial,age,history.flight);
        history.filter(age,impulse);
        rig.clearance();
        history.finish();
        joints.plant(history,gaitPhase,stride,frame,partial);
        return new Accents(hit,load);
    }
}
