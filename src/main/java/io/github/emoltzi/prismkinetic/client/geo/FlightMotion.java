package io.github.emoltzi.prismkinetic.client.geo;


import net.minecraft.util.Mth;
import static io.github.emoltzi.prismkinetic.client.geo.KineticFrame.smooth;

/** A render-clock filter per actor. Velocity is measured from interpolated positions,
 * never from the server's deltaMovement (a director may use Entity.move directly). */
public final class FlightMotion {
    private float last=Float.NaN, yaw, lift, speed, vertical, bank, landing;
    private double x,y,z;

    public void sample(float age,boolean airborne,double px,double py,double pz,float facing) {
        float dt=age-last;
        if(dt==0)return;
        if(!(dt>0 && dt<=5)){
            lift=airborne?1:0;
            speed=vertical=bank=landing=0;
        }else{
            double dx=(px-x)/dt,dz=(pz-z)/dt,dy=(py-y)/dt;
            boolean jump=dx*dx+dy*dy+dz*dz>2.56;
            float response=1-(float)Math.exp(-dt*.74);
            double a=Math.toRadians(facing);
            float strafe=(float)(dx*Math.cos(a)+dz*Math.sin(a));
            float turn=Mth.wrapDegrees(facing-yaw)/dt;
            float drift=jump?0:smooth(((float)Math.hypot(dx,dz)-.055f)/.39f);
            speed+=response*(drift-speed);
            bank+=response*((jump?0:Math.clamp(-strafe*1.35f+turn*.025f,-1,1))-bank);
            vertical+=response*((jump?0:(float)Math.clamp(dy/.43,-1,1))-vertical);
            landing*=Math.exp(-dt*.52);
            if(!airborne && lift>.85f)landing=Math.max(landing,Math.max(0,-vertical));
            lift=Math.clamp(lift+(airborne?.27f:-.24f)*dt,0,1);
        }
        last=age;x=px;y=py;z=pz;yaw=facing;
    }

    public float weight(){return smooth(lift);}
    public float landing(){return landing;}
    public float speed(){return speed;}
    public float climb(){return Math.max(0,vertical);}
    public float dive(){return Math.max(0,-vertical);}
    public float roll(){return .63f*bank*weight();}
    public float pitch(){
        return weight()*(.145f+1.13f*speed*(1-.58f*climb())-.44f*climb()+(.96f-.69f*speed)*dive());
    }
    static float commitment(KineticFrame f,float t){
        return f.impactHold()==0?0:smooth((t+f.warning())/5)*smooth((f.recovery()-t)/7);
    }
}
