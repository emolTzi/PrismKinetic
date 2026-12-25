package io.github.emoltzi.prismkinetic.client.geo;

import io.github.emoltzi.prismkinetic.client.geo.JointMotion.Limb;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import static net.minecraft.util.Mth.lerp;

/**
 * Two-link stance in model pixels. +Y points down, the target is along -Z.
 * Turn the pelvis between the legs, keep the lead sole planted and roll the
 * other boot around its toe. Bind vectors need not be vertical or equal.
 */
final class CombatStance {
    private final ModelPart pelvis;
    private final Leg right,left;
    final float length,pressure;

    CombatStance(BedrockGeoRig rig,Limb right,Limb left,float pressure) {
        pelvis=rig.bone("pelvis");
        this.right=new Leg(rig,right);
        this.left=new Leg(rig,left);
        length=(this.right.length+this.left.length)*.5f;
        this.pressure=pressure;
    }

    private static final class Leg {
        final Limb limb;
        final float upper,lower,length,upperAngle,lowerAngle,flat,toe,side;
        final float[] sole;

        Leg(BedrockGeoRig rig,Limb limb) {
            this.limb=limb;
            side=Math.signum(limb.hip.x);
            upper=(float)Math.hypot(limb.knee.y,limb.knee.z);
            lower=(float)Math.hypot(limb.ankle.y,limb.ankle.z);
            length=upper+lower;
            upperAngle=(float)Math.atan2(limb.knee.z,limb.knee.y);
            lowerAngle=(float)Math.atan2(limb.ankle.z,limb.ankle.y);
            sole=rig.sole(limb.ankle);
            flat=bottom(1,0);
            float front=0;
            for(int i=0;i<sole.length;i+=2)if(sole[i]>=flat-.3f)front=Math.min(front,sole[i+1]);
            toe=front;
        }

        float bottom(float cos,float sin) {
            float h=0;
            for(int i=0;i<sole.length;i+=2)h=Math.max(h,sole[i]*cos-sole[i+1]*sin);
            return h;
        }

        Goal aim(float rearSide,float twist,float sway,float back,float heel,float step,float lift,float width,float pressure) {
            boolean rear=side==rearSide;
            float roll=rear?heel:pressure;
            float yaw0=side*(rear?-.50f:-.105f);
            float yaw=yaw0+side*roll*1.45f;
            float toeZ=toe*(float)Math.cos(roll)+flat*(float)Math.sin(roll);
            float pivotX=toe*(float)Math.sin(yaw0)-toeZ*(float)Math.sin(yaw);
            float pivotZ=toe*(float)Math.cos(yaw0)-toeZ*(float)Math.cos(yaw);
            var bind=limb.hip.getInitialPose();
            float sin=(float)Math.sin(twist),cos=(float)Math.cos(twist);
            float x=bind.x+side*width*length+pivotX-(sway+bind.x*cos+bind.z*sin);
            float z=(rear?step:-Math.min(.34f,width*2.2f))*length+pivotZ-(back-bind.x*sin+bind.z*cos);
            // The cockpit mech's two hip sockets differ by two model pixels.
            float dy=bind.y+bottom((float)Math.cos(roll),(float)Math.sin(roll))+(rear?lift*length:0);
            // Stop short of a locked knee. Both legs use the lower feasible pelvis height.
            float ceiling=dy+(float)Math.sqrt(Math.max(0,.989f*length*length-x*x-z*z));
            return new Goal(x,z,dy,ceiling,roll,yaw);
        }

        void solve(Goal g,float w,float height,float twist) {
            // Work in the knee's outward-facing plane. Solve roll first, then the
            // triangle in YZ, finally undo the bind directions and pelvic yaw.
            float plane=side*-.29f+g.roll*side*.72f;
            float sin=(float)Math.sin(plane),cos=(float)Math.cos(plane);
            float x=cos*g.x-sin*g.z,z=sin*g.x+cos*g.z,y=height-g.soleHeight;
            float offset=limb.knee.getInitialPose().x+limb.ankle.getInitialPose().x;
            float span=(float)Math.sqrt(Math.max(0,x*x+y*y-offset*offset));
            float lean=(float)(Math.atan2(offset,span)-Math.atan2(x,y));
            float flex=(float)Math.acos(Math.clamp((span*span+z*z-upper*upper-lower*lower)/(2*upper*lower),-1,1));
            float pitch=(float)(Math.atan2(z,span)-Math.atan2(lower*Math.sin(flex),upper+lower*Math.cos(flex)))-upperAngle;
            float knee=flex+upperAngle-lowerAngle;
            var q=new Quaternionf().rotationY(plane-twist).rotateZ(lean).rotateX(pitch);
            // Extract from the actual basis. JOML 1.10.5's quaternion helper
            // uses a different X denominator when the hip also has yaw.
            var basis=new Matrix3f();
            var e=basis.set(q).getEulerAnglesZYX(new Vector3f());
            CombatMotion.rotate(limb.hip,w,e.x,e.y,e.z);
            CombatMotion.rotate(limb.knee,w,knee,0,0);
            // Compensate the entire shin orientation, not just its pitch.
            q.rotateX(knee).conjugate().rotateY(g.yaw-twist).rotateX(g.roll);
            basis.set(q).getEulerAnglesZYX(e);
            CombatMotion.rotate(limb.ankle,w,e.x,e.y,e.z);
        }
    }

    private record Goal(float x,float z,float soleHeight,float ceiling,float roll,float yaw) {}

    void pose(float w,float rearSide,float twist,float sway,float back,float depth,float heel,
              float step,float lift,float width) {
        if(w<=0)return;
        sway*=length;
        back*=length;
        pelvis.x=lerp(w,pelvis.x,pelvis.getInitialPose().x+sway);
        pelvis.z=lerp(w,pelvis.z,pelvis.getInitialPose().z+back);
        CombatMotion.rotate(pelvis,w,0,twist,0);
        Goal r=right.aim(rearSide,twist,sway,back,heel,step,lift,width,pressure);
        Goal l=left.aim(rearSide,twist,sway,back,heel,step,lift,width,pressure);
        float datum=Math.min(right.flat+right.limb.hip.getInitialPose().y,left.flat+left.limb.hip.getInitialPose().y);
        float height=Math.min(Math.min(r.ceiling,l.ceiling),depth*length+datum);
        right.solve(r,w,height,twist);
        left.solve(l,w,height,twist);
    }
}
