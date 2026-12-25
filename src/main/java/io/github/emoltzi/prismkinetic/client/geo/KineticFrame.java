package io.github.emoltzi.prismkinetic.client.geo;

/** Negative ticks wind up. Tick zero is contact. Bearing is in radians. */
public record KineticFrame(State base, int tick, int warning, int hurtTick, int staggerTicks, float hitBearing) {
    public static final int RECOIL=12, COLLAPSE=24;
    public enum State { IDLE, WALK, ATTACK_LIGHT, ATTACK_HEAVY, SKILL_SIGNATURE, HURT, STAGGER, DEATH }
    public KineticFrame(State base,int tick,int warning,int hurtTick,int staggerTicks) {
        this(base,tick,warning,hurtTick,staggerTicks,0);
    }
    public State visible() {
        return hurtTick>0 && base!=State.STAGGER && base!=State.DEATH ? State.HURT : base;
    }
    public boolean windup() { return tick<0; }
    public int recovery() { return base==State.SKILL_SIGNATURE?19:base==State.ATTACK_HEAVY?16:12; }
    /** Presentation ticks only. The director still resolves the blow on tick zero. */
    public float impactHold() {
        return switch(base) {
            case ATTACK_LIGHT -> .72f;
            case ATTACK_HEAVY -> 1.2f;
            case SKILL_SIGNATURE -> 1.45f;
            default -> 0;
        };
    }
    public float progress(float partial) {
        return progress(partial, switch(base) {
            case ATTACK_HEAVY -> .56f;
            case SKILL_SIGNATURE -> .55f;
            default -> .45f;
        });
    }
    // Reserve the last eight warning ticks for the cut, regardless of clip duration.
    public float progress(float partial,float impact) {
        float time=tick+partial;
        if (time>=0) {
            float hold=impactHold();
            return impact+(1-impact)*Math.clamp((time-hold)/(recovery()-hold),0,1);
        }
        float swing=Math.min(8,warning*.45f);
        float ready=impact-(base==State.SKILL_SIGNATURE?.20f:.145f);
        return time < -swing ? ready*smooth((time+warning)/Math.max(1,warning-swing))
                : ready+(impact-ready)*smooth(1+time/Math.max(.001f,swing));
    }
    public static float smooth(float t) {
        t=Math.clamp(t,0,1);
        return t*t*(3-2*t);
    }
}
